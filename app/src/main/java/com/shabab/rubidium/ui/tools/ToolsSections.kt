package com.shabab.rubidium.ui.tools

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.ResumeEntry
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.domain.tools.ToolGroup
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.domain.tools.ToolRegistryStatusContext
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.HeroTile
import com.shabab.rubidium.ui.design.components.HeroTileAction
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.ToolTile
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

enum class ToolsSectionAnchor(
    val id: String,
    val label: String,
    val headerKey: String
) {
    DIAGNOSE("diagnose", "Diagnose", "sec_diagnose"),
    USED_PHONE("used_phone", "Used phone", "sec_used_phone"),
    INSPECT("inspect", "Inspect", "sec_inspect"),
    MONITOR("monitor", "Monitor", "sec_monitor"),
    UTILITIES("utilities", "Utilities", "sec_utilities"),
    FILES("files", "Files", "sec_files")
}

private data class DiagnoseGroupTileSpec(
    val toolId: String,
    val shape: RubidiumShape,
    val status: String
)

// The status strings used to be invented progress counts ("4 of 6
// tested") that did not match the catalog and were never updated by
// real runs. They are now the honest catalog size per group — the
// number of checks the tile's queue runs. Live per-test progress
// is shown on the tests screen itself, not here.
private val diagnoseTestGroupSpecs = listOf(
    DiagnoseGroupTileSpec(
        "test_screen_touch", RubidiumShape.GEM,
        "${HardwareTestCatalog.definitions.count { it.group == TestGroup.SCREEN }} checks"
    ),
    DiagnoseGroupTileSpec(
        "test_sound_haptics", RubidiumShape.SOFT_BURST,
        "${HardwareTestCatalog.definitions.count { it.group == TestGroup.SOUND_AND_FEEL }} checks"
    ),
    DiagnoseGroupTileSpec(
        "test_cameras", RubidiumShape.FLOWER,
        "${HardwareTestCatalog.CAMERA_TEST_IDS.size} checks"
    ),
    DiagnoseGroupTileSpec(
        "sensors", RubidiumShape.CLOVER_4,
        "${HardwareTestCatalog.definitions.count { it.group == TestGroup.SENSORS }} checks"
    ),
    DiagnoseGroupTileSpec(
        "test_connections", RubidiumShape.SUNNY,
        "${HardwareTestCatalog.definitions.count { it.group == TestGroup.CONNECTIONS }} checks"
    ),
    DiagnoseGroupTileSpec(
        "test_controls", RubidiumShape.PENTAGON,
        "${HardwareTestCatalog.definitions.count { it.group == TestGroup.CONTROLS }} checks"
    )
)

