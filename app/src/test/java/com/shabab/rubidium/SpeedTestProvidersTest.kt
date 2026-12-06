package com.shabab.rubidium

import com.shabab.rubidium.data.real.connectivity.CloudflareProvider
import com.shabab.rubidium.data.real.connectivity.Ndt7Provider
import com.shabab.rubidium.data.real.connectivity.Ndt7WebSocket
import com.shabab.rubidium.data.real.connectivity.SpeedTestProviders
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** W6.6 — speed-test providers: WebSocket framing, NDT7 parsing, Cloudflare disabled. */
class SpeedTestProvidersTest {

    private val mask = byteArrayOf(0x11, 0x22, 0x33, 0x44)

    // ---- WebSocket handshake (RFC 6455 example values) -------------------

    @Test
    fun `rfc6455 accept example`() {
        assertEquals(
            "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=",
            Ndt7WebSocket.computeAccept("dGhlIHNhbXBsZSBub25jZQ==")
        )
    }

    @Test
    fun `handshake request carries the ndt7 subprotocol`() {
        val request = Ndt7WebSocket.handshakeRequest(
            "ndt.example.net", "/ndt/v7/download?access_token=x", "abc123=="
        )
        assertTrue(request.startsWith("GET /ndt/v7/download?access_token=x HTTP/1.1\r\n"))
        assertTrue(request.contains("Sec-WebSocket-Protocol: net.measurementlab.ndt.v7\r\n"))
        assertTrue(request.contains("Sec-WebSocket-Key: abc123==\r\n"))
        assertTrue(request.contains("Sec-WebSocket-Version: 13\r\n"))
    }

    @Test
    fun `handshake response validation`() {
        val key = "dGhlIHNhbXBsZSBub25jZQ=="
        val accept = Ndt7WebSocket.computeAccept(key)
        val good = listOf(
            "HTTP/1.1 101 Switching Protocols",
            "Upgrade: websocket",
            "Connection: Upgrade",
            "Sec-WebSocket-Accept: $accept",
            "Sec-WebSocket-Protocol: net.measurementlab.ndt.v7"
        )
        assertTrue(Ndt7WebSocket.isValidHandshakeResponse(good, accept))
        // Wrong subprotocol -> rejected (the server validates it).
        val wrongProto = good.map {
            if (it.startsWith("Sec-WebSocket-Protocol")) "Sec-WebSocket-Protocol: chat" else it
        }
        assertFalse(Ndt7WebSocket.isValidHandshakeResponse(wrongProto, accept))
        // Wrong accept -> rejected.
        val wrongAccept = good.map {
            if (it.startsWith("Sec-WebSocket-Accept")) "Sec-WebSocket-Accept: aaaa" else it
        }
        assertFalse(Ndt7WebSocket.isValidHandshakeResponse(wrongAccept, accept))
        // Not a 101 -> rejected.
        assertFalse(Ndt7WebSocket.isValidHandshakeResponse(listOf("HTTP/1.1 400 Bad Request"), accept))
    }

    // ---- WebSocket framing -------------------------------------------------

    @Test
    fun `text frame round trip`() {
        val payload = "Hello".toByteArray(Charsets.UTF_8)
        val bytes = Ndt7WebSocket.encodeFrame(Ndt7WebSocket.OPCODE_TEXT, payload, mask)
        // Client frames are masked on the wire.
        assertTrue(bytes[1].toInt() and 0x80 != 0)
        val frame = Ndt7WebSocket.readFrame(ByteArrayInputStream(bytes))
        assertTrue(frame != null && frame.isText && frame.fin)
        assertEquals("Hello", String(frame!!.payload, Charsets.UTF_8))
    }

