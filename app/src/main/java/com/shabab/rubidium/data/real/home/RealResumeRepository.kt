package com.shabab.rubidium.data.real.home

import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.ResumeEntry
import com.shabab.rubidium.data.ResumeRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.domain.tools.ToolRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * W9.5 — real Continue resume entry.
 *
 * Replaces the old `FakeResumeRepository` (which always emitted null):
 * the single most recently touched resumable item wins, from real
 * DataStore-backed sources only:
 *
 * - unfinished Used-phone check progress ([UsedCheckRepository] resume
 *   summary + its `updatedAtMillis`),
 * - unfinished hardware-checkup Wizard progress ([TestRepository]
 *   suite state: tested 1..total-1, timestamped by the newest test
 *   result),
 * - the last diagnostic report (latest suite history run),
 * - the last opened tool ([HomeUsageStore] recents).
 *
 * Cards expire after 14 days of no touch ([RESUME_EXPIRY_MS]). The
 * Continue section already builds the same four cards from the same
 * sources and dedupes by route, so this entry mainly feeds the
 * Continue block's header row (shown when no used-check is active)
 * and the Tools tab's Continue-first ordering — it never creates a
 * duplicate card.
 */
class RealResumeRepository(
    private val testRepository: TestRepository,
    private val usedCheckRepository: UsedCheckRepository,
    private val homeUsageStore: HomeUsageStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ResumeRepository {

    override fun observeResume(): Flow<ResumeEntry?> = combine(
        testRepository.observeSuiteState(),
        usedCheckRepository.observeResumeSummary(),
        usedCheckRepository.state,
        homeUsageStore.usageSnapshot
    ) { suite, usedSummary, usedState, usage ->
        val lastOpenedId = usage.orderedRecents.firstOrNull()
        selectResumeEntry(
            testedCount = suite.testedCount,
            totalCount = suite.totalCount,
            lastTestAtMillis = suite.items.mapNotNull { it.lastRunTimestamp }.maxOrNull(),
            lastReportAtMillis = suite.history.firstOrNull()?.timestamp,
            usedCheckSubtitle = usedSummary?.bannerTitle,
            usedCheckUpdatedAtMillis = usedState.updatedAtMillis,
            lastOpenedToolId = lastOpenedId,
            lastOpenedToolName = lastOpenedId?.let { ToolRegistry.byId(it)?.name },
            lastOpenedToolAtMillis = lastOpenedId?.let { usage.records[it]?.lastOpenedAtMillis },
            nowMillis = clock()
        )
    }
}
