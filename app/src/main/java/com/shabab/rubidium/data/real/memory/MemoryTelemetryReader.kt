package com.shabab.rubidium.data.real.memory

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.MemoryTelemetry
import java.io.File

/**
 * W2.2 — real Memory module data (Hardware Lab → Memory).
 *
 * Sources:
 * - /proc/meminfo (via [MeminfoParser]) for Total / Available / Used /
 *   Cached / Free / Buffers / Shared / Swap.
 * - ActivityManager for memoryClass / largeMemoryClass / isLowRamDevice.
 * - /proc/swaps + the /sys/block/zram0 sysfs files for ZRAM (disksize,
 *   comp_algorithm, mm_stat). Each sysfs read is guarded: an unreadable
 *   single row "—" and drops the module availability to Limited with the
 *   reason, instead of crashing or inventing a value.
 * - StatFs on the data partition for the "Internal storage" group
 *   (W2.3 owns the full storage module; this is just these rows).
 *
 * GB here is decimal (1 GB = 1e9 bytes), matching Settings and the Home
 * tiles. RAM type/speed is "—": no public API exposes it, and the UI
 * already marks those rows Limited with the explanation.
 *
 * The reader keeps a rolling window of used-% samples (120) for the live
 * chart; it lives in the repository instance, so the history survives
 * across emissions while the module is open.
 */
class MemoryTelemetryReader(context: Context) {

    private val appContext = context.applicationContext
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    private val usedHistory = ArrayDeque<Float>()

    fun readSnapshot(): MemoryTelemetry {
        val meminfo = readProcMeminfo()
        val derived = MeminfoParser.deriveMemory(meminfo)
        val totalGb = derived.totalBytes / GB
        val (usedGb, cachedGb, freeGb) = MeminfoParser.adjustSegmentsToTotal(
            used = derived.usedBytes / GB,
            cached = derived.cachedBytes / GB,
            free = derived.freeBytes / GB,
            total = totalGb
        )
        val usedPct = if (totalGb > 0f) usedGb / totalGb * 100f else 0f
        pushHistory(usedPct)

        val zram = readZram()
        val storage = readInternalStorage()

        val memInfo = ActivityManager.MemoryInfo()
        runCatching { activityManager.getMemoryInfo(memInfo) }

        val availability = when {
            derived.totalBytes <= 0L ->
                LabAvailability.Limited("Could not read /proc/meminfo on this device")
            zram.limitedReason != null ->
                LabAvailability.Limited(zram.limitedReason)
            else -> LabAvailability.Available
        }

        return MemoryTelemetry(
            availability = availability,
            totalGb = totalGb,
            usedGb = usedGb,
            cachedGb = cachedGb,
            freeGb = freeGb,
            availableGb = derived.availableBytes / GB,
            buffersGb = derived.buffersBytes / GB,
            sharedGb = derived.sharedBytes / GB,
            usedHistory60s = usedHistory.toList(),
            zramEnabled = zram.enabled,
            zramSizeGb = zram.sizeGb,
            zramUsedGb = zram.usedGb,
            zramAlgorithm = zram.algorithm ?: DASH,
            zramRatio = zram.ratio ?: DASH,
            swapTotalGb = derived.swapTotalBytes / GB,
            swapUsedGb = derived.swapUsedBytes / GB,
            memoryClassMb = activityManager.memoryClass,
            largeMemoryClassMb = activityManager.largeMemoryClass,
            isLowRamDevice = activityManager.isLowRamDevice,
            // No public API exposes DRAM generation or speed — the UI
            // marks these rows Limited with the explanation.
            ramTypeAndSpeed = DASH,
            ramSpecLabel = DASH,
            internalStorageTotalGb = storage.totalGb,
            internalStorageUsedGb = storage.usedGb,
            internalStorageFreeGb = storage.freeGb,
            internalStoragePrimaryMount = "/data"
        )
    }

    private fun pushHistory(usedPct: Float) {
        usedHistory.addLast(usedPct.coerceIn(0f, 100f))
        while (usedHistory.size > HISTORY_SAMPLES) usedHistory.removeFirst()
    }

    private fun readProcMeminfo(): Map<String, Long> = runCatching {
        File("/proc/meminfo").readText()
    }.mapCatching { MeminfoParser.parseMeminfo(it) }.getOrDefault(emptyMap())

    private data class ZramRead(
        val enabled: Boolean,
        val sizeGb: Float,
        val usedGb: Float,
        val algorithm: String?,
        val ratio: String?,
        val limitedReason: String?
    )

    private fun readZram(): ZramRead {
        val disksizeBytes = readSysfsLong("/sys/block/zram0/disksize")
        if (disksizeBytes == null || disksizeBytes <= 0L) {
            return ZramRead(
                enabled = false,
                sizeGb = 0f,
                usedGb = 0f,
                algorithm = null,
                ratio = null,
                limitedReason = "Some zram files are not readable by apps"
            )
        }
        val algorithmText = readSysfsText("/sys/block/zram0/comp_algorithm")
        val mmStatText = readSysfsText("/sys/block/zram0/mm_stat")
        val mmStat = mmStatText?.let { MeminfoParser.parseZramMmStat(it) }
        val algorithm = algorithmText?.let { MeminfoParser.parseZramCompAlgorithm(it) }
        val limitedReason = if (algorithm == null || mmStat == null) {
            "Some zram files are not readable by apps"
        } else {
            null
        }
        return ZramRead(
            enabled = true,
            sizeGb = disksizeBytes / GB,
            usedGb = (mmStat?.memUsedTotalBytes ?: 0L) / GB,
            algorithm = algorithm,
            ratio = mmStat?.let {
                MeminfoParser.formatZramRatio(it.origDataBytes, it.comprDataBytes)
            },
            limitedReason = limitedReason
        )
    }

    private data class InternalStorage(val totalGb: Float, val usedGb: Float, val freeGb: Float)

    private fun readInternalStorage(): InternalStorage = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes
        val free = stat.availableBytes
        InternalStorage(
            totalGb = total / GB,
            usedGb = (total - free).coerceAtLeast(0L) / GB,
            freeGb = free.coerceAtLeast(0L) / GB
        )
    }.getOrDefault(InternalStorage(0f, 0f, 0f))

    private fun readSysfsLong(path: String): Long? = runCatching {
        File(path).takeIf { it.canRead() }?.readText()?.trim()?.toLongOrNull()
    }.getOrNull()

    private fun readSysfsText(path: String): String? = runCatching {
        File(path).takeIf { it.canRead() }?.readText()
    }.getOrNull()

    companion object {
        const val DASH = "—"
        private const val GB = 1_000_000_000f
        private const val HISTORY_SAMPLES = 120
    }
}
