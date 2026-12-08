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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale
import kotlin.math.roundToInt

const val ROUTE_BATTERY_ALARMS = "battery-alarms"

enum class BatteryAlarmAlertMode(val label: String) {
    SOUND("Sound"),
    VIBRATE("Vibrate"),
    BOTH("Both")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BatteryAlarmsScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BatteryAlarmsViewModel,
    onRequestNotificationsPermission: () -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    val prefs by viewModel.alarmPrefs.collectAsStateWithLifecycle()
    val monitorEnabled by viewModel.monitorEnabled.collectAsStateWithLifecycle()
    val needsPermission by viewModel.needsPermission.collectAsStateWithLifecycle()
    val reportPreview by viewModel.reportPreview.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val chargeLimitEnabled = prefs.chargeLimitEnabled
    val chargeLimitPercent = prefs.chargeLimitPercent
    val lowBatteryEnabled = prefs.lowBatteryEnabled
    val lowBatteryPercent = prefs.lowBatteryPercent
    val tempAlarmEnabled = prefs.tempAlarmEnabled
    val tempAlarmCelsius = prefs.tempAlarmCelsius
    val alertMode = when (prefs.alertMode) {
        com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode.SOUND -> BatteryAlarmAlertMode.SOUND
        com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode.VIBRATE -> BatteryAlarmAlertMode.VIBRATE
        com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode.BOTH -> BatteryAlarmAlertMode.BOTH
    }
    val morningReportEnabled = prefs.morningReportEnabled
    val reportHour = prefs.reportHour
    val reportMinute = prefs.reportMinute
    var showTimePickerDialog by rememberSaveable { mutableStateOf(false) }

    val alertModeOptions = remember { BatteryAlarmAlertMode.entries.map { it to it.label } }

    BackHandler(enabled = showTimePickerDialog) {
        showTimePickerDialog = false
    }

