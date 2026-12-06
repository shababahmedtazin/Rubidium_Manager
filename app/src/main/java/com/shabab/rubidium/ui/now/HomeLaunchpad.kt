package com.shabab.rubidium.ui.now

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.domain.tools.ToolHue
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.HeroTile
import com.shabab.rubidium.ui.design.components.HeroTileAction
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.lab.tests.HardwareTestLiveContent
import com.shabab.rubidium.ui.lab.tests.TestScaffold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sin

private data class QuickTestTileSpec(
    val id: String,
    val label: String,
    val registryToolId: String,
    val hardwareTestId: String,
    val shape: RubidiumShape
)

private val QUICK_TEST_SPECS = listOf(
    QuickTestTileSpec(
        id = "screen",
        label = "Screen",
        registryToolId = "test_screen_touch",
        hardwareTestId = "lcd_color_dead_pixel",
        shape = RubidiumShape.GEM
    ),
    QuickTestTileSpec(
        id = "touch",
        label = "Touch",
        registryToolId = "test_controls",
        hardwareTestId = "touch_drawing",
        shape = RubidiumShape.PILL
    ),
    QuickTestTileSpec(
        id = "speaker",
        label = "Speaker",
        registryToolId = "test_sound_haptics",
        hardwareTestId = "speaker",
        shape = RubidiumShape.SOFT_BURST
    ),
    QuickTestTileSpec(
        id = "camera",
        label = "Camera",
        registryToolId = "test_cameras",
        hardwareTestId = "camera_preview",
        shape = RubidiumShape.FLOWER
    ),
    QuickTestTileSpec(
        id = "sensors",
        label = "Sensors",
        registryToolId = "sensors",
        hardwareTestId = "accelerometer",
        shape = RubidiumShape.CLOVER_4
    ),
    QuickTestTileSpec(
        id = "battery",
        label = "Battery",
        registryToolId = "charger_tester",
        hardwareTestId = "charger",
        shape = RubidiumShape.COOKIE_9
    )
)

