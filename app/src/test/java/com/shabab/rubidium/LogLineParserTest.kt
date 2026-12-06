package com.shabab.rubidium

import com.shabab.rubidium.data.power.LOGCAT_EXPORT_WARNING
import com.shabab.rubidium.data.power.LogLevel
import com.shabab.rubidium.data.power.LogLineParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.4 — threadtime parser: fields, odd tags, banners, continuations. */
class LogLineParserTest {

    @Test
    fun parseBasicThreadtimeLine() {
        val line = LogLineParser.parseLine(
            "12-06 08:54:28.123  1234  1234 D MyApp: something happened"
        )!!
        assertEquals(12, line.month)
        assertEquals(6, line.day)
        assertEquals(8, line.hour)
        assertEquals(54, line.minute)
        assertEquals(28, line.second)
        assertEquals(123, line.millis)
        assertEquals(1234, line.pid)
        assertEquals(1234, line.tid)
        assertEquals(LogLevel.DEBUG, line.level)
        assertEquals("MyApp", line.tag)
        assertEquals("something happened", line.message)
    }

    @Test
    fun parsePaddedTagAndMessageWithColons() {
        // Real logcat pads the tag with spaces before the colon,
        // and the message itself may contain ": ".
        val line = LogLineParser.parseLine(
            "07-26 13:37:02.010  3062  3062 E MyApp   : java.lang.IllegalStateException: not attached"
        )!!
        assertEquals("MyApp", line.tag)
        assertEquals(
            "java.lang.IllegalStateException: not attached",
            line.message
        )
        assertEquals(LogLevel.ERROR, line.level)
    }

    @Test
    fun parseTagWithSpaces() {
        // A tag may contain spaces up to the first ": ".
        val line = LogLineParser.parseLine(
            "12-06 08:54:28.123  1234  1234 I My Tag: hello"
        )!!
        assertEquals("My Tag", line.tag)
        assertEquals("hello", line.message)
    }

    @Test
    fun parseTagWithColonInside() {
        // First ": " wins: a tag "a:b" keeps its colon.
        val line = LogLineParser.parseLine(
            "12-06 08:54:28.123  1234  1234 W a:b: msg"
        )!!
        assertEquals("a:b", line.tag)
        assertEquals("msg", line.message)
    }

    @Test
    fun parseNoColonKeepsTagEmptyMessage() {
        val line = LogLineParser.parseLine(
            "12-06 08:54:28.123  1234  1234 I OddTag"
        )!!
        assertEquals("OddTag", line.tag)
        assertEquals("", line.message)
    }

    @Test
    fun parseAllLevels() {
        for ((letter, level) in mapOf(
            'V' to LogLevel.VERBOSE,
            'D' to LogLevel.DEBUG,
            'I' to LogLevel.INFO,
            'W' to LogLevel.WARN,
            'E' to LogLevel.ERROR,
            'F' to LogLevel.FATAL
        )) {
            val line = LogLineParser.parseLine(
                "12-06 08:54:28.123  1  1 $letter T: m"
            )!!
            assertEquals(level, line.level)
        }
    }

    @Test
    fun invalidLinesReturnNull() {
        assertNull(LogLineParser.parseLine(""))
        assertNull(LogLineParser.parseLine("   "))
        assertNull(LogLineParser.parseLine("--------- beginning of main"))
        assertNull(LogLineParser.parseLine("--------- switch to system"))
        assertNull(LogLineParser.parseLine("logcat: Unexpected EOF!"))
        // Impossible timestamps are not records.
        assertNull(LogLineParser.parseLine("13-40 25:61:61.999  1  1 I T: m"))
        assertNull(LogLineParser.parseLine("12-06 08:54:28.123  1  1 X T: m"))
        // Brief format (no timestamp) is not threadtime.
        assertNull(LogLineParser.parseLine("I/MyActivity( 1557): hello"))
        // A message that merely echoes a date line.
        assertNull(LogLineParser.parseLine("12-06 08:54:28.123 not a log line"))
    }

    @Test
    fun parseLinesFoldsMultiLineMessages() {
        val records = LogLineParser.parseLines(listOf(
            "12-06 08:54:28.123  1234  1234 E AndroidRuntime: FATAL EXCEPTION: main",
            "12-06 08:54:28.124  1234  1234 E AndroidRuntime: Process: com.example.app, PID: 1234",
            "12-06 08:54:28.125  1234  1234 E AndroidRuntime: java.lang.NullPointerException: boom",
            // A multi-line message arrives as ONE record: only the
            // first line carries a header, the rest are bare.
            "\tat com.example.MainActivity.onCreate(MainActivity.java:42)",
            "12-06 08:54:28.200  1234  1234 I Other: next record"
        ))
        // The stack-trace line has no header, so it folds into the
        // previous record instead of becoming a record of its own.
        assertEquals(4, records.size)
        assertEquals(
            "java.lang.NullPointerException: boom\n" +
                "\tat com.example.MainActivity.onCreate(MainActivity.java:42)",
            records[2].message
        )
        assertEquals("Other", records[3].tag)
    }

    @Test
    fun parseLinesSkipsBannersAndDropsOrphanContinuations() {
        val records = LogLineParser.parseLines(listOf(
            "--------- beginning of main",
            "orphan continuation with no record before it",
            "",
            "12-06 08:54:28.123  1  1 I T: first",
            "--------- switch to system",
            "logcat: Unexpected EOF!",
            "12-06 08:54:28.124  1  1 I T: second"
        ))
        assertEquals(2, records.size)
        assertEquals("first", records[0].message)
        assertEquals("second", records[1].message)
    }

    @Test
    fun exportWarningCarriesPromptPhrase() {
        assertTrue(LOGCAT_EXPORT_WARNING.contains("Logs may contain personal data"))
    }
}
