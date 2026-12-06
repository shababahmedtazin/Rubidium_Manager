package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.real.connectivity.ConnectivityTestCriteria
import com.shabab.rubidium.data.real.connectivity.InternetCheck
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.maskLabSensitiveValue
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.HttpURLConnection

private const val BT_DISCOVERY_DURATION_SEC = 10

internal fun Context.hasAllPermissions(permissions: Array<String>): Boolean {
    return permissions.all { perm ->
        ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
    }
}

internal fun Context.openAppPermissionSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null)
    )
    runCatching { startActivity(intent) }
}

@Composable
internal fun ConnectivityPermissionExplainerPanel(
    permissionLabel: String,
    title: String,
    reason: String,
    grantButtonLabel: String,
    icon: ImageVector,
    permissionDeniedOnce: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    testTagPrefix: String
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Panel(testTag = "${testTagPrefix}_permission_explainer") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            SignalDot(color = colors.hardwareHue)
            Text(
                text = "Permission required · $permissionLabel",
                style = typography.label,
                color = colors.muted
            )
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = title,
            style = typography.title,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = reason,
            style = typography.body,
            color = colors.muted
        )
        if (permissionDeniedOnce) {
            Spacer(Modifier.height(spacing.sm))
            LabPill(
                text = "Needs access · Allow in Settings or Skip",
                hue = colors.well,
                testTag = "${testTagPrefix}_permission_denied_pill"
            )
        }
        Spacer(Modifier.height(spacing.gap))
        InkButton(
            text = grantButtonLabel,
            testTag = "${testTagPrefix}_allow_perm_btn",
            variant = InkButtonVariant.INK,
            icon = icon,
            onClick = {
                triggerHaptic(false)
                onRequestPermission()
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (permissionDeniedOnce) {
            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = "Open app settings",
                testTag = "${testTagPrefix}_open_settings_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Settings,
                onClick = {
                    triggerHaptic(false)
                    onOpenSettings()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

internal data class WifiTestSnapshot(
    val hasWifiFeature: Boolean = true,
    val wifiEnabled: Boolean = false,
    val scanCount: Int = 0,
    val connected: Boolean = false,
    val ssid: String? = null,
    val rssiDbm: Int? = null,
    val internetChecking: Boolean = false,
    val internetReachable: Boolean = false,
    val latencyMs: Int? = null,
    val internetNote: String = "Not checked yet"
)

private fun wifiScanPermissions(): Array<String> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.NEARBY_WIFI_DEVICES,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}

private fun sanitizeSsid(raw: String?): String? {
    val trimmed = raw?.trim()?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.equals("<unknown ssid>", ignoreCase = true) || trimmed == "0x") return null
    return trimmed
}

private fun findActiveWifiNetwork(cm: ConnectivityManager?): Network? {
    if (cm == null) return null
    val active = runCatching { cm.activeNetwork }.getOrNull()
    val activeCaps = active?.let { runCatching { cm.getNetworkCapabilities(it) }.getOrNull() }
    if (activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
        return active
    }
    @Suppress("DEPRECATION")
    return runCatching {
        cm.allNetworks.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }.getOrNull()
}

/**
 * W6.6 — Wi-Fi internet check, bound to the Wi-Fi network. Shared
 * [InternetCheck]: three generate_204 endpoints, 3 s timeouts, 204 only.
 */
private suspend fun checkWifiHttpLatency(
    cm: ConnectivityManager?,
    network: Network?
): Pair<Boolean, Int?> {
    val targetNetwork = network ?: findActiveWifiNetwork(cm) ?: return (false to null)
    return InternetCheck.check { url -> targetNetwork.openConnection(url) as? HttpURLConnection }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.WifiModuleTest(
    snapshotOverride: WifiTestSnapshot? = null,
    initialPermissionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val requiredPerms = remember { wifiScanPermissions() }
    var hasScanPermission by remember {
        mutableStateOf(initialPermissionOverride ?: context.hasAllPermissions(requiredPerms))
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var ssidRevealed by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } || context.hasAllPermissions(requiredPerms)
        hasScanPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val wifiManager = remember(context) {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    }
    val connectivityManager = remember(context) {
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }
    val hasWifiFeature = remember(context, wifiManager, snapshotOverride) {
        snapshotOverride?.hasWifiFeature
            ?: if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                true
            } else {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI) || wifiManager != null
            }
    }

    var state by remember { mutableStateOf(snapshotOverride ?: WifiTestSnapshot(hasWifiFeature = hasWifiFeature)) }
    var activeWifiNetwork by remember { mutableStateOf<Network?>(null) }
    var callbackWifiInfo by remember { mutableStateOf<WifiInfo?>(null) }

    @SuppressLint("MissingPermission")
    fun readWifiSnapshot(previous: WifiTestSnapshot): WifiTestSnapshot {
        if (snapshotOverride != null) return snapshotOverride
        val enabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
        val scanResults = if (hasScanPermission && enabled) {
            runCatching { wifiManager?.scanResults?.size ?: 0 }.getOrDefault(0)
        } else {
            0
        }
        val wifiNet = findActiveWifiNetwork(connectivityManager)
        activeWifiNetwork = wifiNet
        @Suppress("DEPRECATION")
        val legacyInfo = runCatching { wifiManager?.connectionInfo }.getOrNull()
        val effectiveInfo = callbackWifiInfo ?: legacyInfo
        val netConnected = wifiNet != null && enabled
        val infoConnected = netConnected || (enabled && (effectiveInfo?.networkId ?: -1) != -1 && (effectiveInfo?.rssi ?: -127) > -120)
        val rawSsid = if (hasScanPermission) sanitizeSsid(effectiveInfo?.ssid) else null
        val rssi = effectiveInfo?.rssi?.takeIf { it > -120 && it < 0 }
        return previous.copy(
            hasWifiFeature = hasWifiFeature,
            wifiEnabled = enabled,
            scanCount = scanResults,
            connected = infoConnected,
            ssid = rawSsid ?: previous.ssid.takeIf { infoConnected },
            rssiDbm = rssi ?: previous.rssiDbm.takeIf { infoConnected }
        )
    }

    fun triggerScanAndConnectivityCheck() {
        if (snapshotOverride != null) return
        state = readWifiSnapshot(state)
        if (state.wifiEnabled && hasScanPermission) {
            runCatching {
                @Suppress("DEPRECATION")
                wifiManager?.startScan()
            }
        }
        if (state.connected) {
            state = state.copy(internetChecking = true, internetNote = "Checking HTTP reachability…")
            scope.launch {
                val (ok, latency) = checkWifiHttpLatency(connectivityManager, activeWifiNetwork)
                state = state.copy(
                    internetChecking = false,
                    internetReachable = ok,
                    latencyMs = latency,
                    internetNote = if (ok) {
                        "HTTP 204 reachable · ${latency ?: 0} ms"
                    } else {
                        // W6.6 — prompt's failure wording.
                        "Connected but no internet"
                    }
                )
            }
        } else {
            state = state.copy(
                internetChecking = false,
                internetReachable = false,
                latencyMs = null,
                internetNote = if (state.wifiEnabled) "Connect to Wi-Fi first" else "Turn Wi-Fi on first"
            )
        }
    }

    DisposableEffect(lifecycleOwner, hasScanPermission, snapshotOverride) {
        if (snapshotOverride != null) {
            return@DisposableEffect onDispose {}
        }
        state = readWifiSnapshot(state)
        triggerScanAndConnectivityCheck()

        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val prevConnected = state.connected
                state = readWifiSnapshot(state)
                if (!prevConnected && state.connected) {
                    triggerScanAndConnectivityCheck()
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val cmCallback = if (connectivityManager != null) {
            val cb = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    activeWifiNetwork = network
                    callbackWifiInfo = caps.transportInfo as? WifiInfo
                    state = readWifiSnapshot(state)
                }

                override fun onAvailable(network: Network) {
                    activeWifiNetwork = network
                    state = readWifiSnapshot(state)
                    triggerScanAndConnectivityCheck()
                }

                override fun onLost(network: Network) {
                    if (activeWifiNetwork == network) {
                        activeWifiNetwork = null
                        callbackWifiInfo = null
                        state = readWifiSnapshot(state).copy(
                            connected = false,
                            internetReachable = false,
                            latencyMs = null,
                            internetNote = "Wi-Fi disconnected"
                        )
                    }
                }
            }
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            runCatching { connectivityManager.registerNetworkCallback(request, cb) }
            cb
        } else {
            null
        }

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && initialPermissionOverride == null) {
                hasScanPermission = context.hasAllPermissions(requiredPerms)
                triggerScanAndConnectivityCheck()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(receiver) }
            if (cmCallback != null) {
                runCatching { connectivityManager?.unregisterNetworkCallback(cmCallback) }
            }
        }
    }

    val effective = snapshotOverride ?: state
    if (!effective.hasWifiFeature) {
        SensorUnsupportedBody(sensorName = "Wi-Fi", testId = "wifi_module")
        return
    }

    // W6.6 — Pass needs all four (see ConnectivityTestCriteria):
    // Wi-Fi on, ≥1 network found, connected with RSSI ≥ −85 dBm,
    // and the 204 latency check OK.
    val wifiPassReady = ConnectivityTestCriteria.wifiTestPasses(
        wifiEnabled = effective.wifiEnabled,
        networksFound = effective.scanCount,
        connected = effective.connected,
        rssiDbm = effective.rssiDbm,
        internetReachable = effective.internetReachable
    )
    LaunchedEffect(
        effective.wifiEnabled,
        effective.scanCount,
        effective.connected,
        effective.rssiDbm,
        effective.internetReachable,
        effective.latencyMs
    ) {
        if (wifiPassReady) {
            suggestPass(
                note = "Wi-Fi connected & HTTP reachable (${effective.latencyMs ?: 0} ms)",
                measuredValues = buildMap {
                    put("networksFound", effective.scanCount.toString())
                    effective.rssiDbm?.let { put("rssi", "$it dBm") }
                    effective.latencyMs?.let { put("latencyMs", "$it ms") }
                }
            )
        }
    }

    val displayedNetworkName = when {
        !effective.connected -> "Not connected"
        effective.ssid.isNullOrBlank() -> "Hidden / unavailable"
        ssidRevealed -> effective.ssid
        else -> maskLabSensitiveValue(effective.ssid)
    }

    val steps = listOf(
        SensorChecklistStep(
            id = "wifi_on",
            label = "Wi-Fi on",
            detail = if (effective.wifiEnabled) "Wi-Fi radio enabled" else "Turn Wi-Fi on in settings",
            confirmed = effective.wifiEnabled
        ),
        SensorChecklistStep(
            id = "networks_found",
            label = "Networks found",
            detail = if (!hasScanPermission) {
                "Grant scan permission to count nearby access points"
            } else {
                "${effective.scanCount} network(s) in scan list"
            },
            confirmed = effective.scanCount > 0
        ),
        SensorChecklistStep(
            id = "connected",
            label = "Connected (RSSI ≥ −85 dBm)",
            detail = if (effective.connected) {
                val rssiText = effective.rssiDbm?.let { "$it dBm" } ?: "— dBm"
                val weak = effective.rssiDbm?.let { it < ConnectivityTestCriteria.MIN_WIFI_RSSI_DBM } == true
                "$displayedNetworkName · $rssiText" + if (weak) " — too weak, move closer" else ""
            } else {
                "Not connected to an access point"
            },
            confirmed = effective.connected &&
                (effective.rssiDbm ?: Int.MIN_VALUE) >= ConnectivityTestCriteria.MIN_WIFI_RSSI_DBM
        ),
        SensorChecklistStep(
            id = "internet",
            label = "Internet reachable",
            detail = effective.internetNote,
            confirmed = effective.internetReachable
        )
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("wifi_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasScanPermission) {
            item(key = "wifi_perm_explainer") {
                ConnectivityPermissionExplainerPanel(
                    permissionLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        "Nearby Wi-Fi & Location"
                    } else {
                        "Location"
                    },
                    title = "Allow Wi-Fi scan access",
                    reason = "Android requires Nearby Wi-Fi / Location permission to read nearby scan counts and identify the active SSID during this check. Coordinates are never read or uploaded.",
                    grantButtonLabel = "Allow scan access",
                    icon = Icons.Rounded.Security,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = { permLauncher.launch(requiredPerms) },
                    onOpenSettings = { context.openAppPermissionSettings() },
                    testTagPrefix = "wifi_test"
                )
            }
        }

        item(key = "wifi_live_panel") {
            Panel(testTag = "wifi_test_live_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.Wifi,
                            shape = RubidiumShape.COOKIE_9,
                            hue = if (effective.connected && effective.internetReachable) {
                                colors.cleanHue
                            } else {
                                colors.hardwareHue
                            },
                            size = sizes.shapeTileLarge,
                            contentDescription = "Wi-Fi module"
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = "Signal & latency",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = effective.rssiDbm?.let { "$it dBm" } ?: "—",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("wifi_test_rssi_numeral")
                            )
                            Text(
                                text = if (effective.latencyMs != null) {
                                    "HTTP ${effective.latencyMs} ms · ${effective.scanCount} scan(s)"
                                } else {
                                    "${effective.scanCount} AP(s) in scan list"
                                },
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier.testTag("wifi_test_latency_label")
                            )
                        }
                    }
                    LabPill(
                        text = if (!effective.wifiEnabled) {
                            "Off"
                        } else if (effective.internetReachable) {
                            "Online"
                        } else if (effective.connected) {
                            "Connected"
                        } else {
                            "On"
                        },
                        hue = if (effective.internetReachable) colors.cleanHue else colors.well,
                        testTag = "wifi_test_status_pill"
                    )
                }

                Spacer(Modifier.height(spacing.md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Connected network (masked)",
                            style = typography.label,
                            color = colors.muted
                        )
                        Text(
                            text = displayedNetworkName,
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("wifi_test_ssid_value")
                        )
                    }
                    if (effective.connected && !effective.ssid.isNullOrBlank()) {
                        IconButton(
                            onClick = {
                                triggerHaptic(false)
                                ssidRevealed = !ssidRevealed
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("wifi_test_ssid_eye_toggle")
                        ) {
                            Icon(
                                imageVector = if (ssidRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (ssidRevealed) "Hide Wi-Fi name" else "Reveal Wi-Fi name",
                                tint = colors.ink,
                                modifier = Modifier.size(sizes.iconSm)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(spacing.md))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Open Wi-Fi settings",
                        testTag = "wifi_test_open_wifi_settings_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Settings,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                        }
                    )
                    InkButton(
                        text = if (effective.internetChecking) "Checking…" else "Rescan & check HTTP",
                        testTag = "wifi_test_rescan_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Refresh,
                        compact = true,
                        enabled = !effective.internetChecking,
                        onClick = {
                            triggerHaptic(false)
                            triggerScanAndConnectivityCheck()
                        }
                    )
                }
            }
        }

        item(key = "wifi_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "wifi_test"
            )
        }
    }
}

