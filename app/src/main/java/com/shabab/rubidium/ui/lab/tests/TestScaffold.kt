package com.shabab.rubidium.ui.lab.tests

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shabab.rubidium.data.model.HardwareTestDef
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.LivingClock
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import kotlinx.coroutines.delay

enum class TestStage {
    INTRO,
    LIVE
}

private val LONG_RUNNING_TEST_IDS: Set<String> = setOf(
    "burn_in_check",
    "gps",
    "bluetooth_module",
    "acoustic_loopback",
    "microphone",
    "headset_microphone",
    "camera_preview"
)

@Stable
interface TestLiveScope {
    val chromeVisible: Boolean
    fun suggestPass(note: String? = null, measuredValues: Map<String, String> = emptyMap())
    fun completeTest(status: TestStatus, note: String? = null, measuredValues: Map<String, String> = emptyMap())
    fun markHardwareUnsupported(unsupported: Boolean = true)
    fun revealControls(keepVisible: Boolean = false)
    fun hideControls()
    fun notifyInteraction()
}

@Composable
fun TestScaffold(
    test: HardwareTestDef,
    previousResult: TestResult?,
    isSupported: Boolean,
    wizardStepNumber: Int?,
    wizardTotalSteps: Int?,
    onComplete: (status: TestStatus, note: String?, measuredValues: Map<String, String>) -> Unit,
    onPauseOrExit: () -> Unit,
    autoSuggestedStatus: TestStatus? = null,
    initialStage: TestStage = TestStage.INTRO,
    liveContent: @Composable TestLiveScope.() -> Unit
) {
    val triggerHaptic = rememberInstrumentHaptic()
    val handleExit: () -> Unit = {
        triggerHaptic(false)
        onPauseOrExit()
    }
    var activeStage by rememberSaveable(test.id, wizardStepNumber) { mutableStateOf(initialStage) }

    Dialog(
        onDismissRequest = handleExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = handleExit)

        ImmersiveTestEffect(
            enabled = activeStage == TestStage.LIVE && test.isFullscreenImmersive,
            keepScreenOn = activeStage == TestStage.LIVE
        )

        TestScaffoldBody(
            test = test,
            previousResult = previousResult,
            isSupported = isSupported,
            wizardStepNumber = wizardStepNumber,
            wizardTotalSteps = wizardTotalSteps,
            onComplete = onComplete,
            onPauseOrExit = onPauseOrExit,
            autoSuggestedStatus = autoSuggestedStatus,
            initialStage = initialStage,
            onStageChanged = { activeStage = it },
            liveContent = liveContent
        )
    }
}

