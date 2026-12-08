package com.shabab.rubidium.ui.lab.tests

import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.BenchmarkRunEntry
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.CpuBenchmarkTest(
    durationSeconds: Int = 12,
    benchmarkHistory: List<BenchmarkRunEntry> = emptyList(),
    thermalStatusOverride: Int? = null,
    batteryPctOverride: Int? = null,
    isChargingOverride: Boolean? = null,
    lowMemoryOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val scope = rememberCoroutineScope()
    val dateFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.US) }

    val safety = rememberPerformanceSafetyMonitor(
        thermalStatusOverride = thermalStatusOverride,
        batteryPctOverride = batteryPctOverride,
        isChargingOverride = isChargingOverride,
        lowMemoryOverride = lowMemoryOverride
    )
    val latestSafety by rememberUpdatedState(safety)

    var selectedMode by remember { mutableStateOf(CpuBenchMode.SINGLE_CORE) }
    var isRunning by remember { mutableStateOf(false) }
    var currentKernel by remember { mutableStateOf(CpuKernelKind.PRIME_SIEVE) }
    var progress by remember { mutableFloatStateOf(0f) }
    var liveScore by remember { mutableIntStateOf(0) }
    var liveSpeedSeries by remember { mutableStateOf<List<Float>>(emptyList()) }
    var singleOutcome by remember { mutableStateOf<CpuBenchmarkOutcome?>(null) }
    var multiOutcome by remember { mutableStateOf<CpuBenchmarkOutcome?>(null) }
    var sustainedOutcome by remember { mutableStateOf<CpuBenchmarkOutcome?>(null) }
    var sessionHistory by remember { mutableStateOf<List<BenchmarkRunEntry>>(emptyList()) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    val stopFlag = remember { AtomicBoolean(false) }
    val abortReasonRef = remember { AtomicReference<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(safety.thermalStatus, safety.lowMemoryWarning, isRunning) {
        if (isRunning) {
            if (safety.isThermalSevereOrHigher) {
                abortReasonRef.compareAndSet(null, "Stopped automatically: thermal status ${safety.thermalStatusLabel}")
                stopFlag.set(true)
            } else if (safety.lowMemoryWarning) {
                abortReasonRef.compareAndSet(null, "Stopped automatically: low-memory warning")
                stopFlag.set(true)
            }
        }
    }

    val cancelBenchmark: (String?) -> Unit = { reason ->
        if (isRunning) {
            if (reason != null) abortReasonRef.compareAndSet(null, reason)
            stopFlag.set(true)
        }
    }

    BackHandler(enabled = isRunning) {
        cancelBenchmark("Cancelled via Back")
    }

    DisposableEffect(Unit) {
        onDispose {
            stopFlag.set(true)
            activeJob?.cancel()
        }
    }

    PerformanceBackgroundAbortEffect(enabled = isRunning) {
        cancelBenchmark("Stopped automatically: app went to background")
    }

    // Shared pre-start guard (W3.5): battery <20% and not charging, or
    // already at SEVERE, refuses the run with a Skipped result.
    val checkGuardAndRefuse: () -> Boolean = {
        val decision = decidePerformanceGuard(
            PerformanceGuardInputs(
                batteryPct = latestSafety.batteryPct,
                isCharging = latestSafety.isCharging,
                isThermalSevereOrHigher = latestSafety.isThermalSevereOrHigher
            )
        )
        if (decision is PerformanceGuardDecision.Refuse) {
            statusNotice = decision.note
            completeTest(TestStatus.SKIPPED, decision.note)
            false
        } else {
            true
        }
    }

    val launchBenchmark: (CpuBenchMode, Int, Boolean) -> Unit = { mode, seconds, isSustainedRun ->
        if (!isRunning && checkGuardAndRefuse()) {
            triggerHaptic(false)
            stopFlag.set(false)
            abortReasonRef.set(null)
            statusNotice = null
            progress = 0f
            liveScore = 0
            liveSpeedSeries = emptyList()
            isRunning = true

            val modeAtStart = mode
            activeJob = scope.launch {
                val outcome = withContext(Dispatchers.Default) {
                    executeCpuBenchmarkBlocking(
                        mode = modeAtStart,
                        durationSeconds = seconds,
                        shouldStop = { stopFlag.get() },
                        abortReasonProvider = { abortReasonRef.get() },
                        currentTempProvider = { latestSafety.temperatureC },
                        onProgress = { prog ->
                            scope.launch(Dispatchers.Main.immediate) {
                                currentKernel = prog.currentKernel
                                progress = prog.progress
                                liveScore = prog.liveScore
                                liveSpeedSeries = prog.speedSeries
                            }
                        }
                    )
                }

                isRunning = false
                progress = if (outcome.abortedReason == null) 1f else progress
                liveSpeedSeries = outcome.speedSeries
                liveScore = outcome.totalScore

                if (outcome.abortedReason != null) {
                    statusNotice = outcome.abortedReason
                    triggerHaptic(false)
                } else {
                    if (isSustainedRun) {
                        sustainedOutcome = outcome
                    } else if (modeAtStart == CpuBenchMode.SINGLE_CORE) {
                        singleOutcome = outcome
                    } else {
                        multiOutcome = outcome
                    }
                    val sustainedLabel = String.format(Locale.US, "%.0f%%", outcome.sustainedPct)
                    val runLabel = if (isSustainedRun) "Sustained (60s multi)" else modeAtStart.label
                    val mv = buildMap {
                        put("mode", runLabel)
                        put("score", "${outcome.totalScore}")
                        singleOutcome?.let { put("singleScore", "${it.totalScore}") }
                        multiOutcome?.let { put("multiScore", "${it.totalScore}") }
                        put("sustainedPct", sustainedLabel)
                        put("peakTempC", String.format(Locale.US, "%.1f °C", outcome.peakTempC))
                        CpuKernelKind.entries.forEach { k ->
                            outcome.kernelOpsPerSec[k]?.let { put(k.label, "$it ops/s") }
                        }
                    }
                    sessionHistory = (listOf(
                        BenchmarkRunEntry(
                            testId = "cpu_benchmark",
                            timestamp = System.currentTimeMillis(),
                            primaryScore = outcome.totalScore.toFloat(),
                            primaryLabel = "${outcome.totalScore} pts ($runLabel)",
                            secondaryLabel = "Sustained $sustainedLabel · Peak ${String.format(Locale.US, "%.1f °C", outcome.peakTempC)}",
                            measuredValues = mv
                        )
                    ) + sessionHistory).take(10)
                    triggerHaptic(true)
                    suggestPass(
                        note = "$runLabel score ${outcome.totalScore} · Sustained $sustainedLabel",
                        measuredValues = mv
                    )
                }
            }
        }
    }

    val startBenchmark: () -> Unit = {
        launchBenchmark(selectedMode, durationSeconds, false)
    }

    val startSustainedBenchmark: () -> Unit = {
        launchBenchmark(CpuBenchMode.MULTI_CORE, 60, true)
    }

    val activeOutcome = if (selectedMode == CpuBenchMode.SINGLE_CORE) {
        singleOutcome ?: multiOutcome ?: sustainedOutcome
    } else {
        multiOutcome ?: singleOutcome ?: sustainedOutcome
    }
    val combinedHistory = remember(sessionHistory, benchmarkHistory) {
        (sessionHistory + benchmarkHistory).distinctBy { it.timestamp }.take(10)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("cpu_benchmark_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "cpu_bench_safety") {
            PerformanceSafetyBanner(safety = safety)
        }

        item(key = "cpu_bench_controls") {
            Panel(testTag = "cpu_benchmark_controls_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.Speed,
                        shape = RubidiumShape.BURST,
                        hue = colors.hardwareHue,
                        size = sizes.shapeTileLarge,
                        contentDescription = "CPU benchmark"
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isRunning) "Running · ${currentKernel.label}" else "Compute benchmark",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = if (liveScore > 0) "$liveScore" else "—",
                            unit = if (liveScore > 0) "pts" else null,
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("cpu_benchmark_live_score")
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
                Segmented(
                    options = CpuBenchMode.entries.map { it to it.label },
                    selected = selectedMode,
                    onSelect = { selectedMode = it },
                    enabled = !isRunning,
                    testTagPrefix = "cpu_bench_mode"
                )
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = progress,
                    hue = if (isRunning) colors.hardwareHue else colors.cleanHue,
                    modifier = Modifier.testTag("cpu_benchmark_progress_bar")
                )
                Spacer(Modifier.height(spacing.md))
                if (isRunning) {
                    InkButton(
                        text = "Cancel benchmark",
                        testTag = "cpu_benchmark_cancel_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Close,
                        onClick = {
                            triggerHaptic(false)
                            cancelBenchmark("Cancelled by user")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    InkButton(
                        text = "Run ${selectedMode.label} (${durationSeconds}s)",
                        testTag = "cpu_benchmark_start_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.PlayArrow,
                        onClick = startBenchmark,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(spacing.sm))
                    InkButton(
                        text = "Run sustained test (60s multi-core)",
                        testTag = "cpu_benchmark_sustained_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.PlayArrow,
                        onClick = startSustainedBenchmark,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                statusNotice?.let { notice ->
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = notice,
                        style = typography.label,
                        color = colors.danger,
                        modifier = Modifier.testTag("cpu_benchmark_abort_notice")
                    )
                }
            }
        }

        if (liveSpeedSeries.size >= 2) {
            item(key = "cpu_bench_speed_chart") {
                Panel(testTag = "cpu_benchmark_chart_panel") {
                    Text(
                        text = "Speed over time (ops/sec)",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    LineChart(
                        values = liveSpeedSeries,
                        lineColor = colors.ink,
                        dotColor = colors.hardwareHue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cpu_benchmark_speed_chart")
                    )
                }
            }
        }

        if (activeOutcome != null) {
            item(key = "cpu_bench_results") {
                Panel(testTag = "cpu_benchmark_results_panel") {
                    Text(
                        text = "Results (${activeOutcome.mode.label})",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Single-core", style = typography.label, color = colors.muted)
                            Numeral(
                                text = singleOutcome?.totalScore?.toString() ?: "—",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("cpu_benchmark_single_result")
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Multi-core", style = typography.label, color = colors.muted)
                            Numeral(
                                text = multiOutcome?.totalScore?.toString() ?: "—",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("cpu_benchmark_multi_result")
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Sustained", style = typography.label, color = colors.muted)
                            Numeral(
                                text = sustainedOutcome?.sustainedPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("cpu_benchmark_sustained_result")
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.md))
                    CpuKernelKind.entries.forEach { kernel ->
                        val ops = activeOutcome.kernelOpsPerSec[kernel]
                        SpecRow(
                            label = kernel.label,
                            value = if (ops != null) "$ops ops/s" else "—",
                            testTag = "cpu_bench_kernel_${kernel.name.lowercase()}"
                        )
                    }
                }
            }
        }

        if (combinedHistory.isNotEmpty()) {
            item(key = "cpu_bench_history") {
                Panel(testTag = "cpu_benchmark_history_panel") {
                    Text(
                        text = "Past runs",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    if (combinedHistory.size >= 2) {
                        Spacer(Modifier.height(spacing.sm))
                        LineChart(
                            values = combinedHistory.asReversed().map { it.primaryScore },
                            lineColor = colors.ink,
                            dotColor = colors.hardwareHue,
                            height = sizes.miniChartHeight,
                            compact = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cpu_benchmark_history_chart")
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        combinedHistory.take(5).forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = sizes.minTouchTarget)
                                    .clip(RoundedCornerShape(radii.chip))
                                    .background(colors.well)
                                    .padding(horizontal = spacing.md, vertical = spacing.sm)
                                    .testTag("cpu_benchmark_history_row_$idx"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.primaryLabel,
                                        style = typography.panelTitle,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${dateFmt.format(Date(entry.timestamp))}${entry.secondaryLabel?.let { " · $it" }.orEmpty()}",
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

        item(key = "cpu_bench_note") {
            PerformanceRelativeNotePanel(testTag = "cpu_benchmark_relative_note")
        }
    }
}

@Composable
fun TestLiveScope.RamTest(
    targetCapMbOverride: Int? = null,
    thermalStatusOverride: Int? = null,
    batteryPctOverride: Int? = null,
    isChargingOverride: Boolean? = null,
    lowMemoryOverride: Boolean? = null
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val scope = rememberCoroutineScope()

    val safety = rememberPerformanceSafetyMonitor(
        thermalStatusOverride = thermalStatusOverride,
        batteryPctOverride = batteryPctOverride,
        isChargingOverride = isChargingOverride,
        lowMemoryOverride = lowMemoryOverride
    )

    var isRunning by remember { mutableStateOf(false) }
    var phaseLabel by remember { mutableStateOf("Ready to test RAM bandwidth, latency, and 0x55/0xAA pattern stability") }
    var progress by remember { mutableFloatStateOf(0f) }
    var outcome by remember { mutableStateOf<RamTestOutcome?>(null) }

    val stopFlag = remember { AtomicBoolean(false) }
    val abortReasonRef = remember { AtomicReference<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(safety.thermalStatus, safety.lowMemoryWarning, isRunning) {
        if (isRunning) {
            if (safety.lowMemoryWarning) {
                abortReasonRef.compareAndSet(null, "Aborted automatically: low-memory warning")
                stopFlag.set(true)
            } else if (safety.isThermalSevereOrHigher) {
                abortReasonRef.compareAndSet(null, "Stopped automatically: thermal status ${safety.thermalStatusLabel}")
                stopFlag.set(true)
            }
        }
    }

    val cancelRamTest: (String?) -> Unit = { reason ->
        if (isRunning) {
            if (reason != null) abortReasonRef.compareAndSet(null, reason)
            stopFlag.set(true)
        }
    }

    BackHandler(enabled = isRunning) {
        cancelRamTest("Cancelled via Back")
    }

    DisposableEffect(Unit) {
        onDispose {
            stopFlag.set(true)
            activeJob?.cancel()
        }
    }

    PerformanceBackgroundAbortEffect(enabled = isRunning) {
        cancelRamTest("Stopped automatically: app went to background")
    }

    val checkRamGuardAndRefuse: () -> Boolean = {
        val decision = decidePerformanceGuard(
            PerformanceGuardInputs(
                batteryPct = safety.batteryPct,
                isCharging = safety.isCharging,
                isThermalSevereOrHigher = safety.isThermalSevereOrHigher
            )
        )
        if (decision is PerformanceGuardDecision.Refuse) {
            phaseLabel = decision.note
            completeTest(TestStatus.SKIPPED, decision.note)
            false
        } else {
            true
        }
    }

    val startRamTest: () -> Unit = {
        if (!isRunning && checkRamGuardAndRefuse()) {
            triggerHaptic(false)
            stopFlag.set(false)
            abortReasonRef.set(null)
            outcome = null
            progress = 0.02f
            phaseLabel = "Starting memory checks…"
            isRunning = true

            activeJob = scope.launch {
                val res = withContext(Dispatchers.Default) {
                    executeRamBenchmarkBlocking(
                        context = context,
                        targetCapMbOverride = targetCapMbOverride,
                        shouldStop = { stopFlag.get() },
                        abortReasonProvider = { abortReasonRef.get() },
                        onStep = { stepLabel, stepFrac ->
                            scope.launch(Dispatchers.Main.immediate) {
                                phaseLabel = stepLabel
                                progress = stepFrac
                            }
                        }
                    )
                }
                isRunning = false
                outcome = res
                progress = if (res.abortedReason == null) 1f else progress

                if (res.abortedReason != null) {
                    phaseLabel = res.abortedReason
                    triggerHaptic(false)
                } else if (res.mismatches == 0) {
                    phaseLabel = "Verified ${res.verifiedBytes / (1024L * 1024L)} MB · 0 mismatches"
                    triggerHaptic(true)
                    suggestPass(
                        note = String.format(
                            Locale.US,
                            "Copy %.0f MB/s · Latency %.1f ns · 0 mismatches",
                            res.seqCopyMBs,
                            res.randomLatencyNs
                        ),
                        measuredValues = mapOf(
                            "writeMBs" to String.format(Locale.US, "%.0f MB/s", res.seqWriteMBs),
                            "readMBs" to String.format(Locale.US, "%.0f MB/s", res.seqReadMBs),
                            "copyMBs" to String.format(Locale.US, "%.0f MB/s", res.seqCopyMBs),
                            "latencyNs" to String.format(Locale.US, "%.1f ns", res.randomLatencyNs),
                            "verifiedMB" to "${res.verifiedBytes / (1024L * 1024L)} MB",
                            "mismatches" to "0"
                        )
                    )
                } else {
                    phaseLabel = "${res.mismatches} bit mismatches detected"
                    triggerHaptic(false)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("ram_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "ram_safety") {
            PerformanceSafetyBanner(safety = safety)
        }

        item(key = "ram_controls") {
            Panel(testTag = "ram_test_controls_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.Memory,
                        shape = RubidiumShape.GEM,
                        hue = if (outcome != null && outcome?.abortedReason == null && outcome?.mismatches == 0) {
                            colors.cleanHue
                        } else {
                            colors.hardwareHue
                        },
                        size = sizes.shapeTileLarge,
                        contentDescription = "RAM test"
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "0x55 / 0xAA stability & bandwidth",
                            style = typography.label,
                            color = colors.muted
                        )
                        Text(
                            text = phaseLabel,
                            style = typography.panelTitle,
                            color = if (outcome?.abortedReason != null || (outcome?.mismatches ?: 0) > 0) {
                                colors.danger
                            } else {
                                colors.ink
                            },
                            modifier = Modifier.testTag("ram_test_phase_label")
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = progress,
                    hue = if (outcome?.mismatches == 0 && outcome?.abortedReason == null) colors.cleanHue else colors.hardwareHue
                )
                Spacer(Modifier.height(spacing.md))
                if (isRunning) {
                    InkButton(
                        text = "Cancel RAM test",
                        testTag = "ram_test_cancel_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Close,
                        onClick = {
                            triggerHaptic(false)
                            cancelRamTest("Cancelled by user")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    InkButton(
                        text = "Run RAM test",
                        testTag = "ram_test_start_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.PlayArrow,
                        onClick = startRamTest,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        outcome?.let { res ->
            item(key = "ram_results") {
                Panel(testTag = "ram_test_results_panel") {
                    Text(
                        text = "Memory measurements",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Seq copy", style = typography.label, color = colors.muted)
                            Numeral(
                                text = String.format(Locale.US, "%.0f", res.seqCopyMBs),
                                unit = "MB/s",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("ram_test_copy_speed")
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Rand latency", style = typography.label, color = colors.muted)
                            Numeral(
                                text = String.format(Locale.US, "%.1f", res.randomLatencyNs),
                                unit = "ns",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("ram_test_latency")
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.md))
                    SpecRow(
                        label = "Sequential read",
                        value = String.format(Locale.US, "%.0f MB/s", res.seqReadMBs),
                        testTag = "ram_test_seq_read_row"
                    )
                    SpecRow(
                        label = "Sequential write",
                        value = String.format(Locale.US, "%.0f MB/s", res.seqWriteMBs),
                        testTag = "ram_test_seq_write_row"
                    )
                    SpecRow(
                        label = "Pattern check (0x55 / 0xAA)",
                        value = "${res.verifiedBytes / (1024L * 1024L)} MB verified · ${res.mismatches} mismatches",
                        testTag = "ram_test_pattern_row"
                    )
                }
            }
        }

        item(key = "ram_note") {
            PerformanceRelativeNotePanel(
                extraNote = "Kotlin measurement; differs from native tools. Tests up to 25% of available RAM and aborts on low-memory warnings.",
                testTag = "ram_test_relative_note"
            )
        }
    }
}
