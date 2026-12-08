package com.shabab.rubidium.data.real.storage

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.app.usage.StorageStatsManager
import com.shabab.rubidium.data.OemSkinDetector
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.MountEntry
import com.shabab.rubidium.data.model.PartitionEntry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * W2.3 — real Storage, Mounts & Partitions data (Hardware Lab → Storage).
 *
 * Sources:
 * - Internal totals: StorageStatsManager.getTotalBytes/FreeBytes
 *   (UUID_DEFAULT — "as Android reports", matching Settings), with a
 *   StatFs fallback. GB is decimal (1 GB = 1e9 bytes).
 * - Volumes: StorageManager.storageVolumes. The Nothing Phone (4a) has
 *   no SD slot, so the "No SD card" state is the expected one here.
 * - Storage type: getprop ro.boot.bootdevice / ro.boot.storage_type
 *   ("ufs" → UFS, "sdhci"/"mmc" → eMMC). Generation, lane count and
 *   wear level are NOT exposed — the label never claims them.
 * - Mounts: /proc/self/mounts (fallback /proc/mounts). StatFs is tried
 *   for non-pseudo mounts and for tmpfs (which has a real size); other
 *   pseudo mounts get no usage bar. A StatFs failure on one mount
 *   (SecurityException / IllegalArgumentException) drops only that
 *   mount's bar, never the whole list.
 * - Partitions: /proc/partitions when readable; otherwise derived from
 *   the A/B + slot + dynamic-partition props and the logical partitions
 *   visible in /proc/mounts, with availability Limited.
 *
 * The category breakdown (Apps / Media / System) is W8's job — those
 * three fields are 0.0 until then. Nothing is invented to fill them.
 *
 * Storage is not a 1 Hz thing: the result is cached for 15 s and only
 * re-read on screen resume / pull-to-refresh (the ViewModel re-collects
 * on resume via WhileSubscribed).
 */
class StorageTelemetryReader(context: Context) {

    private val appContext = context.applicationContext
    private val storageManager =
        appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager
    private val storageStatsManager =
        appContext.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager

    private var cachedTelemetry: StorageMountsTelemetry? = null
    private var cachedAtMs: Long = 0L

    fun readSnapshot(): StorageMountsTelemetry {
        val now = System.currentTimeMillis()
        val cached = cachedTelemetry
        if (cached != null && now - cachedAtMs < CACHE_MS) return cached
        val fresh = buildSnapshot()
        cachedTelemetry = fresh
        cachedAtMs = now
        return fresh
    }

    private fun buildSnapshot(): StorageMountsTelemetry {
        val props = OemSkinDetector.readGetpropDumpCached()
        val (totalBytes, freeBytes) = readInternalTotals()
        val totalGb = totalBytes / GB
        val usedGb = ((totalBytes - freeBytes).coerceAtLeast(0L)) / GB

        val sdCard = readSdCard()
        val (storageTypeLabel, storageTypeExplanation) = readStorageType(props)
        val mounts = readMounts()
        val (partitions, partitionsLimited) = readPartitions(props, mounts)
        val activeSlot = props["ro.boot.slot_suffix"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: DASH

        val availability = if (partitionsLimited) {
            LabAvailability.Limited("Raw partition table is not readable by apps")
        } else {
            LabAvailability.Available
        }

        return StorageMountsTelemetry(
            availability = availability,
            internalUsedGb = usedGb,
            internalTotalGb = totalGb,
            // W8 owns the category breakdown — 0.0 until then.
            internalAppsGb = 0f,
            internalMediaGb = 0f,
            internalSystemGb = 0f,
            sdCardPresent = sdCard.present,
            sdCardLabel = sdCard.label,
            sdUsedGb = sdCard.usedGb,
            sdTotalGb = sdCard.totalGb,
            storageTypeLimitedLabel = storageTypeLabel,
            storageTypeExplanation = storageTypeExplanation,
            activeSlot = activeSlot,
            mounts = mounts,
            partitions = partitions
        )
    }

    private fun readInternalTotals(): Pair<Long, Long> {
        val stats = runCatching {
            val total = storageStatsManager.getTotalBytes(StorageManager.UUID_DEFAULT)
            val free = storageStatsManager.getFreeBytes(StorageManager.UUID_DEFAULT)
            if (total > 0L) total to free.coerceAtLeast(0L) else null
        }.getOrNull()
        if (stats != null) return stats
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.totalBytes to stat.availableBytes.coerceAtLeast(0L)
        }.getOrDefault(0L to 0L)
    }

    private data class SdCard(
        val present: Boolean,
        val label: String,
        val usedGb: Float,
        val totalGb: Float
    )

