package com.shabab.rubidium.ui.lab.tests

import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.lab.tests.evaluators.BarometerEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.HumidityEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.LightEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.ProximityEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.TemperatureEvaluator
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.log10

@Composable
fun TestLiveScope.HardwareSensorTestBody(
    testId: String,
    sensorPresentOverride: Boolean? = null,
    stepPermissionOverride: Boolean? = null
) {
    when (testId) {
        "accelerometer" -> AccelerometerTest(sensorPresentOverride = sensorPresentOverride)
        "gyroscope" -> GyroscopeTest(sensorPresentOverride = sensorPresentOverride)
        "magnetometer" -> MagnetometerTest(sensorPresentOverride = sensorPresentOverride)
        "proximity" -> ProximityTest(sensorPresentOverride = sensorPresentOverride)
        "light", "ambient_light" -> LightSensorTest(sensorPresentOverride = sensorPresentOverride)
        "barometer" -> BarometerTest(sensorPresentOverride = sensorPresentOverride)
        "step_counter" -> StepCounterTest(
            sensorPresentOverride = sensorPresentOverride,
            initialPermissionGrantedOverride = stepPermissionOverride
        )
        "ambient_temperature" -> AmbientTemperatureTest(sensorPresentOverride = sensorPresentOverride)
        "relative_humidity" -> RelativeHumidityTest(sensorPresentOverride = sensorPresentOverride)
    }
}

@Composable
fun TestLiveScope.ProximityTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val triggerHaptic = rememberInstrumentHaptic()

    var distanceCm by remember { mutableFloatStateOf(0f) }
    var hasReading by remember { mutableStateOf(false) }
    var effectiveMaxRange by remember { mutableFloatStateOf(5f) }

    // W4.2 — thresholds in SensorTestConfig; the evaluator judges.
    val evaluator = remember { ProximityEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_PROXIMITY),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI
    ) { event ->
        val cm = event.values.getOrElse(0) { 0f }
        distanceCm = cm
        hasReading = true
        val maxRange = (event.sensor?.maximumRange ?: effectiveMaxRange).let { if (it > 0f) it else 5f }
        effectiveMaxRange = maxRange
        evaluator.maxRangeCm = maxRange
        evaluator.onEvent(event.values, event.timestamp)
    }

    LaunchedEffect(sensor) {
        val mr = sensor?.maximumRange ?: 0f
        if (mr > 0f) {
            effectiveMaxRange = mr
            evaluator.maxRangeCm = mr
        }
    }

    // 20 s timeout heartbeat for the evaluator.
    LaunchedEffect(Unit) {
        while (true) {
            delay(250L)
            evaluator.tick(SystemClock.elapsedRealtimeNanos())
        }
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Proximity sensor", testId = "proximity")
        return
    }

    val eval = evaluator.snapshot()
    val isCurrentlyNear = hasReading && distanceCm < effectiveMaxRange
    val allDone = eval.passed

    LaunchedEffect(allDone) {
        if (allDone) {
            triggerHaptic(true)
            suggestPass(
                note = eval.note,
                measuredValues = eval.measuredValues
            )
        }
    }

    val dotScale by animateFloatAsState(
        targetValue = if (isCurrentlyNear) 1.32f else 0.76f,
        animationSpec = motion.expressiveSpring(),
        label = "prox_test_led_scale"
    )

    val steps = eval.phases.map { phase ->
        SensorChecklistStep(
            id = phase.id,
            label = phase.label,
            detail = phase.detail,
            confirmed = phase.confirmed
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("proximity_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "prox_instruction") {
            SensorInstructionPanel(
                instruction = if (eval.timedOut) {
                    "Timed out — ${eval.failReason}. Cover and uncover the top of the screen, or tap Fail."
                } else {
                    "Cover the top of the screen with your hand, then uncover it."
                }
            )
        }

        item(key = "prox_visual") {
            Panel(testTag = "proximity_live_panel") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(sizes.sensorVisualSize)
                            .testTag("proximity_led_canvas")
                    ) {
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        drawCircle(
                            color = colors.well,
                            radius = size.minDimension * 0.46f,
                            center = center
                        )
                        val ledColor = when {
                            !hasReading -> colors.muted
                            isCurrentlyNear -> colors.danger
                            else -> colors.cleanHue
                        }
                        drawCircle(
                            color = ledColor,
                            radius = (sizes.sensorProximityDotSize.toPx() * 0.5f) * dotScale,
                            center = center
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Numeral(
                        text = if (hasReading) String.format(Locale.US, "%.1f", distanceCm) else "—",
                        unit = if (hasReading) "cm" else null,
                        size = NumeralSize.TITLE_32,
                        color = colors.ink,
                        modifier = Modifier.testTag("proximity_raw_numeral")
                    )
                    Text(
                        text = when {
                            !hasReading -> "Waiting for proximity events…"
                            isCurrentlyNear -> "Near state active"
                            else -> "Far / clear state active"
                        },
                        style = typography.label,
                        color = if (isCurrentlyNear) colors.danger else colors.muted
                    )
                }
            }
        }

        item(key = "prox_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "prox"
            )
        }
    }
}

