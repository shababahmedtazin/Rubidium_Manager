package com.shabab.rubidium.ui.utility

import kotlinx.serialization.Serializable

/**
 * Configuration constants, timing windows, and verdict thresholds for the
 * barometric water-resistance seal check.
 *
 * IMPORTANT: All pressure-rise thresholds below are conservative starting
 * defaults and NEED TUNING ON REAL DEVICES across different chassis
 * rigidities, adhesive ages, ePTFE vent membranes, and barometer noise floors.
 */
object WaterTestConfig {
    const val ROUTE_WATER_TEST = "water-test"

    /** Duration for capturing a quiet ambient baseline before pressing. */
    const val BASELINE_SAMPLE_DURATION_MS = 3_000L

    /** Duration of each thumb-press trial window. */
    const val PRESS_TRIAL_DURATION_MS = 3_000L

    /** Brief release pause between trials so internal pressure equalizes. */
    const val TRIAL_SETTLE_DURATION_MS = 2_000L

    /** Final window of the settle phase re-used as a quick re-baseline. */
    const val REBASELINE_WINDOW_MS = 1_000L

    /** Number of press trials averaged into the final seal verdict. */
    const val REQUIRED_TRIALS_COUNT = 3

    /** Minimum barometer samples needed in a phase before trusting a trial. */
    const val MIN_VALID_SAMPLES_PER_PHASE = 3

    /** Maximum number of points rendered on the live flat LineChart. */
    const val CHART_MAX_POINTS = 120

    /**
     * Minimum median peak rise above baseline (in hPa) to consider the seal
     * likely intact. Needs tuning on real devices (some rigid phones produce
     * 0.25–0.4 hPa while larger flexible backs produce 0.8–2.5+ hPa).
     */
    const val MINIMUM_INTACT_RISE_HPA = 0.30f

    /**
     * Weak-response boundary as a ratio of [MINIMUM_INTACT_RISE_HPA]:
     * median rise below 0.5 × 0.30 = 0.15 hPa is "weak, seal may be
     * compromised". Needs tuning on real devices.
     */
    const val WEAK_RATIO = 0.5f

    /**
     * Minimum individual trial rise (in hPa) to count as a genuine press.
     * Trials below this are treated as "no press" and make the run
     * Inconclusive rather than Weak. Needs tuning on real devices.
     */
    const val MIN_PEAK_SPIKE_FOR_PRESS_HPA = 0.05f

    /**
     * Maximum baseline standard deviation (in hPa) expected during a still
     * 3-second hold; higher values indicate wind, motion, or rapid HVAC change.
     * Needs tuning on real devices.
     */
    const val NOISE_STD_MAX_HPA = 0.08f

    /**
     * Flat-and-still pre-check (accelerometer, 3 s baseline window):
     * mean z must be within 9.8 ± 1.0 m/s² and the z standard deviation
     * below 0.15 m/s². Needs tuning on real devices.
     */
    const val FLAT_Z_MEAN_MS2 = 9.8f
    const val FLAT_Z_TOLERANCE_MS2 = 1.0f
    const val STILL_ACCEL_STD_MAX_MS2 = 0.15f

    /** Samples in the first 200 ms after touch-down are ignored (press spike). */
    const val TOUCH_IGNORE_MS = 200L

    /** Trial pressure is smoothed with a 5-sample moving average before peaking. */
    const val MOVING_AVERAGE_WINDOW = 5

    /** Trial rises are inconsistent when max/min exceeds this ratio. */
    const val INCONSISTENT_RATIO = 4f

    const val DEFAULT_BASELINE_PRESET_NAME = "Before repair"
}

enum class IpRatingOption(val label: String) {
    IP68("IP68"),
    IP67("IP67"),
    IP65("IP65"),
    NOT_RATED("Not rated"),
    UNKNOWN("Unknown")
}

enum class WaterTestVerdict(
    val label: String,
    val detail: String
) {
    SEAL_INTACT(
        label = "Seal looks intact",
        detail = "Internal pressure rose consistently above the ${WaterTestConfig.MINIMUM_INTACT_RISE_HPA} hPa threshold across trials."
    ),
    WEAK_RESPONSE(
        label = "Weak response, seal may be compromised",
        detail = "A small pressure rise occurred, below the ${WaterTestConfig.MINIMUM_INTACT_RISE_HPA} hPa reference. Adhesive or gaskets may be venting."
    ),
    INCONCLUSIVE(
        label = "Inconclusive, press harder and retry",
        detail = "Pressure rise was too small or too few samples were captured to tell a leak from a light press."
    )
}

@Serializable
data class SavedWaterTestBaseline(
    val id: String,
    val name: String,
    val savedAtMillis: Long,
    val deviceModel: String,
    val ipRatingLabel: String,
    val baselineHpa: Float,
    val averageRiseHpa: Float,
    val trialRisesHpa: List<Float>,
    val verdictLabel: String
)
