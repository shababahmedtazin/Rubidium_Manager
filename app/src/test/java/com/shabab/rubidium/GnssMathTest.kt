package com.shabab.rubidium

import com.shabab.rubidium.data.model.GnssConstellationKind
import com.shabab.rubidium.data.real.connectivity.GnssMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W6.4 — GNSS math: constellations, carrier bands, fix state machine. */
class GnssMathTest {

    @Test
    fun `constellation mapping uses verified constants`() {
        assertEquals(GnssConstellationKind.GPS, GnssMath.constellationKind(1))
        assertEquals(GnssConstellationKind.SBAS, GnssMath.constellationKind(2))
        assertEquals(GnssConstellationKind.GLONASS, GnssMath.constellationKind(3))
        assertEquals(GnssConstellationKind.QZSS, GnssMath.constellationKind(4))
        assertEquals(GnssConstellationKind.BEIDOU, GnssMath.constellationKind(5))
        assertEquals(GnssConstellationKind.GALILEO, GnssMath.constellationKind(6))
        assertEquals(GnssConstellationKind.NAVIC, GnssMath.constellationKind(7))
    }

    @Test
    fun `prn labels`() {
        assertEquals("G04", GnssMath.prnLabel(GnssConstellationKind.GPS, 4))
        assertEquals("E11", GnssMath.prnLabel(GnssConstellationKind.GALILEO, 11))
        assertEquals("R02", GnssMath.prnLabel(GnssConstellationKind.GLONASS, 2))
        assertEquals("C21", GnssMath.prnLabel(GnssConstellationKind.BEIDOU, 21))
        assertEquals("J02", GnssMath.prnLabel(GnssConstellationKind.QZSS, 2))
        assertEquals("I06", GnssMath.prnLabel(GnssConstellationKind.NAVIC, 6))
        assertEquals("S131", GnssMath.prnLabel(GnssConstellationKind.SBAS, 131))
    }

    @Test
    fun `carrier band labels per constellation`() {
        assertEquals("L1", GnssMath.carrierBandLabel(GnssConstellationKind.GPS, 1_575_420_000f))
        assertEquals("L5", GnssMath.carrierBandLabel(GnssConstellationKind.GPS, 1_176_450_000f))
        assertEquals("L2", GnssMath.carrierBandLabel(GnssConstellationKind.GPS, 1_227_600_000f))
        assertEquals("E1", GnssMath.carrierBandLabel(GnssConstellationKind.GALILEO, 1_575_420_000f))
        assertEquals("E5a", GnssMath.carrierBandLabel(GnssConstellationKind.GALILEO, 1_176_450_000f))
        assertEquals("E5b", GnssMath.carrierBandLabel(GnssConstellationKind.GALILEO, 1_207_140_000f))
        assertEquals("G1", GnssMath.carrierBandLabel(GnssConstellationKind.GLONASS, 1_602_000_000f))
        assertEquals("G2", GnssMath.carrierBandLabel(GnssConstellationKind.GLONASS, 1_246_000_000f))
        assertEquals("B1I", GnssMath.carrierBandLabel(GnssConstellationKind.BEIDOU, 1_561_098_000f))
        assertEquals("B2a", GnssMath.carrierBandLabel(GnssConstellationKind.BEIDOU, 1_176_450_000f))
        assertEquals("—", GnssMath.carrierBandLabel(GnssConstellationKind.GPS, 900_000_000f))
    }

    @Test
    fun `dual frequency detection`() {
        assertTrue(GnssMath.isDualFrequencyBand("L5"))
        assertTrue(GnssMath.isDualFrequencyBand("E5a"))
        assertTrue(GnssMath.isDualFrequencyBand("B2a"))
        assertFalse(GnssMath.isDualFrequencyBand("L1"))
        assertFalse(GnssMath.isDualFrequencyBand("—"))
    }

    @Test
    fun `fix state machine transitions`() {
        val off = GnssMath.nextFixState(GnssMath.FixState.FIX, false, true, 0L)
        assertEquals(GnssMath.FixState.OFF, off)
        val searching = GnssMath.nextFixState(GnssMath.FixState.OFF, true, false, 0L)
        assertEquals(GnssMath.FixState.SEARCHING, searching)
        val fix = GnssMath.nextFixState(GnssMath.FixState.SEARCHING, true, true, 2_000L)
        assertEquals(GnssMath.FixState.FIX, fix)
        // 5–10 s: hysteresis, previous state holds.
        val hold = GnssMath.nextFixState(GnssMath.FixState.FIX, true, true, 7_000L)
        assertEquals(GnssMath.FixState.FIX, hold)
        val lost = GnssMath.nextFixState(GnssMath.FixState.FIX, true, true, 11_000L)
        assertEquals(GnssMath.FixState.LOST, lost)
    }

    @Test
    fun `ms to kmh`() {
        assertEquals(36f, GnssMath.msToKmh(10f), 0.001f)
    }
}
