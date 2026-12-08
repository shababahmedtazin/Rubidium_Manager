package com.shabab.rubidium

import com.shabab.rubidium.data.model.WifiNetworkEntry
import com.shabab.rubidium.data.real.connectivity.WifiMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W6.1 — Wi-Fi math must match the prompt rules and the AOSP formulas. */
class WifiMathTest {

    @Test
    fun `band and channel for 2_4 GHz`() {
        assertEquals("2.4 GHz", WifiMath.bandForFrequencyMhz(2412))
        assertEquals(1, WifiMath.channelForFrequencyMhz(2412))
        assertEquals(6, WifiMath.channelForFrequencyMhz(2437))
        assertEquals(11, WifiMath.channelForFrequencyMhz(2462))
        assertEquals(14, WifiMath.channelForFrequencyMhz(2484))
    }

    @Test
    fun `band and channel for 5 and 6 GHz`() {
        assertEquals("5 GHz", WifiMath.bandForFrequencyMhz(5180))
        assertEquals(36, WifiMath.channelForFrequencyMhz(5180))
        assertEquals(149, WifiMath.channelForFrequencyMhz(5745))
        assertEquals("6 GHz", WifiMath.bandForFrequencyMhz(6135))
        assertEquals(37, WifiMath.channelForFrequencyMhz(6135))
        assertEquals(1, WifiMath.channelForFrequencyMhz(5955))
    }

    @Test
    fun `signal percent clamps at both ends`() {
        assertEquals(100, WifiMath.signalPercent(-50))
        assertEquals(100, WifiMath.signalPercent(-30))
        assertEquals(0, WifiMath.signalPercent(-100))
        assertEquals(0, WifiMath.signalPercent(-120))
        assertEquals(50, WifiMath.signalPercent(-75))
    }

    @Test
    fun `signal level 5 follows AOSP calculateSignalLevel`() {
        assertEquals(0, WifiMath.signalLevel5(-100))
        assertEquals(0, WifiMath.signalLevel5(-99))
        assertEquals(2, WifiMath.signalLevel5(-78))
        assertEquals(3, WifiMath.signalLevel5(-67))
        assertEquals(4, WifiMath.signalLevel5(-55))
        assertEquals(4, WifiMath.signalLevel5(-40))
    }

    @Test
    fun `security parser prefers WPA3 over WPA2 and spots WPS`() {
        assertEquals("WPA3", WifiMath.parseSecurity("[WPA3-SAE-CCMP][WPA2-PSK-CCMP][ESS]").label)
        assertEquals("WPA2", WifiMath.parseSecurity("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]").label)
        assertEquals("WPA2", WifiMath.parseSecurity("[RSN-PSK-CCMP][ESS]").label)
        assertEquals("WPA", WifiMath.parseSecurity("[WPA-PSK-TKIP][ESS]").label)
        assertEquals("WEP", WifiMath.parseSecurity("[WEP][ESS]").label)
        assertEquals("OWE", WifiMath.parseSecurity("[OWE][ESS]").label)
        assertEquals("Open", WifiMath.parseSecurity("[ESS]").label)
        assertTrue(WifiMath.parseSecurity("[WPA2-PSK-CCMP][ESS][WPS]").isWps)
    }

    @Test
    fun `standard and width labels use verified constant values`() {
        assertEquals("Wi-Fi 6 (802.11ax)", WifiMath.standardLabel(6))
        assertEquals("Wi-Fi 7 (802.11be)", WifiMath.standardLabel(8))
        assertEquals("Wi-Fi 4 (802.11n)", WifiMath.standardLabel(4))
        assertEquals("Unknown", WifiMath.standardLabel(0))
        assertEquals("Wi-Fi 6", WifiMath.generationLabel(6))
        assertEquals("160 MHz", WifiMath.channelWidthLabel(3))
        assertEquals("320 MHz", WifiMath.channelWidthLabel(5))
        assertEquals(160, WifiMath.channelWidthMhz(4))
    }

