package com.shabab.rubidium.data.model

enum class StorageVolume(
    val id: String,
    val label: String,
    val rootPath: String,
    val capacityBytes: Long,
    val baseSystemUsedBytes: Long
) {
    INTERNAL(
        id = "internal",
        label = "Internal",
        rootPath = "/storage/emulated/0",
        capacityBytes = 256L * 1024L * 1024L * 1024L,
        baseSystemUsedBytes = 124L * 1024L * 1024L * 1024L
    ),
    SD_CARD(
        id = "sd_card",
        label = "SD Card",
        rootPath = "/storage/9C33-6BBD",
        capacityBytes = 128L * 1024L * 1024L * 1024L,
        baseSystemUsedBytes = 18L * 1024L * 1024L * 1024L
    )
}

enum class FileType(val label: String) {
    FOLDER("Folder"),
    IMAGE("Image"),
    VIDEO("Video"),
    AUDIO("Audio"),
    DOCUMENT("Document"),
    ARCHIVE("Archive"),
    APK("APK"),
    OTHER("File")
}

enum class FileCategory(val label: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    ARCHIVES("Archives"),
    APKS("APKs")
}

enum class StorageBreakdownCategory(val label: String) {
    IMAGES("Images"),
    VIDEO("Video"),
    AUDIO("Audio"),
    DOCS("Docs"),
    APPS("Apps"),
    OTHER("Other")
}

data class FileNode(
    val id: String,
    val volume: StorageVolume,
    val parentId: String?,
    val name: String,
    val path: String,
    val type: FileType,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val permissions: String,
    val mimeType: String,
    val isTextReadable: Boolean = false,
    val textContent: String? = null,
    val thumbnailSeed: Int = 0,
    val duplicateGroupId: String? = null,
    val folderQualityRank: Int = 0,
    /** W8.2 — owner uid from Os.stat st_uid; null when the stat failed. */
    val ownerUid: Int? = null
)

enum class BrowserSortField(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size"),
    TYPE("Type")
}

enum class SortDirection(val label: String) {
    ASC("Asc"),
    DESC("Desc")
}

enum class ClipboardOp(val label: String) {
    CUT("Move"),
    COPY("Copy")
}

data class FileClipboard(
    val operation: ClipboardOp,
    val items: List<FileNode>,
    val sourceFolderId: String
)

enum class ConflictResolution(val label: String) {
    REPLACE("Replace"),
    KEEP_BOTH("Keep both"),
    SKIP("Skip")
}

enum class BrowserFilterMode(val label: String) {
    DIRECTORY("Directory"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    ARCHIVES("Archives"),
    APKS("APKs"),
    DOWNLOADS("Downloads"),
    LARGE_FILES("Large files"),
    RECENT("Recent")
}

enum class DuplicateFilter(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    DOCS("Docs")
}

/**
 * W8.1 — what the Files home plate needs from the real index, in bytes
 * (never in the fake's invented base values). Totals come from
 * StorageStatsManager (W2.3 pattern); [limited] is true when the index
 * was built MediaStore-scoped because all-files access is not granted.
 */
data class FileIndexMeta(
    val totalBytes: Long,
    val freeBytes: Long,
    val sdPresent: Boolean,
    val sdTotalBytes: Long,
    val sdFreeBytes: Long,
    val limited: Boolean,
    val duplicateGroups: Int,
    val duplicateWastedBytes: Long,
    val lastIndexedAtMs: Long
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val sdUsedBytes: Long get() = (sdTotalBytes - sdFreeBytes).coerceAtLeast(0L)
}

/** W8.2 — byte-level progress of one running file operation. */
data class OperationProgress(
    val currentFileName: String,
    val bytesDone: Long,
    val bytesTotal: Long
)

/** W8.2 — one trashed item (UI-neutral view of a Room trash row). */
data class TrashedItem(
    val id: String,
    val originalPath: String,
    val trashPath: String,
    val name: String,
    val sizeBytes: Long,
    val isDir: Boolean,
    val deletedAtMs: Long
)

/** W8.2 — trash summary for the Files home "Recently deleted" row. */
data class TrashSummary(
    val count: Int,
    val sizeBytes: Long
)

enum class SmartSelectRule(val label: String) {
    KEEP_OLDEST("Keep oldest"),
    KEEP_NEWEST("Keep newest"),
    KEEP_BEST_FOLDER("Keep best folder")
}

data class DuplicateGroup(
    val groupId: String,
    val title: String,
    val category: DuplicateFilter,
    val singleFileSizeBytes: Long,
    val files: List<FileNode>
) {
    val wastedBytes: Long
        get() = singleFileSizeBytes * (files.size - 1).coerceAtLeast(0)
}

/**
 * W8.3 — the last duplicate scan's result, persisted in DataStore so the
 * Files home "Duplicates" row (and the Clean "Duplicates" category in
 * W8.4) can show it without re-scanning. [groups] is the number of
 * duplicate groups; [wastedBytes] is the reclaimable total; [scannedAtMs]
 * is the wall-clock time the scan finished.
 */
data class DuplicateSummary(
    val groups: Int,
    val wastedBytes: Long,
    val scannedAtMs: Long
)
