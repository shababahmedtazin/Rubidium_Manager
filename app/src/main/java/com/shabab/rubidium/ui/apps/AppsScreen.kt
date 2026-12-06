package com.shabab.rubidium.ui.apps

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.AppChipFilter
import com.shabab.rubidium.data.model.AppScopeTab
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ActionCapsule
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LocalDockScrollToTopEvents
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.OverlayActionCapsule
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppsScreen(
    viewModel: AppsViewModel,
    topBarCollapsed: Boolean,
    onOpenSettings: () -> Unit,
    onOpenAppDetail: (String) -> Unit,
    onOpenUsageInsights: () -> Unit,
    onOpenBackupRestore: (List<String>) -> Unit,
    onSelectionModeChanged: (Boolean) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (message: String, actionLabel: String, onAction: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    onOpenAppAnalyzer: () -> Unit = {},
    /** W7.1 — opens the usage-access explainer (PermissionRationale). */
    onRequestUsagePermission: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val scrollToTopEvents = LocalDockScrollToTopEvents.current
    val accent = colors.appsHue
    val context = LocalContext.current

    // W7.4 — the system uninstall dialog (ACTION_DELETE + EXTRA_RETURN_RESULT).
    // The ViewModel queues packages one at a time; this remembers which
    // package the open dialog is for so its result advances the queue.
    var pendingSystemUninstall by remember { mutableStateOf<String?>(null) }
    val uninstallLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        pendingSystemUninstall?.let { pkg ->
            viewModel.onSystemUninstallResult(pkg, result.resultCode == Activity.RESULT_OK)
        }
        pendingSystemUninstall = null
    }

    LaunchedEffect(scrollToTopEvents, listState, motion.isReducedMotion) {
        scrollToTopEvents?.collect { section ->
            if (section == RubidiumSection.APPS) {
                if (motion.isReducedMotion) listState.scrollToItem(0)
                else listState.animateScrollToItem(0)
            }
        }
    }

    val isSelecting by remember(uiState.selectedPackages) {
        derivedStateOf { uiState.selectedPackages.isNotEmpty() }
    }
    val filteredApps by remember(
        uiState.appsState,
        uiState.searchQuery,
        uiState.scopeTab,
        uiState.selectedChipFilter,
        uiState.sortField,
        uiState.sortDirection
    ) {
        derivedStateOf { uiState.filteredApps }
    }
    val scopeOptions = remember { AppScopeTab.entries.map { it to it.label } }

    LaunchedEffect(isSelecting) {
        onSelectionModeChanged(isSelecting)
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionModeChanged(false) }
    }

    BackHandler(
        enabled = uiState.pendingUninstallPackages != null ||
            uiState.showSortSheet ||
            isSelecting
    ) {
        when {
            uiState.pendingUninstallPackages != null -> viewModel.dismissUninstallDialog()
            uiState.showSortSheet -> viewModel.setShowSortSheet(false)
            isSelecting -> viewModel.clearSelection()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AppsEvent.ShowMessage -> onShowSnackbar(event.message)
                is AppsEvent.ShowUndo -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.undoUninstall(event.token) }
                is AppsEvent.OpenBackupWithPackages -> onOpenBackupRestore(event.packages)
                AppsEvent.NavigateBackFromDeletedDetail -> Unit
                // W7.4 — one system dialog at a time; its result advances the queue.
                is AppsEvent.RequestSystemUninstall -> {
                    pendingSystemUninstall = event.packageName
                    runCatching {
                        uninstallLauncher.launch(
                            Intent(
                                Intent.ACTION_DELETE,
                                Uri.fromParts("package", event.packageName, null)
                            ).putExtra(Intent.EXTRA_RETURN_RESULT, true)
                        )
                    }.onFailure {
                        pendingSystemUninstall = null
                        viewModel.onSystemUninstallResult(event.packageName, false)
                    }
                }
                // W7.4 — share the prepared APK file(s) via the chooser.
                is AppsEvent.ShareApks -> {
                    runCatching {
                        val intent = if (event.uris.size == 1) {
                            Intent(Intent.ACTION_SEND).apply {
                                type = "application/vnd.android.package-archive"
                                putExtra(Intent.EXTRA_STREAM, event.uris.first())
                            }
                        } else {
                            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                type = "application/vnd.android.package-archive"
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
                            "Share ${event.fileNames.size} APKs"
                        }
                        context.startActivity(Intent.createChooser(intent, title))
                    }.onFailure {
                        onShowSnackbar("Could not share APK")
                    }
                }
                // W7.4 — a cancel stops the queue; Continue resumes it.
                is AppsEvent.UninstallCancelled -> onShowUndoSnackbar(
                    "Uninstall cancelled — ${event.remainingCount} remaining",
                    "Continue"
                ) { viewModel.resumeUninstallQueue() }
            }
        }
    }

    InkLazyScaffold(
        title = stringResource(R.string.apps_title),
        overline = "${uiState.installedCount} installed · ${uiState.updatedCount} updated",
        plateHue = null,
        collapseOnScroll = !isSelecting,
        titleTestTag = "apps_top_title",
        verticalSpacing = spacing.sm,
        listState = listState,
        onOpenSettings = onOpenSettings,
        plateContent = {
            val fg = LocalContentColor.current
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Numeral(
                    value = uiState.scopedCount.toFloat(),
                    unit = "apps",
                    size = NumeralSize.DISPLAY_72,
                    color = fg
                )
                InkButton(
                    text = "App Analyzer",
                    testTag = "apps_open_analyzer_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    icon = Icons.Rounded.BarChart,
                    compact = true,
                    onClick = onOpenAppAnalyzer,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }
            Spacer(Modifier.height(spacing.md))
            Segmented(
                options = scopeOptions,
                selected = uiState.scopeTab,
                onSelect = viewModel::selectScopeTab,
                testTagPrefix = "apps_scope"
            )
            Spacer(Modifier.height(spacing.md))
            RubidiumSearchBar(
                query = uiState.searchQuery,
                onQueryChange = viewModel::updateSearch,
                placeholder = stringResource(R.string.apps_search_hint),
                inputTestTag = "apps_search_input",
                clearTestTag = "apps_clear_search_btn",
                accentColor = accent,
                containerColor = colors.surface,
                recents = uiState.recentSearches,
                suggestions = listOf("Signal", "Debug", "Termux", "System"),
                onSubmitSearch = viewModel::recordSearchQuery
            )
        },
        modifier = modifier.toolSharedBounds("tool_apps")
    ) {
        // Filter Row below Plate: leading Sort IconButton + filter Chips
        item(key = "apps_filter_pills") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                val sortIconTint = if (wcagContrastRatio(accent, colors.surface) >= 3.0f) accent else colors.ink
                IconButton(
                    onClick = { viewModel.setShowSortSheet(true) },
                    modifier = Modifier
                        .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .controlOutline(CircleShape)
                        .testTag("apps_sort_btn"),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = sortIconTint
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapVert,
                        contentDescription = "Sort apps",
                        modifier = Modifier.size(sizes.iconSize)
                    )
                }
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(AppChipFilter.entries, key = { it.name }) { filter ->
                        Chip(
                            label = filter.label,
                            selected = uiState.selectedChipFilter == filter,
                            onClick = { viewModel.toggleChipFilter(filter) },
                            testTag = "apps_filter_${filter.name.lowercase()}",
                            leadingDotColor = if (uiState.selectedChipFilter == filter) accent else null
                        )
                    }
                }
            }
        }

        // Quick Navigation to Usage Insights & Backup & Restore
        item(key = "apps_shortcuts") {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                InkButton(
                    text = stringResource(R.string.apps_usage_insights),
                    testTag = "apps_open_usage_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Insights,
                    compact = true,
                    onClick = onOpenUsageInsights
                )
                InkButton(
                    text = "Backup",
                    testTag = "apps_open_backup_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Backup,
                    compact = true,
                    onClick = { onOpenBackupRestore(emptyList()) }
                )
            }
        }

        // W7.1 — without usage access only APK sizes are known. The banner
        // says so and offers the grant flow instead of implying full sizes.
        if (!uiState.usageAccessGranted) {
            item(key = "apps_usage_banner") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Sizes show APK only — grant usage access for full storage, battery and data.",
                        style = typography.label,
                        color = colors.muted,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(spacing.sm))
                    InkButton(
                        text = "Grant access",
                        testTag = "apps_grant_usage_btn",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = onRequestUsagePermission
                    )
                }
            }
        }

        // Section Header / Sort trigger
        item(key = "apps_list_header") {
            Spacer(Modifier.height(spacing.xs))
            SectionHeader(
                title = "${filteredApps.size} Packages",
                actionLabel = "${uiState.sortField.label} · ${uiState.sortDirection.label}",
                onActionClick = { viewModel.setShowSortSheet(true) },
                actionColor = accent
            )
        }

        // W7.4 — live progress for the system-uninstall queue and for large
        // APK copies (>50 MB). Both are transient; they disappear when done.
        uiState.uninstallProgress?.let { (done, total) ->
            item(key = "apps_uninstall_progress") {
                Text(
                    text = "Uninstalling ${done + 1} of $total…",
                    style = typography.body,
                    color = colors.muted,
                    modifier = Modifier.padding(top = spacing.xs)
                )
            }
        }
        uiState.shareProgress?.let { (label, fraction) ->
            item(key = "apps_share_progress") {
                Text(
                    text = "Preparing $label… ${(fraction * 100).toInt()}%",
                    style = typography.body,
                    color = colors.muted,
                    modifier = Modifier.padding(top = spacing.xs)
                )
            }
        }

        when (val state = uiState.appsState) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "apps_state_box") {
                    StateContainer(
                        state = state,
                        onRetry = viewModel::retry,
                        accentColor = accent
                    ) {}
                }
            }
            is ResourceState.Success -> {
                if (filteredApps.isEmpty()) {
                    item(key = "apps_empty_box") {
                        EmptyState(
                            kind = EmptyStateKind.NO_RESULTS,
                            title = "No apps match filters",
                            guidance = "Clear search or toggle off active filters.",
                            accentColor = accent,
                            buttonLabel = "Reset filters",
                            buttonTestTag = "apps_empty_reset_btn",
                            onButtonClick = viewModel::resetFilters
                        )
                    }
                } else {
                    items(
                        items = filteredApps,
                        key = { it.packageName }
                    ) { app ->
                        AppSwipeableRow(
                            app = app,
                            selected = app.packageName in uiState.selectedPackages,
                            selectionMode = isSelecting,
                            onClick = {
                                if (isSelecting) {
                                    viewModel.toggleSelection(app.packageName)
                                } else {
                                    onOpenAppDetail(app.packageName)
                                }
                            },
                            onLongClick = { viewModel.toggleSelection(app.packageName) },
                            onSwipeLaunch = { viewModel.launchApp(app.packageName) },
                            onSwipeUninstall = {
                                viewModel.requestUninstall(setOf(app.packageName))
                            },
                            loadIcon = viewModel::loadAppIcon,
                            showApkOnlyLabel = !uiState.usageAccessGranted
                        )
                    }
                }
            }
        }
    }

    OverlayActionCapsule(
        visible = isSelecting &&
            uiState.pendingUninstallPackages == null &&
            !uiState.showSortSheet
    ) {
        ActionCapsule(radius = radii.panel) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalDot(color = accent)
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "${uiState.selectedPackages.size} selected",
                        style = typography.panelTitle,
                        color = colors.onDock
                    )
                }
                Chip(
                    label = "Clear",
                    selected = false,
                    onClick = viewModel::clearSelection,
                    testTag = "apps_selection_clear_btn"
                )
            }
            Spacer(Modifier.height(spacing.md))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                InkButton(
                    text = "Backup",
                    testTag = "apps_batch_backup_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Backup,
                    hue = accent,
                    onClick = viewModel::backupSelected
                )
                InkButton(
                    text = stringResource(R.string.apps_uninstall),
                    testTag = "apps_batch_uninstall_btn",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.Rounded.DeleteOutline,
                    hue = colors.danger,
                    onClick = { viewModel.requestUninstall(uiState.selectedPackages) }
                )
                InkButton(
                    text = "Share APK",
                    testTag = "apps_batch_share_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Share,
                    onClick = viewModel::shareSelectedApks
                )
            }
        }
    }

    if (uiState.showSortSheet) {
        AppsSortSheet(
            sortField = uiState.sortField,
            sortDirection = uiState.sortDirection,
            accentColor = accent,
            onSelectSort = viewModel::setSort,
            onDismiss = { viewModel.setShowSortSheet(false) }
        )
    }

    uiState.pendingUninstallPackages?.let { targets ->
        val matched = remember(targets, uiState.allApps) {
            uiState.allApps.filter { it.packageName in targets }
        }
        val names = matched.map { it.name }
        val totalBytes = matched.sumOf { it.totalSizeBytes }
        if (names.isNotEmpty()) {
            AppUninstallConfirmDialog(
                appNames = names,
                totalBytes = totalBytes,
                onConfirm = { viewModel.confirmUninstall(fromDetail = false) },
                onDismiss = viewModel::dismissUninstallDialog
            )
        }
    }

    // W7.4 — split-APK warning before sharing (base only won't install alone).
    uiState.pendingShareSplits?.let { info ->
        AppShareSplitDialog(
            splitCounts = info.splitCounts,
            onShareBase = viewModel::confirmShareBase,
            onBackupAllParts = {
                viewModel.dismissShareSplitDialog()
                viewModel.backupPackages(info.targets)
            },
            onDismiss = viewModel::dismissShareSplitDialog
        )
    }

    // W7.1 — explainer/info sheet for gated usage-data chips.
    uiState.infoSheet?.let { (title, body) ->
        InfoSheet(
            title = title,
            explanation = body,
            onDismiss = viewModel::dismissInfoSheet
        )
    }
}
