package com.shabab.rubidium.data.real.usage

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import android.util.Log

/**
 * W7.3 — StorageStatsManager reads.
 *
 * queryStatsForPackage needs PACKAGE_USAGE_STATS (the usage-access gate);
 * without it the query throws SecurityException and sizes come back null
 * — the caller keeps the APK-only size instead of inventing one.
 */
class StorageStatsReader(context: Context) {

    private val appContext = context.applicationContext
    private val storageStatsManager =
        appContext.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
    private val storageUuid = runCatching {
        val sm = appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        sm.getUuidForPath(Environment.getDataDirectory())
    }.onFailure { Log.w(TAG, "storage UUID lookup failed", it) }.getOrNull()

    data class StorageSizes(val appBytes: Long, val dataBytes: Long, val cacheBytes: Long)

    /** App / data / cache bytes for one package; null when unavailable. */
    fun sizesFor(packageName: String): StorageSizes? {
        val uuid = storageUuid ?: return null
        return runCatching {
            val stats = storageStatsManager.queryStatsForPackage(
                uuid, packageName, Process.myUserHandle()
            )
            StorageSizes(stats.appBytes, stats.dataBytes, stats.cacheBytes)
        }.onFailure { Log.w(TAG, "queryStatsForPackage $packageName failed", it) }.getOrNull()
    }

    companion object {
        private const val TAG = "StorageStatsReader"
    }
}
