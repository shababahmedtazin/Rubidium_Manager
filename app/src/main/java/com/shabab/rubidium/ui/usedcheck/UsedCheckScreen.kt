package com.shabab.rubidium.ui.usedcheck

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.model.StepLedStatus
import com.shabab.rubidium.data.model.UsedCheckMode
import com.shabab.rubidium.data.model.UsedCheckStepDef
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.lab.tests.HardwareTestLiveContent
import com.shabab.rubidium.ui.lab.tests.TestScaffold
import com.shabab.rubidium.ui.now.NowAddImeiSheet

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsedCheckScreen(
    viewModel: UsedCheckViewModel,
    onBack: () -> Unit,
    onOpenSpecCheck: () -> Unit,
    onOpenConditionReport: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** W10.4 — the real utility repository for the charger dialog. Null = preview fallback. */
    utilityRepository: UtilityRepository? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeTestSession.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var showWhatToBringSheet by rememberSaveable { mutableStateOf(false) }
    var showAddImeiSheet by rememberSaveable { mutableStateOf(false) }
    var showCheckersSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        if (!viewModel.previousStepOrStart()) {
            onBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.hideImeis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.hideImeis()
        }
    }

    val butterHue = colors.filesHue
    val headerTitle = when (uiState.phase) {
        UsedCheckPhase.START -> "Used phone check"
        UsedCheckPhase.STEP -> uiState.activeStep.title
        UsedCheckPhase.VERDICT -> "Buyer verdict"
    }
    val headerOverline = when (uiState.phase) {
        UsedCheckPhase.START -> "${uiState.persisted.mode.label} guide"
        UsedCheckPhase.STEP -> "Step ${uiState.activeStep.stepNumber} of ${uiState.steps.size} · ${uiState.persisted.mode.label}"
        UsedCheckPhase.VERDICT -> "${uiState.buyerVerdict.passCount} pass · ${uiState.buyerVerdict.failCount} fail · ${uiState.buyerVerdict.skipCount} skip"
    }

    InkLazyScaffold(
        title = headerTitle,
        overline = headerOverline,
        plateHue = butterHue,
        expandedTitleMaxLines = 2,
        titleTestTag = "used_check_plate_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "used_check_back_btn",
                onClick = {
                    triggerHaptic(false)
                    if (!viewModel.previousStepOrStart()) {
                        onBack()
                    }
                }
            )
        },
        modifier = modifier
    ) {
        when (uiState.phase) {
            UsedCheckPhase.START -> {
                item(key = "used_check_mode_seg") {
                    Segmented(
                        options = listOf(
                            UsedCheckMode.BUYING to UsedCheckMode.BUYING.label,
                            UsedCheckMode.SELLING to UsedCheckMode.SELLING.label
                        ),
                        selected = uiState.persisted.mode,
                        onSelect = viewModel::selectMode,
                        testTagPrefix = "used_check_mode"
                    )
                }

                item(key = "used_check_start_hero") {
                    UsedCheckStartHeroPanel(
                        uiState = uiState,
                        onStartOrResume = viewModel::startOrResumeWizard,
                        onStartFresh = viewModel::startFreshRun,
                        onOpenWhatToBring = { showWhatToBringSheet = true }
                    )
                }

                item(key = "used_check_steps_header") {
                    SectionHeader(
                        title = "${uiState.steps.size} guided steps",
                        actionLabel = "${uiState.completedStepsCount}/${uiState.steps.size} done",
                        actionColor = colors.filesHue
                    )
                }

                itemsIndexed(
                    items = uiState.steps,
                    key = { _, step -> "start_step_${uiState.persisted.mode.name}_${step.id}" }
                ) { index, step ->
                    UsedCheckStepOverviewPanel(
                        step = step,
                        ledStatus = uiState.stepStatuses[step.id] ?: StepLedStatus.PENDING,
                        onClick = { viewModel.selectStep(index) }
                    )
                }
            }

            UsedCheckPhase.STEP -> {
                item(key = "used_check_step_nav") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        SegBar(
                            progress = (uiState.activeStepIndex + 1f) / uiState.steps.size.coerceAtLeast(1).toFloat(),
                            hue = butterHue,
                            height = sizes.segBarHeight,
                            modifier = Modifier.testTag("used_check_step_progress")
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            contentPadding = PaddingValues(vertical = spacing.xs)
                        ) {
                            itemsIndexed(
                                items = uiState.steps,
                                key = { _, step -> "chip_${uiState.persisted.mode.name}_${step.id}" }
                            ) { idx, step ->
                                val led = uiState.stepStatuses[step.id] ?: StepLedStatus.PENDING
                                Chip(
                                    label = "${step.stepNumber}. ${step.title}",
                                    selected = idx == uiState.activeStepIndex,
                                    selectedColor = colors.ink,
                                    leadingDotColor = stepLedColor(led),
                                    testTag = "used_check_step_chip_$idx",
                                    onClick = { viewModel.selectStep(idx) }
                                )
                            }
                        }
                    }
                }

                item(key = "used_check_step_intro_${uiState.activeStep.id}") {
                    Panel(
                        hue = null,
                        testTag = "used_check_step_summary_panel"
                    ) {
                        Text(
                            text = uiState.activeStep.summary,
                            style = typography.body,
                            color = colors.ink
                        )
                        if (uiState.activeStep.autoTestIds.isNotEmpty()) {
                            Spacer(Modifier.height(spacing.md))
                            InkButton(
                                text = "Run step tests (${uiState.activeStep.autoTestIds.size})",
                                testTag = "used_check_run_step_tests_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = butterHue,
                                icon = Icons.Rounded.PlayArrow,
                                onClick = {
                                    triggerHaptic(false)
                                    viewModel.launchStepTestSequence(uiState.activeStep)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                val activeKind = uiState.activeStep.kind
                if (activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.BODY_WATER ||
                    activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.SCREEN_TESTS ||
                    activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.BATTERY ||
                    activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.CAMERAS_FLASH ||
                    activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.AUDIO_BUTTONS ||
                    activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.BIOMETRICS_SENSORS ||
                    activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.CONNECTIVITY_SIM ||
                    activeKind == com.shabab.rubidium.data.model.UsedCheckStepKind.SPEC_CHECK
                ) {
                    item(key = "used_check_step_body_${uiState.activeStep.id}") {
                        when (activeKind) {
                            com.shabab.rubidium.data.model.UsedCheckStepKind.BODY_WATER -> BodyAndWaterStepContent(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onSetStatus = viewModel::setCheckStatus,
                                onAttachPhotoUri = viewModel::attachPhotoUri,
                                onRemovePhotoUri = viewModel::removePhotoUri
                            )
                            com.shabab.rubidium.data.model.UsedCheckStepKind.SCREEN_TESTS -> ScreenTestsStepContent(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onRunTestItem = viewModel::launchSingleItemTest,
                                onSetStatus = viewModel::setCheckStatus
                            )
                            com.shabab.rubidium.data.model.UsedCheckStepKind.BATTERY -> BatteryVerdictStepContent(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onSetStatus = viewModel::setCheckStatus,
                                onRunChargeCheckItem = viewModel::launchSingleItemTest,
                                onShowMessage = onShowSnackbar,
                                utilityRepository = utilityRepository
                            )
                            com.shabab.rubidium.data.model.UsedCheckStepKind.CAMERAS_FLASH -> CamerasAndFlashStepBody(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onRunTestItem = viewModel::launchSingleItemTest,
                                onSetStatus = viewModel::setCheckStatus
                            )
                            com.shabab.rubidium.data.model.UsedCheckStepKind.AUDIO_BUTTONS -> AudioAndButtonsStepBody(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onRunTestItem = viewModel::launchSingleItemTest,
                                onSetStatus = viewModel::setCheckStatus
                            )
                            com.shabab.rubidium.data.model.UsedCheckStepKind.BIOMETRICS_SENSORS -> BiometricsAndSensorsStepBody(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onRunTestItem = viewModel::launchSingleItemTest,
                                onSetStatus = viewModel::setCheckStatus
                            )
                            com.shabab.rubidium.data.model.UsedCheckStepKind.CONNECTIVITY_SIM -> ConnectivityAndSimStepBody(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onRunTestItem = viewModel::launchSingleItemTest,
                                onSetStatus = viewModel::setCheckStatus
                            )
                            com.shabab.rubidium.data.model.UsedCheckStepKind.SPEC_CHECK -> SpecCheckResultStepBody(
                                step = uiState.activeStep,
                                uiState = uiState,
                                onOpenSpecCheck = onOpenSpecCheck,
                                onSetStatus = viewModel::setCheckStatus
                            )
                            else -> Unit
                        }
                    }
                } else {
                    item(key = "used_check_step_special_${uiState.activeStep.id}") {
                        UsedCheckStepSpecialHeader(
                            step = uiState.activeStep,
                            uiState = uiState,
                            onToggleImeiReveal = viewModel::toggleImeiReveal,
                            onOpenAddImeiSheet = { showAddImeiSheet = true },
                            onUpdateBoxImei = viewModel::updateBoxImeiInput,
                            onOpenCheckersSheet = { showCheckersSheet = true },
                            onLookupModel = viewModel::lookupModel,
                            onSelectChecker = viewModel::selectChecker,
                            onSelectOfficialResult = viewModel::selectOfficialResult,
                            onRunBlacklistCheck = viewModel::runBlacklistCheck,
                            onAttachPhotoUri = viewModel::attachPhotoUri,
                            onRemovePhotoUri = viewModel::removePhotoUri,
                            onRunChargeTest = {
                                val batteryStep = uiState.steps.firstOrNull { it.id == "battery" }
                                val chargeItem = batteryStep?.items?.firstOrNull { it.id == "charger" }
                                if (chargeItem != null) {
                                    viewModel.launchSingleItemTest(chargeItem)
                                }
                            },
                            onOpenSpecCheck = onOpenSpecCheck,
                            onOpenConditionReport = onOpenConditionReport,
                            onSelectFormat = viewModel::setExportFormat,
                            onToggleIncludeImei = viewModel::setIncludeImeiInReport,
                            onSaveSellingReport = { viewModel.saveSellingConditionReport(context) },
                            onShareSellingReport = { viewModel.shareSellingConditionReport(context) },
                            onShowMessage = onShowSnackbar
                        )
                    }

                    items(
                        items = uiState.activeStep.items,
                        key = { item -> "check_${uiState.persisted.mode.name}_${item.id}" }
                    ) { item ->
                        val status = uiState.activeCheckStatuses[item.id]
                            ?: com.shabab.rubidium.data.model.UsedCheckStatus.UNTESTED
                        val note = uiState.persisted.checkNotes[item.id]
                        UsedCheckCheckItemPanel(
                            item = item,
                            status = status,
                            note = note,
                            onSetStatus = { next -> viewModel.setCheckStatus(item.id, next) },
                            onRunLinkedTest = item.linkedTestId?.let {
                                { viewModel.launchSingleItemTest(item) }
                            }
                        )
                    }
                }

                item(key = "used_check_step_footer") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = if (uiState.activeStepIndex > 0) "Previous" else "Overview",
                            testTag = "used_check_prev_step_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = {
                                triggerHaptic(false)
                                viewModel.previousStepOrStart()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val isLastStep = uiState.activeStepIndex >= uiState.steps.lastIndex
                        val nextLabel = when {
                            !isLastStep -> "Next step"
                            uiState.persisted.mode == UsedCheckMode.BUYING -> "See verdict"
                            else -> "Finish"
                        }
                        InkButton(
                            text = nextLabel,
                            testTag = "used_check_next_step_btn",
                            variant = InkButtonVariant.INK,
                            onClick = {
                                triggerHaptic(false)
                                if (isLastStep && uiState.persisted.mode == UsedCheckMode.SELLING) {
                                    viewModel.goToStartScreen()
                                    onShowSnackbar("Selling checklist updated")
                                } else {
                                    viewModel.nextStepOrVerdict()
                                }
                            },
                            modifier = Modifier.weight(1.3f)
                        )
                    }
                }
            }

            UsedCheckPhase.VERDICT -> {
                item(key = "used_check_verdict_hero") {
                    UsedCheckVerdictHeroPanel(uiState = uiState)
                }

                item(key = "used_check_dealbreakers") {
                    UsedCheckDealBreakersPanel(dealBreakers = uiState.buyerVerdict.dealBreakers)
                }

                item(key = "used_check_negotiation") {
                    UsedCheckNegotiationPanel(points = uiState.buyerVerdict.negotiationPoints)
                }

                item(key = "used_check_verdict_export") {
                    UsedCheckVerdictExportPanel(
                        uiState = uiState,
                        onUpdateNotes = viewModel::setInspectorNotes,
                        onSelectFormat = viewModel::setExportFormat,
                        onToggleIncludeImei = viewModel::setIncludeImeiInReport,
                        onSaveReport = { viewModel.saveBuyerReport(context) },
                        onShareReport = { viewModel.shareBuyerReport(context) },
                        onRunRemainingCheckup = viewModel::runFullCheckupForSkipped
                    )
                }
            }
        }
    }

    val currentSession = activeSession
    val currentDef = currentSession?.activeDef
    if (currentSession != null && currentDef != null) {
        val suiteItem = uiState.suiteState.items.firstOrNull { it.def.id == currentDef.id }
        TestScaffold(
            test = currentDef,
            previousResult = suiteItem?.latestResult,
            isSupported = suiteItem?.isSupported ?: true,
            wizardStepNumber = currentSession.stepNumber,
            wizardTotalSteps = currentSession.totalSteps,
            onComplete = viewModel::recordActiveTestResult,
            onPauseOrExit = viewModel::dismissTestSession,
            liveContent = {
                HardwareTestLiveContent(
                    testId = currentDef.id,
                    benchmarkHistory = uiState.suiteState.benchmarkHistory
                )
            }
        )
    }

    if (showWhatToBringSheet) {
        InfoSheet(
            title = "What to bring",
            subtitle = "Pre-inspection checklist",
            explanation = "Bring four things to get a complete reading:\n\n" +
                "1. Your own active SIM card to test carrier lock, signal bars, and a call.\n" +
                "2. A charger & USB-C cable (or power bank) to test fast charging.\n" +
                "3. Headphones (USB-C or 3.5 mm) to check audio output and inline mic.\n" +
                "4. A plain white wall or sheet of paper to spot camera lens dust or dark spots.",
            onDismiss = { showWhatToBringSheet = false }
        )
    }

    if (showAddImeiSheet) {
        NowAddImeiSheet(
            initialImei1 = uiState.savedImei1,
            initialImei2 = uiState.savedImei2,
            onSave = { imei1, imei2 ->
                viewModel.saveImeis(imei1, imei2) { ok, msg ->
                    onShowSnackbar(msg)
                    if (ok) showAddImeiSheet = false
                }
            },
            onOpenDialerFeedback = onShowSnackbar,
            onDismiss = { showAddImeiSheet = false }
        )
    }

    if (showCheckersSheet) {
        ImeiOnlineCheckersSheet(
            checkerUrls = uiState.persisted.imeiCheckerUrls,
            onOpenCheckerUrl = { url ->
                viewModel.markOnlineImeiChecked()
                val opened = runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.isSuccess
                if (!opened) {
                    onShowSnackbar("No browser available to open $url")
                }
                showCheckersSheet = false
            },
            onAddCheckerUrl = viewModel::addCheckerUrl,
            onRemoveCheckerUrl = viewModel::removeCheckerUrl,
            onDismiss = { showCheckersSheet = false }
        )
    }
}

