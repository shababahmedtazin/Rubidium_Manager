package com.shabab.rubidium.data.real.files

import com.shabab.rubidium.data.model.FileCategory
import com.shabab.rubidium.data.model.FileType

/**
 * W8.1 — pure file-index math. No Android framework types, unit-tested.
 *
 * Everything here is a deterministic function of its inputs: the same path
 * always classifies, scores and sorts the same way. The Android-dependent
 * parts (MimeTypeMap, File I/O, MediaStore) live in [FileIndexScanner].
 *
 * Honesty rules baked in:
 * - A file's category comes from its extension/MIME only; nothing is
 *   guessed from the name.
 * - [folderScore] is the prompt's smart-select score: the Duplicate
 *   Finder keeps the highest-scored folder's copy. Download / WhatsApp /
 *   Telegram / Cache / "Copy" / "(1)" folders score low on purpose.
 * - [formatPermissions] renders the real st_mode bits; it never invents
 *   a permission string for a file whose mode could not be read.
 */
object FileIndexMath {

    /** Max bytes of a text file read into [com.shabab.rubidium.data.model.FileNode.textContent]. */
    const val MAX_TEXT_BYTES = 2L * 1024L * 1024L

    /** Text content is cached in the index snapshot only when it fits this. */
    const val MAX_CACHED_TEXT_BYTES = 64L * 1024L

    /** Trash retention (prompt design): 30 days, then purged. */
    const val TRASH_RETENTION_DAYS = 30

    /** Undo window for low-risk junk cleaning (prompt design): 10 s. */
    const val LOW_RISK_UNDO_SECONDS = 10L