    @Test
    fun `binary frame with 126 length round trip`() {
        val payload = ByteArray(200) { (it % 251).toByte() }
        val bytes = Ndt7WebSocket.encodeFrame(Ndt7WebSocket.OPCODE_BINARY, payload, mask)
        assertEquals(126, bytes[1].toInt() and 0x7F)
        val frame = Ndt7WebSocket.readFrame(ByteArrayInputStream(bytes))
        assertTrue(frame != null && frame.isBinary)
        assertTrue(payload.contentEquals(frame!!.payload))
    }

    @Test
    fun `binary frame with 127 length round trip`() {
        val payload = ByteArray(70_000) { (it % 251).toByte() }
        val bytes = Ndt7WebSocket.encodeFrame(Ndt7WebSocket.OPCODE_BINARY, payload, mask)
        assertEquals(127, bytes[1].toInt() and 0x7F)
        val frame = Ndt7WebSocket.readFrame(ByteArrayInputStream(bytes))
        assertTrue(frame != null && frame.isBinary)
        assertTrue(payload.contentEquals(frame!!.payload))
    }

    @Test
    fun `unmasked server frame decodes`() {
        // Server -> client frames carry no mask bit; build one by hand.
        val payload = "measurement".toByteArray(Charsets.UTF_8)
        val bytes = byteArrayOf(0x81.toByte(), payload.size.toByte()) + payload
        val frame = Ndt7WebSocket.readFrame(ByteArrayInputStream(bytes))
        assertTrue(frame != null && frame.isText)
        assertEquals("measurement", String(frame!!.payload, Charsets.UTF_8))
    }

    @Test
    fun `fragmented message reassembles`() {
        val first = Ndt7WebSocket.encodeFrame(
            Ndt7WebSocket.OPCODE_TEXT, "Hel".toByteArray(Charsets.UTF_8), mask, fin = false
        )
        val second = Ndt7WebSocket.encodeFrame(
            Ndt7WebSocket.OPCODE_CONTINUATION, "lo".toByteArray(Charsets.UTF_8), mask, fin = true
        )
        val input = ByteArrayInputStream(first + second)
        val output = ByteArrayOutputStream()
        val frame = Ndt7WebSocket.readMessage(input, output)
        assertTrue(frame != null && frame.isText)
        assertEquals("Hello", String(frame!!.payload, Charsets.UTF_8))
    }

    @Test
    fun `ping is answered with a pong carrying the payload`() {
        val ping = Ndt7WebSocket.encodeFrame(
            Ndt7WebSocket.OPCODE_PING, "abc".toByteArray(Charsets.UTF_8), mask
        )
        val input = ByteArrayInputStream(ping)
        val output = ByteArrayOutputStream()
        // After the ping the peer closes (EOF) -> readMessage returns null.
        assertNull(Ndt7WebSocket.readMessage(input, output))
        val pong = Ndt7WebSocket.readFrame(ByteArrayInputStream(output.toByteArray()))
        assertTrue(pong != null && pong.opcode == Ndt7WebSocket.OPCODE_PONG)
        assertEquals("abc", String(pong!!.payload, Charsets.UTF_8))
    }

    @Test
    fun `close frame ends the message stream`() {
        val close = Ndt7WebSocket.encodeFrame(Ndt7WebSocket.OPCODE_CLOSE, ByteArray(0), mask)
        val input = ByteArrayInputStream(close)
        assertNull(Ndt7WebSocket.readMessage(input, ByteArrayOutputStream()))
    }

    @Test
    fun `upload frame growth follows the reference rule`() {
        assertEquals(8 * 1024, Ndt7WebSocket.nextUploadFrameSize(0L, 8 * 1024))
        assertEquals(8 * 1024, Ndt7WebSocket.nextUploadFrameSize(100L, 8 * 1024))
        assertEquals(16 * 1024, Ndt7WebSocket.nextUploadFrameSize(16L * 8 * 1024, 8 * 1024))
        assertEquals(1 shl 20, Ndt7WebSocket.nextUploadFrameSize(Long.MAX_VALUE, 1 shl 20))
        assertEquals(1 shl 20, Ndt7WebSocket.nextUploadFrameSize(16L * (1 shl 19), 1 shl 19))
    }

