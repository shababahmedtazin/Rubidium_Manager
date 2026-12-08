package com.shabab.rubidium.data.real.files

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import java.io.File

/**
 * W8.1 — exact-byte storage totals for the Files home plate.
 *
 * Same sources as W2.3 [com.shabab.rubidium.data.real.storage.StorageTelemetryReader]
 * but in raw bytes (that reader rounds to 0.1 GB floats, which is too coarse
 * for "used/total equals Settings → Storage"). StorageStatsManager first,
 * StatFs fallback. No permission is needed for either call.
 */
class StorageTotalsReader(context: Context) {

    private val appContext = context.applicationContext
    private val storageStatsManager =
        appContext.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
    private val storageManager =
        appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager

    data class Totals(
        val totalBytes: Long,
        val freeBytes: Long,
        val sdPresent: Boolean,
        val sdTotalBytes: Long,
        val sdFreeBytes: Long,
        /** Absolute root of the removable volume, or null when none is mounted. */
        val sdRootPath: String?
    )

    fun readTotals(): Totals {
        val (total, free) = readInternalTotals()
        val sd = readSdCard()
        return Totals(
            totalBytes = total,
            freeBytes = free,
            sdPresent = sd.present,
            sdTotalBytes = sd.total,
            sdFreeBytes = sd.free,
            sdRootPath = sd.rootPath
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
        val total: Long,
        val free: Long,
        val rootPath: String?
    )

    private fun readSdCard(): SdCard {
        val removable = runCatching { storageManager.storageVolumes }
            .getOrNull().orEmpty()
            .firstOrNull { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
            ?: return SdCard(false, 0L, 0L, null)
        val directory = runCatching { removable.directory }.getOrNull()
            ?: return SdCard(false, 0L, 0L, null)
        val (total, free) = runCatching {
            val stat = StatFs(directory.path)
            stat.totalBytes to stat.availableBytes.coerceAtLeast(0L)
        }.getOrDefault(0L to 0L)
        return SdCard(true, total, free, directory.path)
    }

    companion object {
        /** The app's own trash root name, shared with [TrashRepository]. */
        const val TRASH_DIR_NAME = ".RubidiumTrash"
    }
}
