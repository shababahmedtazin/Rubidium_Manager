package com.shabab.rubidium.data.real.connectivity

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.coroutineContext
import kotlin.math.max

/**
 * W6.6 — M-Lab NDT7 speed test (the default provider).
 *
 * Flow, per the ndt7 spec (m-lab/ndt-server) and docs/speedtest-providers.md:
 * 1. Discover the nearest server: `GET https://locate.measurementlab.net/v2/nearest/ndt/ndt7`.
 *    The response carries `wss:///ndt/v7/download` and `wss:///ndt/v7/upload` URLs
 *    (with access tokens) — used verbatim, never reconstructed.
 * 2. Download: WebSocket to the download URL, server streams binary bulk
 *    data + JSON measurement messages for 10 s; throughput is the client's
 *    own byte count over the elapsed time.
 * 3. Upload: WebSocket to the upload URL, client sends binary frames for
 *    10 s (8 KiB frames, doubling per the reference growth rule, cap 1 MiB);
 *    the final number prefers the server's AppInfo byte counter when the
 *    server reports one, else the client's own count.
 *
 * The WebSocket upgrade carries `Sec-WebSocket-Protocol:
 * net.measurementlab.ndt.v7` — the server rejects the upgrade without it.
 * No OkHttp in this project, so the WebSocket is hand-written over
 * [SSLSocket] ([Ndt7WebSocket]); the Locate call is a plain
 * [HttpURLConnection] and its JSON is parsed with org.json (bundled in
 * android.jar — no extra dependency). Everything is cancellable: socket
 * reads use a 1 s timeout and every loop checks [ensureActive], so the UI
 * Cancel button stops a test within ~1 s (a single blocking frame write
 * on a very slow link is the only longer wait, bounded by the 1 MiB frame).
 */
