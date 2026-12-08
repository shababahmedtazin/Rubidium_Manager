package com.shabab.rubidium.data.real.sensors

import android.hardware.Sensor
import com.shabab.rubidium.data.model.LabSensorGroup
import com.shabab.rubidium.data.model.LabSensorVisualKind
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale
import kotlin.math.sqrt

/**
 * W4.1 — pure Android sensor → Lab model mapping. Unit-tested.
 *
 * Entry ids match the fake catalog's ids where a canonical sensor exists
 * (so the UI's core-sensor order, icons and test routing keep working);
 * vendor-specific types (≥ 33171000) get `vendor_<type>` ids and are
 * shown by name in the Other group.
 *
 * Rotation-vector family values are exposed as pitch/roll/yaw degrees
 * (x = pitch, y = roll, z = yaw/azimuth), matching the fake's layout;
 * the reader converts the quaternion with
 * `SensorManager.getRotationMatrixFromVector` + `getOrientation`.
 */
object SensorTypeMap {

    data class SensorMeta(
        val id: String,
        val group: LabSensorGroup,
        val unit: String,
        val visualKind: LabSensorVisualKind,
        val shape: RubidiumShape,
        val hasThreeAxes: Boolean
    )

    fun metaFor(sensor: Sensor): SensorMeta = metaForType(sensor.type)

