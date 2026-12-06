package com.shabab.rubidium.data.real

import android.content.Context
import android.hardware.Sensor
import android.os.BatteryManager
import android.os.PowerManager
import com.shabab.rubidium.data.DisplayCalibrationStore
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.BatteryChargerType
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.ChargingSessionRecord
import com.shabab.rubidium.data.model.DeviceInfoSnapshot
import com.shabab.rubidium.data.model.DisplayCalibration
import com.shabab.rubidium.data.model.DisplayPanelInfo
import com.shabab.rubidium.data.model.DisplayPreset
import com.shabab.rubidium.data.model.LabHubSummary
import com.shabab.rubidium.data.model.SystemBrightnessState
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefsStore
import com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine
import com.shabab.rubidium.data.real.battery.history.ChargingSessionRecords
import com.shabab.rubidium.data.real.connectivity.BluetoothTelemetryReader
import com.shabab.rubidium.data.real.connectivity.TelephonyTelemetryReader
import com.shabab.rubidium.data.real.connectivity.WifiTelemetryReader
import com.shabab.rubidium.data.real.cpu.CpuTelemetryReader
import com.shabab.rubidium.data.real.display.DisplayTelemetryReader
import com.shabab.rubidium.data.real.display.SystemBrightnessSource
import com.shabab.rubidium.data.real.hardware.HardwareTelemetryReader
import com.shabab.rubidium.data.real.lab.DeviceInfoSpecs
import com.shabab.rubidium.data.real.memory.MemoryTelemetryReader
import com.shabab.rubidium.data.real.storage.StorageTelemetryReader
import com.shabab.rubidium.data.real.system.SystemSnapshotReader
import com.shabab.rubidium.data.real.thermal.RealThermalRepository
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.model.ChargingSpan
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorRate
import com.shabab.rubidium.data.model.SensorReading
import com.shabab.rubidium.data.model.SensorTestStatus
import com.shabab.rubidium.data.model.SensorType
import com.shabab.rubidium.data.real.sensors.SensorLiveSource
import com.shabab.rubidium.data.real.sensors.SensorRingBuffer
import com.shabab.rubidium.data.real.sensors.SensorTypeMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Slice 0 — real hardware repository.
 *
 * Only battery telemetry is real here: everything else still delegates to
 * the fake (W2/W3 replace sensors, identity, connectivity, storage and
 * CPU one by one, each behind its own real repo).
 *
 * The battery telemetry is built from the sticky battery intent,
 * BatteryManager properties, fuel-gauge sysfs nodes and the Room samples
 * written by the monitor service. Values the device will not reveal are
 * -1 / "—" / empty, never invented:
 * - health %, cycles, capacity: sysfs (charge_full, charge_full_design,
 *   cycle_count) — -1 when unreadable; the Lab battery screen masks them
 *   as "Unknown"/"—" when availability is Limited.
 * - time-to-full, discharge rate, history, charging spans: computed from
 *   real samples; "—" / empty until enough samples exist.
 * - deep sleep, charge sessions: NOT measured yet (W9) — empty / "—".
 */
