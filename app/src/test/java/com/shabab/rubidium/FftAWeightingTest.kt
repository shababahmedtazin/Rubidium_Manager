package com.shabab.rubidium

import com.shabab.rubidium.data.real.audio.AWeightingFilter
import com.shabab.rubidium.data.real.audio.aWeightingMagnitudeDb
import com.shabab.rubidium.data.real.audio.fftMagnitudes
import com.shabab.rubidium.data.real.audio.goertzelMagnitude
import com.shabab.rubidium.data.real.audio.magnitudeToDb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FftAWeightingTest {

    private fun sineWave(freqHz: Double, sampleRate: Int, samples: Int, amplitude: Double = 1.0): DoubleArray {
        return DoubleArray(samples) { i ->
            amplitude * sin(2.0 * PI * freqHz * i / sampleRate)
        }
    }

    private fun steadyStateRmsRatio(freqHz: Double, sampleRate: Int, seconds: Double = 1.0): Double {
        val filter = AWeightingFilter(sampleRate)
        val total = (sampleRate * seconds).toInt()
        val warmup = (sampleRate * 0.2).toInt()
        var sumSqIn = 0.0
        var sumSqOut = 0.0
        var count = 0
        for (i in 0 until total) {
            val x = sin(2.0 * PI * freqHz * i / sampleRate)
            val y = filter.process(x.toFloat()).toDouble()
            if (i >= warmup) {
                sumSqIn += x * x
                sumSqOut += y * y
                count += 1
            }
        }
        return sqrt(sumSqOut / count) / sqrt(sumSqIn / count)
    }

    @Test
    fun `fft peak bin matches sine frequency`() {
        val sampleRate = 48_000
        val n = 4096
        // 996.09375 Hz lands exactly on bin 85 (85 * 48000 / 4096).
        val freq = 85.0 * sampleRate / n
        val mags = fftMagnitudes(sineWave(freq, sampleRate, n))
        var peakBin = 0
        var peakMag = 0.0
        for (i in mags.indices) {
            if (mags[i] > peakMag) {
                peakMag = mags[i]
                peakBin = i
            }
        }
        assertEquals(85, peakBin)
        // Amplitude 1.0 sine, n/2 normalisation, Hann coherent gain 0.5.
        assertEquals(0.5, peakMag, 0.05)
    }

    @Test
    fun `fft magnitude to db`() {
        assertEquals(-6.02, magnitudeToDb(0.5), 0.05)
        assertEquals(0.0, magnitudeToDb(1.0), 0.01)
        assertEquals(-20.0, magnitudeToDb(0.1), 0.01)
    }

    @Test
    fun `goertzel agrees with fft on same sine`() {
        val sampleRate = 48_000
        val n = 4096
        val freq = 85.0 * sampleRate / n
        val samples = sineWave(freq, sampleRate, n)
        val fftPeak = fftMagnitudes(samples).maxOrNull() ?: 0.0
        val goertzel = goertzelMagnitude(samples, sampleRate, freq)
        assertEquals(fftPeak, goertzel, fftPeak * 0.10)
        // Off-frequency: Goertzel at 3 kHz on a 996 Hz sine is far weaker.
        val off = goertzelMagnitude(samples, sampleRate, 3000.0)
        assertTrue("off-frequency Goertzel $off should be < 10% of peak $fftPeak", off < fftPeak * 0.10)
    }

    @Test
    fun `a-weighting analog magnitude at spot frequencies`() {
        assertEquals(0.0, aWeightingMagnitudeDb(1000.0), 0.1)
        assertEquals(-19.1, aWeightingMagnitudeDb(100.0), 0.5)
        assertEquals(-2.5, aWeightingMagnitudeDb(10_000.0), 0.5)
        assertEquals(-39.4, aWeightingMagnitudeDb(20.0), 1.0)
    }

    @Test
    fun `a-weighting filter gain at 1khz is 0db`() {
        val ratio = steadyStateRmsRatio(1000.0, 48_000)
        val db = 20.0 * log10(ratio)
        assertEquals(0.0, db, 0.5)
    }

    @Test
    fun `a-weighting filter attenuates 100hz by about 19db`() {
        val ratio = steadyStateRmsRatio(100.0, 48_000)
        val db = 20.0 * log10(ratio)
        assertEquals(-19.1, db, 1.5)
    }

    @Test
    fun `a-weighting filter gain at 10khz is about minus 2 point 5db`() {
        val ratio = steadyStateRmsRatio(10_000.0, 48_000)
        val db = 20.0 * log10(ratio)
        assertEquals(-2.5, db, 1.5)
    }

    @Test
    fun `a-weighting filter is silent on silence and resets cleanly`() {
        val filter = AWeightingFilter(48_000)
        repeat(1000) { assertEquals(0f, filter.process(0f)) }
        filter.process(1f)
        filter.reset()
        assertEquals(0f, filter.process(0f))
    }
}
