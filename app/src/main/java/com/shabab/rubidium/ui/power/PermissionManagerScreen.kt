package com.shabab.rubidium.ui.power

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.power.AppOpsMode
import com.shabab.rubidium.data.power.AppOpsRow
import com.shabab.rubidium.data.power.CommandValidator
import com.shabab.rubidium.data.power.PermissionRow
import com.shabab.rubidium.data.power.PermissionGrantState
import com.shabab.rubidium.data.power.SecureSettingsPlanner
import com.shabab.rubidium.data.power.ShizukuDetector
import com.shabab.rubidium.data.power.ShizukuStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.now.PowerModeSheet
import com.shabab.rubidium.ui.now.probePowerEnvironment

/**
 * Power UI slice — Permission manager (W11.3): Permissions |
 * AppOps | Toggles. Mirrors [com.shabab.rubidium.ui.power.FreezerScreen]:
 * the scaffold always renders; when Shizuku is not Ready the
 * content is a locked panel (the setup sheet opens from it), and
 * content renders only when [ShizukuStatus.Ready]. If Shizuku dies
 * mid-screen the status flow flips back to the locked panel —
 * nothing keeps executing and nothing crashes.
 *
 * The 15 s auto-revert timer is cancelled when this screen leaves
 * composition: [DisposableEffect.onDispose] calls
 * [PermissionManagerViewModel.onScreenLeft], which reverts an
 * unconfirmed density/size change immediately.
 */
