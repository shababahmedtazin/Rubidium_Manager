package com.shabab.rubidium.ui.clean

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.CleanCategory
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ActionCapsule
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.OverlayActionCapsule
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun CleanScreen(
    viewModel: CleanViewModel,
    autoStartScan: Boolean = false,
    scanNonce: Long = 0L,
    topBarCollapsed: Boolean = false,
    onOpenSettings: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onNavigateTool: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (message: String, actionLabel: String, onAction: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    hasNotificationsPermission: Boolean = true,
    onRequestNotificationsPermission: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val accent = colors.cleanHue
    val listState = rememberLazyListState()

    LaunchedEffect(autoStartScan, scanNonce) {
        viewModel.handleAutoStart(autoStartScan, scanNonce)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CleanEvent.ShowMessage -> onShowSnackbar(event.message)
                is CleanEvent.ShowUndo -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.undoClean(event.token) }
                is CleanEvent.OpenDuplicates -> onOpenDuplicates()
                is CleanEvent.NavigateTool -> onNavigateTool(event.toolId)
            }
        }
    }

    val successPhase = uiState.phase as? CleanPhase.Success
    val showStickyCapsule = successPhase == null &&
        uiState.phase is CleanPhase.Results &&
        uiState.selectedBytes > 0L
    val allowCollapse = uiState.phase is CleanPhase.Idle || uiState.phase is CleanPhase.Results

    BackHandler(
        enabled = uiState.pendingSuggestionConfirm != null ||
            uiState.selectedInsight != null ||
            uiState.showConfirmSheet ||
            uiState.phase is CleanPhase.Scanning ||
            uiState.phase is CleanPhase.Cleaning
    ) {
        when {
            uiState.pendingSuggestionConfirm != null -> viewModel.dismissSuggestionConfirm()
            uiState.selectedInsight != null -> viewModel.dismissInsightDrillDown()
            uiState.showConfirmSheet -> viewModel.dismissConfirmSheet()
            uiState.phase is CleanPhase.Scanning -> viewModel.cancelScan()
            uiState.phase is CleanPhase.Cleaning -> viewModel.cancelCleaning()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .toolSharedBounds("tool_clean")
            .background(colors.screenBackdrop),
        contentAlignment = Alignment.TopCenter
    ) {
        if (successPhase == null) {
            InkLazyScaffold(
                title = stringResource(R.string.tab_clean),
                overline = "Storage audit",
                plateHue = accent,
                collapseOnScroll = allowCollapse && !topBarCollapsed,
                titleTestTag = "clean_title",
                includeDockClearance = onBack == null,
                verticalSpacing = spacing.sectionGap,
                listState = listState,
                leadingAction = onBack?.let { backAction ->
                    {
                        ShapeTile(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            shape = RubidiumShape.PILL,
                            hue = colors.plate,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Back",
                            testTag = "clean_back_btn",
                            onClick = backAction
                        )
                    }
                },
                headerAction = {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        if (uiState.phase is CleanPhase.Results) {
                            ShapeTile(
                                icon = Icons.Rounded.Refresh,
                                shape = RubidiumShape.SOFT_BURST,
                                hue = colors.plate,
                                size = sizes.shapeTileSmall,
                                contentDescription = "Re-scan storage",
                                testTag = "clean_rescan_icon_btn",
                                onClick = viewModel::startScan
                            )
                        }
                        ShapeTile(
                            icon = Icons.Rounded.Settings,
                            shape = RubidiumShape.GEM,
                            hue = colors.plate,
                            size = sizes.shapeTileSmall,
                            contentDescription = stringResource(R.string.deck_action_settings),
                            testTag = "top_bar_settings_button",
                            onClick = onOpenSettings
                        )
                    }
                },
                plateContent = {
                    CleanPlateContent(
                        phase = uiState.phase,
                        selectedBytes = uiState.selectedBytes,
                        onStartScan = viewModel::startScan,
                        onCancelScan = viewModel::cancelScan,
                        onCancelClean = viewModel::cancelCleaning
                    )
                }
            ) {
                item(key = "clean_categories_section") {
                    CleanCategoriesSection(
                        uiState = uiState,
                        onRetry = viewModel::retry,
                        onRescan = viewModel::startScan,
                        onRowClick = viewModel::onCategoryRowClick,
                        onToggleCategory = viewModel::toggleCategory
                    )
                }

                item(key = "clean_smart_suggestions") {
                    SmartCleanSuggestionsSection(
                        suggestions = uiState.suggestions,
                        dismissedCount = uiState.suggestionsDismissedCount,
                        onDismissSuggestion = viewModel::dismissSuggestion,
                        onRestoreSuggestions = viewModel::restoreSuggestions,
                        onActionSuggestion = viewModel::triggerSuggestion
                    )
                }

                item(key = "clean_storage_insights") {
                    StorageInsightsTreemapSection(
                        insights = uiState.insights,
                        onTapNode = viewModel::openInsightDrillDown
                    )
                }

                item(key = "clean_auto_clean") {
                    AutoCleanConfigCard(
                        config = uiState.autoClean,
                        onToggleEnabled = viewModel::setAutoCleanEnabled,
                        onSelectFrequency = viewModel::setAutoCleanFrequency,
                        onThresholdChanged = viewModel::setAutoCleanThreshold,
                        hasNotificationsPermission = hasNotificationsPermission,
                        onRequestNotificationsPermission = onRequestNotificationsPermission
                    )
                }
            }
        }

        OverlayActionCapsule(
            visible = showStickyCapsule &&
                !uiState.showConfirmSheet &&
                uiState.pendingSuggestionConfirm == null
        ) {
            ActionCapsule(
                radius = radii.pill,
                contentPadding = spacing.xs
            ) {
                InkButton(
                    text = "Clean · Estimated ${Formatters.formatBytes(uiState.selectedBytes)}",
                    testTag = "clean_sticky_action_btn",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.Rounded.CleaningServices,
                    hue = accent,
                    onClick = viewModel::openConfirmSheet,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        AnimatedVisibility(
            visible = successPhase != null,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
        ) {
            successPhase?.let { phase ->
                CleanCelebrationFullScreen(
                    summary = phase.summary,
                    onUndo = viewModel::undoClean,
                    onShare = viewModel::shareSummary,
                    onDone = viewModel::finishSuccess,
                    onEmptyTrash = viewModel::emptyTrashNow,
                    onActionSuggestion = viewModel::triggerSuggestion
                )
            }
        }
    }

    if (uiState.showConfirmSheet) {
        CleanConfirmSheet(
            selectedCategories = uiState.selectedCategories,
            totalBytes = uiState.selectedBytes,
            subtitle = uiState.confirmSubtitle,
            onConfirm = viewModel::startCleaning,
            onDismiss = viewModel::dismissConfirmSheet
        )
    }

    uiState.selectedInsight?.let { node ->
        InsightDrillDownSheet(
            node = node,
            onNavigateTool = viewModel::navigateFromInsight,
            onDismiss = viewModel::dismissInsightDrillDown
        )
    }

    uiState.pendingSuggestionConfirm?.let { suggestion ->
        Dialog(
            title = "Clean ${suggestion.title}?",
            message = "Estimated ${Formatters.formatBytes(suggestion.reclaimableBytes)} will be moved to trash. Nothing is wiped immediately and you can undo.",
            confirmLabel = "Move to Trash",
            accentColor = accent,
            onConfirm = viewModel::confirmPendingSuggestion,
            onDismiss = viewModel::dismissSuggestionConfirm
        )
    }
}

@Composable
private fun CleanCategoriesSection(
    uiState: CleanUiState,
    onRetry: () -> Unit,
    onRescan: () -> Unit,
    onRowClick: (CleanCategory) -> Unit,
    onToggleCategory: (CleanCategoryId, Boolean) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SectionHeader(
            title = "Categories",
            actionLabel = if (uiState.totalReclaimableBytes > 0L) {
                "Estimated ${Formatters.formatBytes(uiState.totalReclaimableBytes)}"
            } else null,
            actionColor = colors.ink
        )

        StateContainer(
            state = uiState.categoriesState,
            onRetry = onRetry,
            accentColor = colors.cleanHue,
            isEmpty = { list -> list.all { it.sizeBytes <= 0L } },
            emptyContent = {
                EmptyState(
                    title = "No temporary caches or junk found",
                    subtitle = "All temporary caches, leftovers and residual items have been reviewed.",
                    accentColor = colors.cleanHue,
                    actionLabel = "Scan again",
                    onAction = onRescan
                )
            }
        ) { list ->
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                list.forEachIndexed { idx, category ->
                    CleanCategoryRowItem(
                        category = category,
                        shape = RubidiumShape.entries[idx % RubidiumShape.entries.size],
                        expanded = category.id in uiState.expandedCategoryIds,
                        onRowClick = { onRowClick(category) },
                        onToggle = { checked -> onToggleCategory(category.id, checked) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CleanCategoryRowItem(
    category: CleanCategory,
    shape: RubidiumShape,
    expanded: Boolean,
    onRowClick: () -> Unit,
    onToggle: (Boolean) -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val hue = categoryHue(category.id)
    val sizeLabel = if (category.sizeBytes > 0L) {
        Formatters.formatBytes(category.sizeBytes)
    } else {
        "0 B"
    }
    val subtitleText = if (category.subtitleOverride != null) {
        category.subtitleOverride
    } else if (category.id.isLinkOnly) {
        val destination = if (category.id.isDuplicateLink) "Finder" else "Apps"
        "${category.itemCount} items · Open $destination"
    } else if (category.sizeBytes > 0L) {
        "Estimated · ${category.itemCount} items · ${category.id.subtitle}"
    } else {
        "Cleaned"
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        ListRow(
            title = category.id.title,
            subtitle = subtitleText,
            icon = categoryIcon(category.id),
            shape = shape,
            onClick = onRowClick,
            testTag = "clean_cat_${category.id.name.lowercase()}",
            hue = hue,
            selected = !category.id.isLinkOnly && category.enabled && category.sizeBytes > 0L,
            trailingContent = {
                Text(
                    text = sizeLabel,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.width(spacing.sm))
                if (category.id.isLinkOnly) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = if (category.id.isDuplicateLink) "Open Duplicate Finder" else "Open Apps",
                        tint = colors.ink
                    )
                } else {
                    InkSwitch(
                        checked = category.enabled && category.sizeBytes > 0L,
                        onCheckedChange = onToggle,
                        testTag = "clean_switch_${category.id.name.lowercase()}",
                        onColor = colors.cleanHue,
                        enabled = category.sizeBytes > 0L,
                        contentDescription = "Toggle ${category.id.title}"
                    )
                }
            }
        )

        AnimatedVisibility(
            visible = expanded && category.previewItems.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.pagePadding, bottom = spacing.sm)
                    .clip(RoundedCornerShape(radii.inner))
                    .background(colors.surface, RoundedCornerShape(radii.inner))
                    .padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                category.previewItems.forEach { preview ->
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preview.name,
                                style = typography.body,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = preview.path,
                                style = typography.label,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(spacing.sm))
                        Text(
                            text = Formatters.formatBytes(preview.sizeBytes),
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanConfirmSheet(
    selectedCategories: List<CleanCategory>,
    totalBytes: Long,
    subtitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.cleanHue

    Sheet(
        onDismiss = onDismiss,
        title = "Clean · Estimated ${Formatters.formatBytes(totalBytes)}",
        subtitle = subtitle,
        accentColor = accent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            selectedCategories.forEach { cat ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = cat.id.title,
                        style = typography.body,
                        color = colors.ink,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = Formatters.formatBytes(cat.sizeBytes),
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Spacer(Modifier.padding(top = spacing.xs))
            InkButton(
                text = "Move to Trash · ${Formatters.formatBytes(totalBytes)}",
                testTag = "clean_confirm_execute_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.CleaningServices,
                hue = accent,
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth()
            )
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = "clean_confirm_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun categoryHue(id: CleanCategoryId): Color {
    val colors = RubidiumTheme.colors
    return when (id) {
        CleanCategoryId.JUNK_FILES -> colors.cleanHue
        CleanCategoryId.APP_CACHE -> colors.signal
        CleanCategoryId.TEMP_LOGS -> colors.hardwareHue
        CleanCategoryId.EMPTY_FOLDERS -> colors.filesHue
        CleanCategoryId.RESIDUAL_APKS -> colors.appsHue
        CleanCategoryId.LARGE_OLD_FILES -> colors.hardwareHue
        CleanCategoryId.DUPLICATE_FILES -> colors.filesHue
        CleanCategoryId.UNUSED_APPS -> colors.appsHue
        CleanCategoryId.DOWNLOAD_LEFTOVERS -> colors.cleanHue
    }
}

private fun categoryIcon(id: CleanCategoryId): ImageVector = when (id) {
    CleanCategoryId.JUNK_FILES -> Icons.Rounded.DeleteSweep
    CleanCategoryId.APP_CACHE -> Icons.Rounded.Storage
    CleanCategoryId.TEMP_LOGS -> Icons.Rounded.Terminal
    CleanCategoryId.EMPTY_FOLDERS -> Icons.Rounded.FolderOff
    CleanCategoryId.RESIDUAL_APKS -> Icons.Rounded.Android
    CleanCategoryId.LARGE_OLD_FILES -> Icons.Rounded.Inventory2
    CleanCategoryId.DUPLICATE_FILES -> Icons.Rounded.FileCopy
    CleanCategoryId.UNUSED_APPS -> Icons.Rounded.Apps
    CleanCategoryId.DOWNLOAD_LEFTOVERS -> Icons.Rounded.Downloading
}
