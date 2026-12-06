package com.shabab.rubidium

import com.shabab.rubidium.data.real.connectivity.ConnectivityTestCriteria
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W6.6 — pass criteria for the Wi-Fi, Cellular and GPS tests. */
class ConnectivityTestCriteriaTest {

    @Test
    fun `wifi passes only with all four conditions`() {
        assertTrue(
            ConnectivityTestCriteria.wifiTestPasses(
                wifiEnabled = true, networksFound = 3, connected = true,
                rssiDbm = -70, internetReachable = true
            )
        )
        // RSSI floor: -85 passes, -86 does not.
        assertTrue(
            ConnectivityTestCriteria.wifiTestPasses(
                wifiEnabled = true, networksFound = 1, connected = true,
                rssiDbm = -85, internetReachable = true
            )
        )
        assertFalse(
            ConnectivityTestCriteria.wifiTestPasses(
                wifiEnabled = true, networksFound = 1, connected = true,
                rssiDbm = -86, internetReachable = true
            )
        )
        assertFalse(
            ConnectivityTestCriteria.wifiTestPasses(
                wifiEnabled = true, networksFound = 0, connected = true,
                rssiDbm = -70, internetReachable = true
            )
        )
        assertFalse(
            ConnectivityTestCriteria.wifiTestPasses(
                wifiEnabled = true, networksFound = 1, connected = true,
                rssiDbm = null, internetReachable = true
            )
        )
        assertFalse(
            ConnectivityTestCriteria.wifiTestPasses(
                wifiEnabled = true, networksFound = 1, connected = true,
                rssiDbm = -70, internetReachable = false
            )
        )
        assertFalse(
            ConnectivityTestCriteria.wifiTestPasses(
                wifiEnabled = false, networksFound = 1, connected = true,
                rssiDbm = -70, internetReachable = true
            )
        )
    }

    @Test
    fun `cellular passes only with sim signal and data`() {
        assertTrue(
            ConnectivityTestCriteria.cellularTestPasses(
                simReady = true, signalDbm = -95, dataReachable = true
            )
        )
        // Signal floor: -110 passes, -111 does not.
        assertTrue(
            ConnectivityTestCriteria.cellularTestPasses(
                simReady = true, signalDbm = -110, dataReachable = true
            )
        )
        assertFalse(
            ConnectivityTestCriteria.cellularTestPasses(
                simReady = true, signalDbm = -111, dataReachable = true
            )
        )
        assertFalse(
            ConnectivityTestCriteria.cellularTestPasses(
                simReady = false, signalDbm = -95, dataReachable = true
            )
        )
        assertFalse(
            ConnectivityTestCriteria.cellularTestPasses(
                simReady = true, signalDbm = -95, dataReachable = false
            )
        )
        assertFalse(
            ConnectivityTestCriteria.cellularTestPasses(
                simReady = true, signalDbm = null, dataReachable = true
            )
        )
    }

    @Test
    fun `gps passes only at 25m or better within 90s`() {
        assertTrue(ConnectivityTestCriteria.gpsTestPasses(25f, 90))
        assertTrue(ConnectivityTestCriteria.gpsTestPasses(10.5f, 30))
        assertFalse(ConnectivityTestCriteria.gpsTestPasses(25.1f, 30))
        assertFalse(ConnectivityTestCriteria.gpsTestPasses(10f, 91))
        assertFalse(ConnectivityTestCriteria.gpsTestPasses(null, 30))
    }
}
