package com.shabab.rubidium.ui.lab.modules

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuClusterTelemetry
import com.shabab.rubidium.data.model.CpuCoreTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.CoreBarColumn
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.MonogramShapeTile
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.LiveStat
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SocPlateHero(
    soc: SocTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current

    val isUnsupported = availability is LabAvailability.Unsupported
    val heroText = if (isUnsupported) "—" else "${soc.totalCores} cores"

    if (!isUnsupported) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("soc_vendor_badge"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            MonogramShapeTile(
                monogram = soc.vendorMonogram,
                shape = RubidiumShape.GEM,
                hue = colors.plate,
                contentDescription = "${soc.vendorName} monogram badge",
                size = sizes.shapeTileSmall,
                testTag = "soc_vendor_monogram_tile"
            )
            Text(
                text = soc.vendorName,
                style = typography.panelTitle,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(spacing.xs))
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.Center
    ) {
        Numeral(
            text = heroText,
            size = NumeralSize.TITLE_32,
            color = fg
        )
        if (!isUnsupported) {
            LabPill(
                text = soc.architecturePill,
                hue = colors.plate,
                testTag = "soc_arch_pill"
            )
        }
    }
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = if (isUnsupported) "Not on this device" else soc.chipsetName,
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

fun LazyListScope.socModuleItems(
    soc: SocTelemetry,
    activeTab: String,
    isPaused: Boolean,
    samplingRate: LabSamplingRate,
    gpuExtQuery: String,
    onTogglePaused: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onSelectCore: (CpuCoreTelemetry) -> Unit,
    onSelectGovernor: (CpuClusterKind, String) -> Unit,
    onOpenCpuMonitor: () -> Unit,
    onOpenCpuTimeInState: () -> Unit = {},
    onGpuExtQueryChange: (String) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val avail = soc.availability
    if (avail is LabAvailability.Unsupported) return

    when (activeTab) {
        "GPU" -> socGpuItems(
            soc = soc,
            isPaused = isPaused,
            samplingRate = samplingRate,
            gpuExtQuery = gpuExtQuery,
            onTogglePaused = onTogglePaused,
            onSelectSamplingRate = onSelectSamplingRate,
            onGpuExtQueryChange = onGpuExtQueryChange,
            onOpenInfo = onOpenInfo,
            onShowToast = onShowToast
        )
        "Features" -> socFeaturesItems(
            soc = soc,
            onOpenInfo = onOpenInfo,
            onShowToast = onShowToast
        )
        else -> socCpuItems(
            soc = soc,
            isPaused = isPaused,
            samplingRate = samplingRate,
            onTogglePaused = onTogglePaused,
            onSelectSamplingRate = onSelectSamplingRate,
            onSelectCore = onSelectCore,
            onSelectGovernor = onSelectGovernor,
            onOpenCpuMonitor = onOpenCpuMonitor,
            onOpenCpuTimeInState = onOpenCpuTimeInState,
            onOpenInfo = onOpenInfo,
            onShowToast = onShowToast
        )
    }
}

private fun LazyListScope.socCpuItems(
    soc: SocTelemetry,
    isPaused: Boolean,
    samplingRate: LabSamplingRate,
    onTogglePaused: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onSelectCore: (CpuCoreTelemetry) -> Unit,
    onSelectGovernor: (CpuClusterKind, String) -> Unit,
    onOpenCpuMonitor: () -> Unit,
    onOpenCpuTimeInState: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    item(key = "soc_cpu_summary") {
        Panel(testTag = "soc_summary_panel") {
            DefinitionGrid(
                items = listOf(
                    DefinitionItem(
                        label = "Max frequency",
                        value = soc.maxFrequencyLabel,
                        testTag = "soc_summary_max_freq",
                        onClick = onOpenCpuMonitor
                    ),
                    DefinitionItem("Process node", soc.processNode),
                    DefinitionItem("ABIs", soc.abiSummary)
                ),
                columns = 3
            )
        }
    }

    item(key = "soc_cpu_controls") {
        val colors = RubidiumTheme.colors
        LiveSamplingBar(
            isPaused = isPaused,
            onTogglePaused = onTogglePaused,
            samplingRate = samplingRate,
            onSelectSamplingRate = onSelectSamplingRate,
            testTagPrefix = "soc",
            extraAction = {
                InkButton(
                    text = "CPU monitor",
                    testTag = "soc_open_cpu_monitor",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    icon = Icons.Rounded.Timeline,
                    onClick = onOpenCpuMonitor
                )
                InkButton(
                    text = "Time in state",
                    testTag = "soc_open_cpu_tis",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Schedule,
                    onClick = onOpenCpuTimeInState
                )
            }
        )
    }

    items(
        items = soc.clusters,
        key = { "soc_cluster_${it.kind.name}" }
    ) { cluster ->
        SocClusterCard(
            cluster = cluster,
            onCoreClick = onSelectCore,
            onClockRangeClick = onOpenCpuMonitor
        )
    }

    item(key = "soc_governors") {
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val colors = RubidiumTheme.colors
        SpecGroup(
            title = "Frequency scaling governors",
            infoTitle = "Frequency scaling governors",
            infoBody = "Kernel cpufreq governors control how quickly each cluster ramps clocks under load vs conserving power at idle.",
            onOpenInfo = onOpenInfo,
            testTag = "soc_governors_group"
        ) {
            soc.clusters.forEachIndexed { idx, cluster ->
                if (idx > 0) {
                    Spacer(Modifier.height(spacing.md))
                }
                Text(
                    text = "${cluster.kind.label} (${cluster.activeGovernor})",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                ChipFlow(
                    labels = cluster.availableGovernors,
                    selectedLabel = cluster.activeGovernor,
                    accentColor = colors.hardwareHue,
                    testTagPrefix = "soc_gov_${cluster.kind.name.lowercase()}",
                    onChipClick = { gov ->
                        onSelectGovernor(cluster.kind, gov)
                        onShowToast("${cluster.kind.label} governor: $gov")
                    }
                )
            }
        }
    }

    item(key = "soc_isa_support") {
        val spacing = RubidiumTheme.spacing
        val colors = RubidiumTheme.colors
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader(title = "Instruction set support")
            Panel(testTag = "soc_isa_panel") {
                ChipFlow(
                    labels = soc.instructionSets,
                    accentColor = colors.hardwareHue,
                    testTagPrefix = "soc_isa",
                    onChipClick = { flag -> onShowToast("$flag extension supported") }
                )
            }
        }
    }

    item(key = "soc_cpu_details") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val scalingSummary = soc.clusters.joinToString(" · ") { "${it.kind.label}: ${it.activeGovernor}" }
        val cpuRows = listOf(
            Triple("soc_spec_model", "Model / codename", soc.modelCodename),
            Triple("soc_spec_vendor", "Vendor", soc.vendorName),
            Triple("soc_spec_core_count", "Core count", "${soc.totalCores} cores"),
            Triple("soc_spec_cluster_count", "Cluster count", "${soc.clusterCount} clusters"),
            Triple("soc_spec_clusters", "Clusters", soc.clusterSummaries.joinToString(" · ")),
            Triple("soc_spec_family", "Family", soc.microarchitecturePerCluster),
            Triple("soc_spec_mode", "Mode", soc.cpuMode),
            Triple("soc_spec_machine_arch", "Machine architecture", soc.machineArchitecture),
            Triple("soc_spec_abi", "ABI", soc.abiSummary),
            Triple("soc_spec_process_tech", "Process technology", soc.processTechnology),
            Triple("soc_spec_foundry_node", "Foundry and node", soc.foundryAndNode),
            Triple("soc_spec_revision", "Revision per cluster", soc.revisionPerCluster),
            Triple("soc_spec_clock_range", "Clock speed range", soc.clockSpeedRange),
            Triple("soc_spec_scaling_governor", "Scaling governor", scalingSummary),
            Triple("soc_spec_bogomips", "BogoMIPS", soc.bogomips)
        )
        SpecGroup(
            title = "CPU",
            infoTitle = "CPU microarchitecture & silicon",
            infoBody = "Cluster topology, microarchitecture family, ABI mode, foundry process node, and active cpufreq governors.",
            onOpenInfo = onOpenInfo,
            testTag = "soc_processor_details"
        ) {
            cpuRows.forEachIndexed { idx, (tag, label, value) ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.segBarGap)
                            .background(colors.well)
                    )
                }
                SpecRow(
                    label = label,
                    value = value,
                    testTag = tag,
                    availability = soc.availability,
                    onCopyFeedback = onShowToast,
                    onClick = if (tag == "soc_spec_clock_range") onOpenCpuMonitor else null
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sizes.segBarGap)
                    .background(colors.well)
            )
            SpecRow(
                label = "Hardware string",
                value = soc.hardwareString,
                testTag = "soc_spec_hardware",
                availability = soc.availability,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SocClusterCard(
    cluster: CpuClusterTelemetry,
    onCoreClick: (CpuCoreTelemetry) -> Unit,
    onClockRangeClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val clusterHue = when (cluster.kind) {
        CpuClusterKind.PRIME -> colors.hardwareHue
        CpuClusterKind.PERFORMANCE -> colors.signal
        CpuClusterKind.EFFICIENCY -> colors.cleanHue
    }
    val clusterMinMhz = cluster.cores.minOfOrNull { it.minMhz } ?: 0
    val clusterMaxMhz = cluster.cores.maxOfOrNull { it.maxMhz } ?: 0

    Panel(testTag = "soc_cluster_${cluster.kind.name.lowercase()}") {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = cluster.title,
                style = typography.panelTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${cluster.cacheLabel} · Tap a core for 60s clock history",
                style = typography.label,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(radii.chip))
                        .inkPressable(
                            testTag = "soc_cluster_clock_${cluster.kind.name.lowercase()}",
                            role = Role.Button,
                            onClick = onClockRangeClick
                        ),
                    contentAlignment = Alignment.CenterStart
                ) {
                    LabPill(
                        text = "$clusterMinMhz–$clusterMaxMhz MHz",
                        hue = clusterHue
                    )
                }
                Box(
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    LabPill(
                        text = cluster.activeGovernor,
                        hue = colors.well
                    )
                }
            }
        }

        Spacer(Modifier.height(spacing.gap))

        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well)
                .padding(horizontal = spacing.sm, vertical = spacing.md)
        ) {
            val colsPerRow = if (cluster.cores.size >= 4 && (maxWidth < 340.dp || fontScale >= 1.3f)) {
                2
            } else {
                cluster.cores.size.coerceAtLeast(1)
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                cluster.cores.chunked(colsPerRow).forEach { rowCores ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        rowCores.forEach { core ->
                            val progress = if (core.isOnline && core.maxMhz > 0) {
                                core.currentMhz.toFloat() / core.maxMhz.toFloat()
                            } else {
                                0f
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(radii.chip))
                                    .inkPressable(
                                        testTag = "soc_core_${core.index}",
                                        role = Role.Button,
                                        onClick = { onCoreClick(core) }
                                    )
                                    .padding(vertical = spacing.xs),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = if (core.isOnline) "${core.currentMhz} MHz" else "Off",
                                    style = typography.label,
                                    color = if (core.isOnline) colors.ink else colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                CoreBarColumn(
                                    progress = progress,
                                    hue = if (core.isOnline) clusterHue else colors.muted,
                                    height = sizes.coreColumnHeight,
                                    width = sizes.refreshTestBarWidth
                                )
                                Text(
                                    text = core.label,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1
                                )
                                Text(
                                    text = "${core.minMhz}–${core.maxMhz}",
                                    style = typography.label,
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        repeat((colsPerRow - rowCores.size).coerceAtLeast(0)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.socGpuItems(
    soc: SocTelemetry,
    isPaused: Boolean,
    samplingRate: LabSamplingRate,
    gpuExtQuery: String,
    onTogglePaused: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onGpuExtQueryChange: (String) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val gpu = soc.gpu

    item(key = "soc_gpu_controls") {
        LiveSamplingBar(
            isPaused = isPaused,
            onTogglePaused = onTogglePaused,
            samplingRate = samplingRate,
            onSelectSamplingRate = onSelectSamplingRate,
            testTagPrefix = "soc_gpu"
        )
    }

    item(key = "soc_gpu_live_telemetry") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val limitedBody =
            "Stock Android blocks direct kernel GPU clock and utilization counters without vendor privileges. Values shown are estimated telemetry."

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            LiveStat(
                label = "GPU frequency",
                valueText = "${gpu.currentFreqMhz}",
                unit = "MHz",
                // W3.3 — real rolling history once samples exist; the
                // seeds only cover fake mode (no history in the model).
                history = gpu.freqHistory60s.ifEmpty {
                    listOf(420f, 480f, 510f, gpu.currentFreqMhz.toFloat())
                },
                accentColor = colors.hardwareHue,
                availability = soc.availability,
                isLimitedAffected = true,
                alwaysMarkLimited = gpu.freqAndLoadLimited,
                onOpenLimitedInfo = { onOpenInfo("Limited: GPU frequency", limitedBody) },
                testTag = "soc_gpu_live_freq",
                modifier = Modifier.weight(1f)
            )
            LiveStat(
                label = "GPU load",
                valueText = "${gpu.loadPercent.roundToInt()}",
                unit = "%",
                history = gpu.loadHistory60s.ifEmpty {
                    listOf(22f, 29f, 25f, gpu.loadPercent)
                },
                accentColor = colors.hardwareHue,
                availability = soc.availability,
                isLimitedAffected = true,
                alwaysMarkLimited = gpu.freqAndLoadLimited,
                onOpenLimitedInfo = { onOpenInfo("Limited: GPU load", limitedBody) },
                testTag = "soc_gpu_live_load",
                modifier = Modifier.weight(1f)
            )
        }
    }

    item(key = "soc_gpu_specs") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "GPU",
            testTag = "soc_gpu_driver_group"
        ) {
            SpecRow(
                label = "Model",
                value = gpu.renderer,
                testTag = "gpu_spec_renderer",
                availability = soc.availability,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Vendor",
                value = gpu.vendor,
                testTag = "gpu_spec_vendor",
                availability = soc.availability,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "OpenGL ES version",
                value = "${gpu.openGlEsVersion} · ${gpu.openGlDriverBuildAndDate}",
                testTag = "gpu_spec_gles",
                availability = soc.availability,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Driver build and date",
                value = gpu.openGlDriverBuildAndDate,
                testTag = "gpu_spec_driver_build",
                availability = soc.availability,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Vulkan version",
                value = gpu.vulkanVersion,
                testTag = "gpu_spec_vulkan",
                availability = soc.availability,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "soc_gpu_vk_flags") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader(title = "Vulkan feature flags")
            Panel(testTag = "soc_gpu_vk_flags_panel") {
                ChipFlow(
                    labels = gpu.vulkanFeatureFlags,
                    accentColor = colors.hardwareHue,
                    testTagPrefix = "soc_vk_flag",
                    onChipClick = { flag -> onShowToast("Vulkan flag: $flag") }
                )
            }
        }
    }

    item(key = "soc_gpu_extensions") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val filtered = gpu.extensions.filter { ext ->
            gpuExtQuery.isBlank() || ext.contains(gpuExtQuery.trim(), ignoreCase = true)
        }
        ExpandRow(
            title = "Extensions (${gpu.extensions.size})",
            subtitle = "Searchable OpenGL ES extensions",
            initialExpanded = false,
            testTag = "soc_gpu_extensions_expand"
        ) {
            RubidiumSearchBar(
                query = gpuExtQuery,
                onQueryChange = onGpuExtQueryChange,
                placeholder = "Search GPU extensions",
                inputTestTag = "soc_gpu_ext_search",
                accentColor = colors.hardwareHue,
                suggestions = listOf("VK_KHR", "GL_EXT", "ray_query", "mesh")
            )
            Spacer(Modifier.height(spacing.sm))
            if (filtered.isEmpty()) {
                EmptyState(
                    title = "No extensions match",
                    subtitle = "Clear your query to view all ${gpu.extensions.size} extensions.",
                    accentColor = colors.hardwareHue,
                    actionLabel = "Reset",
                    onAction = { onGpuExtQueryChange("") }
                )
            } else {
                filtered.forEachIndexed { idx, ext ->
                    if (idx > 0) {
                        Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                    }
                    SpecRow(
                        label = if (ext.startsWith("VK_")) "Vulkan extension" else "OpenGL ES extension",
                        value = ext,
                        testTag = "gpu_ext_${ext.lowercase()}",
                        availability = soc.availability,
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }
    }
}

private fun LazyListScope.socFeaturesItems(
    soc: SocTelemetry,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    item(key = "soc_topology_diagram") {
        SocTopologyDiagramPanel(soc = soc)
    }

    item(key = "soc_abi_list") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "ABI list",
            infoTitle = "Application Binary Interfaces",
            infoBody = "64-bit arm64-v8a libraries execute natively on ARMv9 cores.",
            onOpenInfo = onOpenInfo,
            testTag = "soc_abi_group"
        ) {
            soc.abiList.forEachIndexed { idx, abi ->
                if (idx > 0) {
                    Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                }
                SpecRow(
                    label = if (idx == 0) "Primary ABI" else "Compatibility",
                    value = abi,
                    testTag = "soc_abi_row_$idx",
                    availability = soc.availability,
                    onCopyFeedback = onShowToast
                )
            }
        }
    }

    item(key = "soc_cpu_flags") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader(title = "CPU flags")
            Panel(testTag = "soc_cpu_flags_panel") {
                ChipFlow(
                    labels = soc.cpuFlags,
                    accentColor = colors.hardwareHue,
                    testTagPrefix = "soc_flag",
                    onChipClick = { flag -> onShowToast("CPU flag: $flag") }
                )
            }
        }
    }
}

