package com.shabab.rubidium.ui.lab.tests.evaluators

import kotlin.math.abs
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Proximity
// ---------------------------------------------------------------------------

/**
 * Near = value < max range; far = value == max range or ≥ 5 cm. Pass when
 * both states are seen; 20 s without both is a timeout ("no change").
 */
class ProximityEvaluator : SensorEvaluator {
    var maxRangeCm: Float = SensorTestConfig.PROX_DEFAULT_MAX_RANGE_CM
    private var startTsNs: Long? = null
    private var nearObserved: Boolean = false
    private var farObserved: Boolean = false
    private var latestCm: Float = 0f
    private var hasReading: Boolean = false
    private var timedOut: Boolean = false

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        if (startTsNs == null) startTsNs = timestampNs
        val cm = values.getOrElse(0) { 0f }
        latestCm = cm
        hasReading = true
        if (cm < maxRangeCm) nearObserved = true
        if (cm >= maxRangeCm - 0.001f || cm >= SensorTestConfig.PROX_FAR_MIN_CM) farObserved = true
    }

    override fun tick(nowNs: Long) {
        val start = startTsNs ?: return
        if (!timedOut && !passedSoFar() && nowNs - start >= SensorTestConfig.PROX_TIMEOUT_MS * 1_000_000L) {
            timedOut = true
        }
    }

    private fun passedSoFar(): Boolean = nearObserved && farObserved

    override fun snapshot(): SensorTestEval {
        val passed = passedSoFar()
        return SensorTestEval(
            passed = passed,
            timedOut = timedOut,
            failReason = if (timedOut) "No change within 20 s" else null,
            note = if (passed) {
                "Both near and far proximity states confirmed"
            } else if (timedOut) {
                "Timed out — cover and uncover the top of the screen"
            } else {
                "Cover the top of the screen with your hand, then uncover it"
            },
            measuredValues = mapOf(
                "maxRange" to "${maxRangeCm.format(1)} cm",
                "latest" to "${latestCm.format(1)} cm"
            ),
            phases = listOf(
                EvalPhase(
                    id = "near",
                    label = "Cover top of screen (Near)",
                    detail = "Reading < ${maxRangeCm.format(1)} cm detected",
                    confirmed = nearObserved
                ),
                EvalPhase(
                    id = "far",
                    label = "Uncover top of screen (Far)",
                    detail = "Reading ≥ ${maxRangeCm.format(1)} cm (or ≥ 5 cm) detected",
                    confirmed = farObserved
                )
            )
        )
    }
}

// ---------------------------------------------------------------------------
// Light
// ---------------------------------------------------------------------------

/**
 * Baseline = first reading. Covered when the reading drops below 5 lx, or —
 * when the room itself is dim (baseline < 50 lx) — to ≤ 10% of baseline.
 * Uncovered when it rises to ≥ 5× the covered value (with a 15 lx sanity
 * floor so a near-zero covered value cannot pass on noise). Pass on both.
 */
class LightEvaluator : SensorEvaluator {
    private var baselineLux: Float? = null
    private var minLuxSeen: Float = Float.POSITIVE_INFINITY
    private var maxLuxSeen: Float = 0f
    private var hasReading: Boolean = false

