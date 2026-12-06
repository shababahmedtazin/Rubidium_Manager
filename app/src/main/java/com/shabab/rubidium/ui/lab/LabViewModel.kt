package com.shabab.rubidium.ui.lab

import android.net.Uri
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
import com.shabab.rubidium.data.real.report.GeneratedReport
import com.shabab.rubidium.data.real.report.ReportHistoryEntry
import com.shabab.rubidium.data.real.report.ReportModel
import com.shabab.rubidium.data.real.report.ReportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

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
    private val imeiStore: ImeiStore? = null,
    // W10.6 — the Settings monitoring interval is the module's initial
    // rate; the per-module picker (setSamplingRate) can still override
    // it for that screen.
    initialRate: LabSamplingRate = LabSamplingRate.S_1
) : ViewModel() {

    private val _samplingRate = MutableStateFlow(initialRate)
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
        private val imeiStore: ImeiStore? = null,
        private val initialRate: LabSamplingRate = LabSamplingRate.S_1
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LabModuleViewModel(moduleId, labRepository, imeiStore, initialRate) as T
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
    val showPreviewSheet: Boolean = false,
    val generation: ReportGeneration = ReportGeneration.Idle,
    val preview: ReportPreview? = null,
    val history: List<ReportHistoryEntry> = emptyList(),
    /** File produced for Share/Save, waiting for the CreateDocument result (Save flow). */
    val pendingSave: GeneratedReport? = null
)

/** Generation progress for the (potentially all-19-modules) report build. */
sealed interface ReportGeneration {
    data object Idle : ReportGeneration
    data class Working(val progress: Float) : ReportGeneration
    data object Done : ReportGeneration
    data class Failed(val message: String) : ReportGeneration
}

/** What the Preview Sheet shows for the selected format. */
sealed interface ReportPreview {
    data class Text(val content: String, val format: LabReportFormat) : ReportPreview
    data class Html(val content: String) : ReportPreview
    data class Pdf(val file: File, val pageCount: Int) : ReportPreview
}

