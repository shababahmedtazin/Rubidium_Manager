package com.shabab.rubidium.data.real.connectivity

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.WifiNetworkEntry
import com.shabab.rubidium.data.model.WifiTelemetry
import java.net.Inet4Address
import java.net.Inet6Address
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * W6.1 — real Wi-Fi telemetry.
 *
 * Sources, in order of preference:
 * - [ConnectivityManager] network callback (constructed with
 *   FLAG_INCLUDE_LOCATION_INFO when FINE_LOCATION is granted, plain
 *   otherwise — the flag variant is only used when the permission is
 *   held, so registration can never throw for a missing permission).
 *   onCapabilitiesChanged gives the live [WifiInfo]; onLinkPropertiesChanged
 *   gives addresses, gateway and DNS.
 * - [WifiManager.getConnectionInfo] as a fallback when the callback has
 *   not fired yet, and [WifiManager.getScanResults] for the nearby list
 *   (read fresh on every snapshot; the scan-results callback only marks
 *   completion).
 * - [WifiManager] capability queries for the Capabilities section.
 *
 * Honesty rules, all deliberate:
 * - The device MAC is NEVER read ([WifiInfo.getMacAddress] returns
 *   02:00:00:00:00:00 for apps anyway). The UI's "Private address"
 *   note is the whole story.
 * - SSID "<unknown ssid>" and BSSID 02:00:00:00:00:00 (the platform's
 *   redacted placeholders) are normalised to "—" / dropped, never shown
 *   as if they were real networks.
 * - Scan results with a redacted BSSID are dropped from the nearby list:
 *   without a real BSSID they cannot be identified, grouped or keyed.
 * - When Wi-Fi is off or nothing is connected, availability is Limited
 *   (the UI masks the limited-affected rows) instead of inventing a
 *   connection. RSSI -100 dBm is the conventional no-signal floor used
 *   only so the signal meter renders empty — it is never a measurement.
 * - [WifiInfo.isPasspointAp] does not exist (verified against
 *   android-36): Passpoint is derived from [WifiInfo.getPasspointFqdn]
 *   / the security type, and [ScanResult.isPasspointNetwork] for APs.
 * - Channel width of the connected AP comes from the matching scan
 *   result (by BSSID); "—" when no scan result matches.
 *
 * Lifecycle: [acquire]/[release] are reference-counted so the Lab module
 * and the Wi-Fi analyzer can share one reader — callbacks register on
 * the 0→1 transition (plus one best-effort scan) and unregister on
 * 1→0. Every public method is safe to call from any thread; state is
 * guarded by [lock]. Nothing here throws: every platform call is
 * wrapped in runCatching and logged.
 */
class WifiTelemetryReader(context: Context) {

    private val appContext: Context = context.applicationContext

    private val wifiManager: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val packageManager: PackageManager = appContext.packageManager

    private val lock = Any()
    private var collectors = 0

    // Live state from the network callback (null until it fires).
    private var lastWifiInfo: WifiInfo? = null
    private var lastLinkProperties: LinkProperties? = null
    private var networkAvailable: Boolean = false
    // True once any network-callback method has fired. Before that the
    // connectionInfo fallback is used; after that the callback is
    // authoritative and the fallback must not resurrect stale state.
    private var callbackFired: Boolean = false
    private var callbackWithLocationFlag: Boolean? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    // Scan state.
    private val scanExecutor: Executor = Executors.newSingleThreadExecutor()
    private var scanCallback: WifiManager.ScanResultsCallback? = null
    private var lastScanThrottled: Boolean = false

    // Capabilities are static for the process; read once, lazily.
    private var cachedCapabilities: WifiCapabilities? = null

    private data class WifiCapabilities(
        val supports5Ghz: Boolean,
        val supports6Ghz: Boolean,
        val supportsWpa3: Boolean,
        val supportsEnhancedOpen: Boolean,
        val supportsP2p: Boolean,
        val supportsStaApConcurrency: Boolean,
        val standardLabels: List<String>,
        val capabilityLabels: List<String>,
        val highestGeneration: String
    )

