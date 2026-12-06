package com.shabab.rubidium

import com.shabab.rubidium.data.real.connectivity.ConnectivityMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W6.6 — connectivity-test math: ping stats, emergency blocker, UID mask. */
class ConnectivityMathTest {

    @Test
    fun `ping stats from ten samples`() {
        val stats = ConnectivityMath.pingStats(
            listOf(20, 22, 19, 25, 21, 20, 23, null, 21, 22)
        )
        assertEquals(10, stats.sent)
        assertEquals(9, stats.received)
        assertEquals(19, stats.minMs)
        assertEquals(21, stats.avgMs)
        assertEquals(25, stats.maxMs)
        assertEquals(10, stats.lossPercent)
        // Consecutive diffs: 2,3,6,4,1,3,1,1 -> mean 21/8 = 2.
        assertEquals(2, stats.jitterMs)
    }

    @Test
    fun `ping stats all lost`() {
        val stats = ConnectivityMath.pingStats(listOf(null, null, null))
        assertEquals(100, stats.lossPercent)
        assertEquals(null, stats.minMs)
        assertEquals(null, stats.avgMs)
        assertEquals(null, stats.maxMs)
        assertEquals(null, stats.jitterMs)
    }

    @Test
    fun `ping stats single sample has zero jitter`() {
        val stats = ConnectivityMath.pingStats(listOf(42))
        assertEquals(0, stats.jitterMs)
        assertEquals(0, stats.lossPercent)
    }

    @Test
    fun `ping stats empty list`() {
        val stats = ConnectivityMath.pingStats(emptyList())
        assertEquals(0, stats.sent)
        assertEquals(0, stats.lossPercent)
    }

    @Test
    fun `emergency numbers blocked`() {
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("112"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("911"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("999"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("100"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("101"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("102"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("108"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("995"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("000"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber("+880100"))
        assertTrue(ConnectivityMath.isBlockedEmergencyNumber(" 112 "))
        assertFalse(ConnectivityMath.isBlockedEmergencyNumber("01712345678"))
        assertFalse(ConnectivityMath.isBlockedEmergencyNumber("1000"))
        assertFalse(ConnectivityMath.isBlockedEmergencyNumber(""))
    }

    @Test
    fun `tag uid masking`() {
        val uid = byteArrayOf(0x04, 0x5A.toByte(), 0xB3.toByte(), 0xA3.toByte())
        assertEquals("04:••:••:A3", ConnectivityMath.maskTagUid(uid))
        assertEquals("—", ConnectivityMath.maskTagUid(byteArrayOf()))
        assertEquals("04", ConnectivityMath.maskTagUid(byteArrayOf(0x04)))
    }
}
