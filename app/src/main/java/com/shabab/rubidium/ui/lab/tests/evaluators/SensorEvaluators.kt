package com.shabab.rubidium.ui.lab.tests.evaluators

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * W4.2 — pure, JVM-testable evaluators for the sensor hardware tests.
 *
 * Each evaluator is fed by the live sensor flow (see SensorLiveSource / the
 * test screens' rememberManagedSensor) and owns one thing only: judging the
 * raw values against [SensorTestConfig]. No Android framework calls, no clock
 * reads — time always arrives as an argument (event timestamps, or the UI's
 * ticker calling [SensorEvaluator.tick] with elapsedRealtimeNanos()).
 *
 * The UI renders [SensorTestEval.phases] as its checklist and calls
 * suggestPass() when [SensorTestEval.passed] flips true; the user can still
 * override in the ActionBar. A timeout never auto-fails: the evaluator
 * reports [SensorTestEval.timedOut] and the UI shows the reason, leaving the
 * verdict to the user.
 */

data class EvalPhase(
    val id: String,
    val label: String,
    val detail: String,
    val confirmed: Boolean
)

data class SensorTestEval(
    /** All required phases confirmed (drift / change evidence may be advisory). */
    val passed: Boolean,
    /** The test ran out of time without passing (see [failReason]). */
    val timedOut: Boolean = false,
    /** Set when the sensor is present but its values cannot be real. The UI
     *  records this as Not supported, never as Fail. */
    val implausible: Boolean = false,
    /** Why the test timed out, when it did. */
    val failReason: String? = null,
    /** Advisory flag that does not block a Pass (e.g. gyro drift). */
    val flagNote: String? = null,
    /** One-line note for the suggested Pass / recorded result. */
    val note: String,
    /** Measured values for the recorded TestResult (e.g. zFlat, minLux). */
    val measuredValues: Map<String, String> = emptyMap(),
    /** Checklist rows, in the order the UI shows them. */
    val phases: List<EvalPhase> = emptyList()
)

interface SensorEvaluator {
    /** One sensor sample. Values are the raw SensorEvent.values; [timestampNs]
     *  is SensorEvent.timestamp (boot nanoseconds). */
    fun onEvent(values: FloatArray, timestampNs: Long)

    /** Periodic heartbeat for timeouts. [nowNs] is elapsedRealtimeNanos(). */
    fun tick(nowNs: Long) {}

    fun snapshot(): SensorTestEval
}

/** Tracks "condition held continuously for [sustainMs]" for one phase. */
internal class SustainTracker(private val sustainMs: Long) {
    private var sinceNs: Long? = null
    var confirmed: Boolean = false
        private set
    /** The sample values that confirmed the phase, for measuredValues. */
    var confirmingValues: FloatArray? = null
        private set

    fun update(holds: Boolean, timestampNs: Long, values: FloatArray) {
        if (confirmed) return
        if (!holds) {
            sinceNs = null
            return
        }
        val since = sinceNs
        if (since == null) {
            sinceNs = timestampNs
        } else if (timestampNs - since >= sustainMs * 1_000_000L) {
            confirmed = true
            confirmingValues = values.copyOf()
        }
    }

    fun reset() {
        sinceNs = null
        confirmed = false
        confirmingValues = null
    }
}

internal fun Float.format(decimals: Int): String = "%.${decimals}f".format(this)

/** Shortest angular distance between two headings, 0..180 degrees. */
internal fun headingShiftDeg(fromDeg: Float, toDeg: Float): Float {
    val raw = abs(toDeg - fromDeg)
    return if (raw > 180f) 360f - raw else raw
}

// ---------------------------------------------------------------------------
// Accelerometer
// ---------------------------------------------------------------------------

/**
 * Flat (z ≈ +9.8), flipped (z ≈ −9.8), on a side (|x| or |y| ≈ 9.8) — each
 * held for [SensorTestConfig.ACCEL_SUSTAIN_MS]. Pass when all three confirm.
 */
class AccelerometerEvaluator : SensorEvaluator {
    private val flat = SustainTracker(SensorTestConfig.ACCEL_SUSTAIN_MS)
    private val flipped = SustainTracker(SensorTestConfig.ACCEL_SUSTAIN_MS)
    private val side = SustainTracker(SensorTestConfig.ACCEL_SUSTAIN_MS)

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        val x = values.getOrElse(0) { 0f }
        val y = values.getOrElse(1) { 0f }
        val z = values.getOrElse(2) { 0f }
        flat.update(abs(z - SensorTestConfig.GRAVITY_MS2) <= SensorTestConfig.ACCEL_FLAT_TOLERANCE_MS2, timestampNs, values)
        flipped.update(abs(z + SensorTestConfig.GRAVITY_MS2) <= SensorTestConfig.ACCEL_FLAT_TOLERANCE_MS2, timestampNs, values)
        val sideHolds = abs(abs(x) - SensorTestConfig.GRAVITY_MS2) <= SensorTestConfig.ACCEL_SIDE_TOLERANCE_MS2 ||
            abs(abs(y) - SensorTestConfig.GRAVITY_MS2) <= SensorTestConfig.ACCEL_SIDE_TOLERANCE_MS2
        side.update(sideHolds, timestampNs, values)
    }

    override fun snapshot(): SensorTestEval {
        val passed = flat.confirmed && flipped.confirmed && side.confirmed
        val zFlat = flat.confirmingValues?.getOrElse(2) { 0f }
        val zFlip = flipped.confirmingValues?.getOrElse(2) { 0f }
        val sideValues = side.confirmingValues
        val sideAxis = if (sideValues != null) {
            if (abs(abs(sideValues.getOrElse(0) { 0f }) - SensorTestConfig.GRAVITY_MS2) <= SensorTestConfig.ACCEL_SIDE_TOLERANCE_MS2) "x" else "y"
        } else {
            "x"
        }
        val sideValue = sideValues?.getOrElse(if (sideAxis == "x") 0 else 1) { 0f } ?: 0f
        return SensorTestEval(
            passed = passed,
            note = if (passed) {
                "Flat (+9.8), face down (−9.8), and side tilt (±9.8 m/s²) confirmed"
            } else {
                "Hold flat, flip face down, then tilt onto a side"
            },
            measuredValues = buildMap {
                if (zFlat != null) put("zFlat", "${zFlat.format(2)} m/s²")
                if (zFlip != null) put("zFlip", "${zFlip.format(2)} m/s²")
                if (side.confirmed) put("side$sideAxis", "${sideValue.format(2)} m/s²")
            },
            phases = listOf(
                EvalPhase(
                    id = "flat",
                    label = "Lie flat face up",
                    detail = "Z near +9.8 m/s² (±0.6)",
                    confirmed = flat.confirmed
                ),
                EvalPhase(
                    id = "facedown",
                    label = "Flip face down",
                    detail = "Z near −9.8 m/s² (±0.6)",
                    confirmed = flipped.confirmed
                ),
                EvalPhase(
                    id = "side",
                    label = "Tilt on a side",
                    detail = "X or Y near ±9.8 m/s² (±0.8)",
                    confirmed = side.confirmed
                )
            )
        )
    }
}

