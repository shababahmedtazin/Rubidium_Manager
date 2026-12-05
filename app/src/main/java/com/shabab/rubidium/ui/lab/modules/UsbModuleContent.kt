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
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.UsbPeripheralEntry
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import java.util.Locale

@Composable
fun UsbPlateHero(
    usb: UsbTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported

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

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        LabPill(
            text = usb.activeMode.label,
            hue = colors.plate,
            testTag = "usb_hero_mode_pill"
        )
        Text(
            text = usb.connectedState,
            style = typography.panelTitle,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = "${usb.role} · ${usb.chargingProtocol}",
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg)
    )
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.usbModuleItems(
    usb: UsbTelemetry,
    onSelectMode: (UsbPortMode) -> Unit,
    onGrantPeripheralAccess: (UsbPeripheralEntry) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (usb.availability is LabAvailability.Unsupported) return
    val avail = usb.availability

    item(key = "usb_actions_panel") {
        val context = LocalContext.current
        Panel(testTag = "usb_actions_panel") {
            InkButton(
                text = "Open USB preferences",
                testTag = "usb_open_prefs_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.Usb,
                onClick = {
                    val launched = runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        true
                    }.getOrDefault(false)
                    if (!launched) {
                        onShowToast("Opening USB preferences")
                    } else {
                        onShowToast("USB preferences opened")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    item(key = "usb_port_group") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val watts = usb.chargingVolts * usb.chargingAmps

        SpecGroup(
            title = "USB Port & Power Negotiation",
            infoTitle = "USB-C & Power Delivery",
            infoBody = "USB controller version and PD voltage/current telemetry rely on sysfs / battery HAL estimates on unprivileged builds.",
            onOpenInfo = onOpenInfo,
            testTag = "usb_group_port"
        ) {
            Text(
                text = "USB mode",
                style = typography.label,
                color = colors.muted,
                modifier = Modifier.padding(horizontal = spacing.sm)
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                UsbPortMode.entries.forEach { mode ->
                    Chip(
                        label = mode.label,
                        selected = usb.activeMode == mode,
                        selectedColor = colors.hardwareHue,
                        testTag = "usb_mode_chip_${mode.name.lowercase()}",
                        onClick = {
                            onSelectMode(mode)
                            onShowToast("USB mode: ${mode.label}")
                        }
                    )
                }
            }
            UsbRowDivider()
            SpecRow(
                label = "Role",
                value = usb.role,
                testTag = "usb_row_role",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            UsbRowDivider()
            SpecRow(
                label = "USB version",
                value = usb.usbVersionLimited,
                testTag = "usb_row_version",
                availability = avail,
                alwaysMarkLimited = true,
                isLimitedAffected = true,
                infoExplanation = "Hardware PHY speed (USB 3.2 Gen 1) is inferred from controller descriptors.",
                onInfoClick = {
                    onOpenInfo("USB Version (Limited)", "USB 3.2 Gen 1 capability is inferred from sysfs/port descriptors.")
                },
                onCopyFeedback = onShowToast
            )
            UsbRowDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "OTG host support",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = if (usb.otgHostSupported) "Supported" else "Not supported",
                    hue = if (usb.otgHostSupported) colors.cleanHue else colors.well,
                    testTag = "usb_otg_pill"
                )
            }
            UsbRowDivider()
            SpecRow(
                label = "Charging negotiation",
                value = String.format(
                    Locale.US,
                    "%.1f V · %.1f A (%.1f W) · %s",
                    usb.chargingVolts,
                    usb.chargingAmps,
                    watts,
                    usb.chargingProtocol
                ),
                testTag = "usb_row_charging",
                availability = avail,
                alwaysMarkLimited = true,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "usb_peripherals_group") {
        SpecGroup(
            title = "Connected peripherals (${usb.peripherals.size})",
            infoTitle = "USB Host Peripherals",
            infoBody = "Manufacturer strings and hardware serial numbers are gated per-device until USB host permission is granted.",
            onOpenInfo = onOpenInfo,
            testTag = "usb_group_peripherals"
        ) {
            usb.peripherals.forEachIndexed { idx, device ->
                if (idx > 0) UsbRowDivider()
                UsbPeripheralSection(
                    device = device,
                    availability = avail,
                    onGrantAccess = { onGrantPeripheralAccess(device) },
                    onShowToast = onShowToast
                )
            }
        }
    }

    item(key = "usb_haptics_group") {
        SpecGroup(
            title = "Actuator & Alternate Modes",
            testTag = "usb_group_haptics"
        ) {
            SpecRow(
                label = "Haptic actuator",
                value = usb.hapticsSummary,
                testTag = "usb_row_haptics",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            UsbRowDivider()
            SpecRow(
                label = "DisplayPort Alt Mode",
                value = "1.4 up to 4K60 over USB-C",
                testTag = "usb_row_dp_alt",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }
}

@Composable
private fun UsbPeripheralSection(
    device: UsbPeripheralEntry,
    availability: LabAvailability,
    onGrantAccess: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs)
            .testTag("usb_peripheral_${device.id}"),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.sm),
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
                    text = "VID:PID ${device.vidPidHex} · ${device.deviceClass}",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(spacing.sm))
            if (device.accessGranted) {
                LabPill(
                    text = "Granted",
                    hue = colors.cleanHue,
                    testTag = "usb_granted_pill_${device.id}"
                )
            } else {
                InkButton(
                    text = "Grant access",
                    testTag = "usb_grant_${device.id}",
                    variant = InkButtonVariant.TEXT,
                    hue = colors.signalText,
                    compact = true,
                    onClick = {
                        onGrantAccess()
                        onShowToast("USB permission granted for ${device.name} (UI only)")
                    }
                )
            }
        }
        SpecRow(
            label = "Manufacturer",
            value = device.manufacturer,
            testTag = "usb_mfg_${device.id}",
            availability = availability,
            alwaysMarkLimited = true,
            isLimitedAffected = true,
            onCopyFeedback = onShowToast
        )
        SpecRow(
            label = "Serial",
            value = device.serialNumber,
            testTag = "usb_serial_${device.id}",
            availability = availability,
            alwaysMarkLimited = true,
            isLimitedAffected = true,
            isSensitive = true,
            onCopyFeedback = onShowToast
        )
    }
}

@Composable
private fun UsbRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
