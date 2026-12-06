package com.shabab.rubidium.data.real.usage

import com.shabab.rubidium.data.model.DataUsagePeriod
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * W9.4 — pure data-usage maths (no Android APIs; unit-tested).
 *
 * Every date calculation is a calendar calculation in the device zone
 * ([ZoneId.systemDefault] by default): a day is a calendar day, not
 * 24 h, so a DST spring-forward / fall-back day still starts and ends
 * at local midnight and the per-day chart never drifts a bucket.
 *
 * Units: the app's MB is 1024-based throughout (W7.3's
 * [NetworkAggregation] divides by 1024×1024 and the screen's
 * formatters divide by 1024), so [bytesToMb] does the same. The
 * prompt's "1000-based like carriers" was not followed here: mixing
 * 1000-based device totals with the 1024-based per-app ranking (W7.3)
 * would make the screen's own totals disagree with its app list
 * (see docs/blockers.md, W9.4).
 */
object DataUsageMath {

    /** Bytes in one app MB (1024-based, matches W7.3). */
    const val BYTES_PER_MB: Float = 1024f * 1024f

    /** Bytes in one GB, as a Double (a 2000 GB limit overflows Float maths). */
    const val BYTES_PER_GB: Double = 1024.0 * 1024.0 * 1024.0

    fun bytesToMb(bytes: Long): Float =
        bytes.coerceAtLeast(0L).toFloat() / BYTES_PER_MB

    /** GB (as the plan stores it) → bytes. */
    fun gbToBytes(limitGb: Float): Long =
        (limitGb.toDouble().coerceAtLeast(0.0) * BYTES_PER_GB).toLong()

    /**
     * The billing-cycle start for [today]: the most recent date whose
     * day-of-month is min([cycleDay], that month's length). A cycle day
     * past the end of a short month clamps to the month's last day
     * (31 → 28 in February, 30 in April), never forward into the next
     * month.
     */
    fun cycleStartDate(today: LocalDate, cycleDay: Int): LocalDate {
        val d = cycleDay.coerceIn(1, 31)
        val thisMonthDay = min(d, today.lengthOfMonth())
        return if (today.dayOfMonth >= thisMonthDay) {
            today.withDayOfMonth(thisMonthDay)
        } else {
            val prev = today.minusMonths(1)
            prev.withDayOfMonth(min(d, prev.lengthOfMonth()))
        }
    }

    /**
     * The cycle start after [cycleStart], recomputed from [cycleDay]
     * each time (not by adding a month to a clamped date — Jan 31 + 1
     * month is Feb 28, but the next start after Feb 28 must be Mar 31,
     * not Mar 28).
     */
    fun nextCycleStartDate(cycleStart: LocalDate, cycleDay: Int): LocalDate {
        val d = cycleDay.coerceIn(1, 31)
        val next = cycleStart.plusMonths(1)
        return next.withDayOfMonth(min(d, next.lengthOfMonth()))
    }

    /** Whole days from [today] until the next cycle start (0 on the last day). */
    fun cycleDaysRemaining(today: LocalDate, cycleDay: Int): Int {
        val start = cycleStartDate(today, cycleDay)
        val next = nextCycleStartDate(start, cycleDay)
        return ChronoUnit.DAYS.between(today, next).toInt().coerceAtLeast(0)
    }

    /** Days elapsed in the current cycle, today included (1 on the start day). */
    fun cycleDaysElapsed(today: LocalDate, cycleDay: Int): Int =
        ChronoUnit.DAYS.between(cycleStartDate(today, cycleDay), today).toInt() + 1

    /** Whole percent of [limitBytes] used; 0 when the limit is not positive. */
    fun usedPercent(usedBytes: Long, limitBytes: Long): Int {
        if (limitBytes <= 0L) return 0
        return ((usedBytes.toDouble() * 100.0 / limitBytes.toDouble()).roundToInt())
            .coerceAtLeast(0)
    }

