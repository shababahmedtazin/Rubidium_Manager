package com.shabab.rubidium.ui.screenshots

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.AlbumSummary
import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Plate
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun OrganizeAlbumsSheet(
    summaries: List<AlbumSummary>,
    hasSelection: Boolean,
    onFilterAlbum: (ScreenshotAlbum) -> Unit,
    onMoveSelectedToAlbum: (ScreenshotAlbum) -> Unit,
    onAutoOrganizeAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Sheet(
        onDismiss = onDismiss,
        title = "Auto-albums",
        subtitle = if (hasSelection) "Tap an album to move selection" else "Grouped by source app",
        accentColor = colors.cleanHue
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            summaries.forEachIndexed { idx, summary ->
                val hue = albumAccentColor(summary.album)
                ListRow(
                    title = summary.album.label,
                    subtitle = "${summary.count} items · ${Formatters.formatBytes(summary.totalBytes)}",
                    icon = albumIcon(summary.album),
                    shape = RubidiumShape.entries[idx % RubidiumShape.entries.size],
                    onClick = {
                        if (hasSelection) onMoveSelectedToAlbum(summary.album)
                        else onFilterAlbum(summary.album)
                    },
                    testTag = "organize_album_${summary.album.name.lowercase()}",
                    hue = hue
                )
            }
            Spacer(Modifier.height(spacing.xs))
            InkButton(
                text = "Auto-organize all",
                testTag = "organize_auto_all_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.AutoFixHigh,
                hue = colors.cleanHue,
                onClick = onAutoOrganizeAll,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun MoveAlbumSheet(
    selectedCount: Int,
    onSelectAlbum: (ScreenshotAlbum) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Sheet(
        onDismiss = onDismiss,
        title = "Move $selectedCount screenshot(s)",
        subtitle = "Choose target album",
        accentColor = colors.cleanHue
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            ScreenshotAlbum.entries.forEachIndexed { idx, album ->
                val hue = albumAccentColor(album)
                ListRow(
                    title = album.label,
                    subtitle = "Move to ${album.label} album",
                    icon = albumIcon(album),
                    shape = RubidiumShape.entries[idx % RubidiumShape.entries.size],
                    onClick = { onSelectAlbum(album) },
                    testTag = "move_album_${album.name.lowercase()}",
                    hue = hue
                )
            }
        }
    }
}

@Composable
fun HowDetectedInfoSheet(
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val accent = colors.cleanHue

    Sheet(
        onDismiss = onDismiss,
        title = "How detected",
        subtitle = "On-device metadata & image-content signals",
        accentColor = accent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            DetectionExplainRow(
                icon = Icons.Rounded.Compare,
                shape = RubidiumShape.CLOVER_4,
                hue = colors.filesHue,
                title = "Duplicates & Similar",
                desc = "Perceptual image hashes (dHash) group near-identical captures. Exact duplicates are verified byte-for-byte (SHA-256) before they are grouped."
            )
            DetectionExplainRow(
                icon = Icons.Rounded.ImageSearch,
                shape = RubidiumShape.SUNNY,
                hue = colors.cleanHue,
                title = "Best Copy Scoring",
                desc = "Scores resolution (45), image detail (35) and recency (20) so Keep Best preserves the clearest, newest frame. It is an ordering heuristic, not a measure of image quality."
            )
            DetectionExplainRow(
                icon = Icons.Rounded.Info,
                shape = RubidiumShape.GEM,
                hue = colors.hardwareHue,
                title = "Old & Junk Rules",
                desc = "Flags captures untouched for 30+ days, and near-blank or solid-colour shots (under 8 KB with almost no variation). The app cannot detect lock screens, notification banners or volume overlays."
            )
            InkButton(
                text = stringResource(R.string.action_close),
                testTag = "how_detected_close_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DetectionExplainRow(
    icon: ImageVector,
    shape: RubidiumShape,
    hue: Color,
    title: String,
    desc: String
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs),
        verticalAlignment = Alignment.Top
    ) {
        ShapeTile(icon = icon, shape = shape, hue = hue, contentDescription = null)
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = typography.panelTitle, color = colors.ink)
            Spacer(Modifier.height(spacing.xs))
            Text(text = desc, style = typography.label, color = colors.muted)
        }
    }
}

