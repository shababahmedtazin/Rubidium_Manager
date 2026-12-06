package com.shabab.rubidium.ui.apps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.AppPermissionRisk
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun AppAnalyzerScreen(
    viewModel: AppsViewModel,
    onBack: () -> Unit,
    onOpenAppDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.appsHue

    BackHandler { onBack() }

    val apps = uiState.allApps
    val sdkBuckets = remember(apps) { buildTargetSdkDistribution(apps) }
    val installerBuckets = remember(apps) { buildInstallerDistribution(apps) }
    // W7.3 — dangerous-permission top 10 from the (background-enriched)
    // permission lists; empty while the background pass is still running.
    val dangerousApps = remember(apps) { buildDangerousPermissionTop(apps) }
    val permissionsComputing = apps.isNotEmpty() && apps.none { it.permissions.isNotEmpty() }
    val largestApps = remember(apps) {
        apps.sortedByDescending { it.totalSizeBytes }.take(10)
    }
    val maxLargestBytes = remember(largestApps) {
        (largestApps.firstOrNull()?.totalSizeBytes ?: 1L).coerceAtLeast(1L).toFloat()
    }

    InkLazyScaffold(
        title = "App Analyzer",
        overline = "Package SDK, installers & footprint",
        plateHue = accent,
        titleTestTag = "app_analyzer_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "app_analyzer_back_btn",
                onClick = onBack
            )
        },
        plateContent = {
            val fg = LocalContentColor.current
            val fgMuted = colors.mutedOn(accent, fg)
            Numeral(
                value = apps.size.toFloat(),
                unit = "packages",
                size = NumeralSize.DISPLAY_72,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "${apps.count { !it.isSystem }} user · ${apps.count { it.isSystem }} system · ${apps.count { it.isDebuggable }} debuggable",
                style = typography.label,
                color = fgMuted
            )
        },
        modifier = modifier
    ) {
        if (uiState.appsState !is ResourceState.Success) {
            item(key = "analyzer_state") {
                StateContainer(
                    state = uiState.appsState,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else if (apps.isEmpty()) {
            item(key = "analyzer_empty") {
                EmptyState(
                    title = "No packages indexed",
                    subtitle = "Refresh the package list to analyze SDK targets and APK sizes.",
                    accentColor = accent,
                    actionLabel = "Retry",
                    onAction = viewModel::retry
                )
            }
        } else {
            item(key = "analyzer_target_sdk_chart") {
                Panel(testTag = "analyzer_sdk_panel") {
                    SectionHeader(
                        title = "Target SDK Distribution",
                        actionLabel = "API ${apps.maxOfOrNull { it.targetSdk } ?: 36} max",
                        actionColor = accent
                    )
                    Spacer(Modifier.height(spacing.gap))
                    BarChart(
                        values = sdkBuckets.map { it.second.toFloat() },
                        barColor = accent,
                        bottomLabels = sdkBuckets.map { it.first },
                        secondaryLabels = sdkBuckets.map { "${it.second}" }
                    )
                }
            }

            item(key = "analyzer_installer_chart") {
                Panel(testTag = "analyzer_installer_panel") {
                    SectionHeader(
                        title = "Installer Sources",
                        actionLabel = "${installerBuckets.count { it.second > 0 }} sources",
                        actionColor = colors.filesHue
                    )
                    Spacer(Modifier.height(spacing.gap))
                    BarChart(
                        values = installerBuckets.map { it.second.toFloat() },
                        barColor = colors.filesHue,
                        bottomLabels = installerBuckets.map { it.first },
                        secondaryLabels = installerBuckets.map { "${it.second}" }
                    )
                }
            }

            item(key = "analyzer_permission_chart") {
                Panel(testTag = "analyzer_permissions_panel") {
                    SectionHeader(
                        title = "Most Dangerous Permissions",
                        actionLabel = "Top ${dangerousApps.size}",
                        actionColor = colors.hardwareHue
                    )
                    Spacer(Modifier.height(spacing.gap))
                    if (permissionsComputing) {
                        Text(
                            text = "Computing…",
                            style = typography.body,
                            color = colors.muted
                        )
                    } else if (dangerousApps.isEmpty()) {
                        Text(
                            text = "No app has granted dangerous permissions.",
                            style = typography.body,
                            color = colors.muted
                        )
                    } else {
                        val maxDangerous = (dangerousApps.firstOrNull()?.second ?: 1)
                            .coerceAtLeast(1)
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            dangerousApps.forEachIndexed { idx, (app, count) ->
                                DangerousPermRankRow(
                                    rank = idx + 1,
                                    app = app,
                                    dangerousCount = count,
                                    progress = (count.toFloat() / maxDangerous.toFloat())
                                        .coerceIn(0.06f, 1f),
                                    accentColor = colors.hardwareHue,
                                    onClick = { onOpenAppDetail(app.packageName) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "analyzer_largest_header") {
                Spacer(Modifier.height(spacing.xs))
                SectionHeader(
                    title = "Largest Apps",
                    actionLabel = "Top ${largestApps.size}",
                    actionColor = accent
                )
            }

            itemsIndexed(
                items = largestApps,
                key = { _, app -> "largest_${app.packageName}" }
            ) { idx, app ->
                LargestAppRankRow(
                    rank = idx + 1,
                    app = app,
                    progress = (app.totalSizeBytes.toFloat() / maxLargestBytes).coerceIn(0.06f, 1f),
                    accentColor = accent,
                    onClick = { onOpenAppDetail(app.packageName) }
                )
            }
        }
    }
}

@Composable
private fun LargestAppRankRow(
    rank: Int,
    app: AppRecord,
    progress: Float,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.listRowMinHeight)
            .clip(RoundedCornerShape(radii.panel))
            .inkPressable(
                testTag = "analyzer_largest_row_${app.packageName}",
                onClick = onClick
            )
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(sizes.usageRankBadgeSize)
                .clip(RoundedCornerShape(radii.chip))
                .background(if (rank <= 3) accentColor else colors.well),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$rank",
                style = typography.label,
                color = if (rank <= 3) colors.onHue(accentColor) else colors.muted
            )
        }
        Spacer(Modifier.width(spacing.sm))
        AppSquircleIcon(name = app.name, hueIndex = app.hueIndex)
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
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
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = Formatters.formatBytes(app.totalSizeBytes),
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "APK ${Formatters.formatBytes(app.apkSizeBytes)} · ${app.installerSource}",
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(spacing.xs))
            SegBar(
                progress = progress,
                hue = accentColor,
                height = sizes.miniBarHeight
            )
        }
    }
}

@Composable
private fun DangerousPermRankRow(
    rank: Int,
    app: AppRecord,
    dangerousCount: Int,
    progress: Float,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.listRowMinHeight)
            .clip(RoundedCornerShape(radii.panel))
            .inkPressable(
                testTag = "analyzer_dangerous_row_${app.packageName}",
                onClick = onClick
            )
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(sizes.usageRankBadgeSize)
                .clip(RoundedCornerShape(radii.chip))
                .background(if (rank <= 3) accentColor else colors.well),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$rank",
                style = typography.label,
                color = if (rank <= 3) colors.onHue(accentColor) else colors.muted
            )
        }
        Spacer(Modifier.width(spacing.sm))
        AppSquircleIcon(name = app.name, hueIndex = app.hueIndex)
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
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
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = "$dangerousCount dangerous",
                    style = typography.label,
                    color = colors.danger,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "${app.permissions.count { it.granted }} granted · ${app.packageName}",
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(spacing.xs))
            SegBar(
                progress = progress,
                hue = accentColor,
                height = sizes.miniBarHeight
            )
        }
    }
}

