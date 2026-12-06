package com.shabab.rubidium

import com.shabab.rubidium.ui.lab.tests.evaluators.AccelerometerEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.BarometerEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.GyroscopeEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.HumidityEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.LightEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.MagnetometerEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.ProximityEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.StepCounterEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.TemperatureEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W4.2 — each sensor Evaluator driven by synthetic streams: pass, fail,
 * timeout, and threshold edges. No Android framework involved; timestamps
 * are boot nanoseconds, 20 ms apart unless noted.
 */
class SensorEvaluatorsTest {

    companion object {
        private const val T0 = 1_000_000_000L
        private const val STEP_20MS = 20_000_000L
        private const val SECOND_NS = 1_000_000_000L
    }

    /** Feed [count] identical samples, [stepNs] apart, starting at [startNs]. */
    private fun feed(
        onEvent: (FloatArray, Long) -> Unit,
        values: FloatArray,
        count: Int,
        startNs: Long = T0,
        stepNs: Long = STEP_20MS
    ): Long {
        var ts = startNs
        repeat(count) {
            onEvent(values.copyOf(), ts)
            ts += stepNs
        }
        return ts
    }

    // -- Accelerometer -------------------------------------------------------

    @Test
    fun accelerometer_passesOnFlatFlipAndSide() {
        val ev = AccelerometerEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 0f, 9.8f), 60) // flat 1.2 s
        assertTrue(ev.snapshot().phases[0].confirmed)
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 0f, -9.8f), 60, ts) // flipped
        assertTrue(ev.snapshot().phases[1].confirmed)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 9.8f, 0f), 60, ts) // on a side via Y
        val snap = ev.snapshot()
        assertTrue(snap.passed)
        assertEquals("9.80 m/s²", snap.measuredValues["zFlat"])
        assertEquals("-9.80 m/s²", snap.measuredValues["zFlip"])
        assertEquals("9.80 m/s²", snap.measuredValues["sidey"])
    }

    @Test
    fun accelerometer_briefDipResetsSustain() {
        val ev = AccelerometerEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 0f, 9.8f), 25, T0) // 0.5 s only
        assertFalse(ev.snapshot().phases[0].confirmed)
        // Break the hold, then hold a full second.
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(5f, 5f, 5f), 5, ts)
        ts += 5 * STEP_20MS
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 0f, 9.8f), 60, ts)
        assertTrue(ev.snapshot().phases[0].confirmed)
    }

    @Test
    fun accelerometer_toleranceEdge() {
        // Just inside: z = 9.25 is 0.55 inside the ±0.6 band. Just outside:
        // z = 9.19 is 0.61 away. (Exact-bandary values are avoided: float32
        // rounding makes 9.8f − 9.2f land a hair above 0.6f.)
        val ev = AccelerometerEvaluator()
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 0f, 9.25f), 60)
        assertTrue(ev.snapshot().phases[0].confirmed)
        val ev2 = AccelerometerEvaluator()
        feed({ v, t -> ev2.onEvent(v, t) }, floatArrayOf(0f, 0f, 9.19f), 60)
        assertFalse(ev2.snapshot().phases[0].confirmed)
    }

    @Test
    fun accelerometer_sideToleranceEdge() {
        // Just inside: |x| = 9.05 is 0.75 inside the ±0.8 band. Just outside:
        // |x| = 8.99 is 0.81 away.
        val ev = AccelerometerEvaluator()
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(9.05f, 0f, 0f), 60)
        assertTrue(ev.snapshot().phases[2].confirmed)
        val ev2 = AccelerometerEvaluator()
        feed({ v, t -> ev2.onEvent(v, t) }, floatArrayOf(8.99f, 0f, 0f), 60)
        assertFalse(ev2.snapshot().phases[2].confirmed)
    }

    // -- Gyroscope -----------------------------------------------------------

    @Test
    fun gyroscope_passesAfterThreeAxesAndStill() {
        val ev = GyroscopeEvaluator()
        var ts = T0
        // 1.5 rad/s for 1 s ≈ 86° per axis.
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(1.5f, 0f, 0f), 50, ts)
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 1.5f, 0f), 50, ts)
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 0f, 1.5f), 50, ts)
        // Axes done: passes already (drift is advisory, flagged not failed).
        val beforeStill = ev.snapshot()
        assertTrue(beforeStill.passed)
        assertNotNull(beforeStill.flagNote)
        assertFalse(beforeStill.phases[3].confirmed)
        // Hold still 3 s at 0.01 rad/s.
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0.01f, 0f, 0f), 160, ts)
        val snap = ev.snapshot()
        assertTrue(snap.passed)
        assertTrue(snap.phases[3].confirmed)
        assertNull(snap.flagNote)
    }

    @Test
    fun gyroscope_passWithoutStillIsFlaggedNotFailed() {
        val ev = GyroscopeEvaluator()
        var ts = T0
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(1.5f, 0f, 0f), 50, ts)
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 1.5f, 0f), 50, ts)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 0f, 1.5f), 50, ts)
        val snap = ev.snapshot()
        assertTrue(snap.passed)
        assertNotNull(snap.flagNote)
        assertTrue(snap.flagNote!!.contains("Drift"))
    }

    @Test
    fun gyroscope_noiseFloorIgnoredAndTimeout() {
        val ev = GyroscopeEvaluator()
        // 0.05 rad/s is below the 0.08 noise floor: integrates nothing.
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0.05f, 0f, 0f), 100)
        assertEquals(0f, ev.xDeg, 0.001f)
        ev.tick(T0 + 31 * SECOND_NS)
        assertTrue(ev.snapshot().timedOut)
        assertEquals("30 s elapsed without 60° on all three axes", ev.snapshot().failReason)
    }

    // -- Magnetometer --------------------------------------------------------

    @Test
    fun magnetometer_passesOnFieldAndHeadingSwing() {
        val ev = MagnetometerEvaluator()
        // Field 40 µT pointing east (heading 0°), then rotate to north (90°).
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(40f, 0f, 0f), 60)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 40f, 0f), 10, ts)
        val snap = ev.snapshot()
        assertTrue(snap.passed)
        assertEquals("40.0 µT", snap.measuredValues["field"])
        assertEquals("90°", snap.measuredValues["headingShift"])
    }

    @Test
    fun magnetometer_outOfRangeFieldDoesNotPass() {
        val ev = MagnetometerEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(10f, 0f, 0f), 60)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f, 10f, 0f), 10, ts)
        assertFalse(ev.snapshot().passed)
        assertFalse(ev.snapshot().phases[0].confirmed)
    }

    @Test
    fun magnetometer_lowAccuracyRequestsFigureEight() {
        val ev = MagnetometerEvaluator()
        ev.onAccuracyChanged(1) // SENSOR_STATUS_ACCURACY_LOW
        assertTrue(ev.needsCalibration)
        assertNotNull(ev.snapshot().flagNote)
        ev.onAccuracyChanged(3) // SENSOR_STATUS_ACCURACY_HIGH
        assertFalse(ev.needsCalibration)
    }

    // -- Proximity -----------------------------------------------------------

    @Test
    fun proximity_passesOnNearAndFar() {
        val ev = ProximityEvaluator()
        ev.maxRangeCm = 5f
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f), 5)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(5f), 5, ts)
        assertTrue(ev.snapshot().passed)
    }

    @Test
    fun proximity_farCountsAtFiveCmBelowMaxRange() {
        val ev = ProximityEvaluator()
        ev.maxRangeCm = 8f
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(2f), 5) // near (< 8)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(6f), 5, T0 + 5 * STEP_20MS) // far (≥ 5 cm)
        assertTrue(ev.snapshot().passed)
    }

    @Test
    fun proximity_timeoutWithoutFar() {
        val ev = ProximityEvaluator()
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f), 10)
        ev.tick(T0 + 21 * SECOND_NS)
        val snap = ev.snapshot()
        assertTrue(snap.timedOut)
        assertEquals("No change within 20 s", snap.failReason)
        assertFalse(snap.passed)
    }

    // -- Light ---------------------------------------------------------------

    @Test
    fun light_passesOnCoverAndUncover() {
        val ev = LightEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(200f), 5) // baseline 200 lx
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(3f), 5, ts) // covered
        assertTrue(ev.snapshot().phases[0].confirmed)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(150f), 5, ts) // uncovered: 150 ≥ 5×3
        assertTrue(ev.snapshot().passed)
    }

    @Test
    fun light_dimRoomCoverPasses() {
        // Baseline 20 lx (dim room): covering to 4 lx is ≤ 5 lx, so the plain
        // cover rule fires. (Note: with baseline < 50 the prompt's "≤ 10% of
        // baseline" clause is subsumed by the < 5 lx clause, since 10% of a
        // sub-50 baseline is always < 5 — both are implemented as written.)
        val ev = LightEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(20f), 5) // dim baseline 20 lx
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(4f), 5, ts)
        assertTrue(ev.snapshot().phases[0].confirmed)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(60f), 5, ts) // 60 ≥ 5×4 = 20
        assertTrue(ev.snapshot().passed)
    }

    @Test
    fun light_riseFloorPreventsNoisePass() {
        val ev = LightEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(100f), 5)
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(0f), 5, ts) // covered to 0
        assertEquals(15f, ev.riseTargetLux, 0.001f) // 5×0 floored to 15 lx
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(10f), 5, ts) // 10 < 15: not a real uncover
        assertFalse(ev.snapshot().passed)
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(30f), 5, T0 + 15 * STEP_20MS)
        assertTrue(ev.snapshot().passed)
    }

    // -- Barometer -----------------------------------------------------------

    @Test
    fun barometer_passesWhenSteadyFiveSeconds() {
        val ev = BarometerEvaluator()
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(1013.25f), 260) // 5.2 s steady
        val snap = ev.snapshot()
        assertTrue(snap.passed)
        assertEquals("1013.25 hPa", snap.measuredValues["pressure"])
        assertEquals("0.000 hPa", snap.measuredValues["pressureStd"])
    }

    @Test
    fun barometer_jumpResetsStabilityClock() {
        val ev = BarometerEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(1013.0f), 150) // 3 s steady
        assertFalse(ev.snapshot().passed)
        ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(1015.5f), 5, ts) // jump > 1 hPa
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(1015.5f), 260, ts) // 5.2 s at the new level
        assertTrue(ev.snapshot().passed)
        assertTrue(ev.pressureStdHpa >= 0f)
    }

    @Test
    fun barometer_outOfRangeDoesNotPass() {
        val ev = BarometerEvaluator()
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(200f), 260)
        val snap = ev.snapshot()
        assertFalse(snap.passed)
        assertFalse(snap.phases[0].confirmed)
    }

    // -- Step counter ----------------------------------------------------------

    @Test
    fun stepCounter_passesOnCounterDelta() {
        val ev = StepCounterEvaluator()
        ev.onCounterEvent(1000f, T0)
        ev.onCounterEvent(1008f, T0 + SECOND_NS)
        val snap = ev.snapshot()
        assertTrue(snap.passed)
        assertEquals("8", snap.measuredValues["steps"])
    }

    @Test
    fun stepCounter_passesOnDetectorEvents() {
        val ev = StepCounterEvaluator()
        repeat(8) { i ->
            ev.onDetectorEvent(T0 + i * SECOND_NS)
        }
        assertTrue(ev.snapshot().passed)
    }

    @Test
    fun stepCounter_timeoutAndPermissionSkip() {
        val ev = StepCounterEvaluator()
        ev.onCounterEvent(500f, T0)
        ev.onCounterEvent(503f, T0 + SECOND_NS)
        ev.tick(T0 + 61 * SECOND_NS)
        val snap = ev.snapshot()
        assertTrue(snap.timedOut)
        assertFalse(snap.passed)

        val denied = StepCounterEvaluator()
        denied.permissionDenied = true
        assertTrue(denied.snapshot().note.contains("skipped"))
        assertFalse(denied.snapshot().phases[0].confirmed)
    }

    // -- Temperature / humidity -------------------------------------------------

    @Test
    fun temperature_passesWhenPlausibleAndFlagsImplausible() {
        val ev = TemperatureEvaluator()
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(25f), 5)
        assertTrue(ev.snapshot().passed)
        assertFalse(ev.snapshot().implausible)

        val bad = TemperatureEvaluator()
        feed({ v, t -> bad.onEvent(v, t) }, floatArrayOf(100f), 5)
        val snap = bad.snapshot()
        assertFalse(snap.passed)
        assertTrue(snap.implausible)
        assertTrue(snap.note.contains("implausible"))
    }

    @Test
    fun humidity_passesWhenPlausibleAndTracksChange() {
        val ev = HumidityEvaluator()
        var ts = feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(45f), 5)
        assertTrue(ev.snapshot().passed)
        assertFalse(ev.snapshot().phases[1].confirmed) // no change yet
        feed({ v, t -> ev.onEvent(v, t) }, floatArrayOf(48f), 5, ts)
        assertTrue(ev.snapshot().phases[1].confirmed) // Δ 3% ≥ 1.5%
        assertEquals("3.00 %", ev.snapshot().measuredValues["delta"])

        val bad = HumidityEvaluator()
        feed({ v, t -> bad.onEvent(v, t) }, floatArrayOf(101f), 5)
        assertTrue(bad.snapshot().implausible)
    }
}
