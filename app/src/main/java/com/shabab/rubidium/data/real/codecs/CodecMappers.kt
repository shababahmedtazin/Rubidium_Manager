package com.shabab.rubidium.data.real.codecs

// W5.3 — pure codec helpers, unit-tested. Everything here is derived from
// the MediaCodecInfo constants; the profile/level names come from
// assets/codec_profiles.json (parsed by CodecTelemetryReader) so an unknown
// value is displayed as a hex fallback instead of being dropped.

import java.util.Locale

/** Profile/level name tables keyed by MIME type, parsed from codec_profiles.json. */
data class CodecProfileTable(
    val profiles: Map<String, Map<Int, String>> = emptyMap(),
    val levels: Map<String, Map<Int, String>> = emptyMap()
)

/** Pretty name for a codec profile; never omits an unknown value. */
fun profileName(mimeType: String, profile: Int, table: CodecProfileTable): String =
    table.profiles[mimeType]?.get(profile)
        ?: "profile 0x${profile.toString(16).uppercase()}"

/** Pretty name for a codec level; never omits an unknown value. */
fun levelName(mimeType: String, level: Int, table: CodecProfileTable): String =
    table.levels[mimeType]?.get(level)
        ?: "level 0x${level.toString(16).uppercase()}"

/**
 * Color-format names for the formats a real device reports. Vendor formats
 * (QCOM/TI) are named so they are not mistaken for generic YUV.
 * Unknown formats fall back to their hex value, never omitted.
 */
fun colorFormatName(format: Int): String = when (format) {
    1 -> "Monochrome"
    2 -> "RGB332 8-bit"
    3 -> "RGB444 12-bit"
    4 -> "ARGB4444 16-bit"
    5 -> "ARGB1555 16-bit"
    6 -> "RGB565 16-bit"
    7 -> "BGR565 16-bit"
    8 -> "RGB666 18-bit"
    9 -> "ARGB1665 18-bit"
    10 -> "ARGB1666 19-bit"
    11 -> "RGB888 24-bit"
    12 -> "BGR888 24-bit"
    13 -> "ARGB1887 24-bit"
    14 -> "ARGB1888 25-bit"
    15 -> "BGRA8888 32-bit"
    16 -> "ARGB8888 32-bit"
    17 -> "YUV411 Planar"
    18 -> "YUV411 Packed Planar"
    19 -> "YUV420 Planar"
    20 -> "YUV420 Packed Planar"
    21 -> "YUV420 Semi-Planar"
    25 -> "YCbYCr"
    26 -> "YCrYCb"
    27 -> "CbYCrY"
    28 -> "CrYCbY"
    30 -> "Raw Bayer 8-bit"
    31 -> "Raw Bayer 10-bit"
    32 -> "Raw Bayer 8-bit compressed"
    33 -> "L2"
    34 -> "L4"
    35 -> "L8"
    36 -> "L16"
    37 -> "L24"
    38 -> "L32"
    39 -> "YUV420 Packed Semi-Planar"
    41 -> "BGR666 18-bit"
    42 -> "ARGB6666 24-bit"
    43 -> "ABGR6666 24-bit"
    2130706688 -> "YUV420 Packed Semi-Planar (TI)"
    2130708361 -> "Surface"
    2130710294 -> "ABGR Float 64-bit"
    2130747392 -> "ABGR8888 32-bit"
    2130750114 -> "ABGR2101010 32-bit (10-bit)"
    2134288520 -> "RGBA Flexible"
    2134292616 -> "RGB Flexible"
    2135033992 -> "YUV420 Flexible"
    2141391872 -> "YUV420 Semi-Planar (QCOM)"
    else -> "0x${format.toUInt().toString(16).uppercase()}"
}

/** Resolution ladder for the max-decode check, largest first. */
val RESOLUTION_LADDER: List<Pair<Int, Int>> = listOf(
    7680 to 4320,
    3840 to 2160,
    2560 to 1440,
    1920 to 1080,
    1280 to 720,
    854 to 480,
    640 to 480,
    320 to 240
)

private fun resolutionLabel(width: Int, height: Int): String = when (width to height) {
    7680 to 4320 -> "8K UHD"
    3840 to 2160 -> "4K UHD"
    2560 to 1440 -> "QHD"
    1920 to 1080 -> "FHD"
    1280 to 720 -> "HD"
    854 to 480 -> "SD"
    640 to 480 -> "VGA"
    320 to 240 -> "QVGA"
    else -> ""
}

