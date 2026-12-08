package com.shabab.rubidium.ui.usedphone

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.real.battery.monitor.MonitorFormatter
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline

const val ROUTE_BATTERY_MONITOR_SETTINGS = "battery-monitor-settings"

enum class BatteryMonitorMetric(
    val key: String,
    val label: String,
    val sampleCompactValue: String,
    val sampleExpandedValue: String
) {
    ACTIVE_DRAIN("active_drain", "Active drain", "Active −6.2 %/h", "−6.2 %/h"),
    IDLE_DRAIN("idle_drain", "Idle drain", "Idle −0.4 %/h", "−0.4 %/h"),
    SCREEN_ON("screen_on", "Screen on", "Screen on 2h 14m", "2h 14m"),
    SCREEN_OFF("screen_off", "Screen off", "Screen off 6h 40m", "6h 40m"),
    AWAKE("awake", "Awake", "Awake 3h 02m", "3h 02m"),
    DEEP_SLEEP("deep_sleep", "Deep sleep", "Deep sleep 5h 52m", "5h 52m (88%)"),
    LAST_CHARGED("last_charged", "Last charged", "Charged 5h ago", "5h ago · 22% to 100%"),
    CURRENT_AND_POWER("current_and_power", "Current and power", "−420 mA · 1.6 W", "−420 mA · 1.6 W"),
    TEMPERATURE("temperature", "Temperature", "31.4 °C", "31.4 °C"),
    TIME_TO_FULL("time_to_full", "Time to full", "Full in 48m", "48m remaining")
}

enum class BatteryMonitorInterval(val label: String) {
    SEC_30("30 s"),
    MIN_1("1 min"),
    MIN_5("5 min")
}

enum class StatusBarIconChoice(val label: String, val previewBadge: String) {
    LEVEL("Level", "64%"),
    CURRENT("Current", "−420"),
    TEMPERATURE("Temperature", "31°"),
    POWER("Power", "1.6W")
}

@Immutable
data class BatteryMonitorConfig(
    val showNotification: Boolean = true,
    val enabledMetrics: Set<BatteryMonitorMetric> = setOf(
        BatteryMonitorMetric.ACTIVE_DRAIN,
        BatteryMonitorMetric.IDLE_DRAIN,
        BatteryMonitorMetric.SCREEN_ON
    ),
    val compactOrder: List<BatteryMonitorMetric> = BatteryMonitorMetric.entries,
    val updateInterval: BatteryMonitorInterval = BatteryMonitorInterval.MIN_1,
    val statusBarIcon: StatusBarIconChoice = StatusBarIconChoice.LEVEL,
    val showOnLockScreen: Boolean = true,
    val startOnBoot: Boolean = false
) {
    val orderedSelectedMetrics: List<BatteryMonitorMetric>
        get() = compactOrder.filter { it in enabledMetrics }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationPreview(
    config: BatteryMonitorConfig,
    modifier: Modifier = Modifier,
    accent: Color = RubidiumTheme.colors.hardwareHue,
    /**
     * W9.2 — the exact model the foreground service posts, built by the
     * SAME MonitorFormatter from the same live data. The preview renders
     * this (never the hardcoded samples): the collapsed line, the
     * expanded rows and the status-bar badge all come from [model].
     * Null until the first live read — then "—" values, never samples.
     */
    model: MonitorFormatter.NotificationModel? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val selectedRows = config.orderedSelectedMetrics
    val collapsedLine = when {
        selectedRows.isEmpty() -> "No metrics selected — toggle content switches below"
        model != null -> model.collapsedLine
        else -> "Collecting data…"
    }
    val statusBarBadge = model?.iconText ?: config.statusBarIcon.previewBadge

    Panel(
        modifier = modifier.testTag("notification_preview_panel"),
        testTag = "notification_preview_root"
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(color = if (config.showNotification) accent else colors.muted)
                Text(
                    text = "Live notification preview",
                    style = typography.panelTitle,
                    color = colors.ink
                )
            }
            LabPill(
                text = if (config.showNotification) "Icon: $statusBarBadge" else "Off",
                hue = if (config.showNotification) accent else colors.well,
                testTag = "notification_preview_icon_pill"
            )
        }

        Spacer(Modifier.height(spacing.md))

        if (!config.showNotification) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.inner))
                    .background(colors.well)
                    .padding(spacing.gap)
                    .testTag("notification_preview_disabled"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    tint = colors.muted
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Monitor notification is off",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = "Turn on \"Show battery monitor notification\" to preview collapsed and expanded cards.",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
            return@Panel
        }

        // State 1: Collapsed one-line notification
        Text(
            text = "Collapsed",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        NotificationCardFrame(
            statusBarBadge = statusBarBadge,
            headerMeta = "${config.updateInterval.label} · ${if (config.showOnLockScreen) "Lock screen" else "Unlocked"}",
            expanded = false,
            accent = accent,
            testTag = "notification_preview_collapsed"
        ) {
            Text(
                text = collapsedLine,
                style = typography.body,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("notification_preview_collapsed_line")
            )
        }

        Spacer(Modifier.height(spacing.gap))

        // State 2: Expanded notification with all selected rows
        Text(
            text = "Expanded",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        NotificationCardFrame(
            statusBarBadge = statusBarBadge,
            headerMeta = buildString {
                append(model?.levelPercent?.let { "$it%" } ?: "—%")
                append(" · every ")
                append(config.updateInterval.label)
                if (config.startOnBoot) append(" · Boot")
            },
            expanded = true,
            accent = accent,
            testTag = "notification_preview_expanded"
        ) {
            if (selectedRows.isEmpty()) {
                Text(
                    text = "No rows selected. Enable switches below to populate the shade.",
                    style = typography.label,
                    color = colors.muted
                )
            } else if (model != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    model.expandedLines.forEachIndexed { index, line ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notification_preview_row_${line.key}"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = line.label,
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = spacing.sm),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = line.expandedValue,
                                style = typography.body,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (index < model.expandedLines.lastIndex) {
                            HorizontalDivider(color = colors.well)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    selectedRows.forEachIndexed { index, metric ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notification_preview_row_${metric.key}"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = metric.label,
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = spacing.sm),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = MonitorFormatter.MISSING,
                                style = typography.body,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (index < selectedRows.lastIndex) {
                            HorizontalDivider(color = colors.well)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationCardFrame(
    statusBarBadge: String,
    headerMeta: String,
    expanded: Boolean,
    accent: Color,
    testTag: String,
    body: @Composable () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val cardShape = RoundedCornerShape(radii.inner)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.well, cardShape)
            .controlOutline(cardShape)
            .padding(spacing.md)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(radii.badge))
                    .background(accent)
                    .padding(horizontal = spacing.sm, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = colors.onHue(accent),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = statusBarBadge,
                        style = typography.label,
                        color = colors.onHue(accent),
                        maxLines = 1
                    )
                }
            }

            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Rubidium",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = headerMeta,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(sizes.iconSm)
            )
        }

        body()
    }
}
