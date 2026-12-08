package com.shabab.rubidium.ui.lab.tests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.model.DiagnosticPreset
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestDef
import com.shabab.rubidium.data.model.HardwareTestItemUiState
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.TestStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TestWizardSession(
    val queueIds: List<String>,
    val currentIndex: Int = 0,
    val recordedInRun: List<TestResult> = emptyList(),
    val isFullSuiteRun: Boolean = false,
    val preset: DiagnosticPreset? = null,
    val swipeMode: Boolean = false
) {
    val activeTestId: String? get() = queueIds.getOrNull(currentIndex)
    val activeDef: HardwareTestDef? get() = activeTestId?.let { HardwareTestCatalog.findById(it) }
    val stepNumber: Int get() = currentIndex + 1
    val totalSteps: Int get() = queueIds.size
    val isWizard: Boolean get() = isFullSuiteRun || preset != null || queueIds.size > 1
}

class HardwareTestsViewModel(
    private val labRepository: LabRepository,
    private val testRepository: TestRepository
) : ViewModel() {

    val moduleState: StateFlow<ResourceState<LabModuleSpec>> =
        labRepository.observeModule("tests")
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = ResourceState.Loading
            )

    private val initialSuiteState: HardwareTestSuiteState = HardwareTestSuiteState(
        items = HardwareTestCatalog.definitions.map { def ->
            HardwareTestItemUiState(
                def = def,
                latestResult = null,
                isSupported = testRepository.isTestSupported(def.id)
            )
        }
    )

    val suiteState: StateFlow<HardwareTestSuiteState> =
        testRepository.observeSuiteState()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = initialSuiteState
            )

    private val _session = MutableStateFlow<TestWizardSession?>(null)
    val session: StateFlow<TestWizardSession?> = _session.asStateFlow()

    private val _showSummary = MutableStateFlow(false)
    val showSummary: StateFlow<Boolean> = _showSummary.asStateFlow()

    private val _showHistory = MutableStateFlow(false)
    val showHistory: StateFlow<Boolean> = _showHistory.asStateFlow()

    private val _showPresetSheet = MutableStateFlow(false)
    val showPresetSheet: StateFlow<Boolean> = _showPresetSheet.asStateFlow()

    private val _selectedPreset = MutableStateFlow(DiagnosticPreset.QUICK_CHECK)
    val selectedPreset: StateFlow<DiagnosticPreset> = _selectedPreset.asStateFlow()

    private val _swipeModeEnabled = MutableStateFlow(true)
    val swipeModeEnabled: StateFlow<Boolean> = _swipeModeEnabled.asStateFlow()

    private val _customSelectedIds = MutableStateFlow<Set<String>>(
        initialSuiteState.quickCheckQueueIds.toSet()
    )
    val customSelectedIds: StateFlow<Set<String>> = _customSelectedIds.asStateFlow()

    fun openPresetSheet() {
        _showSummary.value = false
        _showHistory.value = false
        _showPresetSheet.value = true
    }

    fun dismissPresetSheet() {
        _showPresetSheet.value = false
    }

    fun selectPreset(preset: DiagnosticPreset) {
        _selectedPreset.value = preset
    }

    fun setSwipeModeEnabled(enabled: Boolean) {
        _swipeModeEnabled.value = enabled
    }

    fun toggleCustomTestId(testId: String) {
        if (!testRepository.isTestSupported(testId)) return
        val next = _customSelectedIds.value.toMutableSet()
        if (testId in next) next.remove(testId) else next.add(testId)
        _customSelectedIds.value = next
    }

    fun selectAllCustom() {
        _customSelectedIds.value = suiteState.value.supportedQueueIds.toSet()
    }

    fun clearCustomSelection() {
        _customSelectedIds.value = emptySet()
    }

    fun queueForPreset(preset: DiagnosticPreset): List<String> {
        val state = suiteState.value
        return when (preset) {
            DiagnosticPreset.QUICK_CHECK -> state.quickCheckQueueIds
            DiagnosticPreset.FULL -> state.fullDiagnosticQueueIds
            DiagnosticPreset.CUSTOM -> {
                val chosen = _customSelectedIds.value
                state.supportedItems.map { it.def.id }.filter { it in chosen }
            }
        }
    }

    fun startFullDiagnostic() {
        openPresetSheet()
    }

    fun launchDiagnosticPreset(
        preset: DiagnosticPreset = _selectedPreset.value,
        swipeMode: Boolean = _swipeModeEnabled.value
    ) {
        val queue = queueForPreset(preset)
        _showPresetSheet.value = false
        _showSummary.value = false
        _showHistory.value = false
        if (queue.isEmpty()) {
            _showSummary.value = true
            return
        }
        _session.value = TestWizardSession(
            queueIds = queue,
            currentIndex = 0,
            recordedInRun = emptyList(),
            isFullSuiteRun = preset == DiagnosticPreset.FULL,
            preset = preset,
            swipeMode = swipeMode && queue.size > 1
        )
    }

    fun startSingleTest(testId: String) {
        _showPresetSheet.value = false
        _showSummary.value = false
        _showHistory.value = false
        _session.value = TestWizardSession(
            queueIds = listOf(testId),
            currentIndex = 0,
            recordedInRun = emptyList(),
            isFullSuiteRun = false,
            preset = null,
            swipeMode = false
        )
    }

    fun startSensorChain() {
        // W4.2 — "Test all sensors": the supported sensor-group tests in
        // catalog order, as a wizard. Unsupported sensors are auto-skipped
        // (sensorQueueIds is built from supportedItems only); each step
        // records its TestResult and the wizard summary shows the run.
        val queue = suiteState.value.sensorQueueIds
        _showPresetSheet.value = false
        _showSummary.value = false
        _showHistory.value = false
        if (queue.isEmpty()) {
            _showSummary.value = true
            return
        }
        _session.value = TestWizardSession(
            queueIds = queue,
            currentIndex = 0,
            recordedInRun = emptyList(),
            isFullSuiteRun = false,
            preset = null,
            swipeMode = queue.size > 1 && _swipeModeEnabled.value
        )
    }

    /**
     * Start the queue of supported tests in one catalog [group].
     * Deep-link entry for the Diagnose "Test one part" tiles — a
     * tile opens the tests screen with its group's queue already
     * running. Unsupported tests are dropped by
     * [HardwareTestSuiteState.groupQueueIds].
     */
    fun startGroupQueue(group: TestGroup) {
        startTestQueue(suiteState.value.groupQueueIds(group))
    }

    /**
     * Start a queue from an explicit list of test ids (e.g. the
     * Cameras tile: camera preview + flashlight, which no single
     * catalog group covers). Unknown ids and unsupported tests are
     * dropped by [HardwareTestSuiteState.testIdsQueue]; an empty
     * queue shows the summary, mirroring [startSensorChain].
     */
    fun startTestQueue(testIds: List<String>) {
        val queue = suiteState.value.testIdsQueue(testIds)
        _showPresetSheet.value = false
        _showSummary.value = false
        _showHistory.value = false
        if (queue.isEmpty()) {
            _showSummary.value = true
            return
        }
        _session.value = TestWizardSession(
            queueIds = queue,
            currentIndex = 0,
            recordedInRun = emptyList(),
            isFullSuiteRun = false,
            preset = null,
            swipeMode = queue.size > 1 && _swipeModeEnabled.value
        )
    }

    fun retestFailed() {
        val failedQueue = suiteState.value.failedTestIds.filter { testRepository.isTestSupported(it) }
        if (failedQueue.isEmpty()) return
        _showPresetSheet.value = false
        _showSummary.value = false
        _showHistory.value = false
        _session.value = TestWizardSession(
            queueIds = failedQueue,
            currentIndex = 0,
            recordedInRun = emptyList(),
            isFullSuiteRun = false,
            preset = null,
            swipeMode = failedQueue.size > 1 && _swipeModeEnabled.value
        )
    }

    fun jumpToStep(index: Int) {
        val current = _session.value ?: return
        if (current.queueIds.isEmpty()) return
        val clamped = index.coerceIn(0, current.queueIds.lastIndex)
        if (clamped != current.currentIndex) {
            _session.value = current.copy(currentIndex = clamped)
        }
    }

    fun finishWizardEarly() {
        val current = _session.value ?: return
        val isWizard = current.isWizard
        _session.value = null
        if (isWizard && current.recordedInRun.isNotEmpty()) {
            viewModelScope.launch {
                testRepository.recordCompletedWizardRun(current.recordedInRun)
            }
            _showSummary.value = true
        }
    }

    fun recordStepResult(
        status: TestStatus,
        note: String? = null,
        measuredValues: Map<String, String> = emptyMap(),
        stepIndex: Int? = null
    ) {
        val current = _session.value ?: return
        val resolvedIndex = stepIndex ?: current.currentIndex
        val testId = current.queueIds.getOrNull(resolvedIndex) ?: return
        val effectiveStatus = if (!testRepository.isTestSupported(testId)) {
            TestStatus.NOT_SUPPORTED
        } else {
            status
        }
        val result = TestResult(
            testId = testId,
            status = effectiveStatus,
            timestamp = System.currentTimeMillis(),
            note = note,
            measuredValues = measuredValues
        )
        val updatedResults = current.recordedInRun
            .filterNot { it.testId == testId } + result
        viewModelScope.launch {
            testRepository.saveResult(result)
        }

        val nextIndex = resolvedIndex + 1
        if (nextIndex < current.queueIds.size) {
            _session.value = current.copy(
                currentIndex = nextIndex,
                recordedInRun = updatedResults
            )
        } else {
            val finishedWizard = current.isWizard
            _session.value = null
            if (finishedWizard) {
                viewModelScope.launch {
                    testRepository.recordCompletedWizardRun(updatedResults)
                }
                _showSummary.value = true
            }
        }
    }

    fun pauseAndExit() {
        // Results recorded in earlier steps were already persisted via saveResult()
        _session.value = null
    }

    fun openSummary() {
        _showSummary.value = true
    }

    fun dismissSummary() {
        _showSummary.value = false
    }

    fun openHistory() {
        _showHistory.value = true
    }

    fun dismissHistory() {
        _showHistory.value = false
    }

    fun buildReportText(): String =
        testRepository.buildDiagnosticReport(suiteState.value)

    fun retry() {
        viewModelScope.launch {
            labRepository.retryHub()
        }
    }

    class Factory(
        private val labRepository: LabRepository,
        private val testRepository: TestRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HardwareTestsViewModel(labRepository, testRepository) as T
        }
    }
}

