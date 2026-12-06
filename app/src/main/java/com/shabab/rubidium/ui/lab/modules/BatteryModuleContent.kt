package com.shabab.rubidium.ui.lab.modules

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.BatteryChargerType
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.ChargingSessionRecord
import com.shabab.rubidium.data.model.ChargingSpan
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.NeedsAccessRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatteryPlateHero(
    telemetry: BatteryTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported

    val wattsText = String.format(Locale.US, "%.1f", telemetry.chargeWatts)
    val powerStateLabel = if (telemetry.isCharging) "Charging speed" else "Discharge rate"

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.gap),
        verticalArrangement = Arrangement.Bottom
    ) {
        Numeral(
            text = if (isUnsupported) "—" else "${telemetry.levelPercent.roundToInt()}",
            unit = if (isUnsupported) null else "%",
            size = NumeralSize.TITLE_32,
            color = fg
        )
        if (!isUnsupported) {
            Numeral(
                text = wattsText,
                unit = "W",
                size = NumeralSize.TITLE_32,
                color = fg
            )
        }
    }
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = if (isUnsupported) {
            "Not on this device"
        } else {
            "$powerStateLabel · ${telemetry.chargerTypeDetail} · ${telemetry.timeEstimateLabel} (Estimated)"
        },
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatteryHeroCard(
    telemetry: BatteryTelemetry,
    isPaused: Boolean
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val liquidHue = colors.cleanHue

    val boltPulse = if (telemetry.isCharging && !isPaused && !motion.isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "bolt_pulse")
        val anim by transition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.14f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bolt_scale"
        )
        anim
    } else {
        1f
    }

    val wattsValue = String.format(Locale.US, "%.1f", telemetry.chargeWatts)
    val maText = formatSignedMa(telemetry.currentMa)
    val powerFrac = (telemetry.chargeWatts / 45f).coerceIn(0.06f, 1f)
    val powerHue = if (telemetry.isCharging) liquidHue else colors.hardwareHue

    Panel(testTag = "battery_hero_card") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidBatteryIllustration(
                levelPercent = telemetry.levelPercent,
                isCharging = telemetry.isCharging,
                isPaused = isPaused,
                liquidColor = liquidHue
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.Center
                ) {
                    Numeral(
                        value = telemetry.levelPercent,
                        unit = "%",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink
                    )
                    if (telemetry.isCharging) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = "Charging",
                            tint = colors.signalText,
                            modifier = Modifier
                                .size(sizes.iconSize)
                                .scale(boltPulse)
                                .alpha(if (boltPulse > 1f) 1f else 0.85f)
                        )
                    }
                }
                Text(
                    text = if (telemetry.isCharging) {
                        "Charging · ${telemetry.chargerType.label}"
                    } else {
                        "Discharging"
                    },
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = "${telemetry.timeEstimateLabel} (Estimated)",
                    style = typography.label,
                    color = colors.muted
                )
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Numeral(
                        text = wattsValue,
                        unit = "W",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink,
                        modifier = Modifier.testTag("battery_power_numeral")
                    )
                    Text(
                        text = "$maText · ${if (telemetry.isCharging) "Charging speed" else "Discharge draw"}",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        Spacer(Modifier.height(spacing.gap))
        SegBar(
            progress = powerFrac,
            hue = powerHue,
            height = sizes.segBarHeight
        )
    }
}