    /**
     * Daily budget in MB: the remaining allowance spread over the days
     * left in the cycle. Over the limit → 0 (a negative budget is
     * meaningless); [daysLeft] is clamped to at least 1 so the last day
     * of the cycle still shows the whole remainder.
     */
    fun dailyBudgetMb(limitBytes: Long, usedBytes: Long, daysLeft: Int): Float {
        val remainingBytes = (limitBytes - usedBytes).coerceAtLeast(0L)
        return bytesToMb(remainingBytes) / maxOf(1, daysLeft).toFloat()
    }

    /** Start of [period] as epoch ms (local midnight in [zone]). */
    fun periodStartMs(
        period: DataUsagePeriod,
        nowMs: Long,
        cycleDay: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val startDate = when (period) {
            DataUsagePeriod.TODAY -> today
            DataUsagePeriod.DAYS_7 -> today.minusDays(6)
            DataUsagePeriod.MONTH -> today.withDayOfMonth(1)
            DataUsagePeriod.CYCLE -> cycleStartDate(today, cycleDay)
        }
        return startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /** One per-day window in [period]: (day start ms, day end ms, chart label). */
    data class DayWindow(val startMs: Long, val endMs: Long, val label: String)

    /**
     * Day windows for [period], oldest first, today last. At most 31
     * windows (a cycle / month never spans more); the list is capped
     * defensively so a bad [cycleDay] can never cause a 31+ query
     * burst. Labels are weekday shorts ("Mon") for ranges of ≤ 7 days
     * and day-of-month numbers ("12") for longer ranges.
     */
    fun dayWindowsForPeriod(
        period: DataUsagePeriod,
        nowMs: Long,
        cycleDay: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<DayWindow> {
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val startDate = when (period) {
            DataUsagePeriod.TODAY -> today
            DataUsagePeriod.DAYS_7 -> today.minusDays(6)
            DataUsagePeriod.MONTH -> today.withDayOfMonth(1)
            DataUsagePeriod.CYCLE -> cycleStartDate(today, cycleDay)
        }
        val dayCount = ChronoUnit.DAYS.between(startDate, today).toInt() + 1
        val useWeekdayLabels = dayCount <= 7
        val dates = (0 until dayCount).map { startDate.plusDays(it.toLong()) }.takeLast(31)
        return dates.map { date ->
            val startMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val label = when {
                period == DataUsagePeriod.TODAY -> "Today"
                useWeekdayLabels -> UsageWindows.dayLabel(startMs, zone)
                else -> date.dayOfMonth.toString()
            }
            DayWindow(startMs, endMs, label)
        }
    }
}

/**
 * W9.4 — pure once-per-cycle alert decision.
 *
 * The durable part is the cycle key (the cycle start date, ISO): an
 * alert fires only when its stored key differs from the current
 * cycle's key, so changing the cycle day or entering a new cycle
 * re-arms both thresholds, while changing the limit mid-cycle never
 * re-fires an alert that already went out this cycle.
 */
data class DataUsageAlertInput(
    val usedPercent: Int,
    val alert80Enabled: Boolean,
    val alert100Enabled: Boolean,
    /** Stored key for the 80% alert (null = never fired). */
    val notifiedCycleKey80: String?,
    /** Stored key for the 100% alert (null = never fired). */
    val notifiedCycleKey100: String?,
    /** Current cycle's key ([DataUsageAlertEvaluator.cycleKey]). */
    val cycleKey: String
)

data class DataUsageAlertDecision(val fire80: Boolean, val fire100: Boolean)

object DataUsageAlertEvaluator {

    /** Cycle key: the cycle start date, ISO (`yyyy-MM-dd`). */
    fun cycleKey(cycleStart: LocalDate): String = cycleStart.toString()

    fun evaluate(input: DataUsageAlertInput): DataUsageAlertDecision {
        val fire80 = input.alert80Enabled &&
            input.usedPercent >= 80 &&
            input.notifiedCycleKey80 != input.cycleKey
        val fire100 = input.alert100Enabled &&
            input.usedPercent >= 100 &&
            input.notifiedCycleKey100 != input.cycleKey
        return DataUsageAlertDecision(fire80, fire100)
    }
}
