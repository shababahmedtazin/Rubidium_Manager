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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.BatteryChargingFull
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
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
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
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.Locale

const val ROUTE_BATTERY_HISTORY = "battery-history"

enum class BatterySessionKind(val label: String) {
    CHARGE("Charge"),
    DISCHARGE("Discharge")
}

enum class BatteryHistoryFilter(val label: String) {
    ALL("All"),
    CHARGES("Charges"),
    DISCHARGES("Discharges")
}

data class BatterySessionRecord(
    val id: String,
    val kind: BatterySessionKind,
    val whenLabel: String,
    val fromPercent: Int,
    val toPercent: Int,
    val durationLabel: String,
    val avgWatts: Float?,
    val avgDrainPerHour: Float?,
    val peakTempCelsius: Float,
    val estimatedWearPercent: Float,
    val curvePoints: List<Float>
) {
    val spanSummary: String
        get() = "$fromPercent% to $toPercent%"

    val cappedCurvePoints: List<Float>
        get() = curvePoints.takeLast(120)
}

interface BatteryHistoryRepository {
    fun observeSessions(): Flow<ResourceState<List<BatterySessionRecord>>>
    suspend fun refresh()
}

@OptIn(ExperimentalCoroutinesApi::class)
class FakeBatteryHistoryRepository : BatteryHistoryRepository {
    private val refreshTick = MutableStateFlow(0)

    override fun observeSessions(): Flow<ResourceState<List<BatterySessionRecord>>> =
        refreshTick.asStateFlow().flatMapLatest {
            flow {
                emit(ResourceState.Loading)
                delay(200)
                emit(ResourceState.Success(buildFakeSessions()))
            }
        }

    override suspend fun refresh() {
        refreshTick.value += 1
    }

    private fun buildFakeSessions(): List<BatterySessionRecord> = listOf(
        BatterySessionRecord(
            id = "sess_1",
            kind = BatterySessionKind.DISCHARGE,
            whenLabel = "Today · 07:15 → Now",
            fromPercent = 100,
            toPercent = 64,
            durationLabel = "12h 00m",
            avgWatts = null,
            avgDrainPerHour = 3.0f,
            peakTempCelsius = 34.8f,
            estimatedWearPercent = 0.04f,
            curvePoints = List(24) { i -> 100f - i * (36f / 23f) - if (i in 6..10) 2f else 0f }
        ),
        BatterySessionRecord(
            id = "sess_2",
            kind = BatterySessionKind.CHARGE,
            whenLabel = "Today · 05:54 → 07:12",
            fromPercent = 22,
            toPercent = 100,
            durationLabel = "1h 18m",
            avgWatts = 24.5f,
            avgDrainPerHour = null,
            peakTempCelsius = 37.2f,
            estimatedWearPercent = 0.08f,
            curvePoints = List(24) { i ->
                val t = i / 23f
                // Realistic CC/CV curve tapering near 100%
                val eased = 1f - (1f - t) * (1f - t)
                22f + eased * 78f
            }
        ),
        BatterySessionRecord(
            id = "sess_3",
            kind = BatterySessionKind.DISCHARGE,
            whenLabel = "Yesterday · 10:20 → 23:40",
            fromPercent = 96,
            toPercent = 22,
            durationLabel = "13h 20m",
            avgWatts = null,
            avgDrainPerHour = 5.5f,
            peakTempCelsius = 36.4f,
            estimatedWearPercent = 0.06f,
            curvePoints = List(24) { i -> 96f - i * (74f / 23f) }
        ),
        BatterySessionRecord(
            id = "sess_4",
            kind = BatterySessionKind.CHARGE,
            whenLabel = "Yesterday · 08:45 → 09:32",
            fromPercent = 34,
            toPercent = 96,
            durationLabel = "47m",
            avgWatts = 29.8f,
            avgDrainPerHour = null,
            peakTempCelsius = 39.1f,
            estimatedWearPercent = 0.07f,
            curvePoints = List(20) { i ->
                val t = i / 19f
                34f + (1f - (1f - t) * (1f - t)) * 62f
            }
        ),
        BatterySessionRecord(
            id = "sess_5",
            kind = BatterySessionKind.DISCHARGE,
            whenLabel = "2 days ago · Overnight idle",
            fromPercent = 41,
            toPercent = 34,
            durationLabel = "7h 10m",
            avgWatts = null,
            avgDrainPerHour = 0.9f,
            peakTempCelsius = 27.6f,
            estimatedWearPercent = 0.01f,
            curvePoints = List(16) { i -> 41f - i * (7f / 15f) }
        ),
        BatterySessionRecord(
            id = "sess_6",
            kind = BatterySessionKind.CHARGE,
            whenLabel = "3 days ago · Top-up",
            fromPercent = 48,
            toPercent = 82,
            durationLabel = "26m",
            avgWatts = 26.2f,
            avgDrainPerHour = null,
            peakTempCelsius = 35.9f,
            estimatedWearPercent = 0.03f,
            curvePoints = List(16) { i -> 48f + (i / 15f) * 34f }
        )
    )
}