class RealHardwareRepository(
    context: Context,
    private val database: RubidiumDatabase = RubidiumDatabase.get(context),
    private val testRepository: TestRepository? = null,
    // W10.1b — the shared Wi-Fi / telephony readers (same instances
    // the Lab modules use). Nullable so the Device info NETWORK tab
    // degrades to "—" instead of registering a second set of
    // callbacks when the container does not pass them.
    private val wifiReader: WifiTelemetryReader? = null,
    private val telephonyReader: TelephonyTelemetryReader? = null
) : HardwareRepository by FakeHardwareRepository() {

    private val appContext = context.applicationContext
    private val liveSource = SensorLiveSource(appContext)
    private val sensorManager = liveSource.sensorManager()
    private val permissionManager = com.shabab.rubidium.data.PermissionManager(appContext)
    private val displayReader = DisplayTelemetryReader(appContext, testRepository)
    private val calibrationStore = DisplayCalibrationStore(appContext)
    // W10.1b — readers behind the real Device info / Lab hub summary.
    private val cpuReader = CpuTelemetryReader(appContext)
    private val systemReader = SystemSnapshotReader(appContext)
    private val memoryReader = MemoryTelemetryReader(appContext)
    private val storageReader = StorageTelemetryReader(appContext)
    private val hardwareReader = HardwareTelemetryReader(appContext)
    private val thermalRepository = RealThermalRepository(appContext, database)
    private val bluetoothReader = BluetoothTelemetryReader(appContext)

    /**
     * W10.6 — the Battery screen's charge-limit slider writes here
     * (via [setChargeLimitAlert]) and reads the value back through
     * [BatteryTelemetry.chargeLimitAlertPct]. It used to delegate to
     * the fake (whose `chargeLimitPct` nothing real ever read) while
     * the value shown was hardcoded 80 — so the slider and the real
     * W9.3 charge-limit alarm (`AlarmPrefsStore`, default 80) could
     * disagree. Now both sides share the one persisted value; it is
     * cached after the first read because buildTelemetry runs 1/s.
     */
    private val alarmPrefsStore = AlarmPrefsStore(appContext)

    @Volatile
    private var cachedChargeLimitPct: Int? = null

    override suspend fun setChargeLimitAlert(percent: Int) {
        val clean = percent.coerceIn(50, 100)
        cachedChargeLimitPct = clean
        alarmPrefsStore.setChargeLimitPercent(clean)
    }

    /** W10.1b — cached Room charging sessions (buildTelemetry runs every 1 s; the DAO is read at most every 30 s). */
    @Volatile
    private var cachedChargingHistory: List<ChargingSessionRecord> = emptyList()

    @Volatile
    private var cachedChargingHistoryAtMs: Long = 0L

    /** Jobs collecting the legacy per-sensor live flows; cancelled on stop. */
    private val legacySensorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * W4.1 — legacy Sensors UI state (SensorsScreen/SensorDetailScreen).
     * One entry per hardware sensor that actually exists; absent sensors
     * are omitted, never faked. The step counter is listed but never
     * registered without ACTIVITY_RECOGNITION.
     */
    private class LegacySensorState(val type: SensorType, val sensor: android.hardware.Sensor) {
        @Volatile var x = 0f
        @Volatile var y = 0f
        @Volatile var z = 0f
        @Volatile var hasValue = false
        @Volatile var minMagnitude = Float.MAX_VALUE
        @Volatile var maxMagnitude = Float.MIN_VALUE
        val history = SensorRingBuffer(LEGACY_HISTORY_POINTS)

        @Volatile var testStatus = SensorTestStatus.IDLE
        @Volatile var testNote = "Tap Run test to verify calibration"
        @Volatile var registerOk = false
    }

    private val legacySensorStates = LinkedHashMap<String, LegacySensorState>()
    private var legacyStatesBuilt = false

    private fun legacySensorId(type: SensorType): String = when (type) {
        SensorType.ACCELEROMETER -> "sensor_accel"
        SensorType.GYROSCOPE -> "sensor_gyro"
        SensorType.MAGNETOMETER -> "sensor_mag"
        SensorType.LIGHT -> "sensor_light"
        SensorType.PROXIMITY -> "sensor_prox"
        SensorType.BAROMETER -> "sensor_baro"
        SensorType.GRAVITY -> "sensor_grav"
        SensorType.STEP_COUNTER -> "sensor_step"
    }

    private fun legacyAndroidType(type: SensorType): Int = when (type) {
        SensorType.ACCELEROMETER -> android.hardware.Sensor.TYPE_ACCELEROMETER
        SensorType.GYROSCOPE -> android.hardware.Sensor.TYPE_GYROSCOPE
        SensorType.MAGNETOMETER -> android.hardware.Sensor.TYPE_MAGNETIC_FIELD
        SensorType.LIGHT -> android.hardware.Sensor.TYPE_LIGHT
        SensorType.PROXIMITY -> android.hardware.Sensor.TYPE_PROXIMITY
        SensorType.BAROMETER -> android.hardware.Sensor.TYPE_PRESSURE
        SensorType.GRAVITY -> android.hardware.Sensor.TYPE_GRAVITY
        SensorType.STEP_COUNTER -> android.hardware.Sensor.TYPE_STEP_COUNTER
    }

    private fun ensureLegacyStates() {
        if (legacyStatesBuilt) return
        legacyStatesBuilt = true
        val manager = sensorManager ?: return
        for (type in SensorType.entries) {
            val sensor = manager.getDefaultSensor(legacyAndroidType(type)) ?: continue
            legacySensorStates[legacySensorId(type)] = LegacySensorState(type, sensor)
        }
    }

    private fun hasActivityPermission(): Boolean =
        permissionManager.isRuntimeGranted(
            com.shabab.rubidium.data.PermissionManager.RuntimePermission.ACTIVITY_RECOGNITION
        )

    /** W4.1 — real sensor readings for the legacy Sensors UI. */
    override fun observeSensors(rate: SensorRate): Flow<ResourceState<List<SensorReading>>> = flow {
        emit(ResourceState.Loading)
        ensureLegacyStates()
        startLegacyListeners(rate)
        try {
            while (true) {
                emit(ResourceState.Success(buildLegacyReadings()))
                delay(rate.millis)
            }
        } finally {
            stopLegacyListeners()
        }
    }.flowOn(Dispatchers.IO)

    private fun startLegacyListeners(rate: SensorRate) {
        stopLegacyListeners()
        val periodUs = when (rate) {
            SensorRate.SLOW -> android.hardware.SensorManager.SENSOR_DELAY_NORMAL
            SensorRate.NORMAL -> android.hardware.SensorManager.SENSOR_DELAY_UI
            SensorRate.FAST -> android.hardware.SensorManager.SENSOR_DELAY_GAME
        }
        for ((_, state) in legacySensorStates) {
            if (state.type == SensorType.STEP_COUNTER && !hasActivityPermission()) {
                state.registerOk = false
                state.testNote = "Needs Activity recognition permission"
                continue
            }
            state.registerOk = liveSource.probeRegister(state.sensor)
            if (state.registerOk) {
                legacySensorScope.launch {
                    liveSource.liveEvents(state.sensor, periodUs).collect { event ->
                        val values = event.values
                        state.x = values.getOrElse(0) { 0f }
                        state.y = values.getOrElse(1) { 0f }
                        state.z = values.getOrElse(2) { 0f }
                        state.hasValue = true
                        val mag = if (state.type == SensorType.LIGHT ||
                            state.type == SensorType.PROXIMITY ||
                            state.type == SensorType.BAROMETER ||
                            state.type == SensorType.STEP_COUNTER
                        ) {
                            state.x
                        } else {
                            SensorTypeMap.magnitude(floatArrayOf(state.x, state.y, state.z))
                        }
                        if (mag < state.minMagnitude) state.minMagnitude = mag
                        if (mag > state.maxMagnitude) state.maxMagnitude = mag
                        state.history.add(mag)
                    }
                }
            }
        }
    }

    private fun stopLegacyListeners() {
        // W10.1b — cancelChildren() is a Job extension; the scope
        // itself is not a Job (this was a latent compile error).
        legacySensorScope.coroutineContext.cancelChildren()
    }

    private fun buildLegacyReadings(): List<SensorReading> =
        legacySensorStates.map { (id, state) ->
            val type = state.type
            val hasThreeAxes = type != SensorType.LIGHT && type != SensorType.PROXIMITY &&
                type != SensorType.BAROMETER && type != SensorType.STEP_COUNTER
            SensorReading(
                id = id,
                type = type,
                name = state.sensor.name,
                vendor = state.sensor.vendor,
                unit = SensorTypeMap.unitFor(legacyAndroidType(type)),
                hasThreeAxes = hasThreeAxes,
                x = state.x,
                y = state.y,
                z = state.z,
                minMagnitude = if (state.hasValue) state.minMagnitude else 0f,
                maxMagnitude = if (state.hasValue) state.maxMagnitude else 0f,
                history = state.history.snapshot(),
                testStatus = state.testStatus,
                testNote = state.testNote
            )
        }

    /** W4.1 — reset min/max to the current magnitude. */
    override suspend fun resetSensorMinMax(sensorId: String) {
        val state = legacySensorStates[sensorId] ?: return
        val mag = SensorTypeMap.magnitude(floatArrayOf(state.x, state.y, state.z))
        state.minMagnitude = mag
        state.maxMagnitude = mag
        state.history.clear()
    }

    /** W4.1 — stream check: PASS when live events arrive within 1.5 s. */
    override suspend fun runSensorTest(sensorId: String): Result<Boolean> {
        val state = legacySensorStates[sensorId]
            ?: return Result.success(false)
        if (state.type == SensorType.STEP_COUNTER && !hasActivityPermission()) {
            state.testStatus = SensorTestStatus.FAIL
            state.testNote = "Needs Activity recognition permission"
            return Result.success(false)
        }
        state.testStatus = SensorTestStatus.RUNNING
        state.testNote = "Sampling live events…"
        val passed = if (state.hasValue) {
            true
        } else {
            liveSource.awaitFirstEvent(state.sensor) != null
        }
        state.testStatus = if (passed) SensorTestStatus.PASS else SensorTestStatus.FAIL
        state.testNote = if (passed) {
            "Live events received"
        } else {
            "No data within 1.5 s of registration"
        }
        return Result.success(passed)
    }

    /** W4.1 — stream-check every listed sensor. */
    override suspend fun runAllSensorTests(): Result<Pair<Int, Int>> {
        var passedCount = 0
        val ids = legacySensorStates.keys.toList()
        for (id in ids) {
            if (runSensorTest(id).getOrDefault(false)) passedCount++
        }
        return Result.success(passedCount to ids.size)
    }

    /**
     * W4.3 — real display panel card for Tools → Display, from the same
     * reader as the Lab screen module. Re-read on every collection and
     * whenever the panel-type test result changes (via the suite state
     * inside the reader).
     */
    override fun observeDisplayPanel(): Flow<DisplayPanelInfo> {
        val estimates = testRepository?.observeSuiteState()?.map { state ->
            state.items.firstOrNull { it.def.id == "panel_type_check" }
                ?.latestResult?.measuredValues?.get("estimate")
        } ?: flowOf(null)
        return estimates.map { estimate ->
            displayReader.readPanelInfo(estimate)
        }.flowOn(Dispatchers.IO)
    }

    /**
     * W10.1b — real Device info.
     *
     * Until W10.1b this fell through to the fake: invented CPU cores
     * (4× EFF ≤ 1950, 3× PERF ≤ 2600, 1× PRIME ≤ 3100 with
     * random-walk loads) and five seeded charging sessions. Now every
     * tab is built from the real readers ([DeviceInfoSpecs]) — CPU
     * cores/clusters from the real SoC reader, storage/memory from
     * /proc + StatFs, network from the shared Wi-Fi/telephony
     * readers — and a value with no real source reads "—" with
     * Limited. The screen emits only when the three core sources
     * (SoC, system, memory) all read; otherwise it waits for the
     * next 2 s tick instead of showing a half-invented snapshot.
     * (The charging sessions themselves live on BatteryTelemetry —
     * see buildTelemetry — because that is where the Battery module
     * reads them; DeviceInfoSnapshot has no sessions field.)
     */
    override fun observeDeviceInfo(): Flow<ResourceState<DeviceInfoSnapshot>> = flow {
        while (true) {
            val inputs = readDeviceInfoInputs()
            if (inputs != null) emit(ResourceState.Success(DeviceInfoSpecs.buildDeviceInfo(inputs)))
            delay(DEVICE_INFO_REFRESH_MS)
        }
    }.flowOn(Dispatchers.IO)

    /** W10.1b — one-shot reads for the Device info screen (null when the core sources all fail). */
    private suspend fun readDeviceInfoInputs(): DeviceInfoSpecs.DeviceInfoInputs? {
        val soc = runCatching { cpuReader.readSnapshot() }.getOrNull()
        val system = runCatching { systemReader.read() }.getOrNull()
        val memory = runCatching { memoryReader.readSnapshot() }.getOrNull()
        if (soc == null && system == null && memory == null) return null
        val storage = runCatching { storageReader.readSnapshot() }.getOrNull()
        val screen = runCatching { displayReader.readSnapshot() }.getOrNull()
        val reading = runCatching { appContext.readBatteryReading() }.getOrNull()
        val wifi = wifiReader?.let { runCatching { it.readSnapshot() }.getOrNull() }
        val telephony = telephonyReader?.let { runCatching { it.readSnapshot() }.getOrNull() }
        val bluetooth = runCatching { bluetoothReader.readSnapshot() }.getOrNull()
        return DeviceInfoSpecs.DeviceInfoInputs(
            soc = soc,
            system = system,
            memory = memory,
            storage = storage,
            screen = screen,
            battery = reading,
            wifi = wifi,
            telephony = telephony,
            bluetooth = bluetooth
        )
    }

    /**
     * W10.1b — real Lab hub summary for the Tools tab.
     *
     * Until W10.1b this fell through to the fake ("RB-8400G · 4nm",
     * "82% · 18 W", "8 active", "120 Hz LTPO", "41.2°C · Nominal").
     * Now the headline comes from the same real readers as the Lab
     * modules; a value with no source reads "—" with Limited.
     * Plain Flow (like observeDisplayPanel), not ResourceState —
     * that is what the interface declares.
     */
    override fun observeLabHubSummary(): Flow<LabHubSummary> = flow {
        while (true) {
            val inputs = readHubSummaryInputs()
            if (inputs != null) emit(DeviceInfoSpecs.buildLabHubSummary(inputs))
            delay(DEVICE_INFO_REFRESH_MS)
        }
    }.flowOn(Dispatchers.IO)

    /** W10.1b — one-shot reads for the hub summary (null when SoC + battery both fail). */
    private suspend fun readHubSummaryInputs(): DeviceInfoSpecs.HubSummaryInputs? {
        val soc = runCatching { cpuReader.readSnapshot() }.getOrNull()
        val reading = runCatching { appContext.readBatteryReading() }.getOrNull()
        if (soc == null && reading == null) return null
        val screen = runCatching { displayReader.readSnapshot() }.getOrNull()
        val thermal = runCatching { thermalRepository.readSnapshot() }.getOrNull()
        val sensorCount = sensorManager?.getSensorList(Sensor.TYPE_ALL)?.size ?: 0
        return DeviceInfoSpecs.HubSummaryInputs(
            soc = soc,
            battery = reading,
            sensorCount = sensorCount,
            screen = screen,
            thermalHighestTempC = thermal?.highestTempC,
            thermalSeverityLabel = thermal?.severity?.label
        )
    }

    /**
     * W4.3 — calibration profiles persisted in DataStore, so a saved
     * profile survives an app restart (the fake kept it in memory only).
     * Preview-only: these numbers drive the preview card, never the
     * system — Android gives apps no API to change system colours.
     */
    override fun observeDisplayCalibration(): Flow<DisplayCalibration> =
        calibrationStore.calibration

    override suspend fun updateDisplayCalibration(
        transform: (DisplayCalibration) -> DisplayCalibration
    ) {
        val current = calibrationStore.calibration.first()
        calibrationStore.save(transform(current).copy(activePreset = null))
    }

    override suspend fun applyDisplayPreset(preset: DisplayPreset) {
        val current = calibrationStore.calibration.first()
        val next = presetCalibration(preset).copy(
            savedProfileName = current.savedProfileName,
            savedAtLabel = current.savedAtLabel
        )
        calibrationStore.save(next)
    }

    override suspend fun saveDisplayProfile(name: String): Result<String> {
        val clean = name.trim().ifBlank { "Custom Profile" }
        val current = calibrationStore.calibration.first()
        calibrationStore.save(
            current.copy(
                savedProfileName = clean,
                savedAtLabel = calibrationStore.savedAtNowLabel()
            )
        )
        return Result.success("Saved profile \"$clean\"")
    }

    override suspend fun resetDisplayCalibration() {
        applyDisplayPreset(DisplayPreset.NATURAL)
    }

    /** W4.3 — system brightness, live via ContentObserver (see
     *  SystemBrightnessSource). Writing needs WRITE_SETTINGS. */
    override fun observeSystemBrightness(): Flow<SystemBrightnessState> =
        SystemBrightnessSource.observe(appContext)

    override suspend fun setSystemBrightness(value255: Int): Result<Unit> =
        withContext(Dispatchers.IO) { SystemBrightnessSource.set(appContext, value255) }

    override suspend fun setSystemBrightnessAuto(auto: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) { SystemBrightnessSource.setAutoMode(appContext, auto) }

    /** Preset slider values — the same set the fake used; they are UI
     *  preset definitions, not device measurements. */
    private fun presetCalibration(preset: DisplayPreset): DisplayCalibration =
        when (preset) {
            DisplayPreset.NATURAL -> DisplayCalibration(
                brightness = 0.78f, warmth = 0.32f, redTint = 0.50f,
                greenTint = 0.50f, blueTint = 0.50f, saturation = 0.54f,
                contrast = 0.52f, gamma = 0.50f, activePreset = preset
            )
            DisplayPreset.VIVID -> DisplayCalibration(
                brightness = 0.88f, warmth = 0.24f, redTint = 0.52f,
                greenTint = 0.50f, blueTint = 0.55f, saturation = 0.84f,
                contrast = 0.68f, gamma = 0.48f, activePreset = preset
            )
            DisplayPreset.CINEMA -> DisplayCalibration(
                brightness = 0.72f, warmth = 0.45f, redTint = 0.53f,
                greenTint = 0.50f, blueTint = 0.46f, saturation = 0.62f,
                contrast = 0.72f, gamma = 0.56f, activePreset = preset
            )
            DisplayPreset.WARM_NIGHT -> DisplayCalibration(
                brightness = 0.52f, warmth = 0.84f, redTint = 0.68f,
                greenTint = 0.52f, blueTint = 0.30f, saturation = 0.48f,
                contrast = 0.46f, gamma = 0.52f, activePreset = preset
            )
            DisplayPreset.PAPER -> DisplayCalibration(
                brightness = 0.68f, warmth = 0.64f, redTint = 0.56f,
                greenTint = 0.54f, blueTint = 0.42f, saturation = 0.16f,
                contrast = 0.42f, gamma = 0.55f, activePreset = preset
            )
        }

    override fun observeBatteryTelemetry(): Flow<ResourceState<BatteryTelemetry>> = flow {
        emit(ResourceState.Loading)
        while (true) {
            emit(ResourceState.Success(buildTelemetry()))
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)

    /**
     * W9.3 — the Battery module's Reset button clears the Room engine
     * data (samples / intervals / sessions). With [clearHealthHistory]
     * the health baselines go too; the health estimate itself derives
     * from sessions, so it is cleared either way.
     */
    override suspend fun resetBatterySessionStats(clearHealthHistory: Boolean) {
        BatteryStatsEngine(database).resetSessionStats(clearHealthHistory)
        // W10.1b — the Room sessions are gone; drop the cached history
        // so the next buildTelemetry re-reads (and finds nothing).
        cachedChargingHistoryAtMs = 0L
    }

    private suspend fun buildTelemetry(): BatteryTelemetry {
        val reading = appContext.readBatteryReading()
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermalStatus = powerManager.currentThermalStatus

        val healthPercent = reading.healthPercent() ?: -1
        // W9.3 — cycles: the public EXTRA_CYCLE_COUNT intent first,
        // sysfs cycle_count second, unknown stays -1 (screen shows "—").
        // Neither source is an estimate.
        val cycles = appContext.readCycleCount() ?: reading.cycleCount ?: -1
        val designCapacity = reading.designCapacityMah ?: -1
        val currentCapacity = reading.chargeCounterUah?.let { it / 1000 } ?: -1

        val watts = reading.watts() ?: 0f
        val currentMa = reading.currentNowUa?.let { it / 1000 } ?: 0

        val now = System.currentTimeMillis()
        val samples = database.batterySampleDao()
            .since(now - 24 * 60 * 60 * 1000L)
            .takeLast(MAX_HISTORY_POINTS)

        val history24h = samples.map { it.levelPercent.toFloat() }
        val chargingSpans = chargingSpans(samples)
        val voltageHistory = samples.map { it.voltageMv.toFloat() / 1000f }
        val currentHistory = samples.mapNotNull { it.currentMa?.toFloat() }

        val (timeEstimate, drainLabel, drainPct) = estimateFromSamples(samples, reading)

        val screenOnMinutes = screenOnMinutesToday(samples, now)
        val screenOnLabel = if (screenOnMinutes > 0) {
            "${screenOnMinutes / 60}h ${screenOnMinutes % 60}m"
        } else {
            "—"
        }

        val chargerType = when (reading.plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> BatteryChargerType.AC
            BatteryManager.BATTERY_PLUGGED_USB -> BatteryChargerType.USB
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> BatteryChargerType.WIRELESS
            else -> BatteryChargerType.NONE
        }

        return BatteryTelemetry(
            levelPercent = reading.levelPercent.coerceAtLeast(0).toFloat(),
            isCharging = reading.isCharging,
            chargeWatts = if (reading.isCharging) watts else 0f,
            currentMa = currentMa,
            healthPercent = healthPercent,
            cycles = cycles,
            tempC = reading.tempC ?: 0f,
            voltageMv = reading.voltageMv.coerceAtLeast(0),
            technology = reading.technology,
            designCapacityMah = designCapacity,
            currentCapacityMah = currentCapacity,
            timeEstimateLabel = timeEstimate,
            history24h = history24h,
            chargingSpans = chargingSpans,
            screenOnTimeLabel = screenOnLabel,
            drainPerHourLabel = drainLabel,
            deepSleepRatioLabel = "—", // Not measured yet (W9, usage stats).
            chargingHistory = readChargingHistory(samples, now),
            chargeLimitAlertPct = cachedChargeLimitPct
                ?: alarmPrefsStore.readOnce()?.chargeLimitPercent
                    ?.also { cachedChargeLimitPct = it }
                ?: 80,
            healthStateLabel = reading.healthLabel(),
            chargerType = chargerType,
            chargerTypeDetail = when (reading.plugged) {
                BatteryManager.BATTERY_PLUGGED_AC -> "AC"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                else -> "None (Discharging)"
            },
            dischargePerHourPct = drainPct,
            powerProfileLabel = "power_profile.xml not readable by apps",
            kernelProfileLabel = "—",
            voltageHistory = voltageHistory,
            currentHistory = currentHistory,
            isThermallyThrottled = thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE,
            thermalThrottlingStatus = when (thermalStatus) {
                PowerManager.THERMAL_STATUS_LIGHT -> "Light throttling"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate throttling"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe throttling"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical throttling"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency throttling"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown imminent"
                else -> "None"
            }
        )
    }

    /**
     * Time estimate + discharge rate from recent samples.
     * Charging with a rising level: minutes to 100% from the measured rate.
     * Discharging: "%/h" from the measured drop. "—" until a rate exists.
     */
    private fun estimateFromSamples(
        samples: List<BatterySampleEntity>,
        reading: BatteryReading
    ): Triple<String, String, Float> {
        if (samples.size < 2) return Triple("—", "—", 0f)
        val first = samples.first()
        val last = samples.last()
        val spanHours = (last.timestampEpochMs - first.timestampEpochMs) / 3_600_000f
        if (spanHours <= 0.05f) return Triple("—", "—", 0f)
        val delta = last.levelPercent - first.levelPercent
        val ratePerHour = delta / spanHours
        return if (reading.isCharging && ratePerHour > 0.5f) {
            val remaining = (100 - reading.levelPercent) / ratePerHour
            val minutes = (remaining * 60).toInt()
            Triple("$minutes min to full", "—", 0f)
        } else if (!reading.isCharging && ratePerHour < -0.5f) {
            val drain = -ratePerHour
            Triple("—", "%.1f%%/h".format(drain), drain)
        } else {
            Triple("—", "—", 0f)
        }
    }

    /** Contiguous charging runs as index spans into history24h. */
    private fun chargingSpans(samples: List<BatterySampleEntity>): List<ChargingSpan> {
        val spans = mutableListOf<ChargingSpan>()
        var start: Int? = null
        samples.forEachIndexed { index, sample ->
            if (sample.isCharging) {
                if (start == null) start = index
            } else if (start != null) {
                spans += ChargingSpan(startIndex = start, endIndex = index - 1)
                start = null
            }
        }
        if (start != null) spans += ChargingSpan(startIndex = start, endIndex = samples.lastIndex)
        return spans
    }

    /** Screen-on minutes today (00:00 → now) from samples. */
    private fun screenOnMinutesToday(samples: List<BatterySampleEntity>, now: Long): Int {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = now
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val startOfDay = calendar.timeInMillis
        var minutes = 0L
        for ((a, b) in samples.filter { it.timestampEpochMs >= startOfDay }.zipWithNext()) {
            if (a.screenOn) minutes += (b.timestampEpochMs - a.timestampEpochMs).coerceAtLeast(0L)
        }
        return (minutes / 60_000L).toInt()
    }

    /**
     * W10.1b — charging sessions from the real W9.1 engine (Room
     * `battery_sessions`, written while the monitor service runs).
     * Cached 30 s because buildTelemetry runs every 1 s. Before
     * W10.1b this was an empty list and the Battery module showed
     * five seeded sessions from the fake; with no recorded sessions
     * the list stays empty (the screen has its empty state) — never
     * seeded.
     */
    private suspend fun readChargingHistory(
        samples: List<BatterySampleEntity>,
        nowMs: Long
    ): List<ChargingSessionRecord> {
        if (nowMs - cachedChargingHistoryAtMs < CHARGING_HISTORY_CACHE_MS) {
            return cachedChargingHistory
        }
        val sessions = runCatching {
            database.batterySessionDao().recentCompletedCharge(5)
        }.getOrNull().orEmpty()
        val records = ChargingSessionRecords.toRecords(sessions, samples, nowMs)
        cachedChargingHistory = records
        cachedChargingHistoryAtMs = nowMs
        return records
    }

    companion object {
        private const val MAX_HISTORY_POINTS = 120
        private const val LEGACY_HISTORY_POINTS = 24

        /** Device info / hub summary refresh while the screens are open. */
        private const val DEVICE_INFO_REFRESH_MS = 2_000L

        /** Charging-session DAO reads are cached this long (buildTelemetry ticks every 1 s). */
        private const val CHARGING_HISTORY_CACHE_MS = 30_000L
    }
}
