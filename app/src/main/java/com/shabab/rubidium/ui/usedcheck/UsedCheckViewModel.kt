package com.shabab.rubidium.ui.usedcheck

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.UsedPhoneRepository
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.BuyerReportDocument
import com.shabab.rubidium.data.model.BuyerReportStepLine
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestDef
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.ImeiCompareState
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SpecCheckSnapshot
import com.shabab.rubidium.data.model.StepLedStatus
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.UsedCheckBatteryVerdict
import com.shabab.rubidium.data.model.UsedCheckCatalog
import com.shabab.rubidium.data.model.UsedCheckEvaluator
import com.shabab.rubidium.data.model.UsedCheckItemDef
import com.shabab.rubidium.data.model.UsedCheckMode
import com.shabab.rubidium.data.model.UsedCheckPersistedState
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.data.model.UsedCheckStepDef
import com.shabab.rubidium.data.model.UsedCheckVerdictReport
import com.shabab.rubidium.ui.usedphone.ConditionReportExporter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class UsedCheckPhase {
    START,
    STEP,
    VERDICT
}

data class UsedCheckTestQueueItem(
    val checkId: String,
    val testId: String,
    val hintText: String? = null
)

data class UsedCheckTestSession(
    val queue: List<UsedCheckTestQueueItem>,
    val currentIndex: Int = 0
) {
    val activeItem: UsedCheckTestQueueItem? get() = queue.getOrNull(currentIndex)
    val activeDef: HardwareTestDef? get() = activeItem?.testId?.let { HardwareTestCatalog.findById(it) }
    val stepNumber: Int get() = currentIndex + 1
    val totalSteps: Int get() = queue.size
}

data class UsedCheckUiState(
    val persisted: UsedCheckPersistedState = UsedCheckPersistedState(),
    val phase: UsedCheckPhase = UsedCheckPhase.START,
    val resumeSummary: UsedCheckResumeSummary? = null,
    val steps: List<UsedCheckStepDef> = UsedCheckCatalog.buyingSteps,
    val activeStepIndex: Int = 0,
    val activeStep: UsedCheckStepDef = UsedCheckCatalog.buyingSteps.first(),
    val stepStatuses: Map<String, StepLedStatus> = emptyMap(),
    val completedStepsCount: Int = 0,
    val suiteState: HardwareTestSuiteState = HardwareTestSuiteState(items = emptyList()),
    val savedImei1: String = "",
    val savedImei2: String = "",
    val maskedImei1: String = "Not saved",
    val imeiRevealed: Boolean = false,
    val imeiCompareState: ImeiCompareState = ImeiCompareState.NO_PHONE_IMEI,
    val batteryVerdict: UsedCheckBatteryVerdict = UsedCheckEvaluator.evaluateBatteryVerdict(96, 214),
    val specSnapshot: SpecCheckSnapshot? = null,
    val conditionSnapshot: ConditionReportSnapshot? = null,
    val buyerVerdict: UsedCheckVerdictReport = UsedCheckEvaluator.evaluateBuyerVerdict(
        persisted = UsedCheckPersistedState(),
        savedImei1 = "",
        savedImei2 = "",
        batteryHealthPercent = 96,
        batteryCycles = 214,
        specDifferences = 0,
        specMatched = true
    ),
    val buyerReportDocument: BuyerReportDocument = BuyerReportDocument(
        generatedDateLabel = "2026-11-20",
        marketingName = "Rubidium Reference Phone",
        modelCode = "RB-2026",
        osVersion = "Android 15",
        memorySummary = "12 GB",
        storageSummary = "256 GB",
        maskedImei = "Not saved",
        rawImeiForOptIn = "",
        includeImei = false,
        format = ConditionExportFormat.PDF,
        verdict = UsedCheckEvaluator.evaluateBuyerVerdict(
            persisted = UsedCheckPersistedState(),
            savedImei1 = "",
            savedImei2 = "",
            batteryHealthPercent = 96,
            batteryCycles = 214,
            specDifferences = 0,
            specMatched = true
        ),
        stepSummaries = emptyList(),
        notes = "",
        attachedPhotoUris = emptyList()
    ),
    val lastSavedFileName: String? = null
) {
    val activeCheckStatuses: Map<String, UsedCheckStatus>
        get() = persisted.statusesFor(persisted.mode)
}

