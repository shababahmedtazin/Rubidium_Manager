package com.shabab.rubidium

import com.shabab.rubidium.data.real.usage.BatteryScoring
import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryScoringTest {

    @Test
    fun scoreWeightsForegroundServiceAtHalf() {
        assertEquals(1_500L, BatteryScoring.score(1_000L, 1_000L))
        assertEquals(1_000L, BatteryScoring.score(1_000L, 0L))
        assertEquals(500L, BatteryScoring.score(0L, 1_000L))
        assertEquals(0L, BatteryScoring.score(0L, 0L))
        assertEquals(0L, BatteryScoring.score(-100L, -100L))
    }

    @Test
    fun sharesSumTo100() {
        val shares = BatteryScoring.shares(mapOf("a" to 3_000L, "b" to 1_000L))
        assertEquals(75f, shares["a"]!!, 0.001f)
        assertEquals(25f, shares["b"]!!, 0.001f)
    }

    @Test
    fun sharesAreZeroWhenNothingRan() {
        val shares = BatteryScoring.shares(mapOf("a" to 0L, "b" to 0L))
        assertEquals(0f, shares["a"]!!, 0.001f)
        assertEquals(0f, shares["b"]!!, 0.001f)
        assertEquals(emptyMap<String, Float>(), BatteryScoring.shares(emptyMap()))
    }

    @Test
    fun dailySharesPerDay() {
        val series = BatteryScoring.dailyShares(
            listOf(
                mapOf("a" to 3_000L, "b" to 1_000L),
                mapOf("a" to 0L, "b" to 0L),
                mapOf("a" to 1_000L)
            )
        )
        assertEquals(listOf(75f, 0f, 100f), series["a"])
        assertEquals(listOf(25f, 0f, 0f), series["b"])
    }
}
