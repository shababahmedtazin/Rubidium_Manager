package com.shabab.rubidium

import com.shabab.rubidium.domain.home.SuggestionSnooze
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.5 — suggestion snooze (7 days per id): encode/decode round-trip,
 * expiry pruning, and the per-id check the rules use. Run on the PC via
 * Gradle, or on this VM via ~/workspace/rb-w9-check/w95/run-w95-tests.sh.
 */
class SuggestionSnoozeTest {

    private val now = 1_760_000_000_000L

    @Test
    fun `snooze lasts exactly seven days`() {
        assertEquals(
            7L * 24L * 60L * 60L * 1000L,
            SuggestionSnooze.SNOOZE_DURATION_MS
        )
        assertEquals(now + SuggestionSnooze.SNOOZE_DURATION_MS, SuggestionSnooze.snoozeUntil(now))
    }

    @Test
    fun `encode decode round trip keeps per-id entries`() {
        val map = mapOf(
            "usb_debugging_on" to now + 1_000L,
            "storage_over_85" to now + 2_000L
        )
        assertEquals(map, SuggestionSnooze.decode(SuggestionSnooze.encode(map)))
    }

    @Test
    fun `decode of blank or corrupt text is empty, never a crash`() {
        assertEquals(emptyMap<String, Long>(), SuggestionSnooze.decode(null))
        assertEquals(emptyMap<String, Long>(), SuggestionSnooze.decode(""))
        assertEquals(emptyMap<String, Long>(), SuggestionSnooze.decode("not json"))
    }

    @Test
    fun `pruneExpired drops only entries at or before now`() {
        val map = mapOf(
            "expired" to now,
            "old" to now - 1L,
            "live" to now + 1L
        )
        assertEquals(mapOf("live" to now + 1L), SuggestionSnooze.pruneExpired(map, now))
    }

    @Test
    fun `isSnoozed is per id and flips at expiry`() {
        val map = mapOf("usb_debugging_on" to now + 60_000L)
        assertTrue(SuggestionSnooze.isSnoozed(map, "usb_debugging_on", now))
        assertFalse(SuggestionSnooze.isSnoozed(map, "storage_over_85", now))
        assertFalse(SuggestionSnooze.isSnoozed(map, "usb_debugging_on", now + 60_000L))
        assertFalse(SuggestionSnooze.isSnoozed(map, "usb_debugging_on", now + 60_001L))
    }
}