@Composable
fun ScreenshotDeleteConfirmSheet(
    count: Int,
    bytes: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    itemNames: List<String> = emptyList()
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val nameSummary = remember(itemNames) {
        if (itemNames.isEmpty()) {
            ""
        } else {
            val head = itemNames.take(3).joinToString(", ")
            if (itemNames.size > 3) "$head and ${itemNames.size - 3} more — " else "$head — "
        }
    }

    Sheet(
        onDismiss = onDismiss,
        title = "Delete $count screenshot(s)?",
        subtitle = "Estimated ${Formatters.formatBytes(bytes)} · Moved to trash for 30 days",
        accentColor = colors.danger
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
            Text(
                text = "${nameSummary}You can undo immediately from the toast or recover from Trash within 30 days.",
                style = typography.body,
                color = colors.muted
            )
            InkButton(
                text = "Move to Trash",
                testTag = "ss_confirm_delete_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.DeleteOutline,
                hue = colors.danger,
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth()
            )
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = "ss_confirm_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ScreenshotViewerOverlay(
    viewerState: ScreenshotsViewerState,
    allItems: List<ScreenshotItem>,
    onClose: () -> Unit,
    onDelete: (ScreenshotItem) -> Unit,
    onShare: (ScreenshotItem) -> Unit,
    onOpenMove: (ScreenshotItem) -> Unit
) {
    BackHandler(onBack = onClose)

    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.cleanHue

    val pagerState = rememberPagerState(
        initialPage = viewerState.initialIndex.coerceIn(0, (viewerState.items.size - 1).coerceAtLeast(0)),
        pageCount = { viewerState.items.size }
    )
    var compareMode by remember(viewerState) { mutableStateOf(viewerState.startInCompare) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }

    val currentItem = viewerState.items.getOrNull(pagerState.currentPage) ?: return
    val comparePartner = remember(currentItem, allItems) {
        allItems.firstOrNull { candidate ->
            candidate.id != currentItem.id && (
                (currentItem.duplicateGroupId != null && candidate.duplicateGroupId == currentItem.duplicateGroupId) ||
                    (currentItem.similarGroupId != null && candidate.similarGroupId == currentItem.similarGroupId)
                )
        } ?: allItems.firstOrNull { it.id != currentItem.id }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Plate(
            title = currentItem.title,
            overline = "${currentItem.album.label} · ${currentItem.widthPx}×${currentItem.heightPx} · ${Formatters.formatBytes(currentItem.sizeBytes)}",
            hue = accent,
            leading = {
                ShapeTile(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    shape = RubidiumShape.PILL,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Close viewer",
                    testTag = "ss_viewer_back_btn",
                    onClick = onClose
                )
            },
            trailing = if (comparePartner != null) {
                {
                    Chip(
                        label = if (compareMode) "Single" else "Compare",
                        selected = compareMode,
                        leadingDotColor = colors.signal,
                        testTag = "ss_viewer_compare_toggle",
                        onClick = { compareMode = !compareMode }
                    )
                }
            } else null
        )

        // Center Pager or Draggable Split Compare
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = spacing.pagePadding, vertical = spacing.gap),
            contentAlignment = Alignment.Center
        ) {
            if (compareMode && comparePartner != null) {
                SplitCompareStage(
                    beforeItem = currentItem,
                    afterItem = comparePartner,
                    splitFraction = splitFraction,
                    onSplitChange = { splitFraction = it }
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    key = { idx -> viewerState.items[idx].id }
                ) { page ->
                    val item = viewerState.items[page]
                    Panel(
                        modifier = Modifier.fillMaxSize(),
                        testTag = "ss_viewer_page_${item.id}"
                    ) {
                        ScreenshotThumbnail(
                            item = item,
                            cornerRadius = radii.thumbnail,
                            targetSizePx = 1080,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                        Spacer(Modifier.height(spacing.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Quality score ${item.qualityScore}/100",
                                style = typography.label,
                                color = colors.ink
                            )
                            Text(
                                text = Formatters.formatDateTime(item.capturedMillis),
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                }
            }
        }

        // Viewer Bottom Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = spacing.pagePadding, vertical = spacing.gap),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Share",
                testTag = "ss_viewer_share_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Share,
                onClick = { onShare(currentItem) },
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Move",
                testTag = "ss_viewer_move_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.DriveFileMove,
                onClick = { onOpenMove(currentItem) },
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Delete",
                testTag = "ss_viewer_delete_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.DeleteOutline,
                hue = colors.danger,
                onClick = { onDelete(currentItem) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SplitCompareStage(
    beforeItem: ScreenshotItem,
    afterItem: ScreenshotItem,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(
        modifier = Modifier.fillMaxSize(),
        testTag = "ss_compare_stage"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalDot(color = colors.signal)
                Spacer(Modifier.width(spacing.xs))
                Text(
                    text = "Current · ${beforeItem.qualityScore} pts",
                    style = typography.label,
                    color = colors.ink
                )
            }
            Text(
                text = "Compared · ${afterItem.qualityScore} pts",
                style = typography.label,
                color = colors.ink
            )
        }
        Spacer(Modifier.height(spacing.sm))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(radii.thumbnail))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0.12f, 0.88f)
                        onSplitChange(frac)
                    }
                }
        ) {
            val totalWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val density = LocalDensity.current
            val dividerWidthPx = with(density) { sizes.screenshotDividerWidth.toPx() }
            val handleWidthPx = with(density) { sizes.screenshotDividerHandleSize.toPx() }
            val dividerCenterPx = splitFraction * totalWidthPx

            ScreenshotThumbnail(
                item = afterItem,
                targetSizePx = 1080,
                modifier = Modifier.fillMaxSize()
            )

            ScreenshotThumbnail(
                item = beforeItem,
                targetSizePx = 1080,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(right = size.width * splitFraction) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )

            Box(
                modifier = Modifier
                    .graphicsLayer {
                        translationX = dividerCenterPx - (dividerWidthPx / 2f)
                    }
                    .width(sizes.screenshotDividerWidth)
                    .fillMaxHeight()
                    .background(colors.ink)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .graphicsLayer {
                        translationX = dividerCenterPx - (handleWidthPx / 2f)
                    }
                    .size(sizes.screenshotDividerHandleSize)
                    .clip(RoundedCornerShape(radii.chip))
                    .background(colors.signal, RoundedCornerShape(radii.chip))
                    .testTag("ss_compare_divider_handle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "Drag to compare screenshots",
                    tint = colors.onSignal,
                    modifier = Modifier.size(sizes.iconSm)
                )
            }
        }

        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "Drag divider left or right to inspect differences",
            style = typography.label,
            color = colors.muted
        )
    }
}

private fun albumIcon(album: ScreenshotAlbum): ImageVector = when (album) {
    ScreenshotAlbum.CHAT -> Icons.Rounded.ChatBubble
    ScreenshotAlbum.SOCIAL -> Icons.Rounded.Public
    ScreenshotAlbum.GAMES -> Icons.Rounded.SportsEsports
    ScreenshotAlbum.BANKING -> Icons.Rounded.AccountBalance
    ScreenshotAlbum.OTHER -> Icons.Rounded.ImageSearch
}
