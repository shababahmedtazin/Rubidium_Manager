package com.shabab.rubidium.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.BrowserFilterMode
import com.shabab.rubidium.data.model.FileCategory
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.data.model.StorageBreakdownCategory
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkGridScaffold
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.LocalDockScrollToTopEvents
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.text.NumberFormat
import java.util.Locale

private data class CategoryTileSpec(
    val category: FileCategory,
    val mode: BrowserFilterMode,
    val icon: ImageVector,
    val hue: Color,
    val shape: RubidiumShape
)

private data class QuickAccessSpec(
    val key: String,
    val title: String,
    val folderId: String,
    val mode: BrowserFilterMode,
    val icon: ImageVector,
    val shape: RubidiumShape,
    val hue: Color,
    val testTag: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(
    viewModel: FilesViewModel,
    onOpenBrowser: (BrowserFilterMode, String?) -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenTrash: () -> Unit = {},
    modifier: Modifier = Modifier,
    topBarCollapsed: Boolean = false,
    onOpenSettings: (() -> Unit)? = null,
    gridState: LazyGridState = rememberLazyGridState()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val scrollToTopEvents = LocalDockScrollToTopEvents.current
    val accent = colors.filesHue
    val numberFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    LaunchedEffect(scrollToTopEvents, gridState, motion.isReducedMotion) {
        scrollToTopEvents?.collect { section ->
            if (section == RubidiumSection.FILES) {
                if (motion.isReducedMotion) gridState.scrollToItem(0)
                else gridState.animateScrollToItem(0)
            }
        }
    }

    // W8.1 — SD is not a real volume here: if the user had SD selected
    // and the phone has no SD card, fall back to internal storage.
    val volume = if (
        uiState.selectedVolume == StorageVolume.SD_CARD &&
        uiState.indexMeta?.sdPresent == false
    ) {
        StorageVolume.INTERNAL
    } else {
        uiState.selectedVolume
    }
    val loadedNodes = (uiState.nodesState as? ResourceState.Success)?.data ?: emptyList()
    val (usedBytes, breakdown) = remember(loadedNodes, volume, uiState.indexMeta) {
        FilesViewModel.storageBreakdown(loadedNodes, volume, uiState.indexMeta)
    }
    // W8.1 — real capacity from StorageStatsManager; the enum's
    // capacityBytes (256/128 GB) is only a preview fallback.
    val capacityBytes = if (uiState.indexMeta != null) {
        if (volume == StorageVolume.INTERNAL) uiState.indexMeta!!.totalBytes
        else uiState.indexMeta!!.sdTotalBytes
    } else {
        volume.capacityBytes
    }
    val searchMatches = remember(loadedNodes, uiState.homeSearchQuery) {
        val q = uiState.homeSearchQuery.trim()
        if (q.isEmpty()) {
            emptyList()
        } else {
            loadedNodes.filter { it.name.contains(q, ignoreCase = true) }
                .sortedWith(compareBy<FileNode> { it.type != FileType.FOLDER }.thenByDescending { it.modifiedMillis })
        }
    }
    val quickSpecs = remember(colors) {
        listOf(
            QuickAccessSpec("dl", "Downloads", "dir_dl", BrowserFilterMode.DOWNLOADS, Icons.Rounded.Download, RubidiumShape.PILL, colors.filesHue, "files_row_downloads"),
            QuickAccessSpec("docs", "Documents", "dir_docs", BrowserFilterMode.DIRECTORY, Icons.Rounded.Description, RubidiumShape.PENTAGON, colors.signal, "files_row_documents"),
            QuickAccessSpec("cam", "Camera", "dir_cam", BrowserFilterMode.DIRECTORY, Icons.Rounded.CameraAlt, RubidiumShape.SUNNY, colors.appsHue, "files_row_camera"),
            QuickAccessSpec("shots", "Screenshots", "dir_shots", BrowserFilterMode.DIRECTORY, Icons.Rounded.ScreenshotMonitor, RubidiumShape.FLOWER, colors.cleanHue, "files_row_screenshots"),
            QuickAccessSpec("internal", "Internal storage", "root_internal", BrowserFilterMode.DIRECTORY, Icons.Rounded.Storage, RubidiumShape.BURST, colors.hardwareHue, "files_row_internal")
        )
    }
    val recentFiles = remember(loadedNodes) {
        FilesViewModel.recentFiles(loadedNodes, limit = 8)
    }
    val recentImages = remember(recentFiles) {
        recentFiles.filter { it.type == FileType.IMAGE }
    }
    val catSpecs = remember(colors) {
        listOf(
            CategoryTileSpec(FileCategory.IMAGES, BrowserFilterMode.IMAGES, Icons.Rounded.Image, colors.appsHue, RubidiumShape.SUNNY),
            CategoryTileSpec(FileCategory.VIDEOS, BrowserFilterMode.VIDEOS, Icons.Rounded.VideoFile, colors.hardwareHue, RubidiumShape.BURST),
            CategoryTileSpec(FileCategory.AUDIO, BrowserFilterMode.AUDIO, Icons.Rounded.AudioFile, colors.cleanHue, RubidiumShape.FLOWER),
            CategoryTileSpec(FileCategory.DOCUMENTS, BrowserFilterMode.DOCUMENTS, Icons.Rounded.Description, colors.filesHue, RubidiumShape.PENTAGON),
            CategoryTileSpec(FileCategory.ARCHIVES, BrowserFilterMode.ARCHIVES, Icons.Rounded.Archive, colors.hardwareHue, RubidiumShape.COOKIE_9),
            CategoryTileSpec(FileCategory.APKS, BrowserFilterMode.APKS, Icons.Rounded.Android, colors.appsHue, RubidiumShape.GEM)
        )
    }
    val dupGroups = remember(loadedNodes) {
        FilesViewModel.computeDuplicateGroups(loadedNodes)
    }
    val reclaimableBytes = remember(dupGroups) {
        dupGroups.sumOf { it.wastedBytes }
    }
    val largeStats = remember(loadedNodes) {
        val list = loadedNodes.filter { it.type != FileType.FOLDER && it.sizeBytes >= 100L * 1024L * 1024L }
        list.size to list.sumOf { it.sizeBytes }
    }

    InkGridScaffold(
        title = stringResource(R.string.tab_files),
        columns = GridCells.Fixed(2),
        overline = "${volume.label} storage",
        plateHue = null,
        collapseOnScroll = true,
        titleTestTag = "files_title",
        onOpenSettings = onOpenSettings,
        gridState = gridState,
        modifier = modifier.toolSharedBounds("tool_files"),
        plateContent = {
            val fg = LocalContentColor.current
            val fgMuted = colors.plateMuted

            // W8.1 — the SD tab only exists when a card is actually present
            // (meta == null means the index hasn't reported yet: show both).
            val volumeOptions = buildList {
                add(StorageVolume.INTERNAL to StorageVolume.INTERNAL.label)
                if (uiState.indexMeta?.sdPresent != false) {
                    add(StorageVolume.SD_CARD to StorageVolume.SD_CARD.label)
                }
            }
            Segmented(
                options = volumeOptions,
                selected = volume,
                testTagPrefix = "files_volume_tab",
                onSelect = viewModel::selectVolume
            )

            Spacer(Modifier.height(spacing.gap))

            val usedGb = (usedBytes / (1024.0 * 1024.0 * 1024.0)).toFloat()
            Column(modifier = Modifier.fillMaxWidth()) {
                Numeral(
                    value = usedGb,
                    unit = "GB",
                    size = NumeralSize.DISPLAY_72,
                    color = fg
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (uiState.indexMeta != null) {
                        "of ${Formatters.formatBytesWholeGb(capacityBytes)} used (as Android reports)"
                    } else {
                        "of ${Formatters.formatBytesWholeGb(capacityBytes)} used (Estimated)"
                    },
                    style = typography.label,
                    color = fgMuted
                )
            }

            Spacer(Modifier.height(spacing.md))

            val otherColor = fg.copy(alpha = 0.45f)
            val totalCap = capacityBytes.toFloat().coerceAtLeast(1f)
            val otherCombinedBytes = (breakdown[StorageBreakdownCategory.OTHER] ?: 0L) +
                (breakdown[StorageBreakdownCategory.APPS] ?: 0L)

            val legendEntries = remember(colors, fg) {
                listOf(
                    Triple("Images", colors.appsHue, StorageBreakdownCategory.IMAGES),
                    Triple("Video", colors.hardwareHue, StorageBreakdownCategory.VIDEO),
                    Triple("Audio", colors.cleanHue, StorageBreakdownCategory.AUDIO),
                    Triple("Docs", colors.filesHue, StorageBreakdownCategory.DOCS),
                    Triple("Other", otherColor, StorageBreakdownCategory.OTHER)
                )
            }

            val segments = remember(breakdown, volume, legendEntries) {
                legendEntries.map { (_, segColor, cat) ->
                    val bytes = if (cat == StorageBreakdownCategory.OTHER) {
                        otherCombinedBytes
                    } else {
                        breakdown[cat] ?: 0L
                    }
                    (bytes.toFloat() / totalCap) to segColor
                }
            }

            SegBar(
                segments = segments,
                height = sizes.storageBarHeight,
                trackColor = fg.copy(alpha = 0.16f)
            )

            Spacer(Modifier.height(spacing.sm))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                legendEntries.forEach { (label, dotColor, _) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SignalDot(color = dotColor, size = sizes.signalDot)
                        Spacer(Modifier.width(spacing.xs))
                        Text(
                            text = label,
                            style = typography.label,
                            color = fgMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    ) {
        if (uiState.nodesState !is ResourceState.Success) {
            item(key = "files_state", span = { GridItemSpan(maxLineSpan) }) {
                StateContainer(
                    state = uiState.nodesState,
                    onRetry = viewModel::retry,
                    accentColor = accent,
                    content = {}
                )
            }
        } else {
            val allNodes = loadedNodes

            // Search field row (56dp min height)
            item(key = "files_search_row", span = { GridItemSpan(maxLineSpan) }) {
                RubidiumSearchBar(
                    query = uiState.homeSearchQuery,
                    onQueryChange = viewModel::updateHomeSearch,
                    placeholder = stringResource(R.string.files_search_hint),
                    inputTestTag = "files_search_input",
                    clearTestTag = "files_search_clear",
                    accentColor = accent,
                    containerColor = colors.well,
                    recents = uiState.recentSearches,
                    suggestions = listOf("Downloads", "Documents", "APK", "zip"),
                    onSubmitSearch = viewModel::recordSearchQuery
                )
            }

            if (uiState.homeSearchQuery.isNotBlank()) {
                item(key = "files_search_header", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(
                        title = "Search results",
                        actionLabel = "${searchMatches.size} found"
                    )
                }
                if (searchMatches.isEmpty()) {
                    item(key = "files_search_empty", span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            EmptyState(
                                title = "No matching files",
                                subtitle = "No files or folders match \"${uiState.homeSearchQuery.trim()}\".",
                                accentColor = accent,
                                actionLabel = "Clear search",
                                actionTestTag = "files_search_empty_clear",
                                onAction = { viewModel.updateHomeSearch("") }
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                listOf("aurora", "Downloads", "APK", "zip").forEach { suggestion ->
                                    Chip(
                                        label = suggestion,
                                        selected = false,
                                        testTag = "files_search_empty_chip_${suggestion.lowercase()}",
                                        onClick = {
                                            viewModel.updateHomeSearch(suggestion)
                                            viewModel.recordSearchQuery(suggestion)
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    gridItems(
                        items = searchMatches,
                        key = { "search_${it.id}" },
                        span = { GridItemSpan(maxLineSpan) }
                    ) { node ->
                        ListRow(
                            title = node.name,
                            subtitle = if (node.type == FileType.FOLDER) {
                                node.path
                            } else {
                                "${Formatters.formatBytes(node.sizeBytes)} · ${node.path}"
                            },
                            testTag = "files_search_result_${node.id}",
                            hue = fileTypeAccent(node.type),
                            leadingContent = { FileInsetIconOrThumb(node = node) },
                            onClick = {
                                if (node.type == FileType.FOLDER) {
                                    onOpenBrowser(BrowserFilterMode.DIRECTORY, node.id)
                                } else {
                                    onOpenBrowser(BrowserFilterMode.DIRECTORY, node.parentId)
                                    val siblings = allNodes.filter {
                                        it.parentId == node.parentId && it.type == FileType.IMAGE
                                    }
                                    viewModel.openFile(node, siblings)
                                }
                            }
                        )
                    }
                }
            } else {
                // Quick access: 5 ListRows with item counts
                item(key = "files_quick_access_header", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(
                        title = "Quick access",
                        modifier = Modifier.padding(top = spacing.xs)
                    )
                }

                gridItems(
                    items = quickSpecs,
                    key = { "quick_${it.key}" },
                    span = { GridItemSpan(maxLineSpan) }
                ) { spec ->
                    val (count, size) = remember(allNodes, spec.folderId) {
                        FilesViewModel.folderSubtreeCountAndSize(allNodes, spec.folderId)
                    }
                    ListRow(
                        title = spec.title,
                        subtitle = "${numberFmt.format(count)} items · ${Formatters.formatBytes(size)}",
                        icon = spec.icon,
                        shape = spec.shape,
                        hue = spec.hue,
                        testTag = spec.testTag,
                        onClick = { onOpenBrowser(spec.mode, spec.folderId) },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.muted,
                                modifier = Modifier.size(sizes.iconSize)
                            )
                        }
                    )
                }

                // Recent files: horizontal LazyRow of 8 compact file cards (88dp thumbnail, one-line name)

                item(key = "files_recent_header", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(
                        title = "Recent files",
                        actionLabel = "All recent",
                        onActionClick = { onOpenBrowser(BrowserFilterMode.RECENT, null) },
                        modifier = Modifier.padding(top = spacing.gap)
                    )
                }

                item(key = "files_recent_carousel", span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("files_recent_row"),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        items(
                            items = recentFiles,
                            key = { "recent_${it.id}" }
                        ) { file ->
                            Panel(
                                modifier = Modifier.width(sizes.recentFileCardWidth),
                                radius = radii.panel,
                                contentPadding = spacing.sm,
                                testTag = "files_recent_card_${file.id}",
                                onClick = {
                                    onOpenBrowser(BrowserFilterMode.RECENT, null)
                                    viewModel.openFile(file, recentImages)
                                }
                            ) {
                                FileInsetIconOrThumb(
                                    node = file,
                                    thumbSize = sizes.recentFileThumbSize,
                                    cornerRadius = radii.inner
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = file.name,
                                    style = typography.label,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Categories: 6 equal tiles (2 columns in root LazyVerticalGrid)
                item(key = "files_categories_header", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(
                        title = stringResource(R.string.files_categories_title),
                        modifier = Modifier.padding(top = spacing.gap)
                    )
                }

                gridItems(
                    items = catSpecs,
                    key = { "cat_${it.category.name}" }
                ) { spec ->
                    val (count, size) = remember(allNodes, volume, spec.category) {
                        FilesViewModel.categoryCountAndSize(allNodes, volume, spec.category)
                    }
                    Panel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = sizes.categoryTileMinHeight),
                        contentPadding = spacing.md,
                        testTag = "files_cat_${spec.category.name.lowercase()}",
                        onClick = { onOpenBrowser(spec.mode, null) }
                    ) {
                        ShapeTile(
                            icon = spec.icon,
                            shape = spec.shape,
                            hue = spec.hue,
                            contentDescription = spec.category.label
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = spec.category.label,
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "${numberFmt.format(count)} · ${Formatters.formatBytes(size)}",
                            style = typography.label,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Free up space: 2 ListRows (Duplicates, Large files) with a Text button

                item(key = "files_free_space_header", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(
                        title = "Free up space",
                        modifier = Modifier.padding(top = spacing.gap)
                    )
                }

                item(key = "files_free_duplicates", span = { GridItemSpan(maxLineSpan) }) {
                    ListRow(
                        title = "Duplicates",
                        subtitle = "${dupGroups.size} groups · Est. ${Formatters.formatBytes(reclaimableBytes)}",
                        icon = Icons.Rounded.ContentCopy,
                        shape = RubidiumShape.CLOVER_4,
                        hue = colors.cleanHue,
                        testTag = "files_duplicate_finder_card",
                        onClick = onOpenDuplicates,
                        trailingContent = {
                            InkButton(
                                text = "Review",
                                testTag = "files_dup_review_btn",
                                variant = InkButtonVariant.TEXT,
                                hue = colors.signalText,
                                compact = true,
                                onClick = onOpenDuplicates
                            )
                        }
                    )
                }

                item(key = "files_free_large", span = { GridItemSpan(maxLineSpan) }) {
                    ListRow(
                        title = "Large files",
                        subtitle = "${numberFmt.format(largeStats.first)} items · ${Formatters.formatBytes(largeStats.second)}",
                        icon = Icons.Rounded.Storage,
                        shape = RubidiumShape.SOFT_BURST,
                        hue = colors.hardwareHue,
                        testTag = "files_row_large",
                        onClick = { onOpenBrowser(BrowserFilterMode.LARGE_FILES, null) },
                        trailingContent = {
                            InkButton(
                                text = "Inspect",
                                testTag = "files_large_inspect_btn",
                                variant = InkButtonVariant.TEXT,
                                hue = colors.ink,
                                compact = true,
                                onClick = { onOpenBrowser(BrowserFilterMode.LARGE_FILES, null) }
                            )
                        }
                    )
                }

                // W8.2 — Recently deleted: only shown while the trash
                // holds something; opens the Trash screen.
                val trashSummary = uiState.trashSummary
                if (trashSummary != null && trashSummary.count > 0) {
                    item(key = "files_free_trash", span = { GridItemSpan(maxLineSpan) }) {
                        ListRow(
                            title = "Recently deleted",
                            subtitle = "${numberFmt.format(trashSummary.count)} item(s) · " +
                                "${Formatters.formatBytes(trashSummary.sizeBytes)} · kept 30 days",
                            icon = Icons.Rounded.DeleteOutline,
                            shape = RubidiumShape.CLOVER_4,
                            hue = colors.danger,
                            testTag = "files_row_trash",
                            onClick = onOpenTrash,
                            trailingContent = {
                                InkButton(
                                    text = "Review",
                                    testTag = "files_trash_review_btn",
                                    variant = InkButtonVariant.TEXT,
                                    hue = colors.signalText,
                                    compact = true,
                                    onClick = onOpenTrash
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
