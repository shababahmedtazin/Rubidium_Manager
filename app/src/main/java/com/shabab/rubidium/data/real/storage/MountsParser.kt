package com.shabab.rubidium.data.real.storage

/**
 * W2.3 — pure parsers for /proc/mounts and /proc/partitions.
 * All functions are pure Kotlin on text input, so they are unit-tested
 * with fixture strings — no device needed.
 */
object MountsParser {

    data class RawMount(
        val device: String,
        val mountPoint: String,
        val fsType: String,
        val options: List<String>
    )

    /**
     * Pseudo filesystems (pure Kotlin set, W2.3 step 4). tmpfs is pseudo
     * too, but a tmpfs mount still has a real size via StatFs — the
     * reader tries StatFs for tmpfs as well, other pseudo mounts get no
     * usage bar.
     */
    val PSEUDO_FS_TYPES = setOf(
        "proc", "sysfs", "tmpfs", "devpts", "cgroup", "cgroup2",
        "debugfs", "tracefs", "selinuxfs", "configfs", "bpf", "pstore",
        "binder", "fusectl", "mqueue", "securityfs", "functionfs", "devtmpfs"
    )

    fun isPseudoMount(mount: RawMount): Boolean = mount.fsType in PSEUDO_FS_TYPES

    /**
     * "/proc/mounts" (or /proc/self/mounts) text → one entry per line.
     * Format: `device mountPoint fsType options dump pass`. Mount points
     * escape spaces as \040 (and \011 / \012 / \\); those are unescaped
     * for display. Malformed lines are skipped.
     */
    fun parseMounts(text: String): List<RawMount> {
        val mounts = mutableListOf<RawMount>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 4) return@forEach
            val device = unescapeMountField(parts[0])
            val mountPoint = unescapeMountField(parts[1])
            val fsType = parts[2]
            if (device.isEmpty() || mountPoint.isEmpty() || fsType.isEmpty()) return@forEach
            mounts += RawMount(
                device = device,
                mountPoint = mountPoint,
                fsType = fsType,
                options = parts[3].split(",").filter { it.isNotEmpty() }
            )
        }
        return mounts
    }

    /** Pure — unit-tested. */
    fun unescapeMountField(field: String): String {
        if (!field.contains('\\')) return field
        return field
            .replace("\\040", " ")
            .replace("\\011", "\t")
            .replace("\\012", "\n")
            .replace("\\\\", "\\")
    }

    /** Filter chips built from the actual mounts: "All" + distinct fs types, sorted. */
    fun buildFsChips(mounts: List<RawMount>): List<String> =
        listOf("All") + mounts.map { it.fsType }.distinct().sorted()

    data class RawPartition(
        val name: String,
        val sizeBytes: Long
    )

    private val PARTITIONS_LINE = Regex("""^\s*\d+\s+\d+\s+(\d+)\s+(\S+)\s*$""")

    /**
     * "/proc/partitions" text → (name, size bytes). The blocks column is
     * 1 KiB units. Header lines ("major minor #blocks name") are skipped.
     */
    fun parsePartitions(text: String): List<RawPartition> {
        val partitions = mutableListOf<RawPartition>()
        text.lineSequence().forEach { rawLine ->
            val match = PARTITIONS_LINE.matchEntire(rawLine.trim()) ?: return@forEach
            val blocks = match.groupValues[1].toLongOrNull() ?: return@forEach
            val name = match.groupValues[2]
            partitions += RawPartition(name = name, sizeBytes = blocks * 1024L)
        }
        return partitions
    }
}