/** Largest ladder size the codec reports as supported, or null. */
fun largestSupportedSize(isSupported: (Int, Int) -> Boolean): Pair<Int, Int>? =
    RESOLUTION_LADDER.firstOrNull { (w, h) -> isSupported(w, h) }

/** "3840 × 2160 (4K UHD)" or "—" when the codec reports no supported size. */
fun formatMaxResolution(size: Pair<Int, Int>?): String {
    if (size == null) return "—"
    val label = resolutionLabel(size.first, size.second)
    return if (label.isEmpty()) "${size.first} × ${size.second}"
    else "${size.first} × ${size.second} ($label)"
}

/** Bitrate in bps → "120 Mbps" / "256 kbps" / "500 bps". */
fun formatBitrate(bps: Int): String = when {
    bps >= 1_000_000 -> {
        val mbps = bps / 1_000_000.0
        val trimmed = if (mbps == mbps.toInt().toDouble()) "${mbps.toInt()}" else "%.1f".format(Locale.US, mbps)
        "$trimmed Mbps"
    }
    bps >= 1_000 -> "${bps / 1_000} kbps"
    else -> "$bps bps"
}

/** Bitrate range → "1 kbps – 120 Mbps", "up to 48 Mbps" or "—". */
fun formatBitrateRange(minBps: Int, maxBps: Int): String = when {
    maxBps <= 0 -> "—"
    minBps <= 0 -> "up to ${formatBitrate(maxBps)}"
    else -> "${formatBitrate(minBps)} – ${formatBitrate(maxBps)}"
}

/** "Up to 60 fps @ 4K · 120 fps @ 1080p" from the per-size frame-rate caps. */
fun formatFrameRateLine(rate4k: Double?, rate1080: Double?, rate720: Double?): String {
    val parts = listOfNotNull(
        rate4k?.let { "%.0f fps @ 4K".format(Locale.US, it) },
        rate1080?.let { "%.0f fps @ 1080p".format(Locale.US, it) },
        rate720?.let { "%.0f fps @ 720p".format(Locale.US, it) }
    )
    return if (parts.isEmpty()) "—" else "Up to ${parts.joinToString(" · ")}"
}

/** Audio: "48 kHz max sample rate" from the supported sample rates. */
fun formatMaxSampleRate(rates: Collection<Int>): String {
    val max = rates.maxOrNull() ?: return "—"
    return if (max >= 1000) "${max / 1000} kHz max sample rate" else "$max Hz max sample rate"
}

/** Audio: "Up to 8 channels". */
fun formatChannels(maxChannels: Int): String =
    if (maxChannels > 0) "Up to $maxChannels channels" else "—"

/**
 * Vendor tag from the codec name, so search matches "Qualcomm" for
 * c2.qti.* and "MediaTek" for c2.mtk.*. Empty when the vendor is unknown.
 */
fun vendorTag(codecName: String): String {
    val lower = codecName.lowercase()
    return when {
        "qti" in lower -> "Qualcomm"
        "mtk" in lower || "mediatek" in lower -> "MediaTek"
        "exynos" in lower -> "Samsung Exynos"
        "samsung" in lower -> "Samsung"
        "google" in lower -> "Google"
        "c2.android" in lower || "omx.google" in lower -> "AOSP"
        else -> ""
    }
}

/**
 * Filter predicate for the codec list. A null want* means "any".
 * The query matches the codec name, MIME type, or vendor tag.
 */
fun matchesCodecFilter(
    name: String,
    mimeType: String,
    isVideo: Boolean,
    isEncoder: Boolean,
    isHardware: Boolean,
    query: String,
    wantVideo: Boolean?,
    wantEncoder: Boolean?,
    wantHardware: Boolean?
): Boolean {
    if (wantVideo != null && isVideo != wantVideo) return false
    if (wantEncoder != null && isEncoder != wantEncoder) return false
    if (wantHardware != null && isHardware != wantHardware) return false
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    if (name.lowercase().contains(q)) return true
    if (mimeType.lowercase().contains(q)) return true
    val vendor = vendorTag(name)
    if (vendor.isNotEmpty() && vendor.lowercase().contains(q)) return true
    return false
}
