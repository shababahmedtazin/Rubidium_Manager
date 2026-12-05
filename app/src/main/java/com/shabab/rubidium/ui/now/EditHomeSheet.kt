package com.shabab.rubidium.ui.now

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.GlanceTileId
import com.shabab.rubidium.data.HomeLayoutConfig
import com.shabab.rubidium.data.HomeLayoutPrefs
import com.shabab.rubidium.data.HomeSectionId
import com.shabab.rubidium.data.HomeSectionPref
import com.shabab.rubidium.data.HomeUsageSnapshot
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.domain.tools.ToolGroup
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.launch

@Composable
fun EditHomeSheet(
    onDismiss: () -> Unit,
    homeLayoutPrefs: HomeLayoutPrefs? = null,
    homeUsageStore: HomeUsageStore? = null,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val layoutPrefs = homeLayoutPrefs ?: remember(appContext) { HomeLayoutPrefs.get(appContext) }
    val usageStore = homeUsageStore ?: remember(appContext) { HomeUsageStore.get(appContext) }
    val scope = rememberCoroutineScope()
    val haptic = rememberInstrumentHaptic()
    val density = LocalDensity.current
    val defaultRowHeightPx = remember(density) { with(density) { 68.dp.toPx() } }

    val layoutConfig by layoutPrefs.layoutConfig.collectAsStateWithLifecycle(
        initialValue = HomeLayoutConfig(),
        minActiveState = Lifecycle.State.STARTED
    )
    val usageSnapshot by usageStore.usageSnapshot.collectAsStateWithLifecycle(
        initialValue = HomeUsageSnapshot(),
        minActiveState = Lifecycle.State.STARTED
    )

    var localSections by remember { mutableStateOf(layoutConfig.sections) }
    var draggingSection by remember { mutableStateOf<HomeSectionId?>(null) }
    var sectionDragOffsetY by remember { mutableFloatStateOf(0f) }
    var sectionHeights by remember { mutableStateOf<Map<HomeSectionId, Int>>(emptyMap()) }

    LaunchedEffect(layoutConfig.sections, draggingSection) {
        if (draggingSection == null) {
            localSections = layoutConfig.sections
        }
    }

    var localPinnedIds by remember { mutableStateOf(usageSnapshot.pinnedToolIds) }
    var draggingPinnedId by remember { mutableStateOf<String?>(null) }
    var pinnedDragOffsetY by remember { mutableFloatStateOf(0f) }
    var pinnedHeights by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    LaunchedEffect(usageSnapshot.pinnedToolIds, draggingPinnedId) {
        if (draggingPinnedId == null) {
            localPinnedIds = usageSnapshot.pinnedToolIds
        }
    }

    var selectedGroup by remember { mutableStateOf<ToolGroup?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val radii = RubidiumTheme.radii

    val pinnedSet = remember(localPinnedIds) { localPinnedIds.toHashSet() }
    val availableTools = remember(selectedGroup, pinnedSet) {
        ToolRegistry.entries.filter { entry ->
            entry.id !in pinnedSet && (selectedGroup == null || entry.group == selectedGroup)
        }
    }

    Sheet(
        onDismiss = onDismiss,
        title = "Customize Home",
        subtitle = "Show, hide, and drag sections, glance tiles, and up to ${HomeUsageStore.MAX_PINNED_TOOLS} pinned tools.",
        accentColor = colors.signal
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .testTag("edit_home_sheet_root")
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = spacing.gap),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                item(key = "header_sections") {
                    SectionHeader(
                        title = "Sections",
                        actionLabel = "Drag handle to reorder",
                        actionColor = colors.signal
                    )
                }

                items(localSections, key = { "section_${it.section.name}" }) { pref ->
                    val isDragging = draggingSection == pref.section
                    SectionOrderRow(
                        pref = pref,
                        isDragging = isDragging,
                        dragOffsetY = if (isDragging) sectionDragOffsetY else 0f,
                        onHeightMeasured = { height ->
                            sectionHeights = sectionHeights + (pref.section to height)
                        },
                        onToggleVisible = { visible ->
                            scope.launch {
                                layoutPrefs.setSectionVisible(pref.section, visible)
                            }
                        },
                        onDragStart = {
                            haptic(false)
                            draggingSection = pref.section
                            sectionDragOffsetY = 0f
                        },
                        onDragDelta = { deltaY ->
                            sectionDragOffsetY += deltaY
                            var currentIdx = localSections.indexOfFirst { it.section == pref.section }
                            if (currentIdx >= 0) {
                                var mutated = false
                                val updated = localSections.toMutableList()
                                while (sectionDragOffsetY > 0f && currentIdx < updated.lastIndex) {
                                    val nextKey = updated[currentIdx + 1].section
                                    val nextH = (sectionHeights[nextKey]?.toFloat() ?: defaultRowHeightPx)
                                    if (sectionDragOffsetY > nextH * 0.55f) {
                                        val moved = updated.removeAt(currentIdx)
                                        updated.add(currentIdx + 1, moved)
                                        sectionDragOffsetY -= nextH
                                        currentIdx++
                                        mutated = true
                                        haptic(false)
                                    } else {
                                        break
                                    }
                                }
                                while (sectionDragOffsetY < 0f && currentIdx > 0) {
                                    val prevKey = updated[currentIdx - 1].section
                                    val prevH = (sectionHeights[prevKey]?.toFloat() ?: defaultRowHeightPx)
                                    if (sectionDragOffsetY < -prevH * 0.55f) {
                                        val moved = updated.removeAt(currentIdx)
                                        updated.add(currentIdx - 1, moved)
                                        sectionDragOffsetY += prevH
                                        currentIdx--
                                        mutated = true
                                        haptic(false)
                                    } else {
                                        break
                                    }
                                }
                                if (mutated) {
                                    localSections = updated
                                    scope.launch {
                                        layoutPrefs.setSectionOrder(updated.map { it.section })
                                    }
                                }
                            }
                        },
                        onDragFinish = {
                            val finalOrder = localSections.map { it.section }
                            draggingSection = null
                            sectionDragOffsetY = 0f
                            scope.launch {
                                layoutPrefs.setSectionOrder(finalOrder)
                            }
                        }
                    )
                }

                item(key = "header_glance") {
                    Spacer(Modifier.height(spacing.sm))
                    SectionHeader(
                        title = "Glance tiles",
                        actionLabel = "${layoutConfig.visibleGlanceTiles.size} of ${GlanceTileId.entries.size} shown",
                        actionColor = colors.hardwareHue
                    )
                }

                items(GlanceTileId.entries, key = { "glance_${it.name}" }) { tileId ->
                    val isVisible = layoutConfig.isGlanceTileVisible(tileId)
                    val (icon, shape, hue) = glanceTileVisualMeta(tileId)
                    Panel(
                        contentPadding = spacing.md,
                        testTag = "edit_home_glance_row_${tileId.name.lowercase()}"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            ShapeTile(
                                icon = icon,
                                shape = shape,
                                hue = hue,
                                contentDescription = tileId.label,
                                size = sizes.shapeTileSmall
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tileId.label,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isVisible) "Shown on Home" else "Hidden",
                                    style = typography.label,
                                    color = colors.muted,
                                    maxLines = 1
                                )
                            }
                            InkSwitch(
                                checked = isVisible,
                                onCheckedChange = { checked ->
                                    scope.launch {
                                        layoutPrefs.setGlanceTileVisible(tileId, checked)
                                    }
                                },
                                testTag = "edit_home_glance_switch_${tileId.name.lowercase()}",
                                onColor = hue,
                                contentDescription = "Show ${tileId.label} tile"
                            )
                        }
                    }
                }

                item(key = "header_pinned") {
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SectionHeader(
                            title = "Pinned tools",
                            modifier = Modifier.weight(1f)
                        )
                        LabPill(
                            text = "${localPinnedIds.size}/${HomeUsageStore.MAX_PINNED_TOOLS}",
                            hue = if (localPinnedIds.size >= HomeUsageStore.MAX_PINNED_TOOLS) {
                                colors.warn
                            } else {
                                colors.signal
                            },
                            testTag = "edit_home_pinned_count_pill"
                        )
                    }
                }

                if (localPinnedIds.isEmpty()) {
                    item(key = "pinned_empty_hint") {
                        Panel(contentPadding = spacing.md) {
                            Text(
                                text = "No tools pinned yet. Pick up to ${HomeUsageStore.MAX_PINNED_TOOLS} tools below; drag handles reorder them in Most used.",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                } else {
                    items(localPinnedIds, key = { "pinned_$it" }) { toolId ->
                        val entry = ToolRegistry.byId(toolId)
                        if (entry != null) {
                            val isDragging = draggingPinnedId == toolId
                            PinnedToolOrderRow(
                                toolId = toolId,
                                title = entry.name,
                                subtitle = entry.group.label,
                                icon = entry.icon,
                                shape = entry.shape,
                                hue = entry.hue.resolveColor(),
                                isDragging = isDragging,
                                dragOffsetY = if (isDragging) pinnedDragOffsetY else 0f,
                                onHeightMeasured = { height ->
                                    pinnedHeights = pinnedHeights + (toolId to height)
                                },
                                onUnpin = {
                                    haptic(false)
                                    scope.launch {
                                        usageStore.unpinTool(toolId)
                                    }
                                },
                                onDragStart = {
                                    haptic(false)
                                    draggingPinnedId = toolId
                                    pinnedDragOffsetY = 0f
                                },
                                onDragDelta = { deltaY ->
                                    pinnedDragOffsetY += deltaY
                                    var currentIdx = localPinnedIds.indexOf(toolId)
                                    if (currentIdx >= 0) {
                                        var mutated = false
                                        val updated = localPinnedIds.toMutableList()
                                        while (pinnedDragOffsetY > 0f && currentIdx < updated.lastIndex) {
                                            val nextKey = updated[currentIdx + 1]
                                            val nextH = (pinnedHeights[nextKey]?.toFloat() ?: defaultRowHeightPx)
                                            if (pinnedDragOffsetY > nextH * 0.55f) {
                                                val moved = updated.removeAt(currentIdx)
                                                updated.add(currentIdx + 1, moved)
                                                pinnedDragOffsetY -= nextH
                                                currentIdx++
                                                mutated = true
                                                haptic(false)
                                            } else {
                                                break
                                            }
                                        }
                                        while (pinnedDragOffsetY < 0f && currentIdx > 0) {
                                            val prevKey = updated[currentIdx - 1]
                                            val prevH = (pinnedHeights[prevKey]?.toFloat() ?: defaultRowHeightPx)
                                            if (pinnedDragOffsetY < -prevH * 0.55f) {
                                                val moved = updated.removeAt(currentIdx)
                                                updated.add(currentIdx - 1, moved)
                                                pinnedDragOffsetY += prevH
                                                currentIdx--
                                                mutated = true
                                                haptic(false)
                                            } else {
                                                break
                                            }
                                        }
                                        if (mutated) {
                                            localPinnedIds = updated
                                            scope.launch {
                                                usageStore.setPinnedOrder(updated)
                                            }
                                        }
                                    }
                                },
                                onDragFinish = {
                                    val finalOrder = localPinnedIds
                                    draggingPinnedId = null
                                    pinnedDragOffsetY = 0f
                                    scope.launch {
                                        usageStore.setPinnedOrder(finalOrder)
                                    }
                                }
                            )
                        }
                    }
                }

                item(key = "header_tool_picker") {
                    Spacer(Modifier.height(spacing.xs))
                    SectionHeader(
                        title = "Add from ToolRegistry",
                        actionLabel = if (localPinnedIds.size >= HomeUsageStore.MAX_PINNED_TOOLS) {
                            "Max ${HomeUsageStore.MAX_PINNED_TOOLS} reached"
                        } else {
                            "Tap to pin"
                        },
                        actionColor = if (localPinnedIds.size >= HomeUsageStore.MAX_PINNED_TOOLS) {
                            colors.warn
                        } else {
                            colors.appsHue
                        }
                    )
                    Spacer(Modifier.height(spacing.xs))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item(key = "group_all") {
                            Chip(
                                label = "All",
                                selected = selectedGroup == null,
                                onClick = { selectedGroup = null },
                                testTag = "edit_home_group_all"
                            )
                        }
                        items(ToolGroup.entries, key = { it.id }) { group ->
                            Chip(
                                label = group.label,
                                selected = selectedGroup == group,
                                onClick = { selectedGroup = group },
                                testTag = "edit_home_group_${group.id}"
                            )
                        }
                    }
                }

                items(availableTools, key = { "picker_${it.id}" }) { entry ->
                    val entryHue = entry.hue.resolveColor()
                    val atLimit = localPinnedIds.size >= HomeUsageStore.MAX_PINNED_TOOLS
                    ListRow(
                        title = entry.name,
                        subtitle = entry.group.label,
                        icon = entry.icon,
                        shape = entry.shape,
                        hue = entryHue,
                        testTag = "edit_home_pick_tool_${entry.id}",
                        onClick = {
                            if (atLimit) {
                                onShowMessage("Unpin a tool first (max ${HomeUsageStore.MAX_PINNED_TOOLS})")
                            } else {
                                haptic(false)
                                scope.launch {
                                    usageStore.pinTool(entry.id)
                                }
                            }
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Pin ${entry.name}",
                                tint = if (atLimit) colors.muted.copy(alpha = 0.45f) else entryHue
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(spacing.sm))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.panel))
                    .background(colors.well, RoundedCornerShape(radii.panel))
                    .controlOutline(RoundedCornerShape(radii.panel))
                    .padding(spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InkButton(
                    text = "Reset to default",
                    icon = Icons.Rounded.RestartAlt,
                    testTag = "edit_home_reset_button",
                    variant = InkButtonVariant.QUIET,
                    hue = colors.danger,
                    compact = true,
                    onClick = { showResetConfirm = true }
                )
                InkButton(
                    text = "Done",
                    testTag = "edit_home_done_button",
                    variant = InkButtonVariant.INK,
                    compact = true,
                    onClick = onDismiss
                )
            }
        }
    }

    if (showResetConfirm) {
        Dialog(
            title = "Reset Home to default?",
            message = "Restores default section order, shows all 6 Glance tiles, and clears pinned tools.",
            confirmLabel = "Reset",
            accentColor = colors.danger,
            confirmTestTag = "edit_home_reset_confirm",
            dismissTestTag = "edit_home_reset_cancel",
            onConfirm = {
                showResetConfirm = false
                scope.launch {
                    layoutPrefs.resetDefaults()
                    usageStore.setPinnedOrder(emptyList())
                    onShowMessage("Home layout reset to default")
                }
            },
            onDismiss = { showResetConfirm = false }
        )
    }
}

