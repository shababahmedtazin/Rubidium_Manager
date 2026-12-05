package com.shabab.rubidium.ui.lab.tests

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.abs

private data class ChargerLiveSnapshot(
    val isConnected: Boolean = false,
    val chargerTypeLabel: String = "Battery",
    val statusLabel: String = "Discharging",
    val currentMa: Int = 0,
    val voltageMv: Int = 0,
    val levelPct: Int = 0,
    val connectDetected: Boolean = false,
    val disconnectDetected: Boolean = false
)

private fun resolveChargerTypeLabel(plugged: Int): String = when {
    plugged == BatteryManager.BATTERY_PLUGGED_AC -> "AC"
    plugged == BatteryManager.BATTERY_PLUGGED_USB -> "USB"
    plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        plugged == BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
    else -> "Battery"
}

internal fun resolveBatteryStatusLabel(status: Int): String = when (status) {
    BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
    BatteryManager.BATTERY_STATUS_FULL -> "Full"
    BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
    BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
    else -> "Unknown"
}

internal fun readBatteryCurrentMa(context: Context): Int {
    val bm = context.applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        ?: return 0
    val raw = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }
        .getOrDefault(Int.MIN_VALUE)
    if (raw == Int.MIN_VALUE || raw == 0) return 0
    // Android reports microamperes on almost all devices; normalize extreme values to mA
    return if (abs(raw) > 20_000) raw / 1_000 else raw
}

@Composable
fun TestLiveScope.ChargerTest() {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var snapshot by remember {
        mutableStateOf(
            run {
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
                val voltage = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
                val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val scale = (sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
                ChargerLiveSnapshot(
                    isConnected = plugged != 0,
                    chargerTypeLabel = resolveChargerTypeLabel(plugged),
                    statusLabel = resolveBatteryStatusLabel(status),
                    currentMa = readBatteryCurrentMa(context),
                    voltageMv = voltage,
                    levelPct = ((level * 100f) / scale).toInt(),
                    connectDetected = plugged != 0,
                    disconnectDetected = false
                )
            }
        )
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1_000L)
            val currentMa = readBatteryCurrentMa(context)
            snapshot = snapshot.copy(currentMa = currentMa)
        }
    }

    DisposableEffect(context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                when (intent.action) {
                    Intent.ACTION_POWER_CONNECTED -> {
                        val sticky = runCatching {
                            ContextCompat.registerReceiver(
                                context,
                                null,
                                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                                ContextCompat.RECEIVER_NOT_EXPORTED
                            )
                        }.getOrNull()
                        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                        snapshot = snapshot.copy(
                            isConnected = true,
                            chargerTypeLabel = if (plugged != 0) resolveChargerTypeLabel(plugged) else "AC",
                            statusLabel = "Charging",
                            currentMa = readBatteryCurrentMa(context),
                            connectDetected = true
                        )
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        snapshot = snapshot.copy(
                            isConnected = false,
                            chargerTypeLabel = "Battery",
                            statusLabel = "Discharging",
                            currentMa = readBatteryCurrentMa(context),
                            disconnectDetected = true
                        )
                    }
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                        val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, snapshot.voltageMv)
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, snapshot.levelPct)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                        val nowConnected = plugged != 0
                        val wasConnected = snapshot.isConnected
                        snapshot = snapshot.copy(
                            isConnected = nowConnected,
                            chargerTypeLabel = resolveChargerTypeLabel(plugged),
                            statusLabel = resolveBatteryStatusLabel(status),
                            currentMa = readBatteryCurrentMa(context),
                            voltageMv = voltage,
                            levelPct = ((level * 100f) / scale).toInt(),
                            connectDetected = snapshot.connectDetected || nowConnected,
                            disconnectDetected = snapshot.disconnectDetected || (wasConnected && !nowConnected)
                        )
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(snapshot.connectDetected, snapshot.disconnectDetected) {
        if (snapshot.connectDetected && snapshot.disconnectDetected) {
            suggestPass(
                note = "Charger connect & disconnect detected (${snapshot.chargerTypeLabel})",
                measuredValues = mapOf(
                    "connectDetected" to "true",
                    "disconnectDetected" to "true",
                    "lastCurrentMa" to snapshot.currentMa.toString()
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("charger_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "charger_instruction") {
            SensorInstructionPanel(
                instruction = "Plug in a charger (AC, USB, or wireless), confirm power detection, then unplug to verify both transitions.",
                testTag = "charger_instruction_panel"
            )
        }

        item(key = "charger_live_telemetry") {
            Panel(testTag = "charger_live_panel") {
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
                            icon = Icons.Rounded.BatteryChargingFull,
                            shape = RubidiumShape.GEM,
                            hue = if (snapshot.isConnected) colors.cleanHue else colors.hardwareHue,
                            size = sizes.shapeTileLarge,
                            contentDescription = "Charger status"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "Live current",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = "${snapshot.currentMa} mA",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("charger_live_current")
                            )
                        }
                    }
                    LabPill(
                        text = snapshot.chargerTypeLabel,
                        hue = if (snapshot.isConnected) colors.cleanHue else colors.well,
                        testTag = "charger_type_pill"
                    )
                }
                Spacer(Modifier.height(spacing.md))
                Text(
                    text = buildString {
                        append(snapshot.statusLabel)
                        append(" · Battery ")
                        append(snapshot.levelPct)
                        append("%")
                        if (snapshot.voltageMv > 0) {
                            append(String.format(Locale.US, " · %.2f V", snapshot.voltageMv / 1000f))
                        }
                    },
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("charger_telemetry_detail")
                )
            }
        }

        item(key = "charger_checklist") {
            SensorChecklistPanel(
                steps = listOf(
                    SensorChecklistStep(
                        id = "connect",
                        label = "Power connected detected",
                        detail = if (snapshot.connectDetected) "Detected (${snapshot.chargerTypeLabel})" else "Plug in an AC, USB, or wireless charger",
                        confirmed = snapshot.connectDetected
                    ),
                    SensorChecklistStep(
                        id = "disconnect",
                        label = "Power disconnected detected",
                        detail = if (snapshot.disconnectDetected) "Unplug transition confirmed" else "Unplug the charger after connecting",
                        confirmed = snapshot.disconnectDetected
                    )
                ),
                testTagPrefix = "charger"
            )
        }
    }
}