@Composable
private fun LiquidBatteryIllustration(
    levelPercent: Float,
    isCharging: Boolean,
    isPaused: Boolean,
    liquidColor: Color
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion

    val animateWave = !isPaused && !motion.isReducedMotion
    val wavePhase = if (!animateWave) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "battery_wave")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        anim
    }

    val clampedLevel = (levelPercent / 100f).coerceIn(0.05f, 1f)
    val bodyClip = androidx.compose.runtime.remember { Path() }
    val wavePath = androidx.compose.runtime.remember { Path() }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            modifier = Modifier.size(width = sizes.batteryCapWidth, height = sizes.batteryCapHeight)
        ) {
            val r = size.height * 0.45f
            drawRoundRect(
                color = if (isCharging) liquidColor else colors.muted,
                topLeft = Offset.Zero,
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(r, r)
            )
        }

        Canvas(
            modifier = Modifier
                .size(width = sizes.batteryArtWidth, height = sizes.batteryArtHeight)
                .clip(RoundedCornerShape(radii.panel))
        ) {
            val bodyW = size.width
            val bodyH = size.height
            val corner = radii.panel.toPx()

            drawRoundRect(
                color = colors.well,
                topLeft = Offset.Zero,
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(corner, corner)
            )

            bodyClip.reset()
            bodyClip.addRoundRect(
                RoundRect(
                    rect = Rect(0f, 0f, bodyW, bodyH),
                    cornerRadius = CornerRadius(corner, corner)
                )
            )

            clipPath(bodyClip) {
                val fillTopY = bodyH * (1f - clampedLevel)
                val waveAmp = if (!animateWave) 0f else bodyH * 0.032f
                wavePath.reset()
                wavePath.moveTo(0f, bodyH)
                wavePath.lineTo(0f, fillTopY)
                val steps = 24
                for (i in 0..steps) {
                    val frac = i / steps.toFloat()
                    val x = frac * bodyW
                    val y = fillTopY + sin(frac * 2f * PI.toFloat() + wavePhase) * waveAmp
                    wavePath.lineTo(x, y)
                }
                wavePath.lineTo(bodyW, bodyH)
                wavePath.close()
                drawPath(
                    path = wavePath,
                    color = liquidColor
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatteryControlsPanel(
    isPaused: Boolean,
    activeCharger: BatteryChargerType,
    onTogglePaused: () -> Unit,
    onSelectChargerType: (BatteryChargerType) -> Unit,
    onRequestResetSessionStats: () -> Unit,
    onOpenBatteryLog: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "battery_controls_panel") {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(
                text = "Simulated charger input",
                style = typography.label,
                color = colors.muted
            )
            ChipFlow(
                labels = BatteryChargerType.entries.map { it.label },
                selectedLabel = activeCharger.label,
                accentColor = colors.hardwareHue,
                testTagPrefix = "battery_charger_chip",
                onChipClick = { label ->
                    BatteryChargerType.entries.firstOrNull { it.label == label }?.let(onSelectChargerType)
                }
            )
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = if (isPaused) "Resume" else "Pause",
                    testTag = "battery_pause_btn",
                    variant = if (isPaused) InkButtonVariant.INK else InkButtonVariant.QUIET,
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    onClick = onTogglePaused
                )
                if (onOpenBatteryLog != null) {
                    InkButton(
                        text = "Battery log",
                        testTag = "battery_open_log_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.BatteryChargingFull,
                        onClick = onOpenBatteryLog
                    )
                }
                InkButton(
                    text = "Reset session stats",
                    testTag = "battery_reset_stats_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.RestartAlt,
                    onClick = onRequestResetSessionStats
                )
            }
        }
    }
}

@Composable
internal fun Battery24hChartCard(
    history: List<Float>,
    chargingSpans: List<ChargingSpan>
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val chargeBandColor = colors.cleanHue

    Panel(testTag = "battery_24h_chart_card") {
        SectionHeader(
            title = "24h Level & Charging",
            actionLabel = "Charging bands",
            actionColor = chargeBandColor
        )
        Spacer(Modifier.height(spacing.md))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.chartHeight)
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = spacing.md, vertical = spacing.sm)
            ) {
                if (history.size > 1) {
                    val lastIdx = (history.size - 1).toFloat()
                    chargingSpans.forEach { span ->
                        val startFrac = (span.startIndex / lastIdx).coerceIn(0f, 1f)
                        val endFrac = (span.endIndex / lastIdx).coerceIn(startFrac, 1f)
                        val x0 = startFrac * size.width
                        val w = ((endFrac - startFrac) * size.width).coerceAtLeast(spacing.sm.toPx())
                        drawRoundRect(
                            color = chargeBandColor.copy(alpha = 0.28f),
                            topLeft = Offset(x0, 0f),
                            size = Size(w, size.height),
                            cornerRadius = CornerRadius(spacing.sm.toPx(), spacing.sm.toPx())
                        )
                    }
                }
            }

            LineChart(
                values = history,
                lineColor = colors.ink,
                dotColor = colors.signal,
                height = sizes.chartHeight,
                compact = true,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = spacing.md, vertical = spacing.sm)
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "24h ago", style = typography.label, color = colors.muted)
            Text(text = "12h ago", style = typography.label, color = colors.muted)
            Text(text = "Now", style = typography.panelTitle, color = colors.ink)
        }
    }
}

