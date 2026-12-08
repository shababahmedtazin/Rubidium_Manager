package com.shabab.rubidium

import com.shabab.rubidium.data.power.LogFilter
import com.shabab.rubidium.data.power.LogFilterPresets
import com.shabab.rubidium.data.power.LogLevel
import com.shabab.rubidium.data.power.LogLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.4 — logcat filter predicates + crash-chip presets. */
class LogFilterTest {

    private fun line(
        level: LogLevel = LogLevel.INFO,
        pid: Int = 100,
        tag: String = "MyApp",
        message: String = "hello world"
    ) = LogLine(
        month = 12, day = 6, hour = 8, minute = 54, second = 28,
        millis = 0, pid = pid, tid = pid, level = level,
        tag = tag, message = message
    )

    @Test
    fun emptyFilterMatchesEverything() {
        val filter = LogFilter()
        assertTrue(filter.matches(line(level = LogLevel.VERBOSE)))
        assertTrue(filter.matches(line(level = LogLevel.FATAL)))
    }

    @Test
    fun minLevelIsAFloor() {
        val filter = LogFilter(minLevel = LogLevel.WARN)
        assertFalse(filter.matches(line(level = LogLevel.VERBOSE)))
        assertFalse(filter.matches(line(level = LogLevel.DEBUG)))
        assertFalse(filter.matches(line(level = LogLevel.INFO)))
        assertTrue(filter.matches(line(level = LogLevel.WARN)))
        assertTrue(filter.matches(line(level = LogLevel.ERROR)))
        assertTrue(filter.matches(line(level = LogLevel.FATAL)))
    }

    @Test
    fun tagContainsIsCaseInsensitive() {
        val filter = LogFilter(tagContains = "androidruntime")
        assertTrue(filter.matches(line(tag = "AndroidRuntime")))
        assertFalse(filter.matches(line(tag = "ActivityManager")))
        // Blank means no filter.
        assertTrue(LogFilter(tagContains = "  ").matches(line(tag = "Anything")))
    }

    @Test
    fun messageContainsIsCaseInsensitive() {
        val filter = LogFilter(messageContains = "TIMEOUT")
        assertTrue(filter.matches(line(message = "Upload failed: timeout after 30s")))
        assertFalse(filter.matches(line(message = "Upload ok")))
    }

    @Test
    fun messageRegexValidatedAndApplied() {
        assertNull(LogFilter.validateMessageRegex(""))
        assertNull(LogFilter.validateMessageRegex("  "))
        assertNull(LogFilter.validateMessageRegex("([unclosed"))
        val regex = LogFilter.validateMessageRegex("PID: \\d+")!!
        val filter = LogFilter(messageRegex = regex)
        assertTrue(filter.matches(line(message = "Process: x, PID: 1234")))
        assertFalse(filter.matches(line(message = "Process: x, PID: none")))
    }

    @Test
    fun pidFilterRestrictsToProcess() {
        val filter = LogFilter(pids = setOf(100, 200))
        assertTrue(filter.matches(line(pid = 100)))
        assertTrue(filter.matches(line(pid = 200)))
        assertFalse(filter.matches(line(pid = 300)))
    }

    @Test
    fun conditionsCombineWithAnd() {
        val filter = LogFilter(
            minLevel = LogLevel.ERROR,
            tagContains = "app",
            pids = setOf(100)
        )
        assertTrue(filter.matches(line(level = LogLevel.ERROR, pid = 100)))
        assertFalse(filter.matches(line(level = LogLevel.INFO, pid = 100)))
        assertFalse(filter.matches(line(level = LogLevel.ERROR, pid = 200)))
        assertFalse(filter.matches(line(level = LogLevel.ERROR, pid = 100, tag = "System")))
    }

    @Test
    fun crashesChipMatchesCrashStreamOnly() {
        val filter = LogFilterPresets.crashes()
        // The FATAL EXCEPTION header line.
        assertTrue(filter.matches(line(
            level = LogLevel.ERROR, tag = "AndroidRuntime",
            message = "FATAL EXCEPTION: main"
        )))
        // Stack-trace lines: same tag, no header text.
        assertTrue(filter.matches(line(
            level = LogLevel.ERROR, tag = "AndroidRuntime",
            message = "\tat com.example.MainActivity.onCreate(MainActivity.java:42)"
        )))
        // A FATAL EXCEPTION under another tag is still a crash.
        assertTrue(filter.matches(line(
            level = LogLevel.ERROR, tag = "SomethingElse",
            message = "FATAL EXCEPTION: main"
        )))
        // But an Error line from another tag without the header is not.
        assertFalse(filter.matches(line(
            level = LogLevel.ERROR, tag = "MyApp",
            message = "Upload failed"
        )))
        // And a non-error AndroidRuntime line is not a crash.
        assertFalse(filter.matches(line(
            level = LogLevel.INFO, tag = "AndroidRuntime",
            message = "FATAL EXCEPTION: main"
        )))
    }

    @Test
    fun anrChipMatchesAnrPhrase() {
        val filter = LogFilterPresets.anr()
        assertTrue(filter.matches(line(
            tag = "ActivityManager",
            message = "ANR in com.example.app (Reason: Input dispatching timed out)"
        )))
        assertFalse(filter.matches(line(message = "App started")))
    }

    @Test
    fun rubidiumChipMatchesOwnPidOnly() {
        val filter = LogFilterPresets.rubidium(ownPid = 1234)
        assertTrue(filter.matches(line(pid = 1234)))
        assertFalse(filter.matches(line(pid = 1235)))
        try {
            LogFilterPresets.rubidium(ownPid = 0)
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("ownPid"))
        }
    }
}
