package com.shabab.rubidium

import com.shabab.rubidium.data.real.usage.ForegroundEvent
import com.shabab.rubidium.data.real.usage.ForegroundPairing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundPairingTest {

    companion object {
        const val START: Long = 0L
        const val END: Long = 10_000L
        const val CHROME: String = "com.android.chrome"
        const val YOUTUBE: String = "com.google.android.youtube"
    }

    private fun fg(pkg: String, at: Long) = ForegroundEvent(at, pkg, true)
    private fun bg(pkg: String, at: Long) = ForegroundEvent(at, pkg, false)

    @Test
    fun simplePair() {
        val out = ForegroundPairing.pairForegroundMs(
            listOf(fg(CHROME, 1_000), bg(CHROME, 5_000)), START, END
        )
        assertEquals(mapOf(CHROME to 4_000L), out)
    }

    @Test
    fun startInForegroundCountsFromWindowStart() {
        // First event is a background: the app was already foreground.
        val out = ForegroundPairing.pairForegroundMs(
            listOf(bg(CHROME, 5_000)), START, END
        )
        assertEquals(mapOf(CHROME to 5_000L), out)
    }

    @Test
    fun missingPauseCountsToWindowEnd() {
        val out = ForegroundPairing.pairForegroundMs(
            listOf(fg(CHROME, 8_000)), START, END
        )
        assertEquals(mapOf(CHROME to 2_000L), out)
    }

    @Test
    fun duplicateForegroundIgnored() {
        val out = ForegroundPairing.pairForegroundMs(
            listOf(fg(CHROME, 1_000), fg(CHROME, 2_000), bg(CHROME, 5_000)), START, END
        )
        assertEquals(mapOf(CHROME to 4_000L), out)
    }

    @Test
    fun duplicateBackgroundIgnored() {
        val out = ForegroundPairing.pairForegroundMs(
            listOf(fg(CHROME, 1_000), bg(CHROME, 3_000), bg(CHROME, 5_000)), START, END
        )
        assertEquals(mapOf(CHROME to 2_000L), out)
    }

    @Test
    fun eventsClampedToWindow() {
        val out = ForegroundPairing.pairForegroundMs(
            listOf(fg(CHROME, 500), bg(CHROME, 3_000)), 1_000, END
        )
        assertEquals(mapOf(CHROME to 2_000L), out)
    }

    @Test
    fun twoPackagesIndependentAndUnsorted() {
        val out = ForegroundPairing.pairForegroundMs(
            listOf(
                bg(YOUTUBE, 6_000),
                fg(CHROME, 1_000),
                bg(CHROME, 2_000),
                fg(YOUTUBE, 3_000)
            ),
            START, END
        )
        assertEquals(mapOf(CHROME to 1_000L, YOUTUBE to 3_000L), out)
    }

    @Test
    fun emptyInEmptyOut() {
        assertTrue(ForegroundPairing.pairForegroundMs(emptyList(), START, END).isEmpty())
    }

    @Test
    fun backgroundOnlyAfterClosedPairIsIgnored() {
        val out = ForegroundPairing.pairForegroundMs(
            listOf(
                bg(CHROME, 1_000), // start-in-foreground: 1000
                fg(CHROME, 3_000),
                bg(CHROME, 4_000), // +1000
                bg(CHROME, 9_000) // duplicate, ignored
            ),
            START, END
        )
        assertEquals(mapOf(CHROME to 2_000L), out)
    }
}
