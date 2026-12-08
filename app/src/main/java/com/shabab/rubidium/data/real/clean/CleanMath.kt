package com.shabab.rubidium.data.real.clean

import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.real.files.FileIndexMath

/**
 * W8.4 — Clean: pure classification rules for the storage clean scanner.
 *
 * Every predicate is a pure function of (name, relative path, size, modified
 * time, now) so the rules are unit-testable without a device. The scanner
 * ([CleanScanner]) walks the filesystem and applies these; the executor
 * ([CleanExecutor]) deletes what the scanner found.
 *
 * Safety split (from the W8 prompt):
 * - LOW-RISK categories (Junk, Temp & logs, Empty folders, Rubidium's own
 *   app cache) are auto-cleaned: moved to the Rubidium trash and permanently
 *   purged 10 s later unless the user undoes. They MUST never touch user
 *   photos/videos: anything under DCIM/ or Pictures/ is excluded.
 * - YOUR-CONTENT categories (Residual APKs, Large old files, Download
 *   leftovers) are shown for review, default unselected, and only ever moved
 *   to the 30-day trash — never purged. They are not excluded from DCIM or
 *   Pictures because a big old video is a legitimate review candidate.
 * - LINK categories (Duplicates, Unused apps) are not cleaned here at all:
 *   they navigate to the Duplicate Finder / Apps list.
 *
 * Category priority when a file matches several rules: Junk > Temp & logs >
 * Residual APK > Large old file > Download leftover. A file is counted in
 * exactly one category.
 *
 * Notes:
 * - The prompt mentions `Android/media/<app>/cache` as a junk location, but
 *   a normal (non-root) app cannot read other apps' `Android/` tree at all,
 *   so the walk never descends into `Android/` and that branch can never
 *   fire in practice. The predicate keeps the branch so the rule stays
 *   visible and testable if the walk ever changes.
 * - Junk dot-directories (`.thumbnails`, `.cache`) are excluded from the
 *   W8.1 file-index walk ([FileIndexMath.isSkippedDir]); the Clean walk has
 *   its own skip rules and deliberately enters them.
 */
object CleanMath {

    /** Temp & log files younger than this are still possibly in use: skip. */
    const val TEMP_MAX_AGE_MS: Long = 24L * 60L * 60L * 1000L

    /** Large old files: at least this big … */
    const val LARGE_OLD_MIN_BYTES: Long = 100L * 1024L * 1024L

    /** … and last modified at least this long ago. */
    const val LARGE_OLD_MIN_AGE_MS: Long = 180L * 24L * 60L * 60L * 1000L

    /** Download leftovers: in Download/ and last modified at least this long ago. */
    const val DOWNLOAD_LEFTOVER_MIN_AGE_MS: Long = 30L * 24L * 60L * 60L * 1000L

    /** `.trashed-*` leftovers count as junk only after this many days. */
    const val TRASHED_JUNK_MIN_AGE_MS: Long = 30L * 24L * 60L * 60L * 1000L

    /** Empty folders modified more recently than this are still possibly in use. */
    const val EMPTY_FOLDER_MIN_AGE_MS: Long = 24L * 60L * 60L * 1000L

    /** Smart-suggestion dismissals live this long before the suggestion returns. */
    const val SUGGESTION_DISMISS_TTL_MS: Long = 7L * 24L * 60L * 60L * 1000L

    /** Preview items shown per category on the Clean screen. */
    const val PREVIEW_MAX_ITEMS: Int = 20

    /** Large old files: at most this many are kept in the category. */
    const val LARGE_OLD_MAX_ITEMS: Int = 100

    /** Top-level directories the empty-folder rule never deletes itself. */
    val STANDARD_TOP_DIRS: Set<String> = setOf(
        "DCIM", "Pictures", "Download", "Documents", "Music", "Movies",
        "Alarms", "Notifications", "Ringtones", "Podcasts", "Audiobooks",
        "Recordings", "Android"
    )

    /** Dot-directories whose contents are junk (thumbnail caches, app caches). */
    val JUNK_DOT_DIRS: Set<String> = setOf(".thumbnails", ".cache")

    /** Top-level dirs whose contents low-risk cleaning must never touch. */
    val PROTECTED_MEDIA_TOP_DIRS: Set<String> = setOf("DCIM", "Pictures")