@Composable
fun TestScaffoldBody(
    test: HardwareTestDef,
    previousResult: TestResult?,
    isSupported: Boolean,
    wizardStepNumber: Int?,
    wizardTotalSteps: Int?,
    onComplete: (status: TestStatus, note: String?, measuredValues: Map<String, String>) -> Unit,
    onPauseOrExit: () -> Unit,
    autoSuggestedStatus: TestStatus? = null,
    initialStage: TestStage = TestStage.INTRO,
    swipeHint: String? = null,
    isActivePage: Boolean = true,
    onStageChanged: (TestStage) -> Unit = {},
    liveContent: @Composable TestLiveScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var stage by rememberSaveable(test.id, wizardStepNumber) { mutableStateOf(initialStage) }
    var suggestedNote by remember(test.id, wizardStepNumber) { mutableStateOf<String?>(null) }
    var suggestedValues by remember(test.id, wizardStepNumber) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var liveSuggestedStatus by remember(test.id, wizardStepNumber) { mutableStateOf(autoSuggestedStatus) }

    var chromeVisible by remember(test.id, wizardStepNumber, stage) { mutableStateOf(true) }
    var keepChromeVisible by remember(test.id, wizardStepNumber, stage) { mutableStateOf(false) }
    var autoHideTick by remember(test.id, wizardStepNumber, stage) { mutableIntStateOf(0) }
    var hardwareUnsupported by remember(test.id, wizardStepNumber, stage) { mutableStateOf(false) }

    val effectiveSuggestion = liveSuggestedStatus ?: autoSuggestedStatus
    val isWizard = wizardStepNumber != null && wizardTotalSteps != null

    LaunchedEffect(stage) {
        onStageChanged(stage)
    }

    DisposableEffect(stage, test.id, test.group, test.isFullscreenImmersive) {
        val shouldSuppressLivingClock = stage == TestStage.LIVE && (
            test.group == TestGroup.PERFORMANCE ||
                test.isFullscreenImmersive ||
                test.id in LONG_RUNNING_TEST_IDS
            )
        if (shouldSuppressLivingClock) {
            LivingClock.acquireSuppression()
            onDispose { LivingClock.releaseSuppression() }
        } else {
            onDispose { }
        }
    }

    LaunchedEffect(stage, chromeVisible, keepChromeVisible, autoHideTick, test.isFullscreenImmersive) {
        if (test.isFullscreenImmersive && stage == TestStage.LIVE && chromeVisible && !keepChromeVisible) {
            delay(2_000L)
            chromeVisible = false
        }
    }

    val liveScope = remember(test.id, wizardStepNumber) {
        object : TestLiveScope {
            override val chromeVisible: Boolean
                get() = chromeVisible

            override fun suggestPass(note: String?, measuredValues: Map<String, String>) {
                val firstPassSuggestion = liveSuggestedStatus != TestStatus.PASS
                liveSuggestedStatus = TestStatus.PASS
                if (note != null) suggestedNote = note
                if (measuredValues.isNotEmpty()) suggestedValues = measuredValues
                if (firstPassSuggestion) {
                    keepChromeVisible = true
                    chromeVisible = true
                }
            }

            override fun completeTest(status: TestStatus, note: String?, measuredValues: Map<String, String>) {
                onComplete(
                    status,
                    note ?: suggestedNote,
                    if (measuredValues.isNotEmpty()) measuredValues else suggestedValues
                )
            }

            override fun markHardwareUnsupported(unsupported: Boolean) {
                hardwareUnsupported = unsupported
                if (unsupported) {
                    keepChromeVisible = true
                    chromeVisible = true
                }
            }

            override fun revealControls(keepVisible: Boolean) {
                keepChromeVisible = keepVisible
                chromeVisible = true
                autoHideTick += 1
            }

            override fun hideControls() {
                keepChromeVisible = false
                chromeVisible = false
            }

            override fun notifyInteraction() {
                autoHideTick += 1
            }
        }
    }

    val handleExit: () -> Unit = {
        triggerHaptic(false)
        onPauseOrExit()
    }

    if (stage == TestStage.LIVE && test.isFullscreenImmersive) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper)
                .testTag("test_scaffold_${test.id}")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                liveScope.liveContent()
            }

            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                TestScaffoldTopBar(
                    test = test,
                    isWizard = isWizard,
                    wizardStepNumber = wizardStepNumber,
                    wizardTotalSteps = wizardTotalSteps,
                    swipeHint = swipeHint,
                    isActivePage = isActivePage,
                    applyStatusBarInsets = true,
                    onExit = handleExit
                )
            }

            AnimatedVisibility(
                visible = !chromeVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = spacing.gap, vertical = spacing.sm)
            ) {
                InkButton(
                    text = "Controls",
                    testTag = "test_scaffold_reveal_chrome_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Tune,
                    compact = true,
                    onClick = {
                        triggerHaptic(false)
                        liveScope.revealControls(keepVisible = false)
                    }
                )
            }

            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                TestScaffoldActionBar(
                    effectiveSuggestion = effectiveSuggestion,
                    hardwareUnsupported = hardwareUnsupported,
                    isActivePage = isActivePage,
                    inactiveSuffix = "_inactive_${wizardStepNumber ?: 0}",
                    applyNavBarInsets = true,
                    onFail = {
                        triggerHaptic(false)
                        onComplete(TestStatus.FAIL, suggestedNote, suggestedValues)
                    },
                    onSkip = {
                        triggerHaptic(false)
                        onComplete(TestStatus.SKIPPED, suggestedNote, suggestedValues)
                    },
                    onPass = {
                        triggerHaptic(false)
                        onComplete(TestStatus.PASS, suggestedNote, suggestedValues)
                    },
                    onNotSupported = {
                        triggerHaptic(false)
                        onComplete(TestStatus.NOT_SUPPORTED, suggestedNote ?: "Hardware not on device", suggestedValues)
                    }
                )
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("test_scaffold_${test.id}")
        ) {
            TestScaffoldTopBar(
                test = test,
                isWizard = isWizard,
                wizardStepNumber = wizardStepNumber,
                wizardTotalSteps = wizardTotalSteps,
                swipeHint = swipeHint,
                isActivePage = isActivePage,
                applyStatusBarInsets = false,
                onExit = handleExit
            )

                when (stage) {
                    TestStage.INTRO -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(
                                horizontal = spacing.pagePadding,
                                vertical = spacing.gap
                            ),
                            verticalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            item(key = "intro_hero") {
                                Panel(testTag = "test_scaffold_intro_panel") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ShapeTile(
                                            icon = hardwareTestIcon(test.id),
                                            shape = test.shape,
                                            hue = colors.hardwareHue,
                                            size = sizes.shapeTileLarge,
                                            contentDescription = test.title
                                        )
                                        Spacer(Modifier.width(spacing.gap))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                                            ) {
                                                LabPill(text = test.group.title, hue = colors.well)
                                                if (!isSupported) {
                                                    LabPill(text = TestStatus.NOT_SUPPORTED.label, hue = colors.well)
                                                }
                                            }
                                            Text(
                                                text = test.shortDescription,
                                                style = typography.panelTitle,
                                                color = colors.ink
                                            )
                                            val lastStatusText = previousResult?.let {
                                                "${it.status.label} · ${formatLastRunTime(it.timestamp)}"
                                            } ?: "Not yet run"
                                            Text(
                                                text = lastStatusText,
                                                style = typography.label,
                                                color = colors.muted
                                            )
                                        }
                                    }
                                }
                            }

                            if (!isSupported) {
                                item(key = "intro_unsupported_banner") {
                                    AvailabilityBanner(
                                        availability = LabAvailability.Unsupported,
                                        testTag = "test_scaffold_unsupported"
                                    )
                                }
                            }

                            item(key = "intro_what_it_checks") {
                                Panel {
                                    Text(
                                        text = "What it checks",
                                        style = typography.panelTitle,
                                        color = colors.ink
                                    )
                                    Spacer(Modifier.height(spacing.xs))
                                    Text(
                                        text = test.whatItChecks,
                                        style = typography.body,
                                        color = colors.muted,
                                        modifier = Modifier.testTag("test_scaffold_what_it_checks")
                                    )
                                }
                            }

                            item(key = "intro_requirements") {
                                Panel {
                                    Text(
                                        text = "Requirements",
                                        style = typography.panelTitle,
                                        color = colors.ink
                                    )
                                    Spacer(Modifier.height(spacing.sm))
                                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                        test.requirements.forEachIndexed { idx, req ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .then(
                                                        if (idx == 0) Modifier.testTag("test_scaffold_first_tip")
                                                        else Modifier
                                                    ),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                                            ) {
                                                SignalDot(color = colors.hardwareHue)
                                                Text(
                                                    text = req,
                                                    style = typography.body,
                                                    color = colors.ink,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val tagSuffix = if (isActivePage) "" else "_inactive_${wizardStepNumber ?: 0}"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface)
                                .padding(horizontal = spacing.pagePadding, vertical = spacing.md)
                                .testTag("test_scaffold_intro_bar$tagSuffix"),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = if (isSupported) "Skip" else "Back to hub",
                                testTag = "test_scaffold_intro_skip_btn$tagSuffix",
                                variant = InkButtonVariant.TEXT,
                                icon = if (isSupported) Icons.Rounded.SkipNext else null,
                                onClick = {
                                    triggerHaptic(false)
                                    if (isSupported) {
                                        onComplete(TestStatus.SKIPPED, "Skipped on intro", emptyMap())
                                    } else {
                                        onPauseOrExit()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "Start",
                                testTag = "test_scaffold_start_btn$tagSuffix",
                                variant = InkButtonVariant.INK,
                                icon = Icons.Rounded.PlayArrow,
                                enabled = isSupported,
                                onClick = {
                                    triggerHaptic(false)
                                    stage = TestStage.LIVE
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    TestStage.LIVE -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            liveScope.liveContent()
                        }

                        TestScaffoldActionBar(
                            effectiveSuggestion = effectiveSuggestion,
                            hardwareUnsupported = hardwareUnsupported,
                            isActivePage = isActivePage,
                            inactiveSuffix = "_inactive_${wizardStepNumber ?: 0}",
                            applyNavBarInsets = false,
                            onFail = {
                                triggerHaptic(false)
                                onComplete(TestStatus.FAIL, suggestedNote, suggestedValues)
                            },
                            onSkip = {
                                triggerHaptic(false)
                                onComplete(TestStatus.SKIPPED, suggestedNote, suggestedValues)
                            },
                            onPass = {
                                triggerHaptic(false)
                                onComplete(TestStatus.PASS, suggestedNote, suggestedValues)
                            },
                            onNotSupported = {
                                triggerHaptic(false)
                                onComplete(TestStatus.NOT_SUPPORTED, suggestedNote ?: "Hardware not on device", suggestedValues)
                            }
                        )
                    }
                }
            }
        }
    }

