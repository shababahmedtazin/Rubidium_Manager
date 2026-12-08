package com.shabab.rubidium

import com.shabab.rubidium.data.real.connectivity.InternetCheck
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

/** W6.6 — the shared 204 internet check: 204 only, endpoint fallback, 3 s timeouts. */
class InternetCheckTest {

    private class FakeConn(private val code: Int) : HttpURLConnection(URL("https://example.com")) {
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = code
    }

    @Test
    fun `only 204 counts as success`() {
        assertTrue(InternetCheck.isSuccessResponse(204))
        assertFalse(InternetCheck.isSuccessResponse(200))
        assertFalse(InternetCheck.isSuccessResponse(302))
        assertFalse(InternetCheck.isSuccessResponse(404))
        assertFalse(InternetCheck.isSuccessResponse(-1))
    }

    @Test
    fun `first endpoint 204 wins`() = runBlocking {
        val requested = mutableListOf<String>()
        val (ok, latency) = InternetCheck.check { url ->
            requested.add(url.toString())
            FakeConn(204)
        }
        assertTrue(ok)
        assertTrue((latency ?: 0) >= 1)
        assertEquals(1, requested.size)
        assertEquals(InternetCheck.ENDPOINTS[0], requested[0])
    }

    @Test
    fun `captive portal 302 falls through to the next endpoint`() = runBlocking {
        val requested = mutableListOf<String>()
        val (ok, _) = InternetCheck.check { url ->
            requested.add(url.toString())
            FakeConn(if (url.toString() == InternetCheck.ENDPOINTS[0]) 302 else 204)
        }
        assertTrue(ok)
        assertEquals(2, requested.size)
        assertEquals(InternetCheck.ENDPOINTS[1], requested[1])
    }

    @Test
    fun `all endpoints failing returns false null`() = runBlocking {
        val (ok, latency) = InternetCheck.check { FakeConn(500) }
        assertFalse(ok)
        assertNull(latency)
    }

    @Test
    fun `throwing opener is treated as a failed endpoint`() = runBlocking {
        var calls = 0
        val (ok, _) = InternetCheck.check { _ ->
            calls++
            throw java.net.SocketTimeoutException("timed out")
        }
        assertFalse(ok)
        assertEquals(InternetCheck.ENDPOINTS.size, calls)
    }

    @Test
    fun `three endpoints configured`() {
        assertEquals(3, InternetCheck.ENDPOINTS.size)
        assertTrue(InternetCheck.ENDPOINTS.all { it.endsWith("/generate_204") })
        assertEquals(3_000, InternetCheck.CONNECT_TIMEOUT_MS)
        assertEquals(3_000, InternetCheck.READ_TIMEOUT_MS)
    }
}