    @Test
    fun `security type labels use verified constant values`() {
        assertEquals("WPA3-Personal (SAE)", WifiMath.securityTypeLabel(4))
        assertEquals("WPA2-Personal (PSK)", WifiMath.securityTypeLabel(2))
        assertEquals("OWE (Enhanced Open)", WifiMath.securityTypeLabel(6))
        assertEquals("Passpoint", WifiMath.securityTypeLabel(11))
        assertEquals("Unknown", WifiMath.securityTypeLabel(-1))
        assertTrue(WifiMath.isPasspointSecurityType(12))
    }

    @Test
    fun `best channel 2_4 GHz picks the quiet channel`() {
        val aps = listOf(
            WifiMath.ApForBestChannel(centerFreqMhz = 2412, widthMhz = 20, levelDbm = -50),
            WifiMath.ApForBestChannel(centerFreqMhz = 2437, widthMhz = 20, levelDbm = -80)
        )
        val best = WifiMath.bestChannel2g(aps)
        assertEquals(11, best.channel)
        assertEquals("2.4 GHz", best.band)
        assertEquals(0, best.overlappingApCount)
    }

    @Test
    fun `best channel counts adjacent-channel overlap`() {
        // An AP on ch 3 (2422 MHz) overlaps candidates 1 (2412) and 6
        // (2437) — |d| 10 and 15 MHz, both <= 20 — but not 11 (2462).
        val aps = listOf(
            WifiMath.ApForBestChannel(centerFreqMhz = 2422, widthMhz = 20, levelDbm = -60)
        )
        val best = WifiMath.bestChannel2g(aps)
        assertEquals(11, best.channel)
    }

    @Test
    fun `best channel 5 GHz prefers non-DFS quiet channel`() {
        // 80 MHz AP on primary 36 is centred on 5210 MHz: it overlaps
        // candidates 36, 40, 44 and 48, so 149 wins.
        val aps = listOf(
            WifiMath.ApForBestChannel(centerFreqMhz = 5210, widthMhz = 80, levelDbm = -55)
        )
        val best = WifiMath.bestChannel5g(aps)
        assertEquals(149, best.channel)
    }

    @Test
    fun `best channel with no APs returns the first candidate`() {
        assertEquals(1, WifiMath.bestChannel2g(emptyList()).channel)
        assertEquals(36, WifiMath.bestChannel5g(emptyList()).channel)
        assertEquals(1, WifiMath.bestChannel6g(emptyList()).channel)
    }

    @Test
    fun `subnet mask from prefix`() {
        assertEquals("255.255.255.0", WifiMath.subnetMaskForPrefix(24))
        assertEquals("255.255.0.0", WifiMath.subnetMaskForPrefix(16))
        assertEquals("255.255.255.255", WifiMath.subnetMaskForPrefix(32))
        assertEquals("0.0.0.0", WifiMath.subnetMaskForPrefix(0))
        assertEquals("255.255.255.128", WifiMath.subnetMaskForPrefix(25))
        assertEquals("—", WifiMath.subnetMaskForPrefix(33))
        assertEquals("—", WifiMath.subnetMaskForPrefix(-1))
    }

    @Test
    fun `ipv4 from WifiInfo int is little-endian`() {
        // 192.168.50.142 as the int WifiInfo returns: low byte first.
        val raw = (142 shl 24) or (50 shl 16) or (168 shl 8) or 192
        assertEquals("192.168.50.142", WifiMath.ipv4FromWifiInfoInt(raw))
        assertEquals("0.0.0.0", WifiMath.ipv4FromWifiInfoInt(0))
    }

    @Test
    fun `nearby sort groups same SSID by strongest member`() {
        val entries = listOf(
            WifiNetworkEntry("a", "Home", "AA:AA", -80, 6, 2437, "2.4 GHz", "WPA2"),
            WifiNetworkEntry("b", "Cafe", "BB:BB", -60, 1, 2412, "2.4 GHz", "WPA2"),
            WifiNetworkEntry("c", "Home", "CC:CC", -55, 11, 2462, "2.4 GHz", "WPA2")
        )
        val sorted = WifiMath.sortNearbyNetworks(entries)
        assertEquals(listOf("c", "a", "b"), sorted.map { it.id })
    }
}
