package com.shabab.rubidium.ui.perf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.NetworkTransport
import com.shabab.rubidium.data.model.ProcessEntry
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SystemSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class PerfTab(val label: String) {
    CPU("CPU"),
    RAM("RAM"),
    NETWORK("Network"),
    THERMAL("Thermal"),
    PROCESSES("Processes")
}

enum class ProcessSort(val label: String) {
    CPU("CPU"),
    RAM("RAM"),
    NAME("Name")
}

data class PerfUiState(
    val selectedTab: PerfTab = PerfTab.CPU,
    val isPaused: Boolean = false,
    val samplingRate: SamplingRate = SamplingRate.S_1,
    val systemState: ResourceState<SystemSnapshot> = ResourceState.Loading,
    val processQuery: String = "",
    val processSort: ProcessSort = ProcessSort.CPU,
    val inspectedProcess: ProcessEntry? = null
)

sealed interface PerfEvent {
    data class ShowMessage(val message: String) : PerfEvent
}

class PerfViewModel(
    private val systemRepository: SystemRepository,
    initialTab: PerfTab = PerfTab.CPU
) : ViewModel() {

    private val selectedTabFlow = MutableStateFlow(initialTab)
    private val isPausedFlow = MutableStateFlow(false)
    private val samplingRateFlow = MutableStateFlow(SamplingRate.S_1)
    private val processQueryFlow = MutableStateFlow("")
    private val processSortFlow = MutableStateFlow(ProcessSort.CPU)
    private val inspectedProcessFlow = MutableStateFlow<ProcessEntry?>(null)

    private val _events = MutableSharedFlow<PerfEvent>()
    val events: SharedFlow<PerfEvent> = _events.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val systemStreamFlow = combine(
        samplingRateFlow,
        isPausedFlow
    ) { rate, paused -> rate to paused }
        .flatMapLatest { (rate, paused) ->
            systemRepository.observeSystem(rate, paused)
        }

    val uiState: StateFlow<PerfUiState> = combine(
        selectedTabFlow,
        isPausedFlow,
        samplingRateFlow,
        systemStreamFlow,
        processQueryFlow,
        processSortFlow,
        inspectedProcessFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        PerfUiState(
            selectedTab = values[0] as PerfTab,
            isPaused = values[1] as Boolean,
            samplingRate = values[2] as SamplingRate,
            systemState = values[3] as ResourceState<SystemSnapshot>,
            processQuery = values[4] as String,
            processSort = values[5] as ProcessSort,
            inspectedProcess = values[6] as ProcessEntry?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PerfUiState(selectedTab = initialTab)
    )

    fun selectTab(tab: PerfTab) {
        selectedTabFlow.value = tab
    }

    fun setPaused(paused: Boolean) {
        isPausedFlow.value = paused
    }

    fun setSamplingRate(rate: SamplingRate) {
        samplingRateFlow.value = rate
    }

    fun selectGovernor(governor: CpuGovernor) {
        viewModelScope.launch {
            systemRepository.setGovernor(governor)
            _events.emit(PerfEvent.ShowMessage("CPU governor: ${governor.label}"))
        }
    }

    fun selectTransport(transport: NetworkTransport) {
        viewModelScope.launch {
            systemRepository.setNetworkTransport(transport)
            _events.emit(PerfEvent.ShowMessage("Interface: ${transport.label}"))
        }
    }

    fun cycleThermalStatus() {
        viewModelScope.launch {
            systemRepository.cycleThermalOverride()
        }
    }

    fun updateProcessQuery(query: String) {
        processQueryFlow.value = query
    }

    fun selectProcessSort(sort: ProcessSort) {
        processSortFlow.value = sort
    }

    fun inspectProcess(entry: ProcessEntry?) {
        inspectedProcessFlow.value = entry
    }

    fun simulateError() {
        viewModelScope.launch {
            systemRepository.simulateError()
        }
    }

    fun retry() {
        viewModelScope.launch {
            systemRepository.recover()
        }
    }

    class Factory(
        private val systemRepository: SystemRepository,
        private val initialTab: PerfTab
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PerfViewModel(systemRepository, initialTab) as T
        }
    }
}
