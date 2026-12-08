package com.shabab.rubidium.ui.lab.modules

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.AudioOutputDeviceSpec
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.MediaCodecSpec
import com.shabab.rubidium.data.real.codecs.matchesCodecFilter
import com.shabab.rubidium.data.real.drm.securityLevelDetail
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow

enum class CodecRoleFilter(val label: String) {
    ALL("All"),
    DECODER("Decoder"),
    ENCODER("Encoder")
}

enum class CodecHwFilter(val label: String) {
    ALL("All"),
    HARDWARE("Hardware"),
    SOFTWARE("Software")
}

@Composable
fun CodecsDrmPlateHero(
    telemetry: CodecsDrmTelemetry,
    activeTab: String,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current

    if (availability is LabAvailability.Unsupported) {
        Numeral(text = "—", size = NumeralSize.TITLE_32, color = fg)
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Not on this device",
            style = typography.label,
            color = colors.mutedOn(colors.hardwareHue, fg)
        )
        return
    }

    when (activeTab) {
        "Video" -> {
            val vidCount = telemetry.codecs.count { it.isVideo }
            Numeral(text = "$vidCount", unit = "video codecs", size = NumeralSize.TITLE_32, color = fg)
            Spacer(Modifier.height(spacing.xs))
            // W5.3 — key formats actually present as hardware decoders,
            // instead of the hardcoded claim.
            val keyFormats = listOf(
                "video/av01" to "AV1",
                "video/hevc" to "HEVC",
                "video/avc" to "AVC",
                "video/x-vnd.on2.vp9" to "VP9",
                "video/dolby-vision" to "Dolby Vision"
            )
            val hwDecoders = keyFormats.mapNotNull { (mime, label) ->
                val hwDec = telemetry.codecs.filter {
                    it.mimeType == mime && !it.isEncoder && it.isHardware
                }
                if (hwDec.isEmpty()) null
                else if (mime == "video/hevc" && hwDec.any { c ->
                        c.profilesAndLevels.any { it.contains("Main 10") }
                    }) "HEVC Main10"
                else label
            }
            Text(
                text = if (hwDecoders.isEmpty()) "No hardware video decoders"
                else "${hwDecoders.joinToString(" · ")} · HW decode",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        "Audio" -> {
            val audCount = telemetry.codecs.count { !it.isVideo }
            Numeral(text = "$audCount", unit = "audio codecs", size = NumeralSize.TITLE_32, color = fg)
            Spacer(Modifier.height(spacing.xs))
            // W5.3 — audio formats actually present as decoders.
            val audioFormats = listOf(
                "audio/mp4a-latm" to "AAC",
                "audio/opus" to "Opus",
                "audio/eac3" to "E-AC-3",
                "audio/flac" to "FLAC",
                "audio/mpeg" to "MP3",
                "audio/vorbis" to "Vorbis",
                "audio/3gpp" to "AMR",
                "audio/amr-wb" to "AMR-WB"
            )
            val present = audioFormats.filter { (mime, _) ->
                telemetry.codecs.any { it.mimeType == mime && !it.isEncoder }
            }.map { it.second }
            Text(
                text = if (present.isEmpty()) "No audio decoders"
                else present.joinToString(" · "),
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        "Audio devices" -> {
            Numeral(text = "${telemetry.audioDevices.size}", unit = "outputs", size = NumeralSize.TITLE_32, color = fg)
            Spacer(Modifier.height(spacing.xs))
            // W5.4 — the "USB Hi-Res 384 kHz" claim was fake; until W5.4
            // reads real audio devices only the spatializer state is shown.
            Text(
                text = if (telemetry.spatializerSupported) "Spatializer active" else "Standard PCM outputs",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        else -> {
            Numeral(text = telemetry.widevineSecurityLevel, unit = "Widevine", size = NumeralSize.TITLE_32, color = fg)
            Spacer(Modifier.height(spacing.xs))
            // W5.4 — ClearKey status is real now, not a hardcoded claim.
            Text(
                text = "${telemetry.widevineMaxHdcp} · ClearKey ${telemetry.clearKeyStatus}",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.codecsDrmModuleItems(
    telemetry: CodecsDrmTelemetry,
    activeTab: String,
    codecQuery: String,
    roleFilter: CodecRoleFilter,
    hwFilter: CodecHwFilter,
    onQueryChange: (String) -> Unit,
    onSelectRoleFilter: (CodecRoleFilter) -> Unit,
    onSelectHwFilter: (CodecHwFilter) -> Unit,
    onSelectCodec: (MediaCodecSpec) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (telemetry.availability is LabAvailability.Unsupported) return

    when (activeTab) {
        "DRM" -> {
            item(key = "drm_widevine") {
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing
                val typography = RubidiumTheme.typography

                SpecGroup(
                    title = "Widevine CDM",
                    infoTitle = "Widevine L1 vs L3",
                    infoBody = "L1 decrypts keys and decodes frames inside hardware TEE so HD/4K DRM video streams play properly.",
                    onOpenInfo = onOpenInfo,
                    testTag = "drm_widevine_group"
                ) {
                    SpecRow("Vendor", telemetry.widevineVendor, testTag = "drm_wv_vendor", availability = telemetry.availability, onCopyFeedback = onShowToast)
                    DrmDivider()
                    SpecRow("Version", telemetry.widevineVersion, testTag = "drm_wv_version", availability = telemetry.availability, onCopyFeedback = onShowToast)
                    DrmDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.sm, vertical = spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Security level", style = typography.label, color = colors.muted)
                            Text(
                                // W5.4 — "(Hardware TEE)" only for L1; L3 is
                                // software, and an absent Widevine has no detail.
                                text = run {
                                    val detail = securityLevelDetail(telemetry.widevineSecurityLevel)
                                    if (detail == "—") telemetry.widevineSecurityLevel
                                    else "${telemetry.widevineSecurityLevel} ($detail)"
                                },
                                style = typography.body,
                                color = colors.ink
                            )
                        }
                        Spacer(Modifier.width(spacing.sm))
                        LabPill(
                            text = telemetry.widevineSecurityLevel,
                            hue = if (telemetry.widevineSecurityLevel == "L1") colors.cleanHue else colors.filesHue,
                            testTag = "drm_widevine_level_pill"
                        )
                    }
                    DrmDivider()
                    SpecRow("System ID", telemetry.widevineSystemId, testTag = "drm_wv_sysid", availability = telemetry.availability, onCopyFeedback = onShowToast)
                    DrmDivider()
                    SpecRow(
                        label = "Max HDCP level",
                        value = telemetry.widevineMaxHdcp,
                        testTag = "drm_wv_hdcp",
                        availability = telemetry.availability,
                        isLimitedAffected = true,
                        onCopyFeedback = onShowToast
                    )
                }
            }

            item(key = "drm_clearkey_playready") {
                SpecGroup(
                    title = "Additional CDMs",
                    testTag = "drm_other_cdms_group"
                ) {
                    SpecRow("ClearKey CDM", "${telemetry.clearKeyVersion} · ${telemetry.clearKeyStatus}", testTag = "drm_clearkey_row", availability = telemetry.availability, onCopyFeedback = onShowToast)
                    DrmDivider()
                    SpecRow(
                        label = "PlayReady CDM",
                        value = telemetry.playReadyStatus ?: "",
                        testTag = "drm_playready_row",
                        availability = telemetry.availability,
                        isUnsupportedRow = telemetry.playReadyStatus == null,
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }

        "Audio devices" -> {
            // W5.4 — real output capabilities (sample rate, buffer, channels).
            item(key = "aud_capabilities") {
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing
                val typography = RubidiumTheme.typography
                Panel(testTag = "aud_capabilities_panel") {
                    Text("Audio capabilities", style = typography.panelTitle, color = colors.ink)
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = telemetry.audioCapabilitiesSummary,
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }

            item(key = "aud_spatializer") {
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing
                val typography = RubidiumTheme.typography
                Panel(testTag = "aud_spatializer_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Spatializer", style = typography.panelTitle, color = colors.ink)
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = telemetry.spatializerDetails,
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        Spacer(Modifier.width(spacing.sm))
                        LabPill(
                            text = if (telemetry.spatializerSupported) "Supported" else "Unavailable",
                            hue = if (telemetry.spatializerSupported) colors.cleanHue else colors.muted,
                            testTag = "aud_spatializer_pill"
                        )
                    }
                }
            }

            items(telemetry.audioDevices, key = { it.id }) { dev ->
                AudioOutputDeviceCard(device = dev, onShowToast = onShowToast)
            }
        }

        else -> {
            // "Video" or "Audio"
            val isVideoTab = activeTab != "Audio"
            item(key = "codecs_filter_controls") {
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing

                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    RubidiumSearchBar(
                        query = codecQuery,
                        onQueryChange = onQueryChange,
                        placeholder = "Search ${if (isVideoTab) "video" else "audio"} codecs or MIME",
                        inputTestTag = "codecs_search_input",
                        accentColor = colors.hardwareHue,
                        suggestions = if (isVideoTab) listOf("av1", "hevc", "avc", "vp9") else listOf("aac", "opus", "flac", "eac3")
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        items(listOf(CodecRoleFilter.DECODER, CodecRoleFilter.ENCODER), key = { it.name }) { role ->
                            Chip(
                                label = role.label,
                                selected = roleFilter == role,
                                selectedColor = colors.hardwareHue,
                                testTag = "codecs_filter_${role.name.lowercase()}",
                                onClick = {
                                    onSelectRoleFilter(if (roleFilter == role) CodecRoleFilter.ALL else role)
                                }
                            )
                        }
                        items(listOf(CodecHwFilter.HARDWARE, CodecHwFilter.SOFTWARE), key = { it.name }) { hw ->
                            Chip(
                                label = hw.label,
                                selected = hwFilter == hw,
                                selectedColor = colors.hardwareHue,
                                testTag = "codecs_filter_${hw.name.lowercase()}",
                                onClick = {
                                    onSelectHwFilter(if (hwFilter == hw) CodecHwFilter.ALL else hw)
                                }
                            )
                        }
                    }
                }
            }

            val filtered = telemetry.codecs.filter { codec ->
                // W5.3 — the filter predicate lives in data.real.codecs and
                // is unit-tested (CodecMappersTest); the query also matches
                // the vendor tag, e.g. "Qualcomm" for c2.qti.*.
                matchesCodecFilter(
                    name = codec.name,
                    mimeType = codec.mimeType,
                    isVideo = codec.isVideo,
                    isEncoder = codec.isEncoder,
                    isHardware = codec.isHardware,
                    query = codecQuery,
                    wantVideo = isVideoTab,
                    wantEncoder = when (roleFilter) {
                        CodecRoleFilter.ALL -> null
                        CodecRoleFilter.DECODER -> false
                        CodecRoleFilter.ENCODER -> true
                    },
                    wantHardware = when (hwFilter) {
                        CodecHwFilter.ALL -> null
                        CodecHwFilter.HARDWARE -> true
                        CodecHwFilter.SOFTWARE -> false
                    }
                )
            }

            if (filtered.isEmpty()) {
                item(key = "codecs_empty") {
                    EmptyState(
                        title = "No matching codecs",
                        subtitle = "Clear filters or search another MIME type.",
                        accentColor = RubidiumTheme.colors.hardwareHue,
                        actionLabel = "Reset filters",
                        onAction = {
                            onQueryChange("")
                            onSelectRoleFilter(CodecRoleFilter.ALL)
                            onSelectHwFilter(CodecHwFilter.ALL)
                        }
                    )
                }
            } else {
                items(filtered, key = { it.id }) { codec ->
                    CodecListRowCard(
                        codec = codec,
                        onClick = { onSelectCodec(codec) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodecListRowCard(
    codec: MediaCodecSpec,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(
        testTag = "codec_row_${codec.id}",
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = codec.name,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${codec.mimeType} · ${if (codec.isEncoder) "Encoder" else "Decoder"}",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                LabPill(
                    text = if (codec.isHardware) "HW" else "SW",
                    hue = if (codec.isHardware) colors.hardwareHue else colors.filesHue
                )
                if (codec.isSecureSupported) {
                    LabPill(text = "Secure", hue = colors.cleanHue)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioOutputDeviceCard(
    device: AudioOutputDeviceSpec,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "aud_dev_${device.id}") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${device.channels} · ${device.encodingSummary}",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Spacer(Modifier.width(spacing.sm))
            LabPill(text = device.kindLabel, hue = colors.hardwareHue)
        }
        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            LabPill(
                text = if (device.lowLatency) "Low latency: Yes" else "Low latency: No",
                hue = if (device.lowLatency) colors.cleanHue else colors.well
            )
            LabPill(
                text = if (device.proAudio) "Pro audio: Yes" else "Pro audio: No",
                hue = if (device.proAudio) colors.appsHue else colors.well
            )
        }
        Spacer(Modifier.height(spacing.sm))
        // W5.4 — microphone rows have no sample rates; hide the section
        // instead of showing a dangling label.
        if (device.sampleRates.isNotEmpty()) {
            Text("Sample rates", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            ChipFlow(
                labels = device.sampleRates,
                accentColor = colors.hardwareHue,
                testTagPrefix = "aud_rates_${device.id}",
                onChipClick = { rate -> onShowToast("${device.name}: $rate supported") }
            )
        }
    }
}

@Composable
fun CodecDetailSheet(
    codec: MediaCodecSpec,
    onDismiss: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    BackHandler(onBack = onDismiss)

    Sheet(
        onDismiss = onDismiss,
        title = codec.name,
        subtitle = "${codec.mimeType} · ${if (codec.isHardware) "Hardware" else "Software"} ${if (codec.isEncoder) "Encoder" else "Decoder"}",
        accentColor = colors.hardwareHue
    ) {
        Column(modifier = Modifier.testTag("codec_detail_sheet")) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                item(key = "codec_specs") {
                    Panel {
                        SpecRow(
                            label = if (codec.isVideo) "Max resolution" else "Max sample rate",
                            value = codec.maxResolutionOrRate,
                            onCopyFeedback = onShowToast
                        )
                        DrmDivider()
                        SpecRow("Bitrate range", codec.bitrateRange, onCopyFeedback = onShowToast)
                        DrmDivider()
                        SpecRow(
                            label = if (codec.isVideo) "Frame rates" else "Channel layout",
                            value = codec.frameRatesOrChannels,
                            onCopyFeedback = onShowToast
                        )
                    }
                }
                // Meticulous fix: a codec reporting no profiles or no
                // color formats showed a dangling section label — hide
                // empty sections instead of implying data exists.
                if (codec.profilesAndLevels.isNotEmpty()) {
                    item(key = "codec_profiles") {
                        Text("Profiles & levels", style = typography.label, color = colors.muted)
                        Spacer(Modifier.height(spacing.xs))
                        ChipFlow(
                            labels = codec.profilesAndLevels,
                            accentColor = colors.hardwareHue,
                            testTagPrefix = "codec_prof"
                        )
                    }
                }
                if (codec.colorFormatsOrPcm.isNotEmpty()) {
                    item(key = "codec_colors") {
                        Text(
                            text = if (codec.isVideo) "Color formats" else "PCM formats",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.xs))
                        ChipFlow(
                            labels = codec.colorFormatsOrPcm,
                            accentColor = colors.hardwareHue,
                            testTagPrefix = "codec_color"
                        )
                    }
                }
                // W5.3 — capability features (tunneled, low latency, …).
                if (codec.features.isNotEmpty()) {
                    item(key = "codec_features") {
                        Text("Features", style = typography.label, color = colors.muted)
                        Spacer(Modifier.height(spacing.xs))
                        ChipFlow(
                            labels = codec.features,
                            accentColor = colors.hardwareHue,
                            testTagPrefix = "codec_feat"
                        )
                    }
                }
            }
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Close",
                testTag = "codec_sheet_close_btn",
                variant = InkButtonVariant.INK,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DrmDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
