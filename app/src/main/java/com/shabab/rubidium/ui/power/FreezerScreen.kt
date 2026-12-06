package com.shabab.rubidium.ui.power

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.power.FreezerAppRow
import com.shabab.rubidium.data.power.FreezerFilter
import com.shabab.rubidium.data.power.PowerLogUndo
import com.shabab.rubidium.data.power.ShizukuDetector
import com.shabab.rubidium.data.power.ShizukuStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.now.PowerModeSheet
import com.shabab.rubidium.ui.now.probePowerEnvironment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FreezerTab(val label: String) {
    APPS("Apps"),
    HISTORY("History")
}

/**
 * Power UI slice — Freezer screen (W11.2 item 1).
 *
 * Shizuku-gated like the Home Power section: content renders only
 * while [ShizukuStatus.Ready]; otherwise a locked panel opens the
 * setup sheet. If Shizuku dies mid-screen the status flow flips and
 * the screen falls back to the locked state — no crash, and no exec
 * keeps running: the ViewModel's batch stops on the transport
 * failure and reports which items succeeded.
 *
 * The screen itself never executes a command: every action goes
 * through the ViewModel, and every undo travels through the
 * [onShowUndoSnackbar] callback.
 */
@Composable
fun FreezerScreen(
    viewModel: FreezerViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (String, String, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val detector = remember(appContext) { ShizukuDetector.get(appContext) }
    val status by detector.status.collectAsStateWithLifecycle()
    DisposableEffect(detector) {
        detector.start()
        onDispose { detector.stop() }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showSetupSheet by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(FreezerTab.APPS) }

    BackHandler {
        when {
            uiState.pendingAction != null -> viewModel.dismissPendingAction()
            showSetupSheet -> showSetupSheet = false
            uiState.selectionMode -> viewModel.setSelectionMode(false)
            else -> onBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FreezerEvent.ShowMessage -> onShowSnackbar(event.message)
                is FreezerEvent.ShowUndo -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.executeUndo(event.undoCommands) }
            }
        }
    }

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.appsHue

    InkLazyScaffold(
        title = "Freezer",
        overline = "Pause apps without uninstalling",
        plateHue = accent,
        titleTestTag = "freezer_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "freezer_back_btn",
                onClick = onBack
            )
        }
    ) {
        if (status !is ShizukuStatus.Ready) {
            item(key = "freezer_locked") {
                Panel(
                    contentPadding = spacing.cardPadding,
                    testTag = "freezer_locked_panel"
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.Lock,
                            shape = RubidiumShape.COOKIE_9,
                            hue = accent,
                            contentDescription = "Locked",
                            size = sizes.shapeTileSmall
                        )
                        Text(
                            text = "Needs Shizuku",
                            style = typography.title,
                            color = colors.ink
                        )
                        Text(
                            text = "Freezing pauses apps with Shizuku. " +
                                "Set up power mode first — Shizuku must be running " +
                                "and Rubidium authorized.",
                            style = typography.body,
                            color = colors.muted
                        )
                        InkButton(
                            text = "Set up power mode",
                            testTag = "freezer_setup_button",
                            variant = InkButtonVariant.INK,
                            onClick = { showSetupSheet = true }
                        )
                    }
                }
            }
        } else {
            item(key = "freezer_tabs") {
                Segmented(
                    options = FreezerTab.entries.map { it to it.label },
                    selected = tab,
                    onSelect = { tab = it },
                    testTagPrefix = "freezer_tab"
                )
            }

            when (tab) {
                FreezerTab.APPS -> freezerAppsItems(
                    uiState = uiState,
                    onQueryChange = viewModel::setQuery,
                    onFilterChange = viewModel::setFilter,
                    onToggleSelectionMode = {
                        viewModel.setSelectionMode(!uiState.selectionMode)
                    },
                    onSelectAllOrClear = viewModel::selectAllVisibleOrClear,
                    onToggleSelect = viewModel::toggleSelect,
                    onRequestFreeze = viewModel::requestFreeze,
                    onRequestUnfreeze = viewModel::requestUnfreeze,
                    onStartBatchFreeze = viewModel::startBatchFreeze,
                    onCancelBatch = viewModel::cancelBatch,
                    onClearSelection = viewModel::clearSelection,
                    onRetry = viewModel::retry
                )
                FreezerTab.HISTORY -> freezerHistoryItems(
                    uiState = uiState,
                    onRestore = viewModel::restoreHistory
                )
            }
        }
    }

    if (showSetupSheet) {
        PowerModeSheet(
            status = probePowerEnvironment(appContext, status),
            detector = detector,
            onDismiss = { showSetupSheet = false },
            onFeedback = onShowSnackbar
        )
    }

    // Confirm dialog — the freeze message is the prompt's exact text.
    uiState.pendingAction?.let { action ->
        Dialog(
            title = if (action.freeze) {
                "Freeze ${action.appName}?"
            } else {
                "Unfreeze ${action.appName}?"
            },
            message = if (action.freeze) {
                "Frozen apps stop running and disappear from the launcher; unfreeze any time"
            } else {
                "This app will run again and reappear in the launcher."
            },
            confirmLabel = if (action.freeze) "Freeze" else "Unfreeze",
            onConfirm = { viewModel.confirmPendingAction() },
            onDismiss = { viewModel.dismissPendingAction() },
            accentColor = accent,
            confirmTestTag = "freezer_confirm_dialog_confirm",
            dismissTestTag = "freezer_confirm_dialog_dismiss"
        )
    }
}

