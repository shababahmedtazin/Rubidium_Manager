package com.shabab.rubidium.data.real.files

import android.system.Os
import android.os.StatFs
import com.shabab.rubidium.data.model.OperationProgress
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.yield

/**
 * W8.2 — the engine behind copy / move / compress.
 *
 * Rules (prompt §4, adapted to the shipped ViewModel flow):
 * - Copy streams with a 256 KB buffer and reports byte progress; the
 *   copy is verified by size equality always, and by SHA-256 for files
 *   under 64 MB. A failed verify deletes the partial destination.
 * - Move is a rename when source and destination are on the same volume
 *   (st_dev equal); otherwise copy → verify → delete source. The source
 *   is never deleted before the copy verifies.
 * - Free-space precheck: the destination volume must hold the bytes +
 *   5%, otherwise the operation aborts before writing anything.
 * - Compress writes a deflated ZIP with progress; the entry names are
 *   relative to the selected roots.
 * - Cancellation: every loop yields (which also throws on cancellation),
 *   so the ViewModel's Cancel (which cancels the calling job) stops
 *   mid-copy and the partial destination file is deleted, leaving
 *   sources intact.
 *
 * No WorkManager here: the shipped paste flow is a per-item suspend call
 * driven by the ViewModel's own progress Sheet (which the user can
 * cancel), and WorkManager would break that contract. The daily trash
 * purge is the WorkManager job (W9.6 registers it; [TrashRepository.purgeExpired]
 * is the entry point).
 */
