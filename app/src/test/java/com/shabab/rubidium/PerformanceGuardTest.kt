package com.shabab.rubidium

import com.shabab.rubidium.ui.lab.tests.PerformanceGuardDecision
import com.shabab.rubidium.ui.lab.tests.PerformanceGuardInputs
import com.shabab.rubidium.ui.lab.tests.buildSattoloRing
import com.shabab.rubidium.ui.lab.tests.computeIops
import com.shabab.rubidium.ui.lab.tests.computeNormalizedCpuScore
import com.shabab.rubidium.ui.lab.tests.computeThrottlePct
import com.shabab.rubidium.ui.lab.tests.decidePerformanceGuard
import com.shabab.rubidium.ui.lab.tests.isSingleCycleRing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** W3.5 — pure performance math + guard decision table. */
class PerformanceGuardTest {

    // -- Guard decision table (W3.5 acceptance check 5) --------------------

    @Test
    fun `battery below 20 percent and not charging is refused`() {
        val decision = decidePerformanceGuard(
            PerformanceGuardInputs(batteryPct = 19, isCharging = false, isThermalSevereOrHigher = false)
        )
        assertTrue(decision is PerformanceGuardDecision.Refuse)
        assertEquals("Battery too low", (decision as PerformanceGuardDecision.Refuse).note)
    }

    @Test
    fun `battery at 0 percent unplugged is refused, 20 percent is allowed`() {
        assertTrue(
            decidePerformanceGuard(
                PerformanceGuardInputs(batteryPct = 0, isCharging = false, isThermalSevereOrHigher = false)
            ) is PerformanceGuardDecision.Refuse
        )
        assertEquals(
            PerformanceGuardDecision.Allow,
            decidePerformanceGuard(
                PerformanceGuardInputs(batteryPct = 20, isCharging = false, isThermalSevereOrHigher = false)
            )
        )
    }

    @Test
    fun `battery below 20 percent while charging is allowed`() {
        assertEquals(
            PerformanceGuardDecision.Allow,
            decidePerformanceGuard(
                PerformanceGuardInputs(batteryPct = 15, isCharging = true, isThermalSevereOrHigher = false)
            )
        )
    }

    @Test
    fun `thermal SEVERE or higher refuses even on a full battery`() {
        val decision = decidePerformanceGuard(
            PerformanceGuardInputs(batteryPct = 90, isCharging = false, isThermalSevereOrHigher = true)
        )
        assertTrue(decision is PerformanceGuardDecision.Refuse)
    }

    @Test
    fun `healthy phone is allowed`() {
        assertEquals(
            PerformanceGuardDecision.Allow,
            decidePerformanceGuard(
                PerformanceGuardInputs(batteryPct = 80, isCharging = false, isThermalSevereOrHigher = false)
            )
        )
    }

    // -- Score normalization -------------------------------------------------

    @Test
    fun `score is mean ops times 18 plus threads times 25`() {
        // mean 1000 ops/s on 8 threads -> 1000*18 + 8*25 = 18200.
        assertEquals(18_200, computeNormalizedCpuScore(listOf(1000f, 1000f, 1000f), 8))
        assertEquals(18_025, computeNormalizedCpuScore(listOf(1000f), 1))
        assertEquals(0, computeNormalizedCpuScore(emptyList(), 8))
        assertEquals(1, computeNormalizedCpuScore(listOf(0f), 1))
    }

    @Test
    fun `score grows with threads at identical per-core speed`() {
        val single = computeNormalizedCpuScore(listOf(500f), 1)
        val multi = computeNormalizedCpuScore(listOf(500f), 8)
        assertTrue(multi > single)
    }

    // -- Sattolo permutation validity ----------------------------------------

    @Test
    fun `Sattolo ring is a single cycle for several sizes and seeds`() {
        for (size in listOf(2, 3, 17, 1_000)) {
            for (seed in listOf(1, 42, 0x13579BDF)) {
                val ring = buildSattoloRing(size, Random(seed))
                assertTrue("size=$size seed=$seed", isSingleCycleRing(ring))
            }
        }
    }

    @Test
    fun `identity ring is a single cycle only for size 1, plain shuffle can split`() {
        // Sanity for the validator itself: an identity permutation of size 4
        // is four 1-cycles, not one cycle.
        assertFalse(isSingleCycleRing(longArrayOf(0, 1, 2, 3)))
        assertFalse(isSingleCycleRing(longArrayOf(1, 0, 3, 2)))
        assertTrue(isSingleCycleRing(longArrayOf(1, 2, 3, 0)))
    }

    @Test
    fun `Sattolo ring is a permutation of 0 until size`() {
        val ring = buildSattoloRing(10_000, Random(7))
        assertEquals((0 until 10_000).map { it.toLong() }, ring.sorted())
    }

    // -- Throttle % math -------------------------------------------------------

    @Test
    fun `throttle is 100 times one minus late over early, clamped`() {
        assertEquals(25f, computeThrottlePct(1000f, 750f), 0.001f)
        assertEquals(0f, computeThrottlePct(1000f, 1000f), 0.001f)
        assertEquals(0f, computeThrottlePct(1000f, 1200f), 0.001f) // faster late: no throttle
        assertEquals(100f, computeThrottlePct(1000f, 0f), 0.001f)
        assertEquals(0f, computeThrottlePct(0f, 0f), 0.001f) // no data
        assertEquals(40f, computeThrottlePct(1000f, 600f), 0.001f) // the 40% verdict line
    }

    // -- IOPS calc -------------------------------------------------------------

    @Test
    fun `IOPS is ops per elapsed second`() {
        assertEquals(1000L, computeIops(5000L, 5000L))
        assertEquals(200L, computeIops(1000L, 5000L))
        assertEquals(0L, computeIops(0L, 5000L))
        assertEquals(0L, computeIops(1000L, 0L))
    }
}
