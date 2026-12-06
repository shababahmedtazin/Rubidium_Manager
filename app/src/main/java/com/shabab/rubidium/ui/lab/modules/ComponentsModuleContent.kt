package com.shabab.rubidium.ui.lab.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.HardwareDetectionState
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow

@Composable
fun ComponentsPlateHero(
    components: ComponentsTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported

    val needsRootCount = components.components.count { it.state == HardwareDetectionState.NEEDS_ROOT }
    val notDetectedCount = components.components.count { it.state == HardwareDetectionState.NOT_DETECTED }

    Numeral(
        text = if (isUnsupported) "—" else "Detected ${components.detectedCount} of ${components.totalCount}",
        size = NumeralSize.TITLE_32,
        color = fg
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = if (isUnsupported) {
            "Not on this device"
        } else {
            "$needsRootCount need root · $notDetectedCount not detected"
        },
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg)
    )
}

fun LazyListScope.componentsModuleItems(
    components: ComponentsTelemetry,
    rootModeEnabled: Boolean,
    showBusAddresses: Boolean,
    onToggleRootMode: (Boolean) -> Unit,
    onToggleShowAddresses: (Boolean) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (components.availability is LabAvailability.Unsupported) return

    item(key = "cmp_root_banner") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography

        Panel(
            hue = colors.surfaceTonal,
            testTag = "cmp_root_mode_banner"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Root mode (advanced)",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = if (rootModeEnabled) {
                            "UI preview active: unprivileged Android sandbox blocks direct /sys/kernel/debug writes without su."
                        } else {
                            components.rootExplanation
                        },
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                // W2.5 — root mode stays DISABLED: no Shizuku/root
                // provider exists in this build (W11), and no su is
                // ever spawned. The banner text comes from the
                // reader ("Root mode not available in this build").
                InkSwitch(
                    checked = rootModeEnabled,
                    onCheckedChange = { next ->
                        onToggleRootMode(next)
                        onShowToast(
                            if (next) "Root mode preview ON (UI only)" else "Root mode preview OFF"
                        )
                    },
                    testTag = "cmp_root_mode_switch",
                    onColor = colors.hardwareHue,
                    enabled = false,
                    contentDescription = "Root mode (advanced)"
                )
            }
        }
    }

    item(key = "cmp_hardware_blocks") {
        SpecGroup(
            title = "Detected hardware",
            infoTitle = "Component detection",
            infoBody = "Values marked Limited rely on public HAL heuristics. Protected rows require root access to read PMIC/charger I2C registers; absent hardware shows Not detected.",
            onOpenInfo = onOpenInfo,
            testTag = "cmp_group_blocks"
        ) {
            components.components.forEachIndexed { idx, entry ->
                if (idx > 0) CmpDivider()
                DetectedHardwareRow(
                    entry = entry,
                    availability = components.availability,
                    tagPrefix = "cmp",
                    showCategorySuffix = true,
                    onOpenInfo = onOpenInfo,
                    onShowToast = onShowToast
                )
            }
        }
    }

    if (components.unknownNodes.isNotEmpty()) {
        item(key = "cmp_unknown_nodes_expand") {
            ExpandRow(
                title = "Other unknown nodes (${components.unknownNodes.size})",
                subtitle = "Unmapped sysfs & peripheral bus endpoints",
                initialExpanded = false,
                testTag = "cmp_unknown_nodes_expand"
            ) {
                components.unknownNodes.forEachIndexed { idx, node ->
                    if (idx > 0) CmpDivider()
                    SpecRow(
                        label = "Node ${idx + 1}",
                        value = node,
                        testTag = "cmp_unknown_node_$idx",
                        availability = components.availability,
                        isLimitedAffected = true,
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }
    }

    item(key = "cmp_drivers_expand") {
        ExpandRow(
            title = "Drivers list",
            subtitle = "${components.drivers.size} kernel modules",
            initialExpanded = false,
            testTag = "cmp_drivers_expand"
        ) {
            val colors = RubidiumTheme.colors
            val spacing = RubidiumTheme.spacing
            val typography = RubidiumTheme.typography
            components.drivers.forEachIndexed { idx, drv ->
                if (idx > 0) CmpDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = drv,
                        style = typography.body,
                        color = colors.ink
                    )
                }
            }
        }
    }

    item(key = "cmp_bus_devices") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography

        SpecGroup(
            title = "I2C & SPI devices",
            infoTitle = "Peripheral buses",
            infoBody = "Bus target hex addresses are hidden by default. Toggle 'Show addresses' to inspect bus topology.",
            onOpenInfo = onOpenInfo,
            testTag = "cmp_group_buses"
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Show addresses",
                    style = typography.panelTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f)
                )
                InkSwitch(
                    checked = showBusAddresses,
                    onCheckedChange = onToggleShowAddresses,
                    testTag = "cmp_show_addresses_switch",
                    onColor = colors.hardwareHue,
                    contentDescription = "Show addresses"
                )
            }
            components.busDevices.forEach { dev ->
                CmpDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.sm, vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dev.name,
                            style = typography.body,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${dev.driverName} · ${if (showBusAddresses) dev.rawAddress else dev.maskedAddress}",
                            style = typography.label,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    LabPill(text = dev.busType, hue = colors.hardwareHue)
                }
            }
        }
    }
}

@Composable
private fun CmpDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RubidiumTheme.sizes.segBarGap)
            .background(RubidiumTheme.colors.well)
    )
}