    /** True when SSIDs/BSSIDs are readable: FINE_LOCATION or NEARBY_WIFI_DEVICES. */
    fun hasNearbyPermission(): Boolean =
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION) ||
            isGranted(Manifest.permission.NEARBY_WIFI_DEVICES)

    private fun hasFineLocation(): Boolean =
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    fun isWifiEnabled(): Boolean =
        runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)

    fun isLocationEnabled(): Boolean =
        runCatching { locationManager?.isLocationEnabled == true }.getOrDefault(false)

    fun hasWifiHardware(): Boolean =
        wifiManager != null &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)

    /** Outcome of a [triggerScan] attempt. */
    enum class ScanOutcome { OK, THROTTLED, FAILED }

    /**
     * Ask the platform for a fresh scan. Returns THROTTLED when
     * [WifiManager.startScan] returns false (Android allows 4 scans per
     * 2 minutes in the foreground) — callers show the cached results
     * instead of failing. Records the outcome in [lastScanThrottled],
     * which [readSnapshot] surfaces as telemetry.
     */
    fun triggerScan(): ScanOutcome {
        val wm = wifiManager ?: return ScanOutcome.FAILED
        if (!isWifiEnabled()) return ScanOutcome.FAILED
        val started = runCatching { wm.startScan() }.getOrDefault(false)
        synchronized(lock) { lastScanThrottled = !started }
        if (!started) {
            Log.i(TAG, "startScan() refused — platform scan throttle, using cached results")
        }
        return if (started) ScanOutcome.OK else ScanOutcome.THROTTLED
    }

    /**
     * Register callbacks (first collector only) and fire one
     * best-effort scan so the screen is not empty until the user
     * presses Scan. Safe to call repeatedly; only the 0→1 transition
     * does work. The whole transition is under [lock] so a concurrent
     * release cannot unregister a just-registered callback.
     * Returns true when this call did the registration (and the
     * initial scan) — callers that always want a fresh scan can skip
     * their own trigger in that case.
     */
    fun acquire(): Boolean {
        val first = synchronized(lock) {
            val wasZero = collectors == 0
            collectors++
            wasZero
        }
        if (!first) return false
        synchronized(lock) { ensureCallbackLocked() }
        ensureScanCallbackLocked()
        triggerScan()
        Log.d(TAG, "Wi-Fi callbacks registered (collectors 1)")
        return true
    }

    /** Unregister callbacks when the last collector leaves. */
    fun release() {
        val last = synchronized(lock) {
            collectors = (collectors - 1).coerceAtLeast(0)
            collectors == 0
        }
        if (!last) return
        synchronized(lock) {
            networkCallback?.let { cb ->
                runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
                    .onFailure { Log.w(TAG, "unregisterNetworkCallback failed", it) }
            }
            networkCallback = null
            callbackWithLocationFlag = null
            callbackFired = false
            lastWifiInfo = null
            lastLinkProperties = null
            networkAvailable = false
        }
        val scanCb: WifiManager.ScanResultsCallback?
        synchronized(lock) {
            scanCb = scanCallback
            scanCallback = null
        }
        scanCb?.let { cb ->
            runCatching { wifiManager?.unregisterScanResultsCallback(cb) }
                .onFailure { Log.w(TAG, "unregisterScanResultsCallback failed", it) }
        }
        Log.d(TAG, "Wi-Fi callbacks unregistered (collectors 0)")
    }

    /** Re-register the network callback if the location-flag choice changed. */
    private fun ensureCallbackLocked() {
        val wantFlag = hasFineLocation()
        if (networkCallback != null && callbackWithLocationFlag == wantFlag) return
        networkCallback?.let { cb ->
            runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
        }
        val cm = connectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback(
            if (wantFlag) ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO else 0
        ) {
            override fun onAvailable(network: android.net.Network) {
                synchronized(lock) {
                    callbackFired = true
                    networkAvailable = true
                }
            }

            override fun onLost(network: android.net.Network) {
                synchronized(lock) {
                    callbackFired = true
                    networkAvailable = false
                    lastWifiInfo = null
                    lastLinkProperties = null
                }
            }

            override fun onCapabilitiesChanged(
                network: android.net.Network,
                capabilities: NetworkCapabilities
            ) {
                val info = capabilities.transportInfo as? WifiInfo
                synchronized(lock) {
                    callbackFired = true
                    if (info != null) lastWifiInfo = info
                    networkAvailable = true
                }
            }

            override fun onLinkPropertiesChanged(
                network: android.net.Network,
                linkProperties: LinkProperties
            ) {
                synchronized(lock) {
                    callbackFired = true
                    lastLinkProperties = linkProperties
                }
            }
        }
        runCatching { cm.registerNetworkCallback(request, callback) }
            .onSuccess {
                networkCallback = callback
                callbackWithLocationFlag = wantFlag
            }
            .onFailure { Log.w(TAG, "registerNetworkCallback failed", it) }
    }

    private fun ensureScanCallbackLocked() {
        synchronized(lock) {
            if (scanCallback != null) return
            val wm = wifiManager ?: return
            val callback = object : WifiManager.ScanResultsCallback() {
                override fun onScanResultsAvailable() {
                    Log.d(TAG, "scan results available")
                }
            }
            runCatching { wm.registerScanResultsCallback(scanExecutor, callback) }
                .onSuccess { scanCallback = callback }
                .onFailure { Log.w(TAG, "registerScanResultsCallback failed", it) }
        }
    }

    /** The full telemetry snapshot for the Lab Wi-Fi module. */
    fun readSnapshot(): WifiTelemetry {
        synchronized(lock) { ensureCallbackLocked() }
        val permitted = hasNearbyPermission()
        val wifiOn = isWifiEnabled()
        val capabilities = readCapabilities()

        val info = currentWifiInfo()
        val linkProps = currentLinkProperties()
        val rawResults = rawScanResults()
        val nearby = mapNearbyEntries(rawResults, permitted)
        val connectedBssid = info?.bssid?.takeIf { it.isNotBlank() && !isRedactedBssid(it) }
        val channelWidth = channelWidthForBssid(connectedBssid, rawResults)

        val availability: LabAvailability = when {
            !hasWifiHardware() -> LabAvailability.Unsupported
            !wifiOn -> LabAvailability.Limited(
                reason = "Wi-Fi is off",
                explanation = "Turn Wi-Fi on to see connection details. Capabilities below do not need Wi-Fi."
            )
            info == null || !isConnected(info) -> LabAvailability.Limited(
                reason = "Not connected to Wi-Fi",
                explanation = "Connect to a Wi-Fi network to see SSID, IP, gateway and link speed."
            )
            else -> LabAvailability.Available
        }

        if (info == null || !isConnected(info)) {
            return disconnectedTelemetry(
                availability = availability,
                permitted = permitted,
                wifiOn = wifiOn,
                capabilities = capabilities,
                nearby = nearby,
                channelWidth = channelWidth
            )
        }

        val ssid = info.ssid?.trim().orEmpty().removeSurrounding("\"")
        val shownSsid = if (ssid.isBlank() || ssid == UNKNOWN_SSID) "—" else ssid
        val bssid = info.bssid?.takeIf { it.isNotBlank() && !isRedactedBssid(it) } ?: "—"
        val rssi = info.rssi
        val frequency = info.frequency
        val band = WifiMath.bandForFrequencyMhz(frequency)
        val channel = WifiMath.channelForFrequencyMhz(frequency)
        val standard = runCatching { info.wifiStandard }.getOrDefault(0)
        val standardLabel = WifiMath.standardLabel(standard)
        val generation = when {
            standard == ScanResult.WIFI_STANDARD_11AX && frequency >= 5925 -> "Wi-Fi 6E"
            else -> WifiMath.generationLabel(standard)
        }
        val securityType = securityLabelFor(info)
        val linkSpeed = runCatching { info.linkSpeed }.getOrDefault(0)
        val txMbps = runCatching { info.txLinkSpeedMbps }.getOrDefault(0).takeIf { it > 0 } ?: linkSpeed
        val rxMbps = runCatching { info.rxLinkSpeedMbps }.getOrDefault(0).takeIf { it > 0 } ?: linkSpeed
        val maxTx = runCatching { info.maxSupportedTxLinkSpeedMbps }.getOrDefault(0)
        val maxRx = runCatching { info.maxSupportedRxLinkSpeedMbps }.getOrDefault(0)
        val maxMbps = maxOf(maxTx, maxRx).takeIf { it > 0 } ?: linkSpeed
        val signalPercent = WifiMath.signalPercent(rssi)

        val (ipV4, ipV6, subnetMask, gateway, dns) = addressesFrom(linkProps, info)
        val throttled = synchronized(lock) { lastScanThrottled }

        return WifiTelemetry(
            availability = availability,
            hasNearbyPermission = permitted,
            connectedSsid = shownSsid,
            bssid = bssid,
            ipAddress = ipV4,
            ipv6Address = ipV6,
            gateway = gateway,
            dnsServers = dns,
            subnetMask = subnetMask,
            txLinkMbps = txMbps,
            rxLinkMbps = rxMbps,
            maxLinkMbps = maxMbps,
            frequencyMhz = frequency,
            activeBand = band,
            channel = channel,
            channelWidth = channelWidth,
            wifiStandard = standardLabel,
            wifiGeneration = generation,
            securityType = securityType,
            rssiDbm = rssi,
            qualityFraction = (signalPercent / 100f).coerceIn(0f, 1f),
            signalLevelPercent = signalPercent,
            supports5GhzBand = capabilities.supports5Ghz,
            supports6GhzBand = capabilities.supports6Ghz,
            supportsWifiDirect = capabilities.supportsP2p,
            supportsWpa3 = capabilities.supportsWpa3,
            deviceMacNote = DEVICE_MAC_NOTE,
            deviceMacExplanation = DEVICE_MAC_EXPLANATION,
            capabilities = capabilities.capabilityLabels,
            nearbyNetworks = nearby,
            wifiEnabled = wifiOn,
            locationEnabled = isLocationEnabled(),
            scanThrottled = throttled
        )
    }

    /** Nearby list, shared with the Wi-Fi analyzer. Empty without permission. */
    fun readNearbyEntries(permitted: Boolean = hasNearbyPermission()): List<WifiNetworkEntry> =
        mapNearbyEntries(rawScanResults(), permitted)

    /** One platform read of the last scan results (empty when denied/failing). */
    private fun rawScanResults(): List<ScanResult> =
        runCatching { wifiManager?.scanResults }.getOrNull().orEmpty()

    private fun mapNearbyEntries(
        results: List<ScanResult>,
        permitted: Boolean
    ): List<WifiNetworkEntry> {
        if (!permitted) return emptyList()
        val connectedBssid = currentWifiInfo()?.bssid
        val entries = results.mapNotNull { result ->
            mapScanResult(result, connectedBssid)
        }
        return WifiMath.sortNearbyNetworks(entries)
    }

    /** Raw scan results for the analyzer's best-channel scoring. */
    fun readScanResultsForScoring(): List<WifiMath.ApForBestChannel> {
        if (!hasNearbyPermission()) return emptyList()
        return rawScanResults().mapNotNull { result ->
            if (isRedactedBssid(result.BSSID)) return@mapNotNull null
            val center = result.centerFreq0.takeIf { it > 0 } ?: result.frequency
            if (center <= 0) return@mapNotNull null
            WifiMath.ApForBestChannel(
                centerFreqMhz = center,
                widthMhz = WifiMath.channelWidthMhz(result.channelWidth),
                levelDbm = result.level
            )
        }
    }

    private fun disconnectedTelemetry(
        availability: LabAvailability,
        permitted: Boolean,
        wifiOn: Boolean,
        capabilities: WifiCapabilities,
        nearby: List<WifiNetworkEntry>,
        channelWidth: String
    ): WifiTelemetry = WifiTelemetry(
        availability = availability,
        hasNearbyPermission = permitted,
        connectedSsid = "—",
        bssid = "—",
        ipAddress = "—",
        ipv6Address = "—",
        gateway = "—",
        dnsServers = "—",
        subnetMask = "—",
        txLinkMbps = 0,
        rxLinkMbps = 0,
        maxLinkMbps = 0,
        frequencyMhz = 0,
        activeBand = "—",
        channel = 0,
        channelWidth = channelWidth,
        wifiStandard = "—",
        // Generation falls back to the highest standard the radio supports.
        wifiGeneration = capabilities.highestGeneration,
        securityType = "—",
        // -100 dBm is the no-signal floor (see class KDoc): the UI renders
        // Limited rows masked, so this never displays as a measurement.
        rssiDbm = NO_SIGNAL_RSSI_DBM,
        qualityFraction = 0f,
        signalLevelPercent = 0,
        supports5GhzBand = capabilities.supports5Ghz,
        supports6GhzBand = capabilities.supports6Ghz,
        supportsWifiDirect = capabilities.supportsP2p,
        supportsWpa3 = capabilities.supportsWpa3,
        deviceMacNote = DEVICE_MAC_NOTE,
        deviceMacExplanation = DEVICE_MAC_EXPLANATION,
        capabilities = capabilities.capabilityLabels,
        nearbyNetworks = nearby,
        wifiEnabled = wifiOn,
        locationEnabled = isLocationEnabled(),
        scanThrottled = synchronized(lock) { lastScanThrottled }
    )

    /**
     * W6.3 — signal bars 0–4 for the Home Network tile (Wi-Fi leg).
     * Same source as [readSnapshot] ([currentWifiInfo]); null when not
     * connected, so the tile can fall back to the mobile leg instead of
     * showing a made-up level. No callback registration needed — the
     * tile reads the cached connection info.
     */
    fun readSignalBars(): Int? {
        val info = currentWifiInfo() ?: return null
        if (!isConnected(info)) return null
        return WifiMath.signalLevel5(info.rssi)
    }

    private fun currentWifiInfo(): WifiInfo? {
        synchronized(lock) { lastWifiInfo }?.let { return it }
        // Fallback only until the callback fires: the deprecated getter
        // still works, but after the callback has fired it must not
        // resurrect state the callback already cleared (onLost).
        if (synchronized(lock) { callbackFired }) return null
        val info = runCatching { wifiManager?.connectionInfo }.getOrNull()
        if (info != null) {
            synchronized(lock) { lastWifiInfo = info }
        }
        return info
    }

    private fun currentLinkProperties(): LinkProperties? {
        synchronized(lock) { lastLinkProperties }?.let { return it }
        return null
    }

    private fun isConnected(info: WifiInfo): Boolean {
        val ssid = info.ssid?.trim().orEmpty().removeSurrounding("\"")
        val bssid = info.bssid.orEmpty()
        val looksConnected = ssid.isNotBlank() && ssid != UNKNOWN_SSID &&
            bssid.isNotBlank() && !isRedactedBssid(bssid) && info.networkId != -1
        // Once the callback has fired it is authoritative: onLost sets
        // networkAvailable false, and a stale connectionInfo must not
        // override that.
        val fired = synchronized(lock) { callbackFired }
        if (fired) return synchronized(lock) { networkAvailable } && looksConnected
        return looksConnected
    }

    private fun mapScanResult(
        result: ScanResult,
        connectedBssid: String?
    ): WifiNetworkEntry? {
        if (isRedactedBssid(result.BSSID)) return null
        val ssid = result.SSID.orEmpty()
        val frequency = result.frequency
        val security = WifiMath.parseSecurity(result.capabilities.orEmpty())
        val securityLabel = buildString {
            append(security.label)
            if (result.isPasspointNetwork()) append(" · Passpoint")
            if (security.isWps) append(" · WPS")
            if (result.is80211mcResponder()) append(" · 802.11mc")
        }
        return WifiNetworkEntry(
            id = "wifi_" + result.BSSID.replace(":", "").lowercase(),
            ssid = ssid.ifBlank { "Hidden" },
            bssid = result.BSSID,
            rssiDbm = result.level,
            channel = WifiMath.channelForFrequencyMhz(frequency),
            frequencyMhz = frequency,
            band = WifiMath.bandForFrequencyMhz(frequency),
            security = securityLabel,
            isConnected = connectedBssid != null &&
                result.BSSID.equals(connectedBssid, ignoreCase = true)
        )
    }

    private fun channelWidthForBssid(
        bssid: String?,
        results: List<ScanResult>
    ): String {
        if (bssid == null) return "—"
        val match = results.firstOrNull { it.BSSID.equals(bssid, ignoreCase = true) }
            ?: return "—"
        return WifiMath.channelWidthLabel(match.channelWidth)
    }

    private fun securityLabelFor(info: WifiInfo): String {
        val type = runCatching { info.currentSecurityType }.getOrDefault(-1)
        val label = WifiMath.securityTypeLabel(type)
        val passpoint = runCatching { info.passpointFqdn }.getOrNull() != null ||
            WifiMath.isPasspointSecurityType(type)
        val restricted = runCatching { info.isRestricted }.getOrDefault(false)
        return buildString {
            append(label)
            if (passpoint) append(" · Passpoint")
            if (restricted) append(" · Restricted")
        }
    }

    private data class Addresses(
        val ipv4: String,
        val ipv6: String,
        val subnetMask: String,
        val gateway: String,
        val dns: String
    )

    private fun addressesFrom(
        linkProperties: LinkProperties?,
        info: WifiInfo
    ): Addresses {
        if (linkProperties == null) {
            // Fallback: WifiInfo only carries the IPv4 address (little-endian int).
            val raw = runCatching { info.ipAddress }.getOrDefault(0)
            val ipv4 = if (raw != 0) WifiMath.ipv4FromWifiInfoInt(raw) else "—"
            return Addresses(ipv4, "—", "—", "—", "—")
        }
        var ipv4: String? = null
        var ipv4Prefix: Int? = null
        var ipv6Global: String? = null
        var ipv6LinkLocal: String? = null
        for (linkAddress in linkProperties.linkAddresses) {
            val address = linkAddress.address
            when (address) {
                is Inet4Address -> {
                    if (ipv4 == null) {
                        ipv4 = address.hostAddress
                        ipv4Prefix = linkAddress.prefixLength
                    }
                }
                is Inet6Address -> {
                    val host = address.hostAddress
                    if (host == null) continue
                    if (address.isLinkLocalAddress) {
                        if (ipv6LinkLocal == null) ipv6LinkLocal = host
                    } else if (!address.isLoopbackAddress) {
                        if (ipv6Global == null) ipv6Global = host
                    }
                }
            }
        }
        val subnet = ipv4Prefix?.let {
            WifiMath.subnetMaskForPrefix(it) + " (/$it)"
        } ?: "—"
        val gateway = linkProperties.routes
            .firstOrNull { it.isDefaultRoute }
            ?.gateway?.hostAddress ?: "—"
        val dnsServers = linkProperties.dnsServers
            .mapNotNull { it.hostAddress }
            .joinToString(" · ")
            .ifEmpty { "—" }
        val domain = linkProperties.domains?.takeIf { it.isNotBlank() }
        val dns = if (domain != null && dnsServers != "—") "$dnsServers · $domain" else dnsServers
        return Addresses(
            ipv4 = ipv4 ?: "—",
            ipv6 = ipv6Global ?: ipv6LinkLocal ?: "—",
            subnetMask = subnet,
            gateway = gateway,
            dns = dns
        )
    }

    private fun readCapabilities(): WifiCapabilities {
        cachedCapabilities?.let { return it }
        val wm = wifiManager
        val supports5 = runCatching { wm?.is5GHzBandSupported == true }.getOrDefault(false)
        val supports6 = runCatching { wm?.is6GHzBandSupported == true }.getOrDefault(false)
        val supportsWpa3 = runCatching { wm?.isWpa3SaeSupported == true }.getOrDefault(false)
        val supportsOwe = runCatching { wm?.isEnhancedOpenSupported == true }.getOrDefault(false)
        val supportsP2p = runCatching { wm?.isP2pSupported == true }.getOrDefault(false)
        val supportsConcurrency =
            runCatching { wm?.isStaApConcurrencySupported == true }.getOrDefault(false)
        val standardLabels = buildList {
            if (supportsStandard(ScanResult.WIFI_STANDARD_11BE)) add("Wi-Fi 7")
            if (supportsStandard(ScanResult.WIFI_STANDARD_11AX)) add(if (supports6) "Wi-Fi 6E" else "Wi-Fi 6")
            if (supportsStandard(ScanResult.WIFI_STANDARD_11AC)) add("Wi-Fi 5")
            if (supportsStandard(ScanResult.WIFI_STANDARD_11N)) add("Wi-Fi 4")
        }
        val highestGeneration = standardLabels.firstOrNull() ?: "—"
        val labels = buildList {
            if (supports5) add("5 GHz")
            if (supports6) add("6 GHz")
            if (supportsWpa3) add("WPA3")
            if (supportsOwe) add("Enhanced Open")
            if (supportsP2p) add("P2P")
            if (supportsConcurrency) add("Concurrent modes")
            if (packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)) add("Aware")
            if (packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_PASSPOINT)) add("Passpoint")
            if (packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_RTT)) add("802.11mc RTT")
            if (packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) add("Wi-Fi Direct")
        }
        val result = WifiCapabilities(
            supports5Ghz = supports5,
            supports6Ghz = supports6,
            supportsWpa3 = supportsWpa3,
            supportsEnhancedOpen = supportsOwe,
            supportsP2p = supportsP2p,
            supportsStaApConcurrency = supportsConcurrency,
            standardLabels = standardLabels,
            capabilityLabels = labels,
            highestGeneration = highestGeneration
        )
        cachedCapabilities = result
        return result
    }

    private fun supportsStandard(standard: Int): Boolean =
        runCatching { wifiManager?.isWifiStandardSupported(standard) == true }
            .getOrDefault(false)

    private fun isRedactedBssid(bssid: String?): Boolean =
        bssid.isNullOrBlank() || bssid.equals(REDACTED_BSSID, ignoreCase = true)

    companion object {
        private const val TAG = "WifiTelemetryReader"
        private const val UNKNOWN_SSID = "<unknown ssid>"
        private const val REDACTED_BSSID = "02:00:00:00:00:00"
        private const val NO_SIGNAL_RSSI_DBM = -100
        private const val DEVICE_MAC_NOTE = "Private address; Android hides the device MAC"
        private const val DEVICE_MAC_EXPLANATION =
            "Since Android 10, unprivileged apps cannot read the factory Wi-Fi " +
                "hardware MAC address. Per-network randomized MAC privacy rotates " +
                "addresses by default."
    }
}
