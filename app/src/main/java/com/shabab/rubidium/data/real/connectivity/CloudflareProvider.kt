package com.shabab.rubidium.data.real.connectivity

import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext
import kotlin.math.max

/**
 * W6.6 — Cloudflare speed test (speed.cloudflare.com).
 *
 * IMPLEMENTED BUT DISABLED — see docs/speedtest-providers.md. Cloudflare's
 * documented path for these endpoints is the Network Quality product
 * (private beta: Cloudflare account + per-test authorization token issued
 * by the developer's own backend). This app has no backend and no
 * Cloudflare account, so it cannot use the authorized flow; unauthenticated
 * use from a native app is rate-limited (429) without warning. The code
 * below is complete so the provider can be switched on later, but
 * [isAvailable] is false and [download]/[upload] refuse to run — even a
 * programming error cannot silently start an unauthorized test.
 *
 * Endpoints (Cloudflare's own speed-test page uses the same): download
 * `GET https://speed.cloudflare.com/__down?bytes=N`, upload
 * `POST https://speed.cloudflare.com/__up` with a generated body. Both
 * directions run 10 s, sampled every 500 ms, like NDT7.
 */
class CloudflareProvider(
    private val openConnection: (URL) -> HttpURLConnection = { url -> url.openConnection() as HttpURLConnection }
) : SpeedTestProvider {

    override val id: String = SpeedTestProviders.CLOUDFLARE_ID
    override val displayName: String = "Cloudflare"
    override val isAvailable: Boolean = false
    override val unavailableReason: String =
        "Needs a Cloudflare account token — see docs/speedtest-providers.md"

    private val testDurationMs: Long = 10_000L
    private val sampleEveryMs: Long = 500L

    private fun requireAvailable() {
        if (!isAvailable) throw IllegalStateException(unavailableReason)
    }

    override suspend fun download(
        progress: (progress01: Float, currentMbps: Float) -> Unit
    ): SpeedTestResult {
        requireAvailable()
        return runDownload(progress)
    }

    override suspend fun upload(
        progress: (progress01: Float, currentMbps: Float) -> Unit
    ): SpeedTestResult {
        requireAvailable()
        return runUpload(progress)
    }

    private suspend fun runDownload(progress: (Float, Float) -> Unit): SpeedTestResult {
        val startMs = System.currentTimeMillis()
        var bytes = 0L
        var peakMbps = 0f
        var lastSampleMs = startMs
        val connection = openConnection(URL("$DOWNLOAD_BASE?bytes=$DOWNLOAD_BYTES"))
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 1_000
            connection.setRequestProperty("Accept", "*/*")
            val code = connection.responseCode
            if (code == 429) throw IOException("Cloudflare is rate-limiting this test (429) — try again later")
            if (code != HttpURLConnection.HTTP_OK) throw IOException("Cloudflare returned HTTP $code")
            val input = connection.inputStream
            val buf = ByteArray(64 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                if (System.currentTimeMillis() - startMs >= testDurationMs) break
                val n = try {
                    input.read(buf)
                } catch (e: java.net.SocketTimeoutException) {
                    -2 // No data within 1 s — re-check the clock, not an error.
                }
                if (n == -1) break
                if (n > 0) bytes += n
                val now = System.currentTimeMillis()
                if (now - lastSampleMs >= sampleEveryMs) {
                    lastSampleMs = now
                    val elapsedNow = now - startMs
                    val current = SpeedTestProviders.mbps(bytes, elapsedNow)
                    if (current > peakMbps) peakMbps = current
                    progress(elapsedNow.toFloat() / testDurationMs, current)
                }
            }
        } finally {
            connection.disconnect()
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        if (bytes == 0L) throw IOException("Cloudflare download returned no data")
        val mean = SpeedTestProviders.mbps(bytes, elapsedMs)
        return SpeedTestResult(
            meanMbps = mean,
            peakMbps = max(peakMbps, mean),
            bytesTransferred = bytes,
            durationMs = elapsedMs,
            serverHost = "speed.cloudflare.com"
        )
    }

    private suspend fun runUpload(progress: (Float, Float) -> Unit): SpeedTestResult {
        val startMs = System.currentTimeMillis()
        var bytesSent = 0L
        var peakMbps = 0f
        var lastSampleMs = startMs
        val connection = openConnection(URL(UPLOAD_URL))
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 1_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.setChunkedStreamingMode(64 * 1024)
            // NOTE: the body must be written before responseCode is read —
            // asking for the status first would make the output stream unusable.
            val output = connection.outputStream
            val chunk = ByteArray(64 * 1024)
            java.security.SecureRandom().nextBytes(chunk)
            while (true) {
                coroutineContext.ensureActive()
                if (System.currentTimeMillis() - startMs >= testDurationMs) break
                output.write(chunk)
                bytesSent += chunk.size
                val now = System.currentTimeMillis()
                if (now - lastSampleMs >= sampleEveryMs) {
                    lastSampleMs = now
                    val elapsedNow = now - startMs
                    val current = SpeedTestProviders.mbps(bytesSent, elapsedNow)
                    if (current > peakMbps) peakMbps = current
                    progress(elapsedNow.toFloat() / testDurationMs, current)
                }
            }
            output.flush()
            // Status is only known after the body: a 429 here means the
            // bytes were sent but the result is discarded, not reported.
            val code = connection.responseCode
            if (code == 429) throw IOException("Cloudflare is rate-limiting this test (429) — try again later")
            if (code != HttpURLConnection.HTTP_OK) throw IOException("Cloudflare returned HTTP $code")
        } finally {
            connection.disconnect()
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        if (bytesSent == 0L) throw IOException("Cloudflare upload sent no data")
        val mean = SpeedTestProviders.mbps(bytesSent, elapsedMs)
        return SpeedTestResult(
            meanMbps = mean,
            peakMbps = max(peakMbps, mean),
            bytesTransferred = bytesSent,
            durationMs = elapsedMs,
            serverHost = "speed.cloudflare.com"
        )
    }

    companion object {
        const val DOWNLOAD_BASE: String = "https://speed.cloudflare.com/__down"
        const val UPLOAD_URL: String = "https://speed.cloudflare.com/__up"
        /** One 100 MB chunk request; the 10 s timer, not the size, ends the test. */
        const val DOWNLOAD_BYTES: Long = 100_000_000L
    }
}