    /** Pure type → metadata (JVM-testable); vendor types get `vendor_<type>` ids. */
    fun metaForType(type: Int): SensorMeta = when (type) {
        Sensor.TYPE_ACCELEROMETER -> SensorMeta(
            "accelerometer", LabSensorGroup.MOTION, "m/s²",
            LabSensorVisualKind.BUBBLE_LEVEL, RubidiumShape.COOKIE_9, true
        )
        Sensor.TYPE_MAGNETIC_FIELD -> SensorMeta(
            "magnetometer", LabSensorGroup.POSITION, "µT",
            LabSensorVisualKind.COMPASS, RubidiumShape.SUNNY, true
        )
        Sensor.TYPE_ORIENTATION -> SensorMeta(
            "orientation", LabSensorGroup.POSITION, "°",
            LabSensorVisualKind.COMPASS, RubidiumShape.FLOWER, true
        )
        Sensor.TYPE_GYROSCOPE -> SensorMeta(
            "gyroscope", LabSensorGroup.MOTION, "rad/s",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.BURST, true
        )
        Sensor.TYPE_LIGHT -> SensorMeta(
            "ambient_light", LabSensorGroup.ENVIRONMENT, "lx",
            LabSensorVisualKind.LUX_METER, RubidiumShape.SUNNY, false
        )
        Sensor.TYPE_PRESSURE -> SensorMeta(
            "barometer", LabSensorGroup.ENVIRONMENT, "hPa",
            LabSensorVisualKind.BAROMETER_DIAL, RubidiumShape.GEM, false
        )
        Sensor.TYPE_TEMPERATURE -> SensorMeta(
            "device_temp", LabSensorGroup.ENVIRONMENT, "°C",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PILL, false
        )
        Sensor.TYPE_PROXIMITY -> SensorMeta(
            "proximity", LabSensorGroup.POSITION, "cm",
            LabSensorVisualKind.PROXIMITY_DOT, RubidiumShape.COOKIE_9, false
        )
        Sensor.TYPE_GRAVITY -> SensorMeta(
            "gravity", LabSensorGroup.MOTION, "m/s²",
            LabSensorVisualKind.BUBBLE_LEVEL, RubidiumShape.PENTAGON, true
        )
        Sensor.TYPE_LINEAR_ACCELERATION -> SensorMeta(
            "linear_accel", LabSensorGroup.MOTION, "m/s²",
            LabSensorVisualKind.BUBBLE_LEVEL, RubidiumShape.SOFT_BURST, true
        )
        Sensor.TYPE_ROTATION_VECTOR -> SensorMeta(
            "rotation_vector", LabSensorGroup.MOTION, "°",
            LabSensorVisualKind.COMPASS, RubidiumShape.CLOVER_4, true
        )
        Sensor.TYPE_RELATIVE_HUMIDITY -> SensorMeta(
            "humidity", LabSensorGroup.ENVIRONMENT, "%RH",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.CLOVER_4, false
        )
        Sensor.TYPE_AMBIENT_TEMPERATURE -> SensorMeta(
            "ambient_temp", LabSensorGroup.ENVIRONMENT, "°C",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PILL, false
        )
        Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> SensorMeta(
            "magnetometer_uncal", LabSensorGroup.POSITION, "µT",
            LabSensorVisualKind.COMPASS, RubidiumShape.SUNNY, true
        )
        Sensor.TYPE_GAME_ROTATION_VECTOR -> SensorMeta(
            "game_rotation", LabSensorGroup.OTHER, "°",
            LabSensorVisualKind.COMPASS, RubidiumShape.SOFT_BURST, true
        )
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> SensorMeta(
            "gyroscope_uncal", LabSensorGroup.MOTION, "rad/s",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.BURST, true
        )
        Sensor.TYPE_SIGNIFICANT_MOTION -> SensorMeta(
            "significant_motion", LabSensorGroup.MOTION, "triggers",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.GEM, false
        )
        Sensor.TYPE_STEP_DETECTOR -> SensorMeta(
            "step_detector", LabSensorGroup.MOTION, "steps",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PILL, false
        )
        Sensor.TYPE_STEP_COUNTER -> SensorMeta(
            "step_counter", LabSensorGroup.MOTION, "steps",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PILL, false
        )
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> SensorMeta(
            "geomagnetic_rotation", LabSensorGroup.POSITION, "°",
            LabSensorVisualKind.COMPASS, RubidiumShape.CLOVER_4, true
        )
        Sensor.TYPE_HEART_RATE -> SensorMeta(
            "heart_rate", LabSensorGroup.OTHER, "bpm",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.GEM, false
        )
        Sensor.TYPE_ACCELEROMETER_UNCALIBRATED -> SensorMeta(
            "accelerometer_uncal", LabSensorGroup.MOTION, "m/s²",
            LabSensorVisualKind.BUBBLE_LEVEL, RubidiumShape.COOKIE_9, true
        )
        // NOTE (W10.1): Sensor.TYPE_PICK_UP_GESTURE is not a public SDK
        // constant — the public sensor-type enum skips types 22-27
        // (tilt / wake / glance / pick-up / wrist-tilt / device-orientation
        // are HAL-internal). A pick-up gesture sensor therefore falls
        // through to the default meta below instead of this branch.
        Sensor.TYPE_STATIONARY_DETECT -> SensorMeta(
            "stationary_detect", LabSensorGroup.OTHER, "events",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PENTAGON, false
        )
        Sensor.TYPE_MOTION_DETECT -> SensorMeta(
            "motion_detect", LabSensorGroup.OTHER, "events",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PENTAGON, false
        )
        else -> SensorMeta(
            "vendor_$type", LabSensorGroup.OTHER, "",
            LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.GEM,
            type == Sensor.TYPE_POSE_6DOF
        )
    }

    /** Canonical ids the fake catalog listed (kept as Unsupported placeholders when absent). */
    val canonicalIds: List<String> = listOf(
        "accelerometer", "gyroscope", "linear_accel", "gravity",
        "rotation_vector", "step_counter", "significant_motion",
        "magnetometer", "orientation", "proximity",
        "ambient_light", "barometer", "ambient_temp", "humidity",
        "game_rotation", "pickup_gesture"
    )