private fun buildTargetSdkDistribution(apps: List<AppRecord>): List<Pair<String, Int>> = listOf(
    "Older" to apps.count { it.targetSdk <= 30 },
    "12" to apps.count { it.targetSdk in 31..32 },
    "13" to apps.count { it.targetSdk == 33 },
    "14" to apps.count { it.targetSdk == 34 },
    "15" to apps.count { it.targetSdk == 35 },
    "16" to apps.count { it.targetSdk >= 36 }
)

private fun buildInstallerDistribution(apps: List<AppRecord>): List<Pair<String, Int>> = listOf(
    "Play" to apps.count { it.installerSource.contains("Play", ignoreCase = true) },
    "Sys" to apps.count { it.installerSource.contains("System", ignoreCase = true) },
    "F-Drd" to apps.count { it.installerSource.contains("F-Droid", ignoreCase = true) },
    "Obt" to apps.count { it.installerSource.contains("Obtainium", ignoreCase = true) },
    "Other" to apps.count {
        !it.installerSource.contains("Play", ignoreCase = true) &&
            !it.installerSource.contains("System", ignoreCase = true) &&
            !it.installerSource.contains("F-Droid", ignoreCase = true) &&
            !it.installerSource.contains("Obtainium", ignoreCase = true)
    }
)

private fun buildDangerousPermissionTop(apps: List<AppRecord>): List<Pair<AppRecord, Int>> =
    apps.map { app ->
        app to app.permissions.count { it.granted && it.risk == AppPermissionRisk.HIGH }
    }.filter { (_, count) -> count > 0 }
        .sortedByDescending { (_, count) -> count }
        .take(10)
