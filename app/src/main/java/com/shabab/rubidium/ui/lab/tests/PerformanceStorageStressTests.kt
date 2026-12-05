package com.shabab.rubidium.ui.lab.tests

import android.os.StatFs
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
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
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.StorageSpeedTest(
    availableBytesOverride: Long? = null,
    tempFileBytesOverride: Long? = null,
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

    val sizeOptions = remember { listOf(64 to "64 MB", 256 to "256 MB", 512 to "512 MB") }
    var selectedSizeMb by remember { mutableIntStateOf(64) }
    var isRunning by remember { mutableStateOf(false) }
    var phaseLabel by remember { mutableStateOf("Choose size and start sequential + 4 KB random I/O benchmark") }
    var progress by remember { mutableFloatStateOf(0f) }
    var outcome by remember { mutableStateOf<StorageSpeedOutcome?>(null) }

    val freeBytes = remember(context.cacheDir, availableBytesOverride, outcome) {
        availableBytesOverride ?: runCatching { StatFs(context.cacheDir.absolutePath).availableBytes }.getOrDefault(0L)
    }
    val freeMb = (freeBytes / (1024L * 1024L)).toInt().coerceAtLeast(0)
    val requiredMb = selectedSizeMb + 32
    val hasEnoughSpace = freeBytes >= (selectedSizeMb.toLong() * 1024L * 1024L + 32L * 1024L * 1024L)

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

    val cancelStorageTest: (String?) -> Unit = { reason ->
        if (isRunning) {
            if (reason != null) abortReasonRef.compareAndSet(null, reason)
            stopFlag.set(true)
        }
    }

    BackHandler(enabled = isRunning) {
        cancelStorageTest("Cancelled via Back")
    }

    DisposableEffect(context.cacheDir) {
        cleanupStaleStorageBenchFiles(context.cacheDir)
        onDispose {
            stopFlag.set(true)
            activeJob?.cancel()
            cleanupStaleStorageBenchFiles(context.cacheDir)
        }
    }

    val startStorageTest: () -> Unit = {
        if (!isRunning && hasEnoughSpace) {
            triggerHaptic(false)
            stopFlag.set(false)
            abortReasonRef.set(null)
            outcome = null
            progress = 0.05f
            phaseLabel = "Preparing ${selectedSizeMb} MB temp file…"
            isRunning = true

            val chosenSize = selectedSizeMb
            activeJob = scope.launch {
                val res = withContext(Dispatchers.IO) {
                    executeStorageBenchmarkBlocking(
                        cacheDir = context.cacheDir,
                        selectedSizeMb = chosenSize,
                        actualTempBytesOverride = tempFileBytesOverride,
                        availableBytesOverride = availableBytesOverride,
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
                } else {
                    phaseLabel = "Completed ${res.selectedSizeMb} MB benchmark · Temp file deleted"
                    triggerHaptic(true)
                    suggestPass(
                        note = String.format(
                            Locale.US,
                            "%d MB · Write %.0f MB/s · Read %.0f MB/s · 4K R/W %d/%d IOPS",
                            res.selectedSizeMb,
                            res.seqWriteMBs,
                            res.seqReadMBs,
                            res.randReadIops,
                            res.randWriteIops
                        ),
                        measuredValues = mapOf(
                            "sizeMb" to "${res.selectedSizeMb} MB",
                            "seqWriteMBs" to String.format(Locale.US, "%.0f MB/s", res.seqWriteMBs),
                            "seqReadMBs" to String.format(Locale.US, "%.0f MB/s", res.seqReadMBs),
                            "randReadIops" to "${res.randReadIops} IOPS",
                            "randWriteIops" to "${res.randWriteIops} IOPS",
                            "tempCleaned" to if (res.tempFilesCleaned) "Yes" else "No"
                        )
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("storage_speed_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "storage_safety") {
            PerformanceSafetyBanner(safety = safety)
        }

        item(key = "storage_controls") {
            Panel(testTag = "storage_speed_controls_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.Storage,
                        shape = RubidiumShape.PENTAGON,
                        hue = if (outcome != null && outcome?.abortedReason == null) {
                            colors.cleanHue
                        } else {
                            colors.hardwareHue
                        },
                        size = sizes.shapeTileLarge,
                        contentDescription = "Storage speed test"
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App cache storage · Free $freeMb MB",
                            style = typography.label,
                            color = colors.muted
                        )
                        Text(
                            text = phaseLabel,
                            style = typography.panelTitle,
                            color = if (outcome?.abortedReason != null || !hasEnoughSpace) {
                                colors.danger
                            } else {
                                colors.ink
                            },
                            modifier = Modifier.testTag("storage_speed_phase_label")
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
                Segmented(
                    options = sizeOptions,
                    selected = selectedSizeMb,
                    onSelect = { selectedSizeMb = it },
                    enabled = !isRunning,
                    testTagPrefix = "storage_size"
                )
                Spacer(Modifier.height(spacing.md))
                if (!hasEnoughSpace) {
                    Panel(hue = colors.danger, testTag = "storage_insufficient_space_warning") {
                        val fg = colors.onHue(colors.danger)
                        Text(
                            text = "Need at least $requiredMb MB free (including 32 MB safety headroom), only $freeMb MB available.",
                            style = typography.body,
                            color = fg
                        )
                    }
                    Spacer(Modifier.height(spacing.md))
                }
                SegBar(
                    progress = progress,
                    hue = if (outcome != null && outcome?.abortedReason == null) colors.cleanHue else colors.hardwareHue
                )
                Spacer(Modifier.height(spacing.md))
                if (isRunning) {
                    InkButton(
                        text = "Cancel storage test",
                        testTag = "storage_speed_cancel_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Close,
                        onClick = {
                            triggerHaptic(false)
                            cancelStorageTest("Cancelled by user")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    InkButton(
                        text = "Run ${selectedSizeMb} MB storage test",
                        testTag = "storage_speed_start_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.PlayArrow,
                        enabled = hasEnoughSpace,
                        onClick = startStorageTest,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        outcome?.let { res ->
            if (res.abortedReason == null) {
                item(key = "storage_results") {
                    Panel(testTag = "storage_speed_results_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Throughput & IOPS (${res.selectedSizeMb} MB)",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            LabPill(
                                text = if (res.tempFilesCleaned) "Temp files cleaned" else "Cleanup pending",
                                hue = if (res.tempFilesCleaned) colors.cleanHue else colors.warn,
                                testTag = "storage_temp_cleaned_pill"
                            )
                        }
                        Spacer(Modifier.height(spacing.sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Seq write", style = typography.label, color = colors.muted)
                                Numeral(
                                    text = String.format(Locale.US, "%.0f", res.seqWriteMBs),
                                    unit = "MB/s",
                                    size = NumeralSize.VITAL_22,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("storage_seq_write_speed")
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Seq read", style = typography.label, color = colors.muted)
                                Numeral(
                                    text = String.format(Locale.US, "%.0f", res.seqReadMBs),
                                    unit = "MB/s",
                                    size = NumeralSize.VITAL_22,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("storage_seq_read_speed")
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.md))
                        SpecRow(
                            label = "4 KB random read",
                            value = "${res.randReadIops} IOPS",
                            testTag = "storage_rand_read_iops"
                        )
                        SpecRow(
                            label = "4 KB random write",
                            value = "${res.randWriteIops} IOPS",
                            testTag = "storage_rand_write_iops"
                        )
                    }
                }
            }
        }

        item(key = "storage_cache_note") {
            PerformanceRelativeNotePanel(
                extraNote = "OS page caching can inflate read numbers. All temporary benchmark files are deleted right after completion.",
                testTag = "storage_cache_note"
            )
        }
    }
}

@Composable
fun TestLiveScope.StressTest(
    durationSeconds: Int = 300,
    thermalStatusOverride: Int? = null,
    batteryPctOverride: Int? = null,
    isChargingOverride: Boolean? = null,
    tempOverrideC: Float? = null,
    lowMemoryOverride: Boolean? = null,
    syntheticThrottleSampleOverride: Pair<Float, Float>? = null
) {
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
        tempOverrideC = tempOverrideC,
        lowMemoryOverride = lowMemoryOverride
    )
    val latestSafety by rememberUpdatedState(safety)

    var showConfirmDialog by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var remainingSeconds by remember(durationSeconds) { mutableIntStateOf(durationSeconds) }
    var progress by remember { mutableFloatStateOf(0f) }
    var tempSeries by remember { mutableStateOf<List<Float>>(emptyList()) }
    var clockSeries by remember { mutableStateOf<List<Float>>(emptyList()) }
    var peakTempC by remember { mutableFloatStateOf(safety.temperatureC) }
    var throttlingPct by remember { mutableStateOf<Float?>(null) }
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

    val cancelStressTest: (String?) -> Unit = { reason ->
        if (isRunning) {
            if (reason != null) abortReasonRef.compareAndSet(null, reason)
            stopFlag.set(true)
        }
    }

    BackHandler(enabled = isRunning) {
        cancelStressTest("Cancelled via Back")
    }

    DisposableEffect(Unit) {
        onDispose {
            stopFlag.set(true)
            activeJob?.cancel()
        }
    }

    val beginStressRun: () -> Unit = {
        if (!isRunning) {
            showConfirmDialog = false
            triggerHaptic(false)
            stopFlag.set(false)
            abortReasonRef.set(null)
            statusNotice = null
            throttlingPct = null
            remainingSeconds = durationSeconds
            progress = 0f
            tempSeries = listOf(latestSafety.temperatureC)
            val initClk = latestSafety.cpuClockAvgMhz.let { if (it > 0) it.toFloat() else 1800f }
            clockSeries = listOf(initClk)
            peakTempC = latestSafety.temperatureC
            isRunning = true

            activeJob = scope.launch {
                val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
                val workerRunning = AtomicBoolean(true)
                val totalOps = AtomicLong(0L)
                val sortSource = IntArray(4_096) { (it * 1103515245 + 12345) }

                val workers = (0 until threads).map { threadId ->
                    Thread({
                        val digest = MessageDigest.getInstance("SHA-256")
                        val hashBlock = ByteArray(8_192) { ((it + threadId) and 0xFF).toByte() }
                        val sortWork = IntArray(sortSource.size)
                        var seed = threadId * 31 + 1
                        var sink = 0
                        while (workerRunning.get() && !stopFlag.get()) {
                            sink = sink xor PerformanceComputeKernels.runKernelOnce(
                                kind = CpuKernelKind.entries[seed.and(3)],
                                digest = digest,
                                hashBlock = hashBlock,
                                sortSource = sortSource,
                                sortWork = sortWork,
                                seed = seed
                            )
                            seed += 1
                            totalOps.incrementAndGet()
                        }
                        if (sink == Int.MIN_VALUE) totalOps.addAndGet(0L)
                    }, "rb-stress-$threadId").apply { start() }
                }

                val totalMs = durationSeconds.coerceAtLeast(1) * 1000L
                val tickMs = if (totalMs >= 10_000L) 500L else (totalMs / 6L).coerceAtLeast(50L)
                val startNs = System.nanoTime()
                var lastSampleNs = startNs
                var lastOps = 0L
                val throughputSamples = mutableListOf<Float>()
                val temps = mutableListOf(latestSafety.temperatureC)
                val clocks = mutableListOf<Float>()

                try {
                    while (!stopFlag.get()) {
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        if (elapsedMs >= totalMs) break
                        delay(tickMs)

                        val nowNs = System.nanoTime()
                        val deltaSec = ((nowNs - lastSampleNs) / 1_000_000_000.0).coerceAtLeast(0.02)
                        val curOps = totalOps.get()
                        val opsPerSec = ((curOps - lastOps).coerceAtLeast(1L) / deltaSec).toFloat()
                        lastOps = curOps
                        lastSampleNs = nowNs
                        throughputSamples.add(opsPerSec)

                        val snap = latestSafety
                        temps.add(snap.temperatureC)
                        if (snap.temperatureC > peakTempC) peakTempC = snap.temperatureC

                        val clockVal = if (snap.cpuClockAvgMhz > 0) {
                            snap.cpuClockAvgMhz.toFloat()
                        } else {
                            // Proxy clock estimate scaled cleanly when sysfs cpufreq is masked by SELinux
                            val firstRate = throughputSamples.firstOrNull()?.coerceAtLeast(1f) ?: 1f
                            (1800f * (opsPerSec / firstRate)).coerceIn(400f, 3600f)
                        }
                        clocks.add(clockVal)

                        val frac = ((nowNs - startNs).toFloat() / (totalMs * 1_000_000f)).coerceIn(0f, 1f)
                        progress = frac
                        remainingSeconds = ((totalMs - (nowNs - startNs) / 1_000_000L) / 1000L)
                            .toInt()
                            .coerceAtLeast(0)
                        tempSeries = temps.toList()
                        clockSeries = if (clocks.size >= 2) clocks.toList() else listOf(initClk, clockVal)

                        if (snap.isThermalSevereOrHigher) {
                            abortReasonRef.compareAndSet(null, "Stopped automatically: thermal status ${snap.thermalStatusLabel}")
                            stopFlag.set(true)
                        } else if (snap.lowMemoryWarning) {
                            abortReasonRef.compareAndSet(null, "Stopped automatically: low-memory warning")
                            stopFlag.set(true)
                        }
                    }
                } finally {
                    workerRunning.set(false)
                    withContext(Dispatchers.IO) {
                        workers.forEach { runCatching { it.join(800L) } }
                    }
                }

                val aborted = abortReasonRef.get()
                isRunning = false

                val computedThrottlePct = when {
                    syntheticThrottleSampleOverride != null -> {
                        val (peak, end) = syntheticThrottleSampleOverride
                        if (peak > 0f) (((peak - end) / peak) * 100f).coerceIn(0f, 100f) else 0f
                    }
                    throughputSamples.size >= 4 -> {
                        val earlyAvg = throughputSamples.take((throughputSamples.size / 3).coerceAtLeast(1)).average().toFloat()
                        val lateAvg = throughputSamples.takeLast((throughputSamples.size / 3).coerceAtLeast(1)).average().toFloat()
                        if (earlyAvg > 0f) (((earlyAvg - lateAvg) / earlyAvg) * 100f).coerceIn(0f, 100f) else 0f
                    }
                    else -> 0f
                }

                throttlingPct = computedThrottlePct
                if (aborted != null) {
                    statusNotice = aborted
                    triggerHaptic(false)
                } else {
                    progress = 1f
                    remainingSeconds = 0
                    val avgClock = clockSeries.takeIf { it.isNotEmpty() }?.average()?.toInt() ?: 0
                    triggerHaptic(true)
                    suggestPass(
                        note = String.format(
                            Locale.US,
                            "%ds completed · Throttling %.0f%% · Peak %.1f °C",
                            durationSeconds,
                            computedThrottlePct,
                            peakTempC
                        ),
                        measuredValues = mapOf(
                            "durationSec" to "${durationSeconds}s",
                            "throttlingPct" to String.format(Locale.US, "%.0f%%", computedThrottlePct),
                            "peakTempC" to String.format(Locale.US, "%.1f °C", peakTempC),
                            "avgClockMhz" to "${avgClock} MHz"
                        )
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("stress_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "stress_safety") {
            PerformanceSafetyBanner(safety = safety)
        }

        item(key = "stress_controls") {
            Panel(testTag = "stress_test_controls_panel") {
                val mins = remainingSeconds / 60
                val secs = remainingSeconds % 60
                val timeFormatted = String.format(Locale.US, "%02d:%02d", mins, secs)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.LocalFireDepartment,
                        shape = RubidiumShape.SOFT_BURST,
                        hue = if (throttlingPct != null && statusNotice == null) colors.cleanHue else colors.hardwareHue,
                        size = sizes.shapeTileLarge,
                        contentDescription = "Thermal stress test"
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isRunning) "All cores loaded · Remaining" else "5-minute thermal endurance",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = timeFormatted,
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("stress_test_timer_numeral")
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = progress,
                    hue = if (isRunning) colors.hardwareHue else colors.cleanHue
                )
                Spacer(Modifier.height(spacing.md))
                if (isRunning) {
                    InkButton(
                        text = "Cancel stress test",
                        testTag = "stress_test_cancel_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Close,
                        onClick = {
                            triggerHaptic(false)
                            cancelStressTest("Cancelled by user")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    InkButton(
                        text = "Start 5-minute stress test",
                        testTag = "stress_test_start_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.PlayArrow,
                        onClick = {
                            triggerHaptic(false)
                            showConfirmDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                statusNotice?.let { notice ->
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = notice,
                        style = typography.label,
                        color = colors.danger,
                        modifier = Modifier.testTag("stress_test_abort_notice")
                    )
                }
            }
        }

        if (tempSeries.size >= 2) {
            item(key = "stress_temp_chart") {
                Panel(testTag = "stress_test_temp_chart_panel") {
                    Text(
                        text = "Live temperature (°C)",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    LineChart(
                        values = tempSeries,
                        lineColor = colors.ink,
                        dotColor = colors.hardwareHue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stress_test_temp_chart")
                    )
                }
            }
        }

        if (clockSeries.size >= 2) {
            item(key = "stress_clock_chart") {
                Panel(testTag = "stress_test_clock_chart_panel") {
                    Text(
                        text = "Live CPU clock (MHz)",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    LineChart(
                        values = clockSeries,
                        lineColor = colors.ink,
                        dotColor = colors.cleanHue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stress_test_clock_chart")
                    )
                }
            }
        }

        throttlingPct?.let { pct ->
            item(key = "stress_summary_result") {
                Panel(testTag = "stress_test_result_panel") {
                    Text(
                        text = "Thermal stability summary",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Throttling", style = typography.label, color = colors.muted)
                            Numeral(
                                text = String.format(Locale.US, "%.0f", pct),
                                unit = "%",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("stress_test_throttling_result")
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Peak temp", style = typography.label, color = colors.muted)
                            Numeral(
                                text = String.format(Locale.US, "%.1f", peakTempC),
                                unit = "°C",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("stress_test_peak_temp_result")
                            )
                        }
                    }
                }
            }
        }

        item(key = "stress_note") {
            PerformanceRelativeNotePanel(
                extraNote = "Auto-stops at Severe thermal status or low memory.",
                testTag = "stress_test_relative_note"
            )
        }
    }

    if (showConfirmDialog) {
        Dialog(onDismissRequest = { showConfirmDialog = false }) {
            Panel(
                hue = colors.surface,
                testTag = "stress_test_confirm_dialog"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.WarningAmber,
                        shape = RubidiumShape.PENTAGON,
                        hue = colors.hardwareHue,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Confirm stress test"
                    )
                    Text(
                        text = "Confirm 5-minute stress test",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = if (safety.isLowBatteryWarning) {
                        "Battery is ${safety.batteryPct}% and not charging. This test drives all CPU cores continuously and auto-stops on Severe heat or low memory."
                    } else {
                        "This test loads all CPU cores continuously to measure thermal throttling and auto-stops at Severe thermal status or low memory."
                    },
                    style = typography.body,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Cancel",
                        testTag = "stress_test_confirm_cancel_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = { showConfirmDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Start stress test",
                        testTag = "stress_test_confirm_btn",
                        variant = InkButtonVariant.INK,
                        onClick = beginStressRun,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
