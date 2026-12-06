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
import com.shabab.rubidium.data.model.BackupFrequency
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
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
    onChooseFolder: () -> Unit,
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
            // W10.2 — the backup destination is a real folder now (SAF
            // tree, or a plain path with all-files access), not the
            // old Internal/SD/Cloud chips. The chip shows the folder
            // name; "Choose folder" opens the system folder picker.
            Text("Backup folder", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (uiState.destination.hasDestination) {
                            uiState.destination.displayName
                        } else {
                            "No folder chosen"
                        },
                        style = typography.panelTitle,
                        color = if (uiState.destination.hasDestination) {
                            colors.ink
                        } else {
                            colors.muted
                        }
                    )
                    Text(
                        text = uiState.destinationError
                            ?: if (uiState.destination.hasDestination) {
                                "APKs + manifest.json go here"
                            } else {
                                "Suggested: Documents/RubidiumBackups"
                            },
                        style = typography.label,
                        color = if (uiState.destinationError != null) {
                            colors.danger
                        } else {
                            colors.muted
                        }
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                InkButton(
                    text = "Choose folder",
                    testTag = "backup_choose_folder_btn",
                    variant = InkButtonVariant.QUIET,
                    hue = accent,
                    compact = true,
                    onClick = onChooseFolder
                )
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
    onScheduleKeepLastVersions: (Int) -> Unit,
    onScheduleScopeAll: (Boolean) -> Unit,
    onScheduleRequireWifi: (Boolean) -> Unit,
    onScheduleRequireCharging: (Boolean) -> Unit,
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
                            "${uiState.schedule.frequency.label} · " +
                                if (uiState.destination.hasDestination) {
                                    "to ${uiState.destination.displayName}"
                                } else {
                                    "no folder chosen yet"
                                }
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
            // W10.2 — the schedule writes to the same folder picked on
            // the Backup tab (no separate Internal/SD/Cloud choice);
            // keep-last-N, scope and constraints are the new rows.
            Text(
                text = if (uiState.destination.hasDestination) {
                    "Backups go to ${uiState.destination.displayName}"
                } else {
                    "Pick a backup folder on the Backup tab first"
                },
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Keep last versions", style = typography.panelTitle, color = colors.ink)
                    Text(
                        text = "Older versions are pruned after each run",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkButton(
                        text = "−",
                        testTag = "auto_backup_keep_minus_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = accent,
                        compact = true,
                        enabled = uiState.schedule.keepLastVersions > 1,
                        onClick = {
                            onScheduleKeepLastVersions(uiState.schedule.keepLastVersions - 1)
                        }
                    )
                    Spacer(Modifier.width(spacing.xs))
                    Text(
                        text = "${uiState.schedule.keepLastVersions}",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.width(spacing.xs))
                    InkButton(
                        text = "+",
                        testTag = "auto_backup_keep_plus_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = accent,
                        compact = true,
                        enabled = uiState.schedule.keepLastVersions < 10,
                        onClick = {
                            onScheduleKeepLastVersions(uiState.schedule.keepLastVersions + 1)
                        }
                    )
                }
            }
            Spacer(Modifier.height(spacing.md))
            Segmented(
                options = listOf(true to "All user apps", false to "Selected apps"),
                selected = uiState.schedule.scopeAll,
                onSelect = onScheduleScopeAll,
                testTagPrefix = "auto_backup_scope"
            )
            if (!uiState.schedule.scopeAll) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = if (uiState.schedule.selectedPackages.isEmpty()) {
                        "No apps selected — check apps on the Backup tab, then switch scope again"
                    } else {
                        "${uiState.schedule.selectedPackages.size} apps selected"
                    },
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wi-Fi only", style = typography.panelTitle, color = colors.ink)
                    Text(
                        text = "Wait for an unmetered network",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                InkSwitch(
                    checked = uiState.schedule.requireWifi,
                    onCheckedChange = onScheduleRequireWifi,
                    testTag = "auto_backup_wifi_switch",
                    onColor = accent,
                    contentDescription = "Wi-Fi only"
                )
            }
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Only while charging", style = typography.panelTitle, color = colors.ink)
                    Text(
                        text = "Skip the run off-charger",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                InkSwitch(
                    checked = uiState.schedule.requireCharging,
                    onCheckedChange = onScheduleRequireCharging,
                    testTag = "auto_backup_charging_switch",
                    onColor = accent,
                    contentDescription = "Only while charging"
                )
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
                                    text = "${Formatters.formatDateTime(record.backedUpMillis)} · ${record.folderName.ifEmpty { record.destination.label }}${if (record.includesSplits) " · Splits" else ""}",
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
