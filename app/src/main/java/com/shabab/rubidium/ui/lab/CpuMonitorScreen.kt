package com.shabab.rubidium.ui.lab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuCoreTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.LabChartSeries
import com.shabab.rubidium.ui.design.lab.MultiLineChart
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.lab.modules.LiveSamplingBar
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CpuMonitorScreen(
    viewModel: CpuMonitorViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val socState by viewModel.socState.collectAsStateWithLifecycle()
    val samplingRate by viewModel.samplingRate.collectAsStateWithLifecycle()
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()
    val selectedCores by viewModel.selectedCores.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val corePalette = remember(colors) {
        listOf(
            colors.hardwareHue,
            colors.signal,
            colors.appsHue,
            colors.filesHue,
            colors.cleanHue,
            colors.warn,
            colors.ink,
            colors.danger
        )
    }

    val soc = (socState as? ResourceState.Success)?.data
    val avgLoad = remember(soc) {
        soc?.allCores?.filter { it.isOnline }?.map { it.loadPercent }?.average()?.toFloat() ?: 0f
    }
    var showApproxLoadInfo by remember { mutableStateOf(false) }

    InkLazyScaffold(
        title = "CPU Monitor",
        overline = if (isPaused) "Stream paused" else "All 8 cores · ${samplingRate.label}",
        plateHue = colors.hardwareHue,
        collapseOnScroll = false,
        titleTestTag = "cpu_monitor_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "cpu_monitor_back_btn",
                onClick = onBack
            )
        },
        plateContent = if (soc != null) {
            {
                val fg = LocalContentColor.current
                Numeral(
                    text = "${avgLoad.roundToInt()}",
                    unit = "% avg load",
                    size = NumeralSize.TITLE_32,
                    color = fg
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "${selectedCores.size} of ${soc.totalCores} cores overlaid · 60s window",
                    style = typography.label,
                    color = colors.mutedOn(colors.hardwareHue, fg)
                )
            }
        } else null,
        modifier = modifier.testTag("cpu_monitor_screen")
    ) {
        when (val state = socState) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "cpu_mon_state") {
                    StateContainer(
                        state = state,
                        accentColor = colors.hardwareHue,
                        onRetry = {}
                    ) {}
                }
            }
            is ResourceState.Success -> {
                val data = state.data
                val allCores = data.allCores
                val overallMinMhz = allCores.minOfOrNull { it.minMhz } ?: 403
                val overallMaxMhz = allCores.maxOfOrNull { it.maxMhz } ?: 2630

                item(key = "cpu_mon_limited_banner") {
                    AvailabilityBanner(
                        availability = LabAvailability.Limited(
                            reason = "Overall CPU load % may be approximate on Android 8+.",
                            explanation = "Unprivileged apps on Android 8 and newer cannot read /proc/stat directly, so overall CPU load is estimated from per-core frequency residency."
                        ),
                        onOpenInfo = { _, _ -> showApproxLoadInfo = true },
                        testTag = "cpu_mon_load_banner"
                    )
                }

                item(key = "cpu_mon_overview_card") {
                    Panel(testTag = "cpu_mon_overview_card") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = "Overall clock range",
                                    style = typography.label,
                                    color = colors.muted
                                )
                                Text(
                                    text = "$overallMinMhz – $overallMaxMhz MHz",
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("cpu_mon_overall_clock_range")
                                )
                            }
                            Spacer(Modifier.width(spacing.sm))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "CPU load",
                                    style = typography.label,
                                    color = colors.muted
                                )
                                Numeral(
                                    text = "${avgLoad.roundToInt()}",
                                    unit = "%",
                                    size = NumeralSize.TITLE_32,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("cpu_mon_overall_load_numeral")
                                )
                            }
                        }
                    }
                }

                item(key = "cpu_mon_controls") {
                    LiveSamplingBar(
                        isPaused = isPaused,
                        onTogglePaused = viewModel::togglePaused,
                        samplingRate = samplingRate,
                        onSelectSamplingRate = viewModel::setSamplingRate,
                        testTagPrefix = "cpu_mon"
                    )
                }

                item(key = "cpu_mon_chart") {
                    val series = allCores
                        .filter { it.index in selectedCores }
                        .map { core ->
                            LabChartSeries(
                                id = "core_${core.index}",
                                label = "C${core.index}",
                                color = corePalette[core.index % corePalette.size],
                                values = core.history60s,
                                latestLabel = "${core.currentMhz} MHz"
                            )
                        }
                    Panel(testTag = "cpu_mon_chart_panel") {
                        SectionHeader(
                            title = "Overlaid core clocks",
                            actionLabel = if (isPaused) "Paused" else "Live"
                        )
                        Spacer(Modifier.height(spacing.gap))
                        MultiLineChart(
                            series = series,
                            minValue = 300f,
                            maxValue = 2700f,
                            height = 240.dp,
                            rangeLabels = "300 MHz" to "2.7 GHz"
                        )
                    }
                }

                item(key = "cpu_mon_core_toggles") {
                    Panel(testTag = "cpu_mon_toggles_panel") {
                        SectionHeader(title = "Toggle cores")
                        Spacer(Modifier.height(spacing.sm))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Chip(
                                label = "All 8 cores",
                                selected = selectedCores.size == allCores.size,
                                selectedColor = colors.ink,
                                testTag = "cpu_mon_all_cores_chip",
                                onClick = viewModel::selectAllCores
                            )
                            Chip(
                                label = "Prime + Perf",
                                selected = selectedCores == setOf(0, 1, 2, 3),
                                selectedColor = colors.ink,
                                testTag = "cpu_mon_big_cores_chip",
                                onClick = viewModel::selectPrimeAndPerfOnly
                            )
                        }
                        Spacer(Modifier.height(spacing.sm))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            allCores.forEach { core ->
                                val coreColor = corePalette[core.index % corePalette.size]
                                val isSelected = core.index in selectedCores
                                Chip(
                                    label = "C${core.index} · ${core.currentMhz} MHz",
                                    selected = isSelected,
                                    leadingDotColor = coreColor,
                                    selectedColor = coreColor,
                                    testTag = "cpu_mon_toggle_core_${core.index}",
                                    onClick = { viewModel.toggleCore(core.index) }
                                )
                            }
                        }
                    }
                }

                item(key = "cpu_mon_sort_panel") {
                    Panel(testTag = "cpu_mon_sort_panel") {
                        SectionHeader(
                            title = "Per-core clocks",
                            actionLabel = sortMode.label
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Segmented(
                            options = CpuMonitorSortMode.entries.map { it to it.label },
                            selected = sortMode,
                            onSelect = viewModel::setSortMode,
                            testTagPrefix = "cpu_mon_sort"
                        )
                    }
                }

                val sortedCores = when (sortMode) {
                    CpuMonitorSortMode.CORE -> allCores.sortedBy { it.index }
                    CpuMonitorSortMode.CLOCK -> allCores.sortedWith(
                        compareByDescending<CpuCoreTelemetry> { if (it.isOnline) it.currentMhz else -1 }
                            .thenBy { it.index }
                    )
                    CpuMonitorSortMode.LOAD -> allCores.sortedWith(
                        compareByDescending<CpuCoreTelemetry> { if (it.isOnline) it.loadPercent else -1f }
                            .thenBy { it.index }
                    )
                }

                items(
                    items = sortedCores,
                    key = { "cpu_mon_row_${it.index}" }
                ) { core ->
                    val coreColor = corePalette[core.index % corePalette.size]
                    val clusterLabel = when (core.cluster) {
                        CpuClusterKind.PRIME -> "Prime"
                        CpuClusterKind.PERFORMANCE -> "Perf"
                        CpuClusterKind.EFFICIENCY -> "Eff"
                    }
                    val span = (core.maxMhz - core.minMhz).coerceAtLeast(1)
                    val rangeFraction = if (core.isOnline) {
                        ((core.currentMhz - core.minMhz).toFloat() / span.toFloat()).coerceIn(0.05f, 1f)
                    } else {
                        0f
                    }
                    Panel(
                        contentPadding = spacing.gap,
                        onClick = { viewModel.toggleCore(core.index) },
                        testTag = "cpu_mon_summary_core_${core.index}"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                SignalDot(color = coreColor)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Core ${core.index} ($clusterLabel)",
                                        style = typography.panelTitle,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${core.minMhz}–${core.maxMhz} MHz · ${core.activeGovernor}",
                                        style = typography.label,
                                        color = colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(spacing.sm))
                            Numeral(
                                text = if (core.isOnline) "${core.currentMhz}" else "—",
                                unit = if (core.isOnline) "MHz" else "Offline",
                                size = NumeralSize.VITAL_22,
                                color = colors.ink,
                                modifier = Modifier.testTag("cpu_mon_core_freq_${core.index}")
                            )
                        }
                        Spacer(Modifier.height(spacing.sm))
                        SegBar(
                            progress = rangeFraction,
                            hue = if (core.isOnline) coreColor else colors.muted,
                            height = sizes.segBarHeight,
                            modifier = Modifier.testTag("cpu_mon_core_bar_${core.index}")
                        )
                    }
                }
            }
        }
    }

    if (showApproxLoadInfo) {
        InfoSheet(
            title = "Approximate CPU load",
            explanation = "Android 8+ restricts access to kernel /proc/stat counters for third-party apps. Overall load % is estimated from active core clock scaling across online clusters.",
            onDismiss = { showApproxLoadInfo = false }
        )
    }
}
