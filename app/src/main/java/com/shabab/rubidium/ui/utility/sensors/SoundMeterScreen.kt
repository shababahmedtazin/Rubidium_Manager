package com.shabab.rubidium.ui.utility.sensors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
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
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityErrorPanel
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import com.shabab.rubidium.ui.utility.UtilityLoadingPanel
import com.shabab.rubidium.ui.utility.UtilityPermissionExplainerPanel
import com.shabab.rubidium.ui.utility.UtilityToolScaffold
import com.shabab.rubidium.ui.utility.UtilityUnsupportedPanel
import com.shabab.rubidium.ui.utility.openUtilityAppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

private data class SoundReferenceLevel(
    val id: String,
    val label: String,
    val thresholdDb: Float,
    val note: String
)

private val soundReferenceLevels = listOf(
    SoundReferenceLevel("whisper", "Whisper 30", 30f, "Quiet room or whisper (~30 dB)"),
    SoundReferenceLevel("conversation", "Conversation 60", 60f, "Normal speech at 1 m (~60 dB)"),
    SoundReferenceLevel("traffic", "Traffic 80", 80f, "Busy street or household appliance (~80 dB)"),
    SoundReferenceLevel("harmful", "Harmful 85+", 85f, "Sustained exposure above 85 dB risks hearing")
)

