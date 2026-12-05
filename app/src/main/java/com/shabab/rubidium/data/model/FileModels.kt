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
    val folderQualityRank: Int = 0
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
