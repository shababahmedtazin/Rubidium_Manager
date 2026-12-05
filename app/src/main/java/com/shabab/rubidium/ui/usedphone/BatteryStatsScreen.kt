package com.shabab.rubidium.ui.usedphone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.fake.FakeBatteryStatsRepository
import com.shabab.rubidium.data.model.BatteryHistorySample
import com.shabab.rubidium.data.model.BatteryStatsRepository
import com.shabab.rubidium.data.model.BatteryStatsSnapshot
import com.shabab.rubidium.data.model.BatteryStatsWindow
import com.shabab.rubidium.data.model.BatteryWindowStats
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
import com.shabab.rubidium.ui.design.components.PlateAction
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.domain.FormatUtils
import com.shabab.rubidium.domain.FormatUtils.withTabularFigures
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Composable
fun BatteryStatsScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    repository: BatteryStatsRepository = remember { FakeBatteryStatsRepository() },
    onOpenAlarms: () -> Unit = {},
    onOpenHistory: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val statsFlow = remember(repository, scope) {
        repository.observeBatteryStats()
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = ResourceState.Loading
            )
    }
    val state by statsFlow.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    var selectedWindow by rememberSaveable { mutableStateOf(BatteryStatsWindow.SINCE_UNPLUGGED) }
    var showInfoSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showInfoSheet) {
        showInfoSheet = false
    }

    val snapshot = (state as? ResourceState.Success)?.data
    val windowOptions = remember { BatteryStatsWindow.entries.map { it to it.label } }

    InkLazyScaffold(
        title = "Battery Stats",
        overline = "Drain & sleep breakdown",
        plateHue = accent,
        titleTestTag = "battery_stats_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "battery_stats_back_btn",
                onClick = onBack
            )
        },
        plateActions = listOf(
            PlateAction(
                icon = Icons.Rounded.NotificationsActive,
                contentDescription = "Battery alarms",
                label = "Battery alarms",
                testTag = "battery_stats_alarms_btn",
                onClick = onOpenAlarms
            ),
            PlateAction(
                icon = Icons.Rounded.History,
                contentDescription = "Battery history",
                label = "Battery history",
                testTag = "battery_stats_history_btn",
                onClick = onOpenHistory
            ),
            PlateAction(
                icon = Icons.Rounded.Info,
                contentDescription = "How this is calculated",
                label = "How this is calculated",
                testTag = "battery_stats_info_btn",
                onClick = { showInfoSheet = true }
            )
        ),
        plateContent = {
            val fg = LocalContentColor.current
            val fgMuted = colors.mutedOn(
                background = accent,
                foreground = fg,
                preferredAlpha = if (colors.isHighContrast) 0.90f else 0.76f
            )
            if (snapshot != null) {
                Numeral(
                    value = snapshot.currentLevelPercent.toFloat(),
                    unit = "%",
                    size = NumeralSize.DISPLAY_72,
                    color = fg,
                    modifier = Modifier.testTag("battery_stats_level_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "${snapshot.statusSummary} · Estimated",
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
            item(key = "battery_stats_state") {
                StateContainer(
                    state = state,
                    onRetry = { scope.launch { repository.refresh() } },
                    accentColor = accent
                ) {}
            }
        } else {
            val data = (state as ResourceState.Success<BatteryStatsSnapshot>).data
            val windowStats = data.windows[selectedWindow] ?: data.windows.values.firstOrNull()

            if (windowStats == null) {
                item(key = "battery_stats_empty") {
                    EmptyState(
                        title = "No battery samples yet",
                        subtitle = "Unplug or let a few cycles pass to build drain and sleep stats.",
                        accentColor = accent,
                        actionLabel = "Refresh",
                        onAction = { scope.launch { repository.refresh() } }
                    )
                }
            } else {
                item(key = "battery_stats_window_tabs") {
                    Segmented(
                        options = windowOptions,
                        selected = selectedWindow,
                        onSelect = { selectedWindow = it },
                        testTagPrefix = "battery_stats_window"
                    )
                }

                item(key = "battery_stats_grid") {
                    BatteryStatGrid(
                        stats = windowStats,
                        accent = accent,
                        onCopyStat = { label, value ->
                            copyLabTextToClipboard(
                                context = context,
                                label = label,
                                value = value,
                                isSensitive = false
                            )
                            onShowSnackbar("Copied $label: $value")
                        }
                    )
                }

                item(key = "battery_stats_chart") {
                    Battery24hCurvePanel(
                        samples = data.cappedHistory24h,
                        accent = accent
                    )
                }

                item(key = "battery_stats_info_footer") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "How this is calculated",
                            testTag = "battery_stats_how_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.Info,
                            onClick = { showInfoSheet = true },
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "Refresh",
                            testTag = "battery_stats_refresh_btn",
                            variant = InkButtonVariant.SIGNAL,
                            hue = accent,
                            icon = Icons.Rounded.Refresh,
                            onClick = { scope.launch { repository.refresh() } }
                        )
                    }
                }
            }
        }
    }

    if (showInfoSheet) {
        BatteryStatsInfoSheet(
            accent = accent,
            onDismiss = { showInfoSheet = false }
        )
    }
}

