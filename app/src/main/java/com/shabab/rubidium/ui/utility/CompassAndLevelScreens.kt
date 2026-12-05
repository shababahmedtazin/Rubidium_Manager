package com.shabab.rubidium.ui.utility

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private fun cardinalForDegrees(deg: Float): String {
    val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    val normalized = ((deg % 360f) + 360f) % 360f
    return dirs[((normalized + 22.5f) / 45f).toInt() % 8]
}

private fun accuracyLabel(accuracy: Int): Pair<String, Boolean> = when (accuracy) {
    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High" to false
    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium" to true
    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low" to true
    else -> "Calibrating" to true
}

@Composable
fun CompassScreen(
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

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    var headingDeg by remember { mutableFloatStateOf(0f) }
    var hasSample by remember { mutableStateOf(false) }
    var sensorAccuracy by remember { mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) }
    var lockedHeading by rememberSaveable { mutableStateOf<Float?>(null) }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }

    val accelVals = remember { FloatArray(3) }
    val magVals = remember { FloatArray(3) }
    var hasAccel by remember { mutableStateOf(false) }
    var hasMag by remember { mutableStateOf(false) }
    val rotMat = remember { FloatArray(9) }
    val orientVals = remember { FloatArray(3) }

    val registeredPrimary = rememberUtilityLifecycleSensor(
        sensorTypes = listOf(
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_MAGNETIC_FIELD
        ),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onAccuracyChanged = { _, acc -> sensorAccuracy = acc },
        onSensorEvent = { event ->
            showLoading = false
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotMat, event.values)
                    SensorManager.getOrientation(rotMat, orientVals)
                    val deg = ((Math.toDegrees(orientVals[0].toDouble()).toFloat()) + 360f) % 360f
                    headingDeg = deg
                    hasSample = true
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    System.arraycopy(event.values, 0, accelVals, 0, minOf(3, event.values.size))
                    hasAccel = true
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    System.arraycopy(event.values, 0, magVals, 0, minOf(3, event.values.size))
                    hasMag = true
                }
            }
            if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR && hasAccel && hasMag) {
                if (SensorManager.getRotationMatrix(rotMat, null, accelVals, magVals)) {
                    SensorManager.getOrientation(rotMat, orientVals)
                    val deg = ((Math.toDegrees(orientVals[0].toDouble()).toFloat()) + 360f) % 360f
                    headingDeg = deg
                    hasSample = true
                }
            }
        }
    )

    val hardwareAvailable = sensorPresentOverride ?: (registeredPrimary != null)
    val isUnsupported = !hardwareAvailable || prefs.simulatedAvailability == SimulatedAvailability.UNSUPPORTED

    // Clear initial loading if sensor is idle for 450ms in virtual/test environments
    LaunchedEffect(isLoadingOverride, isUnsupported) {
        if (!isLoadingOverride && !isUnsupported) {
            delay(450L)
            showLoading = false
        }
    }

    val (accText, needsFigure8) = accuracyLabel(sensorAccuracy)
    val accent = colors.appsHue
    val cardinal = cardinalForDegrees(headingDeg)
    val deltaFromLock = lockedHeading?.let { lock ->
        val diff = ((headingDeg - lock + 540f) % 360f) - 180f
        diff
    }

    val reportText = remember(headingDeg, cardinal, accText, lockedHeading) {
        buildString {
            appendLine("Rubidium · Compass")
            appendLine(String.format(Locale.US, "Heading: %.0f° %s", headingDeg, cardinal))
            appendLine("Accuracy: $accText")
            lockedHeading?.let {
                appendLine(String.format(Locale.US, "Locked bearing: %.0f° %s", it, cardinalForDegrees(it)))
            }
        }
    }

    UtilityToolScaffold(
        title = "Compass",
        overline = "Utility · Rotation & Magnetometer",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "compass_title",
        backTestTag = "compass_back_btn",
        modifier = modifier.testTag("compass_screen")
    ) {
        if (isUnsupported) {
            item(key = "compass_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Magnetometer / Rotation Vector",
                    explanation = "This device lacks the magnetic or rotation sensors needed for compass bearings.",
                    testTag = "compass_unsupported_panel"
                )
            }
        } else if (showLoading) {
            item(key = "compass_loading") {
                UtilityLoadingPanel(
                    label = "Calibrating orientation sensors…",
                    accentColor = accent,
                    testTag = "compass_loading_panel"
                )
            }
        } else {
            if (prefs.simulatedAvailability == SimulatedAvailability.LIMITED) {
                item(key = "compass_limited") {
                    AvailabilityBanner(
                        availability = LabAvailability.Limited(
                            reason = "Magnetic interference reduces bearing precision.",
                            explanation = "Move away from metal cases or draw a figure 8 to recalibrate."
                        ),
                        testTag = "compass_limited_banner"
                    )
                }
            }

            item(key = "compass_hero") {
                Panel(
                    hue = accent,
                    testTag = "compass_hero_panel"
                ) {
                    val fg = LocalContentColor.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LabPill(
                            text = "Accuracy · $accText",
                            hue = colors.ink,
                            testTag = "compass_accuracy_pill"
                        )
                        ShapeTile(
                            icon = Icons.Rounded.Explore,
                            shape = RubidiumShape.SUNNY,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Compass"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    Numeral(
                        text = "${headingDeg.roundToInt()}° $cardinal",
                        size = NumeralSize.DISPLAY_72,
                        color = fg,
                        modifier = Modifier.testTag("compass_heading_numeral")
                    )
                    if (deltaFromLock != null && lockedHeading != null) {
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = String.format(
                                Locale.US,
                                "Locked %.0f° %s · Drift %+.0f°",
                                lockedHeading,
                                cardinalForDegrees(lockedHeading!!),
                                deltaFromLock
                            ),
                            style = typography.label,
                            color = colors.mutedOn(accent, fg),
                            modifier = Modifier.testTag("compass_locked_delta")
                        )
                    } else if (!hasSample) {
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Awaiting sensor motion · hold phone flat",
                            style = typography.label,
                            color = colors.mutedOn(accent, fg)
                        )
                    }
                }
            }

            // Flat dial Canvas
            item(key = "compass_dial") {
                Panel(testTag = "compass_dial_panel") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FlatCompassDial(
                            headingDeg = headingDeg,
                            lockedHeadingDeg = lockedHeading,
                            inkColor = colors.ink,
                            wellColor = colors.well,
                            accentColor = accent,
                            modifier = Modifier
                                .size(sizes.sensorVisualSize)
                                .testTag("compass_dial_canvas")
                        )
                        Spacer(Modifier.height(spacing.md))
                        InkButton(
                            text = if (lockedHeading == null) "Lock heading" else "Unlock heading",
                            testTag = "compass_lock_btn",
                            variant = if (lockedHeading == null) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                            hue = if (lockedHeading == null) null else accent,
                            icon = if (lockedHeading == null) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            onClick = {
                                lockedHeading = if (lockedHeading == null) headingDeg else null
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Calibration hint
            item(key = "compass_calibration") {
                Panel(
                    hue = colors.well,
                    testTag = "compass_calibration_panel"
                ) {
                    Text(
                        text = if (needsFigure8) "Calibration recommended · Draw a figure 8" else "Calibration healthy · Draw a figure 8 anytime",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Move your phone slowly in a figure 8 away from magnetic cases or mounts to improve heading stability.",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }

            item(key = "compass_export") {
                UtilityExportFooter(
                    toolTitle = "Compass",
                    reportText = reportText,
                    onShowSnackbar = onShowSnackbar,
                    testTag = "compass_export_bar"
                )
            }
        }
    }
}

@Composable
private fun FlatCompassDial(
    headingDeg: Float,
    lockedHeadingDeg: Float?,
    inkColor: Color,
    wellColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val sizes = RubidiumTheme.sizes
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.44f
        val strokePx = sizes.chartLineStroke.toPx()

        drawCircle(color = wellColor, radius = r, center = Offset(cx, cy))
        drawCircle(color = inkColor, radius = r, center = Offset(cx, cy), style = Stroke(width = strokePx))

        // 12 cardinal/intercardinal ticks
        for (i in 0 until 12) {
            val angleRad = Math.toRadians((i * 30.0) - headingDeg - 90.0)
            val innerR = if (i % 3 == 0) r * 0.76f else r * 0.86f
            val sx = cx + (cos(angleRad) * innerR).toFloat()
            val sy = cy + (sin(angleRad) * innerR).toFloat()
            val ex = cx + (cos(angleRad) * r).toFloat()
            val ey = cy + (sin(angleRad) * r).toFloat()
            drawLine(
                color = if (i == 0) accentColor else inkColor,
                start = Offset(sx, sy),
                end = Offset(ex, ey),
                strokeWidth = if (i % 3 == 0) strokePx * 1.4f else strokePx * 0.8f,
                cap = StrokeCap.Round
            )
        }

        // Fixed top lubber line + needle pointing North relative to dial
        val northRad = Math.toRadians((-headingDeg - 90f).toDouble())
        val nx = cx + (cos(northRad) * r * 0.72f).toFloat()
        val ny = cy + (sin(northRad) * r * 0.72f).toFloat()
        drawLine(
            color = accentColor,
            start = Offset(cx, cy),
            end = Offset(nx, ny),
            strokeWidth = strokePx * 1.8f,
            cap = StrokeCap.Round
        )

        lockedHeadingDeg?.let { locked ->
            val lockRad = Math.toRadians((locked - headingDeg - 90f).toDouble())
            val lx = cx + (cos(lockRad) * r * 0.84f).toFloat()
            val ly = cy + (sin(lockRad) * r * 0.84f).toFloat()
            drawCircle(color = inkColor, radius = strokePx * 2.4f, center = Offset(lx, ly))
        }

        drawCircle(color = inkColor, radius = strokePx * 2f, center = Offset(cx, cy))
    }
}

enum class BubbleLevelMode(val label: String) {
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

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    var mode by rememberSaveable { mutableStateOf(BubbleLevelMode.TWO_AXIS) }
    var rawXDeg by remember { mutableFloatStateOf(0f) }
    var rawYDeg by remember { mutableFloatStateOf(0f) }
    var offsetXDeg by rememberSaveable { mutableFloatStateOf(0f) }
    var offsetYDeg by rememberSaveable { mutableFloatStateOf(0f) }
    var isHeld by rememberSaveable { mutableStateOf(false) }
    var hasSample by remember { mutableStateOf(false) }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }

    val sensor = rememberUtilityLifecycleSensor(
        sensorTypes = listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onSensorEvent = { event ->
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

    UtilityToolScaffold(
        title = "Bubble Level",
        overline = "Utility · Gravity / Accelerometer",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "bubble_level_title",
        backTestTag = "bubble_level_back_btn",
        modifier = modifier.testTag("bubble_level_screen")
    ) {
        if (isUnsupported) {
            item(key = "bubble_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Gravity / Accelerometer sensor",
                    explanation = "This device lacks an accelerometer or gravity sensor to compute tilt angle.",
                    testTag = "bubble_unsupported_panel"
                )
            }
        } else if (showLoading) {
            item(key = "bubble_loading") {
                UtilityLoadingPanel(
                    label = "Sampling accelerometer axes…",
                    accentColor = accent,
                    testTag = "bubble_loading_panel"
                )
            }
        } else {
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
                            BubbleLevelMode.TWO_AXIS -> combinedDeg
                            BubbleLevelMode.HORIZONTAL -> abs(xDeg)
                            BubbleLevelMode.VERTICAL -> abs(yDeg)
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
                        options = BubbleLevelMode.entries.map { it to it.label },
                        selected = mode,
                        onSelect = { mode = it },
                        testTagPrefix = "bubble_mode"
                    )
                    Spacer(Modifier.height(spacing.gap))
                    FlatBubbleSurface(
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
                            onClick = { isHeld = !isHeld },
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
}

@Composable
private fun FlatBubbleSurface(
    mode: BubbleLevelMode,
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
            BubbleLevelMode.TWO_AXIS -> {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = size.minDimension * 0.44f
                drawCircle(color = wellColor, radius = r, center = Offset(cx, cy))
                drawCircle(color = inkColor, radius = r, center = Offset(cx, cy), style = Stroke(width = strokePx))
                drawCircle(color = inkColor, radius = r * 0.24f, center = Offset(cx, cy), style = Stroke(width = strokePx))
                val maxTilt = 30f
                val bx = cx + (xDeg / maxTilt).coerceIn(-0.85f, 0.85f) * r * 0.78f
                val by = cy + (yDeg / maxTilt).coerceIn(-0.85f, 0.85f) * r * 0.78f
                drawCircle(color = bubbleColor, radius = r * 0.16f, center = Offset(bx, by))
            }
            BubbleLevelMode.HORIZONTAL -> {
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
            BubbleLevelMode.VERTICAL -> {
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
