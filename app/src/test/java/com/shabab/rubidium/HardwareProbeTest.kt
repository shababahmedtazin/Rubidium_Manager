package com.shabab.rubidium

import com.shabab.rubidium.data.real.hardware.HardwareProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * W2.5 — the Overview / Components probe parsers must turn real
 * /proc and getprop text into the exact rows the modules show.
 * All pure JVM tests, no device needed.
 */
class HardwareProbeTest {

    @Test
    fun `asound cards parse short names`() {
        val text = """
             0 [WCD9385        ]: WCD9385 - WCD9385
                                  Qualcomm WCD9385
             1 [HDMI           ]: HDMI - HDMI
                                  Dummy HDMI
        """.trimIndent()
        assertEquals(listOf("WCD9385", "HDMI"), HardwareProbe.parseAsoundCards(text))
        assertEquals(emptyList<String>(), HardwareProbe.parseAsoundCards(""))
        assertEquals(emptyList<String>(), HardwareProbe.parseAsoundCards("no cards here\n"))
    }

    @Test
    fun `proc modules parse first column`() {
        val text = """
            goodix_brl 245760 0 - Live 0x0000000000000000
            bmi323_spi 163840 0 - Live 0x0000000000000000
            snd_soc_wcd938x 425984 2 - Live 0x0000000000000000
        """.trimIndent()
        assertEquals(
            listOf("goodix_brl", "bmi323_spi", "snd_soc_wcd938x"),
            HardwareProbe.parseProcModules(text)
        )
        assertEquals(emptyList<String>(), HardwareProbe.parseProcModules(""))
    }

    @Test
    fun `prop matcher skips interfaces flags and blanks`() {
        val props = mapOf(
            "wifi.interface" to "wlan0",
            "ro.boot.wlan" to "wlan0",
            "ro.vendor.wifi.chip" to "WCN7851",
            "ro.vendor.charger.present" to "true",
            "ro.vendor.pmic.model" to "PM7550",
            "ro.boot.empty" to "   ",
            "ro.vendor.audio.amp" to "tfa98xx"
        )
        // "wlan0" is an interface name, not a chip — skipped.
        assertEquals("WCN7851", HardwareProbe.firstPropValue(props, "wlan", "wifi"))
        // "true" is a bare flag, not a chip — skipped.
        assertNull(HardwareProbe.firstPropValue(props, "charger"))
        assertEquals("PM7550", HardwareProbe.firstPropValue(props, "pmic"))
        assertEquals("tfa98xx", HardwareProbe.firstPropValue(props, "amp"))
        assertNull(HardwareProbe.firstPropValue(props, "nonexistent"))
        assertNull(HardwareProbe.firstPropValue(emptyMap(), "wlan"))
    }

    @Test
    fun `i2c entries parse bus and address`() {
        assertEquals("2" to "0049", HardwareProbe.parseI2cEntry("2-0049"))
        assertEquals("1" to "0c", HardwareProbe.parseI2cEntry("1-000c"))
        assertNull(HardwareProbe.parseI2cEntry("i2c-1"))
        assertNull(HardwareProbe.parseI2cEntry("delete_device"))
        assertNull(HardwareProbe.parseI2cEntry(""))
        assertNull(HardwareProbe.parseI2cEntry("2-004g"))
    }

    @Test
    fun `detected counter counts only true rows`() {
        assertEquals(3, HardwareProbe.countDetected(listOf(true, false, true, true, false)))
        assertEquals(0, HardwareProbe.countDetected(emptyList()))
        assertEquals(0, HardwareProbe.countDetected(listOf(false, false)))
    }
}
