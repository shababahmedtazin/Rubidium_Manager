package com.shabab.rubidium.data.real

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.model.CpuCoreMetric
import com.shabab.rubidium.data.model.CpuGovernor
import com.shabab.rubidium.data.model.NetworkTransport
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.ThermalStatus
import com.shabab.rubidium.data.real.cpu.CpuTopology
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import kotlin.math.roundToInt

/**
 * Slice 0 — real system telemetry.
 *
 * Real sources:
 * - Battery / temperature: sticky battery intent + PowerManager thermal status.
 * - RAM: ActivityManager.MemoryInfo + /proc/meminfo (cached, swap).
 * - Storage: StatFs on the data partition.
 * - Network: ConnectivityManager transport + TrafficStats deltas (session
 *   totals, current and peak rates).
 * - CPU load: /proc/stat deltas. Per-core frequency: cpufreq sysfs nodes.
 *   Governor: scaling_governor on cpu0.
 *
 * Honesty rules:
 * - CPU load / per-core MHz read 0 when /proc or cpufreq is unreadable on
 *   the device (some OEMs restrict them) — the snapshot's [unavailableFields]
 *   names those fields instead of faking a plausible number.
 * - The top-process list is EMPTY on Android 8+: per-app CPU/RAM is no
 *   longer exposed to third-party apps. [unavailableFields] says so; the
 *   Processes tab is W3's job.
 * - Thermal governor / network transport switches are privileged and are
 *   no-ops here (W11).
 * - W3.2: sampling runs through the shared [SamplingHub]; the CPU history
 *   is the average frequency-load estimate, and the snapshot carries the
 *   battery power (W) and the raw thermal headroom (0 = cool, 1 = severe).
 */