    // ---- NDT7 Locate + AppInfo parsing --------------------------------------

    @Test
    fun `locate response parses download and upload urls`() {
        val json = """
            {"results": [{"machine": "mlab1-xyz", "location": {"country": "BD", "city": "Dhaka"},
            "urls": {"wss:///ndt/v7/download": "wss://ndt-xyz.measurementlab.net/ndt/v7/download?access_token=abc",
            "wss:///ndt/v7/upload": "wss://ndt-xyz.measurementlab.net/ndt/v7/upload?access_token=abc"}}]}
        """.trimIndent()
        val server = Ndt7Provider.parseLocateServers(json)
        assertTrue(server != null)
        assertEquals("ndt-xyz.measurementlab.net", server!!.host)
        assertEquals(
            "wss://ndt-xyz.measurementlab.net/ndt/v7/download?access_token=abc",
            server.downloadUrl
        )
        assertEquals(
            "wss://ndt-xyz.measurementlab.net/ndt/v7/upload?access_token=abc",
            server.uploadUrl
        )
    }

    @Test
    fun `locate with no results returns null`() {
        assertNull(Ndt7Provider.parseLocateServers("""{"results": []}"""))
        assertNull(Ndt7Provider.parseLocateServers("""{}"""))
        assertNull(Ndt7Provider.parseLocateServers("""not json"""))
    }

    @Test
    fun `appinfo parses both spellings`() {
        val camel = Ndt7Provider.parseAppInfo(
            """{"AppInfo": {"NumBytes": 12500000, "ElapsedTime": 10000000}, "TCPInfo": {}}"""
        )
        assertEquals(12_500_000L, camel?.numBytes)
        assertEquals(10_000_000L, camel?.elapsedUs)
        val lower = Ndt7Provider.parseAppInfo(
            """{"app_info": {"num_bytes": 100, "elapsed_time": 5000}}"""
        )
        assertEquals(100L, lower?.numBytes)
        assertEquals(5000L, lower?.elapsedUs)
        assertNull(Ndt7Provider.parseAppInfo("""{"TCPInfo": {}}"""))
        assertNull(Ndt7Provider.parseAppInfo("""{"AppInfo": {"NumBytes": 5, "ElapsedTime": 0}}"""))
    }

    // ---- throughput math + Cloudflare disabled -------------------------------

    @Test
    fun `mbps math`() {
        assertEquals(8.0f, SpeedTestProviders.mbps(1_000_000L, 1_000L))
        assertEquals(0f, SpeedTestProviders.mbps(0L, 1_000L))
        assertEquals(0f, SpeedTestProviders.mbps(1_000L, 0L))
        assertEquals("ndt7", SpeedTestProviders.normalize("ndt7"))
        assertEquals("ndt7", SpeedTestProviders.normalize("bogus"))
        assertEquals("ndt7", SpeedTestProviders.normalize(""))
    }

    @Test
    fun `cloudflare is disabled and refuses to run`() {
        val provider = CloudflareProvider()
        assertFalse(provider.isAvailable)
        assertTrue(provider.unavailableReason!!.contains("Cloudflare account token"))
        val downloadFails = runCatching {
            runBlocking { provider.download { _, _ -> } }
        }
        assertTrue(downloadFails.isFailure)
        assertTrue(downloadFails.exceptionOrNull() is IllegalStateException)
        val uploadFails = runCatching {
            runBlocking { provider.upload { _, _ -> } }
        }
        assertTrue(uploadFails.isFailure)
        assertTrue(uploadFails.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `ndt7 provider reports available`() {
        val provider = Ndt7Provider()
        assertEquals("ndt7", provider.id)
        assertTrue(provider.isAvailable)
        assertNull(provider.unavailableReason)
    }
}