@Composable
private fun TestScaffoldTopBar(
    test: HardwareTestDef,
    isWizard: Boolean,
    wizardStepNumber: Int?,
    wizardTotalSteps: Int?,
    swipeHint: String? = null,
    isActivePage: Boolean = true,
    applyStatusBarInsets: Boolean,
    onExit: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val tagSuffix = if (isActivePage) "" else "_inactive_${wizardStepNumber ?: 0}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .then(if (applyStatusBarInsets) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
            .padding(horizontal = spacing.pagePadding, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isWizard && wizardStepNumber != null && wizardTotalSteps != null) {
                        val base = "$wizardStepNumber of $wizardTotalSteps"
                        if (!swipeHint.isNullOrBlank()) "$base · $swipeHint" else base
                    } else {
                        test.group.title
                    },
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(
                        (if (isWizard) "hw_test_wizard_progress" else "test_scaffold_group_label") + tagSuffix
                    )
                )
                Text(
                    text = test.title,
                    style = typography.title,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("test_scaffold_title$tagSuffix")
                )
            }
            Spacer(Modifier.width(spacing.sm))
            InkButton(
                text = if (isWizard) "Pause" else "Close",
                testTag = "test_scaffold_close_btn$tagSuffix",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Close,
                compact = true,
                onClick = onExit
            )
        }

        if (isWizard && wizardStepNumber != null && wizardTotalSteps != null && wizardTotalSteps > 0) {
            SegBar(
                progress = wizardStepNumber.toFloat() / wizardTotalSteps.toFloat(),
                hue = colors.hardwareHue
            )
        }
    }
}

