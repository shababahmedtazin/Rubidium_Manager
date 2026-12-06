package com.shabab.rubidium.data.real.audio

import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure-Kotlin acoustic loopback analysis (W5.6). No Android imports.
 *
 * Method (per the W5.6 prompt): the phone plays a log sweep
 * [LOOPBACK_MIN_FREQ_HZ]..[LOOPBACK_MAX_FREQ_HZ] over [sweepDurationSec]
 * while recording. For each of the 24 log-spaced bands, the energy is
 * taken from the time window in which the sweep passes that band (the
 * window follows from the known sweep rate), and compared with the same
 * band's energy in the 1 s noise-floor recording. The result is a dB
 * response curve, not a lab measurement.
 *
 * Verdict (prompt table):
 * - INCONCLUSIVE when the peak band SNR is < 12 dB (the sweep was not
 *   detected — quiet room + volume up and retry);
 * - a dead band is a band more than 20 dB below the median band level;
 * - FAIL when >= 2 adjacent dead bands;
 * - PASS when there are no dead bands.
 */

const val LOOPBACK_MIN_FREQ_HZ = 300.0
const val LOOPBACK_MAX_FREQ_HZ = 12_000.0
const val LOOPBACK_BAND_COUNT = 24
const val LOOPBACK_INCONCLUSIVE_PEAK_SNR_DB = 12.0f
const val LOOPBACK_DEAD_BAND_BELOW_MEDIAN_DB = 20.0f
const val LOOPBACK_ROLL_OFF_BELOW_MEDIAN_DB = 10.0f

/** 24 log-spaced band centres, 300 Hz .. 12 kHz (ratio 40^(1/23) per step). */
val LOOPBACK_BAND_CENTERS_HZ: List<Int> =
    List(LOOPBACK_BAND_COUNT) { i ->
        val ratio = LOOPBACK_MAX_FREQ_HZ / LOOPBACK_MIN_FREQ_HZ
        (LOOPBACK_MIN_FREQ_HZ * ratio.pow(i.toDouble() / (LOOPBACK_BAND_COUNT - 1)))
            .roundToInt()
    }

private fun Double.pow(exp: Double): Double = Math.pow(this, exp)
private fun Double.roundToInt(): Int = Math.round(this).toInt()

enum class LoopbackVerdict { PASS, FAIL, INCONCLUSIVE }

data class LoopbackBandSnr(
    val centerFreqHz: Int,
    /** Sweep energy in this band, dB above the same band's noise floor. */
    val snrDb: Float
)

data class LoopbackEvaluation(
    val verdict: LoopbackVerdict,
    val peakSnrDb: Float,
    val medianSnrDb: Float,
    /** Indices into the band list that are dead (>20 dB below median). */
    val deadBandIndices: List<Int>,
    /** First band (from the top) that fell 10 dB below the median, or null. */
    val rollOffFreqHz: Int?
)

