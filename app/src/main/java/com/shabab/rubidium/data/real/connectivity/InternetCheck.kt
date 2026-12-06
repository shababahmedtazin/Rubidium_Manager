package com.shabab.rubidium.data.real.connectivity

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * W6.6 — shared HTTP 204 internet check, used by the Wi-Fi test
 * (bound to the Wi-Fi network) and the Cellular test (bound to the
 * cellular network). One implementation, one set of rules:
 *
 * - Three `generate_204` endpoints, tried in order; the first HTTP 204
 *   wins. (All three are Google endpoints that answer 204 with an empty
 *   body; the check costs a few hundred bytes.)
 * - 3 s connect / 3 s read timeout per endpoint.
 * - Success is HTTP 204 exactly — a captive portal (302 to a login
 *   page) or a proxy error page is NOT internet.
 *
 * The caller supplies how to open a connection ([openConnection]) so
 * the check can be bound to a specific [java.net.Network]
 * (`network.openConnection(url)`); unit tests pass a fake opener.
 */
object InternetCheck {

    /** Configurable endpoint list (W6.6 prompt: 3 endpoints). */
    val ENDPOINTS: List<String> = listOf(
        "https://connectivitycheck.gstatic.com/generate_204",
        "https://www.gstatic.com/generate_204",
        "https://www.google.com/generate_204"
    )

    const val CONNECT_TIMEOUT_MS: Int = 3_000
    const val READ_TIMEOUT_MS: Int = 3_000

    /** Pure: only HTTP 204 counts as "internet reachable". */
    fun isSuccessResponse(code: Int): Boolean = code == 204

    /**
     * Tries [ENDPOINTS] in order. Returns (reachable, latencyMs of the
     * first 204) or (false, null) when no endpoint answered 204.
     * Every failure (timeout, refused, wrong code) just moves on to the
     * next endpoint — the caller decides what "no internet" means.
     */
    suspend fun check(
        openConnection: (URL) -> HttpURLConnection?
    ): Pair<Boolean, Int?> = withContext(Dispatchers.IO) {
        for (endpoint in ENDPOINTS) {
            val startNs = System.nanoTime()
            var conn: HttpURLConnection? = null
            try {
                conn = openConnection(URL(endpoint))?.apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = conn?.responseCode ?: -1
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L)
                    .toInt()
                    .coerceAtLeast(1)
                if (isSuccessResponse(code)) return@withContext (true to elapsedMs)
            } catch (_: Throwable) {
                // try the next endpoint
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        false to null
    }
}
