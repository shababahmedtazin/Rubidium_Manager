package com.shabab.rubidium.ui.lab.tests

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.BenchmarkRunEntry
import com.shabab.rubidium.data.model.DiagnosticPreset
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestDef
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.LocalPlateColor
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.ModuleScaffold
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.flow.distinctUntilChanged

private data class UsedPhoneHubEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val shape: RubidiumShape
)

private val USED_PHONE_HUB_ENTRIES = listOf(
    UsedPhoneHubEntry(
        id = "used-check",
        title = "Used phone check",
        subtitle = "Guided 9-step buyer & seller inspection wizard",
        icon = Icons.Rounded.Verified,
        shape = RubidiumShape.COOKIE_9
    ),
    UsedPhoneHubEntry(
        id = "spec_check",
        title = "Spec authenticity check",
        subtitle = "Compare RAM, storage, SoC, display & battery vs official specs",
        icon = Icons.Rounded.Verified,
        shape = RubidiumShape.FLOWER
    ),
    UsedPhoneHubEntry(
        id = "battery_log",
        title = "Battery daily log",
        subtitle = "Daily charge sessions, cycles added & 30-day capacity trend",
        icon = Icons.Rounded.BatteryChargingFull,
        shape = RubidiumShape.PILL
    ),
    UsedPhoneHubEntry(
        id = "data-usage",
        title = "Data usage tracker",
        subtitle = "Wi-Fi vs mobile totals, daily chart & cycle budget alerts",
        icon = Icons.Rounded.DataUsage,
        shape = RubidiumShape.SUNNY
    ),
    UsedPhoneHubEntry(
        id = "condition_report",
        title = "Condition report card",
        subtitle = "Seller & buyer report combining hardware tests, battery & specs",
        icon = Icons.Rounded.FactCheck,
        shape = RubidiumShape.PENTAGON
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HardwareTestsScreen(
    viewModel: HardwareTestsViewModel,
    onBack: () -> Unit,
    onOpenReportBuilder: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onOpenUsedPhoneTool: (String) -> Unit = {},
    onOpenConditionReport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val moduleState by viewModel.moduleState.collectAsStateWithLifecycle()
    val suiteState by viewModel.suiteState.collectAsStateWithLifecycle()
    val activeSession by viewModel.session.collectAsStateWithLifecycle()
    val showSummary by viewModel.showSummary.collectAsStateWithLifecycle()
    val showHistory by viewModel.showHistory.collectAsStateWithLifecycle()
    val showPresetSheet by viewModel.showPresetSheet.collectAsStateWithLifecycle()
    val selectedPreset by viewModel.selectedPreset.collectAsStateWithLifecycle()
    val swipeModeEnabled by viewModel.swipeModeEnabled.collectAsStateWithLifecycle()
    val customSelectedIds by viewModel.customSelectedIds.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()

    ModuleScaffold(
        moduleState = moduleState,
        fallbackTitle = "Hardware tests",
        onBack = onBack,
        onCopySection = { mod ->
            triggerHaptic(false)
            copyLabTextToClipboard(
                context = context,
                label = "Hardware tests report",
                value = viewModel.buildReportText(),
                isSensitive = false
            )
            onShowSnackbar("Copied ${mod.name} report")
        },
        onOpenReportBuilder = onOpenReportBuilder,
        onShowToast = onShowSnackbar,
        onRetry = viewModel::retry,
        titleTestTag = "hardware_tests_title",
        plateHeroOverride = { mod ->
            val colors = RubidiumTheme.colors
            val spacing = RubidiumTheme.spacing
            val typography = RubidiumTheme.typography
            val fg = LocalContentColor.current
            val isUnsupported = mod.availability is LabAvailability.Unsupported

            Numeral(
                text = if (isUnsupported) "—" else "${suiteState.testedCount} of ${suiteState.totalCount} tested",
                size = NumeralSize.TITLE_32,
                color = fg,
                modifier = Modifier.testTag("hw_tests_hero_tested")
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = if (isUnsupported) {
                    "Not on this device"
                } else {
                    "${suiteState.passCount} passed · ${suiteState.failCount} failed · ${suiteState.skippedCount} skipped"
                },
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg),
                modifier = Modifier.testTag("hw_tests_hero_subtitle")
            )
            if (!isUnsupported) {
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "Run full diagnostic",
                    testTag = "hw_tests_run_full_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.PlayArrow,
                    onClick = {
                        triggerHaptic(false)
                        viewModel.startFullDiagnostic()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        customBodyOverride = { mod, _ ->
            if (mod.availability !is LabAvailability.Unsupported) {
                item(key = "hw_tests_overview_panel") {
                    val colors = RubidiumTheme.colors
                    val spacing = RubidiumTheme.spacing
                    val typography = RubidiumTheme.typography
                    val progress = if (suiteState.totalCount > 0) {
                        suiteState.testedCount.toFloat() / suiteState.totalCount.toFloat()
                    } else {
                        0f
                    }

                    Panel(testTag = "hw_tests_hub_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Suite progress",
                                style = typography.panelTitle,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(spacing.sm))
                            LabPill(
                                text = "${suiteState.supportedItems.size} supported",
                                hue = colors.well
                            )
                        }
                        Spacer(Modifier.height(spacing.sm))
                        SegBar(
                            progress = progress,
                            hue = colors.hardwareHue
                        )
                        Spacer(Modifier.height(spacing.md))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = "Summary",
                                testTag = "hw_tests_open_summary_btn",
                                variant = InkButtonVariant.QUIET,
                                icon = Icons.Rounded.Assessment,
                                onClick = {
                                    triggerHaptic(false)
                                    viewModel.openSummary()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "History (${suiteState.history.size})",
                                testTag = "hw_tests_open_history_btn",
                                variant = InkButtonVariant.QUIET,
                                icon = Icons.Rounded.History,
                                onClick = {
                                    triggerHaptic(false)
                                    viewModel.openHistory()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                suiteState.groupedItems.forEach { (group, groupItems) ->
                    item(key = "hw_test_group_hdr_${group.name}") {
                        SectionHeader(
                            title = group.title,
                            actionLabel = "${groupItems.size} checks",
                            modifier = Modifier.testTag("hw_test_group_${group.name.lowercase()}")
                        )
                    }

                    // W4.2 — "Test all sensors" chain: runs the supported
                    // sensor tests in order and ends on the wizard summary.
                    if (group == TestGroup.SENSORS && suiteState.sensorQueueIds.isNotEmpty()) {
                        item(key = "hw_test_run_all_sensors") {
                            InkButton(
                                text = "Test all sensors",
                                testTag = "hw_test_run_all_sensors_btn",
                                variant = InkButtonVariant.INK,
                                icon = Icons.Rounded.PlayArrow,
                                onClick = {
                                    triggerHaptic(false)
                                    viewModel.startSensorChain()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    items(
                        items = groupItems,
                        key = { "hw_test_row_${it.def.id}" }
                    ) { itemState ->
                        val colors = RubidiumTheme.colors
                        val sizes = RubidiumTheme.sizes
                        val spacing = RubidiumTheme.spacing
                        val typography = RubidiumTheme.typography

                        ListRow(
                            title = itemState.def.title,
                            subtitle = itemState.def.shortDescription,
                            testTag = "hw_test_row_${itemState.def.id}",
                            leadingContent = {
                                ShapeTile(
                                    icon = hardwareTestIcon(itemState.def.id),
                                    shape = itemState.def.shape,
                                    hue = colors.hardwareHue,
                                    size = sizes.shapeTileSmall,
                                    contentDescription = itemState.def.title
                                )
                            },
                            bottomContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                                ) {
                                    Text(
                                        text = if (itemState.effectiveStatus == TestStatus.NOT_SUPPORTED) {
                                            "Hardware absent"
                                        } else {
                                            formatLastRunTime(itemState.lastRunTimestamp)
                                        },
                                        style = typography.label,
                                        color = colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (itemState.effectiveStatus == TestStatus.NOT_SUPPORTED) {
                                        LabPill(
                                            text = TestStatus.NOT_SUPPORTED.label,
                                            hue = colors.well
                                        )
                                    }
                                }
                            },
                            trailingContent = {
                                TestStatusLed(
                                    status = itemState.effectiveStatus,
                                    modifier = Modifier.testTag("hw_test_led_${itemState.def.id}")
                                )
                            },
                            onClick = {
                                triggerHaptic(false)
                                viewModel.startSingleTest(itemState.def.id)
                            }
                        )
                    }
                }

                item(key = "hw_test_group_hdr_used_phone_tools") {
                    SectionHeader(
                        title = "Used-phone tools",
                        actionLabel = "${USED_PHONE_HUB_ENTRIES.size} tools",
                        modifier = Modifier.testTag("hw_test_group_used_phone_tools")
                    )
                }

                items(
                    items = USED_PHONE_HUB_ENTRIES,
                    key = { "hw_test_used_row_${it.id}" }
                ) { entry ->
                    val colors = RubidiumTheme.colors
                    val sizes = RubidiumTheme.sizes
                    ListRow(
                        title = entry.title,
                        subtitle = entry.subtitle,
                        testTag = "hw_test_used_tool_${entry.id}",
                        leadingContent = {
                            ShapeTile(
                                icon = entry.icon,
                                shape = entry.shape,
                                hue = colors.hardwareHue,
                                size = sizes.shapeTileSmall,
                                contentDescription = entry.title
                            )
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Open ${entry.title}",
                                tint = colors.muted
                            )
                        },
                        onClick = {
                            triggerHaptic(false)
                            if (entry.id == "condition_report") {
                                onOpenConditionReport()
                            } else {
                                onOpenUsedPhoneTool(entry.id)
                            }
                        }
                    )
                }
            }
        },
        modifier = modifier
    )

    activeSession?.let { session ->
        if (session.isWizard && session.swipeMode && session.queueIds.size > 1) {
            val pagerState = rememberPagerState(
                initialPage = session.currentIndex.coerceIn(0, session.queueIds.lastIndex),
                pageCount = { session.queueIds.size }
            )
            val latestIndex by rememberUpdatedState(session.currentIndex)
            val pageStages = remember(session.queueIds) { mutableStateMapOf<Int, TestStage>() }
            val currentStage = pageStages[session.currentIndex] ?: TestStage.INTRO
            val activeDef = session.activeDef

            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { settled ->
                        if (settled != latestIndex) {
                            viewModel.jumpToStep(settled)
                        }
                    }
            }

            LaunchedEffect(session.currentIndex) {
                if (pagerState.currentPage != session.currentIndex &&
                    session.currentIndex in session.queueIds.indices
                ) {
                    pagerState.animateScrollToPage(session.currentIndex)
                }
            }

            val lockSwipeForFullscreenTouch = currentStage == TestStage.LIVE &&
                activeDef?.isFullscreenImmersive == true

            Dialog(
                onDismissRequest = viewModel::pauseAndExit,
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                BackHandler(onBack = viewModel::pauseAndExit)
                ImmersiveTestEffect(
                    enabled = lockSwipeForFullscreenTouch,
                    keepScreenOn = currentStage == TestStage.LIVE
                )
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 0,
                    userScrollEnabled = !lockSwipeForFullscreenTouch,
                    key = { idx -> "${session.queueIds[idx]}_$idx" },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("hw_tests_wizard_pager")
                ) { pageIndex ->
                    val pageTestId = session.queueIds[pageIndex]
                    val pageDef = HardwareTestCatalog.findById(pageTestId)
                    if (pageDef != null) {
                        val pageItem = suiteState.items.firstOrNull { it.def.id == pageDef.id }
                        TestScaffoldBody(
                            test = pageDef,
                            previousResult = pageItem?.latestResult,
                            isSupported = pageItem?.isSupported ?: true,
                            wizardStepNumber = pageIndex + 1,
                            wizardTotalSteps = session.totalSteps,
                            swipeHint = "Swipe to switch",
                            isActivePage = (pageIndex == pagerState.currentPage),
                            onStageChanged = { st -> pageStages[pageIndex] = st },
                            onComplete = { status, note, measured ->
                                viewModel.recordStepResult(
                                    status = status,
                                    note = note,
                                    measuredValues = measured,
                                    stepIndex = pageIndex
                                )
                            },
                            onPauseOrExit = viewModel::pauseAndExit
                        ) {
                            HardwareTestLiveContent(
                                testId = pageDef.id,
                                benchmarkHistory = suiteState.benchmarkHistory
                            )
                        }
                    }
                }
            }
        } else {
            val activeDef = session.activeDef
            if (activeDef != null) {
                val activeItem = suiteState.items.firstOrNull { it.def.id == activeDef.id }
                TestScaffold(
                    test = activeDef,
                    previousResult = activeItem?.latestResult,
                    isSupported = activeItem?.isSupported ?: true,
                    wizardStepNumber = if (session.isWizard) session.stepNumber else null,
                    wizardTotalSteps = if (session.isWizard) session.totalSteps else null,
                    onComplete = { status, note, measured ->
                        viewModel.recordStepResult(status, note, measured)
                    },
                    onPauseOrExit = viewModel::pauseAndExit
                ) {
                    HardwareTestLiveContent(
                        testId = activeDef.id,
                        benchmarkHistory = suiteState.benchmarkHistory
                    )
                }
            }
        }
    }

    if (showPresetSheet) {
        DiagnosticPresetSheet(
            suiteState = suiteState,
            selectedPreset = selectedPreset,
            swipeModeEnabled = swipeModeEnabled,
            customSelectedIds = customSelectedIds,
            selectedQueueCount = viewModel.queueForPreset(selectedPreset).size,
            presetCount = { preset -> viewModel.queueForPreset(preset).size },
            onSelectPreset = viewModel::selectPreset,
            onToggleSwipeMode = viewModel::setSwipeModeEnabled,
            onToggleCustomId = viewModel::toggleCustomTestId,
            onSelectAllCustom = viewModel::selectAllCustom,
            onClearCustom = viewModel::clearCustomSelection,
            onStart = { viewModel.launchDiagnosticPreset(selectedPreset, swipeModeEnabled) },
            onDismiss = viewModel::dismissPresetSheet
        )
    }

    if (showSummary) {
        HardwareTestsSummaryDialog(
            state = suiteState,
            onCopyReport = {
                triggerHaptic(false)
                copyLabTextToClipboard(
                    context = context,
                    label = "Hardware Diagnostic Report",
                    value = viewModel.buildReportText(),
                    isSensitive = false
                )
                onShowSnackbar("Copied hardware diagnostic report")
            },
            onShareReport = {
                triggerHaptic(false)
                viewModel.dismissSummary()
                onOpenReportBuilder("tests")
            },
            onOpenConditionReport = {
                triggerHaptic(false)
                viewModel.dismissSummary()
                onOpenConditionReport()
            },
            onRetestFailed = {
                triggerHaptic(false)
                if (suiteState.failedTestIds.isEmpty()) {
                    onShowSnackbar("No failed tests to re-run")
                } else {
                    viewModel.retestFailed()
                }
            },
            onOpenHistory = {
                triggerHaptic(false)
                viewModel.openHistory()
            },
            onOpenTest = { testId ->
                triggerHaptic(false)
                viewModel.startSingleTest(testId)
            },
            onDismiss = viewModel::dismissSummary
        )
    }

    if (showHistory) {
        TestHistorySheet(
            history = suiteState.history,
            benchmarkHistory = suiteState.benchmarkHistory,
            onDismiss = viewModel::dismissHistory
        )
    }
}

@Composable
internal fun TestLiveScope.HardwareTestLiveContent(
    testId: String,
    benchmarkHistory: Map<String, List<BenchmarkRunEntry>>
) {
    when (testId) {
        "lcd_color_dead_pixel" -> LcdColorDeadPixelTest()
        "multi_touch" -> MultiTouchTest()
        "touch_drawing" -> TouchDrawingTest()
        "touch_pressure_size" -> TouchPressureSizeTest()
        "panel_type_check" -> PanelTypeCheckTest()
        "display_patterns" -> DisplayPatternsTest()
        "burn_in_check" -> BurnInCheckTest()
        "speaker" -> SpeakerTest()
        "microphone" -> MicrophoneTest()
        "vibration" -> VibrationTest()
        "flashlight" -> FlashlightTest()
        "headset_jack" -> HeadsetJackDetectionTest()
        "headset_audio" -> HeadsetAudioTest()
        "headset_microphone" -> HeadsetMicrophoneTest()
        "secondary_mics" -> SecondaryMicsTest()
        "acoustic_loopback" -> AcousticLoopbackTest()
        "ringer_switch" -> RingerSwitchTest()
        "accelerometer",
        "gyroscope",
        "magnetometer",
        "proximity",
        "light",
        "barometer",
        "step_counter",
        "ambient_temperature",
        "relative_humidity" -> HardwareSensorTestBody(testId)
        "buttons" -> ButtonsTest()
        "fingerprint" -> FingerprintTest()
        "face_unlock" -> FaceUnlockTest()
        "programmable_keys" -> ProgrammableKeysTest()
        "charger" -> ChargerTest()
        "usb" -> UsbTest()
        "camera_preview" -> CameraPreviewTest()
        "wifi_module" -> WifiModuleTest()
        "bluetooth_module" -> BluetoothModuleTest()
        "gps" -> GpsTest()
        "cellular_sim" -> CellularSimTest()
        "call_function" -> CallFunctionTest()
        "nfc" -> NfcTest()
        "wireless_charging" -> WirelessChargingTest()
        "cpu_benchmark" -> CpuBenchmarkTest(
            benchmarkHistory = benchmarkHistory["cpu_benchmark"].orEmpty()
        )
        "ram_test" -> RamTest()
        "storage_speed_test" -> StorageSpeedTest()
        "stress_test" -> StressTest()
    }
}

@Composable
private fun DiagnosticPresetSheet(
    suiteState: HardwareTestSuiteState,
    selectedPreset: DiagnosticPreset,
    swipeModeEnabled: Boolean,
    customSelectedIds: Set<String>,
    selectedQueueCount: Int,
    presetCount: (DiagnosticPreset) -> Int,
    onSelectPreset: (DiagnosticPreset) -> Unit,
    onToggleSwipeMode: (Boolean) -> Unit,
    onToggleCustomId: (String) -> Unit,
    onSelectAllCustom: () -> Unit,
    onClearCustom: () -> Unit,
    onStart: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Sheet(
        onDismiss = onDismiss,
        title = "Choose diagnostic preset",
        subtitle = "Only tests supported on this device are queued",
        accentColor = colors.hardwareHue
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .testTag("hw_tests_preset_sheet"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            items(
                items = DiagnosticPreset.entries,
                key = { "preset_${it.name}" }
            ) { preset ->
                val tag = when (preset) {
                    DiagnosticPreset.QUICK_CHECK -> "hw_tests_preset_quick"
                    DiagnosticPreset.FULL -> "hw_tests_preset_full"
                    DiagnosticPreset.CUSTOM -> "hw_tests_preset_custom"
                }
                val isSelected = selectedPreset == preset
                val count = presetCount(preset)
                ListRow(
                    title = preset.title,
                    subtitle = preset.subtitle,
                    selected = isSelected,
                    testTag = tag,
                    trailingContent = {
                        LabPill(
                            text = "$count checks",
                            hue = if (isSelected) colors.hardwareHue else colors.well
                        )
                    },
                    onClick = {
                        triggerHaptic(false)
                        onSelectPreset(preset)
                    }
                )
            }

            if (selectedPreset == DiagnosticPreset.CUSTOM) {
                item(key = "custom_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hw_tests_preset_custom_list"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${customSelectedIds.size} of ${suiteState.supportedItems.size} selected",
                            style = typography.label,
                            color = colors.muted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            InkButton(
                                text = "Select all",
                                testTag = "hw_tests_preset_select_all_btn",
                                variant = InkButtonVariant.TEXT,
                                compact = true,
                                onClick = {
                                    triggerHaptic(false)
                                    onSelectAllCustom()
                                }
                            )
                            InkButton(
                                text = "Clear",
                                testTag = "hw_tests_preset_clear_btn",
                                variant = InkButtonVariant.TEXT,
                                compact = true,
                                onClick = {
                                    triggerHaptic(false)
                                    onClearCustom()
                                }
                            )
                        }
                    }
                }

                items(
                    items = suiteState.supportedItems,
                    key = { "custom_pick_${it.def.id}" }
                ) { item ->
                    val checked = item.def.id in customSelectedIds
                    val boxShape = RoundedCornerShape(radii.badge)
                    ListRow(
                        title = item.def.title,
                        subtitle = item.def.group.title,
                        selected = checked,
                        testTag = "hw_tests_preset_check_${item.def.id}",
                        trailingContent = {
                            Box(
                                modifier = Modifier
                                    .size(sizes.appCheckboxSize)
                                    .clip(boxShape)
                                    .background(
                                        if (checked) colors.hardwareHue else colors.well,
                                        boxShape
                                    )
                                    .controlOutline(boxShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (checked) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = colors.onHue(colors.hardwareHue),
                                        modifier = Modifier.size(sizes.iconSm)
                                    )
                                }
                            }
                        },
                        onClick = {
                            triggerHaptic(false)
                            onToggleCustomId(item.def.id)
                        }
                    )
                }
            }

            item(key = "preset_swipe_toggle") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = sizes.minTouchTarget)
                        .clip(RoundedCornerShape(radii.inner))
                        .background(colors.well)
                        .padding(horizontal = spacing.gap, vertical = spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Swipe through tests",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Move horizontally between tests inside the wizard",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    InkSwitch(
                        checked = swipeModeEnabled,
                        onCheckedChange = onToggleSwipeMode,
                        testTag = "hw_tests_preset_swipe_switch",
                        onColor = colors.hardwareHue,
                        contentDescription = "Swipe through tests"
                    )
                }
            }

            item(key = "preset_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Cancel",
                        testTag = "hw_tests_preset_cancel_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Start ($selectedQueueCount)",
                        testTag = "hw_tests_preset_start_btn",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.hardwareHue,
                        icon = Icons.Rounded.PlayArrow,
                        enabled = selectedQueueCount > 0,
                        onClick = {
                            triggerHaptic(false)
                            onStart()
                        },
                        modifier = Modifier.weight(1.4f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareTestsSummaryDialog(
    state: HardwareTestSuiteState,
    onCopyReport: () -> Unit,
    onShareReport: () -> Unit,
    onOpenConditionReport: () -> Unit,
    onRetestFailed: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenTest: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val plateHue = colors.hardwareHue
    val onPlateColor = colors.onHue(plateHue)
    val retestableFailures = state.items.count {
        it.effectiveStatus == TestStatus.FAIL && it.isSupported
    }

    var countTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state.passCount) {
        countTarget = state.passCount.toFloat()
    }

    var fixSheetDef by remember { mutableStateOf<HardwareTestDef?>(null) }

    val verdictText = if (state.failCount == 0) {
        "Everything works"
    } else if (state.failCount == 1) {
        "1 thing to check"
    } else {
        "${state.failCount} things to check"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("hw_tests_summary_screen")
        ) {
            CompositionLocalProvider(
                LocalPlateColor provides plateHue,
                LocalContentColor provides onPlateColor
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(
                            RoundedCornerShape(
                                bottomStart = radii.plateBottom,
                                bottomEnd = radii.plateBottom
                            )
                        )
                        .background(plateHue)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(
                            horizontal = spacing.pagePadding,
                            vertical = spacing.gap
                        )
                        .testTag("hw_tests_summary_plate")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InkButton(
                            text = "Back",
                            testTag = "hw_tests_summary_back_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            compact = true,
                            onClick = onDismiss
                        )
                        Text(
                            text = "Diagnostic summary",
                            style = typography.panelTitle,
                            color = onPlateColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "History",
                            testTag = "hw_tests_summary_history_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.History,
                            compact = true,
                            onClick = onOpenHistory
                        )
                    }

                    Spacer(Modifier.height(spacing.gap))

                    Numeral(
                        value = countTarget,
                        decimals = 0,
                        unit = "passed",
                        size = NumeralSize.DISPLAY_72,
                        color = onPlateColor,
                        modifier = Modifier.testTag("hw_tests_summary_countup")
                    )

                    Spacer(Modifier.height(spacing.xs))

                    Text(
                        text = verdictText,
                        style = typography.title,
                        color = onPlateColor,
                        modifier = Modifier.testTag("hw_tests_summary_verdict")
                    )

                    Spacer(Modifier.height(spacing.xs))

                    Text(
                        text = "${state.passCount} passed · ${state.failCount} failed · ${state.skippedCount} skipped · ${state.testedCount} of ${state.totalCount} tested",
                        style = typography.label,
                        color = colors.mutedOn(plateHue, onPlateColor),
                        modifier = Modifier.testTag("hw_tests_summary_hero")
                    )

                    if (state.notSupportedCount > 0) {
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "${state.notSupportedCount} not supported on this device",
                            style = typography.label,
                            color = colors.mutedOn(plateHue, onPlateColor)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("hw_tests_summary_list"),
                contentPadding = PaddingValues(
                    horizontal = spacing.pagePadding,
                    vertical = spacing.gap
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                val perfItems = state.items.filter { it.def.group == TestGroup.PERFORMANCE }
                val hasPerfSummary = perfItems.any { it.latestResult != null } || state.benchmarkHistory.isNotEmpty()
                if (hasPerfSummary) {
                    item(key = "summary_perf_panel") {
                        Panel(testTag = "hw_tests_summary_performance_panel") {
                            Text(
                                text = "Performance benchmarks",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = "Scores and timings are relative to this app only",
                                style = typography.label,
                                color = colors.muted
                            )
                            Spacer(Modifier.height(spacing.sm))
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                perfItems.forEach { perfItem ->
                                    val mv = perfItem.latestResult?.measuredValues.orEmpty()
                                    val runs = state.benchmarkHistory[perfItem.def.id].orEmpty()
                                    if (mv.isNotEmpty() || runs.isNotEmpty()) {
                                        val latestStr = mv.entries.joinToString(" · ") { "${it.key}: ${it.value}" }
                                        val runStr = runs.firstOrNull()?.let { r ->
                                            listOfNotNull(r.primaryLabel, r.secondaryLabel).joinToString(" · ")
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                            Text(
                                                text = perfItem.def.title,
                                                style = typography.body,
                                                color = colors.ink
                                            )
                                            Text(
                                                text = latestStr.ifBlank { runStr.orEmpty() },
                                                style = typography.label,
                                                color = colors.muted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                state.groupedItems.forEach { (group, groupItems) ->
                    item(key = "summary_hdr_${group.name}") {
                        SectionHeader(
                            title = group.title,
                            actionLabel = "${groupItems.count { it.effectiveStatus == TestStatus.PASS }}/${groupItems.size} pass",
                            modifier = Modifier.testTag("hw_tests_summary_group_${group.name.lowercase()}")
                        )
                    }

                    items(
                        items = groupItems,
                        key = { "summary_row_${it.def.id}" }
                    ) { itemState ->
                        val isFailed = itemState.effectiveStatus == TestStatus.FAIL
                        val metricsSummary = itemState.latestResult
                            ?.measuredValues
                            ?.takeIf { it.isNotEmpty() }
                            ?.entries
                            ?.take(6)
                            ?.joinToString(" · ") { "${it.key}: ${it.value}" }
                        val rowSubtitle = if (itemState.effectiveStatus == TestStatus.NOT_SUPPORTED) {
                            TestStatus.NOT_SUPPORTED.label
                        } else {
                            buildString {
                                append("${itemState.effectiveStatus.label} · ${formatLastRunTime(itemState.lastRunTimestamp)}")
                                if (!metricsSummary.isNullOrBlank()) {
                                    append("\n")
                                    append(metricsSummary)
                                }
                            }
                        }
                        ListRow(
                            title = itemState.def.title,
                            subtitle = rowSubtitle,
                            testTag = "hw_tests_summary_row_${itemState.def.id}",
                            leadingContent = {
                                ShapeTile(
                                    icon = hardwareTestIcon(itemState.def.id),
                                    shape = itemState.def.shape,
                                    hue = if (isFailed) colors.danger else colors.hardwareHue,
                                    size = sizes.shapeTileSmall,
                                    contentDescription = itemState.def.title
                                )
                            },
                            bottomContent = if (isFailed) {
                                {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                                    ) {
                                        if (itemState.isSupported) {
                                            InkButton(
                                                text = "Re-test",
                                                testTag = "hw_tests_summary_retest_${itemState.def.id}",
                                                variant = InkButtonVariant.INK,
                                                icon = Icons.Rounded.Refresh,
                                                compact = true,
                                                onClick = {
                                                    triggerHaptic(false)
                                                    onOpenTest(itemState.def.id)
                                                }
                                            )
                                        }
                                        InkButton(
                                            text = "How to fix",
                                            testTag = "hw_tests_summary_fix_${itemState.def.id}",
                                            variant = InkButtonVariant.QUIET,
                                            compact = true,
                                            onClick = {
                                                triggerHaptic(false)
                                                fixSheetDef = itemState.def
                                            }
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            trailingContent = {
                                TestStatusLed(
                                    status = itemState.effectiveStatus,
                                    modifier = Modifier.testTag("hw_tests_summary_led_${itemState.def.id}")
                                )
                            },
                            onClick = { onOpenTest(itemState.def.id) }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .padding(horizontal = spacing.pagePadding, vertical = spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Re-test failed",
                        testTag = "hw_tests_summary_retest_failed_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Refresh,
                        enabled = retestableFailures > 0,
                        onClick = onRetestFailed,
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Condition report",
                        testTag = "hw_tests_summary_condition_report_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.FactCheck,
                        onClick = onOpenConditionReport,
                        modifier = Modifier.weight(1f)
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Copy report",
                        testTag = "hw_tests_summary_copy_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.ContentCopy,
                        onClick = onCopyReport,
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Share",
                        testTag = "hw_tests_summary_share_btn",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.hardwareHue,
                        icon = Icons.Rounded.Share,
                        onClick = onShareReport,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        fixSheetDef?.let { def ->
            InfoSheet(
                title = def.title,
                subtitle = "What usually causes this & how to check",
                explanation = howToFixCauseFor(def.id),
                onDismiss = { fixSheetDef = null }
            )
        }
    }
}
