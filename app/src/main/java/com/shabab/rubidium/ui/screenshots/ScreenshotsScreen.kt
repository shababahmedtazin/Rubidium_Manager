package com.shabab.rubidium.ui.screenshots

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenshotFilter
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ActionCapsule
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkGridScaffold
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.OverlayActionCapsule
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenshotsScreen(
    viewModel: ScreenshotsViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (message: String, actionLabel: String, onAction: () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val accent = colors.cleanHue
    val context = LocalContext.current

    // W8.5 — the system's confirmation dialog for trash / move / organize
    // when the app lacks all-files access. The ViewModel remembers which
    // request the open dialog is for; its result advances that operation.
    val systemConfirmLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onSystemConfirmationResult(result.resultCode == Activity.RESULT_OK)
    }

    val isSelectionMode = uiState.selectedIds.isNotEmpty()
    // Plain map, NOT snapshot state (2026-12-07): written from
    // onGloballyPositioned during the layout pass (ScreenshotGridTile)
    // and read only by the drag-select gesture. A SnapshotStateMap
    // write during layout schedules a recomposition of this screen on
    // every layout pass of every tile — remeasure churn that feeds
    // both the jitter and the lazy-placement race.
    val itemBounds = remember { mutableMapOf<String, Rect>() }

    val hasOverlayOpen = uiState.showOrganizeSheet ||
        uiState.showMoveSheet ||
        uiState.showInfoSheet ||
        uiState.showDeleteConfirm ||
        uiState.pendingSingleDelete != null

    BackHandler(enabled = (hasOverlayOpen || isSelectionMode) && uiState.viewerState == null) {
        when {
            uiState.pendingSingleDelete != null -> viewModel.dismissSingleDeleteConfirm()
            uiState.showDeleteConfirm -> viewModel.setShowDeleteConfirm(false)
            uiState.showMoveSheet -> viewModel.setShowMoveSheet(false)
            uiState.showOrganizeSheet -> viewModel.setShowOrganizeSheet(false)
            uiState.showInfoSheet -> viewModel.setShowInfoSheet(false)
            isSelectionMode -> viewModel.clearSelection()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ScreenshotEvent.ShowMessage -> onShowSnackbar(event.message)
                is ScreenshotEvent.ShowUndo -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.undoDelete(event.token) }
                // W8.5 — organize moved shots; the action undoes it.
                is ScreenshotEvent.ShowOrganizeUndo -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.undoLastOrganize() }
                // W8.5 — launch the system's confirmation dialog for the
                // pending trash / move / organize request.
                is ScreenshotEvent.RequestSystemConfirmation -> {
                    runCatching {
                        systemConfirmLauncher.launch(
                            IntentSenderRequest.Builder(event.request.intentSender).build()
                        )
                    }.onFailure {
                        onShowSnackbar("Could not open the system confirmation")
                    }
                }
                // W8.5 — share the real screenshot files via the chooser.
                is ScreenshotEvent.ShareScreenshots -> {
                    runCatching {
                        val intent = if (event.uris.size == 1) {
                            Intent(Intent.ACTION_SEND).apply {
                                type = "image/*"
                                putExtra(Intent.EXTRA_STREAM, event.uris.first())
                            }
                        } else {
                            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                type = "image/*"
                                putParcelableArrayListExtra(
                                    Intent.EXTRA_STREAM,
                                    ArrayList(event.uris)
                                )
                            }
                        }.apply {
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val title = if (event.fileNames.size == 1) {
                            "Share ${event.fileNames.first()}"
                        } else {
                            "Share ${event.fileNames.size} screenshots"
                        }
                        context.startActivity(Intent.createChooser(intent, title))
                    }.onFailure {
                        onShowSnackbar("Could not share screenshots")
                    }
                }
            }
        }
    }

    val filterOptions = remember {
        ScreenshotFilter.entries.map { it to it.label }
    }

    InkGridScaffold(
        title = if (isSelectionMode) "${uiState.selectedIds.size} selected" else "Screenshots",
        columns = GridCells.Fixed(3),
        overline = if (isSelectionMode) {
            "${Formatters.formatBytes(uiState.selectedBytes)} · drag to select more"
        } else {
            "${uiState.duplicateCount} duplicates · ${Formatters.formatBytes(uiState.totalSizeBytes)}"
        },
        plateHue = accent,
        collapseOnScroll = !isSelectionMode,
        includeDockClearance = false,
        verticalSpacing = spacing.sm,
        horizontalSpacing = spacing.sm,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "ss_back_btn",
                onClick = {
                    if (isSelectionMode) viewModel.clearSelection() else onBack()
                }
            )
        },
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Info,
                shape = RubidiumShape.GEM,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "How detected",
                testTag = "ss_how_detected_btn",
                onClick = { viewModel.setShowInfoSheet(true) }
            )
        },
        plateContent = {
            val fg = LocalContentColor.current
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Numeral(
                    value = uiState.filteredItems.size.toFloat(),
                    unit = if (uiState.selectedAlbumFilter != null) {
                        uiState.selectedAlbumFilter!!.label
                    } else {
                        "captures"
                    },
                    size = NumeralSize.DISPLAY_72,
                    color = fg
                )
                Segmented(
                    options = filterOptions,
                    selected = uiState.selectedFilter,
                    onSelect = viewModel::selectFilter,
                    testTagPrefix = "ss_filter"
                )
            }
        },
        modifier = modifier.toolSharedBounds("tool_screenshots")
    ) {
        item(
            key = "ss_action_strip",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Keep best in each group",
                    testTag = "ss_keep_best_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.AutoFixHigh,
                    onClick = viewModel::keepBestInEachGroup,
                    modifier = Modifier.weight(1f)
                )
                Chip(
                    label = uiState.selectedAlbumFilter?.label ?: "Albums",
                    selected = uiState.selectedAlbumFilter != null,
                    leadingDotColor = accent,
                    testTag = "ss_albums_pill",
                    onClick = {
                        if (uiState.selectedAlbumFilter != null) {
                            viewModel.selectAlbumFilter(null)
                        } else {
                            viewModel.setShowOrganizeSheet(true)
                        }
                    }
                )
            }
        }

        if (uiState.screenshotsState !is ResourceState.Success) {
            item(
                key = "ss_state",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                StateContainer(
                    state = uiState.screenshotsState,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else if (uiState.gridEntries.isEmpty()) {
            item(
                key = "ss_empty",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                val isFiltered = uiState.selectedFilter != ScreenshotFilter.ALL ||
                    uiState.selectedAlbumFilter != null
                EmptyState(
                    title = "No screenshots to clean",
                    subtitle = if (isFiltered) {
                        "Nothing matches this filter. Reset filters or inspect all albums."
                    } else {
                        "Your screenshot vault is spotless."
                    },
                    accentColor = accent,
                    actionLabel = if (isFiltered) "Show all screenshots" else "Restore sample screenshots",
                    onAction = {
                        if (isFiltered) viewModel.resetFilters()
                        else viewModel.restoreSamples()
                    }
                )
            }
        } else {
            // No Modifier.animateItem() on these tiles — deliberate
            // (2026-12-07). Expanding/collapsing a duplicate pile
            // inserts/removes items while the placement animation is
            // in flight; on foundation 1.7.0 that raced the lookahead
            // pass and crashed the app twice ("place is called on a
            // deactivated node" / "Placement happened before
            // lookahead", LazyListMeasuredItem.kt:247). Keys stay
            // stable (it.stableKey), so identity and scroll position
            // are still correct without the animation.
            val entries = uiState.gridEntries
            items(
                items = entries,
                key = { it.stableKey },
                // Fluidity (2026-12-07): the grid mixes two item types
                // (duplicate piles and singles). Without contentType a
                // change to one type recomposes both; the type tag lets
                // the lazy layout reuse compositions per type.
                contentType = { if (it is ScreenshotGridEntry.DuplicatePile) "pile" else "single" }
            ) { entry ->
                when (entry) {
                    is ScreenshotGridEntry.DuplicatePile -> {
                        DuplicatePileGridTile(
                            pile = entry,
                            modifier = Modifier,
                            onTap = {
                                triggerHaptic(false)
                                viewModel.toggleStackExpanded(entry.groupId)
                            },
                            onLongPress = {
                                triggerHaptic(true)
                                entry.items.drop(1).forEach { extra ->
                                    viewModel.ensureSelected(extra.id)
                                }
                                if (entry.items.size == 1) {
                                    viewModel.ensureSelected(entry.leadItem.id)
                                }
                            }
                        )
                    }
                    is ScreenshotGridEntry.Single -> {
                        val item = entry.leadItem
                        val selected = item.id in uiState.selectedIds
                        ScreenshotGridTile(
                            item = item,
                            selected = selected,
                            isSelectionMode = isSelectionMode,
                            isPartOfExpandedStack = entry.stackGroupId != null,
                            modifier = Modifier,
                            onBoundsChanged = { rect -> itemBounds[item.id] = rect },
                            onTap = {
                                triggerHaptic(false)
                                if (isSelectionMode) viewModel.toggleSelection(item.id)
                                else viewModel.openViewer(item)
                            },
                            onLongPress = {
                                triggerHaptic(true)
                                viewModel.ensureSelected(item.id)
                            },
                            onCollapseStack = {
                                triggerHaptic(false)
                                entry.stackGroupId?.let(viewModel::toggleStackExpanded)
                            },
                            onDragSelectAtRoot = { rootPos ->
                                itemBounds.entries.firstOrNull { (_, rect) -> rect.contains(rootPos) }?.key?.let { hitId ->
                                    if (hitId !in uiState.selectedIds) {
                                        triggerHaptic(false)
                                        viewModel.ensureSelected(hitId)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    OverlayActionCapsule(
        visible = isSelectionMode &&
            uiState.viewerState == null &&
            !uiState.showDeleteConfirm &&
            uiState.pendingSingleDelete == null
    ) {
        ActionCapsule(
            radius = radii.panel,
            contentPadding = spacing.md
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${uiState.selectedIds.size} selected · ${Formatters.formatBytes(uiState.selectedBytes)}",
                    style = typography.label,
                    color = colors.onDock
                )
                InkButton(
                    text = "Clear",
                    testTag = "ss_selection_clear_pill",
                    variant = InkButtonVariant.TEXT,
                    hue = colors.onDock,
                    compact = true,
                    onClick = viewModel::clearSelection
                )
            }
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                InkButton(
                    text = "Delete",
                    testTag = "ss_action_delete_btn",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.Rounded.DeleteOutline,
                    hue = colors.danger,
                    onClick = { viewModel.setShowDeleteConfirm(true) },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Share",
                    testTag = "ss_action_share_btn",
                    variant = InkButtonVariant.ICON,
                    icon = Icons.Rounded.Share,
                    hue = colors.filesHue,
                    contentDescription = "Share selected",
                    onClick = viewModel::shareSelected
                )
                InkButton(
                    text = "Move",
                    testTag = "ss_action_move_btn",
                    variant = InkButtonVariant.ICON,
                    icon = Icons.Rounded.DriveFileMove,
                    hue = colors.appsHue,
                    contentDescription = "Move selected",
                    onClick = { viewModel.setShowMoveSheet(true) }
                )
                InkButton(
                    text = "Organize",
                    testTag = "ss_action_organize_btn",
                    variant = InkButtonVariant.ICON,
                    icon = Icons.Rounded.FolderCopy,
                    hue = accent,
                    contentDescription = "Organize albums",
                    onClick = { viewModel.setShowOrganizeSheet(true) }
                )
            }
        }
    }

    // Overlays & Sheets
    uiState.viewerState?.let { viewer ->
        ScreenshotViewerOverlay(
            viewerState = viewer,
            allItems = uiState.allItems,
            onClose = viewModel::closeViewer,
            onDelete = viewModel::requestSingleDeleteFromViewer,
            onShare = viewModel::shareSingle,
            onOpenMove = { item ->
                viewModel.ensureSelected(item.id)
                viewModel.closeViewer()
                viewModel.setShowMoveSheet(true)
            }
        )
    }

    if (uiState.showOrganizeSheet) {
        OrganizeAlbumsSheet(
            summaries = uiState.albumSummaries,
            hasSelection = isSelectionMode,
            onFilterAlbum = viewModel::selectAlbumFilter,
            onMoveSelectedToAlbum = viewModel::moveSelectedToAlbum,
            onAutoOrganizeAll = viewModel::autoOrganizeAll,
            onDismiss = { viewModel.setShowOrganizeSheet(false) }
        )
    }

    if (uiState.showMoveSheet) {
        MoveAlbumSheet(
            selectedCount = uiState.selectedIds.size,
            onSelectAlbum = viewModel::moveSelectedToAlbum,
            onDismiss = { viewModel.setShowMoveSheet(false) }
        )
    }

    if (uiState.showInfoSheet) {
        HowDetectedInfoSheet(
            onDismiss = { viewModel.setShowInfoSheet(false) }
        )
    }

    if (uiState.showDeleteConfirm) {
        val selectedNames = remember(uiState.allItems, uiState.selectedIds) {
            uiState.allItems.filter { it.id in uiState.selectedIds }.map { it.title }
        }
        ScreenshotDeleteConfirmSheet(
            count = uiState.selectedIds.size,
            bytes = uiState.selectedBytes,
            itemNames = selectedNames,
            onConfirm = viewModel::confirmDeleteSelected,
            onDismiss = { viewModel.setShowDeleteConfirm(false) }
        )
    }

    uiState.pendingSingleDelete?.let { single ->
        ScreenshotDeleteConfirmSheet(
            count = 1,
            bytes = single.sizeBytes,
            itemNames = listOf(single.title),
            onConfirm = viewModel::confirmSingleDeleteFromViewer,
            onDismiss = viewModel::dismissSingleDeleteConfirm
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DuplicatePileGridTile(
    pile: ScreenshotGridEntry.DuplicatePile,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val density = LocalDensity.current
    val peekPx = with(density) { sizes.screenshotStackPeek.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .padding(end = sizes.screenshotStackPeek * 0.5f, bottom = sizes.screenshotStackPeek)
            .testTag("ss_pile_${pile.groupId}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = peekPx * 0.5f
                    translationY = peekPx
                }
                .clip(RoundedCornerShape(radii.thumbnail))
                .background(colors.filesHue, RoundedCornerShape(radii.thumbnail))
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(radii.thumbnail))
                .background(colors.surface, RoundedCornerShape(radii.thumbnail))
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(),
                    onClick = onTap,
                    onLongClick = onLongPress
                )
        ) {
            ScreenshotThumbnail(
                item = pile.leadItem,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = radii.thumbnail
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(spacing.xs)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(colors.filesHue, RoundedCornerShape(radii.badge))
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    tint = colors.onHue(colors.filesHue),
                    modifier = Modifier.size(sizes.iconSm * 0.7f)
                )
                Spacer(Modifier.width(spacing.xs))
                Text(
                    text = "${pile.items.size}×",
                    style = typography.label,
                    color = colors.onHue(colors.filesHue)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(spacing.xs)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(colors.plate, RoundedCornerShape(radii.badge))
                    .padding(horizontal = spacing.sm, vertical = spacing.xs)
            ) {
                Text(
                    text = "Fan out",
                    style = typography.label,
                    color = colors.onPlate
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScreenshotGridTile(
    item: ScreenshotItem,
    selected: Boolean,
    isSelectionMode: Boolean,
    isPartOfExpandedStack: Boolean,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Rect) -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onCollapseStack: () -> Unit,
    onDragSelectAtRoot: (Offset) -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.cleanHue

    // Plain remembered holder, NOT snapshot state: written from
    // onGloballyPositioned during the layout pass and read only by
    // the drag gesture (see the itemBounds note above). Anonymous
    // object holder, same pattern as FileBrowserScreen's coordsRef —
    // androidx.compose.runtime.Ref does not exist, which is what the
    // previous version wrongly imported.
    val myTopLeft = remember { object { var value: Offset? = null } }
    val badgeText = when {
        item.duplicateGroupId != null -> "Dup"
        item.similarGroupId != null -> "Similar"
        item.isJunk -> "Junk"
        item.isOld -> "Old"
        else -> null
    }
    val badgeBg = when {
        item.duplicateGroupId != null -> colors.filesHue
        item.similarGroupId != null -> colors.appsHue
        item.isJunk -> colors.hardwareHue
        item.isOld -> colors.plate
        else -> accent
    }
    val badgeFg = if (badgeBg == colors.plate) colors.onPlate else colors.onHue(badgeBg)

    val dragMod = if (isSelectionMode) {
        Modifier.pointerInput(item.id, isSelectionMode) {
            detectDragGestures { change, _ ->
                change.consume()
                onDragSelectAtRoot((myTopLeft.value ?: Offset.Zero) + change.position)
            }
        }
    } else Modifier

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(item.aspectRatio.coerceIn(0.55f, 0.85f))
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                myTopLeft.value = bounds.topLeft
                onBoundsChanged(bounds)
            }
            .clip(RoundedCornerShape(radii.thumbnail))
            .background(colors.surface, RoundedCornerShape(radii.thumbnail))
            .then(dragMod)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onTap,
                onLongClick = onLongPress
            )
            .testTag("ss_tile_${item.id}")
    ) {
        ScreenshotThumbnail(
            item = item,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = radii.thumbnail
        )

        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(accent.copy(alpha = 0.28f))
            )
        }

        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(spacing.xs)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(badgeBg, RoundedCornerShape(radii.badge))
                    .padding(horizontal = spacing.sm, vertical = spacing.xs)
            ) {
                Text(
                    text = badgeText,
                    style = typography.label,
                    color = badgeFg
                )
            }
        }

        if (isPartOfExpandedStack && !isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .minimumInteractiveComponentSize()
                    .padding(spacing.xs)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(colors.plate, RoundedCornerShape(radii.badge))
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        onClick = onCollapseStack
                    )
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Collapse stack",
                    tint = colors.onPlate,
                    modifier = Modifier.size(sizes.iconSm * 0.7f)
                )
            }
        }

        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(spacing.xs)
                    .size(sizes.iconSize)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(accent, RoundedCornerShape(radii.badge)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = colors.onHue(accent),
                    modifier = Modifier.size(sizes.iconSm)
                )
            }
        }
    }
}