/** Pure verdict evaluation over per-band SNR values (unit-tested). */
fun evaluateLoopback(bandSnrDb: List<Float>): LoopbackEvaluation {
    require(bandSnrDb.isNotEmpty()) { "evaluateLoopback needs at least one band" }
    val peak = bandSnrDb.maxOrNull() ?: 0f
    val sorted = bandSnrDb.sorted()
    val median = if (sorted.size % 2 == 1) {
        sorted[sorted.size / 2]
    } else {
        (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2f
    }
    if (peak < LOOPBACK_INCONCLUSIVE_PEAK_SNR_DB) {
        return LoopbackEvaluation(
            verdict = LoopbackVerdict.INCONCLUSIVE,
            peakSnrDb = peak,
            medianSnrDb = median,
            deadBandIndices = emptyList(),
            rollOffFreqHz = null
        )
    }
    val deadThreshold = median - LOOPBACK_DEAD_BAND_BELOW_MEDIAN_DB
    val dead = bandSnrDb.mapIndexedNotNull { idx, snr ->
        if (snr < deadThreshold) idx else null
    }
    // Fail when >= 2 ADJACENT dead bands (a single isolated dead band is a
    // notch, not a dead speaker region).
    val hasAdjacentDead = dead.zipWithNext().any { (a, b) -> b == a + 1 }
    // Roll-off: the lowest band from which every higher band stays 10 dB
    // below the median — the corner where the high end gives up. A lone
    // dip that recovers is not a roll-off.
    val rollOffThreshold = median - LOOPBACK_ROLL_OFF_BELOW_MEDIAN_DB
    val rollOff = bandSnrDb.indices.firstOrNull { idx ->
        bandSnrDb.subList(idx, bandSnrDb.size).all { it < rollOffThreshold }
    }?.let { LOOPBACK_BAND_CENTERS_HZ[it] }
    return LoopbackEvaluation(
        verdict = if (hasAdjacentDead) LoopbackVerdict.FAIL else LoopbackVerdict.PASS,
        peakSnrDb = peak,
        medianSnrDb = median,
        deadBandIndices = dead,
        rollOffFreqHz = rollOff
    )
}

/**
 * Time (seconds into the sweep) at which the log sweep reaches [freqHz].
 * f(t) = fMin * (fMax/fMin)^(t/T), so t(f) = T * ln(f/fMin)/ln(fMax/fMin).
 */
fun sweepTimeAtFreq(
    freqHz: Double,
    sweepDurationSec: Double,
    minFreqHz: Double = LOOPBACK_MIN_FREQ_HZ,
    maxFreqHz: Double = LOOPBACK_MAX_FREQ_HZ
): Double {
    val clamped = freqHz.coerceIn(minFreqHz, maxFreqHz)
    return sweepDurationSec * ln(clamped / minFreqHz) / ln(maxFreqHz / minFreqHz)
}

/**
 * The time window [startSec, endSec] in which the sweep passes band
 * [bandIndex]. Band edges are the geometric means with the neighbouring
 * centres (the sweep edges for the first/last band).
 */
fun bandTimeWindow(
    bandIndex: Int,
    sweepDurationSec: Double,
    centersHz: List<Int> = LOOPBACK_BAND_CENTERS_HZ,
    minFreqHz: Double = LOOPBACK_MIN_FREQ_HZ,
    maxFreqHz: Double = LOOPBACK_MAX_FREQ_HZ
): Pair<Double, Double> {
    require(bandIndex in centersHz.indices) { "bandIndex $bandIndex out of range" }
    val lowEdge = if (bandIndex == 0) {
        minFreqHz
    } else {
        sqrt(centersHz[bandIndex - 1].toDouble() * centersHz[bandIndex])
    }
    val highEdge = if (bandIndex == centersHz.lastIndex) {
        maxFreqHz
    } else {
        sqrt(centersHz[bandIndex].toDouble() * centersHz[bandIndex + 1])
    }
    return sweepTimeAtFreq(lowEdge, sweepDurationSec, minFreqHz, maxFreqHz) to
        sweepTimeAtFreq(highEdge, sweepDurationSec, minFreqHz, maxFreqHz)
}

data class LoopbackAnalysis(
    val bands: List<LoopbackBandSnr>,
    /** Overall ambient RMS level, dBFS. */
    val noiseFloorDb: Float,
    val evaluation: LoopbackEvaluation
) {
    /** "300:12.3,352:14.1,..." — stored in measuredValues per the prompt. */
    val curveCsv: String
        get() = bands.joinToString(",") { "${it.centerFreqHz}:${"%.1f".format(it.snrDb)}" }
}

private const val LOOPBACK_FFT_SIZE = 4096

/**
 * Full response analysis. [ambientSamples] is the 1 s noise-floor
 * recording, [sweepSamples] the sweep recording (both mono PCM16 at
 * [sampleRate]). Per band: FFT the sweep samples inside the band's time
 * window and the noise samples (mean over windows), take the RMS bin
 * magnitude in the band's frequency range, SNR = 20*log10(sweep/noise).
 */
fun analyzeLoopback(
    ambientSamples: ShortArray,
    sweepSamples: ShortArray,
    sampleRate: Int,
    sweepDurationSec: Double
): LoopbackAnalysis {
    val noiseBands = bandEnergiesFromRecording(
        ambientSamples, sampleRate, useMean = true
    )
    var noiseSumSq = 0.0
    for (s in ambientSamples) {
        val v = s.toDouble() / Short.MAX_VALUE.toDouble()
        noiseSumSq += v * v
    }
    val overallNoiseRms = if (ambientSamples.isNotEmpty()) {
        sqrt(noiseSumSq / ambientSamples.size).coerceAtLeast(1e-5)
    } else {
        1e-4
    }
    val noiseFloorDb = (20.0 * log10(overallNoiseRms)).toFloat().coerceIn(-75f, 0f)

    val bands = LOOPBACK_BAND_CENTERS_HZ.mapIndexed { idx, center ->
        val (startSec, endSec) = bandTimeWindow(idx, sweepDurationSec)
        val startSample = (startSec * sampleRate).toInt().coerceIn(0, sweepSamples.size)
        val endSample = (endSec * sampleRate).toInt().coerceIn(startSample, sweepSamples.size)
        // FFT the MIDDLE 4096 samples of the window: the sweep is at the
        // band's centre frequency there, not at an edge.
        val windowLen = endSample - startSample
        val fftStart = startSample + ((windowLen - LOOPBACK_FFT_SIZE) / 2).coerceAtLeast(0)
        val windowSamples = sweepSamples.sliceArray(
            fftStart until minOf(fftStart + LOOPBACK_FFT_SIZE, sweepSamples.size)
        )
        val sigEnergy = bandEnergyFromSamples(
            windowSamples, sampleRate, bandFreqRange(idx)
        )
        val noiseEnergy = max(noiseBands[idx], 1e-5)
        val snr = (20.0 * log10(max(sigEnergy, 1e-5) / noiseEnergy))
            .toFloat().coerceIn(-12f, 60f)
        LoopbackBandSnr(centerFreqHz = center, snrDb = snr)
    }
    return LoopbackAnalysis(
        bands = bands,
        noiseFloorDb = noiseFloorDb,
        evaluation = evaluateLoopback(bands.map { it.snrDb })
    )
}

/** Frequency range [lowHz, highHz] covered by band [bandIndex]. */
private fun bandFreqRange(bandIndex: Int): Pair<Double, Double> {
    val centers = LOOPBACK_BAND_CENTERS_HZ
    val low = if (bandIndex == 0) {
        LOOPBACK_MIN_FREQ_HZ
    } else {
        sqrt(centers[bandIndex - 1].toDouble() * centers[bandIndex])
    }
    val high = if (bandIndex == centers.lastIndex) {
        LOOPBACK_MAX_FREQ_HZ
    } else {
        sqrt(centers[bandIndex].toDouble() * centers[bandIndex + 1])
    }
    return low to high
}

/**
 * Per-band energies of a whole recording: 4096-sample Hann FFT windows,
 * hop 2048; [useMean] averages the windows (noise floor — the honest
 * estimator), otherwise takes the max (kept for callers that need it).
 */
private fun bandEnergiesFromRecording(
    samples: ShortArray,
    sampleRate: Int,
    useMean: Boolean
): DoubleArray {
    val energies = DoubleArray(LOOPBACK_BAND_CENTERS_HZ.size) { 1e-8 }
    if (samples.size < LOOPBACK_FFT_SIZE) return energies
    val hop = LOOPBACK_FFT_SIZE / 2
    var windows = 0
    var start = 0
    val sums = DoubleArray(LOOPBACK_BAND_CENTERS_HZ.size)
    while (start + LOOPBACK_FFT_SIZE <= samples.size) {
        val frame = DoubleArray(LOOPBACK_FFT_SIZE) { i ->
            samples[start + i].toDouble() / Short.MAX_VALUE.toDouble()
        }
        val mags = fftMagnitudes(frame)
        for (idx in LOOPBACK_BAND_CENTERS_HZ.indices) {
            val (low, high) = bandFreqRange(idx)
            val e = bandEnergy(mags, sampleRate, LOOPBACK_FFT_SIZE, low, high)
            if (useMean) sums[idx] += e else if (e > energies[idx]) energies[idx] = e
        }
        windows += 1
        start += hop
    }
    if (useMean && windows > 0) {
        for (idx in energies.indices) energies[idx] = sums[idx] / windows
    }
    return energies
}

/** Band energy of one (short) window: zero-pad to the FFT size and FFT it. */
private fun bandEnergyFromSamples(
    samples: ShortArray,
    sampleRate: Int,
    freqRange: Pair<Double, Double>
): Double {
    if (samples.isEmpty()) return 0.0
    val frame = DoubleArray(LOOPBACK_FFT_SIZE) { i ->
        if (i < samples.size) samples[i].toDouble() / Short.MAX_VALUE.toDouble() else 0.0
    }
    val mags = fftMagnitudes(frame)
    return bandEnergy(mags, sampleRate, LOOPBACK_FFT_SIZE, freqRange.first, freqRange.second)
}
