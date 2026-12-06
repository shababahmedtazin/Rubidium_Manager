package com.shabab.rubidium.data.real.files

import com.shabab.rubidium.data.model.DuplicateFilter
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.SmartSelectRule
import java.security.MessageDigest

/**
 * W8.3 — pure duplicate-finder math. Everything here is deterministic and
 * unit-tested ([DuplicateMathTest]); the scanner and repository own all IO.
 *
 * Pipeline (prompt §W8.3):
 *  1. group by exact size (files < [MIN_SIZE_BYTES] are never candidates),
 *  2. partial hash = SHA-256(first 4 KB ++ last 4 KB ++ size),
 *  3. full SHA-256 streamed with a 1 MB buffer, verified with a byte
 *     compare of the first/last 64 KB, and a hardlink check (same
 *     st_dev + st_ino is one file on disk, not a duplicate).
 */
object DuplicateMath {

    /** Files below this size are never duplicates (prompt §W8.3, Settings const 10 KB). */
    const val MIN_SIZE_BYTES: Long = 10L * 1024L

    /** Stage 2 partial hash reads the first and last 4 KB of the file. */
    const val PARTIAL_HEAD_BYTES: Int = 4096
    const val PARTIAL_TAIL_BYTES: Int = 4096

    /** Stage 3 verification byte-compares the first and last 64 KB. */
    const val VERIFY_BYTES: Int = 64 * 1024

    /** Stage 3 full hash streams with a 1 MB buffer. */
    const val FULL_HASH_BUFFER_BYTES: Int = 1024 * 1024

    /** Progress is emitted at most every N files while walking (prompt §W8.3). */
    const val PROGRESS_EVERY_FILES: Int = 250

    /** No more than 3 files are hashed concurrently (prompt §W8.3). */
    const val HASH_CONCURRENCY: Int = 3

    /** A candidate file for the duplicate scan, with its inode when the stat succeeded. */
    data class DupCandidate(
        val path: String,
        val sizeBytes: Long,
        val modifiedMillis: Long,
        /** st_dev from Os.stat, null when the stat failed (e.g. limited mode). */
        val dev: Long? = null,
        /** st_ino from Os.stat, null when the stat failed. */
        val ino: Long? = null
    )

    /** A confirmed duplicate file (folderScore drives smart-select). */
    data class DupFile(
        val path: String,
        val sizeBytes: Long,
        val modifiedMillis: Long,
        val folderScore: Int,
        val dev: Long? = null,
        val ino: Long? = null
    )

    /** One confirmed duplicate group: files with identical content. */
    data class DupGroupResult(
        val hash: String,
        val sizeBytes: Long,
        val files: List<DupFile>,
        val category: DuplicateFilter
    ) {
        /** Bytes freed by deleting every copy but one. */
        val wastedBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
    }

    /** The (id, folderScore, mtime) triple smart-select decides on. */
    data class SelectCandidate(val id: String, val folderScore: Int, val modifiedMillis: Long)

    sealed interface ToggleResult {
        data class Allowed(val marked: Set<String>) : ToggleResult
        data object BlockedWouldDeleteAll : ToggleResult
    }

    fun isCandidate(sizeBytes: Long, minSizeBytes: Long = MIN_SIZE_BYTES): Boolean =
        sizeBytes >= minSizeBytes

    /** Stage 1: group by exact size; singletons are not duplicates. */
    fun groupBySize(candidates: List<DupCandidate>): Map<Long, List<DupCandidate>> =
        candidates.filter { isCandidate(it.sizeBytes) }
            .groupBy { it.sizeBytes }
            .filterValues { it.size > 1 }

    /**
     * Hardlink check (prompt §W8.3): two paths with the same (st_dev, st_ino)
     * are the same file on disk, not duplicates — keep only the first.
     * A null inode means the stat failed; never drop those — a false
     * duplicate is recoverable from trash, a dropped file is not.
     */
    fun dropSameInode(files: List<DupCandidate>): List<DupCandidate> {
        val seen = HashSet<Pair<Long, Long>>()
        return files.filter { c ->
            val key = if (c.dev != null && c.ino != null) c.dev to c.ino else null
            key == null || seen.add(key)
        }
    }

    /**
     * Stage 2 partial hash: SHA-256 over (first 4 KB ++ last 4 KB ++ size
     * as 8 little-endian bytes). The size is mixed in so a file that grew
     * between the two reads cannot collide with its old self.
     */
    fun partialHash(head: ByteArray, tail: ByteArray, sizeBytes: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(head)
        md.update(tail)
        val sizeBytesArr = ByteArray(8) { i -> ((sizeBytes ushr (8 * i)) and 0xFF).toByte() }
        md.update(sizeBytesArr)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** A cached hash row is reusable only when (size, mtime) are unchanged. */
    fun isCacheValid(
        cachedSizeBytes: Long,
        cachedModifiedMillis: Long,
        sizeBytes: Long,
        modifiedMillis: Long
    ): Boolean = cachedSizeBytes == sizeBytes && cachedModifiedMillis == modifiedMillis

    /**
     * Smart-select keeper (prompt §5). Mirrors the pre-W8.3 ViewModel rules
     * exactly: oldest = smallest mtime, newest = largest mtime, best folder
     * = highest folderScore with ties broken to the oldest copy.
     */
    fun smartSelectKeeper(files: List<SelectCandidate>, rule: SmartSelectRule): SelectCandidate? =
        when (rule) {
            SmartSelectRule.KEEP_OLDEST -> files.minByOrNull { it.modifiedMillis }
            SmartSelectRule.KEEP_NEWEST -> files.maxByOrNull { it.modifiedMillis }
            SmartSelectRule.KEEP_BEST_FOLDER -> files.maxWithOrNull(
                compareBy<SelectCandidate> { it.folderScore }.thenBy { -it.modifiedMillis }
            )
        }

    /**
     * Never-delete-all invariant (prompt §5): marking the last unmarked file
     * of a group is refused — at least one copy always survives. Unmarking
     * is always allowed.
     */
    fun toggleSelection(
        currentMarked: Set<String>,
        groupFileIds: Set<String>,
        fileId: String
    ): ToggleResult {
        if (fileId in currentMarked) return ToggleResult.Allowed(currentMarked - fileId)
        val next = currentMarked + fileId
        return if (groupFileIds.all { it in next }) ToggleResult.BlockedWouldDeleteAll
        else ToggleResult.Allowed(next)
    }

    /**
     * Mirrors FilesViewModel.computeDuplicateGroups: IMAGE → IMAGES,
     * VIDEO → VIDEOS, everything else → DOCS (the UI filter has no OTHER).
     */
    fun categoryFor(type: FileType): DuplicateFilter = when (type) {
        FileType.IMAGE -> DuplicateFilter.IMAGES
        FileType.VIDEO -> DuplicateFilter.VIDEOS
        else -> DuplicateFilter.DOCS
    }
}
