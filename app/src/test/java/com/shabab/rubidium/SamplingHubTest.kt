package com.shabab.rubidium

import com.shabab.rubidium.data.real.SamplingHub
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W3.2 — the shared ticker. The hub runs on the test scope with a
 * virtual clock (testScheduler.currentTime), so advanceTimeBy drives
 * the ticker exactly like real time would on a device.
 */
class SamplingHubTest {

    @Test
    fun `ticks emit immediately then once per interval`() = runTest {
        val hub = SamplingHub(backgroundScope) { testScheduler.currentTime }
        val received = mutableListOf<Long>()
        val job = launch { hub.ticks(100).collect { received += it } }
        runCurrent()
        assertEquals(listOf(0L), received)
        advanceTimeBy(350)
        // 0 immediately, then ticks at 100, 200, 300.
        assertTrue("expected >= 4 ticks, got $received", received.size >= 4)
        assertEquals(0L, received.first())
        job.cancel()
        runCurrent()
        assertEquals(0, hub.activeSubscribers)
    }

    @Test
    fun `two subscribers share one ticker and refcount to zero`() = runTest {
        val hub = SamplingHub(backgroundScope) { testScheduler.currentTime }
        val job1 = launch { hub.ticks(100).collect {} }
        val job2 = launch { hub.ticks(200).collect {} }
        runCurrent()
        assertEquals(2, hub.activeSubscribers)
        job1.cancel()
        runCurrent()
        assertEquals(1, hub.activeSubscribers)
        job2.cancel()
        runCurrent()
        assertEquals(0, hub.activeSubscribers)
    }
}
