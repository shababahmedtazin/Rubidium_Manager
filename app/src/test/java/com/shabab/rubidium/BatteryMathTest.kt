package com.shabab.rubidium

import com.shabab.rubidium.data.real.battery.engine.BatteryIntervalInput
import com.shabab.rubidium.data.real.battery.engine.BatteryIntervalKind
import com.shabab.rubidium.data.real.battery.engine.BatteryMath
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps
import com.shabab.rubidium.data.real.battery.engine.ChartPoint
import com.shabab.rubidium.data.real.battery.engine.ChargePowerSample
import com.shabab.rubidium.data.real.battery.engine.FullCapacityEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * W9.1 — BatteryMath unit tests (synthetic interval fixtures).
 * Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w91/run-w91-tests.sh.
 */
class BatteryMathTest {

    private fun interval(
        startMs: Long,
        endMs: Long,
        kind: BatteryIntervalKind,
        plugged: Boolean = false,
        startFrac: Float,
        endFrac: Float,
        dElapsedMs: Long = endMs - startMs,
        dUptimeMs: Long = endMs - startMs,
        fromCounter: Boolean = true
    ) = BatteryIntervalInput(
        startTsMs = startMs,
        endTsMs = endMs,
        kind = kind,
        plugged = plugged,
        startLevelFrac = startFrac,
        endLevelFrac = endFrac,
        dElapsedMs = dElapsedMs,
        dUptimeMs = dUptimeMs,
        levelFromCounter = fromCounter
    )

    private val hour = 3_600_000L

    @Test
    fun `active drain divides screen-on drop by screen-on hours`() {
        // 2 h screen-on, 100% -> 80%: 10 %/h.
        val stats = BatteryMathOps.computeWindowStats(
            listOf(interval(0, 2 * hour, BatteryIntervalKind.SCREEN_ON, startFrac = 1.0f, endFrac = 0.8f))
        )
        assertEquals(10f, stats.activeDrainPerHour, 0.01f)
        assertEquals(0f, stats.idleDrainPerHour, 0.01f)
        assertEquals(2 * hour, stats.screenOnMs)
        assertEquals(0L, stats.screenOffMs)
        assertFalse(stats.isEstimated)
    }

    @Test
    fun `idle drain divides screen-off drop by screen-off hours`() {
        // 4 h screen-off, 80% -> 76%: 1 %/h.
        val stats = BatteryMathOps.computeWindowStats(
            listOf(interval(0, 4 * hour, BatteryIntervalKind.SCREEN_OFF, startFrac = 0.8f, endFrac = 0.76f))
        )
        assertEquals(1f, stats.idleDrainPerHour, 0.01f)
        assertEquals(0f, stats.activeDrainPerHour, 0.01f)
        assertEquals(4 * hour, stats.screenOffMs)
    }

    @Test
    fun `screen on and off sums add across intervals`() {
        val stats = BatteryMathOps.computeWindowStats(
            listOf(
                interval(0, hour, BatteryIntervalKind.SCREEN_ON, startFrac = 1.0f, endFrac = 0.9f),
                interval(hour, 3 * hour, BatteryIntervalKind.SCREEN_OFF, startFrac = 0.9f, endFrac = 0.88f),
                interval(3 * hour, 4 * hour, BatteryIntervalKind.SCREEN_ON, startFrac = 0.88f, endFrac = 0.80f)
            )
        )
        assertEquals(2 * hour, stats.screenOnMs)
        assertEquals(2 * hour, stats.screenOffMs)
        // Active: 18% over 2 h = 9 %/h; idle: 2% over 2 h = 1 %/h.
        assertEquals(9f, stats.activeDrainPerHour, 0.01f)
        assertEquals(1f, stats.idleDrainPerHour, 0.01f)
    }

    @Test
    fun `awake is uptime in screen-off and deep sleep is elapsed minus uptime`() {
        // 2 h screen-off, CPU awake 30 min: awake 30 min, deep sleep 90 min.
        val stats = BatteryMathOps.computeWindowStats(
            listOf(
                interval(
                    0, 2 * hour, BatteryIntervalKind.SCREEN_OFF,
                    startFrac = 0.8f, endFrac = 0.78f,
                    dElapsedMs = 2 * hour, dUptimeMs = 30 * 60_000L
                )
            )
        )
        assertEquals(30 * 60_000L, stats.awakeMs)
        assertEquals(90 * 60_000L, stats.deepSleepMs)
        assertEquals(30 * 60_000L, stats.heldAwakeMs)
        assertEquals(75, stats.deepSleepPercentOfScreenOff)
        assertEquals(25f, stats.heldAwakePercentOfScreenOff, 0.01f)
        assertTrue(stats.isHeldAwakeHigh)
    }

