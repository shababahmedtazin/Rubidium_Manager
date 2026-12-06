package com.shabab.rubidium

import com.shabab.rubidium.data.local.BatteryIntervalEntity
import com.shabab.rubidium.data.real.battery.history.formatSessionDuration
import com.shabab.rubidium.data.real.battery.history.screenOnSharePercent
import com.shabab.rubidium.data.real.battery.history.whenLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * W9.3 — history display-math tests (durations, day labels, screen-on
 * share). Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w93/run-w93-tests.sh.
 */
class BatteryHistoryMathTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun `duration formats minutes and hours`() {
        assertEquals("47m", formatSessionDuration(47 * 60 * 1000L))
        assertEquals("1h 05m", formatSessionDuration(65 * 60 * 1000L))
        assertEquals("1h 18m", formatSessionDuration(78 * 60 * 1000L))
        assertEquals("12h 00m", formatSessionDuration(12 * 60 * 60 * 1000L))
        assertEquals("0m", formatSessionDuration(0L))
        assertEquals("0m", formatSessionDuration(-1_000L))
    }

    private fun at(day: Int, hour: Int, minute: Int): Long =
        Instant.parse("2026-12-%02dT%02d:%02d:00Z".format(Locale.US, day, hour, minute)).toEpochMilli()

    private fun atDate(date: String, hour: Int, minute: Int): Long =
        Instant.parse("${date}T%02d:%02d:00Z".format(Locale.US, hour, minute)).toEpochMilli()

    @Test
    fun `when label says Today for the same day`() {
        assertEquals(
            "Today · 07:15 → 08:30",
            whenLabel(at(6, 7, 15), at(6, 8, 30), false, at(6, 10, 0), utc)
        )
    }

    @Test
    fun `when label says Now for an open session`() {
        assertEquals(
            "Today · 07:15 → Now",
            whenLabel(at(6, 7, 15), at(6, 10, 0), true, at(6, 10, 0), utc)
        )
    }

    @Test
    fun `when label says Yesterday and N days ago`() {
        assertEquals(
            "Yesterday · 10:20 → 23:40",
            whenLabel(at(5, 10, 20), at(5, 23, 40), false, at(6, 10, 0), utc)
        )
        assertEquals(
            "3 days ago · 09:00 → 10:00",
            whenLabel(at(3, 9, 0), at(3, 10, 0), false, at(6, 10, 0), utc)
        )
    }

    @Test
    fun `when label falls back to a date after a week`() {
        assertEquals(
            "Nov 26 · 09:00 → 10:00",
            whenLabel(atDate("2026-11-26", 9, 0), atDate("2026-11-26", 10, 0), false, at(6, 10, 0), utc)
        )
    }

    private fun interval(startMin: Long, endMin: Long, kind: String) = BatteryIntervalEntity(
        startTs = startMin * 60_000L,
        endTs = endMin * 60_000L,
        kind = kind,
        plugged = false,
        startLevelFrac = 1f,
        endLevelFrac = 0.9f,
        dElapsedMs = (endMin - startMin) * 60_000L,
        dUptimeMs = (endMin - startMin) * 60_000L,
        levelFromCounter = true
    )

    @Test
    fun `screen-on share is the on-time fraction`() {
        val intervals = listOf(
            interval(0, 60, "SCREEN_ON"),
            interval(60, 100, "SCREEN_OFF")
        )
        assertEquals(60.0f, screenOnSharePercent(intervals, 0L, 100 * 60_000L))
    }

    @Test
    fun `screen-on share clips intervals to the window`() {
        val intervals = listOf(interval(0, 120, "SCREEN_ON"))
        // Window covers only the second half: all of it is screen-on.
        assertEquals(100.0f, screenOnSharePercent(intervals, 60 * 60_000L, 120 * 60_000L))
        // Window covers the first half only: still all screen-on.
        assertEquals(100.0f, screenOnSharePercent(intervals, 0L, 60 * 60_000L))
    }

    @Test
    fun `screen-on share is null with no coverage`() {
        assertNull(screenOnSharePercent(emptyList(), 0L, 60_000L))
        val intervals = listOf(interval(0, 60, "SCREEN_ON"))
        assertNull(screenOnSharePercent(intervals, 120 * 60_000L, 180 * 60_000L))
    }
}
