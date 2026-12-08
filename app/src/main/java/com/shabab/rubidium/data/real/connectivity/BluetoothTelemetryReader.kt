package com.shabab.rubidium.data.real.connectivity

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import com.shabab.rubidium.data.model.BluetoothDeviceEntry
import com.shabab.rubidium.data.model.BluetoothDeviceIconKind
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * W6.2 — real Bluetooth telemetry.
 *
 * Sources:
 * - [BluetoothAdapter] for state, name, LE feature flags and the
 *   bonded-device set. The adapter address is NEVER read (always
 *   "Hidden by Android").
 * - Profile proxies ([BluetoothAdapter.getProfileProxy]) for A2DP,
 *   HEADSET, GATT, GATT_SERVER, HEARING_AID, HID_DEVICE and LE_AUDIO
 *   (API 33+): a profile chip is shown only when its proxy connected,
 *   and a device counts as connected only when it appears in some
 *   proxy's connectedDevices. Probing is sequential on IO with a 2 s
 *   timeout per proxy; the proxy is always closed in finally, and a
 *   late onServiceConnected closes its proxy immediately instead of
 *   leaking it. Results are cached for 60 s and re-probed on ACL
 *   connect/disconnect broadcasts.
 * - BLE scan ([BluetoothLeScanner]) + classic discovery
 *   ([BluetoothAdapter.startDiscovery] with an ACTION_FOUND receiver),
 *   merged by address, 10 s per scan, one scan at a time.
 *
 * Honesty rules, all deliberate:
 * - The Bluetooth version is NOT exposed by Android: [BluetoothTelemetry.btVersion]
 *   is always "Not reported by Android" — never inferred from features.
 * - Battery % and the active codec have no public API: both stay null
 *   (no reflection, no guessing). The UI hides those rows.
 * - Device addresses never reach the model: entry ids are stable
 *   address hashes, and the UI shows no address at all.
 * - [BluetoothAdapter.isLeAudioSupported] returns an int, not a
 *   boolean: compared against [BluetoothStatusCodes.FEATURE_SUPPORTED]
 *   (10, verified against android-36), never against 0.
 * - Without BLUETOOTH_CONNECT the paired/connected lists and profile
 *   chips are empty and the permission banner shows; the static LE
 *   features still read. Without BLUETOOTH_SCAN no scan starts.
 *
 * Lifecycle: [acquire]/[release] are reference-counted. The state/ACL
 * receiver registers on 0→1 and unregisters on 1→0; a scan in progress
 * is stopped on release (leaving the screen). [changes] bumps on every
 * update so the repository flow re-emits; [readSnapshot] itself is
 * synchronous and cheap (profiles come from the cache).
 */
class BluetoothTelemetryReader(context: Context) {

    private val appContext: Context = context.applicationContext

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager?.adapter
    private val packageManager: PackageManager = appContext.packageManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var collectors = 0

    private val _changes = MutableStateFlow(0L)
    /** Bumps on every telemetry change (scan hit, probe done, state change). */
    val changes: StateFlow<Long> = _changes.asStateFlow()
    private fun bumpChanges() {
        _changes.value += 1
    }

    // LE features are static for the process; read once, lazily.
    private var cachedLeFeatures: LeFeatures? = null

    private data class LeFeatures(
        val leSupport: String,
        val le2mPhy: String,
        val codedPhy: String,
        val extendedAdvertising: String,
        val leAudioSupport: String
    )

    // Profile probe cache.
    private var profileLabels: List<String> = emptyList()
    private var connectedByProfile: Map<Int, Set<String>> = emptyMap()
    private var lastProfileProbeMillis: Long = 0L
    private var profilesInvalidated: Boolean = true
    private var profileProbeJob: Job? = null

    // Scan state. ScanHit is the reader's live cache entry: it carries
    // deviceClass and uuidHints, which BluetoothMath.ScannedBtDevice
    // (the pure merge unit) does not. The merge rule is the same as
    // BluetoothMath.mergeScanResults — newest RSSI wins, first
    // non-blank name kept, hints unioned — plus the 64-entry cap.
    private data class ScanHit(
        val address: String,
        val name: String?,
        val type: Int,
        val deviceClass: Int,
        val rssiDbm: Int,
        val lastSeenMillis: Long,
        val uuidHints: List<String>
    )

    private val scanHits = LinkedHashMap<String, ScanHit>()
    private var scanning: Boolean = false
    private var scanStopJob: Job? = null
    private var bleCallback: ScanCallback? = null
    private var discoveryReceiver: BroadcastReceiver? = null
    private var stateReceiver: BroadcastReceiver? = null

