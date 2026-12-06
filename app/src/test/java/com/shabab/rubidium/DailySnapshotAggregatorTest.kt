package com.shabab.rubidium

import com.shabab.rubidium.data.local.BatteryDailyEntity
import com.shabab.rubidium.data.local.BatteryIntervalEntity
import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.BatterySessionEntity
import com.shabab.rubidium.data.real.work.BatteryDailyCsv
import com.shabab.rubidium.data.real.work.DailySnapshotAggregator
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.6 — daily snapshot aggregator + CSV: day windows, the
 * yesterday-first rule, field aggregation from synthetic W9.1 rows,
 * cycle deltas, and the CSV shape.
 */
class DailySnapshotAggregatorTest {

    private val zone = ZoneId.of("Asia/Dhaka")

    /** 2026-12-05 10:00 +06 (verified with `date -d`). */
    private val nowMs = 1_796_443_200_000L

    private fun sample(ts: Long, level: Int, tempC: Float? = 30f): BatterySampleEntity =
        BatterySampleEntity(
            timestampEpochMs = ts,
            levelPercent = level,
            isCharging = false,
            tempC = tempC,
            voltageMv = 3900,
            currentMa = -400,
            screenOn = true
        )

    private fun chargeSession(startTs: Long, endTs: Long): BatterySessionEntity =
        BatterySessionEntity(
            kind = "CHARGE",
            startTs = startTs,
            endTs = endTs,
            startLevelFrac = 0.2f,
            endLevelFrac = 0.9f,
            avgPowerWatts = 15f,
            chartPointsJson = ""
        )

    private fun interval(startTs: Long, endTs: Long, kind: String): BatteryIntervalEntity =
        BatteryIntervalEntity(
            startTs = startTs,
            endTs = endTs,
            kind = kind,
            plugged = false,
            startLevelFrac = 0.2f,
            endLevelFrac = 0.9f,
            dElapsedMs = endTs - startTs,
            dUptimeMs = endTs - startTs,
            levelFromCounter = false
        )

    @Test
    fun `day window is local midnight to midnight`() {
        val (start, end) = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        assertEquals(1_796_407_200_000L, start)
        assertEquals(86_400_000L, end - start)
    }

    @Test
    fun `yesterday window ends where today starts`() {
        val (yStart, yEnd) = DailySnapshotAggregator.yesterdayWindowMs(nowMs, zone)
        val (tStart, _) = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        assertEquals(tStart, yEnd)
        assertEquals(86_400_000L, yEnd - yStart)
    }

    @Test
    fun `choose window prefers yesterday, then today, then null`() {
        val yesterday = DailySnapshotAggregator.yesterdayWindowMs(nowMs, zone)
        val today = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        assertEquals(
            yesterday,
            DailySnapshotAggregator.chooseSnapshotWindow(nowMs, true, true, zone)
        )
        assertEquals(
            today,
            DailySnapshotAggregator.chooseSnapshotWindow(nowMs, false, true, zone)
        )
        assertNull(
            DailySnapshotAggregator.chooseSnapshotWindow(nowMs, false, false, zone)
        )
    }

    @Test
    fun `build aggregates levels, temps, sessions and screen time`() {
        val (dayStart, dayEnd) = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        val samples = listOf(
            sample(dayStart + 3_600_000L, 42, 28.5f),
            sample(dayStart + 7_200_000L, 61, 35.1f),
            sample(dayStart + 10_800_000L, 88, null)
        )
        val sessions = listOf(
            chargeSession(dayStart + 4_000_000L, dayStart + 6_000_000L),
            // Starts before the day, ends inside it: still counts.
            chargeSession(dayStart - 3_600_000L, dayStart + 1_000_000L)
        )
        val intervals = listOf(
            interval(dayStart, dayStart + 7_200_000L, "SCREEN_ON"),
            interval(dayStart + 7_200_000L, dayEnd, "SCREEN_OFF"),
            // Spans midnight: only the in-day part counts.
            interval(dayEnd - 3_600_000L, dayEnd + 3_600_000L, "SCREEN_ON")
        )
        val row = DailySnapshotAggregator.build(
            dayStartMs = dayStart,
            dayEndMs = dayEnd,
            samples = samples,
            chargeSessions = sessions,
            intervals = intervals,
            cycleCountNow = 120,
            prevCycleCount = 118,
            estCapacityUah = 4_790_000L
        )!!
        assertEquals(dayStart, row.dayStartMs)
        assertEquals(42, row.startLevelPct)
        assertEquals(88, row.endLevelPct)
        assertEquals(2, row.chargeSessions)
        assertEquals(2f, row.cyclesAdded!!, 0.001f)
        assertEquals(28.5f, row.minTempC!!, 0.001f)
        assertEquals(35.1f, row.maxTempC!!, 0.001f)
        assertEquals(4_790_000L, row.estCapacityUah)
        assertEquals(7_200_000L + 3_600_000L, row.screenOnMs)
        assertEquals(dayEnd - (dayStart + 7_200_000L), row.screenOffMs)
        assertEquals(120, row.cycleCountAtSnapshot)
    }

