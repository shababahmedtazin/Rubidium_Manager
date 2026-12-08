package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.annotation.SuppressLint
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
import android.os.BatteryManager
import android.os.Build
import android.telephony.PhoneNumberUtils
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhoneEnabled
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.real.connectivity.ConnectivityMath
import com.shabab.rubidium.data.real.connectivity.ConnectivityTestCriteria
import com.shabab.rubidium.data.real.connectivity.InternetCheck
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.util.Locale
import kotlin.coroutines.resume

/** W6.6 — cellular data check: how long to wait for a cellular network (prompt: 15 s). */
private const val CELLULAR_NETWORK_TIMEOUT_MS = 15_000

internal data class SimSlotSnapshot(
    val slotIndex: Int,
    val simStateLabel: String,
    val isReady: Boolean,
    val operatorName: String,
    val networkTypeLabel: String,
    val signalDbm: Int?,
    val registrationLabel: String
)

internal data class CellularSimTestSnapshot(
    val telephonySupported: Boolean = true,
    val slots: List<SimSlotSnapshot> = emptyList(),
    val checkingData: Boolean = false,
    val cellularDataReachable: Boolean = false,
    val dataLatencyMs: Int? = null,
    val dataNote: String = "Not tested yet"
)

private fun cellularPermissions(): Array<String> = arrayOf(
    Manifest.permission.READ_PHONE_STATE
)

private fun resolveSimStateLabel(state: Int): Pair<String, Boolean> = when (state) {
    TelephonyManager.SIM_STATE_READY -> "Ready" to true
    TelephonyManager.SIM_STATE_ABSENT -> "Absent" to false
    TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN required" to false
    TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK required" to false
    TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Network locked" to false
    TelephonyManager.SIM_STATE_NOT_READY -> "Not ready" to false
    TelephonyManager.SIM_STATE_PERM_DISABLED -> "Disabled" to false
    TelephonyManager.SIM_STATE_CARD_IO_ERROR -> "I/O error" to false
    else -> "Unknown" to false
}

@Suppress("DEPRECATION")
private fun resolveNetworkTypeLabel(networkType: Int): String = when (networkType) {
    TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
    TelephonyManager.NETWORK_TYPE_LTE -> "LTE (4G)"
    TelephonyManager.NETWORK_TYPE_HSPAP,
    TelephonyManager.NETWORK_TYPE_HSPA,
    TelephonyManager.NETWORK_TYPE_HSDPA,
    TelephonyManager.NETWORK_TYPE_HSUPA -> "HSPA (3G)"
    TelephonyManager.NETWORK_TYPE_UMTS,
    TelephonyManager.NETWORK_TYPE_EVDO_0,
    TelephonyManager.NETWORK_TYPE_EVDO_A,
    TelephonyManager.NETWORK_TYPE_EVDO_B -> "3G"
    TelephonyManager.NETWORK_TYPE_EDGE,
    TelephonyManager.NETWORK_TYPE_GPRS,
    TelephonyManager.NETWORK_TYPE_CDMA,
    TelephonyManager.NETWORK_TYPE_1xRTT -> "2G"
    else -> "None"
}

private fun resolveRegistrationLabel(serviceState: ServiceState?): String = when (serviceState?.state) {
    ServiceState.STATE_IN_SERVICE -> "In service"
    ServiceState.STATE_OUT_OF_SERVICE -> "Out of service"
    ServiceState.STATE_EMERGENCY_ONLY -> "Emergency only"
    ServiceState.STATE_POWER_OFF -> "Radio off"
    else -> "Unknown"
}

