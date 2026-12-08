package com.shabab.rubidium.ui.apps

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.AppDetailTab
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    packageName: String,
    viewModel: AppsViewModel,
    onBack: () -> Unit,
    onOpenBackupWithPackage: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (message: String, actionLabel: String, onAction: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    // W7.3 — usage-access grant flow for the Battery/Data tabs.
    onRequestUsagePermission: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.appsHue
    val context = LocalContext.current
    var infoSheetState by remember { mutableStateOf<Pair<String, String>?>(null) }

    // W7.3 — App info deep link (used by the Storage tab's cache button;
    // Android won't let apps clear another app's cache).
    val openAppInfo: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
            )
        }.onFailure { onShowSnackbar("Could not open App info") }
    }

    // W7.4 — the system uninstall dialog (ACTION_DELETE + EXTRA_RETURN_RESULT).
    var pendingSystemUninstall by remember { mutableStateOf<String?>(null) }
    val uninstallLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        pendingSystemUninstall?.let { pkg ->
            viewModel.onSystemUninstallResult(pkg, result.resultCode == Activity.RESULT_OK)
        }
        pendingSystemUninstall = null
    }

    BackHandler {
        when {
            infoSheetState != null -> infoSheetState = null
            uiState.pendingUninstallPackages != null -> viewModel.dismissUninstallDialog()
            else -> onBack()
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
                is AppsEvent.OpenBackupWithPackages -> {
                    event.packages.firstOrNull()?.let(onOpenBackupWithPackage)
                }
                AppsEvent.NavigateBackFromDeletedDetail -> onBack()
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

    // W7.2 — load the full detail record (signing, permissions, components,
    // native libraries) when the detail screen opens for a package.
    LaunchedEffect(packageName) {
        viewModel.loadDetail(packageName)
    }

    val app = remember(uiState.appsState, packageName) {
        uiState.allApps.firstOrNull { it.packageName == packageName }
    }
    val tabOptions = remember { AppDetailTab.entries.map { it to it.label } }

    InkLazyScaffold(
        title = app?.name ?: "App Inspector",
        overline = app?.packageName ?: packageName,
        plateHue = accent,
        collapseOnScroll = true,
        titleTestTag = "app_detail_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "app_detail_back_btn",
                onClick = onBack
            )
        },
        plateContent = if (app != null) {
            {
                val fg = LocalContentColor.current
                val fgMuted = colors.mutedOn(accent, fg)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppSquircleIcon(
                        name = app.name,
                        hueIndex = app.hueIndex,
                        size = sizes.appDetailIconSize,
                        radius = sizes.appDetailIconRadius,
                        modifier = Modifier.appSharedElement("app_icon_${app.packageName}")
                    )
                    Spacer(Modifier.width(spacing.gap))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "v${app.versionName} (${app.versionCode})",
                            style = typography.panelTitle,
                            color = fg
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Min ${app.minSdk} · Target ${app.targetSdk} · ${app.installerSource}",
                            style = typography.label,
                            color = fgMuted
                        )
                    }
                }
            }
        } else null,
        modifier = modifier.appSharedContainer("app_card_$packageName")
    ) {
        if (uiState.appsState !is ResourceState.Success) {
            item(key = "app_detail_state") {
                StateContainer(
                    state = uiState.appsState,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else if (app == null) {
            item(key = "app_detail_empty") {
                EmptyState(
                    title = "Package removed",
                    subtitle = "This app is no longer installed on the device.",
                    accentColor = accent,
                    actionLabel = "Back to Apps",
                    onAction = onBack
                )
            }
        } else {
            item(key = "app_detail_actions") {
                // W7.4 — disabled actions show their reason instead of failing
                // silently: no launcher screen, or a protected/self uninstall.
                val canLaunch = remember(packageName) { viewModel.canLaunch(packageName) }
                val isSelf = packageName == context.packageName
                val uninstallReason = when {
                    isSelf -> "Rubidium can't uninstall itself."
                    app.isSystem -> "System apps can't be removed here — disable it in App info."
                    else -> null
                }
                val actionReason = when {
                    !canLaunch -> "This app has no launcher screen."
                    uninstallReason != null -> uninstallReason
                    else -> null
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        InkButton(
                            text = "Launch",
                            testTag = "app_detail_launch_btn",
                            variant = InkButtonVariant.INK,
                            compact = true,
                            enabled = canLaunch,
                            onClick = { viewModel.launchApp(app.packageName) }
                        )
                        InkButton(
                            text = "App info",
                            testTag = "app_detail_info_btn",
                            variant = InkButtonVariant.QUIET,
                            compact = true,
                            onClick = openAppInfo
                        )
                        InkButton(
                            text = "Extract APK",
                            testTag = "app_detail_extract_apk_btn",
                            variant = InkButtonVariant.QUIET,
                            compact = true,
                            onClick = { viewModel.shareApks(setOf(app.packageName)) }
                        )
                        InkButton(
                            text = "Backup",
                            testTag = "app_detail_backup_btn",
                            variant = InkButtonVariant.QUIET,
                            compact = true,
                            onClick = { viewModel.backupSingle(app.packageName) }
                        )
                        InkButton(
                            text = stringResource(R.string.apps_uninstall),
                            testTag = "app_detail_uninstall_btn",
                            variant = InkButtonVariant.QUIET,
                            hue = colors.danger,
                            compact = true,
                            enabled = uninstallReason == null,
                            onClick = { viewModel.requestUninstall(setOf(app.packageName)) }
                        )
                    }
                    actionReason?.let { reason ->
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = reason,
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                }
            }

            // W7.4 — live progress for the uninstall queue and large APK copies.
            uiState.uninstallProgress?.let { (done, total) ->
                item(key = "app_detail_uninstall_progress") {
                    Text(
                        text = "Uninstalling ${done + 1} of $total…",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
            uiState.shareProgress?.let { (label, fraction) ->
                item(key = "app_detail_share_progress") {
                    Text(
                        text = "Preparing $label… ${(fraction * 100).toInt()}%",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }

            item(key = "app_detail_tabs") {
                Segmented(
                    options = tabOptions,
                    selected = uiState.detailTab,
                    onSelect = viewModel::selectDetailTab,
                    testTagPrefix = "app_detail_tab"
                )
            }

            item(key = "app_detail_tab_${uiState.detailTab.name}") {
                when (uiState.detailTab) {
                    AppDetailTab.OVERVIEW -> AppOverviewSection(
                        app = app,
                        onShowToast = onShowSnackbar
                    )
                    // W7.3 — Battery/Data need usage access; without it the
                    // Grant empty state (the rest of the detail still works).
                    AppDetailTab.BATTERY -> if (uiState.usageAccessGranted) {
                        AppBatterySection(app = app)
                    } else {
                        UsageAccessNeededState(
                            accentColor = accent,
                            onGrant = onRequestUsagePermission
                        )
                    }
                    AppDetailTab.DATA -> if (uiState.usageAccessGranted) {
                        AppDataSection(
                            app = app,
                            network = uiState.detailDataNetwork,
                            onSelectNetwork = viewModel::selectDetailNetwork,
                            mobileLimited = uiState.mobileDataLimited
                        )
                    } else {
                        UsageAccessNeededState(
                            accentColor = accent,
                            onGrant = onRequestUsagePermission
                        )
                    }
                    AppDetailTab.SIGNING -> AppSigningSection(
                        app = app,
                        onShowToast = onShowSnackbar
                    )
                    AppDetailTab.PERMISSIONS -> AppPermissionsSection(
                        permissions = app.permissions,
                        onTogglePermission = { perm ->
                            viewModel.togglePermission(app.packageName, perm.id, perm.name)
                        }
                    )
                    AppDetailTab.COMPONENTS -> AppComponentsSection(
                        app = app,
                        onShowToast = onShowSnackbar
                    )
                    AppDetailTab.STORAGE -> AppStorageSection(
                        app = app,
                        usageAccessGranted = uiState.usageAccessGranted,
                        onOpenAppInfo = openAppInfo,
                        onOpenInfo = { title, body -> infoSheetState = title to body }
                    )
                    AppDetailTab.LIBRARIES -> AppLibrariesSection(
                        app = app,
                        onShowToast = onShowSnackbar
                    )
                }
            }
        }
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
                onConfirm = { viewModel.confirmUninstall(fromDetail = true) },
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

    infoSheetState?.let { (title, body) ->
        InfoSheet(
            title = title,
            explanation = body,
            onDismiss = { infoSheetState = null }
        )
    }
}

/** W7.3 — Grant empty state for the usage-gated detail tabs. */
@Composable
private fun UsageAccessNeededState(
    accentColor: androidx.compose.ui.graphics.Color,
    onGrant: (() -> Unit)?
) {
    EmptyState(
        title = "Usage access needed",
        subtitle = "Battery and data numbers come from Android's usage stats. Grant usage access to see them — the rest of this detail screen works without it.",
        accentColor = accentColor,
        actionLabel = if (onGrant != null) "Grant usage access" else null,
        onAction = onGrant
    )
}