@Composable
private fun UsedCheckStartHeroPanel(
    uiState: UsedCheckUiState,
    onStartOrResume: () -> Unit,
    onStartFresh: () -> Unit,
    onOpenWhatToBring: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val mode = uiState.persisted.mode
    val completed = uiState.completedStepsCount
    val total = uiState.steps.size.coerceAtLeast(1)

    Panel(
        hue = colors.filesHue,
        testTag = "used_check_start_hero_panel"
    ) {
        val fg = LocalContentColor.current
        val mutedFg = colors.mutedOn(colors.filesHue, fg)
        Numeral(
            text = "$total",
            unit = "steps",
            size = NumeralSize.DISPLAY_72,
            color = fg,
            modifier = Modifier.testTag("used_check_hero_numeral")
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = mode.durationEstimate,
            style = typography.panelTitle,
            color = fg,
            modifier = Modifier.testTag("used_check_hero_estimate")
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = mode.subtitle,
            style = typography.body,
            color = mutedFg
        )
        Spacer(Modifier.height(spacing.md))
        SegBar(
            progress = completed.toFloat() / total.toFloat(),
            hue = fg,
            trackColor = fg.copy(alpha = 0.22f),
            height = sizes.segBarHeight,
            modifier = Modifier.testTag("used_check_start_progress")
        )
        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = if (uiState.persisted.hasStarted) "Resume ($completed/$total)" else "Start",
            testTag = "used_check_start_btn",
            variant = InkButtonVariant.INK,
            icon = Icons.Rounded.PlayArrow,
            onClick = {
                triggerHaptic(false)
                onStartOrResume()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InkButton(
                text = "What to bring",
                testTag = "used_check_what_to_bring_btn",
                variant = InkButtonVariant.TEXT,
                icon = Icons.Rounded.Info,
                onClick = {
                    triggerHaptic(false)
                    onOpenWhatToBring()
                },
                modifier = Modifier.weight(1f)
            )
            if (uiState.persisted.hasStarted) {
                InkButton(
                    text = "Start fresh",
                    testTag = "used_check_start_fresh_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Refresh,
                    compact = true,
                    onClick = {
                        triggerHaptic(false)
                        onStartFresh()
                    }
                )
            }
        }
    }
}