class FileOperationEngine(
    private val onProgress: (OperationProgress?) -> Unit = {}
) {

    companion object {
        const val COPY_BUFFER_BYTES = 256 * 1024
        const val SHA_VERIFY_MAX_BYTES = 64L * 1024L * 1024L
        const val FREE_SPACE_HEADROOM_NUMERATOR = 105L
        const val FREE_SPACE_HEADROOM_DENOMINATOR = 100L
    }

    /** Same volume (same st_dev) → rename is safe. Null-safe: unknown = false. */
    fun sameVolume(a: File, b: File): Boolean {
        val devA = runCatching { Os.stat(a.absolutePath).st_dev }.getOrNull()
        val devB = runCatching { Os.stat(b.absolutePath).st_dev }.getOrNull()
        return sameVolumeForDevices(devA, devB)
    }

    /** Pure same-volume check on st_dev values (unit-testable seam for [sameVolume]). */
    fun sameVolumeForDevices(devA: Long?, devB: Long?): Boolean = devA != null && devA == devB

    /** Destination must hold [neededBytes] + 5%. */
    fun freeSpaceOk(destDir: File, neededBytes: Long): Boolean {
        val available = runCatching { StatFs(destDir.absolutePath).availableBytes }.getOrNull()
            ?: return false
        val required = neededBytes * FREE_SPACE_HEADROOM_NUMERATOR / FREE_SPACE_HEADROOM_DENOMINATOR
        return available >= required
    }

    /** SHA-256 hex of a file, streamed. */
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(COPY_BUFFER_BYTES)
            var n: Int
            while (input.read(buf).also { n = it } >= 0) {
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Copies one file with progress + verify. Returns bytes copied.
     * On any failure the partial destination is deleted.
     */
    suspend fun copyFile(source: File, dest: File): Result<Long> {
        if (!source.isFile) return Result.failure(IllegalArgumentException("Not a file: ${source.path}"))
        dest.parentFile?.mkdirs()
        val total = source.length()
        var copied = 0L
        return try {
            FileInputStream(source).use { input ->
                FileOutputStream(dest).use { output ->
                    val buf = ByteArray(COPY_BUFFER_BYTES)
                    var n: Int
                    while (input.read(buf).also { n = it } >= 0) {
                        yield()
                        output.write(buf, 0, n)
                        copied += n
                        onProgress(OperationProgress(source.name, copied, total))
                    }
                    output.fd.sync()
                }
            }
            if (dest.length() != total) {
                dest.delete()
                return Result.failure(IllegalStateException("Copy verify failed (size): ${source.name}"))
            }
            if (total < SHA_VERIFY_MAX_BYTES && total > 0L) {
                if (sha256(source) != sha256(dest)) {
                    dest.delete()
                    return Result.failure(IllegalStateException("Copy verify failed (SHA-256): ${source.name}"))
                }
            }
            onProgress(null)
            Result.success(copied)
        } catch (e: Exception) {
            runCatching { dest.delete() }
            onProgress(null)
            Result.failure(e)
        }
    }

    /** Recursive copy of a directory tree. Returns total bytes copied. */
    suspend fun copyDir(source: File, dest: File): Result<Long> {
        if (!source.isDirectory) return copyFile(source, dest)
        dest.mkdirs()
        var total = 0L
        val children = source.listFiles() ?: return Result.success(0L)
        for (child in children) {
            yield()
            val target = File(dest, child.name)
            val r = if (child.isDirectory) copyDir(child, target) else copyFile(child, target)
            if (r.isFailure) return Result.failure(r.exceptionOrNull()!!)
            total += r.getOrNull() ?: 0L
        }
        return Result.success(total)
    }

    /** Total bytes under [file] (file itself, or the whole subtree). */
    fun sizeOfTree(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.listFiles()?.forEach { total += sizeOfTree(it) }
        return total
    }

    /**
     * Moves one file or directory. Same volume → rename (instant);
     * otherwise copy → verify → delete source. Returns bytes moved.
     */
    suspend fun move(source: File, dest: File): Result<Long> {
        if (!source.exists()) return Result.failure(IllegalArgumentException("Missing: ${source.path}"))
        dest.parentFile?.mkdirs()
        val size = sizeOfTree(source)
        if (sameVolume(source, dest.parentFile ?: dest)) {
            if (source.renameTo(dest)) return Result.success(size)
            // renameTo can fail across filesystems even on the same st_dev
            // (e.g. case-only renames); fall through to copy.
        }
        val r = if (source.isDirectory) copyDir(source, dest) else copyFile(source, dest)
        if (r.isFailure) return r
        return if (deleteTree(source)) {
            Result.success(r.getOrNull() ?: 0L)
        } else {
            Result.failure(IllegalStateException("Moved copy verified but source could not be deleted: ${source.name}"))
        }
    }

    fun deleteTree(file: File): Boolean {
        if (!file.exists()) return true
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteTree(it) }
        }
        return file.delete()
    }

    /**
     * Compresses [sources] into [destZip] (deflated). Entry names are
     * relative to each selected root. Returns the zip's byte size.
     */
    suspend fun compressToZip(sources: List<File>, destZip: File): Result<Long> {
        destZip.parentFile?.mkdirs()
        return try {
            ZipOutputStream(FileOutputStream(destZip)).use { zip ->
                for (source in sources) {
                    yield()
                    addToZip(zip, source, source.name)
                }
                zip.finish()
            }
            onProgress(null)
            Result.success(destZip.length())
        } catch (e: Exception) {
            runCatching { destZip.delete() }
            onProgress(null)
            Result.failure(e)
        }
    }

    private suspend fun addToZip(zip: ZipOutputStream, file: File, entryName: String) {
        if (file.isDirectory) {
            zip.putNextEntry(ZipEntry("$entryName/"))
            zip.closeEntry()
            val children = file.listFiles() ?: return
            for (child in children) {
                yield()
                addToZip(zip, child, "$entryName/${child.name}")
            }
            return
        }
        val total = file.length()
        var written = 0L
        zip.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { input ->
            val buf = ByteArray(COPY_BUFFER_BYTES)
            var n: Int
            while (input.read(buf).also { n = it } >= 0) {
                yield()
                zip.write(buf, 0, n)
                written += n
                onProgress(OperationProgress(file.name, written, total))
            }
        }
        zip.closeEntry()
    }
}
