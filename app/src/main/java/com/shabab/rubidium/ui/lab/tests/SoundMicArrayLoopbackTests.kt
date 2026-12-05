package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.MicrophoneDirection
import android.media.MicrophoneInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.LabAvailability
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val SECONDARY_MIC_TAP_PASS_DB = -32.0f
private const val LOOPBACK_MIN_FREQ_HZ = 300.0
private const val LOOPBACK_MAX_FREQ_HZ = 12_000.0
private const val LOOPBACK_START_VOLUME = 0.20f
private const val LOOPBACK_NOISE_BASELINE_MS = 250L
private const val LOOPBACK_SWEEP_MS = 2_400L

internal data class DeviceMicChannelUi(
    val id: String,
    val label: String,
    val locationLabel: String,
    val directionalityLabel: String,
    val audioSource: Int,
    val audioSourceLabel: String,
    val preferredDirection: Int,
    val deviceId: Int,
    val address: String
)

private fun resolveMicLocationLabel(info: MicrophoneInfo): String {
    val base = when (info.location) {
        MicrophoneInfo.LOCATION_MAINBODY -> "Main body"
        MicrophoneInfo.LOCATION_MAINBODY_MOVABLE -> "Movable body"
        MicrophoneInfo.LOCATION_PERIPHERAL -> "Peripheral"
        else -> "Unspecified"
    }
    val pos = runCatching { info.position }.getOrNull() ?: return base
    if (pos == MicrophoneInfo.POSITION_UNKNOWN) return base
    val placement = when {
        pos.z < -0.005f -> "Rear"
        pos.y > 0.04f -> "Top"
        pos.y < -0.04f -> "Bottom"
        pos.z > 0.005f -> "Front"
        else -> "Main"
    }
    return "$placement ($base)"
}

private fun resolveDirectionalityLabel(dir: Int): String = when (dir) {
    MicrophoneInfo.DIRECTIONALITY_OMNI -> "Omnidirectional"
    MicrophoneInfo.DIRECTIONALITY_BI_DIRECTIONAL -> "Bi-directional"
    MicrophoneInfo.DIRECTIONALITY_CARDIOID -> "Cardioid"
    MicrophoneInfo.DIRECTIONALITY_HYPER_CARDIOID -> "Hyper-cardioid"
    MicrophoneInfo.DIRECTIONALITY_SUPER_CARDIOID -> "Super-cardioid"
    else -> "Unknown"
}

private fun matchingSourceForLocation(
    locationLabel: String,
    index: Int,
    supportsUnprocessed: Boolean
): Pair<Int, String> = when {
    locationLabel.contains("Rear", ignoreCase = true) ->
        MediaRecorder.AudioSource.CAMCORDER to "Camcorder (rear)"
    locationLabel.contains("Top", ignoreCase = true) ->
        MediaRecorder.AudioSource.VOICE_RECOGNITION to "Voice recognition (top)"
    locationLabel.contains("Bottom", ignoreCase = true) ||
        locationLabel.contains("Main", ignoreCase = true) ->
        MediaRecorder.AudioSource.MIC to "Voice mic (primary)"
    supportsUnprocessed ->
        MediaRecorder.AudioSource.UNPROCESSED to "Unprocessed"
    index % 2 == 1 ->
        MediaRecorder.AudioSource.VOICE_RECOGNITION to "Voice recognition"
    else ->
        MediaRecorder.AudioSource.MIC to "Voice mic"
}

private fun matchingPreferredDirection(locationLabel: String): Int = when {
    locationLabel.contains("Rear", ignoreCase = true) ->
        MicrophoneDirection.MIC_DIRECTION_AWAY_FROM_USER
    locationLabel.contains("Front", ignoreCase = true) ||
        locationLabel.contains("Bottom", ignoreCase = true) ->
        MicrophoneDirection.MIC_DIRECTION_TOWARDS_USER
    else -> MicrophoneDirection.MIC_DIRECTION_UNSPECIFIED
}

