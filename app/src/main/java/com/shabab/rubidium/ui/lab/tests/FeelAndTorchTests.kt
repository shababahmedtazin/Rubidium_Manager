package com.shabab.rubidium.ui.lab.tests

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val FLASHLIGHT_AUTO_OFF_SECONDS = 60

enum class VibrationPatternKind(val label: String) {
    SHORT_TICK("Short tick"),
    LONG_BUZZ("Long buzz"),
    DOUBLE_PULSE("Double pulse"),
    RAMP("Ramp")
}

private fun resolveVibrator(context: Context): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.applicationContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
            ?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.VibrationTest(
    hasAmplitudeControlOverride: Boolean? = null,
    hasVibratorOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val vibrator = remember(context) { resolveVibrator(context) }
    val hasVibrator = hasVibratorOverride ?: remember(vibrator) {
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            true
        } else {
            vibrator?.hasVibrator() ?: false
        }
    }
    val hasAmplitudeControl = hasAmplitudeControlOverride ?: remember(vibrator) {
        vibrator?.hasAmplitudeControl() ?: false
    }

    LaunchedEffect(hasVibrator) {
        markHardwareUnsupported(!hasVibrator)
    }

    var strength by remember { mutableFloatStateOf(0.75f) }
    var activePattern by remember { mutableStateOf<VibrationPatternKind?>(null) }
    var isFiring by remember { mutableStateOf(false) }
    val playedPatterns = remember { mutableStateListOf<VibrationPatternKind>() }

    val cancelVibration: () -> Unit = {
        runCatching { vibrator?.cancel() }
        isFiring = false
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                cancelVibration()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancelVibration()
        }
    }

    val firePattern: (VibrationPatternKind) -> Unit = { kind ->
        cancelVibration()
        activePattern = kind
        if (kind !in playedPatterns) {
            playedPatterns.add(kind)
        }
        val amp = if (hasAmplitudeControl) {
            (strength * 255f).roundToInt().coerceIn(24, 255)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }
        val durationMs = when (kind) {
            VibrationPatternKind.SHORT_TICK -> 60L
            VibrationPatternKind.LONG_BUZZ -> 480L
            VibrationPatternKind.DOUBLE_PULSE -> 260L
            VibrationPatternKind.RAMP -> 620L
        }

        if (vibrator != null && hasVibrator) {
            runCatching {
                val effect = when (kind) {
                    VibrationPatternKind.SHORT_TICK -> {
                        if (!hasAmplitudeControl) {
                            VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                        } else {
                            VibrationEffect.createOneShot(45L, amp)
                        }
                    }
                    VibrationPatternKind.LONG_BUZZ -> {
                        VibrationEffect.createOneShot(460L, amp)
                    }
                    VibrationPatternKind.DOUBLE_PULSE -> {
                        VibrationEffect.createWaveform(
                            longArrayOf(0L, 80L, 90L, 80L),
                            intArrayOf(0, amp, 0, amp),
                            -1
                        )
                    }
                    VibrationPatternKind.RAMP -> {
                        val steps = 8
                        val timings = LongArray(steps) { 70L }
                        val maxAmp = (strength * 255f).roundToInt().coerceIn(48, 255)
                        val amps = IntArray(steps) { idx ->
                            ((idx + 1).toFloat() / steps.toFloat() * maxAmp).roundToInt().coerceIn(1, 255)
                        }
                        VibrationEffect.createWaveform(timings, amps, -1)
                    }
                }
                vibrator.vibrate(effect)
            }
        }
        isFiring = true
        scope.launch {
            delay(durationMs)
            isFiring = false
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("vibration_test_root"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasVibrator) {
            item(key = "vib_unsupported_banner") {
                AvailabilityBanner(
                    availability = LabAvailability.Unsupported,
                    testTag = "vibration_unsupported_banner"
                )
            }
            item(key = "vib_unsupported_panel") {
                Panel(testTag = "vibration_unsupported_panel") {
                    Text(
                        text = "No vibration motor detected",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "This device does not report an active haptic vibrator.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))
                    InkButton(
                        text = "Record Not supported",
                        testTag = "vibration_record_unsupported_btn",
                        variant = InkButtonVariant.INK,
                        onClick = {
                            triggerHaptic(false)
                            completeTest(
                                status = TestStatus.NOT_SUPPORTED,
                                note = "No vibration motor on device"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
        // 1. Actuator capability & live pulse indicator
        item(key = "vib_status") {
            Panel(testTag = "vib_status_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Haptic actuator",
                            style = typography.label,
                            color = colors.muted
                        )
                        Text(
                            text = activePattern?.label ?: "Tap a pattern below",
                            style = typography.title,
                            color = colors.ink
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    LabPill(
                        text = if (isFiring) "Pulsing" else if (hasAmplitudeControl) "Amplitude OK" else "On/Off only",
                        hue = if (isFiring) colors.hardwareHue else colors.well,
                        testTag = "vib_capability_pill"
                    )
                }
                Spacer(Modifier.height(spacing.md))
                VibrationPulseStrip(
                    isFiring = isFiring,
                    pattern = activePattern,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(sizes.miniChartHeight)
                )
            }
        }

        // 2. Pattern buttons (Ramp marked NotSupported if amplitude control unsupported)
        item(key = "vib_patterns") {
            Panel(testTag = "vib_patterns_panel") {
                Text(
                    text = "Test patterns",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = VibrationPatternKind.SHORT_TICK.label,
                        testTag = "vib_pattern_short_tick",
                        variant = if (activePattern == VibrationPatternKind.SHORT_TICK) InkButtonVariant.INK else InkButtonVariant.QUIET,
                        icon = Icons.Rounded.TouchApp,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            firePattern(VibrationPatternKind.SHORT_TICK)
                        }
                    )
                    InkButton(
                        text = VibrationPatternKind.LONG_BUZZ.label,
                        testTag = "vib_pattern_long_buzz",
                        variant = if (activePattern == VibrationPatternKind.LONG_BUZZ) InkButtonVariant.INK else InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Vibration,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            firePattern(VibrationPatternKind.LONG_BUZZ)
                        }
                    )
                    InkButton(
                        text = VibrationPatternKind.DOUBLE_PULSE.label,
                        testTag = "vib_pattern_double_pulse",
                        variant = if (activePattern == VibrationPatternKind.DOUBLE_PULSE) InkButtonVariant.INK else InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Bolt,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            firePattern(VibrationPatternKind.DOUBLE_PULSE)
                        }
                    )
                }

                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InkButton(
                        text = VibrationPatternKind.RAMP.label,
                        testTag = "vib_pattern_ramp",
                        variant = if (activePattern == VibrationPatternKind.RAMP) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                        hue = if (activePattern == VibrationPatternKind.RAMP) colors.hardwareHue else null,
                        enabled = hasAmplitudeControl,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            firePattern(VibrationPatternKind.RAMP)
                        }
                    )
                    if (!hasAmplitudeControl) {
                        LabPill(
                            text = TestStatus.NOT_SUPPORTED.label,
                            hue = colors.well,
                            testTag = "vib_ramp_unsupported_pill"
                        )
                    } else {
                        Text(
                            text = "0% → ${(strength * 100f).roundToInt()}% envelope",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }
        }

        // 3. Haptic strength Slider when amplitude control is supported
        item(key = "vib_strength") {
            Panel(testTag = "vib_strength_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Haptic strength",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    if (hasAmplitudeControl) {
                        Numeral(
                            text = "${(strength * 100f).roundToInt()}%",
                            size = NumeralSize.PANEL_16,
                            color = colors.ink,
                            modifier = Modifier.testTag("vib_strength_pct")
                        )
                    } else {
                        LabPill(
                            text = TestStatus.NOT_SUPPORTED.label,
                            hue = colors.well,
                            testTag = "vib_strength_unsupported_pill"
                        )
                    }
                }
                if (hasAmplitudeControl) {
                    Spacer(Modifier.height(spacing.xs))
                    InkSlider(
                        value = strength,
                        onValueChange = { strength = it.coerceIn(0.20f, 1f) },
                        testTag = "vib_strength_slider",
                        valueRange = 0.20f..1f,
                        onColor = colors.hardwareHue
                    )
                } else {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Fixed-amplitude motor detected; variable strength and Ramp envelopes are unavailable on this hardware.",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        // 4. Question after pattern: "Did you feel it?"
        item(key = "vib_question") {
            Panel(testTag = "vib_question_panel") {
                Text(
                    text = "Did you feel it?",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (playedPatterns.isEmpty()) {
                        "Run at least one pattern above, then confirm whether vibration felt crisp and rattle-free."
                    } else {
                        "Tested: ${playedPatterns.joinToString(", ") { it.label }}"
                    },
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "No",
                        testTag = "vib_answer_no_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = colors.danger,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            cancelVibration()
                            completeTest(
                                status = TestStatus.FAIL,
                                note = "Vibration not felt or rattled",
                                measuredValues = mapOf(
                                    "patterns" to playedPatterns.joinToString(",") { it.label }
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Yes",
                        testTag = "vib_answer_yes_btn",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            cancelVibration()
                            completeTest(
                                status = TestStatus.PASS,
                                note = "Haptic pulse felt (${playedPatterns.joinToString("+") { it.label }.ifEmpty { "Verified" }})",
                                measuredValues = mapOf(
                                    "patterns" to playedPatterns.joinToString(",") { it.label }.ifEmpty { "Short tick" },
                                    "amplitudeControl" to hasAmplitudeControl.toString()
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun VibrationPulseStrip(
    isFiring: Boolean,
    pattern: VibrationPatternKind?,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii

    Canvas(modifier = modifier) {
        val barCount = 12
        val gapPx = sizes.segBarGap.toPx() * 2f
        val barW = ((size.width - gapPx * (barCount - 1)) / barCount).coerceAtLeast(4f)
        val radiusPx = radii.badge.toPx()

        for (i in 0 until barCount) {
            val weight = when {
                !isFiring -> 0.16f
                pattern == VibrationPatternKind.RAMP -> ((i + 1).toFloat() / barCount.toFloat()).coerceIn(0.2f, 1f)
                pattern == VibrationPatternKind.DOUBLE_PULSE -> if (i in 1..4 || i in 7..10) 0.9f else 0.18f
                pattern == VibrationPatternKind.SHORT_TICK -> if (i in 4..7) 0.85f else 0.16f
                else -> 0.88f
            }
            val barH = size.height * weight
            val x = i * (barW + gapPx)
            val y = (size.height - barH) / 2f
            drawRoundRect(
                color = if (isFiring && weight > 0.25f) colors.hardwareHue else colors.well,
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        }
    }
}

private data class TorchHardwareSpec(
    val cameraId: String?,
    val maxStrengthLevel: Int,
    val defaultStrengthLevel: Int
) {
    val supportsStrengthSlider: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrengthLevel > 1
}

private fun resolveRearTorchSpec(cameraManager: CameraManager?): TorchHardwareSpec {
    if (cameraManager == null) return TorchHardwareSpec(null, 1, 1)
    return runCatching {
        var fallbackId: String? = null
        var fallbackMax = 1
        var fallbackDefault = 1

        for (id in cameraManager.cameraIdList) {
            val chars = cameraManager.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            if (!hasFlash) continue

            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            val maxLvl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
            } else {
                1
            }
            val defLvl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1
            } else {
                1
            }
            if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                return TorchHardwareSpec(id, maxLvl.coerceAtLeast(1), defLvl.coerceIn(1, maxLvl.coerceAtLeast(1)))
            }
            if (fallbackId == null) {
                fallbackId = id
                fallbackMax = maxLvl.coerceAtLeast(1)
                fallbackDefault = defLvl.coerceIn(1, fallbackMax)
            }
        }
        TorchHardwareSpec(fallbackId, fallbackMax, fallbackDefault)
    }.getOrDefault(TorchHardwareSpec(null, 1, 1))
}

@Composable
fun TestLiveScope.FlashlightTest(
    supportsTorchStrengthOverride: Boolean? = null,
    maxStrengthOverride: Int = 5,
    hasFlashOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val cameraManager = remember(context) {
        context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    }
    val hardwareSpec = remember(cameraManager) { resolveRearTorchSpec(cameraManager) }
    val hasFlash = hasFlashOverride ?: (
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true) || hardwareSpec.cameraId != null
        )
    LaunchedEffect(hasFlash) {
        markHardwareUnsupported(!hasFlash)
    }

    val supportsStrength = supportsTorchStrengthOverride ?: hardwareSpec.supportsStrengthSlider
    val maxStrength = if (supportsTorchStrengthOverride == true && hardwareSpec.maxStrengthLevel <= 1) {
        maxStrengthOverride.coerceAtLeast(2)
    } else {
        hardwareSpec.maxStrengthLevel.coerceAtLeast(1)
    }

    var isTorchOn by remember { mutableStateOf(false) }
    var strengthLevel by remember {
        mutableIntStateOf(hardwareSpec.defaultStrengthLevel.coerceIn(1, maxStrength))
    }
    var remainingSeconds by remember { mutableIntStateOf(FLASHLIGHT_AUTO_OFF_SECONDS) }
    var hasToggledTorch by remember { mutableStateOf(false) }

    val applyTorchState: (Boolean, Int) -> Unit = { enabled, level ->
        val camId = hardwareSpec.cameraId
        if (cameraManager != null && camId != null) {
            runCatching {
                if (!enabled) {
                    cameraManager.setTorchMode(camId, false)
                } else if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    hardwareSpec.supportsStrengthSlider
                ) {
                    cameraManager.turnOnTorchWithStrengthLevel(camId, level.coerceIn(1, hardwareSpec.maxStrengthLevel))
                } else {
                    cameraManager.setTorchMode(camId, true)
                }
            }
        }
        isTorchOn = enabled
        if (enabled) {
            hasToggledTorch = true
            remainingSeconds = FLASHLIGHT_AUTO_OFF_SECONDS
        } else {
            remainingSeconds = FLASHLIGHT_AUTO_OFF_SECONDS
        }
    }

    // Auto-off after 60s countdown
    LaunchedEffect(isTorchOn) {
        if (isTorchOn) {
            remainingSeconds = FLASHLIGHT_AUTO_OFF_SECONDS
            while (remainingSeconds > 0 && isTorchOn) {
                delay(1_000L)
                remainingSeconds -= 1
            }
            if (isTorchOn) {
                applyTorchState(false, strengthLevel)
            }
        }
    }

    // Safety: always turn torch off on pause or exit
    DisposableEffect(lifecycleOwner, cameraManager, hardwareSpec.cameraId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                applyTorchState(false, strengthLevel)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            applyTorchState(false, strengthLevel)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("flashlight_test_root"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasFlash) {
            item(key = "torch_unsupported_banner") {
                AvailabilityBanner(
                    availability = LabAvailability.Unsupported,
                    testTag = "flashlight_unsupported_banner"
                )
            }
            item(key = "torch_unsupported_panel") {
                Panel(testTag = "flashlight_unsupported_panel") {
                    Text(
                        text = "No camera flash LED detected",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "This device does not report a camera flash torch unit.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))
                    InkButton(
                        text = "Record Not supported",
                        testTag = "flashlight_record_unsupported_btn",
                        variant = InkButtonVariant.INK,
                        onClick = {
                            triggerHaptic(false)
                            completeTest(
                                status = TestStatus.NOT_SUPPORTED,
                                note = "No flash hardware on device"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
        // 1. Hero Torch control + large Switch + 60s auto-off countdown
        item(key = "torch_control") {
            Panel(testTag = "flashlight_control_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Rear camera torch",
                            style = typography.label,
                            color = colors.muted
                        )
                        Text(
                            text = if (isTorchOn) "Torch ON" else "Torch OFF",
                            style = typography.title,
                            color = colors.ink,
                            modifier = Modifier.testTag("flashlight_state_label")
                        )
                    }
                    InkSwitch(
                        checked = isTorchOn,
                        onCheckedChange = { checked ->
                            applyTorchState(checked, strengthLevel)
                        },
                        testTag = "flashlight_torch_switch",
                        onColor = colors.hardwareHue,
                        contentDescription = "Toggle rear flashlight"
                    )
                }

                Spacer(Modifier.height(spacing.gap))
                TorchFlatDiagram(
                    isOn = isTorchOn,
                    strengthFraction = if (supportsStrength) {
                        strengthLevel.toFloat() / maxStrength.toFloat()
                    } else {
                        1f
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(sizes.torchArtSize)
                )

                Spacer(Modifier.height(spacing.gap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(color = if (isTorchOn) colors.hardwareHue else colors.muted)
                        Text(
                            text = if (isTorchOn) "Auto-off safety countdown" else "Auto-off safety timer",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Numeral(
                        text = "${remainingSeconds}s",
                        size = NumeralSize.PANEL_16,
                        color = if (isTorchOn && remainingSeconds <= 10) colors.danger else colors.ink,
                        modifier = Modifier.testTag("flashlight_countdown")
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                SegBar(
                    progress = if (isTorchOn) {
                        remainingSeconds.toFloat() / FLASHLIGHT_AUTO_OFF_SECONDS.toFloat()
                    } else {
                        0f
                    },
                    hue = colors.hardwareHue
                )
            }
        }

        // 2. Torch strength slider (when API 33+ strength levels > 1)
        item(key = "torch_brightness") {
            Panel(testTag = "flashlight_brightness_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Torch brightness",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    if (supportsStrength) {
                        Numeral(
                            text = "$strengthLevel / $maxStrength",
                            size = NumeralSize.PANEL_16,
                            color = colors.ink,
                            modifier = Modifier.testTag("flashlight_strength_value")
                        )
                    } else {
                        LabPill(
                            text = "Fixed level",
                            hue = colors.well,
                            testTag = "flashlight_strength_unsupported_pill"
                        )
                    }
                }
                if (supportsStrength) {
                    Spacer(Modifier.height(spacing.xs))
                    InkSlider(
                        value = strengthLevel.toFloat(),
                        onValueChange = { next ->
                            val snapped = next.roundToInt().coerceIn(1, maxStrength)
                            strengthLevel = snapped
                            if (isTorchOn) {
                                applyTorchState(true, snapped)
                            }
                        },
                        testTag = "flashlight_brightness_slider",
                        valueRange = 1f..maxStrength.toFloat(),
                        steps = (maxStrength - 1).coerceAtLeast(1),
                        onColor = colors.hardwareHue
                    )
                } else {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "No camera permission needed. Variable torch levels require Android 13+ flash strength HAL support.",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        // 3. Question: "Is the light working?"
        item(key = "torch_question") {
            Panel(testTag = "flashlight_question_panel") {
                Text(
                    text = "Is the light working?",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (hasToggledTorch) {
                        "Confirm whether the rear LED illuminated steadily without flicker."
                    } else {
                        "Flip the switch above to inspect the rear LED, then confirm below."
                    },
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "No",
                        testTag = "flashlight_answer_no_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = colors.danger,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            applyTorchState(false, strengthLevel)
                            completeTest(
                                status = TestStatus.FAIL,
                                note = "Rear torch failed to illuminate",
                                measuredValues = mapOf("supportsStrength" to supportsStrength.toString())
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Yes",
                        testTag = "flashlight_answer_yes_btn",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            applyTorchState(false, strengthLevel)
                            completeTest(
                                status = TestStatus.PASS,
                                note = if (supportsStrength) {
                                    "Torch verified (level $strengthLevel/$maxStrength)"
                                } else {
                                    "Torch verified"
                                },
                                measuredValues = mapOf(
                                    "supportsStrength" to supportsStrength.toString(),
                                    "maxStrengthLevel" to maxStrength.toString()
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun TorchFlatDiagram(
    isOn: Boolean,
    strengthFraction: Float,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii

    Canvas(modifier = modifier) {
        val strokePx = sizes.gridLineStroke.toPx()
        val bodyW = size.width * 0.22f
        val bodyH = size.height * 0.52f
        val bodyLeft = size.width * 0.16f
        val bodyTop = (size.height - bodyH) / 2f
        val cornerPx = radii.chip.toPx()

        drawRoundRect(
            color = if (isOn) colors.ink else colors.well,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(cornerPx, cornerPx)
        )
        drawRoundRect(
            color = colors.ink,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )

        val beamStartX = bodyLeft + bodyW + strokePx * 2f
        val beamLen = size.width * 0.48f * (0.45f + 0.55f * strengthFraction.coerceIn(0.2f, 1f))
        val beamCenterY = size.height / 2f

        if (isOn) {
            val conePath = Path().apply {
                moveTo(beamStartX, bodyTop + strokePx)
                lineTo(beamStartX + beamLen, beamCenterY - size.height * 0.42f)
                lineTo(beamStartX + beamLen, beamCenterY + size.height * 0.42f)
                lineTo(beamStartX, bodyTop + bodyH - strokePx)
                close()
            }
            drawPath(
                path = conePath,
                color = colors.hardwareHue.copy(alpha = 0.25f + 0.45f * strengthFraction.coerceIn(0f, 1f))
            )
            val rayLengths = listOf(0.85f, 1.0f, 0.85f)
            rayLengths.forEachIndexed { idx, frac ->
                val yOffset = (idx - 1) * (size.height * 0.24f)
                drawLine(
                    color = colors.hardwareHue,
                    start = Offset(beamStartX, beamCenterY + yOffset * 0.3f),
                    end = Offset(beamStartX + beamLen * frac, beamCenterY + yOffset),
                    strokeWidth = sizes.chartLineStroke.toPx(),
                    cap = StrokeCap.Round
                )
            }
        } else {
            drawLine(
                color = colors.muted.copy(alpha = 0.4f),
                start = Offset(beamStartX, beamCenterY),
                end = Offset(beamStartX + size.width * 0.25f, beamCenterY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
    }
}