@Composable
private fun SectionOrderRow(
    pref: HomeSectionPref,
    isDragging: Boolean,
    dragOffsetY: Float,
    onHeightMeasured: (Int) -> Unit,
    onToggleVisible: (Boolean) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragFinish: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(
        modifier = Modifier
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer { translationY = dragOffsetY }
            .onSizeChanged { onHeightMeasured(it.height) },
        hue = if (isDragging) colors.surfaceTonal else null,
        contentPadding = spacing.md,
        testTag = "edit_home_section_row_${pref.section.name.lowercase()}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(sizes.minTouchTarget)
                    .semantics { contentDescription = "Drag to reorder ${pref.section.label}" }
                    .testTag("edit_home_section_drag_${pref.section.name.lowercase()}")
                    .pointerInput(pref.section) {
                        detectVerticalDragGestures(
                            onDragStart = { onDragStart() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount)
                            },
                            onDragEnd = { onDragFinish() },
                            onDragCancel = { onDragFinish() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = null,
                    tint = if (isDragging) colors.signal else colors.muted
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pref.section.label,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (pref.visible) "Visible on Home" else "Hidden",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1
                )
            }

            InkSwitch(
                checked = pref.visible,
                onCheckedChange = onToggleVisible,
                testTag = "edit_home_section_switch_${pref.section.name.lowercase()}",
                contentDescription = "Show ${pref.section.label} section"
            )
        }
    }
}