@Composable
private fun UsedCheckStepOverviewPanel(
    step: UsedCheckStepDef,
    ledStatus: StepLedStatus,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(
        hue = null,
        testTag = "used_check_start_step_${step.id}",
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(
                    color = stepLedColor(ledStatus),
                    modifier = Modifier.testTag("used_check_start_led_${step.id}")
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${step.stepNumber}. ${step.title}",
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = step.summary,
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
            Spacer(Modifier.width(spacing.sm))
            LabPill(
                text = ledStatus.label,
                hue = stepPillHue(ledStatus)
            )
        }
    }
}

@Composable
private fun stepLedColor(status: StepLedStatus?): Color {
    val colors = RubidiumTheme.colors
    return when (status) {
        StepLedStatus.PASS -> colors.cleanHue
        StepLedStatus.FAIL -> colors.danger
        StepLedStatus.WARN -> colors.warn
        StepLedStatus.IN_PROGRESS -> colors.filesHue
        StepLedStatus.PENDING, null -> colors.muted
    }
}

@Composable
private fun stepPillHue(status: StepLedStatus?): Color {
    val colors = RubidiumTheme.colors
    return when (status) {
        StepLedStatus.PASS -> colors.cleanHue
        StepLedStatus.FAIL -> colors.danger
        StepLedStatus.WARN -> colors.warn
        StepLedStatus.IN_PROGRESS -> colors.filesHue
        StepLedStatus.PENDING, null -> colors.well
    }
}
