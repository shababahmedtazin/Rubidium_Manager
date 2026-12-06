package com.shabab.rubidium.data.real.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.LabSensorEntry
import com.shabab.rubidium.data.model.LabSensorGroup
import com.shabab.rubidium.data.model.LabSensorVisualKind
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.real.SamplingHub
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * W4.1 — real Sensors Lab module telemetry.
 *
 * Enumerates `SensorManager.getSensorList(TYPE_ALL)` (+ dynamic sensors),
 * subscribes one [SensorLiveSource] flow per sensor while the module is
 * collected, and rebuilds [SensorsModuleTelemetry] on every UI tick.
 * Runtime state (values + 120-point ring buffers) lives in this reader,
 * so re-collection (e.g. Hold → Resume) re-emits the last real values
 * instead of a blank screen.
 *
 * Honesty rules (no invented numbers):
 * - A sensor is Available only after its first real event; before that
 *   it is Limited("Waiting for data…"), after 1.5 s Limited("No data").
 *   On-change sensors (proximity, light) fire on change only, so they
 *   stay Limited until their first event too — there is no initial
 *   value to show.
 * - Trigger sensors (significant motion, pick-up gesture) are Available
 *   once armed; the summary reads "Waiting for motion…" until the
 *   first trigger.
 * - Step counter / detector are NeedsPermission until
 *   ACTIVITY_RECOGNITION is granted (they are never registered without
 *   it — registering would throw).
 * - `registerListener` returning false → Unsupported.
 * - Canonical sensors the phone does not have stay listed as
 *   Unsupported placeholders (name + "Not on this device"), so the
 *   grouped list keeps its shape instead of silently dropping rows.
 * - Vendor-specific types (≥ 33171000) are listed by name in Other.
 *
 * The detail "sampling" Segmented is the [LabSamplingRate] tick; the
 * sensor register period follows it (0.5 s → GAME ≈20 ms, 1 s → UI
 * ≈60 ms, slower → NORMAL ≈200 ms). Emissions to the UI stay at the
 * tick rate (≤ 2 Hz at the fastest setting).
 */
