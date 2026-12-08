package com.shabab.rubidium

import com.shabab.rubidium.data.real.home.selectResumeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * W9.5 — Continue resume selection: newest touched candidate wins,
 * cards expire after 14 days. Run on the PC via Gradle, or on this VM
 * via ~/workspace/rb-w9-check/w95/run-w95-tests.sh.
 */
class ResumeSelectionTest {

    private val now = 1_760_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    // The used-check arrives as its banner subtitle (see
    // ResumeSelection): "Resume used check · 4 of 9" in progress,
    // "View buying verdict" once the verdict is ready.
    private fun usedSummary(atVerdict: Boolean = false): String =
        if (atVerdict) "View buying verdict" else "Resume used check · 4 of 9"

    @Test
    fun `nothing resumable yields null`() {
        assertNull(
            selectResumeEntry(
                testedCount = 0, totalCount = 40, lastTestAtMillis = null,
                lastReportAtMillis = null, usedCheckSubtitle = null,
                usedCheckUpdatedAtMillis = 0L, lastOpenedToolId = null,
                lastOpenedToolName = null, lastOpenedToolAtMillis = null,
                nowMillis = now
            )
        )
    }

    @Test
    fun `partial checkup resumes with n of m`() {
        val entry = selectResumeEntry(
            testedCount = 5, totalCount = 40, lastTestAtMillis = now - day,
            lastReportAtMillis = null, usedCheckSubtitle = null,
            usedCheckUpdatedAtMillis = 0L, lastOpenedToolId = null,
            lastOpenedToolName = null, lastOpenedToolAtMillis = null,
            nowMillis = now
        )
        assertEquals("resume_hardware_checkup", entry?.id)
        assertEquals("Resume checkup · 5 of 40", entry?.subtitle)
        assertEquals("tests", entry?.route)
    }

    @Test
    fun `completed checkup is not a resume candidate, last report is`() {
        val entry = selectResumeEntry(
            testedCount = 40, totalCount = 40, lastTestAtMillis = now - day,
            lastReportAtMillis = now - 2 * day, usedCheckSubtitle = null,
            usedCheckUpdatedAtMillis = 0L, lastOpenedToolId = null,
            lastOpenedToolName = null, lastOpenedToolAtMillis = null,
            nowMillis = now
        )
        assertEquals("view_last_report", entry?.id)
        assertEquals("report", entry?.route)
    }

    @Test
    fun `used check in progress wins over an older checkup`() {
        val entry = selectResumeEntry(
            testedCount = 5, totalCount = 40, lastTestAtMillis = now - 3 * day,
            lastReportAtMillis = null, usedCheckSubtitle = usedSummary(),
            usedCheckUpdatedAtMillis = now - day, lastOpenedToolId = null,
            lastOpenedToolName = null, lastOpenedToolAtMillis = null,
            nowMillis = now
        )
        assertEquals("resume_used_check", entry?.id)
        assertEquals("used-check-resume", entry?.route)
        assertEquals("Resume used check · 4 of 9", entry?.subtitle)
    }

    @Test
    fun `newest touched wins even across kinds`() {
        val entry = selectResumeEntry(
            testedCount = 5, totalCount = 40, lastTestAtMillis = now - 5 * day,
            lastReportAtMillis = null, usedCheckSubtitle = usedSummary(),
            usedCheckUpdatedAtMillis = now - 6 * day,
            lastOpenedToolId = "compass", lastOpenedToolName = "Compass",
            lastOpenedToolAtMillis = now - day,
            nowMillis = now
        )
        assertEquals("recent_compass", entry?.id)
        assertEquals("Compass", entry?.title)
    }

    @Test
    fun `fourteen days is still resumable, fifteen is expired`() {
        val fresh = selectResumeEntry(
            testedCount = 5, totalCount = 40, lastTestAtMillis = now - 14 * day,
            lastReportAtMillis = null, usedCheckSubtitle = null,
            usedCheckUpdatedAtMillis = 0L, lastOpenedToolId = null,
            lastOpenedToolName = null, lastOpenedToolAtMillis = null,
            nowMillis = now
        )
        assertEquals("resume_hardware_checkup", fresh?.id)
        val stale = selectResumeEntry(
            testedCount = 5, totalCount = 40, lastTestAtMillis = now - 14 * day - 1L,
            lastReportAtMillis = null, usedCheckSubtitle = null,
            usedCheckUpdatedAtMillis = 0L, lastOpenedToolId = null,
            lastOpenedToolName = null, lastOpenedToolAtMillis = null,
            nowMillis = now
        )
        assertNull(stale)
    }

    @Test
    fun `stale newest falls through to a fresh older candidate`() {
        val entry = selectResumeEntry(
            testedCount = 5, totalCount = 40, lastTestAtMillis = now - 20 * day,
            lastReportAtMillis = now - 2 * day, usedCheckSubtitle = null,
            usedCheckUpdatedAtMillis = 0L, lastOpenedToolId = null,
            lastOpenedToolName = null, lastOpenedToolAtMillis = null,
            nowMillis = now
        )
        assertEquals("view_last_report", entry?.id)
    }

    @Test
    fun `used check at verdict still offers its verdict`() {
        val entry = selectResumeEntry(
            testedCount = 0, totalCount = 40, lastTestAtMillis = null,
            lastReportAtMillis = null, usedCheckSubtitle = usedSummary(atVerdict = true),
            usedCheckUpdatedAtMillis = now - day, lastOpenedToolId = null,
            lastOpenedToolName = null, lastOpenedToolAtMillis = null,
            nowMillis = now
        )
        assertEquals("resume_used_check", entry?.id)
        assertEquals("View buying verdict", entry?.subtitle)
    }
}
