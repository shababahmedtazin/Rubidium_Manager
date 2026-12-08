package com.shabab.rubidium.data.real.cpu

import com.shabab.rubidium.data.model.CpuClusterKind

/**
 * W3.1 — pure-Kotlin parsers for /proc/cpuinfo, cpufreq range lists and
 * cluster topology. No Android imports, so these run in plain JVM unit tests.
 *
 * Honesty rules: a part number that is not in the table is reported as
 * "Unknown (0x…)" by the caller, never guessed; a missing file is a
 * Limited state, never a fabricated value.
 */

data class CpuProcessorInfo(
    val index: Int,
    val implementer: Int?,
    val architecture: Int?,
    val variant: Int?,
    val part: Int?,
    val revision: Int?,
    val features: List<String>
)

data class CpuInfo(
    val processors: List<CpuProcessorInfo>,
    val hardware: String?,
    val bogomips: String?,
    val features: List<String>
)

object CpuinfoParser {

    /**
     * Parse /proc/cpuinfo. ARM files are blocks separated by blank lines;
     * each block starts with "processor : N". "Features" may be per-block
     * (newer kernels) or a single global line; "Hardware" and "BogoMIPS"
     * are global. Lines that do not parse are skipped, never fatal.
     */
    fun parseCpuinfo(text: String): CpuInfo {
        val blocks = text.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val processors = mutableListOf<CpuProcessorInfo>()
        var hardware: String? = null
        var bogomips: String? = null
        var globalFeatures: List<String> = emptyList()

        for (block in blocks) {
            val fields = linkedMapOf<String, String>()
            for (line in block.lines()) {
                val colon = line.indexOf(':')
                if (colon < 0) continue
                val key = line.substring(0, colon).trim()
                val value = line.substring(colon + 1).trim()
                if (key.isNotEmpty()) fields[key] = value
            }
            if (fields.isEmpty()) continue
            fields["Hardware"]?.let { hardware = it }
            fields["BogoMIPS"]?.let { bogomips = it }
            val blockFeatures = fields["Features"]
                ?.split(Regex("\\s+"))
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            if (blockFeatures.isNotEmpty() && globalFeatures.isEmpty()) {
                globalFeatures = blockFeatures
            }
            val processorIndex = fields["processor"]?.toIntOrNull() ?: continue
            processors += CpuProcessorInfo(
                index = processorIndex,
                implementer = parseHexOrDec(fields["CPU implementer"]),
                architecture = parseArchitecture(fields["CPU architecture"]),
                variant = parseHexOrDec(fields["CPU variant"]),
                part = parseHexOrDec(fields["CPU part"]),
                revision = parseHexOrDec(fields["CPU revision"]),
                features = blockFeatures
            )
        }

        val features = processors.firstOrNull { it.features.isNotEmpty() }?.features
            ?: globalFeatures
        return CpuInfo(
            processors = processors.sortedBy { it.index },
            hardware = hardware,
            bogomips = bogomips,
            features = features
        )
    }

    /**
     * "CPU architecture" is usually a decimal number ("8"); some kernels
     * report "AArch64" instead. Either way this returns the version number,
     * or null when it cannot be told.
     */
    fun parseArchitecture(raw: String?): Int? {
        if (raw == null) return null
        val trimmed = raw.trim()
        trimmed.toIntOrNull()?.let { return it }
        if (trimmed.equals("AArch64", ignoreCase = true)) return 8
        return null
    }

