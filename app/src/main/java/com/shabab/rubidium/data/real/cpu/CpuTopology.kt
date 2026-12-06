package com.shabab.rubidium.data.real.cpu

import android.content.Context
import com.shabab.rubidium.data.model.CpuClusterKind
import java.io.File

/**
 * W3.1 — static CPU topology, discovered once and cached.
 *
 * Sources: /sys/devices/system/cpu/cpu[0-9]+ directories (core count),
 * cpufreq/related_cpus (cluster grouping), /proc/cpuinfo (implementer /
 * part / features / hardware / BogoMIPS), cpufreq/cpuinfo_min|max_freq,
 * scaling_available_frequencies/governors, and the cache size files.
 * Every read is guarded: an unreadable file yields null, never a throw,
 * and the callers degrade to Limited instead of inventing a value.
 *
 * Shared by the Lab SoC reader and [com.shabab.rubidium.data.real.RealSystemRepository]
 * so both agree on cluster names and frequencies.
 */
data class CpuClusterInfo(
    val kind: CpuClusterKind,
    val coreIndices: List<Int>,
    /** e.g. "Cortex-A720", null when the part is not in the table. */
    val microarch: String?,
    val microarchShort: String,
    /** e.g. "1× Prime · Cortex-A720". */
    val title: String,
    /** e.g. "512 KB L2". */
    val l2CacheLabel: String,
    val maxMhz: Int,
    val minMhz: Int,
    /** e.g. "r0p2" for the cluster's first core. */
    val revisionLabel: String
)

class CpuTopology(context: Context) {

    private val appContext = context.applicationContext

    /** Core indices from the cpuN directories; falls back to availableProcessors. */
    val coreIndices: List<Int> by lazy {
        val dirs = runCatching {
            File(CPU_SYSFS).listFiles { f -> CPU_DIR_REGEX.matches(f.name) }
                ?.mapNotNull { CPU_DIR_REGEX.find(it.name)?.groupValues?.getOrNull(1)?.toIntOrNull() }
                ?.sorted()
        }.getOrNull().orEmpty()
        if (dirs.isNotEmpty()) dirs
        else (0 until Runtime.getRuntime().availableProcessors().coerceAtLeast(1)).toList()
    }

    val cpuInfo: CpuInfo by lazy {
        runCatching { File("/proc/cpuinfo").readText() }
            .mapCatching { CpuinfoParser.parseCpuinfo(it) }
            .getOrDefault(CpuInfo(emptyList(), null, null, emptyList()))
    }

    /** scaling_cur_freq readable on cpu0 — matches the CPU_FREQ probe. */
    val cpufreqReadable: Boolean by lazy {
        coreIndices.firstOrNull()?.let { readSysfsInt(freqPath(it, "scaling_cur_freq")) != null } == true
    }

    /** cpuinfo_max_freq readable anywhere. */
    val maxFreqReadable: Boolean by lazy {
        coreIndices.any { readSysfsInt(freqPath(it, "cpuinfo_max_freq")) != null }
    }

    val clusters: List<CpuClusterInfo> by lazy { discoverClusters() }

    fun clusterForCore(index: Int): CpuClusterInfo? =
        clusters.firstOrNull { index in it.coreIndices }

    /** "PRIME" / "PERF" / "EFF" — the short labels PerfScreen's bar chart uses. */
    fun shortClusterLabel(index: Int): String = when (clusterForCore(index)?.kind) {
        CpuClusterKind.PRIME -> "PRIME"
        CpuClusterKind.PERFORMANCE -> "PERF"
        CpuClusterKind.EFFICIENCY -> "EFF"
        null -> "EFF"
    }

    /** Current frequency in MHz, null when the file is unreadable. */
    fun readCurrentMhz(index: Int): Int? =
        readSysfsInt(freqPath(index, "scaling_cur_freq"))?.let { it / 1000 }

    fun readMaxMhz(index: Int): Int? =
        readSysfsInt(freqPath(index, "cpuinfo_max_freq"))?.let { it / 1000 }

    fun readMinMhz(index: Int): Int? =
        readSysfsInt(freqPath(index, "cpuinfo_min_freq"))?.let { it / 1000 }

    /** True when the core is online; unknown (unreadable file) counts as online. */
    fun readOnline(index: Int): Boolean {
        val raw = readSysfsText("/sys/devices/system/cpu/cpu$index/online")?.trim()
        return raw != "0"
    }

    fun readAvailableFrequenciesMhz(index: Int): List<Int> =
        readSysfsText(freqPath(index, "scaling_available_frequencies"))
            ?.split(Regex("\\s+"))
            ?.mapNotNull { it.toIntOrNull()?.div(1000) }
            ?.distinct()
            ?.sorted()
            .orEmpty()

