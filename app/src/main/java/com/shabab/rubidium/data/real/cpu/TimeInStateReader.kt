package com.shabab.rubidium.data.real.cpu

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuFrequencyStateEntry
import com.shabab.rubidium.data.model.CpuClusterTimeInState
import com.shabab.rubidium.data.model.CpuTimeInStateTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import java.io.File
import kotlin.math.max

/**
 * W3.2 — time in state (CPU tab).
 *
 * Hardware path: reads /sys/.../cpuN/cpufreq/stats/time_in_state for the
 * first core of each cluster (cores in a cluster share the frequency
 * table on most kernels). The deep-sleep row is derived, never read:
 * elapsed time since boot (or since the reset baseline) minus the sum
 * of the tracked frequency rows.
 *
 * App-side fallback: when a kernel has no time_in_state file, the reader
 * samples scaling_cur_freq once per snapshot (the flow ticks every
 * second while the screen is visible) and builds the histogram from
 * those samples — so it only ever covers time spent on this screen.
 * If even scaling_cur_freq is unreadable, the module is Unsupported.
 */
class TimeInStateReader(
    context: Context,
    private val topology: CpuTopology = CpuTopology(context)
) {

    private val appContext = context.applicationContext
    private val baselineStore = TimeInStateBaselineStore(appContext)

    /** App-side histograms: cluster → freq MHz → seconds sampled. */
    private val fallbackBuckets = mutableMapOf<CpuClusterKind, MutableMap<Int, Long>>()
    private val fallbackIdleSeconds = mutableMapOf<CpuClusterKind, Long>()
    private var fallbackStartElapsedMs: Long? = null

    suspend fun readSnapshot(): CpuTimeInStateTelemetry {
        val bootCount = currentBootCount()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val nowElapsedSec = nowElapsedMs / 1000
        val clusters = topology.clusters
        var anyFallback = false
        val clusterData = clusters.mapNotNull { cluster ->
            val firstCpu = cluster.coreIndices.firstOrNull() ?: return@mapNotNull null
            val raw = readTimeInStateFile(firstCpu)
            if (raw != null) {
                buildHardwareCluster(cluster.kind, raw, bootCount, nowElapsedMs, nowElapsedSec)
            } else {
                anyFallback = true
                buildFallbackCluster(cluster.kind, firstCpu, nowElapsedMs)
            }
        }
        val availability = when {
            clusterData.isEmpty() -> LabAvailability.Unsupported
            !anyFallback -> LabAvailability.Available
            topology.cpufreqReadable -> LabAvailability.Limited(
                "Time in state is not readable on this phone — showing " +
                    "app-side tracking measured only while this screen is open."
            )
            else -> LabAvailability.Unsupported
        }
        val totalBoot = clusterData.maxOfOrNull { it.totalSinceBootSeconds } ?: 0L
        val totalReset = clusterData.maxOfOrNull { it.totalSinceResetSeconds } ?: 0L
        return CpuTimeInStateTelemetry(
            availability = availability,
            clusters = clusterData,
            totalSinceBootSeconds = totalBoot,
            totalSinceResetSeconds = totalReset
        )
    }

    /** Snapshot the current hardware counters as the new "Since reset" baseline. */
    suspend fun resetBaseline() {
        val bootCount = currentBootCount()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        for (cluster in topology.clusters) {
            val firstCpu = cluster.coreIndices.firstOrNull() ?: continue
            val raw = readTimeInStateFile(firstCpu) ?: continue
            baselineStore.save(
                cluster.kind,
                TisBaseline.encode(bootCount, nowElapsedMs, raw)
            )
        }
    }

    private suspend fun buildHardwareCluster(
        kind: CpuClusterKind,
        raw: Map<Int, Long>,
        bootCount: Int,
        nowElapsedMs: Long,
        nowElapsedSec: Long
    ): CpuClusterTimeInState {
        val baseline = baselineStore.load(kind)
            ?.let { TisBaseline.decode(it, bootCount) }
        val sinceReset = TimeInState.diffCounters(raw, baseline?.counters)
        val bootTracked = raw.values.sum()
        val resetTracked = sinceReset.values.sum()
        val bootIdle = TimeInState.idleSeconds(nowElapsedSec, bootTracked)
        val resetIdle = if (baseline != null) {
            val resetElapsedSec = (nowElapsedMs - baseline.elapsedRealtimeMs) / 1000
            TimeInState.idleSeconds(resetElapsedSec, resetTracked)
        } else {
            0L
        }
        val entries = mutableListOf<CpuFrequencyStateEntry>()
        entries += CpuFrequencyStateEntry(
            freqMhz = 0,
            label = "Idle / offline (derived)",
            isDeepSleep = true,
            sinceBootSeconds = bootIdle,
            sinceResetSeconds = resetIdle
        )
        for ((freq, secs) in raw.entries.sortedBy { it.key }) {
            entries += CpuFrequencyStateEntry(
                freqMhz = freq,
                label = "$freq MHz",
                isDeepSleep = false,
                sinceBootSeconds = secs,
                sinceResetSeconds = sinceReset[freq] ?: 0L
            )
        }
        val totalBoot = bootIdle + bootTracked
        val totalReset = resetIdle + resetTracked
        return CpuClusterTimeInState(
            cluster = kind,
            entries = entries,
            totalSinceBootSeconds = totalBoot,
            totalSinceResetSeconds = totalReset
        )
    }

    private fun buildFallbackCluster(
        kind: CpuClusterKind,
        firstCpu: Int,
        nowElapsedMs: Long
    ): CpuClusterTimeInState {
        if (fallbackStartElapsedMs == null) fallbackStartElapsedMs = nowElapsedMs
        val buckets = fallbackBuckets.getOrPut(kind) { linkedMapOf() }
        val curMhz = topology.readCurrentMhz(firstCpu)
        if (curMhz != null && curMhz > 0) {
            buckets[curMhz] = (buckets[curMhz] ?: 0L) + 1L
        } else {
            fallbackIdleSeconds[kind] = (fallbackIdleSeconds[kind] ?: 0L) + 1L
        }
        val idle = fallbackIdleSeconds[kind] ?: 0L
        val entries = mutableListOf<CpuFrequencyStateEntry>()
        entries += CpuFrequencyStateEntry(
            freqMhz = 0,
            label = "Idle / offline (derived)",
            isDeepSleep = true,
            sinceBootSeconds = idle,
            sinceResetSeconds = idle
        )
        for ((freq, secs) in buckets.entries.sortedBy { it.key }) {
            entries += CpuFrequencyStateEntry(
                freqMhz = freq,
                label = "$freq MHz",
                isDeepSleep = false,
                sinceBootSeconds = secs,
                sinceResetSeconds = secs
            )
        }
        val total = idle + buckets.values.sum()
        return CpuClusterTimeInState(
            cluster = kind,
            entries = entries,
            totalSinceBootSeconds = total,
            totalSinceResetSeconds = total
        )
    }

    private fun readTimeInStateFile(cpuIndex: Int): Map<Int, Long>? {
        return try {
            val file = File("/sys/devices/system/cpu/cpu$cpuIndex/cpufreq/stats/time_in_state")
            if (!file.canRead()) return null
            TimeInState.parseTimeInState(file.readText())
        } catch (_: Exception) {
            null
        }
    }

    private fun currentBootCount(): Int {
        return try {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.BOOT_COUNT,
                0
            )
        } catch (_: Exception) {
            0
        }
    }
}