private fun discoverDeviceMicrophones(
    audioManager: AudioManager?
): Pair<List<DeviceMicChannelUi>, Boolean> {
    if (audioManager == null) {
        return listOf(
            DeviceMicChannelUi(
                id = "mic_fallback",
                label = "Primary microphone",
                locationLabel = "Main / Unspecified",
                directionalityLabel = "Unknown",
                audioSource = MediaRecorder.AudioSource.MIC,
                audioSourceLabel = "Voice mic",
                preferredDirection = MicrophoneDirection.MIC_DIRECTION_UNSPECIFIED,
                deviceId = -1,
                address = ""
            )
        ) to true
    }

    val supportsUnprocessed = runCatching {
        audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
            .equals("true", ignoreCase = true)
    }.getOrDefault(false)

    val reportedMics = runCatching { audioManager.microphones }.getOrNull().orEmpty()
    if (reportedMics.isEmpty()) {
        val inputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        }.getOrDefault(emptyList())
        val fallbackList = if (inputs.isNotEmpty()) {
            inputs.mapIndexed { idx, dev ->
                DeviceMicChannelUi(
                    id = "builtin_${dev.id}_$idx",
                    label = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Built-in mic ${idx + 1}",
                    locationLabel = "Built-in (address masked by HAL)",
                    directionalityLabel = "Unknown",
                    audioSource = if (idx == 0) MediaRecorder.AudioSource.MIC else MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    audioSourceLabel = if (idx == 0) "Voice mic" else "Voice recognition",
                    preferredDirection = MicrophoneDirection.MIC_DIRECTION_UNSPECIFIED,
                    deviceId = dev.id,
                    address = dev.address
                )
            }
        } else {
            listOf(
                DeviceMicChannelUi(
                    id = "mic_fallback",
                    label = "Built-in microphone",
                    locationLabel = "Unspecified",
                    directionalityLabel = "Unknown",
                    audioSource = MediaRecorder.AudioSource.MIC,
                    audioSourceLabel = "Voice mic",
                    preferredDirection = MicrophoneDirection.MIC_DIRECTION_UNSPECIFIED,
                    deviceId = -1,
                    address = ""
                )
            )
        }
        return fallbackList to true
    }

    val channels = reportedMics.mapIndexed { idx, mic ->
        val locLabel = resolveMicLocationLabel(mic)
        val dirLabel = resolveDirectionalityLabel(mic.directionality)
        val (src, srcLabel) = matchingSourceForLocation(locLabel, idx, supportsUnprocessed)
        DeviceMicChannelUi(
            id = "mic_${mic.id}_$idx",
            label = "Mic ${idx + 1} · ${locLabel.substringBefore(" (")}",
            locationLabel = locLabel,
            directionalityLabel = dirLabel,
            audioSource = src,
            audioSourceLabel = srcLabel,
            preferredDirection = matchingPreferredDirection(locLabel),
            deviceId = mic.id,
            address = mic.address
        )
    }
    val limited = channels.size <= 1
    return channels to limited
}

