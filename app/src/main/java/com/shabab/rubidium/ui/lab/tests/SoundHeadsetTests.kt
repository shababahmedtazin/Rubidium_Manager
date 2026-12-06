package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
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
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class HeadsetTransportKind(val label: String) {
    WIRED_HEADSET("Wired headset"),
    WIRED_HEADPHONES("Wired headphones"),
    USB_HEADSET("USB headset"),
    BLUETOOTH_HEADSET("Bluetooth headset")
}

internal data class HeadsetDeviceUi(
    val id: Int,
    val name: String,
    val kind: HeadsetTransportKind,
    val isInput: Boolean = false
)

internal data class HeadsetJackSnapshot(
    val connectedDevices: List<HeadsetDeviceUi> = emptyList(),
    val plugDetected: Boolean = false,
    val unplugDetected: Boolean = false
)

private fun classifyHeadsetType(type: Int): HeadsetTransportKind? = when (type) {
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> HeadsetTransportKind.WIRED_HEADSET
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> HeadsetTransportKind.WIRED_HEADPHONES
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE -> HeadsetTransportKind.USB_HEADSET
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_HEARING_AID -> HeadsetTransportKind.BLUETOOTH_HEADSET
    else -> null
}

private fun queryHeadsetDevices(
    audioManager: AudioManager?,
    flags: Int
): List<Pair<HeadsetDeviceUi, AudioDeviceInfo>> {
    if (audioManager == null) return emptyList()
    val raw = runCatching { audioManager.getDevices(flags).toList() }.getOrDefault(emptyList())
    val seen = LinkedHashMap<String, Pair<HeadsetDeviceUi, AudioDeviceInfo>>()
    for (info in raw) {
        val kind = classifyHeadsetType(info.type) ?: continue
        val rawName = info.productName?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val displayName = if (rawName != null && !rawName.equals(Build.MODEL, ignoreCase = true)) {
            rawName
        } else {
            kind.label
        }
        val key = "${info.id}_${info.isSource}"
        seen[key] = HeadsetDeviceUi(
            id = info.id,
            name = displayName,
            kind = kind,
            isInput = info.isSource
        ) to info
    }
    return seen.values.toList()
}

