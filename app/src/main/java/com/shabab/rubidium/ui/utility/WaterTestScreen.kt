package com.shabab.rubidium.ui.utility

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterTestScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    barometerUnsupportedOverride: Boolean? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val triggerHaptic = rememberInstrumentHaptic()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.signal

    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    val hasHardwareBarometer = remember(sensorManager) {
        sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
    }
    val isUnsupported = barometerUnsupportedOverride ?: !hasHardwareBarometer

    val baselineStore = remember(context) { WaterTestBaselineStore(context) }
    val baselinesFlow = remember(baselineStore, scope) {
        baselineStore.baselinesFlow.stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    }
    val savedBaselines by baselinesFlow.collectAsStateWithLifecycle()

    var phase by rememberSaveable { mutableStateOf(WaterTestPhase.INTRO) }
    var selectedIpRating by rememberSaveable { mutableStateOf(IpRatingOption.IP68) }

    var livePressureHpa by remember { mutableFloatStateOf(SensorManager.PRESSURE_STANDARD_ATMOSPHERE) }
    var hasFirstSensorSample by remember { mutableStateOf(false) }
    val chartSamples = remember { mutableStateListOf<Float>() }
    val activeWindowSamples = remember { mutableStateListOf<Float>() }

    var baselineMeanHpa by remember { mutableFloatStateOf(SensorManager.PRESSURE_STANDARD_ATMOSPHERE) }
    var baselineStdDevHpa by remember { mutableFloatStateOf(0f) }

    var currentTrialNumber by remember { mutableIntStateOf(1) }
    var isSettlingBetweenTrials by remember { mutableStateOf(false) }
    var phaseProgress by remember { mutableFloatStateOf(0f) }
    var phaseRemainingSec by remember { mutableIntStateOf(3) }
    val recordedTrials = remember { mutableStateListOf<TrialMeasurement>() }

    var finalResult by remember { mutableStateOf<WaterTestResult?>(null) }
    var comparedBaseline by remember { mutableStateOf<SavedWaterTestBaseline?>(null) }

    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var baselineNameInput by rememberSaveable { mutableStateOf(WaterTestConfig.DEFAULT_BASELINE_PRESET_NAME) }
    var showCompareSheet by rememberSaveable { mutableStateOf(false) }
    var showShareSheet by rememberSaveable { mutableStateOf(false) }
    var runSessionId by remember { mutableLongStateOf(0L) }

    // Register SensorManager.TYPE_PRESSURE ONLY while screen is visible & resumed; unregisters on exit.
    val activeBarometer = rememberUtilityLifecycleSensor(
        sensorTypes = listOf(Sensor.TYPE_PRESSURE),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_FASTEST,
        enabled = !isUnsupported
    ) { event ->
        if (event.sensor.type == Sensor.TYPE_PRESSURE && event.values.isNotEmpty()) {
            val hpa = event.values[0]
            if (hpa.isFinite() && hpa > 200f && hpa < 1200f) {
                livePressureHpa = hpa
                hasFirstSensorSample = true
                chartSamples.add(hpa)
                if (chartSamples.size > WaterTestConfig.CHART_MAX_POINTS) {
                    chartSamples.removeAt(0)
                }
                if (phase == WaterTestPhase.BASELINE ||
                    (phase == WaterTestPhase.PRESS_TRIAL && !isSettlingBetweenTrials)
                ) {
                    activeWindowSamples.add(hpa)
                }
            }
        }
    }

    // Drive timed sampling for BASELINE and 3x PRESS_TRIAL automatically
    LaunchedEffect(phase, currentTrialNumber, isSettlingBetweenTrials, runSessionId, isUnsupported) {
        if (isUnsupported) return@LaunchedEffect

        when (phase) {
            WaterTestPhase.BASELINE -> {
                activeWindowSamples.clear()
                phaseProgress = 0f
                val totalMs = WaterTestConfig.BASELINE_SAMPLE_DURATION_MS
                val stepMs = 50L
                var elapsed = 0L
                while (elapsed < totalMs) {
                    delay(stepMs)
                    elapsed += stepMs
                    phaseProgress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
                    phaseRemainingSec = (((totalMs - elapsed) + 999L) / 1000L).toInt().coerceAtLeast(0)
                }
                val samples = if (activeWindowSamples.isNotEmpty()) {
                    activeWindowSamples.toList()
                } else if (hasFirstSensorSample) {
                    listOf(livePressureHpa)
                } else {
                    emptyList()
                }
                val (mean, std) = WaterTestEngine.computeMeanAndStd(samples)
                baselineMeanHpa = if (samples.isNotEmpty()) mean else livePressureHpa
                baselineStdDevHpa = std
                recordedTrials.clear()
                currentTrialNumber = 1
                isSettlingBetweenTrials = false
                triggerHaptic(true)
                phase = WaterTestPhase.PRESS_TRIAL
            }

            WaterTestPhase.PRESS_TRIAL -> {
                if (isSettlingBetweenTrials) {
                    phaseProgress = 0f
                    val settleMs = WaterTestConfig.TRIAL_SETTLE_DURATION_MS
                    var elapsed = 0L
                    while (elapsed < settleMs) {
                        delay(50L)
                        elapsed += 50L
                        phaseProgress = (elapsed.toFloat() / settleMs).coerceIn(0f, 1f)
                    }
                    isSettlingBetweenTrials = false
                    triggerHaptic(true)
                } else {
                    activeWindowSamples.clear()
                    phaseProgress = 0f
                    val totalMs = WaterTestConfig.PRESS_TRIAL_DURATION_MS
                    var elapsed = 0L
                    while (elapsed < totalMs) {
                        delay(50L)
                        elapsed += 50L
                        phaseProgress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
                        phaseRemainingSec = (((totalMs - elapsed) + 999L) / 1000L).toInt().coerceAtLeast(0)
                    }
                    val trial = WaterTestEngine.buildTrialMeasurement(
                        trialNumber = currentTrialNumber,
                        baselineHpa = baselineMeanHpa,
                        samples = activeWindowSamples.toList()
                    )
                    recordedTrials.add(trial)
                    triggerHaptic(true)

                    if (currentTrialNumber < WaterTestConfig.REQUIRED_TRIALS_COUNT) {
                        currentTrialNumber += 1
                        isSettlingBetweenTrials = true
                    } else {
                        finalResult = WaterTestEngine.evaluateResult(
                            baselineHpa = baselineMeanHpa,
                            baselineStdDevHpa = baselineStdDevHpa,
                            trials = recordedTrials.toList(),
                            ipRating = selectedIpRating
                        )
                        phase = WaterTestPhase.RESULT
                    }
                }
            }

            else -> Unit
        }
    }

    val startTest: () -> Unit = {
        chartSamples.clear()
        recordedTrials.clear()
        finalResult = null
        comparedBaseline = null
        runSessionId += 1L
        phase = WaterTestPhase.BASELINE
    }

    BackHandler(enabled = showSaveDialog || showCompareSheet || showShareSheet || phase != WaterTestPhase.INTRO) {
        when {
            showSaveDialog -> showSaveDialog = false
            showCompareSheet -> showCompareSheet = false
            showShareSheet -> showShareSheet = false
            phase == WaterTestPhase.BASELINE || phase == WaterTestPhase.PRESS_TRIAL -> {
                phase = WaterTestPhase.INTRO
            }
            phase == WaterTestPhase.RESULT -> {
                phase = WaterTestPhase.INTRO
            }
        }
    }

    InkLazyScaffold(
        title = "Water Resistance Check",
        overline = "Barometric seal pressure test",
        plateHue = accent,
        titleTestTag = "water_test_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "water_test_back_btn",
                onClick = onBack
            )
        },
        plateContent = {
            val fg = LocalContentColor.current
            val fgMuted = colors.mutedOn(
                background = accent,
                foreground = fg,
                preferredAlpha = if (colors.isHighContrast) 0.90f else 0.78f
            )
            if (isUnsupported) {
                Numeral(
                    text = "N/A",
                    unit = "hPa",
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("water_test_unsupported_numeral")
                )
            } else if (phase == WaterTestPhase.RESULT && finalResult != null) {
                val res = finalResult!!
                Numeral(
                    text = String.format(Locale.US, "+%.2f", res.averageRiseHpa),
                    unit = "hPa avg",
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("water_test_result_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Baseline ${String.format(Locale.US, "%.2f", res.baselineHpa)} hPa · ${res.ipRating.label}",
                    style = typography.label,
                    color = fgMuted
                )
            } else {
                val delta = if (phase == WaterTestPhase.PRESS_TRIAL && hasFirstSensorSample) {
                    (livePressureHpa - baselineMeanHpa).coerceAtLeast(0f)
                } else {
                    0f
                }
                Numeral(
                    text = if (hasFirstSensorSample) {
                        if (phase == WaterTestPhase.PRESS_TRIAL) {
                            String.format(Locale.US, "+%.2f", delta)
                        } else {
                            String.format(Locale.US, "%.2f", livePressureHpa)
                        }
                    } else {
                        "--"
                    },
                    unit = if (phase == WaterTestPhase.PRESS_TRIAL) "hPa rise" else "hPa",
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("water_test_live_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = activeBarometer?.name?.let { "Sensor: $it · ${selectedIpRating.label}" }
                        ?: "Barometer ready · ${selectedIpRating.label}",
                    style = typography.label,
                    color = fgMuted
                )
            }
        },
        modifier = modifier
    ) {
        // Persistent non-certification safety disclaimer
        item(key = "water_test_disclaimer") {
            Panel(
                hue = colors.well,
                testTag = "water_test_disclaimer_panel"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.WarningAmber,
                        shape = RubidiumShape.PENTAGON,
                        hue = colors.danger,
                        size = sizes.shapeTileSmall,
                        contentDescription = null
                    )
                    Text(
                        text = "Estimate, not a certification. Never submerge your phone to check.",
                        style = typography.panelTitle,
                        color = colors.ink,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("water_test_disclaimer_text")
                    )
                }
            }
        }

        if (isUnsupported) {
            item(key = "water_test_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Barometer",
                    explanation = "This device does not have a barometric pressure sensor (TYPE_PRESSURE). Without an internal barometer, Rubidium cannot detect air-pressure rise inside the chassis.",
                    testTag = "water_test_unsupported_panel"
                )
            }
        } else {
            when (phase) {
                WaterTestPhase.INTRO -> {
                    item(key = "intro_checks") {
                        SectionHeader(
                            title = "Pre-flight checks",
                            actionLabel = "Ready",
                            actionColor = accent
                        )
                    }

                    item(key = "intro_barometer_panel") {
                        Panel(testTag = "water_test_intro_panel") {
                            SpecRow(
                                label = "Barometer hardware",
                                value = if (hasHardwareBarometer) {
                                    "Present · ${activeBarometer?.name ?: "TYPE_PRESSURE"}"
                                } else {
                                    "Present"
                                },
                                testTag = "water_test_barometer_check",
                                onCopyFeedback = onShowSnackbar
                            )

                            Spacer(Modifier.height(spacing.md))

                            Text(
                                text = "Phone's advertised IP rating",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = "Recorded on any saved baseline or warranty report.",
                                style = typography.label,
                                color = colors.muted
                            )
                            Spacer(Modifier.height(spacing.sm))

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                IpRatingOption.entries.forEach { option ->
                                    Chip(
                                        label = option.label,
                                        selected = selectedIpRating == option,
                                        onClick = { selectedIpRating = option },
                                        testTag = "water_test_ip_${option.name.lowercase()}",
                                        selectedColor = accent
                                    )
                                }
                            }
                        }
                    }

                    item(key = "intro_actions") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = "Start seal check",
                                testTag = "water_test_start_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = accent,
                                icon = Icons.Rounded.PlayArrow,
                                onClick = startTest,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (savedBaselines.isNotEmpty()) {
                                Text(
                                    text = "${savedBaselines.size} saved baseline(s) stored locally for comparison after completing a check.",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }
                    }
                }

                WaterTestPhase.BASELINE -> {
                    item(key = "baseline_instruction") {
                        Panel(testTag = "water_test_baseline_panel") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Step 1 · Baseline",
                                    style = typography.label,
                                    color = accent
                                )
                                LabPill(
                                    text = "${phaseRemainingSec}s left",
                                    hue = accent
                                )
                            }
                            Spacer(Modifier.height(spacing.sm))
                            Text(
                                text = "Place the phone flat and still",
                                style = typography.title,
                                color = colors.ink,
                                modifier = Modifier.testTag("water_test_baseline_heading")
                            )
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = "Sampling a 3-second quiet atmospheric baseline before asking you to press.",
                                style = typography.body,
                                color = colors.muted
                            )
                            Spacer(Modifier.height(spacing.md))
                            LinearProgressIndicator(
                                progress = { phaseProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp),
                                color = accent,
                                trackColor = colors.well
                            )
                        }
                    }

                    item(key = "baseline_live_chart") {
                        WaterTestLiveCurvePanel(
                            samples = chartSamples,
                            livePressureHpa = livePressureHpa,
                            baselineHpa = null,
                            accent = accent
                        )
                    }

                    item(key = "baseline_cancel") {
                        InkButton(
                            text = "Cancel",
                            testTag = "water_test_cancel_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = { phase = WaterTestPhase.INTRO },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                WaterTestPhase.PRESS_TRIAL -> {
                    item(key = "press_instruction") {
                        Panel(testTag = "water_test_press_panel") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Step 2 · Trial $currentTrialNumber of ${WaterTestConfig.REQUIRED_TRIALS_COUNT}",
                                    style = typography.label,
                                    color = accent,
                                    modifier = Modifier.testTag("water_test_trial_label")
                                )
                                LabPill(
                                    text = if (isSettlingBetweenTrials) "Release" else "${phaseRemainingSec}s",
                                    hue = if (isSettlingBetweenTrials) colors.well else accent
                                )
                            }
                            Spacer(Modifier.height(spacing.sm))
                            Text(
                                text = if (isSettlingBetweenTrials) {
                                    "Release thumbs briefly…"
                                } else {
                                    "Press firmly with both thumbs on the two marked circles for 3 seconds"
                                },
                                style = typography.title,
                                color = colors.ink,
                                modifier = Modifier.testTag("water_test_press_heading")
                            )
                            Spacer(Modifier.height(spacing.md))
                            LinearProgressIndicator(
                                progress = { phaseProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp),
                                color = accent,
                                trackColor = colors.well
                            )
                        }
                    }

                    item(key = "press_thumb_circles") {
                        Panel(testTag = "water_test_thumb_targets_panel") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = spacing.md),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ThumbPressCircle(
                                    label = "Left\nthumb",
                                    active = !isSettlingBetweenTrials,
                                    accent = accent,
                                    testTag = "water_test_circle_left"
                                )
                                ThumbPressCircle(
                                    label = "Right\nthumb",
                                    active = !isSettlingBetweenTrials,
                                    accent = accent,
                                    testTag = "water_test_circle_right"
                                )
                            }
                            Text(
                                text = if (isSettlingBetweenTrials) {
                                    "Letting internal pressure settle back to ${String.format(Locale.US, "%.2f", baselineMeanHpa)} hPa"
                                } else {
                                    "Live rise above baseline: ${String.format(Locale.US, "%+.3f", livePressureHpa - baselineMeanHpa)} hPa"
                                },
                                style = typography.label,
                                color = colors.muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    item(key = "press_live_chart") {
                        WaterTestLiveCurvePanel(
                            samples = chartSamples,
                            livePressureHpa = livePressureHpa,
                            baselineHpa = baselineMeanHpa,
                            accent = accent
                        )
                    }

                    item(key = "press_cancel") {
                        InkButton(
                            text = "Cancel",
                            testTag = "water_test_press_cancel_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = { phase = WaterTestPhase.INTRO },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                WaterTestPhase.RESULT -> {
                    val result = finalResult
                    if (result != null) {
                        val verdictHue = when (result.verdict) {
                            WaterTestVerdict.SEAL_INTACT -> colors.cleanHue
                            WaterTestVerdict.WEAK_RESPONSE -> colors.filesHue
                            WaterTestVerdict.INCONCLUSIVE -> colors.danger
                        }

                        item(key = "result_verdict_panel") {
                            Panel(testTag = "water_test_verdict_panel") {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Numeral(
                                        text = String.format(Locale.US, "+%.3f", result.averageRiseHpa),
                                        unit = "hPa avg rise",
                                        size = NumeralSize.TITLE_32,
                                        color = colors.ink,
                                        modifier = Modifier.testTag("water_test_avg_rise_numeral")
                                    )
                                    LabPill(
                                        text = result.verdict.label,
                                        hue = verdictHue,
                                        testTag = "water_test_verdict_pill"
                                    )
                                }
                                Spacer(Modifier.height(spacing.sm))
                                Text(
                                    text = result.verdict.detail,
                                    style = typography.body,
                                    color = colors.muted
                                )
                            }
                        }

                        comparedBaseline?.let { baseline ->
                            item(key = "result_comparison_panel") {
                                val diff = result.averageRiseHpa - baseline.averageRiseHpa
                                Panel(
                                    hue = colors.well,
                                    testTag = "water_test_compare_panel"
                                ) {
                                    SectionHeader(
                                        title = "Compared with \"${baseline.name}\"",
                                        actionLabel = WaterTestEngine.formatDateTime(baseline.savedAtMillis),
                                        actionColor = accent
                                    )
                                    Spacer(Modifier.height(spacing.sm))
                                    Numeral(
                                        text = String.format(Locale.US, "%+.3f", diff),
                                        unit = "hPa difference",
                                        size = NumeralSize.TITLE_32,
                                        color = if (diff >= -0.05f) colors.cleanHue else colors.danger,
                                        modifier = Modifier.testTag("water_test_compare_diff_numeral")
                                    )
                                    Spacer(Modifier.height(spacing.xs))
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Saved baseline was +%.3f hPa (%s) · Current is +%.3f hPa",
                                            baseline.averageRiseHpa,
                                            baseline.verdictLabel,
                                            result.averageRiseHpa
                                        ),
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                            }
                        }

                        item(key = "result_raw_numbers") {
                            Panel(testTag = "water_test_raw_numbers_panel") {
                                SectionHeader(
                                    title = "Raw numbers",
                                    actionLabel = "${result.trials.size} trials",
                                    actionColor = accent
                                )
                                Spacer(Modifier.height(spacing.sm))
                                SpecRow(
                                    label = "Baseline pressure",
                                    value = String.format(
                                        Locale.US,
                                        "%.2f hPa (std %.3f hPa)",
                                        result.baselineHpa,
                                        result.baselineStdDevHpa
                                    ),
                                    testTag = "water_test_raw_baseline",
                                    onCopyFeedback = onShowSnackbar
                                )
                                result.trials.forEach { t ->
                                    SpecRow(
                                        label = "Trial ${t.trialNumber} peak & rise",
                                        value = String.format(
                                            Locale.US,
                                            "%.2f hPa (+%.3f hPa · %d samples)",
                                            t.peakHpa,
                                            t.riseHpa,
                                            t.sampleCount
                                        ),
                                        testTag = "water_test_raw_trial_${t.trialNumber}",
                                        onCopyFeedback = onShowSnackbar
                                    )
                                }
                                SpecRow(
                                    label = "Average / Max rise",
                                    value = String.format(
                                        Locale.US,
                                        "+%.3f hPa avg · +%.3f hPa peak",
                                        result.averageRiseHpa,
                                        result.maxRiseHpa
                                    ),
                                    testTag = "water_test_raw_summary",
                                    onCopyFeedback = onShowSnackbar
                                )
                                SpecRow(
                                    label = "Device & IP rating",
                                    value = "${result.deviceModel} · ${result.ipRating.label}",
                                    testTag = "water_test_raw_device",
                                    onCopyFeedback = onShowSnackbar
                                )
                            }
                        }

                        if (chartSamples.size >= 2) {
                            item(key = "result_curve") {
                                WaterTestLiveCurvePanel(
                                    samples = chartSamples,
                                    livePressureHpa = result.baselineHpa + result.maxRiseHpa,
                                    baselineHpa = result.baselineHpa,
                                    accent = accent,
                                    title = "Recorded pressure curve"
                                )
                            }
                        }

                        item(key = "result_buttons") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                InkButton(
                                    text = "Save as baseline",
                                    testTag = "water_test_save_baseline_btn",
                                    variant = InkButtonVariant.SIGNAL,
                                    hue = accent,
                                    icon = Icons.Rounded.BookmarkAdd,
                                    onClick = {
                                        baselineNameInput = WaterTestConfig.DEFAULT_BASELINE_PRESET_NAME
                                        showSaveDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                InkButton(
                                    text = "Compare with a saved result",
                                    testTag = "water_test_compare_btn",
                                    variant = InkButtonVariant.INK,
                                    icon = Icons.Rounded.CompareArrows,
                                    onClick = { showCompareSheet = true },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                InkButton(
                                    text = "Share result",
                                    testTag = "water_test_share_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.Share,
                                    onClick = { showShareSheet = true },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                InkButton(
                                    text = "Run again",
                                    testTag = "water_test_retry_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.Refresh,
                                    onClick = startTest,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog && finalResult != null) {
        val result = finalResult!!
        val presets = listOf("Before repair", "Factory seal", "After screen swap")
        Dialog(
            title = "Save as baseline",
            subtitle = WaterTestEngine.formatDateTime(result.measuredAtMillis),
            onDismiss = { showSaveDialog = false },
            confirmButton = {
                InkButton(
                    text = "Save",
                    testTag = "water_test_save_confirm_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    onClick = {
                        scope.launch {
                            val saved = baselineStore.saveBaseline(baselineNameInput, result)
                            showSaveDialog = false
                            onShowSnackbar("Saved baseline \"${saved.name}\"")
                        }
                    }
                )
            },
            dismissButton = {
                InkButton(
                    text = "Cancel",
                    testTag = "water_test_save_cancel_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = { showSaveDialog = false }
                )
            }
        ) {
            OutlinedTextField(
                value = baselineNameInput,
                onValueChange = { baselineNameInput = it },
                label = { Text("Baseline name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("water_test_baseline_name_input")
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                presets.forEach { preset ->
                    Chip(
                        label = preset,
                        selected = baselineNameInput == preset,
                        onClick = { baselineNameInput = preset },
                        testTag = "water_test_preset_${preset.lowercase().replace(" ", "_")}",
                        selectedColor = accent
                    )
                }
            }
        }
    }

    if (showCompareSheet && finalResult != null) {
        val result = finalResult!!
        Sheet(
            onDismiss = { showCompareSheet = false },
            title = "Compare with a saved result",
            subtitle = "Select a stored baseline to compute the hPa difference",
            accentColor = accent
        ) {
            if (savedBaselines.isEmpty()) {
                EmptyState(
                    title = "No saved baselines yet",
                    subtitle = "Tap \"Save as baseline\" first to store a reference measurement (for example, before a repair).",
                    accentColor = accent
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    savedBaselines.forEach { saved ->
                        val diff = result.averageRiseHpa - saved.averageRiseHpa
                        Panel(
                            onClick = {
                                comparedBaseline = saved
                                showCompareSheet = false
                            },
                            testTag = "water_test_saved_baseline_${saved.id}"
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = saved.name,
                                        style = typography.panelTitle,
                                        color = colors.ink
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%s · +%.3f hPa · Δ %+.3f hPa",
                                            WaterTestEngine.formatDateTime(saved.savedAtMillis),
                                            saved.averageRiseHpa,
                                            diff
                                        ),
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            baselineStore.deleteBaseline(saved.id)
                                            if (comparedBaseline?.id == saved.id) {
                                                comparedBaseline = null
                                            }
                                        }
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${saved.name}",
                                        tint = colors.muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Close",
                testTag = "water_test_compare_close_btn",
                variant = InkButtonVariant.INK,
                onClick = { showCompareSheet = false },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showShareSheet && finalResult != null) {
        val result = finalResult!!
        Sheet(
            onDismiss = { showShareSheet = false },
            title = "Share warranty evidence",
            subtitle = "${result.deviceModel} · ${WaterTestEngine.formatDateTime(result.measuredAtMillis)}",
            accentColor = accent
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Share warranty card (image + numbers)",
                    testTag = "water_test_share_image_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    icon = Icons.Rounded.Image,
                    onClick = {
                        val msg = WaterTestExporter.shareAsImage(context, result, comparedBaseline)
                        showShareSheet = false
                        onShowSnackbar(msg)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                InkButton(
                    text = "Share plain text report",
                    testTag = "water_test_share_text_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.TextSnippet,
                    onClick = {
                        val msg = WaterTestExporter.shareAsText(context, result, comparedBaseline)
                        showShareSheet = false
                        onShowSnackbar(msg)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                InkButton(
                    text = "Copy warranty summary",
                    testTag = "water_test_copy_summary_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.VerifiedUser,
                    onClick = {
                        val text = WaterTestExporter.buildWarrantyText(result, comparedBaseline)
                        copyLabTextToClipboard(
                            context = context,
                            label = "Water-Seal Evidence",
                            value = text,
                            isSensitive = false
                        )
                        showShareSheet = false
                        onShowSnackbar("Copied warranty evidence summary")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ThumbPressCircle(
    label: String,
    active: Boolean,
    accent: Color,
    testTag: String
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    val ringColor = if (active) accent else colors.muted.copy(alpha = 0.45f)
    val fillColor = if (active) accent.copy(alpha = 0.14f) else colors.well

    Box(
        modifier = Modifier
            .size(96.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = (size.minDimension / 2f) - 4.dp.toPx()
            drawCircle(
                color = fillColor,
                radius = radius,
                center = center
            )
            drawCircle(
                color = ringColor,
                radius = radius,
                center = center,
                style = Stroke(
                    width = 3.dp.toPx(),
                    pathEffect = if (active) null else PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                )
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.WaterDrop,
                contentDescription = null,
                tint = ringColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = typography.label,
                color = if (active) colors.ink else colors.muted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaterTestLiveCurvePanel(
    samples: List<Float>,
    livePressureHpa: Float,
    baselineHpa: Float?,
    accent: Color,
    title: String = "Live barometer pressure"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val capped = samples.takeLast(WaterTestConfig.CHART_MAX_POINTS)
    val refHpa = baselineHpa ?: (capped.minOrNull() ?: livePressureHpa)
    val chartValues = remember(capped, refHpa) {
        if (capped.size >= 2) {
            capped.map { (it - refHpa).coerceAtLeast(0f) }
        } else {
            listOf(0f, 0f)
        }
    }

    Panel(testTag = "water_test_curve_panel") {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = title,
                style = typography.panelTitle,
                color = colors.ink
            )
            Text(
                text = if (baselineHpa != null) {
                    String.format(Locale.US, "Base %.2f hPa", baselineHpa)
                } else {
                    String.format(Locale.US, "%.2f hPa", livePressureHpa)
                },
                style = typography.label,
                color = colors.muted
            )
        }
        Spacer(Modifier.height(spacing.sm))
        LineChart(
            values = chartValues,
            lineColor = accent,
            dotColor = colors.ink,
            height = 112.dp,
            modifier = Modifier.testTag("water_test_line_chart")
        )
    }
}
