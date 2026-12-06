package com.shabab.rubidium.ui.utility

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.real.audio.AWeightingFilter
import com.shabab.rubidium.data.real.audio.openRawAudioRecord
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

private data class SoundReferenceTier(
    val id: String,
    val label: String,
    val thresholdDb: Float,
    val note: String
)

private val soundReferenceTiers = listOf(
    SoundReferenceTier("whisper", "Whisper 30", 30f, "Quiet room or whisper (~30 dB)"),
    SoundReferenceTier("conversation", "Conversation 60", 60f, "Normal speech at 1 m (~60 dB)"),
    SoundReferenceTier("traffic", "Traffic 80", 80f, "Busy city street or blender (~80 dB)"),
    SoundReferenceTier("harmful", "Harmful 85+", 85f, "Sustained exposure above 85 dB risks hearing")
)

@Composable
fun SoundMeterScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    preferencesRepository: PreferencesRepository? = null,
    initialPermissionOverride: Boolean? = null,
    audioUnsupportedOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var prefs by remember { mutableStateOf(InstrumentPreferences()) }
    LaunchedEffect(preferencesRepository) {
        preferencesRepository?.preferences?.collectLatest { prefs = it }
    }

    val hasHardwareMic = remember(context) {
        runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        }.getOrDefault(true)
    }
    val isUnsupported = audioUnsupportedOverride
        ?: (!hasHardwareMic || prefs.simulatedAvailability == SimulatedAvailability.UNSUPPORTED)

    var hasMicPermission by remember(initialPermissionOverride) {
        mutableStateOf(
            initialPermissionOverride ?: (
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                )
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var isListening by remember { mutableStateOf(true) }
    var isSamplingReady by remember { mutableStateOf(!isLoadingOverride) }
    var audioError by remember { mutableStateOf<String?>(null) }
    var rawDb by remember { mutableFloatStateOf(38f) }
    // W5.6 — the offset is persisted in DataStore (InstrumentPreferences)
    // and restored on entry; the slider only edits local state, and a
    // debounced effect below writes it back.
    var calibrationOffsetDb by remember { mutableFloatStateOf(0f) }
    var offsetLoaded by remember { mutableStateOf(false) }
    // W5.6 — A-weighting biquad cascade, off by default (prompt).
    var aWeightingEnabled by rememberSaveable { mutableStateOf(false) }
    var minDb by remember { mutableStateOf<Float?>(null) }
    var maxDb by remember { mutableStateOf(0f) }
    // W5.6 — energy-mean average: sum of linear energies, not the
    // arithmetic mean of dB values (which understates loud passages).
    var sumEnergy by remember { mutableStateOf(0.0) }
    var sampleCount by remember { mutableIntStateOf(0) }
    val dbHistory = remember { mutableStateListOf<Float>() }
    var selectedRefId by rememberSaveable { mutableStateOf<String?>(null) }
    var captureJob by remember { mutableStateOf<Job?>(null) }

    // Restore the persisted offset once the prefs flow delivers it.
    LaunchedEffect(prefs.soundMeterCalibrationOffsetDb) {
        if (!offsetLoaded) {
            calibrationOffsetDb = prefs.soundMeterCalibrationOffsetDb
            offsetLoaded = true
        }
    }
    // Persist slider changes, debounced so a drag writes once, not per frame.
    LaunchedEffect(calibrationOffsetDb, offsetLoaded) {
        if (!offsetLoaded) return@LaunchedEffect
        delay(400L)
        preferencesRepository?.setSoundMeterCalibrationOffsetDb(calibrationOffsetDb)
    }

    val latestOffset by rememberUpdatedState(calibrationOffsetDb)
    val latestAWeighting by rememberUpdatedState(aWeightingEnabled)

    val effectivePermissionGranted = hasMicPermission &&
        prefs.simulatedAvailability != SimulatedAvailability.NEEDS_PERMISSION

    val stopAudioCapture: () -> Unit = {
        captureJob?.cancel()
        captureJob = null
    }

    val startAudioCapture: () -> Unit = {
        stopAudioCapture()
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (!callBusy && effectivePermissionGranted && !isUnsupported && isListening) {
            audioError = null
            captureJob = scope.launch {
                runSoundMeterLoop(
                    audioManager = audioManager,
                    aWeightingEnabled = { latestAWeighting },
                    onFrame = { uncalibratedDb ->
                        isSamplingReady = true
                        rawDb = uncalibratedDb
                        val calibrated = (uncalibratedDb + latestOffset).coerceIn(15f, 130f)
                        minDb = minDb?.let { minOf(it, calibrated) } ?: calibrated
                        if (calibrated > maxDb) maxDb = calibrated
                        // Energy-mean average (W5.6): 10*log10(mean energy).
                        sumEnergy += Math.pow(10.0, calibrated.toDouble() / 10.0)
                        sampleCount += 1
                        // 8 Hz x 60 s = 480 points for the 60-second trace.
                        if (dbHistory.size >= 480) dbHistory.removeAt(0)
                        dbHistory.add(calibrated)
                    },
                    onError = { message ->
                        isSamplingReady = true
                        audioError = message
                    }
                )
            }
        }
    }

    LaunchedEffect(effectivePermissionGranted, isUnsupported, isListening, isLoadingOverride) {
        if (isLoadingOverride) {
            isSamplingReady = false
            return@LaunchedEffect
        }
        if (effectivePermissionGranted && !isUnsupported && isListening) {
            startAudioCapture()
        } else {
            stopAudioCapture()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stopAudioCapture()
                Lifecycle.Event.ON_RESUME -> {
                    if (initialPermissionOverride == null) {
                        hasMicPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    }
                    if (effectivePermissionGranted && !isUnsupported && isListening) {
                        startAudioCapture()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopAudioCapture()
        }
    }

    val liveDb = (rawDb + calibrationOffsetDb).coerceIn(15f, 130f)
    val avgDb = if (sampleCount > 0) {
        (10.0 * log10(sumEnergy / sampleCount)).toFloat()
    } else {
        liveDb
    }
    val accent = colors.cleanHue
    val activeTier = soundReferenceTiers.lastOrNull { liveDb >= it.thresholdDb } ?: soundReferenceTiers.first()

    val reportText = remember(liveDb, minDb, avgDb, maxDb, calibrationOffsetDb) {
        buildString {
            appendLine("Rubidium · Sound Meter (Estimated)")
            appendLine("Estimated; phone microphones aren't calibrated.")
            appendLine(String.format(Locale.US, "Live: %.1f dB (Offset %+.1f dB)", liveDb, calibrationOffsetDb))
            appendLine(String.format(Locale.US, "Min %.1f dB | Avg %.1f dB | Max %.1f dB", minDb ?: liveDb, avgDb, maxDb))
        }
    }

    UtilityToolScaffold(
        title = "Sound Meter",
        overline = "Utility · AudioRecord",
        plateHue = accent,
        onBack = {
            stopAudioCapture()
            onBack()
        },
        titleTestTag = "sound_meter_title",
        backTestTag = "sound_meter_back_btn",
        modifier = modifier.testTag("sound_meter_screen")
    ) {
        if (isUnsupported) {
            item(key = "sound_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Microphone hardware",
                    explanation = "No hardware microphone feature was detected on this device.",
                    testTag = "sound_unsupported_panel"
                )
            }
        } else if (!effectivePermissionGranted) {
            item(key = "sound_permission_explainer") {
                UtilityPermissionExplainerPanel(
                    title = "Microphone access for Sound Meter",
                    reason = "Sound Meter reads live PCM audio buffers locally to estimate loudness in dB. Audio is never saved or uploaded.",
                    deniedOnce = permissionDeniedOnce || prefs.simulatedAvailability == SimulatedAvailability.NEEDS_PERMISSION,
                    accentColor = accent,
                    onRequestPermission = {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onOpenSettings = { openUtilityAppSettings(context) },
                    testTag = "sound_permission_panel"
                )
            }
        } else if (audioError != null) {
            item(key = "sound_error") {
                UtilityErrorPanel(
                    title = "Microphone stream interrupted",
                    message = audioError ?: "AudioRecord could not initialize.",
                    accentColor = accent,
                    onRetry = {
                        audioError = null
                        isListening = true
                        startAudioCapture()
                    },
                    testTag = "sound_error_panel"
                )
            }
        } else if (!isSamplingReady) {
            item(key = "sound_loading") {
                UtilityLoadingPanel(
                    label = "Initializing AudioRecord…",
                    accentColor = accent,
                    testTag = "sound_loading_panel"
                )
            }
        } else {
            if (prefs.simulatedAvailability == SimulatedAvailability.LIMITED) {
                item(key = "sound_limited") {
                    AvailabilityBanner(
                        availability = LabAvailability.Limited(
                            reason = "Phone microphones apply AGC and frequency shaping.",
                            explanation = "Estimated; phone microphones aren't calibrated to a Class-1 SPL reference."
                        ),
                        testTag = "sound_limited_banner"
                    )
                }
            }

            // Live dB Hero Panel (only 1 hue panel)
            item(key = "sound_hero") {
                Panel(
                    hue = accent,
                    testTag = "sound_hero_panel"
                ) {
                    val fg = LocalContentColor.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LabPill(
                            text = activeTier.label,
                            hue = colors.ink,
                            testTag = "sound_tier_pill"
                        )
                        ShapeTile(
                            icon = Icons.Rounded.GraphicEq,
                            shape = RubidiumShape.SOFT_BURST,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Sound meter"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    Numeral(
                        value = liveDb,
                        unit = "dB",
                        decimals = 1,
                        size = NumeralSize.DISPLAY_72,
                        color = fg,
                        modifier = Modifier.testTag("sound_live_db")
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Estimated; phone microphones aren't calibrated",
                        style = typography.label,
                        color = colors.mutedOn(accent, fg),
                        modifier = Modifier.testTag("sound_disclaimer_label")
                    )
                    Spacer(Modifier.height(spacing.md))
                    SegBar(
                        progress = ((liveDb - 20f) / 90f).coerceIn(0f, 1f),
                        hue = colors.ink,
                        trackColor = colors.surface.copy(alpha = 0.45f)
                    )
                }
            }

            // Min / Avg / Max + Pause/Resume + Reset
            item(key = "sound_stats_controls") {
                Panel(testTag = "sound_stats_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(text = "Min", style = typography.label, color = colors.muted)
                            Numeral(
                                value = minDb ?: liveDb,
                                unit = "dB",
                                decimals = 1,
                                size = NumeralSize.PANEL_16,
                                color = colors.ink,
                                modifier = Modifier.testTag("sound_min_db")
                            )
                        }
                        Column {
                            Text(text = "Avg", style = typography.label, color = colors.muted)
                            Numeral(
                                value = avgDb,
                                unit = "dB",
                                decimals = 1,
                                size = NumeralSize.PANEL_16,
                                color = colors.ink,
                                modifier = Modifier.testTag("sound_avg_db")
                            )
                        }
                        Column {
                            Text(text = "Max", style = typography.label, color = colors.muted)
                            Numeral(
                                value = maxDb.coerceAtLeast(liveDb),
                                unit = "dB",
                                decimals = 1,
                                size = NumeralSize.PANEL_16,
                                color = colors.ink,
                                modifier = Modifier.testTag("sound_max_db")
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = if (isListening) "Pause" else "Resume",
                            testTag = "sound_toggle_btn",
                            variant = if (isListening) InkButtonVariant.QUIET else InkButtonVariant.INK,
                            icon = if (isListening) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            onClick = { isListening = !isListening },
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "Clear trace",
                            testTag = "sound_clear_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = {
                                dbHistory.clear()
                                minDb = null
                                maxDb = 0f
                                sumEnergy = 0.0
                                sampleCount = 0
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 60s LineChart or EmptyState if cleared while paused
            item(key = "sound_chart") {
                if (dbHistory.isEmpty()) {
                    EmptyState(
                        title = "Trace cleared",
                        subtitle = "Resume listening to populate the 60-second dB trace.",
                        accentColor = accent,
                        actionLabel = "Start listening",
                        actionTestTag = "sound_empty_start_btn",
                        onAction = { isListening = true }
                    )
                } else {
                    Panel(testTag = "sound_chart_panel") {
                        Text(
                            text = "60-second level trace",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.md))
                        LineChart(
                            values = if (dbHistory.size >= 2) dbHistory.toList() else listOf(liveDb, liveDb),
                            lineColor = colors.ink,
                            dotColor = accent,
                            modifier = Modifier.testTag("sound_line_chart")
                        )
                    }
                }
            }

            // Calibration offset Slider
            item(key = "sound_calibration") {
                Panel(testTag = "sound_calibration_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Calibration offset",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Numeral(
                            text = String.format(Locale.US, "%+.0f dB", calibrationOffsetDb),
                            size = NumeralSize.PANEL_16,
                            color = colors.ink,
                            modifier = Modifier.testTag("sound_offset_value")
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    InkSlider(
                        value = calibrationOffsetDb,
                        onValueChange = { calibrationOffsetDb = it },
                        testTag = "sound_offset_slider",
                        valueRange = -20f..20f,
                        steps = 40,
                        onColor = accent
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Adjust against a reference SPL meter if available (-20 to +20 dB). Saved on this device.",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "A-weighting",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Human-hearing curve (dBA). Off by default; low frequencies read lower when on.",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        InkSwitch(
                            checked = aWeightingEnabled,
                            onCheckedChange = { enabled ->
                                aWeightingEnabled = enabled
                                // A new filter state starts on the next frame;
                                // restart capture so no stale unweighted tail
                                // leaks into the weighted stream.
                                if (isListening) startAudioCapture()
                            },
                            testTag = "sound_a_weighting_switch"
                        )
                    }
                }
            }

            // Reference Chips
            item(key = "sound_references") {
                Panel(testTag = "sound_reference_panel") {
                    Text(
                        text = "Loudness reference",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    val activeChipTier = soundReferenceTiers.firstOrNull { it.id == (selectedRefId ?: activeTier.id) } ?: activeTier
                    ChipFlow(
                        labels = soundReferenceTiers.map { it.label },
                        selectedLabel = activeChipTier.label,
                        onChipClick = { label ->
                            selectedRefId = soundReferenceTiers.firstOrNull { it.label == label }?.id
                        },
                        testTagPrefix = "sound_ref",
                        accentColor = colors.ink
                    )
                    val shownTier = soundReferenceTiers.firstOrNull { it.id == (selectedRefId ?: activeTier.id) }
                    if (shownTier != null) {
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = shownTier.note,
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }

            item(key = "sound_export") {
                UtilityExportFooter(
                    toolTitle = "Sound Meter",
                    reportText = reportText,
                    onShowSnackbar = onShowSnackbar,
                    testTag = "sound_export_bar"
                )
            }
        }
    }
}

/**
 * W5.6 — 48 kHz, least-processed source (UNPROCESSED when supported,
 * else MIC with AGC/NS/AEC disabled), 125 ms windows at 8 Hz, displayed
 * dB = dBFS + 90 (+ calibration offset applied by the caller). Optional
 * A-weighting biquad cascade (off by default). There is deliberately NO
 * synthetic-dB fallback: if the microphone cannot be opened, the caller
 * gets an error state instead of invented numbers.
 */
private suspend fun runSoundMeterLoop(
    audioManager: AudioManager?,
    aWeightingEnabled: () -> Boolean,
    onFrame: (Float) -> Unit,
    onError: (String) -> Unit
) = withContext(Dispatchers.IO) {
    val sampleRate = 48_000
    // One 125 ms window = 6000 samples at 48 kHz -> one frame per window.
    val windowSamples = sampleRate / 8
    val minBuf = runCatching {
        AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
    }.getOrDefault(-1)

    if (minBuf <= 0) {
        withContext(Dispatchers.Main) {
            onError("Microphone unavailable: this device reports no usable audio input buffer.")
        }
        return@withContext
    }

    val recorder = openRawAudioRecord(
        audioManager = audioManager,
        sampleRate = sampleRate,
        bufferSizeBytes = (minBuf * 2).coerceAtLeast(windowSamples * 2)
    )
    if (recorder == null) {
        withContext(Dispatchers.Main) {
            onError("Could not open the microphone (UNPROCESSED/MIC). Check the permission and try again.")
        }
        return@withContext
    }

    val aWeighting = AWeightingFilter(sampleRate)
    val window = ShortArray(windowSamples)
    val readBuf = ShortArray(2048)
    var filled = 0
    try {
        recorder.startRecording()
        while (isActive) {
            val read = recorder.read(readBuf, 0, readBuf.size)
            if (read < 0) {
                // ERROR_INVALID_OPERATION / ERROR_BAD_VALUE / ERROR_DEAD_OBJECT
                withContext(Dispatchers.Main) {
                    onError("Microphone stream interrupted (read error $read).")
                }
                return@withContext
            }
            if (read == 0) {
                delay(10L)
                continue
            }
            var offset = 0
            while (offset < read && filled < windowSamples) {
                val take = minOf(read - offset, windowSamples - filled)
                readBuf.copyInto(window, filled, offset, offset + take)
                filled += take
                offset += take
            }
            if (filled < windowSamples) continue
            filled = 0
            // One 125 ms frame.
            val useAWeighting = aWeightingEnabled()
            var sumSq = 0.0
            for (i in 0 until windowSamples) {
                val v = if (useAWeighting) {
                    aWeighting.process(window[i].toFloat() / Short.MAX_VALUE).toDouble()
                } else {
                    window[i].toDouble() / Short.MAX_VALUE
                }
                sumSq += v * v
            }
            val rms = sqrt(sumSq / windowSamples).coerceAtLeast(1e-5)
            val dbfs = 20.0 * log10(rms)
            // Prompt anchor: displayed dB = dBFS + 90 (offset added by caller).
            val approxSpl = (dbfs + 90.0).toFloat().coerceIn(20f, 120f)
            withContext(Dispatchers.Main) { onFrame(approxSpl) }
        }
    } catch (t: Throwable) {
        withContext(Dispatchers.Main) {
            onError(t.message ?: "Audio capture stopped unexpectedly.")
        }
    } finally {
        runCatching {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                recorder.stop()
            }
        }
        runCatching { recorder.release() }
    }
}
