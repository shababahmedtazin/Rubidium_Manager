package com.shabab.rubidium

import com.shabab.rubidium.data.HomeUsageStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.5 — HomeUsageStore: 30-day windowing, starter-pick gate at 5
 * opens, pins ≤ 8, recents ≤ 20. Runs on the PC via Gradle, or on this
 * VM via ~/workspace/rb-w9-check/w95/run-w95-tests.sh (in-memory mode,
 * context = null; ToolRegistry.normalizeId is a faithful stub — see
 * rb-w9-check/w95/stubs/.../ToolRegistryStub.kt — and the ids used
 * here are real registry ids, which normalize to themselves).
 */
class HomeUsageStoreTest {

    private val now = 1_760_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    private fun store() = HomeUsageStore(context = null, nowProvider = { now })

    /** Collects usageSnapshot and waits for the store to settle. */
    private fun runWithStore(block: suspend HomeUsageStore.() -> Unit) = runBlocking {
        val s = store()
        val job = launch { s.usageSnapshot.collect {} }
        delay(200)
        s.block()
        delay(300)
        job.cancel()
        s
    }

    @Test
    fun `opens older than thirty days are pruned`() {
        val s = runWithStore {
            recordOpen("tests", now - 31 * day)
            recordOpen("clean", now - 29 * day)
        }
        val snap = s.usageSnapshot.value
        assertEquals(1, snap.totalOpens)
        assertTrue(snap.records.containsKey("clean"))
        assertFalse(snap.records.containsKey("tests"))
    }

    @Test
    fun `starter picks show until five opens then stop`() {
        val s = runWithStore {
            repeat(4) { recordOpen("tests", now + it) }
        }
        var snap = s.usageSnapshot.value
        assertEquals(4, snap.totalOpens)
        assertEquals(HomeUsageStore.DEFAULT_STARTER_PICKS, snap.starterPicks)
        assertEquals(HomeUsageStore.STARTER_PICK_IDS, snap.suggestedToolIds)

        runBlocking {
            val job = launch { s.usageSnapshot.collect {} }
            delay(200)
            s.recordOpen("clean", now + 100)
            delay(300)
            job.cancel()
        }
        snap = s.usageSnapshot.value
        assertEquals(5, snap.totalOpens)
        assertTrue(snap.starterPicks.isEmpty())
        assertFalse(snap.suggestedToolIds == HomeUsageStore.STARTER_PICK_IDS)
        // Most-opened tool leads the suggested list.
        assertEquals("tests", snap.suggestedToolIds.firstOrNull())
    }

    @Test
    fun `most used orders by open count then recency`() {
        val s = runWithStore {
            recordOpen("tests", now)
            repeat(3) { recordOpen("clean", now + it) }
            recordOpen("compass", now + 10)
        }
        val snap = s.usageSnapshot.value
        assertEquals(listOf("clean", "compass", "tests"), snap.mostUsedToolIds.take(3))
    }

    @Test
    fun `pins cap at eight`() {
        val ids = listOf(
            "tests", "clean", "compass", "thermal", "backup",
            "duplicates", "screenshots", "sensors", "lab"
        )
        val s = store()
        runBlocking {
            val results = ids.map { s.pinTool(it) }
            assertEquals(listOf(true, true, true, true, true, true, true, true, false), results)
        }
        // Pins are read through the snapshot flow; the store above had
        // no collector, so read a fresh collecting run instead.
        val collected = runWithStore {
            ids.take(8).forEach { pinTool(it) }
        }
        assertEquals(8, collected.usageSnapshot.value.pinnedToolIds.size)
    }

    @Test
    fun `recents cap at twenty, newest first`() {
        val ids = listOf(
            "tests", "clean", "compass", "thermal", "backup", "duplicates",
            "screenshots", "sensors", "lab", "perf", "spec_check",
            "apk_inspector", "hidden_codes", "system_props", "sideload_audit",
            "special_access_audit", "condition_report", "buyers_report",
            "check_imei", "lux_meter", "magnet_detector"
        )
        val s = runWithStore {
            ids.forEachIndexed { i, id -> recordOpen(id, now + i) }
        }
        val recents = s.usageSnapshot.value.orderedRecents
        assertEquals(20, recents.size)
        assertEquals("magnet_detector", recents.first())
        assertFalse(recents.contains("tests"))
    }

    @Test
    fun `recordOpen normalizes the used-check resume alias`() {
        val s = runWithStore {
            recordOpen("used-check-resume", now)
        }
        val snap = s.usageSnapshot.value
        assertTrue(snap.records.containsKey("used-check"))
        assertFalse(snap.records.containsKey("used-check-resume"))
        assertEquals(listOf("used-check"), snap.orderedRecents)
    }

    @Test
    fun `clearUsage resets counts but keeps pins by default`() {
        val s = runWithStore {
            recordOpen("tests", now)
            pinTool("clean")
            clearUsage()
        }
        val snap = s.usageSnapshot.value
        assertEquals(0, snap.totalOpens)
        assertEquals(listOf("clean"), snap.pinnedToolIds)
    }
}