@Composable
internal fun BatteryChargingHistorySection(
    telemetry: BatteryTelemetry,
    onSessionClick: (ChargingSessionRecord) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SectionHeader(title = "Charging History")
        telemetry.chargingHistory.forEach { session ->
            ListRow(
                title = "${session.dateLabel} · ${session.rangeLabel}",
                subtitle = "${session.windowLabel} · Peak ${String.format(Locale.US, "%.1f W", session.peakWatts)}",
                icon = Icons.Rounded.BatteryChargingFull,
                shape = RubidiumShape.SUNNY,
                onClick = { onSessionClick(session) },
                testTag = "battery_history_${session.id}",
                hue = colors.hardwareHue,
                trailingContent = {
                    Text(
                        text = session.durationLabel,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatteryChargeLimitCard(
    limitPct: Int,
    hasNotificationsPermission: Boolean,
    onRequestNotificationsPermission: (() -> Unit)?,
    onChangeLimit: (Int) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "battery_charge_limit_card") {
        SectionHeader(
            title = "Charge limit alert",
            actionLabel = "$limitPct%",
            actionColor = colors.signalText
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Alert chime and toast trigger when charge reaches your target ceiling.",
            style = typography.body,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.md))
        InkSlider(
            value = limitPct.toFloat(),
            onValueChange = { raw ->
                onChangeLimit(((raw / 5f).roundToInt() * 5).coerceIn(50, 100))
            },
            testTag = "battery_limit_slider",
            valueRange = 50f..100f,
            steps = 10,
            onColor = colors.signal
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(text = "50%", style = typography.label, color = colors.muted)
            Text(text = "80% Longevity", style = typography.label, color = colors.ink)
            Text(text = "100%", style = typography.label, color = colors.muted)
        }
        if (!hasNotificationsPermission && onRequestNotificationsPermission != null) {
            Spacer(Modifier.height(spacing.md))
            NeedsAccessRow(
                permissionTitle = "Notifications",
                reason = "Needed to post charge-ceiling and thermal alerts when Rubidium runs in the background.",
                worksWithoutIt = "In-app charge limit indicator, battery gauge, and history remain active.",
                onGrant = onRequestNotificationsPermission,
                accentColor = colors.signal,
                testTag = "battery_notifications_needs_access",
                grantTestTag = "battery_notifications_grant_btn"
            )
        }
    }
}

@Composable
/**
 * W9.3 — the confirm dialog now carries an "Also clear health
 * history" checkbox: without it the baselines survive the reset, with
 * it they are cleared too. The checkbox uses the app's custom
 * check-box visual (HardwareTestsScreen pattern).
 */
internal fun BatteryResetStatsConfirmDialog(
    onConfirm: (clearHealthHistory: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    var clearHealthHistory by remember { mutableStateOf(false) }
    Dialog(
        title = "Reset session stats?",
        subtitle = "Clears Screen-on time, drain/hr, deep-sleep ratio, and session current log back to zero.",
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = "Reset stats",
                testTag = "battery_reset_confirm_btn",
                variant = InkButtonVariant.INK,
                onClick = { onConfirm(clearHealthHistory) }
            )
        },
        dismissButton = {
            InkButton(
                text = "Cancel",
                testTag = "battery_reset_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss
            )
        }
    ) {
        val boxShape = RoundedCornerShape(RubidiumTheme.radii.badge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { clearHealthHistory = !clearHealthHistory }
                .testTag("battery_reset_clear_health_row"),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(sizes.appCheckboxSize)
                    .clip(boxShape)
                    .background(
                        if (clearHealthHistory) colors.hardwareHue else colors.well,
                        boxShape
                    )
                    .controlOutline(boxShape),
                contentAlignment = Alignment.Center
            ) {
                if (clearHealthHistory) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = colors.onHue(colors.hardwareHue),
                        modifier = Modifier.size(sizes.iconSm)
                    )
                }
            }
            Text(
                text = "Also clear health history",
                style = typography.body,
                color = colors.ink,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Health baselines are kept unless this is checked. The health estimate itself comes from sessions, so it resets either way.",
            style = typography.label,
            color = colors.muted
        )
    }
}

internal fun formatSignedMa(currentMa: Int): String = if (currentMa >= 0) {
    "+%,d mA".format(Locale.US, currentMa)
} else {
    "%,d mA".format(Locale.US, currentMa)
}

internal fun formatSignedMaNumber(currentMa: Int): String = if (currentMa >= 0) {
    "+%,d".format(Locale.US, currentMa)
} else {
    "%,d".format(Locale.US, currentMa)
}