    @Test
    fun `build returns null with no samples (never an invented day)`() {
        val (dayStart, dayEnd) = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        assertNull(
            DailySnapshotAggregator.build(
                dayStart, dayEnd, emptyList(), emptyList(), emptyList(),
                null, null, null
            )
        )
    }

    @Test
    fun `cyclesAdded is null without a count or an anchor`() {
        val (dayStart, dayEnd) = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        val samples = listOf(sample(dayStart + 1000L, 50))
        val noCount = DailySnapshotAggregator.build(
            dayStart, dayEnd, samples, emptyList(), emptyList(), null, 100, null
        )!!
        assertNull(noCount.cyclesAdded)
        val noAnchor = DailySnapshotAggregator.build(
            dayStart, dayEnd, samples, emptyList(), emptyList(), 120, null, null
        )!!
        assertNull(noAnchor.cyclesAdded)
        // A backwards count (gauge reset) never reports negative cycles.
        val backwards = DailySnapshotAggregator.build(
            dayStart, dayEnd, samples, emptyList(), emptyList(), 119, 120, null
        )!!
        assertNull(backwards.cyclesAdded)
        // Same count -> zero added, not null.
        val same = DailySnapshotAggregator.build(
            dayStart, dayEnd, samples, emptyList(), emptyList(), 120, 120, null
        )!!
        assertEquals(0f, same.cyclesAdded!!, 0.001f)
    }

    @Test
    fun `temps are null when no sample carries one`() {
        val (dayStart, dayEnd) = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        val row = DailySnapshotAggregator.build(
            dayStart, dayEnd,
            listOf(sample(dayStart + 1000L, 50, null)),
            emptyList(), emptyList(), null, null, null
        )!!
        assertNull(row.minTempC)
        assertNull(row.maxTempC)
    }

    @Test
    fun `trend keeps the newest 30 estimates, oldest first`() {
        val rows = (0 until 35).map { i ->
            BatteryDailyEntity(
                dayStartMs = i.toLong() * 86_400_000L,
                startLevelPct = 20,
                endLevelPct = 90,
                chargeSessions = 1,
                cyclesAdded = 1f,
                minTempC = 28f,
                maxTempC = 35f,
                estCapacityUah = if (i % 5 == 0) null else (4_000_000L + i * 1000L),
                screenOnMs = 1000L,
                screenOffMs = 2000L,
                cycleCountAtSnapshot = 100 + i
            )
        }
        val trend = DailySnapshotAggregator.trendMah(rows)
        // Last 30 rows (i=5..34), minus the null estimates (i=5,10,15,20,25,30) = 24 values.
        assertEquals(24, trend.size)
        assertTrue(trend == trend.sorted())
        assertEquals((4_000_000L + 34 * 1000L) / 1000f, trend.last(), 0.001f)
    }

    @Test
    fun `csv has the header and one row per day, newest first`() {
        val (dayStart, _) = DailySnapshotAggregator.dayWindowMs(nowMs, zone)
        val rows = listOf(
            BatteryDailyEntity(
                dayStartMs = dayStart, startLevelPct = 42, endLevelPct = 88,
                chargeSessions = 2, cyclesAdded = 1.5f, minTempC = 28.5f,
                maxTempC = 35.1f, estCapacityUah = 4_790_000L,
                screenOnMs = 10_800_000L, screenOffMs = 20_000_000L,
                cycleCountAtSnapshot = 120
            ),
            BatteryDailyEntity(
                dayStartMs = dayStart - 86_400_000L, startLevelPct = 20,
                endLevelPct = 90, chargeSessions = 1, cyclesAdded = null,
                minTempC = null, maxTempC = null, estCapacityUah = null,
                screenOnMs = 9000L, screenOffMs = 1000L,
                cycleCountAtSnapshot = null
            )
        )
        val csv = BatteryDailyCsv.build(rows, zone)
        val lines = csv.lines()
        assertEquals(BatteryDailyCsv.HEADER, lines[0])
        assertEquals(3, lines.size)
        assertTrue(lines[1].startsWith("2026-12-05,42,88,2,1.50,28.5,35.1,4790,10800000,20000000"))
        // Unknown values are empty fields, never zeros.
        assertTrue(lines[2].startsWith("2026-12-04,20,90,1,,,,,9000,1000"))
    }
}
