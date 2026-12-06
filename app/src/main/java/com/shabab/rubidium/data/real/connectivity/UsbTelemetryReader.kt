package com.shabab.rubidium.data.real.connectivity

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.UsbAccessoryEntry
import com.shabab.rubidium.data.model.UsbPeripheralEntry
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.real.readBatteryReading
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * W6.5 — real USB telemetry.
 *
 * Sources:
 * - The sticky `android.hardware.usb.action.USB_STATE` broadcast
 *   (read once on acquire, then live via a runtime receiver): the
 *   `connected` / `configured` / `host_connected` flags and the
 *   function booleans (`mtp`, `ptp`, `midi`, `rndis`, `adb`,
 *   `accessory`, `ncm`). The mode Pill comes from
 *   [UsbMath.usbModeFromExtras].
 * - [UsbManager.deviceList] for OTG peripherals and
 *   [UsbManager.accessoryList] for accessories; attach/detach
 *   broadcasts keep the lists live.
 * - [UsbManager.hasPermission] gates manufacturer / product /
 *   serial strings; without it those rows are "—" and the UI offers
 *   "Grant access", which calls [UsbManager.requestPermission] with a
 *   [PendingIntent] the receiver answers while visible.
 * - [readBatteryReading] (the shared Slice 0 battery helper) for the
 *   plugged source ([BatteryManager.EXTRA_PLUGGED]) and live
 *   volts/amps — the "Charging power" row.
 *
 * Honesty rules, all deliberate:
 * - Role: the public API does not expose the power/data role, so the
 *   row says "Android doesn't report the USB role to apps" — unless
 *   `host_connected` is true, which means the phone is attached to a
 *   host. No hidden UsbPort APIs are used.
 * - USB version: "Not available to apps" — the PHY speed is not
 *   readable, and the old "USB 3.2 Gen 1 inferred" claim is gone.
 * - The mode chips in the UI cannot change the USB function (no
 *   public API); [setUsbPortMode] is a no-op in the repository and
 *   the mode follows the system notification.
 * - A peripheral's manufacturer / product / serial are read ONLY
 *   when [UsbManager.hasPermission] is true; the name falls back to a
 *   generic "USB device" label otherwise — never a guessed product.
 *   The serial is sensitive (the UI masks it, and reports exclude it).
 * - Device class 0 ("defined at interface") lists the distinct
 *   interface classes instead of a bare "0x00".
 * - Nothing here throws: every platform call is wrapped in runCatching
 *   and logged. The receiver is registered on acquire and unregistered
 *   on release (leaving the screen).
 */
class UsbTelemetryReader(context: Context) {

    private val appContext: Context = context.applicationContext

    private val usbManager: UsbManager? =
        appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
    private val packageManager: PackageManager = appContext.packageManager

    private val lock = Any()
    private var collectors = 0
    private var receiver: BroadcastReceiver? = null

    // Last USB_STATE intent (sticky read on acquire, then live updates).
    @Volatile private var lastUsbState: Intent? = null
    @Volatile private var usbStateSeen: Boolean = false

