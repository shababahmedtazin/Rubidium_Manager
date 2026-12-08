package com.shabab.rubidium

import com.shabab.rubidium.data.real.audio.audioCapabilitiesSummary
import com.shabab.rubidium.data.real.audio.deviceKindLabel
import com.shabab.rubidium.data.real.audio.encodingName
import com.shabab.rubidium.data.real.audio.formatChannelCount
import com.shabab.rubidium.data.real.audio.formatSampleRateHz
import com.shabab.rubidium.data.real.audio.spatializerDetails
import com.shabab.rubidium.data.real.drm.hdcpLevelName
import com.shabab.rubidium.data.real.drm.securityLevelDetail
import com.shabab.rubidium.data.real.drm.securityLevelLabel
import org.junit.Assert.assertEquals
import org.junit.Test

// W5.4 — pure DRM + audio mapper tests. The int constants are the
// AudioDeviceInfo / AudioFormat values verified against android-36.
class DrmAudioMappersTest {

    @Test fun hdcpLevelName_known() {
        assertEquals("HDCP 2.3", hdcpLevelName("HDCP_V2_3"))
        assertEquals("HDCP 2.2", hdcpLevelName("HDCP_V2_2"))
        assertEquals("HDCP 1.4", hdcpLevelName("HDCP_V1"))
        assertEquals("No HDCP", hdcpLevelName("HDCP_NONE"))
        assertEquals("No digital output", hdcpLevelName("HDCP_NO_DIGITAL_OUTPUT"))
    }

    @Test fun hdcpLevelName_missingOrUnknown() {
        assertEquals("—", hdcpLevelName(null))
        assertEquals("—", hdcpLevelName(""))
        assertEquals("HDCP_V9_9", hdcpLevelName("HDCP_V9_9"))
    }

    @Test fun securityLevelDetail_teeOnlyForL1() {
        assertEquals("Hardware TEE", securityLevelDetail("L1"))
        assertEquals("Software", securityLevelDetail("L3"))
        assertEquals("—", securityLevelDetail(null))
        assertEquals("—", securityLevelDetail(""))
    }

    @Test fun securityLevelLabel_fallback() {
        assertEquals("L1", securityLevelLabel("L1"))
        assertEquals("—", securityLevelLabel(null))
    }

    @Test fun formatSampleRateHz_units() {
        assertEquals("48 kHz", formatSampleRateHz(48000))
        assertEquals("44.1 kHz", formatSampleRateHz(44100))
        assertEquals("16 kHz", formatSampleRateHz(16000))
        assertEquals("—", formatSampleRateHz(0))
        assertEquals("8 kHz", formatSampleRateHz(8000))
    }

    @Test fun formatChannelCount_labels() {
        assertEquals("1 channel (Mono)", formatChannelCount(1))
        assertEquals("2 channels (Stereo)", formatChannelCount(2))
        assertEquals("6 channels (5.1)", formatChannelCount(6))
        assertEquals("8 channels (7.1)", formatChannelCount(8))
        assertEquals("—", formatChannelCount(0))
        assertEquals("4 channels", formatChannelCount(4))
    }

    @Test fun deviceKindLabel_knownTypes() {
        assertEquals("Built-in speaker", deviceKindLabel(2, true))
        assertEquals("Built-in earpiece", deviceKindLabel(1, true))
        assertEquals("Built-in microphone", deviceKindLabel(15, false))
        assertEquals("Wired headset", deviceKindLabel(3, true))
        assertEquals("Bluetooth A2DP", deviceKindLabel(8, true))
        assertEquals("USB headset", deviceKindLabel(22, true))
        assertEquals("BLE speaker", deviceKindLabel(27, true))
        assertEquals("HDMI eARC", deviceKindLabel(29, true))
    }

    @Test fun deviceKindLabel_unknownFallsBack() {
        assertEquals("Audio output", deviceKindLabel(999, true))
        assertEquals("Audio input", deviceKindLabel(999, false))
        assertEquals("Unknown audio device", deviceKindLabel(0, true))
    }

    @Test fun encodingName_known() {
        assertEquals("PCM 16-bit", encodingName(2))
        assertEquals("PCM Float", encodingName(4))
        assertEquals("E-AC-3 JOC", encodingName(18))
        assertEquals("Opus", encodingName(20))
        assertEquals("AAC-LC", encodingName(10))
        assertEquals("DTS-HD MA", encodingName(29))
    }

    @Test fun encodingName_unknownIsHex() {
        assertEquals("0x63", encodingName(99))
    }

    @Test fun audioCapabilitiesSummary_joinsKnownParts() {
        assertEquals(
            "48 kHz output · 192 frames/buffer · up to 8 channels",
            audioCapabilitiesSummary(48000, 192, 8)
        )
        assertEquals("48 kHz output", audioCapabilitiesSummary(48000, null, 0))
        assertEquals("—", audioCapabilitiesSummary(null, null, 0))
        assertEquals("192 frames/buffer", audioCapabilitiesSummary(null, 192, 0))
    }

    @Test fun spatializerDetails_states() {
        assertEquals(
            "Multichannel immersive audio · enabled",
            spatializerDetails(available = true, enabled = true, immersiveLevel = 1)
        )
        assertEquals(
            "Multichannel immersive audio · disabled",
            spatializerDetails(available = true, enabled = false, immersiveLevel = 1)
        )
        assertEquals(
            "Spatializer available · enabled",
            spatializerDetails(available = true, enabled = true, immersiveLevel = 0)
        )
        assertEquals(
            "Spatializer not supported on this device",
            spatializerDetails(available = false, enabled = false, immersiveLevel = -1)
        )
    }
}