@Composable
fun TestLiveScope.LightSensorTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var currentLux by remember { mutableFloatStateOf(0f) }
    var hasReading by remember { mutableStateOf(false) }

    // W4.2 — thresholds in SensorTestConfig; the evaluator judges.
    val evaluator = remember { LightEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_LIGHT),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI
    ) { event ->
        val lx = event.values.getOrElse(0) { 0f }.coerceAtLeast(0f)
        currentLux = lx
        hasReading = true
        evaluator.onEvent(event.values, event.timestamp)
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Ambient light sensor", testId = "light")
        return
    }

    val eval = evaluator.snapshot()
    val allDone = eval.passed

    LaunchedEffect(allDone) {
        if (allDone) {
            triggerHaptic(true)
            suggestPass(
                note = eval.note,
                measuredValues = eval.measuredValues
            )
        }
    }

    val barProgress = if (hasReading) {
        (log10(currentLux + 1f) / 3.5f).coerceIn(0.02f, 1f)
    } else {
        0f
    }

    val steps = eval.phases.map { phase ->
        SensorChecklistStep(
            id = phase.id,
            label = phase.label,
            detail = phase.detail,
            confirmed = phase.confirmed
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("light_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "light_instruction") {
            SensorInstructionPanel(
                instruction = "Cover the light sensor near the top bezel, then point the phone toward a light source."
            )
        }

        item(key = "light_visual") {
            Panel(testTag = "light_live_panel") {
                Numeral(
                    text = if (hasReading) String.format(Locale.US, "%.0f", currentLux) else "—",
                    unit = if (hasReading) "lx" else null,
                    size = NumeralSize.DISPLAY_72,
                    color = colors.ink,
                    modifier = Modifier.testTag("light_lux_numeral")
                )
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = barProgress,
                    hue = if (allDone) colors.cleanHue else colors.hardwareHue,
                    height = sizes.storageBarHeight
                )
                Spacer(Modifier.height(spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "0 lx (Dark)", style = typography.label, color = colors.muted)
                    Text(text = "3,000+ lx (Bright)", style = typography.label, color = colors.muted)
                }
            }
        }

        item(key = "light_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "light"
            )
        }
    }
}