class ReportBuilderViewModel(
    private val preselectedIds: List<String>,
    private val labRepository: LabRepository,
    private val reportRepository: ReportRepository
) : ViewModel() {

    private var initializedSelection = false
    private val selectedIdsFlow = MutableStateFlow(preselectedIds.toSet())
    private val formatFlow = MutableStateFlow(LabReportFormat.TEXT)
    private val includeSensitiveFlow = MutableStateFlow(false)
    private val showPreviewFlow = MutableStateFlow(false)
    private val generationFlow = MutableStateFlow<ReportGeneration>(ReportGeneration.Idle)
    private val previewFlow = MutableStateFlow<ReportPreview?>(null)
    private val pendingSaveFlow = MutableStateFlow<GeneratedReport?>(null)

    /** Last built model + the (selection, format, sensitive) key it was built for. */
    private var lastModel: ReportModel? = null
    private var lastModelKey: Triple<Set<String>, LabReportFormat, Boolean>? = null
    private var generationJob: Job? = null

    val uiState: StateFlow<ReportBuilderUiState> = combine(
        labRepository.observeHubModules(),
        selectedIdsFlow,
        formatFlow,
        includeSensitiveFlow,
        showPreviewFlow,
        generationFlow,
        previewFlow,
        reportRepository.observeHistory(),
        pendingSaveFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val modulesState = values[0] as ResourceState<List<LabModuleSpec>>
        val selected = values[1] as Set<String>
        val format = values[2] as LabReportFormat
        val sensitive = values[3] as Boolean
        val showPreview = values[4] as Boolean
        val generation = values[5] as ReportGeneration
        val preview = values[6] as ReportPreview?
        val history = values[7] as List<ReportHistoryEntry>
        val pendingSave = values[8] as GeneratedReport?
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
            showPreviewSheet = showPreview,
            generation = generation,
            preview = preview,
            history = history,
            pendingSave = pendingSave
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
        if (!show) previewFlow.value = null
    }

    /**
     * Builds (or reuses) the model for the current selection, in hub
     * order. Reused only when selection + format + sensitive switch
     * are unchanged since the last build.
     */
    private suspend fun ensureModel(): ReportModel {
        val modules = (uiState.value.modulesState as? ResourceState.Success)?.data.orEmpty()
        val orderedIds = modules.map { it.id }.filter { it in selectedIdsFlow.value }
        val key = Triple(orderedIds.toSet(), formatFlow.value, includeSensitiveFlow.value)
        val cached = lastModel
        if (cached != null && lastModelKey == key) return cached
        val model = reportRepository.buildModel(
            moduleIds = orderedIds,
            includeSensitive = includeSensitiveFlow.value,
            onProgress = { progress ->
                generationFlow.value = ReportGeneration.Working(progress)
            }
        )
        lastModel = model
        lastModelKey = key
        return model
    }

    private fun launchGeneration(block: suspend () -> Unit) {
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            generationFlow.value = ReportGeneration.Working(0f)
            try {
                block()
                generationFlow.value = ReportGeneration.Done
            } catch (e: CancellationException) {
                generationFlow.value = ReportGeneration.Idle
                throw e
            } catch (e: Exception) {
                generationFlow.value = ReportGeneration.Failed(
                    e.message ?: "Report generation failed"
                )
            }
        }
    }

    fun cancelGeneration() {
        generationJob?.cancel()
        generationFlow.value = ReportGeneration.Idle
    }

    /** Preview Sheet content for the selected format (PDF renders a real file). */
    fun generatePreview() {
        launchGeneration {
            val model = ensureModel()
            previewFlow.value = when (formatFlow.value) {
                LabReportFormat.TEXT, LabReportFormat.JSON ->
                    ReportPreview.Text(reportRepository.renderText(model, formatFlow.value), formatFlow.value)
                LabReportFormat.HTML ->
                    ReportPreview.Html(reportRepository.renderText(model, formatFlow.value))
                LabReportFormat.PDF -> {
                    val file = reportRepository.writeFile(model, LabReportFormat.PDF)
                    ReportPreview.Pdf(file.file, file.pageCount ?: 0)
                }
            }
            showPreviewFlow.value = true
        }
    }

    /** Copy: text/JSON as themselves; HTML/PDF copy the text rendering. */
    fun copyReport(onResult: (String, Boolean) -> Unit) {
        launchGeneration {
            val model = ensureModel()
            val text = reportRepository.renderText(model, formatFlow.value)
            onResult(text, includeSensitiveFlow.value)
        }
    }

    /** Share: writes the real file, records history, hands the FileProvider URI to the screen. */
    fun shareReport(onResult: (Uri, String) -> Unit) {
        launchGeneration {
            val model = ensureModel()
            val generated = reportRepository.writeFile(model, formatFlow.value)
            reportRepository.recordHistory(generated, model)
            onResult(reportRepository.shareUri(generated.file), formatFlow.value.mimeType)
        }
    }

    /** Save step 1: writes the file and arms the CreateDocument launcher (screen launches it). */
    fun requestSave(onReady: (String) -> Unit) {
        launchGeneration {
            val model = ensureModel()
            val generated = reportRepository.writeFile(model, formatFlow.value)
            pendingSaveFlow.value = generated
            onReady(formatFlow.value.mimeType)
        }
    }

    /** Save step 2: the CreateDocument URI came back — copy the file there and record history. */
    fun completeSave(uri: Uri, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val pending = pendingSaveFlow.value
            pendingSaveFlow.value = null
            if (pending == null) {
                onDone("Nothing to save — generate the report first")
                return@launch
            }
            runCatching {
                val bytes = reportRepository.saveToUri(pending.file, uri)
                val model = lastModel
                if (model != null) reportRepository.recordHistory(pending, model)
                onDone("Saved ${formatFlow.value.label} report (${bytes} bytes)")
            }.onFailure { e ->
                onDone("Save failed: ${e.message ?: "could not write file"}")
            }
        }
    }

    fun deleteHistory(entry: ReportHistoryEntry) {
        viewModelScope.launch {
            runCatching { reportRepository.deleteHistory(entry) }
        }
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
        private val labRepository: LabRepository,
        private val reportRepository: ReportRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReportBuilderViewModel(preselectedIds, labRepository, reportRepository) as T
        }
    }
}
