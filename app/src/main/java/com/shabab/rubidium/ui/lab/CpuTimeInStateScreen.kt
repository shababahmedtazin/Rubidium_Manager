package com.shabab.rubidium.ui.lab

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuClusterTimeInState
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.TimeInStateBaseline
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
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
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CpuTimeInStateScreen(
    viewModel: CpuTimeInStateViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.tisState.collectAsStateWithLifecycle()
    val selectedCluster by viewModel.selectedCluster.collectAsStateWithLifecycle()
    val selectedBaseline by viewModel.selectedBaseline.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()

    var showResetConfirm by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val data = (state as? ResourceState.Success)?.data
    val activeClusterData: CpuClusterTimeInState? = data?.clusters?.firstOrNull {
        it.cluster == selectedCluster
    } ?: data?.clusters?.firstOrNull()

    val totalSeconds = when (selectedBaseline) {
        TimeInStateBaseline.SINCE_BOOT -> activeClusterData?.totalSinceBootSeconds ?: data?.totalSinceBootSeconds ?: 0L
        TimeInStateBaseline.SINCE_RESET -> activeClusterData?.totalSinceResetSeconds ?: data?.totalSinceResetSeconds ?: 0L
    }
    val totalFormatted = formatHms(totalSeconds)

    InkLazyScaffold(
        title = "CPU Time in State",
        overline = "${selectedCluster.label} cluster · ${selectedBaseline.label}",
        plateHue = colors.hardwareHue,
        collapseOnScroll = false,
        titleTestTag = "cpu_tis_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "cpu_tis_back_btn",
                onClick = onBack
            )
        },
        plateContent = if (data != null) {
            {
                val fg = LocalContentColor.current
                Numeral(
                    text = totalFormatted,
                    size = NumeralSize.TITLE_32,
                    color = fg,
                    modifier = Modifier.testTag("cpu_tis_hero_duration")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Total time tracked $totalFormatted",
                    style = typography.label,
                    color = colors.mutedOn(colors.hardwareHue, fg),
                    modifier = Modifier.testTag("cpu_tis_total_tracked")
                )
            }
        } else null,
        modifier = modifier.testTag("cpu_tis_screen")
    ) {
        when (val res = state) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "cpu_tis_state") {
                    StateContainer(
                        state = res,
                        accentColor = colors.hardwareHue,
                        onRetry = {}
                    ) {}
                }
            }
            is ResourceState.Success -> {
                val tis = res.data
                if (tis.availability !is LabAvailability.Available) {
                    item(key = "cpu_tis_avail_banner") {
                        AvailabilityBanner(
                            availability = tis.availability,
                            testTag = "cpu_tis_avail_banner"
                        )
                    }
                }
                if (tis.availability is LabAvailability.Unsupported) return@InkLazyScaffold

                item(key = "cpu_tis_controls") {
                    Panel(testTag = "cpu_tis_controls_panel") {
                        Text(
                            text = "Total time tracked $totalFormatted",
                            style = typography.panelTitle,
                            color = colors.ink,
                            modifier = Modifier.testTag("cpu_tis_header_total")
                        )
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = "Cluster",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Segmented(
                            options = listOf(
                                CpuClusterKind.EFFICIENCY to "Efficiency",
                                CpuClusterKind.PERFORMANCE to "Performance",
                                CpuClusterKind.PRIME to "Prime"
                            ),
                            selected = selectedCluster,
                            onSelect = viewModel::selectCluster,
                            testTagPrefix = "cpu_tis_cluster"
                        )
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = "Baseline",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Segmented(
                            options = listOf(
                                TimeInStateBaseline.SINCE_BOOT to TimeInStateBaseline.SINCE_BOOT.label,
                                TimeInStateBaseline.SINCE_RESET to TimeInStateBaseline.SINCE_RESET.label
                            ),
                            selected = selectedBaseline,
                            onSelect = viewModel::selectBaseline,
                            testTagPrefix = "cpu_tis_baseline"
                        )
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = "Sort",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Segmented(
                            options = CpuTimeInStateSortMode.entries.map { it to it.label },
                            selected = sortMode,
                            onSelect = viewModel::setSortMode,
                            testTagPrefix = "cpu_tis_sort"
                        )
                        Spacer(Modifier.height(spacing.md))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = "Reset baseline",
                                testTag = "cpu_tis_reset_btn",
                                variant = InkButtonVariant.QUIET,
                                icon = Icons.Rounded.Refresh,
                                onClick = { showResetConfirm = true }
                            )
                            InkButton(
                                text = "Share",
                                testTag = "cpu_tis_share_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = colors.hardwareHue,
                                icon = Icons.Rounded.Share,
                                onClick = {
                                    triggerHaptic(false)
                                    val report = buildTimeInStateReport(
                                        cluster = selectedCluster,
                                        baseline = selectedBaseline,
                                        totalFormatted = totalFormatted,
                                        clusterData = activeClusterData
                                    )
                                    copyLabTextToClipboard(
                                        context = context,
                                        label = "CPU Time in State",
                                        value = report,
                                        isSensitive = false
                                    )
                                    onShowSnackbar("Time-in-state report ready to share")
                                }
                            )
                        }
                    }
                }

                item(key = "cpu_tis_list_hdr") {
                    SectionHeader(
                        title = "${selectedCluster.label} residency",
                        actionLabel = "${activeClusterData?.entries?.size ?: 0} states"
                    )
                }

                val rawEntries = activeClusterData?.entries.orEmpty()
                val entries = when (sortMode) {
                    CpuTimeInStateSortMode.FREQUENCY -> rawEntries.sortedWith(
                        compareBy<com.shabab.rubidium.data.model.CpuFrequencyStateEntry> { it.isDeepSleep }
                            .thenByDescending { it.freqMhz }
                    )
                    CpuTimeInStateSortMode.TIME -> rawEntries.sortedByDescending { entry ->
                        when (selectedBaseline) {
                            TimeInStateBaseline.SINCE_BOOT -> entry.sinceBootSeconds
                            TimeInStateBaseline.SINCE_RESET -> entry.sinceResetSeconds
                        }
                    }
                }
                items(
                    items = entries,
                    key = { "cpu_tis_entry_${selectedCluster.name}_${it.freqMhz}" }
                ) { entry ->
                    val entrySeconds = when (selectedBaseline) {
                        TimeInStateBaseline.SINCE_BOOT -> entry.sinceBootSeconds
                        TimeInStateBaseline.SINCE_RESET -> entry.sinceResetSeconds
                    }
                    val fraction = if (totalSeconds > 0L) {
                        (entrySeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val pctText = String.format(Locale.US, "%.1f%%", fraction * 100f)
                    val durationText = formatHms(entrySeconds)
                    val rowHue = if (entry.isDeepSleep) colors.cleanHue else colors.hardwareHue

                    Panel(
                        contentPadding = spacing.gap,
                        testTag = if (entry.isDeepSleep) "cpu_tis_row_deep_sleep" else "cpu_tis_row_${entry.freqMhz}"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.label,
                                style = typography.panelTitle,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(spacing.sm))
                            LabPill(
                                text = pctText,
                                hue = if (entry.isDeepSleep) colors.cleanHue else colors.well,
                                testTag = if (entry.isDeepSleep) "cpu_tis_pct_deep_sleep" else "cpu_tis_pct_${entry.freqMhz}"
                            )
                            Spacer(Modifier.width(spacing.sm))
                            Text(
                                text = durationText,
                                style = typography.label,
                                color = colors.muted,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.height(spacing.sm))
                        SegBar(
                            progress = fraction,
                            hue = rowHue,
                            height = sizes.segBarHeight
                        )
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        Dialog(
            title = "Reset time-in-state baseline?",
            message = "This snapshots the current hardware counters so 'Since reset' tracks residency starting now.",
            confirmLabel = "Reset",
            accentColor = colors.hardwareHue,
            confirmTestTag = "cpu_tis_reset_confirm_btn",
            dismissTestTag = "cpu_tis_reset_cancel_btn",
            onConfirm = {
                showResetConfirm = false
                viewModel.resetBaseline()
                viewModel.selectBaseline(TimeInStateBaseline.SINCE_RESET)
                onShowSnackbar("Time-in-state baseline reset")
            },
            onDismiss = { showResetConfirm = false }
        )
    }
}

private fun formatHms(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hrs = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
}

private fun buildTimeInStateReport(
    cluster: CpuClusterKind,
    baseline: TimeInStateBaseline,
    totalFormatted: String,
    clusterData: CpuClusterTimeInState?
): String = buildString {
    appendLine("RUBIDIUM CPU TIME IN STATE")
    appendLine("Cluster: ${cluster.label} · Baseline: ${baseline.label}")
    appendLine("Total time tracked $totalFormatted")
    appendLine("----------------------------------------")
    val entries = clusterData?.entries.orEmpty()
    val total = when (baseline) {
        TimeInStateBaseline.SINCE_BOOT -> clusterData?.totalSinceBootSeconds ?: 0L
        TimeInStateBaseline.SINCE_RESET -> clusterData?.totalSinceResetSeconds ?: 0L
    }
    entries.forEach { entry ->
        val secs = when (baseline) {
            TimeInStateBaseline.SINCE_BOOT -> entry.sinceBootSeconds
            TimeInStateBaseline.SINCE_RESET -> entry.sinceResetSeconds
        }
        val pct = if (total > 0L) (secs * 100f / total.toFloat()) else 0f
        appendLine(
            String.format(
                Locale.US,
                "%-14s %5.1f%%  %s",
                entry.label,
                pct,
                formatHms(secs)
            )
        )
    }
}.trim()
