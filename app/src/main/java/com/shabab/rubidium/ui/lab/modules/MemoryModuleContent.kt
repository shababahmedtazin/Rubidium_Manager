package com.shabab.rubidium.ui.lab.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

private fun fmtGb(gb: Float): String = String.format(Locale.US, "%.2f GB", gb)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryPlateHero(
    memory: MemoryTelemetry,
    availability: LabAvailability
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current

    val isUnsupported = availability is LabAvailability.Unsupported
    val usedLabel = String.format(Locale.US, "%.1f / %.0f", memory.usedGb, memory.totalGb)

    if (isUnsupported) {
        Numeral(
            text = "—",
            size = NumeralSize.TITLE_32,
            color = fg
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "Not on this device",
            style = typography.label,
            color = colors.mutedOn(colors.hardwareHue, fg)
        )
        return
    }

    Numeral(
        text = usedLabel,
        unit = "GB used",
        size = NumeralSize.TITLE_32,
        color = fg,
        modifier = Modifier
    )
    Spacer(Modifier.height(spacing.sm))

    val total = memory.totalGb.coerceAtLeast(0.1f)
    val usedFrac = (memory.usedGb / total).coerceIn(0f, 1f)
    val cachedFrac = (memory.cachedGb / total).coerceIn(0f, 1f)
    val freeFrac = (memory.freeGb / total).coerceIn(0f, 1f)

    val usedSegColor = fg
    val cachedSegColor = colors.filesHue
    val freeSegColor = colors.cleanHue
    val trackBg = colors.plate.copy(alpha = 0.25f)

    SegBar(
        segments = listOf(
            usedFrac to usedSegColor,
            cachedFrac to cachedSegColor,
            freeFrac to freeSegColor
        ),
        height = sizes.storageBarHeight,
        trackColor = trackBg
    )
    Spacer(Modifier.height(spacing.xs))
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.gap),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        MemoryLegendDot("Used ${String.format(Locale.US, "%.1f", memory.usedGb)} GB", usedSegColor, fg)
        MemoryLegendDot("Cached ${String.format(Locale.US, "%.1f", memory.cachedGb)} GB", cachedSegColor, fg)
        MemoryLegendDot("Free ${String.format(Locale.US, "%.1f", memory.freeGb)} GB", freeSegColor, fg)
    }
}