    private val IMAGE_EXTS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "dng", "tif", "tiff"
    )
    private val VIDEO_EXTS = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts", "wmv", "flv"
    )
    private val AUDIO_EXTS = setOf(
        "mp3", "wav", "flac", "ogg", "m4a", "aac", "opus", "amr", "mid", "midi", "wma", "aiff"
    )
    private val DOCUMENT_EXTS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp",
        "rtf", "epub", "csv", "txt", "md", "json", "xml", "log", "yaml", "yml"
    )
    private val ARCHIVE_EXTS = setOf(
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "iso"
    )

    /** Extensions the text viewer can open (prompt W8.2 §8). */
    val TEXT_EXTENSIONS = setOf(
        "txt", "md", "json", "xml", "log", "csv", "kt", "java", "html", "yaml", "yml"
    )

    /** Extensions the clean scanner treats as temp/log junk (W8.4). */
    val TEMP_EXTENSIONS = setOf("tmp", "temp", "log", "bak", "old", "crash", "dmp")

    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return ""
        return name.substring(dot + 1).lowercase()
    }

    /** File type from extension only — never from the name. */
    fun classifyByExtension(name: String): FileType {
        val ext = extensionOf(name)
        return when {
            ext in IMAGE_EXTS -> FileType.IMAGE
            ext in VIDEO_EXTS -> FileType.VIDEO
            ext in AUDIO_EXTS -> FileType.AUDIO
            ext == "apk" -> FileType.APK
            ext in ARCHIVE_EXTS -> FileType.ARCHIVE
            ext in DOCUMENT_EXTS -> FileType.DOCUMENT
            else -> FileType.OTHER
        }
    }

    /** MIME-based classification, for MediaStore rows that carry a MIME type. */
    fun classifyByMime(mimeType: String?, name: String): FileType {
        val mime = mimeType?.lowercase().orEmpty()
        return when {
            mime.startsWith("image/") -> FileType.IMAGE
            mime.startsWith("video/") -> FileType.VIDEO
            mime.startsWith("audio/") -> FileType.AUDIO
            mime == "application/vnd.android.package-archive" -> FileType.APK
            mime == "application/zip" || mime == "application/x-rar-compressed" ||
                mime == "application/x-7z-compressed" || mime == "application/x-tar" ||
                mime == "application/gzip" || mime == "application/x-bzip2" -> FileType.ARCHIVE
            mime == "application/pdf" || mime.startsWith("application/msword") ||
                mime.startsWith("application/vnd.openxmlformats") ||
                mime.startsWith("application/vnd.ms-") || mime == "text/plain" ||
                mime == "text/csv" || mime == "application/epub+zip" -> FileType.DOCUMENT
            else -> classifyByExtension(name)
        }
    }

    fun categoryFor(type: FileType): FileCategory? = when (type) {
        FileType.IMAGE -> FileCategory.IMAGES
        FileType.VIDEO -> FileCategory.VIDEOS
        FileType.AUDIO -> FileCategory.AUDIO
        FileType.DOCUMENT -> FileCategory.DOCUMENTS
        FileType.ARCHIVE -> FileCategory.ARCHIVES
        FileType.APK -> FileCategory.APKS
        else -> null
    }

    fun isTextFile(name: String): Boolean = extensionOf(name) in TEXT_EXTENSIONS

    /**
     * Smart-select folder score (prompt W8.3 §5). Higher = keep this copy.
     * Camera/DCIM +3, Pictures/Documents/Music/Movies +2, anything else +1,
     * Download / WhatsApp / Telegram / Cache / "Copy" / "(1)" −2.
     */
    fun folderScore(dirPath: String): Int {
        val lower = dirPath.lowercase()
        var score = 1
        if ("/dcim/" in lower || lower.endsWith("/dcim") ||
            "/dcim/camera" in lower || lower.endsWith("/dcim/camera")
        ) {
            score += 3
        } else if (
            "/pictures/" in lower || lower.endsWith("/pictures") ||
            "/documents/" in lower || lower.endsWith("/documents") ||
            "/music/" in lower || lower.endsWith("/music") ||
            "/movies/" in lower || lower.endsWith("/movies")
        ) {
            score += 2
        }
        if (
            "/download" in lower || "whatsapp" in lower || "telegram" in lower ||
            "cache" in lower || "copy" in lower || "(1)" in lower
        ) {
            score -= 2
        }
        return score
    }

    /** Directories the index walk never enters (prompt W8.3 §1 / W8.1). */
    fun isSkippedDir(name: String): Boolean =
        name == "Android" || name == "LOST.DIR" || name == ".RubidiumTrash" ||
            name == ".thumbnails" || name.startsWith(".")

    /** Natural sort: "file2" < "file10" — pure, unit-tested. */
    fun naturalCompare(a: String, b: String): Int {
        val aChunks = splitNatural(a)
        val bChunks = splitNatural(b)
        val len = minOf(aChunks.size, bChunks.size)
        for (i in 0 until len) {
            val ac = aChunks[i]
            val bc = bChunks[i]
            val cmp = if (ac.first && bc.first) {
                // Both numeric: compare by value (length first, then lexically).
                val av = ac.second.trimStart('0').ifEmpty { "0" }
                val bv = bc.second.trimStart('0').ifEmpty { "0" }
                if (av.length != bv.length) av.length - bv.length else av.compareTo(bv)
            } else {
                ac.second.compareTo(bc.second, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return aChunks.size - bChunks.size
    }

    private fun splitNatural(s: String): List<Pair<Boolean, String>> {
        val out = mutableListOf<Pair<Boolean, String>>()
        var i = 0
        while (i < s.length) {
            val digit = s[i].isDigit()
            var j = i + 1
            while (j < s.length && s[j].isDigit() == digit) j++
            out += digit to s.substring(i, j)
            i = j
        }
        return out
    }

    /**
     * "Keep both" name: "photo.jpg" → "photo (1).jpg", "photo (1).jpg" →
     * "photo (2).jpg". [existingLowercase] is the set of names already in
     * the destination folder, lower-cased.
     */
    fun conflictName(desiredName: String, existingLowercase: Set<String>): String {
        if (desiredName.lowercase() !in existingLowercase) return desiredName
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = "$stem ($counter)$ext"
            if (candidate.lowercase() !in existingLowercase) return candidate
            counter++
        }
    }

    /** st_mode → "drwxr-xr-x". Returns null when the mode is unknown. */
    fun formatPermissions(mode: Int?): String? {
        if (mode == null) return null
        val type = when (mode and 0xF000) {
            0x4000 -> 'd'
            0xA000 -> 'l'
            else -> '-'
        }
        fun bit(mask: Int, c: Char) = if (mode and mask != 0) c else '-'
        return buildString {
            append(type)
            append(bit(0x100, 'r')); append(bit(0x080, 'w')); append(bit(0x040, 'x'))
            append(bit(0x020, 'r')); append(bit(0x010, 'w')); append(bit(0x008, 'x'))
            append(bit(0x004, 'r')); append(bit(0x002, 'w')); append(bit(0x001, 'x'))
        }
    }

    /** Trash dir for one volume: <volumeRoot>/.RubidiumTrash/<yyyyMMdd>/<uuid>_<name>. */
    fun trashPath(volumeRoot: String, name: String, dateYyyyMmDd: String, uuid: String): String =
        "$volumeRoot/.RubidiumTrash/$dateYyyyMmDd/${uuid}_$name"

    fun isTrashExpired(deletedAtMs: Long, nowMs: Long, retentionDays: Int = TRASH_RETENTION_DAYS): Boolean =
        nowMs - deletedAtMs > retentionDays * 86_400_000L
}
