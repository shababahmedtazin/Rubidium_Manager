package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.model.BatteryChargerType
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.ChargingSessionRecord
import com.shabab.rubidium.data.model.ChargingSpan
import com.shabab.rubidium.data.model.CpuCoreMetric
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.DeviceInfoSnapshot
import com.shabab.rubidium.data.model.DeviceInfoTab
import com.shabab.rubidium.data.model.DeviceSpecItem
import com.shabab.rubidium.data.model.DisplayCalibration
import com.shabab.rubidium.data.model.DisplayPanelInfo
import com.shabab.rubidium.data.model.DisplayPreset
import com.shabab.rubidium.data.model.LabHubSummary
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorRate
import com.shabab.rubidium.data.model.SensorReading
import com.shabab.rubidium.data.model.SensorTestStatus
import com.shabab.rubidium.data.model.SensorType
import com.shabab.rubidium.data.model.SystemBrightnessState
import com.shabab.rubidium.data.real.display.SystemBrightnessSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class FakeHardwareRepository(
    private val appContext: android.content.Context? = null
) : HardwareRepository {

    private val random = Random(370)
    private val errorFlag = MutableStateFlow(false)
    private val batteryPulse = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    private var chargingEnabled = true
    private var activeChargerType = BatteryChargerType.AC
    private var batteryLevelWalk = 82f
    private var batteryWattsWalk = 18.4f
    private var batteryTempWalk = 33.4f
    private var chargeLimitPct = 85
    private var screenOnTimeLabel = "4h 38m"
    private var drainPerHourPct = 6.4f
    private var deepSleepRatioLabel = "84%"
    private val voltageHistoryPoints = MutableList(20) { idx -> 4220f + sin(idx * 0.4f) * 28f }
    private val currentHistoryPoints = MutableList(20) { idx -> 4180f + cos(idx * 0.4f) * 140f }

    private val hubSummaryState = MutableStateFlow(
        LabHubSummary(
            socHeadline = "RB-8400G · 4nm",
            batteryHeadline = "82% · 18 W",
            sensorsHeadline = "8 active",
            displayHeadline = "120 Hz LTPO",
            thermalHeadline = "41.2°C · Nominal"
        )
    )

    private val panelInfoState = MutableStateFlow(
        DisplayPanelInfo(
            resolution = "2400 × 1080 px",
            density = "440 dpi (xxhdpi)",
            refreshRate = "120 Hz LTPO",
            hdr = "HDR10+ · HLG",
            gamut = "DCI-P3 100%",
            diagonal = "6.55 in AMOLED"
        )
    )

    private val calibrationState = MutableStateFlow(DisplayCalibration())

    private var sensorPhase = 0f
    private var stepAccumulator = 6428f
    private val sensorStateMap = MutableStateFlow(buildInitialSensors())

    private val baseSpecs: Map<DeviceInfoTab, List<DeviceSpecItem>> = buildDeviceSpecs()
    private var cpuCoreLoads = MutableList(8) { idx -> 24f + idx * 5.5f }

    private val batteryHistory24h = listOf(
        94f, 91f, 88f, 83f, 76f, 68f, 59f, 51f,
        43f, 35f, 29f, 44f, 68f, 89f, 96f, 92f,
        85f, 77f, 69f, 61f, 54f, 63f, 74f, 82f
    )

    private val chargingSpans = listOf(
        ChargingSpan(startIndex = 10, endIndex = 14),
        ChargingSpan(startIndex = 20, endIndex = 23)
    )

    private val chargingSessions = listOf(
        ChargingSessionRecord("chg_1", "Today", "08:10 – 08:42", "54% -> 82%", 18.4f, "32m"),
        ChargingSessionRecord("chg_2", "Yesterday", "22:15 – 23:04", "29% -> 96%", 42.0f, "49m"),
        ChargingSessionRecord("chg_3", "Nov 12", "13:02 – 13:29", "38% -> 81%", 36.5f, "27m"),
        ChargingSessionRecord("chg_4", "Nov 11", "21:40 – 22:38", "18% -> 100%", 45.0f, "58m"),
        ChargingSessionRecord("chg_5", "Nov 10", "07:20 – 07:48", "46% -> 85%", 28.2f, "28m")
    )

    override fun observeLabHubSummary(): Flow<LabHubSummary> = hubSummaryState.asStateFlow()

    override fun observeDeviceInfo(): Flow<ResourceState<DeviceInfoSnapshot>> = flow {
        emit(ResourceState.Loading)
        delay(160L)
        while (true) {
            if (errorFlag.value) {
                emit(ResourceState.Error("Unable to read hardware sysfs descriptors"))
            } else {
                val cores = buildCpuCores()
                emit(
                    ResourceState.Success(
                        DeviceInfoSnapshot(
                            socName = "Rubidium Reference SoC",
                            socSubtitle = "RB-8400G · Octa-Core ARMv9 · 4nm FinFET",
                            specsByTab = baseSpecs,
                            cpuCores = cores,
                            governor = CpuGovernor.SCHEDUTIL
                        )
                    )
                )
            }
            delay(1000L)
        }
    }

    override fun observeBatteryTelemetry(): Flow<ResourceState<BatteryTelemetry>> = flow {
        emit(ResourceState.Loading)
        delay(160L)
        while (true) {
            if (errorFlag.value) {
                emit(ResourceState.Error("Battery fuel-gauge bus timed out"))
            } else {
                val wattsJitter = (random.nextFloat() - 0.5f) * 1.2f
                batteryWattsWalk = when (activeChargerType) {
                    BatteryChargerType.AC -> (18.4f + wattsJitter).coerceIn(15.2f, 24.0f)
                    BatteryChargerType.USB -> (7.2f + wattsJitter * 0.4f).coerceIn(4.8f, 9.5f)
                    BatteryChargerType.WIRELESS -> (12.6f + wattsJitter * 0.6f).coerceIn(9.8f, 15.0f)
                    BatteryChargerType.NONE -> (2.4f + wattsJitter * 0.4f).coerceIn(1.2f, 4.5f)
                }
                batteryTempWalk = (batteryTempWalk + (random.nextFloat() - 0.5f) * 0.25f)
                    .coerceIn(29.0f, 39.5f)
                val voltageMv = when (activeChargerType) {
                    BatteryChargerType.AC -> (4250 + ((random.nextFloat() - 0.5f) * 32f).roundToInt())
                    BatteryChargerType.USB -> (4120 + ((random.nextFloat() - 0.5f) * 24f).roundToInt())
                    BatteryChargerType.WIRELESS -> (4190 + ((random.nextFloat() - 0.5f) * 28f).roundToInt())
                    BatteryChargerType.NONE -> (3940 + ((random.nextFloat() - 0.5f) * 22f).roundToInt())
                }
                val currentMa = if (chargingEnabled) {
                    (batteryWattsWalk * 1_000_000f / voltageMv).roundToInt()
                } else {
                    -(batteryWattsWalk * 1_000_000f / voltageMv).roundToInt()
                }
                voltageHistoryPoints.add(voltageMv.toFloat())
                if (voltageHistoryPoints.size > 24) voltageHistoryPoints.removeAt(0)
                currentHistoryPoints.add(kotlin.math.abs(currentMa).toFloat())
                if (currentHistoryPoints.size > 24) currentHistoryPoints.removeAt(0)

                val estimate = if (chargingEnabled) {
                    val multiplier = when (activeChargerType) {
                        BatteryChargerType.AC -> 1.3f
                        BatteryChargerType.WIRELESS -> 2.1f
                        BatteryChargerType.USB -> 3.6f
                        BatteryChargerType.NONE -> 1.3f
                    }
                    val rem = ((100f - batteryLevelWalk) * multiplier).roundToInt().coerceAtLeast(1)
                    "$rem min to full"
                } else {
                    "11h 40m left"
                }
                val chargerDetail = when (activeChargerType) {
                    BatteryChargerType.AC -> "AC · USB-PD 3.0 PPS"
                    BatteryChargerType.USB -> "USB · 5V SDP Host"
                    BatteryChargerType.WIRELESS -> "Wireless · Qi2 15W"
                    BatteryChargerType.NONE -> "None (Discharging)"
                }
                val telemetry = BatteryTelemetry(
                    levelPercent = batteryLevelWalk,
                    isCharging = chargingEnabled,
                    chargeWatts = batteryWattsWalk,
                    currentMa = currentMa,
                    healthPercent = 96,
                    cycles = 214,
                    tempC = batteryTempWalk,
                    voltageMv = voltageMv,
                    technology = "Li-Ion Polymer",
                    designCapacityMah = 5000,
                    currentCapacityMah = 4790,
                    timeEstimateLabel = estimate,
                    history24h = batteryHistory24h,
                    chargingSpans = chargingSpans,
                    screenOnTimeLabel = screenOnTimeLabel,
                    drainPerHourLabel = "${String.format(java.util.Locale.US, "%.1f", drainPerHourPct)}%/h",
                    deepSleepRatioLabel = deepSleepRatioLabel,
                    chargingHistory = chargingSessions,
                    chargeLimitAlertPct = chargeLimitPct,
                    healthStateLabel = "Good",
                    chargerType = activeChargerType,
                    chargerTypeDetail = chargerDetail,
                    dischargePerHourPct = drainPerHourPct,
                    powerProfileLabel = "5,000 mAh nominal · power_profile.xml (Estimated)",
                    kernelProfileLabel = "bms_fuelgauge · Thermal taper 41.0°C",
                    voltageHistory = voltageHistoryPoints.toList(),
                    currentHistory = currentHistoryPoints.toList(),
                    thermalThrottlingStatus = if (batteryTempWalk >= 39.0f) "Throttling" else "None",
                    isThermallyThrottled = batteryTempWalk >= 39.0f
                )
                hubSummaryState.update {
                    it.copy(
                        batteryHeadline = if (chargingEnabled) {
                            "${batteryLevelWalk.roundToInt()}% · ${String.format(java.util.Locale.US, "%.1f", batteryWattsWalk)} W"
                        } else {
                            "${batteryLevelWalk.roundToInt()}% · Discharging"
                        }
                    )
                }
                emit(ResourceState.Success(telemetry))
            }
            withTimeoutOrNull(950L) { batteryPulse.first() }
        }
    }

    override fun observeSensors(rate: SensorRate): Flow<ResourceState<List<SensorReading>>> = flow {
        emit(ResourceState.Loading)
        delay(140L)
        while (true) {
            if (errorFlag.value) {
                emit(ResourceState.Error("Sensor HAL event loop disconnected"))
            } else {
                stepSensors()
                emit(ResourceState.Success(sensorStateMap.value))
            }
            delay(rate.millis)
        }
    }

    override fun observeDisplayPanel(): Flow<DisplayPanelInfo> = panelInfoState.asStateFlow()

    override fun observeDisplayCalibration(): Flow<DisplayCalibration> = calibrationState.asStateFlow()

    override fun observeSystemBrightness(): Flow<SystemBrightnessState> =
        appContext?.let { SystemBrightnessSource.observe(it) } ?: flowOf(SystemBrightnessState())

    override suspend fun setSystemBrightness(value255: Int): Result<Unit> =
        appContext?.let { SystemBrightnessSource.set(it, value255) }
            ?: Result.failure(IllegalStateException("No context in fake repository"))

    override suspend fun setSystemBrightnessAuto(auto: Boolean): Result<Unit> =
        appContext?.let { SystemBrightnessSource.setAutoMode(it, auto) }
            ?: Result.failure(IllegalStateException("No context in fake repository"))

    override suspend fun setChargingSimulation(charging: Boolean) {
        chargingEnabled = charging
        activeChargerType = if (charging) {
            if (activeChargerType == BatteryChargerType.NONE) BatteryChargerType.AC else activeChargerType
        } else {
            BatteryChargerType.NONE
        }
        batteryPulse.tryEmit(Unit)
    }

    override suspend fun setChargerTypeSimulation(chargerType: BatteryChargerType) {
        activeChargerType = chargerType
        chargingEnabled = chargerType != BatteryChargerType.NONE
        batteryPulse.tryEmit(Unit)
    }

    override suspend fun resetBatterySessionStats(clearHealthHistory: Boolean) {
        screenOnTimeLabel = "0h 00m"
        drainPerHourPct = 0.0f
        deepSleepRatioLabel = "0%"
        currentHistoryPoints.clear()
        val latestMa = if (chargingEnabled) {
            (batteryWattsWalk * 1_000_000f / 4250f).roundToInt()
        } else {
            (batteryWattsWalk * 1_000_000f / 3940f).roundToInt()
        }
        currentHistoryPoints.add(latestMa.toFloat())
        currentHistoryPoints.add(latestMa.toFloat())
        batteryPulse.tryEmit(Unit)
    }

    override suspend fun setChargeLimitAlert(percent: Int) {
        chargeLimitPct = percent.coerceIn(50, 100)
        batteryPulse.tryEmit(Unit)
    }

    override suspend fun resetSensorMinMax(sensorId: String) {
        sensorStateMap.update { list ->
            list.map { s ->
                if (s.id == sensorId) {
                    val mag = magnitudeOf(s)
                    s.copy(minMagnitude = mag, maxMagnitude = mag)
                } else s
            }
        }
    }

    override suspend fun runSensorTest(sensorId: String): Result<Boolean> {
        sensorStateMap.update { list ->
            list.map {
                if (it.id == sensorId) it.copy(testStatus = SensorTestStatus.RUNNING, testNote = "Sampling noise floor…")
                else it
            }
        }
        delay(360L)
        val passed = sensorId != "sensor_proximity_check_fail_unused"
        sensorStateMap.update { list ->
            list.map {
                if (it.id == sensorId) {
                    it.copy(
                        testStatus = if (passed) SensorTestStatus.PASS else SensorTestStatus.FAIL,
                        testNote = if (passed) "Bias & variance within nominal bounds" else "Drift threshold exceeded"
                    )
                } else it
            }
        }
        return Result.success(passed)
    }

    override suspend fun runAllSensorTests(): Result<Pair<Int, Int>> {
        val ids = sensorStateMap.value.map { it.id }
        var passedCount = 0
        ids.forEach { id ->
            val ok = runSensorTest(id).getOrDefault(false)
            if (ok) passedCount++
        }
        return Result.success(passedCount to ids.size)
    }

    override suspend fun updateDisplayCalibration(transform: (DisplayCalibration) -> DisplayCalibration) {
        calibrationState.update { cur -> transform(cur).copy(activePreset = null) }
    }

    override suspend fun applyDisplayPreset(preset: DisplayPreset) {
        val next = when (preset) {
            DisplayPreset.NATURAL -> DisplayCalibration(
                brightness = 0.78f,
                warmth = 0.32f,
                redTint = 0.50f,
                greenTint = 0.50f,
                blueTint = 0.50f,
                saturation = 0.54f,
                contrast = 0.52f,
                gamma = 0.50f,
                activePreset = preset
            )
            DisplayPreset.VIVID -> DisplayCalibration(
                brightness = 0.88f,
                warmth = 0.24f,
                redTint = 0.52f,
                greenTint = 0.50f,
                blueTint = 0.55f,
                saturation = 0.84f,
                contrast = 0.68f,
                gamma = 0.48f,
                activePreset = preset
            )
            DisplayPreset.CINEMA -> DisplayCalibration(
                brightness = 0.72f,
                warmth = 0.45f,
                redTint = 0.53f,
                greenTint = 0.50f,
                blueTint = 0.46f,
                saturation = 0.62f,
                contrast = 0.72f,
                gamma = 0.56f,
                activePreset = preset
            )
            DisplayPreset.WARM_NIGHT -> DisplayCalibration(
                brightness = 0.52f,
                warmth = 0.84f,
                redTint = 0.68f,
                greenTint = 0.52f,
                blueTint = 0.30f,
                saturation = 0.48f,
                contrast = 0.46f,
                gamma = 0.52f,
                activePreset = preset
            )
            DisplayPreset.PAPER -> DisplayCalibration(
                brightness = 0.68f,
                warmth = 0.64f,
                redTint = 0.56f,
                greenTint = 0.54f,
                blueTint = 0.42f,
                saturation = 0.16f,
                contrast = 0.42f,
                gamma = 0.55f,
                activePreset = preset
            )
        }
        calibrationState.update { prev ->
            next.copy(savedProfileName = prev.savedProfileName, savedAtLabel = prev.savedAtLabel)
        }
    }

    override suspend fun saveDisplayProfile(name: String): Result<String> {
        val clean = name.trim().ifBlank { "Custom Profile" }
        calibrationState.update {
            it.copy(savedProfileName = clean, savedAtLabel = "Saved just now")
        }
        return Result.success("Saved profile \"$clean\"")
    }

    override suspend fun resetDisplayCalibration() {
        applyDisplayPreset(DisplayPreset.NATURAL)
    }

    override suspend fun refresh(simulateError: Boolean) {
        errorFlag.value = simulateError
        batteryPulse.tryEmit(Unit)
    }

    private fun buildCpuCores(): List<CpuCoreMetric> {
        return List(8) { idx ->
            val (cluster, maxMhz) = when {
                idx < 4 -> "EFF" to 1950
                idx < 7 -> "PERF" to 2600
                else -> "PRIME" to 3100
            }
            val nextLoad = (cpuCoreLoads[idx] + (random.nextFloat() - 0.48f) * 14f)
                .coerceIn(10f, 96f)
            cpuCoreLoads[idx] = nextLoad
            val mhz = (maxMhz * (0.30f + 0.70f * (nextLoad / 100f))).roundToInt().coerceIn(500, maxMhz)
            CpuCoreMetric(
                index = idx,
                cluster = cluster,
                currentMhz = mhz,
                maxMhz = maxMhz,
                loadPercent = nextLoad
            )
        }
    }

    private fun stepSensors() {
        sensorPhase += 0.18f
        stepAccumulator += if (random.nextFloat() > 0.72f) 1f else 0f
        sensorStateMap.update { current ->
            current.map { s ->
                val (nx, ny, nz) = when (s.type) {
                    SensorType.ACCELEROMETER -> Triple(
                        (sin(sensorPhase * 0.9f) * 1.8f + (random.nextFloat() - 0.5f) * 0.18f),
                        (cos(sensorPhase * 0.7f) * 1.4f + (random.nextFloat() - 0.5f) * 0.18f),
                        9.68f + sin(sensorPhase * 0.4f) * 0.25f
                    )
                    SensorType.GYROSCOPE -> Triple(
                        sin(sensorPhase * 1.4f) * 0.08f,
                        cos(sensorPhase * 1.2f) * 0.06f,
                        sin(sensorPhase * 0.8f) * 0.05f
                    )
                    SensorType.MAGNETOMETER -> Triple(
                        24.0f + sin(sensorPhase * 0.35f) * 14f,
                        -28.0f + cos(sensorPhase * 0.35f) * 14f,
                        -41.2f + (random.nextFloat() - 0.5f) * 0.6f
                    )
                    SensorType.LIGHT -> Triple(
                        (420f + sin(sensorPhase * 0.45f) * 165f + (random.nextFloat() - 0.5f) * 12f)
                            .coerceIn(15f, 1200f),
                        0f,
                        0f
                    )
                    SensorType.PROXIMITY -> Triple(
                        if ((sensorPhase.toInt() % 18) >= 14) 0f else 5f,
                        0f,
                        0f
                    )
                    SensorType.BAROMETER -> Triple(
                        1013.2f + sin(sensorPhase * 0.2f) * 1.1f + (random.nextFloat() - 0.5f) * 0.08f,
                        0f,
                        0f
                    )
                    SensorType.GRAVITY -> Triple(
                        sin(sensorPhase * 0.9f) * 1.1f,
                        cos(sensorPhase * 0.7f) * 0.9f,
                        9.72f
                    )
                    SensorType.STEP_COUNTER -> Triple(stepAccumulator, 0f, 0f)
                }

                val updated = s.copy(x = nx, y = ny, z = nz)
                val mag = magnitudeOf(updated)
                val histPoint = when (s.type) {
                    SensorType.LIGHT -> (nx / 1000f * 100f).coerceIn(4f, 100f)
                    SensorType.BAROMETER -> ((nx - 995f) / 35f * 100f).coerceIn(10f, 95f)
                    SensorType.PROXIMITY -> if (nx < 2f) 90f else 18f
                    SensorType.STEP_COUNTER -> ((nx % 100f)).coerceIn(8f, 96f)
                    else -> (mag * 6.2f).coerceIn(6f, 98f)
                }
                val newHistory = (s.history + histPoint).takeLast(24)
                updated.copy(
                    minMagnitude = minOf(s.minMagnitude, mag),
                    maxMagnitude = maxOf(s.maxMagnitude, mag),
                    history = newHistory
                )
            }
        }
    }

    private fun magnitudeOf(s: SensorReading): Float = if (s.hasThreeAxes) {
        sqrt(s.x * s.x + s.y * s.y + s.z * s.z)
    } else {
        s.x
    }

    private fun buildInitialSensors(): List<SensorReading> = listOf(
        SensorReading(
            id = "sensor_accel",
            type = SensorType.ACCELEROMETER,
            name = "Accelerometer",
            vendor = "Bosch BMI-320 6-Axis",
            unit = "m/s²",
            hasThreeAxes = true,
            x = 0.42f,
            y = -0.31f,
            z = 9.79f,
            minMagnitude = 9.65f,
            maxMagnitude = 10.12f,
            history = List(24) { 58f + sin(it * 0.4f) * 8f }
        ),
        SensorReading(
            id = "sensor_gyro",
            type = SensorType.GYROSCOPE,
            name = "Gyroscope",
            vendor = "Bosch BMI-320 Gyro",
            unit = "rad/s",
            hasThreeAxes = true,
            x = 0.02f,
            y = -0.01f,
            z = 0.03f,
            minMagnitude = 0.01f,
            maxMagnitude = 0.14f,
            history = List(24) { 18f + cos(it * 0.5f) * 10f }
        ),
        SensorReading(
            id = "sensor_mag",
            type = SensorType.MAGNETOMETER,
            name = "Magnetometer",
            vendor = "AKM AK09918C 3-Axis",
            unit = "µT",
            hasThreeAxes = true,
            x = 24.4f,
            y = -28.1f,
            z = -41.2f,
            minMagnitude = 49.0f,
            maxMagnitude = 58.2f,
            history = List(24) { 52f + sin(it * 0.3f) * 11f }
        ),
        SensorReading(
            id = "sensor_light",
            type = SensorType.LIGHT,
            name = "Ambient Light",
            vendor = "AMS TCS3720 ALS",
            unit = "lx",
            hasThreeAxes = false,
            x = 420f,
            y = 0f,
            z = 0f,
            minMagnitude = 180f,
            maxMagnitude = 640f,
            history = List(24) { 42f + cos(it * 0.35f) * 16f }
        ),
        SensorReading(
            id = "sensor_prox",
            type = SensorType.PROXIMITY,
            name = "Proximity",
            vendor = "AMS Optical IR",
            unit = "cm",
            hasThreeAxes = false,
            x = 5f,
            y = 0f,
            z = 0f,
            minMagnitude = 0f,
            maxMagnitude = 5f,
            history = List(24) { if (it in 10..12) 88f else 18f }
        ),
        SensorReading(
            id = "sensor_baro",
            type = SensorType.BAROMETER,
            name = "Barometer",
            vendor = "STMicro LPS22DF",
            unit = "hPa",
            hasThreeAxes = false,
            x = 1013.2f,
            y = 0f,
            z = 0f,
            minMagnitude = 1011.8f,
            maxMagnitude = 1014.6f,
            history = List(24) { 54f + sin(it * 0.25f) * 6f }
        ),
        SensorReading(
            id = "sensor_grav",
            type = SensorType.GRAVITY,
            name = "Gravity Vector",
            vendor = "AOSP Fused Sensor",
            unit = "m/s²",
            hasThreeAxes = true,
            x = 0.24f,
            y = -0.18f,
            z = 9.78f,
            minMagnitude = 9.75f,
            maxMagnitude = 9.83f,
            history = List(24) { 60f + sin(it * 0.3f) * 4f }
        ),
        SensorReading(
            id = "sensor_step",
            type = SensorType.STEP_COUNTER,
            name = "Step Counter",
            vendor = "Low-Power Motion Hub",
            unit = "steps",
            hasThreeAxes = false,
            x = 6428f,
            y = 0f,
            z = 0f,
            minMagnitude = 6410f,
            maxMagnitude = 6428f,
            history = List(24) { 28f + it * 2.2f }
        )
    )

    private fun buildDeviceSpecs(): Map<DeviceInfoTab, List<DeviceSpecItem>> = mapOf(
        DeviceInfoTab.SOC to listOf(
            DeviceSpecItem("soc_model", "SoC Model", "RB-8400G Reference"),
            DeviceSpecItem("soc_process", "Fabrication", "4nm FinFET EUV"),
            DeviceSpecItem("soc_arch", "Architecture", "ARMv9-A (64-bit)"),
            DeviceSpecItem("soc_npu", "Neural Engine", "45 TOPS Tensor NPU"),
            DeviceSpecItem("soc_isp", "Image Signal", "Dual 18-bit HDR ISP"),
            DeviceSpecItem("soc_modem", "Baseband", "5G Multi-Band Sub-6 / mmW")
        ),
        DeviceInfoTab.CPU to listOf(
            DeviceSpecItem("cpu_clusters", "Core Topology", "1× 3.10 GHz + 3× 2.60 GHz + 4× 1.95 GHz"),
            DeviceSpecItem("cpu_abi", "Supported ABIs", "arm64-v8a"),
            DeviceSpecItem("cpu_gov", "Scaling Governor", "schedutil (EAS)"),
            DeviceSpecItem("cpu_l2", "L2 Cache", "4 MB per cluster"),
            DeviceSpecItem("cpu_l3", "Shared L3 Cache", "12 MB System SLC"),
            DeviceSpecItem("cpu_isa", "Vector Extensions", "NEON / SVE2 / DotProd")
        ),
        DeviceInfoTab.GPU to listOf(
            DeviceSpecItem("gpu_name", "GPU Renderer", "Adreno-class 750 Reference"),
            DeviceSpecItem("gpu_api", "Graphics APIs", "Vulkan 1.3 · OpenGL ES 3.2"),
            DeviceSpecItem("gpu_clk", "Peak Clock", "980 MHz"),
            DeviceSpecItem("gpu_alu", "Shader ALUs", "1536 Unified Cores"),
            DeviceSpecItem("gpu_rt", "Ray Tracing", "Hardware Ray Query (VK_KHR)")
        ),
        DeviceInfoTab.MEMORY to listOf(
            DeviceSpecItem("mem_ram", "Physical RAM", "12,288 MB (12 GB)"),
            DeviceSpecItem("mem_type", "DRAM Standard", "LPDDR5X-8533 Quad-Channel"),
            DeviceSpecItem("mem_bw", "Peak Bandwidth", "68.2 GB/s"),
            DeviceSpecItem("mem_zram", "zRAM Swap", "4,096 MB (LZ4)"),
            DeviceSpecItem("mem_ufs", "Flash Storage", "256 GB UFS 4.0")
        ),
        DeviceInfoTab.SCREEN to listOf(
            DeviceSpecItem("scr_res", "Resolution", "2400 × 1080 px"),
            DeviceSpecItem("scr_dpi", "Pixel Density", "440 dpi (xxhdpi)"),
            DeviceSpecItem("scr_hz", "Refresh Rate", "1–120 Hz Adaptive LTPO"),
            DeviceSpecItem("scr_hdr", "HDR Formats", "HDR10+ · HLG · Dolby Vision"),
            DeviceSpecItem("scr_gamut", "Color Gamut", "100% DCI-P3 / sRGB")
        ),
        DeviceInfoTab.BATTERY to listOf(
            DeviceSpecItem("bat_cap", "Design Capacity", "5,000 mAh"),
            DeviceSpecItem("bat_est", "Estimated Actual", "4,790 mAh (96% Health)"),
            DeviceSpecItem("bat_chem", "Chemistry", "Li-Ion Polymer Dual-Cell"),
            DeviceSpecItem("bat_chg", "Fast Charge", "65 W USB-PD PPS / 15 W Qi2"),
            DeviceSpecItem("bat_volt", "Nominal Voltage", "3.88 V")
        ),
        DeviceInfoTab.SYSTEM to listOf(
            DeviceSpecItem("sys_os", "Android Release", "Android 15 (API 35)"),
            DeviceSpecItem("sys_patch", "Security Patch", "November 5, 2026"),
            DeviceSpecItem("sys_build", "Build Fingerprint", "rubidium/rb_ref/35:user/release"),
            DeviceSpecItem("sys_treble", "Project Treble", "Enabled · Dynamic Partitions"),
            DeviceSpecItem("sys_selinux", "SELinux Mode", "Enforcing")
        ),
        DeviceInfoTab.KERNEL to listOf(
            DeviceSpecItem("ker_ver", "Kernel Release", "6.1.99-android15-g37rb"),
            DeviceSpecItem("ker_arch", "Machine", "aarch64 SMP PREEMPT"),
            DeviceSpecItem("ker_cc", "Compiler", "Android Clang 18.0.1"),
            DeviceSpecItem("ker_sched", "Scheduler", "EEVDF + Energy-Aware"),
            DeviceSpecItem("ker_uptime", "System Uptime", "19h 14m")
        ),
        DeviceInfoTab.NETWORK to listOf(
            DeviceSpecItem("net_wifi", "Wi-Fi Radio", "Wi-Fi 6E (802.11ax 160 MHz)"),
            DeviceSpecItem("net_link", "Link Rate", "1,200 Mbps (6 GHz Band)"),
            DeviceSpecItem("net_cell", "Cellular Modem", "5G NR Dual-SIM (eSIM + pSIM)"),
            DeviceSpecItem("net_bt", "Bluetooth", "5.4 LE Audio / aptX Lossless"),
            DeviceSpecItem("net_nfc", "NFC / UWB", "NFC-A/B/F · UWB Ranging Ready")
        )
    )
}
