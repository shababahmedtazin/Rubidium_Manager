package com.shabab.rubidium.ui.utility.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CompassCalibration
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun MagnetDetectorScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    preferencesRepository: PreferencesRepository? = null,
    sensorPresentOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    // W4.6 — rawUt is null until the first real sample: the numeral must
    // never show an invented number (the old code started at 46 µT).
    var rawUt by remember { mutableStateOf<Float?>(null) }
    var baselineUt by rememberSaveable { mutableStateOf<Float?>(null) }
    var peakUt by remember { mutableFloatStateOf(0f) }
    var beepEnabled by rememberSaveable { mutableStateOf(false) }
    var showLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }
    var beepJob by remember { mutableStateOf<Job?>(null) }

    val sensor = rememberThrottledSensor(
        sensorTypes = listOf(Sensor.TYPE_MAGNETIC_FIELD),
        samplingPeriodUs = SensorManager.SENSOR_DELAY_UI,
        enabled = !isLoadingOverride && prefs.simulatedAvailability != SimulatedAvailability.UNSUPPORTED,
        onThrottledUiTick = { event ->
            showLoading = false
            if (event.values.size >= 3) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val mag = sqrt(x * x + y * y + z * z)
                rawUt = mag
                val relative = abs(mag - (baselineUt ?: 0f))
                if (relative > peakUt) peakUt = relative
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

    val displayUt = rawUt?.let { raw -> abs(raw - (baselineUt ?: 0f)) } ?: 0f
    val latestDisplayUt by rememberUpdatedState(displayUt)

    val stopBeep: () -> Unit = {
        beepJob?.cancel()
        beepJob = null
    }

    LaunchedEffect(beepEnabled, isUnsupported) {
        stopBeep()
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (beepEnabled && !isUnsupported && !callBusy) {
            beepJob = scope.launch {
                runMagnetPulseLoop(
                    audioManager = audioManager,
                    getFieldUt = { latestDisplayUt },
                    onStopRequested = { beepEnabled = false }
                )
            }
        } else if (callBusy && beepEnabled) {
            beepEnabled = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopBeep()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopBeep()
        }
    }

    val accent = colors.hardwareHue
    val reportText = remember(displayUt, baselineUt, peakUt, rawUt) {
        buildString {
            appendLine("Rubidium · Magnet Detector")
            if (rawUt == null) {
                appendLine("Field strength: no sample yet")
            } else {
                appendLine(
                    String.format(
                        Locale.US, "Field strength: %.1f µT (Baseline %s)",
                        displayUt,
                        baselineUt?.let { String.format(Locale.US, "%.1f µT", it) } ?: "none"
                    )
                )
                appendLine(String.format(Locale.US, "Peak: %.1f µT", peakUt))
            }
        }
    }

    SensorToolScaffold(
        title = "Magnet Detector",
        overline = "Utility · Magnetometer",
        plateHue = accent,
        isUnsupported = isUnsupported,
        isLoading = showLoading,
        unsupportedSensorName = "Magnetometer sensor",
        unsupportedExplanation = "This device does not include a 3-axis magnetometer.",
        loadingLabel = "Sampling magnetometer…",
        onBack = {
            stopBeep()
            onBack()
        },
        titleTestTag = "magnet_title",
        backTestTag = "magnet_back_btn",
        unsupportedTestTag = "magnet_unsupported_panel",
        loadingTestTag = "magnet_loading_panel",
        modifier = modifier.testTag("magnet_screen")
    ) {
        item(key = "magnet_hero") {
            Panel(
                hue = accent,
                testTag = "magnet_hero_panel"
            ) {
                val fg = LocalContentColor.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LabPill(
                        text = if (baselineUt != null) "Zeroed" else "Absolute",
                        hue = colors.ink,
                        testTag = "magnet_mode_pill"
                    )
                    ShapeTile(
                        icon = Icons.Rounded.CompassCalibration,
                        shape = RubidiumShape.PENTAGON,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = "Magnet detector"
                    )
                }
                Spacer(Modifier.height(spacing.gap))
                Numeral(
                    value = displayUt,
                    unit = "µT",
                    decimals = 1,
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("magnet_ut_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (rawUt == null) {
                        "Waiting for sensor…"
                    } else {
                        String.format(
                            Locale.US,
                            "Peak %.1f µT · Earth ambient ~25–65 µT",
                            peakUt.coerceAtLeast(displayUt)
                        )
                    },
                    style = typography.label,
                    color = colors.mutedOn(accent, fg)
                )
                Spacer(Modifier.height(spacing.md))
                SegBar(
                    // W4.6 — bar scale 0–200 µT (was /250).
                    progress = (displayUt / 200f).coerceIn(0f, 1f),
                    hue = colors.ink,
                    trackColor = colors.surface.copy(alpha = 0.45f),
                    modifier = Modifier.testTag("magnet_strength_bar")
                )
            }
        }

        item(key = "magnet_controls") {
            Panel(testTag = "magnet_controls_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Zero baseline",
                        testTag = "magnet_zero_btn",
                        variant = InkButtonVariant.INK,
                        // W4.6 — disabled until the first real sample.
                        enabled = rawUt != null,
                        onClick = {
                            triggerHaptic(false)
                            baselineUt = rawUt
                            peakUt = 0f
                            onShowSnackbar(String.format(Locale.US, "Zeroed at %.1f µT", rawUt ?: 0f))
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (baselineUt != null) {
                        InkButton(
                            text = "Reset",
                            testTag = "magnet_reset_zero_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = {
                                triggerHaptic(false)
                                baselineUt = null
                                // W4.6 — peak restarts at 0, not at the
                                // current raw value.
                                peakUt = 0f
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(spacing.gap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Proximity beep",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Starts at low volume and scales pitch with magnetic strength. Stops on pause or calls.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    InkSwitch(
                        checked = beepEnabled,
                        onCheckedChange = {
                            triggerHaptic(false)
                            beepEnabled = it
                        },
                        testTag = "magnet_beep_switch",
                        onColor = accent,
                        contentDescription = "Toggle magnet proximity beep"
                    )
                }
            }
        }

        item(key = "magnet_export") {
            UtilityExportFooter(
                toolTitle = "Magnet Detector",
                reportText = reportText,
                onShowSnackbar = onShowSnackbar,
                testTag = "magnet_export_bar"
            )
        }
    }
}

private suspend fun runMagnetPulseLoop(
    audioManager: AudioManager?,
    getFieldUt: () -> Float,
    onStopRequested: () -> Unit
) = withContext(Dispatchers.IO) {
    val sampleRate = 22_050
    val minBuf = runCatching {
        AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
    }.getOrDefault(0).coerceAtLeast(1024)

    val track = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { if (it.state == AudioTrack.STATE_INITIALIZED) it.play() }
    }.getOrNull()

    val chunk = ShortArray(1024)
    var phase = 0.0
    try {
        while (isActive) {
            val mode = audioManager?.mode
            if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_RINGTONE) {
                withContext(Dispatchers.Main) { onStopRequested() }
                break
            }
            val strength = getFieldUt().coerceIn(0f, 300f)
            val norm = (strength / 250f).coerceIn(0f, 1f)
            val freqHz = 360.0 + norm * 740.0
            // Starts at very low volume (6%) and stays modest (max 15%)
            val gain = 0.06f + norm * 0.09f
            for (i in chunk.indices) {
                phase += 2.0 * PI * freqHz / sampleRate
                if (phase > 2.0 * PI) phase -= 2.0 * PI
                chunk[i] = (sin(phase) * gain * Short.MAX_VALUE)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
                runCatching { track.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING) }
            }
            val pauseMs = (320L - (norm * 240f).toLong()).coerceAtLeast(80L)
            delay(pauseMs)
        }
    } finally {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
    }
}
