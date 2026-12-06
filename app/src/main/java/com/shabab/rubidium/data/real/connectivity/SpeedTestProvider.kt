package com.shabab.rubidium.data.real.connectivity

/**
 * W6.6 — speed-test providers (Tools → Ping & speed).
 *
 * The prompt requires two providers: NDT7 (M-Lab, default) and Cloudflare
 * (speed.cloudflare.com, implemented but DISABLED — see
 * docs/speedtest-providers.md: the documented Cloudflare path needs an
 * account + a token-issuing backend this app does not have, and
 * unauthenticated use is rate-limited to 429s).
 *
 * A provider only ever runs when the user taps Start; nothing runs in the
 * background. [download]/[upload] must honour coroutine cancellation
 * (check [kotlinx.coroutines.ensureActive] in every loop and use short
 * socket timeouts) so the UI Cancel button stops the test promptly.
 */
interface SpeedTestProvider {
    /** Stable id stored in preferences ("ndt7" / "cloudflare"). */
    val id: String
    val displayName: String
    /** False when the provider cannot run on this build (see [unavailableReason]). */
    val isAvailable: Boolean
    val unavailableReason: String?
    /**
     * 10 s download. Calls [progress] with (progress 0..1, current Mbps)
     * roughly every 500 ms. Returns the measured result.
     */
    suspend fun download(progress: (progress01: Float, currentMbps: Float) -> Unit): SpeedTestResult
    /** 10 s upload. Same progress contract as [download]. */
    suspend fun upload(progress: (progress01: Float, currentMbps: Float) -> Unit): SpeedTestResult
}

/** One direction of a speed test. All throughputs are megabits per second. */
data class SpeedTestResult(
    val meanMbps: Float,
    val peakMbps: Float,
    val bytesTransferred: Long,
    val durationMs: Long,
    /** The measurement server's hostname (for the latency probe), if known. */
    val serverHost: String?,
    /** Server-side mean when the provider reports its own counters, else null. */
    val serverMeanMbps: Float? = null
)

object SpeedTestProviders {
    const val NDT7_ID: String = "ndt7"
    const val CLOUDFLARE_ID: String = "cloudflare"
    const val DEFAULT_ID: String = NDT7_ID
    val ALL_IDS: List<String> = listOf(NDT7_ID, CLOUDFLARE_ID)

    fun isKnown(id: String): Boolean = id == NDT7_ID || id == CLOUDFLARE_ID

    /** Normalises a stored id: unknown ids fall back to the default (NDT7). */
    fun normalize(id: String): String = if (isKnown(id)) id else DEFAULT_ID

    /** Throughput in Mbps from [bytes] over [elapsedMs]; 0 when the window is empty. */
    fun mbps(bytes: Long, elapsedMs: Long): Float {
        if (bytes <= 0L || elapsedMs <= 0L) return 0f
        return (bytes * 8f) / elapsedMs / 1000f
    }
}
