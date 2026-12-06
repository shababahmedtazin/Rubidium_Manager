package com.shabab.rubidium

import com.shabab.rubidium.data.real.audio.LOOPBACK_BAND_CENTERS_HZ
import com.shabab.rubidium.data.real.audio.LoopbackVerdict
import com.shabab.rubidium.data.real.audio.analyzeLoopback
import com.shabab.rubidium.data.real.audio.bandTimeWindow
import com.shabab.rubidium.data.real.audio.evaluateLoopback
import com.shabab.rubidium.data.real.audio.sweepTimeAtFreq
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopbackAnalysisTest {

    @Test
    fun `band centers are 24 log-spaced 300 to 12000`() {
        assertEquals(24, LOOPBACK_BAND_CENTERS_HZ.size)
        assertEquals(300, LOOPBACK_BAND_CENTERS_HZ.first())
        assertEquals(12000, LOOPBACK_BAND_CENTERS_HZ.last())
        for (i in 1 until LOOPBACK_BAND_CENTERS_HZ.size) {
            assertTrue(LOOPBACK_BAND_CENTERS_HZ[i] > LOOPBACK_BAND_CENTERS_HZ[i - 1])
        }
        // Roughly equal log steps (ratio 40^(1/23) ~ 1.174).
        val ratio = LOOPBACK_BAND_CENTERS_HZ[1].toDouble() / LOOPBACK_BAND_CENTERS_HZ[0]
        assertEquals(1.174, ratio, 0.01)
    }

    @Test
    fun `sweep time at 1khz in a 4s sweep`() {
        // t = 4 * ln(1000/300) / ln(40) = 1.305 s.
        assertEquals(1.305, sweepTimeAtFreq(1000.0, 4.0), 0.01)
        assertEquals(0.0, sweepTimeAtFreq(300.0, 4.0), 0.001)
        assertEquals(4.0, sweepTimeAtFreq(12000.0, 4.0), 0.001)
    }

    @Test
    fun `band time windows tile the sweep and contain their center`() {
        var prevEnd = 0.0
        for (i in LOOPBACK_BAND_CENTERS_HZ.indices) {
            val (start, end) = bandTimeWindow(i, 4.0)
            assertTrue("band $i starts at $start, expected >= $prevEnd", start >= prevEnd - 1e-9)
            assertTrue("band $i ends $end after start $start", end > start)
            val centerTime = sweepTimeAtFreq(LOOPBACK_BAND_CENTERS_HZ[i].toDouble(), 4.0)
            assertTrue("center time $centerTime outside [$start, $end]", centerTime in start..end)
            prevEnd = end
        }
        assertEquals(4.0, prevEnd, 0.001)
    }

    @Test
    fun `verdict pass when all bands strong`() {
        val ev = evaluateLoopback(List(24) { 20f })
        assertEquals(LoopbackVerdict.PASS, ev.verdict)
        assertEquals(20f, ev.peakSnrDb)
        assertEquals(20f, ev.medianSnrDb)
        assertTrue(ev.deadBandIndices.isEmpty())
        assertEquals(null, ev.rollOffFreqHz)
    }

    @Test
    fun `verdict inconclusive when peak snr below 12db`() {
        val ev = evaluateLoopback(List(24) { 10f })
        assertEquals(LoopbackVerdict.INCONCLUSIVE, ev.verdict)
        assertEquals(10f, ev.peakSnrDb)
    }

    @Test
    fun `verdict fail on two adjacent dead bands`() {
        val bands = MutableList(24) { 20f }
        bands[10] = -5f
        bands[11] = -5f
        val ev = evaluateLoopback(bands)
        assertEquals(LoopbackVerdict.FAIL, ev.verdict)
        assertEquals(listOf(10, 11), ev.deadBandIndices)
    }

    @Test
    fun `single isolated dead band still passes`() {
        val bands = MutableList(24) { 20f }
        bands[10] = -5f
        val ev = evaluateLoopback(bands)
        assertEquals(LoopbackVerdict.PASS, ev.verdict)
        assertEquals(listOf(10), ev.deadBandIndices)
    }

    @Test
    fun `roll-off is the corner where the high end stays down`() {
        val bands = MutableList(24) { 20f }
        bands[20] = -5f
        bands[21] = -5f
        bands[22] = -5f
        bands[23] = -5f
        val ev = evaluateLoopback(bands)
        assertEquals(LoopbackVerdict.FAIL, ev.verdict)
        assertEquals(LOOPBACK_BAND_CENTERS_HZ[20], ev.rollOffFreqHz)
    }

    @Test
    fun `roll-off is null when a dip recovers`() {
        val bands = MutableList(24) { 20f }
        bands[10] = 5f
        val ev = evaluateLoopback(bands)
        assertEquals(null, ev.rollOffFreqHz)
    }

    @Test
    fun `analyzeLoopback detects a swept sine and passes`() {
        val sampleRate = 48_000
        val sweepSec = 4.0
        // Quiet noise floor: tiny 50 Hz hum at -50 dBFS amplitude.
        val ambient = ShortArray(sampleRate) { i ->
            (sin(2.0 * PI * 50.0 * i / sampleRate) * 100.0).toInt().toShort()
        }
        // Log sweep 300 Hz -> 12 kHz, amplitude 12000 (~-8 dBFS).
        val total = (sampleRate * sweepSec).toInt()
        val ratio = 12000.0 / 300.0
        var phase = 0.0
        val sweep = ShortArray(total) { idx ->
            val tFrac = idx.toDouble() / total
            val freq = 300.0 * Math.pow(ratio, tFrac)
            phase += 2.0 * PI * freq / sampleRate
            (sin(phase) * 12000.0).toInt().toShort()
        }
        val result = analyzeLoopback(ambient, sweep, sampleRate, sweepSec)
        assertEquals(24, result.bands.size)
        assertTrue("peak SNR ${result.evaluation.peakSnrDb} should exceed 12 dB",
            result.evaluation.peakSnrDb > 12f)
        assertEquals(LoopbackVerdict.PASS, result.evaluation.verdict)
        assertTrue("curve CSV should list 24 bands",
            result.curveCsv.split(",").size == 24)
    }

    @Test
    fun `analyzeLoopback on silence is inconclusive`() {
        val sampleRate = 48_000
        val result = analyzeLoopback(
            ShortArray(sampleRate),
            ShortArray((sampleRate * 4.0).toInt()),
            sampleRate,
            4.0
        )
        assertEquals(LoopbackVerdict.INCONCLUSIVE, result.evaluation.verdict)
    }
}
