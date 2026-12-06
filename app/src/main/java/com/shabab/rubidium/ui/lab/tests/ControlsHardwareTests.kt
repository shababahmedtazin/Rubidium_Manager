package com.shabab.rubidium.ui.lab.tests

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

private data class ButtonCheckState(
    val volumeUpDetected: Boolean = false,
    val volumeDownDetected: Boolean = false,
    val mediaPlayPauseDetected: Boolean = false,
    val mediaNextDetected: Boolean = false,
    val mediaPreviousDetected: Boolean = false,
    val headsetHookDetected: Boolean = false,
    val screenOffDetected: Boolean = false,
    val screenOnAfterOffDetected: Boolean = false,
    val lastKeyLabel: String = "Press any physical key"
)

@Composable
fun TestLiveScope.ButtonsTest() {
    val context = LocalContext.current
    val localView = LocalView.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val focusRequester = remember { FocusRequester() }

    var keyState by remember { mutableStateOf(ButtonCheckState()) }

    val handleAndroidKeyEvent: (KeyEvent) -> Boolean = remember(triggerHaptic) {
        { nativeEvent: KeyEvent ->
            if (nativeEvent.action != KeyEvent.ACTION_DOWN) {
                nativeEvent.keyCode in setOf(
                    KeyEvent.KEYCODE_VOLUME_UP,
                    KeyEvent.KEYCODE_VOLUME_DOWN,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_MEDIA_PLAY,
                    KeyEvent.KEYCODE_MEDIA_PAUSE,
                    KeyEvent.KEYCODE_MEDIA_NEXT,
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                    KeyEvent.KEYCODE_HEADSETHOOK
                )
            } else {
                when (nativeEvent.keyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP -> {
                        triggerHaptic(false)
                        keyState = keyState.copy(
                            volumeUpDetected = true,
                            lastKeyLabel = "Volume Up (KEYCODE_VOLUME_UP)"
                        )
                        true
                    }
                    KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        triggerHaptic(false)
                        keyState = keyState.copy(
                            volumeDownDetected = true,
                            lastKeyLabel = "Volume Down (KEYCODE_VOLUME_DOWN)"
                        )
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_MEDIA_PLAY,
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        triggerHaptic(false)
                        keyState = keyState.copy(
                            mediaPlayPauseDetected = true,
                            lastKeyLabel = "Media Play/Pause (${KeyEvent.keyCodeToString(nativeEvent.keyCode)})"
                        )
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        triggerHaptic(false)
                        keyState = keyState.copy(
                            mediaNextDetected = true,
                            lastKeyLabel = "Media Next (KEYCODE_MEDIA_NEXT)"
                        )
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        triggerHaptic(false)
                        keyState = keyState.copy(
                            mediaPreviousDetected = true,
                            lastKeyLabel = "Media Previous (KEYCODE_MEDIA_PREVIOUS)"
                        )
                        true
                    }
                    KeyEvent.KEYCODE_HEADSETHOOK -> {
                        triggerHaptic(false)
                        keyState = keyState.copy(
                            headsetHookDetected = true,
                            lastKeyLabel = "Headset Hook (KEYCODE_HEADSETHOOK)"
                        )
                        true
                    }
                    else -> false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    DisposableEffect(localView, handleAndroidKeyEvent) {
        val rootView = localView.rootView
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
            handleAndroidKeyEvent(event)
        }
        ViewCompat.addOnUnhandledKeyEventListener(rootView, listener)
        onDispose {
            ViewCompat.removeOnUnhandledKeyEventListener(rootView, listener)
        }
    }

    DisposableEffect(context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        keyState = keyState.copy(
                            screenOffDetected = true,
                            lastKeyLabel = "Power key · Screen Off (ACTION_SCREEN_OFF)"
                        )
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        if (keyState.screenOffDetected) {
                            triggerHaptic(true)
                            keyState = keyState.copy(
                                screenOnAfterOffDetected = true,
                                lastKeyLabel = "Power key · Screen On (ACTION_SCREEN_ON)"
                            )
                        }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(screenReceiver) }
            // W4.5 acceptance: prove no receiver leak after leaving.
            android.util.Log.d("ControlsTests", "receivers unregistered (ButtonsTest power)")
        }
    }

    LaunchedEffect(
        keyState.screenOffDetected,
        keyState.screenOnAfterOffDetected,
        keyState.volumeUpDetected,
        keyState.volumeDownDetected
    ) {
        // W4.5 — auto-suggest Pass when both volume keys were seen (spec);
        // the power off/on sequence is detected and recorded alongside,
        // not a precondition for the volume-key Pass.
        if (buttonsSuggestPass(keyState.volumeUpDetected, keyState.volumeDownDetected)) {
            val detected = buildList {
                add("Vol+")
                add("Vol-")
                if (keyState.screenOffDetected && keyState.screenOnAfterOffDetected) {
                    add("Power off/on")
                }
                if (keyState.mediaPlayPauseDetected) add("Play/Pause")
                if (keyState.mediaNextDetected) add("Next")
                if (keyState.mediaPreviousDetected) add("Prev")
                if (keyState.headsetHookDetected) add("Headset")
            }
            suggestPass(
                note = "Buttons verified: ${detected.joinToString(", ")}",
                measuredValues = mapOf(
                    "screenOff" to if (keyState.screenOffDetected) "detected" else "not_pressed",
                    "screenOn" to if (keyState.screenOnAfterOffDetected) "detected" else "not_pressed",
                    "volumeUp" to "detected",
                    "volumeDown" to "detected"
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                if (keyEvent.type == KeyEventType.KeyDown || keyEvent.type == KeyEventType.KeyUp) {
                    handleAndroidKeyEvent(native)
                } else {
                    false
                }
            }
            .testTag("buttons_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "buttons_instruction") {
            Panel(testTag = "buttons_instruction_panel") {
                Text(
                    text = "Press Volume Up, Volume Down, media keys, and press the Power button off then on again.",
                    style = typography.body,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Last event: ${keyState.lastKeyLabel}",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("buttons_last_event")
                )
            }
        }

        item(key = "buttons_phone_outline") {
            Panel(testTag = "buttons_phone_outline_panel") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    PhoneButtonsOutlineCanvas(
                        state = keyState,
                        modifier = Modifier
                            .size(width = sizes.phoneOutlineWidth, height = sizes.phoneOutlineHeight)
                            .testTag("buttons_phone_outline")
                    )
                    Text(
                        text = "Hardware keys detected on chassis outline",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        }

        item(key = "buttons_leds_list") {
            Panel(testTag = "buttons_leds_panel") {
                Text(
                    text = "Key indicators",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    ButtonLedRow(
                        label = "Volume up",
                        detail = "KEYCODE_VOLUME_UP",
                        detected = keyState.volumeUpDetected,
                        ledTag = "buttons_led_vol_up"
                    )
                    ButtonLedRow(
                        label = "Volume down",
                        detail = "KEYCODE_VOLUME_DOWN",
                        detected = keyState.volumeDownDetected,
                        ledTag = "buttons_led_vol_down"
                    )
                    ButtonLedRow(
                        label = "Media play / pause",
                        detail = "KEYCODE_MEDIA_PLAY_PAUSE",
                        detected = keyState.mediaPlayPauseDetected,
                        ledTag = "buttons_led_media_play"
                    )
                    ButtonLedRow(
                        label = "Media next",
                        detail = "KEYCODE_MEDIA_NEXT",
                        detected = keyState.mediaNextDetected,
                        ledTag = "buttons_led_media_next"
                    )
                    ButtonLedRow(
                        label = "Media previous",
                        detail = "KEYCODE_MEDIA_PREVIOUS",
                        detected = keyState.mediaPreviousDetected,
                        ledTag = "buttons_led_media_prev"
                    )
                    ButtonLedRow(
                        label = "Headset hook",
                        detail = "KEYCODE_HEADSETHOOK",
                        detected = keyState.headsetHookDetected,
                        ledTag = "buttons_led_headset"
                    )
                }
            }
        }

        item(key = "buttons_power_panel") {
            val powerVerified = keyState.screenOffDetected && keyState.screenOnAfterOffDetected
            Panel(testTag = "buttons_power_panel") {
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
                        SignalDot(
                            color = if (powerVerified) colors.cleanHue else colors.muted.copy(alpha = 0.45f),
                            size = sizes.liveDotSize,
                            modifier = Modifier.testTag(
                                if (powerVerified) "buttons_led_power_on" else "buttons_led_power_off"
                            )
                        )
                        Text(
                            text = "Power button",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                    }
                    LabPill(
                        text = if (powerVerified) "Verified" else "2 steps",
                        hue = if (powerVerified) colors.cleanHue else colors.well
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    ButtonLedRow(
                        label = "Press the power button to turn the screen off",
                        detail = "Detects Intent.ACTION_SCREEN_OFF",
                        detected = keyState.screenOffDetected,
                        ledTag = "buttons_led_power_off_event"
                    )
                    ButtonLedRow(
                        label = "Press it again",
                        detail = "Detects Intent.ACTION_SCREEN_ON after screen off",
                        detected = keyState.screenOnAfterOffDetected,
                        ledTag = "buttons_led_power_on_event"
                    )
                }
            }
        }
    }
}

@Composable
private fun ButtonLedRow(
    label: String,
    detail: String,
    detected: Boolean,
    ledTag: String
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget)
            .clip(RoundedCornerShape(radii.chip))
            .background(colors.well)
            .padding(horizontal = spacing.md, vertical = spacing.sm)
            .testTag("${ledTag}_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        SignalDot(
            color = if (detected) colors.cleanHue else colors.muted.copy(alpha = 0.45f),
            size = sizes.liveDotSize,
            modifier = Modifier.testTag("${ledTag}_${if (detected) "on" else "off"}")
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = label,
                style = typography.panelTitle,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detail,
                style = typography.label,
                color = colors.muted
            )
        }
        LabPill(
            text = if (detected) "Detected" else "Waiting",
            hue = if (detected) colors.cleanHue else colors.surface
        )
    }
}

