package com.shabab.rubidium.ui.usedphone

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.BatteryHealthSnapshot
import com.shabab.rubidium.data.model.BatteryHealthVerdict
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.health.DesignCapacityResolver
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.PlateAction
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

const val ROUTE_BATTERY_HEALTH = "battery-health"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryHealthScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BatteryHealthViewModel,
    onOpenBatteryStats: () -> Unit = {},
    onRunChargerTester: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    var showInfoSheet by rememberSaveable { mutableStateOf(false) }
    var showRatedCapacityDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showInfoSheet) {
        showInfoSheet = false
    }

    val snapshot = (state as? ResourceState.Success)?.data

    InkLazyScaffold(
        title = "Battery Health",
        overline = "Capacity & cycle wear",
        plateHue = accent,
        titleTestTag = "battery_health_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "battery_health_back_btn",
                onClick = onBack
            )
        },
        plateActions = listOf(
            PlateAction(
                icon = Icons.Rounded.Info,
                contentDescription = "How health is estimated",
                label = "How health is estimated",
                testTag = "battery_health_info_btn",
                onClick = { showInfoSheet = true }
            )
        ),
        plateContent = {
            val fg = LocalContentColor.current
            val fgMuted = colors.mutedOn(
                background = accent,
                foreground = fg,
                preferredAlpha = if (colors.isHighContrast) 0.90f else 0.78f
            )
            if (snapshot != null && snapshot.healthPercent != null) {
                val pillHue = when (snapshot.verdict) {
                    BatteryHealthVerdict.GOOD -> colors.cleanHue
                    BatteryHealthVerdict.FAIR -> colors.filesHue
                    BatteryHealthVerdict.REPLACE_SOON -> colors.danger
                    null -> colors.well
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalArrangement = Arrangement.Center
                ) {
                    Numeral(
                        value = snapshot.healthPercent.toFloat(),
                        unit = "%",
                        size = NumeralSize.DISPLAY_72,
                        color = fg,
                        modifier = Modifier.testTag("battery_health_hero_numeral")
                    )
                    if (snapshot.verdict != null) {
                        LabPill(
                            text = snapshot.verdict.label,
                            hue = pillHue,
                            testTag = "battery_health_status_pill"
                        )
                    }
                }
                Spacer(Modifier.height(spacing.xs))
                val plateSubtitle = when {
                    snapshot.reportedByAndroid -> "Reported by Android"
                    snapshot.designCapacityMah != null ->
                        "Estimated vs ${snapshot.designCapacityMah} mAh design"
                    snapshot.estimatedCapacityMah != null ->
                        "Estimated capacity only — add your rated capacity below"
                    else -> "Not enough charge data yet"
                }
                Text(
                    text = plateSubtitle,
                    style = typography.label,
                    color = fgMuted
                )
            } else {
                Numeral(
                    text = "--",
                    unit = "%",
                    size = NumeralSize.DISPLAY_72,
                    color = fg
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Not enough charge data yet",
                    style = typography.label,
                    color = fgMuted
                )
            }
        },
        modifier = modifier
    ) {
        if (state !is ResourceState.Success) {
            item(key = "battery_health_state") {
                StateContainer(
                    state = state,
                    onRetry = { viewModel.refresh() },
                    accentColor = accent
                ) {}
            }
        } else {
            val data = (state as ResourceState.Success<BatteryHealthSnapshot>).data
            if (data.healthPercent == null) {
                // Waiting state: no OS report and fewer than 2 valid
                // charge sessions yet. The estimate appears automatically
                // once enough real charges are recorded.
                item(key = "battery_health_waiting") {
                    Panel(
                        hue = colors.well,
                        testTag = "battery_health_progress_panel"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Schedule,
                                shape = RubidiumShape.PILL,
                                hue = accent,
                                size = sizes.shapeTileSmall,
                                contentDescription = null
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = "Needs ${data.remainingChargesForStable} more charges of at least ${data.minChargeSpanPercent}% for a stable estimate",
                                    style = typography.panelTitle,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("battery_health_progress_note")
                                )
                                Text(
                                    text = "Longer continuous charge spans give the charge counter cleaner samples to narrow down capacity.",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }
                        if (data.designCapacityMah == null) {
                            Spacer(Modifier.height(spacing.md))
                            InkButton(
                                text = "Add rated capacity",
                                testTag = "battery_health_add_capacity_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = accent,
                                onClick = { showRatedCapacityDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                item(key = "health_metrics_header") {
                    SectionHeader(
                        title = "Capacity & cycles",
                        actionLabel = if (data.reportedByAndroid) "Reported by Android" else "Estimated",
                        actionColor = accent
                    )
                }

                item(key = "health_metrics_panel") {
                    val copyValue: (String, String) -> Unit = { label, value ->
                        copyLabTextToClipboard(
                            context = context,
                            label = label,
                            value = value,
                            isSensitive = false
                        )
                        onShowSnackbar("Copied $label: $value")
                    }
                    Panel(testTag = "battery_health_metrics_panel") {
                        SpecRow(
                            label = "Estimated capacity vs design",
                            value = when {
                                data.estimatedCapacityMah != null && data.designCapacityMah != null ->
                                    "${data.estimatedCapacityMah} mAh / ${data.designCapacityMah} mAh (Estimated)"
                                data.estimatedCapacityMah != null ->
                                    "${data.estimatedCapacityMah} mAh (Estimated)"
                                else -> "—"
                            },
                            testTag = "health_row_capacity",
                            onClick = {
                                val value = when {
                                    data.estimatedCapacityMah != null && data.designCapacityMah != null ->
                                        "${data.estimatedCapacityMah} mAh / ${data.designCapacityMah} mAh"
                                    data.estimatedCapacityMah != null ->
                                        "${data.estimatedCapacityMah} mAh"
                                    else -> return@SpecRow
                                }
                                copyValue("Estimated capacity vs design", value)
                            }
                        )
                        SpecRow(
                            label = "Charge cycles",
                            value = data.chargeCycles?.let { "$it cycles" } ?: "—",
                            testTag = "health_row_cycles",
                            onClick = {
                                data.chargeCycles?.let {
                                    copyValue("Charge cycles", "$it cycles")
                                }
                            }
                        )
                        if (data.lastSessionWearPercent != null) {
                            SpecRow(
                                label = "Wear of last charge session",
                                value = String.format(
                                    Locale.US,
                                    "%.2f%% · %s (Estimated)",
                                    data.lastSessionWearPercent,
                                    data.lastSessionSpanLabel
                                ),
                                testTag = "health_row_last_wear",
                                onClick = {
                                    copyValue(
                                        "Wear of last charge session",
                                        String.format(Locale.US, "%.2f%%", data.lastSessionWearPercent)
                                    )
                                }
                            )
                        }
                    }
                }

                item(key = "health_above_80_tip") {
                    Panel(testTag = "battery_health_tip_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.BatteryChargingFull,
                                shape = RubidiumShape.SUNNY,
                                hue = accent,
                                size = sizes.shapeTileSmall,
                                contentDescription = null
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                Text(
                                    text = "Charging above 80% wears more",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                Text(
                                    text = "Cell voltage stress climbs steeply in the last 20%. Unplugging near 80% helps preserve capacity.",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }

                        Spacer(Modifier.height(spacing.md))

                        BarChart(
                            values = data.wearByChargeBand.map { it.relativeWear },
                            height = 88.dp,
                            maxValue = 1.0f,
                            columnColors = data.wearByChargeBand.map { band ->
                                if (band.isHighWear) colors.danger else colors.cleanHue
                            },
                            secondaryLabels = data.wearByChargeBand.map { it.multiplierLabel },
                            bottomLabels = data.wearByChargeBand.map { it.rangeLabel },
                            modifier = Modifier.testTag("battery_health_wear_chart")
                        )
                    }
                }

                if (data.remainingChargesForStable > 0) {
                    item(key = "health_calibration_note") {
                        Panel(
                            hue = colors.well,
                            testTag = "battery_health_progress_panel"
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShapeTile(
                                    icon = Icons.Rounded.Schedule,
                                    shape = RubidiumShape.PILL,
                                    hue = accent,
                                    size = sizes.shapeTileSmall,
                                    contentDescription = null
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                                ) {
                                    Text(
                                        text = "Needs ${data.remainingChargesForStable} more charges of at least ${data.minChargeSpanPercent}% for a stable estimate",
                                        style = typography.panelTitle,
                                        color = colors.ink,
                                        modifier = Modifier.testTag("battery_health_progress_note")
                                    )
                                    Text(
                                        text = "Longer continuous charge spans give the charge counter cleaner samples to narrow down capacity.",
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "health_actions") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        if (data.designCapacityMah == null) {
                            InkButton(
                                text = "Add rated capacity",
                                testTag = "battery_health_add_capacity_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = accent,
                                onClick = { showRatedCapacityDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        InkButton(
                            text = "Open Battery statistics",
                            testTag = "battery_health_open_stats_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.BarChart,
                            onClick = onOpenBatteryStats,
                            modifier = Modifier.fillMaxWidth()
                        )
                        InkButton(
                            text = "Run Charger tester",
                            testTag = "battery_health_run_charger_btn",
                            variant = InkButtonVariant.SIGNAL,
                            hue = accent,
                            icon = Icons.Rounded.ElectricalServices,
                            onClick = onRunChargerTester,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showRatedCapacityDialog) {
        var capacityText by remember { mutableStateOf("") }
        var capacityError by remember { mutableStateOf<String?>(null) }
        Dialog(
            title = "Add rated capacity",
            subtitle = "Enter the factory design capacity from your phone's spec sheet, in mAh. Health % is then estimated against it.",
            onDismiss = { showRatedCapacityDialog = false },
            confirmButton = {
                InkButton(
                    text = "Save",
                    testTag = "battery_health_capacity_save",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    onClick = {
                        val value = capacityText.trim().toIntOrNull()
                        if (value == null || !DesignCapacityResolver.isValidUserCapacity(value)) {
                            capacityError = "Enter a capacity between 500 and 30,000 mAh"
                            return@InkButton
                        }
                        viewModel.setRatedCapacityMah(value)
                        showRatedCapacityDialog = false
                        onShowSnackbar("Rated capacity saved: $value mAh")
                    }
                )
            },
            dismissButton = {
                InkButton(
                    text = "Cancel",
                    testTag = "battery_health_capacity_cancel",
                    variant = InkButtonVariant.QUIET,
                    onClick = { showRatedCapacityDialog = false }
                )
            }
        ) {
            BasicTextField(
                value = capacityText,
                onValueChange = { input ->
                    capacityText = input.filter { it.isDigit() }.take(5)
                    capacityError = null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                textStyle = typography.body.copy(color = colors.ink),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (capacityError != null) colors.danger else colors.plate,
                        shape = RoundedCornerShape(RubidiumTheme.radii.inner)
                    )
                    .padding(spacing.md),
                decorationBox = { innerTextField ->
                    if (capacityText.isEmpty()) {
                        Text(
                            text = "e.g. 5000",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                    innerTextField()
                }
            )
            if (capacityError != null) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = capacityError!!,
                    style = typography.label,
                    color = colors.danger
                )
            }
        }
    }

    if (showInfoSheet) {
        BatteryHealthInfoSheet(
            accent = accent,
            onDismiss = { showInfoSheet = false }
        )
    }
}

@Composable
private fun BatteryHealthInfoSheet(
    accent: Color,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Sheet(
        onDismiss = onDismiss,
        title = "How health is estimated",
        subtitle = "Charge counter telemetry · Estimated",
        accentColor = accent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Text(
                text = "Battery health is estimated from the hardware charge counter during charge sessions. By comparing the measured microampere-hours added against the percentage gained, Rubidium infers your current full-charge capacity.",
                style = typography.body,
                color = colors.ink
            )
            Text(
                text = "Short top-ups can vary because fuel-gauge percentages smooth out over time. Recording several charges of at least 30% produces a steadier capacity average against the factory design rating.",
                style = typography.body,
                color = colors.muted
            )
            Text(
                text = "Session wear estimates reflect voltage and thermal stress during each charge — charging from 80% to 100% stresses lithium-ion chemistry noticeably more than charging in the middle range.",
                style = typography.body,
                color = colors.muted
            )
        }

        Spacer(Modifier.height(spacing.gap))

        InkButton(
            text = "Got it",
            testTag = "battery_health_info_close_btn",
            variant = InkButtonVariant.INK,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
