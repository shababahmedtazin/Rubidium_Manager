package com.shabab.rubidium

import com.shabab.rubidium.data.power.ShellExecutor
import com.shabab.rubidium.data.power.ShellResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.1 — ShellExecutor: exit codes, timeout, 1 MB cap, start failure. */
class ShellExecutorTest {

    @Test
    fun echoReturnsStdoutAndZero() {
        val result = ShellExecutor.exec(listOf("/bin/echo", "hello"))
        assertEquals(0, result.exitCode)
        assertEquals("hello\n", result.stdout)
        assertEquals("", result.stderr)
        assertTrue(result.isSuccess)
    }

    @Test
    fun failingCommandReportsNonZeroExit() {
        val result = ShellExecutor.exec(listOf("/bin/false"))
        assertFalse(result.isSuccess)
        assertTrue(result.exitCode != 0)
    }

    @Test
    fun stderrIsCapturedSeparately() {
        // `ls` on a missing path writes to stderr and exits non-zero.
        val result = ShellExecutor.exec(listOf("/bin/ls", "/definitely/not/here"))
        assertFalse(result.isSuccess)
        assertTrue(result.stderr.isNotBlank())
        assertEquals("", result.stdout)
    }

    @Test
    fun timeoutKillsAndReportsMinusOne() {
        val result = ShellExecutor.exec(
            listOf("/bin/sleep", "30"),
            timeoutMs = 300L
        )
        assertEquals(-1, result.exitCode)
        assertTrue(result.stderr.contains("timed out after 300ms"))
    }

    @Test
    fun outputIsCappedAtOneMegabyte() {
        // `head -c 3000000 /dev/zero` produces 3 MB of NUL bytes.
        // Once we stop reading at the 1 MB cap, head dies of SIGPIPE
        // (exit 141 = 128 + 13) — that is the cap working, not a bug:
        // the producer cannot push more than we consume.
        val result = ShellExecutor.exec(
            listOf("/usr/bin/head", "-c", "3000000", "/dev/zero"),
            maxOutputBytes = 1_048_576
        )
        assertTrue(result.exitCode == 0 || result.exitCode == 141)
        assertTrue(result.stdout.toByteArray(Charsets.UTF_8).size <= 1_048_576 + 100)
        assertTrue(result.stdout.contains("[output truncated at 1 MB]"))
    }

    @Test
    fun smallOutputIsNotTruncated() {
        val result = ShellExecutor.exec(listOf("/usr/bin/seq", "1", "10"))
        assertEquals(0, result.exitCode)
        assertEquals("1\n2\n3\n4\n5\n6\n7\n8\n9\n10\n", result.stdout)
        assertFalse(result.stdout.contains("truncated"))
    }

    @Test
    fun missingBinaryReportsTransportFailure() {
        val result = ShellExecutor.exec(listOf("/definitely/not/a/binary"))
        assertEquals(-1, result.exitCode)
        assertTrue(result.stderr.contains("failed to start"))
    }

    @Test
    fun emptyArgvRejected() {
        try {
            ShellExecutor.exec(emptyList())
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("argv must not be empty"))
        }
    }

    @Test
    fun summaryIsOneLine() {
        assertEquals("exit=0", ShellResult(0, "ok\n", "").summary())
        assertEquals("exit=1", ShellResult(1, "", "").summary())
        assertEquals(
            "exit=1: No such file or directory",
            ShellResult(1, "", "No such file or directory\nsecond line").summary()
        )
        assertEquals(
            "exit=-1: x",
            ShellResult.transportFailure("x").summary()
        )
    }
}
