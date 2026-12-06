package com.shabab.rubidium.data.real.codecs

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.util.Log
import com.shabab.rubidium.data.model.MediaCodecSpec
import org.json.JSONObject

// W5.3 — real codec enumeration from MediaCodecList. Built once per process
// and cached; every value comes from the device, nothing is invented.
// Aliases are skipped (the canonical codec is listed once). A codec that
// reports neither hardware-accelerated nor software-only is shown as SW —
// on real devices every codec reports one of the two; see docs/blockers.md.
class CodecTelemetryReader(context: Context) {

    private val appContext: Context = context.applicationContext

    private val table: CodecProfileTable by lazy { loadProfileTable(appContext) }

    @Volatile
    private var cached: List<MediaCodecSpec>? = null

    /** All codecs on the device (one row per codec × MIME type). */
    fun readCodecs(): List<MediaCodecSpec> {
        cached?.let { return it }
        val built = runCatching { buildList() }
            .onFailure { Log.w(TAG, "MediaCodecList read failed", it) }
            .getOrDefault(emptyList())
        cached = built
        return built
    }

    private fun buildList(): List<MediaCodecSpec> {
        val list = MediaCodecList(MediaCodecList.ALL_CODECS)
        val out = mutableListOf<MediaCodecSpec>()
        for (info in list.codecInfos) {
            if (info.isAlias) continue
            for (mime in info.supportedTypes) {
                runCatching { buildSpec(info, mime) }.getOrNull()?.let { out += it }
            }
        }
        return out
    }

    private fun buildSpec(info: MediaCodecInfo, mime: String): MediaCodecSpec {
        val caps = info.getCapabilitiesForType(mime)
        val isVideo = mime.startsWith("video/")
        val videoCaps = caps.videoCapabilities
        val audioCaps = caps.audioCapabilities

        val maxResolutionOrRate: String
        val frameRatesOrChannels: String
        val colorFormatsOrPcm: List<String>
        if (isVideo && videoCaps != null) {
            val maxSize = largestSupportedSize { w, h ->
                runCatching { videoCaps.isSizeSupported(w, h) }.getOrDefault(false)
            }
            maxResolutionOrRate = formatMaxResolution(maxSize)
            fun rateAt(w: Int, h: Int): Double? =
                if (runCatching { videoCaps.isSizeSupported(w, h) }.getOrDefault(false)) {
                    runCatching { videoCaps.getSupportedFrameRatesFor(w, h).upper }.getOrNull()
                } else null
            frameRatesOrChannels = formatFrameRateLine(
                rateAt(3840, 2160), rateAt(1920, 1080), rateAt(1280, 720)
            )
            colorFormatsOrPcm = caps.colorFormats.map { colorFormatName(it) }.distinct()
        } else if (!isVideo && audioCaps != null) {
            maxResolutionOrRate = formatMaxSampleRate(audioCaps.supportedSampleRates.toList())
            frameRatesOrChannels = formatChannels(audioCaps.maxInputChannelCount)
            // Android audio decoders output PCM; no API reports the float
            // variant, so only the universally true PCM 16-bit is claimed.
            colorFormatsOrPcm = listOf("PCM 16-bit")
        } else {
            maxResolutionOrRate = "—"
            frameRatesOrChannels = "—"
            colorFormatsOrPcm = emptyList()
        }

        val profilesAndLevels = caps.profileLevels.map { pl ->
            "${profileName(mime, pl.profile, table)} · ${levelName(mime, pl.level, table)}"
        }

        val features = buildList {
            if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_SecurePlayback)) add("Secure playback")
            if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback)) add("Tunneled playback")
            if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)) add("Low latency")
            if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_AdaptivePlayback)) add("Adaptive playback")
            if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_HdrEditing)) add("HDR editing")
            if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_HlgEditing)) add("HLG editing")
            if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_DynamicColorAspects)) add("Dynamic color aspects")
        }

        return MediaCodecSpec(
            id = "${info.name}:$mime",
            name = info.name,
            mimeType = mime,
            isVideo = isVideo,
            isEncoder = info.isEncoder,
            isHardware = info.isHardwareAccelerated,
            isSecureSupported = "Secure playback" in features,
            features = features,
            maxResolutionOrRate = maxResolutionOrRate,
            bitrateRange = if (isVideo && videoCaps != null) {
                formatBitrateRange(videoCaps.bitrateRange.lower, videoCaps.bitrateRange.upper)
            } else if (!isVideo && audioCaps != null) {
                formatBitrateRange(audioCaps.bitrateRange.lower, audioCaps.bitrateRange.upper)
            } else "—",
            frameRatesOrChannels = frameRatesOrChannels,
            profilesAndLevels = profilesAndLevels,
            colorFormatsOrPcm = colorFormatsOrPcm
        )
    }

    companion object {
        private const val TAG = "CodecTelemetryReader"

        /**
         * Parses assets/codec_profiles.json into the lookup table.
         * A missing or malformed asset yields an empty table — the mappers
         * then fall back to hex names instead of dropping values.
         */
        fun loadProfileTable(context: Context): CodecProfileTable {
            return try {
                val json = context.assets.open("codec_profiles.json")
                    .bufferedReader().use { it.readText() }
                val root = JSONObject(json)
                val profiles = mutableMapOf<String, Map<Int, String>>()
                val levels = mutableMapOf<String, Map<Int, String>>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val mime = keys.next()
                    val entry = root.getJSONObject(mime)
                    profiles[mime] = parseIntMap(entry.optJSONObject("profiles"))
                    levels[mime] = parseIntMap(entry.optJSONObject("levels"))
                }
                CodecProfileTable(profiles, levels)
            } catch (e: Exception) {
                Log.w(TAG, "codec_profiles.json unreadable, using hex fallbacks", e)
                CodecProfileTable()
            }
        }

        private fun parseIntMap(obj: JSONObject?): Map<Int, String> {
            if (obj == null) return emptyMap()
            val out = mutableMapOf<Int, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                k.toIntOrNull()?.let { out[it] = obj.optString(k) }
            }
            return out
        }
    }
}
