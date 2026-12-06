package com.shabab.rubidium

import com.shabab.rubidium.data.real.battery.alarms.MorningReportFormatter
import com.shabab.rubidium.data.real.battery.alarms.OvernightReportData
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * W9.3 — MorningReportFormatter tests (text, duration, schedule delay,
 * overnight window). Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w93/run-w93-tests.sh.
 */
class MorningReportFormatterTest {

    private val utc = ZoneId.of("UTC")

    private fun data(
        drop: Float = 4f,
        durationMs: Long = (7 * 60 + 10) * 60 * 1000L,
        idle: Float = 0.6f,
        screenOn: Int = 3,
        enough: Boolean = true
    ) = OvernightReportData(
        dropPercent = drop,
        durationMs = durationMs,
        idleDrainPerHour = idle,
        screenOnCount = screenOn,
        hasEnoughData = enough
    )

    @Test
    fun `formats the prompt example exactly`() {
        assertEquals(
            "Overnight: −4% in 7h 10m · idle 0.6 %/h · screen came on 3 times",
            MorningReportFormatter.format(data())
        )
    }

    @Test
    fun `singular screen-on reads 1 time`() {
        assertEquals(
            "Overnight: −2% in 5h 0m · idle 0.4 %/h · screen came on 1 time",
            MorningReportFormatter.format(data(drop = 2f, durationMs = 5 * 60 * 60 * 1000L, idle = 0.4f, screenOn = 1))
        )
    }

    @Test
    fun `zero screen-ons reads 0 times`() {
        assertEquals(
            "Overnight: −1% in 6h 30m · idle 0.2 %/h · screen came on 0 times",
            MorningReportFormatter.format(data(drop = 1f, durationMs = (6 * 60 + 30) * 60 * 1000L, idle = 0.2f, screenOn = 0))
        )
    }

    @Test
    fun `not enough data says so instead of inventing numbers`() {
        val text = MorningReportFormatter.format(data(enough = false))
        assertEquals(
            "Not enough overnight data yet — the morning report needs at least 3 hours of battery history.",
            text
        )
    }

    @Test
    fun `duration formats hours and minutes`() {
        assertEquals("47m", MorningReportFormatter.formatDuration(47 * 60 * 1000L))
        assertEquals("1h 5m", MorningReportFormatter.formatDuration(65 * 60 * 1000L))
        assertEquals("7h 10m", MorningReportFormatter.formatDuration((7 * 60 + 10) * 60 * 1000L))
        assertEquals("0m", MorningReportFormatter.formatDuration(0L))
        assertEquals("0m", MorningReportFormatter.formatDuration(-5_000L))
    }

    // -- schedule delay -----------------------------------------------------

    private fun at(hour: Int, minute: Int): Long =
        Instant.parse("2026-12-06T%02d:%02d:00Z".format(Locale.US, hour, minute)).toEpochMilli()

    @Test
    fun `next delay is later the same morning`() {
        assertEquals(
            60 * 60 * 1000L,
            MorningReportFormatter.nextDelayMs(at(6, 0), 7, 0, utc)
        )
    }

    @Test
    fun `next delay is 30 minutes for a 06-30 now and 07-00 report`() {
        assertEquals(
            30 * 60 * 1000L,
            MorningReportFormatter.nextDelayMs(at(6, 30), 7, 0, utc)
        )
    }

    @Test
    fun `next delay rolls to tomorrow after the report time`() {
        assertEquals(
            23 * 60 * 60 * 1000L,
            MorningReportFormatter.nextDelayMs(at(8, 0), 7, 0, utc)
        )
    }

    @Test
    fun `next delay is a full day when exactly on the report time`() {
        assertEquals(
            24 * 60 * 60 * 1000L,
            MorningReportFormatter.nextDelayMs(at(7, 0), 7, 0, utc)
        )
    }

    @Test
    fun `next delay honours minutes`() {
        assertEquals(
            2 * 60 * 1000L,
            MorningReportFormatter.nextDelayMs(at(6, 58), 7, 0, utc)
        )
    }

    // -- overnight window ---------------------------------------------------

    @Test
    fun `window is last night 22-00 to now for a morning preview`() {
        val (start, end) = MorningReportFormatter.overnightWindow(at(6, 0), 7, 0, utc)
        assertEquals(Instant.parse("2026-12-05T22:00:00Z").toEpochMilli(), start)
        assertEquals(at(6, 0), end)
    }

    @Test
    fun `window ends at the report time once it has passed`() {
        val (start, end) = MorningReportFormatter.overnightWindow(at(8, 0), 7, 0, utc)
        assertEquals(Instant.parse("2026-12-05T22:00:00Z").toEpochMilli(), start)
        assertEquals(at(7, 0), end)
    }

    @Test
    fun `late report window starts the same evening at 22-00`() {
        val (start, end) = MorningReportFormatter.overnightWindow(at(23, 30), 23, 0, utc)
        assertEquals(Instant.parse("2026-12-06T22:00:00Z").toEpochMilli(), start)
        assertEquals(at(23, 0), end)
    }
}
