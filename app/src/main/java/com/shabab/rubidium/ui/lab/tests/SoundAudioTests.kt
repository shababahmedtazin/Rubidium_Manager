package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val AUDIO_SAMPLE_RATE = 44_100
internal const val AUDIO_TEST_SAMPLE_RATE = AUDIO_SAMPLE_RATE
private const val SPEAKER_RAMP_MS = 1_500f
private const val MIC_RECORD_MAX_SECONDS = 5
internal const val AUDIO_MIC_PASS_PEAK_DB = -50.0f
internal const val AUDIO_MIC_AUDIBLE_FLOOR_DB = -45.0f
private const val MIC_PASS_PEAK_THRESHOLD_DB = AUDIO_MIC_PASS_PEAK_DB
private const val MIC_AUDIBLE_FLOOR_DB = AUDIO_MIC_AUDIBLE_FLOOR_DB

enum class SpeakerRouteMode(val label: String) {
    STEREO("Stereo"),
    LEFT("Left"),
    RIGHT("Right"),
    EARPIECE("Earpiece")
}

enum class SpeakerSignalKind(val label: String, val detail: String) {
    TONE_1KHZ("1 kHz tone", "Pure 1,000 Hz sine reference"),
    SWEEP("Sweep", "100 Hz to 10 kHz logarithmic sweep"),
    PINK_NOISE("Pink noise", "Balanced -3 dB/octave full-spectrum noise")
}

private class PinkNoiseGenerator(private val random: Random = Random(1337)) {
    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var b3 = 0.0
    private var b4 = 0.0
    private var b5 = 0.0
    private var b6 = 0.0

