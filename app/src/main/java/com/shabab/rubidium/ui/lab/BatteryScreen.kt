package com.shabab.rubidium.ui.lab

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.BatteryHealthSnapshot
import com.shabab.rubidium.data.model.BatteryHealthVerdict
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabGroup
import com.shabab.rubidium.data.model.LabModuleIcon
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.LabSpecGroupData
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.LabLimitedBadge
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.LiveStat
import com.shabab.rubidium.ui.design.lab.ModuleScaffold
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.lab.modules.Battery24hChartCard
import com.shabab.rubidium.ui.lab.modules.BatteryChargeLimitCard
import com.shabab.rubidium.ui.lab.modules.BatteryChargingHistorySection
import com.shabab.rubidium.ui.lab.modules.BatteryControlsPanel
import com.shabab.rubidium.ui.lab.modules.BatteryHeroCard
import com.shabab.rubidium.ui.lab.modules.BatteryPlateHero
import com.shabab.rubidium.ui.lab.modules.BatteryResetStatsConfirmDialog
import com.shabab.rubidium.ui.lab.modules.formatSignedMa
import com.shabab.rubidium.ui.lab.modules.formatSignedMaNumber
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun BatteryScreen(
    viewModel: BatteryViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    hasNotificationsPermission: Boolean = true,
    onRequestNotificationsPermission: (() -> Unit)? = null,
    onOpenReportBuilder: () -> Unit = {},
    onOpenBatteryLog: () -> Unit = {}
) {
    val telemetryState by viewModel.telemetryState.collectAsStateWithLifecycle()
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()
    val availability by viewModel.availabilityState.collectAsStateWithLifecycle()
    // W9.3 — session-estimated health; null until the health repo
    // produces a snapshot. The rows below prefer it over sysfs.
    val healthState by viewModel.healthState.collectAsStateWithLifecycle()
    val healthSnapshot = (healthState as? ResourceState.Success)?.data

    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()
    val batteryTitle = stringResource(R.string.lab_battery)

    var showResetConfirm by rememberSaveable { mutableStateOf(false) }
    var infoSheetState by remember { mutableStateOf<Pair<String, String>?>(null) }

    val moduleState: ResourceState<LabModuleSpec> = remember(telemetryState, availability, healthSnapshot, batteryTitle) {
        when (val s = telemetryState) {
            ResourceState.Loading -> ResourceState.Loading
            is ResourceState.Error -> ResourceState.Error(s.message)
            is ResourceState.Success -> ResourceState.Success(
                buildBatteryModuleSpec(
                    name = batteryTitle,
                    telemetry = s.data,
                    availability = availability,
                    health = healthSnapshot
                )
            )
        }
    }

    val snapshot = (telemetryState as? ResourceState.Success)?.data

    ModuleScaffold(
        moduleState = moduleState,
        fallbackTitle = batteryTitle,
        onBack = onBack,
        onCopySection = { mod ->
            triggerHaptic(false)
            copyLabTextToClipboard(
                context = context,
                label = mod.name,
                value = buildBatterySummaryText(mod),
                isSensitive = false
            )
            onShowSnackbar("Copied ${mod.name} summary")
        },
        onOpenReportBuilder = { onOpenReportBuilder() },
        onShowToast = onShowSnackbar,
        onRetry = viewModel::retry,
        titleTestTag = "battery_title",
        showReportButton = true,
        suppressDefaultAdvanced = true,
        plateHeroOverride = snapshot?.let { data ->
            { mod -> BatteryPlateHero(telemetry = data, availability = mod.availability) }
        },
        customBodyOverride = snapshot?.let { telemetry ->
            { mod, _ ->
                if (mod.availability !is LabAvailability.Unsupported) {
                    item(key = "battery_hero") {
                        BatteryHeroCard(
                            telemetry = telemetry,
                            isPaused = isPaused
                        )
                    }

                    item(key = "battery_live_stats") {
                        val colors = RubidiumTheme.colors
                        val spacing = RubidiumTheme.spacing
                        val currentLabel = if (telemetry.isCharging) {
                            "Current · Charging"
                        } else {
                            "Current · Discharging"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            LiveStat(
                                label = "Voltage",
                                valueText = "%,d".format(Locale.US, telemetry.voltageMv),
                                unit = "mV",
                                history = telemetry.voltageHistory,
                                accentColor = colors.hardwareHue,
                                availability = mod.availability,
                                testTag = "battery_live_voltage",
                                modifier = Modifier.weight(1f)
                            )
                            LiveStat(
                                label = currentLabel,
                                valueText = formatSignedMaNumber(telemetry.currentMa),
                                unit = "mA",
                                history = telemetry.currentHistory,
                                accentColor = if (telemetry.isCharging) colors.cleanHue else colors.hardwareHue,
                                availability = mod.availability,
                                testTag = "battery_live_current",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item(key = "battery_controls") {
                        BatteryControlsPanel(
                            isPaused = isPaused,
                            activeCharger = telemetry.chargerType,
                            onTogglePaused = viewModel::togglePaused,
                            onSelectChargerType = { type ->
                                viewModel.setChargerTypeSimulation(type)
                                onShowSnackbar("Simulated ${type.label} power source")
                            },
                            onRequestResetSessionStats = { showResetConfirm = true },
                            onOpenBatteryLog = onOpenBatteryLog
                        )
                    }

                    item(key = "battery_health_group") {
                        val colors = RubidiumTheme.colors
                        val spacing = RubidiumTheme.spacing
                        val sizes = RubidiumTheme.sizes
                        val typography = RubidiumTheme.typography
                        // W9.3 — the session-estimated health snapshot
                        // wins over the sysfs gauge values when present.
                        val w93HealthPercent = healthSnapshot?.healthPercent
                        val healthText = when {
                            w93HealthPercent != null ->
                                "$w93HealthPercent% (${if (healthSnapshot.reportedByAndroid) "Reported by Android" else "Estimated"})"
                            telemetry.healthPercent < 0 -> "—"
                            else -> "${telemetry.healthPercent}% (Estimated)"
                        }
                        val pillHue = when (healthSnapshot?.verdict) {
                            BatteryHealthVerdict.GOOD -> colors.cleanHue
                            BatteryHealthVerdict.FAIR -> colors.filesHue
                            BatteryHealthVerdict.REPLACE_SOON -> colors.danger
                            null -> if (telemetry.healthPercent >= 85) colors.cleanHue else colors.warn
                        }
                        val pillText = healthSnapshot?.verdict?.label
                            ?: telemetry.healthStateLabel
                        val cyclesText = healthSnapshot?.chargeCycles?.let { "$it" }
                            ?: if (telemetry.cycles < 0) "—" else "${telemetry.cycles}"
                        val capacityText = when {
                            healthSnapshot?.estimatedCapacityMah != null &&
                                healthSnapshot.designCapacityMah != null ->
                                "%,d mAh (%,d mAh design · Estimated)".format(
                                    Locale.US,
                                    healthSnapshot.estimatedCapacityMah,
                                    healthSnapshot.designCapacityMah
                                )
                            healthSnapshot?.estimatedCapacityMah != null ->
                                "%,d mAh (Estimated)".format(
                                    Locale.US,
                                    healthSnapshot.estimatedCapacityMah
                                )
                            telemetry.designCapacityMah < 0 -> "Unknown"
                            else -> "%,d mAh (${telemetry.currentCapacityMah} mAh current · Estimated)".format(
                                Locale.US,
                                telemetry.designCapacityMah
                            )
                        }
                        val throttlingHue = if (telemetry.isThermallyThrottled) colors.danger else colors.cleanHue

                        SpecGroup(
                            title = "Health & Cell",
                            infoTitle = "Estimated battery health",
                            infoBody = "Remaining design capacity and cycle life are estimated from charge curves and fuel-gauge coulomb counts.",
                            onOpenInfo = { t, b -> infoSheetState = t to b },
                            testTag = "battery_health_group"
                        ) {
                            SpecRow(
                                label = "Level",
                                value = "${telemetry.levelPercent.roundToInt()}%",
                                testTag = "battery_stat_level",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = sizes.minTouchTarget)
                                    .padding(horizontal = spacing.sm, vertical = spacing.xs)
                                    .testTag("battery_health_pill_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val isLimited = mod.availability is LabAvailability.Limited
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                                ) {
                                    Text(
                                        text = "Health status",
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                    Text(
                                        text = if (isLimited) "—" else healthText,
                                        style = typography.body,
                                        color = if (isLimited) colors.muted else colors.ink
                                    )
                                }
                                Spacer(Modifier.width(spacing.sm))
                                if (isLimited) {
                                    LabLimitedBadge(
                                        testTag = "battery_health_state_pill",
                                        onClick = {
                                            infoSheetState = "Limited: Health status" to
                                                "Remaining design capacity and cycle life are restricted on this build."
                                        }
                                    )
                                } else {
                                    LabPill(
                                        text = pillText,
                                        hue = pillHue,
                                        testTag = "battery_health_state_pill"
                                    )
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = sizes.minTouchTarget)
                                    .padding(horizontal = spacing.sm, vertical = spacing.xs)
                                    .testTag("battery_thermal_throttling_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                                ) {
                                    Text(
                                        text = "Thermal throttling status",
                                        style = typography.label,
                                        color = colors.muted
                                    )
                                    Text(
                                        text = if (telemetry.isThermallyThrottled) {
                                            "Charging power reduced by battery thermal ceiling"
                                        } else {
                                            "Normal thermal charge envelope"
                                        },
                                        style = typography.body,
                                        color = colors.ink
                                    )
                                }
                                Spacer(Modifier.width(spacing.sm))
                                LabPill(
                                    text = telemetry.thermalThrottlingStatus,
                                    hue = throttlingHue,
                                    testTag = "battery_thermal_throttling_pill"
                                )
                            }
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Cycle count",
                                value = cyclesText,
                                testTag = "battery_stat_cycles",
                                availability = mod.availability,
                                isLimitedAffected = true,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Rated capacity (mAh)",
                                value = capacityText,
                                testTag = "battery_stat_capacity",
                                availability = mod.availability,
                                isLimitedAffected = true,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Temperature",
                                value = Formatters.formatCelsius(telemetry.tempC),
                                testTag = "battery_stat_temp",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Technology",
                                value = telemetry.technology,
                                testTag = "battery_stat_tech",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                        }
                    }

                    item(key = "battery_power_group") {
                        val colors = RubidiumTheme.colors
                        val sizes = RubidiumTheme.sizes
                        val signedMa = formatSignedMa(telemetry.currentMa)
                        val timeLabel = if (telemetry.isCharging) {
                            "Estimated time to full"
                        } else {
                            "Estimated time to empty"
                        }
                        SpecGroup(
                            title = "Power & Session",
                            testTag = "battery_power_group"
                        ) {
                            SpecRow(
                                label = "Charging status",
                                value = if (telemetry.isCharging) "Charging" else "Discharging",
                                testTag = "battery_stat_charging_status",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Power source",
                                value = telemetry.chargerTypeDetail,
                                testTag = "battery_stat_charger_type",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Voltage",
                                value = "%,d mV".format(Locale.US, telemetry.voltageMv),
                                testTag = "battery_stat_voltage",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Live current (mA)",
                                value = signedMa,
                                testTag = "battery_stat_live_current",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = timeLabel,
                                value = "${telemetry.timeEstimateLabel} (Estimated)",
                                testTag = "battery_stat_time_est",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = if (telemetry.isCharging) "Charge speed" else "Discharge speed",
                                value = "$signedMa · ${telemetry.drainPerHourLabel} (Estimated)",
                                testTag = "battery_stat_speed",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Screen-on time",
                                value = telemetry.screenOnTimeLabel,
                                testTag = "battery_usage_sot",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Deep-sleep ratio",
                                value = telemetry.deepSleepRatioLabel,
                                testTag = "battery_usage_sleep",
                                availability = mod.availability,
                                onCopyFeedback = onShowSnackbar
                            )
                        }
                    }

                    item(key = "battery_24h") {
                        Battery24hChartCard(
                            history = telemetry.history24h,
                            chargingSpans = telemetry.chargingSpans
                        )
                    }

                    item(key = "battery_history") {
                        BatteryChargingHistorySection(
                            telemetry = telemetry,
                            onSessionClick = { rec ->
                                onShowSnackbar("${rec.dateLabel} · ${rec.windowLabel} (${rec.rangeLabel})")
                            }
                        )
                    }

                    item(key = "battery_limit") {
                        BatteryChargeLimitCard(
                            limitPct = telemetry.chargeLimitAlertPct,
                            hasNotificationsPermission = hasNotificationsPermission,
                            onRequestNotificationsPermission = onRequestNotificationsPermission,
                            onChangeLimit = { nextPct -> viewModel.setChargeLimitAlert(nextPct) }
                        )
                    }

                    item(key = "battery_advanced") {
                        val colors = RubidiumTheme.colors
                        val sizes = RubidiumTheme.sizes
                        ExpandRow(
                            title = "Advanced",
                            subtitle = "Power profile & kernel fuel gauge (Limited)",
                            initialExpanded = false,
                            testTag = "battery_advanced_row"
                        ) {
                            SpecRow(
                                label = "Power profile",
                                value = telemetry.powerProfileLabel,
                                testTag = "battery_power_profile",
                                availability = mod.availability,
                                isLimitedAffected = true,
                                alwaysMarkLimited = true,
                                infoExplanation = "Android's framework power_profile.xml holds vendor estimates of per-component current draw rather than real-time hardware shunts.",
                                onInfoClick = {
                                    infoSheetState = "Power profile (Limited)" to
                                        "Android's framework power_profile.xml holds vendor estimates of per-component current draw rather than real-time hardware shunts."
                                },
                                onCopyFeedback = onShowSnackbar
                            )
                            Box(Modifier.fillMaxWidth().height(sizes.segBarGap).background(colors.well))
                            SpecRow(
                                label = "Kernel profile",
                                value = telemetry.kernelProfileLabel,
                                testTag = "battery_kernel_profile",
                                availability = mod.availability,
                                isLimitedAffected = true,
                                alwaysMarkLimited = true,
                                infoExplanation = "Sysfs kernel fuel-gauge thermal curves and charge taper tables are restricted on Android 12+.",
                                onInfoClick = {
                                    infoSheetState = "Kernel profile (Limited)" to
                                        "Sysfs kernel fuel-gauge thermal curves and charge taper tables are restricted on Android 12+."
                                },
                                onCopyFeedback = onShowSnackbar
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier
    )

    if (showResetConfirm) {
        BatteryResetStatsConfirmDialog(
            onConfirm = { clearHealthHistory ->
                showResetConfirm = false
                viewModel.resetSessionStats(clearHealthHistory)
                onShowSnackbar("Battery session stats reset")
            },
            onDismiss = { showResetConfirm = false }
        )
    }

    infoSheetState?.let { (title, body) ->
        InfoSheet(
            title = title,
            explanation = body,
            onDismiss = { infoSheetState = null }
        )
    }
}

private fun buildBatteryModuleSpec(
    name: String,
    telemetry: BatteryTelemetry,
    availability: LabAvailability,
    health: BatteryHealthSnapshot? = null
): LabModuleSpec {
    val pct = telemetry.levelPercent.roundToInt()
    val watts = String.format(Locale.US, "%.1f", telemetry.chargeWatts)
    // Slice 0 step 4: the fuel gauge does not expose health / cycles /
    // capacity on every device (-1). The copy/export spec never prints -1.
    // W9.3 — the session-estimated health snapshot wins when present.
    val healthLabel = health?.verdict?.label ?: telemetry.healthStateLabel
    val healthText = when {
        health?.healthPercent != null ->
            "$healthLabel (${health.healthPercent}% ${if (health.reportedByAndroid) "Reported by Android" else "Estimated"})"
        telemetry.healthPercent < 0 -> "$healthLabel (Unknown)"
        else -> "$healthLabel (${telemetry.healthPercent}% Estimated)"
    }
    val cyclesText = health?.chargeCycles?.let { "$it" }
        ?: if (telemetry.cycles < 0) "Unknown" else "${telemetry.cycles}"
    val capacityText = when {
        health?.estimatedCapacityMah != null && health.designCapacityMah != null ->
            "%,d mAh (%,d mAh design · Estimated)".format(
                Locale.US, health.estimatedCapacityMah, health.designCapacityMah
            )
        health?.estimatedCapacityMah != null ->
            "%,d mAh (Estimated)".format(Locale.US, health.estimatedCapacityMah)
        telemetry.designCapacityMah < 0 -> "Unknown"
        else -> "%,d mAh (Estimated)".format(Locale.US, telemetry.designCapacityMah)
    }
    return LabModuleSpec(
        id = "battery",
        name = name,
        group = LabGroup.CORE,
        shape = RubidiumShape.SUNNY,
        icon = LabModuleIcon.THERMAL,
        availability = availability,
        heroValue = "$pct",
        heroUnit = "%",
        heroSubtitle = "${watts} W · ${telemetry.chargerTypeDetail}",
        shortSummary = "$pct% · ${watts} W · $cyclesText cycles",
        specGroups = listOf(
            LabSpecGroupData(
                id = "bat_health",
                title = "Health & Cell",
                rows = listOf(
                    LabSpecEntry("bat_level", "Level", "$pct%"),
                    LabSpecEntry("bat_health_pct", "Health status", healthText),
                    LabSpecEntry("bat_throttle", "Thermal throttling status", telemetry.thermalThrottlingStatus),
                    LabSpecEntry("bat_cycles", "Cycle count", cyclesText),
                    LabSpecEntry("bat_capacity", "Rated capacity (mAh)", capacityText),
                    LabSpecEntry("bat_temp", "Temperature", Formatters.formatCelsius(telemetry.tempC)),
                    LabSpecEntry("bat_tech", "Technology", telemetry.technology)
                )
            ),
            LabSpecGroupData(
                id = "bat_power",
                title = "Power & Charging",
                rows = listOf(
                    LabSpecEntry("bat_status", "Charging status", if (telemetry.isCharging) "Charging" else "Discharging"),
                    LabSpecEntry("bat_charger", "Power source", telemetry.chargerTypeDetail),
                    LabSpecEntry("bat_volt", "Voltage", "%,d mV".format(Locale.US, telemetry.voltageMv)),
                    LabSpecEntry("bat_curr", "Live current (mA)", formatSignedMa(telemetry.currentMa)),
                    LabSpecEntry("bat_est", if (telemetry.isCharging) "Estimated time to full" else "Estimated time to empty", "${telemetry.timeEstimateLabel} (Estimated)")
                )
            )
        ),
        advancedSpecs = listOf(
            LabSpecEntry("bat_adv_power", "Power profile", telemetry.powerProfileLabel, isLimitedAffected = true),
            LabSpecEntry("bat_adv_kernel", "Kernel profile", telemetry.kernelProfileLabel, isLimitedAffected = true)
        )
    )
}

private fun buildBatterySummaryText(module: LabModuleSpec): String = buildString {
    appendLine(module.name)
    appendLine(module.shortSummary)
    module.specGroups.forEach { grp ->
        appendLine()
        appendLine("[${grp.title}]")
        grp.rows.forEach { row ->
            appendLine("${row.label}: ${row.value}")
        }
    }
}.trimEnd()
