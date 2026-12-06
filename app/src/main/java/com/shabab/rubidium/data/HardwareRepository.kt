package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.BatteryChargerType
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.DeviceInfoSnapshot
import com.shabab.rubidium.data.model.DisplayCalibration
import com.shabab.rubidium.data.model.DisplayPanelInfo
import com.shabab.rubidium.data.model.DisplayPreset
import com.shabab.rubidium.data.model.SystemBrightnessState
import com.shabab.rubidium.data.model.LabHubSummary
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorRate
import com.shabab.rubidium.data.model.SensorReading
import kotlinx.coroutines.flow.Flow

interface HardwareRepository {
    fun observeLabHubSummary(): Flow<LabHubSummary>
    fun observeDeviceInfo(): Flow<ResourceState<DeviceInfoSnapshot>>
    fun observeBatteryTelemetry(): Flow<ResourceState<BatteryTelemetry>>
    fun observeSensors(rate: SensorRate): Flow<ResourceState<List<SensorReading>>>
    fun observeDisplayPanel(): Flow<DisplayPanelInfo>
    fun observeDisplayCalibration(): Flow<DisplayCalibration>
    fun observeSystemBrightness(): Flow<SystemBrightnessState>

    suspend fun setSystemBrightness(value255: Int): Result<Unit>

    /** Switches Auto/Manual brightness mode. Also needs WRITE_SETTINGS. */
    suspend fun setSystemBrightnessAuto(auto: Boolean): Result<Unit>

    suspend fun setChargingSimulation(charging: Boolean)
    suspend fun setChargerTypeSimulation(chargerType: BatteryChargerType)
    suspend fun resetBatterySessionStats(clearHealthHistory: Boolean = false)
    suspend fun setChargeLimitAlert(percent: Int)
    suspend fun resetSensorMinMax(sensorId: String)
    suspend fun runSensorTest(sensorId: String): Result<Boolean>
    suspend fun runAllSensorTests(): Result<Pair<Int, Int>>

    suspend fun updateDisplayCalibration(transform: (DisplayCalibration) -> DisplayCalibration)
    suspend fun applyDisplayPreset(preset: DisplayPreset)
    suspend fun saveDisplayProfile(name: String): Result<String>
    suspend fun resetDisplayCalibration()

    suspend fun refresh(simulateError: Boolean = false)
}
