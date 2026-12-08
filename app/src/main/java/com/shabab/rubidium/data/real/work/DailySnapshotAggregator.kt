package com.shabab.rubidium.data.real.work

import com.shabab.rubidium.data.local.BatteryDailyEntity
import com.shabab.rubidium.data.local.BatteryIntervalEntity
import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.BatterySessionEntity
import java.time.Instant
import java.time.ZoneId

/**
 * W9.6 — the pure daily-snapshot aggregator.
 *
 * Turns one local day's W9.1 Room data (samples, completed charge
 * sessions, closed intervals) into the [BatteryDailyEntity] the worker
 * upserts. Pure: no Context, no Room, no clock — the worker supplies
 * the day window and the rows, so every field is unit-testable with
 * synthetic fixtures.
 *
 * Honesty rules:
 * - A day with no samples produces NO row (null) — never an invented
 *   0% → 0% day. The worker then falls back to today, and skips
 *   entirely when neither day has data.
 * - Screen on/off come from closed intervals only, clipped to the day
 *   window by wall timestamps. The still-open interval is excluded
 *   (same rule as W9.5's idle drain).
 * - `cyclesAdded` is null unless the phone reports a cycle count AND a
 *   previous day's anchor exists AND the count did not go backwards
 *   (a gauge reset/replacement must never report negative cycles).
 * - `estCapacityUah` is passed through from the W9.3 session-median
 *   estimator; null until ≥ 2 valid charge sessions.
 */
object DailySnapshotAggregator {

    /** [dayStartMs, dayEndMs) for the local day containing [nowMs]. */
    fun dayWindowMs(nowMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val date = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return start to end
    }

    /** [dayStartMs, dayEndMs) for the local day before the one containing [nowMs]. */
    fun yesterdayWindowMs(nowMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val today = dayWindowMs(nowMs, zoneId)
        val dayMs = today.second - today.first
        return (today.first - dayMs) to today.first
    }

    /**
     * Which day the worker snapshots: the last completed local day
     * (yesterday) when it has samples, else today when it has samples,
     * else null (nothing to write — the worker logs and skips). A
     * completed day is always preferred: a run at 03:00 must finalise
     * yesterday, not write a 3-hour partial today as the day's row.
     */
    fun chooseSnapshotWindow(
        nowMs: Long,
        yesterdayHasSamples: Boolean,
        todayHasSamples: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long>? = when {
        yesterdayHasSamples -> yesterdayWindowMs(nowMs, zoneId)
        todayHasSamples -> dayWindowMs(nowMs, zoneId)
        else -> null
    }

    /**
     * Builds the row for [dayStartMs, dayEndMs), or null when [samples]
     * is empty. [chargeSessions] must already be the completed CHARGE
     * sessions overlapping the day; [intervals] the closed intervals
     * overlapping it (both may extend past the window — they are clipped
     * here). [cycleCountNow] is the live `EXTRA_CYCLE_COUNT` read (null
     * when the phone does not report it); [prevCycleCount] is the
     * previous row's absolute anchor (null on the first row).
     */
    fun build(
        dayStartMs: Long,
        dayEndMs: Long,
        samples: List<BatterySampleEntity>,
        chargeSessions: List<BatterySessionEntity>,
        intervals: List<BatteryIntervalEntity>,
        cycleCountNow: Int?,
        prevCycleCount: Int?,
        estCapacityUah: Long?
    ): BatteryDailyEntity? {
        if (samples.isEmpty()) return null
        val ordered = samples.sortedBy { it.timestampEpochMs }
        val temps = ordered.mapNotNull { it.tempC }
        var screenOnMs = 0L
        var screenOffMs = 0L
        for (interval in intervals) {
            val overlap = minOf(interval.endTs, dayEndMs) -
                maxOf(interval.startTs, dayStartMs)
            if (overlap <= 0L) continue
            if (interval.kind == "SCREEN_ON") screenOnMs += overlap else screenOffMs += overlap
        }
        val cyclesAdded =
            if (cycleCountNow != null && prevCycleCount != null &&
                cycleCountNow >= prevCycleCount
            ) {
                (cycleCountNow - prevCycleCount).toFloat()
            } else {
                null
            }
        return BatteryDailyEntity(
            dayStartMs = dayStartMs,
            startLevelPct = ordered.first().levelPercent.coerceIn(0, 100),
            endLevelPct = ordered.last().levelPercent.coerceIn(0, 100),
            chargeSessions = chargeSessions.size,
            cyclesAdded = cyclesAdded,
            minTempC = temps.minOrNull(),
            maxTempC = temps.maxOrNull(),
            estCapacityUah = estCapacityUah,
            screenOnMs = screenOnMs,
            screenOffMs = screenOffMs,
            cycleCountAtSnapshot = cycleCountNow
        )
    }

    /**
     * The 30-day capacity trend (mAh, oldest first) for the log screen's
     * chart: one value per row that has an estimate, newest 30 rows.
     * Days without an estimate are omitted — the caller labels the axis
     * from the rows, never from a padded guess.
     */
    fun trendMah(rows: List<BatteryDailyEntity>, days: Int = 30): List<Float> =
        rows.sortedBy { it.dayStartMs }
            .takeLast(days)
            .mapNotNull { it.estCapacityUah?.let { uah -> uah / 1000f } }
}