    InkLazyScaffold(
        title = "Battery Alarms",
        overline = "Thresholds & morning report",
        plateHue = accent,
        titleTestTag = "battery_alarms_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "battery_alarms_back_btn",
                onClick = onBack
            )
        },
        modifier = modifier
    ) {
        // W9.3 — alarms only evaluate while the battery monitor service
        // runs. The banner offers to start it (permission-gated).
        if (!monitorEnabled) {
            item(key = "alarms_need_monitor_banner") {
                Panel(testTag = "alarms_need_monitor_banner") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Text(
                            text = "Alarms need the battery monitor",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Alarms are checked by the monitor service. Start it to watch the battery in the background.",
                            style = typography.label,
                            color = colors.muted
                        )
                        InkButton(
                            text = "Start battery monitor",
                            testTag = "alarms_start_monitor_btn",
                            variant = InkButtonVariant.SIGNAL,
                            hue = accent,
                            onClick = { viewModel.startMonitor() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (needsPermission) {
            item(key = "alarms_needs_permission_banner") {
                Panel(testTag = "alarms_needs_permission_banner") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Text(
                            text = "Notification permission is off",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Alarms can't alert you until you allow notifications. In-app battery stats still work.",
                            style = typography.label,
                            color = colors.muted
                        )
                        InkButton(
                            text = "Open notification settings",
                            testTag = "alarms_needs_permission_open_settings_btn",
                            variant = InkButtonVariant.SIGNAL,
                            hue = accent,
                            onClick = {
                                viewModel.dismissNeedsPermission()
                                onRequestNotificationsPermission()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item(key = "alarms_header") {
            SectionHeader(
                title = "Alarms",
                actionLabel = alertMode.label,
                actionColor = accent
            )
        }

        // Charge limit alarm (default 80%)
        item(key = "alarm_charge_limit") {
            AlarmThresholdPanel(
                title = "Charge limit alarm",
                subtitle = "Notify to unplug when battery reaches target",
                enabled = chargeLimitEnabled,
                onToggle = { viewModel.setChargeLimitEnabled(it) },
                valueText = "$chargeLimitPercent",
                unit = "%",
                sliderValue = chargeLimitPercent.toFloat(),
                valueRange = 50f..100f,
                onSliderChange = { viewModel.setChargeLimitPercent(it.roundToInt().coerceIn(50, 100)) },
                rangeHint = "50% – 100%",
                accent = accent,
                switchTestTag = "alarm_charge_limit_switch",
                sliderTestTag = "alarm_charge_limit_slider"
            )
        }

        // Low battery alarm (default 15%)
        item(key = "alarm_low_battery") {
            AlarmThresholdPanel(
                title = "Low battery alarm",
                subtitle = "Warn before deep discharge wears the cell",
                enabled = lowBatteryEnabled,
                onToggle = { viewModel.setLowBatteryEnabled(it) },
                valueText = "$lowBatteryPercent",
                unit = "%",
                sliderValue = lowBatteryPercent.toFloat(),
                valueRange = 5f..40f,
                onSliderChange = { viewModel.setLowBatteryPercent(it.roundToInt().coerceIn(5, 40)) },
                rangeHint = "5% – 40%",
                accent = accent,
                switchTestTag = "alarm_low_battery_switch",
                sliderTestTag = "alarm_low_battery_slider"
            )
        }

        // Temperature alarm (default 42 °C)
        item(key = "alarm_temperature") {
            AlarmThresholdPanel(
                title = "Temperature alarm",
                subtitle = "Alert when battery thermistor exceeds safe ceiling",
                enabled = tempAlarmEnabled,
                onToggle = { viewModel.setTempAlarmEnabled(it) },
                valueText = "$tempAlarmCelsius",
                unit = "°C",
                sliderValue = tempAlarmCelsius.toFloat(),
                valueRange = 35f..55f,
                onSliderChange = { viewModel.setTempAlarmCelsius(it.roundToInt().coerceIn(35, 55)) },
                rangeHint = "35 °C – 55 °C",
                accent = colors.danger,
                switchTestTag = "alarm_temp_switch",
                sliderTestTag = "alarm_temp_slider"
            )
        }

            // Sound / Vibrate Segmented
            item(key = "alarm_alert_mode") {
                Panel(testTag = "alarm_alert_mode_panel") {
                    SectionHeader(
                        title = "Alert delivery",
                        actionColor = accent
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Segmented(
                        options = alertModeOptions,
                        selected = alertMode,
                        onSelect = {
                            val dataMode = when (it) {
                                BatteryAlarmAlertMode.SOUND ->
                                    com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode.SOUND
                                BatteryAlarmAlertMode.VIBRATE ->
                                    com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode.VIBRATE
                                BatteryAlarmAlertMode.BOTH ->
                                    com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode.BOTH
                            }
                            viewModel.setAlertMode(dataMode)
                            onShowSnackbar("Alarm delivery: ${it.label}")
                        },
                        testTagPrefix = "alarm_delivery"
                    )
                }
            }

            // Morning Report section
            item(key = "morning_report_header") {
                Spacer(Modifier.height(spacing.xs))
                SectionHeader(
                    title = "Morning report",
                    actionLabel = if (morningReportEnabled) formatTime24(reportHour, reportMinute) else "Off",
                    actionColor = accent
                )
            }

            item(key = "morning_report_controls") {
                Panel(testTag = "morning_report_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = "Daily morning report",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Summarize overnight idle drain and wakeups each morning",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        InkSwitch(
                            checked = morningReportEnabled,
                            onCheckedChange = { viewModel.setMorningReportEnabled(it) },
                            onColor = accent,
                            testTag = "morning_report_switch",
                            contentDescription = "Daily morning report"
                        )
                    }

                    Spacer(Modifier.height(spacing.md))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "Report time",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = formatTime24(reportHour, reportMinute),
                                size = NumeralSize.TITLE_32,
                                color = if (morningReportEnabled) colors.ink else colors.muted,
                                modifier = Modifier.testTag("morning_report_time_value")
                            )
                        }
                        InkButton(
                            text = "Change time",
                            testTag = "morning_report_time_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.Schedule,
                            enabled = morningReportEnabled,
                            onClick = { showTimePickerDialog = true }
                        )
                    }
                }
            }

            // Morning report preview card
            item(key = "morning_report_preview") {
                Panel(
                    hue = if (morningReportEnabled) colors.surface else colors.well,
                    testTag = "morning_report_preview_card"
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.WbSunny,
                                shape = RubidiumShape.SUNNY,
                                hue = accent,
                                size = sizes.shapeTileSmall,
                                contentDescription = null
                            )
                            Column {
                                Text(
                                    text = "Morning report preview",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                Text(
                                    text = if (morningReportEnabled) {
                                        "Delivered at ${formatTime24(reportHour, reportMinute)} · within ~15 min"
                                    } else {
                                        "Morning report disabled"
                                    },
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }
                        LabPill(
                            text = if (morningReportEnabled) "Preview" else "Paused",
                            hue = if (morningReportEnabled) accent else colors.well
                        )
                    }

                    Spacer(Modifier.height(spacing.md))

                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(
                            color = if (morningReportEnabled) accent else colors.muted,
                            modifier = Modifier.testTag("morning_report_preview_dot")
                        )
                        Text(
                            text = reportPreview,
                            style = typography.body,
                            color = if (morningReportEnabled) colors.ink else colors.muted,
                            modifier = Modifier.testTag("morning_report_preview_text")
                        )
                    }
                }
            }
    }

    if (showTimePickerDialog) {
        val timePickerState = rememberTimePickerState(
            initialHour = reportHour,
            initialMinute = reportMinute,
            is24Hour = true
        )
        Dialog(
            title = "Morning report time",
            subtitle = "Choose when your overnight summary appears",
            onDismiss = { showTimePickerDialog = false },
            confirmButton = {
                InkButton(
                    text = "Set",
                    testTag = "morning_report_time_confirm",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    onClick = {
                        viewModel.setReportTime(timePickerState.hour, timePickerState.minute)
                        showTimePickerDialog = false
                        onShowSnackbar(
                            "Morning report set for ${
                                formatTime24(timePickerState.hour, timePickerState.minute)
                            }"
                        )
                    }
                )
            },
            dismissButton = {
                InkButton(
                    text = "Cancel",
                    testTag = "morning_report_time_cancel",
                    variant = InkButtonVariant.QUIET,
                    onClick = { showTimePickerDialog = false }
                )
            }
        ) {
            TimePicker(
                state = timePickerState,
                colors = TimePickerDefaults.colors(
                    clockDialColor = colors.well,
                    selectorColor = accent,
                    containerColor = colors.surface,
                    clockDialSelectedContentColor = colors.onHue(accent),
                    clockDialUnselectedContentColor = colors.ink,
                    timeSelectorSelectedContainerColor = accent.copy(alpha = 0.22f),
                    timeSelectorUnselectedContainerColor = colors.well,
                    timeSelectorSelectedContentColor = colors.ink,
                    timeSelectorUnselectedContentColor = colors.muted
                )
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmThresholdPanel(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    valueText: String,
    unit: String,
    sliderValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onSliderChange: (Float) -> Unit,
    rangeHint: String,
    accent: Color,
    switchTestTag: String,
    sliderTestTag: String
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "${switchTestTag}_panel") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = title,
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = subtitle,
                    style = typography.label,
                    color = colors.muted
                )
            }
            InkSwitch(
                checked = enabled,
                onCheckedChange = onToggle,
                onColor = accent,
                testTag = switchTestTag,
                contentDescription = title
            )
        }

        Spacer(Modifier.height(spacing.md))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.Bottom
        ) {
            Numeral(
                text = valueText,
                unit = unit,
                size = NumeralSize.TITLE_32,
                color = if (enabled) colors.ink else colors.muted
            )
            Text(
                text = rangeHint,
                style = typography.label,
                color = colors.muted
            )
        }

        Spacer(Modifier.height(spacing.xs))

        InkSlider(
            value = sliderValue,
            onValueChange = onSliderChange,
            valueRange = valueRange,
            onColor = accent,
            enabled = enabled,
            testTag = sliderTestTag
        )
    }
}

private fun formatTime24(hour: Int, minute: Int): String =
    String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
