package com.shabab.rubidium.data.real.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A-weighting (IEC 61672) as a cascade of three biquads (W5.6, sound
 * meter). Pure Kotlin, no Android imports — unit-tested on the JVM.
 *
 * Design: the analog A-weighting prototype (corner frequencies in Hz,
 * converted to rad/s — the RA formula's constants are Hz, not rad/s;
 * using them raw as poles under-attenuates 100 Hz by ~17 dB, which the
 * unit test caught)
 *   H(s) = (2π·12194)²·s^4 /
 *     ((s+2π·12194)^2 (s+2π·20.6)^2 (s+2π·107.7)(s+2π·737.9))
 * (normalised to 0 dB at 1 kHz) is mapped with the bilinear transform
 * s = 2*fs*(1-z^-1)/(1+z^-1):
 * - each zero at s=0 lands on z=1; the four zeros give (1-z^-1)^4, and
 *   because there are six poles but only four zeros, the mapping also
 *   leaves a (1+z^-1)^2 factor — so the numerators are [1,-2,1] for the
 *   two double-pole sections and [1,2,1] for the (-107.7,-737.9) section;
 *   (giving all three sections [1,-2,1] would invent two extra DC zeros
 *   and over-attenuate the low end by ~20 dB — caught by the unit test);
 * - each real pole p lands on z = (2*fs+p)/(2*fs-p), inside the unit circle;
 * - poles pair up as (-12194,-12194), (-20.6,-20.6), (-107.7,-737.9);
 * - the overall gain is set so |H| = 1 at 1 kHz (measured from the cascade
 *   itself, not from a table, so it cannot drift from the coefficients).
 * At 48 kHz the bilinear warping at 1 kHz is ~0.01 dB; the spot checks in
 * AWeightingTest pin 100 Hz ≈ -19.1 dB, 1 kHz ≈ 0 dB, 10 kHz ≈ -2.5 dB.
 * Near Nyquist the digital response dives below the analog curve (the
 * (1+z^-1)^2 zero) — a known property of this standard design; the meter
 * only claims spot accuracy in the speech band.
 */

/** Analog A-weighting magnitude in dB at [freqHz] (IEC 61672 formula). */
fun aWeightingMagnitudeDb(freqHz: Double): Double {
    val f2 = freqHz * freqHz
    val ra = (12194.0 * 12194.0 * f2 * f2) /
        ((f2 + 20.6 * 20.6) *
            sqrt((f2 + 107.7 * 107.7) * (f2 + 737.9 * 737.9)) *
            (f2 + 12194.0 * 12194.0))
    return 20.0 * log10(ra) + 2.00
}

private data class Biquad(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double
) {
    /** |H(z)| at the given normalised angular frequency [omega] (radians). */
    fun magnitudeAt(omega: Double): Double {
        val cosW = cos(omega)
        val sinW = sin(omega)
        // Numerator: b0 + b1 z^-1 + b2 z^-2 at z = e^{jω}.
        val numRe = b0 + b1 * cosW + b2 * cos(2.0 * omega)
        val numIm = -b1 * sinW - b2 * sin(2.0 * omega)
        // Denominator: 1 + a1 z^-1 + a2 z^-2.
        val denRe = 1.0 + a1 * cosW + a2 * cos(2.0 * omega)
        val denIm = -a1 * sinW - a2 * sin(2.0 * omega)
        return sqrt(numRe * numRe + numIm * numIm) /
            sqrt(denRe * denRe + denIm * denIm)
    }
}

/** The three A-weighting biquads for [sampleRate], gain-normalised at 1 kHz. */
private fun aWeightingBiquads(sampleRate: Int): List<Biquad> {
    val twoFs = 2.0 * sampleRate
    fun digitalPole(analogPole: Double): Double =
        (twoFs + analogPole) / (twoFs - analogPole)

    val polePairs = listOf(
        -2.0 * PI * 12194.0 to -2.0 * PI * 12194.0,
        -2.0 * PI * 20.6 to -2.0 * PI * 20.6,
        -2.0 * PI * 107.7 to -2.0 * PI * 737.9
    )
    val sections = polePairs.mapIndexed { idx, (p1, p2) ->
        val d1 = digitalPole(p1)
        val d2 = digitalPole(p2)
        // Sections 0-1 carry the four s=0 zeros: (1-z^-1)^2 each.
        // Section 2 carries the leftover (1+z^-1)^2 factor (see header).
        val (b0, b1, b2) = if (idx < 2) Triple(1.0, -2.0, 1.0) else Triple(1.0, 2.0, 1.0)
        Biquad(
            b0 = b0, b1 = b1, b2 = b2,
            a1 = -(d1 + d2), a2 = d1 * d2
        )
    }
    // Normalise so the cascade is 0 dB at 1 kHz.
    val omega1k = 2.0 * PI * 1000.0 / sampleRate
    val gainAt1k = sections.fold(1.0) { acc, b -> acc * b.magnitudeAt(omega1k) }
    val gain = 1.0 / gainAt1k
    return sections.mapIndexed { idx, b ->
        if (idx == 0) b.copy(b0 = b.b0 * gain, b1 = b.b1 * gain, b2 = b.b2 * gain) else b
    }
}

/**
 * Stateful A-weighting filter. Feed a continuous PCM stream sample by
 * sample (or window by window — the state persists across calls, which is
 * what makes consecutive 125 ms sound-meter windows one stream). Create
 * one instance per capture session and [reset] it when the session ends.
 */
class AWeightingFilter(sampleRate: Int) {
    private val sections = aWeightingBiquads(sampleRate)
    // Per-section delay lines: x[n-1], x[n-2], y[n-1], y[n-2].
    private val state = Array(sections.size) { DoubleArray(4) }

    fun process(sample: Float): Float {
        var x = sample.toDouble()
        for (s in sections.indices) {
            val b = sections[s]
            val st = state[s]
            val y = b.b0 * x + b.b1 * st[0] + b.b2 * st[1] - b.a1 * st[2] - b.a2 * st[3]
            st[1] = st[0]
            st[0] = x
            st[3] = st[2]
            st[2] = y
            x = y
        }
        return x.toFloat()
    }

    /** Process [samples] in place, returning the same array for chaining. */
    fun processInPlace(samples: FloatArray): FloatArray {
        for (i in samples.indices) samples[i] = process(samples[i])
        return samples
    }

    fun reset() {
        for (st in state) st.fill(0.0)
    }
}
