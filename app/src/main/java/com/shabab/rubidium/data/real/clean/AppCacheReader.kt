package com.shabab.rubidium.data.real.clean

import android.content.Context
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.ResourceState
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * W8.4 — the App cache category's data.
 *
 * The honest split (prompt §1): only Rubidium's own cache is cleanable by
 * this app, so the category's cleanable bytes and preview items are the
 * files under Rubidium's own `cacheDir` / `codeCacheDir`. Other apps'
 * cache is read-only for a normal app — its total is reported separately
 * (for the category subtitle and the smart suggestion) with "Clear in App
 * info" guidance, and the user is taken to the Apps list to do it.
 *
 * Per-package cache comes from [AppRepository] (W7.3 fills it from
 * `StorageStatsManager` when usage access is granted; without usage access
 * every other app's cache reads 0, and the caller must say so).
 */
class AppCacheReader(
    private val context: Context,
    private val appRepository: AppRepository
) {

    private val appContext = context.applicationContext

    data class CachedApp(
        val label: String,
        val packageName: String,
        val cacheBytes: Long
    )

    data class Result(
        /** Rubidium's own cache: the only part the executor can move. */
        val ownCacheBytes: Long,
        val ownCacheItems: List<CleanItem>,
        /** All apps' cache (0 without usage access — see [usageAccessGranted]). */
        val crossAppCacheBytes: Long,
        val appsWithCache: Int,
        val topCachedApps: List<CachedApp>,
        /** False when usage access is missing (cross-app numbers are 0). */
        val usageAccessGranted: Boolean
    )

    suspend fun read(usageAccessGranted: Boolean): Result {
        val ownItems = ownCacheItems(appContext)
        val ownBytes = ownItems.sumOf { it.sizeBytes }

        val apps = readAppCaches()
        return Result(
            ownCacheBytes = ownBytes,
            ownCacheItems = ownItems.sortedByDescending { it.sizeBytes },
            crossAppCacheBytes = apps.sumOf { it.cacheBytes },
            appsWithCache = apps.size,
            topCachedApps = apps.sortedByDescending { it.cacheBytes }.take(5),
            usageAccessGranted = usageAccessGranted
        )
    }

    companion object {
        /**
         * W9.6 — Rubidium's own cache files, without the AppRepository
         * (the AutoCleanWorker has no app list to read cross-app cache
         * from, and only the own cache is cleanable anyway). Same walk
         * [read] uses; largest first.
         */
        fun ownCacheItems(context: Context): List<CleanItem> {
            val appContext = context.applicationContext
            val out = mutableListOf<CleanItem>()
            for (root in listOfNotNull(appContext.cacheDir, appContext.codeCacheDir)) {
                collectCacheFiles(root, out)
            }
            return out.sortedByDescending { it.sizeBytes }
        }

        private fun collectCacheFiles(root: File, out: MutableList<CleanItem>) {
            val children = runCatching { root.listFiles() }.getOrNull() ?: return
            for (child in children) {
                if (child.isDirectory) {
                    if (runCatching { child.canonicalPath }.getOrNull() == child.absolutePath) {
                        collectCacheFiles(child, out)
                    }
                } else if (child.isFile) {
                    val size = runCatching { child.length() }.getOrDefault(0L)
                    out.add(CleanItem(path = child.absolutePath, sizeBytes = size))
                }
            }
        }
    }

    private suspend fun readAppCaches(): List<CachedApp> {
        val state = withTimeoutOrNull(15_000L) {
            runCatching {
                appRepository.observeApps().first { it !is ResourceState.Loading }
            }.getOrNull()
        } ?: return emptyList()
        val apps = (state as? ResourceState.Success)?.data ?: return emptyList()
        return apps.filter { it.cacheSizeBytes > 0L }.map {
            CachedApp(label = it.name, packageName = it.packageName, cacheBytes = it.cacheSizeBytes)
        }
    }
}