    @Test
    fun `deep sleep plus awake equals screen-off time`() {
        val stats = BatteryMathOps.computeWindowStats(
            listOf(
                interval(
                    0, 3 * hour, BatteryIntervalKind.SCREEN_OFF,
                    startFrac = 0.9f, endFrac = 0.87f,
                    dElapsedMs = 3 * hour, dUptimeMs = 12 * 60_000L
                )
            )
        )
        assertEquals(stats.screenOffMs, stats.awakeMs + stats.deepSleepMs)
        assertFalse(stats.isHeldAwakeHigh) // 12/180 = 6.7%
    }

    @Test
    fun `held awake pill is High only above 15 percent`() {
        // Exactly 15% awake: not High (rule is strictly greater).
        val at15 = BatteryMathOps.computeWindowStats(
            listOf(
                interval(
                    0, 100 * 60_000L, BatteryIntervalKind.SCREEN_OFF,
                    startFrac = 0.9f, endFrac = 0.89f,
                    dElapsedMs = 100 * 60_000L, dUptimeMs = 15 * 60_000L
                )
            )
        )
        assertFalse(at15.isHeldAwakeHigh)
        val at16 = BatteryMathOps.computeWindowStats(
            listOf(
                interval(
                    0, 100 * 60_000L, BatteryIntervalKind.SCREEN_OFF,
                    startFrac = 0.9f, endFrac = 0.89f,
                    dElapsedMs = 100 * 60_000L, dUptimeMs = 16 * 60_000L
                )
            )
        )
        assertTrue(at16.isHeldAwakeHigh)
    }

    @Test
    fun `intervals under 60 seconds are ignored everywhere`() {
        val stats = BatteryMathOps.computeWindowStats(
            listOf(
                interval(0, 30_000L, BatteryIntervalKind.SCREEN_ON, startFrac = 1.0f, endFrac = 0.5f),
                interval(30_000L, 80_000L, BatteryIntervalKind.SCREEN_OFF, startFrac = 0.5f, endFrac = 0.4f)
            )
        )
        assertEquals(0L, stats.screenOnMs)
        assertEquals(0L, stats.screenOffMs)
        assertEquals(0f, stats.activeDrainPerHour, 0.001f)
        assertEquals(0f, stats.idleDrainPerHour, 0.001f)
        assertEquals(0L, stats.awakeMs)
        assertEquals(0L, stats.deepSleepMs)
    }

    @Test
    fun `negative drain is ignored in drain math but time still counts`() {
        // Level rose 2% while unplugged (gauge noise): no drain, time counts.
        val stats = BatteryMathOps.computeWindowStats(
            listOf(interval(0, hour, BatteryIntervalKind.SCREEN_ON, startFrac = 0.8f, endFrac = 0.82f))
        )
        assertEquals(0f, stats.activeDrainPerHour, 0.001f)
        assertEquals(hour, stats.screenOnMs)
    }

    @Test
    fun `charging intervals are excluded from drain math`() {
        val stats = BatteryMathOps.computeWindowStats(
            listOf(
                interval(0, hour, BatteryIntervalKind.SCREEN_ON, plugged = true, startFrac = 0.5f, endFrac = 0.9f),
                interval(hour, 2 * hour, BatteryIntervalKind.SCREEN_ON, startFrac = 0.9f, endFrac = 0.8f)
            )
        )
        // Only the second hour counts: 10% over 1 h = 10 %/h.
        assertEquals(10f, stats.activeDrainPerHour, 0.01f)
        // But both hours count as screen-on time.
        assertEquals(2 * hour, stats.screenOnMs)
    }

    @Test
    fun `screen-on estimate is 100 divided by active drain`() {
        // Active 15 %/h -> 100/15 h = 400 min ("6h 40m").
        val stats = BatteryMathOps.computeWindowStats(
            listOf(interval(0, hour, BatteryIntervalKind.SCREEN_ON, startFrac = 1.0f, endFrac = 0.85f))
        )
        assertEquals(400, stats.estimatedScreenOnTotalMinutes)
        val none = BatteryMathOps.computeWindowStats(emptyList())
        assertEquals(0, none.estimatedScreenOnTotalMinutes)
    }

