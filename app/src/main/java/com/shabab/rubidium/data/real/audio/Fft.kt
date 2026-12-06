package com.shabab.rubidium.data.real.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin frequency analysis (W5.6). No Android imports: every function
 * here is unit-tested on the JVM without a device.
 *
 * Conventions (kept identical to the W5 loopback code this replaces, so
 * existing SNR numbers do not silently change scale):
 * - Magnitudes are normalised by n/2, i.e. a full-scale sine of amplitude A
 *   reads ~A/2 at its bin (energy splits across the ±k bins).
 * - [fftMagnitudes] returns bins 0..n/2-1 only (single-sided spectrum).
 */

/** Hann window of [size] samples: 0.5 * (1 - cos(2*pi*i/(size-1))). */
fun hannWindow(size: Int): DoubleArray =
    DoubleArray(size) { i -> 0.5 * (1.0 - cos(2.0 * PI * i / (size - 1).coerceAtLeast(1))) }

/**
 * Radix-2 Cooley-Tukey FFT magnitudes. [input] length MUST be a power of
 * two; [applyHann] multiplies the input by a Hann window first (the
 * default — a raw rectangular window leaks a sweep's energy across bins).
 * Returns single-sided magnitudes, normalised by n/2.
 */
fun fftMagnitudes(input: DoubleArray, applyHann: Boolean = true): DoubleArray {
    val n = input.size
    require(n > 0 && (n and (n - 1)) == 0) { "FFT size must be a power of two, was $n" }
    val re = DoubleArray(n)
    val im = DoubleArray(n)
    if (applyHann) {
        val window = hannWindow(n)
        for (i in 0 until n) re[i] = input[i] * window[i]
    } else {
        input.copyInto(re)
    }
    // Bit-reversal permutation.
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
            val tr = re[i]; re[i] = re[j]; re[j] = tr
            val ti = im[i]; im[i] = im[j]; im[j] = ti
        }
    }
    // Butterfly passes.
    var len = 2
    while (len <= n) {
        val ang = -2.0 * PI / len
        val wlenRe = cos(ang)
        val wlenIm = sin(ang)
        var i = 0
        while (i < n) {
            var wRe = 1.0
            var wIm = 0.0
            for (k in 0 until len / 2) {
                val uRe = re[i + k]
                val uIm = im[i + k]
                val vRe = re[i + k + len / 2] * wRe - im[i + k + len / 2] * wIm
                val vIm = re[i + k + len / 2] * wIm + im[i + k + len / 2] * wRe
                re[i + k] = uRe + vRe
                im[i + k] = uIm + vIm
                re[i + k + len / 2] = uRe - vRe
                im[i + k + len / 2] = uIm - vIm
                val nextRe = wRe * wlenRe - wIm * wlenIm
                wIm = wRe * wlenIm + wIm * wlenRe
                wRe = nextRe
            }
            i += len
        }
        len = len shl 1
    }
    return DoubleArray(n / 2) { idx ->
        sqrt(re[idx] * re[idx] + im[idx] * im[idx]) / (n / 2.0)
    }
}

/** Magnitude (linear, same normalisation as [fftMagnitudes]) to dB. */
fun magnitudeToDb(magnitude: Double, floor: Double = 1e-8): Double =
    20.0 * log10(max(magnitude, floor))

/**
 * RMS magnitude of [magnitudes] across the bins covering [lowHz]..[highHz]
 * at [sampleRate] with [fftSize]. This is the per-band energy used by the
 * loopback response: the square root of the mean squared bin magnitude,
 * so it scales like an amplitude, not like a power sum.
 */
fun bandEnergy(
    magnitudes: DoubleArray,
    sampleRate: Int,
    fftSize: Int,
    lowHz: Double,
    highHz: Double
): Double {
    val freqPerBin = sampleRate.toDouble() / fftSize.toDouble()
    val kMin = max(1, (lowHz / freqPerBin).toInt())
    val kMax = minOf(magnitudes.size - 1, (highHz / freqPerBin).toInt())
    if (kMax < kMin) return 0.0
    var sumSq = 0.0
    for (k in kMin..kMax) sumSq += magnitudes[k] * magnitudes[k]
    return sqrt(sumSq / (kMax - kMin + 1))
}

/**
 * Goertzel single-frequency energy: the magnitude of [samples] at
 * [targetFreqHz], same n/2 normalisation as [fftMagnitudes] (with a Hann
 * window applied, matching the FFT path). Use for one-bin questions
 * ("is there a 1 kHz tone?") instead of a full FFT.
 */
fun goertzelMagnitude(
    samples: DoubleArray,
    sampleRate: Int,
    targetFreqHz: Double
): Double {
    val n = samples.size
    require(n > 0) { "Goertzel needs at least one sample" }
    val window = hannWindow(n)
    val omega = 2.0 * PI * targetFreqHz / sampleRate
    val coeff = 2.0 * cos(omega)
    var sPrev = 0.0
    var sPrev2 = 0.0
    for (i in 0 until n) {
        val s = samples[i] * window[i] + coeff * sPrev - sPrev2
        sPrev2 = sPrev
        sPrev = s
    }
    val real = sPrev - sPrev2 * cos(omega)
    val imag = sPrev2 * sin(omega)
    return sqrt(real * real + imag * imag) / (n / 2.0)
}
