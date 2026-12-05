package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.FileClipboard
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.StorageVolume
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class FakeFileRepository : FileRepository {
    private val mutex = Mutex()
    private val nodesState = MutableStateFlow<ResourceState<List<FileNode>>>(ResourceState.Success(buildInitialTree()))
    private val clipboardState = MutableStateFlow<FileClipboard?>(null)
    private val undoTrash = mutableMapOf<String, List<FileNode>>()

    override fun observeNodes(): Flow<ResourceState<List<FileNode>>> = nodesState.asStateFlow()

    override fun observeClipboard(): Flow<FileClipboard?> = clipboardState.asStateFlow()

    private fun currentList(): List<FileNode> =
        (nodesState.value as? ResourceState.Success)?.data ?: emptyList()

    override suspend fun createFolder(parentId: String, name: String): Result<FileNode> = mutex.withLock {
        val list = currentList()
        val parent = list.firstOrNull { it.id == parentId }
            ?: return Result.failure(IllegalArgumentException("Parent folder missing"))
        val cleanName = name.trim().ifEmpty { "New Folder" }
        if (list.any { it.parentId == parentId && it.name.equals(cleanName, ignoreCase = true) }) {
            return Result.failure(IllegalStateException("An item named \"$cleanName\" already exists"))
        }
        val newNode = FileNode(
            id = "dir_${UUID.randomUUID().toString().take(8)}",
            volume = parent.volume,
            parentId = parentId,
            name = cleanName,
            path = "${parent.path}/$cleanName",
            type = FileType.FOLDER,
            sizeBytes = 0L,
            modifiedMillis = System.currentTimeMillis(),
            permissions = "drwxr-xr-x",
            mimeType = "inode/directory",
            folderQualityRank = parent.folderQualityRank
        )
        nodesState.value = ResourceState.Success(list + newNode)
        Result.success(newNode)
    }

    override suspend fun renameNode(nodeId: String, newName: String): Result<Unit> = mutex.withLock {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Name cannot be empty"))
        }
        val list = currentList()
        val target = list.firstOrNull { it.id == nodeId }
            ?: return Result.failure(IllegalArgumentException("Item not found"))
        if (list.any { it.id != nodeId && it.parentId == target.parentId && it.name.equals(cleanName, ignoreCase = true) }) {
            return Result.failure(IllegalStateException("An item named \"$cleanName\" already exists"))
        }
        val oldPath = target.path
        val parentPath = oldPath.substringBeforeLast("/", target.volume.rootPath)
        val newPath = "$parentPath/$cleanName"
        val now = System.currentTimeMillis()
        val updated = list.map { node ->
            when {
                node.id == nodeId -> node.copy(name = cleanName, path = newPath, modifiedMillis = now)
                node.path.startsWith("$oldPath/") -> node.copy(
                    path = newPath + node.path.removePrefix(oldPath)
                )
                else -> node
            }
        }
        nodesState.value = ResourceState.Success(updated)
        Result.success(Unit)
    }

    override suspend fun compressNodes(
        nodeIds: List<String>,
        targetFolderId: String,
        archiveName: String
    ): Result<FileNode> = mutex.withLock {
        val list = currentList()
        val parent = list.firstOrNull { it.id == targetFolderId }
            ?: return Result.failure(IllegalArgumentException("Target folder missing"))
        val selected = list.filter { it.id in nodeIds }
        if (selected.isEmpty()) {
            return Result.failure(IllegalArgumentException("No items selected"))
        }
        val totalSize = selected.sumOf { node ->
            if (node.type == FileType.FOLDER) {
                list.filter { it.path.startsWith("${node.path}/") && it.type != FileType.FOLDER }
                    .sumOf { it.sizeBytes }
            } else {
                node.sizeBytes
            }
        }.coerceAtLeast(128L * 1024L)
        val base = archiveName.trim().ifEmpty { "archive_${System.currentTimeMillis() % 10000}" }
        val finalName = uniqueNameInFolder(
            list = list,
            folderId = targetFolderId,
            desiredName = if (base.endsWith(".zip", ignoreCase = true)) base else "$base.zip"
        )
        val zipNode = FileNode(
            id = "zip_${UUID.randomUUID().toString().take(8)}",
            volume = parent.volume,
            parentId = targetFolderId,
            name = finalName,
            path = "${parent.path}/$finalName",
            type = FileType.ARCHIVE,
            sizeBytes = (totalSize * 0.62f).toLong().coerceAtLeast(32L * 1024L),
            modifiedMillis = System.currentTimeMillis(),
            permissions = "-rw-r--r--",
            mimeType = "application/zip",
            folderQualityRank = parent.folderQualityRank
        )
        nodesState.value = ResourceState.Success(list + zipNode)
        Result.success(zipNode)
    }

    override suspend fun deleteNodesToTrash(nodeIds: List<String>): Result<String> = mutex.withLock {
        val list = currentList()
        val rootsToDelete = list.filter { it.id in nodeIds }
        if (rootsToDelete.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nothing to delete"))
        }
        val idsToRemove = collectSubtreeIds(list, rootsToDelete.map { it.id })
        val removed = list.filter { it.id in idsToRemove }
        val remaining = list.filterNot { it.id in idsToRemove }
        val token = "trash_${UUID.randomUUID().toString().take(8)}"
        undoTrash[token] = removed
        nodesState.value = ResourceState.Success(remaining)
        Result.success(token)
    }

    override suspend fun undoDelete(undoToken: String): Result<Unit> = mutex.withLock {
        val restored = undoTrash.remove(undoToken)
            ?: return Result.failure(IllegalStateException("Undo window expired"))
        val current = currentList()
        val existingIds = current.map { it.id }.toSet()
        val toAdd = restored.filterNot { it.id in existingIds }
        nodesState.value = ResourceState.Success(current + toAdd)
        Result.success(Unit)
    }

    override fun setClipboard(operation: ClipboardOp, items: List<FileNode>, sourceFolderId: String) {
        if (items.isNotEmpty()) {
            clipboardState.value = FileClipboard(
                operation = operation,
                items = items,
                sourceFolderId = sourceFolderId
            )
        }
    }

    override fun clearClipboard() {
        clipboardState.value = null
    }

    override fun findConflictingNames(targetFolderId: String, items: List<FileNode>): List<FileNode> {
        val list = currentList()
        val existingNames = list.filter { it.parentId == targetFolderId }.map { it.name.lowercase() }.toSet()
        return items.filter { item ->
            item.parentId != targetFolderId && item.name.lowercase() in existingNames
        }
    }

    override suspend fun pasteSingleItem(
        item: FileNode,
        targetFolderId: String,
        targetVolume: StorageVolume,
        operation: ClipboardOp,
        resolution: ConflictResolution?
    ): Result<Unit> = mutex.withLock {
        delay(220L)
        var list = currentList().toMutableList()
        val targetParent = list.firstOrNull { it.id == targetFolderId }
            ?: return Result.failure(IllegalArgumentException("Destination folder not found"))
        val liveSource = list.firstOrNull { it.id == item.id } ?: item

        // Guard against pasting a folder into itself or its descendant
        if (liveSource.type == FileType.FOLDER &&
            (targetParent.id == liveSource.id || targetParent.path.startsWith("${liveSource.path}/"))
        ) {
            return Result.failure(IllegalStateException("Cannot paste folder inside itself"))
        }

        val collision = list.firstOrNull {
            it.parentId == targetFolderId &&
                it.id != liveSource.id &&
                it.name.equals(liveSource.name, ignoreCase = true)
        }

        if (collision != null) {
            when (resolution ?: ConflictResolution.KEEP_BOTH) {
                ConflictResolution.SKIP -> return Result.success(Unit)
                ConflictResolution.REPLACE -> {
                    val removeIds = collectSubtreeIds(list, listOf(collision.id))
                    list.removeAll { it.id in removeIds }
                }
                ConflictResolution.KEEP_BOTH -> Unit
            }
        }

        val finalName = if (collision != null && (resolution == null || resolution == ConflictResolution.KEEP_BOTH)) {
            uniqueNameInFolder(list, targetFolderId, liveSource.name)
        } else {
            liveSource.name
        }

        val now = System.currentTimeMillis()
        if (operation == ClipboardOp.CUT) {
            // 1. Copy source subtree into staged destination records
            val oldPath = liveSource.path
            val newPath = "${targetParent.path}/$finalName"
            val sourceSubtreeIds = collectSubtreeIds(list, listOf(liveSource.id))
            val sourceSubtree = list.filter { it.id in sourceSubtreeIds }
            val stagedCopies = cloneSubtree(
                allNodes = list,
                rootNode = liveSource,
                newParentId = targetFolderId,
                newParentPath = targetParent.path,
                newVolume = targetVolume,
                rootNewName = finalName,
                now = now
            )

            // 2. Verify staged destination copies before deleting source
            val expectedBytes = sourceSubtree.sumOf { it.sizeBytes }
            val actualBytes = stagedCopies.sumOf { it.sizeBytes }
            val stagedIds = stagedCopies.map { it.id }.toSet()
            val stagedRoot = stagedCopies.firstOrNull { it.parentId == targetFolderId }
            val parentLinksValid = stagedCopies.all { copyNode ->
                copyNode.id == stagedRoot?.id || copyNode.parentId in stagedIds
            }
            val destNameConflict = list.any {
                it.id !in sourceSubtreeIds &&
                    it.parentId == targetFolderId &&
                    it.name.equals(finalName, ignoreCase = true)
            }
            if (stagedCopies.size != sourceSubtree.size ||
                actualBytes != expectedBytes ||
                stagedRoot == null ||
                !parentLinksValid ||
                destNameConflict
            ) {
                return Result.failure(IllegalStateException("Move verification failed; source kept intact"))
            }

            // 3. Delete source entries and commit verified moved subtree
            list.removeAll { it.id in sourceSubtreeIds }
            val committedMoved = sourceSubtree.map { node ->
                when {
                    node.id == liveSource.id -> node.copy(
                        volume = targetVolume,
                        parentId = targetFolderId,
                        name = finalName,
                        path = newPath,
                        modifiedMillis = now
                    )
                    node.path.startsWith("$oldPath/") -> node.copy(
                        volume = targetVolume,
                        path = newPath + node.path.removePrefix(oldPath),
                        modifiedMillis = now
                    )
                    else -> node
                }
            }
            list.addAll(committedMoved)
        } else {
            val clonedNodes = cloneSubtree(
                allNodes = list,
                rootNode = liveSource,
                newParentId = targetFolderId,
                newParentPath = targetParent.path,
                newVolume = targetVolume,
                rootNewName = finalName,
                now = now
            )
            list.addAll(clonedNodes)
        }

        nodesState.value = ResourceState.Success(list)
        Result.success(Unit)
    }

    override suspend fun simulateError() {
        nodesState.value = ResourceState.Error("Storage volume I/O timeout while indexing /storage/emulated/0")
    }

    override suspend fun recover() {
        nodesState.value = ResourceState.Loading
        delay(450L)
        nodesState.value = ResourceState.Success(buildInitialTree())
    }

    private fun collectSubtreeIds(list: List<FileNode>, rootIds: List<String>): Set<String> {
        val result = rootIds.toMutableSet()
        var added = true
        while (added) {
            added = false
            for (node in list) {
                if (node.parentId in result && node.id !in result) {
                    result.add(node.id)
                    added = true
                }
            }
        }
        return result
    }

    private fun cloneSubtree(
        allNodes: List<FileNode>,
        rootNode: FileNode,
        newParentId: String,
        newParentPath: String,
        newVolume: StorageVolume,
        rootNewName: String,
        now: Long
    ): List<FileNode> {
        val clones = mutableListOf<FileNode>()
        val rootCloneId = "cp_${UUID.randomUUID().toString().take(8)}"
        val rootPath = "$newParentPath/$rootNewName"
        clones.add(
            rootNode.copy(
                id = rootCloneId,
                volume = newVolume,
                parentId = newParentId,
                name = rootNewName,
                path = rootPath,
                modifiedMillis = now
            )
        )
        if (rootNode.type == FileType.FOLDER) {
            val queue = ArrayDeque<Pair<String, Pair<String, String>>>()
            queue.add(rootNode.id to (rootCloneId to rootPath))
            while (queue.isNotEmpty()) {
                val (oldId, newPair) = queue.removeFirst()
                val (newId, newPath) = newPair
                val children = allNodes.filter { it.parentId == oldId }
                for (child in children) {
                    val childCloneId = "cp_${UUID.randomUUID().toString().take(8)}"
                    val childPath = "$newPath/${child.name}"
                    clones.add(
                        child.copy(
                            id = childCloneId,
                            volume = newVolume,
                            parentId = newId,
                            path = childPath,
                            modifiedMillis = now
                        )
                    )
                    if (child.type == FileType.FOLDER) {
                        queue.add(child.id to (childCloneId to childPath))
                    }
                }
            }
        }
        return clones
    }

    private fun uniqueNameInFolder(list: List<FileNode>, folderId: String, desiredName: String): String {
        val existing = list.filter { it.parentId == folderId }.map { it.name.lowercase() }.toSet()
        if (desiredName.lowercase() !in existing) return desiredName
        val dotIdx = desiredName.lastIndexOf('.')
        val stem = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (true) {
            val candidate = "$stem ($counter)$ext"
            if (candidate.lowercase() !in existing) return candidate
            counter++
        }
    }

    companion object {
        private const val MB = 1024L * 1024L
        private const val KB = 1024L
        private const val DAY = 86_400_000L
        private const val HOUR = 3_600_000L

        private fun buildInitialTree(): List<FileNode> {
            val now = 1_731_600_000_000L
            val nodes = mutableListOf<FileNode>()

            fun dir(
                id: String,
                volume: StorageVolume,
                parentId: String?,
                name: String,
                path: String,
                daysAgo: Long = 3L,
                rank: Int = 5
            ) {
                nodes += FileNode(
                    id = id,
                    volume = volume,
                    parentId = parentId,
                    name = name,
                    path = path,
                    type = FileType.FOLDER,
                    sizeBytes = 0L,
                    modifiedMillis = now - daysAgo * DAY,
                    permissions = "drwxr-xr-x",
                    mimeType = "inode/directory",
                    folderQualityRank = rank
                )
            }

            fun file(
                id: String,
                volume: StorageVolume,
                parentId: String,
                parentPath: String,
                name: String,
                type: FileType,
                sizeBytes: Long,
                hoursAgo: Long,
                mime: String,
                seed: Int = id.hashCode(),
                text: String? = null,
                dupGroup: String? = null,
                rank: Int = 5
            ) {
                nodes += FileNode(
                    id = id,
                    volume = volume,
                    parentId = parentId,
                    name = name,
                    path = "$parentPath/$name",
                    type = type,
                    sizeBytes = sizeBytes,
                    modifiedMillis = now - hoursAgo * HOUR,
                    permissions = "-rw-r--r--",
                    mimeType = mime,
                    isTextReadable = text != null,
                    textContent = text,
                    thumbnailSeed = seed,
                    duplicateGroupId = dupGroup,
                    folderQualityRank = rank
                )
            }

            // Roots
            val intRoot = StorageVolume.INTERNAL
            val sdRoot = StorageVolume.SD_CARD
            dir("root_internal", intRoot, null, "Internal", intRoot.rootPath, 30, 10)
            dir("root_sd", sdRoot, null, "SD Card", sdRoot.rootPath, 45, 7)

            // Internal Top Folders (16 folders total across tree)
            dir("dir_dcim", intRoot, "root_internal", "DCIM", "${intRoot.rootPath}/DCIM", 1, 10)
            dir("dir_cam", intRoot, "dir_dcim", "Camera", "${intRoot.rootPath}/DCIM/Camera", 1, 10)
            dir("dir_shots", intRoot, "dir_dcim", "Screenshots", "${intRoot.rootPath}/DCIM/Screenshots", 2, 7)
            dir("dir_pics", intRoot, "root_internal", "Pictures", "${intRoot.rootPath}/Pictures", 4, 8)
            dir("dir_wall", intRoot, "dir_pics", "Wallpapers", "${intRoot.rootPath}/Pictures/Wallpapers", 6, 8)
            dir("dir_exp", intRoot, "dir_pics", "Exports", "${intRoot.rootPath}/Pictures/Exports", 3, 6)
            dir("dir_movies", intRoot, "root_internal", "Movies", "${intRoot.rootPath}/Movies", 2, 9)
            dir("dir_clips", intRoot, "dir_movies", "Clips", "${intRoot.rootPath}/Movies/Clips", 2, 8)
            dir("dir_music", intRoot, "root_internal", "Music", "${intRoot.rootPath}/Music", 7, 9)
            dir("dir_flac", intRoot, "dir_music", "Lossless", "${intRoot.rootPath}/Music/Lossless", 8, 9)
            dir("dir_docs", intRoot, "root_internal", "Documents", "${intRoot.rootPath}/Documents", 1, 10)
            dir("dir_specs", intRoot, "dir_docs", "Specs", "${intRoot.rootPath}/Documents/Specs", 2, 10)
            dir("dir_notes", intRoot, "dir_docs", "Notes", "${intRoot.rootPath}/Documents/Notes", 1, 9)
            dir("dir_dl", intRoot, "root_internal", "Download", "${intRoot.rootPath}/Download", 1, 2)
            dir("dir_apks", intRoot, "dir_dl", "APKs", "${intRoot.rootPath}/Download/APKs", 3, 2)
            dir("dir_backups", intRoot, "root_internal", "Backups", "${intRoot.rootPath}/Backups", 5, 7)

            // SD Card Folders
            dir("dir_sd_media", sdRoot, "root_sd", "ArchiveMedia", "${sdRoot.rootPath}/ArchiveMedia", 12, 6)
            dir("dir_sd_audio", sdRoot, "root_sd", "FieldRecordings", "${sdRoot.rootPath}/FieldRecordings", 18, 7)
            dir("dir_sd_docs", sdRoot, "root_sd", "OfflineDocs", "${sdRoot.rootPath}/OfflineDocs", 22, 6)
            dir("dir_sd_bak", sdRoot, "root_sd", "Backups_SD", "${sdRoot.rootPath}/Backups_SD", 14, 5)

            // Images (DCIM/Camera, Screenshots, Pictures, Exports, Download) — includes duplicate image groups
            val camPath = "${intRoot.rootPath}/DCIM/Camera"
            file("img_01", intRoot, "dir_cam", camPath, "IMG_20251112_aurora.jpg", FileType.IMAGE, 8 * MB + 400 * KB, 3, "image/jpeg", 101, dupGroup = "dup_img_aurora", rank = 10)
            file("img_02", intRoot, "dir_cam", camPath, "IMG_20251111_prism_lab.jpg", FileType.IMAGE, 12 * MB, 14, "image/jpeg", 202, rank = 10)
            file("img_03", intRoot, "dir_cam", camPath, "IMG_20251110_macro_board.png", FileType.IMAGE, 18 * MB, 36, "image/png", 303, dupGroup = "dup_img_board", rank = 10)
            file("img_04", intRoot, "dir_cam", camPath, "IMG_20251109_night_sky.jpg", FileType.IMAGE, 9 * MB, 68, "image/jpeg", 404, rank = 10)
            file("img_05", intRoot, "dir_cam", camPath, "IMG_20251108_spectrometer.jpg", FileType.IMAGE, 7 * MB + 200 * KB, 90, "image/jpeg", 505, rank = 10)
            file("img_06", intRoot, "dir_cam", camPath, "IMG_20251106_rb_bench.webp", FileType.IMAGE, 5 * MB, 120, "image/webp", 606, rank = 10)

            val shotPath = "${intRoot.rootPath}/DCIM/Screenshots"
            file("img_07", intRoot, "dir_shots", shotPath, "Screenshot_20251114_telemetry.png", FileType.IMAGE, 4 * MB + 120 * KB, 2, "image/png", 707, dupGroup = "dup_img_shot", rank = 7)
            file("img_08", intRoot, "dir_shots", shotPath, "Screenshot_20251114_telemetry_copy.png", FileType.IMAGE, 4 * MB + 120 * KB, 1, "image/png", 707, dupGroup = "dup_img_shot", rank = 5)
            file("img_09", intRoot, "dir_shots", shotPath, "Screenshot_20251112_shader.png", FileType.IMAGE, 3 * MB + 800 * KB, 40, "image/png", 808, rank = 7)
            file("img_10", intRoot, "dir_shots", shotPath, "Screenshot_20251110_kernel.png", FileType.IMAGE, 2 * MB + 950 * KB, 85, "image/png", 909, rank = 7)
            file("img_11", intRoot, "dir_shots", shotPath, "Screenshot_20251105_battery.png", FileType.IMAGE, 3 * MB + 400 * KB, 190, "image/png", 1010, rank = 7)

            val wallPath = "${intRoot.rootPath}/Pictures/Wallpapers"
            file("img_12", intRoot, "dir_wall", wallPath, "Rubidium_Obsidian_4K.png", FileType.IMAGE, 22 * MB, 200, "image/png", 1111, rank = 8)
            file("img_13", intRoot, "dir_wall", wallPath, "Spectral_Emission_Grid.webp", FileType.IMAGE, 14 * MB, 240, "image/webp", 1212, rank = 8)
            file("img_14", intRoot, "dir_wall", wallPath, "Aurora_Clay_Matte.png", FileType.IMAGE, 16 * MB, 310, "image/png", 1313, rank = 8)

            val expPath = "${intRoot.rootPath}/Pictures/Exports"
            file("img_15", intRoot, "dir_exp", expPath, "aurora_export_final.jpg", FileType.IMAGE, 8 * MB + 400 * KB, 2, "image/jpeg", 101, dupGroup = "dup_img_aurora", rank = 6)
            file("img_16", intRoot, "dir_exp", expPath, "macro_board_render.png", FileType.IMAGE, 18 * MB, 12, "image/png", 303, dupGroup = "dup_img_board", rank = 6)
            file("img_17", intRoot, "dir_exp", expPath, "spectral_chart_render.png", FileType.IMAGE, 6 * MB, 28, "image/png", 1414, rank = 6)

            // Videos (Movies & Clips & SD) — large files + duplicate video group
            val movPath = "${intRoot.rootPath}/Movies"
            file("vid_01", intRoot, "dir_movies", movPath, "lab_oscilloscope_4k60.mp4", FileType.VIDEO, 420 * MB, 5, "video/mp4", 2001, dupGroup = "dup_vid_osc", rank = 9)
            file("vid_02", intRoot, "dir_movies", movPath, "thermal_chamber_timelapse.mkv", FileType.VIDEO, 680 * MB, 48, "video/x-matroska", 2002, rank = 9)
            file("vid_03", intRoot, "dir_movies", movPath, "pcb_reflow_macro.mp4", FileType.VIDEO, 265 * MB, 96, "video/mp4", 2003, rank = 9)

            val clipPath = "${intRoot.rootPath}/Movies/Clips"
            file("vid_04", intRoot, "dir_clips", clipPath, "ui_spring_physics_demo.mp4", FileType.VIDEO, 118 * MB, 10, "video/mp4", 2004, rank = 8)
            file("vid_05", intRoot, "dir_clips", clipPath, "bench_render_clip.mp4", FileType.VIDEO, 152 * MB, 22, "video/mp4", 2005, dupGroup = "dup_vid_clip", rank = 8)
            file("vid_06", intRoot, "dir_clips", clipPath, "sensor_fusion_capture.mp4", FileType.VIDEO, 94 * MB, 72, "video/mp4", 2006, rank = 8)

            // Audio
            val musPath = "${intRoot.rootPath}/Music"
            file("aud_01", intRoot, "dir_music", musPath, "Rubidium_Chime_48k.wav", FileType.AUDIO, 24 * MB, 30, "audio/wav", 3001, rank = 9)
            file("aud_02", intRoot, "dir_music", musPath, "Analog_Click_Calib.mp3", FileType.AUDIO, 8 * MB, 74, "audio/mpeg", 3002, rank = 9)
            file("aud_03", intRoot, "dir_music", musPath, "Night_Signal_Ambient.mp3", FileType.AUDIO, 14 * MB, 140, "audio/mpeg", 3003, rank = 9)

            val flacPath = "${intRoot.rootPath}/Music/Lossless"
            file("aud_04", intRoot, "dir_flac", flacPath, "01_Emission_Line_780nm.flac", FileType.AUDIO, 62 * MB, 160, "audio/flac", 3004, rank = 9)
            file("aud_05", intRoot, "dir_flac", flacPath, "02_Obsidian_Resonance.flac", FileType.AUDIO, 58 * MB, 162, "audio/flac", 3005, rank = 9)
            file("aud_06", intRoot, "dir_flac", flacPath, "03_Clay_Harmonics.flac", FileType.AUDIO, 54 * MB, 165, "audio/flac", 3006, rank = 9)

            // Documents (with rich text content for Text Reader + duplicate doc group)
            val docPath = "${intRoot.rootPath}/Documents"
            file(
                id = "doc_01",
                volume = intRoot,
                parentId = "dir_docs",
                parentPath = docPath,
                name = "rubidium_telemetry_spec.md",
                type = FileType.DOCUMENT,
                sizeBytes = 148 * KB,
                hoursAgo = 4,
                mime = "text/markdown",
                text = """
                    # RUBIDIUM-37 INSTRUMENT SPECIFICATION
                    Revision: 4.2.1-spectral
                    Target SoC: Octa-Core Big.LITTLE (1+3+4)
                    
                    ## 1. Spectral Emission Lines
                    - Rb I Primary Resonance: 780.027 nm (D2)
                    - Rb I Secondary Line:    794.760 nm (D1)
                    - Blue Violet doublet:    420.179 nm / 421.552 nm
                    
                    ## 2. Clay Surface Depth Budget
                    All raised instrument chassis panels use dual opposing
                    shadow layers (light top-left, dark bottom-right) scaled
                    globally via DataStore `depthScale` in [0.5x .. 1.5x].
                    
                    ## 3. Bus Sampling Cadence
                    Default cadence is 1000 ms; high-rate oscilloscope mode
                    supports 500 ms ticks without dropping UI frames at 120 Hz.
                """.trimIndent(),
                rank = 10
            )
            file(
                id = "doc_02",
                volume = intRoot,
                parentId = "dir_docs",
                parentPath = docPath,
                name = "kernel_thermal_zones.json",
                type = FileType.DOCUMENT,
                sizeBytes = 42 * KB,
                hoursAgo = 9,
                mime = "application/json",
                text = """
                    {
                      "instrument": "RB-37",
                      "thermal_zones": [
                        { "zone": "cpu-prime-0", "temp_c": 41.8, "trip_c": 85.0, "status": "NONE" },
                        { "zone": "cpu-perf-1",  "temp_c": 39.4, "trip_c": 85.0, "status": "NONE" },
                        { "zone": "gpu-adreno",  "temp_c": 37.9, "trip_c": 82.0, "status": "NONE" },
                        { "zone": "battery",     "temp_c": 32.6, "trip_c": 45.0, "status": "NONE" }
                      ],
                      "governor": "schedutil",
                      "haptics": true
                    }
                """.trimIndent(),
                rank = 10
            )
            file("doc_03", intRoot, "dir_docs", docPath, "device_calibration_audit.pdf", FileType.DOCUMENT, 14 * MB, 20, "application/pdf", dupGroup = "dup_doc_audit", rank = 10)
            file("doc_04", intRoot, "dir_docs", docPath, "storage_layout_table.pdf", FileType.DOCUMENT, 6 * MB, 52, "application/pdf", rank = 10)

            val specPath = "${intRoot.rootPath}/Documents/Specs"
            file(
                id = "doc_05",
                volume = intRoot,
                parentId = "dir_specs",
                parentPath = specPath,
                name = "SpectroGauge.kt",
                type = FileType.DOCUMENT,
                sizeBytes = 64 * KB,
                hoursAgo = 15,
                mime = "text/x-kotlin",
                text = """
                    // Spectral emission tick ring calibration notes
                    package com.shabab.rubidium.specs
                    
                    data class TickGeometry(
                        val count: Int = 36,
                        val sweepDegrees: Float = 270f,
                        val startAngleDeg: Float = 135f,
                        val strokeDp: Float = 1.5f
                    )
                    
                    fun computeLitTicks(progress: Float, count: Int): Int {
                        return (progress.coerceIn(0f, 1f) * count).toInt()
                    }
                """.trimIndent(),
                rank = 10
            )
            file(
                id = "doc_06",
                volume = intRoot,
                parentId = "dir_specs",
                parentPath = specPath,
                name = "mount_fstab_notes.txt",
                type = FileType.DOCUMENT,
                sizeBytes = 18 * KB,
                hoursAgo = 60,
                mime = "text/plain",
                text = """
                    /dev/block/by-name/userdata   /data   f2fs   rw,lazytime,discard
                    /storage/emulated/0           fuse    rw,nosuid,nodev,noatime
                    /storage/9C33-6BBD            exfat   rw,dirsync,nosuid,nodev
                    
                    Notes:
                    - Trim interval verified every 24h on idle charger.
                    - Duplicate scan checks SHA-256 chunks prior to trash staging.
                """.trimIndent(),
                rank = 10
            )

            val notePath = "${intRoot.rootPath}/Documents/Notes"
            file(
                id = "doc_07",
                volume = intRoot,
                parentId = "dir_notes",
                parentPath = notePath,
                name = "bench_session_log.log",
                type = FileType.DOCUMENT,
                sizeBytes = 96 * KB,
                hoursAgo = 1,
                mime = "text/plain",
                text = """
                    [06:40:01.104] INFO  rb-bus: telemetry loop attached (1000ms)
                    [06:40:02.106] INFO  cpu-gov: schedutil active on 8 cores
                    [06:40:03.110] WARN  fs-scan: 38 duplicate screenshots detected
                    [06:40:04.112] INFO  thermal: battery 32.4C, die 41.2C (NONE)
                    [06:40:05.115] INFO  trash-gc: 30-day retention vault healthy
                """.trimIndent(),
                rank = 9
            )
            file(
                id = "doc_08",
                volume = intRoot,
                parentId = "dir_notes",
                parentPath = notePath,
                name = "release_checklist.txt",
                type = FileType.DOCUMENT,
                sizeBytes = 12 * KB,
                hoursAgo = 33,
                mime = "text/plain",
                text = """
                    [x] Spectral palettes verified across light & dark contrast
                    [x] Rotary knob haptic detent per tick enabled
                    [x] Clipboard paste conflict prompt: Replace / Keep both / Skip
                    [x] 30-day trash undo snackbar connected
                """.trimIndent(),
                rank = 9
            )

            // Download folder (APKs, Archives, duplicate files, text logs, recent items)
            val dlPath = "${intRoot.rootPath}/Download"
            file("dl_01", intRoot, "dir_dl", dlPath, "IMG_20251112_aurora.jpg", FileType.IMAGE, 8 * MB + 400 * KB, 1, "image/jpeg", 101, dupGroup = "dup_img_aurora", rank = 2)
            file("dl_02", intRoot, "dir_dl", dlPath, "lab_oscilloscope_4k60.mp4", FileType.VIDEO, 420 * MB, 2, "video/mp4", 2001, dupGroup = "dup_vid_osc", rank = 2)
            file("dl_03", intRoot, "dir_dl", dlPath, "bench_render_clip (1).mp4", FileType.VIDEO, 152 * MB, 6, "video/mp4", 2005, dupGroup = "dup_vid_clip", rank = 2)
            file("dl_04", intRoot, "dir_dl", dlPath, "device_calibration_audit.pdf", FileType.DOCUMENT, 14 * MB, 8, "application/pdf", dupGroup = "dup_doc_audit", rank = 2)
            file("dl_05", intRoot, "dir_dl", dlPath, "rubidium_assets_pack.zip", FileType.ARCHIVE, 86 * MB, 7, "application/zip", rank = 2)
            file("dl_06", intRoot, "dir_dl", dlPath, "kernel_symbols_arm64.tar.gz", FileType.ARCHIVE, 134 * MB, 18, "application/gzip", rank = 2)
            file("dl_07", intRoot, "dir_dl", dlPath, "spectral_fonts_bundle.7z", FileType.ARCHIVE, 28 * MB, 44, "application/x-7z-compressed", rank = 2)
            file(
                id = "dl_08",
                volume = intRoot,
                parentId = "dir_dl",
                parentPath = dlPath,
                name = "sha256_manifest.txt",
                type = FileType.DOCUMENT,
                sizeBytes = 8 * KB,
                hoursAgo = 3,
                mime = "text/plain",
                text = """
                    e3b0c44298fc1c14  rubidium_assets_pack.zip
                    8a91f0204c7d5e11  kernel_symbols_arm64.tar.gz
                    c19d773f002ab418  rubidium-v2.4-release.apk
                """.trimIndent(),
                rank = 2
            )

            // Download/APKs
            val apkPath = "${intRoot.rootPath}/Download/APKs"
            file("apk_01", intRoot, "dir_apks", apkPath, "rubidium-v2.4-release.apk", FileType.APK, 44 * MB, 5, "application/vnd.android.package-archive", rank = 3)
            file("apk_02", intRoot, "dir_apks", apkPath, "vulkan-caps-viewer-3.1.apk", FileType.APK, 19 * MB, 26, "application/vnd.android.package-archive", rank = 3)
            file("apk_03", intRoot, "dir_apks", apkPath, "termux-arm64-0.118.apk", FileType.APK, 98 * MB, 64, "application/vnd.android.package-archive", rank = 3)
            file("apk_04", intRoot, "dir_apks", apkPath, "f-droid-client-1.20.apk", FileType.APK, 14 * MB, 110, "application/vnd.android.package-archive", rank = 3)
            file("apk_05", intRoot, "dir_apks", apkPath, "perfetto-trace-bridge.apk", FileType.APK, 32 * MB, 150, "application/vnd.android.package-archive", rank = 3)

            // Backups (Archives + Large snapshots)
            val bakPath = "${intRoot.rootPath}/Backups"
            file("arc_01", intRoot, "dir_backups", bakPath, "rubidium_settings_snapshot.zip", FileType.ARCHIVE, 12 * MB, 16, "application/zip", rank = 7)
            file("arc_02", intRoot, "dir_backups", bakPath, "app_userdata_2025_11.tar.gz", FileType.ARCHIVE, 512 * MB, 70, "application/gzip", rank = 7)
            file("arc_03", intRoot, "dir_backups", bakPath, "diagnostic_dumps_oct.7z", FileType.ARCHIVE, 210 * MB, 220, "application/x-7z-compressed", rank = 7)
            file("oth_01", intRoot, "dir_backups", bakPath, "system_ramdump_01.bin", FileType.OTHER, 320 * MB, 130, "application/octet-stream", rank = 7)

            // SD Card files (making total ~80 nodes across tree!)
            val sdMedia = "${sdRoot.rootPath}/ArchiveMedia"
            file("sd_01", sdRoot, "dir_sd_media", sdMedia, "field_panorama_01.jpg", FileType.IMAGE, 24 * MB, 180, "image/jpeg", 4001, rank = 6)
            file("sd_02", sdRoot, "dir_sd_media", sdMedia, "field_panorama_02.jpg", FileType.IMAGE, 26 * MB, 182, "image/jpeg", 4002, rank = 6)
            file("sd_03", sdRoot, "dir_sd_media", sdMedia, "drone_flight_raw.mp4", FileType.VIDEO, 1_450 * MB, 210, "video/mp4", 4003, rank = 6)
            file("sd_04", sdRoot, "dir_sd_media", sdMedia, "Screenshot_20251114_telemetry_sd.png", FileType.IMAGE, 4 * MB + 120 * KB, 19, "image/png", 707, dupGroup = "dup_img_shot", rank = 4)

            val sdAudio = "${sdRoot.rootPath}/FieldRecordings"
            file("sd_05", sdRoot, "dir_sd_audio", sdAudio, "anechoic_sweep_96k.wav", FileType.AUDIO, 88 * MB, 260, "audio/wav", 4005, rank = 7)
            file("sd_06", sdRoot, "dir_sd_audio", sdAudio, "ambient_chamber_mic.flac", FileType.AUDIO, 46 * MB, 280, "audio/flac", 4006, rank = 7)

            val sdDocs = "${sdRoot.rootPath}/OfflineDocs"
            file(
                id = "sd_07",
                volume = sdRoot,
                parentId = "dir_sd_docs",
                parentPath = sdDocs,
                name = "sd_volume_readme.txt",
                type = FileType.DOCUMENT,
                sizeBytes = 6 * KB,
                hoursAgo = 300,
                mime = "text/plain",
                text = """
                    Rubidium Removable Storage Volume (9C33-6BBD)
                    Filesystem: exFAT (128 GB Card)
                    Used for offline media archives and cold backups.
                """.trimIndent(),
                rank = 6
            )
            file("sd_08", sdRoot, "dir_sd_docs", sdDocs, "arm_architecture_ref.pdf", FileType.DOCUMENT, 38 * MB, 400, "application/pdf", rank = 6)

            val sdBak = "${sdRoot.rootPath}/Backups_SD"
            file("sd_09", sdRoot, "dir_sd_bak", sdBak, "full_photos_backup_2025Q3.zip", FileType.ARCHIVE, 920 * MB, 500, "application/zip", rank = 5)
            file("sd_10", sdRoot, "dir_sd_bak", sdBak, "legacy_apks_pack.zip", FileType.ARCHIVE, 185 * MB, 520, "application/zip", rank = 5)
            file("sd_11", sdRoot, "dir_sd_bak", sdBak, "rubidium_v2.3_backup.apk", FileType.APK, 41 * MB, 540, "application/vnd.android.package-archive", rank = 5)

            return nodes
        }
    }
}
