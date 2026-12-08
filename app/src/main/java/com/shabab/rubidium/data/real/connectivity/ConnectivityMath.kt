package com.shabab.rubidium.data.real.connectivity

import kotlin.math.abs

/**
 * W6.6 — pure connectivity-test math. No Android imports.
 *
 * Ping statistics follow the prompt: TCP connect time (not ICMP),
 * 10 samples per host, min / avg / max / jitter (mean absolute
 * difference of consecutive successful samples) / loss %.
 */
object ConnectivityMath {

    data class PingStats(
        val sent: Int,
        val received: Int,
        val minMs: Int?,
        val avgMs: Int?,
        val maxMs: Int?,
        val jitterMs: Int?,
        val lossPercent: Int
    )

    /** Null entries are timeouts/lost probes. */
    fun pingStats(samplesMs: List<Int?>): PingStats {
        val sent = samplesMs.size
        val receivedSamples = samplesMs.filterNotNull()
        val received = receivedSamples.size
        if (sent == 0) {
            return PingStats(0, 0, null, null, null, null, 0)
        }
        if (received == 0) {
            return PingStats(sent, 0, null, null, null, null, 100)
        }
        val min = receivedSamples.min()
        val max = receivedSamples.max()
        val avg = receivedSamples.sum() / received
        val jitter = if (receivedSamples.size < 2) {
            0
        } else {
            val diffs = receivedSamples.zipWithNext { a, b -> abs(a - b) }
            diffs.sum() / diffs.size
        }
        val loss = ((sent - received) * 100) / sent
        return PingStats(sent, received, min, avg, max, jitter, loss)
    }

    /**
     * Emergency numbers are blocked in the call test. The prompt's
     * hard-coded list (global + Bangladesh services). Input is
     * normalised (spaces/dashes/parentheses stripped); a leading
     * Bangladesh country code (+880 / 880) is stripped before the
     * comparison so "880100" cannot slip past "100".
     */
    private val blockedEmergencyNumbers = setOf(
        "112", "911", "999", "000", "100", "101", "102", "108", "995"
    )

    fun isBlockedEmergencyNumber(rawNumber: String): Boolean {
        var digits = rawNumber.filter { it.isDigit() }
        if (digits.startsWith("880")) digits = digits.removePrefix("880")
        if (digits.startsWith("0") && digits.length > 3) {
            // "0100" style local dialling of a short code.
            val stripped = digits.trimStart('0')
            if (stripped in blockedEmergencyNumbers) return true
        }
        return digits in blockedEmergencyNumbers
    }

    /**
     * NFC tag UID masking: first and last byte shown, the rest hidden —
     * e.g. "04:••:••:A3". A UID of 0/1 bytes shows what exists.
     */
    fun maskTagUid(uid: ByteArray): String {
        if (uid.isEmpty()) return "—"
        val hex = uid.map { it.toUByte().toString(16).uppercase().padStart(2, '0') }
        if (hex.size == 1) return hex[0]
        return buildString {
            append(hex.first())
            for (i in 1 until hex.size - 1) append(":••")
            append(":")
            append(hex.last())
        }
    }
}
