package com.shabab.rubidium.ui.utility.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.GeomagneticField
import android.location.LocationManager
import android.view.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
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
import com.shabab.rubidium.data.real.utility.cardinal16
import com.shabab.rubidium.data.real.utility.circularLowPass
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

private fun cardinalDirection(deg: Float): String = cardinal16(deg)

private fun compassAccuracyState(accuracy: Int): Pair<String, Boolean> = when (accuracy) {
    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High" to false
    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium" to true
    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low" to true
    else -> "Unreliable" to true
}

/**
 * W4.6 — remap a rotation matrix for the current display rotation so
 * the azimuth stays correct when the phone is held in landscape.
 * Standard mapping: 0° none, 90° X→Y/Y→−X, 180° X→−X/Y→−Y,
 * 270° X→−Y/Y→X.
 */
private fun remapForDisplayRotation(inR: FloatArray, rotation: Int): FloatArray {
    if (rotation == Surface.ROTATION_0) return inR
    val outR = FloatArray(9)
    when (rotation) {
        Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(
            inR, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, outR
        )
        Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(
            inR, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, outR
        )
        Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(
            inR, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, outR
        )
        else -> return inR
    }
    return outR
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
    val appContext = LocalContext.current.applicationContext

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
    // W4.6 — circular low-pass state (sin/cos); seeded on first sample.
    var filteredSin by remember { mutableFloatStateOf(0f) }
    var filteredCos by remember { mutableFloatStateOf(0f) }

    // W4.6 — true north (optional): shown only when location permission
    // is already granted AND a last known location exists. No permission
    // is requested here; magnetic north is the default.
    var declinationDeg by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(Unit) {
        declinationDeg = runCatching {
            val fine = ContextCompat.checkSelfPermission(
                appContext, android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                appContext, android.Manifest.permission.ACCESS_COARSE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!fine && !coarse) return@runCatching null
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return@runCatching null
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: return@runCatching null
            GeomagneticField(
                loc.latitude.toFloat(), loc.longitude.toFloat(),
                loc.altitude.toFloat(), System.currentTimeMillis()
            ).declination
        }.getOrNull()
    }

    val displayRotation: () -> Int = {
        runCatching { appContext.display?.rotation ?: Surface.ROTATION_0 }
            .getOrDefault(Surface.ROTATION_0)
    }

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
                    val remapped = remapForDisplayRotation(rotMat, displayRotation())
                    SensorManager.getOrientation(remapped, orientVals)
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
            val rawHeading: Float? = if (hasRotationVector) {
                latestRotationHeading
            } else if (hasAccel && hasMag && SensorManager.getRotationMatrix(rotMat, null, accelVals, magVals)) {
                val remapped = remapForDisplayRotation(rotMat, displayRotation())
                SensorManager.getOrientation(remapped, orientVals)
                ((Math.toDegrees(orientVals[0].toDouble()).toFloat()) + 360f) % 360f
            } else {
                null
            }
            if (rawHeading != null) {
                // W4.6 — circular low-pass (alpha 0.15) over sin/cos so
                // the needle never swings through 180° at the wrap.
                val (s, c, deg) = circularLowPass(filteredSin, filteredCos, rawHeading)
                filteredSin = s
                filteredCos = c
                headingDeg = deg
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
    // W4.6 — true north, only when a declination is known (location
    // permission + last known location). Magnetic north otherwise.
    val trueHeadingDeg = declinationDeg?.let { ((headingDeg + it + 360f) % 360f) }

    val reportText = remember(headingDeg, cardinal, accLabel, lockedHeading, trueHeadingDeg, declinationDeg) {
        buildString {
            appendLine("Rubidium · Compass")
            appendLine(String.format(Locale.US, "Heading: %.0f° %s (magnetic)", headingDeg, cardinal))
            trueHeadingDeg?.let {
                appendLine(
                    String.format(
                        Locale.US, "True north: %.0f° %s (declination %+.1f°)",
                        it, cardinalDirection(it), declinationDeg
                    )
                )
            }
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
                // W4.6 — true north row, only when location permission is
                // granted and a last known location exists.
                if (trueHeadingDeg != null && declinationDeg != null) {
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = String.format(
                            Locale.US,
                            "True north %.0f° %s · Magnetic %.0f° %s · Declination %+.1f°",
                            trueHeadingDeg,
                            cardinalDirection(trueHeadingDeg),
                            headingDeg,
                            cardinal,
                            declinationDeg
                        ),
                        style = typography.label,
                        color = colors.ink,
                        modifier = Modifier.testTag("compass_true_north_row")
                    )
                }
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
