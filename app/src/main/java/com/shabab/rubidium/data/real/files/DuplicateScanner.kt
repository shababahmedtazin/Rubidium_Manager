package com.shabab.rubidium.data.real.files

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.system.Os
import com.shabab.rubidium.data.real.files.DuplicateMath.DupCandidate
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.yield

/**
 * W8.3 — the duplicate scan's filesystem work: a symlink-safe walk plus the
 * three hash stages' IO. Pure decisions (grouping, smart-select, the
 * never-delete-all invariant) live in [DuplicateMath]; the repository
 * orchestrates the stages and owns the Room cache.
 *
 * Safety rules (prompt §W8.3):
 * - the walk skips `Android/`, dot-dirs, `.RubidiumTrash`, `.thumbnails`,
 *   `LOST.DIR` ([FileIndexMath.isSkippedDir]) and never follows symlinks
 *   (canonical-path check, same as [FileIndexScanner]);
 * - every file read is guarded: an unreadable file returns null and is
 *   excluded from the results, never a crash;
 * - every loop yields, so cancelling the scan job stops the work promptly;
 * - [isLowMemory] lets the repository pause hashing when the device is
 *   under memory pressure instead of pushing it into a kill.
 *
 * The nullable [context] is a JVM-test seam: the walk and the hash functions
 * never touch it (they are exercised by DuplicateScannerTest on plain
 * temp dirs), so a context-free instance is fully usable for them. On a
 * real device the repository always passes a real context, which is what
 * [isLowMemory] and [internalRoot] need.
 */
class DuplicateScanner(private val context: Context? = null) {

    private val appContext: Context? get() = context?.applicationContext

    /** Primary storage root; "/" only when Environment is unavailable (JVM tests). */
    val internalRoot: String by lazy {
        runCatching { Environment.getExternalStorageDirectory().absolutePath }.getOrNull() ?: "/"
    }

    /**
     * Symlink-safe breadth-first walk over [roots], collecting files
     * >= [DuplicateMath.MIN_SIZE_BYTES]. [onProgress] is invoked every
     * [DuplicateMath.PROGRESS_EVERY_FILES] files with the running count and
     * the directory currently being walked (live counters, prompt §W8.3).
     * Unreadable directories are skipped silently.
     */
    suspend fun walkCandidates(
        roots: List<File>,
        onProgress: suspend (filesScanned: Int, currentDir: String) -> Unit = { _, _ -> }
    ): List<DupCandidate> {
        val out = mutableListOf<DupCandidate>()
        var filesSeen = 0
        for (root in roots) {
            if (!root.isDirectory || !root.canRead()) continue
            val visitedCanonical = mutableSetOf<String>()
            val queue = ArrayDeque<File>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                yield()
                val dir = queue.removeFirst()
                val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: continue
                if (!visitedCanonical.add(canonical)) continue
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                val sorted = children.sortedWith(
                    compareByDescending<File> { it.isDirectory }
                        .then(Comparator { a, b -> FileIndexMath.naturalCompare(a.name, b.name) })
                )
                for (child in sorted) {
                    if (child.isDirectory) {
                        if (FileIndexMath.isSkippedDir(child.name)) continue
                        if (isSymlink(child)) continue
                        queue.add(child)
                    } else if (child.isFile) {
                        // A symlinked file is the target's content under a
                        // second name; hashing it would overstate the waste
                        // (deleting it frees nothing) and double-count it.
                        if (isSymlink(child)) continue
                        val size = child.length()
                        if (size < DuplicateMath.MIN_SIZE_BYTES) continue
                        val stat = runCatching { Os.stat(child.absolutePath) }.getOrNull()
                        out += DupCandidate(
                            path = child.absolutePath,
                            sizeBytes = size,
                            modifiedMillis = child.lastModified(),
                            dev = stat?.st_dev,
                            ino = stat?.st_ino
                        )
                        filesSeen++
                        if (filesSeen % DuplicateMath.PROGRESS_EVERY_FILES == 0) {
                            onProgress(filesSeen, dir.absolutePath)
                        }
                    }
                }
            }
        }
        onProgress(filesSeen, "")
        return out
    }

    /**
     * Stage 2: SHA-256 of (first 4 KB ++ last 4 KB ++ size). Null when the
     * file cannot be read (too small to seek, permission, deleted mid-scan).
     * Files smaller than 4 KB never reach this stage (MIN_SIZE_BYTES = 10 KB).
     */
    fun partialHashFile(file: File, sizeBytes: Long): String? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val headSize = minOf(DuplicateMath.PARTIAL_HEAD_BYTES.toLong(), sizeBytes).toInt()
            val head = ByteArray(headSize)
            raf.seek(0)
            raf.readFully(head)
            val tailSize = minOf(DuplicateMath.PARTIAL_TAIL_BYTES.toLong(), sizeBytes).toInt()
            val tail = ByteArray(tailSize)
            raf.seek(sizeBytes - tailSize)
            raf.readFully(tail)
            DuplicateMath.partialHash(head, tail, sizeBytes)
        }
    }.getOrNull()

    /**
     * Stage 3: full SHA-256 streamed with a 1 MB buffer. Null when the file
     * cannot be read. Yields per chunk so cancellation lands promptly.
     * Cancellation is rethrown, never swallowed: a cancelled scan must
     * stop, not silently drop the file and carry on.
     */
    suspend fun fullHashFile(file: File): String? {
        return try {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DuplicateMath.FULL_HASH_BUFFER_BYTES)
            FileInputStream(file).use { input ->
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    md.update(buffer, 0, read)
                    yield()
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Stage 3 verification: same size plus a byte-compare of the first and
     * last 64 KB. False on any read failure — an unverifiable file is never
     * reported as a duplicate.
     */
    suspend fun verifyEqual(first: File, second: File, sizeBytes: Long): Boolean {
        if (first.length() != sizeBytes || second.length() != sizeBytes) return false
        return try {
            val n = minOf(DuplicateMath.VERIFY_BYTES.toLong(), sizeBytes).toInt()
            compareRegion(first, second, 0L, n) &&
                compareRegion(first, second, sizeBytes - n, n)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun compareRegion(first: File, second: File, offset: Long, length: Int): Boolean {
        val a = ByteArray(length)
        val b = ByteArray(length)
        RandomAccessFile(first, "r").use { raf ->
            raf.seek(offset)
            raf.readFully(a)
            yield()
        }
        RandomAccessFile(second, "r").use { raf ->
            raf.seek(offset)
            raf.readFully(b)
            yield()
        }
        return a.contentEquals(b)
    }

    /**
     * True when the device reports low memory or less than 128 MB available.
     * The repository pauses hashing (not the walk) while this is true.
     * False without a context (JVM tests) — the pause is device-only.
     */
    fun isLowMemory(): Boolean {
        val activityManager = appContext?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        val info = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(info)
        return info.lowMemory || info.availMem < 128L * 1024L * 1024L
    }

    private fun isSymlink(file: File): Boolean = runCatching {
        file.canonicalPath != file.absolutePath
    }.getOrDefault(false)
}
