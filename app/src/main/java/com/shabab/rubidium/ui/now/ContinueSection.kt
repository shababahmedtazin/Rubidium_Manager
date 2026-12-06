package com.shabab.rubidium.ui.now

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.DataStoreUsedCheckRepository
import com.shabab.rubidium.data.HomeUsageSnapshot
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.ResumeEntry
import com.shabab.rubidium.data.ResumeRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.UsedCheckResumeSummary
import com.shabab.rubidium.domain.tools.ToolHue
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.flow.flowOf

private const val MAX_CONTINUE_CARDS = 6
private val CONTINUE_CARD_WIDTH = 228.dp

private data class ContinueCardUi(
    val id: String,
    val toolId: String?,
    val route: String,
    val title: String,
    val continuationLine: String,
    val icon: ImageVector,
    val shape: RubidiumShape,
    val hue: ToolHue,
    val progress: Float? = null,
    val isResumable: Boolean = false
)

@Composable
fun ContinueSection(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    usageStore: HomeUsageStore? = null,
    testRepository: TestRepository? = null,
    usedCheckRepository: UsedCheckRepository? = null,
    resumeRepository: ResumeRepository? = null
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }

    val store = usageStore ?: remember(appContext) { HomeUsageStore.get(appContext) }
    val testsRepo = testRepository ?: remember(appContext) { DataStoreTestRepository(appContext) }
    val usedRepo = usedCheckRepository ?: remember(appContext) { DataStoreUsedCheckRepository(appContext) }
    // W9.5 — null means no resume source (previews): the custom-resume
    // card is simply absent. The old FakeResumeRepository always
    // emitted null and is deleted.
    val resumeEntry by (resumeRepository?.observeResume() ?: flowOf(null))
        .collectAsStateWithLifecycle(
            initialValue = null,
            minActiveState = Lifecycle.State.STARTED
        )

    LaunchedEffect(store) {
        ToolRegistry.attachUsageStore(store)
    }

    val usageSnapshot by store.usageSnapshot.collectAsStateWithLifecycle(
        initialValue = HomeUsageSnapshot(),
        minActiveState = Lifecycle.State.STARTED
    )

    val emptySuiteFallback = remember {
        HardwareTestSuiteState(items = emptyList())
    }
    val suiteState by testsRepo.observeSuiteState().collectAsStateWithLifecycle(
        initialValue = emptySuiteFallback,
        minActiveState = Lifecycle.State.STARTED
    )

    val usedCheckSummary by usedRepo.observeResumeSummary().collectAsStateWithLifecycle(
        initialValue = null,
        minActiveState = Lifecycle.State.STARTED
    )

    val cards = remember(usageSnapshot, suiteState, usedCheckSummary, resumeEntry) {
        buildContinueCards(
            usageSnapshot = usageSnapshot,
            suiteState = suiteState,
            usedCheckSummary = usedCheckSummary,
            resumeEntry = resumeEntry
        )
    }

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("continue_section")
    ) {
        SectionHeader(
            title = "Continue",
            actionLabel = if (cards.isNotEmpty()) "${cards.size} recent" else null,
            actionColor = colors.signal,
            modifier = Modifier.padding(horizontal = spacing.pagePadding)
        )

        Spacer(Modifier.height(spacing.sm))

        if (cards.isEmpty()) {
            EmptyState(
                title = "Nothing to continue yet",
                subtitle = "Paused checkups, saved reports, and recently opened tools appear here.",
                accentColor = colors.appsHue,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.pagePadding)
            )
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = spacing.pagePadding),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap)
            ) {
                items(cards, key = { it.id }) { card ->
                    ContinueCard(
                        card = card,
                        onClick = {
                            // W9.5 — no recordOpen here:
                            // RubidiumApp.navigateTool is the single
                            // central recording point.
                            onNavigateTool(card.route)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(
    card: ContinueCardUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val resolvedHue = card.hue.resolveColor()

    Panel(
        modifier = modifier.width(CONTINUE_CARD_WIDTH),
        contentPadding = spacing.md,
        onClick = onClick,
        testTag = "continue_card_${card.id}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ShapeTile(
                icon = card.icon,
                shape = card.shape,
                hue = resolvedHue,
                contentDescription = card.title,
                size = sizes.shapeTileSmall
            )
            Icon(
                imageVector = if (card.isResumable) {
                    Icons.Rounded.PlayArrow
                } else {
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight
                },
                contentDescription = card.continuationLine,
                tint = if (card.isResumable) resolvedHue else colors.muted
            )
        }

        Spacer(Modifier.height(spacing.sm))

        Text(
            text = card.title,
            style = typography.panelTitle,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(spacing.xs))

        Text(
            text = card.continuationLine,
            style = typography.label,
            color = if (card.isResumable) resolvedHue else colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (card.progress != null) {
            Spacer(Modifier.height(spacing.sm))
            SegBar(
                progress = card.progress,
                hue = resolvedHue
            )
        }
    }
}

private fun buildContinueCards(
    usageSnapshot: HomeUsageSnapshot,
    suiteState: HardwareTestSuiteState,
    usedCheckSummary: UsedCheckResumeSummary?,
    resumeEntry: ResumeEntry?
): List<ContinueCardUi> {
    val result = mutableListOf<ContinueCardUi>()
    val seenRoutes = HashSet<String>()

    fun addUnique(card: ContinueCardUi) {
        if (result.size >= MAX_CONTINUE_CARDS) return
        if (seenRoutes.add(card.route)) {
            result += card
        }
    }

    if (usedCheckSummary != null) {
        val total = usedCheckSummary.totalSteps.coerceAtLeast(1)
        val fraction = if (usedCheckSummary.atVerdict) {
            1f
        } else {
            (usedCheckSummary.completedSteps.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
        addUnique(
            ContinueCardUi(
                id = "resume_used_check",
                toolId = "used_check",
                route = "used-check-resume",
                title = "Used phone check",
                continuationLine = usedCheckSummary.bannerTitle,
                icon = Icons.Rounded.Verified,
                shape = RubidiumShape.BURST,
                hue = ToolHue.FLAME,
                progress = fraction,
                isResumable = true
            )
        )
    }

    val totalTests = suiteState.totalCount.takeIf { it > 0 } ?: HardwareTestCatalog.definitions.size
    val testedCount = suiteState.testedCount
    if (testedCount in 1 until totalTests) {
        addUnique(
            ContinueCardUi(
                id = "resume_hardware_checkup",
                toolId = "tests",
                route = "tests",
                title = "Full phone checkup",
                continuationLine = "Resume checkup · $testedCount of $totalTests",
                icon = Icons.Rounded.FactCheck,
                shape = RubidiumShape.BURST,
                hue = ToolHue.FLAME,
                progress = (testedCount.toFloat() / totalTests.toFloat()).coerceIn(0f, 1f),
                isResumable = true
            )
        )
    }

    if (resumeEntry != null) {
        val matched = ToolRegistry.byId(resumeEntry.route)
        addUnique(
            ContinueCardUi(
                id = "resume_custom_${resumeEntry.id}",
                toolId = matched?.id,
                route = resumeEntry.route,
                title = resumeEntry.title,
                continuationLine = resumeEntry.subtitle,
                icon = matched?.icon ?: Icons.Rounded.FactCheck,
                shape = matched?.shape ?: RubidiumShape.GEM,
                hue = matched?.hue ?: ToolHue.COBALT,
                isResumable = true
            )
        )
    }

    val latestHistory = suiteState.history.firstOrNull()
    if (latestHistory != null || (totalTests > 0 && testedCount >= totalTests)) {
        addUnique(
            ContinueCardUi(
                id = "view_last_report",
                toolId = "report",
                route = "report",
                title = "Diagnostic report",
                continuationLine = "View last report",
                icon = Icons.Rounded.Description,
                shape = RubidiumShape.PENTAGON,
                hue = ToolHue.FLAME,
                isResumable = false
            )
        )
    }

    for (recentId in usageSnapshot.orderedRecents) {
        if (result.size >= MAX_CONTINUE_CARDS) break
        val entry = ToolRegistry.byId(recentId) ?: continue
        addUnique(
            ContinueCardUi(
                id = "recent_${entry.id}",
                toolId = entry.id,
                route = entry.id,
                title = entry.name,
                continuationLine = "Open ${entry.name}",
                icon = entry.icon,
                shape = entry.shape,
                hue = entry.hue,
                isResumable = false
            )
        )
    }

    return result.take(MAX_CONTINUE_CARDS)
}
