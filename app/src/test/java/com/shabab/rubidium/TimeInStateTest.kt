package com.shabab.rubidium

import com.shabab.rubidium.data.real.cpu.TimeInState
import com.shabab.rubidium.data.real.cpu.TisBaseline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * W3.2 — pure time-in-state logic. The reader itself needs sysfs +
 * DataStore (device), but the parse/codec/diff math is fully covered
 * here, including the reboot-invalidates-baseline rule.
 */
class TimeInStateTest {

    @Test
    fun `parse time_in_state lines into MHz to seconds`() {
        val parsed = TimeInState.parseTimeInState(
            "403000 12345\n1804000 67890\nbad line\n2400000 100\n"
        )
        // One tick is 10 ms, so seconds = ticks / 100.
        assertEquals(mapOf(403 to 123L, 1804 to 678L, 2400 to 1L), parsed)
    }

    @Test
    fun `baseline round trip and reboot invalidation`() {
        val encoded = TisBaseline.encode(3, 1_000_000L, mapOf(403 to 100L, 1804 to 50L))
        val decoded = TisBaseline.decode(encoded, 3)
        assertEquals(3, decoded?.bootCount)
        assertEquals(1_000_000L, decoded?.elapsedRealtimeMs)
        assertEquals(mapOf(403 to 100L, 1804 to 50L), decoded?.counters)
        // A reboot (different boot count) invalidates the baseline.
        assertNull(TisBaseline.decode(encoded, 4))
        assertNull(TisBaseline.decode("garbage", 3))
        assertNull(TisBaseline.decode("3|100|403:notanumber", 3))
    }

    @Test
    fun `diff never goes negative and no baseline means zero`() {
        val diff = TimeInState.diffCounters(mapOf(403 to 10L), mapOf(403 to 20L))
        assertEquals(mapOf(403 to 0L), diff)
        assertEquals(
            mapOf(403 to 0L, 1804 to 0L),
            TimeInState.diffCounters(mapOf(403 to 5L, 1804 to 7L), null)
        )
        assertEquals(
            mapOf(403 to 30L),
            TimeInState.diffCounters(mapOf(403 to 100L), mapOf(403 to 70L))
        )
    }

    @Test
    fun `idle is elapsed minus tracked, clamped at zero`() {
        assertEquals(30L, TimeInState.idleSeconds(100L, 70L))
        assertEquals(0L, TimeInState.idleSeconds(50L, 70L))
    }
}