    private val _changes = MutableStateFlow(0L)
    /** Bumped on every USB broadcast and permission result. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private fun bumpChanges() {
        _changes.value += 1
    }

    fun hasUsbHostFeature(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    fun hasUsbAccessoryFeature(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_USB_ACCESSORY)

    /**
     * Register the receiver (first collector only) and read the sticky
     * USB_STATE intent. Safe to call repeatedly; only the 0→1
     * transition does work.
     */
    fun acquire(): Boolean {
        val first = synchronized(lock) {
            val wasZero = collectors == 0
            collectors++
            wasZero
        }
        if (!first) return false
        readStickyUsbState()
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_STATE)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
            addAction(ACTION_USB_PERMISSION)
        }
        val recv = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                when (intent.action) {
                    ACTION_USB_STATE -> {
                        lastUsbState = intent
                        usbStateSeen = true
                        bumpChanges()
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED,
                    UsbManager.ACTION_USB_DEVICE_DETACHED,
                    UsbManager.ACTION_USB_ACCESSORY_ATTACHED,
                    UsbManager.ACTION_USB_ACCESSORY_DETACHED -> bumpChanges()
                    ACTION_USB_PERMISSION -> {
                        val granted = intent.getBooleanExtra(
                            UsbManager.EXTRA_PERMISSION_GRANTED, false
                        )
                        Log.d(TAG, "USB permission result: granted=$granted")
                        bumpChanges()
                    }
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext, recv, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.onSuccess { receiver = recv }
            .onFailure { Log.w(TAG, "USB receiver registration failed", it) }
        Log.d(TAG, "USB receiver registered (collectors 1)")
        return true
    }

    /** Unregister the receiver when the last collector leaves. */
    fun release() {
        val last = synchronized(lock) {
            collectors = (collectors - 1).coerceAtLeast(0)
            collectors == 0
        }
        if (!last) return
        val recv = synchronized(lock) { receiver.also { receiver = null } }
        if (recv != null) {
            runCatching { appContext.unregisterReceiver(recv) }
                .onFailure { Log.w(TAG, "USB receiver unregister failed", it) }
        }
        Log.d(TAG, "USB receiver unregistered (collectors 0)")
    }

    private fun readStickyUsbState() {
        val sticky = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                null,
                IntentFilter(ACTION_USB_STATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.getOrNull()
        if (sticky != null) {
            lastUsbState = sticky
            usbStateSeen = true
        }
    }

    /**
     * Request access for one peripheral, by device id (its deviceName
     * path). Returns false when the device is no longer attached.
     * The result arrives on [ACTION_USB_PERMISSION] and bumps
     * [changes], so the next snapshot shows the granted strings.
     */
    fun requestPeripheralAccess(peripheralId: String): Boolean {
        val manager = usbManager ?: return false
        val device = runCatching { manager.deviceList.values }
            .getOrNull()?.firstOrNull { it.deviceName == peripheralId }
            ?: return false
        if (manager.hasPermission(device)) return true
        val permissionIntent = Intent(ACTION_USB_PERMISSION).apply {
            setPackage(appContext.packageName)
        }
        val pending = PendingIntent.getBroadcast(
            appContext,
            0,
            permissionIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        runCatching { manager.requestPermission(device, pending) }
            .onFailure {
                Log.w(TAG, "requestPermission failed for $peripheralId", it)
                return false
            }
        return true
    }

    /** The full telemetry snapshot for the Lab USB module. */
    fun readSnapshot(): UsbTelemetry {
        val manager = usbManager
        val state = lastUsbState
        val connected = state?.getBooleanExtra("connected", false) ?: false
        val hostConnected = state?.getBooleanExtra("host_connected", false) ?: false
        val functions = buildSet {
            if (state?.getBooleanExtra("mtp", false) == true) add("mtp")
            if (state?.getBooleanExtra("ptp", false) == true) add("ptp")
            if (state?.getBooleanExtra("midi", false) == true) add("midi")
            if (state?.getBooleanExtra("rndis", false) == true) add("rndis")
            if (state?.getBooleanExtra("ncm", false) == true) add("ncm")
            if (state?.getBooleanExtra("accessory", false) == true) add("accessory")
        }
        val adbActive = state?.getBooleanExtra("adb", false) ?: false
        val modeResult = UsbMath.usbModeFromExtras(connected, functions, adbActive)

        val role = if (hostConnected) {
            "Device (connected to a host)"
        } else {
            "Android doesn't report the USB role to apps"
        }
        val battery = runCatching { appContext.readBatteryReading() }.getOrNull()
        val plugged = battery?.plugged ?: 0
        val chargingProtocol = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_USB -> "Charging via USB"
            BatteryManager.BATTERY_PLUGGED_AC -> "Charging via AC"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Charging wirelessly"
            else -> "Not charging"
        }
        val volts = battery?.voltageMv?.takeIf { it > 0 }?.let { it / 1000f } ?: 0f
        val amps = if (plugged == 0) {
            0f
        } else {
            battery?.currentNowUa?.let { kotlin.math.abs(it) / 1_000_000f } ?: 0f
        }

        val availability: LabAvailability = if (manager == null) {
            LabAvailability.Unsupported
        } else {
            LabAvailability.Available
        }

        return UsbTelemetry(
            availability = availability,
            activeMode = modeResult.mode,
            connectedState = modeResult.connectedState,
            role = role,
            usbVersionLimited = "Not available to apps",
            otgHostSupported = hasUsbHostFeature(),
            chargingVolts = volts,
            chargingAmps = amps,
            chargingProtocol = chargingProtocol,
            peripherals = readPeripherals(manager),
            adbActive = adbActive,
            accessorySupported = hasUsbAccessoryFeature(),
            accessories = readAccessories(manager),
            roleLimited = !hostConnected
        )
    }

    private fun readPeripherals(manager: UsbManager?): List<UsbPeripheralEntry> {
        if (manager == null) return emptyList()
        val devices = runCatching { manager.deviceList.values }.getOrNull().orEmpty()
        return devices.sortedBy { it.deviceName }.map { device ->
            val granted = runCatching { manager.hasPermission(device) }.getOrDefault(false)
            val classLabel = usbClassLabelWithInterfaces(device)
            val name = if (granted) {
                device.productName?.takeIf { it.isNotBlank() }
                    ?: device.manufacturerName?.takeIf { it.isNotBlank() }
                    ?: device.deviceName
            } else {
                "USB device"
            }
            UsbPeripheralEntry(
                id = device.deviceName,
                name = name,
                vidPidHex = UsbMath.formatVidPid(device.vendorId, device.productId),
                deviceClass = classLabel,
                manufacturer = if (granted) {
                    device.manufacturerName?.takeIf { it.isNotBlank() } ?: "—"
                } else {
                    "—"
                },
                serialNumber = if (granted) {
                    device.serialNumber?.takeIf { it.isNotBlank() } ?: "—"
                } else {
                    "—"
                },
                accessGranted = granted
            )
        }
    }

    /**
     * Device class label; for class 0 ("defined at interface") the
     * distinct interface classes are listed instead of a bare 0x00.
     */
    private fun usbClassLabelWithInterfaces(device: UsbDevice): String {
        val deviceClass = runCatching { device.deviceClass }.getOrDefault(0)
        if (deviceClass != 0) return UsbMath.usbClassLabel(deviceClass)
        val interfaceCount = runCatching { device.interfaceCount }.getOrDefault(0)
        val interfaceLabels = (0 until interfaceCount).mapNotNull { index ->
            runCatching { device.getInterface(index).interfaceClass }.getOrNull()
        }.distinct().map { UsbMath.usbClassLabel(it) }
        return if (interfaceLabels.isEmpty()) {
            UsbMath.usbClassLabel(0)
        } else {
            "${UsbMath.usbClassLabel(0)} · ${interfaceLabels.joinToString(", ")}"
        }
    }

    private fun readAccessories(manager: UsbManager?): List<UsbAccessoryEntry> {
        if (manager == null || !hasUsbAccessoryFeature()) return emptyList()
        val accessories = runCatching { manager.accessoryList }.getOrNull().orEmpty()
        return accessories.map { accessory ->
            UsbAccessoryEntry(
                manufacturer = accessory.manufacturer.takeIf { it.isNotBlank() } ?: "—",
                model = accessory.model.takeIf { it.isNotBlank() } ?: "—",
                version = accessory.version?.takeIf { it.isNotBlank() } ?: "—"
            )
        }
    }

    companion object {
        private const val TAG = "UsbTelemetryReader"
        private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
        private const val ACTION_USB_PERMISSION = "com.shabab.rubidium.USB_PERMISSION"
    }
}
