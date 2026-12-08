package com.shabab.rubidium.ui.usedphone

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.BatteryDailyLogEntry
import com.shabab.rubidium.data.model.BatteryLogState
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.DefinitionGrid
import com.shabab.rubidium.ui.design.components.DefinitionItem
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryLogScreen(
    viewModel: BatteryLogViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    BackHandler { onBack() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg -> onShowSnackbar(msg) }
    }

    val currentLog = (state as? ResourceState.Success)?.data
    // W9.6 — CSV export saves via the system file picker
    // (CreateDocument), not a share sheet + clipboard copy. The CSV
    // text still comes from the Battery log state (fake-backed until
    // W10 builds the real repository over the Room daily rows).
    val scope = rememberCoroutineScope()
    val csvSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val log = currentLog ?: return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.buildCsv(log).toByteArray())
                } ?: throw IOException("Could not open the picked file")
                withContext(Dispatchers.Main) {
                    onShowSnackbar("Exported ${log.entries.size} rows to CSV")
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    onShowSnackbar("Could not save the CSV")
                }
            }
        }
    }
    val exportCsvAction: () -> Unit = {
        if (currentLog != null) csvSaver.launch("battery-log.csv")
        Unit
    }

    InkLazyScaffold(
        title = stringResource(R.string.used_battery_log_title),
        overline = "Daily sessions & 30-day capacity trend",
        plateHue = accent,
        titleTestTag = "battery_log_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "battery_log_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            if (currentLog != null) {
                ShapeTile(
                    icon = Icons.Rounded.Download,
                    shape = RubidiumShape.SUNNY,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Export CSV",
                    testTag = "battery_log_header_csv_btn",
                    onClick = exportCsvAction
                )
            }
        },
        modifier = modifier
    ) {
        if (state !is ResourceState.Success) {
            item(key = "battery_log_state") {
                StateContainer(
                    state = state,
                    onRetry = viewModel::retry,
                    accentColor = accent
                ) {}
            }
        } else {
            val log = (state as ResourceState.Success<BatteryLogState>).data

            item(key = "battery_log_controls") {
                Panel(testTag = "battery_log_controls_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Current capacity (Estimated)",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = log.currentEstimatedCapacityMah
                                    ?.let { "%,d".format(Locale.US, it) } ?: "—",
                                unit = "mAh",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink
                            )
                            Text(
                                text = "Design: ${log.designCapacityMah?.let { "%,d".format(Locale.US, it) } ?: "—"} mAh · Last: ${log.lastSnapshotLabel}",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        ShapeTile(
                            icon = Icons.Rounded.BatteryChargingFull,
                            shape = RubidiumShape.SUNNY,
                            hue = colors.hardwareHue,
                            contentDescription = "Battery Log"
                        )
                    }

                    Spacer(Modifier.height(spacing.gap))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Log a daily snapshot",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Capture level, sessions, cycles and thermal range once per day",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        Spacer(Modifier.width(spacing.sm))
                        InkSwitch(
                            checked = log.dailySnapshotEnabled,
                            onCheckedChange = viewModel::setDailySnapshotEnabled,
                            testTag = "battery_log_snapshot_switch",
                            onColor = colors.hardwareHue,
                            contentDescription = "Log a daily snapshot"
                        )
                    }

                    Spacer(Modifier.height(spacing.gap))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "Capture snapshot",
                            testTag = "battery_log_capture_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.AddCircleOutline,
                            onClick = viewModel::captureDailySnapshot
                        )
                        InkButton(
                            text = "Export CSV",
                            testTag = "battery_log_export_csv_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.Download,
                            onClick = exportCsvAction
                        )
                    }
                }
            }

            item(key = "battery_log_trend") {
                Panel(testTag = "battery_log_trend_panel") {
                    SectionHeader(
                        title = "30-day capacity trend",
                        actionLabel = "Estimated",
                        actionColor = colors.hardwareHue
                    )
                    Spacer(Modifier.height(spacing.md))
                    LineChart(
                        values = log.trend30dMah,
                        lineColor = colors.ink,
                        dotColor = colors.hardwareHue,
                        modifier = Modifier.testTag("battery_log_trend_chart")
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "30d ago", style = typography.label, color = colors.muted)
                        Text(text = "15d ago", style = typography.label, color = colors.muted)
                        Text(text = "Today", style = typography.panelTitle, color = colors.ink)
                    }
                }
            }

            item(key = "battery_log_entries_header") {
                SectionHeader(
                    title = "Daily log",
                    actionLabel = "${log.entries.size} days",
                    actionColor = colors.signalText
                )
            }

            if (log.entries.isEmpty()) {
                item(key = "battery_log_empty") {
                    EmptyState(
                        title = "No daily logs yet",
                        subtitle = "Enable daily snapshots above or capture your first reading now.",
                        accentColor = accent,
                        actionLabel = "Capture snapshot",
                        actionTestTag = "battery_log_empty_capture_btn",
                        onAction = viewModel::captureDailySnapshot
                    )
                }
            } else {
                items(
                    items = log.entries,
                    key = { it.id }
                ) { entry ->
                    BatteryDailyLogCard(entry = entry)
                }
            }
        }
    }
}

@Composable
private fun BatteryDailyLogCard(entry: BatteryDailyLogEntry) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "battery_log_entry_${entry.id}") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.dateLabel,
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = entry.dateIso,
                    style = typography.label,
                    color = colors.muted
                )
            }
            Text(
                text = entry.estimatedCapacityMah
                    ?.let { "%,d mAh (Est.)".format(Locale.US, it) } ?: "Capacity unknown",
                style = typography.label,
                color = colors.signalText
            )
        }

        Spacer(Modifier.height(spacing.md))

        DefinitionGrid(
            items = listOf(
                DefinitionItem(
                    label = "Start → End level",
                    value = "${entry.startLevelPct}% → ${entry.endLevelPct}%"
                ),
                DefinitionItem(
                    label = "Charge sessions",
                    value = "${entry.chargeSessions}"
                ),
                DefinitionItem(
                    label = "Cycles added",
                    value = entry.cyclesAdded
                        ?.let { "+${String.format(Locale.US, "%.2f", it)}" } ?: "—"
                ),
                DefinitionItem(
                    label = "Min / Max temp",
                    value = "${entry.minTempC?.let { Formatters.formatCelsius(it) } ?: "—"} / ${entry.maxTempC?.let { Formatters.formatCelsius(it) } ?: "—"}"
                )
            )
        )
    }
}