class Ndt7Provider(
    private val socketOpener: Ndt7SocketOpener = DefaultNdt7SocketOpener(),
    private val locateGet: (String) -> String = ::defaultLocateGet
) : SpeedTestProvider {

    override val id: String = SpeedTestProviders.NDT7_ID
    override val displayName: String = "M-Lab NDT7"
    override val isAvailable: Boolean = true
    override val unavailableReason: String? = null

    /** One direction runs 10 s, sampled for progress every 500 ms. */
    private val testDurationMs: Long = 10_000L
    private val sampleEveryMs: Long = 500L

    /** Opens a TLS socket to [host]:[port] with a 5 s connect timeout. */
    fun interface Ndt7SocketOpener {
        @Throws(IOException::class)
        fun open(host: String, port: Int): Socket
    }

    class DefaultNdt7SocketOpener : Ndt7SocketOpener {
        override fun open(host: String, port: Int): Socket {
            val socket = SSLSocketFactory.getDefault().createSocket()
            socket.connect(InetSocketAddress(host, port), 5_000)
            return socket
        }
    }

    override suspend fun download(
        progress: (progress01: Float, currentMbps: Float) -> Unit
    ): SpeedTestResult {
        val server = locate()
        val session = connect(server.downloadUrl)
        try {
            return runDownload(session, server.host, progress)
        } finally {
            session.closeQuietly()
        }
    }

    override suspend fun upload(
        progress: (progress01: Float, currentMbps: Float) -> Unit
    ): SpeedTestResult {
        val server = locate()
        val session = connect(server.uploadUrl)
        try {
            return runUpload(session, server.host, progress)
        } finally {
            session.closeQuietly()
        }
    }

    // ---- discovery -------------------------------------------------------

    data class Ndt7Server(val host: String, val downloadUrl: String, val uploadUrl: String)

    /** Discovers the nearest server; throws [IOException] with a short, user-facing reason. */
    @Throws(IOException::class)
    suspend fun locate(): Ndt7Server {
        val body = try {
            locateGet(LOCATE_URL)
        } catch (e: IOException) {
            throw IOException("Could not reach the M-Lab server list (${e.message})", e)
        }
        return parseLocateServers(body)
            ?: throw IOException("No M-Lab server found nearby — try again later")
    }

    // ---- WebSocket session ------------------------------------------------

    private inner class WsSession(val socket: Socket, val url: String) {
        val host: String = URL(url).host
        val pathAndQuery: String = run {
            val u = URL(url)
            val path = u.path.ifBlank { "/" }
            if (u.query.isNullOrBlank()) path else "$path?${u.query}"
        }
        val input = socket.getInputStream()
        val output = socket.getOutputStream()

        init {
            socket.soTimeout = 5_000
        }

        /** Performs the upgrade handshake; throws on any mismatch. */
        @Throws(IOException::class)
        fun handshake() {
            val key = Ndt7WebSocket.randomKey()
            val request = Ndt7WebSocket.handshakeRequest(host, pathWithDuration(), key)
            output.write(request.toByteArray(Charsets.UTF_8))
            output.flush()
            val headers = Ndt7WebSocket.readHeaderLines(input)
            val expected = Ndt7WebSocket.computeAccept(key)
            if (!Ndt7WebSocket.isValidHandshakeResponse(headers, expected)) {
                throw IOException("M-Lab server rejected the WebSocket upgrade")
            }
            socket.soTimeout = 1_000
        }

        /** The server honours an explicit `duration` query parameter (spec example). */
        private fun pathWithDuration(): String {
            val sep = if (pathAndQuery.contains('?')) "&" else "?"
            return "$pathAndQuery${sep}duration=10"
        }

        fun closeQuietly() {
            runCatching {
                output.write(Ndt7WebSocket.closeFrame())
                output.flush()
            }
            runCatching { socket.close() }
        }
    }

    private fun connect(url: String): WsSession {
        val parsed = URL(url)
        val host = parsed.host
        val port = if (parsed.port > 0) parsed.port else 443
        val socket = socketOpener.open(host, port)
        val session = WsSession(socket, url)
        try {
            session.handshake()
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        }
        return session
    }

    // ---- download ---------------------------------------------------------

    private suspend fun runDownload(
        session: WsSession,
        serverHost: String,
        progress: (Float, Float) -> Unit
    ): SpeedTestResult {
        val startMs = System.currentTimeMillis()
        var bytes = 0L
        var peakMbps = 0f
        var lastSampleMs = startMs
        var serverAppInfo: AppInfoSample? = null
        while (true) {
            coroutineContext.ensureActive()
            if (System.currentTimeMillis() - startMs >= testDurationMs) break
            val frame = try {
                Ndt7WebSocket.readMessage(session.input, session.output)
            } catch (e: SocketTimeoutException) {
                continue // No frame within 1 s — re-check the clock and cancellation.
            }
            if (frame == null) {
                // The server closed the connection: the test is over.
                break
            }
            if (frame.isBinary) {
                bytes += frame.payload.size
            } else if (frame.isText) {
                parseAppInfo(String(frame.payload, Charsets.UTF_8))?.let { serverAppInfo = it }
            }
            val now = System.currentTimeMillis()
            if (now - lastSampleMs >= sampleEveryMs) {
                lastSampleMs = now
                val elapsedNow = now - startMs
                val current = SpeedTestProviders.mbps(bytes, elapsedNow)
                if (current > peakMbps) peakMbps = current
                progress(elapsedNow.toFloat() / testDurationMs, current)
            }
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        if (bytes == 0L) {
            throw IOException("M-Lab download returned no data — check the connection and retry")
        }
        val mean = SpeedTestProviders.mbps(bytes, elapsedMs)
        return SpeedTestResult(
            meanMbps = mean,
            peakMbps = max(peakMbps, mean),
            bytesTransferred = bytes,
            durationMs = elapsedMs,
            serverHost = serverHost,
            serverMeanMbps = serverAppInfo?.let { SpeedTestProviders.mbps(it.numBytes, it.elapsedUs / 1000) }
        )
    }

    // ---- upload -----------------------------------------------------------

    private suspend fun runUpload(
        session: WsSession,
        serverHost: String,
        progress: (Float, Float) -> Unit
    ): SpeedTestResult {
        val startMs = System.currentTimeMillis()
        var bytesSent = 0L
        var frameSize = 8 * 1024
        var peakMbps = 0f
        var lastSampleMs = startMs
        var serverAppInfo: AppInfoSample? = null
        return coroutineScope {
            // The server sends AppInfo measurements during the upload; keep
            // reading them on a child job so its send buffer never stalls us.
            val readerJob = launchUploadReader(session) { text ->
                parseAppInfo(text)?.let { serverAppInfo = it }
            }
            try {
                val payload = ByteArray(1 shl 20)
                java.security.SecureRandom().nextBytes(payload)
                while (true) {
                    coroutineContext.ensureActive()
                    if (System.currentTimeMillis() - startMs >= testDurationMs) break
                    frameSize = Ndt7WebSocket.nextUploadFrameSize(bytesSent, frameSize)
                    val chunk = payload.copyOf(frameSize)
                    try {
                        session.output.write(
                            Ndt7WebSocket.encodeFrame(
                                Ndt7WebSocket.OPCODE_BINARY,
                                chunk,
                                Ndt7WebSocket.freshMask()
                            )
                        )
                        session.output.flush()
                    } catch (e: IOException) {
                        throw IOException("M-Lab upload failed (${e.message})", e)
                    }
                    bytesSent += frameSize
                    val now = System.currentTimeMillis()
                    if (now - lastSampleMs >= sampleEveryMs) {
                        lastSampleMs = now
                        val elapsedNow = now - startMs
                        val current = SpeedTestProviders.mbps(bytesSent, elapsedNow)
                        if (current > peakMbps) peakMbps = current
                        progress(elapsedNow.toFloat() / testDurationMs, current)
                    }
                }
            } finally {
                readerJob.cancel()
            }
            val elapsedMs = System.currentTimeMillis() - startMs
            if (bytesSent == 0L) {
                throw IOException("M-Lab upload sent no data — check the connection and retry")
            }
            // The server's own byte counter is the ground truth for upload.
            val serverMean = serverAppInfo?.let { SpeedTestProviders.mbps(it.numBytes, it.elapsedUs / 1000) }
            val mean = SpeedTestProviders.mbps(bytesSent, elapsedMs)
            SpeedTestResult(
                meanMbps = serverMean ?: mean,
                peakMbps = max(peakMbps, serverMean ?: mean),
                bytesTransferred = bytesSent,
                durationMs = elapsedMs,
                serverHost = serverHost,
                serverMeanMbps = serverMean
            )
        }
    }

    /** Reads server text messages on a child job until cancelled. */
    private fun CoroutineScope.launchUploadReader(
        session: WsSession,
        onText: (String) -> Unit
    ) = launch(Dispatchers.IO) {
        while (true) {
            val frame = try {
                Ndt7WebSocket.readMessage(session.input, session.output)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: IOException) {
                return@launch
            } ?: return@launch
            if (frame.isText) {
                onText(String(frame.payload, Charsets.UTF_8))
            }
        }
    }

    // ---- pure helpers (unit-tested) ----------------------------------------

    /** One AppInfo measurement from a server text message, if present. */
    data class AppInfoSample(val numBytes: Long, val elapsedUs: Long)

    companion object {
        const val LOCATE_URL: String = "https://locate.measurementlab.net/v2/nearest/ndt/ndt7"

        /** Default Locate fetch: 5 s connect/read timeouts, 429 surfaced plainly. */
        fun defaultLocateGet(url: String): String {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.setRequestProperty("Accept", "application/json")
                val code = connection.responseCode
                if (code == 429) throw IOException("M-Lab is busy (rate limited) — try again in a few minutes")
                if (code != HttpURLConnection.HTTP_OK) throw IOException("M-Lab server list returned HTTP $code")
                return connection.inputStream.bufferedReader(Charsets.UTF_8).readText()
            } finally {
                connection.disconnect()
            }
        }

        /**
         * Parses a Locate v2 response into the first server's download/upload
         * URLs. Tolerant: reads the `urls` map first, then scans any string
         * value for the two paths, so a field rename does not break discovery.
         */
        fun parseLocateServers(json: String): Ndt7Server? {
            val download = findLocateUrl(json, "/ndt/v7/download")
            val upload = findLocateUrl(json, "/ndt/v7/upload")
            if (download == null || upload == null) return null
            // URI, not URL: java.net.URL throws MalformedURLException for
            // the "wss" scheme ("unknown protocol"), which silently nulled
            // every Locate response (caught by SpeedTestProvidersTest).
            val host = runCatching { URI(download).host }.getOrNull().orEmpty()
            if (host.isBlank()) return null
            return Ndt7Server(host = host, downloadUrl = download, uploadUrl = upload)
        }

        private fun findLocateUrl(json: String, path: String): String? {
            // Preferred shape: results[0].urls["wss:///ndt/v7/..."].
            runCatching {
                val root = JSONObject(json)
                val results = root.optJSONArray("results") ?: return@runCatching null
                for (i in 0 until results.length()) {
                    val urls = results.optJSONObject(i)?.optJSONObject("urls") ?: continue
                    val keys = urls.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key.contains(path)) return@runCatching urls.optString(key)
                    }
                }
                null
            }.getOrNull()?.let { return it }
            // Fallback: any string value containing the path.
            val regex = Regex("\"(https?://[^\"\\\\]*${Regex.escape(path)}[^\"\\\\]*)\"")
            return regex.find(json)?.groupValues?.getOrNull(1)
        }

        /**
         * Parses an NDT7 measurement text message. Accepts both the spec's
         * `{"AppInfo": {"NumBytes": …, "ElapsedTime": …}}` (ElapsedTime in
         * microseconds) and the lowercase `app_info` spelling.
         */
        fun parseAppInfo(json: String): AppInfoSample? {
            return runCatching {
                val root = JSONObject(json)
                val appInfo = when {
                    root.has("AppInfo") -> root.optJSONObject("AppInfo")
                    root.has("app_info") -> root.optJSONObject("app_info")
                    else -> null
                } ?: return null
                val bytes = when {
                    appInfo.has("NumBytes") -> appInfo.optLong("NumBytes", -1L)
                    appInfo.has("num_bytes") -> appInfo.optLong("num_bytes", -1L)
                    else -> -1L
                }
                val elapsedUs = when {
                    appInfo.has("ElapsedTime") -> appInfo.optLong("ElapsedTime", -1L)
                    appInfo.has("elapsed_time") -> appInfo.optLong("elapsed_time", -1L)
                    else -> -1L
                }
                if (bytes < 0 || elapsedUs <= 0) null else AppInfoSample(bytes, elapsedUs)
            }.getOrNull()
        }
    }
}