@Composable
fun HomeLaunchpadSection(
    uiState: NowUiState,
    onNavigateTool: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val scope = rememberCoroutineScope()

    val testRepository = remember(context) {
        DataStoreTestRepository(context.applicationContext)
    }
    val initialSuiteState = remember(testRepository) {
        testRepository.currentSuiteSnapshot()
    }
    val suiteState by testRepository.observeSuiteState()
        .collectAsStateWithLifecycle(initialValue = initialSuiteState)

    var activeQuickTestId by rememberSaveable { mutableStateOf<String?>(null) }

    val fullCheckupEntry = remember { ToolRegistry.byId("tests") }
    val usedCheckEntry = remember { ToolRegistry.byId("used-check") }
    val deepCheckEntry = remember { ToolRegistry.byId("lab") }
    val perfEntry = remember { ToolRegistry.byId("perf") }

    val liveSnapshot = (uiState.systemState as? ResourceState.Success)?.data
    val initialCpu = liveSnapshot?.cpuFreqLoadPercent ?: 26f
    val initialTempC = liveSnapshot?.cpuTempC ?: 34.5f
    val initialHistory = liveSnapshot?.cpuHistory60s.orEmpty()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
    ) {
        // (1) START HERE
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.pagePadding),
            verticalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            SectionHeader(
                title = "Start here",
                modifier = Modifier.testTag("home_start_here_header")
            )

            // HeroTile "Full phone checkup" (flame, same identity as in Tools, Quick check + Full buttons)
            HeroTile(
                title = fullCheckupEntry?.name ?: "Full phone checkup",
                status = "18 tests · about 3 minutes",
                hue = fullCheckupEntry?.hue?.resolveColor() ?: colors.hardwareHue,
                overline = fullCheckupEntry?.group?.label ?: "Diagnose",
                testTag = "home_hero_full_checkup",
                onClick = { onNavigateTool(fullCheckupEntry?.route ?: "tests") },
                miniVisual = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShapeTile(
                            icon = fullCheckupEntry?.icon ?: Icons.Rounded.FactCheck,
                            shape = RubidiumShape.COOKIE_9,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = fullCheckupEntry?.name ?: "Full phone checkup"
                        )
                        HomeHeartbeatAndResultBar(modifier = Modifier.weight(1f))
                    }
                },
                primaryAction = HeroTileAction(
                    label = "Quick check",
                    testTag = "home_quick_check_btn",
                    onClick = { onNavigateTool(fullCheckupEntry?.route ?: "tests") }
                ),
                secondaryAction = HeroTileAction(
                    label = "Full",
                    testTag = "home_full_check_btn",
                    onClick = { onNavigateTool(fullCheckupEntry?.route ?: "tests") }
                )
            )

            // Two staggered half-width tiles of different heights: "Used phone check" (butter) & "Deep check" (cobalt)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                verticalAlignment = Alignment.Top
            ) {
                val usedStatus = usedCheckEntry?.let {
                    ToolRegistry.statusFor(it, uiState.registryStatusContext)
                } ?: "9 guided steps"
                Panel(
                    hue = usedCheckEntry?.hue?.resolveColor() ?: colors.filesHue,
                    contentPadding = spacing.gap,
                    onClick = { onNavigateTool(usedCheckEntry?.route ?: "used-check") },
                    testTag = "home_tile_used_check",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 188.dp)
                ) {
                    val onHue = LocalContentColor.current
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        ShapeTile(
                            icon = usedCheckEntry?.icon ?: Icons.Rounded.Verified,
                            shape = usedCheckEntry?.shape ?: RubidiumShape.COOKIE_9,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = usedCheckEntry?.name ?: "Used phone check"
                        )
                        Text(
                            text = usedCheckEntry?.name ?: "Used phone check",
                            style = typography.panelTitle,
                            color = onHue,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = usedStatus,
                            style = typography.label,
                            color = onHue.copy(alpha = 0.84f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = onHue,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Buyer & seller",
                                style = typography.label,
                                color = onHue.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val deepStatus = deepCheckEntry?.let {
                    ToolRegistry.statusFor(it, uiState.registryStatusContext)
                } ?: "19 hardware modules"
                Panel(
                    hue = colors.appsHue,
                    contentPadding = spacing.gap,
                    onClick = { onNavigateTool(deepCheckEntry?.route ?: "lab") },
                    testTag = "home_tile_deep_check",
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = spacing.gap)
                        .heightIn(min = 152.dp)
                ) {
                    val onHue = LocalContentColor.current
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        ShapeTile(
                            icon = deepCheckEntry?.icon ?: Icons.Rounded.DeveloperBoard,
                            shape = deepCheckEntry?.shape ?: RubidiumShape.SUNNY,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Deep check"
                        )
                        Text(
                            text = deepCheckEntry?.name?.substringBefore(" (") ?: "Deep check",
                            style = typography.panelTitle,
                            color = onHue,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = deepStatus,
                            style = typography.label,
                            color = onHue.copy(alpha = 0.84f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Wide neutral "Live monitor" tile with tiny capped LineChart + CPU % & temperature numerals
            HomeLiveMonitorTile(
                entry = perfEntry,
                cpuLoadPercent = initialCpu,
                cpuTempC = initialTempC,
                initialHistory = initialHistory,
                onClick = { onNavigateTool(perfEntry?.route ?: "perf") }
            )
        }

        // (2) QUICK TESTS
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            SectionHeader(
                title = "Quick tests",
                modifier = Modifier
                    .padding(horizontal = spacing.pagePadding)
                    .testTag("home_quick_tests_header")
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = spacing.pagePadding),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_quick_tests_row")
            ) {
                items(
                    items = QUICK_TEST_SPECS,
                    key = { spec -> "quick_test_${spec.id}" }
                ) { spec ->
                    val registryEntry = remember(spec.registryToolId) {
                        ToolRegistry.byId(spec.registryToolId)
                    }
                    val itemState = suiteState.items.firstOrNull { it.def.id == spec.hardwareTestId }
                    val status = itemState?.effectiveStatus ?: TestStatus.UNTESTED

                    HomeQuickTestTile(
                        spec = spec,
                        registryEntry = registryEntry,
                        status = status,
                        onClick = { activeQuickTestId = spec.hardwareTestId }
                    )
                }
            }
        }
    }

    val runningTestId = activeQuickTestId
    val runningDef = remember(runningTestId) {
        runningTestId?.let { HardwareTestCatalog.findById(it) }
    }
    if (runningDef != null) {
        SingleQuickTestDialog(
            def = runningDef,
            suiteState = suiteState,
            onSaveResult = { status, note, measuredValues ->
                val effectiveStatus = if (!testRepository.isTestSupported(runningDef.id)) {
                    TestStatus.NOT_SUPPORTED
                } else {
                    status
                }
                scope.launch {
                    testRepository.saveResult(
                        TestResult(
                            testId = runningDef.id,
                            status = effectiveStatus,
                            timestamp = System.currentTimeMillis(),
                            note = note,
                            measuredValues = measuredValues
                        )
                    )
                }
                activeQuickTestId = null
                onShowSnackbar("${runningDef.title}: ${effectiveStatus.label}")
            },
            onDismiss = { activeQuickTestId = null }
        )
    }
}