@Composable
internal fun TestLiveScope.HeadsetJackDetectionTest(
    snapshotOverride: HeadsetJackSnapshot? = null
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
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var state by remember {
        mutableStateOf(
            snapshotOverride ?: run {
                val initial = queryHeadsetDevices(
                    audioManager,
                    AudioManager.GET_DEVICES_OUTPUTS or AudioManager.GET_DEVICES_INPUTS
                ).map { it.first }.distinctBy { "${it.kind}_${it.name}" }
                HeadsetJackSnapshot(
                    connectedDevices = initial,
                    plugDetected = initial.isNotEmpty(),
                    unplugDetected = false
                )
            }
        )
    }

    DisposableEffect(lifecycleOwner, audioManager, snapshotOverride) {
        if (snapshotOverride != null || audioManager == null) {
            return@DisposableEffect onDispose {}
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                val hasExternal = addedDevices.any { classifyHeadsetType(it.type) != null }
                val updated = queryHeadsetDevices(
                    audioManager,
                    AudioManager.GET_DEVICES_OUTPUTS or AudioManager.GET_DEVICES_INPUTS
                ).map { it.first }.distinctBy { "${it.kind}_${it.name}" }
                state = state.copy(
                    connectedDevices = updated,
                    plugDetected = state.plugDetected || hasExternal || updated.isNotEmpty()
                )
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                val removedExternal = removedDevices.any { classifyHeadsetType(it.type) != null }
                val updated = queryHeadsetDevices(
                    audioManager,
                    AudioManager.GET_DEVICES_OUTPUTS or AudioManager.GET_DEVICES_INPUTS
                ).map { it.first }.distinctBy { "${it.kind}_${it.name}" }
                state = state.copy(
                    connectedDevices = updated,
                    unplugDetected = state.unplugDetected || removedExternal
                )
            }
        }
        runCatching { audioManager.registerAudioDeviceCallback(callback, mainHandler) }

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val current = queryHeadsetDevices(
                    audioManager,
                    AudioManager.GET_DEVICES_OUTPUTS or AudioManager.GET_DEVICES_INPUTS
                ).map { it.first }.distinctBy { "${it.kind}_${it.name}" }
                val lostDevice = state.connectedDevices.isNotEmpty() && current.size < state.connectedDevices.size
                state = state.copy(
                    connectedDevices = current,
                    plugDetected = state.plugDetected || current.isNotEmpty(),
                    unplugDetected = state.unplugDetected || lostDevice
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
        }
    }

    val effective = snapshotOverride ?: state
    LaunchedEffect(effective.plugDetected, effective.unplugDetected) {
        if (effective.plugDetected && effective.unplugDetected) {
            suggestPass(
                note = "Headset connect & disconnect detected",
                measuredValues = mapOf(
                    "plugDetected" to "true",
                    "unplugDetected" to "true",
                    "activeCount" to effective.connectedDevices.size.toString()
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("headset_jack_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "jack_instruction") {
            SensorInstructionPanel(
                instruction = "Plug in a wired 3.5 mm, USB-C, or Bluetooth headset, watch it light up below, then unplug or disconnect it.",
                testTag = "headset_jack_instruction"
            )
        }

        item(key = "jack_devices_panel") {
            Panel(testTag = "headset_jack_devices_panel") {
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
                            icon = Icons.Rounded.SettingsInputComponent,
                            shape = RubidiumShape.CLOVER_4,
                            hue = if (effective.connectedDevices.isNotEmpty()) colors.cleanHue else colors.hardwareHue,
                            size = sizes.shapeTileLarge,
                            contentDescription = "Connected audio devices"
                        )
                        Column {
                            Text(
                                text = "Connected audio devices",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = "${effective.connectedDevices.size}",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("headset_jack_device_count")
                            )
                        }
                    }
                    LabPill(
                        text = if (effective.connectedDevices.isEmpty()) "Waiting" else "Detected",
                        hue = if (effective.connectedDevices.isEmpty()) colors.well else colors.cleanHue
                    )
                }

                Spacer(Modifier.height(spacing.md))

                if (effective.connectedDevices.isEmpty()) {
                    Text(
                        text = "No wired headset, wired headphones, USB headset, or Bluetooth headset detected yet.",
                        style = typography.body,
                        color = colors.muted,
                        modifier = Modifier.testTag("headset_jack_empty_devices")
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        effective.connectedDevices.forEach { dev ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = sizes.minTouchTarget)
                                    .clip(RoundedCornerShape(radii.chip))
                                    .background(colors.well)
                                    .padding(horizontal = spacing.md, vertical = spacing.sm)
                                    .testTag("headset_jack_device_${dev.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.md)
                            ) {
                                SignalDot(
                                    color = colors.cleanHue,
                                    size = sizes.liveDotSize,
                                    modifier = Modifier.testTag("headset_jack_led_${dev.id}")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dev.name,
                                        style = typography.panelTitle,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = dev.kind.label,
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                                LabPill(text = "Active", hue = colors.cleanHue)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "My phone has no 3.5 mm jack",
                    testTag = "headset_jack_no_35mm_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = {
                        triggerHaptic(false)
                        completeTest(
                            status = TestStatus.SKIPPED,
                            note = "My phone has no 3.5 mm jack"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "jack_checklist") {
            SensorChecklistPanel(
                steps = listOf(
                    SensorChecklistStep(
                        id = "plug",
                        label = "Plug in headphones",
                        detail = if (effective.plugDetected) {
                            "Connection event detected"
                        } else {
                            "Connect wired, USB, or Bluetooth headphones"
                        },
                        confirmed = effective.plugDetected
                    ),
                    SensorChecklistStep(
                        id = "unplug",
                        label = "Unplug",
                        detail = if (effective.unplugDetected) {
                            "Disconnect event confirmed"
                        } else {
                            "Unplug or disconnect the headset"
                        },
                        confirmed = effective.unplugDetected
                    )
                ),
                testTagPrefix = "headset_jack"
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.HeadsetAudioTest(
    devicesOverride: List<HeadsetDeviceUi>? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var connectedPairs by remember {
        mutableStateOf(
            if (devicesOverride != null) {
                emptyList<Pair<HeadsetDeviceUi, AudioDeviceInfo>>()
            } else {
                queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_OUTPUTS)
            }
        )
    }
    val availableDevices: List<HeadsetDeviceUi> = devicesOverride ?: connectedPairs.map { it.first }
    var selectedDeviceId by remember(availableDevices) {
        mutableStateOf(
            availableDevices.firstOrNull { it.id == selectedDeviceIdOrNull(availableDevices) }?.id
                ?: availableDevices.firstOrNull()?.id
        )
    }

    var routeMode by remember { mutableStateOf(SpeakerRouteMode.STEREO) }
    var signalKind by remember { mutableStateOf(SpeakerSignalKind.TONE_1KHZ) }
    // Safety rule: starts at 20%
    var targetVolume by remember { mutableFloatStateOf(0.20f) }
    var isPlaying by remember { mutableStateOf(false) }
    var rampProgress by remember { mutableFloatStateOf(0f) }
    var hasPlayedAudio by remember { mutableStateOf(false) }
    val testedModes = remember { mutableStateListOf<SpeakerRouteMode>() }
    var playbackJob by remember { mutableStateOf<Job?>(null) }
    var callBlockedNotice by remember { mutableStateOf(false) }
    // W5.5 — same STREAM_MUSIC volume-0 guard as the speaker test: a
    // silent tone would wrongly Fail the headset. Checked on entry, on
    // resume, and at every Play tap.
    var musicVolumeZero by remember { mutableStateOf(false) }

    fun checkMusicVolume() {
        musicVolumeZero = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
    }

    LaunchedEffect(Unit) { checkMusicVolume() }

    val selectedDeviceInfo = remember(selectedDeviceId, connectedPairs) {
        connectedPairs.firstOrNull { it.first.id == selectedDeviceId }?.second
    }
    val latestRoute by rememberUpdatedState(routeMode)
    val latestSignal by rememberUpdatedState(signalKind)
    val latestVolume by rememberUpdatedState(targetVolume)
    val latestPreferredDevice by rememberUpdatedState(selectedDeviceInfo)

    val stopPlayback: () -> Unit = {
        playbackJob?.cancel()
        playbackJob = null
        isPlaying = false
        rampProgress = 0f
    }

    DisposableEffect(lifecycleOwner, audioManager, devicesOverride) {
        val mainHandler = Handler(Looper.getMainLooper())
        val callback = if (devicesOverride == null && audioManager != null) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    connectedPairs = queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_OUTPUTS)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    connectedPairs = queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_OUTPUTS)
                    if (connectedPairs.none { it.first.id == selectedDeviceId }) {
                        stopPlayback()
                    }
                }
            }
            runCatching { audioManager.registerAudioDeviceCallback(cb, mainHandler) }
            cb
        } else null

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopPlayback()
            } else if (event == Lifecycle.Event.ON_RESUME && devicesOverride == null) {
                connectedPairs = queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_OUTPUTS)
                checkMusicVolume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (callback != null && audioManager != null) {
                runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
            }
            stopPlayback()
        }
    }

    val startPlayback: () -> Unit = {
        stopPlayback()
        val callBusy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        // W5.5 — re-check at tap time: refuse a silent tone.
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
                    getPreferredOutputDevice = { latestPreferredDevice },
                    onRampUpdate = { ramp -> rampProgress = ramp },
                    onExternalStop = {
                        isPlaying = false
                        rampProgress = 0f
                        val busy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
                            audioManager?.mode == AudioManager.MODE_RINGTONE
                        if (busy) callBlockedNotice = true
                    }
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("headset_audio_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        item(key = "headset_audio_warning") {
            Panel(
                hue = colors.well,
                testTag = "headset_audio_volume_warning"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    SignalDot(color = colors.hardwareHue)
                    Text(
                        text = "Ear safety · Starts at 20%",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Headset playback begins at 20% and ramps over 1.5 seconds. Stops immediately on pause, Back, unplug, or incoming calls.",
                    style = typography.body,
                    color = colors.muted
                )
                if (callBlockedNotice) {
                    Spacer(Modifier.height(spacing.sm))
                    LabPill(text = "Paused — phone call active", hue = colors.warn)
                }
                // W5.5 — media volume 0: the tone would be silent.
                if (musicVolumeZero) {
                    Spacer(Modifier.height(spacing.sm))
                    LabPill(
                        text = "Raise your volume — media volume is 0",
                        hue = colors.warn,
                        testTag = "headset_volume_zero_pill"
                    )
                    Spacer(Modifier.height(spacing.sm))
                    InkButton(
                        text = "Raise volume",
                        testTag = "headset_raise_volume_btn",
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

        item(key = "headset_audio_device_picker") {
            Panel(testTag = "headset_audio_device_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Output headset device",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    LabPill(
                        text = if (availableDevices.isEmpty()) "None connected" else "${availableDevices.size} ready",
                        hue = if (availableDevices.isEmpty()) colors.well else colors.cleanHue
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                if (availableDevices.isEmpty()) {
                    Text(
                        text = "Plug in wired/USB headphones or connect a Bluetooth headset to route audio specifically to it.",
                        style = typography.body,
                        color = colors.muted,
                        modifier = Modifier.testTag("headset_audio_no_device_msg")
                    )
                    Spacer(Modifier.height(spacing.sm))
                    InkButton(
                        text = "Open Bluetooth settings",
                        testTag = "headset_audio_bt_settings_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Bluetooth,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                        }
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        availableDevices.forEach { dev ->
                            val selected = dev.id == selectedDeviceId
                            InkButton(
                                text = "${dev.name} (${dev.kind.label})",
                                testTag = "headset_audio_device_btn_${dev.id}",
                                variant = if (selected) InkButtonVariant.INK else InkButtonVariant.QUIET,
                                icon = Icons.Rounded.Headphones,
                                compact = true,
                                onClick = {
                                    triggerHaptic(false)
                                    selectedDeviceId = dev.id
                                }
                            )
                        }
                    }
                }
            }
        }

        item(key = "headset_audio_controls") {
            Panel(testTag = "headset_audio_controls_panel") {
                Text(
                    text = "Channel",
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
                            testTag = "headset_audio_mode_${mode.name.lowercase()}",
                            variant = if (active) InkButtonVariant.INK else InkButtonVariant.QUIET,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                routeMode = mode
                                if (mode !in testedModes && isPlaying) testedModes.add(mode)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(spacing.gap))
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
                    testTagPrefix = "headset_audio_signal"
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
                        modifier = Modifier.testTag("headset_audio_volume_pct")
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                InkSlider(
                    value = targetVolume,
                    // W5.5 — same 80% safety cap as the speaker test;
                    // full-scale tones into earphones are a hearing risk.
                    onValueChange = { targetVolume = it.coerceIn(0.05f, 0.8f) },
                    testTag = "headset_audio_volume_slider",
                    valueRange = 0.05f..0.8f,
                    onColor = colors.hardwareHue
                )
                if (isPlaying && rampProgress < 0.99f) {
                    Spacer(Modifier.height(spacing.xs))
                    SegBar(progress = rampProgress, hue = colors.hardwareHue)
                }

                Spacer(Modifier.height(spacing.gap))
                InkButton(
                    text = if (isPlaying) "Stop headset audio" else "Play to headset",
                    testTag = "headset_audio_play_btn",
                    variant = if (isPlaying) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                    hue = if (isPlaying) null else colors.hardwareHue,
                    icon = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    // W5.5 — blocked while media volume is 0 (silent tone
                    // would wrongly Fail the headset); Stop stays enabled.
                    enabled = (availableDevices.isNotEmpty() || isPlaying) && (isPlaying || !musicVolumeZero),
                    onClick = {
                        triggerHaptic(false)
                        if (isPlaying) stopPlayback() else startPlayback()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "headset_audio_question") {
            Panel(testTag = "headset_audio_question_panel") {
                Text(
                    text = "Did each side play clearly?",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = if (hasPlayedAudio) {
                        "Checked channels: ${testedModes.joinToString(", ") { it.label }.ifEmpty { routeMode.label }}"
                    } else {
                        "Test Stereo, Left, and Right channels on your headset, then answer below."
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
                        text = "No, issue",
                        testTag = "headset_audio_answer_no_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = colors.danger,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            stopPlayback()
                            completeTest(
                                status = TestStatus.FAIL,
                                note = "Headset side audio issue (${routeMode.label})"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Yes, clear",
                        testTag = "headset_audio_answer_yes_btn",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            stopPlayback()
                            completeTest(
                                status = TestStatus.PASS,
                                note = "Headset stereo/L/R clear",
                                measuredValues = mapOf(
                                    "device" to (availableDevices.firstOrNull { it.id == selectedDeviceId }?.name ?: "Headset"),
                                    "routesChecked" to testedModes.joinToString(",") { it.label }.ifEmpty { routeMode.label }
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

private fun selectedDeviceIdOrNull(list: List<HeadsetDeviceUi>): Int? = list.firstOrNull()?.id

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.HeadsetMicrophoneTest(
    devicesOverride: List<HeadsetDeviceUi>? = null,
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

    var inputPairs by remember {
        mutableStateOf(
            if (devicesOverride != null) {
                emptyList<Pair<HeadsetDeviceUi, AudioDeviceInfo>>()
            } else {
                queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_INPUTS)
            }
        )
    }
    val availableInputs = devicesOverride ?: inputPairs.map { it.first }
    var selectedInputId by remember(availableInputs) {
        mutableStateOf(availableInputs.firstOrNull()?.id)
    }
    val selectedInputInfo = remember(selectedInputId, inputPairs) {
        inputPairs.firstOrNull { it.first.id == selectedInputId }?.second
    }

    var isLiveListening by remember { mutableStateOf(false) }
    var isRecording5s by remember { mutableStateOf(false) }
    var isPlayingBack by remember { mutableStateOf(false) }
    var currentRmsDb by remember { mutableFloatStateOf(-60f) }
    var peakDb by remember { mutableFloatStateOf(-60f) }
    var recordPeakDb by remember { mutableFloatStateOf(-60f) }
    var recordProgress by remember { mutableFloatStateOf(0f) }
    var playbackProgress by remember { mutableFloatStateOf(0f) }
    var recordedSamples by remember { mutableStateOf<ShortArray?>(null) }
    var playbackAudible by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var callBlockedNotice by remember { mutableStateOf(false) }

    @SuppressLint("MissingPermission")
    fun stopAllAudio() {
        activeJob?.cancel()
        activeJob = null
        isLiveListening = false
        isRecording5s = false
        isPlayingBack = false
        if (audioManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { audioManager.clearCommunicationDevice() }
            }
            @Suppress("DEPRECATION")
            runCatching { audioManager.stopBluetoothSco() }
        }
    }

    LaunchedEffect(recordPeakDb, playbackAudible) {
        if (recordPeakDb >= AUDIO_MIC_PASS_PEAK_DB && playbackAudible) {
            suggestPass(
                note = String.format(Locale.US, "Headset mic peak %.1f dBFS · playback verified", recordPeakDb),
                measuredValues = mapOf(
                    "peakDb" to String.format(Locale.US, "%.1f dBFS", recordPeakDb),
                    "playbackVerified" to "true"
                )
            )
        }
    }

    DisposableEffect(lifecycleOwner, audioManager, devicesOverride) {
        val mainHandler = Handler(Looper.getMainLooper())
        val callback = if (devicesOverride == null && audioManager != null) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    inputPairs = queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_INPUTS)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    inputPairs = queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_INPUTS)
                }
            }
            runCatching { audioManager.registerAudioDeviceCallback(cb, mainHandler) }
            cb
        } else null

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopAllAudio()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                if (initialPermissionOverride == null) {
                    hasMicPermission = context.hasAllPermissions(requiredPerms)
                }
                if (devicesOverride == null) {
                    inputPairs = queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_INPUTS)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (callback != null && audioManager != null) {
                runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
            }
            stopAllAudio()
            recordedSamples = null
        }
    }

    fun prepareBtScoIfNeeded() {
        val kind = availableInputs.firstOrNull { it.id == selectedInputId }?.kind
        if (kind == HeadsetTransportKind.BLUETOOTH_HEADSET && audioManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val comm = audioManager.availableCommunicationDevices.firstOrNull {
                    it.id == selectedInputId ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (comm != null) {
                    runCatching { audioManager.setCommunicationDevice(comm) }
                }
            } else {
                @Suppress("DEPRECATION")
                runCatching { audioManager.startBluetoothSco() }
            }
        }
    }

    fun toggleLiveMeter() {
        if (isLiveListening) {
            stopAllAudio()
            return
        }
        val busy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (busy) {
            callBlockedNotice = true
            return
        }
        stopAllAudio()
        callBlockedNotice = false
        prepareBtScoIfNeeded()
        isLiveListening = true
        activeJob = scope.launch {
            runMicCaptureLoop(
                context = context,
                maxDurationMs = null,
                audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                preferredInputDevice = selectedInputInfo,
                onLevelFrame = { rms, _ ->
                    currentRmsDb = rms
                    if (rms > peakDb) peakDb = rms
                },
                onRecordingFinished = { _, _ ->
                    isLiveListening = false
                }
            )
        }
    }

    fun startRecord5s() {
        val busy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (busy) {
            callBlockedNotice = true
            return
        }
        stopAllAudio()
        callBlockedNotice = false
        playbackAudible = false
        playbackProgress = 0f
        recordProgress = 0f
        recordPeakDb = -60f
        recordedSamples = null
        prepareBtScoIfNeeded()
        isRecording5s = true
        activeJob = scope.launch {
            runMicCaptureLoop(
                context = context,
                maxDurationMs = 5_000L,
                audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                preferredInputDevice = selectedInputInfo,
                onProgress = { recordProgress = it },
                onLevelFrame = { rms, _ ->
                    currentRmsDb = rms
                    if (rms > peakDb) peakDb = rms
                    if (rms > recordPeakDb) recordPeakDb = rms
                },
                onRecordingFinished = { samples, maxDb ->
                    recordedSamples = samples
                    recordPeakDb = max(recordPeakDb, maxDb)
                    isRecording5s = false
                    recordProgress = 1f
                }
            )
        }
    }

    fun startPlayback() {
        val clip = recordedSamples ?: return
        if (clip.isEmpty()) return
        val busy = audioManager?.mode == AudioManager.MODE_IN_CALL ||
            audioManager?.mode == AudioManager.MODE_RINGTONE
        if (busy) {
            callBlockedNotice = true
            return
        }
        stopAllAudio()
        callBlockedNotice = false
        isPlayingBack = true
        playbackProgress = 0f
        activeJob = scope.launch {
            val outMatch = queryHeadsetDevices(audioManager, AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull()?.second
            val audible = runRecordedPlayback(
                samples = clip,
                preferredOutputDevice = outMatch,
                onProgress = { playbackProgress = it }
            )
            playbackAudible = audible || recordPeakDb >= AUDIO_MIC_AUDIBLE_FLOOR_DB
            isPlayingBack = false
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("headset_mic_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasMicPermission) {
            item(key = "hmic_perm_explainer") {
                ConnectivityPermissionExplainerPanel(
                    permissionLabel = "Microphone",
                    title = "Allow microphone access for headset mic",
                    reason = "Rubidium needs RECORD_AUDIO to capture input specifically from your wired or Bluetooth headset microphone for live metering and 5-second playback. Buffers remain in RAM only.",
                    grantButtonLabel = "Allow microphone access",
                    icon = Icons.Rounded.HeadsetMic,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = { permLauncher.launch(requiredPerms) },
                    onOpenSettings = { context.openAppPermissionSettings() },
                    testTagPrefix = "headset_mic_test"
                )
            }
        } else {
            item(key = "hmic_device_panel") {
                Panel(testTag = "headset_mic_device_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Headset microphone",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        LabPill(
                            text = if (availableInputs.isEmpty()) "None detected" else "${availableInputs.size} mic",
                            hue = if (availableInputs.isEmpty()) colors.well else colors.cleanHue
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    if (availableInputs.isEmpty()) {
                        Text(
                            text = "Plug in a headset with an inline/boom mic or connect a Bluetooth headset with hands-free mic.",
                            style = typography.body,
                            color = colors.muted,
                            modifier = Modifier.testTag("headset_mic_empty_msg")
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            availableInputs.forEach { dev ->
                                val selected = dev.id == selectedInputId
                                InkButton(
                                    text = "${dev.name} (${dev.kind.label})",
                                    testTag = "headset_mic_dev_${dev.id}",
                                    variant = if (selected) InkButtonVariant.INK else InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.HeadsetMic,
                                    compact = true,
                                    onClick = {
                                        triggerHaptic(false)
                                        selectedInputId = dev.id
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "hmic_meter_panel") {
                Panel(testTag = "headset_mic_meter_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live level",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = String.format(Locale.US, "%.1f", currentRmsDb),
                                unit = "dBFS",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("headset_mic_rms_db")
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
                                color = if (peakDb >= AUDIO_MIC_PASS_PEAK_DB) colors.cleanHue else colors.hardwareHue,
                                modifier = Modifier.testTag("headset_mic_peak_db")
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.md))
                    SegmentedDbMeter(
                        levelFraction = ((currentRmsDb + 60f) / 60f).coerceIn(0f, 1f),
                        peakFraction = ((peakDb + 60f) / 60f).coerceIn(0f, 1f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.storageBarHeight)
                            .testTag("headset_mic_level_bar")
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InkButton(
                            text = if (isLiveListening) "Stop live meter" else "Live meter",
                            testTag = "headset_mic_live_btn",
                            variant = if (isLiveListening) InkButtonVariant.INK else InkButtonVariant.QUIET,
                            icon = if (isLiveListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            compact = true,
                            enabled = availableInputs.isNotEmpty() || isLiveListening,
                            onClick = {
                                triggerHaptic(false)
                                toggleLiveMeter()
                            }
                        )
                        InkButton(
                            text = "Reset peak",
                            testTag = "headset_mic_reset_peak_btn",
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
                        LabPill(text = "Paused — phone call active", hue = colors.warn)
                    }
                }
            }

            item(key = "hmic_record_panel") {
                Panel(testTag = "headset_mic_record_panel") {
                    Text(
                        text = "5-second record & playback",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Speak into your headset mic for 5 seconds, then play it back to verify clarity.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))
                    if (isRecording5s || recordProgress > 0f) {
                        SegBar(progress = recordProgress, hue = colors.hardwareHue)
                        Spacer(Modifier.height(spacing.sm))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = if (isRecording5s) "Stop rec" else "Record 5s",
                            testTag = "headset_mic_record_btn",
                            variant = if (isRecording5s) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                            hue = if (isRecording5s) null else colors.hardwareHue,
                            icon = if (isRecording5s) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            enabled = availableInputs.isNotEmpty() || isRecording5s,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                if (isRecording5s) stopAllAudio() else startRecord5s()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val hasClip = recordedSamples?.isNotEmpty() == true
                        InkButton(
                            text = if (isPlayingBack) "Stop play" else "Playback",
                            testTag = "headset_mic_playback_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = if (isPlayingBack) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            enabled = hasClip && !isRecording5s,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                if (isPlayingBack) stopAllAudio() else startPlayback()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (isPlayingBack || playbackAudible) {
                        Spacer(Modifier.height(spacing.sm))
                        SegBar(
                            progress = if (playbackAudible && !isPlayingBack) 1f else playbackProgress,
                            hue = colors.cleanHue
                        )
                    }
                }
            }
        }
    }
}