// ---------------------------------------------------------------------------
// Gyroscope
// ---------------------------------------------------------------------------

/**
 * Integrates |ω| per axis (above the noise floor) and passes when each axis
 * reaches 60° within 30 s. The rest/drift check is advisory: a 3 s still
 * window under 0.05 rad/s confirms clean zero-rate; if the test passes
 * without one, the result is still a Pass, flagged with a drift note.
 */
class GyroscopeEvaluator : SensorEvaluator {
    private var lastTsNs: Long = 0L
    private var startTsNs: Long? = null
    private var integratedXDeg: Float = 0f
    private var integratedYDeg: Float = 0f
    private var integratedZDeg: Float = 0f
    private var restSinceNs: Long? = null
    private var stillConfirmed: Boolean = false
    /** Lowest |ω| ever seen — reported so a drift flag has a number. */
    private var lowestMagnitude: Float = Float.POSITIVE_INFINITY
    private var currentMagnitude: Float = 0f
    private var timedOut: Boolean = false

    val xDeg: Float get() = integratedXDeg
    val yDeg: Float get() = integratedYDeg
    val zDeg: Float get() = integratedZDeg

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        if (startTsNs == null) startTsNs = timestampNs
        val wx = values.getOrElse(0) { 0f }
        val wy = values.getOrElse(1) { 0f }
        val wz = values.getOrElse(2) { 0f }
        val dtSec = if (lastTsNs > 0L && timestampNs > lastTsNs) {
            ((timestampNs - lastTsNs) / 1_000_000_000f).coerceIn(0.001f, 0.5f)
        } else {
            0.05f
        }
        lastTsNs = timestampNs
        val radToDeg = (180.0 / PI).toFloat()
        if (abs(wx) > SensorTestConfig.GYRO_NOISE_FLOOR_RAD_S) integratedXDeg += abs(wx * dtSec) * radToDeg
        if (abs(wy) > SensorTestConfig.GYRO_NOISE_FLOOR_RAD_S) integratedYDeg += abs(wy * dtSec) * radToDeg
        if (abs(wz) > SensorTestConfig.GYRO_NOISE_FLOOR_RAD_S) integratedZDeg += abs(wz * dtSec) * radToDeg