    val minLux: Float get() = if (minLuxSeen.isFinite()) minLuxSeen else 0f
    val maxLux: Float get() = maxLuxSeen
    /** The rise target the UI shows ("point at a light ≥ N lx"). */
    val riseTargetLux: Float
        get() {
            val covered = minLux
            return maxOf(covered * SensorTestConfig.LIGHT_RISE_FACTOR, SensorTestConfig.LIGHT_RISE_MIN_LX)
        }

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        val lx = values.getOrElse(0) { 0f }.coerceAtLeast(0f)
        if (baselineLux == null) baselineLux = lx
        hasReading = true
        if (lx < minLuxSeen) minLuxSeen = lx
        if (lx > maxLuxSeen) maxLuxSeen = lx
    }

    private fun coveredConfirmed(): Boolean {
        if (!hasReading) return false
        val baseline = baselineLux ?: return false
        return minLuxSeen <= SensorTestConfig.LIGHT_COVER_MAX_LX ||
            (baseline < SensorTestConfig.LIGHT_DIM_BASELINE_MAX_LX &&
                minLuxSeen <= baseline * SensorTestConfig.LIGHT_COVER_FRACTION_OF_BASELINE)
    }

    private fun riseConfirmed(): Boolean =
        coveredConfirmed() && maxLuxSeen >= riseTargetLux

    override fun snapshot(): SensorTestEval {
        val covered = coveredConfirmed()
        val rise = riseConfirmed()
        val passed = covered && rise
        val minText = if (minLuxSeen.isFinite()) minLuxSeen.format(1) else "—"
        return SensorTestEval(
            passed = passed,
            note = if (passed) {
                "Illuminance swept ${minLuxSeen.format(0)} to ${maxLuxSeen.format(0)} lx"
            } else {
                "Cover the light sensor near the top bezel, then point the phone toward a light source"
            },
            measuredValues = mapOf(
                "minLux" to "${minLuxSeen.format(0)} lx",
                "maxLux" to "${maxLuxSeen.format(0)} lx"
            ),
            phases = listOf(
                EvalPhase(
                    id = "cover",
                    label = "Cover sensor (near zero)",
                    detail = if (minLuxSeen.isFinite()) {
                        "Lowest observed: $minText lx (need ≤ 5 lx)"
                    } else {
                        "Waiting for dark reading ≤ 5 lx"
                    },
                    confirmed = covered
                ),
                EvalPhase(
                    id = "bright",
                    label = "Point at a light (≥ 5× rise)",
                    detail = if (hasReading) {
                        "Peak observed: ${maxLuxSeen.format(0)} lx (target ≥ ${riseTargetLux.format(0)} lx)"
                    } else {
                        "Waiting for bright reading"
                    },
                    confirmed = rise
                )
            )
        )
    }
}

// ---------------------------------------------------------------------------
// Barometer
// ---------------------------------------------------------------------------

/**
 * Pressure in 300–1100 hPa, steady within ±1 hPa for 5 s (anchor resets
 * whenever the reading moves more than 1 hPa). Also tracks the standard
 * deviation of recent samples for the recorded measuredValues.
 */
class BarometerEvaluator : SensorEvaluator {
    private var anchorHpa: Float? = null
    private var anchorTsNs: Long = 0L
    private var currentHpa: Float = 0f
    private var hasReading: Boolean = false
    private var steadyConfirmed: Boolean = false
    /** Recent samples (capped) for the pressure standard deviation. */
    private val recent = ArrayDeque<Float>()

    val pressureHpa: Float get() = currentHpa

    /** Standard deviation of the recent window, hPa. */
    val pressureStdHpa: Float
        get() {
            if (recent.size < 2) return 0f
            val mean = recent.sum() / recent.size
            val variance = recent.sumOf { ((it - mean) * (it - mean)).toDouble() } / recent.size
            return sqrt(variance).toFloat()
        }

