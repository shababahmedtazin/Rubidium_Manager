package com.shabab.rubidium.data.real.connectivity

import com.shabab.rubidium.data.model.UsbPortMode

/**
 * W6.5 — pure USB math. No Android imports.
 *
 * The USB_STATE sticky broadcast extras (string keys, all booleans):
 * connected, configured, host_connected, mtp, ptp, midi, rndis, adb,
 * accessory, ncm. Verified against the Android framework behaviour
 * documented in UsbManager / UsbStateReceiver (extras are booleans;
 * "configured" is not a function name).
 */
object UsbMath {

    data class UsbModeResult(
        val mode: UsbPortMode,
        val connectedState: String,
        val isAdbActive: Boolean
    )

    /**
     * Mode Pill from the USB_STATE extras. Priority follows the prompt:
     * rndis/ncm -> Tethering, mtp -> MTP, ptp -> PTP, midi -> MIDI,
     * connected without a function -> Charging only, not connected ->
     * Disconnected (mode stays CHARGING — the pill shows the state).
     */
    fun usbModeFromExtras(
        connected: Boolean,
        functions: Set<String>,
        adbActive: Boolean
    ): UsbModeResult {
        if (!connected) {
            return UsbModeResult(UsbPortMode.CHARGING, "Disconnected", adbActive)
        }
        return when {
            "rndis" in functions || "ncm" in functions ->
                UsbModeResult(UsbPortMode.TETHERING, "Connected · Tethering", adbActive)
            "mtp" in functions ->
                UsbModeResult(UsbPortMode.MTP, "Connected · File transfer (MTP)", adbActive)
            "ptp" in functions ->
                UsbModeResult(UsbPortMode.PTP, "Connected · PTP", adbActive)
            "midi" in functions ->
                UsbModeResult(UsbPortMode.MIDI, "Connected · MIDI", adbActive)
            "accessory" in functions ->
                UsbModeResult(UsbPortMode.CHARGING, "Connected · Accessory", adbActive)
            else ->
                UsbModeResult(UsbPortMode.CHARGING, "Connected · Charging only", adbActive)
        }
    }

    /** "0x046D:0xC52B" — uppercase, 4 hex digits. */
    fun formatVidPid(vendorId: Int, productId: Int): String {
        val vid = vendorId.toString(16).uppercase().padStart(4, '0')
        val pid = productId.toString(16).uppercase().padStart(4, '0')
        return "0x$vid:0x$pid"
    }

    /**
     * USB class label, e.g. "HID (0x03)". UsbConstants values; 0 means
     * the class is defined at interface level, not on the device.
     */
    fun usbClassLabel(deviceClass: Int): String = when (deviceClass) {
        0 -> "Defined at interface (0x00)"
        1 -> "Audio (0x01)"
        2 -> "Communications (0x02)"
        3 -> "HID (0x03)"
        5 -> "Physical (0x05)"
        6 -> "Image (0x06)"
        7 -> "Printer (0x07)"
        8 -> "Mass Storage (0x08)"
        9 -> "Hub (0x09)"
        10 -> "CDC Data (0x0A)"
        11 -> "Smart Card (0x0B)"
        13 -> "Content Security (0x0D)"
        14 -> "Video (0x0E)"
        15 -> "Personal Healthcare (0x0F)"
        16 -> "Audio/Video (0x10)"
        220 -> "Diagnostic (0xDC)"
        224 -> "Wireless Controller (0xE0)"
        239 -> "Miscellaneous (0xEF)"
        254 -> "Application Specific (0xFE)"
        255 -> "Vendor Specific (0xFF)"
        else -> "Class 0x${deviceClass.toString(16).uppercase().padStart(2, '0')}"
    }
}
