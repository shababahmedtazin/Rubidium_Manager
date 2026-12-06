package com.shabab.rubidium.data.real.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/**
 * W4.1 — live sensor engine.
 *
 * One [SensorEventListener] per subscribed sensor, registered when a flow
 * is collected and unregistered in `awaitClose` (leaving a screen must
 * leave zero active listeners — every register/unregister is logged).
 * Trigger sensors (SIGNIFICANT_MOTION, PICK_UP_GESTURE) are one-shot:
 * the listener re-arms after every trigger. One-shot sensors are never
 * registered continuously.
 *
 * Nothing here invents values: a failed `registerListener` closes the
 * flow immediately (the reader marks that sensor Unsupported), and
 * [awaitFirstEvent] returns null on timeout (the reader marks it
 * Limited("No data")).
 */
class SensorLiveSource(context: Context) {

    private val sensorManager: SensorManager? =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    val isAvailable: Boolean get() = sensorManager != null

    fun sensorManager(): SensorManager? = sensorManager

    /** All hardware sensors, plus dynamic sensors appended (flagged by the reader). */
    fun sensorList(): List<Sensor> = sensorManager?.getSensorList(Sensor.TYPE_ALL).orEmpty()

    fun dynamicSensorList(): List<Sensor> = try {
        sensorManager?.getDynamicSensorList(Sensor.TYPE_ALL).orEmpty()
    } catch (e: Exception) {
        Log.w(TAG, "getDynamicSensorList failed", e)
        emptyList()
    }

    /**
     * Event stream for one continuous/on-change sensor. The flow completes
     * (without an error) when registration fails, so the reader can mark
     * the sensor Unsupported instead of crashing the collection.
     */
    fun liveEvents(sensor: Sensor, samplingPeriodUs: Int): Flow<SensorEvent> = callbackFlow {
        val manager = sensorManager ?: run { close(); return@callbackFlow }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event != null) trySend(event)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val ok = try {
            manager.registerListener(listener, sensor, samplingPeriodUs)
        } catch (e: SecurityException) {
            Log.w(TAG, "registerListener denied for ${sensor.stringType}", e)
            false
        } catch (e: Exception) {
            Log.w(TAG, "registerListener failed for ${sensor.stringType}", e)
            false
        }
        if (!ok) {
            close()
            return@callbackFlow
        }
        val active = ACTIVE_LISTENERS.incrementAndGet()
        Log.d(TAG, "sensor listener registered: ${sensor.stringType} (active: $active)")
        awaitClose {
            manager.unregisterListener(listener)
            val left = ACTIVE_LISTENERS.decrementAndGet()
            Log.d(TAG, "sensor listener unregistered: ${sensor.stringType} (active: $left)")
        }
    }

    /**
     * Trigger-event stream for one-shot trigger sensors. Re-arms after
     * every trigger, so SIGNIFICANT_MOTION keeps reporting while the
     * screen is open. Completes when the sensor cannot be armed.
     */
    fun triggerEvents(sensor: Sensor): Flow<TriggerEvent> = callbackFlow {
        val manager = sensorManager ?: run { close(); return@callbackFlow }
        val listener = object : TriggerEventListener() {
            override fun onTrigger(event: TriggerEvent?) {
                if (event != null) trySend(event)
                // One-shot: re-arm for the next trigger.
                try {
                    manager.requestTriggerSensor(this, sensor)
                } catch (e: Exception) {
                    Log.w(TAG, "re-arm failed for ${sensor.stringType}", e)
                }
            }
        }
        val armed = try {
            manager.requestTriggerSensor(listener, sensor)
        } catch (e: Exception) {
            Log.w(TAG, "requestTriggerSensor failed for ${sensor.stringType}", e)
            false
        }
        if (!armed) {
            close()
            return@callbackFlow
        }
        val active = ACTIVE_LISTENERS.incrementAndGet()
        Log.d(TAG, "trigger sensor armed: ${sensor.stringType} (active: $active)")
        awaitClose {
            try {
                manager.cancelTriggerSensor(listener, sensor)
            } catch (e: Exception) {
                Log.w(TAG, "cancelTriggerSensor failed for ${sensor.stringType}", e)
            }
            val left = ACTIVE_LISTENERS.decrementAndGet()
            Log.d(TAG, "trigger sensor disarmed: ${sensor.stringType} (active: $left)")
        }
    }

    /** Synchronous registration probe (register + immediately unregister). */
    fun probeRegister(sensor: Sensor): Boolean {
        val manager = sensorManager ?: return false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) = Unit
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        return try {
            val ok = manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            manager.unregisterListener(listener)
            ok
        } catch (e: Exception) {
            false
        }
    }

    /** Synchronous trigger-arm probe (arm + immediately cancel). */
    fun probeTrigger(sensor: Sensor): Boolean {
        val manager = sensorManager ?: return false
        val listener = object : TriggerEventListener() {
            override fun onTrigger(event: TriggerEvent?) = Unit
        }
        return try {
            val ok = manager.requestTriggerSensor(listener, sensor)
            if (ok) manager.cancelTriggerSensor(listener, sensor)
            ok
        } catch (e: Exception) {
            false
        }
    }

    /** First event from [sensor] within [timeoutMs], or null on timeout/failure. */
    suspend fun awaitFirstEvent(
        sensor: Sensor,
        samplingPeriodUs: Int = SensorManager.SENSOR_DELAY_UI,
        timeoutMs: Long = AVAILABILITY_TIMEOUT_MS
    ): SensorEvent? = withTimeoutOrNull(timeoutMs) {
        liveEvents(sensor, samplingPeriodUs).firstOrNull()
    }

    companion object {
        /** No event within this long after registration → Limited("No data"). */
        const val AVAILABILITY_TIMEOUT_MS = 1_500L
        private const val TAG = "SensorLiveSource"
        private val ACTIVE_LISTENERS = AtomicInteger(0)

        /** For tests/logs: listeners that are registered right now (must be 0 off-screen). */
        fun activeListenerCount(): Int = ACTIVE_LISTENERS.get()
    }
}

/**
 * Fixed-capacity ring buffer for one sensor's chart history (120 points
 * per the W4.1 spec). Pure and unit-tested; thread-safe because sensor
 * callbacks arrive on the main thread while telemetry is read on IO.
 */
class SensorRingBuffer(private val capacity: Int = 120) {
    private val deque = ArrayDeque<Float>()

    @Synchronized
    fun add(value: Float) {
        deque.addLast(value)
        while (deque.size > capacity) deque.removeFirst()
    }

    @Synchronized
    fun snapshot(): List<Float> = deque.toList()

    @Synchronized
    fun clear() {
        deque.clear()
    }

    @Synchronized
    fun size(): Int = deque.size
}