@Composable
fun TestLiveScope.BarometerTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var currentHpa by remember { mutableFloatStateOf(0f) }
    var hasReading by remember { mutableStateOf(false) }

    // W4.2 — thresholds in SensorTestConfig; the evaluator judges.
    val evaluator = remember { BarometerEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_PRESSURE),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI
    ) { event ->
        val hpa = event.values.getOrElse(0) { 0f }
        currentHpa = hpa
        hasReading = true
        evaluator.onEvent(event.values, event.timestamp)
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Barometer", testId = "barometer")
        return
    }

    val eval = evaluator.snapshot()
    val rangeValid = eval.phases[0].confirmed

    val allDone = eval.passed
    val estimatedAltitudeM = if (rangeValid) {
        SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, currentHpa)
    } else {
        0f
    }

    LaunchedEffect(allDone) {
        if (allDone) {
            suggestPass(
                note = String.format(Locale.US, "Steady %.2f hPa (est. altitude %.0f m)", currentHpa, estimatedAltitudeM),
                measuredValues = eval.measuredValues + mapOf(
                    "altitude" to String.format(Locale.US, "%.0f m", estimatedAltitudeM)
                )
            )
        }
    }

    val steps = eval.phases.map { phase ->
        SensorChecklistStep(
            id = phase.id,
            label = phase.label,
            detail = phase.detail,
            confirmed = phase.confirmed
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("barometer_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "baro_instruction") {
            SensorInstructionPanel(
                instruction = "Hold the device at a steady elevation for 5 seconds to verify pressure stability and estimated altitude."
            )
        }

        item(key = "baro_visual") {
            Panel(testTag = "barometer_live_panel") {
                Numeral(
                    text = if (hasReading) String.format(Locale.US, "%.2f", currentHpa) else "—",
                    unit = if (hasReading) "hPa" else null,
                    size = NumeralSize.DISPLAY_72,
                    color = colors.ink,
                    modifier = Modifier.testTag("barometer_hpa_numeral")
                )
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = evaluator.steadyProgress,
                    hue = if (allDone) colors.cleanHue else colors.hardwareHue,
                    height = sizes.segBarHeight
                )
                Spacer(Modifier.height(spacing.md))
                SpecRow(
                    label = "Estimated altitude",
                    value = if (rangeValid) String.format(Locale.US, "%.1f m (sea-level ref)", estimatedAltitudeM) else "—",
                    testTag = "barometer_estimated_altitude_row"
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Altitude estimate assumes standard sea-level pressure (1013.25 hPa).",
                    style = typography.label,
                    color = colors.muted
                )
            }
        }

        item(key = "baro_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "baro"
            )
        }
    }
}

