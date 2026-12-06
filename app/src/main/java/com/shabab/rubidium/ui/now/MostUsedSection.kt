package com.shabab.rubidium.ui.now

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.HomeUsageSnapshot
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.ToolUsageRecord
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.utility.ToolMiniVisual
import kotlinx.coroutines.launch

private const val MAX_MOST_USED_TILES = 4

private data class MostUsedTileUi(
    val entry: ToolEntry,
    val displayTitle: String,
    val subtitle: String,
    val isPinned: Boolean,
    val isStarter: Boolean
)

@Composable
fun MostUsedSection(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    usageStore: HomeUsageStore? = null,
    horizontalPadding: Dp = RubidiumTheme.spacing.pagePadding,
    onShowMessage: (String) -> Unit = {},
    onEditHome: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val store = usageStore ?: remember(appContext) { HomeUsageStore.get(appContext) }
    val scope = rememberCoroutineScope()
    val haptic = rememberInstrumentHaptic()

    LaunchedEffect(store) {
        ToolRegistry.attachUsageStore(store)
    }

    val snapshot by store.usageSnapshot.collectAsStateWithLifecycle(
        initialValue = HomeUsageSnapshot(),
        minActiveState = Lifecycle.State.STARTED
    )

    var showEditSheet by remember { mutableStateOf(false) }

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    // W9.5 — starter picks stay until STARTER_PICK_MIN_OPENS opens are
    // recorded in the 30-day window, even if the user already opened a
    // tool once or twice. The welcome card above still keys off
    // hasUsageData (any usage at all).
    val showingStarters =
        snapshot.totalOpens < HomeUsageStore.STARTER_PICK_MIN_OPENS && snapshot.pinnedToolIds.isEmpty()

    val tiles = remember(snapshot) {
        buildMostUsedTiles(snapshot)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .testTag("most_used_section")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Text(
                    text = "Most used",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showingStarters) {
                    LabPill(
                        text = "Suggested to start",
                        hue = colors.signal,
                        testTag = "most_used_starter_pill"
                    )
                }
            }
            InkButton(
                text = "Edit",
                testTag = "most_used_edit_button",
                variant = InkButtonVariant.TEXT,
                compact = true,
                onClick = { onEditHome?.invoke() ?: run { showEditSheet = true } }
            )
        }

        Spacer(Modifier.height(spacing.sm))

        if (tiles.isEmpty()) {
            EmptyState(
                title = "No tools pinned yet",
                subtitle = "Tap Edit to pin up to ${HomeUsageStore.MAX_PINNED_TOOLS} frequent tools here.",
                accentColor = colors.signal
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.gap)
            ) {
                tiles.chunked(2).forEach { rowTiles ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                    ) {
                        rowTiles.forEach { tile ->
                            MostUsedCompactTile(
                                tile = tile,
                                onClick = {
                                    // W9.5 — no recordOpen here:
                                    // RubidiumApp.navigateTool is the
                                    // single central recording point.
                                    onNavigateTool(tile.entry.id)
                                },
                                onLongClick = { onEditHome?.invoke() ?: run { showEditSheet = true } },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                        if (rowTiles.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (showEditSheet) {
        EditHomeSheet(
            onDismiss = { showEditSheet = false },
            homeUsageStore = store,
            onShowMessage = onShowMessage
        )
    }
}

@Composable
private fun MostUsedCompactTile(
    tile: MostUsedTileUi,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val resolvedHue = tile.entry.hue.resolveColor()

    Panel(
        modifier = modifier,
        contentPadding = spacing.md,
        onClick = onClick,
        onLongClick = onLongClick,
        testTag = "most_used_tile_${tile.entry.id}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ShapeTile(
                icon = tile.entry.icon,
                shape = tile.entry.shape,
                hue = resolvedHue,
                contentDescription = tile.displayTitle,
                size = sizes.shapeTileSmall
            )
            if (tile.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = "Pinned tool",
                    tint = resolvedHue,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(Modifier.height(spacing.sm))

        Text(
            text = tile.displayTitle,
            style = typography.panelTitle,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(spacing.xs))

        Box(modifier = Modifier.fillMaxWidth()) {
            ToolMiniVisual(
                kind = tile.entry.visualKind,
                hue = resolvedHue
            )
        }

        Spacer(Modifier.weight(1f, fill = true))
        Spacer(Modifier.height(spacing.xs))

        Text(
            text = tile.subtitle,
            style = typography.label,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MostUsedEditSheet(
    snapshot: HomeUsageSnapshot,
    onTogglePin: (String) -> Unit,
    onClearUsage: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val pinnedSet = remember(snapshot.pinnedToolIds) { snapshot.pinnedToolIds.toHashSet() }
    val sortedCatalog = remember(snapshot.pinnedToolIds, snapshot.records) {
        ToolRegistry.entries.sortedWith(
            compareByDescending<ToolEntry> { it.id in pinnedSet }
                .thenByDescending { snapshot.records[it.id]?.openCount ?: 0 }
                .thenBy { it.name }
        )
    }

    Sheet(
        onDismiss = onDismiss,
        title = "Edit Most Used",
        subtitle = "Pins stay first in the 2×2 grid (${snapshot.pinnedToolIds.size}/${HomeUsageStore.MAX_PINNED_TOOLS} pinned).",
        accentColor = colors.signal
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            items(sortedCatalog, key = { it.id }) { entry ->
                val isPinned = entry.id in pinnedSet
                val record = snapshot.records[entry.id]
                val countSubtitle = formatMonthlyCount(record, entry.group.label)
                val entryHue = entry.hue.resolveColor()

                ListRow(
                    title = entry.name,
                    subtitle = countSubtitle,
                    icon = entry.icon,
                    shape = entry.shape,
                    hue = entryHue,
                    selected = isPinned,
                    testTag = "most_used_pin_row_${entry.id}",
                    onClick = { onTogglePin(entry.id) },
                    trailingContent = {
                        Icon(
                            imageVector = if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "Unpin ${entry.name}" else "Pin ${entry.name}",
                            tint = if (isPinned) entryHue else colors.muted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            }
        }

        if (snapshot.hasUsageData) {
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                InkButton(
                    text = "Reset 30-day counts",
                    testTag = "most_used_clear_counts_button",
                    variant = InkButtonVariant.QUIET,
                    compact = true,
                    onClick = onClearUsage
                )
            }
        }
    }
}

private fun buildMostUsedTiles(snapshot: HomeUsageSnapshot): List<MostUsedTileUi> {
    if (snapshot.totalOpens < HomeUsageStore.STARTER_PICK_MIN_OPENS && snapshot.pinnedToolIds.isEmpty()) {
        val picks = snapshot.starterPicks.ifEmpty { HomeUsageStore.DEFAULT_STARTER_PICKS }
        return picks.mapNotNull { pick ->
            val entry = ToolRegistry.byId(pick.toolId) ?: return@mapNotNull null
            MostUsedTileUi(
                entry = entry,
                displayTitle = pick.label,
                subtitle = "Suggested to start",
                isPinned = false,
                isStarter = true
            )
        }.take(MAX_MOST_USED_TILES)
    }

    val pinnedSet = snapshot.pinnedToolIds.toHashSet()
    val orderedIds = (snapshot.pinnedToolIds + snapshot.mostUsedToolIds)
        .distinct()
        .take(MAX_MOST_USED_TILES)

    return orderedIds.mapNotNull { id ->
        val entry = ToolRegistry.byId(id) ?: return@mapNotNull null
        val isPinned = id in pinnedSet
        val count = snapshot.records[id]?.openCount ?: 0
        val subtitle = when {
            count > 0 -> "Opened ${count}× this month"
            isPinned -> "Pinned · 0× this month"
            else -> "Suggested to start"
        }
        MostUsedTileUi(
            entry = entry,
            displayTitle = entry.name,
            subtitle = subtitle,
            isPinned = isPinned,
            isStarter = false
        )
    }
}

private fun formatMonthlyCount(record: ToolUsageRecord?, fallbackLabel: String): String {
    val count = record?.openCount ?: 0
    return if (count > 0) {
        "Opened ${count}× this month"
    } else {
        "$fallbackLabel · 0× this month"
    }
}