@Composable
private fun PhoneButtonsOutlineCanvas(
    state: ButtonCheckState,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii

    Canvas(modifier = modifier) {
        val strokePx = sizes.gridLineStroke.toPx()
        val bodyLeft = size.width * 0.14f
        val bodyTop = size.height * 0.04f
        val bodyWidth = size.width * 0.72f
        val bodyHeight = size.height * 0.92f
        val cornerPx = radii.inner.toPx()

        drawRoundRect(
            color = colors.well,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(cornerPx, cornerPx)
        )
        drawRoundRect(
            color = colors.ink,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )

        val keyThickness = size.width * 0.08f
        val keyRadius = CornerRadius(keyThickness / 2f, keyThickness / 2f)

        // Volume Up nub on right edge (top)
        drawRoundRect(
            color = if (state.volumeUpDetected) colors.cleanHue else colors.ink,
            topLeft = Offset(bodyLeft + bodyWidth + strokePx, bodyTop + bodyHeight * 0.20f),
            size = Size(keyThickness, bodyHeight * 0.14f),
            cornerRadius = keyRadius
        )
        // Volume Down nub on right edge (middle)
        drawRoundRect(
            color = if (state.volumeDownDetected) colors.cleanHue else colors.ink,
            topLeft = Offset(bodyLeft + bodyWidth + strokePx, bodyTop + bodyHeight * 0.37f),
            size = Size(keyThickness, bodyHeight * 0.14f),
            cornerRadius = keyRadius
        )
        // Power key nub on right edge (lower)
        drawRoundRect(
            color = if (state.screenOffDetected && state.screenOnAfterOffDetected) colors.cleanHue else colors.hardwareHue,
            topLeft = Offset(bodyLeft + bodyWidth + strokePx, bodyTop + bodyHeight * 0.56f),
            size = Size(keyThickness, bodyHeight * 0.11f),
            cornerRadius = keyRadius
        )
        // Media / headset key indicator dot at top jack / audio edge
        val mediaLit = state.mediaPlayPauseDetected || state.mediaNextDetected ||
            state.mediaPreviousDetected || state.headsetHookDetected
        drawCircle(
            color = if (mediaLit) colors.cleanHue else colors.muted.copy(alpha = 0.45f),
            radius = sizes.signalDot.toPx() * 0.9f,
            center = Offset(bodyLeft + bodyWidth * 0.5f, bodyTop + bodyHeight * 0.88f)
        )
    }
}

