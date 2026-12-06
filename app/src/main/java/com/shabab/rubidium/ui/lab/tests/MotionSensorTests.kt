package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.lab.tests.evaluators.AccelerometerEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.GyroscopeEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.MagnetometerEvaluator
import com.shabab.rubidium.ui.lab.tests.evaluators.StepCounterEvaluator
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal data class SensorChecklistStep(
    val id: String,
    val label: String,
    val detail: String,
    val confirmed: Boolean
)

@Composable
internal fun SensorInstructionPanel(
    instruction: String,
    testTag: String = "sensor_test_instruction"
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    Panel(testTag = testTag) {
        Text(
            text = instruction,
            style = typography.body,
            color = colors.ink
        )
    }
}

@Composable
internal fun SensorChecklistPanel(
    steps: List<SensorChecklistStep>,
    testTagPrefix: String
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    Panel(testTag = "${testTagPrefix}_checklist") {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            steps.forEach { step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = sizes.minTouchTarget)
                        .clip(RoundedCornerShape(radii.chip))
                        .background(colors.well)
                        .padding(horizontal = spacing.md, vertical = spacing.sm)
                        .testTag("${testTagPrefix}_step_${step.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    SignalDot(
                        color = if (step.confirmed) colors.cleanHue else colors.muted.copy(alpha = 0.45f),
                        size = sizes.liveDotSize,
                        modifier = Modifier.testTag("${testTagPrefix}_led_${step.id}_${if (step.confirmed) "on" else "off"}")
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = step.label,
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = step.detail,
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    if (step.confirmed) {
                        LabPill(
                            text = "Confirmed",
                            hue = colors.cleanHue,
                            testTag = "${testTagPrefix}_pill_${step.id}"
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TestLiveScope.SensorUnsupportedBody(
    sensorName: String,
    testId: String
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    LaunchedEffect(testId) {
        markHardwareUnsupported(true)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sensor_test_unsupported_$testId"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "unsupported_banner") {
            AvailabilityBanner(
                availability = LabAvailability.Unsupported,
                testTag = "sensor_unsupported_banner_$testId"
            )
        }
        item(key = "unsupported_panel") {
            Panel {
                Text(
                    text = "Not supported",
                    style = typography.title,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "$sensorName hardware is not present on this device. Unavailable sensors are marked Not supported rather than Failed.",
                    style = typography.body,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "Record Not supported",
                    testTag = "sensor_record_unsupported_btn_$testId",
                    variant = InkButtonVariant.INK,
                    onClick = {
                        completeTest(
                            status = TestStatus.NOT_SUPPORTED,
                            note = "$sensorName hardware absent on device"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
internal fun rememberManagedSensor(
    sensorTypes: List<Int>,
    samplingPeriodUs: Int = SensorManager.SENSOR_DELAY_GAME,
    enabled: Boolean = true,
    onAccuracyChanged: (Int) -> Unit = {},
    onSensorEvent: (SensorEvent) -> Unit
): Sensor? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    val resolvedSensors = remember(sensorManager, sensorTypes) {
        sensorTypes.mapNotNull { type -> sensorManager?.getDefaultSensor(type) }
    }
    val primarySensor = resolvedSensors.firstOrNull()

    DisposableEffect(sensorManager, resolvedSensors, lifecycleOwner, samplingPeriodUs, enabled) {
        if (sensorManager == null || resolvedSensors.isEmpty() || !enabled) {
            return@DisposableEffect onDispose {}
        }
        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event != null) onSensorEvent(event)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                onAccuracyChanged(accuracy)
            }
        }
        fun register() {
            if (!registered) {
                resolvedSensors.forEach { s ->
                    sensorManager.registerListener(listener, s, samplingPeriodUs)
                }
                registered = true
            }
        }
        fun unregister() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            register()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
    return primarySensor
}

@Composable
fun TestLiveScope.AccelerometerTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val triggerHaptic = rememberInstrumentHaptic()

    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var z by remember { mutableFloatStateOf(0f) }
    var hasReading by remember { mutableStateOf(false) }

    // W4.2 — thresholds live in SensorTestConfig; the evaluator judges.
    val evaluator = remember { AccelerometerEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_ACCELEROMETER),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_GAME
    ) { event ->
        val vx = event.values.getOrElse(0) { 0f }
        val vy = event.values.getOrElse(1) { 0f }
        val vz = event.values.getOrElse(2) { 0f }
        x = vx
        y = vy
        z = vz
        hasReading = true
        evaluator.onEvent(event.values, event.timestamp)
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Accelerometer", testId = "accelerometer")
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

    val animBubbleX by animateFloatAsState(
        targetValue = (-x / 9.81f).coerceIn(-1f, 1f),
        animationSpec = motion.expressiveSpring(),
        label = "acc_bubble_x"
    )
    val animBubbleY by animateFloatAsState(
        targetValue = (y / 9.81f).coerceIn(-1f, 1f),
        animationSpec = motion.expressiveSpring(),
        label = "acc_bubble_y"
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
            .testTag("accelerometer_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "acc_instruction") {
            SensorInstructionPanel(
                instruction = "Hold flat for a second, flip face down, then tilt onto either side so each position verifies 1g."
            )
        }

        item(key = "acc_visual") {
            val fontScale = LocalDensity.current.fontScale
            Panel(testTag = "accelerometer_live_panel") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth < 330.dp || fontScale >= 1.3f) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                SensorAxisReadout("X", x, "m/s²", hasReading, Modifier.weight(1f))
                                SensorAxisReadout("Y", y, "m/s²", hasReading, Modifier.weight(1f))
                            }
                            SensorAxisReadout("Z", z, "m/s²", hasReading, Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            SensorAxisReadout("X", x, "m/s²", hasReading, Modifier.weight(1f))
                            SensorAxisReadout("Y", y, "m/s²", hasReading, Modifier.weight(1f))
                            SensorAxisReadout("Z", z, "m/s²", hasReading, Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(spacing.gap))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(sizes.sensorVisualSize)
                            .testTag("accelerometer_bubble_canvas")
                    ) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val outerR = size.minDimension * 0.46f
                        val targetR = size.minDimension * 0.18f
                        val dotR = size.minDimension * 0.11f
                        val strokePx = sizes.chartLineStroke.toPx()

                        drawCircle(color = colors.well, radius = outerR, center = Offset(cx, cy))
                        drawCircle(color = colors.surface, radius = targetR, center = Offset(cx, cy))
                        drawLine(
                            color = colors.muted.copy(alpha = 0.28f),
                            start = Offset(cx - outerR * 0.8f, cy),
                            end = Offset(cx + outerR * 0.8f, cy),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = colors.muted.copy(alpha = 0.28f),
                            start = Offset(cx, cy - outerR * 0.8f),
                            end = Offset(cx, cy + outerR * 0.8f),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round
                        )
                        val travel = outerR - dotR - spacing.sm.toPx()
                        val dotColor = if (allDone) colors.cleanHue else colors.hardwareHue
                        drawCircle(
                            color = dotColor,
                            radius = dotR,
                            center = Offset(cx + animBubbleX * travel, cy + animBubbleY * travel)
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = if (hasReading) {
                            val mag = sqrt(x * x + y * y + z * z)
                            String.format(Locale.US, "Magnitude %.2f m/s²", mag)
                        } else {
                            "Waiting for accelerometer events…"
                        },
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        item(key = "acc_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "acc"
            )
        }
    }
}

@Composable
fun TestLiveScope.GyroscopeTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var wx by remember { mutableFloatStateOf(0f) }
    var wy by remember { mutableFloatStateOf(0f) }
    var wz by remember { mutableFloatStateOf(0f) }
    // Signed integrated angles drive the cube visual only; the pass/fail
    // judgement lives in GyroscopeEvaluator (W4.2).
    var angleXRad by remember { mutableFloatStateOf(0.45f) }
    var angleYRad by remember { mutableFloatStateOf(0.55f) }
    var angleZRad by remember { mutableFloatStateOf(0f) }
    var lastEventNs by remember { mutableLongStateOf(0L) }
    var hasReading by remember { mutableStateOf(false) }

    val evaluator = remember { GyroscopeEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_GYROSCOPE),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_GAME
    ) { event ->
        val vx = event.values.getOrElse(0) { 0f }
        val vy = event.values.getOrElse(1) { 0f }
        val vz = event.values.getOrElse(2) { 0f }
        wx = vx
        wy = vy
        wz = vz
        hasReading = true

        val tsNs = event.timestamp
        val dtSec = if (lastEventNs > 0L && tsNs > lastEventNs) {
            ((tsNs - lastEventNs) / 1_000_000_000f).coerceIn(0.001f, 0.5f)
        } else {
            0.05f
        }
        lastEventNs = tsNs

        angleXRad += vx * dtSec
        angleYRad += vy * dtSec
        angleZRad += vz * dtSec

        evaluator.onEvent(event.values, tsNs)
    }

    // 30 s timeout heartbeat for the evaluator (events alone cannot time out
    // when the phone stops moving).
    LaunchedEffect(Unit) {
        while (true) {
            delay(250L)
            evaluator.tick(SystemClock.elapsedRealtimeNanos())
        }
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Gyroscope", testId = "gyroscope")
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
            .testTag("gyroscope_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "gyro_instruction") {
            SensorInstructionPanel(
                instruction = if (eval.timedOut) {
                    "Timed out — ${eval.failReason}. Rotate further on each axis, then rest the phone still, or tap Fail."
                } else {
                    "Rotate about 90° around X, Y, and Z axes, then rest the phone still to verify drift."
                }
            )
        }

        item(key = "gyro_visual") {
            Panel(testTag = "gyroscope_live_panel") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(sizes.sensorVisualSize)
                            .testTag("gyroscope_cube_canvas")
                    ) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val half = size.minDimension * 0.24f
                        val strokePx = sizes.gridLineStroke.toPx()

                        val vertices = listOf(
                            floatArrayOf(-1f, -1f, -1f),
                            floatArrayOf(1f, -1f, -1f),
                            floatArrayOf(1f, 1f, -1f),
                            floatArrayOf(-1f, 1f, -1f),
                            floatArrayOf(-1f, -1f, 1f),
                            floatArrayOf(1f, -1f, 1f),
                            floatArrayOf(1f, 1f, 1f),
                            floatArrayOf(-1f, 1f, 1f)
                        )
                        val cosX = cos(angleXRad)
                        val sinX = sin(angleXRad)
                        val cosY = cos(angleYRad)
                        val sinY = sin(angleYRad)
                        val cosZ = cos(angleZRad)
                        val sinZ = sin(angleZRad)

                        val projected = vertices.map { v ->
                            val y1 = v[1] * cosX - v[2] * sinX
                            val z1 = v[1] * sinX + v[2] * cosX
                            val x2 = v[0] * cosY + z1 * sinY
                            val z2 = -v[0] * sinY + z1 * cosY
                            val x3 = x2 * cosZ - y1 * sinZ
                            val y3 = x2 * sinZ + y1 * cosZ
                            val persp = 1f + z2 * 0.18f
                            Offset(cx + x3 * half * persp, cy + y3 * half * persp)
                        }

                        val edges = listOf(
                            0 to 1, 1 to 2, 2 to 3, 3 to 0,
                            4 to 5, 5 to 6, 6 to 7, 7 to 4,
                            0 to 4, 1 to 5, 2 to 6, 3 to 7
                        )
                        edges.forEachIndexed { idx, (a, b) ->
                            val edgeColor = when {
                                allDone -> colors.cleanHue
                                idx in 4..7 -> colors.hardwareHue
                                else -> colors.ink
                            }
                            drawLine(
                                color = edgeColor,
                                start = projected[a],
                                end = projected[b],
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = if (hasReading) {
                            String.format(Locale.US, "ωX %.2f · ωY %.2f · ωZ %.2f rad/s", wx, wy, wz)
                        } else {
                            "Waiting for gyroscope events…"
                        },
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        item(key = "gyro_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "gyro"
            )
        }
    }
}

@Composable
fun TestLiveScope.MagnetometerTest(
    sensorPresentOverride: Boolean? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val triggerHaptic = rememberInstrumentHaptic()

    var hasReading by remember { mutableStateOf(false) }

    // W4.2 — thresholds in SensorTestConfig; the evaluator judges.
    val evaluator = remember { MagnetometerEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_MAGNETIC_FIELD),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_GAME,
        onAccuracyChanged = { accuracy -> evaluator.onAccuracyChanged(accuracy) }
    ) { event ->
        hasReading = true
        evaluator.onEvent(event.values, event.timestamp)
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Magnetometer", testId = "magnetometer")
        return
    }

    val eval = evaluator.snapshot()
    val fieldUt = evaluator.fieldUt
    val currentHeadingDeg = evaluator.headingDeg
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

    val animHeading by animateFloatAsState(
        targetValue = currentHeadingDeg,
        animationSpec = motion.expressiveSpring(),
        label = "mag_compass_heading"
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
            .testTag("magnetometer_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "mag_instruction") {
            SensorInstructionPanel(
                instruction = "Draw a figure 8 to calibrate the compass, then rotate the phone horizontally."
            )
        }

        item(key = "mag_visual") {
            Panel(testTag = "magnetometer_live_panel") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Numeral(
                        text = if (hasReading) String.format(Locale.US, "%.1f", fieldUt) else "—",
                        unit = "µT",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink,
                        modifier = Modifier.testTag("magnetometer_field_numeral")
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Canvas(
                        modifier = Modifier
                            .size(sizes.sensorVisualSize)
                            .testTag("magnetometer_compass_canvas")
                    ) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val r = size.minDimension * 0.46f
                        val tickStroke = sizes.gridLineStroke.toPx()
                        val needleStroke = sizes.miniBarHeight.toPx() * 0.6f

                        drawCircle(color = colors.well, radius = r, center = Offset(cx, cy))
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
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Draw a figure 8 · Heading ${currentHeadingDeg.roundToInt()}°",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        item(key = "mag_checklist") {
            SensorChecklistPanel(
                steps = steps,
                testTagPrefix = "mag"
            )
        }
    }
}

@Composable
fun TestLiveScope.StepCounterTest(
    sensorPresentOverride: Boolean? = null,
    initialPermissionGrantedOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val sysGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACTIVITY_RECOGNITION
    ) == PackageManager.PERMISSION_GRANTED
    var permissionGranted by remember {
        mutableStateOf(initialPermissionGrantedOverride ?: sysGranted)
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (!granted) permissionDeniedOnce = true
    }

    DisposableEffect(lifecycleOwner, initialPermissionGrantedOverride) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && initialPermissionGrantedOverride == null) {
                permissionGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // W4.2 — thresholds in SensorTestConfig; the evaluator judges.
    val evaluator = remember { StepCounterEvaluator() }

    val sensor = rememberManagedSensor(
        sensorTypes = listOf(Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = permissionGranted
    ) { event ->
        when (event.sensor?.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                evaluator.onCounterEvent(event.values.getOrElse(0) { 0f }, event.timestamp)
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                if (event.values.getOrElse(0) { 1f } >= 0.5f) {
                    evaluator.onDetectorEvent(event.timestamp)
                }
            }
            else -> {
                evaluator.onDetectorEvent(event.timestamp)
            }
        }
    }

    // 60 s timeout heartbeat for the evaluator.
    LaunchedEffect(Unit) {
        while (true) {
            delay(250L)
            evaluator.tick(SystemClock.elapsedRealtimeNanos())
        }
    }

    val isSupported = sensorPresentOverride ?: (sensor != null)
    if (!isSupported) {
        SensorUnsupportedBody(sensorName = "Step counter", testId = "step_counter")
        return
    }

    evaluator.permissionDenied = !permissionGranted
    val eval = evaluator.snapshot()
    val stepsWalked = evaluator.stepsWalked
    val stepsConfirmed = eval.passed

    LaunchedEffect(stepsConfirmed) {
        if (stepsConfirmed) {
            triggerHaptic(true)
            suggestPass(
                note = eval.note,
                measuredValues = eval.measuredValues
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("step_counter_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!permissionGranted) {
            item(key = "step_perm_explainer") {
                Panel(testTag = "step_counter_permission_explainer") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.DirectionsWalk,
                            shape = RubidiumShape.CLOVER_4,
                            hue = colors.hardwareHue,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Activity recognition"
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Activity recognition permission",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Needed to read hardware step events during this check",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.md))
                    Text(
                        text = "Android guards the hardware pedometer behind Physical Activity permission. Readings stay on-device during this diagnostic and are cleared when you close.",
                        style = typography.body,
                        color = colors.ink
                    )
                    if (permissionDeniedOnce) {
                        Spacer(Modifier.height(spacing.sm))
                        LabPill(
                            text = "Needs access · Allow in Settings or Skip",
                            hue = colors.well,
                            testTag = "step_counter_permission_denied_pill"
                        )
                    }
                    Spacer(Modifier.height(spacing.md))
                    InkButton(
                        text = "Allow activity permission",
                        testTag = "step_counter_allow_perm_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Sensors,
                        onClick = {
                            triggerHaptic(false)
                            permLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (permissionDeniedOnce) {
                        Spacer(Modifier.height(spacing.sm))
                        InkButton(
                            text = "Open app settings",
                            testTag = "step_counter_open_settings_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = {
                                triggerHaptic(false)
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            item(key = "step_instruction") {
                SensorInstructionPanel(
                    instruction = if (eval.timedOut) {
                        "Timed out — ${eval.failReason}. Walk 10 steps at a steady pace, or tap Fail."
                    } else {
                        "Walk 10 steps at a steady pace until the hardware step counter confirms 8 or more steps."
                    }
                )
            }

            item(key = "step_live_panel") {
                Panel(testTag = "step_counter_live_panel") {
                    Text(
                        text = "Walk 10 steps",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Numeral(
                        text = "$stepsWalked",
                        unit = "of 10 steps",
                        size = NumeralSize.DISPLAY_72,
                        color = if (stepsConfirmed) colors.cleanHue else colors.ink,
                        modifier = Modifier.testTag("step_counter_numeral")
                    )
                    Spacer(Modifier.height(spacing.md))
                    SegBar(
                        progress = (stepsWalked / 10f).coerceIn(0f, 1f),
                        hue = if (stepsConfirmed) colors.cleanHue else colors.hardwareHue,
                        height = sizes.storageBarHeight
                    )
                }
            }

            item(key = "step_checklist") {
                SensorChecklistPanel(
                    steps = eval.phases.map { phase ->
                        SensorChecklistStep(
                            id = phase.id,
                            label = phase.label,
                            detail = phase.detail,
                            confirmed = phase.confirmed
                        )
                    },
                    testTagPrefix = "step"
                )
            }
        }
    }
}

@Composable
private fun SensorAxisReadout(
    axis: String,
    value: Float,
    unit: String,
    hasReading: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    Column(modifier = modifier) {
        Text(
            text = "$axis ($unit)",
            style = typography.label,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Numeral(
            text = if (hasReading) String.format(Locale.US, "%.2f", value) else "—",
            size = NumeralSize.VITAL_22,
            color = colors.ink
        )
    }
}