class UsedCheckViewModel(
    private val usedCheckRepository: UsedCheckRepository,
    private val testRepository: TestRepository,
    private val usedPhoneRepository: UsedPhoneRepository,
    private val hardwareRepository: HardwareRepository,
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val imeiStore: ImeiStore? = null,
    startInActiveStep: Boolean = false
) : ViewModel() {

    private val _phase = MutableStateFlow(if (startInActiveStep) UsedCheckPhase.STEP else UsedCheckPhase.START)
    private val _imeiRevealed = MutableStateFlow(false)
    private val _lastSavedFile = MutableStateFlow<File?>(null)
    private val _activeTestSession = MutableStateFlow<UsedCheckTestSession?>(null)
    val activeTestSession: StateFlow<UsedCheckTestSession?> = _activeTestSession.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var revealAutoHideJob: Job? = null

    private val imeiFlow: FlowWrapper<ImeiData> = FlowWrapper(
        imeiStore?.imeiFlow ?: flowOf(ImeiData())
    )
    private val identityFlow = deviceIdentityRepository?.observeIdentity() ?: flowOf<DeviceIdentitySnapshot?>(null)
    private val batteryFlow = hardwareRepository.observeBatteryTelemetry().map {
        (it as? ResourceState.Success)?.data
    }
    private val specFlow = usedPhoneRepository.observeSpecCheck().map {
        (it as? ResourceState.Success)?.data
    }
    private val conditionFlow = usedPhoneRepository.observeConditionReport().map {
        (it as? ResourceState.Success)?.data
    }

    private val localControlFlow = combine(
        _phase,
        _imeiRevealed,
        _lastSavedFile
    ) { phase, revealed, savedFile ->
        Triple(phase, revealed, savedFile)
    }

    private val telemetryBundleFlow = combine(
        identityFlow,
        imeiFlow.flow,
        batteryFlow,
        specFlow,
        conditionFlow
    ) { identity, imei, battery, spec, condition ->
        TelemetryBundle(identity, imei, battery, spec, condition)
    }

    val uiState: StateFlow<UsedCheckUiState> = combine(
        usedCheckRepository.state,
        usedCheckRepository.observeResumeSummary(),
        testRepository.observeSuiteState(),
        localControlFlow,
        telemetryBundleFlow
    ) { persisted, resume, suite, control, telemetry ->
        val (requestedPhase, imeiRevealed, lastSavedFile) = control
        val steps = UsedCheckCatalog.stepsFor(persisted.mode)
        val stepIdx = persisted.currentStepIndex.coerceIn(0, steps.lastIndex)
        val activeStep = steps[stepIdx]
        val checkStatuses = persisted.statusesFor(persisted.mode)

        val stepLedMap = steps.associate { step ->
            step.id to UsedCheckEvaluator.stepLed(step, checkStatuses)
        }
        val completedSteps = stepLedMap.values.count {
            it == StepLedStatus.PASS || it == StepLedStatus.WARN || it == StepLedStatus.FAIL
        }

        val effectivePhase = if (requestedPhase == UsedCheckPhase.VERDICT && persisted.mode == UsedCheckMode.BUYING) {
            UsedCheckPhase.VERDICT
        } else if (startInActiveStep && requestedPhase == UsedCheckPhase.STEP && !persisted.hasStarted) {
            UsedCheckPhase.START
        } else {
            requestedPhase
        }

        val imei1 = telemetry.imei.imei1
        val imei2 = telemetry.imei.imei2
        val masked1 = if (imei1.isNotBlank()) ImeiData.maskImei(imei1) else "Not saved"
        val compareState = UsedCheckEvaluator.compareImeis(imei1, imei2, persisted.boxImeiInput)

        val healthPct = telemetry.battery?.healthPercent ?: 96
        val cycles = telemetry.battery?.cycles ?: 214
        val batteryVerdict = UsedCheckEvaluator.evaluateBatteryVerdict(healthPct, cycles)

        val specSnap = telemetry.spec
        val specMatched = specSnap?.matchedSpec != null
        val specDiffs = specSnap?.differenceCount ?: 0

        val buyerVerdict = UsedCheckEvaluator.evaluateBuyerVerdict(
            persisted = persisted,
            savedImei1 = imei1,
            savedImei2 = imei2,
            batteryHealthPercent = healthPct,
            batteryCycles = cycles,
            specDifferences = specDiffs,
            specMatched = specMatched
        )

        val marketingName = telemetry.identity?.marketingName?.takeIf { it.isNotBlank() }
            ?: "Rubidium Reference Phone"
        val modelCode = telemetry.identity?.modelCode?.takeIf { it.isNotBlank() }
            ?: Build.MODEL.orEmpty().ifBlank { "RB-2026" }
        val osVersion = telemetry.identity?.osSummary?.takeIf { it.isNotBlank() }
            ?: "Android ${Build.VERSION.RELEASE ?: "15"}"
        val ramSummary = telemetry.identity?.let { "${it.ramVariantGb} GB" } ?: "12 GB"
        val romSummary = telemetry.identity?.let { "${it.romVariantGb} GB" } ?: "256 GB"

        val stepSummaryLines = UsedCheckCatalog.buyingSteps.map { step ->
            val statusesForStep = step.items.map { persisted.buyingStatuses[it.id] ?: UsedCheckStatus.UNTESTED }
            val pass = statusesForStep.count { it == UsedCheckStatus.PASS }
            val fail = statusesForStep.count { it == UsedCheckStatus.FAIL }
            val skip = statusesForStep.count { it == UsedCheckStatus.SKIPPED }
            val led = stepLedMap[step.id] ?: StepLedStatus.PENDING
            BuyerReportStepLine(
                stepTitle = "${step.stepNumber}. ${step.title}",
                statusLabel = led.label,
                detail = "$pass/${step.items.size} pass · $fail fail · $skip skip"
            )
        }

        val doc = BuyerReportDocument(
            generatedDateLabel = "2026-11-20",
            marketingName = marketingName,
            modelCode = modelCode,
            osVersion = osVersion,
            memorySummary = ramSummary,
            storageSummary = romSummary,
            maskedImei = masked1,
            rawImeiForOptIn = imei1,
            includeImei = persisted.includeImeiInReport,
            format = persisted.exportFormat,
            verdict = buyerVerdict,
            stepSummaries = stepSummaryLines,
            notes = persisted.inspectorNotes,
            attachedPhotoUris = persisted.attachedPhotoUris
        )

        UsedCheckUiState(
            persisted = persisted,
            phase = effectivePhase,
            resumeSummary = resume,
            steps = steps,
            activeStepIndex = stepIdx,
            activeStep = activeStep,
            stepStatuses = stepLedMap,
            completedStepsCount = completedSteps,
            suiteState = suite,
            savedImei1 = imei1,
            savedImei2 = imei2,
            maskedImei1 = masked1,
            imeiRevealed = imeiRevealed,
            imeiCompareState = compareState,
            batteryVerdict = batteryVerdict,
            specSnapshot = specSnap,
            conditionSnapshot = telemetry.condition,
            buyerVerdict = buyerVerdict,
            buyerReportDocument = doc,
            lastSavedFileName = lastSavedFile?.name
                ?: persisted.lastSavedReportPath?.substringAfterLast('/')
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UsedCheckUiState(
            phase = if (startInActiveStep) UsedCheckPhase.STEP else UsedCheckPhase.START
        )
    )

    private class FlowWrapper<T>(val flow: kotlinx.coroutines.flow.Flow<T>)

    private data class TelemetryBundle(
        val identity: DeviceIdentitySnapshot?,
        val imei: ImeiData,
        val battery: BatteryTelemetry?,
        val spec: SpecCheckSnapshot?,
        val condition: ConditionReportSnapshot?
    )

    fun selectMode(mode: UsedCheckMode) {
        viewModelScope.launch {
            usedCheckRepository.setMode(mode)
        }
    }

    fun startOrResumeWizard() {
        val current = uiState.value
        viewModelScope.launch {
            usedCheckRepository.startOrResume(current.persisted.mode)
            _phase.value = if (current.persisted.completedVerdict && current.persisted.mode == UsedCheckMode.BUYING) {
                UsedCheckPhase.VERDICT
            } else {
                UsedCheckPhase.STEP
            }
        }
    }

    fun startFreshRun() {
        viewModelScope.launch {
            usedCheckRepository.resetRun()
            usedCheckRepository.startOrResume(uiState.value.persisted.mode)
            _phase.value = UsedCheckPhase.STEP
        }
    }

    fun goToStartScreen() {
        _phase.value = UsedCheckPhase.START
    }

    fun selectStep(index: Int) {
        viewModelScope.launch {
            usedCheckRepository.selectStep(index)
            _phase.value = UsedCheckPhase.STEP
        }
    }

    fun nextStepOrVerdict() {
        val state = uiState.value
        val lastIdx = state.steps.lastIndex
        viewModelScope.launch {
            if (state.activeStepIndex < lastIdx) {
                usedCheckRepository.selectStep(state.activeStepIndex + 1)
                _phase.value = UsedCheckPhase.STEP
            } else if (state.persisted.mode == UsedCheckMode.BUYING) {
                usedCheckRepository.finishToVerdict()
                _phase.value = UsedCheckPhase.VERDICT
            } else {
                _events.emit("Selling checklist ready for export")
            }
        }
    }

    fun previousStepOrStart(): Boolean {
        val state = uiState.value
        return when (state.phase) {
            UsedCheckPhase.VERDICT -> {
                viewModelScope.launch { usedCheckRepository.reopenStepsFromVerdict() }
                _phase.value = UsedCheckPhase.STEP
                true
            }
            UsedCheckPhase.STEP -> {
                if (state.activeStepIndex > 0) {
                    viewModelScope.launch {
                        usedCheckRepository.selectStep(state.activeStepIndex - 1)
                    }
                    true
                } else {
                    _phase.value = UsedCheckPhase.START
                    true
                }
            }
            UsedCheckPhase.START -> false
        }
    }

    fun openVerdict() {
        viewModelScope.launch {
            usedCheckRepository.finishToVerdict()
            _phase.value = UsedCheckPhase.VERDICT
        }
    }

    fun setCheckStatus(checkId: String, status: UsedCheckStatus) {
        viewModelScope.launch {
            usedCheckRepository.setCheckStatus(checkId, status)
        }
    }

    fun updateBoxImeiInput(raw: String) {
        val state = uiState.value
        viewModelScope.launch {
            usedCheckRepository.setBoxImeiInput(raw)
            val compare = UsedCheckEvaluator.compareImeis(state.savedImei1, state.savedImei2, raw)
            when (compare) {
                ImeiCompareState.MATCH -> {
                    usedCheckRepository.setCheckStatus("buy_imei_match", UsedCheckStatus.PASS, UsedCheckMode.BUYING)
                }
                ImeiCompareState.MISMATCH -> {
                    usedCheckRepository.setCheckStatus("buy_imei_match", UsedCheckStatus.FAIL, UsedCheckMode.BUYING)
                }
                else -> Unit
            }
        }
    }

    fun toggleImeiReveal() {
        val next = !_imeiRevealed.value
        _imeiRevealed.value = next
        revealAutoHideJob?.cancel()
        if (next) {
            revealAutoHideJob = viewModelScope.launch {
                delay(15_000L)
                _imeiRevealed.value = false
            }
        }
    }

    fun hideImeis() {
        revealAutoHideJob?.cancel()
        _imeiRevealed.value = false
    }

    fun saveImeis(imei1Raw: String, imei2Raw: String, onResult: (Boolean, String) -> Unit) {
        val store = imeiStore
        if (store == null) {
            onResult(false, "Secure IMEI storage unavailable")
            return
        }
        viewModelScope.launch {
            val res = store.saveImeis(imei1Raw, imei2Raw)
            if (res.isSuccess) {
                runCatching { deviceIdentityRepository?.refreshSnapshot() }
                val saved = res.getOrThrow()
                val boxRaw = uiState.value.persisted.boxImeiInput
                val compare = UsedCheckEvaluator.compareImeis(saved.imei1, saved.imei2, boxRaw)
                if (compare == ImeiCompareState.MATCH) {
                    usedCheckRepository.setCheckStatus("buy_imei_match", UsedCheckStatus.PASS, UsedCheckMode.BUYING)
                } else if (compare == ImeiCompareState.MISMATCH) {
                    usedCheckRepository.setCheckStatus("buy_imei_match", UsedCheckStatus.FAIL, UsedCheckMode.BUYING)
                }
                onResult(true, if (saved.hasAny) "IMEI encrypted & saved on device" else "IMEI cleared")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Invalid 15-digit IMEI")
            }
        }
    }

    fun markOnlineImeiChecked() {
        viewModelScope.launch {
            usedCheckRepository.markImeiOnlineChecked(true)
        }
    }

    fun addCheckerUrl(rawUrl: String) {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return
        val normalized = if (clean.startsWith("http://") || clean.startsWith("https://")) clean else "https://$clean"
        val current = uiState.value.persisted.imeiCheckerUrls
        viewModelScope.launch {
            usedCheckRepository.saveImeiCheckers(current + normalized)
            _events.emit("Added checker link")
        }
    }

    fun removeCheckerUrl(url: String) {
        val next = uiState.value.persisted.imeiCheckerUrls.filterNot { it == url }
        viewModelScope.launch {
            usedCheckRepository.saveImeiCheckers(next)
        }
    }

    fun attachPhotoUri(uriString: String) {
        viewModelScope.launch {
            usedCheckRepository.addPhotoUri(uriString)
            _events.emit("Photo attached to report")
        }
    }

    fun removePhotoUri(uriString: String) {
        viewModelScope.launch {
            usedCheckRepository.removePhotoUri(uriString)
        }
    }

    fun setInspectorNotes(notes: String) {
        viewModelScope.launch {
            usedCheckRepository.setInspectorNotes(notes)
        }
    }

    fun setIncludeImeiInReport(include: Boolean) {
        viewModelScope.launch {
            usedCheckRepository.setIncludeImeiInReport(include)
        }
    }

    fun setExportFormat(format: ConditionExportFormat) {
        viewModelScope.launch {
            usedCheckRepository.setExportFormat(format)
        }
    }

    fun launchSingleItemTest(item: UsedCheckItemDef) {
        val testId = item.linkedTestId ?: return
        val hint = when {
            item.isWhiteWallHint -> "Aim at a plain white wall and confirm zero dark spots or lens dust."
            item.isEarpieceHint -> "Switch the route mode inside Speaker test to Earpiece and hold to your ear."
            item.id == "buy_power_button" -> "Use the Power button cycle section to detect Screen off & Screen on."
            else -> item.tip
        }
        _activeTestSession.value = UsedCheckTestSession(
            queue = listOf(UsedCheckTestQueueItem(checkId = item.id, testId = testId, hintText = hint)),
            currentIndex = 0
        )
    }

    fun launchStepTestSequence(step: UsedCheckStepDef) {
        val items = step.items.mapNotNull { item ->
            val tId = item.linkedTestId ?: return@mapNotNull null
            UsedCheckTestQueueItem(
                checkId = item.id,
                testId = tId,
                hintText = item.tip
            )
        }
        if (items.isEmpty()) {
            viewModelScope.launch { _events.emit("No automated tests in this step") }
            return
        }
        _activeTestSession.value = UsedCheckTestSession(queue = items, currentIndex = 0)
    }

    fun runFullCheckupForSkipped() {
        val state = uiState.value
        val statuses = state.activeCheckStatuses
        val remainingTests = state.steps.flatMap { step ->
            step.items.mapNotNull { item ->
                val status = statuses[item.id] ?: UsedCheckStatus.UNTESTED
                val tId = item.linkedTestId
                if ((status == UsedCheckStatus.SKIPPED || status == UsedCheckStatus.UNTESTED) && tId != null) {
                    UsedCheckTestQueueItem(checkId = item.id, testId = tId, hintText = item.tip)
                } else {
                    null
                }
            }
        }
        if (remainingTests.isNotEmpty()) {
            _activeTestSession.value = UsedCheckTestSession(queue = remainingTests, currentIndex = 0)
            return
        }
        val firstPendingStepIdx = state.steps.indexOfFirst { step ->
            step.items.any { item ->
                val st = statuses[item.id] ?: UsedCheckStatus.UNTESTED
                st == UsedCheckStatus.SKIPPED || st == UsedCheckStatus.UNTESTED
            }
        }
        if (firstPendingStepIdx >= 0) {
            selectStep(firstPendingStepIdx)
            viewModelScope.launch {
                _events.emit("Jumped to remaining unchecked step ${firstPendingStepIdx + 1}")
            }
        } else {
            viewModelScope.launch {
                _events.emit("All checks are already verified")
            }
        }
    }

    fun recordActiveTestResult(
        status: TestStatus,
        note: String?,
        measuredValues: Map<String, String>
    ) {
        val session = _activeTestSession.value ?: return
        val item = session.activeItem ?: return
        val effectiveStatus = if (!testRepository.isTestSupported(item.testId)) {
            TestStatus.NOT_SUPPORTED
        } else {
            status
        }
        val mapped = when (effectiveStatus) {
            TestStatus.PASS -> UsedCheckStatus.PASS
            TestStatus.FAIL -> UsedCheckStatus.FAIL
            TestStatus.SKIPPED, TestStatus.NOT_SUPPORTED -> UsedCheckStatus.SKIPPED
            TestStatus.UNTESTED -> UsedCheckStatus.UNTESTED
        }
        val noteSummary = buildString {
            if (!note.isNullOrBlank()) append(note)
            if (measuredValues.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(measuredValues.entries.take(3).joinToString(" · ") { "${it.key}: ${it.value}" })
            }
        }
        viewModelScope.launch {
            testRepository.saveResult(
                TestResult(
                    testId = item.testId,
                    status = effectiveStatus,
                    timestamp = System.currentTimeMillis(),
                    note = note,
                    measuredValues = measuredValues
                )
            )
            usedCheckRepository.setCheckStatus(item.checkId, mapped)
            if (noteSummary.isNotBlank()) {
                usedCheckRepository.setCheckNote(item.checkId, noteSummary)
            }
        }

        val nextIdx = session.currentIndex + 1
        if (nextIdx < session.queue.size) {
            _activeTestSession.value = session.copy(currentIndex = nextIdx)
        } else {
            _activeTestSession.value = null
        }
    }

    fun dismissTestSession() {
        _activeTestSession.value = null
    }

    fun saveBuyerReport(context: Context) {
        val doc = uiState.value.buyerReportDocument
        viewModelScope.launch {
            ConditionReportExporter.saveBuyerReport(context, doc)
                .onSuccess { file ->
                    _lastSavedFile.value = file
                    usedCheckRepository.markReportSaved(file.absolutePath)
                    _events.emit("Saved ${doc.format.label}: ${file.name}")
                }
                .onFailure {
                    _events.emit("Unable to save buyer's report")
                }
        }
    }

    fun shareBuyerReport(context: Context) {
        val doc = uiState.value.buyerReportDocument
        viewModelScope.launch {
            ConditionReportExporter.shareBuyerReport(context, doc)
                .onSuccess { file ->
                    _lastSavedFile.value = file
                    usedCheckRepository.markReportSaved(file.absolutePath)
                    _events.emit("Prepared buyer's ${doc.format.label} report")
                }
                .onFailure {
                    _events.emit("Unable to share buyer's report")
                }
        }
    }

    fun saveSellingConditionReport(context: Context) {
        val snap = uiState.value.conditionSnapshot
        if (snap == null) {
            viewModelScope.launch { _events.emit("Condition report is loading") }
            return
        }
        val updatedSnap = snap.copy(
            includeImei = uiState.value.persisted.includeImeiInReport,
            exportFormat = uiState.value.persisted.exportFormat
        )
        viewModelScope.launch {
            ConditionReportExporter.saveConditionReport(context, updatedSnap)
                .onSuccess { file ->
                    _lastSavedFile.value = file
                    usedCheckRepository.setCheckStatus("sell_report_exported", UsedCheckStatus.PASS, UsedCheckMode.SELLING)
                    usedCheckRepository.markReportSaved(file.absolutePath)
                    _events.emit("Saved ${updatedSnap.exportFormat.label}: ${file.name}")
                }
                .onFailure {
                    _events.emit("Unable to export Condition report")
                }
        }
    }

    fun shareSellingConditionReport(context: Context) {
        val snap = uiState.value.conditionSnapshot
        if (snap == null) {
            viewModelScope.launch { _events.emit("Condition report is loading") }
            return
        }
        val updatedSnap = snap.copy(
            includeImei = uiState.value.persisted.includeImeiInReport,
            exportFormat = uiState.value.persisted.exportFormat
        )
        viewModelScope.launch {
            ConditionReportExporter.shareConditionReport(context, updatedSnap)
                .onSuccess { file ->
                    _lastSavedFile.value = file
                    usedCheckRepository.setCheckStatus("sell_report_exported", UsedCheckStatus.PASS, UsedCheckMode.SELLING)
                    usedCheckRepository.markReportSaved(file.absolutePath)
                    _events.emit("Prepared Condition report share")
                }
                .onFailure {
                    _events.emit("Unable to share Condition report")
                }
        }
    }

    class Factory(
        private val usedCheckRepository: UsedCheckRepository,
        private val testRepository: TestRepository,
        private val usedPhoneRepository: UsedPhoneRepository,
        private val hardwareRepository: HardwareRepository,
        private val deviceIdentityRepository: DeviceIdentityRepository? = null,
        private val imeiStore: ImeiStore? = null,
        private val startInActiveStep: Boolean = false
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return UsedCheckViewModel(
                usedCheckRepository = usedCheckRepository,
                testRepository = testRepository,
                usedPhoneRepository = usedPhoneRepository,
                hardwareRepository = hardwareRepository,
                deviceIdentityRepository = deviceIdentityRepository,
                imeiStore = imeiStore,
                startInActiveStep = startInActiveStep
            ) as T
        }
    }
}
