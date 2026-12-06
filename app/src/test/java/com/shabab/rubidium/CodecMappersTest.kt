package com.shabab.rubidium

import com.shabab.rubidium.data.real.codecs.CodecProfileTable
import com.shabab.rubidium.data.real.codecs.colorFormatName
import com.shabab.rubidium.data.real.codecs.formatBitrate
import com.shabab.rubidium.data.real.codecs.formatBitrateRange
import com.shabab.rubidium.data.real.codecs.formatChannels
import com.shabab.rubidium.data.real.codecs.formatFrameRateLine
import com.shabab.rubidium.data.real.codecs.formatMaxResolution
import com.shabab.rubidium.data.real.codecs.formatMaxSampleRate
import com.shabab.rubidium.data.real.codecs.largestSupportedSize
import com.shabab.rubidium.data.real.codecs.levelName
import com.shabab.rubidium.data.real.codecs.matchesCodecFilter
import com.shabab.rubidium.data.real.codecs.profileName
import com.shabab.rubidium.data.real.codecs.vendorTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// W5.3 — pure codec mapper tests. The table below mirrors the shape of
// assets/codec_profiles.json; the full asset is validated by JSON parsing.
class CodecMappersTest {

    private val table = CodecProfileTable(
        profiles = mapOf(
            "video/avc" to mapOf(1 to "Baseline", 2 to "Main", 8 to "High", 16 to "High 10"),
            "video/hevc" to mapOf(1 to "Main", 2 to "Main 10")
        ),
        levels = mapOf(
            "video/avc" to mapOf(1 to "Level 1", 256 to "Level 3"),
            "video/hevc" to mapOf(65536 to "Level 5.1 Main Tier", 131072 to "Level 5.1 High Tier")
        )
    )

    @Test fun profileName_known() {
        assertEquals("High", profileName("video/avc", 8, table))
        assertEquals("Main 10", profileName("video/hevc", 2, table))
    }

    @Test fun profileName_unknownIsHexFallbackNeverOmitted() {
        assertEquals("profile 0x3E7", profileName("video/avc", 999, table))
        assertEquals("profile 0x10", profileName("video/mp4v-es", 16, table))
    }

    @Test fun levelName_known() {
        assertEquals("Level 5.1 Main Tier", levelName("video/hevc", 65536, table))
        assertEquals("Level 3", levelName("video/avc", 256, table))
    }

    @Test fun levelName_unknownIsHexFallback() {
        assertEquals("level 0xFFFF", levelName("video/hevc", 0xFFFF, table))
    }

    @Test fun colorFormatName_common() {
        assertEquals("YUV420 Planar", colorFormatName(19))
        assertEquals("YUV420 Semi-Planar", colorFormatName(21))
        assertEquals("Surface", colorFormatName(2130708361))
        assertEquals("YUV420 Flexible", colorFormatName(2135033992))
        assertEquals("ABGR2101010 32-bit (10-bit)", colorFormatName(2130750114))
        assertEquals("YUV420 Semi-Planar (QCOM)", colorFormatName(2141391872))
    }

    @Test fun colorFormatName_unknownIsHex() {
        assertEquals("0x1E240", colorFormatName(123456))
    }

    @Test fun largestSupportedSize_ladder() {
        val isSupported: (Int, Int) -> Boolean = { w, h -> w <= 1920 && h <= 1080 }
        assertEquals(1920 to 1080, largestSupportedSize(isSupported))
        assertNull(largestSupportedSize { _, _ -> false })
        assertEquals(7680 to 4320, largestSupportedSize { _, _ -> true })
    }

    @Test fun formatMaxResolution_labels() {
        assertEquals("3840 × 2160 (4K UHD)", formatMaxResolution(3840 to 2160))
        assertEquals("1920 × 1080 (FHD)", formatMaxResolution(1920 to 1080))
        assertEquals("—", formatMaxResolution(null))
        assertEquals("1024 × 768", formatMaxResolution(1024 to 768))
    }

    @Test fun formatBitrate_units() {
        assertEquals("120 Mbps", formatBitrate(120_000_000))
        assertEquals("1.5 Mbps", formatBitrate(1_500_000))
        assertEquals("256 kbps", formatBitrate(256_000))
        assertEquals("500 bps", formatBitrate(500))
    }

    @Test fun formatBitrateRange_forms() {
        assertEquals("1 kbps – 120 Mbps", formatBitrateRange(1000, 120_000_000))
        assertEquals("up to 48 Mbps", formatBitrateRange(0, 48_000_000))
        assertEquals("—", formatBitrateRange(0, 0))
    }

    @Test fun formatFrameRateLine_parts() {
        assertEquals("Up to 60 fps @ 4K · 120 fps @ 1080p", formatFrameRateLine(60.0, 120.0, null))
        assertEquals("Up to 30 fps @ 720p", formatFrameRateLine(null, null, 30.0))
        assertEquals("—", formatFrameRateLine(null, null, null))
    }

    @Test fun formatMaxSampleRate_andChannels() {
        assertEquals("48 kHz max sample rate", formatMaxSampleRate(listOf(44100, 48000)))
        assertEquals("—", formatMaxSampleRate(emptyList()))
        assertEquals("Up to 8 channels", formatChannels(8))
        assertEquals("—", formatChannels(0))
    }

    @Test fun vendorTag_fromCodecName() {
        assertEquals("Qualcomm", vendorTag("c2.qti.av1.decoder"))
        assertEquals("MediaTek", vendorTag("c2.mtk.hevc.decoder"))
        assertEquals("AOSP", vendorTag("c2.android.avc.decoder"))
        assertEquals("Samsung Exynos", vendorTag("c2.exynos.vp9.decoder"))
        assertEquals("", vendorTag("unknown.codec"))
    }

    @Test fun matchesCodecFilter_rolesAndHw() {
        // c2.qti.av1.decoder, video decoder, hardware
        assertTrue(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "", null, null, null))
        assertTrue(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "", true, null, null))
        assertFalse(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "", false, null, null))
        assertFalse(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "", null, true, null))
        assertTrue(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "", null, false, true))
        assertFalse(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "", null, null, false))
    }

    @Test fun matchesCodecFilter_queryMatchesNameMimeVendor() {
        assertTrue(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "av1", null, null, null))
        assertTrue(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "qualcomm", null, null, null))
        assertTrue(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "video/av01", null, null, null))
        assertFalse(matchesCodecFilter("c2.qti.av1.decoder", "video/av01", true, false, true, "opus", null, null, null))
    }
}
