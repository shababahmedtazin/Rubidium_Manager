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
            Text(
                text = "AV1, HEVC Main10, AVC, VP9 · Hardware & SW",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        "Audio" -> {
            val audCount = telemetry.codecs.count { !it.isVideo }
            Numeral(text = "$audCount", unit = "audio codecs", size = NumeralSize.TITLE_32, color = fg)
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "AAC, Opus, E-AC-3 JOC, FLAC",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        "Audio devices" -> {
            Numeral(text = "${telemetry.audioDevices.size}", unit = "outputs", size = NumeralSize.TITLE_32, color = fg)
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = if (telemetry.spatializerSupported) "Spatializer active · USB Hi-Res 384 kHz" else "Standard PCM outputs",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        else -> {
            Numeral(text = telemetry.widevineSecurityLevel, unit = "Widevine", size = NumeralSize.TITLE_32, color = fg)
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "${telemetry.widevineMaxHdcp} · ClearKey ready",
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
                                text = "${telemetry.widevineSecurityLevel} (Hardware TEE)",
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

            val q = codecQuery.trim()
            val filtered = telemetry.codecs.filter { codec ->
                val matchesKind = codec.isVideo == isVideoTab
                val matchesRole = when (roleFilter) {
                    CodecRoleFilter.ALL -> true
                    CodecRoleFilter.DECODER -> !codec.isEncoder
                    CodecRoleFilter.ENCODER -> codec.isEncoder
                }
                val matchesHw = when (hwFilter) {
                    CodecHwFilter.ALL -> true
                    CodecHwFilter.HARDWARE -> codec.isHardware
                    CodecHwFilter.SOFTWARE -> !codec.isHardware
                }
                val matchesQuery = q.isEmpty() ||
                    codec.name.contains(q, ignoreCase = true) ||
                    codec.mimeType.contains(q, ignoreCase = true)
                matchesKind && matchesRole && matchesHw && matchesQuery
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
                item(key = "codec_profiles") {
                    Text("Profiles & levels", style = typography.label, color = colors.muted)
                    Spacer(Modifier.height(spacing.xs))
                    ChipFlow(
                        labels = codec.profilesAndLevels,
                        accentColor = colors.hardwareHue,
                        testTagPrefix = "codec_prof"
                    )
                }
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
