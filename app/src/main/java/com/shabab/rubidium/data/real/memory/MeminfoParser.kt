package com.shabab.rubidium.data.real.memory

/**
 * W2.2 — pure parsers for /proc/meminfo, /proc/swaps and zram sysfs.
 * All functions are pure Kotlin on text input, so they are unit-tested
 * with fixtures in test resources — no device needed.
 *
 * Units: meminfo values are kB in the file; this parser returns bytes.
 * GB conversion (decimal, 1 GB = 1e9 bytes — matching Settings and the
 * Home tiles) happens in [MemoryTelemetryReader], not here.
 */
object MeminfoParser {

    /** Keys we read from /proc/meminfo (values in kB in the file). */
    val MEMINFO_KEYS = setOf(
        "MemTotal", "MemFree", "MemAvailable", "Buffers", "Cached",
        "SwapCached", "Shmem", "SReclaimable", "SwapTotal", "SwapFree",
        "Active", "Inactive", "Mapped", "Dirty"
    )

    private val MEMINFO_LINE = Regex("""^(\w+):\s+(\d+)\s+kB\s*$""")

    /** "/proc/meminfo" text → map of key → bytes (only [MEMINFO_KEYS]). */
    fun parseMeminfo(text: String): Map<String, Long> {
        val result = linkedMapOf<String, Long>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            val match = MEMINFO_LINE.matchEntire(line) ?: return@forEach
            val key = match.groupValues[1]
            if (key !in MEMINFO_KEYS) return@forEach
            val kb = match.groupValues[2].toLongOrNull() ?: return@forEach
            result[key] = kb * 1024L
        }
        return result
    }

    data class SwapEntry(
        val filename: String,
        val sizeBytes: Long,
        val usedBytes: Long,
        val priority: Int
    )

    private val SWAPS_LINE = Regex("""^(\S+)\s+\S+\s+(\d+)\s+(\d+)\s+(-?\d+)\s*$""")

    /**
     * "/proc/swaps" text → one entry per line (header skipped).
     * Columns: Filename, Type, Size (kB), Used (kB), Priority.
     */
    fun parseSwaps(text: String): List<SwapEntry> {
        val entries = mutableListOf<SwapEntry>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("Filename")) return@forEach
            val match = SWAPS_LINE.matchEntire(line) ?: return@forEach
            val sizeKb = match.groupValues[2].toLongOrNull() ?: return@forEach
            val usedKb = match.groupValues[3].toLongOrNull() ?: return@forEach
            val priority = match.groupValues[4].toIntOrNull() ?: return@forEach
            entries += SwapEntry(
                filename = match.groupValues[1],
                sizeBytes = sizeKb * 1024L,
                usedBytes = usedKb * 1024L,
                priority = priority
            )
        }
        return entries
    }

    data class ZramMmStat(
        val origDataBytes: Long,
        val comprDataBytes: Long,
        val memUsedTotalBytes: Long
    )

    /**
     * "/sys/block/zram0/mm_stat" text → sizes in bytes.
     * Format: `orig_data_size compr_data_size mem_used_total ...`
     * (all in bytes, space-separated, one line).
     */
    fun parseZramMmStat(text: String): ZramMmStat? {
        val parts = text.trim().split(Regex("\\s+"))
        if (parts.size < 3) return null
        val orig = parts[0].toLongOrNull() ?: return null
        val compr = parts[1].toLongOrNull() ?: return null
        val memUsed = parts[2].toLongOrNull() ?: return null
        return ZramMmStat(
            origDataBytes = orig,
            comprDataBytes = compr,
            memUsedTotalBytes = memUsed
        )
    }

    /**
     * "/sys/block/zram0/comp_algorithm" text → the active algorithm, i.e.
     * the bracketed token in e.g. "lzo [lz4] zstd". Null when no bracketed
     * token is present.
     */
    fun parseZramCompAlgorithm(text: String): String? {
        val match = Regex("""\[([^\]]+)]""").find(text) ?: return null
        return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
    }

    /** Compression ratio as displayed, e.g. "3.12 : 1". Null when not computable. */
    fun formatZramRatio(origBytes: Long, comprBytes: Long): String? {
        if (origBytes <= 0L || comprBytes <= 0L) return null
        val ratio = origBytes.toDouble() / comprBytes.toDouble()
        return "%.2f : 1".format(java.util.Locale.US, ratio)
    }

    /**
     * Derived RAM accounting from a parsed meminfo map (all bytes).
     *
     * - Total = MemTotal
     * - Available = MemAvailable (fallback MemFree + Cached + Buffers)
     * - Used = Total − Available
     * - Cached = Cached + SReclaimable (documented: the reclaimable slab
     *   is part of what Android counts as cached)
     * - Free = MemFree, Buffers, Shared = Shmem
     * - SwapTotal / SwapUsed from SwapTotal / SwapFree
     */
    data class DerivedMemory(
        val totalBytes: Long,
        val availableBytes: Long,
        val usedBytes: Long,
        val cachedBytes: Long,
        val freeBytes: Long,
        val buffersBytes: Long,
        val sharedBytes: Long,
        val swapTotalBytes: Long,
        val swapUsedBytes: Long
    )

    fun deriveMemory(meminfo: Map<String, Long>): DerivedMemory {
        val total = meminfo["MemTotal"] ?: 0L
        val free = meminfo["MemFree"] ?: 0L
        val cached = (meminfo["Cached"] ?: 0L) + (meminfo["SReclaimable"] ?: 0L)
        val available = meminfo["MemAvailable"]
            ?: (free + cached + (meminfo["Buffers"] ?: 0L))
        val used = (total - available).coerceAtLeast(0L)
        val swapTotal = meminfo["SwapTotal"] ?: 0L
        val swapFree = meminfo["SwapFree"] ?: 0L
        return DerivedMemory(
            totalBytes = total,
            availableBytes = available.coerceAtLeast(0L),
            usedBytes = used,
            cachedBytes = cached,
            freeBytes = free,
            buffersBytes = meminfo["Buffers"] ?: 0L,
            sharedBytes = meminfo["Shmem"] ?: 0L,
            swapTotalBytes = swapTotal,
            swapUsedBytes = (swapTotal - swapFree).coerceAtLeast(0L)
        )
    }

    /**
     * The SegBar shows Used + Cached + Free, which must sum to Total.
     * MemAvailable is the kernel's estimate, so Used + Cached + MemFree
     * can overshoot Total by the non-reclaimable part of the cache. The
     * residual (usually tens of MB) is folded into the largest segment so
     * the bar is exact and every value stays within a few percent of its
     * true reading. Returns (used, cached, free) in the same unit as the
     * inputs.
     */
    fun adjustSegmentsToTotal(
        used: Float,
        cached: Float,
        free: Float,
        total: Float
    ): Triple<Float, Float, Float> {
        if (total <= 0f) return Triple(0f, 0f, 0f)
        val residual = total - used - cached - free
        // The residual is small in practice (tens of MB); the clamp only
        // guards pathological readings from ever drawing a negative bar.
        return when {
            used >= cached && used >= free -> Triple((used + residual).coerceAtLeast(0f), cached, free)
            cached >= free -> Triple(used, (cached + residual).coerceAtLeast(0f), free)
            else -> Triple(used, cached, (free + residual).coerceAtLeast(0f))
        }
    }
}
