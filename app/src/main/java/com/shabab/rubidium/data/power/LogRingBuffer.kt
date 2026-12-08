package com.shabab.rubidium.data.power

/**
 * W11.4 — the Logcat viewer's ring buffer.
 *
 * The prompt fixes the capacity at 5000 lines: when full, the
 * oldest line is dropped so a live stream at ≥1000 lines/s can
 * never grow the buffer (or the memory) without bound. Pure
 * Kotlin, no coroutines — the (future) screen owns the threading
 * (stream batches arrive on a background thread; the UI reads a
 * snapshot). Not thread-safe by itself: the caller must confine
 * it to one thread or guard it, documented here so the UI slice
 * does not assume otherwise.
 */
class LogRingBuffer(private val capacity: Int = DEFAULT_CAPACITY) {

    init {
        require(capacity >= 1) { "LogRingBuffer capacity must be >= 1, got $capacity" }
    }

    private val deque = ArrayDeque<LogLine>()

    /** Number of lines currently held (0..[capacity]). */
    val size: Int get() = deque.size

    /** Adds one line, dropping the oldest when full. */
    fun add(line: LogLine) {
        if (deque.size >= capacity) deque.removeFirst()
        deque.addLast(line)
    }

    /** Adds lines in order (each may drop the oldest when full). */
    fun addAll(lines: Iterable<LogLine>) {
        for (line in lines) add(line)
    }

    /** Oldest-first copy of the held lines. */
    fun snapshot(): List<LogLine> = deque.toList()

    /** Empties the buffer (the viewer's Clear path, after `logcat -c`). */
    fun clear() {
        deque.clear()
    }

    companion object {
        /** Prompt-fixed capacity: 5000 lines. */
        const val DEFAULT_CAPACITY = 5000
    }
}
