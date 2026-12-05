package com.shabab.rubidium.ui.lab.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.LabSensorEntry
import com.shabab.rubidium.data.model.LabSensorGroup
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AreaChart
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

@Composable
internal fun ColumnScope.SensorsPlateHero(
    telemetry: SensorsModuleTelemetry,
    selectedSensor: LabSensorEntry?,
    availability: LabAvailability,
    onTestAll: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val fg = LocalContentColor.current
    val plateHue = colors.hardwareHue

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (selectedSensor != null) {
                Text(
                    text = selectedSensor.name,
                    style = typography.title,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("sensor_detail_hero_name")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "${selectedSensor.group.title} · ${selectedSensor.vendor}",
                    style = typography.label,
                    color = colors.mutedOn(plateHue, fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Numeral(
                    text = if (availability is LabAvailability.Unsupported) "—" else "${telemetry.activeCount}",
                    unit = if (availability is LabAvailability.Unsupported) null else "active",
                    size = NumeralSize.TITLE_32,
                    color = fg,
                    modifier = Modifier.testTag("sensors_hero_count")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = when (availability) {
                        LabAvailability.Unsupported -> "Not on this device"
                        is LabAvailability.Limited -> "Limited telemetry · ${telemetry.totalCount} listed"
                        else -> "Motion, Position, Environment & Other"
                    },
                    style = typography.label,
                    color = colors.mutedOn(plateHue, fg),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (availability !is LabAvailability.Unsupported) {
            Spacer(Modifier.width(spacing.sm))
            InkButton(
                text = "Test all",
                testTag = "sensors_plate_test_all_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.Science,
                compact = true,
                onClick = onTestAll
            )
        }
    }
}

private val coreSensorIdsOrder = listOf(
    "accelerometer",
    "ambient_light",
    "proximity",
    "magnetometer",
    "gyroscope",
    "barometer"
)

internal fun LazyListScope.sensorsModuleItems(
    telemetry: SensorsModuleTelemetry,
    selectedSensorId: String?,
    samplingRate: LabSamplingRate,
    isHeld: Boolean,
    onSelectSensor: (String) -> Unit,
    onClearSelectedSensor: () -> Unit,
    onGrantActivityPermission: () -> Unit,
    onToggleHold: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onResetSensor: (String) -> Unit,
    onRunSensorTest: (String) -> Unit,
    onTestAllSensors: () -> Unit = {},
    onOpenSensorInfoSheet: (LabSensorEntry) -> Unit = {},
    onOpenAllSensors: () -> Unit = {},
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (telemetry.availability is LabAvailability.Unsupported) return

    val selectedSensor = selectedSensorId?.let { id ->
        telemetry.sensors.firstOrNull { it.id == id }
    }

    if (selectedSensor != null) {
        sensorDetailItems(
            sensor = selectedSensor,
            samplingRate = samplingRate,
            isHeld = isHeld,
            onBackToList = onClearSelectedSensor,
            onGrantActivityPermission = onGrantActivityPermission,
            onToggleHold = onToggleHold,
            onSelectSamplingRate = onSelectSamplingRate,
            onReset = { onResetSensor(selectedSensor.id) },
            onRunTest = { onRunSensorTest(selectedSensor.id) },
            onOpenInfo = onOpenInfo,
            onShowToast = onShowToast
        )
    } else {
        sensorsCoreFirstItems(
            telemetry = telemetry,
            onSelectSensor = onSelectSensor,
            onRunSensorTest = onRunSensorTest,
            onTestAllSensors = onTestAllSensors,
            onOpenSensorInfoSheet = onOpenSensorInfoSheet,
            onOpenAllSensors = onOpenAllSensors
        )
    }
}

private fun LazyListScope.sensorsCoreFirstItems(
    telemetry: SensorsModuleTelemetry,
    onSelectSensor: (String) -> Unit,
    onRunSensorTest: (String) -> Unit,
    onTestAllSensors: () -> Unit,
    onOpenSensorInfoSheet: (LabSensorEntry) -> Unit,
    onOpenAllSensors: () -> Unit
) {
    val coreSensors = coreSensorIdsOrder.mapNotNull { id ->
        telemetry.sensors.firstOrNull { it.id == id }
    }

    item(key = "sensors_core_hdr") {
        SectionHeader(
            title = "Core sensors",
            actionLabel = "${coreSensors.size}",
            modifier = Modifier.testTag("sensors_group_core")
        )
    }

    items(
        items = coreSensors,
        key = { "core_sensor_row_${it.id}" }
    ) { sensor ->
        CoreSensorListRow(
            sensor = sensor,
            onClick = { onSelectSensor(sensor.id) },
            onTestClick = { onRunSensorTest(sensor.id) },
            onInfoClick = { onOpenSensorInfoSheet(sensor) }
        )
    }

    item(key = "sensors_test_all_btn_item") {
        val colors = RubidiumTheme.colors
        InkButton(
            text = "Test all sensors",
            testTag = "sensors_test_all_btn",
            variant = InkButtonVariant.SIGNAL,
            hue = colors.hardwareHue,
            icon = Icons.Rounded.Science,
            onClick = onTestAllSensors,
            modifier = Modifier.fillMaxWidth()
        )
    }

    item(key = "sensors_all_btn") {
        InkButton(
            text = "All sensors (${telemetry.sensors.size})",
            testTag = "sensors_all_sensors_btn",
            variant = InkButtonVariant.INK,
            icon = Icons.Rounded.Sensors,
            onClick = onOpenAllSensors,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoreSensorListRow(
    sensor: LabSensorEntry,
    onClick: () -> Unit,
    onTestClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes

    val dotColor = when (sensor.availability) {
        LabAvailability.Available -> colors.cleanHue
        is LabAvailability.NeedsPermission -> colors.filesHue
        is LabAvailability.Limited -> colors.hardwareHue
        LabAvailability.Unsupported -> colors.muted
    }

    Panel(
        contentPadding = spacing.sm,
        testTag = "core_sensor_panel_${sensor.id}"
    ) {
        ListRow(
            title = sensor.name,
            subtitle = if (sensor.availability is LabAvailability.Unsupported) {
                "Not on this device"
            } else {
                sensor.liveSummary
            },
            testTag = "core_sensor_row_${sensor.id}",
            leadingContent = {
                ShapeTile(
                    icon = labSensorIcon(sensor.id),
                    shape = sensor.shape,
                    hue = if (sensor.availability is LabAvailability.Unsupported) colors.well else colors.hardwareHue,
                    size = sizes.shapeTileSmall,
                    contentDescription = sensor.name
                )
            },
            trailingContent = {
                SignalDot(
                    color = dotColor,
                    modifier = Modifier.testTag("core_sensor_dot_${sensor.id}")
                )
            },
            bottomContent = {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    InkButton(
                        text = "TEST",
                        testTag = "core_sensor_test_${sensor.id}",
                        variant = InkButtonVariant.SIGNAL,
                        hue = colors.hardwareHue,
                        compact = true,
                        onClick = onTestClick
                    )
                    InkButton(
                        text = "INFO",
                        testTag = "core_sensor_info_${sensor.id}",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Info,
                        compact = true,
                        onClick = onInfoClick
                    )
                    if (sensor.testOutcome != LabTestOutcome.PENDING) {
                        val badgeBg = when (sensor.testOutcome) {
                            LabTestOutcome.PASS -> colors.cleanHue
                            LabTestOutcome.FAIL -> colors.danger
                            LabTestOutcome.SKIPPED -> colors.well
                            LabTestOutcome.PENDING -> colors.well
                        }
                        LabPill(
                            text = sensor.testOutcome.label,
                            hue = badgeBg,
                            testTag = "core_sensor_outcome_${sensor.id}"
                        )
                    }
                }
            },
            onClick = onClick
        )
    }
}

private fun LazyListScope.sensorsGroupedListItems(
    telemetry: SensorsModuleTelemetry,
    onSelectSensor: (String) -> Unit,
    onGrantActivityPermission: () -> Unit,
    onOpenInfo: (String, String) -> Unit
) {
    val stepSensor = telemetry.sensors.firstOrNull { it.id == "step_counter" }
    val stepNeedsPerm = stepSensor?.availability as? LabAvailability.NeedsPermission

    LabSensorGroup.entries.sortedBy { it.sortOrder }.forEach { group ->
        val entries = telemetry.sensors.filter { it.group == group }
        if (entries.isNotEmpty()) {
            item(key = "sensors_group_hdr_${group.name}") {
                SectionHeader(
                    title = group.title,
                    actionLabel = "${entries.size}",
                    modifier = Modifier.testTag("sensors_group_${group.name.lowercase()}")
                )
            }

            if (group == LabSensorGroup.MOTION &&
                stepNeedsPerm != null &&
                telemetry.availability is LabAvailability.Available
            ) {
                item(key = "sensors_step_perm_banner") {
                    AvailabilityBanner(
                        availability = stepNeedsPerm,
                        onGrantPermission = onGrantActivityPermission,
                        onOpenInfo = onOpenInfo,
                        modifier = Modifier.testTag("sensors_step_permission_banner")
                    )
                }
            }

            items(
                items = entries,
                key = { "sensor_row_${it.id}" }
            ) { sensor ->
                SensorGroupedRow(
                    sensor = sensor,
                    onClick = { onSelectSensor(sensor.id) }
                )
            }
        }
    }
}

@Composable
private fun SensorGroupedRow(
    sensor: LabSensorEntry,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    val dotColor = when (sensor.availability) {
        LabAvailability.Available -> colors.cleanHue
        is LabAvailability.NeedsPermission -> colors.filesHue
        is LabAvailability.Limited -> colors.hardwareHue
        LabAvailability.Unsupported -> colors.muted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.listRowMinHeight)
            .clip(RoundedCornerShape(radii.panel))
            .background(colors.surface)
            .inkPressable(
                testTag = "sensor_row_${sensor.id}",
                onClick = onClick
            )
            .padding(horizontal = spacing.gap, vertical = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        ShapeTile(
            icon = labSensorIcon(sensor.id),
            shape = sensor.shape,
            hue = if (sensor.availability is LabAvailability.Unsupported) colors.well else colors.hardwareHue,
            size = sizes.shapeTileSmall,
            contentDescription = sensor.name
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = sensor.name,
                style = typography.panelTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (sensor.availability is LabAvailability.Unsupported) {
                    "Not on this device"
                } else {
                    sensor.liveSummary
                },
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (sensor.availability !is LabAvailability.Unsupported && sensor.history.size >= 2) {
            LineChart(
                values = sensor.history.takeLast(12),
                lineColor = colors.ink,
                dotColor = colors.hardwareHue,
                height = sizes.microSparklineHeight,
                compact = true,
                modifier = Modifier.width(sizes.microSparklineWidth)
            )
        }

        SignalDot(color = dotColor)
    }
}

private fun LazyListScope.sensorDetailItems(
    sensor: LabSensorEntry,
    samplingRate: LabSamplingRate,
    isHeld: Boolean,
    onBackToList: () -> Unit,
    onGrantActivityPermission: () -> Unit,
    onToggleHold: () -> Unit,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    onReset: () -> Unit,
    onRunTest: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
) {
    item(key = "sensor_detail_back_bar") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            InkButton(
                text = "All sensors",
                testTag = "sensor_detail_back_list_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                compact = true,
                onClick = onBackToList
            )
            if (sensor.testOutcome != LabTestOutcome.PENDING) {
                val badgeBg = when (sensor.testOutcome) {
                    LabTestOutcome.PASS -> RubidiumTheme.colors.cleanHue
                    LabTestOutcome.FAIL -> RubidiumTheme.colors.danger
                    LabTestOutcome.SKIPPED -> RubidiumTheme.colors.well
                    LabTestOutcome.PENDING -> RubidiumTheme.colors.well
                }
                LabPill(
                    text = "Test: ${sensor.testOutcome.label}",
                    hue = badgeBg,
                    testTag = "sensor_detail_test_badge"
                )
            }
        }
    }

    if (sensor.availability !is LabAvailability.Available) {
        item(key = "sensor_detail_avail_banner") {
            AvailabilityBanner(
                availability = sensor.availability,
                onGrantPermission = onGrantActivityPermission,
                onOpenInfo = onOpenInfo
            )
        }
    }

    item(key = "sensor_detail_live_axes") {
        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val typography = RubidiumTheme.typography
        Panel(modifier = Modifier.testTag("sensor_detail_axes_panel")) {
            if (sensor.hasThreeAxes) {
                val fontScale = LocalDensity.current.fontScale
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth < 340.dp || fontScale >= 1.3f) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                AxisReadoutColumn("X", sensor.x, sensor.unit, Modifier.weight(1f))
                                AxisReadoutColumn("Y", sensor.y, sensor.unit, Modifier.weight(1f))
                            }
                            AxisReadoutColumn("Z", sensor.z, sensor.unit, Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            AxisReadoutColumn("X", sensor.x, sensor.unit, Modifier.weight(1f))
                            AxisReadoutColumn("Y", sensor.y, sensor.unit, Modifier.weight(1f))
                            AxisReadoutColumn("Z", sensor.z, sensor.unit, Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Text(
                    text = "Live readout",
                    style = typography.label,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.xs))
                Numeral(
                    text = if (sensor.availability is LabAvailability.Unsupported) {
                        "—"
                    } else {
                        String.format(Locale.US, "%.1f", sensor.x)
                    },
                    unit = if (sensor.availability is LabAvailability.Unsupported) null else sensor.unit,
                    size = NumeralSize.TITLE_32,
                    color = colors.ink
                )
            }
        }
    }

    if (sensor.availability !is LabAvailability.Unsupported) {
        item(key = "sensor_detail_visual") {
            SensorLabVisualPanel(
                sensor = sensor,
                accentColor = RubidiumTheme.colors.hardwareHue
            )
        }

        item(key = "sensor_detail_area_chart") {
            val colors = RubidiumTheme.colors
            val spacing = RubidiumTheme.spacing
            val typography = RubidiumTheme.typography
            Panel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live signal trace (${sensor.unit})",
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isHeld) {
                        Spacer(Modifier.width(spacing.sm))
                        LabPill(
                            text = "Held",
                            hue = colors.hardwareHue
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
                AreaChart(
                    values = sensor.history,
                    lineColor = colors.ink,
                    fillColor = colors.hardwareHue.copy(alpha = 0.22f),
                    dotColor = colors.hardwareHue,
                    testTag = "sensor_detail_area_chart"
                )
            }
        }
    }

    item(key = "sensor_detail_controls") {
        val spacing = RubidiumTheme.spacing
        val colors = RubidiumTheme.colors
        val typography = RubidiumTheme.typography
        Panel {
            Text(
                text = "Sampling rate",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.sm))
            Segmented(
                options = LabSamplingRate.entries.map { it to it.label },
                selected = samplingRate,
                onSelect = onSelectSamplingRate,
                testTagPrefix = "sensor_sampling"
            )
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = if (isHeld) "Resume" else "Hold",
                    testTag = "sensor_hold_btn",
                    variant = if (isHeld) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                    icon = if (isHeld) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    onClick = onToggleHold,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Reset",
                    testTag = "sensor_reset_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Refresh,
                    onClick = onReset,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = "Run test",
                testTag = "sensor_run_test_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.CheckCircle,
                onClick = onRunTest,
                modifier = Modifier.fillMaxWidth()
            )
            if (sensor.testOutcome != LabTestOutcome.PENDING && sensor.testSummaryNote.isNotBlank()) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "${sensor.testOutcome.label} · ${sensor.testSummaryNote}",
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("sensor_test_result_note")
                )
            }
        }
    }

    item(key = "sensor_detail_specs") {
        val colors = RubidiumTheme.colors
        val sizes = RubidiumTheme.sizes
        val rows = listOf(
            "Vendor" to sensor.vendor,
            "Type" to sensor.sensorTypeString,
            "Power" to sensor.powerMa,
            "Resolution" to sensor.resolution,
            "Max range" to sensor.maxRange,
            "Min delay" to sensor.minDelayUs,
            "FIFO size" to sensor.fifoSize,
            "Wake-up flag" to if (sensor.isWakeUp) "Yes (hardware wake)" else "No",
            "Dynamic flag" to if (sensor.isDynamic) "Yes (hot-plug)" else "No (built-in)"
        )
        SpecGroup(
            title = "Sensor details",
            infoTitle = "Hardware sensor metadata",
            infoBody = "Reported directly by Android SensorManager: vendor chip, current draw in mA, quantization resolution, max range, minimum sampling delay in microseconds, hardware FIFO batch buffer, and wake-up / dynamic flags.",
            onOpenInfo = onOpenInfo,
            testTag = "sensor_detail_specs_group"
        ) {
            rows.forEachIndexed { idx, (label, value) ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.segBarGap)
                            .background(colors.well)
                    )
                }
                SpecRow(
                    label = label,
                    value = value,
                    testTag = "sensor_spec_${label.lowercase().replace(" ", "_")}",
                    availability = sensor.availability,
                    onCopyFeedback = onShowToast
                )
            }
        }
    }
}

