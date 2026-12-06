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
import com.shabab.rubidium.data.model.BatteryHealthRepository
import com.shabab.rubidium.data.model.BatteryHealthSnapshot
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
import com.shabab.rubidium.data.model.UsedCheckEngine
import com.shabab.rubidium.data.model.UsedCheckEngineInput
import com.shabab.rubidium.data.model.UsedCheckEvaluator
import com.shabab.rubidium.data.model.UsedCheckItemDef
import com.shabab.rubidium.data.model.UsedCheckMode
import com.shabab.rubidium.data.model.UsedCheckPersistedState
import com.shabab.rubidium.data.model.UsedCheckReportSnapshot
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.data.model.UsedCheckStepDef
import com.shabab.rubidium.data.model.UsedCheckVerdictReport
import com.shabab.rubidium.data.real.imei.BlacklistFailureReason
import com.shabab.rubidium.data.real.imei.BlacklistResult
import com.shabab.rubidium.data.real.imei.BlacklistStatus
import com.shabab.rubidium.data.real.imei.CheckerResultRecord
import com.shabab.rubidium.data.real.imei.ImeiLookupKeys
import com.shabab.rubidium.data.real.imei.ImeiLookupKeysStore
import com.shabab.rubidium.data.real.imei.ImeiOrgBlacklistProvider
import com.shabab.rubidium.data.real.imei.ModelMatchStatus
import com.shabab.rubidium.data.real.imei.OfficialCheckerResultsStore
import com.shabab.rubidium.data.real.imei.PhoneIdentity
import com.shabab.rubidium.data.real.imei.StoredCheckerResult
import com.shabab.rubidium.data.real.imei.TacLookupService
import com.shabab.rubidium.ui.usedphone.ConditionReportExporter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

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

/** W10.3 — state of one "Look up model" tap in the IMEI helper card. */
data class ModelLookupUiState(
    val status: ImeiModelMatchStatus = ImeiModelMatchStatus.UNKNOWN,
    /** "Samsung SGH-S300" — the model the TAC belongs to, when known. */
    val lookupDisplayName: String? = null,
    /** Reason pill when Unknown, e.g. "Not in offline database". */
    val reasonLabel: String? = null,
    val isLoading: Boolean = false,
    /** "This phone: Nothing Phone (2a) · A142" — which phone was compared. */
    val comparedPhoneLabel: String = ""
)