    /** Low-risk categories: safe to auto-clean (trash → purge after 10 s). */
    val LOW_RISK_CATEGORY_IDS: Set<CleanCategoryId> = setOf(
        CleanCategoryId.JUNK_FILES, CleanCategoryId.TEMP_LOGS,
        CleanCategoryId.EMPTY_FOLDERS, CleanCategoryId.APP_CACHE
    )

    /** Your-content categories: review only, trash 30 days, never purged. */
    val CONTENT_CATEGORY_IDS: Set<CleanCategoryId> = setOf(
        CleanCategoryId.RESIDUAL_APKS, CleanCategoryId.LARGE_OLD_FILES,
        CleanCategoryId.DOWNLOAD_LEFTOVERS
    )

    /** Path segments of a storage-relative path (`DCIM/Camera/IMG.jpg`). */
    fun segmentsOf(relativePath: String): List<String> =
        relativePath.split('/').filter { it.isNotEmpty() }

    /** True when the path's first segment is [topDir] (e.g. `DCIM/...`). */
    fun isInTopDir(relativePath: String, topDir: String): Boolean =
        segmentsOf(relativePath).firstOrNull() == topDir

    /** True when the file sits under DCIM/ or Pictures/ (never low-risk cleaned). */
    fun isProtectedMedia(relativePath: String): Boolean =
        segmentsOf(relativePath).firstOrNull() in PROTECTED_MEDIA_TOP_DIRS

    /**
     * Junk: inside `.thumbnails`/`.cache` or `LOST.DIR`, a `*.thumb` /
     * `*.thumbdata*` file, a `.trashed-*` leftover older than 30 d, or inside
     * an `Android/media/<app>/cache` directory (unreachable in practice —
     * see the class doc). Never matches inside DCIM/ or Pictures/.
     */
    fun isJunkFile(name: String, relativePath: String, modifiedMillis: Long, nowMs: Long): Boolean {
        if (isProtectedMedia(relativePath)) return false
        val segments = segmentsOf(relativePath)
        if (segments.any { it in JUNK_DOT_DIRS }) return true
        if (segments.firstOrNull() == "LOST.DIR") return true
        if (segments.dropLast(1).contains("cache") && "Android" in segments && "media" in segments) return true
        val lower = name.lowercase()
        if (lower.endsWith(".thumb") || lower.contains(".thumbdata")) return true
        if (lower.startsWith(".trashed-") && nowMs - modifiedMillis >= TRASHED_JUNK_MIN_AGE_MS) return true
        return false
    }

    /**
     * Temp & logs: one of [FileIndexMath.TEMP_EXTENSIONS], not modified in
     * the last 24 h. Never matches inside DCIM/ or Pictures/.
     */
    fun isTempOrLog(name: String, relativePath: String, modifiedMillis: Long, nowMs: Long): Boolean {
        if (isProtectedMedia(relativePath)) return false
        if (nowMs - modifiedMillis < TEMP_MAX_AGE_MS) return false
        return FileIndexMath.TEMP_EXTENSIONS.any { name.lowercase().endsWith(it) }
    }

    /** Residual APK: an `.apk` file. */
    fun isResidualApk(name: String): Boolean = name.lowercase().endsWith(".apk")

    /** Large old file: ≥ 100 MB and last modified more than 180 d ago. */
    fun isLargeOldFile(sizeBytes: Long, modifiedMillis: Long, nowMs: Long): Boolean =
        sizeBytes >= LARGE_OLD_MIN_BYTES && nowMs - modifiedMillis >= LARGE_OLD_MIN_AGE_MS

    /**
     * Download leftover: in `Download/`, last modified more than 30 d ago.
     * APKs belong to the residual-APK category instead.
     */
    fun isDownloadLeftover(relativePath: String, modifiedMillis: Long, nowMs: Long): Boolean {
        if (!isInTopDir(relativePath, "Download")) return false
        if (isResidualApk(segmentsOf(relativePath).lastOrNull().orEmpty())) return false
        return nowMs - modifiedMillis >= DOWNLOAD_LEFTOVER_MIN_AGE_MS
    }

