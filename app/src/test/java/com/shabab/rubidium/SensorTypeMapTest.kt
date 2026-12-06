package com.shabab.rubidium

import android.hardware.Sensor
import com.shabab.rubidium.data.model.LabSensorGroup
import com.shabab.rubidium.data.real.sensors.SensorRingBuffer
import com.shabab.rubidium.data.real.sensors.SensorTypeMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W4.1 — pure sensor mapping: type → group, unit, reporting mode, formats. */
class SensorTypeMapTest {

    @Test
    fun `canonical types map to the prompt groups`() {
        assertEquals(LabSensorGroup.MOTION, SensorTypeMap.groupFor(Sensor.TYPE_ACCELEROMETER))
        assertEquals(LabSensorGroup.MOTION, SensorTypeMap.groupFor(Sensor.TYPE_GYROSCOPE))
        assertEquals(LabSensorGroup.MOTION, SensorTypeMap.groupFor(Sensor.TYPE_LINEAR_ACCELERATION))
        assertEquals(LabSensorGroup.MOTION, SensorTypeMap.groupFor(Sensor.TYPE_GRAVITY))
        assertEquals(LabSensorGroup.MOTION, SensorTypeMap.groupFor(Sensor.TYPE_ROTATION_VECTOR))
        assertEquals(LabSensorGroup.MOTION, SensorTypeMap.groupFor(Sensor.TYPE_STEP_COUNTER))
        assertEquals(LabSensorGroup.MOTION, SensorTypeMap.groupFor(Sensor.TYPE_SIGNIFICANT_MOTION))
        assertEquals(LabSensorGroup.POSITION, SensorTypeMap.groupFor(Sensor.TYPE_MAGNETIC_FIELD))
        assertEquals(LabSensorGroup.POSITION, SensorTypeMap.groupFor(Sensor.TYPE_PROXIMITY))
        assertEquals(LabSensorGroup.POSITION, SensorTypeMap.groupFor(Sensor.TYPE_ORIENTATION))
        assertEquals(
            LabSensorGroup.POSITION,
            SensorTypeMap.groupFor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        )
        assertEquals(LabSensorGroup.ENVIRONMENT, SensorTypeMap.groupFor(Sensor.TYPE_LIGHT))
        assertEquals(LabSensorGroup.ENVIRONMENT, SensorTypeMap.groupFor(Sensor.TYPE_PRESSURE))
        assertEquals(
            LabSensorGroup.ENVIRONMENT,
            SensorTypeMap.groupFor(Sensor.TYPE_AMBIENT_TEMPERATURE)
        )
        assertEquals(
            LabSensorGroup.ENVIRONMENT,
            SensorTypeMap.groupFor(Sensor.TYPE_RELATIVE_HUMIDITY)
        )
        assertEquals(LabSensorGroup.OTHER, SensorTypeMap.groupFor(Sensor.TYPE_GAME_ROTATION_VECTOR))
        assertEquals(LabSensorGroup.OTHER, SensorTypeMap.groupFor(Sensor.TYPE_HEART_RATE))
        assertEquals(LabSensorGroup.OTHER, SensorTypeMap.groupFor(33171000)) // vendor type
    }

    @Test
    fun `units match the prompt table`() {
        assertEquals("m/s²", SensorTypeMap.unitFor(Sensor.TYPE_ACCELEROMETER))
        assertEquals("rad/s", SensorTypeMap.unitFor(Sensor.TYPE_GYROSCOPE))
        assertEquals("µT", SensorTypeMap.unitFor(Sensor.TYPE_MAGNETIC_FIELD))
        assertEquals("lx", SensorTypeMap.unitFor(Sensor.TYPE_LIGHT))
        assertEquals("hPa", SensorTypeMap.unitFor(Sensor.TYPE_PRESSURE))
        assertEquals("°C", SensorTypeMap.unitFor(Sensor.TYPE_AMBIENT_TEMPERATURE))
        assertEquals("%RH", SensorTypeMap.unitFor(Sensor.TYPE_RELATIVE_HUMIDITY))
        assertEquals("cm", SensorTypeMap.unitFor(Sensor.TYPE_PROXIMITY))
        assertEquals("steps", SensorTypeMap.unitFor(Sensor.TYPE_STEP_COUNTER))
        assertEquals("°", SensorTypeMap.unitFor(Sensor.TYPE_ROTATION_VECTOR))
    }

    @Test
    fun `canonical ids match the fake catalog so UI order icons and tests keep working`() {
        assertEquals("accelerometer", SensorTypeMap.metaForType(Sensor.TYPE_ACCELEROMETER).id)
        assertEquals("gyroscope", SensorTypeMap.metaForType(Sensor.TYPE_GYROSCOPE).id)
        assertEquals("magnetometer", SensorTypeMap.metaForType(Sensor.TYPE_MAGNETIC_FIELD).id)
        assertEquals("ambient_light", SensorTypeMap.metaForType(Sensor.TYPE_LIGHT).id)
        assertEquals("barometer", SensorTypeMap.metaForType(Sensor.TYPE_PRESSURE).id)
        assertEquals("proximity", SensorTypeMap.metaForType(Sensor.TYPE_PROXIMITY).id)
        assertEquals("step_counter", SensorTypeMap.metaForType(Sensor.TYPE_STEP_COUNTER).id)
        assertEquals(
            "significant_motion",
            SensorTypeMap.metaForType(Sensor.TYPE_SIGNIFICANT_MOTION).id
        )
        assertEquals("pickup_gesture", SensorTypeMap.metaForType(Sensor.TYPE_PICK_UP_GESTURE).id)
        assertEquals("game_rotation", SensorTypeMap.metaForType(Sensor.TYPE_GAME_ROTATION_VECTOR).id)
        assertEquals("ambient_temp", SensorTypeMap.metaForType(Sensor.TYPE_AMBIENT_TEMPERATURE).id)
        assertEquals("humidity", SensorTypeMap.metaForType(Sensor.TYPE_RELATIVE_HUMIDITY).id)
    }

