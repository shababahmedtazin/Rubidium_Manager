package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.FileClipboard
import com.shabab.rubidium.data.model.FileIndexMeta
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.OperationProgress
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.data.model.TrashSummary
import com.shabab.rubidium.data.model.TrashedItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface FileRepository {
    fun observeNodes(): Flow<ResourceState<List<FileNode>>>
    fun observeClipboard(): Flow<FileClipboard?>

    /**
     * W8.1 — storage totals + index state for the Files home plate.
     * Default: no totals (the Fake overrides with its demo totals).
     * Null means "not known yet" — the UI falls back to node-derived sums.
     */
    fun observeIndexMeta(): Flow<FileIndexMeta?> = emptyFlow()

    /** W8.2 — byte-level progress of the running copy/move/compress. */
    fun observeOperationProgress(): Flow<OperationProgress?> = emptyFlow()

    /** W8.2 — trash summary (count + total size) for the "Recently deleted" row. */
    fun observeTrashSummary(): Flow<TrashSummary?> = emptyFlow()

    /** W8.2 — all trashed items, newest first. */
    suspend fun listTrash(): List<TrashedItem> = emptyList()

    /** W8.2 — restore trashed items to their original paths. Returns restored paths. */
    suspend fun restoreTrash(ids: List<String>): List<String> = emptyList()

    /** W8.2 — permanently delete trashed items. Returns how many were deleted. */
    suspend fun deleteTrashForever(ids: List<String>): Int = 0

    /** W8.2 — permanently delete everything in trash. Returns how many were deleted. */
    suspend fun emptyTrash(): Int = 0

    /**
     * W8.1 — read a text file (first [com.shabab.rubidium.data.real.files.FileIndexMath.MAX_TEXT_BYTES])
     * on demand, for the text viewer. Default: not available.
     */
    suspend fun readTextContent(path: String): String? = null

    /**
     * W8.3 — stamp the duplicate scan's groups onto the index nodes
     * ([path] → [group hash]). The UI derives its duplicate groups from
     * [FileNode.duplicateGroupId]; the real repo re-derives the Files home
     * counts from the stamped nodes. Default: no-op (the Fake seeds its
     * groups directly).
     */
    suspend fun applyDuplicateGroups(groups: Map<String, String>) {}

    suspend fun createFolder(parentId: String, name: String): Result<FileNode>
    suspend fun renameNode(nodeId: String, newName: String): Result<Unit>
    suspend fun compressNodes(
        nodeIds: List<String>,
        targetFolderId: String,
        archiveName: String
    ): Result<FileNode>

    suspend fun deleteNodesToTrash(nodeIds: List<String>): Result<String>
    suspend fun undoDelete(undoToken: String): Result<Unit>

    fun setClipboard(operation: ClipboardOp, items: List<FileNode>, sourceFolderId: String)
    fun clearClipboard()

    fun findConflictingNames(targetFolderId: String, items: List<FileNode>): List<FileNode>

    suspend fun pasteSingleItem(
        item: FileNode,
        targetFolderId: String,
        targetVolume: StorageVolume,
        operation: ClipboardOp,
        resolution: ConflictResolution?
    ): Result<Unit>

    suspend fun simulateError()
    suspend fun recover()
}
