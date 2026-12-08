package com.shabab.rubidium.data.real.connectivity

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.math.min

/**
 * W6.6 — minimal RFC 6455 WebSocket framing for the NDT7 provider.
 *
 * Pure Kotlin over caller-supplied streams, so every function here is
 * unit-testable without a network. The NDT7 spec (m-lab/ndt-server) adds
 * two hard requirements on top of RFC 6455, both honoured here:
 * the upgrade MUST carry `Sec-WebSocket-Protocol: net.measurementlab.ndt.v7`
 * (the server validates it and rejects the upgrade otherwise), and a reader
 * MUST accept messages up to at least 128 KiB (the server sends up to 1 MiB
 * bulk frames — this reader caps at 8 MiB as a safety bound, never below
 * the spec minimum).
 *
 * Client → server frames are always masked (RFC 6455); server → client
 * frames are unmasked, but [readFrame] unmasks if a mask bit is ever set,
 * so the reader is correct either way.
 */
object Ndt7WebSocket {

    /** The NDT7 subprotocol — the server rejects upgrades without it. */
    const val SUBPROTOCOL: String = "net.measurementlab.ndt.v7"

    const val OPCODE_CONTINUATION: Int = 0x0
    const val OPCODE_TEXT: Int = 0x1
    const val OPCODE_BINARY: Int = 0x2
    const val OPCODE_CLOSE: Int = 0x8
    const val OPCODE_PING: Int = 0x9
    const val OPCODE_PONG: Int = 0xA

    /** Largest single frame the reader accepts (spec minimum is 128 KiB). */
    const val MAX_FRAME_BYTES: Int = 8 * 1024 * 1024

    private const val WS_GUID: String = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