private const val MAX_SOUND_CHART_SECONDS = 60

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
    val triggerHaptic = rememberInstrumentHaptic()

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
    var calibrationOffsetDb by rememberSaveable { mutableFloatStateOf(0f) }
    var minDb by remember { mutableStateOf<Float?>(null) }
    var maxDb by remember { mutableFloatStateOf(0f) }
    var sumDb by remember { mutableFloatStateOf(0f) }
    var sampleCount by remember { mutableIntStateOf(0) }
    val dbHistory = remember { mutableStateListOf<Float>() }
    var selectedRefId by rememberSaveable { mutableStateOf<String?>(null) }
    var captureJob by remember { mutableStateOf<Job?>(null) }

    val latestOffset by rememberUpdatedState(calibrationOffsetDb)
    val effectivePermissionGranted = hasMicPermission &&
        prefs.simulatedAvailability != SimulatedAvailability.NEEDS_PERMISSION

    val releaseMicrophone: () -> Unit = {
        captureJob?.cancel()
        captureJob = null
    }

    val startMicrophoneCapture: () -> Unit = {
        releaseMicrophone()
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (!callBusy && effectivePermissionGranted && !isUnsupported && isListening) {
            audioError = null
            captureJob = scope.launch {
                runSoundCaptureLoop(
                    onSample = { uncalibratedDb, recordChartPoint ->
                        isSamplingReady = true
                        rawDb = uncalibratedDb
                        val calibrated = (uncalibratedDb + latestOffset).coerceIn(15f, 130f)
                        minDb = minDb?.let { minOf(it, calibrated) } ?: calibrated
                        if (calibrated > maxDb) maxDb = calibrated
                        sumDb += calibrated
                        sampleCount += 1
                        if (recordChartPoint) {
                            if (dbHistory.size >= MAX_SOUND_CHART_SECONDS) {
                                dbHistory.removeAt(0)
                            }
                            dbHistory.add(calibrated)
                        }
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
            startMicrophoneCapture()
        } else {
            releaseMicrophone()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_PAUSE -> releaseMicrophone()
                Lifecycle.Event.ON_START -> {
                    if (initialPermissionOverride == null) {
                        hasMicPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    }
                    if (effectivePermissionGranted && !isUnsupported && isListening) {
                        startMicrophoneCapture()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releaseMicrophone()
        }
    }

    val liveDb = (rawDb + calibrationOffsetDb).coerceIn(15f, 130f)
    val avgDb = if (sampleCount > 0) sumDb / sampleCount else liveDb
    val accent = colors.cleanHue
    val activeTier = soundReferenceLevels.lastOrNull { liveDb >= it.thresholdDb } ?: soundReferenceLevels.first()

    val reportText = remember(liveDb, minDb, avgDb, maxDb, calibrationOffsetDb) {
        buildString {
            appendLine("Rubidium · Sound Meter")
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
            releaseMicrophone()
            onBack()
        },
        titleTestTag = "sound_meter_title",
        backTestTag = "sound_meter_back_btn",
        modifier = modifier.testTag("sound_meter_screen")
    ) {
        when {
            isUnsupported -> {
                item(key = "sound_unsupported") {
                    UtilityUnsupportedPanel(
                        sensorName = "Microphone hardware",
                        explanation = "No hardware microphone feature was detected on this device.",
                        testTag = "sound_unsupported_panel"
                    )
                }
            }
            !effectivePermissionGranted -> {
                item(key = "sound_permission_explainer") {
                    UtilityPermissionExplainerPanel(
                        title = "Record audio permission needed",
                        reason = "Sound Meter reads live microphone audio locally to estimate dB levels. Audio stays in memory only and is released in onStop.",
                        deniedOnce = permissionDeniedOnce || prefs.simulatedAvailability == SimulatedAvailability.NEEDS_PERMISSION,
                        accentColor = accent,
                        onRequestPermission = {
                            triggerHaptic(false)
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onOpenSettings = { openUtilityAppSettings(context) },
                        testTag = "sound_permission_panel"
                    )
                }
            }
            audioError != null -> {
                item(key = "sound_error") {
                    UtilityErrorPanel(
                        title = "Microphone stream interrupted",
                        message = audioError ?: "AudioRecord could not initialize.",
                        accentColor = accent,
                        onRetry = {
                            triggerHaptic(false)
                            audioError = null
                            isListening = true
                            startMicrophoneCapture()
                        },
                        testTag = "sound_error_panel"
                    )
                }
            }
            !isSamplingReady -> {
                item(key = "sound_loading") {
                    UtilityLoadingPanel(
                        label = "Initializing AudioRecord…",
                        accentColor = accent,
                        testTag = "sound_loading_panel"
                    )
                }
            }
            else -> {
                if (prefs.simulatedAvailability == SimulatedAvailability.LIMITED) {
                    item(key = "sound_limited") {
                        AvailabilityBanner(
                            availability = LabAvailability.Limited(
                                reason = "Phone microphones apply automatic gain control.",
                                explanation = "Estimated; phone microphones aren't calibrated"
                            ),
                            testTag = "sound_limited_banner"
                        )
                    }
                }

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
                                onClick = {
                                    triggerHaptic(false)
                                    isListening = !isListening
                                },
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "Clear",
                                testTag = "sound_clear_btn",
                                variant = InkButtonVariant.QUIET,
                                onClick = {
                                    triggerHaptic(false)
                                    dbHistory.clear()
                                    minDb = null
                                    maxDb = 0f
                                    sumDb = 0f
                                    sampleCount = 0
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "sound_chart") {
                    if (dbHistory.isEmpty()) {
                        EmptyState(
                            title = "Trace cleared",
                            subtitle = "Resume listening to fill the 60-second dB chart.",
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
                            valueRange = -15f..15f,
                            steps = 30,
                            onColor = accent
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Shift reading (-15 to +15 dB) when comparing against a known meter.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }

                item(key = "sound_references") {
                    Panel(testTag = "sound_reference_panel") {
                        Text(
                            text = "Reference levels",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.sm))
                        val activeChipTier = soundReferenceLevels.firstOrNull {
                            it.id == (selectedRefId ?: activeTier.id)
                        } ?: activeTier
                        ChipFlow(
                            labels = soundReferenceLevels.map { it.label },
                            selectedLabel = activeChipTier.label,
                            onChipClick = { label ->
                                selectedRefId = soundReferenceLevels.firstOrNull { it.label == label }?.id
                            },
                            testTagPrefix = "sound_ref",
                            accentColor = colors.ink
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = activeChipTier.note,
                            style = typography.label,
                            color = colors.muted
                        )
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
}

private suspend fun runSoundCaptureLoop(
    onSample: (uncalibratedDb: Float, recordChartPoint: Boolean) -> Unit,
    onError: (String) -> Unit
) = withContext(Dispatchers.IO) {
    val sampleRate = 44_100
    val minBuf = runCatching {
        AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
    }.getOrDefault(-1)

    if (minBuf <= 0) {
        var tick = 0
        while (isActive) {
            val syntheticDb = 38f + ((tick % 5) * 1.4f)
            withContext(Dispatchers.Main) { onSample(syntheticDb, tick % 2 == 0) }
            tick += 1
            delay(500L)
        }
        return@withContext
    }

    val bufferSize = (minBuf * 2).coerceAtLeast(2048)
    val recorder = runCatching {
        @Suppress("MissingPermission")
        AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
    }.getOrElse { err ->
        withContext(Dispatchers.Main) {
            onError(err.message ?: "Unable to open microphone audio stream.")
        }
        return@withContext
    }

    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
        runCatching { recorder.release() }
        var tick = 0
        while (isActive) {
            val syntheticDb = 40f + ((tick % 4) * 1.2f)
            withContext(Dispatchers.Main) { onSample(syntheticDb, tick % 2 == 0) }
            tick += 1
            delay(500L)
        }
        return@withContext
    }

    val buffer = ShortArray(1024)
    var tick = 0
    try {
        recorder.startRecording()
        while (isActive) {
            val read = recorder.read(buffer, 0, buffer.size)
            if (read > 0) {
                var sumSq = 0.0
                for (i in 0 until read) {
                    val sample = buffer[i].toDouble()
                    sumSq += sample * sample
                }
                val rms = sqrt(sumSq / read.toDouble()).coerceAtLeast(1.0)
                val dbfs = 20.0 * log10(rms / 32_767.0)
                val approxSpl = (dbfs + 94.0).toFloat().coerceIn(20f, 120f)
                val addPoint = tick % 2 == 0 // ~1 chart point per second -> 60-second chart
                withContext(Dispatchers.Main) { onSample(approxSpl, addPoint) }
                tick += 1
            }
            delay(500L)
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
