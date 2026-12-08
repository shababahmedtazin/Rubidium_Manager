package com.shabab.rubidium.ui.usedphone

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.model.DataUsageSnapshot
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.UsageNetworkFilter
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.apps.AppSquircleIcon
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.NeedsAccessRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DataUsageScreen(
    viewModel: DataUsageViewModel,
    onBack: () -> Unit,
    onOpenAppDetail: (packageName: String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRequestUsagePermission: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val accent = colors.appsHue

    BackHandler { onBack() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    val periodOptions = remember { DataUsagePeriod.entries.map { it to it.label } }
    val networkOptions = remember { UsageNetworkFilter.entries.map { it to it.label } }

    InkLazyScaffold(
        title = stringResource(R.string.used_data_usage_title),
        overline = "Wi-Fi, mobile plan & per-app ranking",
        plateHue = accent,
        titleTestTag = "data_usage_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "data_usage_back_btn",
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
                testTag = "data_usage_access_toggle_pill",
                leadingDotColor = if (uiState.usageAccessGranted) colors.cleanHue else colors.warn
            )
        },
        modifier = modifier
    ) {
        if (!uiState.usageAccessGranted) {
            item(key = "data_usage_needs_access") {
                NeedsAccessRow(
                    permissionTitle = "Usage access",
                    reason = "Allow Rubidium to read NetworkStatsManager traffic totals so Wi-Fi, mobile data, and daily plan budgets stay accurate.",
                    worksWithoutIt = "Your plan limit, cycle day, and alert thresholds remain editable below.",
                    icon = Icons.Rounded.DataUsage,
                    shape = RubidiumShape.CLOVER_4,
                    accentColor = accent,
                    grantLabel = "Grant",
                    testTag = "data_usage_needs_access",
                    grantTestTag = "data_usage_needs_access_grant_btn",
                    onGrant = {
                        if (onRequestUsagePermission != null) {
                            onRequestUsagePermission()
                        } else {
                            viewModel.grantUsageAccess()
                        }
                    }
                )
            }
        } else if (uiState.usageState !is ResourceState.Success) {
            item(key = "data_usage_state") {
                StateContainer(
                    state = uiState.usageState,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else {
            val data = (uiState.usageState as ResourceState.Success<DataUsageSnapshot>).data
            val combinedMb = (data.wifiTotalMb + data.mobileTotalMb).coerceAtLeast(1f)
            val wifiFrac = (data.wifiTotalMb / combinedMb).coerceIn(0.04f, 0.96f)
            val mobileFrac = (data.mobileTotalMb / combinedMb).coerceIn(0.04f, 0.96f)

            item(key = "data_usage_period_segmented") {
                Segmented(
                    options = periodOptions,
                    selected = data.period,
                    onSelect = viewModel::selectPeriod,
                    testTagPrefix = "data_usage_period"
                )
            }

            item(key = "data_usage_totals_card") {
                val wifiDisplay = splitDataValueUnit(data.wifiTotalMb)
                val mobileDisplay = splitDataValueUnit(data.mobileTotalMb)
                Panel(testTag = "data_usage_totals_panel") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sectionGap),
                        verticalArrangement = Arrangement.spacedBy(spacing.gap)
                    ) {
                        Column(modifier = Modifier.testTag("data_usage_wifi_total")) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                SignalDot(color = colors.appsHue)
                                Text(
                                    text = "Wi-Fi",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            Numeral(
                                text = wifiDisplay.first,
                                unit = wifiDisplay.second,
                                size = NumeralSize.TITLE_32,
                                color = colors.ink
                            )
                        }
                        Column(modifier = Modifier.testTag("data_usage_mobile_total")) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                SignalDot(color = colors.filesHue)
                                Text(
                                    text = "Mobile",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            // W9.4 — Android hides the mobile totals on
                            // some phones: "—" is unknown, never a zero.
                            if (data.mobileLimited) {
                                Numeral(
                                    text = "—",
                                    unit = "Limited",
                                    size = NumeralSize.TITLE_32,
                                    color = colors.ink
                                )
                            } else {
                                Numeral(
                                    text = mobileDisplay.first,
                                    unit = mobileDisplay.second,
                                    size = NumeralSize.TITLE_32,
                                    color = colors.ink
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(spacing.gap))

                    SegBar(
                        segments = listOf(
                            wifiFrac to colors.appsHue,
                            mobileFrac to colors.filesHue
                        ),
                        height = sizes.storageBarHeight,
                        modifier = Modifier.testTag("data_usage_split_bar")
                    )

                    Spacer(Modifier.height(spacing.sm))

                    // W9.4 — when mobile is hidden the "combined" total
                    // would be a Wi-Fi-only number mislabelled as combined.
                    Text(
                        text = if (data.mobileLimited) {
                            "${data.period.label} Wi-Fi: ${Formatters.formatSessionMb(data.wifiTotalMb)} (Estimated) · mobile hidden by Android"
                        } else {
                            "${data.period.label} combined: ${Formatters.formatSessionMb(data.wifiTotalMb + data.mobileTotalMb)} (Estimated)"
                        },
                        style = typography.label,
                        color = colors.muted
                    )

                    if (data.mobileLimited) {
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = "Mobile totals are hidden by Android on this phone, so the plan card below is paused — Wi-Fi totals are still live.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }

            item(key = "data_usage_bar_chart") {
                Panel(testTag = "data_usage_daily_chart_panel") {
                    SectionHeader(
                        title = "Per-day usage",
                        actionLabel = data.period.label,
                        actionColor = colors.appsHue
                    )
                    Spacer(Modifier.height(spacing.md))
                    BarChart(
                        values = data.dailyBreakdown.map { it.totalMb },
                        barColor = colors.appsHue,
                        bottomLabels = data.dailyBreakdown.map { it.label },
                        secondaryLabels = data.dailyBreakdown.map { Formatters.formatSessionMb(it.totalMb) },
                        modifier = Modifier.testTag("data_usage_daily_chart")
                    )
                }
            }

            item(key = "data_usage_plan_card") {
                DataUsagePlanCard(
                    snapshot = data,
                    // W9.4 — the plan is mobile-based; with mobile hidden
                    // its numbers are unknown, so the card is paused.
                    planEnabled = !data.mobileLimited,
                    limitInput = uiState.limitInput,
                    onLimitChange = viewModel::updateLimitInput,
                    onApplyLimitPreset = viewModel::applyLimitPreset,
                    onAdjustCycleDay = viewModel::adjustBillingCycleDay,
                    onToggleAlert80 = viewModel::setAlert80,
                    onToggleAlert100 = viewModel::setAlert100
                )
            }

            item(key = "data_usage_apps_header") {
                SectionHeader(
                    title = "Data by app",
                    actionLabel = uiState.networkFilter.label,
                    actionColor = if (uiState.networkFilter == UsageNetworkFilter.WIFI) colors.appsHue else colors.filesHue
                )
            }

            item(key = "data_usage_network_segmented") {
                Segmented(
                    options = networkOptions,
                    selected = uiState.networkFilter,
                    onSelect = viewModel::selectNetwork,
                    testTagPrefix = "data_usage_network"
                )
            }

            if (uiState.rankedApps.isEmpty()) {
                item(key = "data_usage_apps_empty") {
                    EmptyState(
                        title = "No app traffic recorded",
                        subtitle = "No ${uiState.networkFilter.label} traffic found for ${data.period.label.lowercase()}.",
                        accentColor = accent
                    )
                }
            } else {
                val barColor = if (uiState.networkFilter == UsageNetworkFilter.WIFI) colors.appsHue else colors.filesHue
                itemsIndexed(
                    items = uiState.rankedApps,
                    key = { _, entry -> "du_app_${entry.app.packageName}" }
                ) { idx, entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = sizes.listRowMinHeight)
                            .clip(RoundedCornerShape(radii.panel))
                            .inkPressable(
                                testTag = "data_usage_app_row_${entry.app.packageName}",
                                onClick = { onOpenAppDetail(entry.app.packageName) }
                            )
                            .padding(horizontal = spacing.sm, vertical = spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(sizes.usageRankBadgeSize)
                                .clip(RoundedCornerShape(radii.chip))
                                .background(if (idx < 3) barColor else colors.well),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = typography.label,
                                color = if (idx < 3) colors.onHue(barColor) else colors.muted
                            )
                        }
                        Spacer(Modifier.width(spacing.sm))
                        AppSquircleIcon(name = entry.app.name, hueIndex = entry.app.hueIndex)
                        Spacer(Modifier.width(spacing.md))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.app.name,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(spacing.sm))
                                Text(
                                    text = Formatters.formatSessionMb(entry.usedMb),
                                    style = typography.label,
                                    color = colors.ink
                                )
                            }
                            Spacer(Modifier.height(spacing.xs))
                            SegBar(
                                progress = entry.progress,
                                hue = barColor,
                                height = sizes.miniBarHeight
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DataUsagePlanCard(
    snapshot: DataUsageSnapshot,
    limitInput: String,
    onLimitChange: (String) -> Unit,
    onApplyLimitPreset: (Float) -> Unit,
    onAdjustCycleDay: (Int) -> Unit,
    onToggleAlert80: (Boolean) -> Unit,
    onToggleAlert100: (Boolean) -> Unit,
    // W9.4 — false when mobile totals are Limited: the plan's numbers
    // are unknown, so the card shows "—" and its controls are inert.
    planEnabled: Boolean = true
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val fieldShape = RoundedCornerShape(radii.inner)

    val budgetSplit = splitDataValueUnit(snapshot.dailyBudgetMb)

    Panel(testTag = "data_usage_plan_card") {
        SectionHeader(
            title = "Mobile Data Plan",
            actionLabel = if (planEnabled) {
                "${snapshot.cycleUsedPercent}% of ${snapshot.plan.monthlyLimitGb.toInt()} GB"
            } else {
                "—"
            },
            actionColor = when {
                snapshot.alert100Triggered -> colors.danger
                snapshot.alert80Triggered -> colors.warn
                else -> colors.appsHue
            }
        )

        Spacer(Modifier.height(spacing.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Daily budget suggestion",
                    style = typography.label,
                    color = colors.muted
                )
                if (planEnabled) {
                    Numeral(
                        text = budgetSplit.first,
                        unit = "${budgetSplit.second}/day",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink,
                        modifier = Modifier.testTag("data_usage_daily_budget")
                    )
                    Text(
                        text = "${snapshot.cycleDaysRemaining} days remaining · ${Formatters.formatSessionMb(snapshot.cycleMobileUsedMb)} mobile used in cycle",
                        style = typography.label,
                        color = colors.muted
                    )
                } else {
                    Numeral(
                        text = "—",
                        unit = "/day",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink,
                        modifier = Modifier.testTag("data_usage_daily_budget")
                    )
                    Text(
                        text = "Mobile plan tracking is paused while Android hides the mobile totals.",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        if (snapshot.alert100Triggered || snapshot.alert80Triggered) {
            Spacer(Modifier.height(spacing.md))
            val bannerColor = if (snapshot.alert100Triggered) colors.danger else colors.warn
            val bannerText = if (snapshot.alert100Triggered) {
                "100% plan limit reached (${snapshot.cycleUsedPercent}% used)"
            } else {
                "80% plan threshold reached (${snapshot.cycleUsedPercent}% used)"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.chip))
                    .background(colors.well)
                    .padding(horizontal = spacing.md, vertical = spacing.sm)
                    .testTag("data_usage_alert_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(color = bannerColor)
                Text(
                    text = bannerText,
                    style = typography.label,
                    color = colors.ink
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Text(
            text = "Monthly limit (GB)",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.buttonHeight)
                .clip(fieldShape)
                .background(colors.well, fieldShape)
                .controlOutline(fieldShape)
                .padding(horizontal = spacing.gap, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (limitInput.isEmpty()) {
                    Text(
                        text = "Enter GB limit (e.g. 50)",
                        style = typography.body,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = limitInput,
                    onValueChange = onLimitChange,
                    singleLine = true,
                    enabled = planEnabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = typography.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.appsHue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("data_usage_limit_input")
                )
            }
            Text(
                text = "GB",
                style = typography.label,
                color = colors.muted
            )
        }

        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            listOf(10f, 25f, 50f, 100f).forEach { preset ->
                Chip(
                    label = "${preset.toInt()} GB",
                    selected = snapshot.plan.monthlyLimitGb.toInt() == preset.toInt(),
                    selectedColor = colors.appsHue,
                    testTag = "data_usage_limit_preset_${preset.toInt()}",
                    // Chip has no enabled param; guard the tap instead.
                    onClick = { if (planEnabled) onApplyLimitPreset(preset) }
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Billing-cycle day",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = "Resets on day ${snapshot.plan.billingCycleDay} of every month",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Decrease cycle day",
                    testTag = "data_usage_cycle_minus_btn",
                    variant = InkButtonVariant.ICON,
                    icon = Icons.Rounded.Remove,
                    hue = colors.well,
                    enabled = planEnabled,
                    contentDescription = "Previous day",
                    onClick = { onAdjustCycleDay(-1) }
                )
                Text(
                    text = "${snapshot.plan.billingCycleDay}",
                    style = typography.panelTitle,
                    color = colors.ink,
                    modifier = Modifier.testTag("data_usage_cycle_day_value")
                )
                InkButton(
                    text = "Increase cycle day",
                    testTag = "data_usage_cycle_plus_btn",
                    variant = InkButtonVariant.ICON,
                    icon = Icons.Rounded.Add,
                    hue = colors.well,
                    enabled = planEnabled,
                    contentDescription = "Next day",
                    onClick = { onAdjustCycleDay(1) }
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Alert at 80%",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = "Warn before crossing the soft cap",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.width(spacing.sm))
            InkSwitch(
                checked = snapshot.plan.alertAt80Percent,
                onCheckedChange = onToggleAlert80,
                testTag = "data_usage_alert_80_switch",
                onColor = colors.appsHue,
                enabled = planEnabled,
                contentDescription = "Alert at 80%"
            )
        }

        Spacer(Modifier.height(spacing.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Alert at 100%",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = "Alert when monthly plan reaches full capacity",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.width(spacing.sm))
            InkSwitch(
                checked = snapshot.plan.alertAt100Percent,
                onCheckedChange = onToggleAlert100,
                testTag = "data_usage_alert_100_switch",
                onColor = colors.danger,
                enabled = planEnabled,
                contentDescription = "Alert at 100%"
            )
        }
    }
}

private fun splitDataValueUnit(mb: Float): Pair<String, String> = if (mb >= 1024f) {
    String.format(Locale.US, "%.1f", mb / 1024f) to "GB"
} else {
    String.format(Locale.US, "%.0f", mb) to "MB"
}
