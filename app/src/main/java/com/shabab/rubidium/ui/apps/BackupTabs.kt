package com.shabab.rubidium.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.BackupDestination
import com.shabab.rubidium.data.model.BackupFrequency
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.StateContainer

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.backupTabItems(
    uiState: BackupUiState,
    onTogglePackage: (String) -> Unit,
    onSelectAllOrClear: () -> Unit,
    onSetApkOnly: (Boolean) -> Unit,
    onSetIncludeSplits: (Boolean) -> Unit,
    onSelectDestination: (BackupDestination) -> Unit,
    onRetry: () -> Unit
) {
    if (uiState.appsState !is ResourceState.Success) {
        item(key = "backup_state") {
            StateContainer(
                state = uiState.appsState,
                onRetry = onRetry,
                accentColor = RubidiumTheme.colors.appsHue
            ) {}
        }
        return
    }

    item(key = "backup_options_card") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val accent = colors.appsHue

        Panel {
            SectionHeader(title = "Archive Options")
            Spacer(Modifier.height(spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("APK only", style = typography.panelTitle, color = colors.ink)
                    Text("Base installer package", style = typography.label, color = colors.muted)
                }
                InkSwitch(
                    checked = uiState.apkOnly,
                    onCheckedChange = onSetApkOnly,
                    testTag = "backup_apk_only_switch",
                    onColor = accent,
                    contentDescription = "APK only"
                )
            }

            Spacer(Modifier.height(spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("APK + splits", style = typography.panelTitle, color = colors.ink)
                    Text("Include ABI & density APKs", style = typography.label, color = colors.muted)
                }
                InkSwitch(
                    checked = uiState.includeSplits,
                    onCheckedChange = onSetIncludeSplits,
                    testTag = "backup_splits_switch",
                    onColor = accent,
                    contentDescription = "APK plus splits"
                )
            }

            Spacer(Modifier.height(spacing.gap))
            Text("Destination", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                BackupDestination.entries.forEach { dest ->
                    Chip(
                        label = dest.label,
                        selected = uiState.destination == dest,
                        onClick = { onSelectDestination(dest) },
                        testTag = "backup_dest_${dest.name.lowercase()}",
                        leadingDotColor = accent
                    )
                }
            }
        }
    }

    item(key = "backup_list_header") {
        val accent = RubidiumTheme.colors.appsHue
        val allSelected = uiState.userApps.isNotEmpty() &&
            uiState.checkedPackages.size == uiState.userApps.size
        SectionHeader(
            title = "${uiState.checkedPackages.size} Selected · Estimated ${Formatters.formatBytes(uiState.selectedBytes)}",
            actionLabel = if (allSelected) "Clear" else "Select all",
            onActionClick = onSelectAllOrClear,
            actionColor = accent
        )
    }

    items(
        items = uiState.userApps,
        key = { "backup_app_${it.packageName}" }
    ) { app ->
        val colors = RubidiumTheme.colors
        val radii = RubidiumTheme.radii
        val sizes = RubidiumTheme.sizes
        val accent = colors.appsHue
        val checked = app.packageName in uiState.checkedPackages

        ListRow(
            title = app.name,
            subtitle = "${Formatters.formatBytes(app.apkSizeBytes)} · v${app.versionName}",
            onClick = { onTogglePackage(app.packageName) },
            testTag = "backup_app_row_${app.packageName}",
            hue = accent,
            selected = checked,
            leadingContent = {
                AppSquircleIcon(name = app.name, hueIndex = app.hueIndex)
            },
            trailingContent = {
                Box(
                    modifier = Modifier
                        .size(sizes.appCheckboxSize)
                        .clip(RoundedCornerShape(radii.chip))
                        .background(if (checked) accent else colors.well),
                    contentAlignment = Alignment.Center
                ) {
                    if (checked) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = colors.onHue(accent),
                            modifier = Modifier.size(sizes.iconSm)
                        )
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.restoreTabItems(
    uiState: BackupUiState,
    onRestore: (AppBackupRecord) -> Unit,
    onDelete: (AppBackupRecord) -> Unit,
    onShare: (AppBackupRecord) -> Unit,
    onScheduleEnabled: (Boolean) -> Unit,
    onScheduleFrequency: (BackupFrequency) -> Unit,
    onScheduleDestination: (BackupDestination) -> Unit,
    onSwitchToBackup: () -> Unit,
    onRetry: () -> Unit
) {
    item(key = "auto_backup_schedule") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val accent = colors.appsHue
        val freqOptions = BackupFrequency.entries.map { it to it.label }

        Panel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-backup schedule",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = if (uiState.schedule.enabled) {
                            "${uiState.schedule.frequency.label} to ${uiState.schedule.destination.label}"
                        } else {
                            "Scheduled vault archiving paused"
                        },
                        style = typography.label,
                        color = colors.muted
                    )
                }
                InkSwitch(
                    checked = uiState.schedule.enabled,
                    onCheckedChange = onScheduleEnabled,
                    testTag = "auto_backup_switch",
                    onColor = accent,
                    contentDescription = "Auto-backup schedule"
                )
            }

            Spacer(Modifier.height(spacing.gap))
            Segmented(
                options = freqOptions,
                selected = uiState.schedule.frequency,
                onSelect = onScheduleFrequency,
                testTagPrefix = "auto_backup_freq"
            )
            Spacer(Modifier.height(spacing.md))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                BackupDestination.entries.forEach { dest ->
                    Chip(
                        label = dest.label,
                        selected = uiState.schedule.destination == dest,
                        onClick = { onScheduleDestination(dest) },
                        testTag = "schedule_dest_${dest.name.lowercase()}",
                        leadingDotColor = accent
                    )
                }
            }
        }
    }

    item(key = "restore_list_header") {
        SectionHeader(
            title = "Saved Archives (${uiState.backups.size})",
            actionLabel = "Local & Vault",
            actionColor = RubidiumTheme.colors.cleanHue
        )
    }

    when (val backupsState = uiState.backupsState) {
        is ResourceState.Loading, is ResourceState.Error -> {
            item(key = "restore_state") {
                StateContainer(
                    state = backupsState,
                    onRetry = onRetry,
                    accentColor = RubidiumTheme.colors.appsHue
                ) {}
            }
        }
        is ResourceState.Success -> {
            if (backupsState.data.isEmpty()) {
                item(key = "restore_empty") {
                    EmptyState(
                        title = "No saved backups",
                        subtitle = "Create an archive from the Backup tab to restore or share APK bundles later.",
                        accentColor = RubidiumTheme.colors.appsHue,
                        actionLabel = "Go to Backup",
                        onAction = onSwitchToBackup
                    )
                }
            } else {
                items(
                    items = backupsState.data,
                    key = { "restore_rec_${it.id}" }
                ) { record ->
                    val colors = RubidiumTheme.colors
                    val spacing = RubidiumTheme.spacing
                    val typography = RubidiumTheme.typography

                    Panel(testTag = "restore_card_${record.id}") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppSquircleIcon(name = record.appName, hueIndex = record.hueIndex)
                            Spacer(Modifier.width(spacing.gap))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = record.appName,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "v${record.versionName} · ${Formatters.formatBytes(record.sizeBytes)}",
                                    style = typography.label,
                                    color = colors.muted
                                )
                                Text(
                                    text = "${Formatters.formatDateTime(record.backedUpMillis)} · ${record.destination.label}${if (record.includesSplits) " · Splits" else ""}",
                                    style = typography.label,
                                    color = colors.ink
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.gap))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = "Restore",
                                testTag = "backup_restore_btn_${record.id}",
                                variant = InkButtonVariant.INK,
                                icon = Icons.Rounded.Restore,
                                hue = colors.cleanHue,
                                onClick = { onRestore(record) },
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "Share",
                                testTag = "backup_share_btn_${record.id}",
                                variant = InkButtonVariant.ICON,
                                icon = Icons.Rounded.Share,
                                hue = colors.well,
                                contentDescription = "Share ${record.appName} backup",
                                onClick = { onShare(record) }
                            )
                            InkButton(
                                text = "Delete",
                                testTag = "backup_delete_btn_${record.id}",
                                variant = InkButtonVariant.ICON,
                                icon = Icons.Rounded.DeleteOutline,
                                hue = colors.danger,
                                contentDescription = "Delete ${record.appName} backup",
                                onClick = { onDelete(record) }
                            )
                        }
                    }
                }
            }
        }
    }
}
