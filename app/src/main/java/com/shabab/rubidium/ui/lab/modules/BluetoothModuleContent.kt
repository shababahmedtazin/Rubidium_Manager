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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.BluetoothDeviceEntry
import com.shabab.rubidium.data.model.BluetoothDeviceIconKind
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun BluetoothPlateHero(
    bt: BluetoothTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported

    Numeral(
        text = if (isUnsupported) "—" else "On",
        unit = if (isUnsupported) null else "BT 5.4",
        size = NumeralSize.TITLE_32,
        color = fg
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = if (isUnsupported) {
            "Not on this device"
        } else {
            "${bt.btVersion} · ${bt.connectedDevices.size} connected"
        },
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg)
    )
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.bluetoothModuleItems(
    bt: BluetoothTelemetry,
    onGrantPermission: () -> Unit,
    onRequestScanWithBanner: () -> Unit,
    onScanNearby: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (bt.availability is LabAvailability.Unsupported) return

    if (!bt.hasScanPermission && bt.availability is LabAvailability.Available) {
        item(key = "bt_local_permission_banner") {
            AvailabilityBanner(
                availability = LabAvailability.NeedsPermission(
                    permissionType = "Bluetooth Scan / Connect",
                    reason = "Android 12+ requires Bluetooth nearby permission before discovering new peripherals.",
                    worksWithoutIt = "Adapter version, LE Audio capabilities, and supported profiles stay visible."
                ),
                onGrantPermission = onGrantPermission,
                testTag = "bt_permission_banner"
            )
        }
    }

    item(key = "bt_actions_panel") {
        val context = LocalContext.current
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing

        Panel(testTag = "bt_actions_panel") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Scan nearby",
                    testTag = "bt_scan_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    icon = Icons.Rounded.BluetoothSearching,
                    onClick = {
                        if (!bt.hasScanPermission) {
                            onRequestScanWithBanner()
                        } else {
                            onScanNearby()
                            onShowToast("Bluetooth LE scan complete")
                        }
                    }
                )
                InkButton(
                    text = "Open Bluetooth settings",
                    testTag = "bt_open_settings_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Settings,
                    onClick = {
                        val launched = runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                            true
                        }.getOrDefault(false)
                        if (!launched) {
                            onShowToast("Opening Bluetooth settings")
                        }
                    }
                )
            }
        }
    }

    item(key = "bt_adapter_group") {
        val avail = bt.availability
        SpecGroup(
            title = "Adapter",
            infoTitle = "Bluetooth hardware privacy",
            infoBody = bt.adapterAddressExplanation,
            onOpenInfo = onOpenInfo,
            testTag = "bt_group_adapter"
        ) {
            SpecRow(
                label = "Adapter name",
                value = bt.adapterName,
                testTag = "bt_row_name",
                availability = avail,
                isSensitive = true,
                onCopyFeedback = onShowToast
            )
            BtRowDivider()
            SpecRow(
                label = "State",
                value = bt.adapterState,
                testTag = "bt_row_state",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            BtRowDivider()
            SpecRow(
                label = "Address",
                value = bt.adapterAddressNote,
                testTag = "bt_row_address",
                availability = avail,
                infoExplanation = bt.adapterAddressExplanation,
                onInfoClick = { onOpenInfo("Bluetooth Address", bt.adapterAddressExplanation) },
                onCopyFeedback = onShowToast
            )
            BtRowDivider()
            SpecRow(
                label = "LE support",
                value = bt.leSupport,
                testTag = "bt_row_le",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            BtRowDivider()
            SpecRow(
                label = "LE 2M PHY",
                value = bt.le2mPhy,
                testTag = "bt_row_le_2m",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            BtRowDivider()
            SpecRow(
                label = "Coded PHY",
                value = bt.codedPhy,
                testTag = "bt_row_coded_phy",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
            BtRowDivider()
            SpecRow(
                label = "Extended advertising",
                value = bt.extendedAdvertising,
                testTag = "bt_row_ext_adv",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            BtRowDivider()
            SpecRow(
                label = "LE Audio",
                value = bt.leAudioSupport,
                testTag = "bt_row_le_audio",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "bt_profiles_group") {
        SpecGroup(
            title = "Supported profiles",
            testTag = "bt_group_profiles"
        ) {
            ChipFlow(
                labels = bt.supportedProfiles,
                accentColor = RubidiumTheme.colors.hardwareHue,
                testTagPrefix = "bt_profile",
                onChipClick = { profile -> onShowToast("$profile profile supported") }
            )
        }
    }

    item(key = "bt_connected_group") {
        SpecGroup(
            title = "Connected devices (${bt.connectedDevices.size})",
            testTag = "bt_group_connected"
        ) {
            bt.connectedDevices.forEachIndexed { idx, device ->
                if (idx > 0) BtRowDivider()
                BluetoothDeviceRow(
                    device = device,
                    isLimited = bt.availability is LabAvailability.Limited,
                    onShowToast = onShowToast
                )
            }
        }
    }

    item(key = "bt_paired_group") {
        SpecGroup(
            title = "Paired devices (${bt.pairedDevices.size})",
            testTag = "bt_group_paired"
        ) {
            bt.pairedDevices.forEachIndexed { idx, device ->
                if (idx > 0) BtRowDivider()
                BluetoothDeviceRow(
                    device = device,
                    isLimited = bt.availability is LabAvailability.Limited,
                    onShowToast = onShowToast
                )
            }
        }
    }
}

@Composable
private fun BluetoothDeviceRow(
    device: BluetoothDeviceEntry,
    isLimited: Boolean,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val icon = btDeviceIcon(device.iconKind)
    val subParts = buildList {
        add(device.profiles.joinToString(", "))
        if (device.activeCodec != null) add(device.activeCodec)
        if (!isLimited && device.rssiDbm != null) add("${device.rssiDbm} dBm")
    }.joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget)
            .clip(RoundedCornerShape(radii.chip))
            .inkPressable(
                testTag = "bt_device_${device.id}",
                onClick = {
                    triggerHaptic(false)
                    copyLabTextToClipboard(
                        context = context,
                        label = device.name,
                        value = "${device.name} · $subParts"
                    )
                    onShowToast("Copied ${device.name}")
                }
            )
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        ShapeTile(
            icon = icon,
            shape = if (device.isConnected) RubidiumShape.CLOVER_4 else RubidiumShape.PENTAGON,
            hue = if (device.isConnected) colors.hardwareHue else colors.well,
            size = sizes.shapeTileSmall,
            contentDescription = device.name
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.name,
                style = typography.body,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subParts,
                style = typography.label,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (device.batteryPercent != null && !isLimited) {
            Spacer(Modifier.width(spacing.sm))
            LabPill(
                text = "${device.batteryPercent}%",
                hue = colors.cleanHue
            )
        }
    }
}

@Composable
fun BluetoothScanPermissionSheet(
    onGrantAndScan: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Sheet(
        onDismiss = onDismiss,
        title = "Bluetooth scan permission",
        subtitle = "Explain before requesting access",
        accentColor = colors.hardwareHue
    ) {
        Column(modifier = Modifier.testTag("bt_permission_sheet")) {
            Text(
                text = "Scanning nearby BLE audio, wearables, and accessories requires Android's Nearby Devices permission (BLUETOOTH_SCAN). No background tracking is stored.",
                style = typography.body,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Cancel",
                    testTag = "bt_perm_cancel_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Grant & Scan",
                    testTag = "bt_perm_grant_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    onClick = onGrantAndScan,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun btDeviceIcon(kind: BluetoothDeviceIconKind): ImageVector = when (kind) {
    BluetoothDeviceIconKind.HEADPHONES -> Icons.Rounded.Headphones
    BluetoothDeviceIconKind.WATCH -> Icons.Rounded.Watch
    BluetoothDeviceIconKind.SPEAKER -> Icons.Rounded.Speaker
    BluetoothDeviceIconKind.CONTROLLER -> Icons.Rounded.SportsEsports
    BluetoothDeviceIconKind.CAR -> Icons.Rounded.DirectionsCar
}

@Composable
private fun BtRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
