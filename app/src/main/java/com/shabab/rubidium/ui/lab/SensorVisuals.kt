package com.shabab.rubidium.ui.lab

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
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import com.shabab.rubidium.data.model.SensorReading
import com.shabab.rubidium.data.model.SensorType
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.SegBar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt

fun sensorIcon(type: SensorType): ImageVector = when (type) {
    SensorType.ACCELEROMETER -> Icons.Rounded.Speed
    SensorType.GYROSCOPE -> Icons.Rounded.RotateRight
    SensorType.MAGNETOMETER -> Icons.Rounded.Explore
    SensorType.LIGHT -> Icons.Rounded.LightMode
    SensorType.PROXIMITY -> Icons.Rounded.Straighten
    SensorType.BAROMETER -> Icons.Rounded.Public
    SensorType.GRAVITY -> Icons.Rounded.Sensors
    SensorType.STEP_COUNTER -> Icons.Rounded.DirectionsWalk
}

@Composable
fun SensorSpecificVisual(
    sensor: SensorReading,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (sensor.type) {
            SensorType.ACCELEROMETER, SensorType.GRAVITY -> {
                val animX by animateFloatAsState(
                    targetValue = (sensor.x / 5f).coerceIn(-1f, 1f),
                    animationSpec = motion.expressiveSpring(),
                    label = "bubble_x"
                )
                val animY by animateFloatAsState(
                    targetValue = (sensor.y / 5f).coerceIn(-1f, 1f),
                    animationSpec = motion.expressiveSpring(),
                    label = "bubble_y"
                )
                Canvas(modifier = Modifier.size(sizes.sensorVisualSize)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val outerR = size.minDimension * 0.46f
                    val innerR = size.minDimension * 0.22f
                    val dotR = size.minDimension * 0.11f

                    drawCircle(color = colors.well, radius = outerR, center = Offset(cx, cy))
                    drawCircle(
                        color = colors.surface,
                        radius = innerR,
                        center = Offset(cx, cy),
                        style = Stroke(width = sizes.chartLineStroke.toPx())
                    )
                    drawLine(
                        color = colors.muted.copy(alpha = 0.25f),
                        start = Offset(cx - outerR * 0.78f, cy),
                        end = Offset(cx + outerR * 0.78f, cy),
                        strokeWidth = sizes.chartLineStroke.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = colors.muted.copy(alpha = 0.25f),
                        start = Offset(cx, cy - outerR * 0.78f),
                        end = Offset(cx, cy + outerR * 0.78f),
                        strokeWidth = sizes.chartLineStroke.toPx(),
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
                    text = "Bubble Level · Tilt Vector",
                    style = typography.label,
                    color = colors.muted
                )
            }

            SensorType.MAGNETOMETER -> {
                val headingDeg = ((atan2(sensor.y.toDouble(), sensor.x.toDouble()) * 180.0 / PI) + 360.0) % 360.0
                val animHeading by animateFloatAsState(
                    targetValue = headingDeg.toFloat(),
                    animationSpec = motion.expressiveSpring(),
                    label = "compass_deg"
                )
                Canvas(modifier = Modifier.size(sizes.sensorVisualSize)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.minDimension * 0.45f

                    drawCircle(color = colors.well, radius = r, center = Offset(cx, cy))
                    drawCircle(
                        color = accentColor.copy(alpha = 0.35f),
                        radius = r * 0.76f,
                        center = Offset(cx, cy),
                        style = Stroke(width = sizes.chartLineStroke.toPx())
                    )

                    drawCircle(
                        color = colors.danger,
                        radius = spacing.xs.toPx(),
                        center = Offset(cx, cy - r * 0.85f)
                    )

                    rotate(degrees = animHeading, pivot = Offset(cx, cy)) {
                        drawLine(
                            color = colors.danger,
                            start = Offset(cx, cy),
                            end = Offset(cx, cy - r * 0.66f),
                            strokeWidth = sizes.segBarHeight.toPx() * 0.7f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = colors.muted,
                            start = Offset(cx, cy),
                            end = Offset(cx, cy + r * 0.52f),
                            strokeWidth = sizes.segBarHeight.toPx() * 0.6f,
                            cap = StrokeCap.Round
                        )
                    }
                    drawCircle(
                        color = colors.ink,
                        radius = r * 0.14f,
                        center = Offset(cx, cy)
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Heading ${headingDeg.roundToInt()}° · Flat Compass",
                    style = typography.panelTitle,
                    color = colors.ink
                )
            }

            SensorType.LIGHT -> {
                val luxFraction = (sensor.x / 1000f).coerceIn(0.02f, 1f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Numeral(
                        value = sensor.x,
                        unit = "lx",
                        size = NumeralSize.DISPLAY_72,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.md))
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
                        Text(text = "1,000+ lx (Daylight)", style = typography.label, color = colors.muted)
                    }
                }
            }

            SensorType.PROXIMITY -> {
                val isNear = sensor.x < 2f
                val dotScale by animateFloatAsState(
                    targetValue = if (isNear) 1.32f else 0.72f,
                    animationSpec = motion.expressiveSpring(),
                    label = "prox_scale"
                )
                Canvas(modifier = Modifier.size(sizes.sensorVisualSize)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        color = colors.well,
                        radius = size.minDimension * 0.46f,
                        center = center
                    )
                    drawCircle(
                        color = if (isNear) colors.danger else accentColor,
                        radius = (sizes.sensorProximityDotSize.toPx() / 2f) * dotScale,
                        center = center
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = if (isNear) "Object Near (0 cm)" else "Path Clear (5 cm)",
                    style = typography.panelTitle,
                    color = if (isNear) colors.danger else colors.ink
                )
            }

            SensorType.BAROMETER -> {
                val pressureNorm = ((sensor.x - 980f) / 60f).coerceIn(0.05f, 1f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Numeral(
                        value = sensor.x,
                        unit = "hPa",
                        decimals = 1,
                        size = NumeralSize.DISPLAY_72,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(text = "Atmospheric Pressure", style = typography.label, color = colors.muted)
                    Spacer(Modifier.height(spacing.md))
                    SegBar(
                        progress = pressureNorm,
                        hue = accentColor,
                        height = sizes.storageBarHeight
                    )
                }
            }

            SensorType.GYROSCOPE -> {
                val normRate = (kotlin.math.sqrt(sensor.x * sensor.x + sensor.y * sensor.y + sensor.z * sensor.z) / 0.25f)
                    .coerceIn(0.05f, 1f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Numeral(
                        text = String.format(Locale.US, "%.2f", normRate * 0.25f),
                        unit = "rad/s",
                        size = NumeralSize.DISPLAY_72,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(text = "Angular Rate", style = typography.label, color = colors.muted)
                    Spacer(Modifier.height(spacing.md))
                    SegBar(
                        progress = normRate,
                        hue = accentColor,
                        height = sizes.storageBarHeight
                    )
                }
            }

            SensorType.STEP_COUNTER -> {
                val stepProgress = (sensor.x / 10_000f).coerceIn(0.04f, 1f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Numeral(
                        text = "%,d".format(Locale.US, sensor.x.roundToInt()),
                        unit = "steps",
                        size = NumeralSize.DISPLAY_72,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(text = "of 10,000 goal", style = typography.label, color = colors.muted)
                    Spacer(Modifier.height(spacing.md))
                    SegBar(
                        progress = stepProgress,
                        hue = colors.cleanHue,
                        height = sizes.storageBarHeight
                    )
                }
            }
        }
    }
}
