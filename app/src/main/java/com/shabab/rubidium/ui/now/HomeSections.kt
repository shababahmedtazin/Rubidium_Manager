package com.shabab.rubidium.ui.now

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.GlanceTileId
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.HomeUsageSnapshot
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.ResumeEntry
import com.shabab.rubidium.data.ResumeRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.DiagnosticRunRecord
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Skeleton
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.ToolMiniVisual
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HomeClosureUi(
    val id: String,
    val title: String,
    val summaryLine: String,
    val actionLabel: String,
    val targetRoute: String
)

fun resolveHomeClosure(
    latestRun: DiagnosticRunRecord?,
    usedCheckSummary: UsedCheckResumeSummary?,
    cleanReclaimableBytes: Long,
    dismissedIds: Set<String>
): HomeClosureUi? {
    if (latestRun != null) {
        val id = "closure_run_${latestRun.runId}_${latestRun.timestamp}"
        if (id !in dismissedIds) {
            val dayLabel = formatClosureDayLabel(latestRun.timestamp)
            return HomeClosureUi(
                id = id,
                title = "Checkup complete",
                summaryLine = "${latestRun.passCount} of ${latestRun.totalCount} passed · $dayLabel",
                actionLabel = "View report",
                targetRoute = "report"
            )
        }
    }

    if (usedCheckSummary != null && usedCheckSummary.atVerdict) {
        val id = "closure_used_${usedCheckSummary.passedChecks}_${usedCheckSummary.totalChecks}"
        if (id !in dismissedIds) {
            return HomeClosureUi(
                id = id,
                title = "Used phone verdict ready",
                summaryLine = "${usedCheckSummary.passedChecks} of ${usedCheckSummary.totalChecks} passed · today",
                actionLabel = "View verdict",
                targetRoute = "used-check-resume"
            )
        }
    }

    if (cleanReclaimableBytes in 1L..250_000_000L) {
        val id = "closure_clean_today"
        if (id !in dismissedIds) {
            return HomeClosureUi(
                id = id,
                title = "Cleanup complete",
                summaryLine = "${Formatters.formatBytes(cleanReclaimableBytes)} cache left · today",
                actionLabel = "Open Clean",
                targetRoute = "clean"
            )
        }
    }

    return null
}

private fun formatClosureDayLabel(timestampMs: Long): String {
    if (timestampMs <= 0L) return "today"
    val zone = ZoneId.systemDefault()
    val runDate = Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        runDate == today -> "today"
        runDate == today.minusDays(1) -> "yesterday"
        else -> "${runDate.monthValue}/${runDate.dayOfMonth}"
    }
}

@Composable
fun HomeLoadingSkeletonSection(
    modifier: Modifier = Modifier
) {
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pagePadding)
            .testTag("home_loading_skeleton"),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        Skeleton(height = 18.dp, radius = radii.chip, modifier = Modifier.fillMaxWidth(0.38f))
        Panel(contentPadding = spacing.md) {
            Skeleton(height = 76.dp, radius = radii.inner)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            Panel(modifier = Modifier.weight(1f), contentPadding = spacing.md) {
                Skeleton(height = 84.dp, radius = radii.inner)
            }
            Panel(modifier = Modifier.weight(1f), contentPadding = spacing.md) {
                Skeleton(height = 84.dp, radius = radii.inner)
            }
        }
    }
}