@Composable
private fun AxisReadoutColumn(
    axis: String,
    value: Float,
    unit: String,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    Column(modifier = modifier) {
        Text(
            text = "$axis ($unit)",
            style = typography.label,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Numeral(
            text = String.format(Locale.US, "%.2f", value),
            size = NumeralSize.VITAL_22,
            color = colors.ink
        )
    }
}

@Composable
internal fun SensorInfoSheet(
    sensor: LabSensorEntry,
    onOpenLiveView: () -> Unit,
    onDismiss: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val triggerHaptic = rememberInstrumentHaptic()

    BackHandler(onBack = onDismiss)

    Sheet(
        onDismiss = onDismiss,
        title = sensor.name,
        subtitle = "${sensor.group.title} · Hardware metadata",
        accentColor = colors.hardwareHue
    ) {
        val specRows = listOf(
            "Vendor" to sensor.vendor,
            "Type" to sensor.sensorTypeString,
            "Power" to sensor.powerMa,
            "Resolution" to sensor.resolution,
            "Max range" to sensor.maxRange,
            "Min delay" to sensor.minDelayUs,
            "FIFO" to sensor.fifoSize,
            "Wake-up flag" to if (sensor.isWakeUp) "Yes (hardware wake)" else "No"
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sensor_info_sheet"),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            specRows.forEachIndexed { idx, (label, value) ->
                if (idx > 0) {
                    Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                }
                SpecRow(
                    label = label,
                    value = value,
                    testTag = "sensor_info_sheet_${label.lowercase().replace(" ", "_")}",
                    availability = sensor.availability,
                    onCopyFeedback = onShowToast
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Copy",
                testTag = "sensor_info_sheet_copy_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.ContentCopy,
                onClick = {
                    triggerHaptic(false)
                    val payload = specRows.joinToString("\n") { "${it.first}: ${it.second}" }
                    copyLabTextToClipboard(
                        context = context,
                        label = sensor.name,
                        value = "${sensor.name}\n$payload",
                        isSensitive = false
                    )
                    onShowToast("Copied ${sensor.name} metadata")
                },
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Live view",
                testTag = "sensor_info_sheet_live_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = colors.hardwareHue,
                onClick = {
                    onDismiss()
                    onOpenLiveView()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun AllSensorsDialog(
    telemetry: SensorsModuleTelemetry,
    onSelectSensor: (String) -> Unit,
    onGrantActivityPermission: () -> Unit,
    onOpenInfo: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes

    BackHandler(onBack = onDismiss)

    ComposeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        InkLazyScaffold(
            title = "All sensors (${telemetry.sensors.size})",
            overline = "${telemetry.activeCount} active · Motion, Position, Environment & Other",
            plateHue = colors.hardwareHue,
            collapseOnScroll = false,
            titleTestTag = "all_sensors_dialog_title",
            includeDockClearance = false,
            leadingAction = {
                ShapeTile(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    shape = RubidiumShape.PILL,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Back",
                    testTag = "all_sensors_dialog_back_btn",
                    onClick = onDismiss
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("all_sensors_dialog")
        ) {
            sensorsGroupedListItems(
                telemetry = telemetry,
                onSelectSensor = { id ->
                    onDismiss()
                    onSelectSensor(id)
                },
                onGrantActivityPermission = onGrantActivityPermission,
                onOpenInfo = onOpenInfo
            )
        }
    }
}