@Composable
private fun TestScaffoldActionBar(
    effectiveSuggestion: TestStatus?,
    hardwareUnsupported: Boolean = false,
    isActivePage: Boolean = true,
    inactiveSuffix: String = "_inactive",
    applyNavBarInsets: Boolean,
    onFail: () -> Unit,
    onSkip: () -> Unit,
    onPass: () -> Unit,
    onNotSupported: () -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val tagSuffix = if (isActivePage) "" else inactiveSuffix

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .then(if (applyNavBarInsets) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
            .padding(horizontal = spacing.pagePadding, vertical = spacing.md)
            .testTag("test_scaffold_action_bar$tagSuffix"),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        if (hardwareUnsupported) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InkButton(
                    text = "Skip",
                    testTag = "test_scaffold_skip_btn$tagSuffix",
                    variant = InkButtonVariant.TEXT,
                    compact = true,
                    onClick = onSkip,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Not supported",
                    testTag = "test_scaffold_not_supported_btn$tagSuffix",
                    variant = InkButtonVariant.INK,
                    compact = true,
                    onClick = onNotSupported,
                    modifier = Modifier.weight(1.4f)
                )
            }
        } else {
            if (effectiveSuggestion == TestStatus.PASS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_scaffold_looks_good_badge$tagSuffix"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    SignalDot(color = colors.cleanHue)
                    Text(
                        text = "Looks good — Pass preselected",
                        style = typography.label,
                        color = colors.ink
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InkButton(
                    text = "Fail",
                    testTag = "test_scaffold_fail_btn$tagSuffix",
                    variant = InkButtonVariant.QUIET,
                    hue = colors.danger,
                    compact = true,
                    onClick = onFail,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Skip",
                    testTag = "test_scaffold_skip_btn$tagSuffix",
                    variant = InkButtonVariant.TEXT,
                    compact = true,
                    onClick = onSkip,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Pass",
                    testTag = "test_scaffold_pass_btn$tagSuffix",
                    variant = if (effectiveSuggestion == TestStatus.PASS) {
                        InkButtonVariant.SIGNAL
                    } else {
                        InkButtonVariant.INK
                    },
                    hue = if (effectiveSuggestion == TestStatus.PASS) colors.cleanHue else null,
                    icon = if (effectiveSuggestion == TestStatus.PASS) Icons.Rounded.CheckCircle else null,
                    compact = true,
                    onClick = onPass,
                    modifier = Modifier.weight(1.2f)
                )
            }
        }
    }
}
