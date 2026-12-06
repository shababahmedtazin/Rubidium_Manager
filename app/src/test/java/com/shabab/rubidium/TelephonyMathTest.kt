package com.shabab.rubidium

import com.shabab.rubidium.data.real.connectivity.TelephonyMath
import org.junit.Assert.assertEquals
import org.junit.Test

/** W6.3 — telephony math: network type, SIM state, cells, bands. */
class TelephonyMathTest {

    @Test
    fun `network type label prefers the override`() {
        // Override values verified: NONE=0, LTE_CA=1, NR_NSA=3, NR_ADVANCED=5.
        assertEquals("5G NSA", TelephonyMath.networkTypeLabel(13, 3))
        assertEquals("5G NSA", TelephonyMath.networkTypeLabel(20, 5))
        assertEquals("5G SA", TelephonyMath.networkTypeLabel(20, 0))
        assertEquals("LTE+ (CA)", TelephonyMath.networkTypeLabel(13, 1))
        assertEquals("LTE", TelephonyMath.networkTypeLabel(13, 0))
        assertEquals("3G", TelephonyMath.networkTypeLabel(10, 0))
        assertEquals("2G", TelephonyMath.networkTypeLabel(2, 0))
        assertEquals("Unknown", TelephonyMath.networkTypeLabel(99, 0))
    }

    @Test
    fun `sim state labels use verified constants`() {
        assertEquals("Ready", TelephonyMath.simStateLabel(5))
        assertEquals("No SIM", TelephonyMath.simStateLabel(1))
        assertEquals("PIN required", TelephonyMath.simStateLabel(2))
        assertEquals("PUK required", TelephonyMath.simStateLabel(3))
        assertEquals("Network locked", TelephonyMath.simStateLabel(4))
        assertEquals("Not ready", TelephonyMath.simStateLabel(6))
        assertEquals("Unknown", TelephonyMath.simStateLabel(0))
    }

    @Test
    fun `data state labels`() {
        assertEquals("Connected", TelephonyMath.dataStateLabel(2))
        assertEquals("Connecting", TelephonyMath.dataStateLabel(1))
        assertEquals("Disconnected", TelephonyMath.dataStateLabel(0))
        assertEquals("Suspended", TelephonyMath.dataStateLabel(3))
    }

    @Test
    fun `cell sort puts registered first then strongest`() {
        val cells = listOf(
            TelephonyMath.CellRow(false, -70),
            TelephonyMath.CellRow(true, -95),
            TelephonyMath.CellRow(false, -60)
        )
        val sorted = TelephonyMath.sortCells(cells)
        assertEquals(listOf(true, false, false), sorted.map { it.isRegistered })
        assertEquals(-60, sorted[1].rsrpDbm)
    }

    @Test
    fun `band formatters`() {
        assertEquals("n78", TelephonyMath.formatNrBands(intArrayOf(78)))
        assertEquals("n78 + n41", TelephonyMath.formatNrBands(intArrayOf(78, 41)))
        assertEquals("—", TelephonyMath.formatNrBands(intArrayOf()))
        assertEquals("B66", TelephonyMath.formatLteBands(intArrayOf(66)))
        assertEquals("B66 + B2", TelephonyMath.formatLteBands(intArrayOf(66, 2)))
    }

    @Test
    fun `signal bars clamp`() {
        assertEquals(0, TelephonyMath.signalBars(-1))
        assertEquals(4, TelephonyMath.signalBars(9))
        assertEquals(3, TelephonyMath.signalBars(3))
    }
}
