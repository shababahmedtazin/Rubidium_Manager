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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.ThermalZoneGroup
import com.shabab.rubidium.data.model.ThermalZoneReading
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.lab.LabChartSeries
import com.shabab.rubidium.ui.design.lab.LabLimitedBadge
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.MultiLineChart
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import java.util.Locale
import kotlin.math.roundToInt

enum class ThermalSortMode(val label: String) {
    NAME("Name"),
    TEMPERATURE("Temperature")
}

private fun convertTemp(tempC: Float, useFahrenheit: Boolean): Float =
    if (useFahrenheit) tempC * 9f / 5f + 32f else tempC

private fun formatTempNumber(tempC: Float, useFahrenheit: Boolean): String =
    String.format(Locale.US, "%.1f", convertTemp(tempC, useFahrenheit))

private fun formatTempFull(tempC: Float, useFahrenheit: Boolean): String {
    val unit = if (useFahrenheit) "°F" else "°C"
    return "${formatTempNumber(tempC, useFahrenheit)}$unit"
}

@Composable
private fun severityPillHue(severity: ThermalSeverityLevel): Color {
    val colors = RubidiumTheme.colors
    return when (severity) {
        ThermalSeverityLevel.NONE -> colors.cleanHue
        ThermalSeverityLevel.LIGHT -> colors.filesHue
        ThermalSeverityLevel.MODERATE -> colors.warn
        ThermalSeverityLevel.SEVERE -> colors.danger
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThermalPlateHero(
    thermal: ThermalTelemetry,
    useFahrenheit: Boolean,
    availability: LabAvailability,
    rawZoneNames: Boolean = false
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current

    val isUnsupported = availability is LabAvailability.Unsupported
    val unit = if (useFahrenheit) "°F" else "°C"
    val tempLabel = if (isUnsupported) "—" else formatTempNumber(thermal.highestTempC, useFahrenheit)
    val hottestLabel = if (rawZoneNames) {
        thermal.hottestZoneRawName.ifBlank { thermal.hottestZoneName }
    } else {
        thermal.hottestZoneName.ifBlank { "Peak zone" }
    }
    val subText = when {
        isUnsupported -> "Not on this device"
        availability is LabAvailability.Limited || thermal.zonesUnreadable ->
            "Battery sensor fallback · ${formatTempFull(thermal.batteryTempC, useFahrenheit)}"
        else -> "Hottest: $hottestLabel · Battery ${formatTempFull(thermal.batteryTempC, useFahrenheit)}"
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.gap),
        verticalArrangement = Arrangement.Center
    ) {
        Numeral(
            text = tempLabel,
            unit = if (isUnsupported) null else unit,
            size = NumeralSize.TITLE_32,
            color = fg
        )
        if (!isUnsupported) {
            LabPill(
                text = thermal.severity.label,
                hue = severityPillHue(thermal.severity),
                testTag = "thermal_severity_pill"
            )
        }
    }
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = subText,
        style = typography.label,
        color = colors.mutedOn(colors.hardwareHue, fg),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * W3.4 — thermal headroom panel, shared by the readable and the
 * Limited branches (the Limited case still shows status, headroom and
 * battery temperature). The meter shows the raw PowerManager value:
 * 0 = cool, 1 = at the severe-throttling threshold, so the hue runs
 * clean → danger as the fraction rises. A fraction below 0 means the
 * device does not support headroom: the meter hides and the Limited
 * note shows instead.
 */
private fun LazyListScope.thermalHeadroomItem(thermal: ThermalTelemetry) {
    item(key = "thm_headroom") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val supported = thermal.headroomFraction >= 0f
        val headroomPct = (thermal.headroomFraction * 100f).roundToInt().coerceIn(0, 100)
        val meterHue = when {
            thermal.headroomFraction <= 0.25f -> colors.cleanHue
            thermal.headroomFraction <= 0.45f -> colors.filesHue
            thermal.headroomFraction <= 0.7f -> colors.warn
            else -> colors.danger
        }

        Panel(testTag = "thm_headroom_panel") {
            SectionHeader(
                title = "Thermal headroom",
                actionLabel = if (supported) "$headroomPct%" else "—"
            )
            Spacer(Modifier.height(spacing.sm))
            if (supported) {
                Numeral(
                    text = String.format(Locale.US, "%.2f", thermal.headroomFraction),
                    unit = "used",
                    size = NumeralSize.TITLE_32,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.sm))
                SegBar(
                    progress = thermal.headroomFraction,
                    hue = meterHue,
                    marks = thermal.headroomThresholds
                )
                Spacer(Modifier.height(spacing.xs))
            }
            Text(
                text = thermal.headroomForecast,
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.thermalModuleItems(
    thermal: ThermalTelemetry,
    isPaused: Boolean,
    samplingRate: LabSamplingRate,
    useFahrenheit: Boolean,
    selectedZoneIds: Set<String>,
    searchQuery: String,
    sortMode: ThermalSortMode,
    rawZoneNames: Boolean,
    onTogglePaused: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onSelectUnit: (Boolean) -> Unit,
    onToggleZoneSeries: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSortMode: (ThermalSortMode) -> Unit,
    onToggleRawZoneNames: (Boolean) -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val avail = thermal.availability
    if (avail is LabAvailability.Unsupported) return

    val zonesRestricted = avail is LabAvailability.Limited || thermal.zonesUnreadable
    val readableZones = thermal.zones.filter { !it.isUnreadable }
    val hottestZone = readableZones.maxByOrNull { it.tempC }

    item(key = "thm_controls") {
        LiveSamplingBar(
            isPaused = isPaused,
            onTogglePaused = onTogglePaused,
            samplingRate = samplingRate,
            onSelectSamplingRate = onSelectSamplingRate,
            testTagPrefix = "thm",
            unitToggleContent = {
                Segmented(
                    options = listOf(false to "°C", true to "°F"),
                    selected = useFahrenheit,
                    onSelect = onSelectUnit,
                    testTagPrefix = "thm_unit"
                )
            }
        )
    }

    item(key = "thm_hottest_summary") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        val unit = if (useFahrenheit) "°F" else "°C"
        val hottestTitle = when {
            hottestZone == null -> "Unavailable"
            rawZoneNames -> hottestZone.rawName
            else -> hottestZone.name
        }
        val hottestTempText = hottestZone?.let { formatTempNumber(it.tempC, useFahrenheit) } ?: "—"

        Panel(testTag = "thm_hottest_summary_panel") {
            SectionHeader(
                title = "Hottest zone",
                actionLabel = "${readableZones.size}/${thermal.zones.size} readable"
            )
            Spacer(Modifier.height(spacing.sm))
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
                        text = hottestTitle,
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("thm_hottest_zone_name")
                    )
                    Text(
                        text = hottestZone?.group?.label ?: "No readable sensors",
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                Numeral(
                    text = hottestTempText,
                    unit = if (hottestZone != null) unit else null,
                    size = NumeralSize.TITLE_32,
                    color = colors.ink
                )
            }
        }
    }

    if (zonesRestricted) {
        item(key = "thm_limited_fallback_only") {
            val colors = RubidiumTheme.colors
            val sizes = RubidiumTheme.sizes
            val spacing = RubidiumTheme.spacing
            val typography = RubidiumTheme.typography

            SpecGroup(
                title = "Available thermal readings",
                infoTitle = "Unreadable thermal zones",
                infoBody = "Android restricts thermal zone files; showing status, headroom and battery temperature only.",
                onOpenInfo = onOpenInfo,
                testTag = "thm_limited_only_group"
            ) {
                SpecRow(
                    label = "Battery temperature",
                    value = formatTempFull(thermal.batteryTempC, useFahrenheit),
                    testTag = "thm_limited_battery_temp",
                    availability = avail,
                    onCopyFeedback = onShowToast
                )
                Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = sizes.minTouchTarget)
                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Thermal status",
                            style = typography.label,
                            color = colors.muted
                        )
                        Text(
                            text = thermal.severity.label,
                            style = typography.body,
                            color = colors.ink
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    LabPill(
                        text = thermal.severity.label,
                        hue = severityPillHue(thermal.severity),
                        testTag = "thm_limited_status_pill"
                    )
                }
            }
        }
        // W3.4 — the Limited case still shows headroom (status, headroom
        // and battery temperature only); the meter hides when the device
        // does not support it.
        thermalHeadroomItem(thermal)
    } else {
        thermalHeadroomItem(thermal)

        item(key = "thm_live_chart") {
            val colors = RubidiumTheme.colors
            val spacing = RubidiumTheme.spacing
            val seriesPalette = remember(colors) {
                listOf(
                    colors.hardwareHue,
                    colors.signal,
                    colors.appsHue,
                    colors.filesHue,
                    colors.cleanHue,
                    colors.warn,
                    colors.ink,
                    colors.danger
                )
            }

            val featuredChartZones = remember(readableZones) {
                val featuredIds = setOf("tz_cpu_big", "tz_gpu", "tz_skin_f", "tz_bat", "tz_modem", "tz_pmic_pri", "tz_npu")
                val preferred = readableZones.filter { it.id in featuredIds }
                if (preferred.isNotEmpty()) preferred else readableZones.take(6)
            }
            val activeZones = readableZones.filter { it.id in selectedZoneIds }
                .ifEmpty { featuredChartZones.take(2) }
            val chartSeries = activeZones.mapIndexed { idx, zone ->
                LabChartSeries(
                    id = zone.id,
                    label = if (rawZoneNames) zone.rawName else zone.name,
                    color = seriesPalette[idx % seriesPalette.size],
                    values = zone.history60s.map { convertTemp(it, useFahrenheit) },
                    latestLabel = formatTempFull(zone.tempC, useFahrenheit)
                )
            }
            val rangeLow = convertTemp(25f, useFahrenheit).roundToInt()
            val rangeHigh = convertTemp(65f, useFahrenheit).roundToInt()
            val unitLabel = if (useFahrenheit) "°F" else "°C"

            Panel(testTag = "thm_chart_panel") {
                SectionHeader(
                    title = "Zone temperature trend",
                    actionLabel = "${activeZones.size} active"
                )
                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("thm_zone_toggle_flow"),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    featuredChartZones.forEachIndexed { idx, zone ->
                        val isSelected = zone.id in selectedZoneIds
                        val chipColor = seriesPalette[idx % seriesPalette.size]
                        Chip(
                            label = if (rawZoneNames) zone.rawName else zone.name,
                            selected = isSelected,
                            leadingDotColor = chipColor,
                            selectedColor = chipColor,
                            testTag = "thm_zone_chip_${zone.id}",
                            onClick = { onToggleZoneSeries(zone.id) }
                        )
                    }
                }
                Spacer(Modifier.height(spacing.gap))
                MultiLineChart(
                    series = chartSeries,
                    minValue = convertTemp(25f, useFahrenheit),
                    maxValue = convertTemp(65f, useFahrenheit),
                    height = 188.dp,
                    rangeLabels = "$rangeLow$unitLabel" to "$rangeHigh$unitLabel"
                )
            }
        }
    }

    item(key = "thm_zone_search_controls") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography

        Panel(testTag = "thm_zone_controls_panel") {
            SectionHeader(
                title = "Thermal zones",
                actionLabel = "${ThermalZoneGroup.entries.size} groups"
            )
            Spacer(Modifier.height(spacing.sm))
            RubidiumSearchBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Search zone, subsystem, or raw name",
                inputTestTag = "thm_zone_search_input",
                accentColor = colors.hardwareHue
            )
            Spacer(Modifier.height(spacing.sm))
            Segmented(
                options = listOf(
                    ThermalSortMode.NAME to ThermalSortMode.NAME.label,
                    ThermalSortMode.TEMPERATURE to ThermalSortMode.TEMPERATURE.label
                ),
                selected = sortMode,
                onSelect = onSelectSortMode,
                testTagPrefix = "thm_sort",
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.minTouchTarget),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Raw zone names",
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Show kernel sysfs thermal_zone identifiers",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                InkSwitch(
                    checked = rawZoneNames,
                    onCheckedChange = onToggleRawZoneNames,
                    testTag = "thm_raw_names_switch",
                    onColor = colors.hardwareHue,
                    contentDescription = "Toggle raw zone names"
                )
            }
        }
    }

    val trimmedQuery = searchQuery.trim()
    val filteredZones = if (trimmedQuery.isEmpty()) {
        thermal.zones
    } else {
        thermal.zones.filter { zone ->
            zone.name.contains(trimmedQuery, ignoreCase = true) ||
                zone.rawName.contains(trimmedQuery, ignoreCase = true) ||
                zone.group.label.contains(trimmedQuery, ignoreCase = true)
        }
    }

    val groupedRaw = ThermalZoneGroup.entries.mapNotNull { grp ->
        val itemsForGrp = filteredZones.filter { it.group == grp }
        if (itemsForGrp.isEmpty()) {
            null
        } else {
            val sortedItems = when (sortMode) {
                ThermalSortMode.NAME -> itemsForGrp.sortedBy { z ->
                    (if (rawZoneNames) z.rawName else z.name).lowercase(Locale.US)
                }
                ThermalSortMode.TEMPERATURE -> itemsForGrp.sortedWith(
                    compareBy<ThermalZoneReading> { it.isUnreadable }
                        .thenByDescending { if (it.isUnreadable) Float.NEGATIVE_INFINITY else it.tempC }
                )
            }
            grp to sortedItems
        }
    }

    val grouped = when (sortMode) {
        ThermalSortMode.NAME -> groupedRaw
        ThermalSortMode.TEMPERATURE -> groupedRaw.sortedByDescending { (_, list) ->
            list.firstOrNull { !it.isUnreadable }?.tempC ?: Float.NEGATIVE_INFINITY
        }
    }

    if (grouped.isEmpty()) {
        item(key = "thm_zones_empty") {
            val colors = RubidiumTheme.colors
            EmptyState(
                title = "No thermal zones match \"$trimmedQuery\"",
                subtitle = "Try another subsystem name or clear the search query.",
                accentColor = colors.hardwareHue,
                actionLabel = "Clear search",
                onAction = { onSearchQueryChange("") }
            )
        }
    } else {
        items(
            items = grouped,
            key = { (grp, _) -> "thm_grp_${grp.name}" }
        ) { (grp, groupZones) ->
            val colors = RubidiumTheme.colors
            val sizes = RubidiumTheme.sizes
            SpecGroup(
                title = grp.label,
                testTag = "thm_group_${grp.name.lowercase()}"
            ) {
                groupZones.forEachIndexed { idx, zone ->
                    if (idx > 0) {
                        Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                    }
                    ThermalZoneRow(
                        zone = zone,
                        useFahrenheit = useFahrenheit,
                        rawZoneNames = rawZoneNames,
                        onOpenUnreadableInfo = {
                            onOpenInfo(
                                "Limited: ${if (rawZoneNames) zone.rawName else zone.name}",
                                "Android SELinux policies restrict direct reads from /sys/class/thermal for this sensor on this device."
                            )
                        },
                        onClick = {
                            val label = if (rawZoneNames) zone.rawName else zone.name
                            if (zone.isUnreadable) {
                                onShowToast("$label is not readable on this device")
                            } else {
                                onToggleZoneSeries(zone.id)
                                onShowToast("$label: ${formatTempFull(zone.tempC, useFahrenheit)}")
                            }
                        }
                    )
                }
            }
        }
    }

    if (!zonesRestricted) {
        item(key = "thm_throttling_events") {
            val colors = RubidiumTheme.colors
            val spacing = RubidiumTheme.spacing
            val sizes = RubidiumTheme.sizes
            val typography = RubidiumTheme.typography

            SpecGroup(
                title = "Throttling events",
                testTag = "thm_events_group"
            ) {
                if (thermal.throttlingEvents.isEmpty()) {
                    EmptyState(
                        title = "No recent throttling events",
                        subtitle = "No thermal backoff events logged in the current session.",
                        accentColor = colors.hardwareHue
                    )
                } else {
                    thermal.throttlingEvents.forEachIndexed { idx, evt ->
                        if (idx > 0) {
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = sizes.minTouchTarget)
                                .padding(horizontal = spacing.sm, vertical = spacing.xs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = evt.zoneName,
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    // W3.4 — the transition (from → to) when
                                    // known; the pill shows the exact status
                                    // name (Critical/Emergency/Shutdown).
                                    text = buildString {
                                        append(evt.timestamp)
                                        evt.fromSeverity?.let { from ->
                                            append(" · ${from.label} → ${evt.severity.label}")
                                        }
                                        append(" · Peak ${formatTempFull(evt.peakTempC, useFahrenheit)} (+${String.format(Locale.US, "%.1f", evt.deltaC)}°)")
                                    },
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            Spacer(Modifier.width(spacing.sm))
                            LabPill(
                                text = evt.exactStatusName ?: evt.severity.label,
                                hue = severityPillHue(evt.severity),
                                testTag = "thm_event_pill_${evt.id}"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThermalZoneRow(
    zone: ThermalZoneReading,
    useFahrenheit: Boolean,
    rawZoneNames: Boolean,
    onOpenUnreadableInfo: () -> Unit,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val displayName = if (rawZoneNames) zone.rawName else zone.name

    if (zone.isUnreadable) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.minTouchTarget)
                .clip(RoundedCornerShape(radii.chip))
                .inkPressable(
                    testTag = "thm_zone_row_${zone.id}",
                    onClick = onClick
                )
                .padding(horizontal = spacing.sm, vertical = spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = displayName,
                    style = typography.body,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "—",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(spacing.sm))
            LabLimitedBadge(
                testTag = "thm_zone_limited_${zone.id}",
                onClick = onOpenUnreadableInfo
            )
        }
        return
    }

    val frac = (zone.tempC / zone.limitC.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val barHue = when {
        frac >= 0.85f -> colors.danger
        frac >= 0.70f -> colors.warn
        frac >= 0.55f -> colors.filesHue
        else -> colors.cleanHue
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget)
            .clip(RoundedCornerShape(radii.chip))
            .inkPressable(
                testTag = "thm_zone_row_${zone.id}",
                onClick = onClick
            )
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = displayName,
                style = typography.body,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = formatTempFull(zone.tempC, useFahrenheit),
                style = typography.panelTitle,
                color = colors.ink,
                maxLines = 1
            )
        }
        SegBar(
            progress = frac,
            hue = barHue,
            height = sizes.miniBarHeight
        )
    }
}
