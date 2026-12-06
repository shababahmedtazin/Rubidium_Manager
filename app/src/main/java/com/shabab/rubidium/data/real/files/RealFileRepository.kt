package com.shabab.rubidium.data.real.files

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.system.Os
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.FileClipboard
import com.shabab.rubidium.data.model.FileIndexMeta
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.OperationProgress
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.data.model.TrashSummary
import com.shabab.rubidium.data.model.TrashedItem
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * W8.1 / W8.2 — the real file index.
 *
 * One flat list of [FileNode] (the tree is derived from parentId), built
 * by [FileIndexScanner] and kept live by a MediaStore [ContentObserver]
 * (debounced 2 s) so changes made by other apps re-index too. Cold start
 * shows the cached snapshot from [FileIndexCache] instantly and refreshes
 * in the background (stale-while-revalidate).
 *
 * Honesty rules enforced here:
 * - Totals come from [StorageTotalsReader] (StorageStatsManager / StatFs),
 *   never from summing the walk — the walk skips /Android, dot-dirs and
 *   unreadable dirs, so its sum is always a lower bound.
 * - Without all-files access the index is MediaStore-scoped and the meta
 *   says so ([FileIndexMeta.limited]); the UI shows the Limited banner.
 * - Trash is a rename on the same volume, so it frees nothing until purge.
 * - Copy/move verify by size always and by SHA-256 under 64 MB; the
 *   source is never deleted before the copy verifies.
 */
