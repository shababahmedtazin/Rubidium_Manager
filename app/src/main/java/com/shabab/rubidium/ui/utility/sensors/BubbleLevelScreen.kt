package com.shabab.rubidium.ui.utility.sensors

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

enum class BubbleLevelAxisMode(val label: String) {
    TWO_AXIS("2-Axis"),
    HORIZONTAL("Horizontal"),
    VERTICAL("Vertical")
}

@Composable
fun BubbleLevelScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    preferencesRepository: PreferencesRepository? = null,
    sensorPresentOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    var mode by rememberSaveable { mutableStateOf(BubbleLevelAxisMode.TWO_AXIS) }
    var rawXDeg by remember { mutableFloatStateOf(0f) }
    var rawYDeg by remember { mutableFloatStateOf(0f) }
    var offsetXDeg by rememberSaveable { mutableFloatStateOf(0f) }
    var offsetYDeg by rememberSaveable { mutableFloatStateOf(0f) }
    var isHeld by rememberSaveable { mutableStateOf(false) }
    var hasSample by remember { mutableStateOf(false) }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }

    val sensor = rememberThrottledSensor(
        sensorTypes = listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onThrottledUiTick = { event ->
            showLoading = false
            if (!isHeld && event.values.size >= 3) {
                val gx = event.values[0]
                val gy = event.values[1]
                val gz = event.values[2]
                val norm = hypot(hypot(gx, gy), gz).coerceAtLeast(0.001f)
                val pitch = Math.toDegrees(atan2(gy.toDouble(), hypot(gx, gz).toDouble())).toFloat()
                val roll = Math.toDegrees(atan2(-gx.toDouble(), norm.toDouble())).toFloat()
                rawXDeg = roll
                rawYDeg = pitch
                hasSample = true
            }
        }
    )

    val hardwareAvailable = sensorPresentOverride ?: (sensor != null)
    val isUnsupported = !hardwareAvailable || prefs.simulatedAvailability == SimulatedAvailability.UNSUPPORTED

    LaunchedEffect(isLoadingOverride, isUnsupported) {
        if (!isLoadingOverride && !isUnsupported) {
            delay(450L)
            showLoading = false
        }
    }

    val xDeg = rawXDeg - offsetXDeg
    val yDeg = rawYDeg - offsetYDeg
    val combinedDeg = hypot(xDeg, yDeg)
    val isLevel = combinedDeg <= 1.2f
    val accent = colors.filesHue

    val reportText = remember(xDeg, yDeg, combinedDeg, mode, isHeld) {
        buildString {
            appendLine("Rubidium · Bubble Level")
            appendLine(String.format(Locale.US, "Tilt: %.1f° (X %.1f° · Y %.1f°)", combinedDeg, xDeg, yDeg))
            appendLine("Mode: ${mode.label} · Hold: $isHeld")
        }
    }

    SensorToolScaffold(
        title = "Bubble Level",
        overline = "Utility · Gravity / Accelerometer",
        plateHue = accent,
        isUnsupported = isUnsupported,
        isLoading = showLoading,
        unsupportedSensorName = "Gravity / Accelerometer sensor",
        unsupportedExplanation = "This device lacks an accelerometer or gravity sensor to compute tilt angle.",
        loadingLabel = "Sampling accelerometer axes…",
        onBack = onBack,
        titleTestTag = "bubble_level_title",
        backTestTag = "bubble_level_back_btn",
        unsupportedTestTag = "bubble_unsupported_panel",
        loadingTestTag = "bubble_loading_panel",
        modifier = modifier.testTag("bubble_level_screen")
    ) {
        item(key = "bubble_hero") {
            Panel(
                hue = accent,
                testTag = "bubble_hero_panel"
            ) {
                val fg = LocalContentColor.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LabPill(
                        text = when {
                            isHeld -> "Held"
                            isLevel -> "Level"
                            else -> "Tilted"
                        },
                        hue = if (isLevel) colors.cleanHue else colors.ink,
                        testTag = "bubble_status_pill"
                    )
                    ShapeTile(
                        icon = Icons.Rounded.Straighten,
                        shape = RubidiumShape.CLOVER_4,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Bubble level"
                    )
                }
                Spacer(Modifier.height(spacing.gap))
                Numeral(
                    value = when (mode) {
                        BubbleLevelAxisMode.TWO_AXIS -> combinedDeg
                        BubbleLevelAxisMode.HORIZONTAL -> abs(xDeg)
                        BubbleLevelAxisMode.VERTICAL -> abs(yDeg)
                    },
                    unit = "°",
                    decimals = 1,
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("bubble_angle_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = String.format(
                        Locale.US,
                        "X %+.1f° · Y %+.1f°%s",
                        xDeg,
                        yDeg,
                        if (!hasSample) " · Ready" else ""
                    ),
                    style = typography.label,
                    color = colors.mutedOn(accent, fg)
                )
            }
        }

        item(key = "bubble_mode_and_canvas") {
            Panel(testTag = "bubble_visual_panel") {
                Segmented(
                    options = BubbleLevelAxisMode.entries.map { it to it.label },
                    selected = mode,
                    onSelect = { mode = it },
                    testTagPrefix = "bubble_mode"
                )
                Spacer(Modifier.height(spacing.gap))
                FlatBubbleCanvas(
                    mode = mode,
                    xDeg = xDeg,
                    yDeg = yDeg,
                    isLevel = isLevel,
                    inkColor = colors.ink,
                    wellColor = colors.well,
                    accentColor = accent,
                    levelColor = colors.cleanHue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(sizes.sensorVisualSize)
                        .testTag("bubble_canvas")
                )
                Spacer(Modifier.height(spacing.gap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = if (offsetXDeg == 0f && offsetYDeg == 0f) "Calibrate" else "Reset zero",
                        testTag = "bubble_calibrate_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Refresh,
                        onClick = {
                            triggerHaptic(false)
                            if (offsetXDeg == 0f && offsetYDeg == 0f) {
                                offsetXDeg = rawXDeg
                                offsetYDeg = rawYDeg
                                onShowSnackbar("Zeroed level to current angle")
                            } else {
                                offsetXDeg = 0f
                                offsetYDeg = 0f
                                onShowSnackbar("Restored factory zero")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = if (isHeld) "Resume" else "Hold",
                        testTag = "bubble_hold_btn",
                        variant = if (isHeld) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                        hue = if (isHeld) accent else null,
                        icon = if (isHeld) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        onClick = {
                            triggerHaptic(false)
                            isHeld = !isHeld
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "bubble_export") {
            UtilityExportFooter(
                toolTitle = "Bubble Level",
                reportText = reportText,
                onShowSnackbar = onShowSnackbar,
                testTag = "bubble_export_bar"
            )
        }
    }
}

@Composable
private fun FlatBubbleCanvas(
    mode: BubbleLevelAxisMode,
    xDeg: Float,
    yDeg: Float,
    isLevel: Boolean,
    inkColor: Color,
    wellColor: Color,
    accentColor: Color,
    levelColor: Color,
    modifier: Modifier = Modifier
) {
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    Canvas(modifier = modifier) {
        val strokePx = sizes.gridLineStroke.toPx()
        val bubbleColor = if (isLevel) levelColor else accentColor
        when (mode) {
            BubbleLevelAxisMode.TWO_AXIS -> {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val radius = size.minDimension * 0.44f
                drawCircle(color = wellColor, radius = radius, center = Offset(cx, cy))
                drawCircle(color = inkColor, radius = radius, center = Offset(cx, cy), style = Stroke(width = strokePx))
                drawCircle(color = inkColor, radius = radius * 0.24f, center = Offset(cx, cy), style = Stroke(width = strokePx))
                val maxTilt = 30f
                val bx = cx + (xDeg / maxTilt).coerceIn(-0.85f, 0.85f) * radius * 0.78f
                val by = cy + (yDeg / maxTilt).coerceIn(-0.85f, 0.85f) * radius * 0.78f
                drawCircle(color = bubbleColor, radius = radius * 0.16f, center = Offset(bx, by))
            }
            BubbleLevelAxisMode.HORIZONTAL -> {
                val tubeH = size.height * 0.28f
                val top = (size.height - tubeH) / 2f
                val corner = radii.pill.toPx()
                drawRoundRect(wellColor, Offset(0f, top), Size(size.width, tubeH), CornerRadius(corner, corner))
                drawRoundRect(inkColor, Offset(0f, top), Size(size.width, tubeH), CornerRadius(corner, corner), style = Stroke(width = strokePx))
                val cx = size.width / 2f
                val bx = cx + (xDeg / 30f).coerceIn(-0.88f, 0.88f) * (size.width * 0.42f)
                drawCircle(bubbleColor, radius = tubeH * 0.36f, center = Offset(bx, size.height / 2f))
                drawLine(inkColor, Offset(cx - tubeH * 0.45f, top), Offset(cx - tubeH * 0.45f, top + tubeH), strokeWidth = strokePx)
                drawLine(inkColor, Offset(cx + tubeH * 0.45f, top), Offset(cx + tubeH * 0.45f, top + tubeH), strokeWidth = strokePx)
            }
            BubbleLevelAxisMode.VERTICAL -> {
                val tubeW = size.width * 0.24f
                val left = (size.width - tubeW) / 2f
                val corner = radii.pill.toPx()
                drawRoundRect(wellColor, Offset(left, 0f), Size(tubeW, size.height), CornerRadius(corner, corner))
                drawRoundRect(inkColor, Offset(left, 0f), Size(tubeW, size.height), CornerRadius(corner, corner), style = Stroke(width = strokePx))
                val cy = size.height / 2f
                val by = cy + (yDeg / 30f).coerceIn(-0.88f, 0.88f) * (size.height * 0.42f)
                drawCircle(bubbleColor, radius = tubeW * 0.36f, center = Offset(size.width / 2f, by))
                drawLine(inkColor, Offset(left, cy - tubeW * 0.45f), Offset(left + tubeW, cy - tubeW * 0.45f), strokeWidth = strokePx)
                drawLine(inkColor, Offset(left, cy + tubeW * 0.45f), Offset(left + tubeW, cy + tubeW * 0.45f), strokeWidth = strokePx)
            }
        }
    }
}
