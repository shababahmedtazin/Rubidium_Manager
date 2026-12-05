package com.shabab.rubidium.ui.utility

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.PlateAction
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

const val ROUTE_WATER_EJECT = "water-eject"

private const val WATER_EJECT_FREQ_HZ = 165.0
private const val WATER_EJECT_DURATION_SEC = 30
private const val WATER_EJECT_START_VOLUME = 0.20f
private const val WATER_EJECT_DEFAULT_RAMP_TARGET = 0.75f
private const val WATER_EJECT_MAX_SAFE_VOLUME = 0.90f
private const val WATER_EJECT_RAMP_DURATION_MS = 2_000L

enum class WaterEjectMode(val label: String) {
    CONTINUOUS("Continuous"),
    PULSED("Pulsed")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterEjectScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val triggerHaptic = rememberInstrumentHaptic()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.signal

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val isChargerPlugged = remember(context) {
        runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            plugged != 0
        }.getOrDefault(false)
    }

    var isPlaying by remember { mutableStateOf(false) }
    var remainingSeconds by remember { mutableIntStateOf(WATER_EJECT_DURATION_SEC) }
    var ejectMode by rememberSaveable { mutableStateOf(WaterEjectMode.CONTINUOUS) }

    // Slider starts at 20% and ramps up over 2 seconds on start (capped safely below 100%).
    var sliderVolume by rememberSaveable { mutableFloatStateOf(WATER_EJECT_START_VOLUME) }
    var manualVolumeLocked by remember { mutableStateOf(false) }
    var liveOutputVolume by remember { mutableFloatStateOf(WATER_EJECT_START_VOLUME) }

    var hasAcknowledgedWarning by rememberSaveable { mutableStateOf(false) }
    var showWarningSheet by rememberSaveable { mutableStateOf(false) }

    var playbackJob by remember { mutableStateOf<Job?>(null) }
    var focusRequest by remember { mutableStateOf<AudioFocusRequest?>(null) }

    val latestSliderVolume by rememberUpdatedState(sliderVolume)
    val latestMode by rememberUpdatedState(ejectMode)

    fun isCallBusy(): Boolean {
        val mode = audioManager?.mode
        return mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
    }

    fun releaseFocus() {
        focusRequest?.let { req ->
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }

    fun stopPlayback(reasonMessage: String? = null) {
        playbackJob?.cancel()
        playbackJob = null
        releaseFocus()
        if (isPlaying) {
            isPlaying = false
            triggerHaptic(false)
        }
        remainingSeconds = WATER_EJECT_DURATION_SEC
        if (!reasonMessage.isNullOrBlank()) {
            onShowSnackbar(reasonMessage)
        }
    }

    fun startPlaybackNow() {
        if (isCallBusy()) {
            onShowSnackbar("Cannot play during an active phone call or ringtone")
            return
        }
        playbackJob?.cancel()
        releaseFocus()

        val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
            ) {
                scope.launch(Dispatchers.Main.immediate) {
                    stopPlayback("Stopped: audio focus interrupted (call or media)")
                }
            }
        }
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = req
        runCatching { audioManager?.requestAudioFocus(req) }

        val targetOnStart = if (!manualVolumeLocked && sliderVolume <= WATER_EJECT_START_VOLUME + 0.01f) {
            WATER_EJECT_DEFAULT_RAMP_TARGET
        } else {
            sliderVolume.coerceIn(WATER_EJECT_START_VOLUME, WATER_EJECT_MAX_SAFE_VOLUME)
        }

        remainingSeconds = WATER_EJECT_DURATION_SEC
        liveOutputVolume = WATER_EJECT_START_VOLUME
        if (!manualVolumeLocked) {
            sliderVolume = WATER_EJECT_START_VOLUME
        }
        isPlaying = true
        triggerHaptic(true)

        playbackJob = scope.launch {
            val startedAtMs = System.currentTimeMillis()
            val audioCoroutine = launch {
                runWaterEjectToneLoop(
                    audioManager = audioManager,
                    getGain = {
                        val elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                        val target = if (manualVolumeLocked) {
                            latestSliderVolume.coerceIn(0.05f, WATER_EJECT_MAX_SAFE_VOLUME)
                        } else {
                            targetOnStart
                        }
                        val rampFrac = (elapsed.toFloat() / WATER_EJECT_RAMP_DURATION_MS).coerceIn(0f, 1f)
                        val startFloor = minOf(WATER_EJECT_START_VOLUME, target)
                        val ramped = startFloor + (target - startFloor) * rampFrac
                        liveOutputVolume = ramped
                        if (!manualVolumeLocked && elapsed <= WATER_EJECT_RAMP_DURATION_MS + 60L) {
                            sliderVolume = ramped
                        }
                        ramped
                    },
                    getMode = { latestMode },
                    onExternalStop = { msg ->
                        stopPlayback(msg)
                    }
                )
            }

            // 30-second countdown with automatic stop
            for (secLeft in WATER_EJECT_DURATION_SEC downTo 1) {
                if (!isActive || !isPlaying) break
                remainingSeconds = secLeft
                delay(1_000L)
                if (isCallBusy()) {
                    audioCoroutine.cancel()
                    stopPlayback("Stopped: active call detected")
                    return@launch
                }
            }
            audioCoroutine.cancel()
            if (isPlaying) {
                stopPlayback("30-second water eject cycle complete")
            }
        }
    }

    val handlePlayStopClick: () -> Unit = {
        if (isPlaying) {
            stopPlayback("Stopped 165 Hz tone")
        } else if (!hasAcknowledgedWarning) {
            showWarningSheet = true
        } else {
            startPlaybackNow()
        }
    }

    // Stop immediately on lifecycle pause, stop, or dispose
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopPlayback()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopPlayback()
        }
    }

    // Stop on Back if tone is playing or warning sheet is open
    BackHandler(enabled = isPlaying || showWarningSheet) {
        when {
            showWarningSheet -> showWarningSheet = false
            isPlaying -> stopPlayback("Stopped on Back")
        }
    }

    // Safety poll while playing to catch call state transitions quickly
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            delay(250L)
            if (isCallBusy()) {
                stopPlayback("Stopped: call or ringtone active")
                break
            }
        }
    }

    val modeOptions = remember { WaterEjectMode.entries.map { it to it.label } }
    val countdownProgress = if (isPlaying) {
        ((WATER_EJECT_DURATION_SEC - remainingSeconds).toFloat() / WATER_EJECT_DURATION_SEC).coerceIn(0f, 1f)
    } else {
        0f
    }

    InkLazyScaffold(
        title = "Water Eject",
        overline = "165 Hz acoustic speaker clearing",
        plateHue = accent,
        titleTestTag = "water_eject_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "water_eject_back_btn",
                onClick = {
                    stopPlayback()
                    onBack()
                }
            )
        },
        plateActions = listOf(
            PlateAction(
                icon = Icons.Rounded.Info,
                contentDescription = "Safety warning",
                label = "Safety warning",
                testTag = "water_eject_warning_btn",
                onClick = { showWarningSheet = true }
            )
        ),
        plateContent = {
            val fg = LocalContentColor.current
            val fgMuted = colors.mutedOn(
                background = accent,
                foreground = fg,
                preferredAlpha = if (colors.isHighContrast) 0.90f else 0.78f
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalArrangement = Arrangement.Center
            ) {
                Numeral(
                    value = remainingSeconds.toFloat(),
                    unit = "s",
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("water_eject_countdown_numeral")
                )
                LabPill(
                    text = if (isPlaying) "165 Hz active" else "165 Hz ready",
                    hue = if (isPlaying) colors.cleanHue else colors.plate,
                    testTag = "water_eject_status_pill"
                )
            }
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = if (isPlaying) {
                    "Mode: ${ejectMode.label} · Output ${(liveOutputVolume * 100f).roundToInt()}% · Auto-stop at 0s"
                } else {
                    "30-second countdown · Starts at 20% and ramps over 2s"
                },
                style = typography.label,
                color = fgMuted
            )
        },
        modifier = modifier
    ) {
        if (isChargerPlugged) {
            item(key = "water_eject_plugged_warning") {
                Panel(
                    hue = colors.well,
                    testTag = "water_eject_plugged_warning_panel"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.WarningAmber,
                            shape = RubidiumShape.PENTAGON,
                            hue = colors.danger,
                            size = sizes.shapeTileSmall,
                            contentDescription = null
                        )
                        Text(
                            text = "Charger detected: don't use Water Eject when the phone is plugged in and wet.",
                            style = typography.label,
                            color = colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Speaker orientation instructions
        item(key = "water_eject_instructions") {
            Panel(testTag = "water_eject_instructions_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.ScreenRotation,
                        shape = RubidiumShape.SUNNY,
                        hue = accent,
                        size = sizes.shapeTileSmall,
                        contentDescription = null
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Hold the phone with the speaker facing down.",
                            style = typography.panelTitle,
                            color = colors.ink,
                            modifier = Modifier.testTag("water_eject_instruction_text")
                        )
                        Text(
                            text = "Gravity helps tiny droplets shake loose from the speaker mesh while the 165 Hz wave vibrates.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }
        }

        // Big Play/Stop button + countdown progress
        item(key = "water_eject_primary_control") {
            Panel(testTag = "water_eject_control_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SignalDot(color = if (isPlaying) colors.cleanHue else accent)
                        Text(
                            text = if (isPlaying) "Ejecting moisture…" else "Acoustic 165 Hz tone",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                    }
                    Text(
                        text = "${remainingSeconds}s / ${WATER_EJECT_DURATION_SEC}s",
                        style = typography.label,
                        color = colors.muted
                    )
                }

                Spacer(Modifier.height(spacing.sm))

                LinearProgressIndicator(
                    progress = { countdownProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .testTag("water_eject_progress"),
                    color = accent,
                    trackColor = colors.well
                )

                Spacer(Modifier.height(spacing.md))

                InkButton(
                    text = if (isPlaying) "Stop" else "Play 165 Hz",
                    testTag = "water_eject_play_stop_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = if (isPlaying) colors.danger else accent,
                    icon = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    onClick = handlePlayStopClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                )
            }
        }

        // Mode Segmented (Continuous / Pulsed)
        item(key = "water_eject_mode") {
            Panel(testTag = "water_eject_mode_panel") {
                SectionHeader(
                    title = "Tone pattern",
                    actionLabel = ejectMode.label,
                    actionColor = accent
                )
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = modeOptions,
                    selected = ejectMode,
                    onSelect = { ejectMode = it },
                    testTagPrefix = "water_eject_mode"
                )
            }
        }

        // Volume Slider (starts at 20%, ramps up over 2s, capped below max)
        item(key = "water_eject_volume") {
            Panel(testTag = "water_eject_volume_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.VolumeUp,
                            shape = RubidiumShape.PILL,
                            hue = accent,
                            size = sizes.shapeTileSmall,
                            contentDescription = null
                        )
                        Column {
                            Text(
                                text = "Tone volume",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Starts at 20% and ramps over 2s · Capped at 90% (never max)",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                    Numeral(
                        text = "${(sliderVolume * 100f).roundToInt()}",
                        unit = "%",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink,
                        modifier = Modifier.testTag("water_eject_volume_numeral")
                    )
                }

                Spacer(Modifier.height(spacing.sm))

                InkSlider(
                    value = sliderVolume,
                    onValueChange = { next ->
                        manualVolumeLocked = true
                        sliderVolume = next.coerceIn(0.10f, WATER_EJECT_MAX_SAFE_VOLUME)
                    },
                    valueRange = 0.10f..WATER_EJECT_MAX_SAFE_VOLUME,
                    onColor = accent,
                    testTag = "water_eject_volume_slider"
                )
            }
        }

        // Safety checklist footer
        item(key = "water_eject_safety_footer") {
            Panel(
                hue = colors.well,
                testTag = "water_eject_safety_summary_panel"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.GraphicEq,
                        shape = RubidiumShape.COOKIE_9,
                        hue = accent,
                        size = sizes.shapeTileSmall,
                        contentDescription = null
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Stops automatically on Back, app pause, or call",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Stop immediately if the speaker crackles. Never use max volume.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }
        }
    }

    if (showWarningSheet) {
        WaterEjectWarningSheet(
            accent = accent,
            isChargerPlugged = isChargerPlugged,
            onAcknowledgeAndStart = {
                hasAcknowledgedWarning = true
                showWarningSheet = false
                startPlaybackNow()
            },
            onDismiss = { showWarningSheet = false }
        )
    }
}

@Composable
private fun WaterEjectWarningSheet(
    accent: Color,
    isChargerPlugged: Boolean,
    onAcknowledgeAndStart: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Sheet(
        onDismiss = onDismiss,
        title = "Before you run Water Eject",
        subtitle = "Please review these safety rules first",
        accentColor = accent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            WaterEjectRuleRow(
                title = "Helps move small droplets, not a guarantee",
                body = "A 165 Hz acoustic tone can help dislodge light moisture from speaker grilles, but it does not repair liquid damage or dry sealed internals.",
                hue = accent,
                sizes = sizes.shapeTileSmall
            )
            WaterEjectRuleRow(
                title = "Stop if the sound crackles",
                body = "If you hear distortion, buzzing, or crackling, tap Stop immediately and let the phone air-dry completely.",
                hue = colors.danger,
                sizes = sizes.shapeTileSmall
            )
            WaterEjectRuleRow(
                title = "Never use max volume",
                body = "Running sustained bass tones at 100% can over-drive a damp speaker diaphragm. Output starts at 20%, ramps gently over 2 seconds, and caps at 90%.",
                hue = accent,
                sizes = sizes.shapeTileSmall
            )
            WaterEjectRuleRow(
                title = "Don't use when plugged in and wet",
                body = if (isChargerPlugged) {
                    "A charger is currently connected. Unplug the cable immediately if the port or phone is wet."
                } else {
                    "Keep charging cables disconnected until moisture warnings clear and the port is completely dry."
                },
                hue = colors.danger,
                sizes = sizes.shapeTileSmall
            )
        }

        Spacer(Modifier.height(spacing.gap))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "I understand · Start 165 Hz",
                testTag = "water_eject_warning_accept_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                icon = Icons.Rounded.PlayArrow,
                onClick = onAcknowledgeAndStart,
                modifier = Modifier.fillMaxWidth()
            )
            InkButton(
                text = "Cancel",
                testTag = "water_eject_warning_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WaterEjectRuleRow(
    title: String,
    body: String,
    hue: Color,
    sizes: androidx.compose.ui.unit.Dp
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.Top
    ) {
        ShapeTile(
            icon = Icons.Rounded.WaterDrop,
            shape = RubidiumShape.PILL,
            hue = hue,
            size = sizes,
            contentDescription = null
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = title,
                style = typography.panelTitle,
                color = colors.ink
            )
            Text(
                text = body,
                style = typography.body,
                color = colors.muted
            )
        }
    }
}