@Composable
private fun HomeLiveMonitorTile(
    entry: ToolEntry?,
    cpuLoadPercent: Float,
    cpuTempC: Float,
    initialHistory: List<Float>,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val lifecycleOwner = LocalLifecycleOwner.current

    val latestCpu by rememberUpdatedState(cpuLoadPercent)
    val chartPoints = remember {
        mutableStateListOf<Float>().apply {
            val seed = initialHistory.ifEmpty { listOf(24f, 26f, 25f, 28f, 26f) }
            addAll(seed.takeLast(60))
        }
    }

    LaunchedEffect(lifecycleOwner) {
        var tick = 0
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(1_000L)
                tick += 1
                val delta = sin(tick * 0.7f).toFloat() * 3.5f
                val sample = (latestCpu + delta).coerceIn(4f, 99f)
                chartPoints.add(sample)
                while (chartPoints.size > 60) {
                    chartPoints.removeAt(0)
                }
            }
        }
    }

    val displayTemp = remember(cpuTempC, Formatters.useFahrenheit) {
        if (Formatters.useFahrenheit) {
            ((cpuTempC * 9f / 5f) + 32f).roundToInt().toString() to "°F"
        } else {
            cpuTempC.roundToInt().toString() to "°C"
        }
    }

    Panel(
        hue = null,
        contentPadding = spacing.cardPadding,
        onClick = onClick,
        testTag = "home_tile_live_monitor",
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    ShapeTile(
                        icon = entry?.icon ?: Icons.Rounded.Speed,
                        shape = entry?.shape ?: RubidiumShape.BURST,
                        hue = colors.cleanHue,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Live monitor"
                    )
                    Column {
                        Text(
                            text = "Live monitor",
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry?.name ?: "Live performance",
                            style = typography.label,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Numeral(
                            text = "${cpuLoadPercent.roundToInt()}",
                            unit = "%",
                            size = NumeralSize.VITAL_22,
                            color = colors.ink
                        )
                        Text(
                            text = "CPU",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Numeral(
                            text = displayTemp.first,
                            unit = displayTemp.second,
                            size = NumeralSize.VITAL_22,
                            color = colors.ink
                        )
                        Text(
                            text = "Temp",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }

            LineChart(
                values = chartPoints.toList(),
                lineColor = colors.signal,
                dotColor = colors.ink,
                height = sizes.miniChartHeight,
                compact = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HomeQuickTestTile(
    spec: QuickTestTileSpec,
    registryEntry: ToolEntry?,
    status: TestStatus,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val dotColor = when (status) {
        TestStatus.PASS -> colors.cleanHue
        TestStatus.FAIL -> colors.hardwareHue
        TestStatus.SKIPPED -> colors.filesHue
        TestStatus.NOT_SUPPORTED -> colors.muted.copy(alpha = 0.45f)
        TestStatus.UNTESTED -> colors.well
    }

    val tileHue = (registryEntry?.hue ?: ToolHue.FLAME).resolveColor()
    val tileIcon = registryEntry?.icon ?: Icons.Rounded.FactCheck

    Panel(
        hue = null,
        contentPadding = spacing.sm,
        onClick = onClick,
        testTag = "home_quick_test_${spec.id}",
        modifier = Modifier
            .width(112.dp)
            .heightIn(min = 120.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ShapeTile(
                    icon = tileIcon,
                    shape = spec.shape,
                    hue = tileHue,
                    size = sizes.shapeTileSmall,
                    contentDescription = spec.label
                )
                SignalDot(
                    color = dotColor,
                    modifier = Modifier
                        .padding(top = 2.dp, end = 2.dp)
                        .testTag("home_quick_test_${spec.id}_dot")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec.label,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when (status) {
                        TestStatus.UNTESTED -> "Tap to test"
                        else -> status.label
                    },
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SingleQuickTestDialog(
    def: com.shabab.rubidium.data.model.HardwareTestDef,
    suiteState: HardwareTestSuiteState,
    onSaveResult: (status: TestStatus, note: String?, measuredValues: Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val activeItem = suiteState.items.firstOrNull { it.def.id == def.id }
    TestScaffold(
        test = def,
        previousResult = activeItem?.latestResult,
        isSupported = activeItem?.isSupported ?: true,
        wizardStepNumber = null,
        wizardTotalSteps = null,
        onComplete = onSaveResult,
        onPauseOrExit = onDismiss
    ) {
        HardwareTestLiveContent(
            testId = def.id,
            benchmarkHistory = suiteState.benchmarkHistory
        )
    }
}

@Composable
private fun HomeHeartbeatAndResultBar(modifier: Modifier = Modifier) {
    val onHue = LocalContentColor.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
        ) {
            val w = size.width
            val h = size.height
            val midY = h * 0.58f
            val strokePx = 2.5.dp.toPx()
            val path = Path().apply {
                moveTo(0f, midY)
                lineTo(w * 0.24f, midY)
                lineTo(w * 0.30f, h * 0.22f)
                lineTo(w * 0.36f, h * 0.90f)
                lineTo(w * 0.43f, h * 0.12f)
                lineTo(w * 0.49f, midY)
                lineTo(w * 0.72f, midY)
                lineTo(w * 0.77f, h * 0.32f)
                lineTo(w * 0.82f, midY)
                lineTo(w, midY)
            }
            drawPath(
                path = path,
                color = onHue,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            val w = size.width
            val h = size.height
            val gap = 4.dp.toPx()
            val r = CornerRadius(h / 2f, h / 2f)
            val fracs = floatArrayOf(0.56f, 0.26f, 0.18f)
            val cols = listOf(onHue, onHue.copy(alpha = 0.45f), colors.surface.copy(alpha = 0.65f))
            var x = 0f
            fracs.forEachIndexed { idx, frac ->
                val segW = (w - gap * 2f) * frac
                drawRoundRect(
                    color = cols[idx],
                    topLeft = Offset(x, 0f),
                    size = Size(segW, h),
                    cornerRadius = r
                )
                x += segW + gap
            }
        }
    }
}
