package com.shabab.rubidium.data.real.files

import android.content.Context
import android.media.MediaScannerConnection
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.local.TrashItemEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.yield

/**
 * W8.2 — the app's trash: `<volumeRoot>/.RubidiumTrash/<yyyyMMdd>/<uuid>_<name>`
 * (+ a `.nomedia` at the trash root so Gallery never shows trashed media).
 *
 * Design (prompt baked-in honesty): moving a file to trash on the same
 * volume does NOT free space — it is a rename, instant and reversible.
 * Only the purge (30 days, or "Empty trash now") frees anything, and the
 * Clean screen reports measured freed bytes, never the trashed total.
 * Directory deletes are renames too (O(1)); the Room row is the index
 * that makes Undo restore to the exact original path.
 */
class TrashRepository(
    context: Context,
    private val database: RubidiumDatabase
) {
    private val appContext = context.applicationContext

    data class TrashMove(val moved: List<TrashItemEntity>, val failed: List<String>)

    /** Moves [paths] to trash. Same-volume renames; cross-volume falls back to copy+delete. */
    suspend fun moveToTrash(paths: List<String>): TrashMove {
        val moved = mutableListOf<TrashItemEntity>()
        val failed = mutableListOf<String>()
        val now = System.currentTimeMillis()
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        for (path in paths) {
            yield()
            val source = File(path)
            if (!source.exists()) {
                failed += path
                continue
            }
            val volumeRoot = volumeRootFor(path)
            val trashDir = File(volumeRoot, "${StorageTotalsReader.TRASH_DIR_NAME}/$date")
            if (!trashDir.mkdirs() && !trashDir.isDirectory) {
                failed += path
                continue
            }
            ensureNoMediaFile(volumeRoot)
            val uuid = UUID.randomUUID().toString().take(8)
            val trashPath = FileIndexMath.trashPath(volumeRoot, source.name, date, uuid)
            val dest = File(trashPath)
            val size = sizeOf(source)
            val ok = moveFileOrDir(source, dest)
            if (!ok) {
                failed += path
                continue
            }
            val item = TrashItemEntity(
                id = uuid,
                originalPath = path,
                trashPath = trashPath,
                name = source.name,
                sizeBytes = size,
                isDir = source.isDirectory,
                deletedAtMs = now,
                volumeRoot = volumeRoot
            )
            database.trashDao().insert(item)
            moved += item
            scanMedia(path)
            scanMedia(trashPath)
        }
        return TrashMove(moved, failed)
    }

    /** Restores trash rows to their original paths. Name clash → "name (1).ext". */
    suspend fun restore(ids: List<String>): List<String> {
        val restored = mutableListOf<String>()
        for (id in ids) {
            yield()
            val item = database.trashDao().getById(id) ?: continue
            val trashed = File(item.trashPath)
            if (!trashed.exists()) {
                database.trashDao().deleteByIds(listOf(id))
                continue
            }
            val original = File(item.originalPath)
            val parent = original.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            var dest = original
            if (dest.exists()) {
                val existing = dest.parentFile?.list()?.map { it.lowercase() }.orEmpty().toSet()
                val unique = FileIndexMath.conflictName(dest.name, existing)
                dest = File(dest.parent, unique)
            }
            if (moveFileOrDir(trashed, dest)) {
                database.trashDao().deleteByIds(listOf(id))
                restored += dest.absolutePath
                scanMedia(item.trashPath)
                scanMedia(dest.absolutePath)
            }
        }
        return restored
    }

    /** Permanently deletes items older than the 30-day retention. */
    suspend fun purgeExpired(nowMs: Long = System.currentTimeMillis()): Int {
        val cutoff = nowMs - FileIndexMath.TRASH_RETENTION_DAYS * 86_400_000L
        val expired = database.trashDao().olderThan(cutoff)
        var purged = 0
        for (item in expired) {
            yield()
            if (deleteRecursively(File(item.trashPath))) {
                database.trashDao().deleteByIds(listOf(item.id))
                purged++
            }
        }
        return purged
    }

    /** Permanently deletes everything in trash (confirm is the caller's job). */
    suspend fun emptyTrash(): Int {
        val all = database.trashDao().getAll()
        var purged = 0
        for (item in all) {
            yield()
            if (deleteRecursively(File(item.trashPath))) {
                database.trashDao().deleteByIds(listOf(item.id))
                purged++
            }
        }
        return purged
    }

    /** W8.2 — permanently deletes just [ids] (Trash screen "Delete forever"). */
    suspend fun deleteForever(ids: List<String>): Int {
        var purged = 0
        for (id in ids) {
            yield()
            val item = database.trashDao().getById(id) ?: continue
            if (deleteRecursively(File(item.trashPath))) {
                database.trashDao().deleteByIds(listOf(id))
                purged++
            }
        }
        return purged
    }

    suspend fun trashSizeBytes(): Long = database.trashDao().totalSizeBytes()

    suspend fun listTrash(): List<TrashItemEntity> = database.trashDao().getAll()

    /**
     * W9.6 — drops Room rows whose trashed file is already gone (deleted
     * outside the app, e.g. from Files). The trash dir is the truth on
     * disk; a row pointing at nothing must not linger until its 30-day
     * expiry. Called by the daily TrashPurgeWorker.
     */
    suspend fun removeMissingRows(): Int {
        val all = database.trashDao().getAll()
        val missing = all.filter { !File(it.trashPath).exists() }
        if (missing.isNotEmpty()) {
            database.trashDao().deleteByIds(missing.map { it.id })
        }
        return missing.size
    }

    private fun volumeRootFor(path: String): String {
        // Trash lives on the same volume as the source, so the move is a rename.
        // Internal storage root is the first two segments of /storage/emulated/0/...
        val emulated = "/storage/emulated/0"
        if (path.startsWith(emulated)) return emulated
        // SD / other volumes: /storage/<uuid>/...
        val rest = path.removePrefix("/storage/")
        val uuid = rest.substringBefore('/')
        return if (uuid.isNotEmpty() && uuid != rest) "/storage/$uuid" else emulated
    }

    private fun ensureNoMediaFile(volumeRoot: String) {
        val noMedia = File(volumeRoot, "${StorageTotalsReader.TRASH_DIR_NAME}/.nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
    }

    private suspend fun moveFileOrDir(source: File, dest: File): Boolean {
        if (source.renameTo(dest)) return true
        // Cross-volume fallback: copy then delete the source.
        return runCatching {
            if (source.isDirectory) {
                copyDir(source, dest)
                deleteRecursively(source)
            } else {
                source.copyTo(dest, overwrite = false)
                source.delete()
            }
            true
        }.getOrDefault(false)
    }

    private suspend fun copyDir(source: File, dest: File) {
        dest.mkdirs()
        val children = source.listFiles() ?: return
        for (child in children) {
            yield()
            if (child.isDirectory) copyDir(child, File(dest, child.name))
            else child.copyTo(File(dest, child.name), overwrite = false)
        }
    }

    fun deleteRecursively(file: File): Boolean {
        if (!file.exists()) return true
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        return file.delete()
    }

    /** Recursive size; 0 when unreadable (never guessed). */
    fun sizeOf(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.listFiles()?.forEach { total += sizeOf(it) }
        return total
    }

    private fun scanMedia(path: String) {
        runCatching {
            MediaScannerConnection.scanFile(appContext, arrayOf(path), null, null)
        }
    }
}
