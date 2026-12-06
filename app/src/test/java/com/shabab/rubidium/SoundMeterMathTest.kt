package com.shabab.rubidium

import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Sound meter dB math (W5.6): displayed dB = dBFS + 90 + calibration
 * offset; the average is the energy mean, 10*log10(mean energy), NOT the
 * arithmetic mean of dB values (which understates loud passages).
 */
class SoundMeterMathTest {

    /** dBFS from RMS of 16-bit PCM samples. */
    internal fun dbfsFromRms(rms: Double): Double = 20.0 * log10(rms / 32768.0)

    /** Displayed dB for a frame (the +90 anchor, plus the persisted offset). */
    internal fun displayedDb(dbfs: Double, offsetDb: Double): Double = dbfs + 90.0 + offsetDb

    /** Energy-mean average of per-frame displayed dB values. */
    internal fun energyMeanDb(valuesDb: List<Double>): Double {
        require(valuesDb.isNotEmpty())
        val meanEnergy = valuesDb.sumOf { Math.pow(10.0, it / 10.0) } / valuesDb.size
        return 10.0 * log10(meanEnergy)
    }

    @Test
    fun `full scale rms is 0 dbfs and 90 db displayed`() {
        assertEquals(0.0, dbfsFromRms(32768.0), 0.01)
        assertEquals(90.0, displayedDb(0.0, 0.0), 0.01)
    }

    @Test
    fun `tenth scale rms is minus 20 dbfs and 70 db displayed`() {
        assertEquals(-20.0, dbfsFromRms(3276.8), 0.05)
        assertEquals(70.0, displayedDb(-20.0, 0.0), 0.05)
    }

    @Test
    fun `calibration offset shifts the displayed value`() {
        assertEquals(75.0, displayedDb(-20.0, 5.0), 0.01)
        assertEquals(65.0, displayedDb(-20.0, -5.0), 0.01)
    }

    @Test
    fun `energy mean average beats arithmetic mean on loud passages`() {
        // 40 dB and 50 dB: arithmetic mean 45 dB, energy mean ~47.4 dB.
        val values = listOf(40.0, 50.0)
        assertEquals(47.4, energyMeanDb(values), 0.1)
        assertEquals(45.0, values.average(), 0.01)
    }

    @Test
    fun `energy mean of identical values is the value itself`() {
        assertEquals(60.0, energyMeanDb(listOf(60.0, 60.0, 60.0)), 0.01)
    }
}
