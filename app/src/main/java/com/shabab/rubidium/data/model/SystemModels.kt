package com.shabab.rubidium.data.model

enum class NetworkTransport(val label: String) {
    WIFI("Wi-Fi 6E"),
    MOBILE("5G SA")
}

enum class ThermalStatus(val label: String) {
    NONE("None"),
    LIGHT("Light"),
    MODERATE("Moderate"),
    SEVERE("Severe")
}

enum class CpuGovernor(val label: String) {
    SCHEDUTIL("schedutil"),
    PERFORMANCE("performance"),
    POWERSAVE("powersave")
}

enum class SamplingRate(val millis: Long, val label: String) {
    MS_500(500L, "0.5s"),
    S_1(1000L, "1s"),
    S_2(2000L, "2s"),
    S_5(5000L, "5s")
}

data class CpuCoreMetric(
    val index: Int,
    val cluster: String,
    val currentMhz: Int,
    val maxMhz: Int,
    val loadPercent: Float
)

data class ProcessEntry(
    val pid: Int,
    val name: String,
    val packageName: String,
    val cpuPercent: Float,
    val ramMb: Int,
    val threads: Int,
    val uptimeLabel: String,
    val sparkline: List<Float>
)

data class DeckSuggestion(
    val id: String,
    val metricValue: String,
    val title: String,
    val subtitle: String,
    val actionLabel: String,
    val targetTag: String
)

data class SystemSnapshot(
    val cpuLoadPercent: Float,
    /**
     * W3.1 — average per-core frequency load estimate (current ÷ max × 100
     * over cores with a readable frequency). This is what the UI shows as
     * CPU load: /proc/stat system load is not exposed to apps, so
     * [cpuLoadPercent] is only a /proc/stat reading when the file happens
     * to be readable, and 0 + "cpu_load" in [unavailableFields] otherwise.
     */
    val cpuFreqLoadPercent: Float = 0f,
    val cpuCores: List<CpuCoreMetric>,
    val governor: CpuGovernor,
    val cpuHistory60s: List<Float>,
    val ramTotalMb: Int,
    val ramUsedMb: Int,
    val ramFreeMb: Int,
    val ramCachedMb: Int,
    val ramSwapUsedMb: Int,
    val ramSwapTotalMb: Int,
    val ramHistory60s: List<Float>,
    val storagePercent: Float,
    val batteryPercent: Float,
    val netDownKbps: Int,
    val netUpKbps: Int,
    val netSessionDownMb: Float,
    val netSessionUpMb: Float,
    val netPeakDownKbps: Int,
    val netTransport: NetworkTransport,
    val netHistory60s: List<Float>,
    val cpuTempC: Float,
    val batteryTempC: Float,
    /** W3.2 — battery discharge power in watts, null when the device does not report it. */
    val batteryPowerW: Float? = null,
    val thermalStatus: ThermalStatus,
    /** W3.2 — raw PowerManager headroom: 0 = cool, 1 = severe-throttling threshold; null when unsupported. */
    val thermalHeadroom: Float? = null,
    val thermalHistory60s: List<Float>,
    val processes: List<ProcessEntry>,
    /**
     * Fields this device will not reveal, named so the UI can say so instead
     * of showing a made-up number. "processes" is always present on
     * Android 8+ (per-app CPU/RAM is not exposed to third-party apps);
     * "cpu_load" / "cpu_cores" appear when /proc or cpufreq is unreadable.
     */
    val unavailableFields: Set<String> = emptySet()
) {
    val ramPercent: Float
        get() = ((ramUsedMb.toFloat() / ramTotalMb.toFloat()) * 100f).coerceIn(0f, 100f)
}