    /**
     * Whether an empty folder is EXCLUDED from the empty-folder category:
     * it is itself a standard top-level directory, it was modified in the
     * last 24 h, or it (or a directory inside it) holds only a `.nomedia`
     * marker — deleting a parent would delete the marker it protects.
     */
    fun isEmptyFolderExcluded(
        relativePath: String,
        modifiedMillis: Long,
        nowMs: Long,
        hasOnlyNoMedia: Boolean
    ): Boolean {
        val segments = segmentsOf(relativePath)
        if (segments.size == 1 && segments.first() in STANDARD_TOP_DIRS) return true
        if (nowMs - modifiedMillis < EMPTY_FOLDER_MIN_AGE_MS) return true
        if (hasOnlyNoMedia) return true
        return false
    }

    /**
     * Directory facts the empty-folder evaluation needs (one row per walked
     * directory, paths relative to the storage root; "" is the root).
     */
    data class DirInfo(
        val relativePath: String,
        val modifiedMillis: Long,
        /** Number of files directly inside (excluding subdirectories). */
        val directFileCount: Int,
        /** True when the only direct file is a `.nomedia` marker. */
        val onlyNoMedia: Boolean,
        /** Relative paths of direct child directories. */
        val childDirs: List<String>
    )

    /**
     * Bottom-up empty-folder evaluation (pure, testable). A directory is
     * empty when its subtree holds no file other than `.nomedia` markers.
     * A candidate is an empty directory that is not itself a standard
     * top-level dir, was not modified in the last 24 h, and whose subtree
     * holds no `.nomedia`-only directory. Returns the candidate relative
     * paths, deepest first (the prune order). The storage root itself is
     * never a candidate.
     */
    fun evaluateEmptyFolders(dirs: List<DirInfo>, nowMs: Long): List<String> {
        val byPath = dirs.associateBy { it.relativePath }
        val hasRealFile = mutableMapOf<String, Boolean>()
        val hasNoMediaOnly = mutableMapOf<String, Boolean>()
        val ordered = dirs
            .filter { it.relativePath.isNotEmpty() }
            .sortedByDescending { segmentsOf(it.relativePath).size }
        for (dir in ordered) {
            val children = dir.childDirs.mapNotNull { byPath[it] }
            val realHere = dir.directFileCount > 0 && !dir.onlyNoMedia
            val noMediaHere = dir.onlyNoMedia
            hasRealFile[dir.relativePath] =
                realHere || children.any { hasRealFile[it.relativePath] == true }
            hasNoMediaOnly[dir.relativePath] =
                noMediaHere || children.any { hasNoMediaOnly[it.relativePath] == true }
        }
        return ordered.filter { dir ->
            hasRealFile[dir.relativePath] != true &&
                !isEmptyFolderExcluded(
                    dir.relativePath, dir.modifiedMillis, nowMs,
                    hasNoMediaOnly[dir.relativePath] == true
                )
        }.map { it.relativePath }
    }

    /** True when a suggestion dismissal (recorded at [dismissedAtMs]) has expired (7 d). */
    fun isDismissExpired(dismissedAtMs: Long, nowMs: Long): Boolean =
        nowMs - dismissedAtMs >= SUGGESTION_DISMISS_TTL_MS

    /**
     * Measured-freed rule: compare the measured free-space delta with the
     * claimed freed bytes. Returns the bytes to display and whether they are
     * measured (true) or the claimed figure (false). When the measured delta
     * is less than half of what was claimed, the measured figure is shown
     * (clamped at 0 — other writers can shrink free space mid-purge).
     */
    fun measuredFreed(claimedBytes: Long, measuredDeltaBytes: Long): Pair<Long, Boolean> {
        return if (measuredDeltaBytes < claimedBytes / 2) {
            maxOf(0L, measuredDeltaBytes) to true
        } else {
            claimedBytes to false
        }
    }

    /**
     * Keeps the N largest items by size (used for the 20-item previews and
     * the top-100 large-old list). Items are (path, sizeBytes) pairs.
     */
    class TopItems(private val capacity: Int) {
        private val items = mutableListOf<Pair<String, Long>>()

        fun add(path: String, sizeBytes: Long) {
            items.add(path to sizeBytes)
            if (items.size > capacity * 2) {
                items.sortByDescending { it.second }
                items.subList(capacity, items.size).clear()
            }
        }

        /** The kept items, largest first, at most [capacity]. */
        fun top(): List<Pair<String, Long>> = items.sortedByDescending { it.second }.take(capacity)

        fun size(): Int = items.size
    }
}