    private var lastTsNs: Long = 0L

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        val hpa = values.getOrElse(0) { 0f }
        currentHpa = hpa
        hasReading = true
        lastTsNs = timestampNs
        recent.addLast(hpa)
        while (recent.size > 100) recent.removeFirst()
        if (hpa in SensorTestConfig.BARO_MIN_HPA..SensorTestConfig.BARO_MAX_HPA) {
            val anchor = anchorHpa
            if (anchor == null || abs(hpa - anchor) > SensorTestConfig.BARO_STABILITY_TOL_HPA) {
                anchorHpa = hpa
                anchorTsNs = timestampNs
            } else if (timestampNs - anchorTsNs >= SensorTestConfig.BARO_STABLE_MS * 1_000_000L) {
                steadyConfirmed = true
            }
        } else {
            anchorHpa = null
            steadyConfirmed = false
        }
    }

    private fun steadyElapsedMs(): Long {
        val anchor = anchorHpa ?: return 0L
        if (steadyConfirmed) return SensorTestConfig.BARO_STABLE_MS
        return ((lastTsNs - anchorTsNs) / 1_000_000L).coerceIn(0L, SensorTestConfig.BARO_STABLE_MS)
    }

    /** 0..1 progress of the current steady run, for the UI progress bar. */
    val steadyProgress: Float
        get() = (steadyElapsedMs() / SensorTestConfig.BARO_STABLE_MS.toFloat()).coerceIn(0f, 1f)

    override fun snapshot(): SensorTestEval {
        val rangeValid = hasReading && currentHpa in SensorTestConfig.BARO_MIN_HPA..SensorTestConfig.BARO_MAX_HPA
        val passed = rangeValid && steadyConfirmed
        return SensorTestEval(
            passed = passed,
            note = if (passed) {
                "Steady ${currentHpa.format(2)} hPa (±1 hPa for 5 s)"
            } else {
                "Hold the device at a steady elevation for 5 seconds"
            },
            measuredValues = mapOf(
                "pressure" to "${currentHpa.format(2)} hPa",
                "pressureStd" to "${pressureStdHpa.format(3)} hPa"
            ),
            phases = listOf(
                EvalPhase(
                    id = "range",
                    label = "Pressure within 300–1100 hPa",
                    detail = if (hasReading) "Live ${currentHpa.format(2)} hPa" else "Waiting for barometer samples…",
                    confirmed = rangeValid
                ),
                EvalPhase(
                    id = "steady",
                    label = "Steady within ±1 hPa for 5 s",
                    detail = "${(steadyElapsedMs() / 1_000f).format(1)} / 5.0 s stability check",
                    confirmed = steadyConfirmed
                )
            )
        )
    }
}

// ---------------------------------------------------------------------------
// Step counter
// ---------------------------------------------------------------------------

/**
 * Counter baseline on the first counter event; delta ≥ 8 steps within 60 s
 * passes (UI tells the user to walk 10). Step-detector events count too —
 * the hardware reports whichever it has. Permission denied is a Skip, never
 * a Fail: the UI sets [permissionDenied] and the snapshot says so.
 */
class StepCounterEvaluator : SensorEvaluator {
    private var baselineCounter: Float? = null
    private var counterDeltaSteps: Int = 0
    private var detectorSteps: Int = 0
    private var startTsNs: Long? = null
    private var timedOut: Boolean = false

    /** Set by the UI when ACTIVITY_RECOGNITION is denied. */
    var permissionDenied: Boolean = false

    val stepsWalked: Int get() = maxOf(counterDeltaSteps, detectorSteps)

    fun onCounterEvent(total: Float, timestampNs: Long) {
        if (startTsNs == null) startTsNs = timestampNs
        val base = baselineCounter
        if (base == null) {
            baselineCounter = total
        } else {
            val delta = (total - base).toInt().coerceAtLeast(0)
            if (delta > counterDeltaSteps) counterDeltaSteps = delta
        }
    }

    fun onDetectorEvent(timestampNs: Long) {
        if (startTsNs == null) startTsNs = timestampNs
        detectorSteps += 1
    }

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        // Generic entry point is unused: the UI routes counter vs detector
        // explicitly via onCounterEvent / onDetectorEvent.
    }

    override fun tick(nowNs: Long) {
        val start = startTsNs ?: return
        if (!timedOut && stepsWalked < SensorTestConfig.STEP_PASS_COUNT &&
            nowNs - start >= SensorTestConfig.STEP_TIMEOUT_MS * 1_000_000L
        ) {
            timedOut = true
        }
    }

    override fun snapshot(): SensorTestEval {
        val walked = stepsWalked
        val passed = walked >= SensorTestConfig.STEP_PASS_COUNT
        return SensorTestEval(
            passed = passed,
            timedOut = timedOut,
            failReason = if (timedOut) "Fewer than 8 steps in 60 s" else null,
            note = when {
                permissionDenied -> "Activity recognition denied — skipped, not failed"
                passed -> "$walked steps detected via hardware pedometer"
                timedOut -> "Timed out — walk 10 steps at a steady pace"
                else -> "Walk 10 steps at a steady pace"
            },
            measuredValues = mapOf("steps" to "$walked"),
            phases = listOf(
                EvalPhase(
                    id = "perm",
                    label = "Activity recognition granted",
                    detail = if (permissionDenied) "Denied — skipped" else "Pedometer listener active",
                    confirmed = !permissionDenied
                ),
                EvalPhase(
                    id = "walk",
                    label = "Walk 10 steps",
                    detail = "$walked / 8 minimum steps confirmed",
                    confirmed = passed
                )
            )
        )
    }
}

