package com.shabab.rubidium.ui.tools

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.shabab.rubidium.data.ResumeEntry
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.domain.tools.ToolGroup
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.domain.tools.ToolRegistryStatusContext
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.HeroTile
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.ToolTile
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin

private class PrefixOnlyLazyListScope(
    private val delegate: LazyListScope,
    private val stopAtKeys: Set<Any>
) : LazyListScope by delegate {
    private var stopped = false

    override fun item(
        key: Any?,
        contentType: Any?,
        content: @Composable LazyItemScope.() -> Unit
    ) {
        if (key != null && key in stopAtKeys) {
            stopped = true
        }
        if (!stopped) {
            delegate.item(key, contentType, content)
        }
    }
}

fun LazyListScope.toolsWorkshopPrefixSections(
    data: ToolsWorkshopState,
    resumeEntry: ResumeEntry?,
    onNavigateTool: (String) -> Unit
) {
    PrefixOnlyLazyListScope(
        delegate = this,
        stopAtKeys = setOf(ToolsSectionAnchor.INSPECT.headerKey)
    ).toolsWorkshopSections(
        data = data,
        resumeEntry = resumeEntry,
        onNavigateTool = onNavigateTool
    )
}

private data class InspectChipSpec(
    val id: String,
    val label: String,
    val route: String
)

private val inspectModuleChips = listOf(
    InspectChipSpec("soc", "SoC", "lab"),
    InspectChipSpec("memory", "Memory", "lab"),
    InspectChipSpec("screen", "Screen", "display"),
    InspectChipSpec("camera", "Camera", "lab"),
    InspectChipSpec("battery", "Battery", "battery"),
    InspectChipSpec("thermal", "Thermal", "thermal"),
    InspectChipSpec("system", "System", "lab"),
    InspectChipSpec("apps", "Apps", "apps"),
    InspectChipSpec("storage", "Storage", "files"),
    InspectChipSpec("wifi", "Wi-Fi", "wifi_analyzer"),
    InspectChipSpec("bluetooth", "Bluetooth", "lab"),
    InspectChipSpec("location", "Location", "lab"),
    InspectChipSpec("usb", "USB", "lab"),
    InspectChipSpec("codecs", "Codecs", "lab")
)

private data class SystemShortcutSpec(
    val id: String,
    val label: String,
    val primaryAction: String,
    val fallbackAction: String = Settings.ACTION_SETTINGS
)

private val systemShortcutSpecs = listOf(
    SystemShortcutSpec(
        id = "developer_options",
        label = "Developer options",
        primaryAction = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
        fallbackAction = Settings.ACTION_DEVICE_INFO_SETTINGS
    ),
    SystemShortcutSpec(
        id = "battery",
        label = "Battery",
        primaryAction = Intent.ACTION_POWER_USAGE_SUMMARY,
        fallbackAction = Settings.ACTION_BATTERY_SAVER_SETTINGS
    ),
    SystemShortcutSpec(
        id = "storage",
        label = "Storage",
        primaryAction = Settings.ACTION_INTERNAL_STORAGE_SETTINGS
    ),
    SystemShortcutSpec(
        id = "apps",
        label = "Apps",
        primaryAction = Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
        fallbackAction = Settings.ACTION_APPLICATION_SETTINGS
    ),
    SystemShortcutSpec(
        id = "display",
        label = "Display",
        primaryAction = Settings.ACTION_DISPLAY_SETTINGS
    ),
    SystemShortcutSpec(
        id = "wifi",
        label = "Wi-Fi",
        primaryAction = Settings.ACTION_WIFI_SETTINGS,
        fallbackAction = Settings.ACTION_WIRELESS_SETTINGS
    )
)

