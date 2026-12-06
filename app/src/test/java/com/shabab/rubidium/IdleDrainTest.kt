package com.shabab.rubidium

import com.shabab.rubidium.data.real.battery.engine.BatteryIntervalInput
import com.shabab.rubidium.data.real.battery.engine.BatteryIntervalKind
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * W9.5 — idle-drain suggestion gate: ≥ 2 h of SCREEN_OFF data in the
 * last 6 h, else null. Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w95/run-w95-tests.sh.
 */
class IdleDrainTest {

    private val now = 1_760_000_000_000L
    private val windowStart = now - 6L * 3_600_000L
    private val hour = 3_600_000L

    private fun offInterval(startOffsetMs: Long, durationMs: Long, drop: Float): BatteryIntervalInput {
        val start = windowStart + startOffsetMs
        return BatteryIntervalInput(
            startTsMs = start,
            endTsMs = start + durationMs,
            kind = BatteryIntervalKind.SCREEN_OFF,
            plugged = false,
            startLevelFrac = 0.80f,
            endLevelFrac = 0.80f - drop,
            dElapsedMs = durationMs,
            dUptimeMs = durationMs / 10,
            levelFromCounter = true
        )
    }

    @Test
    fun `null when less than two hours of screen-off`() {
        // 1 h off, 5% drop: plenty of drain, not enough coverage.
        val intervals = listOf(offInterval(0L, hour, 0.05f))
        assertNull(BatteryMathOps.idleDrainFromIntervals(intervals, windowStart))
    }

    @Test
    fun `drain from three hours of screen-off`() {
        // 3 h off, 3% drop -> 1.0 %/h.
        val intervals = listOf(offInterval(0L, 3 * hour, 0.03f))
        assertEquals(1.0f, BatteryMathOps.idleDrainFromIntervals(intervals, windowStart)!!, 0.01f)
    }

    @Test
    fun `plugged intervals do not count towards the gate or the drain`() {
        val plugged = offInterval(0L, 3 * hour, 0.03f).copy(plugged = true)
        assertNull(BatteryMathOps.idleDrainFromIntervals(listOf(plugged), windowStart))
    }

    @Test
    fun `short intervals under sixty seconds are ignored`() {
        val short = offInterval(0L, 59_000L, 0.01f)
        val long = offInterval(hour, 2 * hour, 0.02f)
        // Only the 2 h interval counts: 2% over 2 h = 1.0 %/h.
        assertEquals(1.0f, BatteryMathOps.idleDrainFromIntervals(listOf(short, long), windowStart)!!, 0.01f)
    }

    @Test
    fun `interval straddling the window edge is excluded`() {
        // Starts 1 h before the window, ends 2 h inside: whole interval
        // is out, so the gate sees 0 h of screen-off.
        val straddling = offInterval(-hour, 3 * hour, 0.03f)
        assertNull(BatteryMathOps.idleDrainFromIntervals(listOf(straddling), windowStart))
    }

    @Test
    fun `zero drop is null, not zero drain`() {
        val intervals = listOf(offInterval(0L, 3 * hour, 0.0f))
        assertNull(BatteryMathOps.idleDrainFromIntervals(intervals, windowStart))
    }

    @Test
    fun `screen-on time does not satisfy the screen-off gate`() {
        val on = offInterval(0L, 5 * hour, 0.10f).copy(kind = BatteryIntervalKind.SCREEN_ON)
        assertNull(BatteryMathOps.idleDrainFromIntervals(listOf(on), windowStart))
    }
}