    fun nextSample(): Float {
        val white = random.nextDouble() * 2.0 - 1.0
        b0 = 0.99886 * b0 + white * 0.0555179
        b1 = 0.99332 * b1 + white * 0.0750759
        b2 = 0.96900 * b2 + white * 0.1538520
        b3 = 0.86650 * b3 + white * 0.3104856
        b4 = 0.55000 * b4 + white * 0.5329522
        b5 = -0.7616 * b5 - white * 0.0168980
        val out = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362
        b6 = white * 0.115926
        return (out * 0.11).coerceIn(-1.0, 1.0).toFloat()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.SpeakerTest() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var routeMode by remember { mutableStateOf(SpeakerRouteMode.STEREO) }
    var signalKind by remember { mutableStateOf(SpeakerSignalKind.TONE_1KHZ) }
    // Safety rule: volume starts at 20%
    var targetVolume by remember { mutableFloatStateOf(0.20f) }
    var isPlaying by remember { mutableStateOf(false) }
    var rampProgress by remember { mutableFloatStateOf(0f) }
    var hasPlayedAudio by remember { mutableStateOf(false) }
    val testedModes = remember { mutableStateListOf<SpeakerRouteMode>() }
    var playbackJob by remember { mutableStateOf<Job?>(null) }
    var callBlockedNotice by remember { mutableStateOf(false) }
    // W5.5 — media volume 0 means the test tone would be silent and the
    // speaker would wrongly Fail. Checked on entry, on resume, and at
    // every Play tap; Play is blocked until the user raises it.
    var musicVolumeZero by remember { mutableStateOf(false) }

    // Declared before checkMusicVolume: the local function reads it.
    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    fun checkMusicVolume() {
        musicVolumeZero = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
    }

    LaunchedEffect(Unit) { checkMusicVolume() }

    val latestRoute by rememberUpdatedState(routeMode)
    val latestSignal by rememberUpdatedState(signalKind)
    val latestVolume by rememberUpdatedState(targetVolume)

    val stopPlayback: () -> Unit = {
        playbackJob?.cancel()
        playbackJob = null
        isPlaying = false
        rampProgress = 0f
    }

    // Stop on lifecycle pause/stop (app switch, screen lock, incoming call interruption)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopPlayback()
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                checkMusicVolume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopPlayback()
        }
    }

    val startPlayback: () -> Unit = {
        stopPlayback()
        // Refuse audio if an active voice/ringtone call is underway
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        // W5.5 — re-check at tap time: a silent tone would wrongly Fail
        // the speaker, so refuse to start while media volume is 0.
        checkMusicVolume()
        if (musicVolumeZero) {
            callBlockedNotice = false
        } else if (callBusy) {
            callBlockedNotice = true
        } else {
            callBlockedNotice = false
            isPlaying = true
            hasPlayedAudio = true
            if (latestRoute !in testedModes) {
                testedModes.add(latestRoute)
            }
            playbackJob = scope.launch {
                runSpeakerAudioLoop(
                    audioManager = audioManager,
                    getRoute = { latestRoute },
                    getSignal = { latestSignal },
                    getVolume = { latestVolume },
                    onRampUpdate = { ramp -> rampProgress = ramp },
                    onExternalStop = {
                        isPlaying = false
                        rampProgress = 0f
                        val busy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
                            audioManager?.mode == AudioManager.MODE_RINGTONE
                        if (busy) {
                            callBlockedNotice = true
                        }
                    }
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("speaker_test_root"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        // 1. Volume warning first
        item(key = "speaker_warning") {
            Panel(
                hue = colors.well,
                testTag = "speaker_volume_warning"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    SignalDot(color = colors.hardwareHue)
                    Text(
                        text = "Volume warning · Starts at 20%",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Audio begins at 20% and ramps up smoothly over 1.5 seconds. Keep the bottom loudspeaker away from your ear, and stops automatically on pause, Back, or phone calls.",
                    style = typography.body,
                    color = colors.muted
                )
                if (callBlockedNotice) {
                    Spacer(Modifier.height(spacing.sm))
                    LabPill(
                        text = "Paused — phone call active",
                        hue = colors.warn,
                        testTag = "speaker_call_blocked_notice"
                    )
                }
                // W5.5 — media volume 0: the tone would be silent.
                if (musicVolumeZero) {
                    Spacer(Modifier.height(spacing.sm))
                    LabPill(
                        text = "Raise your volume — media volume is 0",
                        hue = colors.warn,
                        testTag = "speaker_volume_zero_pill"
                    )
                    Spacer(Modifier.height(spacing.sm))
                    InkButton(
                        text = "Raise volume",
                        testTag = "speaker_raise_volume_btn",
                        variant = InkButtonVariant.QUIET,
                        onClick = {
                            triggerHaptic(false)
                            runCatching {
                                audioManager?.adjustStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    AudioManager.ADJUST_RAISE,
                                    AudioManager.FLAG_SHOW_UI
                                )
                            }
                            checkMusicVolume()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 2. Flat speaker illustration highlighting the active side
        item(key = "speaker_illustration") {
            Panel(testTag = "speaker_illustration_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Output stage",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    LabPill(
                        text = if (isPlaying) "${routeMode.label} active" else "${routeMode.label} ready",
                        hue = if (isPlaying) colors.hardwareHue else colors.well,
                        testTag = "speaker_active_route_pill"
                    )
                }
                Spacer(Modifier.height(spacing.md))
                SpeakerDiagram(
                    routeMode = routeMode,
                    isPlaying = isPlaying,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(sizes.speakerArtHeight)
                        .testTag("speaker_illustration")
                )
            }
        }

        // 3. Output toggle buttons: Stereo / Left / Right + Earpiece
        item(key = "speaker_channels") {
            Panel(testTag = "speaker_channels_panel") {
                Text(
                    text = "Channel & output routing",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    listOf(
                        SpeakerRouteMode.STEREO,
                        SpeakerRouteMode.LEFT,
                        SpeakerRouteMode.RIGHT
                    ).forEach { mode ->
                        val active = routeMode == mode
                        InkButton(
                            text = mode.label,
                            testTag = "speaker_mode_${mode.name.lowercase()}",
                            variant = if (active) InkButtonVariant.INK else InkButtonVariant.QUIET,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                routeMode = mode
                                if (mode !in testedModes && isPlaying) {
                                    testedModes.add(mode)
                                }
                            }
                        )
                    }
                    val earpieceActive = routeMode == SpeakerRouteMode.EARPIECE
                    InkButton(
                        text = SpeakerRouteMode.EARPIECE.label,
                        testTag = "speaker_mode_earpiece",
                        variant = if (earpieceActive) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                        hue = if (earpieceActive) colors.hardwareHue else null,
                        icon = Icons.Rounded.Hearing,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            routeMode = SpeakerRouteMode.EARPIECE
                            if (SpeakerRouteMode.EARPIECE !in testedModes && isPlaying) {
                                testedModes.add(SpeakerRouteMode.EARPIECE)
                            }
                        }
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = when (routeMode) {
                        SpeakerRouteMode.STEREO -> "Both left and right loudspeaker channels receive the test buffer."
                        SpeakerRouteMode.LEFT -> "Stereo buffer feeds the left channel only (right channel silent)."
                        SpeakerRouteMode.RIGHT -> "Stereo buffer feeds the right channel only (left channel silent)."
                        SpeakerRouteMode.EARPIECE -> "Routes mono communication audio to the top call earpiece."
                    },
                    style = typography.label,
                    color = colors.muted
                )
            }
        }

        // 4. Signal Segmented + Volume Slider + Big Play/Stop Button
        item(key = "speaker_controls") {
            Panel(testTag = "speaker_controls_panel") {
                Text(
                    text = "Signal",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = SpeakerSignalKind.entries.map { it to it.label },
                    selected = signalKind,
                    onSelect = { signalKind = it },
                    testTagPrefix = "speaker_signal"
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = signalKind.detail,
                    style = typography.label,
                    color = colors.muted
                )

                Spacer(Modifier.height(spacing.gap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Gain level",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Numeral(
                        text = "${(targetVolume * 100f).roundToInt()}%",
                        size = NumeralSize.PANEL_16,
                        color = colors.ink,
                        modifier = Modifier.testTag("speaker_volume_pct")
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                InkSlider(
                    value = targetVolume,
                    // W5.5 — gain caps at 80%: full-scale test tones at
                    // 100% risk clipping the small loudspeaker and the
                    // user's hearing; 80% is the prompt's safety cap.
                    onValueChange = { targetVolume = it.coerceIn(0.05f, 0.8f) },
                    testTag = "speaker_volume_slider",
                    valueRange = 0.05f..0.8f,
                    onColor = colors.hardwareHue
                )
                if (isPlaying && rampProgress < 0.99f) {
                    Spacer(Modifier.height(spacing.xs))
                    SegBar(
                        progress = rampProgress,
                        hue = colors.hardwareHue
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Ramping safely to ${(targetVolume * 100f).roundToInt()}%…",
                        style = typography.label,
                        color = colors.muted
                    )
                }

                Spacer(Modifier.height(spacing.gap))
                InkButton(
                    text = if (isPlaying) "Stop audio" else "Play test tone",
                    testTag = "speaker_play_stop_btn",
                    variant = if (isPlaying) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                    hue = if (isPlaying) null else colors.hardwareHue,
                    icon = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    // W5.5 — blocked while media volume is 0 (silent tone
                    // would wrongly Fail the speaker); Stop stays enabled.
                    enabled = isPlaying || !musicVolumeZero,
                    onClick = {
                        triggerHaptic(false)
                        if (isPlaying) stopPlayback() else startPlayback()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 5. Question after listening -> mapped to Pass / Fail
        item(key = "speaker_question") {
            Panel(testTag = "speaker_question_panel") {
                Text(
                    text = "Did you hear it clearly, without crackling?",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (hasPlayedAudio) {
                        "Checked: ${testedModes.joinToString(", ") { it.label }.ifEmpty { routeMode.label }}"
                    } else {
                        "Play the tone across Stereo, Left, Right, or Earpiece, then confirm below."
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
                        text = "No, crackling",
                        testTag = "speaker_answer_no_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = colors.danger,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            stopPlayback()
                            completeTest(
                                status = TestStatus.FAIL,
                                note = "Audio issue on ${routeMode.label}",
                                measuredValues = mapOf(
                                    "route" to routeMode.label,
                                    "signal" to signalKind.label
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Yes, clear",
                        testTag = "speaker_answer_yes_btn",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            stopPlayback()
                            completeTest(
                                status = TestStatus.PASS,
                                note = "Clear playback (${testedModes.joinToString("+") { it.label }.ifEmpty { routeMode.label }})",
                                measuredValues = mapOf(
                                    "routesChecked" to testedModes.joinToString(",") { it.label }.ifEmpty { routeMode.label },
                                    "signal" to signalKind.label,
                                    "gainPct" to "${(targetVolume * 100f).roundToInt()}%"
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

@Composable
internal fun SpeakerDiagram(
    routeMode: SpeakerRouteMode,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii

    val activeColor = colors.hardwareHue
    val idleColor = colors.muted.copy(alpha = 0.35f)
    val leftActive = routeMode == SpeakerRouteMode.STEREO || routeMode == SpeakerRouteMode.LEFT
    val rightActive = routeMode == SpeakerRouteMode.STEREO || routeMode == SpeakerRouteMode.RIGHT
    val earpieceActive = routeMode == SpeakerRouteMode.EARPIECE

    Canvas(modifier = modifier) {
        val strokePx = sizes.gridLineStroke.toPx()
        val phoneW = (size.width * 0.44f).coerceAtLeast(sizes.sensorVisualSize.toPx() * 0.65f)
        val phoneH = size.height * 0.88f
        val phoneLeft = (size.width - phoneW) / 2f
        val phoneTop = (size.height - phoneH) / 2f
        val cornerPx = radii.inner.toPx()

        // Device outline
        drawRoundRect(
            color = colors.well,
            topLeft = Offset(phoneLeft, phoneTop),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(cornerPx, cornerPx)
        )
        drawRoundRect(
            color = colors.ink,
            topLeft = Offset(phoneLeft, phoneTop),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )

        // Top earpiece grille
        val earW = phoneW * 0.36f
        val earH = strokePx * 2.5f
        val earLeft = size.width / 2f - earW / 2f
        val earTop = phoneTop + phoneH * 0.11f
        drawRoundRect(
            color = if (earpieceActive) activeColor else idleColor,
            topLeft = Offset(earLeft, earTop),
            size = Size(earW, earH),
            cornerRadius = CornerRadius(earH / 2f, earH / 2f)
        )

        // Bottom Left & Right speaker grilles
        val spkW = phoneW * 0.24f
        val spkH = strokePx * 3f
        val spkTop = phoneTop + phoneH * 0.83f
        val leftSpkX = phoneLeft + phoneW * 0.14f
        val rightSpkX = phoneLeft + phoneW * 0.86f - spkW

        drawRoundRect(
            color = if (leftActive) activeColor else idleColor,
            topLeft = Offset(leftSpkX, spkTop),
            size = Size(spkW, spkH),
            cornerRadius = CornerRadius(spkH / 2f, spkH / 2f)
        )
        drawRoundRect(
            color = if (rightActive) activeColor else idleColor,
            topLeft = Offset(rightSpkX, spkTop),
            size = Size(spkW, spkH),
            cornerRadius = CornerRadius(spkH / 2f, spkH / 2f)
        )

        // Flat wave arcs pointing toward active output
        val waveAlpha = if (isPlaying) 1f else 0.45f
        val waveColor = activeColor.copy(alpha = waveAlpha)
        if (leftActive) {
            for (ring in 1..2) {
                val r = (sizes.minTouchTarget * 0.35f * ring).toPx()
                drawArc(
                    color = waveColor,
                    startAngle = 125f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(phoneLeft - r, phoneTop + phoneH * 0.65f - r / 2f),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        if (rightActive) {
            for (ring in 1..2) {
                val r = (sizes.minTouchTarget * 0.35f * ring).toPx()
                drawArc(
                    color = waveColor,
                    startAngle = -55f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(phoneLeft + phoneW - r, phoneTop + phoneH * 0.65f - r / 2f),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        if (earpieceActive) {
            for (ring in 1..2) {
                val r = (sizes.minTouchTarget * 0.35f * ring).toPx()
                drawArc(
                    color = waveColor,
                    startAngle = -140f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(size.width / 2f - r, phoneTop - r * 0.55f),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
    }
}

internal suspend fun runSpeakerAudioLoop(
    audioManager: AudioManager?,
    getRoute: () -> SpeakerRouteMode,
    getSignal: () -> SpeakerSignalKind,
    getVolume: () -> Float,
    getPreferredOutputDevice: () -> AudioDeviceInfo? = { null },
    onRampUpdate: (Float) -> Unit,
    onExternalStop: () -> Unit
) = withContext(Dispatchers.IO) {
    var focusLost = false
    var prevAudioMode: Int? = null
    val focusRequest = if (audioManager != null) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    focusLost = true
                }
            }
            .build()
    } else null

    val earpieceDevice: AudioDeviceInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        audioManager?.availableCommunicationDevices
            ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
    } else {
        audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
    }

    var activeRoute = getRoute()
    var activePreferredId = getPreferredOutputDevice()?.id
    var track: AudioTrack? = null

    fun createTrackForRoute(route: SpeakerRouteMode, preferredOut: AudioDeviceInfo?): AudioTrack? {
        val useEarpiece = route == SpeakerRouteMode.EARPIECE
        val usage = if (useEarpiece) {
            AudioAttributes.USAGE_VOICE_COMMUNICATION
        } else {
            AudioAttributes.USAGE_MEDIA
        }
        val contentType = if (useEarpiece) {
            AudioAttributes.CONTENT_TYPE_SPEECH
        } else {
            AudioAttributes.CONTENT_TYPE_MUSIC
        }
        if (audioManager != null && useEarpiece) {
            if (prevAudioMode == null) prevAudioMode = audioManager.mode
            runCatching { audioManager.mode = AudioManager.MODE_IN_COMMUNICATION }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && earpieceDevice != null) {
                runCatching { audioManager.setCommunicationDevice(earpieceDevice) }
            }
        } else if (audioManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { audioManager.clearCommunicationDevice() }
            }
            // Meticulous fix: reset after restoring, so the next earpiece
            // entry captures the mode fresh instead of restoring a stale
            // mode saved before an intervening call or mode change.
            prevAudioMode?.let { old -> runCatching { audioManager.mode = old } }
            prevAudioMode = null
        }

        val minBuf = AudioTrack.getMinBufferSize(
            AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        return runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(contentType)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(AUDIO_SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { created ->
                    if (useEarpiece && earpieceDevice != null) {
                        created.preferredDevice = earpieceDevice
                    } else if (!useEarpiece && preferredOut != null) {
                        created.preferredDevice = preferredOut
                    }
                    if (created.state == AudioTrack.STATE_INITIALIZED) {
                        created.play()
                    }
                }
        }.getOrNull()
    }

    try {
        if (audioManager != null && focusRequest != null) {
            runCatching { audioManager.requestAudioFocus(focusRequest) }
        }

        track = createTrackForRoute(activeRoute, getPreferredOutputDevice())
        val pink = PinkNoiseGenerator()
        val framesPerChunk = 1024
        val pcmBuffer = ShortArray(framesPerChunk * 2)
        var phase = 0.0
        var sweepSec = 0.0
        val startMs = System.currentTimeMillis()

        while (isActive && !focusLost) {
            val currentMode = audioManager?.mode
            if (currentMode == AudioManager.MODE_IN_CALL || currentMode == AudioManager.MODE_RINGTONE) {
                break
            }

            val nextRoute = getRoute()
            val nextPreferred = getPreferredOutputDevice()
            if (nextRoute != activeRoute || nextPreferred?.id != activePreferredId) {
                activeRoute = nextRoute
                activePreferredId = nextPreferred?.id
                runCatching {
                    track?.pause()
                    track?.flush()
                    track?.release()
                }
                track = createTrackForRoute(activeRoute, nextPreferred)
            }

            val elapsedMs = (System.currentTimeMillis() - startMs).toFloat()
            val ramp = (elapsedMs / SPEAKER_RAMP_MS).coerceIn(0f, 1f)
            withContext(Dispatchers.Main) { onRampUpdate(ramp) }

            // W5.5 — structural 80% cap, matching the slider: even a stale
            // or programmatic volume above 0.8 never reaches the speaker.
            val effectiveGain = getVolume().coerceIn(0f, 0.8f) * ramp
            val signal = getSignal()

            for (i in 0 until framesPerChunk) {
                val sample = when (signal) {
                    SpeakerSignalKind.TONE_1KHZ -> {
                        phase += 2.0 * PI * 1000.0 / AUDIO_SAMPLE_RATE
                        if (phase > 2.0 * PI) phase -= 2.0 * PI
                        sin(phase).toFloat()
                    }
                    SpeakerSignalKind.SWEEP -> {
                        // Logarithmic 100 Hz -> 10,000 Hz over 3 seconds
                        val freq = 100.0 * 100.0.pow((sweepSec % 3.0) / 3.0)
                        sweepSec += 1.0 / AUDIO_SAMPLE_RATE
                        phase += 2.0 * PI * freq / AUDIO_SAMPLE_RATE
                        if (phase > 2.0 * PI) phase -= 2.0 * PI
                        sin(phase).toFloat()
                    }
                    SpeakerSignalKind.PINK_NOISE -> pink.nextSample()
                }

                val scaled = (sample * effectiveGain * Short.MAX_VALUE * 0.72f)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()

                when (activeRoute) {
                    SpeakerRouteMode.STEREO,
                    SpeakerRouteMode.EARPIECE -> {
                        pcmBuffer[i * 2] = scaled
                        pcmBuffer[i * 2 + 1] = scaled
                    }
                    SpeakerRouteMode.LEFT -> {
                        pcmBuffer[i * 2] = scaled
                        pcmBuffer[i * 2 + 1] = 0
                    }
                    SpeakerRouteMode.RIGHT -> {
                        pcmBuffer[i * 2] = 0
                        pcmBuffer[i * 2 + 1] = scaled
                    }
                }
            }

            val activeTrack = track
            if (activeTrack != null && activeTrack.state == AudioTrack.STATE_INITIALIZED) {
                runCatching {
                    activeTrack.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
                }
            } else {
                // Headless / Robolectric sink fallback pacing (~23ms per 1024 frames)
                kotlinx.coroutines.delay(23L)
            }
        }
    } finally {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
        if (audioManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { audioManager.clearCommunicationDevice() }
            }
            prevAudioMode?.let { old -> runCatching { audioManager.mode = old } }
            focusRequest?.let { req -> runCatching { audioManager.abandonAudioFocusRequest(req) } }
        }
        if (focusLost) {
            withContext(Dispatchers.Main) { onExternalStop() }
        }
    }
}

private enum class MicCaptureMode {
    IDLE,
    HOLD_LIVE,
    RECORDING_5S,
    PLAYBACK
}

@Composable
fun TestLiveScope.MicrophoneTest() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    var captureMode by remember { mutableStateOf(MicCaptureMode.IDLE) }
    var currentRmsDb by remember { mutableFloatStateOf(-60f) }
    var peakDb by remember { mutableFloatStateOf(-60f) }
    var recordPeakDb by remember { mutableFloatStateOf(-60f) }
    var recordProgress by remember { mutableFloatStateOf(0f) }
    var playbackProgress by remember { mutableFloatStateOf(0f) }
    var recordedSamples by remember { mutableStateOf<ShortArray?>(null) }
    var playbackAudible by remember { mutableStateOf(false) }
    var micJob by remember { mutableStateOf<Job?>(null) }
    var callBlockedNotice by remember { mutableStateOf(false) }
    val waveformBars = remember { mutableStateListOf<Float>().apply { repeat(36) { add(0.05f) } } }

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    val stopAllAudio: () -> Unit = {
        micJob?.cancel()
        micJob = null
        captureMode = MicCaptureMode.IDLE
    }

    LaunchedEffect(recordPeakDb, playbackAudible) {
        if (recordPeakDb >= MIC_PASS_PEAK_THRESHOLD_DB && playbackAudible) {
            suggestPass(
                note = String.format(Locale.US, "Mic peak %.1f dBFS · playback verified", recordPeakDb),
                measuredValues = mapOf(
                    "peakDb" to String.format(Locale.US, "%.1f dBFS", recordPeakDb),
                    "playbackVerified" to "true"
                )
            )
        }
    }

    // Safety: stop recording/playback on ON_PAUSE or dispose, wipe RAM buffer on dispose
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopAllAudio()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopAllAudio()
            recordedSamples = null
        }
    }

    val startLiveMeter: () -> Unit = {
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (callBusy) {
            callBlockedNotice = true
        } else if (captureMode == MicCaptureMode.IDLE && hasMicPermission) {
            callBlockedNotice = false
            captureMode = MicCaptureMode.HOLD_LIVE
            micJob = scope.launch {
                runMicCaptureLoop(
                    context = context,
                    maxDurationMs = null,
                    onLevelFrame = { rms, norm ->
                        currentRmsDb = rms
                        if (rms > peakDb) peakDb = rms
                        if (waveformBars.size >= 36) waveformBars.removeAt(0)
                        waveformBars.add(norm)
                    },
                    onRecordingFinished = { _, _ ->
                        captureMode = MicCaptureMode.IDLE
                    }
                )
            }
        }
    }

    val startFiveSecondRecording: () -> Unit = {
        stopAllAudio()
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (callBusy) {
            callBlockedNotice = true
        } else {
            callBlockedNotice = false
            playbackAudible = false
            playbackProgress = 0f
            recordProgress = 0f
            recordPeakDb = -60f
            recordedSamples = null
            captureMode = MicCaptureMode.RECORDING_5S
            micJob = scope.launch {
                runMicCaptureLoop(
                    context = context,
                    maxDurationMs = MIC_RECORD_MAX_SECONDS * 1_000L,
                    onProgress = { progress -> recordProgress = progress },
                    onLevelFrame = { rms, norm ->
                        currentRmsDb = rms
                        if (rms > peakDb) peakDb = rms
                        if (rms > recordPeakDb) recordPeakDb = rms
                        if (waveformBars.size >= 36) waveformBars.removeAt(0)
                        waveformBars.add(norm)
                    },
                    onRecordingFinished = { samples, maxDb ->
                        recordedSamples = samples
                        recordPeakDb = max(recordPeakDb, maxDb)
                        captureMode = MicCaptureMode.IDLE
                        recordProgress = 1f
                    }
                )
            }
        }
    }

    val startPlayback: () -> Unit = {
        val clip = recordedSamples
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (callBusy) {
            stopAllAudio()
            callBlockedNotice = true
        } else if (clip != null && clip.isNotEmpty()) {
            stopAllAudio()
            callBlockedNotice = false
            captureMode = MicCaptureMode.PLAYBACK
            playbackProgress = 0f
            micJob = scope.launch {
                val audible = runRecordedPlayback(
                    samples = clip,
                    onProgress = { p -> playbackProgress = p }
                )
                playbackAudible = audible || recordPeakDb >= MIC_AUDIBLE_FLOOR_DB
                captureMode = MicCaptureMode.IDLE
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("mic_test_root"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasMicPermission) {
            item(key = "mic_explainer") {
                Panel(testTag = "mic_permission_explainer") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(color = colors.hardwareHue)
                        Text(
                            text = "Permission required · Microphone",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Allow microphone access to meter input and test playback",
                        style = typography.title,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Rubidium needs RECORD_AUDIO only while this screen is active to show live dBFS loudness, render the waveform strip, and record a 5-second voice check into RAM.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Privacy: nothing is written to storage or uploaded; audio buffers are wiped automatically on exit.",
                        style = typography.label,
                        color = colors.ink
                    )
                    if (permissionDeniedOnce) {
                        Spacer(Modifier.height(spacing.sm))
                        LabPill(
                            text = "Needs access · Allow in Settings or Skip",
                            hue = colors.well,
                            testTag = "mic_permission_denied_pill"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    InkButton(
                        text = "Grant microphone access",
                        testTag = "mic_grant_permission_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Mic,
                        onClick = {
                            triggerHaptic(false)
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (permissionDeniedOnce) {
                        Spacer(Modifier.height(spacing.sm))
                        InkButton(
                            text = "Open app settings",
                            testTag = "mic_open_settings_btn",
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
            // 1. Live dBFS RMS & Peak Hold + Meter
            item(key = "mic_level_meter") {
                Panel(testTag = "mic_level_meter_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live RMS level",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = String.format(Locale.US, "%.1f", currentRmsDb),
                                unit = "dBFS",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("mic_rms_db_value")
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Peak hold",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = String.format(Locale.US, "%.1f", peakDb),
                                unit = "dB",
                                size = NumeralSize.VITAL_22,
                                color = if (peakDb >= MIC_PASS_PEAK_THRESHOLD_DB) colors.cleanHue else colors.hardwareHue,
                                modifier = Modifier.testTag("mic_peak_db_value")
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.md))
                    val liveFraction = ((currentRmsDb + 60f) / 60f).coerceIn(0f, 1f)
                    val peakFraction = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)
                    SegmentedDbMeter(
                        levelFraction = liveFraction,
                        peakFraction = peakFraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.storageBarHeight)
                            .testTag("mic_level_meter_bar")
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LabPill(
                            text = when (captureMode) {
                                MicCaptureMode.HOLD_LIVE -> "Listening live"
                                MicCaptureMode.RECORDING_5S -> "Recording 5s"
                                MicCaptureMode.PLAYBACK -> "Playing clip"
                                MicCaptureMode.IDLE -> "Ready"
                            },
                            hue = if (captureMode == MicCaptureMode.IDLE) colors.well else colors.hardwareHue
                        )
                        InkButton(
                            text = "Reset peak",
                            testTag = "mic_reset_peak_btn",
                            variant = InkButtonVariant.TEXT,
                            icon = Icons.Rounded.Refresh,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                peakDb = -60f
                                currentRmsDb = -60f
                            }
                        )
                    }
                    if (callBlockedNotice) {
                        Spacer(Modifier.height(spacing.sm))
                        LabPill(
                            text = "Paused — phone call active",
                            hue = colors.warn,
                            testTag = "mic_call_blocked_notice"
                        )
                    }
                }
            }

            // 2. Waveform strip
            item(key = "mic_waveform") {
                Panel(testTag = "mic_waveform_panel") {
                    Text(
                        text = "Waveform strip",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.micWaveformHeight)
                            .clip(RoundedCornerShape(radii.inner))
                            .background(colors.well)
                            .padding(horizontal = spacing.sm, vertical = spacing.xs)
                            .testTag("mic_waveform_strip")
                    ) {
                        val count = waveformBars.size.coerceAtLeast(1)
                        val gapPx = sizes.segBarGap.toPx()
                        val barW = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(2f)
                        val midY = size.height / 2f
                        waveformBars.forEachIndexed { idx, amp ->
                            val clamped = amp.coerceIn(0.05f, 1f)
                            val barH = (size.height * clamped).coerceAtLeast(sizes.gridLineStroke.toPx() * 2f)
                            val x = idx * (barW + gapPx)
                            val color = if (clamped > 0.55f) colors.hardwareHue else colors.ink
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(x, midY - barH / 2f),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                            )
                        }
                    }
                }
            }

            // 3. Hold and speak live meter mode
            item(key = "mic_hold_and_speak") {
                Panel(testTag = "mic_hold_panel") {
                    Text(
                        text = "Live meter mode",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Press and hold below to watch the live dB meter and waveform without saving a clip.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))
                    val holding = captureMode == MicCaptureMode.HOLD_LIVE
                    val pillShape = RoundedCornerShape(radii.pill)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = sizes.buttonHeight)
                            .clip(pillShape)
                            .background(if (holding) colors.hardwareHue else colors.ink, pillShape)
                            .controlOutline(pillShape)
                            .testTag("mic_hold_speak_btn")
                            .semantics {
                                role = Role.Button
                                contentDescription = "Hold and speak to meter live microphone loudness"
                            }
                            .pointerInput(hasMicPermission) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    triggerHaptic(false)
                                    startLiveMeter()
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.none { it.pressed }) break
                                    }
                                    if (captureMode == MicCaptureMode.HOLD_LIVE) {
                                        stopAllAudio()
                                    }
                                }
                            }
                            .padding(horizontal = spacing.cardPadding, vertical = spacing.md),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val fg = if (holding) colors.onHue(colors.hardwareHue) else colors.onInk
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(sizes.iconSm),
                            tint = fg
                        )
                        Spacer(Modifier.width(spacing.sm))
                        Text(
                            text = if (holding) "Listening… release to stop" else "Hold and speak",
                            style = typography.panelTitle,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 4. 5-second Record + Playback check + auto-Pass readiness
            item(key = "mic_record_playback") {
                Panel(testTag = "mic_record_playback_panel") {
                    Text(
                        text = "5-second record & playback",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Record a short phrase for up to 5 seconds, then play it back to verify clarity.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))

                    if (captureMode == MicCaptureMode.RECORDING_5S || recordProgress > 0f) {
                        SegBar(
                            progress = recordProgress,
                            hue = colors.hardwareHue
                        )
                        Spacer(Modifier.height(spacing.sm))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        val isRec = captureMode == MicCaptureMode.RECORDING_5S
                        InkButton(
                            text = if (isRec) "Stop rec" else "Record 5s",
                            testTag = "mic_record_btn",
                            variant = if (isRec) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                            hue = if (isRec) null else colors.hardwareHue,
                            icon = if (isRec) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                if (isRec) stopAllAudio() else startFiveSecondRecording()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val isPlayingBack = captureMode == MicCaptureMode.PLAYBACK
                        val hasClip = recordedSamples != null && recordedSamples!!.isNotEmpty()
                        InkButton(
                            text = if (isPlayingBack) "Stop play" else "Playback",
                            testTag = "mic_playback_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = if (isPlayingBack) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            enabled = hasClip && captureMode != MicCaptureMode.RECORDING_5S,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                if (isPlayingBack) stopAllAudio() else startPlayback()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (captureMode == MicCaptureMode.PLAYBACK || playbackAudible) {
                        Spacer(Modifier.height(spacing.sm))
                        SegBar(
                            progress = if (playbackAudible && captureMode != MicCaptureMode.PLAYBACK) 1f else playbackProgress,
                            hue = colors.cleanHue
                        )
                    }

                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        LabPill(
                            text = if (recordPeakDb >= MIC_PASS_PEAK_THRESHOLD_DB) {
                                "Peak threshold met"
                            } else {
                                // W5.5 — threshold is the -50 dBFS constant,
                                // not a hardcoded string, so the pill can
                                // never drift from the actual gate.
                                "Peak > ${MIC_PASS_PEAK_THRESHOLD_DB.toInt()} dB needed"
                            },
                            hue = if (recordPeakDb >= MIC_PASS_PEAK_THRESHOLD_DB) colors.cleanHue else colors.well,
                            testTag = "mic_peak_check_pill"
                        )
                        LabPill(
                            text = if (playbackAudible) "Playback verified" else "Playback pending",
                            hue = if (playbackAudible) colors.cleanHue else colors.well,
                            testTag = "mic_playback_check_pill"
                        )
                        // W5.5 — live cue while listening/recording with no
                        // signal yet: the user should speak louder instead
                        // of wondering why nothing registers.
                        if ((captureMode == MicCaptureMode.HOLD_LIVE || captureMode == MicCaptureMode.RECORDING_5S) &&
                            peakDb < MIC_PASS_PEAK_THRESHOLD_DB
                        ) {
                            LabPill(
                                text = "No signal — speak louder",
                                hue = colors.well,
                                testTag = "mic_no_signal_pill"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SegmentedDbMeter(
    levelFraction: Float,
    peakFraction: Float,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii

    Canvas(modifier = modifier) {
        val segCount = 24
        val gapPx = sizes.segBarGap.toPx()
        val segW = ((size.width - gapPx * (segCount - 1)) / segCount).coerceAtLeast(2f)
        val radiusPx = radii.badge.toPx()
        val activeSegs = (levelFraction * segCount).roundToInt().coerceIn(0, segCount)
        val peakSeg = (peakFraction * (segCount - 1)).roundToInt().coerceIn(0, segCount - 1)

        for (i in 0 until segCount) {
            val x = i * (segW + gapPx)
            val isLit = i < activeSegs || (peakFraction > 0.04f && i == peakSeg)
            val segColor = when {
                !isLit -> colors.well
                i >= (segCount * 0.85f).toInt() -> colors.danger
                i >= (segCount * 0.65f).toInt() -> colors.hardwareHue
                else -> colors.cleanHue
            }
            drawRoundRect(
                color = segColor,
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        }
    }
}

internal suspend fun runMicCaptureLoop(
    context: Context,
    maxDurationMs: Long?,
    audioSource: Int = MediaRecorder.AudioSource.MIC,
    preferredInputDevice: AudioDeviceInfo? = null,
    preferredDirection: Int? = null,
    preferredFieldDimension: Float? = null,
    onProgress: (Float) -> Unit = {},
    onLevelFrame: (rmsDb: Float, normAmp: Float) -> Unit,
    onRecordingFinished: (ShortArray, Float) -> Unit
) = withContext(Dispatchers.IO) {
    val minBufBytes = AudioRecord.getMinBufferSize(
        AUDIO_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(4096)

    val audioRecord: AudioRecord? = if (
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    ) {
        val candidate = runCatching {
            AudioRecord(
                audioSource,
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufBytes * 2
            ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        }.getOrNull() ?: runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufBytes * 2
            ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        }.getOrNull()

        candidate?.apply {
            if (preferredInputDevice != null) {
                runCatching { setPreferredDevice(preferredInputDevice) }
            }
            if (preferredDirection != null) {
                runCatching { setPreferredMicrophoneDirection(preferredDirection) }
            }
            if (preferredFieldDimension != null) {
                runCatching { setPreferredMicrophoneFieldDimension(preferredFieldDimension) }
            }
        }
    } else null

    val recorded = mutableListOf<Short>()
    var maxDb = -60f
    val chunkSize = 1024
    val readBuf = ShortArray(chunkSize)
    val startMs = System.currentTimeMillis()

    try {
        runCatching { audioRecord?.startRecording() }
        while (isActive) {
            val elapsed = System.currentTimeMillis() - startMs
            if (maxDurationMs != null) {
                val p = (elapsed.toFloat() / maxDurationMs.toFloat()).coerceIn(0f, 1f)
                withContext(Dispatchers.Main) { onProgress(p) }
                if (elapsed >= maxDurationMs) break
            }

            val count = if (audioRecord != null) {
                runCatching { audioRecord.read(readBuf, 0, chunkSize) }.getOrDefault(0)
            } else {
                // Robolectric headless fallback pacing when AudioRecord HAL is unavailable
                kotlinx.coroutines.delay(45L)
                0
            }

            if (count > 0) {
                var sumSq = 0.0
                for (i in 0 until count) {
                    val v = readBuf[i].toDouble() / Short.MAX_VALUE.toDouble()
                    sumSq += v * v
                    if (maxDurationMs != null && recorded.size < AUDIO_SAMPLE_RATE * MIC_RECORD_MAX_SECONDS) {
                        recorded.add(readBuf[i])
                    }
                }
                val rms = sqrt(sumSq / count.toDouble()).coerceAtLeast(1e-5)
                val db = (20.0 * log10(rms)).toFloat().coerceIn(-60f, 0f)
                if (db > maxDb) maxDb = db
                val norm = ((db + 60f) / 60f).coerceIn(0.05f, 1f)
                withContext(Dispatchers.Main) { onLevelFrame(db, norm) }
            }
        }
    } finally {
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        withContext(Dispatchers.Main) {
            onRecordingFinished(recorded.toShortArray(), maxDb)
        }
    }
}

internal suspend fun runRecordedPlayback(
    samples: ShortArray,
    preferredOutputDevice: AudioDeviceInfo? = null,
    onProgress: (Float) -> Unit
): Boolean = withContext(Dispatchers.IO) {
    if (samples.isEmpty()) return@withContext false

    var sumSq = 0.0
    samples.forEach { s ->
        val norm = s.toDouble() / Short.MAX_VALUE.toDouble()
        sumSq += norm * norm
    }
    val clipDb = (20.0 * log10(sqrt(sumSq / samples.size).coerceAtLeast(1e-5))).toFloat()
    val audible = clipDb >= MIC_AUDIBLE_FLOOR_DB

    val minBuf = AudioTrack.getMinBufferSize(
        AUDIO_SAMPLE_RATE,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(4096)

    val track = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(AUDIO_SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also {
                if (preferredOutputDevice != null) {
                    it.preferredDevice = preferredOutputDevice
                }
            }
            .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
    }.getOrNull()

    try {
        runCatching { track?.play() }
        val chunk = 1024
        var offset = 0
        while (isActive && offset < samples.size) {
            val len = minOf(chunk, samples.size - offset)
            if (track != null) {
                runCatching { track.write(samples, offset, len, AudioTrack.WRITE_BLOCKING) }
            } else {
                kotlinx.coroutines.delay(23L)
            }
            offset += len
            val progress = (offset.toFloat() / samples.size.toFloat()).coerceIn(0f, 1f)
            withContext(Dispatchers.Main) { onProgress(progress) }
        }
    } finally {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
    }
    audible
}
