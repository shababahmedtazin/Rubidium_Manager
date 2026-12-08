package com.shabab.rubidium.ui.lab.modules

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.model.CellTowerEntry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.SimSlotEntry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.lab.AboutImeiSecurityRow

@Composable
fun NetworkSimPlateHero(
    telemetry: NetworkSimTelemetry,
    activeTab: String,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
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

    when (activeTab) {
        "SIM" -> {
            Numeral(
                text = "${telemetry.simSlots.size}",
                unit = "SIM slots",
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = if (telemetry.esimSupported) telemetry.esimDetails else "Physical SIM only",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        "NFC & UWB" -> {
            Numeral(
                text = if (telemetry.nfcEnabled) "NFC On" else "NFC Off",
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "${telemetry.nfcController} · UWB ${if (telemetry.uwbSupported) "Supported" else "Not on device"}",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        "Satellite" -> {
            Numeral(
                // W6.3: "NTN Ready" was a fake claim — show it only when
                // the framework feature flag says satellite exists.
                text = if (telemetry.satelliteSupported) "NTN Ready" else "—",
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = telemetry.satelliteSupportedLabel,
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        else -> {
            Numeral(
                // W6.3: hasSignal is false when READ_PHONE_STATE is
                // denied — show "—", never a made-up 0 dBm.
                text = if (isLimited || !telemetry.hasSignal) "—" else "${telemetry.signalDbm}",
                unit = if (isLimited || !telemetry.hasSignal) null else "dBm",
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "${telemetry.networkType} · ${telemetry.operatorName}",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.networkSimModuleItems(
    telemetry: NetworkSimTelemetry,
    activeTab: String,
    imeiData: ImeiData,
    imeiRevealed: Boolean,
    onToggleImeiReveal: () -> Unit,
    onRefreshCellInfo: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit,
    isPaused: Boolean = false,
    samplingRate: LabSamplingRate = LabSamplingRate.S_1,
    onTogglePaused: () -> Unit = {},
    onSelectSamplingRate: (LabSamplingRate) -> Unit = {}
) {
    if (telemetry.availability is LabAvailability.Unsupported) return
    val avail = telemetry.availability

    when (activeTab) {
        "SIM" -> {
            items(telemetry.simSlots.size, key = { "sim_slot_${telemetry.simSlots[it].id}" }) { idx ->
                val slot = telemetry.simSlots[idx]
                SimSlotSection(
                    slot = slot,
                    esimSupported = telemetry.esimSupported,
                    availability = avail,
                    onOpenInfo = onOpenInfo,
                    onShowToast = onShowToast
                )
            }

            item(key = "sim_imei_group") {
                val context = LocalContext.current
                val rawImei1 = imeiData.imei1.ifBlank { telemetry.fallbackImei1 }
                val rawImei2 = imeiData.imei2.ifBlank { telemetry.fallbackImei2 }

                SpecGroup(
                    title = "IMEI & Hardware Slots",
                    infoTitle = "IMEI privacy policy",
                    infoBody = "IMEI numbers are stored encrypted on-device, masked by default, never logged, and excluded from reports unless opted in.",
                    onOpenInfo = onOpenInfo,
                    testTag = "sim_group_imei"
                ) {
                    AboutImeiSecurityRow(
                        label = "IMEI 1",
                        rawImei = rawImei1,
                        revealed = imeiRevealed,
                        rowTestTag = "sim_imei_1_row",
                        toggleTestTag = "sim_imei_1_toggle",
                        onCopy = {
                            copyLabTextToClipboard(
                                context = context,
                                label = "IMEI 1",
                                value = rawImei1,
                                isSensitive = true
                            )
                            onShowToast("IMEI 1 copied")
                        },
                        onToggleReveal = onToggleImeiReveal
                    )
                    NetRowDivider()
                    AboutImeiSecurityRow(
                        label = "IMEI 2",
                        rawImei = rawImei2,
                        revealed = imeiRevealed,
                        rowTestTag = "sim_imei_2_row",
                        toggleTestTag = "sim_imei_2_toggle",
                        onCopy = {
                            copyLabTextToClipboard(
                                context = context,
                                label = "IMEI 2",
                                value = rawImei2,
                                isSensitive = true
                            )
                            onShowToast("IMEI 2 copied")
                        },
                        onToggleReveal = onToggleImeiReveal
                    )
                }
            }
        }

        "NFC & UWB" -> {
            item(key = "net_nfc_uwb_group") {
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing
                val typography = RubidiumTheme.typography

                SpecGroup(
                    title = "NFC & UWB",
                    infoTitle = "Near-Field & Ultra-Wideband",
                    infoBody = "NFC Host Card Emulation routes contactless APDUs to payment apps. Hardware Secure Element details are gated on user builds.",
                    onOpenInfo = onOpenInfo,
                    testTag = "net_group_nfc_uwb"
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.sm, vertical = spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        LabPill(
                            text = if (telemetry.nfcSupported) "NFC Supported" else "NFC Unsupported",
                            hue = if (telemetry.nfcSupported) colors.cleanHue else colors.well,
                            testTag = "nfc_supported_pill"
                        )
                        LabPill(
                            text = if (telemetry.nfcEnabled) "Enabled" else "Disabled",
                            hue = if (telemetry.nfcEnabled) colors.hardwareHue else colors.well,
                            testTag = "nfc_enabled_pill"
                        )
                    }
                    NetRowDivider()
                    SpecRow(
                        label = "Controller",
                        value = telemetry.nfcController,
                        testTag = "nfc_row_controller",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "HCE",
                        value = telemetry.hceDetails,
                        testTag = "nfc_row_hce",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Secure Element",
                        value = telemetry.secureElementLimited,
                        testTag = "nfc_row_se",
                        availability = avail,
                        isLimitedAffected = true,
                        alwaysMarkLimited = true,
                        infoExplanation = "Hardware Secure Element ATR & applet inventory is restricted to privileged system apps.",
                        onInfoClick = {
                            onOpenInfo("Secure Element", "Hardware Secure Element ATR and applet inventory require privileged access.")
                        },
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Ultra-Wideband (UWB)",
                        value = telemetry.uwbReason,
                        testTag = "uwb_row_support",
                        availability = avail,
                        isUnsupportedRow = !telemetry.uwbSupported,
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }

        "Satellite" -> {
            item(key = "net_satellite_group") {
                SpecGroup(
                    title = "Satellite NTN",
                    infoTitle = "Android 16+ Satellite NTN",
                    infoBody = telemetry.satelliteDetails,
                    onOpenInfo = onOpenInfo,
                    testTag = "net_group_satellite"
                ) {
                    SpecRow(
                        label = "Satellite support (Android 16+)",
                        value = telemetry.satelliteSupportedLabel,
                        testTag = "sat_row_support",
                        availability = avail,
                        isLimitedAffected = true,
                        alwaysMarkLimited = true,
                        infoExplanation = telemetry.satelliteDetails,
                        onInfoClick = { onOpenInfo("Satellite NTN (Limited)", telemetry.satelliteDetails) },
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "NTN protocol",
                        value = "3GPP Rel-17 NB-IoT · Emergency Messaging",
                        testTag = "sat_row_proto",
                        availability = avail,
                        isLimitedAffected = true,
                        alwaysMarkLimited = true,
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }

        else -> {
            // "Mobile" tab
            item(key = "cell_actions_panel") {
                val context = LocalContext.current
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing

                Panel(testTag = "cell_actions_panel") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "Refresh cell info",
                            testTag = "cell_refresh_btn",
                            variant = InkButtonVariant.SIGNAL,
                            hue = colors.hardwareHue,
                            icon = Icons.Rounded.Refresh,
                            onClick = {
                                onRefreshCellInfo()
                                onShowToast("Cell tower info refreshed")
                            }
                        )
                        InkButton(
                            text = "Open SIM settings",
                            testTag = "cell_sim_settings_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.Settings,
                            onClick = {
                                val launched = runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                    true
                                }.getOrDefault(false)
                                if (!launched) {
                                    onShowToast("Opening SIM & mobile network settings")
                                }
                            }
                        )
                    }
                }
            }

            item(key = "cell_sampling_controls") {
                LiveSamplingBar(
                    isPaused = isPaused,
                    onTogglePaused = onTogglePaused,
                    samplingRate = samplingRate,
                    onSelectSamplingRate = onSelectSamplingRate,
                    testTagPrefix = "cell"
                )
            }

            item(key = "cell_mobile_radio_group") {
                SpecGroup(
                    title = "Mobile Radio",
                    testTag = "cell_group_mobile"
                ) {
                    ChipFlow(
                        labels = telemetry.supportedNetworkTypes,
                        selectedLabel = telemetry.networkType,
                        accentColor = RubidiumTheme.colors.hardwareHue,
                        testTagPrefix = "cell_rat",
                        onChipClick = { onShowToast("Active radio mode: ${telemetry.networkType}") }
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Operator",
                        value = telemetry.operatorName,
                        testTag = "cell_row_operator",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Roaming",
                        value = if (telemetry.isRoaming) "Active" else "Off · Home network",
                        testTag = "cell_row_roaming",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Signal dBm / ASU",
                        // W6.3: "—" when the signal is unreadable
                        // (permission denied / no SIM), never "0 dBm · 0 asu".
                        value = if (telemetry.hasSignal) {
                            "${telemetry.signalDbm} dBm · ${telemetry.signalAsu} asu"
                        } else {
                            "—"
                        },
                        testTag = "cell_row_signal",
                        availability = avail,
                        isLimitedAffected = true,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Bands / ARFCN",
                        value = telemetry.bandAndArfcn,
                        testTag = "cell_row_band",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Cell ID",
                        value = telemetry.cellId,
                        testTag = "cell_row_cid",
                        availability = avail,
                        isLimitedAffected = true,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "TAC / LAC",
                        value = telemetry.tacLac,
                        testTag = "cell_row_tac",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "PCI",
                        value = telemetry.pci,
                        testTag = "cell_row_pci",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                    NetRowDivider()
                    SpecRow(
                        label = "Data state",
                        value = telemetry.dataState,
                        testTag = "cell_row_data",
                        availability = avail,
                        onCopyFeedback = onShowToast
                    )
                }
            }

            item(key = "cell_towers_group") {
                SpecGroup(
                    title = "Cell towers (${telemetry.cellTowers.size})",
                    testTag = "cell_group_towers"
                ) {
                    telemetry.cellTowers.forEachIndexed { idx, tower ->
                        if (idx > 0) NetRowDivider()
                        CellTowerRow(tower = tower, isLimited = avail is LabAvailability.Limited)
                    }
                }
            }
        }
    }
}

@Composable
private fun SimSlotSection(
    slot: SimSlotEntry,
    esimSupported: Boolean,
    availability: LabAvailability,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    SpecGroup(
        title = slot.slotLabel,
        infoTitle = "SIM & eSIM identifiers",
        infoBody = "ICCID and phone number require privileged carrier or phone-state permissions and remain masked until toggled.",
        onOpenInfo = onOpenInfo,
        testTag = "sim_group_${slot.id}"
    ) {
        if (slot.isEsim) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                LabPill(
                    text = if (esimSupported) "eSIM Supported (MEP)" else "eSIM Unsupported",
                    hue = if (esimSupported) colors.hardwareHue else colors.well,
                    testTag = "sim_esim_pill_${slot.id}"
                )
            }
            NetRowDivider()
        }
        SpecRow(
            label = "State",
            value = slot.state,
            testTag = "sim_state_${slot.id}",
            availability = availability,
            onCopyFeedback = onShowToast
        )
        NetRowDivider()
        SpecRow(
            label = "Carrier",
            value = slot.carrier,
            testTag = "sim_carrier_${slot.id}",
            availability = availability,
            onCopyFeedback = onShowToast
        )
        NetRowDivider()
        SpecRow(
            label = "MCC / MNC",
            value = slot.mccMnc,
            testTag = "sim_mcc_${slot.id}",
            availability = availability,
            onCopyFeedback = onShowToast
        )
        NetRowDivider()
        SpecRow(
            label = "ICCID",
            value = slot.iccid,
            testTag = "sim_iccid_${slot.id}",
            availability = availability,
            isLimitedAffected = true,
            alwaysMarkLimited = true,
            isSensitive = true,
            onCopyFeedback = onShowToast
        )
        NetRowDivider()
        SpecRow(
            label = "Phone number",
            value = slot.phoneNumber,
            testTag = "sim_phone_${slot.id}",
            availability = availability,
            isLimitedAffected = true,
            alwaysMarkLimited = true,
            isSensitive = true,
            onCopyFeedback = onShowToast
        )
    }
}

@Composable
private fun CellTowerRow(
    tower: CellTowerEntry,
    isLimited: Boolean
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val signalFrac = ((tower.rsrpDbm + 125f) / 55f).coerceIn(0.12f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.sm, vertical = spacing.xs)
            .testTag("cell_tower_${tower.id}"),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${tower.ratLabel} · ${tower.bandLabel}",
                    style = typography.body,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    // W6.3: WCDMA/GSM cells have no RSRQ — rsrqDb 0
                    // means "not applicable", rendered as "—".
                    text = "ARFCN ${tower.arfcn} · PCI ${tower.pci} · RSRQ " +
                        if (tower.rsrqDb == 0) "—" else "${tower.rsrqDb} dB",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(spacing.sm))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                LabPill(
                    text = if (tower.isServing) "Serving" else "Neighbor",
                    hue = if (tower.isServing) colors.hardwareHue else colors.well
                )
                Text(
                    text = if (isLimited) "—" else "${tower.rsrpDbm} dBm",
                    style = typography.label,
                    color = colors.ink
                )
            }
        }
        SegBar(
            progress = if (isLimited) 0.4f else signalFrac,
            hue = if (tower.isServing) colors.hardwareHue else colors.ink,
            height = sizes.miniBarHeight
        )
    }
}

@Composable
private fun NetRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
