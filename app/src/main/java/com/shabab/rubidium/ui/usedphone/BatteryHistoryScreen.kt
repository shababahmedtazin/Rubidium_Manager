package com.shabab.rubidium.ui.usedphone

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.BatteryHistoryFilter
import com.shabab.rubidium.data.model.BatterySessionKind
import com.shabab.rubidium.data.model.BatterySessionRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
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
import kotlinx.coroutines.launch
import java.util.Locale

const val ROUTE_BATTERY_HISTORY = "battery-history"

@Composable
fun BatteryHistoryScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BatteryHistoryViewModel,
    onShowUndoSnackbar: (String, String, () -> Unit) -> Unit = { _, _, _ -> }
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val accent = colors.hardwareHue

    var filter by rememberSaveable { mutableStateOf(BatteryHistoryFilter.ALL) }
    var selectedSession by remember { mutableStateOf<BatterySessionRecord?>(null) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    val filterOptions = remember { BatteryHistoryFilter.entries.map { it to it.label } }

    BackHandler(enabled = selectedSession != null) {
        selectedSession = null
    }

    InkLazyScaffold(
        title = "Battery History",
        overline = "Charge & discharge sessions",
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
                    onRetry = { viewModel.refresh() },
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
                    HistorySwipeToDeleteRow(
                        onDelete = {
                            viewModel.deleteSession(session.id) {
                                onShowUndoSnackbar("Session deleted", "Undo") {
                                    viewModel.undoDelete()
                                }
                            }
                        }
                    ) {
                        BatterySessionCard(
                            session = session,
                            accent = accent,
                            onClick = { selectedSession = session }
                        )
                    }
                }

                if (allSessions.isNotEmpty()) {
                    item(key = "history_clear_all") {
                        InkButton(
                            text = "Clear history",
                            testTag = "battery_history_clear_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.DeleteOutline,
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        Dialog(
            title = "Clear battery history?",
            subtitle = "Every recorded charge and discharge session will be deleted. You can undo this right after.",
            onDismiss = { showClearConfirm = false },
            confirmButton = {
                InkButton(
                    text = "Clear history",
                    testTag = "battery_history_clear_confirm",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.danger,
                    onClick = {
                        showClearConfirm = false
                        viewModel.clearAll { count ->
                            onShowUndoSnackbar("$count sessions deleted", "Undo") {
                                viewModel.undoDelete()
                            }
                        }
                    }
                )
            },
            dismissButton = {
                InkButton(
                    text = "Cancel",
                    testTag = "battery_history_clear_cancel",
                    variant = InkButtonVariant.QUIET,
                    onClick = { showClearConfirm = false }
                )
            }
        ) {}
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
                    if (!isCharge && session.screenOnSharePercent != null) {
                        append(
                            String.format(
                                Locale.US,
                                " · %.0f%% screen on",
                                session.screenOnSharePercent
                            )
                        )
                    }
                    if (session.estimatedWearPercent != null) {
                        append(
                            String.format(
                                Locale.US,
                                " · %.2f%% est. wear (Estimated)",
                                session.estimatedWearPercent
                            )
                        )
                    }
                }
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
                if (session.estimatedWearPercent != null) {
                    LabPill(
                        text = String.format(
                            Locale.US,
                            "%.2f%% wear (Estimated)",
                            session.estimatedWearPercent
                        ),
                        hue = colors.well
                    )
                }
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
            if (!isCharge && session.screenOnSharePercent != null) {
                SpecRow(
                    label = "Screen on share",
                    value = String.format(Locale.US, "%.0f%%", session.screenOnSharePercent),
                    onCopyFeedback = onCopyFeedback
                )
            }
            SpecRow(
                label = "Peak thermistor",
                value = session.peakTempCelsius?.let {
                    Formatters.formatCelsius(it)
                } ?: "—",
                onCopyFeedback = onCopyFeedback
            )
            if (session.estimatedWearPercent != null) {
                SpecRow(
                    label = "Estimated cycle wear",
                    value = String.format(
                        Locale.US,
                        "%.2f%% (Estimated)",
                        session.estimatedWearPercent
                    ),
                    onCopyFeedback = onCopyFeedback
                )
            }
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

/**
 * W9.3 — swipe-to-delete row for one history session.
 *
 * Same drag pattern as [AppSwipeableRow] (Animatable + draggable):
 * swiping left past [RubidiumDimensions.swipeActionThreshold] deletes
 * the session; anything shorter snaps back. The card itself keeps its
 * tap-to-open behaviour — only the horizontal drag is intercepted.
 */
@Composable
private fun HistorySwipeToDeleteRow(
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val offsetX = remember { Animatable(0f) }
    val deleteThresholdPx = with(density) { sizes.swipeActionThreshold.toPx() }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .matchParentSize()
                .background(colors.danger),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Delete",
                style = typography.panelTitle,
                color = colors.onHue(colors.danger),
                modifier = Modifier.padding(end = spacing.lg)
            )
        }
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = offsetX.value }
                .draggable(
                    state = rememberDraggableState { delta ->
                        scope.launch {
                            offsetX.snapTo((offsetX.value + delta).coerceAtMost(0f))
                        }
                    },
                    orientation = Orientation.Horizontal,
                    onDragStopped = {
                        scope.launch {
                            if (offsetX.value < -deleteThresholdPx) {
                                onDelete()
                            }
                            offsetX.animateTo(0f)
                        }
                    }
                )
        ) {
            content()
        }
    }
}
