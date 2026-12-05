package com.shabab.rubidium.data.model

enum class ScreenshotFilter(val label: String) {
    ALL("All"),
    DUPLICATES("Duplicates"),
    SIMILAR("Similar"),
    OLD("Old"),
    JUNK("Junk")
}

enum class ScreenshotAlbum(val label: String) {
    CHAT("Chat"),
    SOCIAL("Social"),
    GAMES("Games"),
    BANKING("Banking"),
    OTHER("Other")
}

data class ScreenshotItem(
    val id: String,
    val title: String,
    val album: ScreenshotAlbum,
    val sizeBytes: Long,
    val capturedMillis: Long,
    val widthPx: Int,
    val heightPx: Int,
    val aspectRatio: Float,
    val duplicateGroupId: String? = null,
    val similarGroupId: String? = null,
    val isOld: Boolean = false,
    val isJunk: Boolean = false,
    val qualityScore: Int = 85,
    val visualSeed: Int = 1,
    val hasNotificationBanner: Boolean = false
)

data class ScreenshotUndoToken(
    val id: String,
    val removedItems: List<ScreenshotItem>
)

data class AlbumSummary(
    val album: ScreenshotAlbum,
    val count: Int,
    val totalBytes: Long
)