private suspend fun checkCellularOnlyHttp(cm: ConnectivityManager?): Pair<Boolean, Int?> =
    withContext(Dispatchers.IO) {
        if (cm == null) return@withContext (false to null)
        val cellNetwork: Network? = suspendCancellableCoroutine { cont ->
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            var finished = false
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (!finished) {
                        finished = true
                        runCatching { cm.unregisterNetworkCallback(this) }
                        if (cont.isActive) cont.resume(network)
                    }
                }

                override fun onUnavailable() {
                    if (!finished) {
                        finished = true
                        runCatching { cm.unregisterNetworkCallback(this) }
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            cont.invokeOnCancellation {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
            val requested = runCatching {
                // The timeout overload takes an Int (ms), not a Long.
                cm.requestNetwork(request, callback, CELLULAR_NETWORK_TIMEOUT_MS.toInt())
                true
            }.getOrDefault(false)
            if (!requested && !finished) {
                finished = true
                if (cont.isActive) cont.resume(null)
            }
        }
        val net = cellNetwork ?: return@withContext (false to null)
        // W6.6 — shared 204 check (3 endpoints, 3 s timeouts, 204 only),
        // opened through the cellular network so the bytes ride mobile data.
        return@withContext InternetCheck.check { url ->
            net.openConnection(url) as? HttpURLConnection
        }
    }

@Composable
internal fun TestLiveScope.CellularSimTest(
    snapshotOverride: CellularSimTestSnapshot? = null,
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

    val requiredPerms = remember { cellularPermissions() }
    var hasPhonePermission by remember {
        mutableStateOf(initialPermissionOverride ?: context.hasAllPermissions(requiredPerms))
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } || context.hasAllPermissions(requiredPerms)
        hasPhonePermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val telephonyManager = remember(context) {
        context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    }
    val subscriptionManager = remember(context) {
        context.applicationContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
    }
    val connectivityManager = remember(context) {
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    val telephonySupported = remember(context, telephonyManager, snapshotOverride) {
        snapshotOverride?.telephonySupported
            ?: if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                true
            } else {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) &&
                    telephonyManager != null
            }
    }

    var state by remember {
        mutableStateOf(snapshotOverride ?: CellularSimTestSnapshot(telephonySupported = telephonySupported))
    }
    var liveSignalDbm by remember { mutableStateOf<Int?>(null) }
    var liveRegLabel by remember { mutableStateOf<String?>(null) }

    @SuppressLint("MissingPermission")
    fun readSlots(): List<SimSlotSnapshot> {
        if (snapshotOverride != null) return snapshotOverride.slots
        if (telephonyManager == null || !telephonySupported) return emptyList()
        val modemCount = runCatching { telephonyManager.activeModemCount }.getOrDefault(1).coerceIn(1, 4)
        val subs = if (hasPhonePermission) {
            runCatching { subscriptionManager?.activeSubscriptionInfoList }.getOrNull().orEmpty()
        } else {
            emptyList()
        }
        return (0 until modemCount).map { slotIdx ->
            val (simLabel, ready) = resolveSimStateLabel(
                runCatching { telephonyManager.getSimState(slotIdx) }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
            )
            val sub = subs.firstOrNull { it.simSlotIndex == slotIdx }
            val slotTm = sub?.let {
                runCatching { telephonyManager.createForSubscriptionId(it.subscriptionId) }.getOrNull()
            } ?: telephonyManager
            val operatorName = (sub?.carrierName?.toString()?.takeIf { it.isNotBlank() })
                ?: runCatching { slotTm.networkOperatorName }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: if (ready) "Carrier unavailable" else "No SIM"
            val netType = if (hasPhonePermission && ready) {
                resolveNetworkTypeLabel(runCatching { slotTm.dataNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN))
            } else {
                "Unavailable"
            }
            val dbm = liveSignalDbm ?: runCatching {
                slotTm.signalStrength?.cellSignalStrengths?.firstOrNull()?.dbm?.takeIf { it in -145..-30 }
            }.getOrNull()
            val reg = if (slotIdx == 0 && liveRegLabel != null) {
                liveRegLabel!!
            } else if (hasPhonePermission) {
                resolveRegistrationLabel(runCatching { slotTm.serviceState }.getOrNull())
            } else {
                "Needs permission"
            }
            SimSlotSnapshot(
                slotIndex = slotIdx,
                simStateLabel = simLabel,
                isReady = ready,
                operatorName = operatorName,
                networkTypeLabel = netType,
                signalDbm = dbm,
                registrationLabel = reg
            )
        }
    }

    fun runCellularDataCheck() {
        if (snapshotOverride != null) return
        state = state.copy(checkingData = true, dataNote = "Testing cellular uplink…")
        scope.launch {
            val (ok, latencyMs) = checkCellularOnlyHttp(connectivityManager)
            state = state.copy(
                checkingData = false,
                cellularDataReachable = ok,
                dataLatencyMs = latencyMs,
                dataNote = if (ok) {
                    "Cellular HTTP 204 · ${latencyMs ?: 0} ms"
                } else {
                    "No cellular data uplink (enable mobile data)"
                }
            )
        }
    }

    DisposableEffect(lifecycleOwner, hasPhonePermission, telephonyManager, telephonySupported, snapshotOverride) {
        if (snapshotOverride != null || !telephonySupported || telephonyManager == null) {
            return@DisposableEffect onDispose {}
        }
        state = state.copy(slots = readSlots())

        val telCallback = if (hasPhonePermission) {
            val cb = object : TelephonyCallback(),
                TelephonyCallback.SignalStrengthsListener,
                TelephonyCallback.ServiceStateListener {
                override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                    val dbm = signalStrength.cellSignalStrengths
                        .firstOrNull()
                        ?.dbm
                        ?.takeIf { it in -145..-30 }
                    liveSignalDbm = dbm
                    state = state.copy(slots = readSlots())
                }

                override fun onServiceStateChanged(serviceState: ServiceState) {
                    liveRegLabel = resolveRegistrationLabel(serviceState)
                    state = state.copy(slots = readSlots())
                }
            }
            runCatching {
                telephonyManager.registerTelephonyCallback(
                    ContextCompat.getMainExecutor(context),
                    cb
                )
            }
            cb
        } else {
            null
        }

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && initialPermissionOverride == null) {
                hasPhonePermission = context.hasAllPermissions(requiredPerms)
                state = state.copy(slots = readSlots())
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (telCallback != null) {
                runCatching { telephonyManager.unregisterTelephonyCallback(telCallback) }
            }
        }
    }

    val effective = snapshotOverride ?: state
    if (!effective.telephonySupported) {
        SensorUnsupportedBody(sensorName = "Cellular / Telephony", testId = "cellular_sim")
        return
    }

    val anySimReady = effective.slots.any { it.isReady }
    val bestSignalDbm = effective.slots.mapNotNull { it.signalDbm }.maxOrNull()
    val goodSignal = bestSignalDbm != null &&
        bestSignalDbm >= ConnectivityTestCriteria.MIN_CELLULAR_SIGNAL_DBM

    // W6.6 — SIM ready + signal ≥ −110 dBm + cellular data works
    // (see ConnectivityTestCriteria).
    val cellularPassReady = ConnectivityTestCriteria.cellularTestPasses(
        simReady = anySimReady,
        signalDbm = bestSignalDbm,
        dataReachable = effective.cellularDataReachable
    )
    LaunchedEffect(anySimReady, goodSignal, effective.cellularDataReachable, effective.dataLatencyMs) {
        if (cellularPassReady) {
            suggestPass(
                note = "SIM ready · $bestSignalDbm dBm · cellular data ${effective.dataLatencyMs ?: 0} ms",
                measuredValues = buildMap {
                    put("simSlotsReady", effective.slots.count { it.isReady }.toString())
                    bestSignalDbm?.let { put("signalDbm", "$it dBm") }
                    effective.dataLatencyMs?.let { put("cellularLatencyMs", "$it ms") }
                }
            )
        }
    }

    val steps = listOf(
        SensorChecklistStep(
            id = "sim_ready",
            label = "SIM ready",
            detail = if (anySimReady) {
                "${effective.slots.count { it.isReady }} active slot(s) ready"
            } else {
                "Insert an active SIM or enable eSIM"
            },
            confirmed = anySimReady
        ),
        SensorChecklistStep(
            id = "signal",
            label = "Signal >= -110 dBm",
            detail = bestSignalDbm?.let { "$it dBm measured" } ?: "No cellular signal dBm yet",
            confirmed = goodSignal
        ),
        SensorChecklistStep(
            id = "data",
            label = "Cellular data works",
            detail = effective.dataNote,
            confirmed = effective.cellularDataReachable
        )
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("cell_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasPhonePermission) {
            item(key = "cell_perm_explainer") {
                ConnectivityPermissionExplainerPanel(
                    permissionLabel = "Phone state",
                    title = "Allow SIM & radio state access",
                    reason = "Rubidium needs READ_PHONE_STATE to display per-slot SIM readiness, operator name, 5G/LTE radio type, and registration state. IMEI and phone numbers are never read.",
                    grantButtonLabel = "Allow phone state",
                    icon = Icons.Rounded.CellTower,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = { permLauncher.launch(requiredPerms) },
                    onOpenSettings = { context.openAppPermissionSettings() },
                    testTagPrefix = "cell_test"
                )
            }
        }

        item(key = "cell_header_panel") {
            Panel(testTag = "cell_test_live_panel") {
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
                            icon = Icons.Rounded.CellTower,
                            shape = RubidiumShape.PENTAGON,
                            hue = if (anySimReady && effective.cellularDataReachable) {
                                colors.cleanHue
                            } else {
                                colors.hardwareHue
                            },
                            size = sizes.shapeTileLarge,
                            contentDescription = "Cellular module"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "Strongest signal",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = bestSignalDbm?.let { "$it dBm" } ?: "— dBm",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("cell_test_dbm_numeral")
                            )
                            Text(
                                text = effective.dataNote,
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                    LabPill(
                        text = if (effective.cellularDataReachable) "Data OK" else "Check data",
                        hue = if (effective.cellularDataReachable) colors.cleanHue else colors.well
                    )
                }
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = if (effective.checkingData) "Testing cellular data…" else "Test cellular data",
                    testTag = "cell_test_data_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Refresh,
                    enabled = !effective.checkingData,
                    onClick = {
                        triggerHaptic(false)
                        runCellularDataCheck()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    // W6.6 — prompt's disclosure: the check rides mobile data.
                    text = "Uses a few KB of mobile data.",
                    style = typography.label,
                    color = colors.muted
                )
            }
        }

        // W6.6 — no SIM in any slot: the test cannot run; record it
        // as NotSupported instead of leaving the checklist red forever.
        val noSimInserted = effective.slots.isNotEmpty() &&
            effective.slots.all { it.simStateLabel == "Absent" }
        if (noSimInserted) {
            item(key = "cell_no_sim") {
                Panel(testTag = "cell_test_no_sim_panel") {
                    Text(
                        text = "No SIM inserted",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "This test needs an active SIM. Insert one and restart the test, or record it as not supported.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))
                    InkButton(
                        text = "Record Not supported",
                        testTag = "cell_test_no_sim_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = {
                            triggerHaptic(false)
                            completeTest(
                                status = TestStatus.NOT_SUPPORTED,
                                note = "No SIM inserted"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        effective.slots.forEach { slot ->
            item(key = "cell_slot_${slot.slotIndex}") {
                Panel(testTag = "cell_test_slot_${slot.slotIndex}") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SIM slot ${slot.slotIndex + 1} · ${slot.operatorName}",
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        LabPill(
                            text = slot.simStateLabel,
                            hue = if (slot.isReady) colors.cleanHue else colors.well
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "${slot.networkTypeLabel} · ${slot.registrationLabel} · ${slot.signalDbm?.let { "$it dBm" } ?: "— dBm"}",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
        }

        item(key = "cell_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "cell_test"
            )
        }
    }
}

private fun sanitizeDialNumber(raw: String): String =
    raw.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }

// W6.6 — emergency blocking is ConnectivityMath.isBlockedEmergencyNumber
// (the prompt's hard-coded list, unit-tested) OR PhoneNumberUtils'
// device list. The local set/function are gone; one tested place owns it.

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.CallFunctionTest(
    telephonySupportedOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val telephonySupported = remember(context, telephonySupportedOverride) {
        telephonySupportedOverride
            ?: if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                true
            } else {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
            }
    }

    if (!telephonySupported) {
        SensorUnsupportedBody(sensorName = "Voice calling", testId = "call_function")
        return
    }

    var phoneNumber by remember { mutableStateOf("") }
    var dialerOpened by remember { mutableStateOf(false) }
    var returnedFromDialer by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && dialerOpened) {
                returnedFromDialer = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cleaned = sanitizeDialNumber(phoneNumber)
    // W6.6 — blocked by the tested hard-coded list OR the device's own
    // emergency list (PhoneNumberUtils). Either one blocks the dialer.
    val isEmergency = ConnectivityMath.isBlockedEmergencyNumber(cleaned) ||
        runCatching { PhoneNumberUtils.isEmergencyNumber(cleaned) }.getOrDefault(false)
    val canOpenDialer = cleaned.isNotBlank() && !isEmergency

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("call_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "call_instruction") {
            Panel(testTag = "call_test_notice") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.Call,
                        shape = RubidiumShape.CLOVER_4,
                        hue = colors.hardwareHue,
                        size = sizes.shapeTileLarge,
                        contentDescription = "Call function"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Text(
                            text = "Guided two-way call check",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Enter a friend's number or carrier voicemail to test audio in your Phone dialer. Never enter emergency numbers (911, 112, 999). Standard carrier charges may apply.",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                }
            }
        }

        item(key = "call_input_panel") {
            Panel(testTag = "call_test_input_panel") {
                Text(
                    text = "Test phone number",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                val fieldShape = RoundedCornerShape(radii.chip)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = sizes.buttonHeight)
                        .clip(fieldShape)
                        .background(colors.well, fieldShape)
                        .controlOutline(fieldShape)
                        .padding(horizontal = spacing.gap, vertical = spacing.sm),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (phoneNumber.isEmpty()) {
                        Text(
                            text = "Enter a non-emergency phone number",
                            style = typography.body,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = phoneNumber,
                        onValueChange = { next ->
                            phoneNumber = next.filter { it.isDigit() || it in setOf('+', '-', ' ', '(', ')', '*', '#') }
                        },
                        singleLine = true,
                        textStyle = typography.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.hardwareHue),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_test_number_input")
                    )
                }

                if (isEmergency) {
                    Spacer(Modifier.height(spacing.sm))
                    LabPill(
                        // W6.6 — prompt's exact wording.
                        text = "Emergency numbers are blocked here.",
                        hue = colors.danger,
                        testTag = "call_test_emergency_warning"
                    )
                }

                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "Open dialer",
                    testTag = "call_test_open_dialer_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.PhoneEnabled,
                    enabled = canOpenDialer,
                    onClick = {
                        triggerHaptic(false)
                        dialerOpened = true
                        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", cleaned, null))
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "call_question_panel") {
            Panel(testTag = "call_test_question_panel") {
                Text(
                    text = if (returnedFromDialer) "Returned from dialer" else "After your test call",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Did the call connect, with clear audio both ways?",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.md))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "No",
                        testTag = "call_test_answer_no_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Close,
                        onClick = {
                            triggerHaptic(false)
                            completeTest(
                                status = TestStatus.FAIL,
                                note = "User reported call did not connect or audio unclear",
                                measuredValues = mapOf("dialerLaunched" to dialerOpened.toString())
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Yes, clear",
                        testTag = "call_test_answer_yes_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Check,
                        onClick = {
                            triggerHaptic(true)
                            completeTest(
                                status = TestStatus.PASS,
                                note = "Two-way call audio confirmed clear",
                                measuredValues = mapOf("dialerLaunched" to dialerOpened.toString())
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

internal data class WirelessChargeSnapshot(
    val wirelessActive: Boolean = false,
    val wiredActive: Boolean = false,
    val wirelessDetected: Boolean = false,
    val currentMa: Int = 0,
    val statusLabel: String = "Discharging",
    val levelPct: Int = 0,
    val voltageMv: Int = 0
)

@Composable
internal fun TestLiveScope.WirelessChargingTest(
    snapshotOverride: WirelessChargeSnapshot? = null
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var state by remember {
        mutableStateOf(
            snapshotOverride ?: run {
                val sticky = runCatching {
                    ContextCompat.registerReceiver(
                        context,
                        null,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        ContextCompat.RECEIVER_NOT_EXPORTED
                    )
                }.getOrNull()
                val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val scale = (sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
                val voltage = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
                val isWireless = (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0
                val isWired = plugged != 0 && !isWireless
                WirelessChargeSnapshot(
                    wirelessActive = isWireless,
                    wiredActive = isWired,
                    wirelessDetected = isWireless,
                    currentMa = readBatteryCurrentMa(context),
                    statusLabel = resolveBatteryStatusLabel(status),
                    levelPct = ((level * 100f) / scale).toInt(),
                    voltageMv = voltage
                )
            }
        )
    }

    LaunchedEffect(snapshotOverride) {
        if (snapshotOverride == null) {
            while (isActive) {
                delay(1_000L)
                state = state.copy(currentMa = readBatteryCurrentMa(context))
            }
        }
    }

    DisposableEffect(context, snapshotOverride) {
        if (snapshotOverride != null) {
            return@DisposableEffect onDispose {}
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val batteryIntent = if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                    intent
                } else {
                    runCatching {
                        ContextCompat.registerReceiver(
                            context,
                            null,
                            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                            ContextCompat.RECEIVER_NOT_EXPORTED
                        )
                    }.getOrNull()
                }
                val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, state.levelPct) ?: state.levelPct
                val scale = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
                val voltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, state.voltageMv) ?: state.voltageMv
                val isWireless = (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0
                val isWired = plugged != 0 && !isWireless
                state = state.copy(
                    wirelessActive = isWireless,
                    wiredActive = isWired,
                    wirelessDetected = state.wirelessDetected || isWireless,
                    currentMa = readBatteryCurrentMa(context),
                    statusLabel = resolveBatteryStatusLabel(status),
                    levelPct = ((level * 100f) / scale).toInt(),
                    voltageMv = voltage
                )
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val effective = snapshotOverride ?: state

    LaunchedEffect(effective.wirelessDetected, effective.currentMa) {
        if (effective.wirelessDetected) {
            suggestPass(
                note = "Wireless charging detected (${effective.currentMa} mA)",
                measuredValues = mapOf(
                    "wirelessDetected" to "true",
                    "currentMa" to effective.currentMa.toString()
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("wireless_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "wireless_instruction") {
            SensorInstructionPanel(
                instruction = "Place the phone on a wireless charger.",
                testTag = "wireless_instruction_panel"
            )
        }

        item(key = "wireless_live_panel") {
            Panel(testTag = "wireless_live_panel") {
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
                            icon = Icons.Rounded.Bolt,
                            shape = RubidiumShape.SOFT_BURST,
                            hue = if (effective.wirelessActive || effective.wirelessDetected) {
                                colors.cleanHue
                            } else {
                                colors.hardwareHue
                            },
                            size = sizes.shapeTileLarge,
                            contentDescription = "Wireless charging"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "Live charge current",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = "${effective.currentMa} mA",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("wireless_live_current")
                            )
                            Text(
                                text = buildString {
                                    append(effective.statusLabel)
                                    append(" · ")
                                    append(effective.levelPct)
                                    append("%")
                                    if (effective.voltageMv > 0) {
                                        append(String.format(Locale.US, " · %.2f V", effective.voltageMv / 1000f))
                                    }
                                },
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                    LabPill(
                        text = when {
                            effective.wirelessActive -> "Wireless"
                            effective.wiredActive -> "Wired USB/AC"
                            else -> "Waiting for pad"
                        },
                        hue = if (effective.wirelessActive) colors.cleanHue else colors.well,
                        testTag = "wireless_source_pill"
                    )
                }
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "My phone has no wireless charging",
                    testTag = "wireless_no_hardware_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = {
                        triggerHaptic(false)
                        completeTest(
                            status = TestStatus.NOT_SUPPORTED,
                            note = "User indicated phone has no wireless charging coil"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "wireless_checklist") {
            SensorChecklistPanel(
                steps = listOf(
                    SensorChecklistStep(
                        id = "qi_source",
                        label = "Wireless power source detected",
                        detail = when {
                            effective.wirelessDetected -> "Inductive wireless charging active (${effective.currentMa} mA)"
                            effective.wiredActive -> "Wired cable plugged — unplug cable and place on Qi pad"
                            else -> "Waiting for BATTERY_PLUGGED_WIRELESS broadcast"
                        },
                        confirmed = effective.wirelessDetected
                    )
                ),
                testTagPrefix = "wireless"
            )
        }
    }
}