@Composable
fun HomeFirstRunStarterCard(
    onNavigateTool: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val radii = RubidiumTheme.radii
    val picks = HomeUsageStore.DEFAULT_STARTER_PICKS

    Panel(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pagePadding),
        contentPadding = spacing.md,
        testTag = "home_first_run_card"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Welcome · Starter picks",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Pick a quick check or meter to begin.",
                    style = typography.label,
                    color = colors.muted
                )
            }
            Box(
                modifier = Modifier
                    .size(sizes.minTouchTarget)
                    .clip(RoundedCornerShape(radii.pill))
                    .inkPressable(
                        testTag = "home_first_run_dismiss",
                        role = Role.Button,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss starter picks",
                    tint = colors.muted
                )
            }
        }

        Spacer(Modifier.height(spacing.sm))

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            picks.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    pair.forEach { pick ->
                        Chip(
                            label = pick.label,
                            selected = false,
                            leadingDotColor = colors.signal,
                            testTag = "home_first_run_pick_${pick.toolId}",
                            onClick = {
                                // W9.5 — no recordOpen here:
                                // RubidiumApp.navigateTool records
                                // centrally, exactly once.
                                onNavigateTool(pick.toolId)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HomeClosureCard(
    closure: HomeClosureUi,
    onOpenTarget: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val radii = RubidiumTheme.radii
    val accent = colors.cleanHue

    Panel(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pagePadding),
        hue = accent,
        contentPadding = spacing.md,
        onClick = onOpenTarget,
        testTag = "home_closure_card"
    ) {
        val fg = colors.onHue(accent)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            ShapeTile(
                icon = Icons.Rounded.CheckCircle,
                shape = RubidiumShape.COOKIE_9,
                hue = colors.ink,
                contentDescription = closure.title,
                size = sizes.shapeTileSmall
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = closure.title,
                    style = typography.panelTitle,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = closure.summaryLine,
                    style = typography.label,
                    color = fg.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            InkButton(
                text = closure.actionLabel,
                testTag = "home_closure_action",
                variant = InkButtonVariant.TEXT,
                compact = true,
                onClick = onOpenTarget
            )
            Box(
                modifier = Modifier
                    .size(sizes.minTouchTarget)
                    .clip(RoundedCornerShape(radii.pill))
                    .inkPressable(
                        testTag = "home_closure_dismiss",
                        role = Role.Button,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss summary",
                    tint = fg
                )
            }
        }
    }
}

@Composable
fun HomeAtAGlanceSection(
    visibleTiles: Set<GlanceTileId>,
    onNavigateTool: (String) -> Unit,
    onCustomize: () -> Unit,
    modifier: Modifier = Modifier,
    hardwareRepository: HardwareRepository = remember { FakeHardwareRepository() },
    fileRepository: FileRepository = remember { FakeFileRepository() },
    systemRepository: SystemRepository = remember { FakeSystemRepository() },
    // W10.6 — the Settings monitoring interval (was hardcoded 1 s in
    // each tile). NowScreen passes viewModel.samplingRate.
    samplingRate: SamplingRate = SamplingRate.S_1
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pagePadding)
            .testTag("home_at_a_glance_section"),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        SectionHeader(
            title = "At a glance",
            actionLabel = "Customize",
            onActionClick = onCustomize,
            actionColor = colors.signal
        )

        if (visibleTiles.isEmpty()) {
            EmptyState(
                title = "No glance tiles shown",
                subtitle = "Tap Customize to show Battery, Storage, Memory, Heat, Network, or Security.",
                accentColor = colors.signal,
                actionLabel = "Customize",
                onAction = onCustomize
            )
        } else {
            if (GlanceTileId.BATTERY in visibleTiles) {
                BatteryGlanceTile(
                    onNavigateTool = onNavigateTool,
                    modifier = Modifier.fillMaxWidth(),
                    hardwareRepository = hardwareRepository
                )
            }

            val showStorage = GlanceTileId.STORAGE in visibleTiles
            val showMemory = GlanceTileId.MEMORY in visibleTiles
            if (showStorage || showMemory) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    if (showStorage) {
                        StorageGlanceTile(
                            onNavigateTool = onNavigateTool,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            fileRepository = fileRepository,
                            systemRepository = systemRepository,
                            samplingRate = samplingRate
                        )
                    }
                    if (showMemory) {
                        MemoryGlanceTile(
                            onNavigateTool = onNavigateTool,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            systemRepository = systemRepository,
                            samplingRate = samplingRate
                        )
                    }
                }
            }

            val showHeat = GlanceTileId.THERMAL in visibleTiles
            val showNetwork = GlanceTileId.NETWORK in visibleTiles
            if (showHeat || showNetwork) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    if (showHeat) {
                        HeatGlanceTile(
                            onNavigateTool = onNavigateTool,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            systemRepository = systemRepository,
                            samplingRate = samplingRate
                        )
                    }
                    if (showNetwork) {
                        NetworkGlanceTile(
                            onNavigateTool = onNavigateTool,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            systemRepository = systemRepository,
                            samplingRate = samplingRate
                        )
                    }
                }
            }

            if (GlanceTileId.HEALTH in visibleTiles) {
                SecurityGlanceTile(
                    onNavigateTool = onNavigateTool,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun HomeContinueBlock(
    activeResume: UsedCheckResumeSummary?,
    fallbackResume: ResumeEntry?,
    onNavigateTool: (String) -> Unit,
    usageStore: HomeUsageStore,
    testRepository: TestRepository,
    usedCheckRepository: UsedCheckRepository,
    resumeRepository: ResumeRepository? = null,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_continue_block"),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (activeResume != null) {
            Box(modifier = Modifier.padding(horizontal = spacing.pagePadding)) {
                ListRow(
                    title = activeResume.bannerTitle,
                    subtitle = "${activeResume.mode.label} check · ${activeResume.passedChecks}/${activeResume.totalChecks} passed",
                    icon = Icons.Rounded.Verified,
                    shape = RubidiumShape.COOKIE_9,
                    hue = colors.filesHue,
                    testTag = "now_used_check_resume_row",
                    onClick = { onNavigateTool("used-check-resume") },
                    trailingContent = {
                        InkButton(
                            text = "Resume",
                            testTag = "now_used_check_resume_btn",
                            variant = InkButtonVariant.TEXT,
                            hue = colors.signalText,
                            onClick = { onNavigateTool("used-check-resume") }
                        )
                    }
                )
            }
        } else if (fallbackResume != null) {
            Box(modifier = Modifier.padding(horizontal = spacing.pagePadding)) {
                ListRow(
                    title = fallbackResume.title,
                    subtitle = fallbackResume.subtitle,
                    icon = Icons.Rounded.Verified,
                    shape = RubidiumShape.COOKIE_9,
                    hue = colors.filesHue,
                    testTag = "now_resume_row",
                    onClick = { onNavigateTool(fallbackResume.route) },
                    trailingContent = {
                        InkButton(
                            text = "Resume",
                            testTag = "now_resume_btn",
                            variant = InkButtonVariant.TEXT,
                            hue = colors.signalText,
                            onClick = { onNavigateTool(fallbackResume.route) }
                        )
                    }
                )
            }
        }

        ContinueSection(
            onNavigateTool = onNavigateTool,
            usageStore = usageStore,
            testRepository = testRepository,
            usedCheckRepository = usedCheckRepository,
            resumeRepository = resumeRepository
        )
    }
}

