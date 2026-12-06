package com.shabab.rubidium

import com.shabab.rubidium.data.power.LogLevel
import com.shabab.rubidium.data.power.LogLine
import com.shabab.rubidium.data.power.LogRingBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.4 — the 5000-line ring buffer. */
class LogRingBufferTest {

    private fun line(pid: Int) = LogLine(
        month = 12, day = 6, hour = 8, minute = 54, second = 28,
        millis = 0, pid = pid, tid = pid, level = LogLevel.INFO,
        tag = "T", message = "m$pid"
    )

    @Test
    fun defaultCapacityIs5000() {
        assertEquals(5000, LogRingBuffer.DEFAULT_CAPACITY)
        val buffer = LogRingBuffer()
        buffer.addAll((1..6000).map { line(it) })
        assertEquals(5000, buffer.size)
        assertEquals(1001, buffer.snapshot().first().pid)
        assertEquals(6000, buffer.snapshot().last().pid)
    }

    @Test
    fun holdsLinesInOrderBelowCapacity() {
        val buffer = LogRingBuffer(3)
        buffer.add(line(1))
        buffer.add(line(2))
        assertEquals(listOf(1, 2), buffer.snapshot().map { it.pid })
        assertEquals(2, buffer.size)
    }

    @Test
    fun dropsOldestWhenFull() {
        val buffer = LogRingBuffer(3)
        buffer.addAll(listOf(line(1), line(2), line(3), line(4), line(5)))
        assertEquals(listOf(3, 4, 5), buffer.snapshot().map { it.pid })
        assertEquals(3, buffer.size)
        buffer.add(line(6))
        assertEquals(listOf(4, 5, 6), buffer.snapshot().map { it.pid })
    }

    @Test
    fun addAllBeyondCapacityKeepsNewest() {
        val buffer = LogRingBuffer(3)
        buffer.addAll((1..10).map { line(it) })
        assertEquals(listOf(8, 9, 10), buffer.snapshot().map { it.pid })
    }

    @Test
    fun clearEmpties() {
        val buffer = LogRingBuffer(3)
        buffer.addAll(listOf(line(1), line(2)))
        buffer.clear()
        assertEquals(0, buffer.size)
        assertTrue(buffer.snapshot().isEmpty())
        buffer.add(line(3))
        assertEquals(listOf(3), buffer.snapshot().map { it.pid })
    }

    @Test
    fun capacityOneKeepsOnlyLatest() {
        val buffer = LogRingBuffer(1)
        buffer.add(line(1))
        buffer.add(line(2))
        assertEquals(listOf(2), buffer.snapshot().map { it.pid })
    }

    @Test
    fun capacityMustBePositive() {
        try {
            LogRingBuffer(0)
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("capacity"))
        }
    }
}
