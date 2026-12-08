package com.shabab.rubidium.ui.files

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.BrowserFilterMode
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.NeedsAccessRow
import com.shabab.rubidium.ui.design.components.OverlayActionCapsule
import com.shabab.rubidium.ui.design.components.ProvideStandaloneOverlayCapsuleHost
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileBrowserScreen(
    viewModel: FilesViewModel,
    onBack: () -> Unit,
    onSelectionModeChanged: (Boolean) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (message: String, actionLabel: String, onAction: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    hasAllFilesAccess: Boolean = true,
    onRequestAllFilesPermission: (() -> Unit)? = null,
    /** W8.2 — navigates to the W7.7 APK inspector with the tapped APK's path. */
    onOpenApkInspector: ((String) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // W8.1 — the index meta is the truth about the permission: once the
    // user grants all-files access in Settings and returns, the param
    // (re-read on recomposition) flips true while the meta still says
    // limited, so the index rebuilds once to pick up the full walk.
    val indexLimited = uiState.indexMeta?.limited
    val effectiveHasAllFilesAccess = if (indexLimited != null) !indexLimited else hasAllFilesAccess
    LaunchedEffect(hasAllFilesAccess, indexLimited) {
        if (hasAllFilesAccess && indexLimited == true) {
            viewModel.retry()
        }
    }
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val accent = colors.filesHue

    val isSelecting = effectiveHasAllFilesAccess && uiState.selectedIds.isNotEmpty()
    LaunchedEffect(isSelecting) {
        onSelectionModeChanged(isSelecting)
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionModeChanged(false) }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FilesEvent.ShowMessage -> onShowSnackbar(event.message)
                is FilesEvent.ShowUndoTrash -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.undoDelete(event.undoToken) }
                is FilesEvent.ShareFiles -> shareFiles(context, event.nodes, onShowSnackbar)
                is FilesEvent.OpenWith -> openWith(context, event.node, onShowSnackbar)
                is FilesEvent.OpenApkInspector -> {
                    if (onOpenApkInspector != null) {
                        onOpenApkInspector(event.path)
                    } else {
                        onShowSnackbar("APK inspector is not available here")
                    }
                }
            }
        }
    }

    val allNodes = (uiState.nodesState as? ResourceState.Success)?.data ?: emptyList()
    val visibleItems = remember(
        allNodes,
        uiState.currentFolderId,
        uiState.browserMode,
        uiState.selectedVolume,
        uiState.searchQuery,
        uiState.sortField,
        uiState.sortDirection
    ) {
        FilesViewModel.filterAndSortNodes(allNodes, uiState)
    }
    val breadcrumbs = remember(allNodes, uiState.currentFolderId) {
        FilesViewModel.breadcrumbsFor(allNodes, uiState.currentFolderId)
    }
    val siblingImages = remember(visibleItems) {
        visibleItems.filter { it.type == FileType.IMAGE }
    }
    // Folder child counts, computed once per node list (2026-12-07):
    // the grid/list rows used to run allNodes.count { ... } per folder
    // row per recomposition — O(allNodes) per visible folder.
    val childCounts = remember(allNodes) {
        allNodes.groupingBy { it.parentId }.eachCount()
    }
    // Grid rows, chunked once per visible list (2026-12-07): chunked(2)
    // used to allocate a fresh list-of-lists on every recomposition.
    // The row key stays membership-based (joinToString of the node
    // ids): a first-id-only key would misidentify rows when an item
    // is inserted above them and shift every row below it.
    val chunkedRows = remember(visibleItems) { visibleItems.chunked(2) }
    // Plain map, NOT snapshot state (2026-12-07): written from
    // onGloballyPositioned during the layout pass and read only by
    // the drag-select gesture — same reason as ScreenshotsScreen's
    // itemBounds (snapshot writes during layout schedule a
    // recomposition on every layout pass of every tile).
    val itemBounds = remember { mutableMapOf<String, Rect>() }

    val hasOverlayOpen = uiState.readerTarget != null ||
        uiState.pasteProgress != null ||
        uiState.detailsNode != null ||
        uiState.renameTarget != null ||
        uiState.showCompressDialog ||
        uiState.showNewFolderDialog ||
        uiState.showDeleteConfirm ||
        uiState.showMoreSheet ||
        uiState.showSortSheet

    BackHandler(
        enabled = hasOverlayOpen ||
            isSelecting ||
            (effectiveHasAllFilesAccess && uiState.browserMode == BrowserFilterMode.DIRECTORY && breadcrumbs.size > 1)
    ) {
        when {
            uiState.readerTarget != null -> viewModel.closeReader()
            uiState.pasteProgress != null -> viewModel.cancelPaste()
            uiState.detailsNode != null -> viewModel.closeDetails()
            uiState.renameTarget != null -> viewModel.cancelRename()
            uiState.showCompressDialog -> viewModel.setShowCompressDialog(false)
            uiState.showNewFolderDialog -> viewModel.setShowNewFolderDialog(false)
            uiState.showDeleteConfirm -> viewModel.setShowDeleteConfirm(false)
            uiState.showMoreSheet -> viewModel.setShowMoreSheet(false)
            uiState.showSortSheet -> viewModel.setShowSortSheet(false)
            isSelecting -> viewModel.clearSelection()
            uiState.browserMode == BrowserFilterMode.DIRECTORY && breadcrumbs.size > 1 -> {
                viewModel.jumpToBreadcrumb(breadcrumbs[breadcrumbs.size - 2].id)
            }
        }
    }

    val headerTitle = if (!effectiveHasAllFilesAccess) {
        "File Browser"
    } else when (uiState.browserMode) {
        BrowserFilterMode.DIRECTORY -> breadcrumbs.lastOrNull()?.name ?: uiState.selectedVolume.label
        else -> uiState.browserMode.label
    }
    val headerOverline = if (!effectiveHasAllFilesAccess) {
        "Permission required"
    } else {
        "${visibleItems.size} items · ${uiState.sortField.label} ${uiState.sortDirection.label}"
    }
    val handleBack = {
        if (isSelecting) {
            viewModel.clearSelection()
        } else if (effectiveHasAllFilesAccess && uiState.browserMode == BrowserFilterMode.DIRECTORY && breadcrumbs.size > 1) {
            viewModel.jumpToBreadcrumb(breadcrumbs[breadcrumbs.size - 2].id)
        } else {
            onBack()
        }
    }

    val headerLeading: @Composable () -> Unit = {
        ShapeTile(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            shape = RubidiumShape.PILL,
            hue = colors.plate,
            size = sizes.shapeTileSmall,
            contentDescription = "Back",
            testTag = "browser_back_btn",
            onClick = handleBack
        )
    }
    val headerTrailing: (@Composable () -> Unit)? = if (effectiveHasAllFilesAccess && uiState.browserMode == BrowserFilterMode.DIRECTORY) {
        {
            ShapeTile(
                icon = Icons.Rounded.CreateNewFolder,
                shape = RubidiumShape.PENTAGON,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "New folder",
                testTag = "browser_new_folder_btn",
                onClick = { viewModel.setShowNewFolderDialog(true) }
            )
        }
    } else {
        null
    }

    val stickyBreadcrumbs: (@Composable () -> Unit)? = if (effectiveHasAllFilesAccess) {
        {
            val breadcrumbScroll = rememberScrollState()
            LaunchedEffect(breadcrumbs.size, uiState.browserMode) {
                breadcrumbScroll.animateScrollTo(breadcrumbScroll.maxValue)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(breadcrumbScroll)
                    .testTag("browser_sticky_breadcrumbs"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.browserMode == BrowserFilterMode.DIRECTORY) {
                    breadcrumbs.forEachIndexed { index, folder ->
                        val isLast = index == breadcrumbs.lastIndex
                        Box(
                            modifier = Modifier
                                .heightIn(min = sizes.minTouchTarget)
                                .clip(RoundedCornerShape(radii.chip))
                                .inkPressable(
                                    testTag = "breadcrumb_${folder.id}",
                                    role = Role.Button,
                                    onClick = { viewModel.jumpToBreadcrumb(folder.id) }
                                )
                                .padding(horizontal = spacing.xs),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = folder.name,
                                style = if (isLast) typography.panelTitle else typography.body,
                                color = if (isLast) colors.ink else colors.muted,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (!isLast) {
                            Text(
                                text = "/",
                                style = typography.body,
                                color = colors.muted,
                                modifier = Modifier.padding(horizontal = spacing.xs)
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .heightIn(min = sizes.minTouchTarget)
                            .clip(RoundedCornerShape(radii.chip))
                            .inkPressable(
                                testTag = "breadcrumb_root_jump",
                                role = Role.Button,
                                onClick = {
                                    viewModel.prepareBrowser(
                                        BrowserFilterMode.DIRECTORY,
                                        FilesViewModel.rootIdFor(uiState.selectedVolume)
                                    )
                                }
                            )
                            .padding(horizontal = spacing.xs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = uiState.selectedVolume.label,
                            style = typography.body,
                            color = colors.muted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = "/",
                        style = typography.body,
                        color = colors.muted,
                        modifier = Modifier.padding(horizontal = spacing.xs)
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = sizes.minTouchTarget)
                            .clip(RoundedCornerShape(radii.chip))
                            .inkPressable(
                                testTag = "breadcrumb_mode_active",
                                role = Role.Button,
                                onClick = { viewModel.setShowSortSheet(true) }
                            )
                            .padding(horizontal = spacing.xs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = uiState.browserMode.label,
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    } else {
        null
    }

    ProvideStandaloneOverlayCapsuleHost {
        InkLazyScaffold(
            title = headerTitle,
            overline = headerOverline,
            plateHue = accent,
            collapseOnScroll = true,
            titleTestTag = "browser_title",
            includeDockClearance = false,
            verticalSpacing = if (uiState.isGridMode) spacing.gap else spacing.sm,
            leadingAction = headerLeading,
            headerAction = headerTrailing,
            stickySubHeader = stickyBreadcrumbs,
            modifier = modifier
        ) {
            if (!effectiveHasAllFilesAccess) {
                item(key = "browser_permission_needed") {
                    NeedsAccessRow(
                        permissionTitle = "All files access",
                        reason = "Allow Rubidium to browse, copy, move, and organize folders, APKs, and archives across internal and SD storage.",
                        worksWithoutIt = "Recent indexed files remain viewable below in read-only mode.",
                        icon = Icons.Rounded.FolderOpen,
                        shape = RubidiumShape.CLOVER_4,
                        accentColor = accent,
                        grantLabel = "Grant",
                        testTag = "browser_permission_needed",
                        grantTestTag = "browser_grant_permission_btn",
                        onGrant = {
                            if (onRequestAllFilesPermission != null) {
                                onRequestAllFilesPermission()
                            } else {
                                onShowSnackbar("Open Settings > Permissions to grant All Files access")
                            }
                        }
                    )
                }
                val limitedFiles = FilesViewModel.recentFiles(allNodes, limit = 8)
                item(key = "browser_limited_header") {
                    SectionHeader(
                        title = "Limited · Recent index",
                        actionLabel = "Read-only",
                        actionColor = colors.muted
                    )
                }
                if (limitedFiles.isEmpty()) {
                    item(key = "browser_limited_state") {
                        StateContainer(
                            state = uiState.nodesState,
                            onRetry = viewModel::retry,
                            accentColor = accent,
                            content = {}
                        )
                    }
                } else {
                    items(
                        items = limitedFiles,
                        key = { "limited_${it.id}" }
                    ) { node ->
                        BrowserListRow(
                            node = node,
                            childCount = 0,
                            selected = false,
                            isSelectionMode = false,
                            onBoundsChanged = {},
                            onTap = { viewModel.openFile(node, limitedFiles.filter { it.type == FileType.IMAGE }) },
                            onLongPress = { onShowSnackbar("Grant All files access to manage files") },
                            onDragSelectAtRoot = {}
                        )
                    }
                }
            } else {
                item(key = "browser_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        RubidiumSearchBar(
                            query = uiState.searchQuery,
                            onQueryChange = viewModel::updateSearch,
                            placeholder = stringResource(R.string.browser_search_hint),
                            inputTestTag = "browser_search_input",
                            clearTestTag = "browser_search_clear",
                            accentColor = accent,
                            containerColor = colors.well,
                            recents = uiState.recentSearches,
                            suggestions = listOf("IMG", "pdf", "apk", "zip"),
                            onSubmitSearch = viewModel::recordSearchQuery
                        )

                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("browser_sort_view_row"),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Chip(
                                label = "Sort: ${uiState.sortField.label} ${uiState.sortDirection.label}",
                                selected = uiState.showSortSheet,
                                testTag = "browser_sort_btn",
                                leadingDotColor = accent,
                                onClick = { viewModel.setShowSortSheet(true) },
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .heightIn(min = sizes.minTouchTarget)
                            )
                            Chip(
                                label = if (uiState.isGridMode) "View: Grid" else "View: List",
                                selected = uiState.isGridMode,
                                testTag = "browser_view_toggle_btn",
                                leadingDotColor = colors.appsHue,
                                onClick = viewModel::toggleGridMode,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .heightIn(min = sizes.minTouchTarget)
                            )
                        }
                    }
                }

                if (uiState.nodesState !is ResourceState.Success) {
                    item(key = "browser_state") {
                        StateContainer(
                            state = uiState.nodesState,
                            onRetry = viewModel::retry,
                            accentColor = accent,
                            content = {}
                        )
                    }
                } else if (visibleItems.isEmpty()) {
                    item(key = "browser_empty") {
                        EmptyState(
                            kind = if (uiState.searchQuery.isNotEmpty()) {
                                EmptyStateKind.NO_RESULTS
                            } else {
                                EmptyStateKind.NO_FILES
                            },
                            title = stringResource(R.string.browser_empty_title),
                            guidance = stringResource(R.string.browser_empty_subtitle),
                            accentColor = accent,
                            buttonLabel = when {
                                uiState.searchQuery.isNotEmpty() -> "Clear Search"
                                uiState.browserMode == BrowserFilterMode.DIRECTORY -> "Create Folder"
                                else -> null
                            },
                            buttonTestTag = if (uiState.searchQuery.isNotEmpty()) {
                                "browser_empty_clear_btn"
                            } else {
                                "browser_empty_new_folder_btn"
                            },
                            onButtonClick = when {
                                uiState.searchQuery.isNotEmpty() -> { { viewModel.updateSearch("") } }
                                uiState.browserMode == BrowserFilterMode.DIRECTORY -> {
                                    { viewModel.setShowNewFolderDialog(true) }
                                }
                                else -> null
                            }
                        )
                    }
                } else if (uiState.isGridMode) {
                    items(
                        items = chunkedRows,
                        key = { row -> row.joinToString("_") { "grid_${it.id}" } }
                    ) { rowNodes ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            rowNodes.forEach { node ->
                                val selected = node.id in uiState.selectedIds
                                val childCount = if (node.type == FileType.FOLDER) {
                                    childCounts[node.id] ?: 0
                                } else 0
                                BrowserGridCard(
                                    node = node,
                                    childCount = childCount,
                                    selected = selected,
                                    isSelectionMode = isSelecting,
                                    onBoundsChanged = { bounds -> itemBounds[node.id] = bounds },
                                    onTap = {
                                        if (isSelecting) viewModel.toggleSelection(node.id)
                                        else viewModel.openFile(node, siblingImages)
                                    },
                                    onLongPress = {
                                        triggerHaptic(true)
                                        viewModel.ensureSelected(node.id)
                                    },
                                    onDragSelectAtRoot = { rootPos ->
                                        itemBounds.entries.firstOrNull { (_, rect) -> rect.contains(rootPos) }?.key?.let { hitId ->
                                            if (hitId !in uiState.selectedIds) {
                                                triggerHaptic(false)
                                                viewModel.ensureSelected(hitId)
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            if (rowNodes.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(
                        items = visibleItems,
                        key = { it.id },
                        // Fluidity (2026-12-07): folder rows and file
                        // rows are different compositions; the type tag
                        // keeps their reuse pools separate.
                        contentType = { it.type }
                    ) { node ->
                        val selected = node.id in uiState.selectedIds
                        val childCount = if (node.type == FileType.FOLDER) {
                            childCounts[node.id] ?: 0
                        } else 0
                        BrowserListRow(
                            node = node,
                            childCount = childCount,
                            selected = selected,
                            isSelectionMode = isSelecting,
                            onBoundsChanged = { bounds -> itemBounds[node.id] = bounds },
                            onTap = {
                                if (isSelecting) viewModel.toggleSelection(node.id)
                                else viewModel.openFile(node, siblingImages)
                            },
                            onLongPress = {
                                triggerHaptic(true)
                                viewModel.ensureSelected(node.id)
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

        val showClipboardCapsule = effectiveHasAllFilesAccess && uiState.clipboard != null && !isSelecting
        OverlayActionCapsule(visible = isSelecting || showClipboardCapsule) {
            if (isSelecting) {
                val selectedBytes = remember(allNodes, uiState.selectedIds) {
                    allNodes.filter { it.id in uiState.selectedIds }.sumOf { it.sizeBytes }
                }
                val visibleIds = remember(visibleItems) { visibleItems.map { it.id } }
                val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in uiState.selectedIds }

                BrowserSelectionActionCapsule(
                    selectedCount = uiState.selectedIds.size,
                    selectedSizeBytes = selectedBytes,
                    allSelected = allSelected,
                    onSelectAll = { viewModel.selectAll(visibleIds) },
                    onClear = viewModel::clearSelection,
                    onCut = { viewModel.cutSelected(allNodes) },
                    onCopy = { viewModel.copySelected(allNodes) },
                    onDelete = { viewModel.setShowDeleteConfirm(true) },
                    onShare = { viewModel.shareSelected(allNodes) },
                    onMore = { viewModel.setShowMoreSheet(true) }
                )
            } else {
                uiState.clipboard?.let { clip ->
                    ClipboardTrayPill(
                        clipboard = clip,
                        onPasteHere = viewModel::pasteClipboardHere,
                        onCancel = viewModel::cancelClipboard
                    )
                }
            }
        }
    }

    if (uiState.showSortSheet) {
        BrowserSortSheet(
            currentField = uiState.sortField,
            currentDirection = uiState.sortDirection,
            onSelectSort = viewModel::setSort,
            onDismiss = { viewModel.setShowSortSheet(false) }
        )
    }

    if (uiState.showMoreSheet) {
        val selectedNodes = allNodes.filter { it.id in uiState.selectedIds }
        val singleNode = selectedNodes.singleOrNull()
        BrowserMoreActionsSheet(
            selectedCount = uiState.selectedIds.size,
            onRename = { singleNode?.let { viewModel.startRename(it) } },
            onDetails = { singleNode?.let { viewModel.openDetails(it) } },
            onCompress = { viewModel.setShowCompressDialog(true) },
            onDismiss = { viewModel.setShowMoreSheet(false) }
        )
    }

    uiState.detailsNode?.let { node ->
        val folderStats = if (node.type == FileType.FOLDER) {
            FilesViewModel.folderSubtreeCountAndSize(allNodes, node.id)
        } else {
            null
        }
        FileDetailsSheet(
            node = node,
            folderStats = folderStats,
            onDismiss = viewModel::closeDetails
        )
    }

    uiState.renameTarget?.let { target ->
        FileNamePromptDialog(
            title = "Rename Item",
            subtitle = target.path,
            initialValue = target.name,
            confirmLabel = "Rename",
            onConfirm = { newName -> viewModel.commitRename(target.id, newName) },
            onDismiss = viewModel::cancelRename
        )
    }

    if (uiState.showNewFolderDialog) {
        FileNamePromptDialog(
            title = "Create Folder",
            subtitle = "New directory",
            initialValue = "New Folder",
            confirmLabel = "Create",
            onConfirm = viewModel::commitNewFolder,
            onDismiss = { viewModel.setShowNewFolderDialog(false) }
        )
    }

    if (uiState.showCompressDialog) {
        FileNamePromptDialog(
            title = "Compress Selection",
            subtitle = "ZIP archive",
            initialValue = "rubidium_bundle.zip",
            confirmLabel = "Compress",
            onConfirm = viewModel::commitCompress,
            onDismiss = { viewModel.setShowCompressDialog(false) }
        )
    }

    if (uiState.showDeleteConfirm) {
        val selectedNodes = allNodes.filter { it.id in uiState.selectedIds }
        val count = selectedNodes.size
        val totalBytes = selectedNodes.sumOf { it.sizeBytes }
        val namedSummary = if (count <= 1) {
            selectedNodes.firstOrNull()?.name ?: "$count item"
        } else {
            val head = selectedNodes.take(3).joinToString(", ") { it.name }
            if (count > 3) "$head and ${count - 3} more" else head
        }
        Dialog(
            title = if (count <= 1) "Move \"$namedSummary\" to trash?" else "Move $count items to trash?",
            message = "This will move $namedSummary (Estimated ${Formatters.formatBytes(totalBytes)}) to 30-day trash. You can undo within 8 seconds.",
            confirmLabel = "Move to trash",
            onConfirm = { viewModel.confirmDeleteSelected(allNodes) },
            onDismiss = { viewModel.setShowDeleteConfirm(false) },
            accentColor = colors.danger,
            confirmTestTag = "browser_delete_confirm_btn",
            dismissTestTag = "browser_delete_cancel_btn"
        )
    }

    uiState.pasteProgress?.let { progress ->
        val conflict = progress.conflictItem
        if (conflict != null) {
            PasteConflictDialog(
                item = conflict,
                onResolve = viewModel::resolveConflict,
                onCancelPaste = viewModel::cancelPaste
            )
        } else {
            PasteProgressSheet(
                progress = progress,
                onCancel = viewModel::cancelPaste
            )
        }
    }

    when (val reader = uiState.readerTarget) {
        is ReaderTarget.TextViewer -> TextFileViewerOverlay(
            node = reader.node,
            onClose = viewModel::closeReader
        )
        is ReaderTarget.ImageViewer -> ImageFileViewerOverlay(
            images = reader.images,
            initialIndex = reader.initialIndex,
            onClose = viewModel::closeReader
        )
        null -> Unit
    }
}

@Composable
private fun BrowserListRow(
    node: FileNode,
    childCount: Int,
    selected: Boolean,
    isSelectionMode: Boolean,
    onBoundsChanged: (Rect) -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragSelectAtRoot: (Offset) -> Unit
) {
    val colors = RubidiumTheme.colors
    val accent = fileTypeAccent(node.type)
    val coordsRef = remember { object { var value: LayoutCoordinates? = null } }
    val metaText = if (node.type == FileType.FOLDER) {
        "$childCount items · ${Formatters.formatDateCompact(node.modifiedMillis)}"
    } else {
        "${Formatters.formatBytes(node.sizeBytes)} · ${Formatters.formatDateCompact(node.modifiedMillis)}"
    }

    ListRow(
        title = node.name,
        subtitle = metaText,
        onClick = onTap,
        onLongClick = onLongPress,
        selected = selected,
        hue = accent,
        testTag = "file_row_${node.id}",
        modifier = Modifier.onGloballyPositioned { coords ->
            coordsRef.value = coords
            onBoundsChanged(coords.boundsInRoot())
        },
        leadingContent = {
            Box(
                modifier = Modifier.pointerInput(isSelectionMode, node.id) {
                    if (isSelectionMode) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            coordsRef.value?.localToRoot(change.position)?.let(onDragSelectAtRoot)
                        }
                    }
                }
            ) {
                FileInsetIconOrThumb(node = node)
            }
        },
        trailingContent = if (isSelectionMode) {
            {
                val minIconContrast = if (colors.isHighContrast) 4.5f else 3.0f
                val checkTint = if (selected) {
                    if (wcagContrastRatio(accent, colors.surface) >= minIconContrast) accent else colors.ink
                } else {
                    colors.muted
                }
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = checkTint
                )
            }
        } else null
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowserGridCard(
    node: FileNode,
    childCount: Int,
    selected: Boolean,
    isSelectionMode: Boolean,
    onBoundsChanged: (Rect) -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragSelectAtRoot: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = fileTypeAccent(node.type)
    val coordsRef = remember { object { var value: LayoutCoordinates? = null } }

    val cardBg = if (selected) accent else colors.surface
    val fg = if (selected) colors.onHue(accent) else colors.ink
    val fgMuted = if (selected) colors.mutedOn(accent, fg) else colors.muted

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                coordsRef.value = coords
                onBoundsChanged(coords.boundsInRoot())
            }
            .clip(RoundedCornerShape(radii.panel))
            .background(cardBg, RoundedCornerShape(radii.panel))
            .testTag("file_grid_${node.id}")
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onLongClick = onLongPress,
                onClick = onTap
            )
            .padding(spacing.md)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.gridPreviewHeight)
                .pointerInput(isSelectionMode, node.id) {
                    if (isSelectionMode) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            coordsRef.value?.localToRoot(change.position)?.let(onDragSelectAtRoot)
                        }
                    }
                }
        ) {
            if (node.type == FileType.IMAGE || node.type == FileType.VIDEO) {
                ProceduralMediaThumb(
                    seed = node.thumbnailSeed,
                    type = node.type,
                    cornerRadius = radii.inner,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(radii.inner))
                        .background(colors.well, RoundedCornerShape(radii.inner)),
                    contentAlignment = Alignment.Center
                ) {
                    ShapeTile(
                        icon = fileTypeIcon(node.type),
                        shape = fileTypeShape(node.type),
                        hue = accent,
                        contentDescription = node.type.label
                    )
                }
            }
            if (isSelectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) fg else colors.ink,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(spacing.xs)
                )
            } else {
                SignalDot(
                    color = accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(spacing.xs)
                )
            }
        }
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = node.name,
            style = typography.panelTitle,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (node.type == FileType.FOLDER) {
                "$childCount items"
            } else {
                "${Formatters.formatBytes(node.sizeBytes)} · ${Formatters.formatDateCompact(node.modifiedMillis)}"
            },
            style = typography.label,
            color = fgMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * W8.2 — shares files via ACTION_SEND(_MULTIPLE) with FileProvider URIs.
 * Folders are rejected upstream (ViewModel: "compress to a zip first")
 * and the 200-file cap is enforced upstream too. A file that no longer
 * exists is skipped; if none remain, a message is shown instead of an
 * empty chooser.
 */
private fun shareFiles(
    context: Context,
    nodes: List<FileNode>,
    onShowSnackbar: (String) -> Unit
) {
    val files = nodes.mapNotNull { node ->
        java.io.File(node.path).takeIf { it.isFile }
    }
    if (files.isEmpty()) {
        onShowSnackbar("Nothing to share — the selected files no longer exist")
        return
    }
    val authority = "${context.packageName}.fileprovider"
    val uris = files.mapNotNull { file ->
        runCatching { FileProvider.getUriForFile(context, authority, file) }.getOrNull()
    }
    if (uris.isEmpty()) {
        onShowSnackbar("Could not share these files")
        return
    }
    runCatching {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = nodes.first().mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }.apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val title = if (uris.size == 1) "Share ${nodes.first().name}" else "Share ${uris.size} files"
        context.startActivity(Intent.createChooser(intent, title))
    }.onFailure {
        onShowSnackbar("Could not share these files")
    }
}

/**
 * W8.2 — opens one file in the system app for its MIME type
 * (ACTION_VIEW + FileProvider URI + chooser). The ViewModel routes
 * APKs to the inspector and text/images to the in-app viewers, so
 * this only sees the "other" types (PDF, video, audio, …).
 */
private fun openWith(context: Context, node: FileNode, onShowSnackbar: (String) -> Unit) {
    val file = java.io.File(node.path)
    if (!file.isFile) {
        onShowSnackbar("This file no longer exists")
        return
    }
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull() ?: run {
        onShowSnackbar("Could not open ${node.name}")
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, node.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open ${node.name} with…"))
    }.onFailure {
        onShowSnackbar("No app can open ${node.name}")
    }
}
