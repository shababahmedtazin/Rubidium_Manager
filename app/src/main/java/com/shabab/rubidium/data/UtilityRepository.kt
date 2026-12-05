package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.WifiTelemetry
import kotlinx.coroutines.flow.Flow

enum class ChargerVerdict(val label: String) {
    FAST("Fast"),
    NORMAL("Normal"),
    SLOW("Slow");

    companion object {
        fun fromWatts(watts: Float): ChargerVerdict = when {
            watts >= 18f -> FAST
            watts >= 7.5f -> NORMAL
            else -> SLOW
        }
    }
}

data class ChargerReadingRecord(
    val id: String,
    val name: String,
    val peakWatts: Float,
    val avgWatts: Float,
    val voltageV: Float,
    val currentMa: Int,
    val chargerType: String,
    val verdict: ChargerVerdict,
    val timestampMillis: Long
)

data class PingHostEntry(
    val id: String,
    val label: String,
    val hostUrl: String,
    val latencyMs: Int? = null,
    val reachabilityOk: Boolean? = null,
    val statusNote: String = "Not checked",
    val isChecking: Boolean = false
)

data class SpeedTestSnapshot(
    val isRunning: Boolean = false,
    val phaseLabel: String = "Ready",
    val progress: Float = 0f,
    val downloadMbps: Float? = null,
    val uploadMbps: Float? = null,
    val pingMs: Int? = null,
    val jitterMs: Int? = null,
    val historyMbps: List<Float> = emptyList(),
    val hasRun: Boolean = false
)

enum class WifiBandFilter(val label: String) {
    ALL("All"),
    GHZ_24("2.4 GHz"),
    GHZ_5("5 GHz"),
    GHZ_6("6 GHz")
}

data class WifiChannelBar(
    val band: String,
    val channel: Int,
    val congestionScore: Float,
    val networkCount: Int,
    val strongestDbm: Int?,
    val isRecommended: Boolean
)

data class WifiAnalyzerSnapshot(
    val availability: LabAvailability,
    val telemetry: WifiTelemetry,
    val bestChannelLabel: String,
    val bestChannelReason: String,
    val channelBars: List<WifiChannelBar>
)

interface UtilityRepository {
    fun observeChargerComparisons(): Flow<List<ChargerReadingRecord>>
    suspend fun saveChargerReading(
        name: String,
        peakWatts: Float,
        avgWatts: Float,
        voltageV: Float,
        currentMa: Int,
        chargerType: String
    )
    suspend fun deleteChargerReading(id: String)
    suspend fun clearChargerReadings()

    fun observeWifiAnalyzer(
        bandFilter: WifiBandFilter,
        scanNonce: Int,
        hasNearbyPermission: Boolean
    ): Flow<ResourceState<WifiAnalyzerSnapshot>>

    fun observePingHosts(): Flow<List<PingHostEntry>>
    fun observeSpeedTest(): Flow<SpeedTestSnapshot>
    suspend fun addPingHost(label: String, hostUrl: String)
    suspend fun removePingHost(id: String)
    suspend fun restoreDefaultPingHosts()
    suspend fun runPingChecks(): Result<Unit>
    suspend fun startSpeedTest()
}