    private fun parseHexOrDec(raw: String?): Int? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val hex = trimmed.removePrefix("0x").removePrefix("0X")
        hex.toIntOrNull(16)?.let { return it }
        return trimmed.toIntOrNull()
    }

    /**
     * Parse a cpufreq range list such as "0-3,6" or "0 1 2 3". Anything
     * unparseable is skipped; an empty result means "no cores listed".
     */
    fun parseRangeList(text: String): List<Int> {
        val result = mutableListOf<Int>()
        for (token in text.trim().split(Regex("[,\\s]+")).filter { it.isNotEmpty() }) {
            if (token.contains('-')) {
                val parts = token.split('-')
                val start = parts.getOrNull(0)?.toIntOrNull()
                val end = parts.getOrNull(1)?.toIntOrNull()
                if (start != null && end != null && start <= end && end - start < 512) {
                    for (i in start..end) result += i
                }
            } else {
                token.toIntOrNull()?.let { result += it }
            }
        }
        return result.distinct().sorted()
    }

    /**
     * Microarchitecture name from the ARM CPU part table (implementer 0x41).
     * Returns null for an unknown implementer/part — the caller renders
     * "Unknown (0x…)" instead of guessing.
     */
    fun microarchitectureName(implementer: Int?, part: Int?): String? {
        if (implementer != 0x41 || part == null) return null
        return CPU_PART_TABLE[part]
    }

    /**
     * ARMv9 cores: A510 and everything newer (A710/X2 and up). Used for the
     * architecture pill; the cpuinfo "CPU architecture" field is unreliable
     * across kernels, so the part table decides.
     */
    fun isArmV9Part(part: Int?): Boolean =
        part != null && part in ARMV9_PARTS

    /**
     * "r{variant}p{revision}" — both missing renders as "—".
     */
    fun formatRevision(variant: Int?, revision: Int?): String =
        if (variant == null && revision == null) "—"
        else "r${variant ?: 0}p${revision ?: 0}"

    /**
     * Group core indices into clusters. Cores sharing an identical
     * `related_cpus` set belong together. When no related_cpus file is
     * readable, fall back to identical CPU part numbers; when even those
     * are unknown, everything is one cluster ("All cores").
     */
    fun groupClusters(
        coreIndices: List<Int>,
        relatedCpus: Map<Int, List<Int>>,
        parts: Map<Int, Int?>
    ): List<List<Int>> {
        if (coreIndices.isEmpty()) return emptyList()
        val byRelated = linkedMapOf<List<Int>, MutableList<Int>>()
        var anyRelated = false
        for (index in coreIndices) {
            val related = relatedCpus[index]?.sorted()
            if (!related.isNullOrEmpty()) {
                anyRelated = true
                byRelated.getOrPut(related) { mutableListOf() } += index
            }
        }
        if (anyRelated) {
            // Cores whose related_cpus file was unreadable join the cluster
            // whose set contains them; anything left over forms its own group.
            val grouped = byRelated.values.flatten().toSet()
            val ungrouped = coreIndices.filter { it !in grouped }
            val result = byRelated.values.map { it.sorted() }.toMutableList()
            if (ungrouped.isNotEmpty()) result += ungrouped.sorted()
            return result
        }
        val byPart = linkedMapOf<Int?, MutableList<Int>>()
        for (index in coreIndices) {
            byPart.getOrPut(parts[index]) { mutableListOf() } += index
        }
        if (byPart.size > 1 || byPart.keys.singleOrNull() != null) {
            return byPart.values.map { it.sorted() }
        }
        return listOf(coreIndices.sorted())
    }

    /**
     * Name the clusters by descending max frequency. 3 clusters →
     * Prime/Performance/Efficiency; 2 → Performance/Efficiency; 4 →
     * Prime/Performance/Performance/Efficiency; 1 → Performance (the
     * cluster title still reads "Cores"). Any other count: fastest is
     * Prime, slowest is Efficiency, the rest Performance.
     *
     * [clusterMaxFreqs] must be in the same order as the clusters.
     */
    fun nameClusterKinds(clusterMaxFreqs: List<Int>): List<CpuClusterKind> {
        val order = clusterMaxFreqs.indices
            .sortedByDescending { clusterMaxFreqs[it] }
        val kinds = Array<CpuClusterKind?>(clusterMaxFreqs.size) { null }
        when (clusterMaxFreqs.size) {
            0 -> return emptyList()
            1 -> kinds[order[0]] = CpuClusterKind.PERFORMANCE
            2 -> {
                kinds[order[0]] = CpuClusterKind.PERFORMANCE
                kinds[order[1]] = CpuClusterKind.EFFICIENCY
            }
            3 -> {
                kinds[order[0]] = CpuClusterKind.PRIME
                kinds[order[1]] = CpuClusterKind.PERFORMANCE
                kinds[order[2]] = CpuClusterKind.EFFICIENCY
            }
            4 -> {
                kinds[order[0]] = CpuClusterKind.PRIME
                kinds[order[1]] = CpuClusterKind.PERFORMANCE
                kinds[order[2]] = CpuClusterKind.PERFORMANCE
                kinds[order[3]] = CpuClusterKind.EFFICIENCY
            }
            else -> {
                kinds[order.first()] = CpuClusterKind.PRIME
                kinds[order.last()] = CpuClusterKind.EFFICIENCY
                for (i in order.drop(1).dropLast(1)) {
                    kinds[i] = CpuClusterKind.PERFORMANCE
                }
            }
        }
        return kinds.map { it ?: CpuClusterKind.PERFORMANCE }
    }

    /**
     * Map raw /proc/cpuinfo feature tokens to the instruction-set chips the
     * SoC tab shows. Tokens with no mapping are dropped here; the raw list
     * is still shown on the Features tab.
     */
    fun instructionChips(features: List<String>): List<String> {
        val order = listOf(
            "NEON", "AES", "SHA1", "SHA2", "CRC32", "FP16", "DOTPROD",
            "SVE", "SVE2", "I8MM", "BF16", "ATOMICS", "LSE"
        )
        val found = linkedSetOf<String>()
        for (token in features) {
            when (token.lowercase()) {
                "asimd" -> found += "NEON"
                "aes" -> found += "AES"
                "sha1" -> found += "SHA1"
                "sha2" -> found += "SHA2"
                "crc32" -> found += "CRC32"
                "fphp", "asimdhp" -> found += "FP16"
                "asimddp" -> found += "DOTPROD"
                "sve" -> found += "SVE"
                "sve2" -> found += "SVE2"
                "i8mm" -> found += "I8MM"
                "bf16" -> found += "BF16"
                "atomics" -> found += "ATOMICS"
                "lse" -> found += "LSE"
            }
        }
        return order.filter { it in found }
    }

    /** ARM CPU part numbers (implementer 0x41) → microarchitecture. */
    val CPU_PART_TABLE: Map<Int, String> = mapOf(
        0xd03 to "Cortex-A53",
        0xd05 to "Cortex-A55",
        0xd07 to "Cortex-A57",
        0xd08 to "Cortex-A72",
        0xd09 to "Cortex-A73",
        0xd0a to "Cortex-A75",
        0xd0b to "Cortex-A76",
        0xd0c to "Cortex-N1",
        0xd0d to "Cortex-A77",
        0xd40 to "Cortex-V1",
        0xd41 to "Cortex-A78",
        0xd44 to "Cortex-X1",
        0xd46 to "Cortex-A510",
        0xd47 to "Cortex-A710",
        0xd48 to "Cortex-X2",
        0xd49 to "Cortex-N2",
        0xd4a to "Cortex-E1",
        0xd4b to "Cortex-A78C",
        0xd4d to "Cortex-A715",
        0xd4e to "Cortex-X3",
        0xd80 to "Cortex-A520",
        0xd81 to "Cortex-A720",
        0xd82 to "Cortex-X4",
        0xd85 to "Cortex-X925",
        0xd87 to "Cortex-A725"
    )

    private val ARMV9_PARTS: Set<Int> = setOf(
        0xd46, 0xd47, 0xd48, 0xd49, 0xd4a, 0xd4b, 0xd4d, 0xd4e,
        0xd80, 0xd81, 0xd82, 0xd85, 0xd87
    )
}
