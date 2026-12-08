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
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.model.AppPermissionEntry
import com.shabab.rubidium.data.model.AppPermissionRisk
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabLimitedBadge
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow

@Composable
internal fun AppOverviewSection(
    app: AppRecord,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val grantedCount = remember(app.permissions) { app.permissions.count { it.granted } }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        DefinitionGrid(
            items = listOf(
                DefinitionItem(
                    label = "Min SDK",
                    value = "API ${app.minSdk}",
                    testTag = "detail_stat_min_sdk"
                ),
                DefinitionItem(
                    label = "Target SDK",
                    value = "API ${app.targetSdk}",
                    testTag = "detail_stat_target_sdk"
                ),
                DefinitionItem(
                    label = "APK size",
                    value = Formatters.formatBytes(app.apkSizeBytes),
                    testTag = "detail_stat_apk_size"
                ),
                DefinitionItem(
                    label = "Permissions",
                    value = "$grantedCount/${app.permissions.size}",
                    testTag = "detail_stat_perms"
                )
            )
        )

        SpecGroup(
            title = "Package Overview",
            testTag = "app_overview_group"
        ) {
            SpecRow("Package name", app.packageName, testTag = "detail_ov_pkg", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow("Installer source", app.installerSource, testTag = "detail_ov_installer", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow("Installed", Formatters.formatDateCompact(app.installedMillis), testTag = "detail_ov_installed", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow("Last updated", Formatters.formatDateCompact(app.updatedMillis), testTag = "detail_ov_updated", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow("APK path", app.apkPath, testTag = "detail_ov_apk_path", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow(
                label = "Build flags",
                value = buildString {
                    append(if (app.isSystem) "System package" else "User package")
                    append(" · ")
                    append(if (app.isDebuggable) "Debuggable" else "Release")
                },
                testTag = "detail_ov_flags",
                onCopyFeedback = onShowToast
            )
        }
    }
}

private enum class PermFilter(val label: String) {
    ALL("All"),
    GRANTED("Granted"),
    DENIED("Denied"),
    DANGEROUS("Dangerous")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppPermissionsSection(
    permissions: List<AppPermissionEntry>,
    onTogglePermission: (AppPermissionEntry) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    var selectedFilter by rememberSaveable { mutableStateOf(PermFilter.ALL) }

    val grantedCount = remember(permissions) { permissions.count { it.granted } }
    val deniedCount = remember(permissions) { permissions.count { !it.granted } }
    val dangerousCount = remember(permissions) { permissions.count { it.risk == AppPermissionRisk.HIGH } }

    if (permissions.isEmpty()) {
        EmptyState(
            title = "No special permissions",
            subtitle = "This package operates in a minimal sandbox with no sensitive runtime grants.",
            accentColor = colors.cleanHue
        )
        return
    }

    val filtered = remember(permissions, selectedFilter) {
        when (selectedFilter) {
            PermFilter.ALL -> permissions
            PermFilter.GRANTED -> permissions.filter { it.granted }
            PermFilter.DENIED -> permissions.filter { !it.granted }
            PermFilter.DANGEROUS -> permissions.filter { it.risk == AppPermissionRisk.HIGH }
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.group } }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        DefinitionGrid(
            items = listOf(
                DefinitionItem(
                    label = "Granted",
                    value = "$grantedCount",
                    testTag = "perm_count_granted"
                ),
                DefinitionItem(
                    label = "Denied",
                    value = "$deniedCount",
                    testTag = "perm_count_denied"
                ),
                DefinitionItem(
                    label = "Dangerous",
                    value = "$dangerousCount",
                    testTag = "perm_count_dangerous"
                )
            )
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            PermFilter.entries.forEach { f ->
                Chip(
                    label = f.label,
                    selected = selectedFilter == f,
                    selectedColor = colors.appsHue,
                    testTag = "perm_filter_${f.name.lowercase()}",
                    onClick = { selectedFilter = f }
                )
            }
        }

        if (grouped.isEmpty()) {
            EmptyState(
                title = "No ${selectedFilter.label.lowercase()} permissions",
                subtitle = "Switch filter back to All to inspect every permission declaration.",
                accentColor = colors.appsHue,
                actionLabel = "Show all",
                onAction = { selectedFilter = PermFilter.ALL }
            )
        } else {
            grouped.forEach { (groupName, items) ->
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    SectionHeader(
                        title = groupName,
                        actionLabel = "${items.count { it.granted }}/${items.size} active",
                        actionColor = colors.appsHue
                    )
                    items.forEach { perm ->
                        val riskHue = when (perm.risk) {
                            AppPermissionRisk.LOW -> colors.cleanHue
                            AppPermissionRisk.MEDIUM -> colors.warn
                            AppPermissionRisk.HIGH -> colors.danger
                        }
                        ListRow(
                            title = perm.name,
                            subtitle = "${perm.risk.label} risk · ${if (perm.granted) "Allowed" else "Denied"}",
                            onClick = { onTogglePermission(perm) },
                            testTag = "perm_row_${perm.id}",
                            hue = riskHue,
                            leadingContent = {
                                SignalDot(
                                    color = riskHue,
                                    size = sizes.riskDotSize
                                )
                            },
                            trailingContent = {
                                InkSwitch(
                                    checked = perm.granted,
                                    onCheckedChange = { onTogglePermission(perm) },
                                    testTag = "perm_switch_${perm.id}",
                                    onColor = riskHue,
                                    contentDescription = perm.name
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppStorageSection(
    app: AppRecord,
    usageAccessGranted: Boolean,
    onOpenAppInfo: () -> Unit,
    onOpenInfo: (String, String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val total = app.totalSizeBytes.coerceAtLeast(1L).toFloat()
    val apkFrac = app.apkSizeBytes / total
    val dataFrac = app.dataSizeBytes / total
    val cacheFrac = app.cacheSizeBytes / total

    // W7.3 — with usage access the sizes are real (StorageStatsManager);
    // without it only the APK size is known and the rest are 0.
    val limitedExplain = "Android hides per-app data and cache breakdowns unless Usage Access is granted; values shown are package estimates."

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "app_storage_panel") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    title = if (usageAccessGranted) {
                        "Storage Breakdown"
                    } else {
                        "Storage Breakdown (Estimated)"
                    },
                    actionLabel = Formatters.formatBytes(app.totalSizeBytes),
                    actionColor = colors.appsHue,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                if (!usageAccessGranted) {
                    LabLimitedBadge(
                        testTag = "app_storage_limited_badge",
                        onClick = { onOpenInfo("App storage breakdown (Limited)", limitedExplain) }
                    )
                }
            }
            Spacer(Modifier.height(spacing.gap))
            SegBar(
                segments = listOf(
                    apkFrac to colors.appsHue,
                    dataFrac to colors.hardwareHue,
                    cacheFrac to colors.cleanHue
                ),
                height = RubidiumTheme.sizes.storageBarHeight
            )
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalDot(color = colors.appsHue)
                    Spacer(Modifier.width(spacing.xs))
                    Text(text = "APK", style = typography.label, color = colors.muted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalDot(color = colors.hardwareHue)
                    Spacer(Modifier.width(spacing.xs))
                    Text(text = "Data", style = typography.label, color = colors.muted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalDot(color = colors.cleanHue)
                    Spacer(Modifier.width(spacing.xs))
                    Text(
                        text = if (usageAccessGranted) "Cache" else "Cache (Estimated)",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
            Spacer(Modifier.height(spacing.cardPadding))
            // W7.3 — Android won't let apps clear another app's cache; the
            // button deep-links to the system's App info instead.
            InkButton(
                text = "Open App info to clear cache",
                testTag = "app_clear_cache_btn",
                variant = InkButtonVariant.SIGNAL,
                icon = Icons.Rounded.CleaningServices,
                hue = colors.cleanHue,
                enabled = app.cacheSizeBytes > 0L,
                onClick = onOpenAppInfo,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "Android won't let apps clear another app's cache — clear it in the system's App info.",
                style = typography.label,
                color = colors.muted
            )
        }

        DefinitionGrid(
            items = listOf(
                DefinitionItem(
                    label = "APK (Readable)",
                    value = Formatters.formatBytes(app.apkSizeBytes),
                    testTag = "app_storage_apk"
                ),
                DefinitionItem(
                    label = if (usageAccessGranted) "Data" else "Data (Estimated)",
                    value = Formatters.formatBytes(app.dataSizeBytes),
                    testTag = "app_storage_data"
                ),
                DefinitionItem(
                    label = if (usageAccessGranted) "Cache" else "Cache (Estimated)",
                    value = Formatters.formatBytes(app.cacheSizeBytes),
                    testTag = "app_storage_cache"
                )
            )
        )
    }
}

@Composable
internal fun AppSectionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
