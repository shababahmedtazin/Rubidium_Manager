package com.shabab.rubidium.ui.lab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorReading
import com.shabab.rubidium.data.model.SensorTestStatus
import com.shabab.rubidium.data.model.SensorType
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.MorphLoader
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SensorsScreen(
    viewModel: SensorsViewModel,
    onBack: () -> Unit,
    onOpenSensorDetail: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val plateHue = colors.hardwareHue
    val isError = uiState.sensorsState is ResourceState.Error

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    val sensors = (uiState.sensorsState as? ResourceState.Success)?.data.orEmpty()
    val passedCount = sensors.count { it.testStatus == SensorTestStatus.PASS }

    BackHandler(enabled = uiState.isTestingAll) {
        viewModel.cancelAllTests()
    }

    InkLazyScaffold(
        title = stringResource(R.string.lab_sensors),
        overline = "Hardware probes · ${uiState.rate.label}",
        plateHue = plateHue,
        collapseOnScroll = true,
        titleTestTag = "sensors_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back to Tools",
                testTag = "sensors_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            InkButton(
                text = "Fault",
                testTag = "sensors_error_btn",
                variant = InkButtonVariant.ICON,
                icon = Icons.Rounded.BugReport,
                hue = if (isError) colors.danger else colors.surface,
                contentDescription = "Simulate HAL fault",
                onClick = {
                    if (isError) viewModel.retry() else viewModel.simulateError()
                }
            )
        },
        plateContent = {
            val fg = LocalContentColor.current
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Numeral(
                    text = "${sensors.size}",
                    unit = "probes",
                    size = NumeralSize.DISPLAY_72,
                    color = fg
                )
                Text(
                    text = if (passedCount > 0) "$passedCount verified" else "Live streams",
                    style = typography.label,
                    color = colors.mutedOn(plateHue, fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = spacing.sm)
                )
            }
        },
        modifier = modifier.toolSharedBounds("tool_sensors")
    ) {
        item(key = "sensors_test_all_bar") {
            Panel(testTag = "sensors_diagnostic_banner") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Text(
                            text = "Sensor Suite Check",
                            style = typography.panelTitle,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Verify noise floor, bias, and sampling cadence across all probes.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    InkButton(
                        text = if (uiState.isTestingAll) "Testing…" else "Test all",
                        testTag = "sensors_test_all_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.PlayArrow,
                        enabled = !uiState.isTestingAll && !isError,
                        onClick = viewModel::runAllTests,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (uiState.isTestingAll) {
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        MorphLoader(
                            hue = colors.signal,
                            size = sizes.cleanSuccessIconSize,
                            label = "Sampling sensors…"
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    InkButton(
                        text = "Cancel",
                        testTag = "sensors_test_cancel_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = colors.danger,
                        onClick = viewModel::cancelAllTests,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        uiState.testSummary?.let { (passed, total) ->
            item(key = "sensors_test_summary") {
                val allGood = passed == total
                val summaryHue = if (allGood) colors.cleanHue else colors.warn
                Panel(
                    hue = summaryHue,
                    testTag = "sensors_summary_card"
                ) {
                    val fg = LocalContentColor.current
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Suite Complete",
                                tint = fg,
                                modifier = Modifier.size(sizes.cleanSuccessCheckSize)
                            )
                            Spacer(Modifier.width(spacing.md))
                            Column {
                                Text(
                                    text = "$passed / $total sensors passed",
                                    style = typography.panelTitle,
                                    color = fg
                                )
                                Text(
                                    text = if (allGood) "All calibration tolerances nominal" else "Review flagged probes below",
                                    style = typography.label,
                                    color = colors.mutedOn(summaryHue, fg)
                                )
                            }
                        }
                        Chip(
                            label = "Done",
                            selected = true,
                            onClick = viewModel::dismissTestSummary,
                            testTag = "sensors_summary_dismiss"
                        )
                    }
                }
            }
        }

        when (val state = uiState.sensorsState) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "sensors_state") {
                    StateContainer(
                        state = state,
                        onRetry = viewModel::retry,
                        accentColor = plateHue,
                        content = {}
                    )
                }
            }
            is ResourceState.Success -> {
                if (state.data.isEmpty()) {
                    item(key = "sensors_empty") {
                        EmptyState(
                            title = "No hardware probes found",
                            subtitle = "No active HAL sensor streams reported on this bus.",
                            accentColor = plateHue,
                            actionLabel = "Retry probe",
                            onAction = viewModel::retry
                        )
                    }
                } else {
                    item(key = "sensors_list_header") {
                        SectionHeader(
                            title = "Live Sensor Array",
                            actionLabel = "${state.data.size} active",
                            actionColor = colors.ink
                        )
                    }
                    items(
                        items = state.data,
                        key = { it.id }
                    ) { sensor ->
                        SensorStreamRow(
                            sensor = sensor,
                            onOpenDetail = { onOpenSensorDetail(sensor.id) },
                            onRunTest = { viewModel.runTest(sensor.id, sensor.name) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SensorStreamRow(
    sensor: SensorReading,
    onOpenDetail: () -> Unit,
    onRunTest: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val statusHue = statusColor(sensor.testStatus)

    ListRow(
        title = sensor.name,
        subtitle = "${sensor.primarySummary} · ${sensor.testStatus.label}",
        icon = sensorIcon(sensor.type),
        shape = sensorShape(sensor.type),
        hue = colors.hardwareHue,
        testTag = "sensor_tile_${sensor.id}",
        onClick = onOpenDetail,
        trailingContent = {
            LineChart(
                values = sensor.history,
                lineColor = colors.ink,
                dotColor = colors.signal,
                height = sizes.microSparklineHeight,
                compact = true,
                modifier = Modifier.width(sizes.microSparklineWidth)
            )
            Spacer(Modifier.width(spacing.sm))
            Chip(
                label = when (sensor.testStatus) {
                    SensorTestStatus.IDLE -> "Run test"
                    else -> sensor.testStatus.label
                },
                selected = sensor.testStatus != SensorTestStatus.IDLE,
                leadingDotColor = statusHue,
                testTag = "sensor_diag_run_${sensor.id}",
                onClick = onRunTest
            )
        }
    )
}

private fun sensorShape(type: SensorType): RubidiumShape = when (type) {
    SensorType.ACCELEROMETER -> RubidiumShape.BURST
    SensorType.GYROSCOPE -> RubidiumShape.COOKIE_9
    SensorType.MAGNETOMETER -> RubidiumShape.GEM
    SensorType.LIGHT -> RubidiumShape.SUNNY
    SensorType.PROXIMITY -> RubidiumShape.PILL
    SensorType.BAROMETER -> RubidiumShape.PENTAGON
    SensorType.GRAVITY -> RubidiumShape.SOFT_BURST
    SensorType.STEP_COUNTER -> RubidiumShape.CLOVER_4
}

@Composable
private fun statusColor(status: SensorTestStatus): Color {
    val colors = RubidiumTheme.colors
    return when (status) {
        SensorTestStatus.IDLE -> colors.hardwareHue
        SensorTestStatus.RUNNING -> colors.appsHue
        SensorTestStatus.PASS -> colors.cleanHue
        SensorTestStatus.FAIL -> colors.danger
    }
}