class SensorTelemetryReader(
    context: Context,
    private val testRepository: TestRepository?,
    private val samplingHub: SamplingHub
) {
    private val appContext = context.applicationContext
    private val liveSource = SensorLiveSource(appContext)
    private val sensorManager: SensorManager? = liveSource.sensorManager()
    private val permissionManager = PermissionManager(appContext)

    /** Jobs collecting the per-sensor live flows; cancelled on stop. */
    private val listenerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class Runtime(
        val sensor: Sensor,
        val meta: SensorTypeMap.SensorMeta,
        val isDynamic: Boolean,
        /** Step-detector-only entry (no step counter on this device). */
        val detectorOnly: Boolean = false
    ) {
        val history = SensorRingBuffer(HISTORY_CAPACITY)

        @Volatile var x = 0f
        @Volatile var y = 0f
        @Volatile var z = 0f
        @Volatile var hasValue = false
        @Volatile var firstEventAtMs = 0L
        @Volatile var triggerCount = 0
        @Volatile var detectorSteps = 0
        @Volatile var registerOk = false
    }

    private val runtimes = LinkedHashMap<String, Runtime>()
    private var statesBuilt = false
    private var flowStartedAtMs = 0L
    private var lastTelemetry: SensorsModuleTelemetry? = null

    /** Outcomes from direct stream verifications (runSensorTest / runAll). */
    private val directOutcomes = MutableStateFlow<Map<String, LabTestOutcome>>(emptyMap())

    /**
     * W10.1b — one-shot enumeration snapshot WITHOUT registering
     * listeners. The hub and the module-spec flows need sensor counts
     * and specs without starting live sampling (which the Sensors
     * module screen owns via [observe]): if a live flow ran before,
     * its last telemetry is returned; otherwise the enumeration is
     * built with no live values (entries read "No data" until the
     * module screen listens — the spec hero falls back to the
     * enumerated count in that case, see LabModuleSpecs.sensorsSpec).
     */
    fun readSnapshot(): SensorsModuleTelemetry {
        lastTelemetry?.let { return it }
        ensureStates()
        return buildTelemetry(emptyMap())
    }

    fun observe(
        samplingRate: LabSamplingRate,
        held: Boolean
    ): Flow<ResourceState<SensorsModuleTelemetry>> {
        val ticks = if (held) flowOf(0L) else samplingHub.ticks(samplingRate.millis)
        return combine(ticks, suiteOutcomes()) { _, outcomes -> outcomes }
            .map { outcomes ->
                val telemetry = buildTelemetry(outcomes)
                lastTelemetry = telemetry
                ResourceState.Success(telemetry)
            }
            .onStart {
                // Hold freezes the displayed values: re-emit the last real
                // telemetry first, then let ticks rebuild it live.
                lastTelemetry?.let { emit(ResourceState.Success(it)) }
                startListening(samplingRate)
            }
            .onCompletion { stopListening() }
            .flowOn(Dispatchers.IO)
    }

    /** Test outcomes: persisted suite results + direct verifications (latter wins). */
    private fun suiteOutcomes(): Flow<Map<String, LabTestOutcome>> {
        val suite = testRepository?.observeSuiteState()?.map { state ->
            state.items.associate { item ->
                testIdToSensorId(item.def.id) to testStatusToOutcome(item.effectiveStatus)
            }
        } ?: flowOf(emptyMap())
        return combine(suite, directOutcomes) { a, b -> a + b }
    }

    private fun testIdToSensorId(testId: String): String = when (testId) {
        "light" -> "ambient_light"
        else -> testId
    }

    private fun testStatusToOutcome(status: TestStatus): LabTestOutcome = when (status) {
        TestStatus.PASS -> LabTestOutcome.PASS
        TestStatus.FAIL -> LabTestOutcome.FAIL
        TestStatus.SKIPPED, TestStatus.NOT_SUPPORTED -> LabTestOutcome.SKIPPED
        TestStatus.UNTESTED -> LabTestOutcome.PENDING
    }

    private fun hasActivityPermission(): Boolean =
        permissionManager.isRuntimeGranted(PermissionManager.RuntimePermission.ACTIVITY_RECOGNITION)

    private fun ensureStates() {
        if (statesBuilt) return
        statesBuilt = true
        val manager = sensorManager ?: return
        val all = liveSource.sensorList()
        val dynamic = liveSource.dynamicSensorList().toSet()
        val stepCounter = all.firstOrNull { it.type == Sensor.TYPE_STEP_COUNTER }
        val stepDetector = all.firstOrNull { it.type == Sensor.TYPE_STEP_DETECTOR }
        for (sensor in all) {
            // Step detector folds into the step-counter entry when a
            // counter exists (the fake catalog did the same).
            if (sensor.type == Sensor.TYPE_STEP_DETECTOR && stepCounter != null) continue
            val meta = SensorTypeMap.metaFor(sensor)
            val id = if (sensor.type == Sensor.TYPE_STEP_DETECTOR && stepCounter == null) {
                "step_counter"
            } else {
                meta.id
            }
            runtimes[id] = Runtime(
                sensor = sensor,
                meta = meta,
                isDynamic = sensor in dynamic,
                detectorOnly = sensor.type == Sensor.TYPE_STEP_DETECTOR && stepCounter == null
            )
        }
    }

    private fun startListening(samplingRate: LabSamplingRate) {
        val manager = sensorManager ?: return
        ensureStates()
        stopListening()
        flowStartedAtMs = SystemClock.elapsedRealtime()
        val periodUs = when (samplingRate) {
            LabSamplingRate.S_0_5 -> SensorManager.SENSOR_DELAY_GAME
            LabSamplingRate.S_1 -> SensorManager.SENSOR_DELAY_UI
            else -> SensorManager.SENSOR_DELAY_NORMAL
        }
        for ((_, rt) in runtimes) {
            if (SensorTypeMap.isStepSensor(rt.sensor) && !hasActivityPermission()) {
                rt.registerOk = false
                continue
            }
            if (SensorTypeMap.isTriggerSensor(rt.sensor)) {
                rt.registerOk = liveSource.probeTrigger(rt.sensor)
                if (rt.registerOk) {
                    rt.hasValue = true // Armed: Available, "Waiting for motion…".
                    listenerScope.launch {
                        liveSource.triggerEvents(rt.sensor).collect { onTriggerEvent(rt) }
                    }
                }
                continue
            }
            rt.registerOk = liveSource.probeRegister(rt.sensor)
            if (rt.registerOk) {
                listenerScope.launch {
                    liveSource.liveEvents(rt.sensor, periodUs).collect { event ->
                        onSensorEvent(rt, event)
                    }
                }
            }
        }
        Log.d(
            TAG,
            "sensors listening: ${runtimes.values.count { it.registerOk }} of ${runtimes.size} registered"
        )
    }

    private fun stopListening() {
        listenerScope.coroutineContext.cancelChildren()
        Log.d(TAG, "sensor listeners stopped (active: ${SensorLiveSource.activeListenerCount()})")
    }

    private fun onSensorEvent(rt: Runtime, event: SensorEvent) {
        val values = event.values
        when (rt.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                val rotMat = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(rotMat, values)
                val orientation = FloatArray(3)
                SensorManager.getOrientation(rotMat, orientation)
                rt.x = Math.toDegrees(orientation[1].toDouble()).toFloat() // pitch
                rt.y = Math.toDegrees(orientation[2].toDouble()).toFloat() // roll
                rt.z = Math.toDegrees(orientation[0].toDouble()).toFloat() // yaw
            }
            Sensor.TYPE_ORIENTATION -> {
                // Deprecated sensor reports azimuth/pitch/roll in degrees.
                rt.x = values.getOrElse(1) { 0f } // pitch
                rt.y = values.getOrElse(2) { 0f } // roll
                rt.z = values.getOrElse(0) { 0f } // yaw
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                rt.detectorSteps++
                rt.x = rt.detectorSteps.toFloat()
                rt.y = 0f
                rt.z = 0f
            }
            else -> {
                rt.x = values.getOrElse(0) { 0f }
                rt.y = values.getOrElse(1) { 0f }
                rt.z = values.getOrElse(2) { 0f }
            }
        }
        if (!rt.hasValue) {
            rt.hasValue = true
            rt.firstEventAtMs = SystemClock.elapsedRealtime()
        }
        val historyValue = when (rt.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
            Sensor.TYPE_ORIENTATION -> rt.z // yaw trace
            else -> if (rt.meta.hasThreeAxes) {
                SensorTypeMap.magnitude(floatArrayOf(rt.x, rt.y, rt.z))
            } else {
                rt.x
            }
        }
        rt.history.add(historyValue)
    }

    private fun onTriggerEvent(rt: Runtime) {
        rt.triggerCount++
        rt.x = rt.triggerCount.toFloat()
        rt.y = 0f
        rt.z = 0f
        rt.hasValue = true
        rt.history.add(rt.triggerCount.toFloat())
    }

    private fun buildTelemetry(
        outcomes: Map<String, LabTestOutcome>
    ): SensorsModuleTelemetry {
        val manager = sensorManager
        if (manager == null) {
            return SensorsModuleTelemetry(
                availability = LabAvailability.Unsupported,
                hasActivityPermission = false,
                activeCount = 0,
                totalCount = 0,
                sensors = emptyList()
            )
        }
        ensureStates()
        val nowMs = SystemClock.elapsedRealtime()
        val entries = runtimes.values.map { buildEntry(it, outcomes, nowMs) } +
            SensorTypeMap.canonicalIds
                .filter { it !in runtimes }
                .map { placeholderEntry(it, outcomes) }
        val activeCount = entries.count { it.availability is LabAvailability.Available }
        val availability: LabAvailability = when {
            activeCount > 0 -> LabAvailability.Available
            entries.any { it.availability is LabAvailability.NeedsPermission } ->
                LabAvailability.Limited(
                    "Step counter needs permission",
                    "All other sensors are listed; grant Activity recognition to read steps."
                )
            entries.isNotEmpty() -> LabAvailability.Limited(
                "No live sensor data yet",
                "Sensors are registered but no events arrived yet."
            )
            else -> LabAvailability.Unsupported
        }
        return SensorsModuleTelemetry(
            availability = availability,
            hasActivityPermission = hasActivityPermission(),
            activeCount = activeCount,
            totalCount = entries.size,
            sensors = entries
        )
    }

    private fun buildEntry(
        rt: Runtime,
        outcomes: Map<String, LabTestOutcome>,
        nowMs: Long
    ): LabSensorEntry {
        val sensor = rt.sensor
        val meta = rt.meta
        val entryId = runtimes.entries.firstOrNull { it.value === rt }?.key ?: meta.id
        val availability: LabAvailability = when {
            SensorTypeMap.isStepSensor(sensor) && !hasActivityPermission() ->
                LabAvailability.NeedsPermission(
                    permissionType = "Activity recognition",
                    reason = "Android requires Activity recognition permission to read hardware step counter and step detector events.",
                    worksWithoutIt = "Sensor hardware specs, FIFO depth, and all motion/position/environment sensors continue working."
                )
            !rt.registerOk -> LabAvailability.Unsupported
            rt.hasValue -> LabAvailability.Available
            nowMs - flowStartedAtMs > SensorLiveSource.AVAILABILITY_TIMEOUT_MS ->
                LabAvailability.Limited(
                    "No data",
                    "No events arrived within 1.5 s of registration."
                )
            else -> LabAvailability.Limited(
                "Waiting for data…",
                "Listening for the first event."
            )
        }
        val liveSummary = when {
            SensorTypeMap.isTriggerSensor(sensor) && rt.triggerCount == 0 ->
                "Waiting for motion…"
            !rt.hasValue -> "Waiting for data…"
            else -> SensorTypeMap.liveSummary(
                sensor.type, rt.x, rt.y, rt.z, sensor.maximumRange
            )
        }
        val sensorTypeString = if (rt.detectorOnly) {
            "${sensor.stringType} (${sensor.type}) · step counter absent"
        } else {
            "${sensor.stringType} (${sensor.type})"
        }
        return LabSensorEntry(
            id = entryId,
            name = sensor.name,
            group = meta.group,
            shape = meta.shape,
            visualKind = meta.visualKind,
            unit = meta.unit,
            hasThreeAxes = meta.hasThreeAxes,
            x = rt.x,
            y = rt.y,
            z = rt.z,
            liveSummary = liveSummary,
            history = rt.history.snapshot(),
            vendor = sensor.vendor,
            sensorTypeString = sensorTypeString,
            powerMa = SensorTypeMap.formatPower(sensor),
            resolution = SensorTypeMap.formatResolution(sensor, meta.unit),
            maxRange = SensorTypeMap.formatMaxRange(sensor, meta.unit),
            minDelayUs = SensorTypeMap.formatMinDelay(sensor),
            fifoSize = SensorTypeMap.formatFifo(sensor),
            isWakeUp = sensor.isWakeUpSensor,
            isDynamic = rt.isDynamic,
            availability = availability,
            requiresActivityPermission = SensorTypeMap.isStepSensor(sensor),
            testOutcome = outcomes[entryId] ?: LabTestOutcome.PENDING,
            testSummaryNote = if (SensorTypeMap.isStepSensor(sensor) && !hasActivityPermission()) {
                "Requires Activity recognition permission"
            } else {
                "Reporting: ${SensorTypeMap.reportingMode(sensor)}"
            }
        )
    }

    private fun placeholderEntry(
        id: String,
        outcomes: Map<String, LabTestOutcome>
    ): LabSensorEntry {
        val meta = CANONICAL_PLACEHOLDERS[id]
            ?: return LabSensorEntry(
                id = id,
                name = id,
                group = LabSensorGroup.OTHER,
                shape = RubidiumShape.GEM,
                visualKind = LabSensorVisualKind.SCALAR_WAVE,
                unit = "",
                hasThreeAxes = false,
                x = 0f, y = 0f, z = 0f,
                liveSummary = "Not on this device",
                history = listOf(0f, 0f, 0f, 0f),
                vendor = "Not present",
                sensorTypeString = "—",
                powerMa = "—",
                resolution = "—",
                maxRange = "—",
                minDelayUs = "—",
                fifoSize = "—",
                isWakeUp = false,
                isDynamic = false,
                availability = LabAvailability.Unsupported,
                testOutcome = LabTestOutcome.SKIPPED,
                testSummaryNote = "No sensor hardware present"
            )
        return LabSensorEntry(
            id = id,
            name = meta.name,
            group = meta.group,
            shape = meta.shape,
            visualKind = meta.visualKind,
            unit = meta.unit,
            hasThreeAxes = meta.hasThreeAxes,
            x = 0f, y = 0f, z = 0f,
            liveSummary = "Not on this device",
            history = listOf(0f, 0f, 0f, 0f),
            vendor = "Not present",
            sensorTypeString = meta.typeString,
            powerMa = "—",
            resolution = "—",
            maxRange = "—",
            minDelayUs = "—",
            fifoSize = "—",
            isWakeUp = false,
            isDynamic = false,
            availability = LabAvailability.Unsupported,
            testOutcome = LabTestOutcome.SKIPPED,
            testSummaryNote = "No ${meta.name} sensor hardware present"
        )
    }

    /** Clear a sensor's chart history (Hold/Reset in the detail view). */
    fun resetHistory(sensorId: String) {
        runtimes[sensorId]?.history?.clear()
    }

    /**
     * Direct stream verification for one sensor (module TEST button for
     * sensors without an interactive test screen): PASS when live events
     * arrive within 1.5 s, FAIL when the stream stays silent,
     * SKIPPED when the hardware is absent. Records the outcome so the
     * module shows it; the caller persists it via recordSensorTestResult.
     */
    suspend fun verifySensor(sensorId: String): LabTestOutcome {
        ensureStates()
        val rt = runtimes[sensorId]
            ?: return LabTestOutcome.SKIPPED
        if (!rt.registerOk && !rt.hasValue) {
            // Not registered (e.g. step sensor without permission): probe once.
            if (SensorTypeMap.isStepSensor(rt.sensor) && !hasActivityPermission()) {
                return LabTestOutcome.SKIPPED
            }
            val ok = if (SensorTypeMap.isTriggerSensor(rt.sensor)) {
                liveSource.probeTrigger(rt.sensor)
            } else {
                liveSource.probeRegister(rt.sensor)
            }
            if (!ok) return LabTestOutcome.SKIPPED
        }
        if (rt.hasValue) return LabTestOutcome.PASS
        if (SensorTypeMap.isTriggerSensor(rt.sensor)) {
            // Armed trigger sensors pass the stream check; the motion
            // itself is verified by the interactive test.
            return if (rt.registerOk) LabTestOutcome.PASS else LabTestOutcome.SKIPPED
        }
        val event = liveSource.awaitFirstEvent(rt.sensor)
        return if (event != null) LabTestOutcome.PASS else LabTestOutcome.FAIL
    }

    /** Verify every listed sensor; unsupported ones are SKIPPED, not FAIL. */
    suspend fun verifyAllSensors(): Map<String, LabTestOutcome> {
        ensureStates()
        val results = LinkedHashMap<String, LabTestOutcome>()
        for (id in runtimes.keys) {
            results[id] = verifySensor(id)
        }
        for (id in SensorTypeMap.canonicalIds.filter { it !in runtimes }) {
            results[id] = LabTestOutcome.SKIPPED
        }
        directOutcomes.value = results
        return results
    }

    fun recordDirectOutcome(sensorId: String, outcome: LabTestOutcome) {
        directOutcomes.value = directOutcomes.value + (sensorId to outcome)
    }

    companion object {
        private const val TAG = "SensorTelemetryReader"
        private const val HISTORY_CAPACITY = 120

        private data class PlaceholderMeta(
            val name: String,
            val group: LabSensorGroup,
            val unit: String,
            val visualKind: LabSensorVisualKind,
            val shape: RubidiumShape,
            val hasThreeAxes: Boolean,
            val typeString: String
        )

        private val CANONICAL_PLACEHOLDERS: Map<String, PlaceholderMeta> = mapOf(
            "accelerometer" to PlaceholderMeta(
                "Accelerometer", LabSensorGroup.MOTION, "m/s²",
                LabSensorVisualKind.BUBBLE_LEVEL, RubidiumShape.COOKIE_9, true,
                "android.sensor.accelerometer (1)"
            ),
            "gyroscope" to PlaceholderMeta(
                "Gyroscope", LabSensorGroup.MOTION, "rad/s",
                LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.BURST, true,
                "android.sensor.gyroscope (4)"
            ),
            "linear_accel" to PlaceholderMeta(
                "Linear acceleration", LabSensorGroup.MOTION, "m/s²",
                LabSensorVisualKind.BUBBLE_LEVEL, RubidiumShape.SOFT_BURST, true,
                "android.sensor.linear_acceleration (10)"
            ),
            "gravity" to PlaceholderMeta(
                "Gravity", LabSensorGroup.MOTION, "m/s²",
                LabSensorVisualKind.BUBBLE_LEVEL, RubidiumShape.PENTAGON, true,
                "android.sensor.gravity (9)"
            ),
            "rotation_vector" to PlaceholderMeta(
                "Rotation vector", LabSensorGroup.MOTION, "°",
                LabSensorVisualKind.COMPASS, RubidiumShape.CLOVER_4, true,
                "android.sensor.rotation_vector (11)"
            ),
            "step_counter" to PlaceholderMeta(
                "Step counter & detector", LabSensorGroup.MOTION, "steps",
                LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PILL, false,
                "android.sensor.step_counter (19) + step_detector (18)"
            ),
            "significant_motion" to PlaceholderMeta(
                "Significant motion", LabSensorGroup.MOTION, "triggers",
                LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.GEM, false,
                "android.sensor.significant_motion (17)"
            ),
            "magnetometer" to PlaceholderMeta(
                "Magnetometer", LabSensorGroup.POSITION, "µT",
                LabSensorVisualKind.COMPASS, RubidiumShape.SUNNY, true,
                "android.sensor.magnetic_field (2)"
            ),
            "orientation" to PlaceholderMeta(
                "Orientation", LabSensorGroup.POSITION, "°",
                LabSensorVisualKind.COMPASS, RubidiumShape.FLOWER, true,
                "android.sensor.orientation (3)"
            ),
            "proximity" to PlaceholderMeta(
                "Proximity", LabSensorGroup.POSITION, "cm",
                LabSensorVisualKind.PROXIMITY_DOT, RubidiumShape.COOKIE_9, false,
                "android.sensor.proximity (8)"
            ),
            "ambient_light" to PlaceholderMeta(
                "Ambient light", LabSensorGroup.ENVIRONMENT, "lx",
                LabSensorVisualKind.LUX_METER, RubidiumShape.SUNNY, false,
                "android.sensor.light (5)"
            ),
            "barometer" to PlaceholderMeta(
                "Barometer", LabSensorGroup.ENVIRONMENT, "hPa",
                LabSensorVisualKind.BAROMETER_DIAL, RubidiumShape.GEM, false,
                "android.sensor.pressure (6)"
            ),
            "ambient_temp" to PlaceholderMeta(
                "Temperature", LabSensorGroup.ENVIRONMENT, "°C",
                LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PILL, false,
                "android.sensor.ambient_temperature (13)"
            ),
            "humidity" to PlaceholderMeta(
                "Humidity", LabSensorGroup.ENVIRONMENT, "%RH",
                LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.CLOVER_4, false,
                "android.sensor.relative_humidity (12)"
            ),
            "game_rotation" to PlaceholderMeta(
                "Game rotation vector", LabSensorGroup.OTHER, "°",
                LabSensorVisualKind.COMPASS, RubidiumShape.SOFT_BURST, true,
                "android.sensor.game_rotation_vector (15)"
            ),
            "pickup_gesture" to PlaceholderMeta(
                "Pick-up gesture", LabSensorGroup.OTHER, "events",
                LabSensorVisualKind.SCALAR_WAVE, RubidiumShape.PENTAGON, false,
                "android.sensor.pick_up_gesture (25)"
            )
        )
    }
}
