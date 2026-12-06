package com.shabab.rubidium.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.model.BrowserFilterMode
import com.shabab.rubidium.data.model.BrowserSortField
import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.DuplicateGroup
import com.shabab.rubidium.data.model.FileCategory
import com.shabab.rubidium.data.model.FileClipboard
import com.shabab.rubidium.data.model.FileIndexMeta
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.TrashSummary
import com.shabab.rubidium.data.model.SortDirection
import com.shabab.rubidium.data.model.StorageBreakdownCategory
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PasteProgressState(
    val operation: ClipboardOp,
    val currentFileName: String,
    val completedFiles: Int,
    val totalFiles: Int,
    val phaseLabel: String = "",
    val conflictItem: FileNode? = null,
    val applyToAll: Boolean = false,
    /** W8.2 — byte progress of the file currently copying (0 when idle). */
    val byteDone: Long = 0L,
    val byteTotal: Long = 0L
)

sealed interface ReaderTarget {
    data class TextViewer(val node: FileNode) : ReaderTarget
    data class ImageViewer(val images: List<FileNode>, val initialIndex: Int) : ReaderTarget
}

sealed interface FilesEvent {
    data class ShowMessage(val message: String) : FilesEvent
    data class ShowUndoTrash(val message: String, val undoToken: String) : FilesEvent
    /** W8.2 — the screen builds FileProvider URIs and launches the chooser. */
    data class ShareFiles(val nodes: List<FileNode>) : FilesEvent
    /** W8.2 — the screen launches ACTION_VIEW with a FileProvider URI. */
    data class OpenWith(val node: FileNode) : FilesEvent
    /** W8.2 — the screen navigates to the W7.7 APK inspector with this path. */
    data class OpenApkInspector(val path: String) : FilesEvent
}

data class FilesUiState(
    val nodesState: ResourceState<List<FileNode>> = ResourceState.Loading,
    /** W8.1 — real storage totals + index state; null until the first rebuild. */
    val indexMeta: FileIndexMeta? = null,
    /** W8.2 — trash summary for the "Recently deleted" row; null until read. */
    val trashSummary: TrashSummary? = null,
    val selectedVolume: StorageVolume = StorageVolume.INTERNAL,
    val currentFolderId: String = "root_internal",
    val browserMode: BrowserFilterMode = BrowserFilterMode.DIRECTORY,
    val searchQuery: String = "",
    val homeSearchQuery: String = "",
    val sortField: BrowserSortField = BrowserSortField.NAME,
    val sortDirection: SortDirection = SortDirection.ASC,
    val isGridMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val clipboard: FileClipboard? = null,
    val pasteProgress: PasteProgressState? = null,
    val showSortSheet: Boolean = false,
    val showMoreSheet: Boolean = false,
    val showDeleteConfirm: Boolean = false,
    val showCompressDialog: Boolean = false,
    val showNewFolderDialog: Boolean = false,
    val renameTarget: FileNode? = null,
    val detailsNode: FileNode? = null,
    val readerTarget: ReaderTarget? = null,
    val recentSearches: List<String> = listOf("aurora", "Downloads", "APK")
)

