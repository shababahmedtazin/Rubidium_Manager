package com.shabab.rubidium

import com.shabab.rubidium.ui.utility.TrialMeasurement
import com.shabab.rubidium.ui.utility.WaterTestConfig
import com.shabab.rubidium.ui.utility.WaterTestEngine
import com.shabab.rubidium.ui.utility.WaterTestVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class W47WaterTest {

    private fun trial(number: Int, rise: Float, samples: Int = 10, std: Float = 0.02f) =
        TrialMeasurement(
            trialNumber = number,
            baselineHpa = 1013.25f,
            peakHpa = 1013.25f + rise,
            riseHpa = rise,
            sampleCount = samples,
            baselineStdDevHpa = std
        )

    private fun verdictOf(rises: List<Float>, baselineStd: Float = 0.02f): WaterTestVerdict {
        val trials = rises.mapIndexed { i, r -> trial(i + 1, r) }
        return WaterTestEngine.evaluateVerdict(
            trials = trials,
            medianRiseHpa = WaterTestEngine.median(rises),
            baselineStdDevHpa = baselineStd
        )
    }

    // median

    @Test
    fun median_oddAndEven() {
        assertEquals(0.5f, WaterTestEngine.median(listOf(0.1f, 0.5f, 0.9f)), 0.001f)
        assertEquals(0.5f, WaterTestEngine.median(listOf(0.1f, 0.4f, 0.6f, 0.9f)), 0.001f)
        assertEquals(0f, WaterTestEngine.median(emptyList()), 0.001f)
        assertEquals(0.3f, WaterTestEngine.median(listOf(0.3f)), 0.001f)
    }

    // moving average (5-sample window)

    @Test
    fun movingAverage_smoothsSpike() {
        // One noisy spike (1.0) among 0.2s: raw max would be 1.0, the
        // smoothed max must stay close to the plateau.
        val samples = listOf(0.2f, 0.2f, 0.2f, 1.0f, 0.2f, 0.2f, 0.2f)
        val smoothed = WaterTestEngine.movingAverage(samples)
        assertEquals(samples.size, smoothed.size)
        assertTrue("smoothed max=${smoothed.max()}", smoothed.max() < 0.5f)
        assertEquals(0.2f, smoothed[0], 0.001f)
        assertEquals(0.2f, smoothed[1], 0.001f)
        // Window covers the spike at index 3: (0.2*4 + 1.0)/5 = 0.36.
        assertEquals(0.36f, smoothed[3], 0.001f)
    }

    @Test
    fun movingAverage_plateauPassesThrough() {
        val samples = List(10) { 0.5f }
        val smoothed = WaterTestEngine.movingAverage(samples)
        smoothed.forEach { assertEquals(0.5f, it, 0.001f) }
    }

    @Test
    fun movingAverage_windowOneIsIdentity() {
        val samples = listOf(0.1f, 0.9f, 0.3f)
        assertEquals(samples, WaterTestEngine.movingAverage(samples, window = 1))
    }

    // buildTrialMeasurement uses the smoothed peak

    @Test
    fun buildTrial_usesSmoothedPeak() {
        val samples = listOf(0.2f, 0.2f, 0.2f, 1.0f, 0.2f, 0.2f, 0.2f)
        val trial = WaterTestEngine.buildTrialMeasurement(
            trialNumber = 1, baselineHpa = 1000f,
            samples = samples.map { 1000f + it }
        )
        // Raw max would give rise 1.0; smoothed gives 0.36.
        assertEquals(0.36f, trial.riseHpa, 0.01f)
        assertEquals(7, trial.sampleCount)
    }

    // verdict table

    @Test
    fun verdict_intactOnMedianAboveMin() {
        // Median 0.5 >= 0.30, consistent, quiet baseline.
        assertEquals(WaterTestVerdict.SEAL_INTACT, verdictOf(listOf(0.4f, 0.5f, 0.6f)))
    }

    @Test
    fun verdict_intactAtExactThreshold() {
        assertEquals(WaterTestVerdict.SEAL_INTACT, verdictOf(listOf(0.3f, 0.3f, 0.3f)))
    }

    @Test
    fun verdict_weakBelowHalfMin() {
        // Median 0.10 < 0.5 * 0.30 = 0.15 -> weak (consistent presses).
        assertEquals(WaterTestVerdict.WEAK_RESPONSE, verdictOf(listOf(0.08f, 0.10f, 0.12f)))
    }

    @Test
    fun verdict_inconclusiveBetweenWeakAndIntact() {
        // Median 0.20 is between 0.15 and 0.30 -> press harder and retry.
        assertEquals(WaterTestVerdict.INCONCLUSIVE, verdictOf(listOf(0.18f, 0.20f, 0.22f)))
    }

    @Test
    fun verdict_inconclusiveWhenNoGenuinePress() {
        // All rises below the 0.05 genuine-press floor.
        assertEquals(WaterTestVerdict.INCONCLUSIVE, verdictOf(listOf(0.01f, 0.02f, 0.03f)))
        assertEquals(WaterTestVerdict.INCONCLUSIVE, verdictOf(listOf(0f, 0f, 0f)))
    }

    @Test
    fun verdict_inconclusiveOnInconsistentTrials() {
        // max/min = 0.8/0.1 = 8 > 4 -> inconsistent.
        assertEquals(WaterTestVerdict.INCONCLUSIVE, verdictOf(listOf(0.1f, 0.4f, 0.8f)))
        // One dead trial (0.0) with two good ones -> inconsistent.
        assertEquals(WaterTestVerdict.INCONCLUSIVE, verdictOf(listOf(0f, 0.5f, 0.6f)))
    }

    @Test
    fun verdict_consistentWithinRatioPasses() {
        // max/min = 0.6/0.2 = 3 <= 4 -> not inconsistent; median 0.4 intact.
        assertEquals(WaterTestVerdict.SEAL_INTACT, verdictOf(listOf(0.2f, 0.4f, 0.6f)))
    }

    @Test
    fun verdict_inconclusiveOnNoisyBaseline() {
        // Baseline std 0.12 > 0.08 -> inconclusive even with a big rise.
        assertEquals(
            WaterTestVerdict.INCONCLUSIVE,
            verdictOf(listOf(0.5f, 0.6f, 0.7f), baselineStd = 0.12f)
        )
        // Quiet baseline passes the same rises.
        assertEquals(
            WaterTestVerdict.SEAL_INTACT,
            verdictOf(listOf(0.5f, 0.6f, 0.7f), baselineStd = 0.05f)
        )
    }

    @Test
    fun verdict_inconclusiveOnNoisyTrialRebaseline() {
        val trials = listOf(
            trial(1, 0.5f),
            trial(2, 0.6f, std = 0.15f),
            trial(3, 0.55f)
        )
        assertEquals(
            WaterTestVerdict.INCONCLUSIVE,
            WaterTestEngine.evaluateVerdict(
                trials = trials,
                medianRiseHpa = WaterTestEngine.median(trials.map { it.riseHpa })
            )
        )
    }

    @Test
    fun verdict_inconclusiveOnTooFewTrials() {
        assertEquals(WaterTestVerdict.INCONCLUSIVE, verdictOf(listOf(0.5f, 0.6f)))
        assertEquals(WaterTestVerdict.INCONCLUSIVE, verdictOf(emptyList()))
    }

    @Test
    fun verdict_inconclusiveOnTooFewSamples() {
        val trials = listOf(
            trial(1, 0.5f, samples = 10),
            trial(2, 0.6f, samples = 2),
            trial(3, 0.55f, samples = 10)
        )
        assertEquals(
            WaterTestVerdict.INCONCLUSIVE,
            WaterTestEngine.evaluateVerdict(
                trials = trials,
                medianRiseHpa = 0.55f
            )
        )
    }

    // evaluateResult carries the median

    @Test
    fun evaluateResult_medianAndAverage() {
        val trials = listOf(trial(1, 0.3f), trial(2, 0.4f), trial(3, 0.8f))
        val result = WaterTestEngine.evaluateResult(
            baselineHpa = 1013.25f,
            baselineStdDevHpa = 0.02f,
            trials = trials,
            ipRating = com.shabab.rubidium.ui.utility.IpRatingOption.IP68
        )
        assertEquals(0.4f, result.medianRiseHpa, 0.001f)
        assertEquals(0.5f, result.averageRiseHpa, 0.001f)
        assertEquals(0.8f, result.maxRiseHpa, 0.001f)
        // Median 0.4 >= 0.30 -> intact (average 0.5 would agree here, but
        // the verdict must come from the median).
        assertEquals(WaterTestVerdict.SEAL_INTACT, result.verdict)
    }

    @Test
    fun evaluateResult_medianDrivesVerdictNotAverage() {
        // Average 0.33 would say intact; median 0.2 says inconclusive.
        val trials = listOf(trial(1, 0.2f), trial(2, 0.2f), trial(3, 0.6f))
        val result = WaterTestEngine.evaluateResult(
            baselineHpa = 1013.25f,
            baselineStdDevHpa = 0.02f,
            trials = trials,
            ipRating = com.shabab.rubidium.ui.utility.IpRatingOption.IP68
        )
        assertEquals(WaterTestVerdict.INCONCLUSIVE, result.verdict)
    }

    @Test
    fun config_thresholds() {
        assertEquals(0.30f, WaterTestConfig.MINIMUM_INTACT_RISE_HPA, 0.001f)
        assertEquals(0.5f, WaterTestConfig.WEAK_RATIO, 0.001f)
        assertEquals(0.08f, WaterTestConfig.NOISE_STD_MAX_HPA, 0.001f)
        assertEquals(0.15f, WaterTestConfig.STILL_ACCEL_STD_MAX_MS2, 0.001f)
        assertEquals(9.8f, WaterTestConfig.FLAT_Z_MEAN_MS2, 0.001f)
        assertEquals(1.0f, WaterTestConfig.FLAT_Z_TOLERANCE_MS2, 0.001f)
        assertEquals(200L, WaterTestConfig.TOUCH_IGNORE_MS)
        assertEquals(5, WaterTestConfig.MOVING_AVERAGE_WINDOW)
        assertEquals(4f, WaterTestConfig.INCONSISTENT_RATIO, 0.001f)
        assertEquals(3, WaterTestConfig.REQUIRED_TRIALS_COUNT)
    }
}
