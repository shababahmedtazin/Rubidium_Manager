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
import androidx.compose.foundation.layout.width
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
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.MountEntry
import com.shabab.rubidium.data.model.PartitionEntry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabLimitedBadge
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import java.util.Locale

@Composable
fun StorageMountsPlateHero(
    storage: StorageMountsTelemetry,
    activeTab: String,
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

    val freeGb = (storage.internalTotalGb - storage.internalUsedGb).coerceAtLeast(0f)
    when (activeTab) {
        "Mounts" -> {
            Numeral(
                text = "${storage.mounts.size}",
                unit = "mounts",
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "${storage.mounts.count { !it.isPseudo }} physical · ${storage.mounts.count { it.isPseudo }} pseudo",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        "Partitions" -> {
            Numeral(
                text = "${storage.partitions.size}",
                unit = "partitions",
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Virtual A/B · Active slot ${storage.activeSlot}",
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
        else -> {
            Numeral(
                text = String.format(Locale.US, "%.0f", freeGb),
                unit = "GB free",
                size = NumeralSize.TITLE_32,
                color = fg
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = String.format(
                    Locale.US,
                    "%.0f GB used of %.0f GB (as Android reports)",
                    storage.internalUsedGb,
                    storage.internalTotalGb
                ),
                style = typography.label,
                color = colors.mutedOn(colors.hardwareHue, fg)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.storageMountsModuleItems(
    storage: StorageMountsTelemetry,
    activeTab: String,
    selectedFsFilter: String,
    hidePseudoFs: Boolean,
    onSelectFsFilter: (String) -> Unit,
    onToggleHidePseudo: (Boolean) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (storage.availability is LabAvailability.Unsupported) return

    when (activeTab) {
        "Mounts" -> {
            // W2.3 — filter chips are built from the actual mounts, not a
            // hardcoded list, so filesystems this phone really has appear.
            val fsFilters = listOf("All") +
                storage.mounts.map { it.filesystem }.distinct().sorted()
            item(key = "sto_mounts_controls") {
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing
                val typography = RubidiumTheme.typography
                Panel(testTag = "sto_mounts_controls") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hide pseudo filesystems",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Hides tmpfs, overlay, sysfs, and procfs entries",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        Spacer(Modifier.width(spacing.sm))
                        InkSwitch(
                            checked = hidePseudoFs,
                            onCheckedChange = onToggleHidePseudo,
                            testTag = "sto_hide_pseudo_switch",
                            onColor = colors.hardwareHue,
                            contentDescription = "Hide pseudo filesystems"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        items(fsFilters, key = { it }) { fs ->
                            Chip(
                                label = fs,
                                selected = selectedFsFilter == fs,
                                selectedColor = colors.hardwareHue,
                                testTag = "sto_fs_chip_$fs",
                                onClick = { onSelectFsFilter(fs) }
                            )
                        }
                    }
                }
            }

            val visibleMounts = storage.mounts.filter { m ->
                val matchesPseudo = !hidePseudoFs || !m.isPseudo
                val matchesFs = selectedFsFilter == "All" || m.filesystem.equals(selectedFsFilter, ignoreCase = true)
                matchesPseudo && matchesFs
            }

            if (visibleMounts.isEmpty()) {
                item(key = "sto_mounts_empty") {
                    EmptyState(
                        title = "No matching mounts",
                        subtitle = "Turn off 'Hide pseudo filesystems' or select All filesystems.",
                        accentColor = RubidiumTheme.colors.hardwareHue,
                        actionLabel = "Show all mounts",
                        onAction = {
                            onToggleHidePseudo(false)
                            onSelectFsFilter("All")
                        }
                    )
                }
            } else {
                items(visibleMounts, key = { it.id }) { mount ->
                    MountEntryCard(mount = mount)
                }
            }
        }

        "Partitions" -> {
            item(key = "sto_partitions_ab") {
                val explanation = "Virtual A/B slot metadata is read from boot properties; raw block partition tables require elevated permissions on user builds."
                SpecGroup(
                    title = "Slot & Layout",
                    infoTitle = "A/B Seamless Slots",
                    infoBody = explanation,
                    onOpenInfo = onOpenInfo,
                    testTag = "sto_partitions_slot_group"
                ) {
                    SpecRow(
                        label = "Active A/B slot",
                        value = "Slot ${storage.activeSlot} (Virtual A/B)",
                        testTag = "sto_ab_slot",
                        availability = storage.availability,
                        isLimitedAffected = true,
                        alwaysMarkLimited = true,
                        infoExplanation = explanation,
                        onInfoClick = { onOpenInfo("A/B slot telemetry (Limited)", explanation) },
                        onCopyFeedback = onShowToast
                    )
                }
            }

            items(storage.partitions, key = { it.id }) { part ->
                PartitionCard(part = part, onOpenInfo = onOpenInfo)
            }
        }

        else -> {
            // "Storage" tab
            item(key = "sto_internal_panel") {
                val colors = RubidiumTheme.colors
                val spacing = RubidiumTheme.spacing
                val sizes = RubidiumTheme.sizes
                val typography = RubidiumTheme.typography
                val total = storage.internalTotalGb.coerceAtLeast(1f)

                Panel(testTag = "sto_internal_panel") {
                    SectionHeader(
                        title = "Internal Storage",
                        actionLabel = String.format(Locale.US, "%.0f / %.0f GB", storage.internalUsedGb, storage.internalTotalGb),
                        actionColor = colors.hardwareHue
                    )
                    Spacer(Modifier.height(spacing.gap))
                    SegBar(
                        segments = listOf(
                            (storage.internalAppsGb / total) to colors.appsHue,
                            (storage.internalMediaGb / total) to colors.filesHue,
                            (storage.internalSystemGb / total) to colors.hardwareHue
                        ),
                        height = sizes.storageBarHeight
                    )
                    Spacer(Modifier.height(spacing.gap))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        StoLegendItem("Apps ${String.format(Locale.US, "%.1f", storage.internalAppsGb)} GB", colors.appsHue)
                        StoLegendItem("Media ${String.format(Locale.US, "%.1f", storage.internalMediaGb)} GB", colors.filesHue)
                        StoLegendItem("System ${String.format(Locale.US, "%.1f", storage.internalSystemGb)} GB", colors.hardwareHue)
                        StoLegendItem(
                            "Free ${String.format(Locale.US, "%.1f", (total - storage.internalUsedGb).coerceAtLeast(0f))} GB",
                            colors.muted,
                            typography
                        )
                    }
                }
            }

            if (storage.sdCardPresent) {
                item(key = "sto_sd_panel") {
                    val colors = RubidiumTheme.colors
                    val spacing = RubidiumTheme.spacing
                    val sizes = RubidiumTheme.sizes
                    val total = storage.sdTotalGb.coerceAtLeast(1f)
                    val usedFrac = (storage.sdUsedGb / total).coerceIn(0f, 1f)
                    val freeGb = (total - storage.sdUsedGb).coerceAtLeast(0f)

                    Panel(testTag = "sto_sd_panel") {
                        SectionHeader(
                            title = storage.sdCardLabel,
                            actionLabel = String.format(Locale.US, "%.1f / %.0f GB", storage.sdUsedGb, storage.sdTotalGb),
                            actionColor = colors.cleanHue
                        )
                        Spacer(Modifier.height(spacing.gap))
                        SegBar(
                            progress = usedFrac,
                            hue = colors.cleanHue,
                            height = sizes.storageBarHeight
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = String.format(Locale.US, "%.1f GB available · Removable exFAT / ext4", freeGb),
                            style = RubidiumTheme.typography.label,
                            color = colors.muted
                        )
                    }
                }
            }

            item(key = "sto_controller_group") {
                SpecGroup(
                    title = "Controller & Encryption",
                    infoTitle = "Storage interface",
                    infoBody = storage.storageTypeExplanation,
                    onOpenInfo = onOpenInfo,
                    testTag = "sto_controller_group"
                ) {
                    SpecRow(
                        label = "Storage type",
                        value = storage.storageTypeLimitedLabel,
                        testTag = "sto_storage_type",
                        availability = storage.availability,
                        isLimitedAffected = true,
                        alwaysMarkLimited = true,
                        infoExplanation = storage.storageTypeExplanation,
                        onInfoClick = {
                            onOpenInfo("Storage type (Limited)", storage.storageTypeExplanation)
                        },
                        onCopyFeedback = onShowToast
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RubidiumTheme.sizes.segBarGap)
                            .background(RubidiumTheme.colors.well)
                    )
                    SpecRow(
                        label = "Userdata filesystem",
                        value = "f2fs · File-Based Encryption (AES-256-XTS)",
                        testTag = "sto_userdata_fs",
                        availability = storage.availability,
                        onCopyFeedback = onShowToast
                    )
                }
            }
        }
    }
}

@Composable
private fun StoLegendItem(
    label: String,
    dotColor: androidx.compose.ui.graphics.Color,
    typography: com.shabab.rubidium.ui.design.tokens.RubidiumTypographyTokens = RubidiumTheme.typography
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SignalDot(color = dotColor)
        Spacer(Modifier.width(RubidiumTheme.spacing.xs))
        Text(text = label, style = typography.label, color = RubidiumTheme.colors.ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MountEntryCard(mount: MountEntry) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(testTag = "sto_mount_${mount.id}") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mount.mountPoint,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = mount.device,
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
                LabPill(text = mount.filesystem, hue = colors.hardwareHue)
                LabPill(
                    text = if (mount.isReadWrite) "rw" else "ro",
                    hue = if (mount.isReadWrite) colors.cleanHue else colors.filesHue
                )
            }
        }
        if (mount.totalGb != null && mount.usedGb != null && mount.availableGb != null && mount.totalGb > 0f) {
            Spacer(Modifier.height(spacing.sm))
            SegBar(
                progress = (mount.usedGb / mount.totalGb).coerceIn(0f, 1f),
                hue = colors.hardwareHue,
                height = sizes.miniBarHeight
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = String.format(
                    Locale.US,
                    "%.1f / %.1f GB used · %.1f GB available",
                    mount.usedGb,
                    mount.totalGb,
                    mount.availableGb
                ),
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

@Composable
private fun PartitionCard(
    part: PartitionEntry,
    onOpenInfo: (String, String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "sto_part_${part.id}") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = part.name,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${part.sizeLabel} · ${part.filesystem}${if (part.isDynamic) " · Dynamic" else ""}",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(spacing.sm))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                LabPill(text = part.slotSuffix, hue = colors.appsHue)
                LabLimitedBadge(
                    testTag = "sto_part_${part.id}_limited",
                    onClick = {
                        onOpenInfo(
                            "${part.name} partition (Limited)",
                            "Android restricts raw GPT block offsets and vendor partition metadata on non-rooted user builds."
                        )
                    }
                )
            }
        }
    }
}