private suspend fun runWaterEjectToneLoop(
    audioManager: AudioManager?,
    getGain: () -> Float,
    getMode: () -> WaterEjectMode,
    onExternalStop: (String) -> Unit
) = withContext(Dispatchers.IO) {
    val sampleRate = 44_100
    val minBuf = runCatching {
        AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
    }.getOrDefault(0).coerceAtLeast(2048)

    val track = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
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

    val chunkFrames = 1024
    val chunk = ShortArray(chunkFrames)
    var phase = 0.0
    var sampleCounter = 0L
    val pulseCycleSamples = (sampleRate * 0.50).toInt() // 500 ms cycle (350 ms on, 150 ms off)
    val pulseOnSamples = (sampleRate * 0.35).toInt()
    val pulseEdgeSamples = (sampleRate * 0.012).toInt().coerceAtLeast(1)

    try {
        while (isActive) {
            val audioMode = audioManager?.mode
            if (audioMode == AudioManager.MODE_IN_CALL ||
                audioMode == AudioManager.MODE_IN_COMMUNICATION ||
                audioMode == AudioManager.MODE_RINGTONE
            ) {
                withContext(Dispatchers.Main) {
                    onExternalStop("Stopped: call or ringtone active")
                }
                break
            }

            val baseGain = getGain().coerceIn(0.05f, WATER_EJECT_MAX_SAFE_VOLUME)
            val mode = getMode()
            val phaseIncrement = 2.0 * PI * WATER_EJECT_FREQ_HZ / sampleRate

            for (i in 0 until chunkFrames) {
                phase += phaseIncrement
                if (phase > 2.0 * PI) phase -= 2.0 * PI

                val envelope = if (mode == WaterEjectMode.CONTINUOUS) {
                    1f
                } else {
                    val posInCycle = (sampleCounter % pulseCycleSamples).toInt()
                    when {
                        posInCycle < pulseEdgeSamples ->
                            posInCycle.toFloat() / pulseEdgeSamples
                        posInCycle < pulseOnSamples - pulseEdgeSamples ->
                            1f
                        posInCycle < pulseOnSamples ->
                            (pulseOnSamples - posInCycle).toFloat() / pulseEdgeSamples
                        else -> 0f
                    }
                }

                val sampleVal = sin(phase) * baseGain * envelope * Short.MAX_VALUE
                chunk[i] = sampleVal
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                sampleCounter += 1L
            }

            if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
                runCatching { track.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING) }
            } else {
                // Keep cadence gracefully if AudioTrack is unavailable on headless/test devices
                delay((chunkFrames * 1000L) / sampleRate)
            }
        }
    } finally {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
    }
}
