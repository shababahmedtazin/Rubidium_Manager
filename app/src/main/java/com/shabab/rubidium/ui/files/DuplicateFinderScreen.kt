package com.shabab.rubidium.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.DuplicateFilter
import com.shabab.rubidium.data.model.DuplicateGroup
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SmartSelectRule
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ActionCapsule
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.MorphLoader
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.OverlayActionCapsule
import com.shabab.rubidium.ui.design.components.ProvideStandaloneOverlayCapsuleHost
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.Skeleton
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun DuplicateFinderScreen(
    viewModel: DuplicatesViewModel,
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
    val motion = RubidiumTheme.motion
    val accent = colors.cleanHue
    val listState = rememberLazyListState()

    var smartSelectGroup by remember { mutableStateOf<DuplicateGroup?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DuplicatesEvent.ShowMessage -> onShowSnackbar(event.message)
                is DuplicatesEvent.ShowUndoTrash -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.undoDelete(event.undoToken) }
            }
        }
    }

    val allNodes = (uiState.nodesState as? ResourceState.Success)?.data ?: emptyList()
    val allGroups = remember(allNodes) {
        FilesViewModel.computeDuplicateGroups(allNodes)
    }
    val filteredGroups = remember(allGroups, uiState.selectedFilter) {
        when (uiState.selectedFilter) {
            DuplicateFilter.ALL -> allGroups
            else -> allGroups.filter { it.category == uiState.selectedFilter }
        }
    }
    val totalReclaimableBytes = remember(allGroups) {
        allGroups.sumOf { it.wastedBytes }
    }
    val animatedTotalReclaimable by animateFloatAsState(
        targetValue = totalReclaimableBytes.toFloat(),
        animationSpec = motion.expressiveSpring(),
        label = "dup_reclaim_count_up"
    )
    val selectedFiles = remember(allNodes, uiState.markedForDeletionIds) {
        allNodes.filter { it.id in uiState.markedForDeletionIds }
    }
    val selectedDeleteBytes = remember(selectedFiles) {
        selectedFiles.sumOf { it.sizeBytes }
    }
    val filterOptions = remember {
        DuplicateFilter.entries.map { it to it.label }
    }

    val showStickyCapsule = !uiState.scanProgress.isScanning &&
        selectedFiles.isNotEmpty() &&
        !uiState.showConfirmSheet &&
        smartSelectGroup == null

    BackHandler(
        enabled = smartSelectGroup != null ||
            uiState.showConfirmSheet ||
            uiState.scanProgress.isScanning ||
            selectedFiles.isNotEmpty()
    ) {
        when {
            smartSelectGroup != null -> smartSelectGroup = null
            uiState.showConfirmSheet -> viewModel.setShowConfirmSheet(false)
            uiState.scanProgress.isScanning -> viewModel.cancelScan()
            selectedFiles.isNotEmpty() -> viewModel.clearSelection()
        }
    }

    ProvideStandaloneOverlayCapsuleHost {
        InkLazyScaffold(
            title = stringResource(R.string.dup_title),
            overline = "Content hash audit",
            plateHue = accent,
            collapseOnScroll = !uiState.scanProgress.isScanning,
            titleTestTag = "dup_title",
            includeDockClearance = false,
            verticalSpacing = spacing.sectionGap,
            listState = listState,
            leadingAction = {
                ShapeTile(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    shape = RubidiumShape.PILL,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Back",
                    testTag = "dup_back_btn",
                    onClick = onBack
                )
            },
            headerAction = {
                ShapeTile(
                    icon = Icons.Rounded.Refresh,
                    shape = RubidiumShape.SOFT_BURST,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Re-scan duplicates",
                    testTag = "dup_rescan_btn",
                    onClick = viewModel::startScan
                )
            },
            stickySubHeader = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(radii.chip))
                        .background(colors.surface, RoundedCornerShape(radii.chip))
                        .padding(horizontal = spacing.md, vertical = spacing.sm)
                        .testTag("dup_sticky_summary"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        SignalDot(color = if (uiState.scanProgress.isScanning) accent else colors.danger)
                        Spacer(Modifier.width(spacing.sm))
                        Text(
                            text = if (uiState.scanProgress.isScanning) {
                                "Scanning ${uiState.scanProgress.filesScanned}/${uiState.scanProgress.totalFiles} files"
                            } else {
                                "${filteredGroups.size} groups · ${selectedFiles.size} marked"
                            },
                            style = typography.label,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = if (uiState.scanProgress.isScanning) {
                            "${uiState.scanProgress.duplicatesFound} dupes"
                        } else {
                            "Est. ${Formatters.formatBytes(selectedDeleteBytes)}"
                        },
                        style = typography.label,
                        color = if (selectedDeleteBytes > 0L && !uiState.scanProgress.isScanning) colors.signalText else colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            plateContent = {
                val fg = LocalContentColor.current
                val fgSubtle = colors.mutedOn(accent, fg)
                if (uiState.scanProgress.isScanning) {
                    val scan = uiState.scanProgress
                    val animatedScanned by animateIntAsState(
                        targetValue = scan.filesScanned,
                        animationSpec = motion.expressiveSpring(),
                        label = "dup_scan_files"
                    )
                    val animatedDupes by animateIntAsState(
                        targetValue = scan.duplicatesFound,
                        animationSpec = motion.expressiveSpring(),
                        label = "dup_scan_dupes"
                    )
                    val animatedWasted by animateFloatAsState(
                        targetValue = scan.wastedBytes.toFloat(),
                        animationSpec = motion.expressiveSpring(),
                        label = "dup_scan_wasted"
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dup_scan_card"),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        MorphLoader(
                            hue = fg,
                            size = sizes.scanLoaderSize
                        )
                        Numeral(
                            text = Formatters.formatBytes(animatedWasted.toLong()),
                            size = NumeralSize.DISPLAY_72,
                            color = fg
                        )
                        Text(
                            text = "Hashing $animatedScanned / ${scan.totalFiles} files · $animatedDupes duplicates",
                            style = typography.label,
                            color = fgSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // W8.3 — the live folder being walked/hashed, so a
                        // slow scan shows where it is instead of a bare count.
                        if (scan.currentDir.isNotEmpty()) {
                            Text(
                                text = scan.currentDir,
                                style = typography.label,
                                color = fgSubtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        InkButton(
                            text = stringResource(R.string.action_cancel),
                            testTag = "dup_scan_cancel_btn",
                            variant = InkButtonVariant.QUIET,
                            hue = fg,
                            compact = true,
                            onClick = viewModel::cancelScan
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dup_hero_card"),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Column {
                            Numeral(
                                text = Formatters.formatBytes(animatedTotalReclaimable.toLong()),
                                size = NumeralSize.DISPLAY_72,
                                color = fg
                            )
                            Text(
                                text = "estimated reclaimable · ${allGroups.size} groups · ${selectedFiles.size} selected",
                                style = typography.label,
                                color = fgSubtle
                            )
                            // W8.3 — Limited chip: without all-files access
                            // the scan only sees media, so say so plainly.
                            if (uiState.limited) {
                                Text(
                                    text = "Limited — media files only. Grant all-files access in Settings to scan everything.",
                                    style = typography.label,
                                    color = colors.signalText
                                )
                            }
                            // W8.3 — the last scan's persisted summary, so
                            // the screen shows when the result is from.
                            uiState.lastSummary?.let { summary ->
                                Text(
                                    text = "Last scan ${Formatters.formatDateTime(summary.scannedAtMs)} · ${summary.groups} groups · ${Formatters.formatBytes(summary.wastedBytes)} wasted",
                                    style = typography.label,
                                    color = fgSubtle
                                )
                            }
                        }
                        Segmented(
                            options = filterOptions,
                            selected = uiState.selectedFilter,
                            onSelect = viewModel::selectFilter,
                            testTagPrefix = "dup_filter"
                        )
                    }
                }
            },
            modifier = modifier.toolSharedBounds("tool_duplicates")
        ) {
            if (uiState.scanProgress.isScanning) {
                items(count = 4, key = { "dup_skel_$it" }) {
                    Skeleton(height = sizes.listRowMinHeight, radius = radii.panel)
                }
            } else if (uiState.nodesState !is ResourceState.Success) {
                item(key = "dup_state") {
                    StateContainer(
                        state = uiState.nodesState,
                        onRetry = viewModel::retry,
                        accentColor = accent,
                        content = {}
                    )
                }
            } else if (filteredGroups.isEmpty()) {
                item(key = "dup_empty") {
                    EmptyState(
                        title = "No Duplicates Found",
                        subtitle = "All clusters in this filter are clean or moved to trash.",
                        accentColor = accent,
                        actionLabel = "Re-scan Storage",
                        onAction = viewModel::startScan
                    )
                }
            } else {
                itemsIndexed(
                    items = filteredGroups,
                    key = { _, group -> group.groupId }
                ) { idx, group ->
                    DuplicateGroupSection(
                        group = group,
                        shape = RubidiumShape.entries[idx % RubidiumShape.entries.size],
                        markedIds = uiState.markedForDeletionIds,
                        onToggleFile = { fileId -> viewModel.toggleFileSelection(group, fileId) },
                        onKeepBest = {
                            viewModel.applySmartSelect(group, SmartSelectRule.KEEP_BEST_FOLDER)
                        },
                        onOpenSmartSelect = { smartSelectGroup = group }
                    )
                }
            }
        }

        OverlayActionCapsule(visible = showStickyCapsule) {
            ActionCapsule(
                radius = radii.pill,
                contentPadding = spacing.xs
            ) {
                InkButton(
                    text = "Move ${selectedFiles.size} to trash · Est. ${Formatters.formatBytes(selectedDeleteBytes)}",
                    testTag = "dup_sticky_delete_btn",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.Rounded.DeleteOutline,
                    hue = colors.danger,
                    onClick = { viewModel.setShowConfirmSheet(true) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    smartSelectGroup?.let { group ->
        Sheet(
            onDismiss = { smartSelectGroup = null },
            title = stringResource(R.string.dup_smart_select),
            subtitle = group.title,
            accentColor = accent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SmartSelectRule.entries.forEachIndexed { idx, rule ->
                    val desc = when (rule) {
                        SmartSelectRule.KEEP_OLDEST -> "Keep earliest timestamp, mark newer copies"
                        SmartSelectRule.KEEP_NEWEST -> "Keep latest timestamp, mark older copies"
                        SmartSelectRule.KEEP_BEST_FOLDER -> "Keep Camera/Docs over Downloads/Temp"
                    }
                    ListRow(
                        title = rule.label,
                        subtitle = desc,
                        icon = Icons.Rounded.AutoFixHigh,
                        shape = RubidiumShape.entries[idx % RubidiumShape.entries.size],
                        testTag = "smart_rule_${rule.name.lowercase()}",
                        hue = accent,
                        onClick = {
                            viewModel.applySmartSelect(group, rule)
                            smartSelectGroup = null
                        }
                    )
                }
            }
        }
    }

    if (uiState.showConfirmSheet) {
        Sheet(
            onDismiss = { viewModel.setShowConfirmSheet(false) },
            title = stringResource(R.string.dup_confirm_title),
            subtitle = "Moved to trash for 30 days",
            accentColor = colors.danger
        ) {
            val sampleNames = remember(selectedFiles) {
                val head = selectedFiles.take(3).joinToString(", ") { it.name }
                if (selectedFiles.size > 3) "$head and ${selectedFiles.size - 3} more" else head
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
                Text(
                    text = "${selectedFiles.size} duplicate file(s) ($sampleNames) totaling an estimated ${Formatters.formatBytes(selectedDeleteBytes)} will be moved to 30-day trash. You can undo within 8 seconds.",
                    style = typography.body,
                    color = colors.muted
                )
                InkButton(
                    text = "Move ${selectedFiles.size} files to Trash",
                    testTag = "dup_confirm_delete_btn",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.Rounded.DeleteOutline,
                    hue = colors.danger,
                    onClick = { viewModel.confirmDeleteMarked(allNodes) },
                    modifier = Modifier.fillMaxWidth()
                )
                InkButton(
                    text = stringResource(R.string.action_cancel),
                    testTag = "dup_confirm_cancel_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = { viewModel.setShowConfirmSheet(false) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DuplicateGroupSection(
    group: DuplicateGroup,
    shape: RubidiumShape,
    markedIds: Set<String>,
    onToggleFile: (String) -> Unit,
    onKeepBest: () -> Unit,
    onOpenSmartSelect: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val leadType = group.files.firstOrNull()?.type ?: FileType.OTHER

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        ListRow(
            title = group.title,
            subtitle = "${group.files.size} copies · Est. ${Formatters.formatBytes(group.wastedBytes)}",
            icon = fileTypeIcon(leadType),
            shape = shape,
            hue = fileTypeAccent(leadType),
            testTag = "dup_smart_${group.groupId}",
            onClick = onOpenSmartSelect,
            trailingContent = {
                InkButton(
                    text = "Keep best",
                    testTag = "dup_keep_best_${group.groupId}",
                    variant = InkButtonVariant.TEXT,
                    hue = colors.ink,
                    compact = true,
                    onClick = onKeepBest
                )
            }
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            items(
                items = group.files,
                key = { it.id }
            ) { file ->
                val marked = file.id in markedIds
                val folderShort = file.path.substringBeforeLast("/").substringAfterLast("/", file.volume.label)

                Column(
                    modifier = Modifier
                        .width(sizes.dupTileWidth)
                        .testTag("dup_group_${group.groupId}_${file.id}"),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.dupThumbSize)
                            .clip(RoundedCornerShape(radii.thumbnail))
                            .background(colors.surface, RoundedCornerShape(radii.thumbnail))
                            .inkPressable(
                                testTag = "dup_thumb_${file.id}",
                                onClick = { onToggleFile(file.id) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (file.type == FileType.IMAGE || file.type == FileType.VIDEO) {
                            ProceduralMediaThumb(
                                seed = file.thumbnailSeed,
                                type = file.type,
                                cornerRadius = radii.thumbnail,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            ShapeTile(
                                icon = fileTypeIcon(file.type),
                                shape = fileTypeShape(file.type),
                                hue = fileTypeAccent(file.type),
                                size = sizes.shapeTileSize,
                                contentDescription = file.name
                            )
                        }
                    }

                    Text(
                        text = folderShort,
                        style = typography.label,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (marked) "Delete" else "Keep",
                            style = typography.label,
                            color = if (marked) colors.danger else colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(spacing.xs))
                        InkSwitch(
                            checked = marked,
                            testTag = "dup_toggle_${file.id}",
                            onColor = colors.cleanHue,
                            contentDescription = if (marked) "Marked to delete" else "Keep file",
                            onCheckedChange = { onToggleFile(file.id) }
                        )
                    }
                }
            }
        }
    }
}