    fun groupFor(type: Int): LabSensorGroup = when (type) {
        Sensor.TYPE_ACCELEROMETER,
        Sensor.TYPE_GYROSCOPE,
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED,
        Sensor.TYPE_ACCELEROMETER_UNCALIBRATED,
        Sensor.TYPE_GRAVITY,
        Sensor.TYPE_LINEAR_ACCELERATION,
        Sensor.TYPE_ROTATION_VECTOR,
        Sensor.TYPE_STEP_COUNTER,
        Sensor.TYPE_STEP_DETECTOR,
        Sensor.TYPE_SIGNIFICANT_MOTION -> LabSensorGroup.MOTION
        Sensor.TYPE_MAGNETIC_FIELD,
        Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED,
        Sensor.TYPE_ORIENTATION,
        Sensor.TYPE_PROXIMITY,
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> LabSensorGroup.POSITION
        Sensor.TYPE_LIGHT,
        Sensor.TYPE_PRESSURE,
        Sensor.TYPE_AMBIENT_TEMPERATURE,
        Sensor.TYPE_TEMPERATURE,
        Sensor.TYPE_RELATIVE_HUMIDITY -> LabSensorGroup.ENVIRONMENT
        else -> LabSensorGroup.OTHER
    }

    fun unitFor(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER,
        Sensor.TYPE_GRAVITY,
        Sensor.TYPE_LINEAR_ACCELERATION,
        Sensor.TYPE_ACCELEROMETER_UNCALIBRATED -> "m/s²"
        Sensor.TYPE_GYROSCOPE,
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> "rad/s"
        Sensor.TYPE_MAGNETIC_FIELD,
        Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> "µT"
        Sensor.TYPE_LIGHT -> "lx"
        Sensor.TYPE_PRESSURE -> "hPa"
        Sensor.TYPE_AMBIENT_TEMPERATURE,
        Sensor.TYPE_TEMPERATURE -> "°C"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "%RH"
        Sensor.TYPE_PROXIMITY -> "cm"
        Sensor.TYPE_STEP_COUNTER,
        Sensor.TYPE_STEP_DETECTOR -> "steps"
        Sensor.TYPE_HEART_RATE -> "bpm"
        Sensor.TYPE_ROTATION_VECTOR,
        Sensor.TYPE_GAME_ROTATION_VECTOR,
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
        Sensor.TYPE_ORIENTATION -> "°"
        Sensor.TYPE_SIGNIFICANT_MOTION -> "triggers"
        else -> ""
    }

    /** Human reporting mode: continuous / on-change / one-shot / special (trigger). */
    fun reportingMode(sensor: Sensor): String = reportingModeFor(sensor.reportingMode)

    /** Pure reporting-mode mapper (JVM-testable). */
    fun reportingModeFor(mode: Int): String = when (mode) {
        Sensor.REPORTING_MODE_CONTINUOUS -> "Continuous"
        Sensor.REPORTING_MODE_ON_CHANGE -> "On-change"
        Sensor.REPORTING_MODE_ONE_SHOT -> "One-shot"
        Sensor.REPORTING_MODE_SPECIAL_TRIGGER -> "Special (trigger)"
        else -> "Unknown"
    }

    fun isTriggerSensor(sensor: Sensor): Boolean =
        sensor.reportingMode == Sensor.REPORTING_MODE_SPECIAL_TRIGGER ||
            sensor.type == Sensor.TYPE_SIGNIFICANT_MOTION

    fun isOnChangeSensor(sensor: Sensor): Boolean =
        sensor.reportingMode == Sensor.REPORTING_MODE_ON_CHANGE

    fun isStepSensor(sensor: Sensor): Boolean =
        sensor.type == Sensor.TYPE_STEP_COUNTER || sensor.type == Sensor.TYPE_STEP_DETECTOR

    fun formatMinDelay(sensor: Sensor): String = formatMinDelayUs(sensor.minDelay)

    /** Pure min-delay formatter (JVM-testable). */
    fun formatMinDelayUs(minDelay: Int): String = when (minDelay) {
        0 -> "0 µs (on-change)"
        -1 -> "-1 µs (one-shot)"
        else -> "$minDelay µs (${1_000_000 / minDelay} Hz)"
    }

