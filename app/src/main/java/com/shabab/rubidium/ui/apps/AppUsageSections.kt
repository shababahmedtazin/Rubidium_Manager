package com.shabab.rubidium.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.UsageNetworkFilter
import com.shabab.rubidium.data.real.usage.UsageWindows
import com.shabab.rubidium.domain.FormatUtils
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.SignalDot
import java.time.Instant
import java.time.ZoneId

/**
 * W7.3 — App detail Battery + Data tabs.
 *
 * Battery is an estimate (foreground time + half-weighted foreground-service
 * time, shared across apps) and is labelled as such; Android exposes no
 * per-app battery drain to apps. Data comes from NetworkStatsManager; when
 * mobile data is Limited on this phone the Mobile view says so instead of
 * showing zeros.
 */
@Composable
internal fun AppBatterySection(app: AppRecord) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fgMs = app.foregroundMsToday
    val svcMs = app.foregroundServiceMsToday
    val totalMs = fgMs + svcMs

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "app_battery_estimate_panel") {
            SectionHeader(
                title = "Battery Today (Estimated)",
                actionLabel = Formatters.formatPercent(app.batteryPercentToday),
                actionColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "Estimated from foreground time; Android doesn't expose per-app battery to apps.",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.gap))
            if (totalMs > 0L) {
                val fgFrac = fgMs.toFloat() / totalMs.toFloat()
                SegBar(
                    segments = listOf(
                        fgFrac to colors.appsHue,
                        (1f - fgFrac) to colors.hardwareHue
                    ),
                    height = RubidiumTheme.sizes.storageBarHeight
                )
                Spacer(Modifier.height(spacing.gap))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalDot(color = colors.appsHue)
                    Spacer(Modifier.width(spacing.xs))
                    Text(
                        text = "Foreground ${FormatUtils.duration(fgMs / 1_000L)}",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.width(spacing.gap))
                    SignalDot(color = colors.hardwareHue)
                    Spacer(Modifier.width(spacing.xs))
                    Text(
                        text = "Background service ${FormatUtils.duration(svcMs / 1_000L)}",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            } else {
                Text(
                    text = "No foreground time recorded yet today.",
                    style = typography.body,
                    color = colors.muted
                )
            }
        }

        if (app.battery7d.isNotEmpty() && app.battery7d.any { it > 0f }) {
            val labels = remember {
                UsageWindows.dayWindows(7, System.currentTimeMillis())
                    .map { (start, _) -> UsageWindows.dayLabel(start) }
            }
            Panel(testTag = "app_battery_7d_panel") {
                SectionHeader(
                    title = "Daily Share — Last 7 Days",
                    actionLabel = "avg ${Formatters.formatPercent(app.battery7d.average().toFloat())}",
                    actionColor = colors.hardwareHue
                )
                Spacer(Modifier.height(spacing.gap))
                BarChart(
                    values = app.battery7d,
                    barColor = colors.hardwareHue,
                    bottomLabels = labels,
                    secondaryLabels = app.battery7d.map { "${it.toInt()}%" }
                )
            }
        } else {
            DefinitionGrid(
                items = listOf(
                    DefinitionItem(
                        label = "Share today",
                        value = Formatters.formatPercent(app.batteryPercentToday),
                        testTag = "app_battery_share_today"
                    ),
                    DefinitionItem(
                        label = "Foreground",
                        value = FormatUtils.duration(fgMs / 1_000L),
                        testTag = "app_battery_fg_today"
                    )
                )
            )
        }
    }
}

@Composable
internal fun AppDataSection(
    app: AppRecord,
    network: UsageNetworkFilter,
    onSelectNetwork: (UsageNetworkFilter) -> Unit,
    mobileLimited: Boolean
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val isWifi = network == UsageNetworkFilter.WIFI
    val todayMb = if (isWifi) app.wifiMbToday else app.mobileMbToday
    val series = if (isWifi) app.wifi30dMb else app.mobile30dMb
    val networkOptions = remember { UsageNetworkFilter.entries.map { it to it.label } }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Segmented(
            options = networkOptions,
            selected = network,
            onSelect = onSelectNetwork,
            testTagPrefix = "app_detail_data_network"
        )

        if (!isWifi && mobileLimited) {
            Panel(testTag = "app_data_mobile_limited_panel") {
                SectionHeader(
                    title = "Mobile Data (Limited)",
                    actionColor = colors.warn
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Android hides mobile data per-app on this phone, so no mobile numbers are shown — Wi-Fi totals above are unaffected.",
                    style = typography.body,
                    color = colors.muted
                )
            }
        } else {
            Panel(testTag = "app_data_today_panel") {
                SectionHeader(
                    title = "Data — ${network.label}",
                    actionLabel = Formatters.formatSessionMb(todayMb),
                    actionColor = colors.appsHue
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "${Formatters.formatSessionMb(series.sum())} in the last ${series.size} days",
                    style = typography.label,
                    color = colors.muted
                )
            }

            if (series.isNotEmpty() && series.any { it > 0f }) {
                val labels = remember {
                    val zone = ZoneId.systemDefault()
                    UsageWindows.dayWindows(series.size, System.currentTimeMillis()).mapIndexed { idx, (start, _) ->
                        val dayOfMonth = Instant.ofEpochMilli(start).atZone(zone).dayOfMonth.toString()
                        if (idx % 5 == 4 || idx == series.size - 1) dayOfMonth else ""
                    }
                }
                Panel(testTag = "app_data_30d_panel") {
                    SectionHeader(
                        title = "Daily ${network.label} — Last ${series.size} Days",
                        actionLabel = "max ${Formatters.formatSessionMb(series.maxOrNull() ?: 0f)}",
                        actionColor = colors.appsHue
                    )
                    Spacer(Modifier.height(spacing.gap))
                    BarChart(
                        values = series,
                        barColor = colors.appsHue,
                        bottomLabels = labels
                    )
                }
            } else {
                Text(
                    text = "No ${network.label.lowercase()} traffic recorded in the last 30 days.",
                    style = typography.body,
                    color = colors.muted
                )
            }
        }
    }
}