private enum class BiometricSensorState {
    NO_SENSOR,
    NONE_ENROLLED,
    READY
}

@Composable
fun TestLiveScope.FingerprintTest(
    biometricCanAuthenticateOverride: Int? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val resolveAuthStatus: () -> Int = remember(context, biometricCanAuthenticateOverride) {
        {
            biometricCanAuthenticateOverride ?: runCatching {
                val bm = context.getSystemService(BiometricManager::class.java)
                val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
                bm?.canAuthenticate(authenticators) ?: BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
            }.getOrElse {
                val hasFeature = context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
                if (hasFeature) BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED else BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
            }
        }
    }

    var rawBiometricCode by remember { mutableIntStateOf(resolveAuthStatus()) }
    var authStatusText by remember { mutableStateOf("Ready to verify biometric hardware") }
    var authSucceeded by remember { mutableStateOf(false) }
    var authFailedOrError by remember { mutableStateOf(false) }
    var activeCancellation by remember { mutableStateOf<CancellationSignal?>(null) }
    // W4.5 — failed-attempt counter: onAuthenticationFailed increments it
    // and never ends the test; the count is recorded on success.
    var failedAttempts by remember { mutableIntStateOf(0) }
    var lockedOut by remember { mutableStateOf(false) }

    val sensorState = when (biometricReadiness(rawBiometricCode)) {
        BiometricReadiness.READY -> BiometricSensorState.READY
        BiometricReadiness.NONE_ENROLLED -> BiometricSensorState.NONE_ENROLLED
        BiometricReadiness.NO_SENSOR -> BiometricSensorState.NO_SENSOR
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                rawBiometricCode = resolveAuthStatus()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                runCatching { activeCancellation?.cancel() }
                activeCancellation = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { activeCancellation?.cancel() }
            activeCancellation = null
        }
    }

    LaunchedEffect(sensorState) {
        markHardwareUnsupported(sensorState == BiometricSensorState.NO_SENSOR)
    }

    val launchPrompt: () -> Unit = {
        triggerHaptic(false)
        authFailedOrError = false
        lockedOut = false
        authStatusText = "Waiting for fingerprint sensor…"
        val signal = CancellationSignal()
        activeCancellation = signal
        val mainExecutor = ContextCompat.getMainExecutor(context)

        val launched = runCatching {
            val builder = BiometricPrompt.Builder(context)
                .setTitle("Verify fingerprint sensor")
                .setSubtitle("Touch the sensor to confirm biometric hardware response")
                .setNegativeButton("Cancel", mainExecutor) { _, _ ->
                    authStatusText = "Authentication cancelled"
                    activeCancellation = null
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            }
            val prompt = builder.build()
            prompt.authenticate(
                signal,
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        activeCancellation = null
                        authSucceeded = true
                        authFailedOrError = false
                        authStatusText = "Authenticated cleanly"
                        suggestPass(
                            note = "BiometricPrompt authenticated cleanly",
                            measuredValues = mapOf(
                                "biometricResult" to "succeeded",
                                "attempts" to "${failedAttempts + 1}",
                                "failedAttempts" to "$failedAttempts"
                            )
                        )
                    }

                    override fun onAuthenticationFailed() {
                        // W4.5 — counter, do not end: the user can retry.
                        failedAttempts += 1
                        authFailedOrError = true
                        authStatusText = "Fingerprint not recognized — try again (failed attempts: $failedAttempts)"
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        activeCancellation = null
                        authFailedOrError = true
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT
                        ) {
                            // W4.5 — locked out: note it and offer Skip
                            // (the button renders in the READY panel).
                            lockedOut = true
                            authStatusText = "Locked out after too many attempts — try again later"
                        } else {
                            authStatusText = errString?.toString()?.takeIf { it.isNotBlank() }
                                ?: "Biometric error ($errorCode)"
                        }
                    }
                }
            )
        }
        if (launched.isFailure) {
            activeCancellation = null
            authFailedOrError = true
            authStatusText = "Unable to open BiometricPrompt on this device host"
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("fingerprint_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        when (sensorState) {
            BiometricSensorState.NO_SENSOR -> {
                item(key = "fp_no_sensor_banner") {
                    AvailabilityBanner(
                        availability = LabAvailability.Unsupported,
                        testTag = "fingerprint_no_sensor_banner"
                    )
                }
                item(key = "fp_no_sensor_panel") {
                    Panel(testTag = "fingerprint_no_sensor_panel") {
                        Text(
                            text = "No sensor",
                            style = typography.title,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "This device does not report a biometric or fingerprint sensor.",
                            style = typography.body,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.gap))
                        InkButton(
                            text = "Record Not supported",
                            testTag = "fingerprint_record_unsupported_btn",
                            variant = InkButtonVariant.INK,
                            onClick = {
                                triggerHaptic(false)
                                completeTest(
                                    status = TestStatus.NOT_SUPPORTED,
                                    note = "No biometric sensor on device"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            BiometricSensorState.NONE_ENROLLED -> {
                item(key = "fp_none_enrolled_panel") {
                    Panel(testTag = "fingerprint_not_enrolled_panel") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Fingerprint,
                                shape = RubidiumShape.FLOWER,
                                hue = colors.warn,
                                size = sizes.shapeTileSmall,
                                contentDescription = "No fingerprint enrolled"
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = "No fingerprint enrolled",
                                    style = typography.title,
                                    color = colors.ink
                                )
                                Text(
                                    text = "Sensor hardware is present, but no fingerprint is enrolled on this profile yet.",
                                    style = typography.body,
                                    color = colors.muted
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.gap))
                        InkButton(
                            text = "Open security settings",
                            testTag = "fingerprint_open_settings_btn",
                            variant = InkButtonVariant.SIGNAL,
                            hue = colors.hardwareHue,
                            icon = Icons.Rounded.Settings,
                            onClick = {
                                triggerHaptic(false)
                                val enrollIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                                        putExtra(
                                            Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                                            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                                BiometricManager.Authenticators.BIOMETRIC_WEAK
                                        )
                                    }
                                } else {
                                    Intent(Settings.ACTION_SECURITY_SETTINGS)
                                }
                                runCatching { context.startActivity(enrollIntent) }
                                    .onFailure {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
                                    }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            BiometricSensorState.READY -> {
                item(key = "fp_ready_panel") {
                    Panel(testTag = "fingerprint_ready_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Fingerprint,
                                shape = RubidiumShape.FLOWER,
                                hue = if (authSucceeded) colors.cleanHue else colors.hardwareHue,
                                size = sizes.shapeTileLarge,
                                contentDescription = "Fingerprint sensor"
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                                ) {
                                    SignalDot(
                                        color = when {
                                            authSucceeded -> colors.cleanHue
                                            authFailedOrError -> colors.danger
                                            else -> colors.hardwareHue
                                        }
                                    )
                                    Text(
                                        text = when {
                                            authSucceeded -> "Verified"
                                            authFailedOrError -> "Try again"
                                            else -> "Sensor ready"
                                        },
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                                Text(
                                    text = authStatusText,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("fingerprint_status_text")
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.gap))
                        // W4.5 — failed-attempt counter (increments on each
                        // unrecognized touch, never ends the test).
                        if (failedAttempts > 0) {
                            Text(
                                text = "Failed attempts: $failedAttempts",
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier.testTag("fingerprint_failed_attempts")
                            )
                            Spacer(Modifier.height(spacing.xs))
                        }
                        InkButton(
                            text = if (authSucceeded) "Authenticate again" else "Authenticate",
                            testTag = "fingerprint_auth_btn",
                            variant = if (authSucceeded) InkButtonVariant.QUIET else InkButtonVariant.INK,
                            icon = Icons.Rounded.Fingerprint,
                            onClick = launchPrompt,
                            modifier = Modifier.fillMaxWidth()
                        )
                        // W4.5 — lockout: note it and let the user Skip.
                        if (lockedOut) {
                            Spacer(Modifier.height(spacing.sm))
                            InkButton(
                                text = "Skip — locked out",
                                testTag = "fingerprint_skip_lockout_btn",
                                variant = InkButtonVariant.QUIET,
                                onClick = {
                                    triggerHaptic(false)
                                    completeTest(
                                        status = TestStatus.SKIPPED,
                                        note = "Locked out after too many attempts",
                                        measuredValues = mapOf("failedAttempts" to "$failedAttempts")
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
