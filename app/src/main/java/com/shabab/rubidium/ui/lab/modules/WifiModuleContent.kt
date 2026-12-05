package com.shabab.rubidium.ui.lab.modules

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.WifiNetworkEntry
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

private val wifiBandOptions = listOf("2.4 GHz", "5 GHz", "6 GHz")

@Composable
fun WifiPlateHero(
    wifi: WifiTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported
    val isLimited = availability is LabAvailability.Limited

    if (isUnsupported) {
        Numeral(text = "—", size = NumeralSize.TITLE_32, color = fg)
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Not on this device",
            style = typography.label,
            color = colors.mutedOn(colors.hardwareHue, fg)
        )
        return
    }

    val networkLabel = when {
        !wifi.hasNearbyPermission -> "Connected network (grant permission)"
        isLimited -> "•••• •••• (Limited)"
        else -> wifi.connectedSsid
    }

    Text(
        text = networkLabel,
        style = typography.panelTitle,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("wifi_hero_ssid")
    )
    Spacer(Modifier.height(spacing.xs))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Numeral(
            text = if (isLimited) "—" else "${wifi.rssiDbm}",
            unit = if (isLimited) null else "dBm",
            size = NumeralSize.TITLE_32,
            color = fg
        )
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = "${wifi.wifiStandard} · ${wifi.txLinkMbps} Mbps",
            style = typography.label,
            color = colors.mutedOn(colors.hardwareHue, fg),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(spacing.sm))
    SegBar(
        progress = if (isLimited) 0.5f else wifi.qualityFraction,
        hue = fg,
        height = sizes.miniBarHeight,
        trackColor = fg.copy(alpha = 0.24f)
    )
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.wifiModuleItems(
    wifi: WifiTelemetry,
    selectedChannelBand: String,
    onSelectChannelBand: (String) -> Unit,
    onGrantPermission: () -> Unit,
    onScan: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit,
    isPaused: Boolean = false,
    samplingRate: LabSamplingRate = LabSamplingRate.S_1,
    onTogglePaused: () -> Unit = {},
    onSelectSamplingRate: (LabSamplingRate) -> Unit = {}
) {
    if (wifi.availability is LabAvailability.Unsupported) return

    if (!wifi.hasNearbyPermission && wifi.availability is LabAvailability.Available) {
        item(key = "wifi_local_permission_banner") {
            AvailabilityBanner(
                availability = LabAvailability.NeedsPermission(
                    permissionType = "Nearby Wi-Fi devices / location",
                    reason = "SSID, BSSID, and nearby scan names stay masked until location or nearby-device access is granted.",
                    worksWithoutIt = "Link speed, standard, channel width, and Wi-Fi capabilities remain visible."
                ),
                onGrantPermission = onGrantPermission,
                testTag = "wifi_permission_banner"
            )
        }
    }

    item(key = "wifi_actions_panel") {
        val context = LocalContext.current
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val triggerHaptic = rememberInstrumentHaptic()

        Panel(testTag = "wifi_actions_panel") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Scan",
                    testTag = "wifi_scan_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    icon = Icons.Rounded.WifiFind,
                    onClick = {
                        onScan()
                        onShowToast("Scanned ${wifi.nearbyNetworks.size} nearby Wi-Fi networks")
                    }
                )
                InkButton(
                    text = "Copy IP",
                    testTag = "wifi_copy_ip_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = {
                        triggerHaptic(false)
                        val copyVal = if (wifi.availability is LabAvailability.Limited) {
                            "Limited on this device"
                        } else {
                            wifi.ipAddress
                        }
                        copyLabTextToClipboard(
                            context = context,
                            label = "Wi-Fi IP",
                            value = copyVal,
                            isSensitive = true
                        )
                        onShowToast("IP copied")
                    }
                )
            }
        }
    }

    item(key = "wifi_sampling_controls") {
        LiveSamplingBar(
            isPaused = isPaused,
            onTogglePaused = onTogglePaused,
            samplingRate = samplingRate,
            onSelectSamplingRate = onSelectSamplingRate,
            testTagPrefix = "wifi"
        )
    }

    item(key = "wifi_connection_group") {
        val avail = wifi.availability
        val ssidVal = if (wifi.hasNearbyPermission) wifi.connectedSsid else "Masked until permission"
        val bssidVal = if (wifi.hasNearbyPermission) wifi.bssid else "Masked until permission"

        SpecGroup(
            title = "Connection",
            infoTitle = "Wi-Fi connection telemetry",
            infoBody = "SSID, BSSID, and local IP details are sensitive network identifiers and stay masked until toggled or granted permission.",
            onOpenInfo = onOpenInfo,
            testTag = "wifi_group_connection"
        ) {
            SpecRow(
                label = "SSID",
                value = ssidVal,
                testTag = "wifi_row_ssid",
                availability = avail,
                isSensitive = true,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "BSSID",
                value = bssidVal,
                testTag = "wifi_row_bssid",
                availability = avail,
                isSensitive = true,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "IP address",
                value = wifi.ipAddress,
                testTag = "wifi_row_ip",
                availability = avail,
                isSensitive = true,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "IPv6 address",
                value = wifi.ipv6Address,
                testTag = "wifi_row_ipv6",
                availability = avail,
                isSensitive = true,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Gateway",
                value = wifi.gateway,
                testTag = "wifi_row_gateway",
                availability = avail,
                isSensitive = true,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "DNS",
                value = wifi.dnsServers,
                testTag = "wifi_row_dns",
                availability = avail,
                isSensitive = true,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Subnet mask",
                value = wifi.subnetMask,
                testTag = "wifi_row_subnet",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Tx / Rx link speed",
                value = "${wifi.txLinkMbps} / ${wifi.rxLinkMbps} Mbps",
                testTag = "wifi_row_tx_rx",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Max speed",
                value = "${wifi.maxLinkMbps} Mbps",
                testTag = "wifi_row_max_speed",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Frequency",
                value = "${wifi.frequencyMhz} MHz (${wifi.activeBand})",
                testTag = "wifi_row_frequency",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = RubidiumTheme.spacing.sm, vertical = RubidiumTheme.spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(RubidiumTheme.spacing.sm)
            ) {
                wifiBandOptions.forEach { band ->
                    Chip(
                        label = band,
                        selected = selectedChannelBand == band,
                        selectedColor = RubidiumTheme.colors.hardwareHue,
                        testTag = "wifi_band_chip_${band.replace(" ", "_").replace(".", "_")}",
                        onClick = { onSelectChannelBand(band) }
                    )
                }
            }
            WifiRowDivider()
            SpecRow(
                label = "Channel",
                value = "Channel ${wifi.channel}",
                testTag = "wifi_row_channel",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Channel width",
                value = wifi.channelWidth,
                testTag = "wifi_row_width",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Wi-Fi standard",
                value = wifi.wifiStandard,
                testTag = "wifi_row_standard",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Security type",
                value = wifi.securityType,
                testTag = "wifi_row_security",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Signal dBm",
                value = "${wifi.rssiDbm} dBm",
                testTag = "wifi_row_rssi",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            WifiRowDivider()
            SpecRow(
                label = "Signal level",
                value = "${wifi.signalLevelPercent}%",
                testTag = "wifi_row_signal_level",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "wifi_mac_group") {
        SpecGroup(
            title = "Privacy & MAC",
            infoTitle = "Private Wi-Fi Address",
            infoBody = wifi.deviceMacExplanation,
            onOpenInfo = onOpenInfo,
            testTag = "wifi_group_mac"
        ) {
            SpecRow(
                label = "Device MAC",
                value = wifi.deviceMacNote,
                testTag = "wifi_device_mac_row",
                availability = wifi.availability,
                infoExplanation = wifi.deviceMacExplanation,
                onInfoClick = { onOpenInfo("Private Wi-Fi MAC", wifi.deviceMacExplanation) },
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "wifi_capabilities_group") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val badgeCaps = listOf(
            Triple("wifi_cap_badge_5ghz", "5 GHz band", wifi.supports5GhzBand),
            Triple("wifi_cap_badge_6ghz", "6 GHz band", wifi.supports6GhzBand),
            Triple("wifi_cap_badge_direct", "Wi-Fi Direct", wifi.supportsWifiDirect),
            Triple("wifi_cap_badge_wpa3", "WPA3", wifi.supportsWpa3)
        )
        SpecGroup(
            title = "Capabilities · ${wifi.wifiGeneration}",
            testTag = "wifi_group_capabilities"
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_capabilities_gen_header"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Wi-Fi generation",
                    style = typography.label,
                    color = colors.muted
                )
                LabPill(
                    text = wifi.wifiGeneration,
                    hue = colors.hardwareHue,
                    testTag = "wifi_generation_pill"
                )
            }
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_cap_badges_flow"),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                badgeCaps.forEach { (tag, label, supported) ->
                    val status = if (supported) "Supported" else "Not supported"
                    LabPill(
                        text = "$label · $status",
                        hue = if (supported) colors.cleanHue else colors.well,
                        testTag = tag
                    )
                }
            }
            WifiRowDivider()
            ChipFlow(
                labels = wifi.capabilities,
                accentColor = colors.hardwareHue,
                testTagPrefix = "wifi_cap",
                onChipClick = { label -> onShowToast("$label supported") }
            )
        }
    }

    item(key = "wifi_nearby_section") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val bandNetworks = wifi.nearbyNetworks.filter { it.band == selectedChannelBand }
        val chartSource = bandNetworks.ifEmpty { wifi.nearbyNetworks }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wifi_group_nearby"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Text(
                text = "Nearby networks (${wifi.nearbyNetworks.size})",
                style = typography.panelTitle,
                color = colors.ink
            )
            Panel(testTag = "wifi_channel_graph_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Channel graph ($selectedChannelBand)",
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "${chartSource.size} APs",
                        style = typography.label,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                BarChart(
                    values = chartSource.map { (100 + it.rssiDbm).coerceIn(8, 70).toFloat() },
                    maxValue = 70f,
                    columnColors = chartSource.map { net ->
                        if (net.isConnected) colors.hardwareHue else colors.ink
                    },
                    bottomLabels = chartSource.map { "Ch ${it.channel}" },
                    secondaryLabels = chartSource.map { "${it.rssiDbm}" },
                    modifier = Modifier.testTag("wifi_channel_barchart")
                )
            }

            Panel(testTag = "wifi_nearby_list_panel") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    wifi.nearbyNetworks.forEachIndexed { idx, net ->
                        if (idx > 0) WifiRowDivider()
                        NearbyWifiRow(
                            entry = net,
                            hasPermission = wifi.hasNearbyPermission,
                            onClick = {
                                val shownName = if (wifi.hasNearbyPermission) net.ssid else "Hidden network"
                                onShowToast("$shownName · Ch ${net.channel} · ${net.rssiDbm} dBm")
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyWifiRow(
    entry: WifiNetworkEntry,
    hasPermission: Boolean,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val quality = ((entry.rssiDbm + 100f) / 60f).coerceIn(0.1f, 1f)
    val displaySsid = if (hasPermission) entry.ssid else "Hidden network (Ch ${entry.channel})"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget)
            .clip(RoundedCornerShape(radii.chip))
            .inkPressable(
                testTag = "wifi_nearby_row_${entry.id}",
                onClick = {
                    triggerHaptic(false)
                    onClick()
                }
            )
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displaySsid,
                    style = typography.body,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Ch ${entry.channel} · ${entry.band} · ${entry.security}",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(spacing.sm))
            LabPill(
                text = "${entry.rssiDbm} dBm",
                hue = if (entry.isConnected) colors.hardwareHue else colors.well
            )
        }
        SegBar(
            progress = quality,
            hue = if (entry.isConnected) colors.hardwareHue else colors.ink,
            height = sizes.miniBarHeight
        )
    }
}

@Composable
private fun WifiRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