@Composable
fun BatteryHistoryScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    repository: BatteryHistoryRepository = remember { FakeBatteryHistoryRepository() }
) {
    val scope = rememberCoroutineScope()
    val sessionsFlow = remember(repository, scope) {
        repository.observeSessions()
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = ResourceState.Loading
            )
    }
    val state by sessionsFlow.collectAsStateWithLifecycle()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val accent = colors.hardwareHue

    var filter by rememberSaveable { mutableStateOf(BatteryHistoryFilter.ALL) }
    var selectedSession by remember { mutableStateOf<BatterySessionRecord?>(null) }
    val filterOptions = remember { BatteryHistoryFilter.entries.map { it to it.label } }

    BackHandler(enabled = selectedSession != null) {
        selectedSession = null
    }

    InkLazyScaffold(
        title = "Battery History",
        overline = "Charge & discharge sessions · Fake data",
        plateHue = accent,
        titleTestTag = "battery_history_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "battery_history_back_btn",
                onClick = onBack
            )
        },
        modifier = modifier
    ) {
        if (state !is ResourceState.Success) {
            item(key = "battery_history_state") {
                StateContainer(
                    state = state,
                    onRetry = { scope.launch { repository.refresh() } },
                    accentColor = accent
                ) {}
            }
        } else {
            val allSessions = (state as ResourceState.Success<List<BatterySessionRecord>>).data
            val filtered = when (filter) {
                BatteryHistoryFilter.ALL -> allSessions
                BatteryHistoryFilter.CHARGES -> allSessions.filter { it.kind == BatterySessionKind.CHARGE }
                BatteryHistoryFilter.DISCHARGES -> allSessions.filter { it.kind == BatterySessionKind.DISCHARGE }
            }

            item(key = "history_filter_bar") {
                Segmented(
                    options = filterOptions,
                    selected = filter,
                    onSelect = { filter = it },
                    testTagPrefix = "battery_history_filter"
                )
            }

            if (filtered.isEmpty()) {
                item(key = "history_empty") {
                    EmptyState(
                        title = "No sessions in this filter",
                        subtitle = "Switch back to All to inspect every recorded charge and discharge session.",
                        accentColor = accent,
                        actionLabel = "Show all",
                        onAction = { filter = BatteryHistoryFilter.ALL }
                    )
                }
            } else {
                item(key = "history_section_header") {
                    SectionHeader(
                        title = "${filtered.size} sessions",
                        actionLabel = "Tap for curve",
                        actionColor = accent
                    )
                }

                items(filtered, key = { it.id }) { session ->
                    BatterySessionCard(
                        session = session,
                        accent = accent,
                        onClick = { selectedSession = session }
                    )
                }
            }
        }
    }

    selectedSession?.let { session ->
        BatterySessionDetailSheet(
            session = session,
            accent = accent,
            onCopyFeedback = onShowSnackbar,
            onDismiss = { selectedSession = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatterySessionCard(
    session: BatterySessionRecord,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val isCharge = session.kind == BatterySessionKind.CHARGE
    val badgeHue = if (isCharge) colors.cleanHue else accent

    Panel(
        onClick = onClick,
        testTag = "history_session_card_${session.id}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShapeTile(
                icon = if (isCharge) Icons.Rounded.BatteryChargingFull else Icons.AutoMirrored.Rounded.TrendingDown,
                shape = if (isCharge) RubidiumShape.SUNNY else RubidiumShape.PILL,
                hue = badgeHue,
                size = sizes.shapeTileSmall,
                contentDescription = session.kind.label
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = session.spanSummary,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    LabPill(
                        text = session.kind.label,
                        hue = badgeHue
                    )
                }

                Text(
                    text = session.whenLabel,
                    style = typography.label,
                    color = colors.muted
                )

                val detailSummary = buildString {
                    append(session.durationLabel)
                    if (isCharge && session.avgWatts != null) {
                        append(String.format(Locale.US, " · %.1f W avg", session.avgWatts))
                    } else if (!isCharge && session.avgDrainPerHour != null) {
                        append(String.format(Locale.US, " · −%.1f %%/h", session.avgDrainPerHour))
                    }
                    append(String.format(Locale.US, " · %.2f%% est. wear (Estimated)", session.estimatedWearPercent))
                }
                Text(
                    text = detailSummary,
                    style = typography.label,
                    color = colors.muted
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatterySessionDetailSheet(
    session: BatterySessionRecord,
    accent: Color,
    onCopyFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val isCharge = session.kind == BatterySessionKind.CHARGE
    val curveHue = if (isCharge) colors.cleanHue else accent

    Sheet(
        onDismiss = onDismiss,
        title = "${session.kind.label} · ${session.spanSummary}",
        subtitle = "${session.whenLabel} · ${session.durationLabel}",
        accentColor = curveHue
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Bottom
            ) {
                Numeral(
                    text = if (isCharge && session.avgWatts != null) {
                        String.format(Locale.US, "%.1f", session.avgWatts)
                    } else {
                        String.format(Locale.US, "−%.1f", session.avgDrainPerHour ?: 0f)
                    },
                    unit = if (isCharge) "W avg" else "%/h",
                    size = NumeralSize.TITLE_32,
                    color = colors.ink
                )
                LabPill(
                    text = String.format(Locale.US, "%.2f%% wear (Estimated)", session.estimatedWearPercent),
                    hue = colors.well
                )
            }

            LineChart(
                values = session.cappedCurvePoints,
                lineColor = curveHue,
                dotColor = colors.ink,
                modifier = Modifier.testTag("history_detail_line_chart")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Start: ${session.fromPercent}%",
                    style = typography.label,
                    color = colors.muted
                )
                Text(
                    text = "End: ${session.toPercent}%",
                    style = typography.label,
                    color = colors.muted
                )
            }

            SpecRow(
                label = "Charge span",
                value = session.spanSummary,
                onCopyFeedback = onCopyFeedback
            )
            SpecRow(
                label = "Duration",
                value = session.durationLabel,
                onCopyFeedback = onCopyFeedback
            )
            if (isCharge && session.avgWatts != null) {
                SpecRow(
                    label = "Average charge speed",
                    value = String.format(Locale.US, "%.1f W", session.avgWatts),
                    onCopyFeedback = onCopyFeedback
                )
            } else if (session.avgDrainPerHour != null) {
                SpecRow(
                    label = "Average drain rate",
                    value = String.format(Locale.US, "−%.1f %%/h", session.avgDrainPerHour),
                    onCopyFeedback = onCopyFeedback
                )
            }
            SpecRow(
                label = "Peak thermistor",
                value = String.format(Locale.US, "%.1f °C", session.peakTempCelsius),
                onCopyFeedback = onCopyFeedback
            )
            SpecRow(
                label = "Estimated cycle wear",
                value = String.format(Locale.US, "%.2f%% (Estimated)", session.estimatedWearPercent),
                onCopyFeedback = onCopyFeedback
            )
        }

        Spacer(Modifier.height(spacing.gap))

        InkButton(
            text = "Close",
            testTag = "history_detail_close_btn",
            variant = InkButtonVariant.INK,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
