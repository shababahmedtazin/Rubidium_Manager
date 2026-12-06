package com.shabab.rubidium.data.real.home

import com.shabab.rubidium.data.ResumeEntry

/** W9.5 — a Continue card expires after 14 days without a touch. */
const val RESUME_EXPIRY_MS = 14L * 24L * 60L * 60L * 1000L

/**
 * W9.5 — pure Continue-resume selection (see [RealResumeRepository]
 * for the sources). Kept free of the test-suite model on purpose:
 * `HardwareTestSuiteState` reaches the Compose shape catalog through
 * its test definitions, so the repository extracts plain counts and
 * timestamps and this function stays unit-testable on the JVM.
 *
 * Candidates, newest touched first (ties: used-check, then checkup,
 * then report, then last tool):
 * - unfinished Used-phone check (its banner subtitle + its
 *   `updatedAtMillis`),
 * - unfinished hardware-checkup Wizard (tested 1..total-1,
 *   timestamped by the newest test result),
 * - the last diagnostic report (latest run timestamp),
 * - the last opened tool (recents timestamp).
 *
 * The used-check arrives as its banner subtitle (null = no check in
 * progress) rather than the summary model, so this file stays free of
 * the used-check model graph and unit-testable on the JVM.
 *
 * A candidate older than [RESUME_EXPIRY_MS] (14 days) is dropped;
 * when every candidate is stale the result is null and the Continue
 * section shows its empty state.
 */
fun selectResumeEntry(
    testedCount: Int,
    totalCount: Int,
    lastTestAtMillis: Long?,
    lastReportAtMillis: Long?,
    usedCheckSubtitle: String?,
    usedCheckUpdatedAtMillis: Long,
    lastOpenedToolId: String?,
    lastOpenedToolName: String?,
    lastOpenedToolAtMillis: Long?,
    nowMillis: Long
): ResumeEntry? {
    val candidates = listOfNotNull(
        usedCheckSubtitle?.let { subtitle ->
            Candidate(
                entry = ResumeEntry(
                    id = "resume_used_check",
                    title = "Used phone check",
                    subtitle = subtitle,
                    route = "used-check-resume",
                    updatedAtMillis = usedCheckUpdatedAtMillis
                ),
                updatedAtMillis = usedCheckUpdatedAtMillis,
                priority = 0
            )
        },
        if (testedCount in 1 until totalCount) {
            // Every saved result is timestamped, so a null here cannot
            // happen through the real repository; treat it as just
            // touched so the card shows instead of vanishing on a
            // technicality.
            val touchedAt = lastTestAtMillis ?: nowMillis
            Candidate(
                entry = ResumeEntry(
                    id = "resume_hardware_checkup",
                    title = "Full phone checkup",
                    subtitle = "Resume checkup · $testedCount of $totalCount",
                    route = "tests",
                    updatedAtMillis = touchedAt
                ),
                updatedAtMillis = touchedAt,
                priority = 1
            )
        } else {
            null
        },
        lastReportAtMillis?.let { at ->
            Candidate(
                entry = ResumeEntry(
                    id = "view_last_report",
                    title = "Diagnostic report",
                    subtitle = "View last report",
                    route = "report",
                    updatedAtMillis = at
                ),
                updatedAtMillis = at,
                priority = 2
            )
        },
        lastOpenedToolId?.let { toolId ->
            val toolName = lastOpenedToolName ?: return@let null
            val touchedAt = lastOpenedToolAtMillis ?: return@let null
            Candidate(
                entry = ResumeEntry(
                    id = "recent_$toolId",
                    title = toolName,
                    subtitle = "Open $toolName",
                    route = toolId,
                    updatedAtMillis = touchedAt
                ),
                updatedAtMillis = touchedAt,
                priority = 3
            )
        }
    )
    return candidates
        .filter { nowMillis - it.updatedAtMillis <= RESUME_EXPIRY_MS }
        .sortedWith(
            compareByDescending<Candidate> { it.updatedAtMillis }
                .thenBy { it.priority }
        )
        .firstOrNull()
        ?.entry
}

private data class Candidate(
    val entry: ResumeEntry,
    val updatedAtMillis: Long,
    val priority: Int
)
