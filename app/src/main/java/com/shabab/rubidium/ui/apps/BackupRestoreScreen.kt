package com.shabab.rubidium.ui.apps

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.provider.DocumentsContract
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ActionCapsule
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.MorphLoader
import com.shabab.rubidium.ui.design.components.OverlayActionCapsule
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.ExpressivePolygonShape
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun BackupRestoreScreen(
    viewModel: BackupViewModel,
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
    val accent = colors.appsHue

    // W10.2 — SAF folder picker. The tree Uri is persisted (read+write)
    // before it reaches the ViewModel; the suggested location is
    // Documents/RubidiumBackups (the picker falls back to its default
    // when that folder does not exist yet).
    val context = LocalContext.current
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val displayName = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
            ?: DocumentsContract.getTreeDocumentId(uri)
                .substringAfterLast(':').substringAfterLast('/')
        viewModel.setBackupFolder(uri.toString(), displayName)
    }
    fun launchFolderPicker() {
        val suggested = runCatching {
            DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:Documents/RubidiumBackups"
            )
        }.getOrNull()
        runCatching { folderPicker.launch(suggested) }
            .onFailure { folderPicker.launch(null) }
    }

    BackHandler {
        when {
            uiState.pendingDeleteBackup != null -> viewModel.dismissDeleteBackupDialog()
            uiState.progress != null -> viewModel.dismissProgressSheet()
            else -> onBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is BackupEvent.ShowMessage -> onShowSnackbar(event.message)
                is BackupEvent.ShowUndo -> onShowUndoSnackbar(
                    event.message,
                    "Undo"
                ) { viewModel.undoDeleteBackup(event.token) }
                is BackupEvent.ShareBackup -> {
                    // W10.2 — share the staged base.apk (splits are
                    // never shared; the message says to restore).
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_STREAM, event.uris.firstOrNull())
                        putExtra(Intent.EXTRA_SUBJECT, event.fileNames.firstOrNull())
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(shareIntent, "Share APK")
                        )
                    }
                }
            }
        }
    }

    val tabOptions = remember { BackupTab.entries.map { it to it.label } }

    InkLazyScaffold(
        title = stringResource(R.string.apps_backup_restore),
        overline = "APK bundles, split archives & vault",
        plateHue = accent,
        titleTestTag = "backup_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "backup_back_btn",
                onClick = onBack
            )
        },
        modifier = modifier.toolSharedBounds("tool_backup")
    ) {
        item(key = "backup_tabs") {
            Segmented(
                options = tabOptions,
                selected = uiState.selectedTab,
                onSelect = viewModel::selectTab,
                testTagPrefix = "backup_tab"
            )
        }

        when (uiState.selectedTab) {
            BackupTab.BACKUP -> {
                backupTabItems(
                    uiState = uiState,
                    onTogglePackage = viewModel::togglePackage,
                    onSelectAllOrClear = viewModel::selectAllOrClear,
                    onSetApkOnly = viewModel::setApkOnly,
                    onSetIncludeSplits = viewModel::setIncludeSplits,
                    onChooseFolder = ::launchFolderPicker,
                    onRetry = viewModel::retry
                )
            }
            BackupTab.RESTORE -> {
                restoreTabItems(
                    uiState = uiState,
                    onRestore = viewModel::restoreBackup,
                    onDelete = viewModel::requestDeleteBackup,
                    onShare = viewModel::shareBackup,
                    onScheduleEnabled = viewModel::setScheduleEnabled,
                    onScheduleFrequency = viewModel::setScheduleFrequency,
                    onScheduleKeepLastVersions = viewModel::setScheduleKeepLastVersions,
                    onScheduleScopeAll = viewModel::setScheduleScopeAll,
                    onScheduleRequireWifi = viewModel::setScheduleRequireWifi,
                    onScheduleRequireCharging = viewModel::setScheduleRequireCharging,
                    onSwitchToBackup = { viewModel.selectTab(BackupTab.BACKUP) },
                    onRetry = viewModel::retry
                )
            }
        }
    }

    OverlayActionCapsule(
        visible = uiState.selectedTab == BackupTab.BACKUP &&
            uiState.appsState is ResourceState.Success &&
            uiState.progress == null &&
            uiState.pendingDeleteBackup == null
    ) {
        ActionCapsule(
            radius = radii.panel,
            contentPadding = spacing.md
        ) {
            InkButton(
                text = "Start (${uiState.checkedPackages.size} apps · Estimated ${Formatters.formatBytes(uiState.selectedBytes)})",
                testTag = "backup_start_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.Backup,
                hue = accent,
                enabled = uiState.checkedPackages.isNotEmpty(),
                onClick = viewModel::startBackup,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    uiState.pendingDeleteBackup?.let { record ->
        Dialog(
            title = "Move backup to trash?",
            message = "${record.appName} v${record.versionName} (${Formatters.formatBytes(record.sizeBytes)}) will be moved to trash. You can undo for 8 seconds.",
            confirmLabel = "Move to Trash",
            accentColor = colors.danger,
            onConfirm = viewModel::confirmDeleteBackup,
            onDismiss = viewModel::dismissDeleteBackupDialog
        )
    }

    uiState.progress?.let { prog ->
        Sheet(
            onDismiss = viewModel::dismissProgressSheet,
            title = if (prog.isDone) "Backup Complete" else "Backing Up Apps",
            subtitle = if (prog.isDone) {
                // W10.2 — the count is verified apps only (the worker's
                // `succeeded`), never the requested total.
                "Verified archive checksums in ${uiState.destination.displayName.ifEmpty { "your backup folder" }}"
            } else {
                "Archiving APKs to ${uiState.destination.displayName.ifEmpty { "your backup folder" }}"
            },
            accentColor = if (prog.isDone) colors.cleanHue else accent
        ) {
            AnimatedContent(
                targetState = prog.isDone,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() },
                label = "backup_progress_state"
            ) { done ->
                if (!done) {
                    val fraction = (prog.completed.toFloat() / prog.total.coerceAtLeast(1).toFloat())
                        .coerceIn(0.05f, 1f)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        MorphLoader(
                            hue = accent,
                            label = prog.currentAppName
                        )
                        Spacer(Modifier.height(spacing.gap))
                        SegBar(
                            progress = fraction,
                            hue = accent
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = "${prog.completed} of ${prog.total} apps",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.gap))
                        InkButton(
                            text = stringResource(R.string.action_cancel),
                            testTag = "backup_progress_cancel_btn",
                            variant = InkButtonVariant.QUIET,
                            hue = colors.danger,
                            onClick = viewModel::dismissProgressSheet,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    val motion = RubidiumTheme.motion
                    var morphed by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { morphed = true }
                    val morphProgress by animateFloatAsState(
                        targetValue = if (morphed) 1f else 0f,
                        animationSpec = motion.expressiveSpring(),
                        label = "backup_success_morph"
                    )
                    val successShape = remember(morphProgress) {
                        ExpressivePolygonShape(
                            shape = RubidiumShape.COOKIE_9,
                            pressProgress = morphProgress
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(sizes.cleanSuccessIconSize)
                                .graphicsLayer {
                                    scaleX = 0.85f + 0.15f * morphProgress
                                    scaleY = 0.85f + 0.15f * morphProgress
                                }
                                .clip(successShape)
                                .background(colors.cleanHue, successShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Backup safe",
                                tint = colors.onHue(colors.cleanHue),
                                modifier = Modifier.size(sizes.cleanSuccessCheckSize)
                            )
                        }
                        Spacer(Modifier.height(spacing.gap))
                        Text(
                            text = if (prog.succeeded == 1) {
                                "1 app safe"
                            } else {
                                "${prog.succeeded} apps safe"
                            },
                            style = typography.title,
                            color = colors.ink,
                            textAlign = TextAlign.Center
                        )
                        if (prog.failed.isNotEmpty()) {
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = "${prog.failed.size} failed: " +
                                    prog.failed.joinToString("; "),
                                style = typography.body,
                                color = colors.danger,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Stored in ${uiState.destination.displayName.ifEmpty { "your backup folder" }} (${if (uiState.includeSplits) "APK + splits" else "APK only"})",
                            style = typography.body,
                            color = colors.muted,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(spacing.cardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = "Done",
                                testTag = "backup_done_btn",
                                variant = InkButtonVariant.QUIET,
                                onClick = viewModel::dismissProgressSheet,
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "View Restore",
                                testTag = "backup_view_restore_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = colors.cleanHue,
                                onClick = viewModel::finishBackupToRestore,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
