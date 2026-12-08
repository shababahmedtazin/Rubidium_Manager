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
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.AppDetailTab
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.UsageNetworkFilter
import com.shabab.rubidium.data.model.UsagePeriod
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.NeedsAccessRow
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun UsageInsightsScreen(
    viewModel: UsageViewModel,
    onBack: () -> Unit,
    onOpenAppDetail: (packageName: String, tab: AppDetailTab) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRequestUsagePermission: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val accent = colors.appsHue

    BackHandler { onBack() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    val periodOptions = remember { UsagePeriod.entries.map { it to it.label } }
    val networkOptions = remember { UsageNetworkFilter.entries.map { it to it.label } }

    InkLazyScaffold(
        title = stringResource(R.string.apps_usage_insights),
        overline = "Per-app battery & network rank",
        plateHue = accent,
        titleTestTag = "usage_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "usage_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            Chip(
                label = if (uiState.usageAccessGranted) "Access on" else "Access off",
                selected = uiState.usageAccessGranted,
                onClick = {
                    if (!uiState.usageAccessGranted && onRequestUsagePermission != null) {
                        onRequestUsagePermission()
                    } else {
                        viewModel.toggleUsageAccess()
                    }
                },
                testTag = "usage_access_toggle_pill",
                leadingDotColor = if (uiState.usageAccessGranted) colors.cleanHue else colors.warn
            )
        },
        modifier = modifier
    ) {
        if (!uiState.usageAccessGranted) {
            item(key = "usage_permission_empty") {
                NeedsAccessRow(
                    permissionTitle = "Usage access",
                    reason = "Allow Rubidium to inspect system usage stats so we can rank daily battery drain, Wi-Fi traffic, and mobile data.",
                    worksWithoutIt = "Estimated app storage footprints remain available below.",
                    icon = Icons.Rounded.QueryStats,
                    shape = RubidiumShape.FLOWER,
                    accentColor = accent,
                    grantLabel = "Grant",
                    testTag = "usage_permission_empty",
                    grantTestTag = "usage_permission_grant_btn",
                    onGrant = {
                        if (onRequestUsagePermission != null) {
                            onRequestUsagePermission()
                        } else {
                            viewModel.grantUsageAccess()
                        }
                    }
                )
            }
            item(key = "usage_limited_storage_header") {
                SectionHeader(
                    title = "Limited · App Storage Footprint (Estimated)",
                    actionLabel = "Local index",
                    actionColor = colors.muted
                )
            }
            when (val state = uiState.appsState) {
                is ResourceState.Success -> {
                    val rankedBySize = state.data.sortedByDescending { it.totalSizeBytes }.take(8)
                    val maxBytes = (rankedBySize.firstOrNull()?.totalSizeBytes ?: 1L).coerceAtLeast(1L).toFloat()
                    itemsIndexed(
                        items = rankedBySize,
                        key = { _, app -> "limited_storage_${app.packageName}" }
                    ) { idx, app ->
                        LeaderboardRow(
                            rank = idx + 1,
                            name = app.name,
                            hueIndex = app.hueIndex,
                            metricLabel = Formatters.formatBytes(app.totalSizeBytes),
                            progress = (app.totalSizeBytes.toFloat() / maxBytes).coerceIn(0.05f, 1f),
                            barColor = accent,
                            testTag = "usage_limited_row_${app.packageName}",
                            onClick = { onOpenAppDetail(app.packageName, AppDetailTab.STORAGE) }
                        )
                    }
                }
                else -> {
                    item(key = "usage_limited_state") {
                        StateContainer(
                            state = state,
                            onRetry = viewModel::retry,
                            accentColor = accent
                        ) {}
                    }
                }
            }
        } else if (uiState.appsState !is ResourceState.Success) {
            item(key = "usage_state") {
                StateContainer(
                    state = uiState.appsState,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else {
            item(key = "usage_period_segmented") {
                Segmented(
                    options = periodOptions,
                    selected = uiState.period,
                    onSelect = viewModel::selectPeriod,
                    testTagPrefix = "usage_period"
                )
            }

            val batteryLeaders = uiState.batteryLeaderboard
            item(key = "usage_battery_header") {
                SectionHeader(
                    title = "Battery by app (Estimated)",
                    actionLabel = uiState.period.label,
                    actionColor = colors.hardwareHue
                )
            }
            if (batteryLeaders.isEmpty()) {
                item(key = "usage_battery_empty") {
                    Text(
                        text = "No battery telemetry recorded for this window.",
                        style = RubidiumTheme.typography.body,
                        color = colors.muted
                    )
                }
            } else {
                itemsIndexed(
                    items = batteryLeaders,
                    key = { _, entry -> "bat_${entry.app.packageName}" }
                ) { idx, entry ->
                    LeaderboardRow(
                        rank = idx + 1,
                        name = entry.app.name,
                        hueIndex = entry.app.hueIndex,
                        metricLabel = Formatters.formatPercent(entry.displayValue),
                        progress = entry.progress,
                        barColor = colors.hardwareHue,
                        testTag = "usage_battery_row_${entry.app.packageName}",
                        onClick = {
                            onOpenAppDetail(entry.app.packageName, AppDetailTab.BATTERY)
                        }
                    )
                }
            }

            val dataLeaders = uiState.dataLeaderboard
            val dataAccent = if (uiState.networkFilter == UsageNetworkFilter.WIFI) {
                colors.appsHue
            } else {
                colors.filesHue
            }

            item(key = "usage_data_header") {
                Spacer(Modifier.height(spacing.sm))
                SectionHeader(
                    title = "Data by app",
                    actionLabel = uiState.networkFilter.label,
                    actionColor = dataAccent
                )
            }
            item(key = "usage_network_segmented") {
                Segmented(
                    options = networkOptions,
                    selected = uiState.networkFilter,
                    onSelect = viewModel::selectNetwork,
                    testTagPrefix = "usage_network"
                )
            }
            if (dataLeaders.isEmpty()) {
                item(key = "usage_data_empty") {
                    Text(
                        text = if (uiState.networkFilter == UsageNetworkFilter.MOBILE &&
                            uiState.mobileDataLimited
                        ) {
                            "Android hides mobile data per-app on this phone — Wi-Fi totals are unaffected."
                        } else {
                            "No ${uiState.networkFilter.label} traffic recorded in this period."
                        },
                        style = RubidiumTheme.typography.body,
                        color = colors.muted
                    )
                }
            } else {
                itemsIndexed(
                    items = dataLeaders,
                    key = { _, entry -> "data_${entry.app.packageName}" }
                ) { idx, entry ->
                    LeaderboardRow(
                        rank = idx + 1,
                        name = entry.app.name,
                        hueIndex = entry.app.hueIndex,
                        metricLabel = Formatters.formatSessionMb(entry.displayValue),
                        progress = entry.progress,
                        barColor = dataAccent,
                        testTag = "usage_data_row_${entry.app.packageName}",
                        onClick = {
                            onOpenAppDetail(entry.app.packageName, AppDetailTab.DATA)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LeaderboardRow(
    rank: Int,
    name: String,
    hueIndex: Int,
    metricLabel: String,
    progress: Float,
    barColor: Color,
    testTag: String,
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
            .inkPressable(testTag = testTag, onClick = onClick)
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(sizes.usageRankBadgeSize)
                .clip(RoundedCornerShape(radii.chip))
                .background(if (rank <= 3) barColor else colors.well),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$rank",
                style = typography.label,
                color = if (rank <= 3) colors.onHue(barColor) else colors.muted
            )
        }
        Spacer(Modifier.width(spacing.sm))
        AppSquircleIcon(name = name, hueIndex = hueIndex)
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = name,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = metricLabel,
                    style = typography.label,
                    color = colors.ink
                )
            }
            Spacer(Modifier.height(spacing.xs))
            SegBar(
                progress = progress,
                hue = barColor,
                height = sizes.miniBarHeight
            )
        }
    }
}
