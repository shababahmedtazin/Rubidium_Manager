package com.shabab.rubidium.data.real.audio

// W5.4 — pure audio-device helpers, unit-tested. Type and encoding ints
// are the AudioDeviceInfo / AudioFormat constants (verified against
// android-36 with javap); unknown values fall back to a generic label,
// never omitted.

import java.util.Locale

/** Sample rate in Hz → "48 kHz" / "44.1 kHz". */
fun formatSampleRateHz(hz: Int): String = when {
    hz <= 0 -> "—"
    hz >= 1000 && hz % 1000 == 0 -> "${hz / 1000} kHz"
    hz >= 1000 -> "%.1f kHz".format(Locale.US, hz / 1000.0)
    else -> "$hz Hz"
}

/** Channel count → "2 channels (Stereo)", "1 channel (Mono)", … */
fun formatChannelCount(count: Int): String = when (count) {
    0 -> "—"
    1 -> "1 channel (Mono)"
    2 -> "2 channels (Stereo)"
    6 -> "6 channels (5.1)"
    8 -> "8 channels (7.1)"
    else -> "$count channels"
}

/** AudioDeviceInfo type → display label. */
fun deviceKindLabel(type: Int, isSink: Boolean): String = when (type) {
    0 -> "Unknown audio device"
    1 -> "Built-in earpiece"
    2 -> "Built-in speaker"
    3 -> "Wired headset"
    4 -> "Wired headphones"
    5 -> "Line analog"
    6 -> "Line digital"
    7 -> "Bluetooth SCO"
    8 -> "Bluetooth A2DP"
    9 -> "HDMI"
    10 -> "HDMI ARC"
    11 -> "USB device"
    12 -> "USB accessory"
    13 -> "Dock"
    14 -> "FM"
    15 -> "Built-in microphone"
    16 -> "FM tuner"
    17 -> "TV tuner"
    18 -> "Telephony"
    19 -> "Aux line"
    20 -> "IP audio"
    21 -> "Bus"
    22 -> "USB headset"
    23 -> "Hearing aid"
    24 -> "Built-in speaker (safe)"
    25 -> "Remote submix"
    26 -> "BLE headset"
    27 -> "BLE speaker"
    29 -> "HDMI eARC"
    30 -> "BLE broadcast"
    31 -> "Dock analog"
    32 -> "Multichannel group"
    else -> if (isSink) "Audio output" else "Audio input"
}

/** AudioFormat encoding int → display name. */
fun encodingName(encoding: Int): String = when (encoding) {
    1 -> "Default"
    2 -> "PCM 16-bit"
    3 -> "PCM 8-bit"
    4 -> "PCM Float"
    5 -> "AC3"
    6 -> "E-AC-3"
    7 -> "DTS"
    8 -> "DTS-HD"
    9 -> "MP3"
    10 -> "AAC-LC"
    11 -> "AAC HE v1"
    12 -> "AAC HE v2"
    13 -> "IEC61937"
    14 -> "Dolby TrueHD"
    15 -> "AAC-ELD"
    16 -> "AAC-XHE"
    17 -> "AC4"
    18 -> "E-AC-3 JOC"
    19 -> "Dolby MAT"
    20 -> "Opus"
    21 -> "PCM 24-bit packed"
    22 -> "PCM 32-bit"
    27 -> "DTS UHD"
    28 -> "DRA"
    29 -> "DTS-HD MA"
    30 -> "DTS UHD P2"
    31 -> "DSD"
    else -> "0x${encoding.toString(16).uppercase()}"
}

/**
 * Output capabilities summary from AudioManager properties:
 * "48 kHz · 192 frames/buffer · up to 8 channels". Parts that cannot
 * be read are left out; "—" when nothing is known.
 */
fun audioCapabilitiesSummary(
    outputSampleRateHz: Int?,
    framesPerBuffer: Int?,
    maxChannels: Int
): String {
    val parts = mutableListOf<String>()
    if (outputSampleRateHz != null && outputSampleRateHz > 0) {
        parts += "${formatSampleRateHz(outputSampleRateHz)} output"
    }
    if (framesPerBuffer != null && framesPerBuffer > 0) {
        parts += "$framesPerBuffer frames/buffer"
    }
    if (maxChannels > 0) parts += "up to $maxChannels channels"
    return if (parts.isEmpty()) "—" else parts.joinToString(" · ")
}

/** Spatializer details line from the Spatializer state (API 32+). */
fun spatializerDetails(
    available: Boolean,
    enabled: Boolean,
    immersiveLevel: Int
): String = when {
    !available -> "Spatializer not supported on this device"
    immersiveLevel == 1 -> if (enabled) "Multichannel immersive audio · enabled" else "Multichannel immersive audio · disabled"
    immersiveLevel == 0 -> if (enabled) "Spatializer available · enabled" else "Spatializer available · disabled"
    else -> if (enabled) "Spatializer available · enabled" else "Spatializer available · disabled"
}