    /** SCAN + CONNECT both granted: the permission that unlocks names, lists and scans. */
    fun hasScanPermission(): Boolean =
        isGranted(Manifest.permission.BLUETOOTH_SCAN) &&
            isGranted(Manifest.permission.BLUETOOTH_CONNECT)

    private fun hasConnectPermission(): Boolean =
        isGranted(Manifest.permission.BLUETOOTH_CONNECT)

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    fun hasBluetoothHardware(): Boolean =
        adapter != null &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)

    fun isEnabled(): Boolean = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    /**
     * Register the state/ACL receiver (first collector only) and probe
     * profiles once. Safe to call repeatedly.
     */
    fun acquire() {
        val first = synchronized(lock) {
            val wasZero = collectors == 0
            collectors++
            wasZero
        }
        if (!first) return
        registerStateReceiver()
        maybeProbeProfiles()
        Log.d(TAG, "Bluetooth callbacks registered (collectors 1)")
    }

    /** Unregister everything and stop any scan when the last collector leaves. */
    fun release() {
        val last = synchronized(lock) {
            collectors = (collectors - 1).coerceAtLeast(0)
            collectors == 0
        }
        if (!last) return
        stopScan()
        profileProbeJob?.cancel()
        profileProbeJob = null
        stateReceiver?.let { receiver ->
            runCatching { appContext.unregisterReceiver(receiver) }
                .onFailure { Log.w(TAG, "unregisterReceiver(state) failed", it) }
        }
        stateReceiver = null
        Log.d(TAG, "Bluetooth callbacks unregistered (collectors 0)")
    }

    /** The full telemetry snapshot for the Lab Bluetooth module. */
    fun readSnapshot(): BluetoothTelemetry {
        val adapter = adapter
        val permitted = hasScanPermission()
        val enabled = isEnabled()
        val leFeatures = readLeFeatures()

        if (adapter == null) {
            return BluetoothTelemetry(
                availability = LabAvailability.Unsupported,
                hasScanPermission = false,
                adapterState = "—",
                btVersion = BT_VERSION_NOT_REPORTED,
                adapterName = "—",
                adapterAddressNote = ADAPTER_ADDRESS_NOTE,
                adapterAddressExplanation = ADAPTER_ADDRESS_EXPLANATION,
                leSupport = "—",
                le2mPhy = "—",
                codedPhy = "—",
                extendedAdvertising = "—",
                leAudioSupport = "—",
                supportedProfiles = emptyList(),
                connectedDevices = emptyList(),
                pairedDevices = emptyList(),
                isEnabled = false,
                isScanning = false,
                nearbyScanResults = emptyList()
            )
        }

        val availability: LabAvailability = when {
            !enabled -> LabAvailability.Limited(
                reason = "Bluetooth is off",
                explanation = "Turn Bluetooth on to see connected devices and to scan nearby."
            )
            else -> LabAvailability.Available
        }

        // Profiles re-probe in the background when stale; the snapshot
        // reads the cache so this call stays cheap and synchronous.
        // The cache is only trusted while the permission is held and
        // Bluetooth is on: after a revoke (or BT-off) the chips must
        // go empty instead of showing a stale probe.
        maybeProbeProfiles()
        val (labels, connectedByProfile) = if (permitted && enabled) {
            synchronized(lock) { profileLabels to this.connectedByProfile }
        } else {
            emptyList<String>() to emptyMap<Int, Set<String>>()
        }
        val connectedAddresses = connectedByProfile.values.flatten().toSet()
        val paired = readPairedDevices(connectedByProfile, connectedAddresses)
        val (connected, pairedOnly) = paired.partition { it.isConnected }

        return BluetoothTelemetry(
            availability = availability,
            hasScanPermission = permitted,
            adapterState = BluetoothMath.adapterStateLabel(
                runCatching { adapter.state }.getOrDefault(-1)
            ),
            btVersion = BT_VERSION_NOT_REPORTED,
            adapterName = readAdapterName(),
            adapterAddressNote = ADAPTER_ADDRESS_NOTE,
            adapterAddressExplanation = ADAPTER_ADDRESS_EXPLANATION,
            leSupport = leFeatures.leSupport,
            le2mPhy = leFeatures.le2mPhy,
            codedPhy = leFeatures.codedPhy,
            extendedAdvertising = leFeatures.extendedAdvertising,
            leAudioSupport = leFeatures.leAudioSupport,
            supportedProfiles = labels,
            connectedDevices = connected,
            pairedDevices = pairedOnly,
            isEnabled = enabled,
            isScanning = synchronized(lock) { scanning },
            nearbyScanResults = readScanEntries(connectedAddresses)
        )
    }

    /**
     * Start one 10 s scan (BLE + classic discovery). Returns false when
     * a scan is already running, Bluetooth is off, or the permission is
     * missing — one scan at a time, no queueing. Results arrive via
     * [changes]; the scan stops itself after 10 s.
     */
    fun triggerScan(): Boolean {
        val adapter = adapter ?: return false
        if (!isEnabled() || !hasScanPermission()) return false
        synchronized(lock) {
            if (scanning) return false
            scanning = true
        }
        var bleStarted = false
        var classicStarted = false
        // BLE scan.
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                recordBleHit(result)
            }

            override fun onBatchScanResults(results: List<ScanResult>) {
                for (result in results) recordBleHit(result)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "BLE scan failed: $errorCode")
                stopScan()
            }
        }
        bleStarted = runCatching {
            adapter.bluetoothLeScanner?.startScan(null, settings, callback)
                ?: throw IllegalStateException("no LE scanner")
            true
        }.onFailure { Log.w(TAG, "BLE startScan failed", it) }.getOrDefault(false)
        if (bleStarted) {
            synchronized(lock) { bleCallback = callback }
        }
        // Classic discovery.
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == BluetoothDevice.ACTION_FOUND) {
                    recordClassicHit(intent)
                }
            }
        }
        val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
        val registered = runCatching {
            ContextCompat.registerReceiver(
                appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.onFailure { Log.w(TAG, "discovery receiver registration failed", it) }
            .getOrDefault(false)
        if (registered) {
            synchronized(lock) { discoveryReceiver = receiver }
            classicStarted = runCatching { adapter.startDiscovery() }
                .onFailure { Log.w(TAG, "startDiscovery failed", it) }
                .getOrDefault(false)
            if (!classicStarted) {
                runCatching { appContext.unregisterReceiver(receiver) }
                synchronized(lock) { discoveryReceiver = null }
            }
        }
        if (!bleStarted && !classicStarted) {
            synchronized(lock) { scanning = false }
            Log.w(TAG, "scan could not start (BLE and classic both failed)")
            return false
        }
        scanStopJob = scope.launch {
            delay(SCAN_DURATION_MILLIS)
            stopScan()
            Log.d(TAG, "scan stopped after 10 s")
        }
        bumpChanges()
        Log.d(TAG, "scan started (BLE=$bleStarted classic=$classicStarted)")
        return true
    }

    /** Stop a scan in progress (idempotent; also called on release). */
    fun stopScan() {
        scanStopJob?.cancel()
        scanStopJob = null
        val wasScanning: Boolean
        val callback: ScanCallback?
        val receiver: BroadcastReceiver?
        synchronized(lock) {
            wasScanning = scanning
            scanning = false
            callback = bleCallback
            bleCallback = null
            receiver = discoveryReceiver
            discoveryReceiver = null
        }
        if (!wasScanning && callback == null && receiver == null) return
        callback?.let { cb ->
            runCatching { adapter?.bluetoothLeScanner?.stopScan(cb) }
                .onFailure { Log.w(TAG, "BLE stopScan failed", it) }
        }
        runCatching { adapter?.cancelDiscovery() }
            .onFailure { Log.w(TAG, "cancelDiscovery failed", it) }
        receiver?.let {
            runCatching { appContext.unregisterReceiver(it) }
                .onFailure { Log.w(TAG, "unregisterReceiver(discovery) failed", it) }
        }
        bumpChanges()
        Log.d(TAG, "scan stopped")
    }

    // ------------------------------------------------------------------
    // Adapter / LE features
    // ------------------------------------------------------------------

    private fun readAdapterName(): String {
        if (!hasConnectPermission()) return "Hidden until permission"
        return runCatching { adapter?.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "—"
    }

    private fun readLeFeatures(): LeFeatures {
        cachedLeFeatures?.let { return it }
        val adapter = adapter ?: return LeFeatures("—", "—", "—", "—", "—")
        val bleSupported = packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val leSupport = if (!bleSupported) {
            "Not supported"
        } else {
            val extras = listOfNotNull(
                "Multiple advertisement".takeIf {
                    runCatching { adapter.isMultipleAdvertisementSupported }.getOrDefault(false)
                },
                "Offloaded filtering".takeIf {
                    runCatching { adapter.isOffloadedFilteringSupported }.getOrDefault(false)
                },
                "Offloaded batching".takeIf {
                    runCatching { adapter.isOffloadedScanBatchingSupported }.getOrDefault(false)
                }
            )
            if (extras.isEmpty()) "Supported" else "Supported (${extras.joinToString(" · ")})"
        }
        val le2m = yesNo(runCatching { adapter.isLe2MPhySupported }.getOrDefault(false))
        val coded = yesNo(runCatching { adapter.isLeCodedPhySupported }.getOrDefault(false))
        val extended = if (runCatching { adapter.isLeExtendedAdvertisingSupported }.getOrDefault(false)) {
            val max = runCatching { adapter.leMaximumAdvertisingDataLength }.getOrNull()
            val periodic = if (runCatching { adapter.isLePeriodicAdvertisingSupported }.getOrDefault(false)) {
                " · Periodic advertising"
            } else {
                ""
            }
            "Supported (${max ?: "?"} bytes max$periodic)"
        } else {
            "Not supported"
        }
        val leAudio = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val audio = runCatching { adapter.isLeAudioSupported }.getOrDefault(-1)
            val broadcast = runCatching { adapter.isLeAudioBroadcastSourceSupported }.getOrDefault(-1)
            when {
                audio == BluetoothStatusCodes.FEATURE_SUPPORTED ->
                    "Supported" + if (broadcast == BluetoothStatusCodes.FEATURE_SUPPORTED) {
                        " · Broadcast source"
                    } else {
                        ""
                    }
                else -> "Not supported"
            }
        } else {
            "Not supported (Android 13+)"
        }
        val result = LeFeatures(leSupport, le2m, coded, extended, leAudio)
        cachedLeFeatures = result
        return result
    }

    private fun yesNo(supported: Boolean): String =
        if (supported) "Supported" else "Not supported"

    // ------------------------------------------------------------------
    // Paired + connected devices
    // ------------------------------------------------------------------

    private fun readPairedDevices(
        connectedByProfile: Map<Int, Set<String>>,
        connectedAddresses: Set<String>
    ): List<BluetoothDeviceEntry> {
        if (!hasConnectPermission()) return emptyList()
        val bonded = runCatching { adapter?.bondedDevices }.getOrNull().orEmpty()
        return bonded.mapNotNull { device ->
            mapBondedDevice(device, connectedByProfile, connectedAddresses)
        }
            .sortedWith(
                compareByDescending<BluetoothDeviceEntry> { it.isConnected }
                    .thenBy { it.name.lowercase() }
            )
    }

    private fun mapBondedDevice(
        device: BluetoothDevice,
        connectedByProfile: Map<Int, Set<String>>,
        connectedAddresses: Set<String>
    ): BluetoothDeviceEntry? {
        val address = runCatching { device.address }.getOrNull() ?: return null
        val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Unnamed"
        val isConnected = address in connectedAddresses
        val profiles = buildList {
            // Proxy profiles first (only for connected devices), then UUID hints.
            if (isConnected) {
                for ((profile, addresses) in connectedByProfile) {
                    if (address in addresses) add(BluetoothMath.profileLabel(profile))
                }
            }
            addAll(uuidHints(device.uuids))
        }.distinct()
        return BluetoothDeviceEntry(
            id = entryId(address),
            name = name,
            iconKind = BluetoothMath.iconKindForDeviceClass(
                runCatching { device.bluetoothClass?.deviceClass }.getOrNull() ?: 0
            ),
            profiles = profiles,
            batteryPercent = null, // No public API — never guessed.
            rssiDbm = null, // Paired devices have no live RSSI without a scan.
            activeCodec = null, // BluetoothA2dp codec status is a hidden API.
            isConnected = isConnected,
            deviceType = BluetoothMath.deviceTypeLabel(
                runCatching { device.type }.getOrDefault(0)
            )
        )
    }

    /** Short-form (16-bit) profile hints from cached UUIDs, e.g. 0x110B → A2DP. */
    private fun uuidHints(uuids: Array<ParcelUuid>?): List<String> {
        if (uuids.isNullOrEmpty()) return emptyList()
        return uuids.mapNotNull { parcelUuid ->
            val text = parcelUuid.uuid.toString()
            if (text.length < 8) return@mapNotNull null
            val shortForm = text.substring(4, 8).toIntOrNull(16) ?: return@mapNotNull null
            BluetoothMath.profileHintForUuidShortForm(shortForm)
        }.distinct()
    }

    // ------------------------------------------------------------------
    // Profile probing
    // ------------------------------------------------------------------

    private fun maybeProbeProfiles() {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (profileProbeJob?.isActive == true) return
            if (!profilesInvalidated &&
                now - lastProfileProbeMillis < PROFILE_CACHE_TTL_MILLIS
            ) {
                return
            }
        }
        profileProbeJob = scope.launch { probeProfiles() }
    }

    private suspend fun probeProfiles() {
        val adapter = adapter ?: return
        if (!adapter.isEnabled || !hasConnectPermission()) {
            synchronized(lock) {
                profileLabels = emptyList()
                connectedByProfile = emptyMap()
                profilesInvalidated = false
            }
            return
        }
        val labels = mutableListOf<String>()
        val connected = mutableMapOf<Int, Set<String>>()
        for (profile in profilesToProbe()) {
            val addresses = probeOneProfile(adapter, profile) ?: continue
            labels.add(BluetoothMath.profileLabel(profile))
            connected[profile] = addresses
        }
        synchronized(lock) {
            profileLabels = labels
            connectedByProfile = connected
            lastProfileProbeMillis = System.currentTimeMillis()
            profilesInvalidated = false
        }
        bumpChanges()
        Log.d(TAG, "profile probe done: $labels, ${connected.values.sumOf { it.size }} connected")
    }

    private fun profilesToProbe(): List<Int> = buildList {
        add(BluetoothProfile.A2DP)
        add(BluetoothProfile.HEADSET)
        add(BluetoothProfile.GATT)
        add(BluetoothProfile.GATT_SERVER)
        add(BluetoothProfile.HEARING_AID)
        add(BluetoothProfile.HID_DEVICE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(BluetoothProfile.LE_AUDIO)
        }
    }

    /**
     * One profile proxy: 2 s timeout, proxy always closed in finally.
     * A late onServiceConnected (after the timeout) closes its proxy
     * immediately instead of leaking it.
     */
    private suspend fun probeOneProfile(
        adapter: BluetoothAdapter,
        profile: Int
    ): Set<String>? {
        val lock = Any()
        var probeDone = false
        var proxyRef: BluetoothProfile? = null
        val deferred = CompletableDeferred<BluetoothProfile?>()
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                synchronized(lock) {
                    if (probeDone) {
                        // Late arrival after the timeout: close it at once.
                        runCatching { adapter.closeProfileProxy(profile, proxy) }
                        return
                    }
                    proxyRef = proxy
                    deferred.complete(proxy)
                }
            }

            override fun onServiceDisconnected(profile: Int) {
                // The proxy is closed in finally; nothing to do here.
            }
        }
        val started = runCatching { adapter.getProfileProxy(appContext, listener, profile) }
            .getOrDefault(false)
        if (!started) return null
        val proxy = try {
            withTimeoutOrNull(PROFILE_PROXY_TIMEOUT_MILLIS) { deferred.await() }
        } catch (e: Exception) {
            Log.w(TAG, "profile $profile probe failed", e)
            null
        }
        return try {
            if (proxy == null) return null
            runCatching { proxy.connectedDevices }.getOrNull()
                ?.mapNotNull { runCatching { it.address }.getOrNull() }
                ?.toSet()
        } finally {
            synchronized(lock) { probeDone = true }
            proxyRef?.let { ref ->
                runCatching { adapter.closeProfileProxy(profile, ref) }
                    .onFailure { Log.w(TAG, "closeProfileProxy($profile) failed", it) }
            }
        }
    }

    // ------------------------------------------------------------------
    // Scan results
    // ------------------------------------------------------------------

    private fun recordBleHit(result: ScanResult) {
        val device = result.device ?: return
        val address = runCatching { device.address }.getOrNull() ?: return
        val name = runCatching { device.name }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        val uuidHints = uuidHints(
            result.scanRecord?.serviceUuids?.toTypedArray()
        )
        recordHit(
            address = address,
            name = name,
            type = runCatching { device.type }.getOrDefault(0),
            deviceClass = runCatching { device.bluetoothClass?.deviceClass }.getOrNull() ?: 0,
            rssiDbm = result.rssi,
            uuidHints = uuidHints
        )
    }

    private fun recordClassicHit(intent: Intent) {
        @Suppress("DEPRECATION")
        val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            ?: return
        val address = runCatching { device.address }.getOrNull() ?: return
        val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
        val rssi = intent.getIntExtra(BluetoothDevice.EXTRA_RSSI, Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE } ?: return
        recordHit(
            address = address,
            name = name,
            type = runCatching { device.type }.getOrDefault(0),
            deviceClass = runCatching { device.bluetoothClass?.deviceClass }.getOrNull() ?: 0,
            rssiDbm = rssi,
            uuidHints = uuidHints(runCatching { device.uuids }.getOrNull())
        )
    }

    /**
     * Merge one hit into the scan cache: same address keeps the newest
     * RSSI, the first non-blank name, and the union of UUID hints. The
     * cache is capped at 64 entries: a new address whose RSSI is no
     * stronger than the weakest cached entry is dropped outright, so
     * the cache can never grow past the cap in a dense environment.
     */
    private fun recordHit(
        address: String,
        name: String?,
        type: Int,
        deviceClass: Int,
        rssiDbm: Int,
        uuidHints: List<String>
    ) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val previous = scanHits[address]
            if (previous == null && scanHits.size >= MAX_SCAN_RESULTS) {
                val weakest = scanHits.minByOrNull { it.value.rssiDbm }
                if (weakest == null || rssiDbm <= weakest.value.rssiDbm) {
                    return
                }
                scanHits.remove(weakest.key)
            }
            scanHits[address] = ScanHit(
                address = address,
                name = name ?: previous?.name,
                type = type,
                deviceClass = deviceClass,
                rssiDbm = rssiDbm,
                lastSeenMillis = now,
                uuidHints = (previous?.uuidHints.orEmpty() + uuidHints).distinct()
            )
        }
        bumpChanges()
    }

    private fun readScanEntries(connectedAddresses: Set<String>): List<BluetoothDeviceEntry> {
        val hits = synchronized(lock) { scanHits.values.toList() }
        return hits.sortedByDescending { it.rssiDbm }.map { hit ->
            BluetoothDeviceEntry(
                id = entryId(hit.address),
                name = hit.name ?: "Unnamed",
                iconKind = BluetoothMath.iconKindForDeviceClass(hit.deviceClass),
                profiles = hit.uuidHints,
                batteryPercent = null,
                rssiDbm = hit.rssiDbm,
                activeCodec = null,
                isConnected = hit.address in connectedAddresses,
                deviceType = BluetoothMath.deviceTypeLabel(hit.type)
            )
        }
    }

    // ------------------------------------------------------------------
    // State receiver
    // ------------------------------------------------------------------

    private fun registerStateReceiver() {
        if (stateReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(
                            BluetoothAdapter.EXTRA_STATE, -1
                        )
                        if (state == BluetoothAdapter.STATE_ON) {
                            synchronized(lock) { profilesInvalidated = true }
                            maybeProbeProfiles()
                        } else if (state == BluetoothAdapter.STATE_OFF) {
                            synchronized(lock) {
                                profileLabels = emptyList()
                                connectedByProfile = emptyMap()
                                profilesInvalidated = true
                            }
                        }
                        bumpChanges()
                    }
                    BluetoothDevice.ACTION_ACL_CONNECTED,
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        // A device (dis)connected: re-probe profiles so the
                        // chips and the connected flags follow.
                        synchronized(lock) { profilesInvalidated = true }
                        maybeProbeProfiles()
                        bumpChanges()
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
            stateReceiver = receiver
        }.onFailure { Log.w(TAG, "state receiver registration failed", it) }
    }

    /**
     * Stable entry id that never contains the raw MAC address: the
     * address stays inside the reader (for merging and connected
     * matching) and never reaches the model, the UI or reports.
     */
    private fun entryId(address: String): String =
        "bt_" + (address.hashCode() and 0x7fffffff).toString(16)

    companion object {
        private const val TAG = "BluetoothTelemetryReader"
        private const val SCAN_DURATION_MILLIS = 10_000L
        private const val PROFILE_PROXY_TIMEOUT_MILLIS = 2_000L
        private const val PROFILE_CACHE_TTL_MILLIS = 60_000L
        private const val MAX_SCAN_RESULTS = 64
        private const val BT_VERSION_NOT_REPORTED = "Not reported by Android"
        private const val ADAPTER_ADDRESS_NOTE = "Hidden by Android"
        private const val ADAPTER_ADDRESS_EXPLANATION =
            "Android returns a placeholder address (02:00:00:00:00:00) to apps " +
                "without privileged hardware identifiers to prevent cross-app tracking."
    }
}