    fun formatPower(sensor: Sensor): String = formatPowerMa(sensor.power)

    /** Pure power formatter (JVM-testable). */
    fun formatPowerMa(power: Float): String =
        String.format(Locale.US, "%.2f mA", power)

    fun formatResolution(sensor: Sensor, unit: String): String =
        formatResolutionValue(sensor.resolution, unit)

    /** Pure resolution formatter (JVM-testable). */
    fun formatResolutionValue(resolution: Float, unit: String): String =
        if (unit.isBlank()) "$resolution" else "$resolution $unit"

    fun formatMaxRange(sensor: Sensor, unit: String): String =
        formatMaxRangeValue(sensor.maximumRange, unit)

    /** Pure max-range formatter (JVM-testable). */
    fun formatMaxRangeValue(maximumRange: Float, unit: String): String =
        if (unit.isBlank()) "$maximumRange" else "$maximumRange $unit"

    fun formatFifo(sensor: Sensor): String =
        formatFifoCounts(sensor.fifoMaxEventCount, sensor.fifoReservedEventCount)

    /** Pure FIFO formatter (JVM-testable). */
    fun formatFifoCounts(maxEvents: Int, reservedEvents: Int): String = when {
        maxEvents > 0 && reservedEvents > 0 ->
            "$maxEvents events (max) · $reservedEvents reserved"
        maxEvents > 0 -> "$maxEvents events (max)"
        else -> "0 events"
    }

    fun magnitude(values: FloatArray): Float {
        var sum = 0f
        for (v in values) sum += v * v
        return sqrt(sum)
    }

    /** One-line live summary, same layout as the fake catalog used. */
    fun liveSummary(type: Int, x: Float, y: Float, z: Float, maxRange: Float = 0f): String =
        when (type) {
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GRAVITY,
            Sensor.TYPE_LINEAR_ACCELERATION,
            Sensor.TYPE_ACCELEROMETER_UNCALIBRATED ->
                String.format(Locale.US, "X %.2f · Y %.2f · Z %.2f m/s²", x, y, z)
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_GYROSCOPE_UNCALIBRATED ->
                String.format(Locale.US, "X %.3f · Y %.3f · Z %.3f rad/s", x, y, z)
            Sensor.TYPE_MAGNETIC_FIELD,
            Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED ->
                String.format(Locale.US, "X %.1f · Y %.1f · Z %.1f µT", x, y, z)
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
            Sensor.TYPE_ORIENTATION ->
                String.format(Locale.US, "Pitch %.0f° · Roll %.0f° · Yaw %.0f°", x, y, z)
            Sensor.TYPE_LIGHT -> String.format(Locale.US, "%.0f lx", x)
            Sensor.TYPE_PROXIMITY ->
                if (x < maxRange) "Near · ${trimFloat(x)} cm" else "Far · ${trimFloat(maxRange)} cm"
            Sensor.TYPE_PRESSURE -> String.format(Locale.US, "%.1f hPa", x)
            Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR ->
                String.format(Locale.US, "%,d steps since boot", x.toLong())
            Sensor.TYPE_SIGNIFICANT_MOTION -> "${x.toInt()} wake triggers · One-shot"
            Sensor.TYPE_AMBIENT_TEMPERATURE, Sensor.TYPE_TEMPERATURE ->
                String.format(Locale.US, "%.1f °C", x)
            Sensor.TYPE_RELATIVE_HUMIDITY -> String.format(Locale.US, "%.0f %%RH", x)
            Sensor.TYPE_HEART_RATE -> String.format(Locale.US, "%.0f bpm", x)
            else -> String.format(Locale.US, "%.2f", x)
        }

    private fun trimFloat(v: Float): String =
        if (v == v.toLong().toFloat()) "${v.toLong()}" else String.format(Locale.US, "%.1f", v)
}