@Composable
private fun MemoryLegendDot(
    text: String,
    dotColor: androidx.compose.ui.graphics.Color,
    textColor: androidx.compose.ui.graphics.Color
) {
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        SignalDot(color = dotColor)
        Text(
            text = text,
            style = typography.label,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun LazyListScope.memoryModuleItems(
    memory: MemoryTelemetry,
    isPaused: Boolean,
    samplingRate: LabSamplingRate,
    onTogglePaused: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onOpenStorageModule: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val avail = memory.availability
    if (avail is LabAvailability.Unsupported) return

    item(key = "mem_controls") {
        LiveSamplingBar(
            isPaused = isPaused,
            onTogglePaused = onTogglePaused,
            samplingRate = samplingRate,
            onSelectSamplingRate = onSelectSamplingRate,
            testTagPrefix = "mem"
        )
    }

    item(key = "mem_live_chart") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        Panel(testTag = "mem_live_chart_panel") {
            SectionHeader(
                title = "Used RAM (live)",
                actionLabel = String.format(Locale.US, "%.2f / %.0f GB", memory.usedGb, memory.totalGb),
                actionColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.gap))
            LineChart(
                values = memory.usedHistory60s,
                lineColor = colors.ink,
                dotColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "60-second working set + page footprint",
                style = typography.label,
                color = colors.muted
            )
        }
    }

    item(key = "mem_breakdown") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "RAM breakdown",
            infoTitle = "Android memory accounting",
            infoBody = "Android keeps recently closed apps in Cached RAM so cold starts are faster; Available equals Free plus reclaimable Cached memory.",
            onOpenInfo = onOpenInfo,
            testTag = "mem_breakdown_group"
        ) {
            val rows = listOf(
                "Total" to fmtGb(memory.totalGb),
                "Used" to fmtGb(memory.usedGb),
                "Cached" to fmtGb(memory.cachedGb),
                "Free" to fmtGb(memory.freeGb),
                "Available" to fmtGb(memory.availableGb),
                "Buffers" to fmtGb(memory.buffersGb),
                "Shared" to fmtGb(memory.sharedGb)
            )
            rows.forEachIndexed { idx, (label, value) ->
                if (idx > 0) {
                    Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                }
                SpecRow(
                    label = label,
                    value = value,
                    testTag = "mem_row_${label.lowercase()}",
                    availability = avail,
                    onCopyFeedback = onShowToast
                )
            }
        }
    }

    item(key = "mem_zram") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography
        SpecGroup(
            title = "ZRAM",
            infoTitle = "Compressed in-RAM swap",
            infoBody = "ZRAM compresses cold anonymous memory pages inside DRAM rather than wearing out UFS flash storage.",
            onOpenInfo = onOpenInfo,
            testTag = "mem_zram_group"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Status",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = if (memory.zramEnabled) "On" else "Off",
                    hue = if (memory.zramEnabled) colors.cleanHue else colors.well,
                    testTag = "mem_zram_status_pill"
                )
            }
            Spacer(Modifier.height(spacing.xs))
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Size",
                value = fmtGb(memory.zramSizeGb),
                testTag = "mem_zram_size",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Used",
                value = fmtGb(memory.zramUsedGb),
                testTag = "mem_zram_used",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Compression algorithm",
                value = memory.zramAlgorithm,
                testTag = "mem_zram_alg",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Ratio",
                value = memory.zramRatio,
                testTag = "mem_zram_ratio",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "mem_swap") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "Swap",
            testTag = "mem_swap_group"
        ) {
            SpecRow(
                label = "Total",
                value = fmtGb(memory.swapTotalGb),
                testTag = "mem_swap_total",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Used",
                value = fmtGb(memory.swapUsedGb),
                testTag = "mem_swap_used",
                availability = avail,
                isLimitedAffected = true,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "mem_heap_limits") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        SpecGroup(
            title = "Heap limits",
            infoTitle = "ART per-app heap ceiling",
            infoBody = "ActivityManager.getMemoryClass defines the standard Dalvik/ART heap ceiling before apps opt into largeHeap.",
            onOpenInfo = onOpenInfo,
            testTag = "mem_heap_group"
        ) {
            SpecRow(
                label = "Memory class",
                value = "${memory.memoryClassMb} MB",
                testTag = "mem_heap_class",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Large memory class",
                value = "${memory.largeMemoryClassMb} MB",
                testTag = "mem_heap_large",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Low-RAM device flag",
                value = if (memory.isLowRamDevice) "True (ActivityManager.isLowRamDevice)" else "False",
                testTag = "mem_low_ram_flag",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "mem_ram_type") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val explanation =
            "DRAM generation, frequency bin, and rank metadata require privileged memory-controller sysfs nodes blocked from normal apps."
        SpecGroup(
            title = "Hardware bus",
            testTag = "mem_bus_group"
        ) {
            SpecRow(
                label = "RAM spec",
                value = memory.ramSpecLabel,
                testTag = "mem_ram_spec",
                availability = avail,
                isLimitedAffected = true,
                alwaysMarkLimited = true,
                infoExplanation = explanation,
                onInfoClick = { onOpenInfo("Limited: RAM spec", explanation) },
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "RAM type and speed",
                value = memory.ramTypeAndSpeed,
                testTag = "mem_ram_type_speed",
                availability = avail,
                isLimitedAffected = true,
                alwaysMarkLimited = true,
                infoExplanation = explanation,
                onInfoClick = { onOpenInfo("Limited: RAM type and speed", explanation) },
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "mem_internal_storage") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val total = memory.internalStorageTotalGb.coerceAtLeast(0.1f)
        val usedFrac = (memory.internalStorageUsedGb / total).coerceIn(0f, 1f)
        val freeFrac = (memory.internalStorageFreeGb / total).coerceIn(0f, 1f)
        val usedPct = usedFrac * 100f

        SpecGroup(
            title = "Internal storage",
            infoTitle = "Internal flash volume",
            infoBody = "Primary user-data partition summary mounted alongside RAM telemetry.",
            onOpenInfo = onOpenInfo,
            testTag = "mem_internal_storage_group"
        ) {
            SegBar(
                segments = listOf(
                    usedFrac to colors.hardwareHue,
                    freeFrac to colors.well
                ),
                height = sizes.storageBarHeight
            )
            Spacer(Modifier.height(spacing.sm))
            SpecRow(
                label = "Free",
                value = String.format(Locale.US, "%.1f GB", memory.internalStorageFreeGb),
                testTag = "mem_internal_free",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Used",
                value = String.format(Locale.US, "%.1f GB (%.1f%%)", memory.internalStorageUsedGb, usedPct),
                testTag = "mem_internal_used",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Total",
                value = String.format(Locale.US, "%.1f GB", memory.internalStorageTotalGb),
                testTag = "mem_internal_total",
                availability = avail,
                onCopyFeedback = onShowToast
            )
            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
            SpecRow(
                label = "Primary mount path",
                value = memory.internalStoragePrimaryMount,
                testTag = "mem_internal_mount",
                availability = avail,
                onCopyFeedback = onShowToast
            )
        }
    }

    item(key = "mem_link_storage") {
        val colors = RubidiumTheme.colors
        Panel(
            contentPadding = RubidiumTheme.spacing.sm,
            testTag = "mem_storage_link_panel"
        ) {
            ListRow(
                title = "Storage & Mounts",
                subtitle = "Inspect UFS 4.0 flash, f2fs partitions, and mount flags",
                icon = Icons.Rounded.Storage,
                shape = RubidiumShape.GEM,
                hue = colors.hardwareHue,
                onClick = onOpenStorageModule,
                testTag = "mem_open_storage_link",
                trailingContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.muted
                    )
                }
            )
        }
    }
}
