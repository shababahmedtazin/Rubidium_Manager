package com.shabab.rubidium.data.fake

import android.os.SystemClock
import com.shabab.rubidium.data.ChargerReadingRecord
import com.shabab.rubidium.data.ChargerVerdict
import com.shabab.rubidium.data.PingHostEntry
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.SpeedTestSnapshot
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.WifiAnalyzerSnapshot
import com.shabab.rubidium.data.WifiBandFilter
import com.shabab.rubidium.data.WifiChannelBar
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SimulatedAvailability
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

class FakeUtilityRepository(
    private val preferencesRepository: PreferencesRepository? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val httpPingExecutor: suspend (String) -> Pair<Int?, String> = ::defaultHttpPing
) : UtilityRepository {

    private val comparisonsFlow = MutableStateFlow(
        listOf(
            ChargerReadingRecord(
                id = "chg_45w",
                name = "45W brick + USB-C cable",
                peakWatts = 38.4f,
                avgWatts = 34.1f,
                voltageV = 9.02f,
                currentMa = 4257,
                chargerType = "AC",
                verdict = ChargerVerdict.FAST,
                timestampMillis = 1_760_000_000_000L
            ),
            ChargerReadingRecord(
                id = "chg_20w",
                name = "20W travel cube + braided cable",
                peakWatts = 18.6f,
                avgWatts = 16.9f,
                voltageV = 8.95f,
                currentMa = 2078,
                chargerType = "AC",
                verdict = ChargerVerdict.FAST,
                timestampMillis = 1_759_900_000_000L
            ),
            ChargerReadingRecord(
                id = "chg_laptop_usb",
                name = "Laptop USB-A port",
                peakWatts = 4.4f,
                avgWatts = 4.1f,
                voltageV = 4.96f,
                currentMa = 887,
                chargerType = "USB",
                verdict = ChargerVerdict.SLOW,
                timestampMillis = 1_759_800_000_000L
            )
        ).sortedByDescending { it.peakWatts }
    )

    private val pingHostsFlow = MutableStateFlow(defaultPingHosts())
    private val speedTestFlow = MutableStateFlow(SpeedTestSnapshot())

    override fun observeChargerComparisons(): Flow<List<ChargerReadingRecord>> = comparisonsFlow

    override suspend fun saveChargerReading(
        name: String,
        peakWatts: Float,
        avgWatts: Float,
        voltageV: Float,
        currentMa: Int,
        chargerType: String
    ) {
        val cleanName = name.trim().ifBlank { "Charger reading" }
        val safePeak = peakWatts.coerceAtLeast(0f)
        val record = ChargerReadingRecord(
            id = "chg_${System.currentTimeMillis()}",
            name = cleanName,
            peakWatts = safePeak,
            avgWatts = avgWatts.coerceAtLeast(0f),
            voltageV = voltageV.coerceAtLeast(0f),
            currentMa = currentMa,
            chargerType = chargerType.ifBlank { "AC" },
            verdict = ChargerVerdict.fromWatts(safePeak),
            timestampMillis = System.currentTimeMillis()
        )
        comparisonsFlow.value = (listOf(record) + comparisonsFlow.value)
            .sortedByDescending { it.peakWatts }
    }

    override suspend fun deleteChargerReading(id: String) {
        comparisonsFlow.value = comparisonsFlow.value.filterNot { it.id == id }
    }

    override suspend fun clearChargerReadings() {
        comparisonsFlow.value = emptyList()
    }

    override fun observeWifiAnalyzer(
        bandFilter: WifiBandFilter,
        scanNonce: Int,
        hasNearbyPermission: Boolean
    ): Flow<ResourceState<WifiAnalyzerSnapshot>> {
        val prefsFlow = preferencesRepository?.preferences ?: flowOf(InstrumentPreferences())
        val tickFlow = flow {
            var tick = 0L
            emit(tick)
            while (true) {
                delay(1_800L)
                tick += 1L
                emit(tick)
            }
        }
        return combine(prefsFlow, tickFlow) { prefs, tick ->
            val sim = prefs.simulatedAvailability
            val availability = when (sim) {
                SimulatedAvailability.AVAILABLE -> if (hasNearbyPermission) {
                    LabAvailability.Available
                } else {
                    LabAvailability.NeedsPermission(
                        permissionType = "Nearby Wi-Fi / Location",
                        reason = "Android requires nearby Wi-Fi or location access to read surrounding BSSID channels.",
                        worksWithoutIt = "Only passive band channel suggestions are shown without live scans."
                    )
                }
                SimulatedAvailability.NEEDS_PERMISSION -> LabAvailability.NeedsPermission(
                    permissionType = "Nearby Wi-Fi / Location",
                    reason = "Grant nearby Wi-Fi / location access to scan nearby routers and channel overlap.",
                    worksWithoutIt = "Channel reference remains visible with simulated signal telemetry."
                )
                SimulatedAvailability.LIMITED -> LabAvailability.Limited(
                    reason = "Android throttles background Wi-Fi scans to 4 scans per 2 minutes.",
                    explanation = "Results use cached scan data between system throttling windows."
                )
                SimulatedAvailability.UNSUPPORTED -> LabAvailability.Unsupported
            }
            val telemetry = FakeLabConnectivityTelemetryCatalog.buildWifi(
                tick = tick,
                availability = availability,
                hasNearbyPermission = hasNearbyPermission,
                scanNonce = scanNonce
            )
            val filteredNetworks = when (bandFilter) {
                WifiBandFilter.ALL -> telemetry.nearbyNetworks
                WifiBandFilter.GHZ_24 -> telemetry.nearbyNetworks.filter { it.band == "2.4 GHz" }
                WifiBandFilter.GHZ_5 -> telemetry.nearbyNetworks.filter { it.band == "5 GHz" }
                WifiBandFilter.GHZ_6 -> telemetry.nearbyNetworks.filter { it.band == "6 GHz" }
            }
            val candidateChannels = when (bandFilter) {
                WifiBandFilter.GHZ_24 -> listOf("2.4 GHz" to 1, "2.4 GHz" to 6, "2.4 GHz" to 11)
                WifiBandFilter.GHZ_5 -> listOf("5 GHz" to 36, "5 GHz" to 44, "5 GHz" to 149, "5 GHz" to 161)
                WifiBandFilter.GHZ_6 -> listOf("6 GHz" to 37, "6 GHz" to 53, "6 GHz" to 69, "6 GHz" to 85)
                WifiBandFilter.ALL -> listOf(
                    "2.4 GHz" to 1,
                    "2.4 GHz" to 6,
                    "2.4 GHz" to 11,
                    "5 GHz" to 36,
                    "5 GHz" to 149,
                    "5 GHz" to 161,
                    "6 GHz" to 37,
                    "6 GHz" to 69
                )
            }
            val rawBars = candidateChannels.map { (band, ch) ->
                val matching = filteredNetworks.filter { it.band == band && it.channel == ch }
                val congestion = if (matching.isEmpty()) {
                    0.12f
                } else {
                    val sumPower = matching.sumOf { ((it.rssiDbm + 100).coerceIn(5, 70)).toDouble() }.toFloat()
                    (sumPower / 110f).coerceIn(0.22f, 1f)
                }
                WifiChannelBar(
                    band = band,
                    channel = ch,
                    congestionScore = congestion,
                    networkCount = matching.size,
                    strongestDbm = matching.maxOfOrNull { it.rssiDbm },
                    isRecommended = false
                )
            }
            val bestBar = rawBars.minWithOrNull(
                compareBy<WifiChannelBar> { it.networkCount }.thenBy { it.congestionScore }
            )
            val channelBars = rawBars.map { bar ->
                bar.copy(isRecommended = bestBar != null && bar.band == bestBar.band && bar.channel == bestBar.channel)
            }
            val bestLabel = if (bestBar != null) {
                "Channel ${bestBar.channel} (${bestBar.band})"
            } else {
                "Channel 149 (5 GHz)"
            }
            val bestReason = if (bestBar != null && bestBar.networkCount == 0) {
                "No nearby APs detected on ${bestBar.band} ch ${bestBar.channel} · lowest co-channel interference."
            } else {
                "Quietest observed channel with ${bestBar?.networkCount ?: 0} overlapping network(s)."
            }
            ResourceState.Success(
                WifiAnalyzerSnapshot(
                    availability = availability,
                    telemetry = telemetry.copy(nearbyNetworks = filteredNetworks),
                    bestChannelLabel = bestLabel,
                    bestChannelReason = bestReason,
                    channelBars = channelBars
                )
            )
        }
    }

    override fun observePingHosts(): Flow<List<PingHostEntry>> = pingHostsFlow

    override fun observeSpeedTest(): Flow<SpeedTestSnapshot> = speedTestFlow

    override suspend fun addPingHost(label: String, hostUrl: String) {
        val rawUrl = hostUrl.trim()
        if (rawUrl.isBlank()) return
        val normalizedUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        val cleanLabel = label.trim().ifBlank {
            runCatching { URL(normalizedUrl).host }.getOrNull().orEmpty().ifBlank { rawUrl }
        }
        val entry = PingHostEntry(
            id = "host_${System.currentTimeMillis()}",
            label = cleanLabel,
            hostUrl = normalizedUrl
        )
        pingHostsFlow.value = pingHostsFlow.value + entry
    }

    override suspend fun removePingHost(id: String) {
        pingHostsFlow.value = pingHostsFlow.value.filterNot { it.id == id }
    }

    override suspend fun restoreDefaultPingHosts() {
        pingHostsFlow.value = defaultPingHosts()
    }

    override suspend fun runPingChecks(): Result<Unit> = withContext(ioDispatcher) {
        val current = pingHostsFlow.value
        if (current.isEmpty()) return@withContext Result.success(Unit)
        pingHostsFlow.value = current.map { it.copy(isChecking = true, statusNote = "Checking…") }

        var anySucceeded = false
        val updated = current.map { entry ->
            val (latencyMs, note) = httpPingExecutor(entry.hostUrl)
            if (latencyMs != null) anySucceeded = true
            entry.copy(
                latencyMs = latencyMs,
                reachabilityOk = latencyMs != null,
                statusNote = note,
                isChecking = false
            )
        }
        pingHostsFlow.value = updated
        if (anySucceeded) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("All hosts failed to respond. Check connectivity and retry."))
        }
    }

    override suspend fun startSpeedTest() {
        if (speedTestFlow.value.isRunning) return
        val dlSeries = listOf(42.5f, 96.2f, 168.4f, 214.8f, 241.3f, 248.6f, 254.2f)
        val ulSeries = listOf(18.4f, 34.9f, 52.1f, 64.5f, 71.2f, 74.8f)

        speedTestFlow.value = SpeedTestSnapshot(
            isRunning = true,
            phaseLabel = "Measuring latency…",
            progress = 0.08f,
            pingMs = 19,
            jitterMs = 3,
            historyMbps = listOf(0f),
            hasRun = false
        )
        delay(220L)

        dlSeries.forEachIndexed { idx, mbps ->
            speedTestFlow.value = speedTestFlow.value.copy(
                isRunning = true,
                phaseLabel = "Downloading (Estimated)…",
                progress = 0.15f + ((idx + 1f) / dlSeries.size) * 0.45f,
                downloadMbps = mbps,
                historyMbps = (speedTestFlow.value.historyMbps + mbps).takeLast(14)
            )
            delay(180L)
        }

        ulSeries.forEachIndexed { idx, mbps ->
            speedTestFlow.value = speedTestFlow.value.copy(
                isRunning = true,
                phaseLabel = "Uploading (Estimated)…",
                progress = 0.60f + ((idx + 1f) / ulSeries.size) * 0.38f,
                uploadMbps = mbps,
                historyMbps = (speedTestFlow.value.historyMbps + mbps).takeLast(14)
            )
            delay(180L)
        }

        speedTestFlow.value = speedTestFlow.value.copy(
            isRunning = false,
            phaseLabel = "Complete (Estimated)",
            progress = 1f,
            downloadMbps = dlSeries.last(),
            uploadMbps = ulSeries.last(),
            pingMs = 19,
            jitterMs = 3,
            hasRun = true
        )
    }

    companion object {
        private fun defaultPingHosts(): List<PingHostEntry> = listOf(
            PingHostEntry(
                id = "host_gstatic",
                label = "Google Connectivity",
                hostUrl = "https://connectivitycheck.gstatic.com/generate_204"
            ),
            PingHostEntry(
                id = "host_cloudflare",
                label = "Cloudflare DNS",
                hostUrl = "https://1.1.1.1/cdn-cgi/trace"
            ),
            PingHostEntry(
                id = "host_android",
                label = "Android Developers",
                hostUrl = "https://developer.android.com/"
            )
        )

        fun defaultHttpPing(hostUrl: String): Pair<Int?, String> {
            return runCatching {
                val url = URL(hostUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 1_800
                    readTimeout = 1_800
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Rubidium-ConnectivityCheck/1.0")
                }
                val startNs = SystemClock.elapsedRealtimeNanos()
                try {
                    val code = conn.responseCode
                    val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L)
                        .toInt()
                        .coerceAtLeast(1)
                    if (code in 200..499) {
                        elapsedMs to "HTTP $code · ${elapsedMs} ms"
                    } else {
                        null to "HTTP $code"
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrElse { err ->
                null to (err.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Unreachable")
            }
        }
    }
}
