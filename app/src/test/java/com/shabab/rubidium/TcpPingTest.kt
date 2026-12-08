package com.shabab.rubidium

import com.shabab.rubidium.data.real.connectivity.TcpPing
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W6.6 — TCP ping (not ICMP): 10 connects to :443 per host, stats via ConnectivityMath. */
class TcpPingTest {

    @Test
    fun `all probes succeed gives full stats`() = runBlocking {
        val samples = listOf<Long?>(12, 15, 11, 14, 13, 12, 16, 11, 13, 14)
        var idx = 0
        val stats = TcpPing.probeHost("1.1.1.1", samples = 10) { _, _, _ -> samples[idx++] }
        assertEquals(10, stats.sent)
        assertEquals(10, stats.received)
        assertEquals(11, stats.minMs)
        assertEquals(13, stats.avgMs)
        assertEquals(16, stats.maxMs)
        assertEquals(0, stats.lossPercent)
        // Mean abs diff of successive samples: 3,4,3,1,1,4,5,2,1 -> 24/9 = 2.
        assertEquals(2, stats.jitterMs)
    }

    @Test
    fun `lost probes count as loss and average only received`() = runBlocking {
        val samples = listOf<Long?>(10, null, 20, null, 30)
        var idx = 0
        val stats = TcpPing.probeHost("8.8.8.8", samples = 5) { _, _, _ -> samples[idx++] }
        assertEquals(5, stats.sent)
        assertEquals(3, stats.received)
        assertEquals(10, stats.minMs)
        assertEquals(20, stats.avgMs)
        assertEquals(30, stats.maxMs)
        assertEquals(40, stats.lossPercent)
    }

    @Test
    fun `all probes lost gives 100 percent loss and nulls`() = runBlocking {
        val stats = TcpPing.probeHost("192.0.2.1", samples = 10) { _, _, _ -> null }
        assertEquals(10, stats.sent)
        assertEquals(0, stats.received)
        assertNull(stats.minMs)
        assertNull(stats.avgMs)
        assertNull(stats.maxMs)
        assertEquals(100, stats.lossPercent)
    }

    @Test
    fun `probe uses port 443 and 3s timeout`() = runBlocking {
        var seenPort = -1
        var seenTimeout = -1
        TcpPing.probeHost("example.com", samples = 1) { _, port, timeoutMs ->
            seenPort = port
            seenTimeout = timeoutMs
            42L
        }
        assertEquals(443, seenPort)
        assertEquals(3_000, seenTimeout)
    }

    @Test
    fun `hostFromEntry handles bare hosts and urls`() {
        assertEquals("1.1.1.1", TcpPing.hostFromEntry("1.1.1.1"))
        assertEquals("1.1.1.1", TcpPing.hostFromEntry("https://1.1.1.1"))
        assertEquals("1.1.1.1", TcpPing.hostFromEntry("https://1.1.1.1/cdn-cgi/trace"))
        assertEquals("www.google.com", TcpPing.hostFromEntry("https://www.google.com"))
        assertEquals("example.com", TcpPing.hostFromEntry("example.com:8443/path"))
        assertEquals("", TcpPing.hostFromEntry("  "))
    }

    @Test
    fun `sample and timeout constants match the prompt`() {
        assertEquals(10, TcpPing.SAMPLES_PER_HOST)
        assertEquals(3_000, TcpPing.CONNECT_TIMEOUT_MS)
        assertEquals(443, TcpPing.PORT)
    }

    @Test
    fun `throwing connector counts as a lost probe`() = runBlocking {
        val stats = TcpPing.probeHost("8.8.8.8", samples = 3) { _, _, _ ->
            throw java.io.IOException("refused")
        }
        assertEquals(0, stats.received)
        assertEquals(100, stats.lossPercent)
        assertTrue(stats.minMs == null)
    }
}