    @Test
    fun `vendor types fall back to vendor id in Other`() {
        val meta = SensorTypeMap.metaForType(33171000)
        assertEquals("vendor_33171000", meta.id)
        assertEquals(LabSensorGroup.OTHER, meta.group)
    }

    @Test
    fun `reporting modes map to words`() {
        assertEquals("Continuous", SensorTypeMap.reportingModeFor(Sensor.REPORTING_MODE_CONTINUOUS))
        assertEquals("On-change", SensorTypeMap.reportingModeFor(Sensor.REPORTING_MODE_ON_CHANGE))
        assertEquals("One-shot", SensorTypeMap.reportingModeFor(Sensor.REPORTING_MODE_ONE_SHOT))
        assertEquals(
            "Special (trigger)",
            SensorTypeMap.reportingModeFor(Sensor.REPORTING_MODE_SPECIAL_TRIGGER)
        )
        assertEquals("Unknown", SensorTypeMap.reportingModeFor(99))
    }

    @Test
    fun `min-delay formats cover on-change one-shot and rates`() {
        assertEquals("0 µs (on-change)", SensorTypeMap.formatMinDelayUs(0))
        assertEquals("-1 µs (one-shot)", SensorTypeMap.formatMinDelayUs(-1))
        assertEquals("2500 µs (400 Hz)", SensorTypeMap.formatMinDelayUs(2500))
        assertEquals("20000 µs (50 Hz)", SensorTypeMap.formatMinDelayUs(20000))
    }

    @Test
    fun `fifo formats cover empty max and reserved`() {
        assertEquals("0 events", SensorTypeMap.formatFifoCounts(0, 0))
        assertEquals("3000 events (max)", SensorTypeMap.formatFifoCounts(3000, 0))
        assertEquals("1200 events (max) · 200 reserved", SensorTypeMap.formatFifoCounts(1200, 200))
    }

    @Test
    fun `live summaries match the fake catalog layout`() {
        assertEquals(
            "X 0.42 · Y -0.31 · Z 9.79 m/s²",
            SensorTypeMap.liveSummary(Sensor.TYPE_ACCELEROMETER, 0.42f, -0.31f, 9.79f)
        )
        assertEquals(
            "X 0.020 · Y -0.010 · Z 0.030 rad/s",
            SensorTypeMap.liveSummary(Sensor.TYPE_GYROSCOPE, 0.02f, -0.01f, 0.03f)
        )
        assertEquals(
            "Pitch 14° · Roll -4° · Yaw 148°",
            SensorTypeMap.liveSummary(Sensor.TYPE_ROTATION_VECTOR, 14f, -4f, 148f)
        )
        assertEquals("420 lx", SensorTypeMap.liveSummary(Sensor.TYPE_LIGHT, 420f, 0f, 0f))
        assertEquals(
            "1013.4 hPa",
            SensorTypeMap.liveSummary(Sensor.TYPE_PRESSURE, 1013.4f, 0f, 0f)
        )
        assertEquals(
            "6,428 steps since boot",
            SensorTypeMap.liveSummary(Sensor.TYPE_STEP_COUNTER, 6428f, 0f, 0f)
        )
        assertEquals(
            "Near · 0 cm",
            SensorTypeMap.liveSummary(Sensor.TYPE_PROXIMITY, 0f, 0f, 0f, 5f)
        )
        assertEquals(
            "Far · 5 cm",
            SensorTypeMap.liveSummary(Sensor.TYPE_PROXIMITY, 5f, 0f, 0f, 5f)
        )
    }

    @Test
    fun `magnitude is the 3-axis norm`() {
        assertEquals(10f, SensorTypeMap.magnitude(floatArrayOf(6f, 8f, 0f)), 0.001f)
        assertEquals(9.81f, SensorTypeMap.magnitude(floatArrayOf(0f, 0f, 9.81f)), 0.001f)
    }
}

/** W4.1 — the chart ring buffer caps at 120 points, oldest first out. */
class SensorRingBufferTest {

    @Test
    fun `buffer caps at 120 keeping the newest values in order`() {
        val buffer = SensorRingBuffer(120)
        for (i in 1..150) buffer.add(i.toFloat())
        val snapshot = buffer.snapshot()
        assertEquals(120, snapshot.size)
        assertEquals(31f, snapshot.first(), 0f)
        assertEquals(150f, snapshot.last(), 0f)
        assertTrue(snapshot == (31..150).map { it.toFloat() })
    }

    @Test
    fun `clear empties the buffer`() {
        val buffer = SensorRingBuffer(120)
        buffer.add(1f)
        buffer.add(2f)
        assertEquals(2, buffer.size())
        buffer.clear()
        assertEquals(0, buffer.size())
        assertTrue(buffer.snapshot().isEmpty())
    }

    @Test
    fun `small capacity keeps only the newest`() {
        val buffer = SensorRingBuffer(3)
        buffer.add(1f)
        buffer.add(2f)
        buffer.add(3f)
        buffer.add(4f)
        assertEquals(listOf(2f, 3f, 4f), buffer.snapshot())
    }
}
