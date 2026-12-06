package com.shabab.rubidium

import com.shabab.rubidium.data.power.AUTO_REVERT_AFTER_MS
import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.AutoRevertTimer
import com.shabab.rubidium.data.power.DensityChangePlan
import com.shabab.rubidium.data.power.DisplayChangePlanner
import com.shabab.rubidium.data.power.SizeChangePlan
import com.shabab.rubidium.data.power.WmDensityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.3 — density/size bounds, auto-revert timer, wm density parser. */
class DisplayChangePlannerTest {

    @Test
    fun densityBoundsAt420() {
        // ±20% of 420 = 336..504.
        val allowed = DisplayChangePlanner.planDensityChange(420, 420)
        assertTrue(allowed is DensityChangePlan.Allowed)
        val plan = allowed as DensityChangePlan.Allowed
        assertEquals(AllowedCommand.WmDensity(420), plan.apply)
        assertEquals(AllowedCommand.WmDensity(null), plan.revert)
        assertEquals(AUTO_REVERT_AFTER_MS, plan.autoRevertAfterMs)
        assertEquals(15_000L, AUTO_REVERT_AFTER_MS)

        assertTrue(DisplayChangePlanner.planDensityChange(420, 336) is DensityChangePlan.Allowed)
        assertTrue(DisplayChangePlanner.planDensityChange(420, 504) is DensityChangePlan.Allowed)
        assertTrue(DisplayChangePlanner.planDensityChange(420, 335) is DensityChangePlan.Rejected)
        assertTrue(DisplayChangePlanner.planDensityChange(420, 505) is DensityChangePlan.Rejected)
    }

    @Test
    fun densityFloorIs320() {
        // ±20% of 320 = 256..384, but the floor is 320.
        assertTrue(DisplayChangePlanner.planDensityChange(320, 320) is DensityChangePlan.Allowed)
        assertTrue(DisplayChangePlanner.planDensityChange(320, 384) is DensityChangePlan.Allowed)
        val rejected = DisplayChangePlanner.planDensityChange(320, 319)
        assertTrue(rejected is DensityChangePlan.Rejected)
        assertTrue((rejected as DensityChangePlan.Rejected).reason.contains("320"))
    }

    @Test
    fun densityCeilRounding() {
        // 421 * 0.8 = 336.8 -> lower bound 337, not 336.
        assertTrue(DisplayChangePlanner.planDensityChange(421, 337) is DensityChangePlan.Allowed)
        assertTrue(DisplayChangePlanner.planDensityChange(421, 336) is DensityChangePlan.Rejected)
        // 421 * 1.2 = 505.2 -> upper bound 505.
        assertTrue(DisplayChangePlanner.planDensityChange(421, 505) is DensityChangePlan.Allowed)
        assertTrue(DisplayChangePlanner.planDensityChange(421, 506) is DensityChangePlan.Rejected)
    }

    @Test
    fun densityNoSafeValueBelow320() {
        // Current 160: ±20% is 128..192, all below the 320 floor.
        val rejected = DisplayChangePlanner.planDensityChange(160, 160)
        assertTrue(rejected is DensityChangePlan.Rejected)
        assertTrue((rejected as DensityChangePlan.Rejected).reason.contains("no density"))
    }

    @Test
    fun densityCurrentOutOfRangeRejected() {
        val rejected = DisplayChangePlanner.planDensityChange(50, 50)
        assertTrue(rejected is DensityChangePlan.Rejected)
        assertTrue((rejected as DensityChangePlan.Rejected).reason.contains("current density"))
    }

    @Test
    fun sizeBoundsPerDimension() {
        // 1080x2400 -> width 864..1296, height 1920..2880.
        val allowed = DisplayChangePlanner.planSizeChange(1080, 2400, 1080, 2400)
        assertTrue(allowed is SizeChangePlan.Allowed)
        val plan = allowed as SizeChangePlan.Allowed
        assertEquals(AllowedCommand.WmSize("1080x2400"), plan.apply)
        assertEquals(AllowedCommand.WmSize(null), plan.revert)

        assertTrue(DisplayChangePlanner.planSizeChange(1080, 2400, 864, 1920) is SizeChangePlan.Allowed)
        assertTrue(DisplayChangePlanner.planSizeChange(1080, 2400, 1296, 2880) is SizeChangePlan.Allowed)
        val badWidth = DisplayChangePlanner.planSizeChange(1080, 2400, 800, 2400)
        assertTrue(badWidth is SizeChangePlan.Rejected)
        assertTrue((badWidth as SizeChangePlan.Rejected).reason.contains("width"))
        val badHeight = DisplayChangePlanner.planSizeChange(1080, 2400, 1080, 3000)
        assertTrue(badHeight is SizeChangePlan.Rejected)
        assertTrue((badHeight as SizeChangePlan.Rejected).reason.contains("height"))
    }

    @Test
    fun parseWmDensityBothLines() {
        val state = DisplayChangePlanner.parseWmDensity(
            "Physical density: 420\nOverride density: 480\n"
        )
        assertEquals(WmDensityState(physicalDpi = 420, overrideDpi = 480), state)
    }

    @Test
    fun parseWmDensityNoOverride() {
        // No override line = already at the default, not unknown.
        val state = DisplayChangePlanner.parseWmDensity("Physical density: 420\n")
        assertEquals(WmDensityState(physicalDpi = 420, overrideDpi = null), state)
    }

    @Test
    fun parseWmDensityGarbage() {
        assertEquals(
            WmDensityState(physicalDpi = null, overrideDpi = null),
            DisplayChangePlanner.parseWmDensity("not wm output\n")
        )
        assertEquals(
            WmDensityState(physicalDpi = null, overrideDpi = null),
            DisplayChangePlanner.parseWmDensity("")
        )
    }

    @Test
    fun autoRevertTimerCountsDown() {
        var now = 1000L
        val timer = AutoRevertTimer(nowMs = { now })
        assertFalse(timer.isRunning())
        assertFalse(timer.isExpired())
        assertEquals(null, timer.remainingMs())

        timer.start(15_000L)
        assertTrue(timer.isRunning())
        assertFalse(timer.isExpired())
        assertEquals(15_000L, timer.remainingMs())

        now += 14_000L
        assertEquals(1_000L, timer.remainingMs())
        assertFalse(timer.isExpired())

        now += 1_000L
        assertTrue(timer.isExpired())
        assertEquals(0L, timer.remainingMs())

        now += 5_000L
        assertTrue(timer.isExpired())
        assertEquals(0L, timer.remainingMs())
    }

    @Test
    fun autoRevertTimerRestartAndCancel() {
        var now = 0L
        val timer = AutoRevertTimer(nowMs = { now })
        timer.start(15_000L)
        now += 10_000L
        timer.start(15_000L) // restart resets the deadline
        assertEquals(15_000L, timer.remainingMs())
        timer.cancel()
        assertFalse(timer.isRunning())
        assertFalse(timer.isExpired())
        assertEquals(null, timer.remainingMs())
    }

    @Test
    fun autoRevertTimerRejectsNonPositiveTimeout() {
        val timer = AutoRevertTimer(nowMs = { 0L })
        try {
            timer.start(0L)
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("positive"))
        }
        try {
            timer.start(-1L)
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("positive"))
        }
    }
}