@Composable
fun PermissionManagerScreen(
    viewModel: PermissionManagerViewModel,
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
    DisposableEffect(viewModel) {
        onDispose { viewModel.onScreenLeft() }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showSetupSheet by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(PermManTab.PERMISSIONS) }

    BackHandler {
        when {
            uiState.pendingConfirm != null -> viewModel.dismissPendingConfirm()
            showSetupSheet -> showSetupSheet = false
            uiState.pendingDisplayChange != null -> viewModel.cancelDisplayChange()
            else -> onBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PermissionManagerEvent.ShowMessage -> onShowSnackbar(event.message)
                is PermissionManagerEvent.ShowUndo -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.executeUndo(event.undoCommands) }
            }
        }
    }

    LaunchedEffect(tab) {
        when (tab) {
            PermManTab.APP_OPS -> viewModel.onAppOpsTabShown()
            PermManTab.TOGGLES -> viewModel.refreshToggles()
            PermManTab.PERMISSIONS -> Unit
        }
    }

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.cleanHue

    InkLazyScaffold(
        title = "Permission manager",
        overline = "Power · Shizuku",
        plateHue = accent,
        titleTestTag = "permman_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "permman_back_btn",
                onClick = onBack
            )
        }
    ) {
        if (status !is ShizukuStatus.Ready) {
            item(key = "permman_locked") {
                Panel(
                    contentPadding = spacing.cardPadding,
                    testTag = "permman_locked_panel"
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
                            text = "Granting and revoking permissions needs Shizuku. " +
                                "Set up power mode first — Shizuku must be running " +
                                "and Rubidium authorized.",
                            style = typography.body,
                            color = colors.muted
                        )
                        InkButton(
                            text = "Set up power mode",
                            testTag = "permman_setup_button",
                            variant = InkButtonVariant.INK,
                            onClick = { showSetupSheet = true }
                        )
                    }
                }
            }
        } else {
            item(key = "permman_tabs") {
                Segmented(
                    options = PermManTab.entries.map { it to it.label },
                    selected = tab,
                    onSelect = { tab = it },
                    testTagPrefix = "permman_tab"
                )
            }

            when (tab) {
                PermManTab.PERMISSIONS -> permissionsTabItems(
                    uiState = uiState,
                    onQueryChange = viewModel::setQuery,
                    onSelectApp = viewModel::selectApp,
                    onRequestChange = viewModel::requestPermissionChange,
                    onRetry = viewModel::reloadSelectedApp
                )
                PermManTab.APP_OPS -> appOpsTabItems(
                    uiState = uiState,
                    onQueryChange = viewModel::setQuery,
                    onSelectApp = viewModel::selectApp,
                    onRequestChange = viewModel::requestAppOpsChange,
                    onRetry = viewModel::reloadSelectedApp,
                    onRefreshOverview = viewModel::refreshOverview
                )
                PermManTab.TOGGLES -> togglesTabItems(
                    uiState = uiState,
                    onRequestGrant = viewModel::requestGrantWriteSecure,
                    onSetAnimationScale = viewModel::setAnimationScale,
                    onSetShowTouches = viewModel::setShowTouches,
                    onSetPointerLocation = viewModel::setPointerLocation,
                    onSetStayAwake = viewModel::setStayAwake,
                    onResetSetting = viewModel::resetSetting,
                    onApplyDensityPercent = viewModel::applyDensityPercent,
                    onApplySizePercent = viewModel::applySizePercent,
                    onResetDensity = viewModel::resetDensity,
                    onResetSize = viewModel::resetSize,
                    onRequestResetAll = viewModel::requestResetAll,
                    onOpenWriteSettings = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${appContext.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        appContext.startActivity(intent)
                    }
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

    uiState.pendingConfirm?.let { pending ->
        when (pending) {
            is PendingConfirm.PermissionChange -> Dialog(
                title = if (pending.grant) {
                    "Grant ${shortPermissionName(pending.perm)}?"
                } else {
                    "Revoke ${shortPermissionName(pending.perm)}?"
                },
                message = if (pending.grant) {
                    "This grants ${pending.perm} to ${pending.appName} " +
                        "with pm grant. You can undo it right after."
                } else {
                    "This revokes ${pending.perm} from ${pending.appName} " +
                        "with pm revoke. You can undo it right after."
                },
                confirmLabel = if (pending.grant) "Grant" else "Revoke",
                onConfirm = viewModel::confirmPending,
                onDismiss = viewModel::dismissPendingConfirm,
                confirmTestTag = "permman_confirm"
            )
            is PendingConfirm.AppOpsChange -> Dialog(
                title = "Change ${pending.op}?",
                message = "This sets ${pending.op} to ${pending.newMode.modeName} " +
                    "for ${pending.appName} (was ${pending.previousMode.modeName}). " +
                    "You can undo it right after.",
                confirmLabel = "Change",
                onConfirm = viewModel::confirmPending,
                onDismiss = viewModel::dismissPendingConfirm,
                confirmTestTag = "permman_confirm"
            )
            is PendingConfirm.GrantWriteSecure -> Dialog(
                title = "Grant access to secure settings?",
                message = "Rubidium needs Android's WRITE_SECURE_SETTINGS permission " +
                    "once, so it can change animation speed, touch dots and " +
                    "similar developer settings directly on this phone. The " +
                    "permission is granted through Shizuku (shell) and never " +
                    "leaves your phone.",
                confirmLabel = "Grant access",
                onConfirm = viewModel::confirmPending,
                onDismiss = viewModel::dismissPendingConfirm,
                confirmTestTag = "permman_confirm"
            )
            is PendingConfirm.ResetAll -> Dialog(
                title = "Reset all changes made by Rubidium?",
                message = "Restores animation scales to 1, show touches off, " +
                    "pointer location off, stay-awake off, and resets density " +
                    "and size. Settings Rubidium never touched are left alone.",
                confirmLabel = "Reset all",
                onConfirm = viewModel::confirmPending,
                onDismiss = viewModel::dismissPendingConfirm,
                confirmTestTag = "permman_confirm"
            )
        }
    }

    // "Keep this setting?" — dismissing (Back / outside tap /
    // "Revert now") reverts immediately instead of at the deadline.
    uiState.pendingDisplayChange?.let { pending ->
        val colors2 = RubidiumTheme.colors
        val typography2 = RubidiumTheme.typography
        Dialog(
            title = "Keep this setting?",
            onDismiss = viewModel::cancelDisplayChange,
            subtitle = "${pending.label} — reverts by itself in " +
                "${pending.secondsLeft} s unless you keep it.",
            confirmButton = {
                InkButton(
                    text = "Keep",
                    testTag = "permman_keep_display",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors2.cleanHue,
                    onClick = viewModel::confirmDisplayChange
                )
            },
            dismissButton = {
                InkButton(
                    text = "Revert now",
                    testTag = "permman_revert_display",
                    variant = InkButtonVariant.QUIET,
                    onClick = viewModel::cancelDisplayChange
                )
            }
        ) {
            Text(
                text = "A wrong density or size can make the phone hard to " +
                    "use, so an unconfirmed change never sticks.",
                style = typography2.body,
                color = colors2.muted
            )
        }
    }
}

private fun shortPermissionName(name: String): String = name.substringAfterLast('.')

/** Cross-app overview groups (op → plain-language label). */
private val OVERVIEW_GROUPS = listOf(
    "SYSTEM_ALERT_WINDOW" to "Can draw over other apps",
    "WRITE_SETTINGS" to "Can change system settings",
    "GET_USAGE_STATS" to "Can read usage stats",
    "REQUEST_INSTALL_PACKAGES" to "Can install unknown apps"
)

private fun LazyListScope.appPickerItems(
    uiState: PermissionManagerUiState,
    onQueryChange: (String) -> Unit,
    onSelectApp: (String) -> Unit,
    keyPrefix: String
) {
    item(key = "${keyPrefix}_search") {
        RubidiumSearchBar(
            query = uiState.query,
            onQueryChange = onQueryChange,
            placeholder = "Search apps",
            inputTestTag = "${keyPrefix}_search"
        )
    }

    when (val appsState = uiState.appsState) {
        is com.shabab.rubidium.data.model.ResourceState.Loading -> {
            item(key = "${keyPrefix}_loading") {
                Panel(testTag = "${keyPrefix}_loading") {
                    Text(
                        text = "Loading apps…",
                        style = RubidiumTheme.typography.body,
                        color = RubidiumTheme.colors.muted
                    )
                }
            }
        }
        is com.shabab.rubidium.data.model.ResourceState.Error -> {
            item(key = "${keyPrefix}_error") {
                Panel(testTag = "${keyPrefix}_error") {
                    Text(
                        text = "Could not load apps: ${appsState.message}",
                        style = RubidiumTheme.typography.body,
                        color = RubidiumTheme.colors.muted
                    )
                }
            }
        }
        is com.shabab.rubidium.data.model.ResourceState.Success -> {
            if (uiState.filteredApps.isEmpty()) {
                item(key = "${keyPrefix}_no_results") {
                    EmptyState(
                        kind = EmptyStateKind.NO_RESULTS,
                        title = "No apps match",
                        guidance = "Try a different search."
                    )
                }
            } else {
                items(
                    items = uiState.filteredApps,
                    key = { "${keyPrefix}_app_${it.packageName}" }
                ) { app ->
                    AppPickerRow(
                        app = app,
                        selected = app.packageName == uiState.selectedPackage,
                        onClick = { onSelectApp(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppPickerRow(
    app: AppRecord,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    Panel(
        hue = if (selected) colors.cleanHue else null,
        onClick = onClick,
        testTag = "permman_app_${app.packageName}"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = app.name,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (app.isSystem) "System" else "User",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Text(
                text = app.packageName,
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun LazyListScope.permissionsTabItems(
    uiState: PermissionManagerUiState,
    onQueryChange: (String) -> Unit,
    onSelectApp: (String) -> Unit,
    onRequestChange: (PermissionRow, Boolean) -> Unit,
    onRetry: () -> Unit
) {
    appPickerItems(uiState, onQueryChange, onSelectApp, "permman_perms")

    val selected = uiState.selectedApp
    if (selected == null) {
        item(key = "permman_perms_no_selection") {
            EmptyState(
                kind = EmptyStateKind.NOTHING_HERE_YET,
                title = "Select an app",
                guidance = "Pick an app above to see its permissions."
            )
        }
        return
    }

    item(key = "permman_perms_header") {
        SectionHeader(title = selected.name)
    }

    if (uiState.flagsUnknown) {
        item(key = "permman_perms_flags_unknown") {
            Panel(testTag = "permman_flags_unknown") {
                Text(
                    text = "Could not verify system/policy-fixed flags on this " +
                        "device — a change may still be refused by the system, " +
                        "and the real error will be shown.",
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
            }
        }
    }

    if (uiState.permissionsLoading) {
        item(key = "permman_perms_loading") {
            Panel(testTag = "permman_perms_loading") {
                Text(
                    text = "Reading permissions…",
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
            }
        }
    }

    uiState.permissionsError?.let { error ->
        item(key = "permman_perms_error") {
            Panel(testTag = "permman_perms_error") {
                Column(verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)) {
                    Text(
                        text = "Could not read permissions: $error",
                        style = RubidiumTheme.typography.body,
                        color = RubidiumTheme.colors.muted
                    )
                    InkButton(
                        text = "Retry",
                        testTag = "permman_perms_retry",
                        variant = InkButtonVariant.QUIET,
                        onClick = onRetry
                    )
                }
            }
        }
    }

    if (!uiState.permissionsLoading && uiState.permissionsError == null &&
        uiState.permissions.isEmpty()
    ) {
        item(key = "permman_perms_empty") {
            EmptyState(
                kind = EmptyStateKind.NOTHING_HERE_YET,
                title = "No permissions requested",
                guidance = "${selected.name} declares no runtime permissions."
            )
        }
    }

    items(
        items = uiState.permissions,
        key = { "permman_perm_${it.name}" }
    ) { row ->
        PermissionRowCard(
            row = row,
            busy = uiState.busy,
            onRequestChange = onRequestChange
        )
    }
}

@Composable
private fun PermissionRowCard(
    row: PermissionRow,
    busy: Boolean,
    onRequestChange: (PermissionRow, Boolean) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val changeable = row.state is PermissionGrantState.Changeable
    Panel(testTag = "permman_perm_row") {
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
                    text = shortPermissionName(row.name),
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (row.granted) "Granted" else "Not granted",
                    style = typography.label,
                    color = if (row.granted) colors.cleanHue else colors.muted
                )
            }
            Text(
                text = row.name,
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (row.state is PermissionGrantState.Disabled) {
                Text(
                    text = row.state.reason,
                    style = typography.body,
                    color = colors.muted
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                InkButton(
                    text = if (row.granted) "Revoke" else "Grant",
                    testTag = "permman_perm_action",
                    variant = InkButtonVariant.INK,
                    compact = true,
                    enabled = changeable && !busy,
                    onClick = { onRequestChange(row, !row.granted) }
                )
            }
        }
    }
}

private fun LazyListScope.appOpsTabItems(
    uiState: PermissionManagerUiState,
    onQueryChange: (String) -> Unit,
    onSelectApp: (String) -> Unit,
    onRequestChange: (AppOpsRow, AppOpsMode) -> Unit,
    onRetry: () -> Unit,
    onRefreshOverview: () -> Unit
) {
    appPickerItems(uiState, onQueryChange, onSelectApp, "permman_ops")

    val selected = uiState.selectedApp
    if (selected == null) {
        item(key = "permman_ops_no_selection") {
            EmptyState(
                kind = EmptyStateKind.NOTHING_HERE_YET,
                title = "Select an app",
                guidance = "Pick an app above to see its AppOps."
            )
        }
    } else {
        item(key = "permman_ops_header") {
            SectionHeader(title = selected.name)
        }

        if (uiState.appOpsLoading) {
            item(key = "permman_ops_loading") {
                Panel(testTag = "permman_ops_loading") {
                    Text(
                        text = "Reading AppOps…",
                        style = RubidiumTheme.typography.body,
                        color = RubidiumTheme.colors.muted
                    )
                }
            }
        }

        uiState.appOpsError?.let { error ->
            item(key = "permman_ops_error") {
                Panel(testTag = "permman_ops_error") {
                    Column(verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)) {
                        Text(
                            text = "Could not read AppOps: $error",
                            style = RubidiumTheme.typography.body,
                            color = RubidiumTheme.colors.muted
                        )
                        InkButton(
                            text = "Retry",
                            testTag = "permman_ops_retry",
                            variant = InkButtonVariant.QUIET,
                            onClick = onRetry
                        )
                    }
                }
            }
        }

        if (!uiState.appOpsLoading && uiState.appOpsError == null &&
            uiState.appOps.isEmpty()
        ) {
            item(key = "permman_ops_empty") {
                EmptyState(
                    kind = EmptyStateKind.NOTHING_HERE_YET,
                    title = "No recorded AppOps",
                    guidance = "${selected.name} has no recorded operations yet."
                )
            }
        }

        items(
            items = uiState.appOps,
            key = { "permman_op_${it.op}_${it.uidMode}" }
        ) { row ->
            AppOpsRowCard(
                row = row,
                busy = uiState.busy,
                onRequestChange = onRequestChange
            )
        }
    }

    item(key = "permman_overview_header") {
        SectionHeader(
            title = "Apps that can…",
            actionLabel = "Refresh",
            onActionClick = onRefreshOverview
        )
    }

    if (uiState.overviewLoading) {
        item(key = "permman_overview_loading") {
            Panel(testTag = "permman_overview_loading") {
                Text(
                    text = "Reading overview…",
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
            }
        }
    }

    uiState.overviewError?.let { error ->
        item(key = "permman_overview_error") {
            Panel(testTag = "permman_overview_error") {
                Text(
                    text = "Overview incomplete: $error",
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
            }
        }
    }

    OVERVIEW_GROUPS.forEach { (op, label) ->
        item(key = "permman_overview_$op") {
            val packages = uiState.overview[op].orEmpty()
            Panel(testTag = "permman_overview_$op") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.xs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = RubidiumTheme.typography.panelTitle,
                            color = RubidiumTheme.colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = packages.size.toString(),
                            style = RubidiumTheme.typography.label,
                            color = RubidiumTheme.colors.muted
                        )
                    }
                    if (packages.isEmpty()) {
                        Text(
                            text = if (uiState.overviewLoaded) "None" else "—",
                            style = RubidiumTheme.typography.body,
                            color = RubidiumTheme.colors.muted
                        )
                    } else {
                        packages.forEach { pkg ->
                            Text(
                                text = pkg,
                                style = RubidiumTheme.typography.body,
                                color = RubidiumTheme.colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppOpsRowCard(
    row: AppOpsRow,
    busy: Boolean,
    onRequestChange: (AppOpsRow, AppOpsMode) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val changeable = row.op in CommandValidator.ALLOWED_APP_OPS
    Panel(testTag = "permman_op_row") {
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
                    text = row.op,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = row.mode.modeName +
                        if (row.uidMode) " · uid" else "",
                    style = typography.label,
                    color = colors.muted
                )
            }
            if (row.uidMode) {
                Text(
                    text = "Set for the whole user id, not just this app — " +
                        "changing it affects every app sharing the id.",
                    style = typography.body,
                    color = colors.muted
                )
            }
            if (!changeable) {
                Text(
                    text = "This operation can't be changed from Rubidium.",
                    style = typography.body,
                    color = colors.muted
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    listOf(
                        AppOpsMode.ALLOW,
                        AppOpsMode.IGNORE,
                        AppOpsMode.DENY,
                        AppOpsMode.FOREGROUND
                    ).forEach { mode ->
                        InkButton(
                            text = mode.modeName.replaceFirstChar { it.uppercase() },
                            testTag = "permman_op_${mode.modeName}",
                            variant = if (mode == row.mode) {
                                InkButtonVariant.SIGNAL
                            } else {
                                InkButtonVariant.QUIET
                            },
                            hue = if (mode == row.mode) colors.cleanHue else null,
                            compact = true,
                            enabled = mode != row.mode && !busy,
                            onClick = { onRequestChange(row, mode) }
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.togglesTabItems(
    uiState: PermissionManagerUiState,
    onRequestGrant: () -> Unit,
    onSetAnimationScale: (String, Float) -> Unit,
    onSetShowTouches: (Boolean) -> Unit,
    onSetPointerLocation: (Boolean) -> Unit,
    onSetStayAwake: (Boolean) -> Unit,
    onResetSetting: (String) -> Unit,
    onApplyDensityPercent: (Int) -> Unit,
    onApplySizePercent: (Int) -> Unit,
    onResetDensity: () -> Unit,
    onResetSize: () -> Unit,
    onRequestResetAll: () -> Unit,
    onOpenWriteSettings: () -> Unit
) {
    val toggles = uiState.toggles
    if (toggles == null) {
        item(key = "permman_toggles_loading") {
            Panel(testTag = "permman_toggles_loading") {
                Text(
                    text = if (uiState.togglesLoading) {
                        "Reading settings…"
                    } else {
                        "Settings not read yet."
                    },
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
            }
        }
        return
    }

    if (!toggles.writeSecureGranted) {
        item(key = "permman_grant_panel") {
            Panel(
                contentPadding = RubidiumTheme.spacing.cardPadding,
                testTag = "permman_grant_panel"
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
                ) {
                    Text(
                        text = "One-time access needed",
                        style = RubidiumTheme.typography.title,
                        color = RubidiumTheme.colors.ink
                    )
                    Text(
                        text = "These toggles change Android settings directly on " +
                            "this phone. That needs the WRITE_SECURE_SETTINGS " +
                            "permission, granted once through Shizuku — it never " +
                            "leaves your phone, and you can revoke it any time " +
                            "from the Shizuku app.",
                        style = RubidiumTheme.typography.body,
                        color = RubidiumTheme.colors.muted
                    )
                    InkButton(
                        text = "Grant access",
                        testTag = "permman_grant_button",
                        variant = InkButtonVariant.SIGNAL,
                        hue = RubidiumTheme.colors.cleanHue,
                        enabled = !uiState.busy,
                        onClick = onRequestGrant
                    )
                }
            }
        }
        return
    }

    val snapshot = toggles.snapshot
    val scaleOptions = listOf(
        0f to "0",
        0.5f to "0.5",
        1f to "1",
        1.5f to "1.5",
        2f to "2"
    )

    item(key = "permman_scales_header") {
        SectionHeader(title = "Animation speed")
    }
    listOf(
        Triple(
            SecureSettingsPlanner.KEY_WINDOW_ANIMATION_SCALE,
            "Window animation",
            snapshot.windowAnimationScale
        ),
        Triple(
            SecureSettingsPlanner.KEY_TRANSITION_ANIMATION_SCALE,
            "Transition animation",
            snapshot.transitionAnimationScale
        ),
        Triple(
            SecureSettingsPlanner.KEY_ANIMATOR_DURATION_SCALE,
            "Animator duration",
            snapshot.animatorDurationScale
        )
    ).forEach { (key, label, value) ->
        item(key = "permman_scale_$key") {
            Panel(testTag = "permman_scale_$key") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = RubidiumTheme.typography.panelTitle,
                            color = RubidiumTheme.colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = value?.toString() ?: "Unknown",
                            style = RubidiumTheme.typography.label,
                            color = RubidiumTheme.colors.muted
                        )
                    }
                    Segmented(
                        options = scaleOptions,
                        selected = value ?: 1f,
                        onSelect = { onSetAnimationScale(key, it) },
                        testTagPrefix = "permman_scale_${key}_option",
                        enabled = !uiState.busy
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        InkButton(
                            text = "Reset to default",
                            testTag = "permman_scale_${key}_reset",
                            variant = InkButtonVariant.QUIET,
                            compact = true,
                            enabled = !uiState.busy && value != null &&
                                value != SecureSettingsPlanner.DEFAULT_ANIMATION_SCALE,
                            onClick = { onResetSetting(key) }
                        )
                    }
                }
            }
        }
    }

    item(key = "permman_touch_header") {
        SectionHeader(title = "Touch & screen")
    }

    if (!toggles.canWriteSystem) {
        item(key = "permman_write_settings_note") {
            Panel(testTag = "permman_write_settings_note") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
                ) {
                    Text(
                        text = "Show touches and pointer location also need " +
                            "\"Modify system settings\" — open Settings and allow it.",
                        style = RubidiumTheme.typography.body,
                        color = RubidiumTheme.colors.muted
                    )
                    InkButton(
                        text = "Open Settings",
                        testTag = "permman_open_write_settings",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = onOpenWriteSettings
                    )
                }
            }
        }
    }

    item(key = "permman_show_touches") {
        ToggleRow(
            label = "Show touches",
            description = "Shows a dot where the screen is touched.",
            checked = snapshot.showTouches ?: false,
            enabled = !uiState.busy,
            onCheckedChange = onSetShowTouches,
            onReset = { onResetSetting(SecureSettingsPlanner.KEY_SHOW_TOUCHES) },
            resetEnabled = snapshot.showTouches == true
        )
    }
    item(key = "permman_pointer_location") {
        ToggleRow(
            label = "Pointer location",
            description = "Draws crosshairs and a trail for the pointer.",
            checked = snapshot.pointerLocation ?: false,
            enabled = !uiState.busy,
            onCheckedChange = onSetPointerLocation,
            onReset = { onResetSetting(SecureSettingsPlanner.KEY_POINTER_LOCATION) },
            resetEnabled = snapshot.pointerLocation == true
        )
    }
    item(key = "permman_stay_awake") {
        val stayAwake = snapshot.stayAwake
        ToggleRow(
            label = "Stay awake while charging",
            description = when (stayAwake) {
                null -> "Current value could not be read."
                0 -> "Off."
                SecureSettingsPlanner.STAY_AWAKE_ALL -> "On — AC, USB and wireless charging."
                else -> "On (custom value $stayAwake)."
            },
            checked = stayAwake != null && stayAwake != SecureSettingsPlanner.STAY_AWAKE_OFF,
            enabled = !uiState.busy,
            onCheckedChange = onSetStayAwake,
            onReset = {
                onResetSetting(SecureSettingsPlanner.KEY_STAY_ON_WHILE_PLUGGED_IN)
            },
            resetEnabled = stayAwake != null &&
                stayAwake != SecureSettingsPlanner.STAY_AWAKE_OFF
        )
    }

    item(key = "permman_display_header") {
        SectionHeader(title = "Display size")
    }
    item(key = "permman_density") {
        Panel(testTag = "permman_density") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
            ) {
                Text(
                    text = "Density: ${toggles.currentDensityDpi} dpi",
                    style = RubidiumTheme.typography.panelTitle,
                    color = RubidiumTheme.colors.ink
                )
                Text(
                    text = "A change reverts by itself after 15 s unless you keep it.",
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
                ) {
                    InkButton(
                        text = "−10%",
                        testTag = "permman_density_minus",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        enabled = !uiState.busy,
                        onClick = { onApplyDensityPercent(-10) }
                    )
                    InkButton(
                        text = "+10%",
                        testTag = "permman_density_plus",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        enabled = !uiState.busy,
                        onClick = { onApplyDensityPercent(10) }
                    )
                    Spacer(Modifier.weight(1f))
                    InkButton(
                        text = "Reset",
                        testTag = "permman_density_reset",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        enabled = !uiState.busy,
                        onClick = onResetDensity
                    )
                }
            }
        }
    }
    item(key = "permman_size") {
        Panel(testTag = "permman_size") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
            ) {
                Text(
                    text = "Size: ${toggles.currentSizePx.first}×${toggles.currentSizePx.second}",
                    style = RubidiumTheme.typography.panelTitle,
                    color = RubidiumTheme.colors.ink
                )
                Text(
                    text = "Changes both dimensions by the same percentage.",
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
                ) {
                    InkButton(
                        text = "−10%",
                        testTag = "permman_size_minus",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        enabled = !uiState.busy,
                        onClick = { onApplySizePercent(-10) }
                    )
                    InkButton(
                        text = "+10%",
                        testTag = "permman_size_plus",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        enabled = !uiState.busy,
                        onClick = { onApplySizePercent(10) }
                    )
                    Spacer(Modifier.weight(1f))
                    InkButton(
                        text = "Reset",
                        testTag = "permman_size_reset",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        enabled = !uiState.busy,
                        onClick = onResetSize
                    )
                }
            }
        }
    }

    item(key = "permman_reset_all") {
        Panel(testTag = "permman_reset_all") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
            ) {
                Text(
                    text = "Reset everything Rubidium changed here — animation " +
                        "scales to 1, show touches off, pointer location off, " +
                        "stay-awake off, density and size reset.",
                    style = RubidiumTheme.typography.body,
                    color = RubidiumTheme.colors.muted
                )
                InkButton(
                    text = "Reset all changes made by Rubidium",
                    testTag = "permman_reset_all_button",
                    variant = InkButtonVariant.SIGNAL,
                    hue = RubidiumTheme.colors.cleanHue,
                    enabled = !uiState.busy,
                    onClick = onRequestResetAll
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    resetEnabled: Boolean
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    Panel(testTag = "permman_toggle_row") {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = typography.panelTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f)
                )
                InkSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    testTag = "permman_toggle_switch",
                    enabled = enabled
                )
            }
            Text(
                text = description,
                style = typography.body,
                color = colors.muted
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                InkButton(
                    text = "Reset to default",
                    testTag = "permman_toggle_reset",
                    variant = InkButtonVariant.QUIET,
                    compact = true,
                    enabled = enabled && resetEnabled,
                    onClick = onReset
                )
            }
        }
    }
}
