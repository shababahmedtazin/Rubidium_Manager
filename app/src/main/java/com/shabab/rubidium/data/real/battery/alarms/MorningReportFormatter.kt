package com.shabab.rubidium.data.real.battery.alarms

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * W9.3 — pure morning-report text + scheduling math.
 *
 * The worker ([MorningReportWorker]) and the alarms screen's preview
 * use the SAME formatter, so the preview can never drift from the
 * notification the phone actually posts.
 *
 * Report text (prompt example, with real numbers):
 * "Overnight: −4% in 7h 10m · idle 0.6 %/h · screen came on 3 times"
 * The screen-on count is the number of SCREEN_ON intervals in the
 * overnight window (22:00 → report time). When the window holds less
 * than 3 hours of interval data the report is skipped, and the preview
 * says so instead of inventing numbers.
 */
data class OvernightReportData(
    /** Percentage points lost over the longest night interval (≥ 0). */
    val dropPercent: Float,
    val durationMs: Long,
    /** drop ÷ duration, %/h. */
    val idleDrainPerHour: Float,
    /** SCREEN_ON intervals in the overnight window. */
    val screenOnCount: Int,
    /** False when the window holds < 3 h of interval data: skip. */
    val hasEnoughData: Boolean
)

object MorningReportFormatter {

    /** Minimum interval coverage in the overnight window (prompt rule). */
    const val MIN_DATA_MS = 3 * 60 * 60 * 1000L

    /** Overnight window starts at this local hour (prompt rule). */
    const val NIGHT_START_HOUR = 22

    /** The report text, or the not-enough-data note when skipping. */
    fun format(data: OvernightReportData): String {
        if (!data.hasEnoughData) {
            return "Not enough overnight data yet — the morning report " +
                "needs at least 3 hours of battery history."
        }
        val drop = data.dropPercent.toInt().coerceAtLeast(0)
        val duration = formatDuration(data.durationMs)
        val idle = String.format(Locale.US, "%.1f", data.idleDrainPerHour)
        val times = when (data.screenOnCount) {
            1 -> "screen came on 1 time"
            else -> "screen came on ${data.screenOnCount} times"
        }
        return "Overnight: −$drop% in $duration · idle $idle %/h · $times"
    }

    /** "7h 10m", "47m", "1h 5m" — hours omitted when zero. */
    fun formatDuration(durationMs: Long): String {
        val totalMinutes = (durationMs.coerceAtLeast(0L) / 60_000L).toInt()
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
    }

    /**
     * Milliseconds from [nowMs] until the next HH:mm in [zoneId].
     * Always in (0, 24 h]: exactly on the time means tomorrow, never 0.
     * Used as the PeriodicWorkRequest's initial delay.
     */
    fun nextDelayMs(
        nowMs: Long,
        hour: Int,
        minute: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        var target = now.toLocalDate().atTime(
            hour.coerceIn(0, 23),
            minute.coerceIn(0, 59)
        ).atZone(zoneId)
        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }
        val targetMs = target.toInstant().toEpochMilli()
        return (targetMs - nowMs).coerceIn(1L, 24 * 60 * 60 * 1000L)
    }

    /**
     * The overnight window for a report delivered at [hour]:[minute]:
     * (most recent 22:00 before the window end, window end). The end is
     * today's report time when it has passed, otherwise now (a preview
     * before the report time covers last night up to now, never the
     * future). Start is the 22:00 before that end, so a 23:00 report
     * covers 22:00–23:00 the same evening.
     */
    fun overnightWindow(
        nowMs: Long,
        hour: Int,
        minute: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        val reportToday = now.toLocalDate().atTime(
            hour.coerceIn(0, 23),
            minute.coerceIn(0, 59)
        )
        val endDateTime = if (!reportToday.isAfter(now.toLocalDateTime())) {
            reportToday
        } else {
            now.toLocalDateTime()
        }
        var startDateTime = endDateTime.toLocalDate().atTime(NIGHT_START_HOUR, 0)
        if (!startDateTime.isBefore(endDateTime)) {
            startDateTime = startDateTime.minusDays(1)
        }
        return Pair(
            startDateTime.atZone(zoneId).toInstant().toEpochMilli(),
            endDateTime.atZone(zoneId).toInstant().toEpochMilli()
        )
    }
}