// ---------------------------------------------------------------------------
// Temperature / humidity
// ---------------------------------------------------------------------------

/**
 * Shared shape for the two "plausibility" tests: a present sensor passes on
 * a plausible reading; a present sensor reporting impossible values is
 * Not supported (never Fail). A live change when warmed / breathed on is
 * tracked as extra evidence, shown as an informational phase.
 */
abstract class PlausibilityEvaluator(
    private val minValid: Float,
    private val maxValid: Float,
    private val changeMin: Float,
    private val unit: String,
    private val testName: String
) : SensorEvaluator {
    private var current: Float = 0f
    private var minSeen: Float = Float.POSITIVE_INFINITY
    private var maxSeen: Float = Float.NEGATIVE_INFINITY
    private var hasReading: Boolean = false

    val currentValue: Float get() = current
    val delta: Float
        get() = if (hasReading && minSeen.isFinite() && maxSeen.isFinite()) {
            (maxSeen - minSeen).coerceAtLeast(0f)
        } else {
            0f
        }

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        val v = values.getOrElse(0) { 0f }
        current = v
        hasReading = true
        if (v < minSeen) minSeen = v
        if (v > maxSeen) maxSeen = v
    }

    protected abstract fun changeLabel(): String
    protected abstract fun rangeLabel(): String

    override fun snapshot(): SensorTestEval {
        val rangeValid = hasReading && current in minValid..maxValid
        val implausible = hasReading && !rangeValid
        val changeConfirmed = rangeValid && delta >= changeMin
        val passed = rangeValid
        return SensorTestEval(
            passed = passed,
            implausible = implausible,
            note = when {
                implausible -> "$testName readings implausible (${current.format(1)} $unit) — not supported, not failed"
                passed -> "Live ${current.format(1)} $unit (delta ${delta.format(2)} $unit)"
                else -> "Waiting for $testName readings…"
            },
            measuredValues = mapOf(
                "value" to "${current.format(1)} $unit",
                "delta" to "${delta.format(2)} $unit"
            ),
            phases = listOf(
                EvalPhase(
                    id = "range",
                    label = rangeLabel(),
                    detail = if (hasReading) "Live ${current.format(1)} $unit" else "Waiting for readings…",
                    confirmed = rangeValid
                ),
                EvalPhase(
                    id = "change",
                    label = changeLabel(),
                    detail = "Observed shift: ${delta.format(2)} $unit (optional, need ≥ ${changeMin.format(2)} $unit)",
                    confirmed = changeConfirmed
                )
            )
        )
    }
}

class TemperatureEvaluator : PlausibilityEvaluator(
    minValid = SensorTestConfig.TEMP_MIN_C,
    maxValid = SensorTestConfig.TEMP_MAX_C,
    changeMin = SensorTestConfig.TEMP_CHANGE_MIN_C,
    unit = "°C",
    testName = "Ambient temperature"
) {
    override fun changeLabel(): String = "Changes when warmed or breathed on"
    override fun rangeLabel(): String = "Plausible range (−40 to 85 °C)"
}

class HumidityEvaluator : PlausibilityEvaluator(
    minValid = SensorTestConfig.HUMIDITY_MIN_PCT,
    maxValid = SensorTestConfig.HUMIDITY_MAX_PCT,
    changeMin = SensorTestConfig.HUMIDITY_CHANGE_MIN_PCT,
    unit = "%",
    testName = "Relative humidity"
) {
    override fun changeLabel(): String = "Changes when breathed on"
    override fun rangeLabel(): String = "Plausible range (0 to 100%)"
}
