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
import com.shabab.rubidium.data.model.HardwareComponentEntry
import com.shabab.rubidium.data.model.HardwareDetectionState
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.LabLimitedBadge
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

@Composable
fun OverviewPlateHero(
    overview: HardwareOverviewTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val isUnsupported = availability is LabAvailability.Unsupported

    Numeral(
        text = if (isUnsupported) "—" else overview.deviceModel,
        size = NumeralSize.TITLE_32,
        color = fg
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = if (isUnsupported) "Not on this device" else overview.resolutionPx,
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

fun LazyListScope.overviewModuleItems(
    overview: HardwareOverviewTelemetry,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val avail = overview.availability
    if (avail is LabAvailability.Unsupported) return

    item(key = "overview_hero_summary") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography
        val total = overview.totalCount.coerceAtLeast(1)
        val detectedFrac = (overview.detectedCount.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        val needsRootCount = overview.hardwareItems.count { it.state == HardwareDetectionState.NEEDS_ROOT }
        val notDetectedCount = overview.hardwareItems.count { it.state == HardwareDetectionState.NOT_DETECTED }

        Panel(testTag = "overview_summary_panel") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Hardware inventory",
                        style = typography.label,
                        color = colors.muted
                    )
                    Numeral(
                        text = "Detected ${overview.detectedCount} of ${overview.totalCount}",
                        size = NumeralSize.TITLE_32,
                        color = colors.ink
                    )
                }
            }
            Spacer(Modifier.height(spacing.sm))
            SegBar(
                segments = listOf(
                    detectedFrac to colors.hardwareHue,
                    ((needsRootCount.toFloat() / total.toFloat()).coerceIn(0f, 1f)) to colors.warn,
                    ((notDetectedCount.toFloat() / total.toFloat()).coerceIn(0f, 1f)) to colors.well
                ),
                height = sizes.storageBarHeight
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "$needsRootCount need root · $notDetectedCount not detected · ${overview.unknownNodes.size} unknown nodes",
                style = typography.label,
                color = colors.muted
            )
        }
    }

    item(key = "overview_platform_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "Platform",
            infoTitle = "Platform identity",
            infoBody = "Core SoC platform, Android release, kernel build metadata, and active display resolution.",
            onOpenInfo = onOpenInfo,
            testTag = "overview_platform_group"
        ) {
            SpecRow(
                label = "Platform",
                value = overview.platformName,
                testTag = "overview_spec_platform",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Android version",
                value = overview.androidVersion,
                testTag = "overview_spec_android",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Kernel version and build",
                value = overview.kernelVersionAndBuild,
                testTag = "overview_spec_kernel",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Resolution",
                value = overview.resolutionPx,
                testTag = "overview_spec_resolution",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "overview_detected_hardware_group") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "Detected hardware",
            infoTitle = "Detected hardware drivers & chips",
            infoBody = "Lists board-level drivers and ICs discovered via Android HAL and public sysfs nodes. Protected PMIC/charger buses show Needs root; absent hardware shows Not detected.",
            onOpenInfo = onOpenInfo,
            testTag = "overview_detected_hardware_group"
        ) {
            overview.hardwareItems.forEachIndexed { idx, entry ->
                if (idx > 0) {
                    Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                }
                DetectedHardwareRow(
                    entry = entry,
                    availability = avail,
                    tagPrefix = "overview",
                    showCategorySuffix = false,
                    onOpenInfo = onOpenInfo,
                    onShowToast = onShowToast
                )
            }
        }
    }

    item(key = "overview_unknown_nodes_expand") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        ExpandRow(
            title = "Other unknown nodes (${overview.unknownNodes.size})",
            subtitle = "Unmapped sysfs & peripheral bus endpoints",
            initialExpanded = false,
            testTag = "overview_unknown_nodes_expand"
        ) {
            overview.unknownNodes.forEachIndexed { idx, node ->
                if (idx > 0) {
                    Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                }
                SpecRow(
                    label = "Node ${idx + 1}",
                    value = node,
                    testTag = "overview_unknown_node_$idx",
                    availability = avail,
                    isLimitedAffected = true,
                    onCopyFeedback = onShowToast
                )
            }
        }
    }
}

@Composable
internal fun DetectedHardwareRow(
    entry: HardwareComponentEntry,
    availability: LabAvailability,
    tagPrefix: String,
    showCategorySuffix: Boolean,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()

    val isDetected = entry.state == HardwareDetectionState.DETECTED
    val maskedByLimited = availability is LabAvailability.Limited && entry.isLimited && isDetected

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget)
            .clip(RoundedCornerShape(radii.chip))
            .inkPressable(
                testTag = "${tagPrefix}_row_${entry.id}",
                onClick = {
                    triggerHaptic(false)
                    when {
                        maskedByLimited -> onOpenInfo(
                            "${entry.label} (Limited)",
                            "Restricted telemetry counters return estimated placeholders on this build."
                        )
                        isDetected -> {
                            copyLabTextToClipboard(context, entry.label, entry.detectedValue)
                            onShowToast("Copied ${entry.label}")
                        }
                        entry.state == HardwareDetectionState.NEEDS_ROOT -> onOpenInfo(
                            entry.label,
                            "Reading ${entry.label} registers directly requires root permissions unavailable to user-space apps."
                        )
                        else -> onOpenInfo(
                            entry.label,
                            "No ${entry.label.lowercase()} driver or matching hardware node was detected on this device."
                        )
                    }
                }
            )
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = if (showCategorySuffix) "${entry.label} · ${entry.category}" else entry.label,
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = when {
                    maskedByLimited -> "—"
                    isDetected -> entry.detectedValue
                    entry.state == HardwareDetectionState.NEEDS_ROOT -> "Not readable without root"
                    else -> "No matching node reported"
                },
                style = typography.body,
                color = if (isDetected && !maskedByLimited) colors.ink else colors.muted
            )
        }
        Spacer(Modifier.width(spacing.sm))
        when (entry.state) {
            HardwareDetectionState.NEEDS_ROOT -> {
                LabPill(
                    text = "Needs root",
                    hue = colors.warn,
                    testTag = "${tagPrefix}_needs_root_pill_${entry.id}"
                )
            }
            HardwareDetectionState.NOT_DETECTED -> {
                LabPill(
                    text = "Not detected",
                    hue = colors.well,
                    testTag = "${tagPrefix}_not_detected_pill_${entry.id}"
                )
            }
            HardwareDetectionState.DETECTED -> {
                if (entry.isLimited) {
                    LabLimitedBadge(
                        testTag = "${tagPrefix}_limited_${entry.id}",
                        onClick = {
                            onOpenInfo(
                                "${entry.label} (Limited)",
                                "Detected via public hardware/HAL properties rather than raw kernel sysfs."
                            )
                        }
                    )
                }
            }
        }
    }
}