class RealSystemRepository(
    context: Context,
    private val samplingHub: SamplingHub = SamplingHub()
) : SystemRepository {

    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val cpuTopology = CpuTopology(appContext)

    @Volatile
    private var simulatedError = false

    override fun observeSystem(samplingRate: SamplingRate, isPaused: Boolean): Flow<ResourceState<SystemSnapshot>> = flow {
        emit(ResourceState.Loading)
        delay(180)
        if (isPaused) {
            // No hub subscription while paused, so sampling stops.
            awaitCancellation()
        }
        val intervalMs = samplingRate.millis
        var prevRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        var prevTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        var prevTimeMs = SystemClock.elapsedRealtime()
        var prevCpu = readProcCpu()
        var sessionDownBytes = 0L
        var sessionUpBytes = 0L
        var peakDownKbps = 0
        var prevTransport = currentTransport() ?: NetworkTransport.WIFI
        val cpuHistory = ArrayDeque<Float>()
        val ramHistory = ArrayDeque<Float>()
        val netHistory = ArrayDeque<Float>()
        val tempHistory = ArrayDeque<Float>()

        // W3.2 — one shared ticker for every live sampler; the hub emits
        // 0 immediately, so the first snapshot arrives right away.
        samplingHub.ticks(intervalMs).collect {
            if (simulatedError) {
                emit(ResourceState.Error("System metrics read failed (simulated error)."))
            } else {
                val nowMs = SystemClock.elapsedRealtime()
                val elapsedSec = ((nowMs - prevTimeMs) / 1000f).coerceAtLeast(0.1f)
                val rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
                val tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
                val downBytes = (rx - prevRx).coerceAtLeast(0L)
                val upBytes = (tx - prevTx).coerceAtLeast(0L)
                sessionDownBytes += downBytes
                sessionUpBytes += upBytes
                val downKbps = (downBytes / elapsedSec / 1024f).roundToInt()
                val upKbps = (upBytes / elapsedSec / 1024f).roundToInt()
                if (downKbps > peakDownKbps) peakDownKbps = downKbps
                prevRx = rx
                prevTx = tx
                prevTimeMs = nowMs

                val cpu = readProcCpu()
                val cpuLoad = cpuLoadPercent(prevCpu, cpu)
                prevCpu = cpu
                val cores = readCpuCores()
                // W3.1 — average frequency load estimate over cores with a
                // readable frequency; this is the number the UI shows as
                // CPU load (see SystemSnapshot.cpuFreqLoadPercent).
                val freqLoad = cores
                    .filter { it.maxMhz > 0 && it.currentMhz > 0 }
                    .map { it.loadPercent }
                    .average()
                    .toFloat()
                    .takeIf { it.isFinite() }
                    ?: 0f

                val reading = appContext.readBatteryReading()
                val batteryTempC = reading.tempC ?: 0f
                val cpuTempC = readMaxThermalZoneC() ?: batteryTempC
                val thermalStatus = powerManager.currentThermalStatus.toThermalStatus()

                val memInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(memInfo)
                val meminfo = readProcMeminfo()
                val totalRamMb = (memInfo.totalMem / 1024 / 1024).toInt()
                val availRamMb = (memInfo.availMem / 1024 / 1024).toInt()
                val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0)
                val cachedMb = (meminfo["Cached"] ?: 0f).roundToInt()
                val swapTotalMb = (meminfo["SwapTotal"] ?: 0f).roundToInt()
                val swapFreeMb = (meminfo["SwapFree"] ?: 0f).roundToInt()
                val swapUsedMb = (swapTotalMb - swapFreeMb).coerceAtLeast(0)

                val statFs = StatFs(Environment.getDataDirectory().path)
                val totalStorageBytes = statFs.blockCountLong * statFs.blockSizeLong
                val availStorageBytes = statFs.availableBlocksLong * statFs.blockSizeLong
                val storagePercent = if (totalStorageBytes > 0) {
                    (1f - availStorageBytes.toFloat() / totalStorageBytes) * 100f
                } else {
                    0f
                }

                val transport = currentTransport()
                if (transport != null) prevTransport = transport

                val unavailable = mutableSetOf<String>()
                if (cpu == null) unavailable += "cpu_load"
                if (cores.isEmpty() || cores.all { it.currentMhz == 0 }) unavailable += "cpu_cores"
                if (reading.tempC == null) unavailable += "battery_temp"
                unavailable += "processes" // Android 8+: per-app CPU/RAM not exposed.

                pushHistory(cpuHistory, freqLoad)
                pushHistory(ramHistory, usedRamMb * 100f / totalRamMb.coerceAtLeast(1))
                pushHistory(netHistory, (downKbps / NET_CEILING_KBPS * 100f).coerceIn(4f, 98f))
                pushHistory(tempHistory, ((cpuTempC - 25f) / 55f * 100f).coerceIn(10f, 95f))

                emit(
                    ResourceState.Success(
                        SystemSnapshot(
                            cpuLoadPercent = cpuLoad,
                            cpuFreqLoadPercent = freqLoad,
                            cpuCores = cores,
                            governor = readGovernor(),
                            cpuHistory60s = cpuHistory.toList(),
                            ramTotalMb = totalRamMb,
                            ramUsedMb = usedRamMb,
                            ramFreeMb = availRamMb,
                            ramCachedMb = cachedMb,
                            ramSwapUsedMb = swapUsedMb,
                            ramSwapTotalMb = swapTotalMb,
                            ramHistory60s = ramHistory.toList(),
                            storagePercent = storagePercent,
                            batteryPercent = reading.levelPercent.coerceAtLeast(0).toFloat(),
                            netDownKbps = downKbps,
                            netUpKbps = upKbps,
                            netSessionDownMb = sessionDownBytes / 1_048_576f,
                            netSessionUpMb = sessionUpBytes / 1_048_576f,
                            netPeakDownKbps = peakDownKbps,
                            netTransport = prevTransport,
                            netHistory60s = netHistory.toList(),
                            cpuTempC = cpuTempC,
                            batteryTempC = batteryTempC,
                            batteryPowerW = reading.watts(),
                            thermalStatus = thermalStatus,
                            thermalHeadroom = readThermalHeadroom(),
                            thermalHistory60s = tempHistory.toList(),
                            processes = emptyList(),
                            unavailableFields = unavailable
                        )
                    )
                )
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun setGovernor(governor: CpuGovernor) {
        // Privileged: changing the CPU governor needs root. No-op (W11).
    }

    override suspend fun setNetworkTransport(transport: NetworkTransport) {
        // No app-level API to force Wi-Fi / mobile data. No-op (W11).
    }

    override suspend fun cycleThermalOverride() {
        // Fake-only dev control; the real device's thermal state is read-only.
    }

    override suspend fun simulateError() {
        simulatedError = true
    }

    override suspend fun recover() {
        delay(180L)
        simulatedError = false
    }

    private fun pushHistory(history: ArrayDeque<Float>, value: Float) {
        history.addLast(value)
        while (history.size > HISTORY_POINTS) history.removeFirst()
    }

    private fun currentTransport(): NetworkTransport? {
        val network = connectivityManager.activeNetwork ?: return null
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return null
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.MOBILE
            else -> null
        }
    }

    private fun readGovernor(): CpuGovernor {
        val name = runCatching {
            File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor")
                .bufferedReader().useLines { it.firstOrNull()?.trim().orEmpty() }
        }.getOrDefault("")
        return when (name) {
            "performance" -> CpuGovernor.PERFORMANCE
            "powersave" -> CpuGovernor.POWERSAVE
            else -> CpuGovernor.SCHEDUTIL
        }
    }

    private fun Int.toThermalStatus(): ThermalStatus = when (this) {
        PowerManager.THERMAL_STATUS_LIGHT -> ThermalStatus.LIGHT
        PowerManager.THERMAL_STATUS_MODERATE -> ThermalStatus.MODERATE
        PowerManager.THERMAL_STATUS_SEVERE,
        PowerManager.THERMAL_STATUS_CRITICAL,
        PowerManager.THERMAL_STATUS_EMERGENCY,
        PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalStatus.SEVERE
        else -> ThermalStatus.NONE
    }

    /** First line of /proc/stat: "cpu  user nice system idle iowait irq softirq ...". */
    private data class ProcCpu(val total: Long, val idle: Long)

    private fun readProcCpu(): ProcCpu? = runCatching {
        File("/proc/stat").bufferedReader().useLines { lines ->
            val cpuLine = lines.firstOrNull { it.startsWith("cpu ") } ?: return null
            val parts = cpuLine.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 4) return null
            val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
            ProcCpu(total = parts.sum(), idle = idle)
        }
    }.getOrNull()

    private fun cpuLoadPercent(prev: ProcCpu?, current: ProcCpu?): Float {
        if (prev == null || current == null) return 0f
        val totalDelta = current.total - prev.total
        val idleDelta = current.idle - prev.idle
        if (totalDelta <= 0) return 0f
        return ((1f - idleDelta.toFloat() / totalDelta) * 100f).coerceIn(0f, 100f)
    }

    private fun readCpuCores(): List<CpuCoreMetric> {
        // W3.1 — cluster names and frequencies come from the shared
        // CpuTopology, so the Perf screen agrees with the Lab SoC tab.
        // loadPercent is the frequency load estimate (current ÷ max);
        // per-core system load is not exposed to apps.
        return cpuTopology.coreIndices.map { index ->
            val online = cpuTopology.readOnline(index)
            val curMhz = if (online) cpuTopology.readCurrentMhz(index) ?: 0 else 0
            val maxMhz = cpuTopology.readMaxMhz(index) ?: 0
            CpuCoreMetric(
                index = index,
                cluster = cpuTopology.shortClusterLabel(index),
                currentMhz = curMhz,
                maxMhz = maxMhz,
                loadPercent = if (online && maxMhz > 0) {
                    (curMhz.toFloat() / maxMhz.toFloat() * 100f).coerceIn(0f, 100f)
                } else {
                    0f
                }
            )
        }
    }

    /** /proc/meminfo values in MB. */
    private fun readProcMeminfo(): Map<String, Float> = runCatching {
        File("/proc/meminfo").bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val match = MEMINFO_LINE_REGEX.find(line) ?: return@mapNotNull null
                match.groupValues[1] to (match.groupValues[2].toFloat() / 1024f)
            }.toMap()
        }
    }.getOrDefault(emptyMap())

    /** Max readable thermal zone, in °C (zones report millidegrees). Null when none readable. */
    private fun readMaxThermalZoneC(): Float? {
        val zones = File("/sys/class/thermal").listFiles { file -> file.name.startsWith("thermal_zone") }
            ?: return null
        var max: Float? = null
        for (zone in zones) {
            val milli = readSysfsLong(File(zone, "temp").path) ?: continue
            val celsius = milli / 1000f
            if (celsius in 0f..150f) {
                max = if (max == null) celsius else maxOf(max, celsius)
            }
        }
        return max
    }

    /**
     * W3.2 — raw [PowerManager.getThermalHeadroom] value: 0 = cool,
     * 1 = at the severe-throttling threshold (values may exceed 1).
     * Null when the device does not support it (returns NaN) — the
     * PerfScreen Thermal tab hides the row then. Call at most ~1/s:
     * the API only tracks slow-moving sensors.
     */
    private fun readThermalHeadroom(): Float? {
        return try {
            val headroom = powerManager.getThermalHeadroom(10)
            if (headroom.isNaN()) null else headroom
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val HISTORY_POINTS = 60
        private const val NET_CEILING_KBPS = 5200f

        // Fluidity (2026-12-07): the meminfo line regex was compiled
        // inside the per-line lambda — ~50 compilations per read × 5
        // Home subscribers × 1 Hz ≈ 250 Regex compiles/sec. One
        // shared instance; Regex is thread-safe for find().
        private val MEMINFO_LINE_REGEX = Regex("^(\\w+):\\s+(\\d+)\\s+kB")
    }
}
