package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuTimeInStateTelemetry
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.LabSpecSearchHit
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import kotlinx.coroutines.flow.Flow

interface LabRepository {
    fun observeHubModules(): Flow<ResourceState<List<LabModuleSpec>>>
    fun observeModule(moduleId: String): Flow<ResourceState<LabModuleSpec>>
    fun observeHardwareOverviewTelemetry(): Flow<ResourceState<HardwareOverviewTelemetry>>
    fun observeSocTelemetry(samplingRate: LabSamplingRate, paused: Boolean): Flow<ResourceState<SocTelemetry>>
    fun observeCpuTimeInState(): Flow<ResourceState<CpuTimeInStateTelemetry>>
    fun observeMemoryTelemetry(samplingRate: LabSamplingRate, paused: Boolean): Flow<ResourceState<MemoryTelemetry>>
    fun observeThermalTelemetry(samplingRate: LabSamplingRate, paused: Boolean): Flow<ResourceState<ThermalTelemetry>>
    fun observeScreenTelemetry(): Flow<ResourceState<ScreenTelemetry>>
    fun observeCameraTelemetry(): Flow<ResourceState<CameraTelemetry>>
    fun observeSystemTelemetry(): Flow<ResourceState<SystemModuleTelemetry>>
    fun observeStorageMountsTelemetry(): Flow<ResourceState<StorageMountsTelemetry>>
    fun observeCodecsDrmTelemetry(): Flow<ResourceState<CodecsDrmTelemetry>>
    fun observeComponentsTelemetry(): Flow<ResourceState<ComponentsTelemetry>>
    fun observeWifiTelemetry(
        samplingRate: LabSamplingRate = LabSamplingRate.S_1,
        paused: Boolean = false
    ): Flow<ResourceState<WifiTelemetry>>
    fun observeBluetoothTelemetry(): Flow<ResourceState<BluetoothTelemetry>>
    fun observeNetworkSimTelemetry(
        samplingRate: LabSamplingRate = LabSamplingRate.S_1,
        paused: Boolean = false
    ): Flow<ResourceState<NetworkSimTelemetry>>
    fun observeGnssTelemetry(samplingRate: LabSamplingRate, liveActive: Boolean): Flow<ResourceState<GnssTelemetry>>
    fun observeUsbTelemetry(): Flow<ResourceState<UsbTelemetry>>
    fun observeSensorsTelemetry(samplingRate: LabSamplingRate, held: Boolean): Flow<ResourceState<SensorsModuleTelemetry>>
    fun observeInputTelemetry(): Flow<ResourceState<InputModuleTelemetry>>
    fun observePinnedIds(): Flow<Set<String>>
    fun observeRecentSearches(): Flow<List<String>>

    suspend fun togglePin(moduleId: String)
    suspend fun setPinned(moduleId: String, pinned: Boolean)
    suspend fun setClusterGovernor(cluster: CpuClusterKind, governor: String)
    suspend fun resetCpuTimeInStateBaseline()
    suspend fun grantWifiPermission()
    suspend fun triggerWifiScan()
    suspend fun grantBluetoothPermission()
    suspend fun triggerBluetoothScan()
    suspend fun refreshCellInfo()
    suspend fun grantGnssPermission()
    suspend fun setUsbPortMode(mode: UsbPortMode)
    suspend fun grantUsbPeripheralAccess(peripheralId: String)
    suspend fun grantActivityRecognitionPermission()
    fun isSensorTestSupported(sensorOrTestId: String): Boolean
    suspend fun recordSensorTestResult(
        sensorOrTestId: String,
        status: TestStatus,
        note: String? = null,
        measuredValues: Map<String, String> = emptyMap()
    )
    suspend fun runSensorTest(sensorId: String): LabTestOutcome
    suspend fun runAllSensorTests(): Map<String, LabTestOutcome>
    suspend fun resetSensorHistory(sensorId: String)
    suspend fun recordSearch(query: String)
    suspend fun retryHub()

    fun searchModulesAndSpecs(
        modules: List<LabModuleSpec>,
        query: String
    ): List<LabSpecSearchHit>

    fun buildModuleSummaryText(
        module: LabModuleSpec,
        includeSensitive: Boolean = false
    ): String

    fun generateReport(
        modules: List<LabModuleSpec>,
        selectedIds: Set<String>,
        format: LabReportFormat,
        includeSensitive: Boolean
    ): String
}