internal data class BtDiscoveredDevice(
    val address: String,
    val name: String,
    val rssiDbm: Int? = null
)

internal data class BtTestSnapshot(
    val adapterPresent: Boolean = true,
    val enabled: Boolean = false,
    val isScanning: Boolean = false,
    val scanSecondsRemaining: Int = 0,
    val discoveredDevices: List<BtDiscoveredDevice> = emptyList(),
    val pairedCount: Int = 0,
    val connectedCount: Int = 0
)

private fun bluetoothRuntimePermissions(): Array<String> = arrayOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.BluetoothModuleTest(
    snapshotOverride: BtTestSnapshot? = null,
    initialPermissionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val requiredPerms = remember { bluetoothRuntimePermissions() }
    var hasBtPermission by remember {
        mutableStateOf(initialPermissionOverride ?: context.hasAllPermissions(requiredPerms))
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } || context.hasAllPermissions(requiredPerms)
        hasBtPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val btManager = remember(context) {
        context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    }
    val btAdapter = remember(btManager) { btManager?.adapter }
    val adapterPresent = snapshotOverride?.adapterPresent ?: (btAdapter != null)

    var state by remember { mutableStateOf(snapshotOverride ?: BtTestSnapshot(adapterPresent = adapterPresent)) }
    var activeScanCallback by remember { mutableStateOf<ScanCallback?>(null) }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        state = state.copy(enabled = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false))
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedAndConnected(previous: BtTestSnapshot): BtTestSnapshot {
        if (snapshotOverride != null) return snapshotOverride
        val enabled = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false)
        if (!hasBtPermission || !enabled || btAdapter == null) {
            return previous.copy(
                adapterPresent = adapterPresent,
                enabled = enabled,
                pairedCount = 0,
                connectedCount = 0
            )
        }
        val paired = runCatching { btAdapter.bondedDevices?.size ?: 0 }.getOrDefault(0)
        val gattConnected = runCatching {
            btManager?.getConnectedDevices(BluetoothProfile.GATT)?.size ?: 0
        }.getOrDefault(0)
        val audioConnected = runCatching {
            var cnt = 0
            if (btAdapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED) cnt++
            if (btAdapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED) cnt++
            cnt
        }.getOrDefault(0)
        return previous.copy(
            adapterPresent = true,
            enabled = true,
            pairedCount = paired,
            connectedCount = maxOf(gattConnected, audioConnected)
        )
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        if (snapshotOverride != null) return
        if (hasBtPermission) {
            runCatching { btAdapter?.cancelDiscovery() }
            activeScanCallback?.let { cb ->
                runCatching { btAdapter?.bluetoothLeScanner?.stopScan(cb) }
            }
        }
        activeScanCallback = null
        state = state.copy(isScanning = false, scanSecondsRemaining = 0)
    }

    @SuppressLint("MissingPermission")
    fun start10sDiscovery() {
        if (snapshotOverride != null || !hasBtPermission || btAdapter == null || !btAdapter.isEnabled) return
        stopDiscovery()
        state = state.copy(
            isScanning = true,
            scanSecondsRemaining = BT_DISCOVERY_DURATION_SEC
        )
        runCatching { btAdapter.startDiscovery() }
        val leCb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val dev = result?.device ?: return
                val addr = dev.address ?: return
                val name = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "BLE device"
                val existing = state.discoveredDevices
                if (existing.none { it.address == addr }) {
                    state = state.copy(
                        discoveredDevices = (existing + BtDiscoveredDevice(addr, name, result.rssi)).take(20)
                    )
                }
            }
        }
        activeScanCallback = leCb
        runCatching { btAdapter.bluetoothLeScanner?.startScan(leCb) }
    }

    LaunchedEffect(state.isScanning) {
        if (snapshotOverride == null && state.isScanning) {
            var remaining = BT_DISCOVERY_DURATION_SEC
            while (remaining > 0 && state.isScanning) {
                state = state.copy(scanSecondsRemaining = remaining)
                delay(1_000L)
                remaining -= 1
            }
            if (state.isScanning) {
                stopDiscovery()
            }
        }
    }

    DisposableEffect(lifecycleOwner, hasBtPermission, btAdapter, snapshotOverride) {
        if (snapshotOverride != null) {
            return@DisposableEffect onDispose {}
        }
        state = refreshPairedAndConnected(state)
        if (hasBtPermission && state.enabled && state.discoveredDevices.isEmpty() && !state.isScanning) {
            start10sDiscovery()
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            @SuppressLint("MissingPermission")
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                when (intent.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED,
                    BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> {
                        state = refreshPairedAndConnected(state)
                    }
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        } ?: return
                        val addr = device.address ?: return
                        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                            .toInt()
                            .takeIf { it > -120 && it < 0 }
                        val devName = if (hasBtPermission) {
                            runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                        } else {
                            null
                        } ?: "Bluetooth device"
                        val existing = state.discoveredDevices
                        if (existing.none { it.address == addr }) {
                            state = state.copy(
                                discoveredDevices = (existing + BtDiscoveredDevice(addr, devName, rssi)).take(20)
                            )
                        }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (initialPermissionOverride == null) {
                        hasBtPermission = context.hasAllPermissions(requiredPerms)
                    }
                    state = refreshPairedAndConnected(state)
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stopDiscovery()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(receiver) }
            stopDiscovery()
        }
    }

    val effective = snapshotOverride ?: state
    if (!effective.adapterPresent) {
        SensorUnsupportedBody(sensorName = "Bluetooth", testId = "bluetooth_module")
        return
    }

    LaunchedEffect(
        effective.adapterPresent,
        effective.enabled,
        effective.discoveredDevices.size,
        effective.pairedCount,
        effective.connectedCount
    ) {
        // W6.6 — Pass when enabled AND (≥1 discovered OR ≥1 bonded).
        // Connected devices count too (a connected device is bonded).
        if (effective.adapterPresent &&
            effective.enabled &&
            (effective.discoveredDevices.isNotEmpty() || effective.pairedCount > 0 || effective.connectedCount > 0)
        ) {
            suggestPass(
                note = "Bluetooth ready · ${effective.discoveredDevices.size} discovered, ${effective.connectedCount} connected",
                measuredValues = mapOf(
                    "discovered" to effective.discoveredDevices.size.toString(),
                    "paired" to effective.pairedCount.toString(),
                    "connected" to effective.connectedCount.toString()
                )
            )
        }
    }

    val steps = listOf(
        SensorChecklistStep(
            id = "adapter",
            label = "Adapter present",
            detail = "Bluetooth radio controller detected",
            confirmed = effective.adapterPresent
        ),
        SensorChecklistStep(
            id = "enabled",
            label = "Enabled",
            detail = if (effective.enabled) "Bluetooth is ON" else "Bluetooth is OFF — tap Turn on",
            confirmed = effective.enabled
        ),
        SensorChecklistStep(
            id = "discovery",
            label = "Discovery (10-second scan)",
            detail = if (effective.isScanning) {
                "Scanning… ${effective.scanSecondsRemaining}s left (${effective.discoveredDevices.size} found)"
            } else {
                "${effective.discoveredDevices.size} device(s) found"
            },
            confirmed = effective.discoveredDevices.isNotEmpty()
        ),
        SensorChecklistStep(
            id = "paired",
            label = "Paired or connected devices",
            detail = "${effective.pairedCount} paired · ${effective.connectedCount} connected",
            confirmed = (effective.pairedCount + effective.connectedCount) > 0
        )
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("bt_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasBtPermission) {
            item(key = "bt_perm_explainer") {
                ConnectivityPermissionExplainerPanel(
                    permissionLabel = "Nearby devices",
                    title = "Allow Nearby devices access",
                    reason = "Rubidium needs BLUETOOTH_SCAN and BLUETOOTH_CONNECT to turn on the radio, run a 10-second nearby scan, and count paired/connected accessories.",
                    grantButtonLabel = "Allow nearby devices",
                    icon = Icons.Rounded.Bluetooth,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = { permLauncher.launch(requiredPerms) },
                    onOpenSettings = { context.openAppPermissionSettings() },
                    testTagPrefix = "bt_test"
                )
            }
        }

        item(key = "bt_live_panel") {
            Panel(testTag = "bt_test_live_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.Bluetooth,
                            shape = RubidiumShape.FLOWER,
                            hue = if (effective.enabled) colors.hardwareHue else colors.well,
                            size = sizes.shapeTileLarge,
                            contentDescription = "Bluetooth module"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "Nearby & paired",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = "${effective.discoveredDevices.size} found",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("bt_test_discovered_count")
                            )
                            Text(
                                text = "${effective.pairedCount} paired · ${effective.connectedCount} connected",
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier.testTag("bt_test_paired_summary")
                            )
                        }
                    }
                    LabPill(
                        text = when {
                            effective.isScanning -> "Scan ${effective.scanSecondsRemaining}s"
                            effective.enabled -> "On"
                            else -> "Off"
                        },
                        hue = if (effective.enabled) colors.cleanHue else colors.well,
                        testTag = "bt_test_state_pill"
                    )
                }

                Spacer(Modifier.height(spacing.md))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    if (!effective.enabled) {
                        InkButton(
                            text = "Turn on",
                            testTag = "bt_test_turn_on_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.Bluetooth,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                runCatching {
                                    enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                }
                            }
                        )
                    } else {
                        InkButton(
                            text = if (effective.isScanning) {
                                "Scanning (${effective.scanSecondsRemaining}s)"
                            } else {
                                "Scan 10s"
                            },
                            testTag = "bt_test_discover_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.Refresh,
                            compact = true,
                            enabled = hasBtPermission && !effective.isScanning,
                            onClick = {
                                triggerHaptic(false)
                                start10sDiscovery()
                            }
                        )
                    }
                    InkButton(
                        text = "Pair a device",
                        testTag = "bt_test_pair_settings_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Settings,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                        }
                    )
                }
            }
        }

        item(key = "bt_devices_panel") {
            Panel(testTag = "bt_test_devices_panel") {
                Text(
                    text = "Discovered devices (${effective.discoveredDevices.size})",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                if (effective.discoveredDevices.isEmpty()) {
                    Text(
                        text = if (!hasBtPermission) {
                            "Grant Nearby devices permission to list nearby Bluetooth radios."
                        } else if (!effective.enabled) {
                            "Turn on Bluetooth above to scan nearby devices."
                        } else if (effective.isScanning) {
                            "Listening for classic & BLE advertisements…"
                        } else {
                            "No nearby devices seen yet. Tap Scan 10s or pair a device."
                        },
                        style = typography.body,
                        color = colors.muted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        effective.discoveredDevices.forEach { dev ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = spacing.xs),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dev.name,
                                        style = typography.panelTitle,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(maskLabSensitiveValue(dev.address))
                                            dev.rssiDbm?.let { append(" · $it dBm") }
                                        },
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                                SignalDot(color = colors.cleanHue)
                            }
                        }
                    }
                }
            }
        }

        item(key = "bt_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "bt_test"
            )
        }
    }
}