    @Test
    fun `integer level intervals mark the drain estimated`() {
        val counterBased = BatteryMathOps.computeWindowStats(
            listOf(interval(0, hour, BatteryIntervalKind.SCREEN_ON, startFrac = 1.0f, endFrac = 0.9f, fromCounter = true))
        )
        assertFalse(counterBased.isEstimated)
        val integerBased = BatteryMathOps.computeWindowStats(
            listOf(interval(0, hour, BatteryIntervalKind.SCREEN_ON, startFrac = 1.0f, endFrac = 0.9f, fromCounter = false))
        )
        assertTrue(integerBased.isEstimated)
    }

    @Test
    fun `uptime clamped to elapsed so deep sleep never goes negative`() {
        val stats = BatteryMathOps.computeWindowStats(
            listOf(
                interval(
                    0, hour, BatteryIntervalKind.SCREEN_OFF,
                    startFrac = 0.9f, endFrac = 0.89f,
                    dElapsedMs = hour, dUptimeMs = hour + 60_000L
                )
            )
        )
        assertEquals(hour, stats.awakeMs)
        assertEquals(0L, stats.deepSleepMs)
    }

    @Test
    fun `overnight drain picks the longest night screen-off interval`() {
        val zone = ZoneId.of("Asia/Dhaka")
        // 2026-12-06 23:00 +06 -> 7 h night interval, 80% -> 76%.
        val nightStart = java.time.ZonedDateTime.of(2026, 12, 6, 23, 0, 0, 0, zone)
            .toInstant().toEpochMilli()
        // A longer daytime interval must not win.
        val dayStart = java.time.ZonedDateTime.of(2026, 12, 6, 14, 0, 0, 0, zone)
            .toInstant().toEpochMilli()
        val result = BatteryMathOps.overnightDrain(
            listOf(
                interval(dayStart, dayStart + 8 * hour, BatteryIntervalKind.SCREEN_OFF, startFrac = 0.9f, endFrac = 0.7f),
                interval(nightStart, nightStart + 7 * hour, BatteryIntervalKind.SCREEN_OFF, startFrac = 0.8f, endFrac = 0.76f),
                interval(nightStart + 8 * hour, nightStart + 9 * hour, BatteryIntervalKind.SCREEN_OFF, startFrac = 0.76f, endFrac = 0.755f)
            ),
            zone
        )
        assertTrue(result != null)
        assertEquals(4f, result!!.dropPercent, 0.01f)
        assertEquals(7 * hour, result.durationMs)
        assertEquals(4f / 7f, result.idleDrainPerHour, 0.01f)
    }

    @Test
    fun `overnight drain is null with no night interval`() {
        val zone = ZoneId.of("Asia/Dhaka")
        val dayStart = java.time.ZonedDateTime.of(2026, 12, 6, 14, 0, 0, 0, zone)
            .toInstant().toEpochMilli()
        val result = BatteryMathOps.overnightDrain(
            listOf(interval(dayStart, dayStart + 2 * hour, BatteryIntervalKind.SCREEN_OFF, startFrac = 0.9f, endFrac = 0.88f)),
            zone
        )
        assertNull(result)
    }

    @Test
    fun `downsampler keeps at most 120 points with endpoints fixed`() {
        val points = (0 until 500).map { i ->
            ChartPoint(timestampEpochMs = i * 60_000L, levelFrac = 1f - i * 0.001f)
        }
        val down = BatteryMathOps.downsample(points)
        assertEquals(120, down.size)
        assertEquals(points.first(), down.first())
        assertEquals(points.last(), down.last())
        // Strictly increasing timestamps (no duplicates / reordering).
        for (i in 1 until down.size) {
            assertTrue(down[i].timestampEpochMs > down[i - 1].timestampEpochMs)
        }
    }

    @Test
    fun `downsampler returns small inputs unchanged`() {
        val points = (0 until 10).map { ChartPoint(it * 60_000L, 0.9f) }
        assertEquals(points, BatteryMathOps.downsample(points))
    }

    @Test
    fun `downsampler sorts unsorted input`() {
        val points = listOf(
            ChartPoint(3000L, 0.9f), ChartPoint(1000L, 1.0f), ChartPoint(2000L, 0.95f)
        )
        val down = BatteryMathOps.downsample(points)
        assertEquals(1000L, down.first().timestampEpochMs)
        assertEquals(3000L, down.last().timestampEpochMs)
    }

    @Test
    fun `sign normalization drops the MIN_VALUE sentinel only`() {
        assertNull(BatteryMathOps.normalizeCurrentUa(Int.MIN_VALUE))
        assertNull(BatteryMathOps.normalizeCurrentUa(null as Int?))
        assertEquals(-640_000, BatteryMathOps.normalizeCurrentUa(-640_000))
        assertEquals(1_200_000, BatteryMathOps.normalizeCurrentUa(1_200_000))
        assertNull(BatteryMathOps.normalizeCurrentUa(Long.MIN_VALUE))
        assertEquals(-640_000L, BatteryMathOps.normalizeCurrentUa(-640_000L))
    }

