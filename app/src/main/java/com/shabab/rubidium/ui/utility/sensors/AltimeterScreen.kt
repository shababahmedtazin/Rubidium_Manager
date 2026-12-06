package com.shabab.rubidium.ui.utility.sensors

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.UtilitySettings
import com.shabab.rubidium.data.UtilitySettingsStore
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.real.utility.exponentialSmooth
import com.shabab.rubidium.data.real.utility.seaLevelFromKnownAltitude
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

private const val MAX_ALTITUDE_TREND_POINTS = 120
private const val STANDARD_SEA_LEVEL_HPA = 1013.25f

@Composable
fun AltimeterScreen(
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
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    // W4.6 — sea-level reference persisted in DataStore (was
    // rememberSaveable only, lost on reinstall/process death).
    val utilityStore = remember(appContext) { UtilitySettingsStore(appContext) }
    var utilitySettings by remember { mutableStateOf(UtilitySettings()) }
    LaunchedEffect(utilityStore) {
        utilityStore.settings.collectLatest { utilitySettings = it }
    }
    val seaLevelHpa = utilitySettings.altimeterSeaLevelHpa

    var pressureHpa by remember { mutableFloatStateOf(SensorManager.PRESSURE_STANDARD_ATMOSPHERE) }
    // W4.6 — exponential smoothing (alpha 0.2) on the raw pressure so
    // the altitude numeral and trend don't jitter with sensor noise.
    var smoothedHpa by remember { mutableStateOf<Float?>(null) }
    val historyAltitudes = remember { mutableStateListOf<Float>() }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }
    var showSeaLevelSheet by rememberSaveable { mutableStateOf(false) }
    var showKnownAltSheet by rememberSaveable { mutableStateOf(false) }
    var seaLevelInput by rememberSaveable { mutableStateOf("1013.25") }
    var knownAltitudeInput by rememberSaveable { mutableStateOf("45") }

    val sensor = rememberThrottledSensor(
        sensorTypes = listOf(Sensor.TYPE_PRESSURE),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        // W4.6 — trend at 1 Hz (was 500 ms).
        throttleIntervalMs = 1_000L,
        onThrottledUiTick = { event ->
            showLoading = false
            val hpa = event.values.firstOrNull()?.takeIf { it > 0f } ?: return@rememberThrottledSensor
            val smoothed = smoothedHpa?.let { exponentialSmooth(it, hpa, 0.2f) } ?: hpa
            smoothedHpa = smoothed
            pressureHpa = smoothed
            val alt = SensorManager.getAltitude(seaLevelHpa, smoothed)
            if (historyAltitudes.size >= MAX_ALTITUDE_TREND_POINTS) {
                historyAltitudes.removeAt(0)
            }
            historyAltitudes.add(alt)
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

    val estimatedAltitudeM = SensorManager.getAltitude(seaLevelHpa, pressureHpa)
    val trendLabel = when {
        historyAltitudes.size < 2 -> "Steady"
        historyAltitudes.last() - historyAltitudes.first() > 1.2f -> "Rising"
        historyAltitudes.last() - historyAltitudes.first() < -1.2f -> "Falling"
        else -> "Steady"
    }
    val accent = colors.appsHue

    val reportText = remember(pressureHpa, estimatedAltitudeM, seaLevelHpa, trendLabel) {
        buildString {
            appendLine("Rubidium · Altimeter (Estimated)")
            appendLine(String.format(Locale.US, "Altitude: %.1f m (%s)", estimatedAltitudeM, trendLabel))
            appendLine(String.format(Locale.US, "Pressure: %.2f hPa | Sea-level ref: %.2f hPa", pressureHpa, seaLevelHpa))
        }
    }

    SensorToolScaffold(
        title = "Altimeter",
        overline = "Utility · Barometric Pressure",
        plateHue = accent,
        isUnsupported = isUnsupported,
        isLoading = showLoading,
        unsupportedSensorName = "Barometer (pressure) sensor",
        unsupportedExplanation = "This device does not include a barometric pressure sensor.",
        loadingLabel = "Sampling barometric pressure…",
        onBack = onBack,
        titleTestTag = "altimeter_title",
        backTestTag = "altimeter_back_btn",
        unsupportedTestTag = "altimeter_unsupported_panel",
        loadingTestTag = "altimeter_loading_panel",
        modifier = modifier.testTag("altimeter_screen")
    ) {
        item(key = "altimeter_hero") {
            Panel(
                hue = accent,
                testTag = "altimeter_hero_panel"
            ) {
                val fg = LocalContentColor.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LabPill(
                        text = "$trendLabel · Estimated",
                        hue = colors.ink,
                        testTag = "altimeter_trend_pill"
                    )
                    ShapeTile(
                        icon = Icons.Rounded.Terrain,
                        shape = RubidiumShape.GEM,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Altimeter"
                    )
                }
                Spacer(Modifier.height(spacing.gap))
                Numeral(
                    value = estimatedAltitudeM,
                    unit = "m",
                    decimals = 1,
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("altimeter_altitude_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = String.format(
                        Locale.US,
                        "%.2f hPa · Sea-level %.2f hPa (Estimated)",
                        pressureHpa,
                        seaLevelHpa
                    ),
                    style = typography.label,
                    color = colors.mutedOn(accent, fg),
                    modifier = Modifier.testTag("altimeter_pressure_label")
                )
            }
        }

        item(key = "altimeter_chart_and_cal") {
            Panel(testTag = "altimeter_calibration_panel") {
                Text(
                    text = "Elevation trend ($trendLabel)",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.md))
                if (historyAltitudes.isEmpty()) {
                    EmptyState(
                        title = "Awaiting pressure samples",
                        subtitle = "Trend fills automatically as barometric pressure readings arrive (up to 120 points).",
                        accentColor = accent
                    )
                } else {
                    LineChart(
                        values = if (historyAltitudes.size >= 2) {
                            historyAltitudes.toList()
                        } else {
                            listOf(estimatedAltitudeM, estimatedAltitudeM)
                        },
                        lineColor = colors.ink,
                        dotColor = accent,
                        modifier = Modifier.testTag("altimeter_trend_chart")
                    )
                }
                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Sea-level hPa",
                        testTag = "altimeter_sea_level_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = {
                            triggerHaptic(false)
                            seaLevelInput = String.format(Locale.US, "%.2f", seaLevelHpa)
                            showSeaLevelSheet = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Calibrate to known altitude",
                        testTag = "altimeter_known_alt_btn",
                        variant = InkButtonVariant.INK,
                        onClick = {
                            triggerHaptic(false)
                            knownAltitudeInput = String.format(Locale.US, "%.0f", estimatedAltitudeM)
                            showKnownAltSheet = true
                        },
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }
        }

        item(key = "altimeter_export") {
            UtilityExportFooter(
                toolTitle = "Altimeter",
                reportText = reportText,
                onShowSnackbar = onShowSnackbar,
                testTag = "altimeter_export_bar"
            )
        }
    }

    if (showSeaLevelSheet) {
        val fieldShape = RoundedCornerShape(radii.inner)
        Sheet(
            onDismiss = { showSeaLevelSheet = false },
            title = "Sea-level reference pressure",
            subtitle = "Default standard atmosphere is 1013.25 hPa",
            accentColor = accent
        ) {
            BasicTextField(
                value = seaLevelInput,
                onValueChange = { seaLevelInput = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
                    .testTag("altimeter_sea_level_input")
            )
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Reset 1013.25",
                    testTag = "altimeter_reset_1013_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = {
                        triggerHaptic(false)
                        // W4.6 — persist the reset reference.
                        scope.launch { utilityStore.saveAltimeterSeaLevel(STANDARD_SEA_LEVEL_HPA) }
                        showSeaLevelSheet = false
                    },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Apply",
                    testTag = "altimeter_apply_sea_level_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    onClick = {
                        triggerHaptic(false)
                        val parsed = seaLevelInput.toFloatOrNull()
                        if (parsed != null && parsed in 850f..1100f) {
                            // W4.6 — persist the new reference.
                            scope.launch { utilityStore.saveAltimeterSeaLevel(parsed) }
                            showSeaLevelSheet = false
                        } else {
                            onShowSnackbar("Enter pressure between 850 and 1100 hPa")
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showKnownAltSheet) {
        val fieldShape = RoundedCornerShape(radii.inner)
        Sheet(
            onDismiss = { showKnownAltSheet = false },
            title = "Calibrate to known altitude",
            subtitle = "Adjusts sea-level reference to match your known elevation (meters)",
            accentColor = accent
        ) {
            BasicTextField(
                value = knownAltitudeInput,
                onValueChange = { knownAltitudeInput = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
                    .testTag("altimeter_known_alt_input")
            )
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Calibrate",
                testTag = "altimeter_calibrate_confirm_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                onClick = {
                    triggerHaptic(false)
                    val knownMeters = knownAltitudeInput.toFloatOrNull()
                    if (knownMeters != null && knownMeters in -500f..10_000f) {
                        // W4.6 — same formula as before, now via the tested
                        // pure helper, and persisted in DataStore.
                        val derivedSeaLevel =
                            seaLevelFromKnownAltitude(pressureHpa, knownMeters)
                                .coerceIn(850f, 1100f)
                        scope.launch { utilityStore.saveAltimeterSeaLevel(derivedSeaLevel) }
                        showKnownAltSheet = false
                        onShowSnackbar(String.format(Locale.US, "Reference set to %.2f hPa", derivedSeaLevel))
                    } else {
                        onShowSnackbar("Enter altitude in meters (-500 to 10,000)")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
