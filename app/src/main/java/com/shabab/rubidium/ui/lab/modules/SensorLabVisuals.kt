package com.shabab.rubidium.ui.lab.modules

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSensorEntry
import com.shabab.rubidium.data.model.LabSensorVisualKind
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun labSensorIcon(sensorId: String): ImageVector = when (sensorId) {
    "accelerometer", "linear_accel" -> Icons.Rounded.Speed
    "gyroscope" -> Icons.Rounded.RotateRight
    "gravity" -> Icons.Rounded.Sensors
    "rotation_vector", "game_rotation", "orientation" -> Icons.Rounded.ScreenRotation
    "step_counter", "significant_motion", "pickup_gesture" -> Icons.Rounded.DirectionsWalk
    "magnetometer" -> Icons.Rounded.Explore
    "proximity" -> Icons.Rounded.Straighten
    "ambient_light" -> Icons.Rounded.LightMode
    "barometer" -> Icons.Rounded.Compress
    "ambient_temp" -> Icons.Rounded.Thermostat
    "humidity" -> Icons.Rounded.WaterDrop
    else -> Icons.Rounded.Sensors
}

@Composable
internal fun SensorLabVisualPanel(
    sensor: LabSensorEntry,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion

    Panel(
        modifier = modifier.testTag("sensor_visual_${sensor.id}")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (sensor.visualKind) {
                LabSensorVisualKind.BUBBLE_LEVEL -> {
                    val animX by animateFloatAsState(
                        targetValue = (sensor.x / 5f).coerceIn(-1f, 1f),
                        animationSpec = motion.expressiveSpring(),
                        label = "lab_bubble_x"
                    )
                    val animY by animateFloatAsState(
                        targetValue = (sensor.y / 5f).coerceIn(-1f, 1f),
                        animationSpec = motion.expressiveSpring(),
                        label = "lab_bubble_y"
                    )
                    Canvas(modifier = Modifier.size(sizes.sensorVisualSize)) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val outerR = size.minDimension * 0.46f
                        val centerZoneR = size.minDimension * 0.20f
                        val dotR = size.minDimension * 0.11f
                        val strokePx = sizes.chartLineStroke.toPx()

                        drawCircle(color = colors.well, radius = outerR, center = Offset(cx, cy))
                        drawCircle(color = colors.surface, radius = centerZoneR, center = Offset(cx, cy))
                        drawLine(
                            color = colors.muted.copy(alpha = 0.28f),
                            start = Offset(cx - outerR * 0.80f, cy),
                            end = Offset(cx + outerR * 0.80f, cy),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = colors.muted.copy(alpha = 0.28f),
                            start = Offset(cx, cy - outerR * 0.80f),
                            end = Offset(cx, cy + outerR * 0.80f),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round
                        )
                        val travel = outerR - dotR - spacing.sm.toPx()
                        drawCircle(
                            color = accentColor,
                            radius = dotR,
                            center = Offset(cx + animX * travel, cy + animY * travel)
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Flat bubble level · Tilt vector",
                        style = typography.label,
                        color = colors.muted
                    )
                }

                LabSensorVisualKind.COMPASS -> {
                    val headingDeg = if (sensor.id == "magnetometer") {
                        ((atan2(sensor.y.toDouble(), sensor.x.toDouble()) * 180.0 / PI) + 360.0) % 360.0
                    } else {
                        ((sensor.x.toDouble() % 360.0) + 360.0) % 360.0
                    }
                    val animHeading by animateFloatAsState(
                        targetValue = headingDeg.toFloat(),
                        animationSpec = motion.expressiveSpring(),
                        label = "lab_compass_deg"
                    )
                    Canvas(modifier = Modifier.size(sizes.sensorVisualSize)) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val r = size.minDimension * 0.46f
                        val tickStroke = sizes.gridLineStroke.toPx()
                        val needleStroke = sizes.miniBarHeight.toPx() * 0.65f

                        drawCircle(color = colors.well, radius = r, center = Offset(cx, cy))
                        // Cardinal tick marks (flat lines, no ring)
                        for (deg in 0 until 360 step 45) {
                            val rad = deg * PI / 180.0
                            val inner = if (deg % 90 == 0) r * 0.72f else r * 0.82f
                            val outer = r * 0.92f
                            val tickColor = if (deg == 0) colors.danger else colors.muted.copy(alpha = 0.45f)
                            drawLine(
                                color = tickColor,
                                start = Offset(cx + (sin(rad) * inner).toFloat(), cy - (cos(rad) * inner).toFloat()),
                                end = Offset(cx + (sin(rad) * outer).toFloat(), cy - (cos(rad) * outer).toFloat()),
                                strokeWidth = tickStroke,
                                cap = StrokeCap.Round
                            )
                        }
                        rotate(degrees = animHeading, pivot = Offset(cx, cy)) {
                            drawLine(
                                color = colors.danger,
                                start = Offset(cx, cy),
                                end = Offset(cx, cy - r * 0.62f),
                                strokeWidth = needleStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = colors.ink,
                                start = Offset(cx, cy),
                                end = Offset(cx, cy + r * 0.48f),
                                strokeWidth = needleStroke * 0.85f,
                                cap = StrokeCap.Round
                            )
                        }
                        drawCircle(color = colors.ink, radius = r * 0.13f, center = Offset(cx, cy))
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Heading ${headingDeg.roundToInt()}° · Flat compass",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }

                LabSensorVisualKind.LUX_METER -> {
                    val luxFraction = (sensor.x / 1000f).coerceIn(0.03f, 1f)
                    Numeral(
                        value = sensor.x,
                        unit = "lx",
                        size = NumeralSize.DISPLAY_72,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    SegBar(
                        progress = luxFraction,
                        hue = accentColor,
                        height = sizes.storageBarHeight
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "0 lx (Dark)", style = typography.label, color = colors.muted)
                        Text(text = "1,000+ lx (Bright)", style = typography.label, color = colors.muted)
                    }
                }

                LabSensorVisualKind.PROXIMITY_DOT -> {
                    val isNear = sensor.x < 2f
                    val dotScale by animateFloatAsState(
                        targetValue = if (isNear) 1.32f else 0.72f,
                        animationSpec = motion.expressiveSpring(),
                        label = "lab_prox_scale"
                    )
                    Canvas(modifier = Modifier.size(sizes.sensorVisualSize)) {
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        drawCircle(
                            color = colors.well,
                            radius = size.minDimension * 0.46f,
                            center = center
                        )
                        drawCircle(
                            color = if (isNear) colors.danger else accentColor,
                            radius = (sizes.sensorProximityDotSize.toPx() * 0.5f) * dotScale,
                            center = center
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = if (isNear) "Near (0.0 cm)" else "Clear (5.0 cm)",
                        style = typography.panelTitle,
                        color = if (isNear) colors.danger else colors.ink
                    )
                }

                LabSensorVisualKind.BAROMETER_DIAL -> {
                    // DonutGauge-free flat barometer dial: flat circular plate, radial ticks, flat needle
                    val norm = ((sensor.x - 980f) / 60f).coerceIn(0f, 1f)
                    val needleDeg = -120f + norm * 240f
                    val animNeedle by animateFloatAsState(
                        targetValue = needleDeg,
                        animationSpec = motion.expressiveSpring(),
                        label = "baro_needle"
                    )
                    Canvas(modifier = Modifier.size(sizes.sensorVisualSize)) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val r = size.minDimension * 0.46f
                        val tickStroke = sizes.gridLineStroke.toPx()
                        val needleStroke = sizes.chartLineStroke.toPx() * 1.4f

                        drawCircle(color = colors.well, radius = r, center = Offset(cx, cy))
                        for (step in 0..12) {
                            val deg = -120.0 + step * 20.0
                            val rad = deg * PI / 180.0
                            val isMajor = step % 3 == 0
                            val inner = if (isMajor) r * 0.70f else r * 0.80f
                            val outer = r * 0.92f
                            drawLine(
                                color = if (isMajor) colors.ink else colors.muted.copy(alpha = 0.45f),
                                start = Offset(cx + (sin(rad) * inner).toFloat(), cy - (cos(rad) * inner).toFloat()),
                                end = Offset(cx + (sin(rad) * outer).toFloat(), cy - (cos(rad) * outer).toFloat()),
                                strokeWidth = tickStroke,
                                cap = StrokeCap.Round
                            )
                        }
                        rotate(degrees = animNeedle, pivot = Offset(cx, cy)) {
                            drawLine(
                                color = accentColor,
                                start = Offset(cx, cy + r * 0.14f),
                                end = Offset(cx, cy - r * 0.64f),
                                strokeWidth = needleStroke,
                                cap = StrokeCap.Round
                            )
                        }
                        drawCircle(color = colors.ink, radius = r * 0.12f, center = Offset(cx, cy))
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Numeral(
                        text = String.format(Locale.US, "%.1f", sensor.x),
                        unit = "hPa",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink
                    )
                    Text(
                        text = "Flat pressure dial · 980–1040 hPa",
                        style = typography.label,
                        color = colors.muted
                    )
                }

                LabSensorVisualKind.SCALAR_WAVE -> {
                    val displayValue = if (sensor.id == "step_counter") {
                        String.format(Locale.US, "%,d", sensor.x.roundToInt())
                    } else if (sensor.hasThreeAxes) {
                        val mag = kotlin.math.sqrt(sensor.x * sensor.x + sensor.y * sensor.y + sensor.z * sensor.z)
                        String.format(Locale.US, "%.2f", mag)
                    } else {
                        String.format(Locale.US, "%.1f", sensor.x)
                    }
                    Numeral(
                        text = displayValue,
                        unit = sensor.unit,
                        size = NumeralSize.TITLE_32,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = if (sensor.hasThreeAxes) "Vector magnitude (${sensor.name})" else sensor.liveSummary,
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }
    }
}

@Composable
internal fun SensorsTestAllSummarySheet(
    sensors: List<LabSensorEntry>,
    onRunAllAgain: () -> Unit,
    onCopySummary: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val passed = sensors.count { it.testOutcome == LabTestOutcome.PASS }
    val failed = sensors.count { it.testOutcome == LabTestOutcome.FAIL }
    val skipped = sensors.count { it.testOutcome == LabTestOutcome.SKIPPED || it.availability is LabAvailability.Unsupported }

    Sheet(
        title = "All sensors self-test",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sensors_test_all_summary"),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Numeral(text = "$passed", size = NumeralSize.TITLE_32, color = colors.cleanHue)
                    Text(text = "Passed", style = typography.label, color = colors.muted)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Numeral(text = "$failed", size = NumeralSize.TITLE_32, color = if (failed > 0) colors.danger else colors.ink)
                    Text(text = "Needs action", style = typography.label, color = colors.muted)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Numeral(text = "$skipped", size = NumeralSize.TITLE_32, color = colors.muted)
                    Text(text = "Not present", style = typography.label, color = colors.muted)
                }
            }

            val orderedSensors = sensors.sortedBy {
                if (it.testOutcome != LabTestOutcome.PENDING) 0 else 1
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                orderedSensors.take(8).forEach { entry ->
                    val dotColor = when (entry.testOutcome) {
                        LabTestOutcome.PASS -> colors.cleanHue
                        LabTestOutcome.FAIL -> colors.danger
                        LabTestOutcome.SKIPPED -> colors.muted
                        LabTestOutcome.PENDING -> colors.filesHue
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            SignalDot(color = dotColor)
                            Text(
                                text = entry.name,
                                style = typography.body,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LabPill(
                            text = when {
                                entry.availability is LabAvailability.Unsupported -> "Unsupported"
                                else -> entry.testOutcome.label
                            },
                            hue = colors.well
                        )
                    }
                }
                if (sensors.size > 8) {
                    Text(
                        text = "+${sensors.size - 8} more sensors verified in full report",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Run again",
                    testTag = "sensors_test_all_rerun_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onRunAllAgain,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Copy",
                    testTag = "sensors_test_all_copy_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = onCopySummary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
