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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.power.DebloatSafety
import com.shabab.rubidium.data.power.PowerLogUndo
import com.shabab.rubidium.data.power.ShizukuDetector
import com.shabab.rubidium.data.power.ShizukuStatus
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.tokens.RubidiumColorTokens
import com.shabab.rubidium.ui.design.tokens.RubidiumSpacingTokens
import com.shabab.rubidium.ui.design.tokens.RubidiumTypographyTokens
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.now.PowerModeSheet
import com.shabab.rubidium.ui.now.probePowerEnvironment

/**
 * Power UI slice — Debloater screen (W11.2, screen 2 of 4).
 *
 * System apps only, rated by `assets/debloat_db.json`. Removal is
 * `pm uninstall -k --user 0` (reversible from History) through the
 * Shizuku user service; the screen renders nothing removable until
 * Shizuku is Ready, and falls back to the locked state if Shizuku
 * dies mid-screen — it never executes while unprivileged.
 *
 * Safety gating lives in the ViewModel ([DebloatRow.removable]):
 * Recommended/Advanced are selectable, Expert needs the exact
 * package name typed (case-sensitive, second confirm), Unsafe and
 * unverified entries are never selectable, and unknown system apps
 * show as "Not rated" (not removable by default).
 */
@Composable
fun DebloaterScreen(
    viewModel: DebloaterViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (String, String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Shizuku gating (same pattern as PowerSection): the detector is
    // live only while this screen is composed; leaving stops it.
    val detector = remember(appContext) { ShizukuDetector.get(appContext) }
    val status by detector.status.collectAsStateWithLifecycle()
    DisposableEffect(detector) {
        detector.start()
        onDispose { detector.stop() }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DebloaterEvent.ShowMessage -> onShowSnackbar(event.message)
                is DebloaterEvent.ShowUndo -> onShowUndoSnackbar(
                    event.message,
                    "Restore"
                ) { viewModel.restorePackage(event.packageName) }
            }
        }
    }

    BackHandler {
        if (uiState.pendingRemove != null) viewModel.dismissRemoveDialog() else onBack()
    }

    var showSetupSheet by rememberSaveable { mutableStateOf(false) }

    InkLazyScaffold(
        title = "Debloater",
        overline = "System apps, rated",
        plateHue = colors.hardwareHue,
        titleTestTag = "debloater_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "debloater_back_btn",
                onClick = onBack
            )
        },
        modifier = modifier.testTag("debloater_screen")
    ) {
        if (status !is ShizukuStatus.Ready) {
            item(key = "debloater_locked") {
                Panel(
                    contentPadding = spacing.cardPadding,
                    testTag = "debloater_locked_panel"
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = colors.muted,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Needs Shizuku",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                        }
                        Text(
                            text = "Removing system apps needs Shizuku running with " +
                                "permission granted. Set it up, then come back — " +
                                "nothing here runs without it.",
                            style = typography.body,
                            color = colors.muted
                        )
                        InkButton(
                            text = "Set up power mode",
                            testTag = "debloater_setup_button",
                            variant = InkButtonVariant.INK,
                            onClick = { showSetupSheet = true }
                        )
                    }
                }
            }
        } else {
            debloaterContentItems(
                uiState = uiState,
                viewModel = viewModel,
                colors = colors,
                spacing = spacing,
                typography = typography
            )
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

    val pending = uiState.pendingRemove
    if (pending != null) {
        val entry = pending.entry
        if (entry != null && pending.needsTypedConfirmation) {
            // Expert: second confirm — the exact package name, typed.
            // Confirm stays disabled until it matches case-sensitively;
            // the ViewModel re-checks on confirm (defense in depth).
            Dialog(
                title = "Remove ${pending.label}?",
                subtitle = "Expert — type the exact package name to confirm",
                onDismiss = { viewModel.dismissRemoveDialog() },
                confirmButton = {
                    InkButton(
                        text = "Remove",
                        testTag = "debloater_expert_confirm",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.danger,
                        enabled = uiState.expertTypedText == pending.packageName,
                        onClick = { viewModel.confirmRemove() }
                    )
                },
                dismissButton = {
                    InkButton(
                        text = "Cancel",
                        testTag = "debloater_expert_cancel",
                        variant = InkButtonVariant.QUIET,
                        onClick = { viewModel.dismissRemoveDialog() }
                    )
                }
            ) {
                Text(
                    text = entry.description,
                    style = typography.body,
                    color = colors.muted
                )
                OutlinedTextField(
                    value = uiState.expertTypedText,
                    onValueChange = { viewModel.setExpertTypedText(it) },
                    label = { Text("Package name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Type exactly: ${pending.packageName}",
                    style = typography.label,
                    color = colors.muted
                )
                Text(
                    text = "You can restore it from History.",
                    style = typography.label,
                    color = colors.muted
                )
            }
        } else if (entry != null) {
            Dialog(
                title = "Remove ${pending.label}?",
                message = "${entry.safety.label} · ${entry.description}\n\n" +
                    "You can restore it from History.",
                confirmLabel = "Remove",
                onConfirm = { viewModel.confirmRemove() },
                onDismiss = { viewModel.dismissRemoveDialog() },
                accentColor = colors.danger,
                confirmTestTag = "debloater_remove_confirm",
                dismissTestTag = "debloater_remove_cancel"
            )
        }
    }
}

private fun LazyListScope.debloaterContentItems(
    uiState: DebloaterUiState,
    viewModel: DebloaterViewModel,
    colors: RubidiumColorTokens,
    spacing: RubidiumSpacingTokens,
    typography: RubidiumTypographyTokens
) {
    // Computed fresh each composition: the option lists are tiny
    // (2 tabs, 3 filters), so no remember is needed — and these
    // helpers are plain LazyListScope functions, not @Composable, so
    // remember would not compile here.
    val tabOptions = DebloatTab.entries.map { it to it.label }
    item(key = "debloater_tabs") {
        Segmented(
            options = tabOptions,
            selected = uiState.selectedTab,
            onSelect = viewModel::selectTab,
            testTagPrefix = "debloater_tab"
        )
    }

    when (uiState.selectedTab) {
        DebloatTab.APPS -> debloaterAppsItems(uiState, viewModel, colors, spacing, typography)
        DebloatTab.HISTORY -> debloaterHistoryItems(uiState, viewModel, colors, spacing, typography)
    }
}

private fun LazyListScope.debloaterAppsItems(
    uiState: DebloaterUiState,
    viewModel: DebloaterViewModel,
    // Theme tokens are passed in: these helpers are plain LazyListScope
    // functions, not @Composable, so RubidiumTheme.* getters (which are
    // @Composable) cannot be read here.
    colors: RubidiumColorTokens,
    spacing: RubidiumSpacingTokens,
    typography: RubidiumTypographyTokens
) {
    item(key = "debloater_search") {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            label = { Text("Search apps") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }

    val filterOptions = DebloatFilter.entries.map { it to it.label }
    item(key = "debloater_filters") {
        Segmented(
            options = filterOptions,
            selected = uiState.filter,
            onSelect = viewModel::setFilter,
            testTagPrefix = "debloater_filter"
        )
    }

    if (uiState.dbLoadError != null) {
        item(key = "debloater_db_error") {
            Panel(contentPadding = spacing.cardPadding) {
                Text(
                    text = "Rating list could not be loaded: ${uiState.dbLoadError}. " +
                        "Every system app shows as Not rated.",
                    style = typography.body,
                    color = colors.warn
                )
            }
        }
    }

    // Honest empty state: the shipped DB is an unverified seed (the
    // UAD-ng list is GPL-3.0 and was not imported — see
    // docs/debloat-sources.md), so nothing is removable yet. Say so
    // plainly instead of letting the list look broken.
    if (uiState.dbLoadError == null && uiState.removableCount == 0 &&
        uiState.rows.isNotEmpty()
    ) {
        item(key = "debloater_seed_note") {
            Panel(contentPadding = spacing.cardPadding) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = "Nothing is removable yet",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = "The rating list is an unverified seed — no trusted " +
                            "source rates these apps yet, so every entry stays " +
                            "locked. Removal unlocks when a verified list lands.",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
        }
    }

    if (uiState.dbRejectedCount > 0) {
        item(key = "debloater_db_rejected") {
            Text(
                text = "Database: ${uiState.dbEntryCount} entries, " +
                    "${uiState.dbRejectedCount} malformed rows skipped.",
                style = typography.label,
                color = colors.muted
            )
        }
    }

    when (val appsState = uiState.appsState) {
        is ResourceState.Loading -> {
            item(key = "debloater_loading") {
                Text(
                    text = "Loading system apps…",
                    style = typography.body,
                    color = colors.muted
                )
            }
        }
        is ResourceState.Error -> {
            item(key = "debloater_apps_error") {
                Panel(contentPadding = spacing.cardPadding) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Text(
                            text = "Could not load apps: ${appsState.message}",
                            style = typography.body,
                            color = colors.warn
                        )
                        InkButton(
                            text = "Retry",
                            testTag = "debloater_retry",
                            variant = InkButtonVariant.QUIET,
                            onClick = { viewModel.retry() }
                        )
                    }
                }
            }
        }
        is ResourceState.Success -> {
            if (uiState.visibleRows.isEmpty()) {
                item(key = "debloater_empty") {
                    EmptyState(
                        title = "No apps match",
                        subtitle = if (uiState.rows.isEmpty()) {
                            "No system apps found on this phone."
                        } else {
                            "Try a different search or filter."
                        }
                    )
                }
            } else {
                item(key = "debloater_counts") {
                    Text(
                        text = "${uiState.rows.size} system apps · " +
                            "${uiState.removableCount} removable · " +
                            "${uiState.notRatedCount} not rated",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                uiState.visibleRows.forEach { row ->
                    item(key = "debloater_row_${row.packageName}") {
                        DebloatRowCard(
                            row = row,
                            busy = row.packageName in uiState.busyPackages,
                            onRemove = { viewModel.requestRemove(row) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DebloatRowCard(
    row: DebloatRow,
    busy: Boolean,
    onRemove: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(
        contentPadding = spacing.cardPadding,
        testTag = "debloater_row_${row.packageName}"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.label,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = safetyPillText(row),
                    style = typography.label,
                    color = safetyPillColor(row, colors)
                )
            }
            Text(
                text = row.packageName,
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val entry = row.entry
            if (entry != null) {
                Text(
                    text = entry.description,
                    style = typography.body,
                    color = colors.muted
                )
            }
            // The real reason this row cannot be removed, when it
            // cannot — never a bare disabled button.
            if (!row.removable && row.blockReason != null) {
                Text(
                    text = row.blockReason,
                    style = typography.label,
                    color = if (entry == null) colors.muted else colors.warn
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InkButton(
                    text = if (busy) "Removing…" else "Remove",
                    testTag = "debloater_remove_${row.packageName}",
                    variant = InkButtonVariant.QUIET,
                    enabled = row.removable && !busy,
                    onClick = onRemove
                )
            }
        }
    }
}

/** "Recommended" / "Advanced · Unverified" / "Not rated" / "Protected". */
private fun safetyPillText(row: DebloatRow): String {
    if (row.isProtected) return "Protected"
    val entry = row.entry ?: return "Not rated"
    val verified = if (entry.verified) "" else " · Unverified"
    return "${entry.safety.label}$verified"
}

private fun safetyPillColor(row: DebloatRow, colors: RubidiumColorTokens): Color {
    if (row.isProtected) return colors.muted
    val entry = row.entry ?: return colors.muted
    if (!entry.verified) return colors.muted
    return when (entry.safety) {
        DebloatSafety.RECOMMENDED -> colors.cleanHue
        DebloatSafety.ADVANCED -> colors.warn
        DebloatSafety.EXPERT -> colors.danger
        DebloatSafety.UNSAFE -> colors.danger
    }
}

private fun LazyListScope.debloaterHistoryItems(
    uiState: DebloaterUiState,
    viewModel: DebloaterViewModel,
    // Theme tokens are passed in: these helpers are plain LazyListScope
    // functions, not @Composable, so RubidiumTheme.* getters (which are
    // @Composable) cannot be read here.
    colors: RubidiumColorTokens,
    spacing: RubidiumSpacingTokens,
    typography: RubidiumTypographyTokens
) {
    if (uiState.history.isEmpty()) {
        item(key = "debloater_history_empty") {
            EmptyState(
                title = "No removals yet",
                subtitle = "Apps you remove (and restore) will be listed here " +
                    "with a Restore button."
            )
        }
        return
    }

    uiState.history.forEach { logRow ->
        item(key = "debloater_history_${logRow.id}") {
            val undo = logRow.undoCommand?.let { PowerLogUndo.parse(it) }
            val packageName = logRow.args.substringAfterLast(" ").trim()
            val action = if (logRow.command == "pm-uninstall-keep-data") {
                "Removed"
            } else {
                "Restored"
            }
            Panel(
                contentPadding = spacing.cardPadding,
                testTag = "debloater_history_${logRow.id}"
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$action $packageName",
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = Formatters.formatDateTime(logRow.ts),
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Text(
                        text = logRow.result,
                        style = typography.label,
                        color = colors.muted
                    )
                    // No Restore button when the undo cannot be parsed
                    // — an unrecognised string is never executed.
                    if (undo != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            InkButton(
                                text = "Restore",
                                testTag = "debloater_history_restore_${logRow.id}",
                                variant = InkButtonVariant.QUIET,
                                enabled = logRow.id !in uiState.restoringIds,
                                onClick = { viewModel.restoreFromHistory(logRow) }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(spacing.xs))
        }
    }
}