fun LazyListScope.toolsWorkshopSections2(
    data: ToolsWorkshopState,
    onNavigateTool: (String) -> Unit,
    onOpenAllTools: () -> Unit
) {
    // (3) LOOK INSIDE
    item(key = ToolsSectionAnchor.INSPECT.headerKey) {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "Look inside")
    }

    item(key = "inspect_deep_check_hero") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        HeroTile(
            title = "Deep check",
            status = "${data.labModuleCount} hardware modules",
            hue = colors.appsHue,
            overline = "Look inside",
            testTag = "tools_panel_hardware_lab",
            onClick = { onNavigateTool("lab") },
            miniVisual = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.DeveloperBoard,
                        shape = RubidiumShape.GEM,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Deep check"
                    )
                    LayeredChipMiniVisual(modifier = Modifier.weight(1f))
                }
            }
        )
    }

    item(key = "inspect_module_chips") {
        val spacing = RubidiumTheme.spacing
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            inspectModuleChips.forEach { chip ->
                Chip(
                    label = chip.label,
                    selected = false,
                    testTag = "tools_inspect_chip_${chip.id}",
                    onClick = { onNavigateTool(chip.route) }
                )
            }
        }
    }

    // (4) MONITOR
    item(key = ToolsSectionAnchor.MONITOR.headerKey) {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "Monitor")
    }

    item(key = "monitor_live_perf_hero") {
        val colors = RubidiumTheme.colors
        LivePerformanceHeroTile(
            cpuLoadPercent = data.cpuLoadPercent,
            cpuTempC = data.cpuTempC,
            governorLabel = data.governorLabel,
            initialHistory = data.cpuHistory,
            hue = colors.cleanHue,
            onClick = { onNavigateTool("perf") }
        )
    }

    item(key = "monitor_tiles_grid") {
        val monitorTiles = remember {
            ToolRegistry.forGroup(ToolGroup.MONITOR).filter { it.id != "perf" }
        }
        SectionToolGrid(
            entries = monitorTiles,
            statusContext = data.registryStatusContext,
            onNavigateTool = onNavigateTool
        )
    }

    // (5) UTILITIES
    item(key = ToolsSectionAnchor.UTILITIES.headerKey) {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "Utilities")
    }

    item(key = "utilities_grid") {
        val utilityTools = remember { ToolRegistry.forGroup(ToolGroup.UTILITY) }
        SectionToolGrid(
            entries = utilityTools,
            statusContext = data.registryStatusContext,
            onNavigateTool = onNavigateTool
        )
    }

    // (5b) FILES — Clean up, Duplicates, Screenshots, Backup. This
    // section used to be defined at the end of toolsWorkshopSections
    // but was never composed (the prefix stops at INSPECT), so the
    // four Files tiles never appeared on the Tools tab.
    item(key = ToolsSectionAnchor.FILES.headerKey) {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "Files")
    }

    item(key = "files_tools_grid") {
        val fileTools = remember { ToolRegistry.forGroup(ToolGroup.FILES) }
        SectionToolGrid(
            entries = fileTools,
            statusContext = data.registryStatusContext,
            onNavigateTool = onNavigateTool
        )
    }

    // (6) SYSTEM SHORTCUTS
    item(key = "system_shortcuts_header") {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "System shortcuts")
    }

    item(key = "system_shortcuts_chips") {
        val context = LocalContext.current
        val spacing = RubidiumTheme.spacing
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            systemShortcutSpecs.forEach { shortcut ->
                Chip(
                    label = shortcut.label,
                    selected = false,
                    testTag = "tools_system_shortcut_${shortcut.id}",
                    onClick = { openSystemSettings(context, shortcut) }
                )
            }
        }
    }

    // (7) ALL TOOLS BUTTON
    item(key = "all_tools_button_row") {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        InkButton(
            text = "All tools (${ToolRegistry.entries.size})",
            testTag = "tools_all_tools_btn",
            variant = InkButtonVariant.INK,
            icon = Icons.AutoMirrored.Rounded.List,
            onClick = onOpenAllTools,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tools_all_tools_action")
        )
    }
}

@Composable
private fun LayeredChipMiniVisual(modifier: Modifier = Modifier) {
    val onHue = LocalContentColor.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(radii.chip))
                .background(onHue.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(radii.smChipOrBadge()))
                    .background(onHue.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(RoundedCornerShape(radii.badge))
                        .background(onHue)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                ChipBlockBar(fraction = 0.48f, color = onHue, modifier = Modifier.weight(1f))
                ChipBlockBar(fraction = 0.52f, color = colors.surface.copy(alpha = 0.65f), modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                ChipBlockBar(fraction = 0.65f, color = colors.surface.copy(alpha = 0.65f), modifier = Modifier.weight(1.2f))
                ChipBlockBar(fraction = 0.35f, color = onHue.copy(alpha = 0.7f), modifier = Modifier.weight(0.8f))
            }
        }
    }
}

@Composable
private fun ChipBlockBar(
    fraction: Float,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val radii = RubidiumTheme.radii
    Box(
        modifier = modifier
            .height(10.dp)
            .clip(RoundedCornerShape(radii.badge))
            .background(color.copy(alpha = color.alpha * (0.75f + 0.25f * fraction)))
    )
}

@Composable
private fun LivePerformanceHeroTile(
    cpuLoadPercent: Float,
    cpuTempC: Float,
    governorLabel: String,
    initialHistory: List<Float>,
    hue: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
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

    HeroTile(
        title = "Live performance",
        status = "${cpuLoadPercent.roundToInt()}% CPU · ${Formatters.formatCelsius(cpuTempC)} · $governorLabel",
        hue = hue,
        overline = "Monitor",
        testTag = "tools_panel_perf",
        onClick = onClick,
        miniVisual = {
            val lineColor = LocalContentColor.current
            LineChart(
                values = chartPoints.toList(),
                lineColor = lineColor,
                dotColor = colors.ink,
                height = sizes.miniChartHeight,
                compact = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    )
}

@Composable
private fun SectionToolGrid(
    entries: List<ToolEntry>,
    statusContext: ToolRegistryStatusContext,
    onNavigateTool: (String) -> Unit
) {
    val spacing = RubidiumTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        entries.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap)
            ) {
                pair.forEach { entry ->
                    ToolTile(
                        entry = entry,
                        status = ToolRegistry.statusFor(entry, statusContext),
                        onClick = { onNavigateTool(entry.route) },
                        testTag = sectionPanelTestTag(entry.id),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private fun sectionPanelTestTag(id: String): String = when (id) {
    "lab" -> "tools_panel_hardware_lab"
    "data-usage" -> "tools_panel_data_usage"
    else -> "tools_panel_$id"
}

private fun com.shabab.rubidium.ui.design.tokens.RubidiumRadiiTokens.smChipOrBadge() =
    ((chip.value + badge.value) * 0.5f).dp

private fun openSystemSettings(context: Context, target: SystemShortcutSpec) {
    val actions = listOf(target.primaryAction, target.fallbackAction, Settings.ACTION_SETTINGS).distinct()
    for (action in actions) {
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isSuccess) {
            return
        }
    }
    Toast.makeText(context, "Unable to open ${target.label}", Toast.LENGTH_SHORT).show()
}