/** W10.3 — state of the optional paid blacklist check. */
data class BlacklistUiState(
    val hasKey: Boolean = false,
    val isChecking: Boolean = false,
    val status: BlacklistStatus? = null,
    val reasonLabel: String? = null,
    val checkedAtLabel: String? = null
)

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
    // W10.3 — real TAC model lookup (replaces the old fakeLookupModel).
    val modelLookup: ModelLookupUiState = ModelLookupUiState(),
    // W10.3 — persisted official-checker result for the saved IMEI
    // (user-set NEIR chip) and the selected checker id.
    val selectedCheckerId: String = "bd_neir",
    val officialCheckerResult: ImeiOfficialResult? = null,
    val officialCheckerDateLabel: String? = null,
    // W10.3 — optional paid blacklist check (IMEI.org, user's own key).
    val blacklistState: BlacklistUiState = BlacklistUiState(),
    // W10.4 — no battery data yet: NEEDS_TEST, never a guessed 96%.
    val batteryVerdict: UsedCheckBatteryVerdict = UsedCheckEngine.evaluateBatteryVerdict(null, null),
    val specSnapshot: SpecCheckSnapshot? = null,
    val conditionSnapshot: ConditionReportSnapshot? = null,
    val buyerVerdict: UsedCheckVerdictReport = UsedCheckEngine.evaluate(
        UsedCheckEngineInput(statuses = emptyMap())
    ),
    val buyerReportDocument: BuyerReportDocument = BuyerReportDocument(
        generatedDateLabel = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
        marketingName = Build.MODEL.orEmpty().ifBlank { "Unknown model" },
        modelCode = Build.MODEL.orEmpty().ifBlank { "Unknown model" },
        osVersion = "Android ${Build.VERSION.RELEASE.orEmpty()}".trimEnd(),
        memorySummary = "—",
        storageSummary = "—",
        maskedImei = "Not saved",
        rawImeiForOptIn = "",
        includeImei = false,
        format = ConditionExportFormat.PDF,
        verdict = UsedCheckEngine.evaluate(UsedCheckEngineInput(statuses = emptyMap())),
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
    /** W10.4 — W9.3 session estimate (null until ≥ 2 valid sessions). */
    private val batteryHealthRepository: BatteryHealthRepository? = null,
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val imeiStore: ImeiStore? = null,
    private val tacLookupService: TacLookupService? = null,
    private val imeiLookupKeysStore: ImeiLookupKeysStore? = null,
    private val officialCheckerResultsStore: OfficialCheckerResultsStore? = null,
    private val blacklistProvider: ImeiOrgBlacklistProvider? = null,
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
    // W10.4 — battery health: the W9.3 session estimate first
    // (nullable until ≥ 2 valid sessions), then the sysfs gauge
    // ratio from telemetry (−1 = unknown), else null. The two flows
    // combine into one BatteryInputs so the big uiState combine
    // keeps its 9-flow arity (the VM's bundled coroutines jar fails
    // 6+-flow combine overloads; see docs/blockers.md, W10.3).
    private val batteryHealthFlow: Flow<BatteryHealthSnapshot?> =
        batteryHealthRepository?.observeBatteryHealth()?.map {
            (it as? ResourceState.Success)?.data
        } ?: flowOf(null)
    private val batteryFlow = combine(
        hardwareRepository.observeBatteryTelemetry().map {
            (it as? ResourceState.Success)?.data
        },
        batteryHealthFlow
    ) { telemetry, health -> BatteryInputs(telemetry, health) }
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

    // W10.3 — IMEI helper state. The official-checker result is
    // loaded per (saved IMEI, selected checker) from the
    // SHA-256-keyed store; the blacklist row combines the user's
    // key presence, the last persisted status for this IMEI, and
    // the in-flight/last-run state.
    private val _modelLookup = MutableStateFlow(ModelLookupUiState())
    private val _selectedCheckerId = MutableStateFlow(DEFAULT_CHECKER_ID)
    private val _blacklistChecking = MutableStateFlow(false)
    private val _blacklistLastRun = MutableStateFlow<BlacklistResult?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val officialResultFlow = combine(
        imeiFlow.flow.map { it.imei1 }.distinctUntilChanged(),
        _selectedCheckerId
    ) { imei, checkerId -> imei to checkerId }
        .flatMapLatest { (imei, checkerId) ->
            officialCheckerResultsStore?.observeResult(imei, checkerId) ?: flowOf(null)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val blacklistPersistedFlow = imeiFlow.flow.map { it.imei1 }.distinctUntilChanged()
        .flatMapLatest { imei ->
            officialCheckerResultsStore?.observeResult(imei, BLACKLIST_CHECKER_ID) ?: flowOf(null)
        }

    private val blacklistKeysFlow = imeiLookupKeysStore?.keysFlow ?: flowOf(ImeiLookupKeys())

    private val blacklistStateFlow: StateFlow<BlacklistUiState> = combine(
        blacklistKeysFlow,
        blacklistPersistedFlow,
        _blacklistChecking,
        _blacklistLastRun
    ) { keys, record, checking, lastRun ->
        val status = lastRun?.status ?: record?.let { storedToBlacklistStatus(it.result) }
        val atMs = lastRun?.checkedAtEpochMs ?: record?.checkedAtEpochMs
        BlacklistUiState(
            hasKey = keys.hasBlacklistKey,
            isChecking = checking,
            status = status,
            reasonLabel = lastRun?.reason?.label,
            checkedAtLabel = atMs?.let { formatCheckerDate(it) }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BlacklistUiState()
    )

    val uiState: StateFlow<UsedCheckUiState> = combine(
        usedCheckRepository.state,
        usedCheckRepository.observeResumeSummary(),
        testRepository.observeSuiteState(),
        localControlFlow,
        telemetryBundleFlow,
        _modelLookup,
        _selectedCheckerId,
        officialResultFlow,
        blacklistStateFlow
    ) { args ->
        // Typed combine overloads only cover 2–5 flows in
        // kotlinx-coroutines 1.10.2 (verified against the published
        // jar: no 6+-flow overload exists), so the 9-flow combine
        // uses the vararg/array form with explicit casts — the same
        // pattern FilesViewModel already uses for its 7-flow combine.
        // The W10.3 note in docs/blockers.md claiming Gradle's
        // coroutines has the overloads was wrong: CI run #4 failed
        // with the identical error.
        @Suppress("UNCHECKED_CAST")
        val persisted = args[0] as UsedCheckPersistedState
        val resume = args[1] as UsedCheckResumeSummary?
        val suite = args[2] as HardwareTestSuiteState
        @Suppress("UNCHECKED_CAST")
        val control = args[3] as Triple<UsedCheckPhase, Boolean, File?>
        val telemetry = args[4] as TelemetryBundle
        val modelLookup = args[5] as ModelLookupUiState
        val selectedCheckerId = args[6] as String
        val officialRecord = args[7] as CheckerResultRecord?
        val blacklistState = args[8] as BlacklistUiState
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

        // W10.4 — health: W9.3 session estimate → sysfs gauge ratio
        // (telemetry uses −1 for unknown) → null. Never a guessed 96%.
        val healthPct = telemetry.battery.health?.healthPercent
            ?: telemetry.battery.telemetry?.healthPercent?.takeIf { it >= 0 }
        val cycles = telemetry.battery.health?.chargeCycles
            ?: telemetry.battery.telemetry?.cycles?.takeIf { it >= 0 }
        val phoneAgeYears = phoneAgeYearsEstimate()
        val batteryVerdict = UsedCheckEngine.evaluateBatteryVerdict(healthPct, cycles, phoneAgeYears)

        val specSnap = telemetry.spec
        val specMatched = specSnap?.matchedSpec != null
        val specDiffs = specSnap?.differenceCount ?: 0

        val officialResult = officialRecord?.let { storedToOfficialResult(it.result) }
        val buyerVerdict = UsedCheckEngine.evaluate(
            UsedCheckEngineInput(
                statuses = persisted.buyingStatuses,
                boxImeiInput = persisted.boxImeiInput,
                savedImei1 = imei1,
                savedImei2 = imei2,
                batteryHealthPercent = healthPct,
                batteryCycles = cycles,
                phoneAgeYearsEstimate = phoneAgeYears,
                imeiOfficialBlocked = officialResult == ImeiOfficialResult.BLOCKED,
                imeiOfficialNotRegistered = officialResult == ImeiOfficialResult.NOT_REGISTERED,
                imeiBlacklisted = blacklistState.status == BlacklistStatus.BLACKLISTED,
                specMatched = specMatched,
                specDifferences = specDiffs
            )
        )

        val marketingName = telemetry.identity?.marketingName?.takeIf { it.isNotBlank() }
            ?: Build.MODEL.orEmpty().ifBlank { "Unknown model" }
        val modelCode = telemetry.identity?.modelCode?.takeIf { it.isNotBlank() }
            ?: Build.MODEL.orEmpty().ifBlank { "Unknown model" }
        val osVersion = telemetry.identity?.osSummary?.takeIf { it.isNotBlank() }
            ?: "Android ${Build.VERSION.RELEASE.orEmpty()}".trimEnd()
        val ramSummary = telemetry.identity?.let { "${it.ramVariantGb} GB" } ?: "—"
        val romSummary = telemetry.identity?.let { "${it.romVariantGb} GB" } ?: "—"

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

        // W10.4 — per-item checklist lines with grayscale-safe
        // PASS/FAIL/SKIP words for the PDF checklist table.
        val checklistLines = UsedCheckCatalog.buyingSteps.flatMap { step ->
            step.items.map { item ->
                val status = persisted.buyingStatuses[item.id] ?: UsedCheckStatus.UNTESTED
                BuyerReportStepLine(
                    stepTitle = item.title,
                    statusLabel = when (status) {
                        UsedCheckStatus.PASS -> "PASS"
                        UsedCheckStatus.FAIL -> "FAIL"
                        UsedCheckStatus.SKIPPED -> "SKIP"
                        UsedCheckStatus.UNTESTED -> "Not checked"
                    },
                    detail = persisted.checkNotes[item.id].orEmpty()
                )
            }
        }

        val doc = BuyerReportDocument(
            generatedDateLabel = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
            marketingName = marketingName,
            modelCode = modelCode,
            osVersion = osVersion,
            memorySummary = ramSummary,
            storageSummary = romSummary,
            // W10.4 — the report uses the short mask (•••• •••• •••• 123);
            // the step-1 panel keeps the UI mask (masked1).
            maskedImei = if (imei1.isNotBlank()) ImeiData.maskImeiShort(imei1) else "Not saved",
            rawImeiForOptIn = imei1,
            includeImei = persisted.includeImeiInReport,
            format = persisted.exportFormat,
            verdict = buyerVerdict,
            stepSummaries = stepSummaryLines,
            notes = persisted.inspectorNotes,
            attachedPhotoUris = persisted.attachedPhotoUris,
            checklistLines = checklistLines,
            specRows = specSnap?.rows.orEmpty()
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
            modelLookup = modelLookup,
            selectedCheckerId = selectedCheckerId,
            officialCheckerResult = officialResult,
            officialCheckerDateLabel = officialRecord?.let { formatCheckerDate(it.checkedAtEpochMs) },
            blacklistState = blacklistState,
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

    /**
     * W10.4 — phone-age heuristic for the replaced-battery note:
     * years since the ROM build date ([Build.TIME]). An OTA refreshes
     * Build.TIME, so this is a rough proxy — the battery panel labels
     * the health "Estimated" and the note only fires for a 98%+
     * battery with > 300 cycles or an unknown cycle count. Null when
     * the build date is unknown or in the future.
     */
    private fun phoneAgeYearsEstimate(): Float? {
        val buildTime = Build.TIME
        if (buildTime <= 0L) return null
        val now = System.currentTimeMillis()
        if (now <= buildTime) return null
        return ((now - buildTime) / (365.25 * 24 * 3600 * 1000)).toFloat()
    }

    /**
     * W10.4 — persists the completed report snapshot when the wizard
     * reaches the verdict, so the Buyer's report is reproducible from
     * the snapshot even after the live inputs change.
     */
    private fun saveReportSnapshot() {
        val state = uiState.value
        val verdict = state.buyerVerdict
        val snapshot = UsedCheckReportSnapshot(
            grade = verdict.grade.label,
            gradeHeadline = verdict.grade.headline,
            dealBreakers = verdict.dealBreakers,
            negotiationPoints = verdict.negotiationPoints,
            passCount = verdict.passCount,
            failCount = verdict.failCount,
            skipCount = verdict.skipCount,
            untestedCount = verdict.untestedCount,
            batteryHealthPercent = verdict.batteryVerdict.healthPercent,
            batteryCycles = verdict.batteryVerdict.cycles,
            batteryTierLabel = verdict.batteryVerdict.tier.pillLabel,
            specVerdictLabel = verdict.specVerdictLabel,
            specDifferences = verdict.specDifferences,
            imeiMatched = verdict.imeiMatched,
            imeiChecked = verdict.imeiChecked,
            maskedImei = state.buyerReportDocument.maskedImei,
            marketingName = state.buyerReportDocument.marketingName,
            modelCode = state.buyerReportDocument.modelCode,
            notes = state.persisted.inspectorNotes,
            generatedDateLabel = state.buyerReportDocument.generatedDateLabel,
            stepLines = state.buyerReportDocument.stepSummaries
        )
        viewModelScope.launch {
            usedCheckRepository.saveReportSnapshot(snapshot)
        }
    }

    private class FlowWrapper<T>(val flow: kotlinx.coroutines.flow.Flow<T>)

    private data class TelemetryBundle(
        val identity: DeviceIdentitySnapshot?,
        val imei: ImeiData,
        val battery: BatteryInputs,
        val spec: SpecCheckSnapshot?,
        val condition: ConditionReportSnapshot?
    )

    private data class BatteryInputs(
        val telemetry: BatteryTelemetry?,
        val health: BatteryHealthSnapshot?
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

    /**
     * Deep-link entry for the used-check tiles: open the BUYING
     * wizard directly at the step with this [stepId] (e.g.
     * "imei_locks", "battery"). Unknown ids are ignored — the
     * wizard stays on its start screen instead of opening a
     * wrong step.
     */
    fun openStepById(stepId: String) {
        val index = UsedCheckCatalog.stepsFor(UsedCheckMode.BUYING)
            .indexOfFirst { it.id == stepId }
        if (index < 0) return
        viewModelScope.launch {
            usedCheckRepository.setMode(UsedCheckMode.BUYING)
            usedCheckRepository.selectStep(index)
            _phase.value = UsedCheckPhase.STEP
        }
    }

    /**
     * Deep-link entry for the buyer's report tile: open the BUYING
     * wizard directly at the verdict. If no run has completed yet
     * the verdict renders from the empty statuses — every check
     * "Not tested" with a "Run the full checkup" affordance — so
     * it never shows a verdict that was not earned. Deliberately
     * does NOT call startOrResume: that would clear the
     * completedVerdict flag of a finished run.
     */
    fun openVerdict() {
        viewModelScope.launch {
            usedCheckRepository.setMode(UsedCheckMode.BUYING)
            _phase.value = UsedCheckPhase.VERDICT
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
                saveReportSnapshot()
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

    // ---- W10.3: real TAC model lookup, official-checker results, paid blacklist check ----

    /**
     * Runs the offline TAC lookup for the saved IMEI and compares
     * the result with the phone the app runs on (Build values +
     * the real marketing name when known). Only the 8-digit TAC is
     * looked up, on-device; nothing is sent anywhere.
     */
    fun lookupModel() {
        val service = tacLookupService
        val imei = uiState.value.savedImei1
        if (service == null) {
            _modelLookup.value = ModelLookupUiState(reasonLabel = "Lookup unavailable")
            return
        }
        if (imei.isBlank()) {
            _modelLookup.value = ModelLookupUiState(reasonLabel = "No IMEI saved")
            return
        }
        viewModelScope.launch {
            _modelLookup.value = ModelLookupUiState(isLoading = true)
            val marketingName = runCatching {
                deviceIdentityRepository?.observeIdentity()?.firstOrNull()
                    ?.marketingName?.takeIf { it.isNotBlank() }
            }.getOrNull()
            val phone = PhoneIdentity(
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                marketingName = marketingName
            )
            val outcome = service.lookupModel(imei, phone)
            val status = when (outcome.status) {
                ModelMatchStatus.MATCH -> ImeiModelMatchStatus.MATCH
                ModelMatchStatus.DIFFERENT -> ImeiModelMatchStatus.DIFFERENT
                ModelMatchStatus.UNKNOWN -> ImeiModelMatchStatus.UNKNOWN
            }
            val comparedLabel = buildString {
                append("This phone: ")
                if (!marketingName.isNullOrBlank()) append(marketingName).append(" · ")
                append(Build.MODEL.orEmpty().ifBlank { "unknown model" })
            }
            _modelLookup.value = ModelLookupUiState(
                status = status,
                lookupDisplayName = outcome.lookupDisplayName,
                reasonLabel = outcome.reason?.label,
                comparedPhoneLabel = comparedLabel
            )
            _events.emit("Model check (offline): ${status.label}")
        }
    }

    /** The checker (country) the official-checker card shows results for. */
    fun selectChecker(checkerId: String) {
        if (checkerId.isNotBlank()) _selectedCheckerId.value = checkerId
    }

    /**
     * Persists the user-set official-checker result for the saved
     * IMEI (the app cannot read the NEIR SMS reply, so the chips
     * are manual). Stored under a SHA-256 hash of the IMEI — the
     * IMEI itself is never written to the store.
     */
    fun selectOfficialResult(result: ImeiOfficialResult) {
        val imei = uiState.value.savedImei1
        if (imei.isBlank()) return
        val checkerId = _selectedCheckerId.value
        viewModelScope.launch {
            officialCheckerResultsStore?.saveResult(imei, checkerId, officialToStored(result))
            _events.emit("Official result saved: ${result.label}")
        }
    }

    /**
     * Runs the optional paid blacklist check (IMEI.org, user's own
     * key). The UI shows the cost confirmation sheet BEFORE calling
     * this — this function sends the full IMEI to the provider.
     * Only the parsed status + date are kept; the raw provider
     * response is never cached or stored.
     */
    fun runBlacklistCheck() {
        val provider = blacklistProvider
        val imei = uiState.value.savedImei1
        if (imei.isBlank()) {
            viewModelScope.launch { _events.emit("Save an IMEI first") }
            return
        }
        viewModelScope.launch {
            val keys = imeiLookupKeysStore?.readKeys() ?: ImeiLookupKeys()
            if (!keys.hasBlacklistKey) {
                _blacklistLastRun.value = BlacklistResult(
                    status = BlacklistStatus.UNKNOWN,
                    reason = BlacklistFailureReason.NO_KEY
                )
                _events.emit("Add your IMEI.org key in Settings → Profile → IMEI")
                return@launch
            }
            if (provider == null) {
                _events.emit("Blacklist check unavailable")
                return@launch
            }
            _blacklistChecking.value = true
            try {
                val result = provider.check(imei, keys.imeiOrgApiKey, keys.imeiOrgServiceId)
                _blacklistLastRun.value = result
                val stored = when (result.status) {
                    BlacklistStatus.CLEAN -> StoredCheckerResult.VERIFIED
                    BlacklistStatus.BLACKLISTED -> StoredCheckerResult.BLOCKED
                    BlacklistStatus.UNKNOWN -> StoredCheckerResult.UNKNOWN
                }
                officialCheckerResultsStore?.saveResult(imei, BLACKLIST_CHECKER_ID, stored)
                val message = when (result.status) {
                    BlacklistStatus.CLEAN -> "Blacklist check: Clean"
                    BlacklistStatus.BLACKLISTED -> "Blacklist check: Blacklisted"
                    BlacklistStatus.UNKNOWN -> "Blacklist check: Unknown (${result.reason?.label ?: "no reason"})"
                }
                _events.emit(message)
            } finally {
                _blacklistChecking.value = false
            }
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
        private val batteryHealthRepository: BatteryHealthRepository? = null,
        private val deviceIdentityRepository: DeviceIdentityRepository? = null,
        private val imeiStore: ImeiStore? = null,
        private val tacLookupService: TacLookupService? = null,
        private val imeiLookupKeysStore: ImeiLookupKeysStore? = null,
        private val officialCheckerResultsStore: OfficialCheckerResultsStore? = null,
        private val blacklistProvider: ImeiOrgBlacklistProvider? = null,
        private val startInActiveStep: Boolean = false
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return UsedCheckViewModel(
                usedCheckRepository = usedCheckRepository,
                testRepository = testRepository,
                usedPhoneRepository = usedPhoneRepository,
                hardwareRepository = hardwareRepository,
                batteryHealthRepository = batteryHealthRepository,
                deviceIdentityRepository = deviceIdentityRepository,
                imeiStore = imeiStore,
                tacLookupService = tacLookupService,
                imeiLookupKeysStore = imeiLookupKeysStore,
                officialCheckerResultsStore = officialCheckerResultsStore,
                blacklistProvider = blacklistProvider,
                startInActiveStep = startInActiveStep
            ) as T
        }
    }

    companion object {
        /** Default checker (Bangladesh NEIR) — first entry in assets/imei_checkers.json. */
        const val DEFAULT_CHECKER_ID = "bd_neir"

        /** Checker id under which paid blacklist statuses are stored. */
        const val BLACKLIST_CHECKER_ID = "imei_org_blacklist"

        private fun storedToBlacklistStatus(stored: StoredCheckerResult): BlacklistStatus? = when (stored) {
            StoredCheckerResult.VERIFIED -> BlacklistStatus.CLEAN
            StoredCheckerResult.BLOCKED -> BlacklistStatus.BLACKLISTED
            StoredCheckerResult.UNKNOWN -> BlacklistStatus.UNKNOWN
            // NEIR-only chip; a blacklist row never stores it.
            StoredCheckerResult.NOT_REGISTERED -> null
        }

        private fun storedToOfficialResult(stored: StoredCheckerResult): ImeiOfficialResult = when (stored) {
            StoredCheckerResult.VERIFIED -> ImeiOfficialResult.VERIFIED
            StoredCheckerResult.NOT_REGISTERED -> ImeiOfficialResult.NOT_REGISTERED
            StoredCheckerResult.BLOCKED -> ImeiOfficialResult.BLOCKED
            StoredCheckerResult.UNKNOWN -> ImeiOfficialResult.UNKNOWN
        }

        private fun officialToStored(result: ImeiOfficialResult): StoredCheckerResult = when (result) {
            ImeiOfficialResult.VERIFIED -> StoredCheckerResult.VERIFIED
            ImeiOfficialResult.NOT_REGISTERED -> StoredCheckerResult.NOT_REGISTERED
            ImeiOfficialResult.BLOCKED -> StoredCheckerResult.BLOCKED
            ImeiOfficialResult.UNKNOWN -> StoredCheckerResult.UNKNOWN
        }

        private fun formatCheckerDate(epochMs: Long): String =
            SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(epochMs))
    }
}