@Composable
private fun SocTopologyDiagramPanel(soc: SocTelemetry) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(testTag = "soc_topology_diagram") {
        SectionHeader(
            title = "big.LITTLE topology",
            actionLabel = "1+3+4"
        )
        Spacer(Modifier.height(spacing.md))

        val primeColor = colors.hardwareHue
        val perfColor = colors.signal
        val effColor = colors.cleanHue
        val busColor = colors.ink
        val blockRadius = 10.dp

        // Flat cluster blocks connected to shared DSU L3 interconnect bar
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.socIllustrationHeight)
                .clip(RoundedCornerShape(RubidiumTheme.radii.inner))
                .background(colors.well)
                .padding(spacing.gap)
        ) {
            val w = size.width
            val h = size.height
            val corner = CornerRadius(blockRadius.toPx(), blockRadius.toPx())
            val busStroke = 3.dp.toPx()

            val blockH = h * 0.44f
            val l3H = h * 0.24f
            val l3Y = h - l3H
            val busY = l3Y - (h - blockH - l3H) * 0.5f

            val gap = 10.dp.toPx()
            val totalCols = 8
            val unitW = ((w - gap * 2f) / totalCols).coerceAtLeast(12f)

            val primeW = unitW * 1.4f
            val perfW = unitW * 3.0f
            val effW = (w - primeW - perfW - gap * 2f).coerceAtLeast(unitW * 2f)

            val primeX = 0f
            val perfX = primeW + gap
            val effX = perfX + perfW + gap

            // Shared L3 DSU block
            drawRoundRect(
                color = busColor,
                topLeft = Offset(0f, l3Y),
                size = Size(w, l3H),
                cornerRadius = corner
            )

            // Horizontal bus + vertical drops
            drawLine(
                color = busColor,
                start = Offset(primeX + primeW * 0.5f, busY),
                end = Offset(effX + effW * 0.5f, busY),
                strokeWidth = busStroke
            )

            val clusters = listOf(
                Triple(primeX, primeW, primeColor),
                Triple(perfX, perfW, perfColor),
                Triple(effX, effW, effColor)
            )
            clusters.forEach { (cx, cw, fillColor) ->
                val midX = cx + cw * 0.5f
                drawLine(
                    color = busColor,
                    start = Offset(midX, blockH),
                    end = Offset(midX, l3Y),
                    strokeWidth = busStroke
                )
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(cx, 0f),
                    size = Size(cw, blockH),
                    cornerRadius = corner
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            soc.topologyClusters.forEach { cl ->
                val badgeHue = when (cl.kind) {
                    CpuClusterKind.PRIME -> primeColor
                    CpuClusterKind.PERFORMANCE -> perfColor
                    CpuClusterKind.EFFICIENCY -> effColor
                }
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
                        LabPill(text = "${cl.coreCount}×", hue = badgeHue)
                        Text(
                            text = cl.title,
                            style = typography.body,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "${cl.maxClockLabel} · ${cl.l2CacheLabel}",
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = "Interconnect: ${soc.sharedL3Label}",
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

@Composable
fun CoreDetailSheet(
    core: CpuCoreTelemetry,
    onOpenCpuMonitor: () -> Unit = {},
    onOpenCpuTimeInState: () -> Unit = {},
    onDismiss: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    BackHandler(onBack = onDismiss)

    Sheet(
        onDismiss = onDismiss,
        title = "Core ${core.index} · ${core.cluster.coreTitle}",
        subtitle = "${core.cluster.label} cluster",
        accentColor = colors.hardwareHue
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LabPill(
                text = if (core.isOnline) "Online" else "Offline",
                hue = if (core.isOnline) colors.cleanHue else colors.well,
                testTag = "core_sheet_online_pill"
            )
            Text(
                text = "Governor: ${core.activeGovernor}",
                style = typography.label,
                color = colors.muted
            )
        }

        Spacer(Modifier.height(spacing.gap))

        Text(
            text = "60-second clock history (MHz)",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        LineChart(
            values = core.history60s,
            lineColor = colors.ink,
            dotColor = colors.hardwareHue
        )

        Spacer(Modifier.height(spacing.gap))

        DefinitionGrid(
            items = listOf(
                DefinitionItem(
                    label = "Current",
                    value = if (core.isOnline) "${core.currentMhz} MHz" else "Offline",
                    onClick = {
                        onDismiss()
                        onOpenCpuMonitor()
                    }
                ),
                DefinitionItem("Min frequency", "${core.minMhz} MHz"),
                DefinitionItem("Max frequency", "${core.maxMhz} MHz"),
                // W3.1 — this is the frequency load estimate (current ÷
                // max), not a system load %; label it as such.
                DefinitionItem("Freq. load (est.)", "${core.loadPercent.roundToInt()}%")
            )
        )

        Spacer(Modifier.height(spacing.gap))

        Text(
            text = "Available frequencies",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        ChipFlow(
            labels = core.availableFrequenciesMhz.map { "$it MHz" },
            selectedLabel = if (core.isOnline) "${core.currentMhz} MHz" else null,
            accentColor = colors.hardwareHue,
            testTagPrefix = "core_freq_step",
            onChipClick = { step -> onShowToast("Frequency step: $step") }
        )

        Spacer(Modifier.height(spacing.gap))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "CPU monitor",
                    testTag = "core_sheet_cpu_mon_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    icon = Icons.Rounded.Timeline,
                    compact = true,
                    onClick = {
                        onDismiss()
                        onOpenCpuMonitor()
                    },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Time in state",
                    testTag = "core_sheet_cpu_tis_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Schedule,
                    compact = true,
                    onClick = {
                        onDismiss()
                        onOpenCpuTimeInState()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            InkButton(
                text = "Done",
                testTag = "core_sheet_done_btn",
                variant = InkButtonVariant.INK,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
