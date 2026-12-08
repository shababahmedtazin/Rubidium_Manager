package com.shabab.rubidium.data.real.clean

import android.content.Context
import android.os.Bundle
import android.os.Environment
import android.content.ContentResolver
import android.provider.MediaStore
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.CleanCategory
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.model.CleanPreviewItem
import com.shabab.rubidium.data.model.StorageInsightNode
import java.io.File
import kotlinx.coroutines.yield

/**
 * W8.4 — the Clean filesystem scanner.
 *
 * One walk over shared storage, classifying every file it can read with
 * [CleanMath] (junk, temp & logs, residual APKs, large old files, download
 * leftovers) and evaluating empty folders bottom-up. The same pass
 * accumulates per-folder byte totals for the storage insights.
 *
 * Access modes:
 * - **All-files access granted** (the normal case): a direct filesystem
 *   walk from `Environment.getExternalStorageDirectory()`. Skips `Android/`
 *   (unreadable for a normal app) and the Rubidium trash. Symlink loops
 *   are guarded by a visited-canonical-path set.
 * - **No all-files access:** a MediaStore pass over the rows the app can
 *   actually see (its own files plus media). It finds almost nothing for
 *   the file categories — that is the honest result, and every category is
 *   marked Limited so the UI says so instead of showing a confident zero.
 *
 * The scan runs on Dispatchers.IO (the repository launches it there) and
 * honours cancellation via yield(): the ViewModel cancels the scan
 * when the user starts a new one or starts cleaning.
 *
 * Category priority when a file matches several rules: Junk > Temp & logs >
 * Residual APK > Large old file > Download leftover (see [CleanMath]).
 */
