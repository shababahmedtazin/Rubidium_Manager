package com.shabab.rubidium.data.real.audio

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MicrophoneInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.shabab.rubidium.data.model.AudioOutputDeviceSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// W5.4 — real audio devices from AudioManager. Live plug/unplug updates
// via AudioDeviceCallback: the repository collects [deviceChanges] and
// re-reads on every change. deviceUniqueId is NEVER read (it is a
// persistent identifier); row ids are built from type + address + name.
class AudioDeviceReader(context: Context) {

    private val appContext: Context = context.applicationContext

    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _deviceChanges = MutableStateFlow(0)
    /** Emits (incrementing) on every device add/remove; 0 on collection. */
    val deviceChanges: StateFlow<Int> = _deviceChanges.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            _deviceChanges.value += 1
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            _deviceChanges.value += 1
        }
    }

    private var callbackRegistered = false

    fun registerCallback() {
        val am = audioManager ?: return
        if (callbackRegistered) return
        runCatching {
            am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
            callbackRegistered = true
        }.onFailure { Log.w(TAG, "AudioDeviceCallback registration failed", it) }
    }

    fun unregisterCallback() {
        val am = audioManager ?: return
        if (!callbackRegistered) return
        runCatching {
            am.unregisterAudioDeviceCallback(callback)
            callbackRegistered = false
        }.onFailure { Log.w(TAG, "AudioDeviceCallback unregistration failed", it) }
    }

    /** All output devices, plus built-in and USB microphones as input rows. */
    fun readDevices(): List<AudioOutputDeviceSpec> {
        val am = audioManager ?: return emptyList()
        val devices = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_ALL)
        }.getOrNull() ?: return emptyList()
        val sinks = devices.filter { it.isSink }
        val out = sinks.map { mapDevice(it) }.toMutableList()
        // Microphones as input rows: built-in mics always, plus USB mics
        // that have no sink counterpart (a USB mic with no output).
        val sinkAddresses = sinks.map { it.address }.toSet()
        val microphones = runCatching { am.microphones }.getOrNull() ?: emptyList()
        for (mic in microphones) {
            val info = mic.toAudioDeviceInfo(devices) ?: continue
            val isUsb = info.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                info.type == AudioDeviceInfo.TYPE_USB_HEADSET
            val isBuiltin = info.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
            if (!isBuiltin && !(isUsb && info.address !in sinkAddresses)) continue
            out += mapMicrophone(mic, info)
        }
        return out
    }

    private fun mapDevice(device: AudioDeviceInfo): AudioOutputDeviceSpec {
        val kind = deviceKindLabel(device.type, device.isSink)
        val name = device.productName?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: kind
        return AudioOutputDeviceSpec(
            id = "out:${device.type}:${device.address.ifEmpty { name }}",
            name = name,
            kindLabel = kind,
            sampleRates = device.sampleRates.map { formatSampleRateHz(it) },
            channels = formatChannelCount(device.channelCounts.maxOrNull() ?: 0),
            lowLatency = lowLatencySupported,
            proAudio = proAudioSupported,
            encodingSummary = device.encodings.map { encodingName(it) }
                .distinct().joinToString(", ").ifEmpty { "—" }
        )
    }

    private fun mapMicrophone(mic: MicrophoneInfo, info: AudioDeviceInfo): AudioOutputDeviceSpec {
        val kind = deviceKindLabel(info.type, false)
        val name = mic.description?.trim().takeUnless { it.isNullOrEmpty() }
            ?: info.productName?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
            ?: kind
        return AudioOutputDeviceSpec(
            id = "mic:${info.type}:${mic.address.ifEmpty { name }}",
            name = name,
            kindLabel = "Microphone",
            sampleRates = emptyList(),
            channels = "1 channel (Mono)",
            lowLatency = lowLatencySupported,
            proAudio = proAudioSupported,
            encodingSummary = "PCM 16-bit"
        )
    }

    /** The AudioDeviceInfo backing a MicrophoneInfo, matched by address. */
    private fun MicrophoneInfo.toAudioDeviceInfo(devices: Array<AudioDeviceInfo>): AudioDeviceInfo? {
        val addr = address
        if (addr.isNotEmpty()) {
            devices.firstOrNull { !it.isSink && it.address == addr }?.let { return it }
        }
        // Fallback: the first source whose type matches this mic's type.
        return devices.firstOrNull { !it.isSink && it.type == type }
    }

    /** "48 kHz output · 192 frames/buffer · up to 8 channels". */
    fun readAudioCapabilitiesSummary(): String {
        val am = audioManager ?: return "—"
        val rate = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        val frames = am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
        val maxChannels = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull()?.mapNotNull { it.channelCounts.maxOrNull() }?.maxOrNull() ?: 0
        return audioCapabilitiesSummary(rate, frames, maxChannels)
    }

    /** Spatializer state (API 32+); below 32 it is always unsupported. */
    fun readSpatializer(): Pair<Boolean, String> {
        val am = audioManager ?: return false to "Spatializer not supported on this device"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) {
            return false to "Spatializer needs Android 12L or newer"
        }
        return runCatching {
            val spatializer = am.spatializer
            val available = spatializer.isAvailable
            val details = spatializerDetails(
                available = available,
                enabled = spatializer.isEnabled,
                immersiveLevel = spatializer.immersiveAudioLevel
            )
            available to details
        }.getOrElse {
            Log.w(TAG, "Spatializer read failed", it)
            false to "Spatializer not supported on this device"
        }
    }

    private val lowLatencySupported: Boolean
        get() = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)

    private val proAudioSupported: Boolean
        get() = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)

    companion object {
        private const val TAG = "AudioDeviceReader"
    }
}