@Composable
private fun PinnedToolOrderRow(
    toolId: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    shape: RubidiumShape,
    hue: Color,
    isDragging: Boolean,
    dragOffsetY: Float,
    onHeightMeasured: (Int) -> Unit,
    onUnpin: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragFinish: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val radii = RubidiumTheme.radii

    Panel(
        modifier = Modifier
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer { translationY = dragOffsetY }
            .onSizeChanged { onHeightMeasured(it.height) },
        hue = if (isDragging) colors.surfaceTonal else null,
        contentPadding = spacing.md,
        testTag = "edit_home_pinned_row_$toolId"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(sizes.minTouchTarget)
                    .semantics { contentDescription = "Drag to reorder $title" }
                    .testTag("edit_home_pinned_drag_$toolId")
                    .pointerInput(toolId) {
                        detectVerticalDragGestures(
                            onDragStart = { onDragStart() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount)
                            },
                            onDragEnd = { onDragFinish() },
                            onDragCancel = { onDragFinish() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = null,
                    tint = if (isDragging) hue else colors.muted
                )
            }

            ShapeTile(
                icon = icon,
                shape = shape,
                hue = hue,
                contentDescription = title,
                size = sizes.shapeTileSmall
            )

            Spacer(Modifier.width(spacing.xs))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .size(sizes.minTouchTarget)
                    .clip(RoundedCornerShape(radii.pill))
                    .inkPressable(
                        testTag = "edit_home_unpin_$toolId",
                        role = Role.Button,
                        onClick = onUnpin
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Unpin $title",
                    tint = colors.muted
                )
            }
        }
    }
}

@Composable
private fun glanceTileVisualMeta(tile: GlanceTileId): Triple<ImageVector, RubidiumShape, Color> {
    val colors = RubidiumTheme.colors
    return when (tile) {
        GlanceTileId.BATTERY -> Triple(Icons.Rounded.BatteryChargingFull, RubidiumShape.PILL, colors.hardwareHue)
        GlanceTileId.STORAGE -> Triple(Icons.Rounded.Storage, RubidiumShape.COOKIE_9, colors.filesHue)
        GlanceTileId.MEMORY -> Triple(Icons.Rounded.Memory, RubidiumShape.CLOVER_4, colors.appsHue)
        GlanceTileId.THERMAL -> Triple(Icons.Rounded.Thermostat, RubidiumShape.SUNNY, colors.hardwareHue)
        GlanceTileId.NETWORK -> Triple(Icons.Rounded.Wifi, RubidiumShape.FLOWER, colors.appsHue)
        GlanceTileId.HEALTH -> Triple(Icons.Rounded.VerifiedUser, RubidiumShape.GEM, colors.cleanHue)
    }
}