class CleanScanner(
    private val context: Context,
    private val permissionManager: PermissionManager
) {

    private val appContext = context.applicationContext

    /** The six file categories the walk produces (duplicates, unused apps and app cache are composed by the repository). */
    data class ScanResult(
        val categories: List<CleanCategory>,
        /** Full item lists per category (the UI model only carries previews). */
        val fullItems: Map<CleanCategoryId, List<CleanItem>>,
        /** Top-level folder → bytes, for the insights treemap. */
        val folderBytes: Map<String, Long>,
        /** Directory (relative path) → bytes, depth ≤ 2, for insight breakdowns. */
        val subfolderBytes: Map<String, Long>,
        val totalScannedBytes: Long,
        val scannedFiles: Long,
        val scannedDirs: Long,
        /** True when the scan ran in the limited MediaStore mode. */
        val limited: Boolean
    )

    suspend fun scan(onProgress: suspend (CleanPhase.Scanning) -> Unit): ScanResult {
        val hasAllFiles = permissionManager.isSpecialAccessGranted(AppPermissionKind.ALL_FILES)
        return if (hasAllFiles) scanFilesystem(onProgress) else scanMediaStore(onProgress)
    }

    // ---------------------------------------------------------- filesystem walk

    private suspend fun scanFilesystem(onProgress: suspend (CleanPhase.Scanning) -> Unit): ScanResult {
        val nowMs = System.currentTimeMillis()
        val root = Environment.getExternalStorageDirectory()
        val rootPath = root.absolutePath

        val acc = CategoryAccumulator()
        val folderBytes = mutableMapOf<String, Long>()
        val subfolderBytes = mutableMapOf<String, Long>()
        val dirBuilders = mutableMapOf<String, DirBuilder>()
        val visitedCanonical = mutableSetOf<String>()

        val queue = ArrayDeque<File>()
        queue.add(root)
        dirBuilders[""] = DirBuilder("", root.lastModified())
        var dirsProcessed = 0
        var filesSeen = 0L
        var lastProgressFiles = 0L

        while (queue.isNotEmpty()) {
            yield()
            val dir = queue.removeFirst()
            dirsProcessed++
            val relDir = relativeTo(rootPath, dir)
            val canonical = runCatching { dir.canonicalPath }.getOrNull()
            if (canonical != null && !visitedCanonical.add(canonical)) continue

            val children = runCatching { dir.listFiles() }.getOrNull()
            val builder = dirBuilders.getOrPut(relDir) { DirBuilder(relDir, dir.lastModified()) }
            // Only a directory whose listing succeeded may later be judged
            // empty: an unreadable directory might hold files we cannot see,
            // and must never be deleted as "empty".
            if (children == null) continue
            builder.listed = true
            var noMediaCount = 0
            for (child in children) {
                if (filesSeen % 500L == 0L) yield()
                if (child.isDirectory) {
                    if (isSkippedDir(child.name)) continue
                    if (isSymlink(child)) continue
                    val childRel = relativeTo(rootPath, child)
                    builder.childDirs.add(childRel)
                    dirBuilders.getOrPut(childRel) { DirBuilder(childRel, child.lastModified()) }
                    queue.add(child)
                } else if (child.isFile) {
                    builder.directFileCount++
                    if (child.name == ".nomedia") noMediaCount++
                    filesSeen++
                    classifyFile(child, relDir, nowMs, acc, folderBytes, subfolderBytes)
                }
            }
            builder.onlyNoMedia = builder.directFileCount == 1 && noMediaCount == 1
            if (filesSeen - lastProgressFiles >= 500L) {
                lastProgressFiles = filesSeen
                yield()
                val progress = (dirsProcessed.toFloat() / (dirsProcessed + queue.size).coerceAtLeast(1))
                    .coerceIn(0f, 0.99f)
                onProgress(
                    CleanPhase.Scanning(
                        progress = progress,
                        foundBytes = acc.totalBytes,
                        currentCategory = relDir.ifEmpty { "Internal storage" }
                    )
                )
            }
        }

        val emptyFolders = CleanMath.evaluateEmptyFolders(
            dirBuilders.values.filter { it.listed }.map { it.toDirInfo() },
            nowMs
        )
        for (path in emptyFolders) {
            acc.add(CleanCategoryId.EMPTY_FOLDERS, "$rootPath/$path", 0L, isDirectory = true)
        }

        return ScanResult(
            categories = acc.toCategories(),
            fullItems = acc.fullItems(),
            folderBytes = folderBytes,
            subfolderBytes = subfolderBytes,
            totalScannedBytes = acc.totalBytes,
            scannedFiles = filesSeen,
            scannedDirs = dirsProcessed.toLong(),
            limited = false
        )
    }

    private fun isSkippedDir(name: String): Boolean =
        name == "Android" || name == ".RubidiumTrash"

    private fun isSymlink(file: File): Boolean = runCatching {
        file.canonicalPath != file.absolutePath
    }.getOrDefault(false)

    private fun relativeTo(rootPath: String, file: File): String {
        val path = file.absolutePath
        return if (path == rootPath) "" else path.removePrefix("$rootPath/")
    }

    private fun classifyFile(
        file: File,
        relDir: String,
        nowMs: Long,
        acc: CategoryAccumulator,
        folderBytes: MutableMap<String, Long>,
        subfolderBytes: MutableMap<String, Long>
    ) {
        val size = runCatching { file.length() }.getOrDefault(0L)
        val modified = runCatching { file.lastModified() }.getOrDefault(0L)
        val relativePath = if (relDir.isEmpty()) file.name else "$relDir/${file.name}"
        val topDir = CleanMath.segmentsOf(relativePath).firstOrNull()
        if (topDir != null) {
            folderBytes[topDir] = (folderBytes[topDir] ?: 0L) + size
            if (CleanMath.segmentsOf(relativePath).size >= 2) {
                val sub = CleanMath.segmentsOf(relativePath).take(2).joinToString("/")
                subfolderBytes[sub] = (subfolderBytes[sub] ?: 0L) + size
            }
        }
        val category = when {
            CleanMath.isJunkFile(file.name, relativePath, modified, nowMs) -> CleanCategoryId.JUNK_FILES
            CleanMath.isTempOrLog(file.name, relativePath, modified, nowMs) -> CleanCategoryId.TEMP_LOGS
            CleanMath.isResidualApk(file.name) -> CleanCategoryId.RESIDUAL_APKS
            CleanMath.isLargeOldFile(size, modified, nowMs) -> CleanCategoryId.LARGE_OLD_FILES
            CleanMath.isDownloadLeftover(relativePath, modified, nowMs) -> CleanCategoryId.DOWNLOAD_LEFTOVERS
            else -> null
        }
        if (category != null) acc.add(category, file.absolutePath, size)
    }

    // ---------------------------------------------------------- MediaStore mode

    private suspend fun scanMediaStore(onProgress: suspend (CleanPhase.Scanning) -> Unit): ScanResult {
        val nowMs = System.currentTimeMillis()
        val acc = CategoryAccumulator()
        var rowsSeen = 0L
        onProgress(CleanPhase.Scanning(0f, 0L, "MediaStore"))
        runCatching {
            val resolver = appContext.contentResolver
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.RELATIVE_PATH
            )
            val args = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_EXCLUDE)
                putStringArray(
                    ContentResolver.QUERY_ARG_SORT_COLUMNS,
                    arrayOf(MediaStore.MediaColumns.DATE_MODIFIED)
                )
                putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            }
            resolver.query(uri, projection, args, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val relIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    if (rowsSeen % 500L == 0L) yield()
                    rowsSeen++
                    val name = cursor.getString(nameIdx).orEmpty()
                    val size = cursor.getLong(sizeIdx)
                    val modifiedMs = cursor.getLong(dateIdx) * 1000L
                    val relativePath = (cursor.getString(relIdx).orEmpty().trimEnd('/') + "/$name")
                        .trimStart('/')
                    val category = when {
                        CleanMath.isJunkFile(name, relativePath, modifiedMs, nowMs) -> CleanCategoryId.JUNK_FILES
                        CleanMath.isTempOrLog(name, relativePath, modifiedMs, nowMs) -> CleanCategoryId.TEMP_LOGS
                        CleanMath.isResidualApk(name) -> CleanCategoryId.RESIDUAL_APKS
                        CleanMath.isLargeOldFile(size, modifiedMs, nowMs) -> CleanCategoryId.LARGE_OLD_FILES
                        CleanMath.isDownloadLeftover(relativePath, modifiedMs, nowMs) -> CleanCategoryId.DOWNLOAD_LEFTOVERS
                        else -> null
                    }
                    if (category != null) {
                        acc.add(category, relativePath, size)
                    }
                    if (rowsSeen % 500L == 0L) {
                        yield()
                        onProgress(CleanPhase.Scanning(0.5f, acc.totalBytes, "MediaStore"))
                    }
                }
            }
        }
        // Empty folders cannot be determined from MediaStore rows.
        return ScanResult(
            categories = acc.toCategories(),
            fullItems = acc.fullItems(),
            folderBytes = emptyMap(),
            subfolderBytes = emptyMap(),
            totalScannedBytes = acc.totalBytes,
            scannedFiles = rowsSeen,
            scannedDirs = 0L,
            limited = true
        )
    }

    // ---------------------------------------------------------- accumulation

    private class DirBuilder(
        val relativePath: String,
        val modifiedMillis: Long
    ) {
        var directFileCount: Int = 0
        var onlyNoMedia: Boolean = false
        /** True once this directory's listing succeeded (see the walk). */
        var listed: Boolean = false
        val childDirs = mutableSetOf<String>()

        fun toDirInfo(): CleanMath.DirInfo = CleanMath.DirInfo(
            relativePath = relativePath,
            modifiedMillis = modifiedMillis,
            directFileCount = directFileCount,
            onlyNoMedia = onlyNoMedia,
            childDirs = childDirs.toList()
        )
    }

    private class CategoryAccumulator {
        private data class Bucket(
            var count: Int = 0,
            var bytes: Long = 0L,
            val items: MutableList<CleanItem> = mutableListOf(),
            val top: CleanMath.TopItems = CleanMath.TopItems(CleanMath.PREVIEW_MAX_ITEMS)
        )

        private val buckets = CleanCategoryId.entries.associateWith { Bucket() }
            .toMutableMap()

        var totalBytes: Long = 0L
            private set

        fun add(id: CleanCategoryId, path: String, sizeBytes: Long, isDirectory: Boolean = false) {
            val bucket = buckets.getValue(id)
            bucket.count++
            bucket.bytes += sizeBytes
            totalBytes += sizeBytes
            bucket.items.add(CleanItem(path = path, sizeBytes = sizeBytes, isDirectory = isDirectory))
            bucket.top.add(path, sizeBytes)
        }

        /** The full (uncapped, except large-old) item lists for the executor. */
        fun fullItems(): Map<CleanCategoryId, List<CleanItem>> =
            buckets.mapValues { (id, bucket) ->
                if (id == CleanCategoryId.LARGE_OLD_FILES) {
                    bucket.items.sortedByDescending { it.sizeBytes }
                        .take(CleanMath.LARGE_OLD_MAX_ITEMS)
                } else {
                    bucket.items.toList()
                }
            }

        fun toCategories(): List<CleanCategory> {
            val fileIds = listOf(
                CleanCategoryId.JUNK_FILES,
                CleanCategoryId.TEMP_LOGS,
                CleanCategoryId.EMPTY_FOLDERS,
                CleanCategoryId.RESIDUAL_APKS,
                CleanCategoryId.LARGE_OLD_FILES,
                CleanCategoryId.DOWNLOAD_LEFTOVERS
            )
            return fileIds.map { id ->
                val bucket = buckets.getValue(id)
                // Large old files keep at most the 100 biggest (prompt §1);
                // the others keep their full item lists for the executor.
                val items = if (id == CleanCategoryId.LARGE_OLD_FILES) {
                    bucket.items.sortedByDescending { it.sizeBytes }
                        .take(CleanMath.LARGE_OLD_MAX_ITEMS)
                } else {
                    bucket.items
                }
                val keptBytes = items.sumOf { it.sizeBytes }
                CleanCategory(
                    id = id,
                    sizeBytes = if (id == CleanCategoryId.LARGE_OLD_FILES) keptBytes else bucket.bytes,
                    itemCount = if (id == CleanCategoryId.LARGE_OLD_FILES) items.size else bucket.count,
                    enabled = true,
                    // The "Limited" subtitle is applied by the repository (it
                    // owns the subtitleOverride model field, added in W8.4.3).
                    previewItems = bucket.top.top().mapIndexed { index, (path, size) ->
                        CleanPreviewItem(
                            id = "${id.name.lowercase()}_$index",
                            name = path.substringAfterLast('/'),
                            path = path,
                            sizeBytes = size
                        )
                    }
                )
            }
        }
    }
}
