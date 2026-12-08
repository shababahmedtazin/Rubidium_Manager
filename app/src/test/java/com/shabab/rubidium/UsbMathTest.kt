package com.shabab.rubidium

import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.real.connectivity.UsbMath
import org.junit.Assert.assertEquals
import org.junit.Test

/** W6.5 — USB math: mode from USB_STATE extras, class labels, VID:PID. */
class UsbMathTest {

    @Test
    fun `mode from extras follows prompt priority`() {
        val tethering = UsbMath.usbModeFromExtras(true, setOf("rndis"), false)
        assertEquals(UsbPortMode.TETHERING, tethering.mode)
        val ncm = UsbMath.usbModeFromExtras(true, setOf("ncm"), false)
        assertEquals(UsbPortMode.TETHERING, ncm.mode)
        val mtp = UsbMath.usbModeFromExtras(true, setOf("mtp"), false)
        assertEquals(UsbPortMode.MTP, mtp.mode)
        assertEquals("Connected · File transfer (MTP)", mtp.connectedState)
        val ptp = UsbMath.usbModeFromExtras(true, setOf("ptp"), false)
        assertEquals(UsbPortMode.PTP, ptp.mode)
        val midi = UsbMath.usbModeFromExtras(true, setOf("midi"), false)
        assertEquals(UsbPortMode.MIDI, midi.mode)
        val charging = UsbMath.usbModeFromExtras(true, emptySet(), false)
        assertEquals(UsbPortMode.CHARGING, charging.mode)
        assertEquals("Connected · Charging only", charging.connectedState)
        val disconnected = UsbMath.usbModeFromExtras(false, emptySet(), false)
        assertEquals("Disconnected", disconnected.connectedState)
    }

    @Test
    fun `adb flag passes through`() {
        val result = UsbMath.usbModeFromExtras(true, setOf("mtp", "adb"), true)
        assertEquals(true, result.isAdbActive)
        assertEquals(UsbPortMode.MTP, result.mode)
    }

    @Test
    fun `vid pid formatter`() {
        assertEquals("0x046D:0xC52B", UsbMath.formatVidPid(0x046D, 0xC52B))
        assertEquals("0x0781:0x55AE", UsbMath.formatVidPid(0x0781, 0x55AE))
        assertEquals("0x0001:0x0002", UsbMath.formatVidPid(1, 2))
    }

    @Test
    fun `usb class labels`() {
        assertEquals("HID (0x03)", UsbMath.usbClassLabel(3))
        assertEquals("Mass Storage (0x08)", UsbMath.usbClassLabel(8))
        assertEquals("Audio (0x01)", UsbMath.usbClassLabel(1))
        assertEquals("Vendor Specific (0xFF)", UsbMath.usbClassLabel(255))
        assertEquals("Defined at interface (0x00)", UsbMath.usbClassLabel(0))
        assertEquals("Class 0x63", UsbMath.usbClassLabel(99))
    }
}
