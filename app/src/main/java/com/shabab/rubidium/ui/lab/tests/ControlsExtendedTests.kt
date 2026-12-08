package com.shabab.rubidium.ui.lab.tests

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.media.AudioManager
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.KeyboardCommandKey
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

private enum class FaceUnlockAvailabilityState {
    NO_HARDWARE,
    NONE_ENROLLED,
    READY
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.FaceUnlockTest(
    faceFeatureOverride: Boolean? = null,
    fingerprintFeatureOverride: Boolean? = null,
    irisFeatureOverride: Boolean? = null,
    biometricCanAuthenticateOverride: Int? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val hasFaceHardware = remember(context, faceFeatureOverride) {
        faceFeatureOverride ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FACE))
    }
    val hasFingerprintHardware = remember(context, fingerprintFeatureOverride) {
        fingerprintFeatureOverride ?: context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
    }
    val hasIrisHardware = remember(context, irisFeatureOverride) {
        irisFeatureOverride ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_IRIS))
    }

    val resolveAuthStatus: () -> Int = remember(context, hasFaceHardware, biometricCanAuthenticateOverride) {
        {
            biometricCanAuthenticateOverride ?: runCatching {
                val bm = context.getSystemService(BiometricManager::class.java)
                val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
                bm?.canAuthenticate(authenticators) ?: BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
            }.getOrElse {
                if (hasFaceHardware) {
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
                } else {
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
                }
            }
        }
    }

    var rawBiometricCode by remember(resolveAuthStatus) { mutableIntStateOf(resolveAuthStatus()) }
    var authStatusText by remember { mutableStateOf("Ready to verify biometric unlock") }
    var authSucceeded by remember { mutableStateOf(false) }
    var authFailedOrError by remember { mutableStateOf(false) }
    var activeCancellation by remember { mutableStateOf<CancellationSignal?>(null) }
    // W4.5 — failed-attempt counter + lockout, same as FingerprintTest.
    var failedAttempts by remember { mutableIntStateOf(0) }
    var lockedOut by remember { mutableStateOf(false) }

    // W4.5 — no face feature means NO_HARDWARE even when another
    // biometric (fingerprint) is enrolled: this test is about face.
    val availabilityState = when {
        !hasFaceHardware -> FaceUnlockAvailabilityState.NO_HARDWARE
        biometricReadiness(rawBiometricCode) == BiometricReadiness.READY ->
            FaceUnlockAvailabilityState.READY
        biometricReadiness(rawBiometricCode) == BiometricReadiness.NONE_ENROLLED ->
            FaceUnlockAvailabilityState.NONE_ENROLLED
        else -> FaceUnlockAvailabilityState.NO_HARDWARE
    }

    LaunchedEffect(availabilityState) {
        markHardwareUnsupported(availabilityState != FaceUnlockAvailabilityState.READY)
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

    val openSecurityEnrollSettings: () -> Unit = {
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
    }

    val launchPrompt: () -> Unit = {
        triggerHaptic(false)
        authFailedOrError = false
        lockedOut = false
        authStatusText = "Waiting for system biometric prompt…"
        val signal = CancellationSignal()
        activeCancellation = signal
        val mainExecutor = ContextCompat.getMainExecutor(context)

        val launched = runCatching {
            val builder = BiometricPrompt.Builder(context)
                .setTitle("Verify face / biometric unlock")
                .setSubtitle("Look at the screen or confirm with your enrolled biometric")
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
                            // W4.5 — Android picks the method, so the note
                            // must not claim which one it was.
                            note = "Authenticated using the phone's available biometric",
                            measuredValues = mapOf(
                                "faceHardware" to hasFaceHardware.toString(),
                                "fingerprintHardware" to hasFingerprintHardware.toString(),
                                "irisHardware" to hasIrisHardware.toString(),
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
                        authStatusText = "Face or biometric not recognized — try again (failed attempts: $failedAttempts)"
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        activeCancellation = null
                        authFailedOrError = true
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT
                        ) {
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
            .testTag("face_unlock_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "face_flags_panel") {
            Panel(testTag = "face_unlock_flags_panel") {
                Text(
                    text = "Detected biometric hardware flags",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    LabPill(
                        text = if (hasFaceHardware) "Face: Present" else "Face: Absent",
                        hue = if (hasFaceHardware) colors.cleanHue else colors.well,
                        testTag = "face_unlock_pill_face"
                    )
                    LabPill(
                        text = if (hasFingerprintHardware) "Fingerprint: Present" else "Fingerprint: Absent",
                        hue = if (hasFingerprintHardware) colors.cleanHue else colors.well,
                        testTag = "face_unlock_pill_fingerprint"
                    )
                    LabPill(
                        text = if (hasIrisHardware) "Iris: Present" else "Iris: Absent",
                        hue = if (hasIrisHardware) colors.cleanHue else colors.well,
                        testTag = "face_unlock_pill_iris"
                    )
                }
            }
        }

        item(key = "face_android_note") {
            Panel(hue = colors.well, testTag = "face_unlock_android_note") {
                Text(
                    text = "Android chooses the biometric method automatically inside BiometricPrompt. When multiple biometrics are enrolled, the system prompt picks the active sensor.",
                    style = typography.body,
                    color = colors.muted
                )
            }
        }

        when (availabilityState) {
            FaceUnlockAvailabilityState.NO_HARDWARE -> {
                item(key = "face_no_hw_banner") {
                    AvailabilityBanner(
                        availability = LabAvailability.Unsupported,
                        testTag = "face_unlock_no_hardware_banner"
                    )
                }
                item(key = "face_no_hw_panel") {
                    Panel(testTag = "face_unlock_no_hardware_panel") {
                        Text(
                            text = "No face unlock hardware",
                            style = typography.title,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "This device does not advertise Android Face biometric hardware (PackageManager.FEATURE_FACE).",
                            style = typography.body,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.gap))
                        InkButton(
                            text = "Record Not supported",
                            testTag = "face_unlock_record_unsupported_btn",
                            variant = InkButtonVariant.INK,
                            onClick = {
                                triggerHaptic(false)
                                completeTest(
                                    status = TestStatus.NOT_SUPPORTED,
                                    note = "No face unlock hardware on device"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            FaceUnlockAvailabilityState.NONE_ENROLLED -> {
                item(key = "face_none_enrolled_panel") {
                    Panel(testTag = "face_unlock_not_enrolled_panel") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Face,
                                shape = RubidiumShape.COOKIE_9,
                                hue = colors.warn,
                                size = sizes.shapeTileSmall,
                                contentDescription = "No biometric enrolled"
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = "No biometric enrolled",
                                    style = typography.title,
                                    color = colors.ink
                                )
                                Text(
                                    text = "Face hardware is reported, but no face or biometric unlock credential is enrolled yet.",
                                    style = typography.body,
                                    color = colors.muted
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.gap))
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            InkButton(
                                text = "Open security settings",
                                testTag = "face_unlock_open_settings_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = colors.hardwareHue,
                                icon = Icons.Rounded.Settings,
                                onClick = openSecurityEnrollSettings,
                                modifier = Modifier.fillMaxWidth()
                            )
                            InkButton(
                                text = "Record Not supported",
                                testTag = "face_unlock_none_enrolled_unsupported_btn",
                                variant = InkButtonVariant.QUIET,
                                onClick = {
                                    triggerHaptic(false)
                                    completeTest(
                                        status = TestStatus.NOT_SUPPORTED,
                                        note = "No face or biometric unlock enrolled"
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            FaceUnlockAvailabilityState.READY -> {
                item(key = "face_ready_panel") {
                    Panel(testTag = "face_unlock_ready_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Face,
                                shape = RubidiumShape.COOKIE_9,
                                hue = if (authSucceeded) colors.cleanHue else colors.hardwareHue,
                                size = sizes.shapeTileLarge,
                                contentDescription = "Face unlock"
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
                                            authFailedOrError -> "Failed / Retry"
                                            else -> "Prompt ready"
                                        },
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                                Text(
                                    text = authStatusText,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("face_unlock_status_text")
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.gap))
                        // W4.5 — failed-attempt counter (increments on each
                        // unrecognized attempt, never ends the test).
                        if (failedAttempts > 0) {
                            Text(
                                text = "Failed attempts: $failedAttempts",
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier.testTag("face_unlock_failed_attempts")
                            )
                            Spacer(Modifier.height(spacing.xs))
                        }
                        InkButton(
                            text = if (authSucceeded) "Authenticate again" else "Authenticate",
                            testTag = "face_unlock_auth_btn",
                            variant = if (authSucceeded) InkButtonVariant.QUIET else InkButtonVariant.INK,
                            icon = Icons.Rounded.Face,
                            onClick = launchPrompt,
                            modifier = Modifier.fillMaxWidth()
                        )
                        // W4.5 — lockout: note it and let the user Skip.
                        if (lockedOut) {
                            Spacer(Modifier.height(spacing.sm))
                            InkButton(
                                text = "Skip — locked out",
                                testTag = "face_unlock_skip_lockout_btn",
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

@Composable
fun TestLiveScope.RingerSwitchTest(
    initialRingerModeOverride: Int? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val audioManager = remember(context) {
        context.getSystemService(AudioManager::class.java)
    }

    var currentMode by remember {
        mutableIntStateOf(
            initialRingerModeOverride
                ?: audioManager?.ringerMode
                ?: AudioManager.RINGER_MODE_NORMAL
        )
    }
    val seenModes = remember { mutableStateListOf(currentMode) }
    // W4.5 — full mode log; the transition count comes from the pure
    // ringerTransitions() mapper (unit-tested) instead of a hand-rolled
    // counter.
    val modeLog = remember { mutableStateListOf(currentMode) }
    var distinctChanges by remember { mutableIntStateOf(0) }

    val applyMode: (Int) -> Unit = remember {
        { nextMode ->
            if (nextMode != currentMode) {
                currentMode = nextMode
                modeLog.add(nextMode)
                distinctChanges = ringerTransitions(modeLog)
                if (nextMode !in seenModes) {
                    seenModes.add(nextMode)
                }
                triggerHaptic(distinctChanges >= 2)
            }
        }
    }

    DisposableEffect(context, lifecycleOwner) {
        val filter = IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val extraMode = intent?.getIntExtra(
                    AudioManager.EXTRA_RINGER_MODE,
                    audioManager?.ringerMode ?: currentMode
                ) ?: return
                applyMode(extraMode)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                audioManager?.ringerMode?.let(applyMode)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(receiver) }
            // W4.5 acceptance: prove no receiver leak after leaving.
            android.util.Log.d("ControlsTests", "receivers unregistered (RingerSwitchTest)")
        }
    }

    LaunchedEffect(distinctChanges) {
        if (distinctChanges >= 2) {
            suggestPass(
                note = "Detected $distinctChanges ringer mode changes (${seenModes.joinToString { ringerModeLabel(it) }})",
                measuredValues = mapOf(
                    "distinctChanges" to "$distinctChanges",
                    "currentMode" to ringerModeLabel(currentMode)
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("ringer_switch_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "ringer_hero_panel") {
            Panel(testTag = "ringer_hero_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.NotificationsOff,
                        shape = RubidiumShape.PILL,
                        hue = if (distinctChanges >= 2) colors.cleanHue else colors.hardwareHue,
                        size = sizes.shapeTileLarge,
                        contentDescription = "Ringer switch"
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Active: ${ringerModeLabel(currentMode)}",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = "$distinctChanges",
                            unit = "/ 2 changes",
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("ringer_change_count")
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Toggle your silent / alert slider or switch ringer modes via Android's volume panel at least twice.",
                    style = typography.body,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Note: Volume-panel ringer changes also trigger this monitor.",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("ringer_volume_panel_note")
                )
            }
        }

        item(key = "ringer_modes_panel") {
            Panel(testTag = "ringer_modes_panel") {
                Text(
                    text = "Ringer states",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    listOf(
                        Triple(AudioManager.RINGER_MODE_NORMAL, "Normal", "ringer_led_normal"),
                        Triple(AudioManager.RINGER_MODE_VIBRATE, "Vibrate", "ringer_led_vibrate"),
                        Triple(AudioManager.RINGER_MODE_SILENT, "Silent", "ringer_led_silent")
                    ).forEach { (mode, title, tagPrefix) ->
                        val isActive = currentMode == mode
                        val wasSeen = mode in seenModes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = sizes.minTouchTarget)
                                .clip(RoundedCornerShape(radii.chip))
                                .background(colors.well)
                                .padding(horizontal = spacing.md, vertical = spacing.sm)
                                .testTag("${tagPrefix}_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            SignalDot(
                                color = when {
                                    isActive -> colors.cleanHue
                                    wasSeen -> colors.hardwareHue
                                    else -> colors.muted.copy(alpha = 0.45f)
                                },
                                size = sizes.liveDotSize,
                                modifier = Modifier.testTag("${tagPrefix}_${if (isActive) "on" else "off"}")
                            )
                            Text(
                                text = title,
                                style = typography.panelTitle,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            LabPill(
                                text = when {
                                    isActive -> "Active"
                                    wasSeen -> "Seen"
                                    else -> "Waiting"
                                },
                                hue = when {
                                    isActive -> colors.cleanHue
                                    wasSeen -> colors.surface
                                    else -> colors.surface
                                }
                            )
                        }
                    }
                }
            }
        }

        item(key = "ringer_no_switch") {
            InkButton(
                text = "My phone has no switch",
                testTag = "ringer_no_switch_btn",
                variant = InkButtonVariant.QUIET,
                onClick = {
                    triggerHaptic(false)
                    completeTest(
                        status = TestStatus.NOT_SUPPORTED,
                        note = "My phone has no switch",
                        measuredValues = mapOf("changesDetected" to "$distinctChanges")
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun ringerModeLabel(mode: Int): String = when (mode) {
    AudioManager.RINGER_MODE_NORMAL -> "Normal"
    AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
    AudioManager.RINGER_MODE_SILENT -> "Silent"
    else -> "Unknown ($mode)"
}

data class CapturedProgrammableKey(
    val keyCode: Int,
    val keyCodeName: String,
    val scanCode: Int,
    val deviceName: String,
    /** Decoded KeyEvent source (keyboard, joystick, …) — "unknown" when 0. */
    val sourceLabel: String = "unknown"
)

@Composable
fun TestLiveScope.ProgrammableKeysTest() {
    val localView = LocalView.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val focusRequester = remember { FocusRequester() }

    val capturedKeys = remember { mutableStateListOf<CapturedProgrammableKey>() }
    var lastDownEventKey by remember { mutableStateOf(-1L to -1) }

    val handleExtraKey: (KeyEvent) -> Boolean = remember(triggerHaptic) {
        { nativeEvent: KeyEvent ->
            if (isStandardHandledKey(nativeEvent.keyCode)) {
                false
            } else if (nativeEvent.action != KeyEvent.ACTION_DOWN) {
                true
            } else {
                val signature = nativeEvent.eventTime to nativeEvent.keyCode
                if (signature != lastDownEventKey) {
                    lastDownEventKey = signature
                    triggerHaptic(false)
                    val deviceName = runCatching {
                        InputDevice.getDevice(nativeEvent.deviceId)?.name
                    }.getOrNull() ?: "Hardware key"
                    val keyName = formatKeyCodeName(nativeEvent.keyCode)
                    capturedKeys.add(
                        0,
                        CapturedProgrammableKey(
                            keyCode = nativeEvent.keyCode,
                            keyCodeName = keyName,
                            scanCode = nativeEvent.scanCode,
                            deviceName = deviceName,
                            sourceLabel = com.shabab.rubidium.data.real.input.InputDeviceSources
                                .decode(nativeEvent.source).joinToString(", ")
                        )
                    )
                }
                true
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    DisposableEffect(localView, handleExtraKey) {
        val rootView = localView.rootView
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
            handleExtraKey(event)
        }
        ViewCompat.addOnUnhandledKeyEventListener(rootView, listener)
        onDispose {
            ViewCompat.removeOnUnhandledKeyEventListener(rootView, listener)
        }
    }

    LaunchedEffect(capturedKeys.size) {
        if (capturedKeys.isNotEmpty()) {
            val latest = capturedKeys.first()
            suggestPass(
                note = "Captured ${capturedKeys.size} key(s): ${latest.keyCodeName} (scan ${latest.scanCode})",
                measuredValues = mapOf(
                    "capturedCount" to "${capturedKeys.size}",
                    "latestKeyCode" to latest.keyCodeName,
                    "latestScanCode" to "${latest.scanCode}"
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
                    handleExtraKey(native)
                } else {
                    false
                }
            }
            .testTag("programmable_keys_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "prog_keys_prompt_panel") {
            Panel(testTag = "programmable_keys_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.KeyboardCommandKey,
                        shape = RubidiumShape.GEM,
                        hue = if (capturedKeys.isNotEmpty()) colors.cleanHue else colors.hardwareHue,
                        size = sizes.shapeTileLarge,
                        contentDescription = "Programmable keys"
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Press any other button",
                            style = typography.title,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Numeral(
                            text = "${capturedKeys.size}",
                            unit = "events",
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("programmable_keys_count")
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Captures Assistant, Camera, Action, Alert slider, or any extra physical button not handled by Volume/Power/Back.",
                    style = typography.body,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                // W4.5 — an OEM key that never appears here (e.g. the
                // Essential Key) is intercepted by the system before apps
                // can see it; that is not a failure.
                Text(
                    text = "If a key never appears here, Android handles it before apps can see it — that is not a failure.",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("programmable_keys_oem_note")
                )
                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Clear list",
                        testTag = "programmable_keys_clear_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Refresh,
                        compact = true,
                        enabled = capturedKeys.isNotEmpty(),
                        onClick = {
                            triggerHaptic(false)
                            capturedKeys.clear()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "No extra keys",
                        testTag = "programmable_keys_unsupported_btn",
                        variant = InkButtonVariant.QUIET,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            completeTest(
                                status = TestStatus.NOT_SUPPORTED,
                                note = "No extra programmable buttons on device"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "prog_keys_events_header") {
            Text(
                text = "Captured key events",
                style = typography.panelTitle,
                color = colors.ink,
                modifier = Modifier.testTag("programmable_keys_list_header")
            )
        }

        if (capturedKeys.isEmpty()) {
            item(key = "prog_keys_events_empty") {
                Panel(testTag = "programmable_keys_list_panel") {
                    Text(
                        text = "Waiting for an extra hardware button press…",
                        style = typography.body,
                        color = colors.muted,
                        modifier = Modifier.testTag("programmable_keys_empty")
                    )
                }
            }
        } else {
            items(
                count = minOf(20, capturedKeys.size),
                key = { idx -> "${capturedKeys[idx].keyCode}_${capturedKeys[idx].scanCode}_$idx" }
            ) { idx ->
                val entry = capturedKeys[idx]
                Row(
                    modifier = Modifier
                        .testTag("programmable_key_item_$idx")
                        .fillMaxWidth()
                        .heightIn(min = sizes.minTouchTarget)
                        .clip(RoundedCornerShape(radii.chip))
                        .background(colors.surface)
                        .padding(horizontal = spacing.md, vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    SignalDot(color = colors.cleanHue)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = entry.keyCodeName,
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("programmable_key_code_$idx")
                        )
                        Text(
                            text = "Scan code: ${entry.scanCode} · ${entry.deviceName} · Source: ${entry.sourceLabel}",
                            style = typography.label,
                            color = colors.muted,
                            modifier = Modifier.testTag("programmable_key_scan_$idx")
                        )
                    }
                    LabPill(
                        text = "#${entry.keyCode}",
                        hue = colors.well
                    )
                }
            }
        }
    }
}

private fun formatKeyCodeName(keyCode: Int): String {
    val systemName = KeyEvent.keyCodeToString(keyCode)
    if (systemName.startsWith("KEYCODE_")) return systemName
    return when (keyCode) {
        KeyEvent.KEYCODE_CAMERA -> "KEYCODE_CAMERA"
        KeyEvent.KEYCODE_FOCUS -> "KEYCODE_FOCUS"
        KeyEvent.KEYCODE_ASSIST -> "KEYCODE_ASSIST"
        KeyEvent.KEYCODE_VOICE_ASSIST -> "KEYCODE_VOICE_ASSIST"
        KeyEvent.KEYCODE_HEADSETHOOK -> "KEYCODE_HEADSETHOOK"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "KEYCODE_MEDIA_PLAY_PAUSE"
        KeyEvent.KEYCODE_MEDIA_NEXT -> "KEYCODE_MEDIA_NEXT"
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "KEYCODE_MEDIA_PREVIOUS"
        KeyEvent.KEYCODE_MUTE -> "KEYCODE_MUTE"
        KeyEvent.KEYCODE_VOLUME_MUTE -> "KEYCODE_VOLUME_MUTE"
        KeyEvent.KEYCODE_SEARCH -> "KEYCODE_SEARCH"
        KeyEvent.KEYCODE_STEM_1 -> "KEYCODE_STEM_1"
        KeyEvent.KEYCODE_STEM_2 -> "KEYCODE_STEM_2"
        KeyEvent.KEYCODE_STEM_3 -> "KEYCODE_STEM_3"
        else -> "KEYCODE_$systemName"
    }
}
