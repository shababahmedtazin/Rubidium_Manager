package com.shabab.rubidium

import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.real.usage.DataUsageAlertEvaluator
import com.shabab.rubidium.data.real.usage.DataUsageAlertInput
import com.shabab.rubidium.data.real.usage.DataUsageMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * W9.4 — DataUsageMath + alert-once-per-cycle tests.
 * Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w94/run-w94-tests.sh.
 */
class DataUsageMathTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val newYork = ZoneId.of("America/New_York")

    private fun date(y: Int, m: Int, d: Int): LocalDate = LocalDate.of(y, m, d)

    private fun msAt(date: LocalDate, zone: ZoneId): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    // -- cycle start ----------------------------------------------------------

    @Test
    fun `cycle start is this month when today is on or after the billing day`() {
        assertEquals(date(2026, 1, 1), DataUsageMath.cycleStartDate(date(2026, 1, 15), 1))
        assertEquals(date(2026, 1, 15), DataUsageMath.cycleStartDate(date(2026, 1, 15), 15))
        assertEquals(date(2026, 1, 15), DataUsageMath.cycleStartDate(date(2026, 1, 31), 15))
    }

    @Test
    fun `cycle start is last month when today is before the billing day`() {
        assertEquals(date(2025, 12, 15), DataUsageMath.cycleStartDate(date(2026, 1, 14), 15))
        assertEquals(date(2025, 12, 2), DataUsageMath.cycleStartDate(date(2026, 1, 1), 2))
    }

    @Test
    fun `cycle day 31 clamps to the last day of a short month`() {
        // Feb 2026 has 28 days; today Feb 15 is before the clamped day 28.
        assertEquals(date(2026, 1, 31), DataUsageMath.cycleStartDate(date(2026, 2, 15), 31))
        // Feb 28 itself: today is on the clamped day.
        assertEquals(date(2026, 2, 28), DataUsageMath.cycleStartDate(date(2026, 2, 28), 31))
        // Mar 31 with day 31 is Mar 31.
        assertEquals(date(2026, 3, 31), DataUsageMath.cycleStartDate(date(2026, 3, 31), 31))
        // Apr 30 with day 31 clamps to Apr 30.
        assertEquals(date(2026, 4, 30), DataUsageMath.cycleStartDate(date(2026, 4, 30), 31))
    }

    @Test
    fun `cycle day 31 clamps to Feb 29 in a leap year`() {
        assertEquals(date(2028, 2, 29), DataUsageMath.cycleStartDate(date(2028, 2, 29), 31))
        assertEquals(date(2028, 1, 31), DataUsageMath.cycleStartDate(date(2028, 2, 15), 31))
        assertEquals(date(2028, 2, 29), DataUsageMath.cycleStartDate(date(2028, 3, 1), 29))
    }

    @Test
    fun `cycle day 30 in February falls back to January 30`() {
        assertEquals(date(2026, 1, 30), DataUsageMath.cycleStartDate(date(2026, 2, 15), 30))
    }

    // -- next cycle start ------------------------------------------------------

    @Test
    fun `next cycle start recomputes from the billing day each month`() {
        // Jan 31 (day 31) -> Feb 28, then Feb 28 -> Mar 31 (not Mar 28).
        assertEquals(date(2026, 2, 28), DataUsageMath.nextCycleStartDate(date(2026, 1, 31), 31))
        assertEquals(date(2026, 3, 31), DataUsageMath.nextCycleStartDate(date(2026, 2, 28), 31))
        assertEquals(date(2026, 2, 15), DataUsageMath.nextCycleStartDate(date(2026, 1, 15), 15))
        assertEquals(date(2026, 3, 1), DataUsageMath.nextCycleStartDate(date(2026, 2, 1), 1))
    }

    // -- days remaining / elapsed ----------------------------------------------

    @Test
    fun `days remaining counts whole days to the next cycle start`() {
        assertEquals(17, DataUsageMath.cycleDaysRemaining(date(2026, 1, 15), 1))
        assertEquals(31, DataUsageMath.cycleDaysRemaining(date(2026, 1, 15), 15))
        assertEquals(1, DataUsageMath.cycleDaysRemaining(date(2026, 1, 31), 1))
        assertEquals(28, DataUsageMath.cycleDaysRemaining(date(2026, 2, 1), 1))
    }

    @Test
    fun `days elapsed includes today`() {
        assertEquals(15, DataUsageMath.cycleDaysElapsed(date(2026, 1, 15), 1))
        assertEquals(1, DataUsageMath.cycleDaysElapsed(date(2026, 1, 15), 15))
        assertEquals(1, DataUsageMath.cycleDaysElapsed(date(2026, 2, 28), 31))
    }

    // -- budget / percent ------------------------------------------------------

    @Test
    fun `daily budget spreads the remainder over the days left`() {
        val limit = DataUsageMath.gbToBytes(50f)
        val used = DataUsageMath.gbToBytes(10f)
        // 40 GB left over 10 days = 4 GB/day = 4096 MB.
        assertEquals(4096f, DataUsageMath.dailyBudgetMb(limit, used, 10), 0.01f)
    }

    @Test
    fun `daily budget is zero once over the limit and uses one day when none left`() {
        val limit = DataUsageMath.gbToBytes(10f)
        val used = DataUsageMath.gbToBytes(12f)
        assertEquals(0f, DataUsageMath.dailyBudgetMb(limit, used, 5), 0.001f)
        // 5 GB left, 0 days left -> the whole remainder today.
        assertEquals(5120f, DataUsageMath.dailyBudgetMb(limit, DataUsageMath.gbToBytes(5f), 0), 0.01f)
    }

    @Test
    fun `used percent rounds and guards a zero limit`() {
        assertEquals(25, DataUsageMath.usedPercent(25L, 100L))
        assertEquals(100, DataUsageMath.usedPercent(100L, 100L))
        assertEquals(0, DataUsageMath.usedPercent(10L, 0L))
        assertEquals(0, DataUsageMath.usedPercent(0L, 100L))
    }

    // -- period starts / day windows -------------------------------------------

    @Test
    fun `period starts are local midnights`() {
        val now = msAt(date(2026, 1, 15), dhaka)
        assertEquals(msAt(date(2026, 1, 15), dhaka), DataUsageMath.periodStartMs(DataUsagePeriod.TODAY, now, 1, dhaka))
        assertEquals(msAt(date(2026, 1, 9), dhaka), DataUsageMath.periodStartMs(DataUsagePeriod.DAYS_7, now, 1, dhaka))
        assertEquals(msAt(date(2026, 1, 1), dhaka), DataUsageMath.periodStartMs(DataUsagePeriod.MONTH, now, 1, dhaka))
        assertEquals(msAt(date(2026, 1, 1), dhaka), DataUsageMath.periodStartMs(DataUsagePeriod.CYCLE, now, 1, dhaka))
        assertEquals(msAt(date(2026, 1, 15), dhaka), DataUsageMath.periodStartMs(DataUsagePeriod.CYCLE, now, 15, dhaka))
        assertEquals(msAt(date(2025, 12, 16), dhaka), DataUsageMath.periodStartMs(DataUsagePeriod.CYCLE, now, 16, dhaka))
    }

    @Test
    fun `day windows cover every day in the range, oldest first`() {
        val now = msAt(date(2026, 1, 15), dhaka)
        val cycle = DataUsageMath.dayWindowsForPeriod(DataUsagePeriod.CYCLE, now, 1, dhaka)
        assertEquals(15, cycle.size)
        assertEquals(msAt(date(2026, 1, 1), dhaka), cycle.first().startMs)
        assertEquals(msAt(date(2026, 1, 15), dhaka), cycle.last().startMs)
        assertEquals(msAt(date(2026, 1, 16), dhaka), cycle.last().endMs)
        // 7-day range uses weekday labels; month range uses day numbers.
        val week = DataUsageMath.dayWindowsForPeriod(DataUsagePeriod.DAYS_7, now, 1, dhaka)
        assertEquals(7, week.size)
        assertEquals("Fri", week.first().label) // 2026-01-09 is a Friday
        assertEquals("Thu", week.last().label) // 2026-01-15 is a Thursday
        val month = DataUsageMath.dayWindowsForPeriod(DataUsagePeriod.MONTH, now, 1, dhaka)
        assertEquals("1", month.first().label)
        assertEquals("15", month.last().label)
        // Today is a single window labelled Today.
        val today = DataUsageMath.dayWindowsForPeriod(DataUsagePeriod.TODAY, now, 1, dhaka)
        assertEquals(1, today.size)
        assertEquals("Today", today.single().label)
    }

    @Test
    fun `day windows stay calendar days across a DST spring-forward`() {
        // America/New_York springs forward on 2026-03-08 (23-hour day).
        val sunday = ZonedDateTime.of(2026, 3, 8, 12, 0, 0, 0, newYork)
        val monday = ZonedDateTime.of(2026, 3, 9, 12, 0, 0, 0, newYork)
        val windows = DataUsageMath.dayWindowsForPeriod(
            DataUsagePeriod.DAYS_7, monday.toInstant().toEpochMilli(), 1, newYork
        )
        assertEquals(7, windows.size)
        // The Mar 8 window is 23 h, the Mar 9 window 24 h — both still
        // start at local midnight.
        val mar8 = windows.single { it.label == "Sun" }
        assertEquals(23L * 60L * 60L * 1000L, mar8.endMs - mar8.startMs)
        val mar9 = windows.last()
        assertEquals(24L * 60L * 60L * 1000L, mar9.endMs - mar9.startMs)
        assertEquals(monday.toLocalDate().atStartOfDay(newYork).toInstant().toEpochMilli(), mar9.startMs)
    }

    @Test
    fun `day windows never exceed 31 even for a long cycle`() {
        val now = msAt(date(2026, 1, 31), dhaka)
        val cycle = DataUsageMath.dayWindowsForPeriod(DataUsagePeriod.CYCLE, now, 1, dhaka)
        assertEquals(31, cycle.size)
    }

    // -- alert-once-per-cycle ---------------------------------------------------

    private fun input(
        pct: Int,
        alert80: Boolean = true,
        alert100: Boolean = true,
        key80: String? = null,
        key100: String? = null,
        cycleKey: String = "2026-01-01"
    ) = DataUsageAlertInput(
        usedPercent = pct,
        alert80Enabled = alert80,
        alert100Enabled = alert100,
        notifiedCycleKey80 = key80,
        notifiedCycleKey100 = key100,
        cycleKey = cycleKey
    )

    @Test
    fun `80 percent fires once per cycle`() {
        val first = DataUsageAlertEvaluator.evaluate(input(80))
        assertTrue(first.fire80)
        assertFalse(first.fire100)
        // Same cycle, already notified: no second notification.
        val second = DataUsageAlertEvaluator.evaluate(input(85, key80 = "2026-01-01"))
        assertFalse(second.fire80)
        // New cycle: re-arms.
        val next = DataUsageAlertEvaluator.evaluate(
            input(85, key80 = "2026-01-01", cycleKey = "2026-02-01")
        )
        assertTrue(next.fire80)
    }

    @Test
    fun `jumping straight to 100 percent fires both thresholds`() {
        val decision = DataUsageAlertEvaluator.evaluate(input(100))
        assertTrue(decision.fire80)
        assertTrue(decision.fire100)
    }

    @Test
    fun `disabled alerts never fire and below-threshold never fires`() {
        assertFalse(DataUsageAlertEvaluator.evaluate(input(95, alert80 = false)).fire80)
        assertFalse(DataUsageAlertEvaluator.evaluate(input(100, alert100 = false)).fire100)
        val below = DataUsageAlertEvaluator.evaluate(input(79))
        assertFalse(below.fire80)
        assertFalse(below.fire100)
    }

    @Test
    fun `100 percent fires even when 80 was already notified this cycle`() {
        val decision = DataUsageAlertEvaluator.evaluate(input(100, key80 = "2026-01-01"))
        assertFalse(decision.fire80)
        assertTrue(decision.fire100)
    }

    @Test
    fun `cycle key is the cycle start date`() {
        assertEquals("2026-02-28", DataUsageAlertEvaluator.cycleKey(date(2026, 2, 28)))
    }
}
