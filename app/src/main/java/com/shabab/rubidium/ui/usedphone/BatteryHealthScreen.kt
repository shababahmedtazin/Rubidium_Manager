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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.BarChart
import com.shabab.rubidium.ui.design.components.EmptyState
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

const val ROUTE_BATTERY_HEALTH = "battery-health"

enum class BatteryHealthVerdict(val label: String) {
    GOOD("Good"),
    FAIR("Fair"),
    REPLACE_SOON("Replace soon")
}

data class BatteryChargeBandWear(
    val rangeLabel: String,
    val multiplierLabel: String,
    val relativeWear: Float,
    val isHighWear: Boolean
)

data class BatteryHealthSnapshot(
    val healthPercent: Int,
    val verdict: BatteryHealthVerdict,
    val estimatedCapacityMah: Int,
    val designCapacityMah: Int,
    val chargeCycles: Int,
    val lastSessionWearPercent: Float,
    val lastSessionSpanLabel: String,
    val remainingChargesForStable: Int,
    val minChargeSpanPercent: Int,
    val wearByChargeBand: List<BatteryChargeBandWear>
)

interface BatteryHealthRepository {
    fun observeBatteryHealth(): Flow<ResourceState<BatteryHealthSnapshot>>
    suspend fun refresh()
}

@OptIn(ExperimentalCoroutinesApi::class)
class FakeBatteryHealthRepository : BatteryHealthRepository {
    private val refreshTick = MutableStateFlow(0)

    override fun observeBatteryHealth(): Flow<ResourceState<BatteryHealthSnapshot>> =
        refreshTick.asStateFlow().flatMapLatest {
            flow {
                emit(ResourceState.Loading)
                delay(180)
                emit(ResourceState.Success(buildFakeSnapshot()))
            }
        }

    override suspend fun refresh() {
        refreshTick.value += 1
    }

    private fun buildFakeSnapshot(): BatteryHealthSnapshot = BatteryHealthSnapshot(
        healthPercent = 89,
        verdict = BatteryHealthVerdict.GOOD,
        estimatedCapacityMah = 4450,
        designCapacityMah = 5000,
        chargeCycles = 342,
        lastSessionWearPercent = 0.06f,
        lastSessionSpanLabel = "22% → 94%",
        remainingChargesForStable = 2,
        minChargeSpanPercent = 30,
        wearByChargeBand = listOf(
            BatteryChargeBandWear(
                rangeLabel = "20–40%",
                multiplierLabel = "0.2x",
                relativeWear = 0.16f,
                isHighWear = false
            ),
            BatteryChargeBandWear(
                rangeLabel = "40–60%",
                multiplierLabel = "0.3x",
                relativeWear = 0.25f,
                isHighWear = false
            ),
            BatteryChargeBandWear(
                rangeLabel = "60–80%",
                multiplierLabel = "0.5x",
                relativeWear = 0.42f,
                isHighWear = false
            ),
            BatteryChargeBandWear(
                rangeLabel = "80–100%",
                multiplierLabel = "1.2x+",
                relativeWear = 1.00f,
                isHighWear = true
            )
        )
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryHealthScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    repository: BatteryHealthRepository = remember { FakeBatteryHealthRepository() },
    onOpenBatteryStats: () -> Unit = {},
    onRunChargerTester: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val healthFlow = remember(repository, scope) {
        repository.observeBatteryHealth()
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = ResourceState.Loading
            )
    }
    val state by healthFlow.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    var showInfoSheet by rememberSaveable { mutableStateOf(false) }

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
            if (snapshot != null) {
                val pillHue = when (snapshot.verdict) {
                    BatteryHealthVerdict.GOOD -> colors.cleanHue
                    BatteryHealthVerdict.FAIR -> colors.filesHue
                    BatteryHealthVerdict.REPLACE_SOON -> colors.danger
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
                    LabPill(
                        text = snapshot.verdict.label,
                        hue = pillHue,
                        testTag = "battery_health_status_pill"
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Estimated vs ${snapshot.designCapacityMah} mAh design · Fake data",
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
            }
        },
        modifier = modifier
    ) {
        if (state !is ResourceState.Success) {
            item(key = "battery_health_state") {
                StateContainer(
                    state = state,
                    onRetry = { scope.launch { repository.refresh() } },
                    accentColor = accent
                ) {}
            }
        } else {
            val data = (state as ResourceState.Success<BatteryHealthSnapshot>).data
            if (data.designCapacityMah <= 0) {
                item(key = "battery_health_empty") {
                    EmptyState(
                        title = "No capacity readings yet",
                        subtitle = "Complete a charge session to begin estimating full-charge capacity.",
                        accentColor = accent,
                        actionLabel = "Refresh",
                        onAction = { scope.launch { repository.refresh() } }
                    )
                }
            } else {
                item(key = "health_metrics_header") {
                    SectionHeader(
                        title = "Capacity & cycles",
                        actionLabel = "Estimated",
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
                            value = "${data.estimatedCapacityMah} mAh / ${data.designCapacityMah} mAh (Estimated)",
                            testTag = "health_row_capacity",
                            onClick = {
                                copyValue(
                                    "Estimated capacity vs design",
                                    "${data.estimatedCapacityMah} mAh / ${data.designCapacityMah} mAh"
                                )
                            }
                        )
                        SpecRow(
                            label = "Charge cycles",
                            value = "${data.chargeCycles} cycles",
                            testTag = "health_row_cycles",
                            onClick = {
                                copyValue("Charge cycles", "${data.chargeCycles} cycles")
                            }
                        )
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

                item(key = "health_actions") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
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
