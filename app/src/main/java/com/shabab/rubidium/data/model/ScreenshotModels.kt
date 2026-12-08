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
    val hasNotificationBanner: Boolean = false,
    /**
     * W8.5 — the MediaStore content URI string (`content://media/...`).
     * The real repository sets this (and uses it as the id); the Fake
     * leaves it blank, which is how the UI knows to show seed art.
     */
    val contentUri: String = ""
)

/**
 * W8.5 — the kind of system confirmation a screenshot operation needs
 * when the app lacks all-files access.
 */
enum class ScreenshotSystemRequestKind {
    /** Trash the given ids (`MediaStore.createTrashRequest`, isTrashed=true). */
    TRASH,
    /** Untrash the given ids (`createTrashRequest`, isTrashed=false). */
    UNTRASH,
    /** Write (move to album) the given ids (`MediaStore.createWriteRequest`). */
    WRITE,
    /** Write for a bulk organize (per-item target albums live in the repo). */
    ORGANIZE_WRITE,
    /** Write for undoing a bulk organize (restore the previous paths). */
    ORGANIZE_UNDO
}

/**
 * W8.5 — thrown (as a [Result] failure) by the real screenshot
 * repository when an operation needs the system's confirmation dialog
 * (no all-files access). The ViewModel turns it into a
 * `RequestSystemConfirmation` event; the screen launches the
 * IntentSender, and the result comes back via the repository's
 * `confirm*` methods. It is a failure, not a success — the operation
 * has not happened yet.
 */
class ScreenshotSystemRequest(
    val intentSender: android.content.IntentSender,
    val ids: Set<String>,
    val album: ScreenshotAlbum? = null,
    val kind: ScreenshotSystemRequestKind
) : Exception("System confirmation needed")

data class ScreenshotUndoToken(
    val id: String,
    val removedItems: List<ScreenshotItem>
)

data class AlbumSummary(
    val album: ScreenshotAlbum,
    val count: Int,
    val totalBytes: Long
)