    /** 16 fresh random bytes, Base64 — one per handshake, never reused. */
    fun randomKey(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    /** RFC 6455 §1.3: Base64(SHA-1(key + GUID)). */
    fun computeAccept(key: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update((key + WS_GUID).toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest.digest())
    }

    /** The HTTP upgrade request for [pathAndQuery] on [host]. */
    fun handshakeRequest(host: String, pathAndQuery: String, key: String): String =
        "GET $pathAndQuery HTTP/1.1\r\n" +
            "Host: $host\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Key: $key\r\n" +
            "Sec-WebSocket-Version: 13\r\n" +
            "Sec-WebSocket-Protocol: $SUBPROTOCOL\r\n" +
            "\r\n"

    /**
     * Validates an upgrade response: status 101, the expected accept value
     * and the NDT7 subprotocol echoed back. [headers] are the raw response
     * lines (status line first). Case-insensitive header names.
     */
    fun isValidHandshakeResponse(headers: List<String>, expectedAccept: String): Boolean {
        if (headers.isEmpty()) return false
        if (!headers[0].contains("101")) return false
        var acceptOk = false
        var protocolOk = false
        for (line in headers.drop(1)) {
            val idx = line.indexOf(':')
            if (idx < 0) continue
            val name = line.substring(0, idx).trim().lowercase()
            val value = line.substring(idx + 1).trim()
            when (name) {
                "sec-websocket-accept" -> acceptOk = value == expectedAccept
                "sec-websocket-protocol" -> protocolOk = value == SUBPROTOCOL
            }
        }
        return acceptOk && protocolOk
    }

    /**
     * Encodes one client frame (always masked). [mask] must be
     * exactly 4 bytes; callers pass fresh random bytes per frame.
     * [fin] is true for whole messages; false for fragments.
     */
    fun encodeFrame(opcode: Int, payload: ByteArray, mask: ByteArray, fin: Boolean = true): ByteArray {
        require(mask.size == 4) { "WebSocket mask must be 4 bytes" }
        val len = payload.size
        val headerSize = 2 + when {
            len < 126 -> 0
            len <= 0xFFFF -> 2
            else -> 8
        } + 4
        val out = ByteArray(headerSize + len)
        out[0] = ((if (fin) 0x80 else 0x00) or opcode).toByte()
        var pos = 1
        when {
            len < 126 -> out[pos++] = (0x80 or len).toByte()
            len <= 0xFFFF -> {
                out[pos++] = (0x80 or 126).toByte()
                out[pos++] = (len ushr 8).toByte()
                out[pos++] = len.toByte()
            }
            else -> {
                out[pos++] = (0x80 or 127).toByte()
                // Must shift a Long: shifting an Int by 32..56 is masked
                // to 5 bits and writes garbage (caught by
                // SpeedTestProvidersTest: 70_000 bytes read back as
                // 300647710790000).
                val l = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    out[pos++] = (l ushr shift).toByte()
                }
            }
        }
        mask.copyInto(out, pos)
        pos += 4
        for (i in payload.indices) {
            out[pos + i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        return out
    }

    /** One decoded frame. [payload] is already unmasked. */
    data class WsFrame(val opcode: Int, val fin: Boolean, val payload: ByteArray) {
        val isText: Boolean get() = opcode == OPCODE_TEXT
        val isBinary: Boolean get() = opcode == OPCODE_BINARY
        val isClose: Boolean get() = opcode == OPCODE_CLOSE
        val isPing: Boolean get() = opcode == OPCODE_PING
    }

    /**
     * Reads one frame from [input]. Returns null only on a clean EOF before
     * any byte of a frame (peer closed). Throws [EOFException] on a
     * truncated frame and [IOException] on a protocol violation
     * (oversize frame, reserved bits set).
     */
    @Throws(IOException::class)
    fun readFrame(input: InputStream): WsFrame? {
        val b0 = input.read()
        if (b0 < 0) return null
        val b1 = input.read()
        if (b1 < 0) throw EOFException("Truncated WebSocket frame header")
        val fin = b0 and 0x80 != 0
        val opcode = b0 and 0x0F
        if (b0 and 0x70 != 0) throw IOException("WebSocket reserved bits set")
        val masked = b1 and 0x80 != 0
        var length = (b1 and 0x7F).toLong()
        if (length == 126L) {
            val ext = readExact(input, 2)
            length = ((ext[0].toLong() and 0xFF) shl 8) or (ext[1].toLong() and 0xFF)
        } else if (length == 127L) {
            val ext = readExact(input, 8)
            length = 0L
            for (i in 0 until 8) {
                length = (length shl 8) or (ext[i].toLong() and 0xFF)
            }
        }
        if (length < 0 || length > MAX_FRAME_BYTES) {
            throw IOException("WebSocket frame too large: $length bytes")
        }
        val mask = if (masked) readExact(input, 4) else null
        val payload = readExact(input, length.toInt())
        if (mask != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
        }
        return WsFrame(opcode = opcode, fin = fin, payload = payload)
    }

    /**
     * Reads one whole message, reassembling fragments and answering pings
     * on [output] (pong with the ping's payload). Returns null when the
     * peer closes cleanly. Text and binary messages are returned as-is;
     * control frames are consumed, never returned.
     */
    @Throws(IOException::class)
    fun readMessage(input: InputStream, output: OutputStream): WsFrame? {
        var opcode = -1
        var collected = ByteArray(0)
        while (true) {
            val frame = readFrame(input) ?: return null
            when {
                frame.isClose -> return null
                frame.isPing -> {
                    // Answer promptly; a peer that never gets its pong may drop us.
                    output.write(encodeFrame(OPCODE_PONG, frame.payload, freshMask()))
                    output.flush()
                }
                frame.opcode == OPCODE_PONG -> Unit // Ignore.
                frame.opcode == OPCODE_CONTINUATION || frame.isText || frame.isBinary -> {
                    if (opcode < 0) opcode = frame.opcode
                    collected += frame.payload
                    if (frame.fin) return WsFrame(opcode = opcode, fin = true, payload = collected)
                }
                else -> throw IOException("Unexpected WebSocket opcode ${frame.opcode}")
            }
        }
    }

    /** One masked close frame (normal closure, no reason). */
    fun closeFrame(): ByteArray = encodeFrame(OPCODE_CLOSE, ByteArray(0), freshMask())

    fun freshMask(): ByteArray {
        val mask = ByteArray(4)
        SecureRandom().nextBytes(mask)
        return mask
    }

    /** Reads exactly [count] bytes or throws [EOFException]. */
    @Throws(IOException::class)
    fun readExact(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(buf, read, count - read)
            if (n < 0) throw EOFException("Truncated WebSocket frame: $read/$count bytes")
            read += n
        }
        return buf
    }

    /** Reads response header lines until the blank line (CRLF CRLF or LF LF). */
    @Throws(IOException::class)
    fun readHeaderLines(input: InputStream): List<String> {
        val lines = ArrayList<String>()
        val line = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) break
            val c = b.toChar()
            when (c) {
                '\r' -> Unit // Swallowed; the '\n' below ends the line.
                '\n' -> {
                    if (line.isEmpty()) return lines
                    lines.add(line.toString())
                    line.clear()
                    if (lines.size > 64) throw IOException("WebSocket handshake response too large")
                }
                else -> line.append(c)
            }
        }
        return lines
    }

    /**
     * NDT7 upload frame growth (reference rule, ndt7 spec appendix):
     * start at 8 KiB, double once the bytes sent so far reach 16× the
     * current frame size, cap at 1 MiB.
     */
    fun nextUploadFrameSize(bytesSentSoFar: Long, currentSize: Int): Int {
        val max = 1 shl 20
        if (currentSize >= max) return max
        return if (bytesSentSoFar >= 16L * currentSize) min(currentSize * 2, max) else currentSize
    }
}