    private fun readSdCard(): SdCard {
        val removable = runCatching { storageManager.storageVolumes }
            .getOrNull().orEmpty()
            .firstOrNull { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
            ?: return SdCard(false, "No SD card", 0f, 0f)
        val directory = runCatching { removable.directory }.getOrNull()
        val (total, free) = if (directory != null) {
            runCatching {
                val stat = StatFs(directory.path)
                stat.totalBytes to stat.availableBytes.coerceAtLeast(0L)
            }.getOrDefault(0L to 0L)
        } else {
            0L to 0L
        }
        val description = runCatching { removable.getDescription(appContext) }
            .getOrNull().orEmpty().ifBlank { "SD card" }
        val uuid = removable.uuid?.takeIf { it.isNotBlank() }
        val label = if (uuid != null) "$description ($uuid)" else description
        return SdCard(
            present = true,
            label = label,
            usedGb = ((total - free).coerceAtLeast(0L)) / GB,
            totalGb = total / GB
        )
    }

    private fun readStorageType(props: Map<String, String>): Pair<String, String> {
        val bootdevice = props["ro.boot.bootdevice"].orEmpty().lowercase(Locale.US)
        val storageType = props["ro.boot.storage_type"].orEmpty().lowercase(Locale.US)
        val combined = "$bootdevice $storageType"
        val explanation =
            "Detected from ro.boot properties. Android does not expose the " +
                "NAND generation, lane count, or wear level to apps."
        return when {
            "ufs" in combined -> "UFS" to explanation
            "sdhci" in combined || "mmc" in combined -> "eMMC" to explanation
            else -> DASH to
                "Storage type is not exposed by this device " +
                "(ro.boot.bootdevice / ro.boot.storage_type absent)."
        }
    }

    private fun readMounts(): List<MountEntry> {
        val text = readProcFile("/proc/self/mounts") ?: readProcFile("/proc/mounts")
            ?: return emptyList()
        val rawMounts = MountsParser.parseMounts(text)
        val seenIds = mutableSetOf<String>()
        return rawMounts.mapIndexed { index, raw ->
            val pseudo = MountsParser.isPseudoMount(raw)
            val sizes = if (!pseudo || raw.fsType == "tmpfs") {
                readMountSizes(raw.mountPoint)
            } else {
                null
            }
            val baseId = "mnt_" + raw.mountPoint
                .replace("/", "_")
                .trim('_')
                .ifEmpty { "root" }
            var id = baseId
            var suffix = 2
            while (!seenIds.add(id)) {
                id = "${baseId}_$suffix"
                suffix++
            }
            MountEntry(
                id = id,
                mountPoint = raw.mountPoint,
                device = raw.device,
                filesystem = raw.fsType,
                isReadWrite = "rw" in raw.options,
                isPseudo = pseudo,
                totalGb = sizes?.first,
                usedGb = sizes?.second,
                availableGb = sizes?.third
            )
        }
    }

    /** (total, used, available) in GB, or null when StatFs fails for this mount. */
    private fun readMountSizes(mountPoint: String): Triple<Float, Float, Float>? = runCatching {
        val stat = StatFs(mountPoint)
        val total = stat.totalBytes
        val available = stat.availableBytes.coerceAtLeast(0L)
        Triple(
            total / GB,
            ((total - available).coerceAtLeast(0L)) / GB,
            available / GB
        )
    }.getOrNull()

    private fun readPartitions(
        props: Map<String, String>,
        mounts: List<MountEntry>
    ): Pair<List<PartitionEntry>, Boolean> {
        val text = readProcFile("/proc/partitions")
        if (text != null) {
            val raw = MountsParser.parsePartitions(text)
            if (raw.isNotEmpty()) {
                val fsByDevice = mounts.associate { it.device to it.filesystem }
                val slotSuffix = props["ro.boot.slot_suffix"].orEmpty()
                val entries = raw.map { part ->
                    val slot = when {
                        part.name.endsWith("_a") -> "_a"
                        part.name.endsWith("_b") -> "_b"
                        slotSuffix.isNotEmpty() -> "Shared"
                        else -> "Shared"
                    }
                    PartitionEntry(
                        id = "part_${part.name}",
                        name = part.name,
                        sizeLabel = formatBytes(part.sizeBytes),
                        slotSuffix = slot,
                        isDynamic = part.name.startsWith("dm-"),
                        filesystem = fsByDevice[part.name]
                            ?: fsByDevice.entries.firstOrNull { (device, _) ->
                                device.endsWith(part.name)
                            }?.value ?: DASH
                    )
                }
                return entries to false
            }
        }
        return derivePartitions(props, mounts) to true
    }

    /**
     * Fallback when /proc/partitions is unreadable: the logical partitions
     * visible in /proc/mounts, with sizes from StatFs. No invented sizes.
     */
    private fun derivePartitions(
        props: Map<String, String>,
        mounts: List<MountEntry>
    ): List<PartitionEntry> {
        val slotSuffix = props["ro.boot.slot_suffix"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Shared"
        val dynamic = props["ro.boot.dynamic_partitions"] == "true"
        val logicalPoints = listOf(
            "/system", "/vendor", "/product", "/system_ext",
            "/odm", "/data", "/metadata", "/cache"
        )
        return logicalPoints.mapNotNull { point ->
            val mount = mounts.firstOrNull { it.mountPoint == point } ?: return@mapNotNull null
            PartitionEntry(
                id = "part_" + point.trim('/').replace("/", "_"),
                name = point.trim('/'),
                sizeLabel = if (mount.totalGb != null) {
                    "%.1f GB".format(Locale.US, mount.totalGb)
                } else {
                    DASH
                },
                slotSuffix = slotSuffix,
                isDynamic = dynamic,
                filesystem = mount.filesystem
            )
        }
    }

    private fun readProcFile(path: String): String? = runCatching {
        File(path).takeIf { it.canRead() }?.readText()
    }.getOrNull()

    companion object {
        const val DASH = "—"
        private const val GB = 1_000_000_000f
        private const val CACHE_MS = 15_000L

        /** Pure — unit-tested in StorageTelemetryReaderTest. */
        fun formatBytes(bytes: Long): String {
            val gb = 1_000_000_000.0
            val mb = 1_000_000.0
            val kb = 1_000.0
            return when {
                bytes >= gb -> "%.1f GB".format(Locale.US, bytes / gb)
                bytes >= mb -> "%.1f MB".format(Locale.US, bytes / mb)
                bytes >= kb -> "%.0f KB".format(Locale.US, bytes / kb)
                else -> "$bytes B"
            }
        }
    }
}