@Composable
internal fun TestLiveScope.SecondaryMicsTest(
    micsOverride: List<DeviceMicChannelUi>? = null,
    limitedOverride: Boolean? = null,
    initialPermissionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val requiredPerms = remember { arrayOf(Manifest.permission.RECORD_AUDIO) }
    var hasMicPermission by remember {
        mutableStateOf(initialPermissionOverride ?: context.hasAllPermissions(requiredPerms))
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } || context.hasAllPermissions(requiredPerms)
        hasMicPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    val (discoveredMics, discoveredLimited) = remember(audioManager, micsOverride, limitedOverride) {
        if (micsOverride != null) {
            micsOverride to (limitedOverride ?: false)
        } else {
            discoverDeviceMicrophones(audioManager)
        }
    }
    val isLimited = limitedOverride ?: discoveredLimited

    var activeMicId by remember { mutableStateOf<String?>(null) }
    var currentRmsDb by remember { mutableFloatStateOf(-60f) }
    val peakPerMic = remember { mutableStateMapOf<String, Float>() }
    val passedPerMic = remember { mutableStateMapOf<String, Boolean>() }
    var micJob by remember { mutableStateOf<Job?>(null) }
    var callBlockedNotice by remember { mutableStateOf(false) }

    fun stopCapture() {
        micJob?.cancel()
        micJob = null
        activeMicId = null
        currentRmsDb = -60f
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopCapture()
            } else if (event == Lifecycle.Event.ON_RESUME && initialPermissionOverride == null) {
                hasMicPermission = context.hasAllPermissions(requiredPerms)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopCapture()
        }
    }

    fun startTestingMic(mic: DeviceMicChannelUi) {
        if (activeMicId == mic.id) {
            stopCapture()
            return
        }
        val busy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (busy) {
            callBlockedNotice = true
            return
        }
        stopCapture()
        callBlockedNotice = false
        activeMicId = mic.id
        val matchingDevice = audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull {
            it.id == mic.deviceId || (mic.address.isNotBlank() && it.address == mic.address)
        }
        micJob = scope.launch {
            runMicCaptureLoop(
                context = context,
                maxDurationMs = null,
                audioSource = mic.audioSource,
                preferredInputDevice = matchingDevice,
                preferredDirection = mic.preferredDirection,
                preferredFieldDimension = if (mic.preferredDirection != MicrophoneDirection.MIC_DIRECTION_UNSPECIFIED) 1.0f else null,
                onLevelFrame = { rms, _ ->
                    currentRmsDb = rms
                    val prevPeak = peakPerMic[mic.id] ?: -60f
                    if (rms > prevPeak) {
                        peakPerMic[mic.id] = rms
                    }
                    if (rms >= SECONDARY_MIC_TAP_PASS_DB) {
                        passedPerMic[mic.id] = true
                    }
                },
                onRecordingFinished = { _, _ ->
                    if (activeMicId == mic.id) {
                        activeMicId = null
                    }
                }
            )
        }
    }

    val allPassed = discoveredMics.isNotEmpty() && discoveredMics.all { passedPerMic[it.id] == true }

    LaunchedEffect(allPassed, isLimited) {
        if (allPassed) {
            val prefix = if (isLimited) "Limited: " else ""
            suggestPass(
                note = "${prefix}All ${discoveredMics.size} reported microphone path(s) responded above threshold",
                measuredValues = buildMap {
                    put("micCount", discoveredMics.size.toString())
                    put("limited", isLimited.toString())
                }
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("secondary_mics_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasMicPermission) {
            item(key = "sec_mic_perm_explainer") {
                ConnectivityPermissionExplainerPanel(
                    permissionLabel = "Microphone",
                    title = "Allow microphone access for mic array",
                    reason = "Rubidium needs RECORD_AUDIO to sample each reported built-in microphone using its matched audio source and preferred direction while you tap near it.",
                    grantButtonLabel = "Allow microphone access",
                    icon = Icons.Rounded.GraphicEq,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = { permLauncher.launch(requiredPerms) },
                    onOpenSettings = { context.openAppPermissionSettings() },
                    testTagPrefix = "sec_mic_test"
                )
            }
        } else {
            if (isLimited) {
                item(key = "sec_mic_limited_banner") {
                    AvailabilityBanner(
                        availability = LabAvailability.Limited(
                            reason = "Limited — device does not expose individual microphones",
                            explanation = "AudioManager.getMicrophones() did not expose multiple discrete built-in mic array coordinates on this build."
                        ),
                        testTag = "sec_mic_limited_banner"
                    )
                }
            }

            item(key = "sec_mic_instruction") {
                SensorInstructionPanel(
                    instruction = "Start a mic below and tap gently near its pinhole (bottom, top, or rear). It marks Passed automatically when input crosses -32 dBFS.",
                    testTag = "sec_mic_instruction"
                )
            }

            if (callBlockedNotice) {
                item(key = "sec_mic_call_notice") {
                    LabPill(text = "Paused — phone call active", hue = colors.warn)
                }
            }

            discoveredMics.forEach { mic ->
                val isTesting = activeMicId == mic.id
                val peak = peakPerMic[mic.id] ?: -60f
                val passed = passedPerMic[mic.id] == true
                item(key = "sec_mic_card_${mic.id}") {
                    Panel(testTag = "sec_mic_card_${mic.id}") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = mic.label,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Location: ${mic.locationLabel}",
                                    style = typography.label,
                                    color = colors.muted
                                )
                                Text(
                                    text = "Pattern: ${mic.directionalityLabel} · Source: ${mic.audioSourceLabel}",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            LabPill(
                                text = when {
                                    passed && isLimited -> "Pass (Limited)"
                                    passed -> "Passed"
                                    isTesting -> "Tap near mic"
                                    else -> "Ready"
                                },
                                hue = if (passed) colors.cleanHue else if (isTesting) colors.hardwareHue else colors.well,
                                testTag = "sec_mic_status_${mic.id}"
                            )
                        }

                        Spacer(Modifier.height(spacing.sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isTesting) "Live: Tap near the mic" else "Peak recorded",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = String.format(Locale.US, "%.1f dBFS", if (isTesting) currentRmsDb else peak),
                                size = NumeralSize.PANEL_16,
                                color = if (passed) colors.cleanHue else colors.ink,
                                modifier = Modifier.testTag("sec_mic_db_${mic.id}")
                            )
                        }
                        Spacer(Modifier.height(spacing.xs))
                        val levelDb = if (isTesting) currentRmsDb else peak
                        SegmentedDbMeter(
                            levelFraction = ((levelDb + 60f) / 60f).coerceIn(0f, 1f),
                            peakFraction = ((peak + 60f) / 60f).coerceIn(0f, 1f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(sizes.miniBarHeight)
                                .testTag("sec_mic_meter_${mic.id}")
                        )

                        Spacer(Modifier.height(spacing.md))
                        InkButton(
                            text = if (isTesting) "Stop sampling" else "Test · Tap near the mic",
                            testTag = "sec_mic_test_btn_${mic.id}",
                            variant = if (isTesting) InkButtonVariant.INK else InkButtonVariant.QUIET,
                            icon = if (isTesting) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                startTestingMic(mic)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

internal data class LoopbackBandPoint(
    val centerFreqHz: Int,
    val label: String,
    val levelDbAboveNoise: Float,
    val isWeak: Boolean
)

internal data class AcousticLoopbackResult(
    val bands: List<LoopbackBandPoint>,
    val noiseFloorDb: Float,
    val medianSnrDb: Float,
    val weakRanges: List<String>,
    val hasDeadRegion: Boolean,
    val signalAboveNoise: Boolean
) {
    val passedCriteria: Boolean
        get() = signalAboveNoise && !hasDeadRegion
}

private val LOOPBACK_BAND_CENTERS = listOf(
    315, 400, 500, 630, 800, 1000, 1250, 1600,
    2000, 2500, 3150, 4000, 5000, 6300, 8000, 10500
)

private fun formatFreqLabel(hz: Int): String = if (hz >= 1000) {
    val khz = hz / 1000.0
    if (hz % 1000 == 0) "${hz / 1000}k" else String.format(Locale.US, "%.1fk", khz)
} else {
    "${hz}"
}

private fun radix2FftMagnitudes(re: DoubleArray, im: DoubleArray): DoubleArray {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
            val tr = re[i]; re[i] = re[j]; re[j] = tr
            val ti = im[i]; im[i] = im[j]; im[j] = ti
        }
    }
    var len = 2
    while (len <= n) {
        val ang = -2.0 * PI / len
        val wlenRe = cos(ang)
        val wlenIm = sin(ang)
        var i = 0
        while (i < n) {
            var wRe = 1.0
            var wIm = 0.0
            for (k in 0 until len / 2) {
                val uRe = re[i + k]
                val uIm = im[i + k]
                val vRe = re[i + k + len / 2] * wRe - im[i + k + len / 2] * wIm
                val vIm = re[i + k + len / 2] * wIm + im[i + k + len / 2] * wRe
                re[i + k] = uRe + vRe
                im[i + k] = uIm + vIm
                re[i + k + len / 2] = uRe - vRe
                im[i + k + len / 2] = uIm - vIm
                val nextRe = wRe * wlenRe - wIm * wlenIm
                wIm = wRe * wlenIm + wIm * wlenRe
                wRe = nextRe
            }
            i += len
        }
        len = len shl 1
    }
    return DoubleArray(n / 2) { idx ->
        sqrt(re[idx] * re[idx] + im[idx] * im[idx]) / (n / 2.0)
    }
}

private fun maxBandEnergyPerBin(samples: ShortArray, fftSize: Int, sampleRate: Int): DoubleArray {
    val bandPeaks = DoubleArray(LOOPBACK_BAND_CENTERS.size) { 1e-8 }
    if (samples.size < fftSize) return bandPeaks

    val hann = DoubleArray(fftSize) { i -> 0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1))) }
    val hop = fftSize / 2
    val re = DoubleArray(fftSize)
    val im = DoubleArray(fftSize)
    val freqPerBin = sampleRate.toDouble() / fftSize.toDouble()

    var start = 0
    while (start + fftSize <= samples.size) {
        for (i in 0 until fftSize) {
            re[i] = (samples[start + i].toDouble() / Short.MAX_VALUE.toDouble()) * hann[i]
            im[i] = 0.0
        }
        val mags = radix2FftMagnitudes(re, im)
        for (bIdx in LOOPBACK_BAND_CENTERS.indices) {
            val center = LOOPBACK_BAND_CENTERS[bIdx].toDouble()
            val lowHz = center * 0.86
            val highHz = center * 1.15
            val kMin = max(1, (lowHz / freqPerBin).toInt())
            val kMax = min(mags.size - 1, (highHz / freqPerBin).toInt())
            var bandSumSq = 0.0
            for (k in kMin..kMax) {
                bandSumSq += mags[k] * mags[k]
            }
            val rmsMag = sqrt(bandSumSq / max(1, kMax - kMin + 1))
            if (rmsMag > bandPeaks[bIdx]) {
                bandPeaks[bIdx] = rmsMag
            }
        }
        start += hop
    }
    return bandPeaks
}

internal fun computeAcousticFftResponse(
    ambientSamples: ShortArray,
    sweepSamples: ShortArray,
    sampleRate: Int = AUDIO_TEST_SAMPLE_RATE
): AcousticLoopbackResult {
    val fftSize = 2048
    val noiseBands = maxBandEnergyPerBin(ambientSamples, fftSize, sampleRate)
    val signalBands = maxBandEnergyPerBin(sweepSamples, fftSize, sampleRate)

    var noiseSumSq = 0.0
    if (ambientSamples.isNotEmpty()) {
        for (s in ambientSamples) {
            val v = s.toDouble() / Short.MAX_VALUE.toDouble()
            noiseSumSq += v * v
        }
    }
    val overallNoiseRms = if (ambientSamples.isNotEmpty()) {
        sqrt(noiseSumSq / ambientSamples.size).coerceAtLeast(1e-5)
    } else {
        1e-4
    }
    val noiseFloorDb = (20.0 * log10(overallNoiseRms)).toFloat().coerceIn(-75f, 0f)

    val snrPerBand = FloatArray(LOOPBACK_BAND_CENTERS.size) { idx ->
        val refNoise = max(noiseBands[idx], 1e-5)
        val sig = max(signalBands[idx], 1e-5)
        (20.0 * log10(sig / refNoise)).toFloat().coerceIn(-12f, 60f)
    }

    val maxSnr = snrPerBand.maxOrNull() ?: 0f
    val sortedSnr = snrPerBand.sorted()
    val medianSnr = sortedSnr[sortedSnr.size / 2]
    val signalAboveNoise = medianSnr >= 8.0f

    val weakFlags = BooleanArray(snrPerBand.size) { idx ->
        snrPerBand[idx] < 4.0f || (maxSnr - snrPerBand[idx]) > 18.0f
    }

    // Group contiguous weak bands into readable ranges
    val weakRanges = mutableListOf<String>()
    var runStart = -1
    var maxContiguousWeak = 0
    for (i in weakFlags.indices) {
        if (weakFlags[i]) {
            if (runStart == -1) runStart = i
        } else if (runStart != -1) {
            val len = i - runStart
            if (len > maxContiguousWeak) maxContiguousWeak = len
            val low = formatFreqLabel(LOOPBACK_BAND_CENTERS[runStart])
            val high = formatFreqLabel(LOOPBACK_BAND_CENTERS[i - 1])
            weakRanges.add(if (runStart == i - 1) "$low Hz" else "$low–$high Hz")
            runStart = -1
        }
    }
    if (runStart != -1) {
        val len = weakFlags.size - runStart
        if (len > maxContiguousWeak) maxContiguousWeak = len
        val low = formatFreqLabel(LOOPBACK_BAND_CENTERS[runStart])
        val high = formatFreqLabel(LOOPBACK_BAND_CENTERS.last())
        weakRanges.add(if (runStart == weakFlags.lastIndex) "$low Hz" else "$low–$high Hz")
    }

    val hasDeadRegion = !signalAboveNoise || maxContiguousWeak >= 3

    val points = LOOPBACK_BAND_CENTERS.mapIndexed { idx, hz ->
        LoopbackBandPoint(
            centerFreqHz = hz,
            label = formatFreqLabel(hz),
            levelDbAboveNoise = snrPerBand[idx],
            isWeak = weakFlags[idx]
        )
    }

    return AcousticLoopbackResult(
        bands = points,
        noiseFloorDb = noiseFloorDb,
        medianSnrDb = medianSnr,
        weakRanges = weakRanges,
        hasDeadRegion = hasDeadRegion,
        signalAboveNoise = signalAboveNoise
    )
}

private suspend fun runLiveAcousticLoopbackCheck(
    context: Context,
    audioManager: AudioManager?,
    onProgress: (Float) -> Unit
): AcousticLoopbackResult = withContext(Dispatchers.IO) {
    val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasPerm) {
        return@withContext computeAcousticFftResponse(ShortArray(2048), ShortArray(2048))
    }

    val minRecBuf = AudioRecord.getMinBufferSize(
        AUDIO_TEST_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(4096)

    val audioRecord = runCatching {
        AudioRecord(
            MediaRecorder.AudioSource.UNPROCESSED,
            AUDIO_TEST_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minRecBuf * 2
        ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
    }.getOrNull() ?: runCatching {
        AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            AUDIO_TEST_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minRecBuf * 2
        ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
    }.getOrNull()

    val minPlayBuf = AudioTrack.getMinBufferSize(
        AUDIO_TEST_SAMPLE_RATE,
        AudioFormat.CHANNEL_OUT_STEREO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(4096)

    val audioTrack = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(AUDIO_TEST_SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(minPlayBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
    }.getOrNull()

    val ambientSamples = mutableListOf<Short>()
    val sweepSamples = mutableListOf<Short>()

    try {
        runCatching { audioRecord?.startRecording() }
        val readBuf = ShortArray(1024)

        // Phase 1: Capture ambient noise floor before any tone plays
        val noiseStart = System.currentTimeMillis()
        while (isActive && System.currentTimeMillis() - noiseStart < LOOPBACK_NOISE_BASELINE_MS) {
            if (audioManager?.mode == AudioManager.MODE_IN_CALL) break
            if (audioRecord != null) {
                val n = runCatching { audioRecord.read(readBuf, 0, readBuf.size) }.getOrDefault(0)
                for (i in 0 until n) ambientSamples.add(readBuf[i])
            } else {
                delay(40L)
            }
        }

        // Phase 2: Play 300 Hz -> 12 kHz sweep starting at 20% gain while recording simultaneously
        val sweepDurationSec = LOOPBACK_SWEEP_MS / 1_000.0
        val totalFrames = (AUDIO_TEST_SAMPLE_RATE * sweepDurationSec).toInt()
        val ratio = LOOPBACK_MAX_FREQ_HZ / LOOPBACK_MIN_FREQ_HZ
        val recJob = async {
            val sweepStart = System.currentTimeMillis()
            while (isActive && System.currentTimeMillis() - sweepStart < LOOPBACK_SWEEP_MS + 150L) {
                if (audioManager?.mode == AudioManager.MODE_IN_CALL) break
                val p = ((System.currentTimeMillis() - sweepStart).toFloat() / LOOPBACK_SWEEP_MS.toFloat())
                    .coerceIn(0f, 1f)
                withContext(Dispatchers.Main) { onProgress(p) }
                if (audioRecord != null) {
                    val n = runCatching { audioRecord.read(readBuf, 0, readBuf.size) }.getOrDefault(0)
                    for (i in 0 until n) sweepSamples.add(readBuf[i])
                } else {
                    delay(45L)
                }
            }
        }

        val playJob = async {
            runCatching { audioTrack?.play() }
            val chunkFrames = 1024
            val pcm = ShortArray(chunkFrames * 2)
            var frameCursor = 0
            var phase = 0.0
            val rampFrames = (AUDIO_TEST_SAMPLE_RATE * 0.6).toInt().coerceAtLeast(1)

            while (isActive && frameCursor < totalFrames) {
                if (audioManager?.mode == AudioManager.MODE_IN_CALL) break
                val frames = min(chunkFrames, totalFrames - frameCursor)
                for (i in 0 until frames) {
                    val idx = frameCursor + i
                    val tFrac = idx.toDouble() / totalFrames.toDouble()
                    val freq = LOOPBACK_MIN_FREQ_HZ * ratio.pow(tFrac)
                    phase += 2.0 * PI * freq / AUDIO_TEST_SAMPLE_RATE
                    if (phase > 2.0 * PI) phase -= 2.0 * PI
                    val ramp = (idx.toFloat() / rampFrames.toFloat()).coerceIn(0f, 1f)
                    val s = (sin(phase) * LOOPBACK_START_VOLUME * ramp * Short.MAX_VALUE * 0.72)
                        .roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                    pcm[i * 2] = s
                    pcm[i * 2 + 1] = s
                }
                frameCursor += frames
                if (audioTrack != null) {
                    runCatching { audioTrack.write(pcm, 0, frames * 2, AudioTrack.WRITE_BLOCKING) }
                } else {
                    delay(23L)
                }
            }
        }

        playJob.await()
        recJob.await()
        withContext(Dispatchers.Main) { onProgress(1f) }
    } finally {
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
    }

    computeAcousticFftResponse(ambientSamples.toShortArray(), sweepSamples.toShortArray())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.AcousticLoopbackTest(
    resultOverride: AcousticLoopbackResult? = null,
    initialPermissionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val requiredPerms = remember { arrayOf(Manifest.permission.RECORD_AUDIO) }
    var hasMicPermission by remember {
        mutableStateOf(initialPermissionOverride ?: context.hasAllPermissions(requiredPerms))
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } || context.hasAllPermissions(requiredPerms)
        hasMicPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var isRunning by remember { mutableStateOf(false) }
    var sweepProgress by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf(resultOverride) }
    var loopbackJob by remember { mutableStateOf<Job?>(null) }
    var callBlockedNotice by remember { mutableStateOf(false) }

    fun stopLoopback() {
        loopbackJob?.cancel()
        loopbackJob = null
        isRunning = false
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopLoopback()
            } else if (event == Lifecycle.Event.ON_RESUME && initialPermissionOverride == null) {
                hasMicPermission = context.hasAllPermissions(requiredPerms)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopLoopback()
        }
    }

    val effectiveResult = resultOverride ?: result
    LaunchedEffect(effectiveResult) {
        effectiveResult?.let { r ->
            if (r.passedCriteria) {
                suggestPass(
                    note = String.format(
                        Locale.US,
                        "Simple acoustic loopback check passed (median SNR %.1f dB, 300 Hz–12 kHz)",
                        r.medianSnrDb
                    ),
                    measuredValues = mapOf(
                        "medianSnrDb" to String.format(Locale.US, "%.1f dB", r.medianSnrDb),
                        "noiseFloorDb" to String.format(Locale.US, "%.1f dBFS", r.noiseFloorDb),
                        "weakRanges" to r.weakRanges.joinToString(", ").ifEmpty { "None" }
                    )
                )
            }
        }
    }

    fun startCheck() {
        val busy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (busy) {
            callBlockedNotice = true
            return
        }
        stopLoopback()
        callBlockedNotice = false
        sweepProgress = 0f
        isRunning = true
        loopbackJob = scope.launch {
            val res = runLiveAcousticLoopbackCheck(
                context = context,
                audioManager = audioManager,
                onProgress = { sweepProgress = it }
            )
            result = res
            isRunning = false
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("loopback_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasMicPermission) {
            item(key = "loopback_perm_explainer") {
                ConnectivityPermissionExplainerPanel(
                    permissionLabel = "Microphone",
                    title = "Allow microphone access for loopback sweep",
                    reason = "Rubidium needs RECORD_AUDIO to sample the 300 Hz–12 kHz speaker sweep through your microphone and plot an FFT frequency response curve.",
                    grantButtonLabel = "Allow microphone access",
                    icon = Icons.Rounded.SpeakerGroup,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = { permLauncher.launch(requiredPerms) },
                    onOpenSettings = { context.openAppPermissionSettings() },
                    testTagPrefix = "loopback_test"
                )
            }
        } else {
            item(key = "loopback_instruction") {
                Panel(hue = colors.well, testTag = "loopback_instruction_panel") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.align(Alignment.CenterVertically),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            SignalDot(color = colors.hardwareHue)
                            Text(
                                text = "Quiet room check · Starts at 20%",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                        }
                        LabPill(
                            text = "a simple acoustic loopback check",
                            hue = colors.surface,
                            testTag = "loopback_label_pill",
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Hold the phone in a quiet room away from vents. Rubidium plays a gentle 300 Hz to 12 kHz sweep starting at 20% volume while recording with your microphone to run a live FFT check.",
                        style = typography.body,
                        color = colors.muted
                    )
                    if (callBlockedNotice) {
                        Spacer(Modifier.height(spacing.sm))
                        LabPill(text = "Paused — phone call active", hue = colors.warn)
                    }
                }
            }

            item(key = "loopback_action_panel") {
                Panel(testTag = "loopback_action_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.SpeakerGroup,
                                shape = RubidiumShape.SOFT_BURST,
                                hue = if (effectiveResult?.passedCriteria == true) colors.cleanHue else colors.hardwareHue,
                                size = sizes.shapeTileLarge,
                                contentDescription = "Acoustic loopback"
                            )
                            Column {
                                Text(
                                    text = "Median SNR above noise",
                                    style = typography.label,
                                    color = colors.muted
                                )
                                Numeral(
                                    text = effectiveResult?.let {
                                        String.format(Locale.US, "%.1f dB", it.medianSnrDb)
                                    } ?: "— dB",
                                    size = NumeralSize.TITLE_32,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("loopback_snr_numeral")
                                )
                            }
                        }
                        effectiveResult?.let { res ->
                            LabPill(
                                text = if (res.passedCriteria) "Band OK" else "Weak / noisy",
                                hue = if (res.passedCriteria) colors.cleanHue else colors.danger,
                                testTag = "loopback_result_pill"
                            )
                        }
                    }

                    if (isRunning || sweepProgress > 0f) {
                        Spacer(Modifier.height(spacing.md))
                        SegBar(progress = sweepProgress, hue = colors.hardwareHue)
                    }

                    Spacer(Modifier.height(spacing.md))
                    InkButton(
                        text = if (isRunning) "Stop sweep" else "Run 300 Hz–12 kHz loopback",
                        testTag = "loopback_start_btn",
                        variant = if (isRunning) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                        hue = if (isRunning) null else colors.hardwareHue,
                        icon = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        onClick = {
                            triggerHaptic(false)
                            if (isRunning) stopLoopback() else startCheck()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "loopback_chart_panel") {
                Panel(testTag = "loopback_chart_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "FFT response (level vs frequency)",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "300 Hz → 12 kHz",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))

                    val bands = effectiveResult?.bands.orEmpty()
                    val cleanColor = colors.cleanHue
                    val warnColor = colors.hardwareHue
                    val inkColor = colors.ink
                    val gridColor = colors.muted.copy(alpha = 0.35f)
                    val wellBg = colors.well
                    val strokePx = sizes.gridLineStroke
                    val gapPx = sizes.segBarGap
                    val radiusPx = radii.badge

                    val linePath = remember { Path() }

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.loopbackChartHeight)
                            .clip(RoundedCornerShape(radii.inner))
                            .background(wellBg)
                            .padding(spacing.sm)
                            .testTag("loopback_response_chart")
                    ) {
                        val baseStroke = strokePx.toPx()
                        val floorY = size.height * 0.85f
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, floorY),
                            end = Offset(size.width, floorY),
                            strokeWidth = baseStroke
                        )

                        if (bands.isNotEmpty()) {
                            val gap = gapPx.toPx()
                            val barW = ((size.width - gap * (bands.size - 1)) / bands.size).coerceAtLeast(2f)
                            val rad = radiusPx.toPx()
                            linePath.reset()

                            for (i in bands.indices) {
                                val band = bands[i]
                                val norm = ((band.levelDbAboveNoise.coerceIn(0f, 45f)) / 45f)
                                val topY = floorY - norm * (floorY - baseStroke * 2f)
                                val x = i * (barW + gap)
                                val barH = (floorY - topY).coerceAtLeast(baseStroke)
                                drawRoundRect(
                                    color = if (band.isWeak) warnColor else cleanColor,
                                    topLeft = Offset(x, topY),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(rad, rad)
                                )
                                val cx = x + barW / 2f
                                if (i == 0) {
                                    linePath.moveTo(cx, topY)
                                } else {
                                    linePath.lineTo(cx, topY)
                                }
                            }
                            drawPath(
                                path = linePath,
                                color = inkColor,
                                style = Stroke(width = baseStroke, cap = StrokeCap.Round)
                            )
                        }
                    }

                    Spacer(Modifier.height(spacing.sm))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        LabPill(text = "315 Hz", hue = colors.well)
                        LabPill(text = "1 kHz", hue = colors.well)
                        LabPill(text = "3.15 kHz", hue = colors.well)
                        LabPill(text = "10.5 kHz", hue = colors.well)
                    }

                    Spacer(Modifier.height(spacing.md))
                    val weakSummary = when {
                        effectiveResult == null -> "Weak frequency ranges will appear after running the sweep."
                        effectiveResult.weakRanges.isEmpty() -> "Weak frequency ranges: None (balanced 300 Hz–12 kHz response)"
                        else -> "Weak frequency ranges: ${effectiveResult.weakRanges.joinToString(", ")}"
                    }
                    Text(
                        text = weakSummary,
                        style = typography.body,
                        color = colors.ink,
                        modifier = Modifier.testTag("loopback_weak_ranges")
                    )
                }
            }
        }
    }
}