private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"

private data class UsbHostPeripheralUi(
    val idKey: String,
    val name: String,
    val vendorId: Int,
    val productId: Int,
    val classLabel: String
)

private data class UsbLiveSnapshot(
    val connected: Boolean = false,
    val configured: Boolean = false,
    val modeLabel: String = "Disconnected",
    val peripherals: List<UsbHostPeripheralUi> = emptyList(),
    val changeDetected: Boolean = false
)

private fun resolveUsbClassLabel(deviceClass: Int): String = when (deviceClass) {
    UsbConstants.USB_CLASS_AUDIO -> "Audio"
    UsbConstants.USB_CLASS_HID -> "HID"
    UsbConstants.USB_CLASS_MASS_STORAGE -> "Mass storage"
    UsbConstants.USB_CLASS_HUB -> "USB Hub"
    UsbConstants.USB_CLASS_CDC_DATA,
    UsbConstants.USB_CLASS_COMM -> "Serial/CDC"
    UsbConstants.USB_CLASS_VIDEO -> "Video"
    UsbConstants.USB_CLASS_PER_INTERFACE -> "Composite"
    else -> "Class $deviceClass"
}

private fun parseUsbModeLabel(intent: Intent?, hasPeripherals: Boolean): String {
    val connected = intent?.getBooleanExtra("connected", false) ?: false
    val configured = intent?.getBooleanExtra("configured", false) ?: false
    val adb = intent?.getBooleanExtra("adb", false) ?: false
    val mtp = intent?.getBooleanExtra("mtp", false) ?: false
    val ptp = intent?.getBooleanExtra("ptp", false) ?: false
    val midi = intent?.getBooleanExtra("midi", false) ?: false
    val rndis = intent?.getBooleanExtra("rndis", false) ?: false

    val activeModes = buildList {
        if (hasPeripherals) add("Host OTG")
        if (mtp) add("MTP")
        if (ptp) add("PTP")
        if (adb) add("ADB")
        if (midi) add("MIDI")
        if (rndis) add("RNDIS")
    }
    return when {
        activeModes.isNotEmpty() -> activeModes.joinToString(" · ")
        connected && configured -> "Device (Charging)"
        connected -> "Connected (Negotiating)"
        else -> "Disconnected"
    }
}

private fun readConnectedPeripherals(usbManager: UsbManager?): List<UsbHostPeripheralUi> {
    val map = runCatching { usbManager?.deviceList }.getOrNull() ?: return emptyList()
    return map.entries.map { (key, dev) ->
        usbDeviceToUi(key, dev)
    }
}

private fun usbDeviceToUi(key: String, dev: UsbDevice): UsbHostPeripheralUi {
    val displayName = dev.productName?.takeIf { it.isNotBlank() }
        ?: dev.manufacturerName?.takeIf { it.isNotBlank() }
        ?: dev.deviceName
    return UsbHostPeripheralUi(
        idKey = key,
        name = displayName,
        vendorId = dev.vendorId,
        productId = dev.productId,
        classLabel = resolveUsbClassLabel(dev.deviceClass)
    )
}

