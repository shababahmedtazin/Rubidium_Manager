package com.shabab.rubidium

import com.shabab.rubidium.data.power.DUMPSYS_EXPORT_WARNING
import com.shabab.rubidium.data.power.LOGCAT_EXPORT_WARNING
import com.shabab.rubidium.data.power.LogBuffer
import com.shabab.rubidium.data.power.LogLevel
import com.shabab.rubidium.data.power.LogLine
import com.shabab.rubidium.data.power.LogcatRepository
import com.shabab.rubidium.ui.power.buildDumpsysExportText
import com.shabab.rubidium.ui.power.findTextMatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W11.4 UI slice — unit tests for the genuinely new pure code this
 * slice adds: the [LogcatRepository] export/argv helpers and the
 * Dumpsys search/export helpers in DumpsysViewModel.kt. The
 * ViewModels and screens themselves are Android/Compose and are
 * verified by the kotlinc checks (data check 0 errors, UI check
 * cascade-only), not here.
 */
class LogcatUiTest {

    private fun sampleLine(
        tag: String = "MyApp",
        message: String = "hello",
        level: LogLevel = LogLevel.DEBUG,
        pid: Int = 1234
    ) = LogLine(
        month = 12, day = 6, hour = 8, minute = 54, second = 28, millis = 123,
        pid = pid, tid = 1234, level = level, tag = tag, message = message
    )

    // -- LogcatRepository.snapshotArgs ------------------------------

    @Test
    fun snapshotArgsAreTheDocumentedSnapshotForm() {
        assertEquals(
            listOf("-d", "-t", "1000", "-v", "threadtime", "-b", "main"),
            LogcatRepository.snapshotArgs(LogBuffer.MAIN, 1000)
        )
        assertEquals(
            listOf("-d", "-t", "500", "-v", "threadtime", "-b", "radio"),
            LogcatRepository.snapshotArgs(LogBuffer.RADIO, 500)
        )
    }

    @Test
    fun snapshotArgsCoverEveryBuffer() {
        for (buffer in LogBuffer.entries) {
            val args = LogcatRepository.snapshotArgs(buffer, 100)
            assertEquals(buffer.bufferName, args.last())
            assertTrue("-d" in args && "-v" in args && "threadtime" in args)
        }
    }

    @Test
    fun snapshotArgsCoerceTheCountIntoTheValidatorRange() {
        // 0 and 10001 would both be rejected by the validator.
        assertEquals("1", LogcatRepository.snapshotArgs(LogBuffer.MAIN, 0)[2])
        assertEquals("10000", LogcatRepository.snapshotArgs(LogBuffer.MAIN, 10001)[2])
        assertEquals("1", LogcatRepository.snapshotArgs(LogBuffer.MAIN, -5)[2])
    }

    // -- LogcatRepository.formatLogLine -----------------------------

    @Test
    fun formatLogLineRebuildsThreadtimeText() {
        assertEquals(
            "12-06 08:54:28.123  1234  1234 D MyApp: hello",
            LogcatRepository.formatLogLine(sampleLine())
        )
    }

    @Test
    fun formatLogLineKeepsMultiLineMessages() {
        val line = sampleLine(message = "FATAL EXCEPTION\njava.lang.RuntimeException")
        val formatted = LogcatRepository.formatLogLine(line)
        assertTrue(formatted.startsWith("12-06 08:54:28.123"))
        assertTrue("FATAL EXCEPTION\njava.lang.RuntimeException" in formatted)
    }

    @Test
    fun formatLogLineZeroPadsSingleDigitFields() {
        val line = sampleLine().copy(month = 1, day = 2, hour = 3, minute = 4, second = 5, millis = 6)
        assertTrue(LogcatRepository.formatLogLine(line).startsWith("01-02 03:04:05.006"))
    }

    // -- LogcatRepository.buildExportText ---------------------------

    @Test
    fun exportTextCarriesTheWarningHeaderAndLines() {
        val text = LogcatRepository.buildExportText(
            listOf(sampleLine(), sampleLine(tag = "Other", message = "second"))
        )
        assertTrue(text.startsWith("# Rubidium logcat export\n"))
        assertTrue("# $LOGCAT_EXPORT_WARNING\n" in text)
        assertTrue("# 2 lines\n" in text)
        assertTrue("MyApp: hello" in text)
        assertTrue("Other: second" in text)
    }

    @Test
    fun exportTextWarningContainsThePromptPhrase() {
        assertTrue("Logs may contain personal data" in LOGCAT_EXPORT_WARNING)
        val text = LogcatRepository.buildExportText(emptyList())
        assertTrue("Logs may contain personal data" in text)
        assertTrue("# 0 lines\n" in text)
    }

    // -- findTextMatches (DumpsysViewModel.kt) ----------------------

    @Test
    fun findTextMatchesReturnsLineIndicesCaseInsensitive() {
        val lines = listOf("Battery level: 80", "unrelated", "LEVEL low", "Level again")
        assertEquals(listOf(0, 2, 3), findTextMatches(lines, "level"))
    }

    @Test
    fun findTextMatchesBlankQueryMatchesNothing() {
        val lines = listOf("anything", "at all")
        assertEquals(emptyList<Int>(), findTextMatches(lines, ""))
        assertEquals(emptyList<Int>(), findTextMatches(lines, "   "))
    }

    @Test
    fun findTextMatchesEmptyOutputMatchesNothing() {
        assertEquals(emptyList<Int>(), findTextMatches(emptyList(), "battery"))
    }

    @Test
    fun findTextMatchesIsSubstringBased() {
        // "mem" matches "meminfo" — the viewer searches substrings,
        // not whole words.
        assertEquals(listOf(0), findTextMatches(listOf("dumpsys meminfo"), "mem"))
    }

    // -- buildDumpsysExportText (DumpsysViewModel.kt) ---------------

    @Test
    fun dumpsysExportCarriesTheWarningHeaderAndCommand() {
        val text = buildDumpsysExportText(
            service = "battery", args = emptyList(),
            truncated = false, text = "level: 80"
        )
        assertTrue(text.startsWith("# Rubidium dumpsys export: dumpsys battery\n"))
        assertTrue("# $DUMPSYS_EXPORT_WARNING\n" in text)
        assertTrue("dumpsys can include account names and device identifiers" in text)
        assertTrue("level: 80" in text)
        assertTrue("# Output truncated at 5 MB: false" in text)
        assertFalse("Output truncated — showing" in text)
    }

    @Test
    fun dumpsysExportNamesArgsAndTruncation() {
        val text = buildDumpsysExportText(
            service = "activity", args = listOf("processes"),
            truncated = true, text = "first line"
        )
        assertTrue("dumpsys activity processes" in text)
        assertTrue("# Output truncated at 5 MB: true" in text)
        assertTrue("first line" in text)
    }
}
