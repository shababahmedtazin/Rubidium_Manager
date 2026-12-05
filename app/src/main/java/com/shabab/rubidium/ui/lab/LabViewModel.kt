package com.shabab.rubidium.ui.lab

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuTimeInStateTelemetry
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.LabGroup
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.LabSpecSearchHit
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
import com.shabab.rubidium.data.model.TimeInStateBaseline
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LabHubUiState(
    val modulesState: ResourceState<List<LabModuleSpec>> = ResourceState.Loading,
    val query: String = "",
    val recentSearches: List<String> = emptyList(),
    val overviewModule: LabModuleSpec? = null,
    val pinnedModules: List<LabModuleSpec> = emptyList(),
    val groupedModules: Map<LabGroup, List<LabModuleSpec>> = emptyMap(),
    val searchHits: List<LabSpecSearchHit> = emptyList(),
    val longPressedModule: LabModuleSpec? = null
)

class LabHubViewModel(
    private val labRepository: LabRepository
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val longPressedIdFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LabHubUiState> = combine(
        labRepository.observeHubModules(),
        labRepository.observeRecentSearches(),
        queryFlow,
        longPressedIdFlow
    ) { modulesState, recents, query, longPressId ->
        val modules = (modulesState as? ResourceState.Success)?.data.orEmpty()
        val overview = modules.firstOrNull { it.id == "overview" }
        val pinned = modules.filter { it.isPinned }
        val grouped = LabGroup.entries
            .sortedBy { it.sortOrder }
            .associateWith { grp -> modules.filter { it.group == grp && it.id != "overview" } }
            .filterValues { it.isNotEmpty() }
        val hits = if (query.isNotBlank()) {
            labRepository.searchModulesAndSpecs(modules, query)
        } else {
            emptyList()
        }
        val longPressed = longPressId?.let { id -> modules.firstOrNull { it.id == id } }

        LabHubUiState(
            modulesState = modulesState,
            query = query,
            recentSearches = recents,
            overviewModule = overview,
            pinnedModules = pinned,
            groupedModules = grouped,
            searchHits = hits,
            longPressedModule = longPressed
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LabHubUiState()
    )

    fun onQueryChange(next: String) {
        queryFlow.value = next
    }

    fun submitSearch(raw: String) {
        viewModelScope.launch {
            labRepository.recordSearch(raw)
        }
    }

    fun openLongPressMenu(module: LabModuleSpec) {
        longPressedIdFlow.value = module.id
    }

    fun dismissLongPressMenu() {
        longPressedIdFlow.value = null
    }

    fun togglePin(moduleId: String) {
        viewModelScope.launch {
            labRepository.togglePin(moduleId)
        }
    }

    fun buildModuleSummaryText(module: LabModuleSpec): String =
        labRepository.buildModuleSummaryText(module, includeSensitive = false)

    fun retry() {
        viewModelScope.launch {
            labRepository.retryHub()
        }
    }

    class Factory(
        private val labRepository: LabRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LabHubViewModel(labRepository) as T
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LabModuleViewModel(
    val moduleId: String,
    private val labRepository: LabRepository,
    private val imeiStore: ImeiStore? = null
) : ViewModel() {

    private val _samplingRate = MutableStateFlow(LabSamplingRate.S_1)
    val samplingRate: StateFlow<LabSamplingRate> = _samplingRate.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _useFahrenheit = MutableStateFlow(false)
    val useFahrenheit: StateFlow<Boolean> = _useFahrenheit.asStateFlow()

    private val _gnssLiveActive = MutableStateFlow(true)
    val gnssLiveActive: StateFlow<Boolean> = _gnssLiveActive.asStateFlow()

    val imeiDataState: StateFlow<ImeiData> =
        (imeiStore?.imeiFlow ?: flowOf(ImeiData()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = ImeiData()
            )

    val moduleState: StateFlow<ResourceState<LabModuleSpec>> =
        labRepository.observeModule(moduleId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = ResourceState.Loading
            )

    val overviewState: StateFlow<ResourceState<HardwareOverviewTelemetry>> =
        if (moduleId == "overview") {
            labRepository.observeHardwareOverviewTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val socState: StateFlow<ResourceState<SocTelemetry>> =
        if (moduleId == "soc") {
            combine(_samplingRate, _isPaused) { rate, paused -> rate to paused }
                .flatMapLatest { (rate, paused) ->
                    labRepository.observeSocTelemetry(rate, paused)
                }
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val memoryState: StateFlow<ResourceState<MemoryTelemetry>> =
        if (moduleId == "memory") {
            combine(_samplingRate, _isPaused) { rate, paused -> rate to paused }
                .flatMapLatest { (rate, paused) ->
                    labRepository.observeMemoryTelemetry(rate, paused)
                }
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val thermalState: StateFlow<ResourceState<ThermalTelemetry>> =
        if (moduleId == "thermal") {
            combine(_samplingRate, _isPaused) { rate, paused -> rate to paused }
                .flatMapLatest { (rate, paused) ->
                    labRepository.observeThermalTelemetry(rate, paused)
                }
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val screenState: StateFlow<ResourceState<ScreenTelemetry>> =
        if (moduleId == "display") {
            labRepository.observeScreenTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val cameraState: StateFlow<ResourceState<CameraTelemetry>> =
        if (moduleId == "camera") {
            labRepository.observeCameraTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val systemState: StateFlow<ResourceState<SystemModuleTelemetry>> =
        if (moduleId == "os_build") {
            labRepository.observeSystemTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val storageMountsState: StateFlow<ResourceState<StorageMountsTelemetry>> =
        if (moduleId == "storage") {
            labRepository.observeStorageMountsTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val codecsDrmState: StateFlow<ResourceState<CodecsDrmTelemetry>> =
        if (moduleId == "drm") {
            labRepository.observeCodecsDrmTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val componentsState: StateFlow<ResourceState<ComponentsTelemetry>> =
        if (moduleId == "components") {
            labRepository.observeComponentsTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val wifiState: StateFlow<ResourceState<WifiTelemetry>> =
        if (moduleId == "wifi") {
            combine(_samplingRate, _isPaused) { rate, paused -> rate to paused }
                .flatMapLatest { (rate, paused) ->
                    labRepository.observeWifiTelemetry(rate, paused)
                }
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val bluetoothState: StateFlow<ResourceState<BluetoothTelemetry>> =
        if (moduleId == "bluetooth") {
            labRepository.observeBluetoothTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val networkSimState: StateFlow<ResourceState<NetworkSimTelemetry>> =
        if (moduleId == "cellular" || moduleId == "nfc_uwb") {
            combine(_samplingRate, _isPaused) { rate, paused -> rate to paused }
                .flatMapLatest { (rate, paused) ->
                    labRepository.observeNetworkSimTelemetry(rate, paused)
                }
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val gnssState: StateFlow<ResourceState<GnssTelemetry>> =
        if (moduleId == "gnss") {
            combine(_samplingRate, _gnssLiveActive) { rate, live -> rate to live }
                .flatMapLatest { (rate, live) ->
                    labRepository.observeGnssTelemetry(rate, live)
                }
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val usbState: StateFlow<ResourceState<UsbTelemetry>> =
        if (moduleId == "haptics_usb" || moduleId == "usb") {
            labRepository.observeUsbTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val sensorsState: StateFlow<ResourceState<SensorsModuleTelemetry>> =
        if (moduleId == "sensors") {
            combine(_samplingRate, _isPaused) { rate, paused -> rate to paused }
                .flatMapLatest { (rate, paused) ->
                    labRepository.observeSensorsTelemetry(rate, held = paused)
                }
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    val inputState: StateFlow<ResourceState<InputModuleTelemetry>> =
        if (moduleId == "input") {
            labRepository.observeInputTelemetry()
        } else {
            flowOf(ResourceState.Loading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ResourceState.Loading
        )

    fun setSamplingRate(rate: LabSamplingRate) {
        _samplingRate.value = rate
    }

    fun togglePaused() {
        _isPaused.value = !_isPaused.value
    }

    fun setPaused(paused: Boolean) {
        _isPaused.value = paused
    }

    fun setUseFahrenheit(fahrenheit: Boolean) {
        _useFahrenheit.value = fahrenheit
    }

    fun selectClusterGovernor(cluster: CpuClusterKind, governor: String) {
        viewModelScope.launch {
            labRepository.setClusterGovernor(cluster, governor)
        }
    }

    fun grantWifiPermission() {
        viewModelScope.launch {
            labRepository.grantWifiPermission()
        }
    }

    fun triggerWifiScan() {
        viewModelScope.launch {
            labRepository.triggerWifiScan()
        }
    }

    fun grantBluetoothPermission() {
        viewModelScope.launch {
            labRepository.grantBluetoothPermission()
        }
    }

    fun triggerBluetoothScan() {
        viewModelScope.launch {
            labRepository.triggerBluetoothScan()
        }
    }

    fun refreshCellInfo() {
        viewModelScope.launch {
            labRepository.refreshCellInfo()
        }
    }

    fun toggleGnssLive() {
        _gnssLiveActive.value = !_gnssLiveActive.value
    }

    fun grantGnssPermission() {
        viewModelScope.launch {
            labRepository.grantGnssPermission()
        }
    }

    fun setUsbPortMode(mode: UsbPortMode) {
        viewModelScope.launch {
            labRepository.setUsbPortMode(mode)
        }
    }

    fun grantUsbPeripheralAccess(peripheralId: String) {
        viewModelScope.launch {
            labRepository.grantUsbPeripheralAccess(peripheralId)
        }
    }

    fun grantActivityRecognitionPermission() {
        viewModelScope.launch {
            labRepository.grantActivityRecognitionPermission()
        }
    }

    fun isSensorTestSupported(sensorOrTestId: String): Boolean =
        labRepository.isSensorTestSupported(sensorOrTestId)

    fun recordSensorTestResult(
        sensorOrTestId: String,
        status: TestStatus,
        note: String? = null,
        measuredValues: Map<String, String> = emptyMap()
    ) {
        viewModelScope.launch {
            labRepository.recordSensorTestResult(sensorOrTestId, status, note, measuredValues)
        }
    }

    fun runSensorTest(sensorId: String) {
        viewModelScope.launch {
            labRepository.runSensorTest(sensorId)
        }
    }

    fun runAllSensorTests() {
        viewModelScope.launch {
            labRepository.runAllSensorTests()
        }
    }

    fun resetSensorHistory(sensorId: String) {
        viewModelScope.launch {
            labRepository.resetSensorHistory(sensorId)
        }
    }

    fun buildSectionText(module: LabModuleSpec): String =
        labRepository.buildModuleSummaryText(module, includeSensitive = false)

    fun retry() {
        viewModelScope.launch {
            labRepository.retryHub()
        }
    }

    class Factory(
        private val moduleId: String,
        private val labRepository: LabRepository,
        private val imeiStore: ImeiStore? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LabModuleViewModel(moduleId, labRepository, imeiStore) as T
        }
    }
}

enum class CpuMonitorSortMode(val label: String) {
    CORE("Core"),
    CLOCK("Clock"),
    LOAD("Load")
}

enum class CpuTimeInStateSortMode(val label: String) {
    FREQUENCY("Frequency"),
    TIME("Time")
}

@OptIn(ExperimentalCoroutinesApi::class)
class CpuMonitorViewModel(
    private val labRepository: LabRepository
) : ViewModel() {

    private val _samplingRate = MutableStateFlow(LabSamplingRate.S_1)
    val samplingRate: StateFlow<LabSamplingRate> = _samplingRate.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _selectedCores = MutableStateFlow((0..7).toSet())
    val selectedCores: StateFlow<Set<Int>> = _selectedCores.asStateFlow()

    private val _sortMode = MutableStateFlow(CpuMonitorSortMode.CORE)
    val sortMode: StateFlow<CpuMonitorSortMode> = _sortMode.asStateFlow()

    val socState: StateFlow<ResourceState<SocTelemetry>> =
        combine(_samplingRate, _isPaused) { rate, paused -> rate to paused }
            .flatMapLatest { (rate, paused) ->
                labRepository.observeSocTelemetry(rate, paused)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = ResourceState.Loading
            )

    fun setSamplingRate(rate: LabSamplingRate) {
        _samplingRate.value = rate
    }

    fun togglePaused() {
        _isPaused.value = !_isPaused.value
    }

    fun setSortMode(mode: CpuMonitorSortMode) {
        _sortMode.value = mode
    }

    fun toggleCore(index: Int) {
        val next = _selectedCores.value.toMutableSet()
        if (!next.add(index)) {
            if (next.isNotEmpty()) {
                next.remove(index)
            }
        }
        _selectedCores.value = next
    }

    fun selectAllCores() {
        _selectedCores.value = (0..7).toSet()
    }

    fun selectPrimeAndPerfOnly() {
        _selectedCores.value = setOf(0, 1, 2, 3)
    }

    class Factory(
        private val labRepository: LabRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CpuMonitorViewModel(labRepository) as T
        }
    }
}

class CpuTimeInStateViewModel(
    private val labRepository: LabRepository
) : ViewModel() {

    private val _selectedCluster = MutableStateFlow(CpuClusterKind.EFFICIENCY)
    val selectedCluster: StateFlow<CpuClusterKind> = _selectedCluster.asStateFlow()

    private val _selectedBaseline = MutableStateFlow(TimeInStateBaseline.SINCE_BOOT)
    val selectedBaseline: StateFlow<TimeInStateBaseline> = _selectedBaseline.asStateFlow()

    private val _sortMode = MutableStateFlow(CpuTimeInStateSortMode.FREQUENCY)
    val sortMode: StateFlow<CpuTimeInStateSortMode> = _sortMode.asStateFlow()

    val tisState: StateFlow<ResourceState<CpuTimeInStateTelemetry>> =
        labRepository.observeCpuTimeInState()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = ResourceState.Loading
            )

    fun selectCluster(cluster: CpuClusterKind) {
        _selectedCluster.value = cluster
    }

    fun selectBaseline(baseline: TimeInStateBaseline) {
        _selectedBaseline.value = baseline
    }

    fun setSortMode(mode: CpuTimeInStateSortMode) {
        _sortMode.value = mode
    }

    fun resetBaseline() {
        viewModelScope.launch {
            labRepository.resetCpuTimeInStateBaseline()
        }
    }

    class Factory(
        private val labRepository: LabRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CpuTimeInStateViewModel(labRepository) as T
        }
    }
}

data class ReportBuilderUiState(
    val modulesState: ResourceState<List<LabModuleSpec>> = ResourceState.Loading,
    val selectedIds: Set<String> = emptySet(),
    val format: LabReportFormat = LabReportFormat.TEXT,
    val includeSensitive: Boolean = false,
    val showPreviewSheet: Boolean = false
)

class ReportBuilderViewModel(
    private val preselectedIds: List<String>,
    private val labRepository: LabRepository
) : ViewModel() {

    private var initializedSelection = false
    private val selectedIdsFlow = MutableStateFlow(preselectedIds.toSet())
    private val formatFlow = MutableStateFlow(LabReportFormat.TEXT)
    private val includeSensitiveFlow = MutableStateFlow(false)
    private val showPreviewFlow = MutableStateFlow(false)

    val uiState: StateFlow<ReportBuilderUiState> = combine(
        labRepository.observeHubModules(),
        selectedIdsFlow,
        formatFlow,
        includeSensitiveFlow,
        showPreviewFlow
    ) { modulesState, selected, format, sensitive, showPreview ->
        val modules = (modulesState as? ResourceState.Success)?.data.orEmpty()
        if (!initializedSelection && modules.isNotEmpty()) {
            initializedSelection = true
            val initial = if (preselectedIds.isNotEmpty()) {
                preselectedIds.toSet().intersect(modules.map { it.id }.toSet())
            } else {
                modules.map { it.id }.toSet()
            }
            if (selectedIdsFlow.value != initial) {
                selectedIdsFlow.value = initial
            }
        }
        ReportBuilderUiState(
            modulesState = modulesState,
            selectedIds = selected,
            format = format,
            includeSensitive = sensitive,
            showPreviewSheet = showPreview
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ReportBuilderUiState(selectedIds = preselectedIds.toSet())
    )

    fun toggleModule(moduleId: String) {
        val next = selectedIdsFlow.value.toMutableSet()
        if (!next.add(moduleId)) next.remove(moduleId)
        selectedIdsFlow.value = next
    }

    fun toggleSelectAll(allModuleIds: List<String>) {
        val allSet = allModuleIds.toSet()
        selectedIdsFlow.value = if (selectedIdsFlow.value.containsAll(allSet) && allSet.isNotEmpty()) {
            emptySet()
        } else {
            allSet
        }
    }

    fun setFormat(format: LabReportFormat) {
        formatFlow.value = format
    }

    fun setIncludeSensitive(include: Boolean) {
        includeSensitiveFlow.value = include
    }

    fun setShowPreview(show: Boolean) {
        showPreviewFlow.value = show
    }

    fun buildReport(modules: List<LabModuleSpec>): String =
        labRepository.generateReport(
            modules = modules,
            selectedIds = selectedIdsFlow.value,
            format = formatFlow.value,
            includeSensitive = includeSensitiveFlow.value
        )

    fun retry() {
        viewModelScope.launch {
            labRepository.retryHub()
        }
    }

    class Factory(
        private val preselectedIds: List<String>,
        private val labRepository: LabRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReportBuilderViewModel(preselectedIds, labRepository) as T
        }
    }
}