    fun readAvailableGovernors(index: Int): List<String> =
        readSysfsText(freqPath(index, "scaling_available_governors"))
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }
            .orEmpty()

    fun readGovernor(index: Int): String? =
        readSysfsText(freqPath(index, "scaling_governor"))?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Attempt to set the governor on the cluster's first CPU. Writes to
     * scaling_governor need root on stock Android, so this returns false
     * (and logs nothing here) when the write fails; the caller re-reads
     * the real governor on the next tick.
     */
    fun trySetGovernor(cluster: CpuClusterKind, governor: String): Boolean {
        val firstCpu = clusters.firstOrNull { it.kind == cluster }?.coreIndices?.firstOrNull()
            ?: return false
        return runCatching {
            File(freqPath(firstCpu, "scaling_governor")).writeText(governor)
            readGovernor(firstCpu) == governor
        }.getOrDefault(false)
    }

    private fun discoverClusters(): List<CpuClusterInfo> {
        val indices = coreIndices
        if (indices.isEmpty()) return emptyList()
        val related = indices.associateWith { index ->
            readSysfsText(freqPath(index, "related_cpus"))
                ?.let { CpuinfoParser.parseRangeList(it) }
                .orEmpty()
        }
        val parts = indices.associateWith { index ->
            cpuInfo.processors.firstOrNull { it.index == index }?.part
        }
        val groups = CpuinfoParser.groupClusters(indices, related, parts)
        val maxFreqs = groups.map { group ->
            group.mapNotNull { readMaxMhz(it) }.maxOrNull() ?: 0
        }
        val kinds = CpuinfoParser.nameClusterKinds(maxFreqs)
        val partsTable = runCatching { SocDb.loadCpuParts(appContext) }.getOrDefault(emptyMap())
        return groups.mapIndexed { groupIdx, group ->
            val kind = kinds[groupIdx]
            val first = group.first()
            val firstInfo = cpuInfo.processors.firstOrNull { it.index == first }
            val microarch = SocDb.microarchitectureName(partsTable, firstInfo?.implementer, firstInfo?.part)
            val short = microarch?.removePrefix("Cortex-") ?: "—"
            val maxMhz = maxFreqs[groupIdx]
            val minMhz = group.mapNotNull { readMinMhz(it) }.minOrNull() ?: 0
            val title = if (groups.size == 1 && kinds[groupIdx] == CpuClusterKind.PERFORMANCE) {
                "${group.size}× Cores · ${microarch ?: "Unknown"}"
            } else {
                "${group.size}× ${kind.label} · ${microarch ?: unknownPartLabel(firstInfo?.part)}"
            }
            CpuClusterInfo(
                kind = kind,
                coreIndices = group,
                microarch = microarch,
                microarchShort = short,
                title = title,
                l2CacheLabel = readCacheLabel(first, level = 2),
                maxMhz = maxMhz,
                minMhz = minMhz,
                revisionLabel = CpuinfoParser.formatRevision(firstInfo?.variant, firstInfo?.revision)
            )
        }
    }

    private fun unknownPartLabel(part: Int?): String =
        if (part == null) "Unknown" else "Unknown (0x${part.toString(16)})"

    /** e.g. "512 KB L2" from /sys/.../cpuN/cache/index2/size ("512K"). */
    private fun readCacheLabel(coreIndex: Int, level: Int): String {
        val sizeKb = readSysfsText(
            "/sys/devices/system/cpu/cpu$coreIndex/cache/index$level/size"
        )?.trim()?.removeSuffix("K")?.toLongOrNull() ?: return "—"
        return if (sizeKb >= 1024) "${sizeKb / 1024} MB L$level" else "$sizeKb KB L$level"
    }

    /** Shared L3 size label, e.g. "4 MB Shared L3", or "—" when unreadable. */
    fun sharedL3Label(): String {
        val first = coreIndices.firstOrNull() ?: return "—"
        val sizeKb = readSysfsText(
            "/sys/devices/system/cpu/cpu$first/cache/index3/size"
        )?.trim()?.removeSuffix("K")?.toLongOrNull() ?: return "—"
        return if (sizeKb >= 1024) "${sizeKb / 1024} MB Shared L3" else "$sizeKb KB Shared L3"
    }

    private fun freqPath(index: Int, file: String): String =
        "/sys/devices/system/cpu/cpu$index/cpufreq/$file"

    private fun readSysfsInt(path: String): Int? = runCatching {
        File(path).takeIf { it.canRead() }?.readText()?.trim()?.toIntOrNull()
    }.getOrNull()

    private fun readSysfsText(path: String): String? = runCatching {
        File(path).takeIf { it.canRead() }?.readText()
    }.getOrNull()

    companion object {
        private const val CPU_SYSFS = "/sys/devices/system/cpu"
        private val CPU_DIR_REGEX = Regex("cpu(\\d+)")
    }
}
