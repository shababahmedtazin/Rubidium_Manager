package com.shabab.rubidium

import com.shabab.rubidium.data.model.BluetoothDeviceIconKind
import com.shabab.rubidium.data.real.connectivity.BluetoothMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** W6.2 — Bluetooth math: icon mapping, masking, merge, profile labels. */
class BluetoothMathTest {

    @Test
    fun `icon kind from full class value`() {
        assertEquals(BluetoothDeviceIconKind.HEADPHONES, BluetoothMath.iconKindForDeviceClass(1048))
        assertEquals(BluetoothDeviceIconKind.SPEAKER, BluetoothMath.iconKindForDeviceClass(1044))
        assertEquals(BluetoothDeviceIconKind.SPEAKER, BluetoothMath.iconKindForDeviceClass(1052))
        assertEquals(BluetoothDeviceIconKind.CAR, BluetoothMath.iconKindForDeviceClass(1056))
        assertEquals(BluetoothDeviceIconKind.WATCH, BluetoothMath.iconKindForDeviceClass(1792))
        assertEquals(BluetoothDeviceIconKind.CONTROLLER, BluetoothMath.iconKindForDeviceClass(1280))
        assertEquals(BluetoothDeviceIconKind.PHONE, BluetoothMath.iconKindForDeviceClass(516))
        assertEquals(BluetoothDeviceIconKind.COMPUTER, BluetoothMath.iconKindForDeviceClass(268))
        assertEquals(BluetoothDeviceIconKind.HEALTH, BluetoothMath.iconKindForDeviceClass(2304))
        assertEquals(BluetoothDeviceIconKind.OTHER, BluetoothMath.iconKindForDeviceClass(7936))
        assertEquals(BluetoothDeviceIconKind.OTHER, BluetoothMath.iconKindForDeviceClass(0))
    }

    @Test
    fun `audio-video default is headphones`() {
        assertEquals(BluetoothDeviceIconKind.HEADPHONES, BluetoothMath.iconKindForDeviceClass(1024))
    }

    @Test
    fun `address mask keeps last two octets`() {
        assertEquals(
            "••:••:••:••:EE:FF",
            BluetoothMath.maskBluetoothAddress("AA:BB:CC:DD:EE:FF")
        )
        assertEquals("••:••", BluetoothMath.maskBluetoothAddress("not-an-address"))
    }

    @Test
    fun `profile labels use verified constants`() {
        assertEquals("HFP", BluetoothMath.profileLabel(1))
        assertEquals("A2DP", BluetoothMath.profileLabel(2))
        assertEquals("GATT", BluetoothMath.profileLabel(7))
        assertEquals("GATT Server", BluetoothMath.profileLabel(8))
        assertEquals("SAP", BluetoothMath.profileLabel(10))
        assertEquals("HID Device", BluetoothMath.profileLabel(19))
        assertEquals("Hearing Aid", BluetoothMath.profileLabel(21))
        assertEquals("LE Audio", BluetoothMath.profileLabel(22))
        assertEquals("Profile 99", BluetoothMath.profileLabel(99))
    }

    @Test
    fun `bond state labels`() {
        assertEquals("Bonded", BluetoothMath.bondStateLabel(12))
        assertEquals("Bonding", BluetoothMath.bondStateLabel(11))
        assertEquals("Not bonded", BluetoothMath.bondStateLabel(10))
    }

    @Test
    fun `device type labels use verified constants`() {
        assertEquals("Unknown", BluetoothMath.deviceTypeLabel(0))
        assertEquals("Classic", BluetoothMath.deviceTypeLabel(1))
        assertEquals("LE", BluetoothMath.deviceTypeLabel(2))
        assertEquals("Dual", BluetoothMath.deviceTypeLabel(3))
        assertEquals("Unknown", BluetoothMath.deviceTypeLabel(99))
    }

    @Test
    fun `adapter state labels use verified constants`() {
        assertEquals("Off", BluetoothMath.adapterStateLabel(10))
        assertEquals("Turning on…", BluetoothMath.adapterStateLabel(11))
        assertEquals("On", BluetoothMath.adapterStateLabel(12))
        assertEquals("Turning off…", BluetoothMath.adapterStateLabel(13))
        assertEquals("Unknown", BluetoothMath.adapterStateLabel(0))
    }

    @Test
    fun `LE Audio label uses FEATURE_SUPPORTED equals 10`() {
        assertEquals("Supported", BluetoothMath.leAudioSupportedLabel(10))
        assertEquals("Not supported", BluetoothMath.leAudioSupportedLabel(11))
        assertEquals("Not supported", BluetoothMath.leAudioSupportedLabel(0))
    }

    @Test
    fun `scan merge dedupes by address and keeps newest rssi`() {
        val existing = listOf(
            BluetoothMath.ScannedBtDevice("AA:BB", "Buds", 0, -70, 1000L),
            BluetoothMath.ScannedBtDevice("CC:DD", "Watch", 0, -80, 1000L)
        )
        val incoming = listOf(
            BluetoothMath.ScannedBtDevice("AA:BB", null, 0, -55, 2000L),
            BluetoothMath.ScannedBtDevice("EE:FF", "Spk", 0, -65, 2000L)
        )
        val merged = BluetoothMath.mergeScanResults(existing, incoming)
        assertEquals(listOf("AA:BB", "EE:FF", "CC:DD"), merged.map { it.address })
        assertEquals("Buds", merged.first { it.address == "AA:BB" }.name)
        assertEquals(-55, merged.first { it.address == "AA:BB" }.rssiDbm)
    }

    @Test
    fun `uuid short form hints`() {
        assertEquals("A2DP", BluetoothMath.profileHintForUuidShortForm(0x110B))
        assertEquals("HFP", BluetoothMath.profileHintForUuidShortForm(0x111E))
        assertEquals("AVRCP", BluetoothMath.profileHintForUuidShortForm(0x110E))
        assertNull(BluetoothMath.profileHintForUuidShortForm(0x9999))
    }
}
