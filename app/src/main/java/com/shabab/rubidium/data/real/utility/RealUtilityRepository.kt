package com.shabab.rubidium.data.real.utility

import android.content.Context
import com.shabab.rubidium.data.ChargerReadingRecord
import com.shabab.rubidium.data.ChargerVerdict
import com.shabab.rubidium.data.PingHostEntry
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.SpeedTestSnapshot
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.WifiAnalyzerSnapshot
import com.shabab.rubidium.data.WifiBandFilter
import com.shabab.rubidium.data.WifiChannelBar
import com.shabab.rubidium.data.defaultPingHostEntries
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.real.SamplingHub
import com.shabab.rubidium.data.real.usedphone.ChargerReadingsStore
import com.shabab.rubidium.data.real.connectivity.CloudflareProvider
import com.shabab.rubidium.data.real.connectivity.Ndt7Provider
import com.shabab.rubidium.data.real.connectivity.SpeedTestProvider
import com.shabab.rubidium.data.real.connectivity.SpeedTestProviders
import com.shabab.rubidium.data.real.connectivity.TcpPing
import com.shabab.rubidium.data.real.connectivity.WifiMath
import com.shabab.rubidium.data.real.connectivity.WifiTelemetryReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.net.URL

/**
 * W6.1 — real Wi-Fi analyzer. Wraps [FakeUtilityRepository][com.shabab.rubidium.data.fake.FakeUtilityRepository]
 * and overrides [observeWifiAnalyzer]; W6.6 adds the real TCP ping ([runPingChecks])
 * and the real speed test ([startSpeedTest], NDT7 by default, Cloudflare
 * disabled — see docs/speedtest-providers.md). W10.4 adds charger
 * comparisons persisted in DataStore ([ChargerReadingsStore]) — the
 * fake's in-memory-only saves are no longer used in real mode.
 *
 * The analyzer shares the Lab module's [WifiTelemetryReader] (one reader,
 * one set of callbacks) and re-reads it at 1 Hz while collected, so the
 * signal meter is live. A fresh scan is requested on every (re)collection
 * — the ViewModel recreates the flow when the user taps Rescan, which is
 * exactly the rescan signal. Registration is reference-counted in the
 * reader, so the Lab module and the analyzer never double-register.
 *
 * Best channel is [WifiMath]'s frequency-space scorer over the real scan
 * results (see docs/wifi-permission-notes.md for the permission story and
 * docs/speedtest-providers.md for the W6.6 speed-test providers). The
 * congestion score reuses the fake's 0.12–1.0 scale so the existing
 * channel graph renders unchanged — only the inputs are real now.
 * Without the nearby permission the list is empty and the snapshot
 * reports NeedsPermission; nothing is simulated to fill it.
 *
 * Ping hosts are owned here (in-memory, seeded with the prompt defaults);
 * the speed-test provider comes from preferences
 * (`speedTestProviderId`, NDT7 by default — an id of "cloudflare" falls
 * back to NDT7 because Cloudflare is disabled on this build).
 */
