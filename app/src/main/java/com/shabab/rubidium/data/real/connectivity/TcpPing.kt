package com.shabab.rubidium.data.real.connectivity

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/**
 * W6.6 — TCP ping (not ICMP): the time to open a TCP connection to
 * [host]:443, 10 samples per host, summarised by
 * [ConnectivityMath.pingStats] (min / avg / max / jitter / loss %).
 * ICMP echo needs raw sockets (root), so TCP connect is the honest
 * Android equivalent — and the UI labels it exactly that.
 *
 * The socket work is injected ([connectMs]) so unit tests can drive
 * [probeHost] without touching the network.
 */
object TcpPing {

    /** Prompt: 10 probes per host. */
    const val SAMPLES_PER_HOST: Int = 10

    /** Prompt: 3 s connect timeout per probe. */
    const val CONNECT_TIMEOUT_MS: Int = 3_000

    /** Prompt: TCP port 443. */
    const val PORT: Int = 443

    /** One real TCP connect; null on timeout / refusal / DNS failure. */
    fun realConnectMs(host: String, port: Int, timeoutMs: Int): Long? {
        val startNs = SystemClock.elapsedRealtimeNanos()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L
            elapsedMs.coerceAtLeast(1)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Probes [host] [samples] times (sequentially, so one slow host
     * cannot flood the network) and returns the stats. Cancellation
     * is honoured between probes.
     */
    suspend fun probeHost(
        host: String,
        samples: Int = SAMPLES_PER_HOST,
        connectMs: (host: String, port: Int, timeoutMs: Int) -> Long? = ::realConnectMs
    ): ConnectivityMath.PingStats = withContext(Dispatchers.IO) {
        val results = ArrayList<Int?>(samples)
        repeat(samples) {
            val ms = runCatching { connectMs(host, PORT, CONNECT_TIMEOUT_MS) }.getOrNull()
            results.add(ms?.toInt())
            ensureActive()
        }
        ConnectivityMath.pingStats(results)
    }

    /**
     * Host part of a ping entry. Entries store either a bare host
     * ("1.1.1.1") or a URL ("https://1.1.1.1/cdn-cgi/trace"); both
     * resolve to the host for the TCP connect.
     */
    fun hostFromEntry(hostUrl: String): String {
        val trimmed = hostUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val parsed = runCatching { URL(withScheme).host }.getOrNull()
        return parsed?.takeIf { it.isNotBlank() }
            ?: trimmed.substringBefore('/').substringBefore(':')
    }
}