class RealFileRepository(
    context: Context,
    private val database: RubidiumDatabase,
    private val permissionManager: PermissionManager,
    private val totalsReader: StorageTotalsReader = StorageTotalsReader(context),
    private val scanner: FileIndexScanner = FileIndexScanner(context),
    private val trashRepository: TrashRepository = TrashRepository(context, database),
    private val clipboardStore: FileClipboardStore = FileClipboardStore(context),
    private val indexCache: FileIndexCache = FileIndexCache(context)
) : FileRepository {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val nodesState = MutableStateFlow<ResourceState<List<FileNode>>>(ResourceState.Loading)
    private val metaState = MutableStateFlow<FileIndexMeta?>(null)
    private val clipboardState = MutableStateFlow<FileClipboard?>(null)
    private val progressState = MutableStateFlow<OperationProgress?>(null)
    private val trashSummaryState = MutableStateFlow<TrashSummary?>(null)

    private val engine = FileOperationEngine { progressState.value = it }

    /** Guards currentNodes / cache writes. Rebuilds scan outside this lock. */
    private val stateMutex = Mutex()

    /** Serialises rebuilds (init, observer, undo, retry). */
    private val rebuildMutex = Mutex()

    private var currentNodes: List<FileNode> = emptyList()
    private var clipboardRestored = false
    private var dupGroupCount = 0
    private var dupWastedBytes = 0L
    private val trashTokens = mutableMapOf<String, List<String>>()
    private var rebuildDebounceJob: Job? = null

    private val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleRebuild()
        }
    }

    init {
        appContext.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"),
            true,
            contentObserver
        )
        scope.launch {
            val cached = indexCache.load()
            if (!cached.isNullOrEmpty()) {
                stateMutex.withLock {
                    currentNodes = cached
                    nodesState.value = ResourceState.Success(cached)
                }
            }
            rebuild()
        }
    }

    private fun scheduleRebuild() {
        rebuildDebounceJob?.cancel()
        rebuildDebounceJob = scope.launch {
            delay(2_000)
            rebuild()
        }
    }

    /** Full re-index: totals + walk (or MediaStore fallback when limited). */
    suspend fun rebuild() {
        rebuildMutex.withLock {
            val allFiles = permissionManager.isSpecialAccessGranted(AppPermissionKind.ALL_FILES)
            val totals = totalsReader.readTotals()
            val outcome = scanner.scan(allFiles, totals.sdRootPath)
            stateMutex.withLock {
                currentNodes = outcome.nodes
                nodesState.value = ResourceState.Success(outcome.nodes)
                metaState.value = FileIndexMeta(
                    totalBytes = totals.totalBytes,
                    freeBytes = totals.freeBytes,
                    sdPresent = totals.sdPresent,
                    sdTotalBytes = totals.sdTotalBytes,
                    sdFreeBytes = totals.sdFreeBytes,
                    limited = outcome.limited,
                    duplicateGroups = dupGroupCount,
                    duplicateWastedBytes = dupWastedBytes,
                    lastIndexedAtMs = System.currentTimeMillis()
                )
                indexCache.save(outcome.nodes)
            }
            if (!clipboardRestored) {
                clipboardRestored = true
                clipboardState.value = clipboardStore.restore(outcome.nodes)
            }
            refreshTrashSummary()
        }
    }

    /** W8.2 — re-reads the trash table into the summary flow. */
    private suspend fun refreshTrashSummary() {
        val items = trashRepository.listTrash()
        trashSummaryState.value = TrashSummary(
            count = items.size,
            sizeBytes = items.sumOf { it.sizeBytes }
        )
    }

    /**
     * W8.3 — stamps duplicateGroupId onto the nodes of each group
     * (path → group id) and re-emits nodes + meta with the counts.
     * The UI derives its duplicate groups from [FileNode.duplicateGroupId].
     */
    override suspend fun applyDuplicateGroups(groups: Map<String, String>) {
        stateMutex.withLock {
            var groupsCount = 0
            var wasted = 0L
            val byGroup = groups.entries.groupBy({ it.value }, { it.key })
            val byPath = currentNodes.associateBy { it.path }
            for ((_, paths) in byGroup) {
                if (paths.size < 2) continue
                groupsCount++
                val sizes = paths.mapNotNull { byPath[it]?.sizeBytes }
                if (sizes.isNotEmpty()) wasted += sizes.max() * (sizes.size - 1)
            }
            dupGroupCount = groupsCount
            dupWastedBytes = wasted
            currentNodes = currentNodes.map { node ->
                val groupId = groups[node.path]
                if (groupId != null && node.duplicateGroupId != groupId) {
                    node.copy(duplicateGroupId = groupId)
                } else {
                    node
                }
            }
            nodesState.value = ResourceState.Success(currentNodes)
            metaState.value = metaState.value?.copy(
                duplicateGroups = dupGroupCount,
                duplicateWastedBytes = dupWastedBytes
            )
            indexCache.save(currentNodes)
        }
    }

    override fun observeNodes(): Flow<ResourceState<List<FileNode>>> = nodesState

    override fun observeClipboard(): Flow<FileClipboard?> = clipboardState

    override fun observeIndexMeta(): Flow<FileIndexMeta?> = metaState

    override fun observeOperationProgress(): Flow<OperationProgress?> = progressState

    override fun observeTrashSummary(): Flow<TrashSummary?> = trashSummaryState

    override suspend fun listTrash(): List<TrashedItem> =
        trashRepository.listTrash().map { item ->
            TrashedItem(
                id = item.id,
                originalPath = item.originalPath,
                trashPath = item.trashPath,
                name = item.name,
                sizeBytes = item.sizeBytes,
                isDir = item.isDir,
                deletedAtMs = item.deletedAtMs
            )
        }

    override suspend fun restoreTrash(ids: List<String>): List<String> {
        val restored = trashRepository.restore(ids)
        refreshTrashSummary()
        rebuild()
        return restored
    }

    override suspend fun deleteTrashForever(ids: List<String>): Int {
        val deleted = trashRepository.deleteForever(ids)
        refreshTrashSummary()
        return deleted
    }

    override suspend fun emptyTrash(): Int {
        val deleted = trashRepository.emptyTrash()
        refreshTrashSummary()
        return deleted
    }

    override suspend fun readTextContent(path: String): String? =
        scanner.readTextContent(path)

    override suspend fun createFolder(parentId: String, name: String): Result<FileNode> {
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains('/') || clean.contains('\u0000')) {
            return Result.failure(IllegalArgumentException("Invalid folder name"))
        }
        val parent = currentNodes.firstOrNull { it.id == parentId }
            ?: return Result.failure(IllegalArgumentException("Parent folder not found"))
        val dir = File(parent.path, clean)
        if (dir.exists()) {
            return Result.failure(IllegalStateException("A folder named \"$clean\" already exists here"))
        }
        return try {
            if (!dir.mkdirs()) {
                return Result.failure(IllegalStateException("Could not create folder"))
            }
            val node = FileNode(
                id = dir.absolutePath,
                volume = parent.volume,
                parentId = parent.id,
                name = clean,
                path = dir.absolutePath,
                type = FileType.FOLDER,
                sizeBytes = 0L,
                modifiedMillis = System.currentTimeMillis(),
                permissions = FileIndexMath.formatPermissions(
                    runCatching { Os.stat(dir.absolutePath).st_mode }.getOrNull()
                ) ?: "drwxr-xr-x",
                mimeType = "inode/directory",
                isTextReadable = false,
                textContent = null,
                thumbnailSeed = dir.absolutePath.hashCode(),
                duplicateGroupId = null,
                folderQualityRank = 0
            )
            stateMutex.withLock {
                currentNodes = currentNodes + node
                nodesState.value = ResourceState.Success(currentNodes)
                indexCache.save(currentNodes)
            }
            Result.success(node)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun renameNode(nodeId: String, newName: String): Result<Unit> {
        val clean = newName.trim()
        if (clean.isEmpty() || clean.contains('/') || clean.contains('\u0000')) {
            return Result.failure(IllegalArgumentException("Invalid name"))
        }
        val node = currentNodes.firstOrNull { it.id == nodeId }
            ?: return Result.failure(IllegalArgumentException("Item not found"))
        val source = File(node.path)
        if (!source.exists()) {
            return Result.failure(IllegalStateException("Item no longer exists"))
        }
        val dest = File(source.parentFile, clean)
        if (dest.exists()) {
            return Result.failure(IllegalStateException("A file named \"$clean\" already exists here"))
        }
        val moved = engine.move(source, dest)
        if (moved.isFailure) return Result.failure(moved.exceptionOrNull()!!)
        stateMutex.withLock {
            val oldPrefix = node.path
            val newPrefix = dest.absolutePath
            currentNodes = currentNodes.map { n ->
                when {
                    n.id == nodeId -> n.copy(
                        id = newPrefix,
                        name = clean,
                        path = newPrefix,
                        modifiedMillis = System.currentTimeMillis()
                    )
                    n.path.startsWith("$oldPrefix/") -> n.copy(
                        id = n.path.replaceFirst(oldPrefix, newPrefix),
                        path = n.path.replaceFirst(oldPrefix, newPrefix),
                        // Direct children point at the renamed node's id
                        // (which may be a hardcoded id like "dir_dl",
                        // not its path); deeper descendants point at paths.
                        parentId = when {
                            n.parentId == nodeId -> newPrefix
                            n.parentId?.startsWith("$oldPrefix/") == true ->
                                n.parentId.replaceFirst(oldPrefix, newPrefix)
                            else -> n.parentId
                        }
                    )
                    else -> n
                }
            }
            nodesState.value = ResourceState.Success(currentNodes)
            indexCache.save(currentNodes)
        }
        return Result.success(Unit)
    }

    override suspend fun compressNodes(
        nodeIds: List<String>,
        targetFolderId: String,
        archiveName: String
    ): Result<FileNode> {
        val target = currentNodes.firstOrNull { it.id == targetFolderId }
            ?: return Result.failure(IllegalArgumentException("Destination folder not found"))
        val sources = nodeIds.mapNotNull { id -> currentNodes.firstOrNull { it.id == id } }
            .map { File(it.path) }
            .filter { it.exists() }
        if (sources.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nothing to compress"))
        }
        val baseName = archiveName.trim().ifEmpty { "${sources.first().name}.zip" }
        val zipName = if (baseName.endsWith(".zip", ignoreCase = true)) baseName else "$baseName.zip"
        val existing = File(target.path).list()?.map { it.lowercase() }.orEmpty().toSet()
        val uniqueName = FileIndexMath.conflictName(zipName, existing)
        val destZip = File(target.path, uniqueName)
        val needed = sources.sumOf { engine.sizeOfTree(it) }
        if (!engine.freeSpaceOk(File(target.path), needed)) {
            return Result.failure(IllegalStateException("Not enough free space to create the archive"))
        }
        val result = engine.compressToZip(sources, destZip)
        if (result.isFailure) return Result.failure(result.exceptionOrNull()!!)
        val node = FileNode(
            id = destZip.absolutePath,
            volume = target.volume,
            parentId = target.id,
            name = uniqueName,
            path = destZip.absolutePath,
            type = FileType.ARCHIVE,
            sizeBytes = destZip.length(),
            modifiedMillis = System.currentTimeMillis(),
            permissions = FileIndexMath.formatPermissions(
                runCatching { Os.stat(destZip.absolutePath).st_mode }.getOrNull()
            ) ?: "-rw-r--r--",
            mimeType = "application/zip",
            isTextReadable = false,
            textContent = null,
            thumbnailSeed = destZip.absolutePath.hashCode(),
            duplicateGroupId = null,
            folderQualityRank = 0
        )
        stateMutex.withLock {
            currentNodes = currentNodes + node
            nodesState.value = ResourceState.Success(currentNodes)
            indexCache.save(currentNodes)
        }
        return Result.success(node)
    }

    override suspend fun deleteNodesToTrash(nodeIds: List<String>): Result<String> {
        val selected = nodeIds.mapNotNull { id -> currentNodes.firstOrNull { it.id == id } }
        if (selected.isEmpty()) return Result.failure(IllegalArgumentException("Nothing selected"))
        // Top-level only: a selected folder's children move with it.
        val selectedIds = selected.map { it.id }.toSet()
        val topLevel = selected.filter { node ->
            var parentId = node.parentId
            var covered = false
            while (parentId != null) {
                if (parentId in selectedIds) {
                    covered = true
                    break
                }
                parentId = currentNodes.firstOrNull { it.id == parentId }?.parentId
            }
            !covered
        }
        val moved = trashRepository.moveToTrash(topLevel.map { it.path })
        if (moved.moved.isEmpty()) {
            return Result.failure(IllegalStateException("Could not move items to trash"))
        }
        val token = UUID.randomUUID().toString()
        trashTokens[token] = moved.moved.map { it.id }
        val movedPaths = moved.moved.map { it.originalPath }.toSet()
        stateMutex.withLock {
            currentNodes = currentNodes.filter { node ->
                movedPaths.none { movedPath ->
                    node.path == movedPath || node.path.startsWith("$movedPath/")
                }
            }
            nodesState.value = ResourceState.Success(currentNodes)
            indexCache.save(currentNodes)
        }
        refreshTrashSummary()
        return Result.success(token)
    }

    override suspend fun undoDelete(undoToken: String): Result<Unit> {
        val ids = trashTokens.remove(undoToken)
            ?: return Result.failure(IllegalArgumentException("Undo expired"))
        trashRepository.restore(ids)
        rebuild()
        return Result.success(Unit)
    }

    override fun setClipboard(operation: ClipboardOp, items: List<FileNode>, sourceFolderId: String) {
        val clipboard = FileClipboard(operation, items, sourceFolderId)
        clipboardState.value = clipboard
        scope.launch { clipboardStore.save(clipboard) }
    }

    override fun clearClipboard() {
        clipboardState.value = null
        scope.launch { clipboardStore.clear() }
    }

    override fun findConflictingNames(targetFolderId: String, items: List<FileNode>): List<FileNode> {
        val target = currentNodes.firstOrNull { it.id == targetFolderId } ?: return emptyList()
        val existing = File(target.path).list()?.map { it.lowercase() }.orEmpty().toSet()
        return items.filter { it.name.lowercase() in existing }
    }

    override suspend fun pasteSingleItem(
        item: FileNode,
        targetFolderId: String,
        targetVolume: StorageVolume,
        operation: ClipboardOp,
        resolution: ConflictResolution?
    ): Result<Unit> {
        val source = File(item.path)
        if (!source.exists()) {
            return Result.failure(IllegalStateException("Source no longer exists: ${item.name}"))
        }
        val target = currentNodes.firstOrNull { it.id == targetFolderId }
            ?: return Result.failure(IllegalArgumentException("Destination folder not found"))
        val destDir = File(target.path)
        if (!destDir.isDirectory) {
            return Result.failure(IllegalArgumentException("Destination is not a folder"))
        }
        var dest = File(destDir, item.name)
        if (dest.exists()) {
            when (resolution) {
                ConflictResolution.SKIP -> return Result.success(Unit)
                ConflictResolution.REPLACE -> {
                    // Replace moves the existing item to trash (recoverable),
                    // it does not permanently delete it. If that move fails,
                    // abort instead of overwriting the existing file.
                    val moved = trashRepository.moveToTrash(listOf(dest.absolutePath))
                    if (moved.moved.isEmpty()) {
                        return Result.failure(
                            IllegalStateException("Could not move the existing ${item.name} to trash")
                        )
                    }
                }
                ConflictResolution.KEEP_BOTH, null -> {
                    val existing = destDir.list()?.map { it.lowercase() }.orEmpty().toSet()
                    dest = File(destDir, FileIndexMath.conflictName(item.name, existing))
                }
            }
        }
        val needed = engine.sizeOfTree(source)
        val sameVolume = engine.sameVolume(source, destDir)
        if ((operation == ClipboardOp.COPY || !sameVolume) &&
            !engine.freeSpaceOk(destDir, needed)
        ) {
            return Result.failure(
                IllegalStateException("Not enough free space to paste ${item.name}")
            )
        }
        val result = when (operation) {
            ClipboardOp.COPY -> if (source.isDirectory) engine.copyDir(source, dest) else engine.copyFile(source, dest)
            ClipboardOp.CUT -> engine.move(source, dest)
        }
        if (result.isFailure) return Result.failure(result.exceptionOrNull()!!)
        // Re-index just the pasted subtree and merge it into the list.
        val pastedNodes = scanner.scanSubtree(dest, target.id, target.volume)
        stateMutex.withLock {
            val destPath = dest.absolutePath
            val sourcePath = source.absolutePath
            currentNodes = currentNodes.filter { node ->
                val underDest = node.path == destPath || node.path.startsWith("$destPath/")
                val underSource = operation == ClipboardOp.CUT &&
                    (node.path == sourcePath || node.path.startsWith("$sourcePath/"))
                !underDest && !underSource
            } + pastedNodes
            nodesState.value = ResourceState.Success(currentNodes)
            indexCache.save(currentNodes)
        }
        return Result.success(Unit)
    }

    override suspend fun simulateError() {
        nodesState.value = ResourceState.Error("Simulated load failure")
    }

    override suspend fun recover() {
        rebuild()
    }
}
