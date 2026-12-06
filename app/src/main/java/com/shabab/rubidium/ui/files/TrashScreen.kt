package com.shabab.rubidium.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

/**
 * W8.2 — Trash screen: every item deleted to the app's trash
 * (`.RubidiumTrash`), newest first. Restore returns the file to its
 * exact original path; Delete removes it forever; Empty trash clears
 * everything (with confirm). Items older than 30 days are purged
 * automatically; the purge runs on app start / daily (W9.6).
 */
@Composable
fun TrashScreen(
    viewModel: TrashViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue

    BackHandler(onBack = onBack)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TrashEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    val totalBytes = uiState.items.sumOf { it.sizeBytes }
    InkLazyScaffold(
        title = "Trash",
        overline = if (uiState.isLoading) {
            "Loading…"
        } else {
            "${uiState.items.size} item(s) · ${Formatters.formatBytes(totalBytes)} · kept 30 days"
        },
        plateHue = accent,
        collapseOnScroll = true,
        titleTestTag = "trash_title",
        modifier = modifier.testTag("trash_screen"),
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "trash_back_btn",
                onClick = onBack
            )
        },
        headerAction = if (uiState.items.isNotEmpty()) {
            {
                InkButton(
                    text = "Empty trash",
                    testTag = "trash_empty_btn",
                    variant = InkButtonVariant.QUIET,
                    hue = colors.danger,
                    compact = true,
                    onClick = { viewModel.setShowEmptyConfirm(true) }
                )
            }
        } else {
            null
        }
    ) {
        if (uiState.isLoading) {
            item(key = "trash_loading") {
                Text(
                    text = "Loading trash…",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.pagePadding)
                )
            }
        } else if (uiState.items.isEmpty()) {
            item(key = "trash_empty") {
                Text(
                    text = "Trash is empty — deleted files stay here for 30 days before they are purged.",
                    style = typography.body,
                    color = colors.muted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.pagePadding)
                )
            }
        } else {
            items(items = uiState.items, key = { it.id }) { item ->
                ListRow(
                    title = item.name,
                    subtitle = "${item.originalPath} · ${Formatters.formatBytes(item.sizeBytes)} · " +
                        Formatters.formatDateCompact(item.deletedAtMs),
                    icon = if (item.isDir) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                    shape = RubidiumShape.CLOVER_4,
                    hue = accent,
                    testTag = "trash_row_${item.id}",
                    onClick = { viewModel.restoreItem(item) },
                    trailingContent = {
                        InkButton(
                            text = "Restore",
                            testTag = "trash_restore_${item.id}",
                            variant = InkButtonVariant.TEXT,
                            hue = colors.signalText,
                            compact = true,
                            onClick = { viewModel.restoreItem(item) }
                        )
                        InkButton(
                            text = "Delete",
                            testTag = "trash_delete_${item.id}",
                            variant = InkButtonVariant.TEXT,
                            hue = colors.danger,
                            compact = true,
                            onClick = { viewModel.setPendingDelete(item) }
                        )
                    }
                )
            }
        }
    }

    if (uiState.showEmptyConfirm) {
        Dialog(
            title = "Empty trash?",
            message = "Permanently delete ${uiState.items.size} item(s) " +
                "(${Formatters.formatBytes(totalBytes)})? This cannot be undone.",
            confirmLabel = "Empty trash",
            onConfirm = viewModel::confirmEmptyTrash,
            onDismiss = { viewModel.setShowEmptyConfirm(false) },
            accentColor = colors.danger,
            confirmTestTag = "trash_empty_confirm_btn",
            dismissTestTag = "trash_empty_cancel_btn"
        )
    }

    uiState.pendingDelete?.let { item ->
        Dialog(
            title = "Delete forever?",
            message = "Permanently delete ${item.name}? This cannot be undone.",
            confirmLabel = "Delete forever",
            onConfirm = viewModel::confirmDeletePending,
            onDismiss = { viewModel.setPendingDelete(null) },
            accentColor = colors.danger,
            confirmTestTag = "trash_delete_confirm_btn",
            dismissTestTag = "trash_delete_cancel_btn"
        )
    }
}