@Composable
private fun BatteryStatGrid(
    stats: BatteryWindowStats,
    accent: Color,
    onCopyStat: (label: String, value: String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    val activeScreenOnEstimate = FormatUtils.durationMinutes(stats.estimatedScreenOnTotalMinutes)
    val activeRateText = FormatUtils.decimal(stats.activeDrainPerHour, decimals = 1)
    val idleRateText = FormatUtils.decimal(stats.idleDrainPerHour, decimals = 1)
    val screenOnText = FormatUtils.durationMinutes(stats.screenOnMinutes)
    val screenOffText = FormatUtils.durationMinutes(stats.screenOffMinutes)
    val awakeText = FormatUtils.durationMinutes(stats.awakeMinutes)
    val deepSleepText = FormatUtils.durationMinutes(stats.deepSleepMinutes)
    val deepSleepPctText = FormatUtils.percent(stats.deepSleepPercentOfScreenOff)
    val heldAwakeText = FormatUtils.durationMinutes(stats.heldAwakeMinutes)
    val heldAwakePctText = "${FormatUtils.percent(stats.heldAwakePercentOfScreenOff)} of screen-off"
    val chargeWattsText = FormatUtils.decimal(stats.lastChargeSpeedWatts, decimals = 1)
    val overnightText = FormatUtils.decimal(stats.overnightDrainPercent, decimals = 1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("battery_stats_grid"),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        SectionHeader(
            title = stats.window.label,
            actionLabel = "Estimated",
            actionColor = accent
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            BatteryStatCell(
                label = "Active drain",
                numeralText = activeRateText,
                unit = "%/h",
                subtitle = "≈ $activeScreenOnEstimate screen-on",
                testTag = "stat_active_drain",
                onClick = {
                    onCopyStat("Active drain", "$activeRateText %/h (≈ $activeScreenOnEstimate screen-on)")
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            BatteryStatCell(
                label = "Idle drain",
                numeralText = idleRateText,
                unit = "%/h",
                subtitle = "Screen off average",
                testTag = "stat_idle_drain",
                onClick = { onCopyStat("Idle drain", "$idleRateText %/h") },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            BatteryStatCell(
                label = "Screen on time",
                numeralText = screenOnText,
                unit = null,
                subtitle = "Display active",
                testTag = "stat_screen_on",
                onClick = { onCopyStat("Screen on time", screenOnText) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            BatteryStatCell(
                label = "Screen off time",
                numeralText = screenOffText,
                unit = null,
                subtitle = "Display off",
                testTag = "stat_screen_off",
                onClick = { onCopyStat("Screen off time", screenOffText) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            BatteryStatCell(
                label = "Awake time",
                numeralText = awakeText,
                unit = null,
                subtitle = "Total CPU awake",
                testTag = "stat_awake_time",
                onClick = { onCopyStat("Awake time", awakeText) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            BatteryStatCell(
                label = "Deep sleep",
                numeralText = deepSleepText,
                unit = null,
                subtitle = "$deepSleepPctText of screen-off",
                testTag = "stat_deep_sleep",
                onClick = {
                    onCopyStat("Deep sleep", "$deepSleepText ($deepSleepPctText of screen-off)")
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            BatteryStatCell(
                label = "Held awake",
                numeralText = heldAwakeText,
                unit = null,
                subtitle = "$heldAwakePctText · CPU awake",
                badgeText = if (stats.isHeldAwakeHigh) "High" else null,
                badgeHue = colors.warn,
                badgeTestTag = "battery_stats_held_awake_high_pill",
                testTag = "stat_held_awake",
                onClick = {
                    onCopyStat("Held awake", "$heldAwakeText ($heldAwakePctText)")
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            BatteryStatCell(
                label = "Last charged",
                numeralText = stats.lastChargedAgoLabel,
                unit = null,
                subtitle = stats.lastChargedSummary,
                testTag = "stat_last_charged",
                onClick = { onCopyStat("Last charged", stats.lastChargedSummary) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            BatteryStatCell(
                label = "Last charge speed",
                numeralText = chargeWattsText,
                unit = "W",
                subtitle = "Average power",
                testTag = "stat_charge_speed",
                onClick = { onCopyStat("Last charge speed", "$chargeWattsText W") },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            BatteryStatCell(
                label = "Overnight drain",
                numeralText = overnightText,
                unit = "%",
                subtitle = "${FormatUtils.integer(stats.overnightWindowHours)}h idle window",
                testTag = "stat_overnight_drain",
                onClick = { onCopyStat("Overnight drain", "$overnightText%") },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatteryStatCell(
    label: String,
    numeralText: String,
    unit: String?,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeHue: Color = RubidiumTheme.colors.warn,
    badgeTestTag: String? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val shape = RoundedCornerShape(radii.panel)

    Column(
        modifier = modifier
            .heightIn(min = sizes.vitalTileMinHeight)
            .clip(shape)
            .background(colors.surface, shape)
            .controlOutline(shape)
            .inkPressable(
                testTag = testTag,
                role = Role.Button,
                onClick = {
                    triggerHaptic(false)
                    onClick()
                }
            )
            .padding(horizontal = spacing.gap, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeText != null) {
                LabPill(
                    text = badgeText,
                    hue = badgeHue,
                    testTag = badgeTestTag
                )
            }
        }

        Numeral(
            text = numeralText,
            unit = unit,
            size = NumeralSize.VITAL_22,
            color = colors.ink
        )

        Text(
            text = subtitle,
            style = typography.label.withTabularFigures(),
            color = colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Battery24hCurvePanel(
    samples: List<BatteryHistorySample>,
    accent: Color
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val capped = remember(samples) { samples.takeLast(BatteryStatsSnapshot.MAX_HISTORY_POINTS) }
    val chartValues = remember(capped) { capped.map { it.levelPercent } }

    Panel(testTag = "battery_stats_chart_panel") {
        SectionHeader(
            title = "24-hour level curve",
            actionLabel = "${capped.size} pts · Estimated",
            actionColor = accent
        )

        Spacer(Modifier.height(spacing.md))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.chartHeight)
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well)
                .padding(horizontal = spacing.md, vertical = spacing.sm)
                .testTag("battery_stats_24h_chart")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (capped.size < 2) return@Canvas
                val dotR = sizes.liveDotSize.toPx() / 2f
                val usableW = (size.width - dotR * 2f).coerceAtLeast(1f)
                val stepX = usableW / (capped.size - 1).coerceAtLeast(1)
                val shadeColor = accent.copy(alpha = 0.20f)

                var spanStart = -1
                for (i in capped.indices) {
                    val on = capped[i].isScreenOn
                    if (on && spanStart < 0) {
                        spanStart = i
                    }
                    val isEndOfSpan = spanStart >= 0 && (!on || i == capped.lastIndex)
                    if (isEndOfSpan) {
                        val endIdx = if (on && i == capped.lastIndex) i else (i - 1)
                        val xStart = dotR + spanStart * stepX
                        val xEnd = dotR + (endIdx + 0.6f).coerceAtMost(capped.lastIndex.toFloat()) * stepX
                        drawRect(
                            color = shadeColor,
                            topLeft = Offset(xStart, 0f),
                            size = Size((xEnd - xStart).coerceAtLeast(stepX * 0.6f), size.height)
                        )
                        spanStart = -1
                    }
                }
            }

            LineChart(
                values = chartValues,
                lineColor = accent,
                dotColor = colors.ink,
                height = sizes.chartHeight,
                compact = true,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(Modifier.height(spacing.sm))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "-24h", style = typography.label, color = colors.muted)
            Text(text = "-12h", style = typography.label, color = colors.muted)
            Text(text = "Now", style = typography.label, color = colors.muted)
        }

        Spacer(Modifier.height(spacing.sm))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 16.dp, height = 10.dp)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(accent.copy(alpha = 0.28f))
            )
            Text(
                text = "Shaded bands mark screen-on periods",
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

@Composable
private fun BatteryStatsInfoSheet(
    accent: Color,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val explanations = remember {
        listOf(
            "Active drain & screen-on estimate" to
                "Active drain measures battery percentage used per hour while the screen is on. The projected screen-on time divides 100% by that hourly rate (100 ÷ active drain).",
            "Idle drain" to
                "Idle drain tracks percentage lost per hour while the screen is off. Idle drain should be judged over several hours rather than short breaks, because background sync and push bursts can skew short windows.",
            "Screen on & off time" to
                "Total duration the display stayed lit versus dark inside the selected window (since unplugged, since last full charge, or since boot).",
            "Awake time" to
                "Total time the main processor stayed awake, combining both screen-on use and background CPU activity while the screen was off.",
            "Deep sleep" to
                "Time spent in low-power suspend while the screen was off, shown alongside its percentage of total screen-off time. Higher percentages preserve standby life.",
            "Held awake" to
                "Time the screen was off but apps or radios kept the CPU awake via wakelocks. Values above 15% of screen-off time are flagged High.",
            "Last charged & speed" to
                "Shows how long ago the phone finished charging, the start-to-end percentage span, and the average charging power in Watts.",
            "Overnight drain & 24h curve" to
                "Measures battery drop across an uninterrupted nighttime idle window. The 24-hour chart plots up to 120 samples with screen-on periods shaded."
        )
    }

    Sheet(
        onDismiss = onDismiss,
        title = "How this is calculated",
        subtitle = "Plain-English guide · Estimated metrics",
        accentColor = accent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            explanations.forEach { (heading, body) ->
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = heading,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Text(
                        text = body,
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
        }
        Spacer(Modifier.height(spacing.gap))
        InkButton(
            text = "Got it",
            testTag = "battery_stats_info_close_btn",
            variant = InkButtonVariant.INK,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
