package com.shabab.rubidium

import com.shabab.rubidium.data.real.apps.UninstallQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UninstallQueueTest {

    @Test
    fun advancesSequentiallyAndCountsProgress() {
        val queue = UninstallQueue(listOf("a", "b", "c"))
        assertEquals(3, queue.total)
        assertEquals("a", queue.peek())
        assertEquals(0, queue.doneCount)
        assertEquals(3, queue.remainingCount)

        queue.markDone("a")
        assertEquals("b", queue.peek())
        assertEquals(1, queue.doneCount)
        assertEquals(2, queue.remainingCount)

        queue.markDone("b")
        queue.markDone("c")
        assertTrue(queue.isEmpty)
        assertNull(queue.peek())
        assertEquals(3, queue.doneCount)
        assertEquals(0, queue.remainingCount)
    }

    @Test
    fun cancelKeepsRemainingPackagesForResume() {
        val queue = UninstallQueue(listOf("a", "b", "c"))
        queue.markDone("a")
        // User cancels the dialog for "b": nothing is marked done, so the
        // queue still holds "b" at the head for the Continue action.
        assertEquals(listOf("b", "c"), queue.remainingPackages())
        assertEquals("b", queue.peek())
        assertEquals(1, queue.doneCount)
        assertEquals(2, queue.remainingCount)
        assertFalse(queue.isEmpty)
    }

    @Test
    fun duplicateTargetsAreDeduped() {
        val queue = UninstallQueue(listOf("a", "b", "a", "b"))
        assertEquals(2, queue.total)
        assertEquals(listOf("a", "b"), queue.remainingPackages())
    }

    @Test
    fun markDoneOfUnknownPackageIsANoOp() {
        val queue = UninstallQueue(listOf("a"))
        queue.markDone("zzz")
        assertEquals(0, queue.doneCount)
        assertEquals(1, queue.remainingCount)
        assertEquals("a", queue.peek())
    }

    @Test
    fun emptyQueueIsEmpty() {
        val queue = UninstallQueue(emptyList())
        assertEquals(0, queue.total)
        assertTrue(queue.isEmpty)
        assertNull(queue.peek())
    }
}
