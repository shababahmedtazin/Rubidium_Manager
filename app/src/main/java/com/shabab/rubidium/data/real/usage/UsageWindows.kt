package com.shabab.rubidium.data.real.usage

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * W7.3 — day windows aligned to local midnight.
 *
 * Pure java.time: the zone is a parameter (default = device zone) so unit
 * tests can pin "Asia/Dhaka" and assert exact boundaries, including DST
 * behaviour (a day is a calendar day, not 24 h).
 */
object UsageWindows {

    /** Start of the day containing [timeMs] in [zone]. */
    fun dayStart(timeMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(timeMs).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()

    /** Start of today (local midnight) for [nowMs] in [zone]. */
    fun todayStart(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        dayStart(nowMs, zone)

    /**
     * The last [days] day windows ending at [nowMs], oldest first.
     * Each window is (start, end); the last window ends at the start of
     * tomorrow, so "today" is a partial window up to [nowMs].
     */
    fun dayWindows(
        days: Int,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Pair<Long, Long>> {
        require(days >= 1) { "days must be >= 1" }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return (days - 1 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            start to end
        }
    }

    /**
     * Index (0 = oldest) of the day window containing [timeMs] among the
     * last [days] windows ending at [nowMs]; -1 when outside the range.
     */
    fun dayIndex(
        timeMs: Long,
        days: Int,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Int {
        val windows = dayWindows(days, nowMs, zone)
        return windows.indexOfFirst { (start, end) -> timeMs in start until end }
    }

    /** Short day label ("Mon", "Tue") for a window start, in [zone]. */
    fun dayLabel(windowStartMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val day = Instant.ofEpochMilli(windowStartMs).atZone(zone).dayOfWeek
        return day.name.lowercase().replaceFirstChar { it.uppercaseChar() }.take(3)
    }
}
