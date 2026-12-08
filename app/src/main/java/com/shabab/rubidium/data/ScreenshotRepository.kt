package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.data.model.ScreenshotUndoToken
import kotlinx.coroutines.flow.Flow

interface ScreenshotRepository {
    fun observeScreenshots(): Flow<ResourceState<List<ScreenshotItem>>>
    suspend fun deleteScreenshots(ids: Set<String>): Result<ScreenshotUndoToken>
    suspend fun undoDelete(token: ScreenshotUndoToken): Result<Unit>
    suspend fun moveToAlbum(ids: Set<String>, album: ScreenshotAlbum): Result<Int>
    suspend fun autoOrganizeAll(): Result<Map<ScreenshotAlbum, Int>>
    suspend fun restoreSamples()
    suspend fun refresh(simulateError: Boolean = false)

    /**
     * W8.5 — called after the user confirms a TRASH system request.
     * Verifies which ids are actually trashed and returns the undo token
     * for them. The default fails (repositories without a system-request
     * path, like the Fake, never produce one).
     */
    suspend fun confirmTrashRequest(ids: Set<String>): Result<ScreenshotUndoToken> =
        Result.failure(IllegalStateException("No system trash request is pending"))

    /**
     * W8.5 — called after the user confirms an UNTRASH system request.
     * Verifies the ids are no longer trashed and re-reads the vault. The
     * default fails (repositories without a system-request path, like the
     * Fake, never produce one).
     */
    suspend fun confirmUntrashRequest(ids: Set<String>): Result<Unit> =
        Result.failure(IllegalStateException("No system untrash request is pending"))

    /**
     * W8.5 — called after the user confirms a WRITE (move-to-album)
     * system request. Performs the move now that it is permitted.
     */
    suspend fun confirmMoveToAlbum(ids: Set<String>, album: ScreenshotAlbum): Result<Int> =
        Result.failure(IllegalStateException("No system write request is pending"))

    /**
     * W8.5 — called after the user confirms an ORGANIZE_WRITE system
     * request. Applies the pending organize plan recorded by
     * [autoOrganizeAll].
     */
    suspend fun confirmOrganize(): Result<Map<ScreenshotAlbum, Int>> =
        Result.failure(IllegalStateException("No system organize request is pending"))

    /**
     * W8.5 — called after the user confirms an ORGANIZE_UNDO system
     * request. Restores the previous RELATIVE_PATH values of the last
     * organize (from the Room move log). The default fails.
     */
    suspend fun confirmOrganizeUndo(): Result<Unit> =
        Result.failure(IllegalStateException("No system organize-undo request is pending"))

    /**
     * W8.5 — restores the previous RELATIVE_PATH values of the last
     * organize (from the Room move log). The default fails.
     */
    suspend fun undoLastOrganize(): Result<Unit> =
        Result.failure(IllegalStateException("Nothing to undo for the last organize"))
}
