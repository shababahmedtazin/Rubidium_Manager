package com.shabab.rubidium

import com.shabab.rubidium.data.power.PidOfParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.4 — `pidof` output parser. */
class PidOfParserTest {

    @Test
    fun parseSinglePid() {
        assertEquals(listOf(1234), PidOfParser.parse("1234"))
        assertEquals(listOf(1234), PidOfParser.parse("1234\n"))
    }

    @Test
    fun parseMultiplePidsSpaceSeparated() {
        assertEquals(listOf(1234, 5678), PidOfParser.parse("1234 5678"))
        assertEquals(listOf(1234, 5678), PidOfParser.parse("  1234   5678  \n"))
    }

    @Test
    fun parseEmptyMeansNotRunning() {
        assertTrue(PidOfParser.parse("").isEmpty())
        assertTrue(PidOfParser.parse("   \n").isEmpty())
    }

    @Test
    fun parseSkipsInvalidTokens() {
        assertEquals(listOf(1234), PidOfParser.parse("1234 abc 0 -5"))
        assertEquals(listOf(1234), PidOfParser.parse("1234 1234"))
    }
}