private fun LazyListScope.freezerAppsItems(
    uiState: FreezerUiState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (FreezerFilter) -> Unit,
    onToggleSelectionMode: () -> Unit,
    onSelectAllOrClear: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onRequestFreeze: (String) -> Unit,
    onRequestUnfreeze: (String) -> Unit,
    onStartBatchFreeze: () -> Unit,
    onCancelBatch: () -> Unit,
    onClearSelection: () -> Unit,
    onRetry: () -> Unit
) {
    item(key = "freezer_search") {
        RubidiumSearchBar(
            query = uiState.query,
            onQueryChange = onQueryChange,
            placeholder = "Search apps",
            inputTestTag = "freezer_search"
        )
    }

    item(key = "freezer_filters") {
        val spacing = RubidiumTheme.spacing
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            FreezerFilter.entries.forEach { filter ->
                Chip(
                    label = filter.label,
                    selected = uiState.filter == filter,
                    onClick = { onFilterChange(filter) },
                    testTag = "freezer_filter_${filter.name.lowercase()}"
                )
            }
        }
    }

    item(key = "freezer_summary") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${uiState.totalCount} apps · ${uiState.frozenCount} frozen",
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = if (uiState.selectionMode) "Done" else "Select",
                testTag = "freezer_selection_mode_btn",
                variant = InkButtonVariant.QUIET,
                compact = true,
                onClick = onToggleSelectionMode
            )
        }
        if (uiState.disabledListError != null) {
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = uiState.disabledListError,
                style = typography.label,
                color = colors.warn
            )
        }
    }

    uiState.batchProgress?.let { progress ->
        item(key = "freezer_batch_progress") {
            val colors = RubidiumTheme.colors
            val spacing = RubidiumTheme.spacing
            val typography = RubidiumTheme.typography
            Panel(
                contentPadding = spacing.cardPadding,
                testTag = "freezer_batch_progress"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Freezing ${progress.done + 1} of ${progress.total} — ${progress.currentLabel}",
                        style = typography.panelTitle,
                        color = colors.ink,
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Cancel",
                        testTag = "freezer_batch_cancel",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = onCancelBatch
                    )
                }
            }
        }
    }

    if (uiState.selectionMode && uiState.selectedPackages.isNotEmpty()) {
        item(key = "freezer_batch_bar") {
            val spacing = RubidiumTheme.spacing
            Panel(
                contentPadding = spacing.cardPadding,
                testTag = "freezer_batch_bar"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InkButton(
                        text = "Freeze ${uiState.selectedPackages.size} selected",
                        testTag = "freezer_batch_freeze",
                        variant = InkButtonVariant.SIGNAL,
                        hue = RubidiumTheme.colors.appsHue,
                        compact = true,
                        onClick = onStartBatchFreeze,
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Clear",
                        testTag = "freezer_batch_clear",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = onClearSelection
                    )
                }
            }
        }
    }

    if (uiState.selectionMode) {
        item(key = "freezer_select_all") {
            Row(modifier = Modifier.fillMaxWidth()) {
                InkButton(
                    text = "Select all visible",
                    testTag = "freezer_select_all",
                    variant = InkButtonVariant.TEXT,
                    compact = true,
                    onClick = onSelectAllOrClear
                )
            }
        }
    }

    when (val appsState = uiState.appsState) {
        is ResourceState.Loading -> {
            item(key = "freezer_loading") {
                Panel(testTag = "freezer_loading") {
                    Text(
                        text = "Loading apps…",
                        style = RubidiumTheme.typography.body,
                        color = RubidiumTheme.colors.muted
                    )
                }
            }
        }
        is ResourceState.Error -> {
            item(key = "freezer_error") {
                EmptyState(
                    kind = EmptyStateKind.NOTHING_HERE_YET,
                    title = "Could not load apps",
                    guidance = appsState.message,
                    buttonLabel = "Retry",
                    onButtonClick = onRetry
                )
            }
        }
        is ResourceState.Success -> {
            if (uiState.rows.isEmpty()) {
                item(key = "freezer_empty") {
                    EmptyState(
                        kind = if (uiState.query.isBlank() && uiState.filter == FreezerFilter.ALL) {
                            EmptyStateKind.NOTHING_HERE_YET
                        } else {
                            EmptyStateKind.NO_RESULTS
                        },
                        title = if (uiState.query.isBlank() && uiState.filter == FreezerFilter.ALL) {
                            "No apps yet"
                        } else {
                            "No results"
                        },
                        guidance = if (uiState.query.isBlank() && uiState.filter == FreezerFilter.ALL) {
                            "Apps will appear here once the list loads."
                        } else {
                            "Try clearing your search or turning off filters."
                        },
                        buttonLabel = if (uiState.query.isBlank() && uiState.filter == FreezerFilter.ALL) {
                            null
                        } else {
                            "Reset filters"
                        },
                        onButtonClick = if (uiState.query.isBlank() && uiState.filter == FreezerFilter.ALL) {
                            null
                        } else {
                            { onQueryChange(""); onFilterChange(FreezerFilter.ALL) }
                        }
                    )
                }
            } else {
                items(
                    items = uiState.rows,
                    key = { it.packageName }
                ) { row ->
                    FreezerAppRowItem(
                        row = row,
                        selected = row.packageName in uiState.selectedPackages,
                        selectionMode = uiState.selectionMode,
                        busy = row.packageName in uiState.busyPackages,
                        batchRunning = uiState.batchProgress != null,
                        onToggleSelect = { onToggleSelect(row.packageName) },
                        onRequestFreeze = { onRequestFreeze(row.packageName) },
                        onRequestUnfreeze = { onRequestUnfreeze(row.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FreezerAppRowItem(
    row: FreezerAppRow,
    selected: Boolean,
    selectionMode: Boolean,
    busy: Boolean,
    batchRunning: Boolean,
    onToggleSelect: () -> Unit,
    onRequestFreeze: () -> Unit,
    onRequestUnfreeze: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val selectable = selectionMode && !row.isProtected

    Panel(
        contentPadding = spacing.cardPadding,
        onClick = if (selectable) onToggleSelect else null,
        testTag = "freezer_row_${row.packageName}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.RadioButtonUnchecked
                    },
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = when {
                        row.isProtected -> colors.muted
                        selected -> colors.signal
                        else -> colors.muted
                    },
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.name,
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (row.isFrozen) {
                        Spacer(Modifier.size(spacing.sm))
                        SignalDot(color = colors.cleanHue)
                        Spacer(Modifier.size(spacing.xs))
                        Text(
                            text = "Frozen",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
                Text(
                    text = "${row.packageName} · ${row.versionName}",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = if (row.isSystem) "System" else "User",
                        style = typography.label,
                        color = colors.muted
                    )
                    if (row.isProtected) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Protected",
                            tint = colors.muted,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Protected",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }
            if (!selectionMode) {
                if (row.isFrozen) {
                    InkButton(
                        text = "Unfreeze",
                        testTag = "freezer_unfreeze_${row.packageName}",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        enabled = !row.isProtected && !busy && !batchRunning,
                        onClick = onRequestUnfreeze
                    )
                } else {
                    InkButton(
                        text = "Freeze",
                        testTag = "freezer_freeze_${row.packageName}",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.appsHue,
                        compact = true,
                        enabled = !row.isProtected && !busy && !batchRunning,
                        onClick = onRequestFreeze
                    )
                }
            }
        }
    }
}

private fun LazyListScope.freezerHistoryItems(
    uiState: FreezerUiState,
    onRestore: (com.shabab.rubidium.data.local.PowerLogEntity) -> Unit
) {
    if (uiState.history.isEmpty()) {
        item(key = "freezer_history_empty") {
            EmptyState(
                kind = EmptyStateKind.NOTHING_HERE_YET,
                title = "No freezer history yet",
                guidance = "Freeze or unfreeze an app and it will be recorded here with a Restore button."
            )
        }
        return
    }
    items(
        items = uiState.history,
        key = { it.id }
    ) { row ->
        FreezerHistoryRowItem(
            row = row,
            restoring = row.id in uiState.restoringRowIds,
            onRestore = { onRestore(row) }
        )
    }
}

@Composable
private fun FreezerHistoryRowItem(
    row: com.shabab.rubidium.data.local.PowerLogEntity,
    restoring: Boolean,
    onRestore: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    // Only rows whose stored undo parses get a Restore button — an
    // unparsed string is never executed.
    val canRestore = remember(row.undoCommand) {
        row.undoCommand?.let { PowerLogUndo.parse(it) } != null
    }
    val actionLabel = when (row.command) {
        "pm-disable-user" -> "Frozen"
        "pm-enable" -> "Unfrozen"
        else -> row.command
    }
    val packageName = row.args.substringAfterLast(" ").ifBlank { row.args }
    val timeText = remember(row.ts) {
        SimpleDateFormat("d MMM yyyy · HH:mm", Locale.US).format(Date(row.ts))
    }

    Panel(
        contentPadding = spacing.cardPadding,
        testTag = "freezer_history_row_${row.id}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = actionLabel,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.size(spacing.sm))
                    SignalDot(
                        color = if (row.command == "pm-disable-user") {
                            colors.appsHue
                        } else {
                            colors.cleanHue
                        }
                    )
                }
                Text(
                    text = packageName,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$timeText · ${row.result}",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (canRestore) {
                InkButton(
                    text = "Restore",
                    testTag = "freezer_history_restore_${row.id}",
                    variant = InkButtonVariant.QUIET,
                    compact = true,
                    enabled = !restoring,
                    onClick = onRestore
                )
            }
        }
    }
}