class RealUtilityRepository(
    context: Context,
    delegate: UtilityRepository,
    private val preferencesRepository: PreferencesRepository? = null,
    private val wifiReader: WifiTelemetryReader = WifiTelemetryReader(context),
    private val samplingHub: SamplingHub = SamplingHub()
) : UtilityRepository by delegate {

    // W6.6 — ping hosts + speed-test state are owned here in real mode
    // (the delegate's flows are the fake's simulated ones).
    private val pingHostsFlow = MutableStateFlow(defaultPingHostEntries())
    private val speedTestFlow = MutableStateFlow(SpeedTestSnapshot())

    // W10.4 — charger readings persist in DataStore (remaining-fakes
    // §1.2); the list starts empty and is capped at 50, newest first
    // by peak watts.
    private val chargerReadingsStore = ChargerReadingsStore(context)

    override fun observePingHosts(): Flow<List<PingHostEntry>> = pingHostsFlow

    override fun observeSpeedTest(): Flow<SpeedTestSnapshot> = speedTestFlow

    override fun observeChargerComparisons(): Flow<List<ChargerReadingRecord>> =
        chargerReadingsStore.observe()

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
        chargerReadingsStore.save(record)
    }

    override suspend fun deleteChargerReading(id: String) {
        chargerReadingsStore.delete(id)
    }

    override suspend fun clearChargerReadings() {
        chargerReadingsStore.clear()
    }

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
        pingHostsFlow.value = defaultPingHostEntries()
    }

    /**
     * W6.6 — real TCP ping: 10 TCP connects to :443 per host
     * ([TcpPing]), sequentially so one slow host cannot flood the network.
     * Each entry gets min/avg/max/jitter/loss %; the UI labels it
     * "TCP connect time (not ICMP)". Returns failure only when every host
     * failed, matching the fake's contract.
     */
    override suspend fun runPingChecks(): Result<Unit> = withContext(Dispatchers.IO) {
        val current = pingHostsFlow.value
        if (current.isEmpty()) return@withContext Result.success(Unit)
        pingHostsFlow.value = current.map { it.copy(isChecking = true, statusNote = "Checking…") }

        var anySucceeded = false
        val updated = current.map { entry ->
            ensureActive()
            val host = TcpPing.hostFromEntry(entry.hostUrl)
            val stats = runCatching { TcpPing.probeHost(host) }.getOrNull()
            val ok = stats != null && stats.received > 0
            if (ok) anySucceeded = true
            entry.copy(
                latencyMs = stats?.avgMs,
                reachabilityOk = ok,
                statusNote = if (stats == null || stats.received == 0) {
                    "No response (${TcpPing.SAMPLES_PER_HOST}/${TcpPing.SAMPLES_PER_HOST} lost)"
                } else {
                    "avg ${stats.avgMs} ms · ${stats.lossPercent}% loss"
                },
                isChecking = false,
                minMs = stats?.minMs,
                avgMs = stats?.avgMs,
                maxMs = stats?.maxMs,
                jitterMs = stats?.jitterMs,
                lossPct = stats?.lossPercent
            )
        }
        pingHostsFlow.value = updated
        if (anySucceeded) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("All hosts failed to respond. Check connectivity and retry."))
        }
    }

    /**
     * W6.6 — real speed test. Provider comes from preferences (NDT7 by
     * default; "cloudflare" falls back to NDT7 because Cloudflare is
     * disabled on this build). Runs in the caller's coroutine, so the UI
     * Cancel button cancels it; [CancellationException] is rethrown after
     * emitting the Cancelled snapshot, never swallowed.
     */
    override suspend fun startSpeedTest() {
        if (speedTestFlow.value.isRunning) return
        val provider = selectedProvider()
        speedTestFlow.value = SpeedTestSnapshot(
            isRunning = true,
            phaseLabel = "Finding server…",
            progress = 0.05f,
            historyMbps = listOf(0f),
            hasRun = false
        )
        try {
            val download = provider.download { progress01, currentMbps ->
                emitSpeedProgress(
                    phase = "Downloading…",
                    base = 0.10f,
                    span = 0.45f,
                    progress01 = progress01,
                    currentMbps = currentMbps,
                    downloadMbps = currentMbps
                )
            }
            // Latency is a short TCP probe of the server we just used —
            // a real round-trip number, not the ping tool's last result.
            val latency = download.serverHost?.let { host ->
                runCatching { TcpPing.probeHost(host, samples = 3) }.getOrNull()
            }
            speedTestFlow.value = speedTestFlow.value.copy(
                downloadMbps = download.meanMbps,
                pingMs = latency?.avgMs,
                jitterMs = latency?.jitterMs
            )
            val upload = provider.upload { progress01, currentMbps ->
                emitSpeedProgress(
                    phase = "Uploading…",
                    base = 0.60f,
                    span = 0.35f,
                    progress01 = progress01,
                    currentMbps = currentMbps,
                    uploadMbps = currentMbps
                )
            }
            speedTestFlow.value = speedTestFlow.value.copy(
                isRunning = false,
                phaseLabel = "Complete · ${provider.displayName}",
                progress = 1f,
                downloadMbps = download.meanMbps,
                uploadMbps = upload.meanMbps,
                hasRun = true
            )
        } catch (e: CancellationException) {
            speedTestFlow.value = speedTestFlow.value.copy(
                isRunning = false,
                phaseLabel = "Cancelled",
                hasRun = false
            )
            throw e
        } catch (e: Exception) {
            speedTestFlow.value = speedTestFlow.value.copy(
                isRunning = false,
                phaseLabel = "Failed: ${shortFailureMessage(e)}",
                hasRun = false
            )
        }
    }

    private fun emitSpeedProgress(
        phase: String,
        base: Float,
        span: Float,
        progress01: Float,
        currentMbps: Float,
        downloadMbps: Float? = null,
        uploadMbps: Float? = null
    ) {
        val current = speedTestFlow.value
        speedTestFlow.value = current.copy(
            isRunning = true,
            phaseLabel = phase,
            progress = (base + progress01 * span).coerceIn(0f, 1f),
            downloadMbps = downloadMbps ?: current.downloadMbps,
            uploadMbps = uploadMbps ?: current.uploadMbps,
            historyMbps = (current.historyMbps + currentMbps).takeLast(14)
        )
    }

    /** Short, user-facing failure text — never a stack trace in the UI. */
    private fun shortFailureMessage(e: Exception): String {
        val raw = e.message.orEmpty().trim()
        if (raw.isEmpty()) return "Speed test failed"
        return if (raw.length > 90) raw.take(87) + "…" else raw
    }

    private suspend fun selectedProvider(): SpeedTestProvider {
        val storedId = runCatching {
            preferencesRepository?.preferences?.first()?.speedTestProviderId
        }.getOrNull()
        val requested: SpeedTestProvider = when (SpeedTestProviders.normalize(storedId.orEmpty())) {
            SpeedTestProviders.CLOUDFLARE_ID -> CloudflareProvider()
            else -> Ndt7Provider()
        }
        // Cloudflare is disabled on this build: fall back to NDT7 rather
        // than failing a test the user started from a stale preference.
        return if (requested.isAvailable) requested else Ndt7Provider()
    }

    private fun simulatedAvailability(): Flow<SimulatedAvailability> =
        preferencesRepository?.preferences?.map { it.simulatedAvailability }
            ?: flowOf(SimulatedAvailability.AVAILABLE)

    override fun observeWifiAnalyzer(
        bandFilter: WifiBandFilter,
        scanNonce: Int,
        hasNearbyPermission: Boolean
    ): Flow<ResourceState<WifiAnalyzerSnapshot>> =
        combine(samplingHub.ticks(1_000L), simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = wifiReader.readSnapshot()
                val permitted = wifiReader.hasNearbyPermission()
                val availability = when {
                    sim != SimulatedAvailability.AVAILABLE ->
                        resolveSimulatedAvailability(sim, permitted)
                    !permitted -> LabAvailability.NeedsPermission(
                        permissionType = "Nearby Wi-Fi / Location",
                        reason = "Android requires nearby Wi-Fi or location access to read surrounding BSSID channels.",
                        worksWithoutIt = "Only passive band channel suggestions are shown without live scans."
                    )
                    !telemetry.wifiEnabled -> LabAvailability.Limited(
                        reason = "Wi-Fi is off",
                        explanation = "Turn Wi-Fi on to scan surrounding channels."
                    )
                    telemetry.scanThrottled -> LabAvailability.Limited(
                        reason = "Android throttles background Wi-Fi scans to 4 scans per 2 minutes.",
                        explanation = "Results use cached scan data between system throttling windows."
                    )
                    else -> LabAvailability.Available
                }
                val filtered = when (bandFilter) {
                    WifiBandFilter.ALL -> telemetry.nearbyNetworks
                    WifiBandFilter.GHZ_24 -> telemetry.nearbyNetworks.filter { it.band == "2.4 GHz" }
                    WifiBandFilter.GHZ_5 -> telemetry.nearbyNetworks.filter { it.band == "5 GHz" }
                    WifiBandFilter.GHZ_6 -> telemetry.nearbyNetworks.filter { it.band == "6 GHz" }
                }
                val aps = wifiReader.readScanResultsForScoring()
                val (bars, best) = buildChannelBars(bandFilter, aps)
                val bestLabel = best?.let { "Channel ${it.channel} (${it.band})" }
                    ?: "Channel 149 (5 GHz)"
                val bestReason = when {
                    best == null -> "No scan data yet — tap Rescan."
                    best.overlappingApCount == 0 ->
                        "No nearby APs detected on ${best.band} ch ${best.channel} · lowest co-channel interference."
                    else ->
                        "Quietest observed channel with ${best.overlappingApCount} overlapping network(s)."
                }
                ResourceState.Success(
                    WifiAnalyzerSnapshot(
                        availability = availability,
                        telemetry = telemetry.copy(nearbyNetworks = filtered),
                        bestChannelLabel = bestLabel,
                        bestChannelReason = bestReason,
                        channelBars = bars
                    )
                )
            }
            .onStart {
                // The flow is recreated per scanNonce, so a (re)collection
                // is the user's Rescan. acquire() already scanned on the
                // 0→1 transition; the explicit trigger covers the case
                // where the Lab module already holds the reader.
                if (!wifiReader.acquire()) {
                    wifiReader.triggerScan()
                }
            }
            .onCompletion { wifiReader.release() }
            .flowOn(Dispatchers.IO)

    private fun resolveSimulatedAvailability(
        sim: SimulatedAvailability,
        permitted: Boolean
    ): LabAvailability = when (sim) {
        SimulatedAvailability.AVAILABLE -> if (permitted) {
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

    /**
     * Channel bars for the selected filter plus the best channel across
     * the scored bands. Congestion reuses the fake's scale: 0.12 with no
     * overlapping APs, otherwise sum((level+100) clamped 5..70) / 110,
     * clamped 0.22..1.0. The recommendation comes from WifiMath's
     * interference-power scorer, not from the bar heuristic.
     */
    private fun buildChannelBars(
        bandFilter: WifiBandFilter,
        aps: List<WifiMath.ApForBestChannel>
    ): Pair<List<WifiChannelBar>, WifiMath.BestChannelResult?> {
        val candidates: List<Pair<String, Int>> = when (bandFilter) {
            WifiBandFilter.GHZ_24 -> listOf("2.4 GHz" to 1, "2.4 GHz" to 6, "2.4 GHz" to 11)
            WifiBandFilter.GHZ_5 -> listOf(
                "5 GHz" to 36, "5 GHz" to 44, "5 GHz" to 149, "5 GHz" to 161
            )
            WifiBandFilter.GHZ_6 -> listOf(
                "6 GHz" to 37, "6 GHz" to 53, "6 GHz" to 69, "6 GHz" to 85
            )
            WifiBandFilter.ALL -> listOf(
                "2.4 GHz" to 1, "2.4 GHz" to 6, "2.4 GHz" to 11,
                "5 GHz" to 36, "5 GHz" to 149, "5 GHz" to 161,
                "6 GHz" to 37, "6 GHz" to 69
            )
        }
        val bestPerBand = mapOf(
            "2.4 GHz" to WifiMath.bestChannel2g(aps),
            "5 GHz" to WifiMath.bestChannel5g(aps),
            "6 GHz" to WifiMath.bestChannel6g(aps)
        )
        val bestOverall = when (bandFilter) {
            WifiBandFilter.ALL -> bestPerBand.values.minByOrNull { it.interferenceMw }
            WifiBandFilter.GHZ_24 -> bestPerBand["2.4 GHz"]
            WifiBandFilter.GHZ_5 -> bestPerBand["5 GHz"]
            WifiBandFilter.GHZ_6 -> bestPerBand["6 GHz"]
        }
        val bars = candidates.map { (band, channel) ->
            val centerFreq = candidateCenterFreqMhz(band, channel)
            val overlapping = aps.filter { ap ->
                WifiMath.overlaps(centerFreq, ap)
            }
            val congestion = if (overlapping.isEmpty()) {
                0.12f
            } else {
                val sumPower = overlapping
                    .sumOf { (it.levelDbm + 100).coerceIn(5, 70).toDouble() }
                    .toFloat()
                (sumPower / 110f).coerceIn(0.22f, 1f)
            }
            WifiChannelBar(
                band = band,
                channel = channel,
                congestionScore = congestion,
                networkCount = overlapping.size,
                strongestDbm = overlapping.maxOfOrNull { it.levelDbm },
                isRecommended = bestOverall != null &&
                    bestOverall.band == band && bestOverall.channel == channel
            )
        }
        return bars to bestOverall
    }

    private fun candidateCenterFreqMhz(band: String, channel: Int): Int = when (band) {
        "2.4 GHz" -> if (channel == 14) 2484 else 2407 + 5 * channel
        "5 GHz" -> 5000 + 5 * channel
        "6 GHz" -> 5950 + 5 * channel
        else -> 0
    }
}
