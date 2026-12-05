package com.shabab.rubidium.ui.utility.sensors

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private fun cardinalDirection(deg: Float): String {
    val cardinals = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    val normalized = ((deg % 360f) + 360f) % 360f
    return cardinals[((normalized + 22.5f) / 45f).toInt() % 8]
}

private fun compassAccuracyState(accuracy: Int): Pair<String, Boolean> = when (accuracy) {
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
    val triggerHaptic = rememberInstrumentHaptic()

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
    var latestRotationHeading by remember { mutableFloatStateOf(0f) }
    var hasRotationVector by remember { mutableStateOf(false) }
    val rotMat = remember { FloatArray(9) }
    val orientVals = remember { FloatArray(3) }

    val registeredPrimary = rememberThrottledSensor(
        sensorTypes = listOf(
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_MAGNETIC_FIELD
        ),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onAccuracyChanged = { _, accuracy -> sensorAccuracy = accuracy },
        onRawSensorEvent = { event ->
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotMat, event.values)
                    SensorManager.getOrientation(rotMat, orientVals)
                    latestRotationHeading = ((Math.toDegrees(orientVals[0].toDouble()).toFloat()) + 360f) % 360f
                    hasRotationVector = true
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
        },
        onThrottledUiTick = {
            showLoading = false
            if (hasRotationVector) {
                headingDeg = latestRotationHeading
                hasSample = true
            } else if (hasAccel && hasMag && SensorManager.getRotationMatrix(rotMat, null, accelVals, magVals)) {
                SensorManager.getOrientation(rotMat, orientVals)
                headingDeg = ((Math.toDegrees(orientVals[0].toDouble()).toFloat()) + 360f) % 360f
                hasSample = true
            }
        }
    )

    val hardwareAvailable = sensorPresentOverride ?: (registeredPrimary != null)
    val isUnsupported = !hardwareAvailable || prefs.simulatedAvailability == SimulatedAvailability.UNSUPPORTED

    LaunchedEffect(isLoadingOverride, isUnsupported) {
        if (!isLoadingOverride && !isUnsupported) {
            delay(450L)
            showLoading = false
        }
    }

    val (accLabel, needsCalibration) = compassAccuracyState(sensorAccuracy)
    val accent = colors.appsHue
    val cardinal = cardinalDirection(headingDeg)
    val lockDelta = lockedHeading?.let { lock -> ((headingDeg - lock + 540f) % 360f) - 180f }

    val reportText = remember(headingDeg, cardinal, accLabel, lockedHeading) {
        buildString {
            appendLine("Rubidium · Compass")
            appendLine(String.format(Locale.US, "Heading: %.0f° %s", headingDeg, cardinal))
            appendLine("Accuracy: $accLabel")
            lockedHeading?.let {
                appendLine(String.format(Locale.US, "Locked bearing: %.0f° %s", it, cardinalDirection(it)))
            }
        }
    }

    SensorToolScaffold(
        title = "Compass",
        overline = "Utility · Rotation & Magnetometer",
        plateHue = accent,
        isUnsupported = isUnsupported,
        isLoading = showLoading,
        unsupportedSensorName = "Magnetometer / Rotation Vector",
        unsupportedExplanation = "This device lacks the magnetic or rotation sensors needed for compass bearings.",
        loadingLabel = "Calibrating orientation sensors…",
        onBack = onBack,
        titleTestTag = "compass_title",
        backTestTag = "compass_back_btn",
        unsupportedTestTag = "compass_unsupported_panel",
        loadingTestTag = "compass_loading_panel",
        modifier = modifier.testTag("compass_screen")
    ) {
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
                        text = "Accuracy · $accLabel",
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
                if (lockDelta != null && lockedHeading != null) {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Locked %.0f° %s · Drift %+.0f°",
                            lockedHeading,
                            cardinalDirection(lockedHeading!!),
                            lockDelta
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

        item(key = "compass_dial") {
            Panel(testTag = "compass_dial_panel") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    FlatCompassDialCanvas(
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
                            triggerHaptic(false)
                            lockedHeading = if (lockedHeading == null) headingDeg else null
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item(key = "compass_calibration") {
            Panel(
                hue = colors.well,
                testTag = "compass_calibration_panel"
            ) {
                Text(
                    text = if (needsCalibration) "Draw a figure 8" else "Calibration healthy · Draw a figure 8 anytime",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Move your phone slowly in a figure 8 away from magnets or metal cases to improve heading accuracy.",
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

@Composable
private fun FlatCompassDialCanvas(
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
        val radius = size.minDimension * 0.44f
        val strokePx = sizes.chartLineStroke.toPx()

        drawCircle(color = wellColor, radius = radius, center = Offset(cx, cy))
        drawCircle(color = inkColor, radius = radius, center = Offset(cx, cy), style = Stroke(width = strokePx))

        for (i in 0 until 12) {
            val angleRad = Math.toRadians((i * 30.0) - headingDeg - 90.0)
            val innerR = if (i % 3 == 0) radius * 0.76f else radius * 0.86f
            val sx = cx + (cos(angleRad) * innerR).toFloat()
            val sy = cy + (sin(angleRad) * innerR).toFloat()
            val ex = cx + (cos(angleRad) * radius).toFloat()
            val ey = cy + (sin(angleRad) * radius).toFloat()
            drawLine(
                color = if (i == 0) accentColor else inkColor,
                start = Offset(sx, sy),
                end = Offset(ex, ey),
                strokeWidth = if (i % 3 == 0) strokePx * 1.4f else strokePx * 0.8f,
                cap = StrokeCap.Round
            )
        }

        val northRad = Math.toRadians((-headingDeg - 90f).toDouble())
        val nx = cx + (cos(northRad) * radius * 0.72f).toFloat()
        val ny = cy + (sin(northRad) * radius * 0.72f).toFloat()
        drawLine(
            color = accentColor,
            start = Offset(cx, cy),
            end = Offset(nx, ny),
            strokeWidth = strokePx * 1.8f,
            cap = StrokeCap.Round
        )

        lockedHeadingDeg?.let { locked ->
            val lockRad = Math.toRadians((locked - headingDeg - 90f).toDouble())
            val lx = cx + (cos(lockRad) * radius * 0.84f).toFloat()
            val ly = cy + (sin(lockRad) * radius * 0.84f).toFloat()
            drawCircle(color = inkColor, radius = strokePx * 2.4f, center = Offset(lx, ly))
        }

        drawCircle(color = inkColor, radius = strokePx * 2f, center = Offset(cx, cy))
    }
}
