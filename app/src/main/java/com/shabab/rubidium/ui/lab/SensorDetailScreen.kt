package com.shabab.rubidium.ui.lab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorRate
import com.shabab.rubidium.data.model.SensorReading
import com.shabab.rubidium.data.model.SensorTestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SensorDetailScreen(
    sensorId: String,
    viewModel: SensorsViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val plateHue = colors.hardwareHue

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    val sensorsList = (uiState.sensorsState as? ResourceState.Success)?.data
    val sensor = sensorsList?.firstOrNull { it.id == sensorId }

    InkLazyScaffold(
        title = sensor?.name ?: "Sensor Probe",
        overline = sensor?.vendor ?: "Hardware HAL",
        plateHue = plateHue,
        collapseOnScroll = true,
        titleTestTag = "sensor_detail_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back to Sensors",
                testTag = "sensor_detail_back_btn",
                onClick = onBack
            )
        },
        plateContent = if (sensor != null) {
            {
                val fg = LocalContentColor.current
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Numeral(
                        text = sensor.primarySummary.substringBefore(" "),
                        unit = sensor.unit,
                        size = NumeralSize.DISPLAY_72,
                        color = fg
                    )
                    Text(
                        text = "${uiState.rate.label} · ${sensor.testStatus.label}",
                        style = typography.label,
                        color = colors.mutedOn(plateHue, fg),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = spacing.sm)
                    )
                }
            }
        } else null,
        modifier = modifier
    ) {
        item(key = "sensor_detail_rate") {
            val rateOptions = remember {
                SensorRate.entries.map { it to it.label }
            }
            Segmented(
                options = rateOptions,
                selected = uiState.rate,
                onSelect = viewModel::selectRate,
                testTagPrefix = "sensor_rate"
            )
        }

        item(key = "sensor_detail_body") {
            StateContainer(
                state = uiState.sensorsState,
                onRetry = viewModel::retry,
                accentColor = plateHue,
                isEmpty = { list -> list.none { it.id == sensorId } },
                emptyContent = {
                    EmptyState(
                        title = "Sensor unavailable",
                        subtitle = "This hardware sensor could not be found on the active bus.",
                        accentColor = plateHue,
                        actionLabel = "Back to Sensors",
                        onAction = onBack
                    )
                }
            ) { list ->
                val current = list.first { it.id == sensorId }
                SensorDetailContent(
                    sensor = current,
                    onResetMinMax = { viewModel.resetMinMax(current.id) },
                    onRunTest = { viewModel.runTest(current.id, current.name) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SensorDetailContent(
    sensor: SensorReading,
    onResetMinMax: () -> Unit,
    onRunTest: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue
    val statusHue = when (sensor.testStatus) {
        SensorTestStatus.IDLE -> accent
        SensorTestStatus.RUNNING -> colors.appsHue
        SensorTestStatus.PASS -> colors.cleanHue
        SensorTestStatus.FAIL -> colors.danger
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "sensor_detail_visual_card") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(title = "Live Visualizer", modifier = Modifier.weight(1f))
                Chip(
                    label = sensor.testStatus.label,
                    selected = sensor.testStatus != SensorTestStatus.IDLE,
                    onClick = onRunTest,
                    testTag = "sensor_detail_status_pill",
                    leadingDotColor = statusHue
                )
            }
            Spacer(Modifier.height(spacing.gap))
            SensorSpecificVisual(
                sensor = sensor,
                accentColor = accent
            )
        }

        Panel(testTag = "sensor_detail_readout_card") {
            SectionHeader(title = "Live Readout (${sensor.unit})")
            Spacer(Modifier.height(spacing.md))
            if (sensor.hasThreeAxes) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    AxisNumeralColumn(
                        axis = "X",
                        value = String.format(Locale.US, "%.2f", sensor.x),
                        testTag = "sensor_axis_x",
                        modifier = Modifier.weight(1f)
                    )
                    AxisNumeralColumn(
                        axis = "Y",
                        value = String.format(Locale.US, "%.2f", sensor.y),
                        testTag = "sensor_axis_y",
                        modifier = Modifier.weight(1f)
                    )
                    AxisNumeralColumn(
                        axis = "Z",
                        value = String.format(Locale.US, "%.2f", sensor.z),
                        testTag = "sensor_axis_z",
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Numeral(
                    text = sensor.primarySummary,
                    size = NumeralSize.DISPLAY_72,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Continuous scalar stream",
                    style = typography.label,
                    color = colors.muted
                )
            }
        }

        Panel(testTag = "sensor_detail_chart_card") {
            SectionHeader(title = "Signal Waveform")
            Spacer(Modifier.height(spacing.md))
            LineChart(
                values = sensor.history,
                lineColor = colors.ink,
                dotColor = colors.signal,
                height = sizes.chartHeight
            )
        }

        Panel(testTag = "sensor_detail_bounds_card") {
            SectionHeader(title = "Captured Bounds & Self-Test")
            Spacer(Modifier.height(spacing.md))
            DefinitionGrid(
                items = listOf(
                    DefinitionItem(
                        label = "Min magnitude",
                        value = String.format(Locale.US, "%.2f %s", sensor.minMagnitude, sensor.unit),
                        testTag = "sensor_min_tile"
                    ),
                    DefinitionItem(
                        label = "Max magnitude",
                        value = String.format(Locale.US, "%.2f %s", sensor.maxMagnitude, sensor.unit),
                        testTag = "sensor_max_tile"
                    )
                )
            )
            Spacer(Modifier.height(spacing.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalDot(color = statusHue)
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = "${sensor.testStatus.label} · ${sensor.testNote}",
                    style = typography.label,
                    color = colors.ink
                )
            }
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Reset",
                    testTag = "sensor_reset_minmax_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Refresh,
                    onClick = onResetMinMax
                )
                InkButton(
                    text = "Run test",
                    testTag = "sensor_run_test_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.PlayArrow,
                    enabled = sensor.testStatus != SensorTestStatus.RUNNING,
                    onClick = onRunTest
                )
            }
        }
    }
}

@Composable
private fun AxisNumeralColumn(
    axis: String,
    value: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(
        modifier = modifier.testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Text(
            text = "$axis axis",
            style = typography.label,
            color = colors.muted
        )
        Numeral(
            text = value,
            size = NumeralSize.TITLE_32,
            color = colors.ink
        )
    }
}
