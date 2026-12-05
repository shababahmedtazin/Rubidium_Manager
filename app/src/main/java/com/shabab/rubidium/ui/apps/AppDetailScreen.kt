package com.shabab.rubidium.ui.apps

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import com.example.R
import com.shabab.rubidium.data.model.AppDetailTab
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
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
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.appsHue
    val context = LocalContext.current
    var infoSheetState by remember { mutableStateOf<Pair<String, String>?>(null) }

    BackHandler {
        when {
            infoSheetState != null -> infoSheetState = null
            uiState.pendingClearCachePackage != null -> viewModel.dismissClearCacheDialog()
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
            }
        }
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
                        onClick = { viewModel.launchApp(app.packageName) }
                    )
                    InkButton(
                        text = "App info",
                        testTag = "app_detail_info_btn",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = { viewModel.openSystemAppInfo(app.name) }
                    )
                    InkButton(
                        text = "Extract APK",
                        testTag = "app_detail_extract_apk_btn",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = {
                            val summary = "${app.name} (${app.packageName}) v${app.versionName} · ${app.apkPath} (${Formatters.formatBytes(app.apkSizeBytes)})"
                            copyLabTextToClipboard(context, "${app.name} APK metadata", summary)
                            runCatching {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "${app.name} APK (${app.versionName})")
                                    putExtra(Intent.EXTRA_TEXT, summary)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share ${app.name} APK"))
                            }
                            onShowSnackbar("Extracted ${app.name} APK (${Formatters.formatBytes(app.apkSizeBytes)})")
                        }
                    )
                    InkButton(
                        text = "Backup",
                        testTag = "app_detail_backup_btn",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = { onOpenBackupWithPackage(app.packageName) }
                    )
                    InkButton(
                        text = stringResource(R.string.apps_uninstall),
                        testTag = "app_detail_uninstall_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = colors.danger,
                        compact = true,
                        onClick = { viewModel.requestUninstall(setOf(app.packageName)) }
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
                        onClearCache = { viewModel.requestClearCache(app.packageName) },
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

    uiState.pendingClearCachePackage?.let { targetPkg ->
        val targetApp = remember(targetPkg, uiState.allApps) {
            uiState.allApps.firstOrNull { it.packageName == targetPkg }
        }
        if (targetApp != null) {
            Dialog(
                title = "Clear ${targetApp.name} cache?",
                message = "Estimated ${Formatters.formatBytes(targetApp.cacheSizeBytes)} of temporary cache will be removed. Your app data and sign-ins stay intact.",
                confirmLabel = "Clear cache",
                onConfirm = viewModel::confirmClearCache,
                onDismiss = viewModel::dismissClearCacheDialog,
                accentColor = colors.cleanHue,
                confirmTestTag = "app_clear_cache_confirm_btn",
                dismissTestTag = "app_clear_cache_cancel_btn"
            )
        }
    }

    infoSheetState?.let { (title, body) ->
        InfoSheet(
            title = title,
            explanation = body,
            onDismiss = { infoSheetState = null }
        )
    }
}
