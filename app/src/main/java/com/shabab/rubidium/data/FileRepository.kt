package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.FileClipboard
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.StorageVolume
import kotlinx.coroutines.flow.Flow

interface FileRepository {
    fun observeNodes(): Flow<ResourceState<List<FileNode>>>
    fun observeClipboard(): Flow<FileClipboard?>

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