@Composable
fun HomePowerSection(
    uiState: NowUiState,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val hue = colors.hardwareHue

    val chargerEntry = remember { ToolRegistry.byId("charger_tester") }
    val batteryLogEntry = remember { ToolRegistry.byId("battery_log") }
    val thermalEntry = remember { ToolRegistry.byId("thermal") }

    val chargerSubtitle = uiState.registryStatusContext.savedChargerPeakLabel
        ?: "Live W · V · mA meter"
    val batterySubtitle = if (uiState.vitalBattery.value != "—") {
        "${uiState.vitalBattery.value}${uiState.vitalBattery.unit} · 30-day log"
    } else {
        "Health & drain log"
    }
    val thermalSubtitle = if (uiState.vitalTemperature.value != "—") {
        "${uiState.vitalTemperature.value}${uiState.vitalTemperature.unit} · Thermal sensors"
    } else {
        "Temperature & throttling"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pagePadding)
            .testTag("home_power_section"),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        SectionHeader(
            title = "Power",
            actionLabel = "Battery",
            onActionClick = {
                // W9.5 — no recordOpen here: RubidiumApp.navigateTool records centrally.
                onNavigateTool("battery")
            },
            actionColor = hue
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            Panel(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = spacing.md,
                onClick = {
                    // W9.5 — no recordOpen here: RubidiumApp.navigateTool records centrally.
                    onNavigateTool("charger_tester")
                },
                testTag = "home_power_charger"
            ) {
                ShapeTile(
                    icon = chargerEntry?.icon ?: Icons.Rounded.ElectricalServices,
                    shape = chargerEntry?.shape ?: RubidiumShape.PILL,
                    hue = hue,
                    contentDescription = "Charger tester",
                    size = sizes.shapeTileSmall
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = chargerEntry?.name ?: "Charger tester",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(spacing.xs))
                chargerEntry?.let { ToolMiniVisual(kind = it.visualKind, hue = hue) }
                Spacer(Modifier.weight(1f, fill = true))
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = chargerSubtitle,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Panel(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = spacing.md,
                onClick = {
                    // W9.5 — no recordOpen here: RubidiumApp.navigateTool records centrally.
                    onNavigateTool("battery_log")
                },
                testTag = "home_power_battery_log"
            ) {
                ShapeTile(
                    icon = batteryLogEntry?.icon ?: Icons.Rounded.BatteryChargingFull,
                    shape = batteryLogEntry?.shape ?: RubidiumShape.COOKIE_9,
                    hue = hue,
                    contentDescription = "Battery log",
                    size = sizes.shapeTileSmall
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = batteryLogEntry?.name ?: "Battery log",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(spacing.xs))
                batteryLogEntry?.let { ToolMiniVisual(kind = it.visualKind, hue = hue) }
                Spacer(Modifier.weight(1f, fill = true))
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = batterySubtitle,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        ListRow(
            title = thermalEntry?.name ?: "Thermal monitor",
            subtitle = thermalSubtitle,
            icon = thermalEntry?.icon ?: Icons.Rounded.Thermostat,
            shape = thermalEntry?.shape ?: RubidiumShape.SUNNY,
            hue = hue,
            testTag = "home_power_thermal",
            onClick = {
                // W9.5 — no recordOpen here: RubidiumApp.navigateTool records centrally.
                onNavigateTool("thermal")
            }
        )
    }
}
