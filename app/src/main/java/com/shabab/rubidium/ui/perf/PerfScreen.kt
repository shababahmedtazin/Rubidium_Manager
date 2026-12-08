package com.shabab.rubidium.ui.perf

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.NetworkTransport
import com.shabab.rubidium.data.model.ProcessEntry
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.ThermalStatus
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerfScreen(
    viewModel: PerfViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PerfEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    val snapshot = (uiState.systemState as? ResourceState.Success)?.data

    // W2.2 — this app's own PSS, shown in the Processes tab when Android
    // hides other apps' processes. Read once per composition; PSS is a
    // snapshot, not a stream.
    val perfContext = LocalContext.current
    val ownPssKb = remember(perfContext) {
        runCatching {
            val am = perfContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.getProcessMemoryInfo(intArrayOf(Process.myPid()))
                .firstOrNull()?.totalPss ?: 0
        }.getOrDefault(0)
    }
    val targetPlateHue = if (uiState.selectedTab == PerfTab.THERMAL) {
        when (snapshot?.thermalStatus) {
            ThermalStatus.SEVERE -> lerp(colors.hardwareHue, colors.danger, 0.85f)
            ThermalStatus.MODERATE -> lerp(colors.hardwareHue, colors.signal, 0.50f)
            ThermalStatus.LIGHT -> lerp(colors.filesHue, colors.hardwareHue, 0.72f)
            ThermalStatus.NONE, null -> colors.hardwareHue
        }
    } else {
        colors.hardwareHue
    }

    val animatedPlateHue by animateColorAsState(
        targetValue = targetPlateHue,
        animationSpec = tween(motion.colorCrossfadeMs),
        label = "perf_plate_hue"
    )

    val isError = uiState.systemState is ResourceState.Error

    val plateMetric: Pair<String, String?> = remember(uiState.selectedTab, snapshot, Formatters.useFahrenheit, Formatters.useMbps) {
        if (snapshot == null) {
            "—" to null
        } else {
            when (uiState.selectedTab) {
                // W3.2 — the hero shows the average frequency-load
                // estimate (the honest CPU number); /proc/stat
                // cpuLoadPercent is still in the CPU tab's details.
                PerfTab.CPU -> "${snapshot.cpuFreqLoadPercent.roundToInt()}" to "%"
                PerfTab.RAM -> "${snapshot.ramPercent.roundToInt()}" to "%"
                PerfTab.NETWORK -> Formatters.formatNetSpeedFull(snapshot.netDownKbps).substringBefore(" ") to
                    Formatters.formatNetSpeedFull(snapshot.netDownKbps).substringAfter(" ", "")
                PerfTab.THERMAL -> Formatters.formatCelsius(snapshot.cpuTempC).dropLast(2) to
                    if (Formatters.useFahrenheit) "°F" else "°C"
                PerfTab.PROCESSES -> "${snapshot.processes.size}" to "tasks"
            }
        }
    }

    val plateCaption = remember(uiState.selectedTab, snapshot, uiState.isPaused) {
        when {
            uiState.isPaused -> "Stream paused"
            snapshot == null -> "Sampling hardware bus"
            uiState.selectedTab == PerfTab.THERMAL -> "Thermal ${snapshot.thermalStatus.label} · ${Formatters.formatCelsius(snapshot.batteryTempC)} cell"
            uiState.selectedTab == PerfTab.RAM -> "${Formatters.formatMbAsGbOrMb(snapshot.ramUsedMb)} of ${Formatters.formatMbAsGbOrMb(snapshot.ramTotalMb)}"
            uiState.selectedTab == PerfTab.NETWORK -> "${snapshot.netTransport.label} · ↑ ${Formatters.formatNetSpeedFull(snapshot.netUpKbps)}"
            uiState.selectedTab == PerfTab.PROCESSES -> "${snapshot.processes.sumOf { it.threads }} active threads"
            else -> "${snapshot.governor.label} · ${Formatters.formatCelsius(snapshot.cpuTempC)}"
        }
    }

    BackHandler(enabled = uiState.inspectedProcess != null) {
        viewModel.inspectProcess(null)
    }

    InkLazyScaffold(
        title = stringResource(R.string.perf_title),
        overline = if (uiState.isPaused) "Telemetry paused" else "Live ${uiState.samplingRate.label} telemetry",
        plateHue = animatedPlateHue,
        collapseOnScroll = true,
        titleTestTag = "perf_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back to Tools",
                testTag = "perf_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.BugReport,
                shape = RubidiumShape.BURST,
                hue = if (isError) colors.danger else colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Simulate bus fault",
                testTag = "perf_error_sim_btn",
                onClick = {
                    if (isError) viewModel.retry() else viewModel.simulateError()
                }
            )
        },
        plateContent = {
            val fg = LocalContentColor.current
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Numeral(
                    text = plateMetric.first,
                    unit = plateMetric.second,
                    size = NumeralSize.DISPLAY_72,
                    color = fg
                )
                Text(
                    text = plateCaption,
                    style = typography.label,
                    color = colors.mutedOn(animatedPlateHue, fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = spacing.sm)
                )
            }
        },
        modifier = modifier.toolSharedBounds(if (uiState.selectedTab == PerfTab.THERMAL) "tool_thermal" else "tool_perf")
    ) {
        item(key = "perf_tabs") {
            Segmented(
                options = listOf(
                    PerfTab.CPU to stringResource(R.string.perf_tab_cpu),
                    PerfTab.RAM to stringResource(R.string.perf_tab_ram),
                    PerfTab.NETWORK to stringResource(R.string.perf_tab_network),
                    PerfTab.THERMAL to stringResource(R.string.perf_tab_thermal),
                    PerfTab.PROCESSES to stringResource(R.string.perf_tab_processes)
                ),
                selected = uiState.selectedTab,
                testTagPrefix = "perf_tab",
                onSelect = viewModel::selectTab
            )
        }

        item(key = "perf_controls") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Segmented(
                    options = SamplingRate.entries.map { it to it.label },
                    selected = uiState.samplingRate,
                    testTagPrefix = "perf_rate",
                    onSelect = viewModel::setSamplingRate
                )
                InkButton(
                    text = if (uiState.isPaused) "Play" else "Pause",
                    testTag = "perf_play_pause_toggle",
                    variant = InkButtonVariant.INK,
                    icon = if (uiState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    onClick = { viewModel.setPaused(!uiState.isPaused) }
                )
            }
        }

        when (val state = uiState.systemState) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "perf_state_container") {
                    StateContainer(
                        state = state,
                        accentColor = animatedPlateHue,
                        onRetry = viewModel::retry,
                        content = {}
                    )
                }
            }
            is ResourceState.Success -> {
                val data = state.data
                when (uiState.selectedTab) {
                    PerfTab.CPU -> {
                        item(key = "cpu_tab") {
                            CpuTabContent(
                                snapshot = data,
                                accentColor = animatedPlateHue,
                                onSelectGovernor = viewModel::selectGovernor
                            )
                        }
                    }
                    PerfTab.RAM -> {
                        item(key = "ram_tab") {
                            RamTabContent(snapshot = data)
                        }
                    }
                    PerfTab.NETWORK -> {
                        item(key = "net_tab") {
                            NetworkTabContent(
                                snapshot = data,
                                onSelectTransport = viewModel::selectTransport
                            )
                        }
                    }
                    PerfTab.THERMAL -> {
                        item(key = "thermal_tab") {
                            ThermalTabContent(
                                snapshot = data,
                                plateHue = animatedPlateHue,
                                onCycleThermal = viewModel::cycleThermalStatus
                            )
                        }
                    }
                    PerfTab.PROCESSES -> {
                        item(key = "proc_header_and_controls") {
                            ProcessesHeroAndFilter(
                                snapshot = data,
                                query = uiState.processQuery,
                                sort = uiState.processSort,
                                onQueryChange = viewModel::updateProcessQuery,
                                onSelectSort = viewModel::selectProcessSort
                            )
                        }
                        // W2.2 — Android 8+ does not expose other apps'
                        // processes to third-party apps, so the list is
                        // empty by design. Say so (with this app's own
                        // memory) instead of showing a misleading
                        // "no matching processes" empty state.
                        val processesRestricted = "processes" in data.unavailableFields
                        if (processesRestricted) {
                            item(key = "proc_restricted_info") {
                                ProcessesRestrictedInfo(ownPssKb = ownPssKb)
                            }
                        }
                        val filtered = data.processes.filter { proc ->
                            uiState.processQuery.isBlank() ||
                                proc.name.contains(uiState.processQuery, ignoreCase = true) ||
                                proc.pid.toString().contains(uiState.processQuery)
                        }.let { list ->
                            when (uiState.processSort) {
                                ProcessSort.CPU -> list.sortedByDescending { it.cpuPercent }
                                ProcessSort.RAM -> list.sortedByDescending { it.ramMb }
                                ProcessSort.NAME -> list.sortedBy { it.name.lowercase() }
                            }
                        }
                        if (filtered.isEmpty()) {
                            if (!processesRestricted) {
                                item(key = "proc_empty") {
                                    EmptyState(
                                        title = "No matching processes",
                                        subtitle = "Clear your PID or package query to view active tasks.",
                                        accentColor = colors.hardwareHue,
                                        actionLabel = "Clear filter",
                                        onAction = { viewModel.updateProcessQuery("") }
                                    )
                                }
                            }
                        } else {
                            items(
                                items = filtered,
                                key = { it.pid }
                            ) { process ->
                                ProcessRowCard(
                                    process = process,
                                    onClick = { viewModel.inspectProcess(process) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.inspectedProcess?.let { proc ->
        ProcessDetailsSheet(
            process = proc,
            accentColor = animatedPlateHue,
            onDismiss = { viewModel.inspectProcess(null) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CpuTabContent(
    snapshot: SystemSnapshot,
    accentColor: Color,
    onSelectGovernor: (CpuGovernor) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val peakMhz = snapshot.cpuCores.maxOfOrNull { it.currentMhz } ?: 0
    val activeCores = snapshot.cpuCores.count { it.loadPercent >= 12f }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)) {
        Panel(testTag = "perf_cpu_hero") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalDot(color = colors.signal)
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = "60s CPU freq load (est.)",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.height(spacing.md))
            LineChart(
                values = snapshot.cpuHistory60s,
                lineColor = colors.ink,
                dotColor = colors.signal
            )
            Spacer(Modifier.height(spacing.gap))
            SegBar(
                progress = snapshot.cpuFreqLoadPercent / 100f,
                hue = colors.hardwareHue,
                height = sizes.segBarHeight
            )
            Spacer(Modifier.height(spacing.gap))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Avg freq load (est.)", "${snapshot.cpuFreqLoadPercent.roundToInt()}%"),
                    DefinitionItem("Peak clock", String.format(Locale.US, "%.2f GHz", peakMhz / 1000f)),
                    DefinitionItem("Active cores", "$activeCores / ${snapshot.cpuCores.size}"),
                    DefinitionItem("Governor", snapshot.governor.label)
                )
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
            SectionHeader(
                title = "8-Core Matrix",
                actionLabel = snapshot.governor.label,
                actionColor = accentColor
            )
            BarChart(
                values = snapshot.cpuCores.map { it.loadPercent },
                maxValue = 100f,
                barColor = colors.ink,
                columnColors = snapshot.cpuCores.map { core ->
                    when (core.cluster) {
                        "PRIME" -> colors.signal
                        "PERF" -> colors.hardwareHue
                        else -> colors.cleanHue
                    }
                },
                secondaryLabels = snapshot.cpuCores.map { "C${it.index}" },
                bottomLabels = snapshot.cpuCores.map {
                    String.format(Locale.US, "%.1fG", it.currentMhz / 1000f)
                }
            )
            Text(
                text = "CPU governor (Read-only preview)",
                style = typography.label,
                color = colors.muted
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                CpuGovernor.entries.forEach { gov ->
                    Chip(
                        label = gov.label,
                        selected = snapshot.governor == gov,
                        testTag = "cpu_gov_${gov.name.lowercase()}",
                        onClick = { onSelectGovernor(gov) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RamTabContent(snapshot: SystemSnapshot) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val totalPlusSwap = (snapshot.ramTotalMb + snapshot.ramSwapTotalMb).toFloat().coerceAtLeast(1f)
    val usedFrac = snapshot.ramUsedMb / totalPlusSwap
    val cachedFrac = snapshot.ramCachedMb / totalPlusSwap
    val swapFrac = snapshot.ramSwapUsedMb / totalPlusSwap

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "perf_ram_hero") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalDot(color = colors.signal)
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = "60s Memory pressure",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.height(spacing.md))
            LineChart(
                values = snapshot.ramHistory60s,
                lineColor = colors.ink,
                dotColor = colors.signal
            )
            Spacer(Modifier.height(spacing.gap))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Used", Formatters.formatMbAsGbOrMb(snapshot.ramUsedMb)),
                    DefinitionItem("Free", Formatters.formatMbAsGbOrMb(snapshot.ramFreeMb)),
                    DefinitionItem("Cached", Formatters.formatMbAsGbOrMb(snapshot.ramCachedMb)),
                    DefinitionItem("ZRAM swap", Formatters.formatMbAsGbOrMb(snapshot.ramSwapUsedMb))
                )
            )
        }

        Panel {
            SectionHeader(
                title = "Pool allocation",
                actionLabel = Formatters.formatMbAsGbOrMb(snapshot.ramTotalMb),
                actionColor = colors.ink
            )
            Spacer(Modifier.height(spacing.md))
            SegBar(
                segments = listOf(
                    usedFrac to colors.hardwareHue,
                    cachedFrac to colors.cleanHue,
                    swapFrac to colors.filesHue
                ),
                height = sizes.storageBarHeight
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkTabContent(
    snapshot: SystemSnapshot,
    onSelectTransport: (NetworkTransport) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "perf_net_hero") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalDot(color = colors.signal)
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "Downlink stream",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Chip(
                    label = snapshot.netTransport.label,
                    selected = true,
                    leadingDotColor = colors.hardwareHue,
                    testTag = "net_hero_transport_pill",
                    onClick = {
                        val all = NetworkTransport.entries
                        val next = all[(all.indexOf(snapshot.netTransport) + 1) % all.size]
                        onSelectTransport(next)
                    }
                )
            }
            Spacer(Modifier.height(spacing.md))
            LineChart(
                values = snapshot.netHistory60s,
                lineColor = colors.ink,
                dotColor = colors.signal
            )
            Spacer(Modifier.height(spacing.gap))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Downlink", Formatters.formatNetSpeedFull(snapshot.netDownKbps)),
                    DefinitionItem("Uplink", Formatters.formatNetSpeedFull(snapshot.netUpKbps)),
                    DefinitionItem(
                        "Session RX / TX",
                        "${Formatters.formatSessionMb(snapshot.netSessionDownMb)} / ${Formatters.formatSessionMb(snapshot.netSessionUpMb)}"
                    ),
                    DefinitionItem("Peak RX", Formatters.formatNetSpeedFull(snapshot.netPeakDownKbps))
                )
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(
                text = "Interface filter (Telemetry preview)",
                style = typography.label,
                color = colors.muted
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                NetworkTransport.entries.forEach { transport ->
                    Chip(
                        label = transport.label,
                        selected = snapshot.netTransport == transport,
                        testTag = "net_transport_${transport.name.lowercase()}",
                        onClick = { onSelectTransport(transport) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThermalTabContent(
    snapshot: SystemSnapshot,
    plateHue: Color,
    onCycleThermal: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val thermalDescription = when (snapshot.thermalStatus) {
        ThermalStatus.NONE -> "Nominal headroom — sustained clocks unrestricted."
        ThermalStatus.LIGHT -> "Warm under load — light background throttling active."
        ThermalStatus.MODERATE -> "Hot junction — burst frequencies trimmed to hold target envelope."
        ThermalStatus.SEVERE -> "Thermal limit reached — aggressive power cap engaged."
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "perf_thermal_hero") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = snapshot.thermalStatus.label,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = thermalDescription,
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                Chip(
                    label = snapshot.thermalStatus.label,
                    selected = true,
                    leadingDotColor = plateHue,
                    testTag = "thermal_status_pill",
                    onClick = onCycleThermal
                )
            }
            Spacer(Modifier.height(spacing.gap))
            LineChart(
                values = snapshot.thermalHistory60s,
                lineColor = colors.ink,
                dotColor = colors.signal
            )
            Spacer(Modifier.height(spacing.gap))
            DefinitionGrid(
                // W3.2 — battery power and headroom rows appear only
                // when the device reports them (null on unsupported
                // devices). Headroom is the raw PowerManager value:
                // 0 = cool, 1 = at the severe-throttling threshold.
                items = listOf(
                    DefinitionItem("SoC die", Formatters.formatCelsius(snapshot.cpuTempC)),
                    DefinitionItem("Battery cell", Formatters.formatCelsius(snapshot.batteryTempC)),
                    DefinitionItem("Thermal state", snapshot.thermalStatus.label),
                    DefinitionItem("Governor", snapshot.governor.label)
                ) + listOfNotNull(
                    snapshot.batteryPowerW?.let { watts ->
                        DefinitionItem("Battery power", String.format(Locale.US, "%.2f W", watts))
                    },
                    snapshot.thermalHeadroom?.let { headroom ->
                        DefinitionItem("Headroom", "${(headroom * 100f).roundToInt()}% used")
                    }
                )
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(
                text = "Thermal severity (tap to preview plate warmth)",
                style = typography.label,
                color = colors.muted
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                ThermalStatus.entries.forEach { status ->
                    val dotHue = when (status) {
                        ThermalStatus.NONE -> colors.cleanHue
                        ThermalStatus.LIGHT -> colors.warn
                        ThermalStatus.MODERATE -> colors.hardwareHue
                        ThermalStatus.SEVERE -> colors.danger
                    }
                    Chip(
                        label = status.label,
                        selected = snapshot.thermalStatus == status,
                        leadingDotColor = dotHue,
                        testTag = "thermal_chip_${status.name.lowercase()}",
                        onClick = onCycleThermal
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProcessesHeroAndFilter(
    snapshot: SystemSnapshot,
    query: String,
    sort: ProcessSort,
    onQueryChange: (String) -> Unit,
    onSelectSort: (ProcessSort) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    val totalProcCpu = snapshot.processes.sumOf { it.cpuPercent.toDouble() }.toFloat()
    val topProcRam = snapshot.processes.maxOfOrNull { it.ramMb } ?: 0

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "perf_processes_hero") {
            LineChart(
                values = snapshot.cpuHistory60s,
                lineColor = colors.ink,
                dotColor = colors.signal
            )
            Spacer(Modifier.height(spacing.gap))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem("Total CPU", Formatters.formatPercent(totalProcCpu)),
                    DefinitionItem("Peak RAM", Formatters.formatMbAsGbOrMb(topProcRam)),
                    DefinitionItem("Running tasks", "${snapshot.processes.size}"),
                    DefinitionItem("Threads", "${snapshot.processes.sumOf { it.threads }}")
                )
            )
        }

        RubidiumSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.perf_process_search_hint),
            inputTestTag = "perf_process_search",
            clearTestTag = "perf_process_search_clear",
            accentColor = colors.signalText,
            containerColor = colors.well,
            suggestions = listOf("system_server", "rubidium", "surfaceflinger")
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            ProcessSort.entries.forEach { option ->
                Chip(
                    label = option.label,
                    selected = sort == option,
                    testTag = "proc_sort_${option.name.lowercase()}",
                    onClick = { onSelectSort(option) }
                )
            }
        }
    }
}

@Composable
private fun ProcessesRestrictedInfo(ownPssKb: Int) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "perf_processes_restricted") {
        Text(
            text = "Other apps' processes are not visible",
            style = typography.panelTitle,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Android does not let apps see other apps' processes. " +
                "Showing this app's own memory instead.",
            style = typography.label,
            color = colors.muted
        )
        if (ownPssKb > 0) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "This app (Rubidium): ${Formatters.formatBytes(ownPssKb * 1024L)} PSS",
                style = typography.label,
                color = colors.ink
            )
        }
    }
}

@Composable
private fun ProcessRowCard(
    process: ProcessEntry,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes

    ListRow(
        title = process.name,
        subtitle = "CPU ${process.cpuPercent.roundToInt()}% · ${process.ramMb} MB",
        icon = Icons.Rounded.Memory,
        shape = RubidiumShape.entries[process.pid % RubidiumShape.entries.size],
        testTag = "perf_proc_${process.pid}",
        hue = colors.hardwareHue,
        onClick = onClick,
        trailingContent = {
            LineChart(
                values = process.sparkline,
                lineColor = colors.ink,
                dotColor = colors.signal,
                height = sizes.microSparklineHeight,
                compact = true,
                modifier = Modifier.width(sizes.microSparklineWidth)
            )
        }
    )
}

@Composable
private fun ProcessDetailsSheet(
    process: ProcessEntry,
    accentColor: Color,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Sheet(
        onDismiss = onDismiss,
        title = process.name,
        subtitle = "${process.packageName} · PID ${process.pid}",
        accentColor = accentColor
    ) {
        DefinitionGrid(
            items = listOf(
                DefinitionItem("CPU load", "${process.cpuPercent}%"),
                DefinitionItem("Memory", "${process.ramMb} MB"),
                DefinitionItem("Threads", "${process.threads}"),
                DefinitionItem("Uptime", process.uptimeLabel)
            )
        )
        Spacer(Modifier.height(spacing.gap))
        LineChart(
            values = process.sparkline,
            lineColor = colors.ink,
            dotColor = colors.signal
        )
        Spacer(Modifier.height(spacing.gap))
        InkButton(
            text = stringResource(R.string.perf_process_stop),
            testTag = "process_stop_disabled_btn",
            variant = InkButtonVariant.QUIET,
            icon = Icons.Rounded.StopCircle,
            enabled = false,
            onClick = {},
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = stringResource(R.string.perf_process_stop_note),
            style = typography.label,
            color = colors.muted
        )
    }
}
