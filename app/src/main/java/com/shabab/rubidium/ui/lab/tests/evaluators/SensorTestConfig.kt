package com.shabab.rubidium.ui.lab.tests.evaluators

/**
 * W4.2 — every threshold the sensor hardware tests judge by, in one place.
 *
 * The live test screens feed raw [android.hardware.SensorEvent] values into the
 * pure evaluators in this package; the screens themselves contain no threshold
 * logic any more, so a threshold change is a one-line edit here and the unit
 * tests in SensorEvaluatorsTest cover the edges.
 *
 * All durations are milliseconds; all angles are degrees unless noted.
 * Event timestamps are [android.hardware.SensorEvent.timestamp] nanoseconds
 * (boot clock, same domain as SystemClock.elapsedRealtimeNanos()).
 */
object SensorTestConfig {

    /** Standard gravity, m/s^2. */
    const val GRAVITY_MS2: Float = 9.8f

    // -- Accelerometer -------------------------------------------------------
    /** Flat / flipped: |z ∓ 9.8| must stay inside this for [ACCEL_SUSTAIN_MS]. */
    const val ACCEL_FLAT_TOLERANCE_MS2: Float = 0.6f
    /** On a side: |x| or |y| must stay within 9.8 ± this for [ACCEL_SUSTAIN_MS]. */
    const val ACCEL_SIDE_TOLERANCE_MS2: Float = 0.8f
    /** Each phase must hold continuously for this long to count. */
    const val ACCEL_SUSTAIN_MS: Long = 1_000L

    // -- Gyroscope -----------------------------------------------------------
    /** Integrated rotation needed per axis. 60° = 1.05 rad. */
    const val GYRO_AXIS_TARGET_DEG: Float = 60f
    /** |ω| below this is treated as sensor noise, not rotation. */
    const val GYRO_NOISE_FLOOR_RAD_S: Float = 0.08f
    /** Rest is |ω| below this. */
    const val GYRO_DRIFT_MAX_RAD_S: Float = 0.05f
    /** Rest must hold this long to confirm a clean zero-rate. */
    const val GYRO_REST_MS: Long = 3_000L
    /** Whole test fails on timeout after this. */
    const val GYRO_TIMEOUT_MS: Long = 30_000L

    // -- Magnetometer --------------------------------------------------------
    const val MAG_MIN_UT: Float = 25f
    const val MAG_MAX_UT: Float = 65f
    /** Field must stay in range this long to count. */
    const val MAG_SUSTAIN_MS: Long = 1_000L
    /** Heading must swing at least this far while rotating. */
    const val MAG_HEADING_MIN_DEG: Float = 90f

    // -- Proximity -----------------------------------------------------------
    /** Whole test fails on timeout after this ("no change"). */
    const val PROX_TIMEOUT_MS: Long = 20_000L
    /** Far state also counts at this distance even if below max range. */
    const val PROX_FAR_MIN_CM: Float = 5f
    /** Fallback max range when the sensor does not report one. */
    const val PROX_DEFAULT_MAX_RANGE_CM: Float = 5f

    // -- Light ---------------------------------------------------------------
    /** Covered when the reading drops below this… */
    const val LIGHT_COVER_MAX_LX: Float = 5f
    /** …or, when the room itself is dim (baseline below this), to ≤ 10% of baseline. */
    const val LIGHT_DIM_BASELINE_MAX_LX: Float = 50f
    const val LIGHT_COVER_FRACTION_OF_BASELINE: Float = 0.10f
    /** Uncovered when the reading rises to ≥ this multiple of the covered value. */
    const val LIGHT_RISE_FACTOR: Float = 5f
    /** Sanity floor for the rise target: a covered value near 0 lx must not let
     *  a 2–3 lx wobble pass as "uncovered". */
    const val LIGHT_RISE_MIN_LX: Float = 15f

    // -- Barometer -----------------------------------------------------------
    const val BARO_MIN_HPA: Float = 300f
    const val BARO_MAX_HPA: Float = 1100f
    /** Pressure must stay within ± this of the anchor… */
    const val BARO_STABILITY_TOL_HPA: Float = 1f
    /** …for this long to count as steady. */
    const val BARO_STABLE_MS: Long = 5_000L

    // -- Step counter --------------------------------------------------------
    /** Pass at this many steps… */
    const val STEP_PASS_COUNT: Int = 8
    /** …while the UI tells the user to walk 10. */
    const val STEP_TARGET_TEXT_COUNT: Int = 10
    /** Whole test fails on timeout after this. */
    const val STEP_TIMEOUT_MS: Long = 60_000L

    // -- Temperature / humidity ----------------------------------------------
    const val TEMP_MIN_C: Float = -40f
    const val TEMP_MAX_C: Float = 85f
    /** Extra (informational) change evidence: breathe/warm response. */
    const val TEMP_CHANGE_MIN_C: Float = 0.4f
    const val HUMIDITY_MIN_PCT: Float = 0f
    const val HUMIDITY_MAX_PCT: Float = 100f
    /** Extra (informational) change evidence: breath response. */
    const val HUMIDITY_CHANGE_MIN_PCT: Float = 1.5f
}