@Composable
fun ToolsSearchPlateField(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "tools_search_field"
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val fieldShape = RoundedCornerShape(radii.pill)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(fieldShape)
            .background(colors.surface, fieldShape)
            .controlOutline(fieldShape)
            .inkPressable(
                testTag = testTag,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = spacing.gap, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = "Find a tool or test",
            tint = colors.signal,
            modifier = Modifier.size(sizes.iconSm)
        )
        Text(
            text = "Find a tool or test",
            style = typography.body,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ToolsStickyFilterChips(
    selectedAnchor: ToolsSectionAnchor,
    onSelectAnchor: (ToolsSectionAnchor) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolsSectionAnchor.entries.forEach { anchor ->
            Chip(
                label = anchor.label,
                selected = anchor == selectedAnchor,
                selectedColor = colors.ink,
                testTag = "tools_chip_${anchor.id}",
                onClick = { onSelectAnchor(anchor) }
            )
        }
    }
}

fun LazyListScope.toolsWorkshopSections(
    data: ToolsWorkshopState,
    resumeEntry: ResumeEntry?,
    onNavigateTool: (String) -> Unit
) {
    if (resumeEntry != null) {
        item(key = "tools_resume_row") {
            val colors = RubidiumTheme.colors
            ListRow(
                title = resumeEntry.title,
                subtitle = resumeEntry.subtitle,
                icon = Icons.Rounded.Verified,
                shape = RubidiumShape.COOKIE_9,
                hue = colors.filesHue,
                testTag = "tools_resume_row",
                onClick = { onNavigateTool(resumeEntry.route) },
                trailingContent = {
                    InkButton(
                        text = "Resume",
                        testTag = "tools_resume_btn",
                        variant = InkButtonVariant.TEXT,
                        hue = colors.signalText,
                        onClick = { onNavigateTool(resumeEntry.route) }
                    )
                }
            )
        }
    }

    // (1) DIAGNOSE
    item(key = ToolsSectionAnchor.DIAGNOSE.headerKey) {
        SectionHeader(title = "Diagnose")
    }

    item(key = "diagnose_hero") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        HeroTile(
            title = "Full phone checkup",
            status = "${HardwareTestCatalog.definitions.size} tests · about 3 minutes",
            hue = colors.hardwareHue,
            overline = "Diagnose",
            testTag = "tools_hero_full_checkup",
            onClick = { onNavigateTool("tests") },
            miniVisual = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.FactCheck,
                        shape = RubidiumShape.COOKIE_9,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Full phone checkup"
                    )
                    HeartbeatAndResultBar(modifier = Modifier.weight(1f))
                }
            },
            primaryAction = HeroTileAction(
                label = "Quick check",
                testTag = "tools_quick_check_btn",
                onClick = { onNavigateTool("tests") }
            ),
            secondaryAction = HeroTileAction(
                label = "Full",
                testTag = "tools_full_check_btn",
                onClick = { onNavigateTool("tests") }
            )
        )
    }

    item(key = "diagnose_sub_header") {
        val colors = RubidiumTheme.colors
        val typography = RubidiumTheme.typography
        Text(
            text = "Test one part",
            style = typography.panelTitle,
            color = colors.ink
        )
    }

    item(key = "diagnose_test_one_part_grid") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val entries = remember {
            diagnoseTestGroupSpecs.mapNotNull { spec ->
                ToolRegistry.byId(spec.toolId)?.let { entry -> spec to entry }
            }
        }
        val waterTestEntry = remember { ToolRegistry.byId("water-test") }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
            entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    pair.forEach { (spec, entry) ->
                        ToolTile(
                            name = entry.name,
                            status = spec.status,
                            icon = entry.icon,
                            shape = spec.shape,
                            hue = entry.hue.resolveColor(),
                            onClick = { onNavigateTool(entry.route) },
                            badge = if (entry.isComingSoon) "Soon" else null,
                            testTag = toolPanelTestTag(entry.id),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
                if (waterTestEntry != null && pair.any { (_, entry) -> entry.id == "sensors" }) {
                    Panel(
                        hue = null,
                        testTag = "diagnose_sensors_water_test_panel"
                    ) {
                        ListRow(
                            title = waterTestEntry.name,
                            subtitle = "Test one part: Sensors · ${waterTestEntry.description}",
                            icon = waterTestEntry.icon,
                            shape = waterTestEntry.shape,
                            hue = waterTestEntry.hue.resolveColor(),
                            testTag = toolPanelTestTag(waterTestEntry.id),
                            onClick = { onNavigateTool(waterTestEntry.route) },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open ${waterTestEntry.name}",
                                    tint = colors.muted,
                                    modifier = Modifier.size(sizes.iconSm)
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    // (2) BUYING OR SELLING
    item(key = ToolsSectionAnchor.USED_PHONE.headerKey) {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "Buying or selling")
    }

    item(key = "used_phone_hero") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        HeroTile(
            title = "Used phone check",
            status = "9 guided steps",
            hue = colors.filesHue,
            overline = "Used phone",
            testTag = "tools_panel_used_check",
            onClick = { onNavigateTool("used-check") },
            miniVisual = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.Verified,
                        shape = RubidiumShape.CLOVER_4,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Used phone check"
                    )
                    UsedCheckThreeTickRows(modifier = Modifier.weight(1f))
                }
            },
            primaryAction = HeroTileAction(
                label = "Start",
                testTag = "tools_used_check_start_btn",
                onClick = { onNavigateTool("used-check") }
            )
        )
    }

    item(key = "used_phone_grid") {
        val usedCompact = remember {
            ToolRegistry.forGroup(ToolGroup.USED_PHONE).filter { it.id != "used-check" }
        }
        ToolEntryTwoColumnGrid(
            entries = usedCompact,
            statusContext = data.registryStatusContext,
            onNavigateTool = onNavigateTool
        )
    }

    // (3) INSPECT
    item(key = ToolsSectionAnchor.INSPECT.headerKey) {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "Inspect")
    }

    item(key = "inspect_lab_grid") {
        val inspectTools = remember { ToolRegistry.forGroup(ToolGroup.INSPECT) }
        ToolEntryTwoColumnGrid(
            entries = inspectTools,
            statusContext = data.registryStatusContext,
            onNavigateTool = onNavigateTool
        )
    }

    // (4) MONITOR
    item(key = ToolsSectionAnchor.MONITOR.headerKey) {
        Spacer(Modifier.height(RubidiumTheme.spacing.sm))
        SectionHeader(title = "Monitor")
    }

    item(key = "monitor_grid") {
        val monitorTools = remember { ToolRegistry.forGroup(ToolGroup.MONITOR) }
        ToolEntryTwoColumnGrid(
            entries = monitorTools,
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
        ToolEntryTwoColumnGrid(
            entries = utilityTools,
            statusContext = data.registryStatusContext,
            onNavigateTool = onNavigateTool
        )
    }
    // NOTE: the Files section used to be defined here, after Utilities,
    // but this function is only ever composed through
    // toolsWorkshopPrefixSections, which stops at the INSPECT header —
    // so the Files tiles never appeared. The Files section now lives in
    // toolsWorkshopSections2 (after Utilities, before System shortcuts)
    // and this copy was removed so the "files_tools_grid" key cannot
    // collide with it.
}

@Composable
private fun ToolEntryTwoColumnGrid(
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
                        testTag = toolPanelTestTag(entry.id),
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

@Composable
private fun HeartbeatAndResultBar(modifier: Modifier = Modifier) {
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

@Composable
private fun UsedCheckThreeTickRows(modifier: Modifier = Modifier) {
    val onHue = LocalContentColor.current
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val items = remember {
        listOf(
            "IMEI & locks",
            "Screen & battery",
            "Spec & condition"
        )
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        items.forEach { label ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = onHue,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = typography.label,
                    color = onHue.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun toolPanelTestTag(id: String): String = when (id) {
    "lab" -> "tools_panel_hardware_lab"
    "data-usage" -> "tools_panel_data_usage"
    else -> "tools_panel_$id"
}