        val mag = sqrt(wx * wx + wy * wy + wz * wz)
        currentMagnitude = mag
        if (mag < lowestMagnitude) lowestMagnitude = mag
        if (mag < SensorTestConfig.GYRO_DRIFT_MAX_RAD_S) {
            val since = restSinceNs
            if (since == null) {
                restSinceNs = timestampNs
            } else if (timestampNs - since >= SensorTestConfig.GYRO_REST_MS * 1_000_000L) {
                stillConfirmed = true
            }
        } else {
            restSinceNs = null
        }
    }

    override fun tick(nowNs: Long) {
        val start = startTsNs ?: return
        if (!timedOut && !axesDone() && nowNs - start >= SensorTestConfig.GYRO_TIMEOUT_MS * 1_000_000L) {
            timedOut = true
        }
    }

    private fun axesDone(): Boolean =
        integratedXDeg >= SensorTestConfig.GYRO_AXIS_TARGET_DEG &&
            integratedYDeg >= SensorTestConfig.GYRO_AXIS_TARGET_DEG &&
            integratedZDeg >= SensorTestConfig.GYRO_AXIS_TARGET_DEG

    override fun snapshot(): SensorTestEval {
        val xDone = integratedXDeg >= SensorTestConfig.GYRO_AXIS_TARGET_DEG
        val yDone = integratedYDeg >= SensorTestConfig.GYRO_AXIS_TARGET_DEG
        val zDone = integratedZDeg >= SensorTestConfig.GYRO_AXIS_TARGET_DEG
        val passed = xDone && yDone && zDone
        val lowest = if (lowestMagnitude.isFinite()) lowestMagnitude else 0f
        return SensorTestEval(
            passed = passed,
            timedOut = timedOut,
            failReason = if (timedOut) "30 s elapsed without 60° on all three axes" else null,
            flagNote = if (passed && !stillConfirmed) {
                "Drift check inconclusive — lowest rest rate ${lowest.format(3)} rad/s (need < 0.05 for 3 s)"
            } else {
                null
            },
            note = if (passed) {
                "3-axis rotation ≥ 60°" + if (stillConfirmed) " and zero-rate stability confirmed" else " (drift check inconclusive)"
            } else if (timedOut) {
                "Timed out — rotate further on each axis, then hold still"
            } else {
                "Rotate about 90° around X, Y, and Z axes, then rest the phone still"
            },
            measuredValues = mapOf(
                "xRot" to "${integratedXDeg.toInt()}°",
                "yRot" to "${integratedYDeg.toInt()}°",
                "zRot" to "${integratedZDeg.toInt()}°",
                "drift" to "${lowest.format(3)} rad/s"
            ),
            phases = listOf(
                EvalPhase(
                    id = "axis_x",
                    label = "Pitch rotation (X ≥ 60°)",
                    detail = "${integratedXDeg.toInt()}° / 60° integrated",
                    confirmed = xDone
                ),
                EvalPhase(
                    id = "axis_y",
                    label = "Roll rotation (Y ≥ 60°)",
                    detail = "${integratedYDeg.toInt()}° / 60° integrated",
                    confirmed = yDone
                ),
                EvalPhase(
                    id = "axis_z",
                    label = "Yaw rotation (Z ≥ 60°)",
                    detail = "${integratedZDeg.toInt()}° / 60° integrated",
                    confirmed = zDone
                ),
                EvalPhase(
                    id = "drift",
                    label = "Hold still (drift < 0.05 rad/s)",
                    detail = if (stillConfirmed) {
                        "Zero-rate held for 3 s"
                    } else {
                        "Current magnitude ${currentMagnitude.format(3)} rad/s"
                    },
                    confirmed = stillConfirmed
                )
            )
        )
    }
}