@Composable
fun TestLiveScope.AmbientTemperatureTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var currentTempC by remember { mutableFloatStateOf(0f) }
    var hasReading by remember { mutableStateOf(false) }

    // W4.2 — thresholds in SensorTestConfig; the evaluator judges.
    // Pass = plausible reading; implausible values are Not supported, never Fail.
    val evaluator = remember { TemperatureEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_AMBIENT_TEMPERATURE),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI
    ) { event ->
        val c = event.values.getOrElse(0) { 0f }
        currentTempC = c
        hasReading = true
        evaluator.onEvent(event.values, event.timestamp)
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    LaunchedEffect(isSupported) {
        if (isSupported) markHardwareUnsupported(false)
    }
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Ambient temperature sensor", testId = "ambient_temperature")
        return
    }

    val eval = evaluator.snapshot()
    val deltaC = evaluator.delta
    val allDone = eval.passed

    // Implausible values from a present sensor: Not supported, never Fail.
    LaunchedEffect(eval.implausible) {
        if (eval.implausible) markHardwareUnsupported(true)
    }

    LaunchedEffect(allDone) {
        if (allDone) {
            triggerHaptic(true)
            suggestPass(
                note = eval.note,
                measuredValues = eval.measuredValues
            )
        }
    }

    val barProgress = if (hasReading) {
        ((currentTempC + 40f) / 125f).coerceIn(0.02f, 1f)
    } else {
        0f
    }

    val steps = eval.phases.map { phase ->
        SensorChecklistStep(
            id = phase.id,
            label = phase.label,
            detail = phase.detail,
            confirmed = phase.confirmed
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ambient_temperature_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "temp_instruction") {
            SensorInstructionPanel(
                instruction = if (eval.implausible) {
                    "Readings implausible (${String.format(Locale.US, "%.1f °C", currentTempC)}) — this sensor is marked Not supported, not Failed."
                } else {
                    "Hold the phone or breathe gently near its vent so the ambient temperature sensor warms slightly."
                }
            )
        }

        item(key = "temp_visual") {
            Panel(testTag = "ambient_temperature_live_panel") {
                Numeral(
                    text = if (hasReading) String.format(Locale.US, "%.1f", currentTempC) else "—",
                    unit = if (hasReading) "°C" else null,
                    size = NumeralSize.DISPLAY_72,
                    color = colors.ink,
                    modifier = Modifier.testTag("ambient_temperature_numeral")
                )
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = barProgress,
                    hue = if (allDone) colors.cleanHue else colors.hardwareHue,
                    height = sizes.storageBarHeight
                )
                Spacer(Modifier.height(spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "-40 °C", style = typography.label, color = colors.muted)
                    Text(
                        text = if (hasReading) String.format(Locale.US, "Δ %.2f °C", deltaC) else "85 °C",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        item(key = "temp_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "temp"
            )
        }
    }
}

@Composable
fun TestLiveScope.RelativeHumidityTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var currentRh by remember { mutableFloatStateOf(0f) }
    var hasReading by remember { mutableStateOf(false) }

    // W4.2 — thresholds in SensorTestConfig; the evaluator judges.
    // Pass = plausible reading; implausible values are Not supported, never Fail.
    val evaluator = remember { HumidityEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_RELATIVE_HUMIDITY),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI
    ) { event ->
        val rh = event.values.getOrElse(0) { 0f }
        currentRh = rh
        hasReading = true
        evaluator.onEvent(event.values, event.timestamp)
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    LaunchedEffect(isSupported) {
        if (isSupported) markHardwareUnsupported(false)
    }
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Relative humidity sensor", testId = "relative_humidity")
        return
    }

    val eval = evaluator.snapshot()
    val deltaRh = evaluator.delta
    val allDone = eval.passed

    // Implausible values from a present sensor: Not supported, never Fail.
    LaunchedEffect(eval.implausible) {
        if (eval.implausible) markHardwareUnsupported(true)
    }

    LaunchedEffect(allDone) {
        if (allDone) {
            triggerHaptic(true)
            suggestPass(
                note = eval.note,
                measuredValues = eval.measuredValues
            )
        }
    }

    val barProgress = if (hasReading) (currentRh / 100f).coerceIn(0.02f, 1f) else 0f

    val steps = eval.phases.map { phase ->
        SensorChecklistStep(
            id = phase.id,
            label = phase.label,
            detail = phase.detail,
            confirmed = phase.confirmed
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("relative_humidity_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "hum_instruction") {
            SensorInstructionPanel(
                instruction = if (eval.implausible) {
                    "Readings implausible (${String.format(Locale.US, "%.1f%%", currentRh)}) — this sensor is marked Not supported, not Failed."
                } else {
                    "Breathe gently near the phone so relative humidity rises above the baseline."
                }
            )
        }

        item(key = "hum_visual") {
            Panel(testTag = "relative_humidity_live_panel") {
                Numeral(
                    text = if (hasReading) String.format(Locale.US, "%.1f", currentRh) else "—",
                    unit = if (hasReading) "%" else null,
                    size = NumeralSize.DISPLAY_72,
                    color = colors.ink,
                    modifier = Modifier.testTag("relative_humidity_numeral")
                )
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    progress = barProgress,
                    hue = if (allDone) colors.cleanHue else colors.hardwareHue,
                    height = sizes.storageBarHeight
                )
                Spacer(Modifier.height(spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "0% RH", style = typography.label, color = colors.muted)
                    Text(
                        text = if (hasReading) String.format(Locale.US, "Δ %.1f%%", deltaRh) else "100% RH",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        item(key = "hum_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "hum"
            )
        }
    }
}