@Composable
fun TestLiveScope.UsbTest() {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val usbManager = remember(context) {
        context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
    }

    val initialSnapshot = remember(usbManager, context) {
        val stickyUsb = runCatching {
            ContextCompat.registerReceiver(
                context,
                null,
                IntentFilter(ACTION_USB_STATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.getOrNull()
        val peripherals = readConnectedPeripherals(usbManager)
        val connected = stickyUsb?.getBooleanExtra("connected", false) ?: false
        val configured = stickyUsb?.getBooleanExtra("configured", false) ?: false
        UsbLiveSnapshot(
            connected = connected,
            configured = configured,
            modeLabel = parseUsbModeLabel(stickyUsb, peripherals.isNotEmpty()),
            peripherals = peripherals,
            changeDetected = false
        )
    }

    var usbState by remember(initialSnapshot) { mutableStateOf(initialSnapshot) }

    DisposableEffect(context, usbManager, initialSnapshot) {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_STATE)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                when (intent.action) {
                    ACTION_USB_STATE -> {
                        val connected = intent.getBooleanExtra("connected", false)
                        val configured = intent.getBooleanExtra("configured", false)
                        val peripherals = readConnectedPeripherals(usbManager).ifEmpty { usbState.peripherals }
                        val modeLabel = parseUsbModeLabel(intent, peripherals.isNotEmpty())
                        val delta = connected != initialSnapshot.connected ||
                            configured != initialSnapshot.configured ||
                            modeLabel != initialSnapshot.modeLabel
                        usbState = usbState.copy(
                            connected = connected,
                            configured = configured,
                            modeLabel = modeLabel,
                            peripherals = peripherals,
                            changeDetected = usbState.changeDetected || delta
                        )
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                        val attached = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        }
                        val nextPeripherals = readConnectedPeripherals(usbManager).let { list ->
                            if (attached != null && list.none { it.vendorId == attached.vendorId && it.productId == attached.productId }) {
                                list + usbDeviceToUi(attached.deviceName, attached)
                            } else {
                                list
                            }
                        }
                        usbState = usbState.copy(
                            peripherals = nextPeripherals,
                            modeLabel = if (nextPeripherals.isNotEmpty()) "Host OTG" else usbState.modeLabel,
                            changeDetected = true
                        )
                    }
                    UsbManager.ACTION_USB_DEVICE_DETACHED,
                    UsbManager.ACTION_USB_ACCESSORY_ATTACHED,
                    UsbManager.ACTION_USB_ACCESSORY_DETACHED -> {
                        val nextPeripherals = readConnectedPeripherals(usbManager)
                        usbState = usbState.copy(
                            peripherals = nextPeripherals,
                            changeDetected = true
                        )
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(usbState.changeDetected) {
        if (usbState.changeDetected) {
            suggestPass(
                note = "USB state change detected (${usbState.modeLabel})",
                measuredValues = mapOf(
                    "usbMode" to usbState.modeLabel,
                    "peripherals" to usbState.peripherals.size.toString()
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("usb_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "usb_instruction") {
            SensorInstructionPanel(
                instruction = "Connect a USB cable or attach an OTG peripheral to trigger a live USB state change.",
                testTag = "usb_instruction_panel"
            )
        }

        item(key = "usb_state_panel") {
            Panel(testTag = "usb_state_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.Usb,
                            shape = RubidiumShape.PILL,
                            hue = if (usbState.connected || usbState.peripherals.isNotEmpty()) {
                                colors.cleanHue
                            } else {
                                colors.hardwareHue
                            },
                            size = sizes.shapeTileLarge,
                            contentDescription = "USB state"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "USB link",
                                style = typography.label,
                                color = colors.muted
                            )
                            Text(
                                text = if (usbState.connected || usbState.peripherals.isNotEmpty()) {
                                    "Connected"
                                } else {
                                    "Disconnected"
                                },
                                style = typography.title,
                                color = colors.ink,
                                modifier = Modifier.testTag("usb_connected_label")
                            )
                            Text(
                                text = "Mode: ${usbState.modeLabel}",
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier.testTag("usb_mode_label")
                            )
                        }
                    }
                    LabPill(
                        text = if (usbState.peripherals.isNotEmpty()) {
                            "${usbState.peripherals.size} OTG"
                        } else if (usbState.connected) {
                            "Active"
                        } else {
                            "Idle"
                        },
                        hue = if (usbState.changeDetected) colors.cleanHue else colors.well
                    )
                }
            }
        }

        item(key = "usb_host_peripherals") {
            Panel(testTag = "usb_peripherals_panel") {
                Text(
                    text = "Attached host peripherals",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                if (usbState.peripherals.isEmpty()) {
                    Text(
                        text = "No USB host peripherals currently enumerated.",
                        style = typography.body,
                        color = colors.muted,
                        modifier = Modifier.testTag("usb_peripherals_empty")
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        usbState.peripherals.forEach { dev ->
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
                                        color = colors.ink
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "VID %04X · PID %04X · %s",
                                            dev.vendorId,
                                            dev.productId,
                                            dev.classLabel
                                        ),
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

        item(key = "usb_checklist") {
            SensorChecklistPanel(
                steps = listOf(
                    SensorChecklistStep(
                        id = "state_change",
                        label = "USB state or OTG change detected",
                        detail = if (usbState.changeDetected) {
                            "Detected (${usbState.modeLabel})"
                        } else {
                            "Plug/unplug USB cable or OTG adapter"
                        },
                        confirmed = usbState.changeDetected
                    )
                ),
                testTagPrefix = "usb"
            )
        }
    }
}