    @Test
    fun `charge counter validity needs a positive value`() {
        assertTrue(BatteryMathOps.isChargeCounterValid(3_000_000))
        assertFalse(BatteryMathOps.isChargeCounterValid(0))
        assertFalse(BatteryMathOps.isChargeCounterValid(-5))
        assertFalse(BatteryMathOps.isChargeCounterValid(null))
    }

    @Test
    fun `capacity estimator seeds on the first valid sample and smooths after`() {
        val est = FullCapacityEstimator()
        // Below level 20: ignored.
        assertNull(est.update(1_000_000, 10))
        assertNull(est.estimateUah)
        // Level 50, counter 2,000,000 -> full = 4,000,000.
        assertEquals(4_000_000f, est.update(2_000_000, 50)!!, 1f)
        // Next sample implies 4,400,000; EMA 0.2 moves to 4,080,000.
        assertEquals(4_080_000f, est.update(2_200_000, 50)!!, 1f)
        // Invalid counter leaves the estimate untouched.
        assertEquals(4_080_000f, est.update(null, 50)!!, 1f)
        assertEquals(4_080_000f, est.update(0, 50)!!, 1f)
    }

    @Test
    fun `level frac uses the counter when estimated else the integer level`() {
        val est = FullCapacityEstimator()
        // No estimate yet: integer level even with a valid counter.
        assertEquals(0.5f, est.levelFrac(2_000_000, 50), 0.001f)
        assertFalse(est.usesCounter(2_000_000))
        est.update(2_000_000, 50) // estimate = 4,000,000
        assertTrue(est.usesCounter(2_000_000))
        assertEquals(0.5f, est.levelFrac(2_000_000, 50), 0.001f)
        assertEquals(0.75f, est.levelFrac(3_000_000, 50), 0.001f)
        // Clamped to 1.0 when the counter overshoots the estimate.
        assertEquals(1.0f, est.levelFrac(5_000_000, 99), 0.001f)
        // No counter: integer level.
        assertEquals(0.5f, est.levelFrac(null, 50), 0.001f)
    }

    @Test
    fun `mean charge power uses absolute current times voltage`() {
        // 2 A × 4 V = 8 W; 1 A × 5 V = 5 W; mean 6.5 W. Sign must not matter.
        val mean = BatteryMathOps.meanChargePowerWatts(
            listOf(
                ChargePowerSample(currentUa = -2_000_000, voltageMv = 4000),
                ChargePowerSample(currentUa = 1_000_000, voltageMv = 5000)
            )
        )
        assertEquals(6.5f, mean!!, 0.01f)
        assertNull(BatteryMathOps.meanChargePowerWatts(emptyList()))
        assertNull(
            BatteryMathOps.meanChargePowerWatts(listOf(ChargePowerSample(1_000_000, 0)))
        )
    }

    @Test
    fun `baseline rules for full charge`() {
        assertTrue(BatteryMathOps.isFullChargeWhilePlugged(100, true))
        assertFalse(BatteryMathOps.isFullChargeWhilePlugged(99, true))
        assertFalse(BatteryMathOps.isFullChargeWhilePlugged(100, false))
        assertTrue(BatteryMathOps.isUnplugAtHighLevel(95))
        assertTrue(BatteryMathOps.isUnplugAtHighLevel(100))
        assertFalse(BatteryMathOps.isUnplugAtHighLevel(94))
    }

    @Test
    fun `chart point codec round-trips and skips malformed parts`() {
        val points = listOf(ChartPoint(1000L, 0.9f), ChartPoint(2000L, 0.85f))
        val encoded = BatteryMathOps.encodeChartPoints(points)
        assertEquals(points, BatteryMathOps.decodeChartPoints(encoded))
        assertEquals(emptyList<ChartPoint>(), BatteryMathOps.decodeChartPoints(""))
        assertEquals(
            listOf(ChartPoint(1000L, 0.9f)),
            BatteryMathOps.decodeChartPoints("1000:0.9;garbage;2000:notanumber")
        )
    }

    @Test
    fun `empty intervals give zero stats`() {
        val stats = BatteryMathOps.computeWindowStats(emptyList())
        assertEquals(0f, stats.activeDrainPerHour, 0.001f)
        assertEquals(0f, stats.idleDrainPerHour, 0.001f)
        assertEquals(0L, stats.screenOnMs)
        assertEquals(0L, stats.awakeMs)
        assertFalse(stats.isEstimated)
    }
}