class FilesViewModel(
    private val fileRepository: FileRepository
) : ViewModel() {

    private val selectedVolumeFlow = MutableStateFlow(StorageVolume.INTERNAL)
    private val currentFolderIdFlow = MutableStateFlow("root_internal")
    private val browserModeFlow = MutableStateFlow(BrowserFilterMode.DIRECTORY)
    private val searchQueryFlow = MutableStateFlow("")
    private val homeSearchQueryFlow = MutableStateFlow("")
    private val sortFieldFlow = MutableStateFlow(BrowserSortField.NAME)
    private val sortDirectionFlow = MutableStateFlow(SortDirection.ASC)
    private val isGridModeFlow = MutableStateFlow(false)
    private val selectedIdsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val pasteProgressFlow = MutableStateFlow<PasteProgressState?>(null)
    private val showSortSheetFlow = MutableStateFlow(false)
    private val showMoreSheetFlow = MutableStateFlow(false)
    private val showDeleteConfirmFlow = MutableStateFlow(false)
    private val showCompressDialogFlow = MutableStateFlow(false)
    private val showNewFolderDialogFlow = MutableStateFlow(false)
    private val renameTargetFlow = MutableStateFlow<FileNode?>(null)
    private val detailsNodeFlow = MutableStateFlow<FileNode?>(null)
    private val readerTargetFlow = MutableStateFlow<ReaderTarget?>(null)
    private val recentSearchesFlow = MutableStateFlow(listOf("aurora", "Downloads", "APK"))

    private var pasteJob: Job? = null
    private var conflictDeferred: CompletableDeferred<Pair<ConflictResolution, Boolean>>? = null

    private val _events = MutableSharedFlow<FilesEvent>()
    val events: SharedFlow<FilesEvent> = _events.asSharedFlow()

    val uiState: StateFlow<FilesUiState> = combine(
        fileRepository.observeNodes(),
        fileRepository.observeClipboard(),
        fileRepository.observeIndexMeta(),
        fileRepository.observeTrashSummary(),
        selectedVolumeFlow,
        currentFolderIdFlow,
        browserModeFlow,
        searchQueryFlow,
        homeSearchQueryFlow,
        sortFieldFlow,
        sortDirectionFlow,
        isGridModeFlow,
        selectedIdsFlow,
        pasteProgressFlow,
        showSortSheetFlow,
        showMoreSheetFlow,
        showDeleteConfirmFlow,
        showCompressDialogFlow,
        showNewFolderDialogFlow,
        renameTargetFlow,
        detailsNodeFlow,
        readerTargetFlow,
        recentSearchesFlow
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        FilesUiState(
            nodesState = arr[0] as ResourceState<List<FileNode>>,
            clipboard = arr[1] as FileClipboard?,
            indexMeta = arr[2] as FileIndexMeta?,
            trashSummary = arr[3] as TrashSummary?,
            selectedVolume = arr[4] as StorageVolume,
            currentFolderId = arr[5] as String,
            browserMode = arr[6] as BrowserFilterMode,
            searchQuery = arr[7] as String,
            homeSearchQuery = arr[8] as String,
            sortField = arr[9] as BrowserSortField,
            sortDirection = arr[10] as SortDirection,
            isGridMode = arr[11] as Boolean,
            selectedIds = arr[12] as Set<String>,
            pasteProgress = arr[13] as PasteProgressState?,
            showSortSheet = arr[14] as Boolean,
            showMoreSheet = arr[15] as Boolean,
            showDeleteConfirm = arr[16] as Boolean,
            showCompressDialog = arr[17] as Boolean,
            showNewFolderDialog = arr[18] as Boolean,
            renameTarget = arr[19] as FileNode?,
            detailsNode = arr[20] as FileNode?,
            readerTarget = arr[21] as ReaderTarget?,
            recentSearches = arr[22] as List<String>
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FilesUiState()
    )

    init {
        // W8.2 — byte progress of the running copy/move/compress feeds the
        // paste sheet's progress bar; null (idle) clears the byte bar.
        viewModelScope.launch {
            fileRepository.observeOperationProgress().collect { progress ->
                val current = pasteProgressFlow.value ?: return@collect
                if (progress == null) {
                    pasteProgressFlow.value = current.copy(byteDone = 0L, byteTotal = 0L)
                } else {
                    pasteProgressFlow.value = current.copy(
                        byteDone = progress.bytesDone,
                        byteTotal = progress.bytesTotal
                    )
                }
            }
        }
    }

    fun selectVolume(volume: StorageVolume) {
        selectedVolumeFlow.value = volume
        currentFolderIdFlow.value = rootIdFor(volume)
        selectedIdsFlow.value = emptySet()
    }

    fun prepareBrowser(mode: BrowserFilterMode, folderId: String? = null) {
        browserModeFlow.value = mode
        searchQueryFlow.value = ""
        selectedIdsFlow.value = emptySet()
        val resolvedFolder = folderId ?: when (mode) {
            BrowserFilterMode.DOWNLOADS -> "dir_dl"
            else -> rootIdFor(selectedVolumeFlow.value)
        }
        currentFolderIdFlow.value = resolvedFolder
        when {
            resolvedFolder == "root_sd" || resolvedFolder.startsWith("dir_sd_") -> {
                selectedVolumeFlow.value = StorageVolume.SD_CARD
            }
            resolvedFolder == "root_internal" || resolvedFolder in setOf("dir_dl", "dir_docs", "dir_cam", "dir_shots") -> {
                selectedVolumeFlow.value = StorageVolume.INTERNAL
            }
        }
    }

    fun openFolder(folder: FileNode) {
        if (folder.type != FileType.FOLDER) return
        browserModeFlow.value = BrowserFilterMode.DIRECTORY
        selectedVolumeFlow.value = folder.volume
        currentFolderIdFlow.value = folder.id
        selectedIdsFlow.value = emptySet()
    }

    fun jumpToBreadcrumb(folderId: String) {
        browserModeFlow.value = BrowserFilterMode.DIRECTORY
        currentFolderIdFlow.value = folderId
        selectedIdsFlow.value = emptySet()
    }

    fun updateSearch(query: String) {
        searchQueryFlow.value = query
    }

    fun updateHomeSearch(query: String) {
        homeSearchQueryFlow.value = query
    }

    fun recordSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        recentSearchesFlow.value = (listOf(clean) + recentSearchesFlow.value.filterNot {
            it.equals(clean, ignoreCase = true)
        }).take(5)
    }

    fun toggleGridMode() {
        isGridModeFlow.value = !isGridModeFlow.value
    }

    fun setShowSortSheet(show: Boolean) {
        showSortSheetFlow.value = show
    }

    fun setSort(field: BrowserSortField, direction: SortDirection) {
        sortFieldFlow.value = field
        sortDirectionFlow.value = direction
    }

    fun toggleSelection(nodeId: String) {
        val current = selectedIdsFlow.value
        selectedIdsFlow.value = if (nodeId in current) current - nodeId else current + nodeId
    }

    fun ensureSelected(nodeId: String) {
        if (nodeId !in selectedIdsFlow.value) {
            selectedIdsFlow.value = selectedIdsFlow.value + nodeId
        }
    }

    fun selectAll(visibleIds: List<String>) {
        val current = selectedIdsFlow.value
        selectedIdsFlow.value = if (visibleIds.isNotEmpty() && visibleIds.all { it in current }) {
            emptySet()
        } else {
            visibleIds.toSet()
        }
    }

    fun clearSelection() {
        selectedIdsFlow.value = emptySet()
    }

    fun openFile(node: FileNode, siblingImages: List<FileNode>) {
        if (node.type == FileType.FOLDER) {
            openFolder(node)
            return
        }
        when {
            node.isTextReadable -> {
                // W8.1 — text is loaded on demand: the index only caches
                // small texts (≤ 64 KB); larger files read here (first 1 MB).
                if (node.textContent != null) {
                    readerTargetFlow.value = ReaderTarget.TextViewer(node)
                } else {
                    viewModelScope.launch {
                        val text = fileRepository.readTextContent(node.path)
                        if (text != null) {
                            readerTargetFlow.value =
                                ReaderTarget.TextViewer(node.copy(textContent = text))
                        } else {
                            _events.emit(
                                FilesEvent.ShowMessage("Could not read ${node.name}")
                            )
                        }
                    }
                }
            }
            node.type == FileType.IMAGE -> {
                val imgs = siblingImages.ifEmpty { listOf(node) }
                val idx = imgs.indexOfFirst { it.id == node.id }.coerceAtLeast(0)
                readerTargetFlow.value = ReaderTarget.ImageViewer(imgs, idx)
            }
            node.type == FileType.APK -> {
                // W8.2 — APKs open the W7.7 inspector with this file.
                viewModelScope.launch {
                    _events.emit(FilesEvent.OpenApkInspector(node.path))
                }
            }
            else -> {
                // W8.2 — everything else (PDF, video, audio, …) opens in
                // the system app via ACTION_VIEW; the screen launches it.
                viewModelScope.launch {
                    _events.emit(FilesEvent.OpenWith(node))
                }
            }
        }
    }

    fun closeReader() {
        readerTargetFlow.value = null
    }

    fun cutSelected(allNodes: List<FileNode>) {
        val items = allNodes.filter { it.id in selectedIdsFlow.value }
        if (items.isEmpty()) return
        fileRepository.setClipboard(ClipboardOp.CUT, items, currentFolderIdFlow.value)
        selectedIdsFlow.value = emptySet()
        viewModelScope.launch {
            _events.emit(FilesEvent.ShowMessage("Cut ${items.size} item(s) to clipboard"))
        }
    }

    fun copySelected(allNodes: List<FileNode>) {
        val items = allNodes.filter { it.id in selectedIdsFlow.value }
        if (items.isEmpty()) return
        fileRepository.setClipboard(ClipboardOp.COPY, items, currentFolderIdFlow.value)
        selectedIdsFlow.value = emptySet()
        viewModelScope.launch {
            _events.emit(FilesEvent.ShowMessage("Copied ${items.size} item(s) to clipboard"))
        }
    }

    fun cancelClipboard() {
        fileRepository.clearClipboard()
    }

    fun pasteClipboardHere() {
        val clip = uiState.value.clipboard ?: return
        val targetFolderId = currentFolderIdFlow.value
        val targetVol = selectedVolumeFlow.value
        if (browserModeFlow.value != BrowserFilterMode.DIRECTORY) {
            viewModelScope.launch {
                _events.emit(FilesEvent.ShowMessage("Open a destination folder to paste"))
            }
            return
        }

        pasteJob?.cancel()
        pasteJob = viewModelScope.launch {
            var rememberedResolution: ConflictResolution? = null
            var applyAll = false
            val total = clip.items.size

            for ((index, item) in clip.items.withIndex()) {
                val initialPhase = if (clip.operation == ClipboardOp.CUT) {
                    "Copying to destination…"
                } else {
                    "Copying to destination…"
                }
                pasteProgressFlow.value = PasteProgressState(
                    operation = clip.operation,
                    currentFileName = item.name,
                    completedFiles = index,
                    totalFiles = total,
                    phaseLabel = initialPhase
                )
                val hasConflict = fileRepository.findConflictingNames(targetFolderId, listOf(item)).isNotEmpty()
                var resolutionToUse: ConflictResolution? = null
                if (hasConflict) {
                    if (applyAll && rememberedResolution != null) {
                        resolutionToUse = rememberedResolution
                    } else {
                        val deferred = CompletableDeferred<Pair<ConflictResolution, Boolean>>()
                        conflictDeferred = deferred
                        pasteProgressFlow.value = PasteProgressState(
                            operation = clip.operation,
                            currentFileName = item.name,
                            completedFiles = index,
                            totalFiles = total,
                            phaseLabel = "Waiting for conflict resolution",
                            conflictItem = item,
                            applyToAll = applyAll
                        )
                        val (chosen, apply) = deferred.await()
                        resolutionToUse = chosen
                        if (apply) {
                            applyAll = true
                            rememberedResolution = chosen
                        }
                    }
                }
                if (clip.operation == ClipboardOp.CUT) {
                    pasteProgressFlow.value = PasteProgressState(
                        operation = clip.operation,
                        currentFileName = item.name,
                        completedFiles = index,
                        totalFiles = total,
                        phaseLabel = "Verifying copy & removing source…"
                    )
                }
                val result = fileRepository.pasteSingleItem(
                    item = item,
                    targetFolderId = targetFolderId,
                    targetVolume = targetVol,
                    operation = clip.operation,
                    resolution = resolutionToUse
                )
                if (result.isFailure) {
                    pasteProgressFlow.value = null
                    _events.emit(
                        FilesEvent.ShowMessage(result.exceptionOrNull()?.message ?: "Paste failed")
                    )
                    return@launch
                }
            }
            pasteProgressFlow.value = null
            if (clip.operation == ClipboardOp.CUT) {
                fileRepository.clearClipboard()
            }
            _events.emit(
                FilesEvent.ShowMessage(
                    if (clip.operation == ClipboardOp.CUT) "Moved $total item(s)" else "Copied $total item(s)"
                )
            )
        }
    }

    fun resolveConflict(resolution: ConflictResolution, applyToAll: Boolean) {
        conflictDeferred?.complete(resolution to applyToAll)
        conflictDeferred = null
    }

    fun cancelPaste() {
        conflictDeferred?.cancel()
        conflictDeferred = null
        pasteJob?.cancel()
        pasteJob = null
        pasteProgressFlow.value = null
        viewModelScope.launch {
            _events.emit(FilesEvent.ShowMessage("Paste cancelled"))
        }
    }

    fun setShowDeleteConfirm(show: Boolean) {
        showDeleteConfirmFlow.value = show
    }

    fun confirmDeleteSelected(allNodes: List<FileNode>) {
        val ids = selectedIdsFlow.value.toList()
        val count = ids.size
        val sizeBytes = allNodes.filter { it.id in ids }.sumOf { it.sizeBytes }
        showDeleteConfirmFlow.value = false
        selectedIdsFlow.value = emptySet()
        viewModelScope.launch {
            fileRepository.deleteNodesToTrash(ids).onSuccess { token ->
                _events.emit(
                    FilesEvent.ShowUndoTrash(
                        message = "Deleted $count item(s) (${Formatters.formatBytes(sizeBytes)})",
                        undoToken = token
                    )
                )
            }
        }
    }

    fun undoDelete(token: String) {
        viewModelScope.launch {
            fileRepository.undoDelete(token).onSuccess {
                _events.emit(FilesEvent.ShowMessage("Restored deleted items"))
            }
        }
    }

    fun shareSelected(allNodes: List<FileNode>) {
        val items = allNodes.filter { it.id in selectedIdsFlow.value }
        if (items.isEmpty()) return
        selectedIdsFlow.value = emptySet()
        viewModelScope.launch {
            when {
                // W8.2 — ACTION_SEND cannot carry a folder: zip it first.
                items.any { it.type == FileType.FOLDER } -> _events.emit(
                    FilesEvent.ShowMessage(
                        "Folders can't be shared directly — compress them to a zip first"
                    )
                )
                items.size > MAX_SHARE_FILES -> _events.emit(
                    FilesEvent.ShowMessage(
                        "Share is limited to $MAX_SHARE_FILES files at once"
                    )
                )
                else -> _events.emit(FilesEvent.ShareFiles(items))
            }
        }
    }

    fun setShowMoreSheet(show: Boolean) {
        showMoreSheetFlow.value = show
    }

    fun openDetails(node: FileNode) {
        showMoreSheetFlow.value = false
        detailsNodeFlow.value = node
    }

    fun closeDetails() {
        detailsNodeFlow.value = null
    }

    fun startRename(node: FileNode) {
        showMoreSheetFlow.value = false
        renameTargetFlow.value = node
    }

    fun cancelRename() {
        renameTargetFlow.value = null
    }

    fun commitRename(nodeId: String, newName: String) {
        renameTargetFlow.value = null
        selectedIdsFlow.value = emptySet()
        viewModelScope.launch {
            fileRepository.renameNode(nodeId, newName)
                .onSuccess { _events.emit(FilesEvent.ShowMessage("Renamed to $newName")) }
                .onFailure { _events.emit(FilesEvent.ShowMessage(it.message ?: "Rename failed")) }
        }
    }

    fun setShowCompressDialog(show: Boolean) {
        showMoreSheetFlow.value = false
        showCompressDialogFlow.value = show
    }

    fun commitCompress(archiveName: String) {
        val ids = selectedIdsFlow.value.toList()
        showCompressDialogFlow.value = false
        selectedIdsFlow.value = emptySet()
        viewModelScope.launch {
            fileRepository.compressNodes(ids, currentFolderIdFlow.value, archiveName)
                .onSuccess { zip -> _events.emit(FilesEvent.ShowMessage("Created ${zip.name}")) }
                .onFailure { _events.emit(FilesEvent.ShowMessage(it.message ?: "Compression failed")) }
        }
    }

    fun setShowNewFolderDialog(show: Boolean) {
        showNewFolderDialogFlow.value = show
    }

    fun commitNewFolder(name: String) {
        showNewFolderDialogFlow.value = false
        viewModelScope.launch {
            fileRepository.createFolder(currentFolderIdFlow.value, name)
                .onSuccess { folder -> _events.emit(FilesEvent.ShowMessage("Created ${folder.name}")) }
                .onFailure { _events.emit(FilesEvent.ShowMessage(it.message ?: "Could not create folder")) }
        }
    }

    fun retry() {
        viewModelScope.launch { fileRepository.recover() }
    }

    fun simulateError() {
        viewModelScope.launch { fileRepository.simulateError() }
    }

    companion object {
        /** W8.2 — ACTION_SEND_MULTIPLE cap (prompt §7). */
        const val MAX_SHARE_FILES = 200

        fun rootIdFor(volume: StorageVolume): String =
            if (volume == StorageVolume.INTERNAL) "root_internal" else "root_sd"

        fun computeDuplicateGroups(nodes: List<FileNode>): List<DuplicateGroup> {
            return nodes
                .filter { it.duplicateGroupId != null && it.type != FileType.FOLDER }
                .groupBy { it.duplicateGroupId!! }
                .filterValues { it.size > 1 }
                .map { (groupId, files) ->
                    val rep = files.first()
                    val cat = when (rep.type) {
                        FileType.IMAGE -> com.shabab.rubidium.data.model.DuplicateFilter.IMAGES
                        FileType.VIDEO -> com.shabab.rubidium.data.model.DuplicateFilter.VIDEOS
                        else -> com.shabab.rubidium.data.model.DuplicateFilter.DOCS
                    }
                    DuplicateGroup(
                        groupId = groupId,
                        title = rep.name,
                        category = cat,
                        singleFileSizeBytes = rep.sizeBytes,
                        files = files
                    )
                }
        }

        fun categoryCountAndSize(nodes: List<FileNode>, volume: StorageVolume, cat: FileCategory): Pair<Int, Long> {
            val matched = nodes.filter { node ->
                node.volume == volume && when (cat) {
                    FileCategory.IMAGES -> node.type == FileType.IMAGE
                    FileCategory.VIDEOS -> node.type == FileType.VIDEO
                    FileCategory.AUDIO -> node.type == FileType.AUDIO
                    FileCategory.DOCUMENTS -> node.type == FileType.DOCUMENT
                    FileCategory.ARCHIVES -> node.type == FileType.ARCHIVE
                    FileCategory.APKS -> node.type == FileType.APK
                }
            }
            return matched.size to matched.sumOf { it.sizeBytes }
        }

        fun storageBreakdown(nodes: List<FileNode>, volume: StorageVolume): Pair<Long, Map<StorageBreakdownCategory, Long>> {
            val volFiles = nodes.filter { it.volume == volume && it.type != FileType.FOLDER }
            val imgBytes = volFiles.filter { it.type == FileType.IMAGE }.sumOf { it.sizeBytes }
            val vidBytes = volFiles.filter { it.type == FileType.VIDEO }.sumOf { it.sizeBytes }
            val audBytes = volFiles.filter { it.type == FileType.AUDIO }.sumOf { it.sizeBytes }
            val docBytes = volFiles.filter { it.type == FileType.DOCUMENT }.sumOf { it.sizeBytes }
            val appBytes = volFiles.filter { it.type == FileType.APK }.sumOf { it.sizeBytes }
            val othBytes = volFiles.filter { it.type == FileType.ARCHIVE || it.type == FileType.OTHER }.sumOf { it.sizeBytes }

            val gb = 1024L * 1024L * 1024L
            val baseMap = if (volume == StorageVolume.INTERNAL) {
                mapOf(
                    StorageBreakdownCategory.IMAGES to 24L * gb,
                    StorageBreakdownCategory.VIDEO to 32L * gb,
                    StorageBreakdownCategory.AUDIO to 8L * gb,
                    StorageBreakdownCategory.DOCS to 10L * gb,
                    StorageBreakdownCategory.APPS to 34L * gb,
                    StorageBreakdownCategory.OTHER to 16L * gb
                )
            } else {
                mapOf(
                    StorageBreakdownCategory.IMAGES to 4L * gb,
                    StorageBreakdownCategory.VIDEO to 7L * gb,
                    StorageBreakdownCategory.AUDIO to 3L * gb,
                    StorageBreakdownCategory.DOCS to 1L * gb,
                    StorageBreakdownCategory.APPS to 1L * gb,
                    StorageBreakdownCategory.OTHER to 2L * gb
                )
            }

            val combined = mapOf(
                StorageBreakdownCategory.IMAGES to (baseMap.getValue(StorageBreakdownCategory.IMAGES) + imgBytes),
                StorageBreakdownCategory.VIDEO to (baseMap.getValue(StorageBreakdownCategory.VIDEO) + vidBytes),
                StorageBreakdownCategory.AUDIO to (baseMap.getValue(StorageBreakdownCategory.AUDIO) + audBytes),
                StorageBreakdownCategory.DOCS to (baseMap.getValue(StorageBreakdownCategory.DOCS) + docBytes),
                StorageBreakdownCategory.APPS to (baseMap.getValue(StorageBreakdownCategory.APPS) + appBytes),
                StorageBreakdownCategory.OTHER to (baseMap.getValue(StorageBreakdownCategory.OTHER) + othBytes)
            )
            val totalUsed = combined.values.sum()
            return totalUsed to combined
        }

        /**
         * W8.1 — real totals: the used total comes from StorageStatsManager
         * (via [FileIndexMeta]), the per-category bytes from the index.
         * "Other" absorbs everything the walk could not categorise
         * (system, /Android, unreadable dirs) — never invented, never
         * negative. Null meta falls back to the demo breakdown above
         * (previews / the Fake).
         */
        fun storageBreakdown(
            nodes: List<FileNode>,
            volume: StorageVolume,
            meta: FileIndexMeta?
        ): Pair<Long, Map<StorageBreakdownCategory, Long>> {
            if (meta == null) return storageBreakdown(nodes, volume)
            val volFiles = nodes.filter { it.volume == volume && it.type != FileType.FOLDER }
            val imgBytes = volFiles.filter { it.type == FileType.IMAGE }.sumOf { it.sizeBytes }
            val vidBytes = volFiles.filter { it.type == FileType.VIDEO }.sumOf { it.sizeBytes }
            val audBytes = volFiles.filter { it.type == FileType.AUDIO }.sumOf { it.sizeBytes }
            val docBytes = volFiles.filter { it.type == FileType.DOCUMENT }.sumOf { it.sizeBytes }
            val appBytes = volFiles.filter { it.type == FileType.APK }.sumOf { it.sizeBytes }
            val usedBytes = if (volume == StorageVolume.INTERNAL) meta.usedBytes else meta.sdUsedBytes
            val knownBytes = imgBytes + vidBytes + audBytes + docBytes + appBytes
            val otherBytes = (usedBytes - knownBytes).coerceAtLeast(0L)
            val combined = mapOf(
                StorageBreakdownCategory.IMAGES to imgBytes,
                StorageBreakdownCategory.VIDEO to vidBytes,
                StorageBreakdownCategory.AUDIO to audBytes,
                StorageBreakdownCategory.DOCS to docBytes,
                StorageBreakdownCategory.APPS to appBytes,
                StorageBreakdownCategory.OTHER to otherBytes
            )
            return usedBytes to combined
        }

        fun filterAndSortNodes(
            allNodes: List<FileNode>,
            state: FilesUiState
        ): List<FileNode> {
            val base = when (state.browserMode) {
                BrowserFilterMode.DIRECTORY -> allNodes.filter { it.parentId == state.currentFolderId }
                BrowserFilterMode.IMAGES -> allNodes.filter { it.volume == state.selectedVolume && it.type == FileType.IMAGE }
                BrowserFilterMode.VIDEOS -> allNodes.filter { it.volume == state.selectedVolume && it.type == FileType.VIDEO }
                BrowserFilterMode.AUDIO -> allNodes.filter { it.volume == state.selectedVolume && it.type == FileType.AUDIO }
                BrowserFilterMode.DOCUMENTS -> allNodes.filter { it.volume == state.selectedVolume && it.type == FileType.DOCUMENT }
                BrowserFilterMode.ARCHIVES -> allNodes.filter { it.volume == state.selectedVolume && it.type == FileType.ARCHIVE }
                BrowserFilterMode.APKS -> allNodes.filter { it.volume == state.selectedVolume && it.type == FileType.APK }
                BrowserFilterMode.DOWNLOADS -> allNodes.filter {
                    it.path.startsWith("${StorageVolume.INTERNAL.rootPath}/Download/") && it.type != FileType.FOLDER
                }
                BrowserFilterMode.LARGE_FILES -> allNodes.filter {
                    it.type != FileType.FOLDER && it.sizeBytes >= 100L * 1024L * 1024L
                }
                BrowserFilterMode.RECENT -> allNodes.filter {
                    it.type != FileType.FOLDER
                }.sortedByDescending { it.modifiedMillis }.take(24)
            }

            val searched = if (state.searchQuery.isBlank()) {
                base
            } else {
                base.filter { it.name.contains(state.searchQuery, ignoreCase = true) }
            }

            val comparator = when (state.sortField) {
                BrowserSortField.NAME -> compareBy<FileNode> { it.name.lowercase() }
                BrowserSortField.DATE -> compareBy<FileNode> { it.modifiedMillis }
                BrowserSortField.SIZE -> compareBy<FileNode> { it.sizeBytes }
                BrowserSortField.TYPE -> compareBy<FileNode> { it.type.ordinal }.thenBy { it.name.lowercase() }
            }
            val directed = if (state.sortDirection == SortDirection.ASC) comparator else comparator.reversed()

            return if (state.browserMode == BrowserFilterMode.DIRECTORY) {
                val dirs = searched.filter { it.type == FileType.FOLDER }.sortedWith(directed)
                val files = searched.filter { it.type != FileType.FOLDER }.sortedWith(directed)
                dirs + files
            } else {
                searched.sortedWith(directed)
            }
        }

        fun breadcrumbsFor(allNodes: List<FileNode>, folderId: String): List<FileNode> {
            val byId = allNodes.associateBy { it.id }
            val chain = mutableListOf<FileNode>()
            var cursor = byId[folderId]
            while (cursor != null) {
                chain.add(cursor)
                cursor = cursor.parentId?.let { byId[it] }
            }
            return chain.reversed()
        }

        fun folderSubtreeCountAndSize(nodes: List<FileNode>, folderId: String): Pair<Int, Long> {
            val folder = nodes.firstOrNull { it.id == folderId } ?: return 0 to 0L
            val prefix = "${folder.path}/"
            val files = nodes.filter { it.type != FileType.FOLDER && it.path.startsWith(prefix) }
            return files.size to files.sumOf { it.sizeBytes }
        }

        fun recentFiles(nodes: List<FileNode>, limit: Int = 8): List<FileNode> {
            return nodes.filter { it.type != FileType.FOLDER }
                .sortedByDescending { it.modifiedMillis }
                .take(limit)
        }
    }

    class Factory(private val fileRepository: FileRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FilesViewModel(fileRepository) as T
        }
    }
}