// ---------------------------------------------------------------------------
// Magnetometer
// ---------------------------------------------------------------------------

/**
 * Field 25–65 µT held 1 s, plus a ≥ 90° heading swing while rotating.
 * [onAccuracyChanged] feeds the figure-8 hint: below ACCURACY_MEDIUM the
 * compass is uncalibrated and the UI should say so.
 */
class MagnetometerEvaluator : SensorEvaluator {
    /** Accuracy constants mirror SensorManager.SENSOR_STATUS_* without
     *  importing android.hardware in this pure file. */
    companion object {
        const val ACCURACY_MEDIUM: Int = 2
    }

    private val fieldInRange = SustainTracker(SensorTestConfig.MAG_SUSTAIN_MS)
    private var initialHeadingDeg: Float? = null
    private var maxHeadingShiftDeg: Float = 0f
    private var currentHeadingDeg: Float = 0f
    private var currentFieldUt: Float = 0f
    private var hasReading: Boolean = false
    private var lowAccuracy: Boolean = false

    val headingDeg: Float get() = currentHeadingDeg
    val fieldUt: Float get() = currentFieldUt
    val needsCalibration: Boolean get() = lowAccuracy

    fun onAccuracyChanged(accuracy: Int) {
        lowAccuracy = accuracy < ACCURACY_MEDIUM
    }

    override fun onEvent(values: FloatArray, timestampNs: Long) {
        val mx = values.getOrElse(0) { 0f }
        val my = values.getOrElse(1) { 0f }
        val mz = values.getOrElse(2) { 0f }
        hasReading = true
        currentFieldUt = sqrt(mx * mx + my * my + mz * mz)
        fieldInRange.update(
            currentFieldUt in SensorTestConfig.MAG_MIN_UT..SensorTestConfig.MAG_MAX_UT,
            timestampNs,
            values
        )
        currentHeadingDeg = (((atan2(my.toDouble(), mx.toDouble()) * 180.0 / PI) + 360.0) % 360.0).toFloat()
        val baseline = initialHeadingDeg
        if (baseline == null) {
            initialHeadingDeg = currentHeadingDeg
        } else {
            val shift = headingShiftDeg(baseline, currentHeadingDeg)
            if (shift > maxHeadingShiftDeg) maxHeadingShiftDeg = shift
        }
    }

    override fun snapshot(): SensorTestEval {
        val shiftDone = maxHeadingShiftDeg >= SensorTestConfig.MAG_HEADING_MIN_DEG
        val passed = fieldInRange.confirmed && shiftDone
        return SensorTestEval(
            passed = passed,
            flagNote = if (lowAccuracy) "Low compass accuracy — draw a figure 8 to calibrate" else null,
            note = if (passed) {
                "Geomagnetic field ${currentFieldUt.format(1)} µT & compass rotation confirmed"
            } else {
                "Draw a figure 8 to calibrate the compass, then rotate the phone horizontally"
            },
            measuredValues = mapOf(
                "field" to "${currentFieldUt.format(1)} µT",
                "headingShift" to "${maxHeadingShiftDeg.toInt()}°"
            ),
            phases = listOf(
                EvalPhase(
                    id = "field",
                    label = "Geomagnetic field 25–65 µT",
                    detail = if (hasReading) "${currentFieldUt.format(1)} µT measured" else "Draw a figure 8 to calibrate",
                    confirmed = fieldInRange.confirmed
                ),
                EvalPhase(
                    id = "heading",
                    label = "Heading rotates ≥ 90°",
                    detail = "${maxHeadingShiftDeg.toInt()}° shift observed" + if (lowAccuracy) " · draw a figure 8" else "",
                    confirmed = shiftDone
                )
            )
        )
    }
}
