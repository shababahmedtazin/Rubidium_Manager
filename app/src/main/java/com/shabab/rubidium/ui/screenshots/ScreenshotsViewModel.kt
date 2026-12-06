package com.shabab.rubidium.ui.screenshots

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.ScreenshotRepository
import com.shabab.rubidium.data.model.AlbumSummary
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.model.ScreenshotFilter
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.data.model.ScreenshotSystemRequest
import com.shabab.rubidium.data.model.ScreenshotUndoToken
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ScreenshotEvent {
    data class ShowMessage(val message: String) : ScreenshotEvent
    data class ShowUndo(val message: String, val token: ScreenshotUndoToken) : ScreenshotEvent

    /**
     * W8.5 — the real repository needs the system's confirmation dialog
     * (no all-files access). The screen launches the IntentSender; the
     * result comes back via [ScreenshotsViewModel.onSystemConfirmationResult].
     */
    data class RequestSystemConfirmation(val request: ScreenshotSystemRequest) : ScreenshotEvent

    /** W8.5 — share real screenshot files (content URIs) via the chooser. */
    data class ShareScreenshots(val uris: List<Uri>, val fileNames: List<String>) : ScreenshotEvent

    /** W8.5 — an organize moved shots; the action undoes it. */
    data class ShowOrganizeUndo(val message: String) : ScreenshotEvent
}

sealed interface ScreenshotGridEntry {
    val stableKey: String
    val leadItem: ScreenshotItem

    data class Single(
        override val leadItem: ScreenshotItem,
        val stackGroupId: String? = null
    ) : ScreenshotGridEntry {
        override val stableKey: String = "single_${leadItem.id}"
    }

    data class DuplicatePile(
        val groupId: String,
        val items: List<ScreenshotItem>
    ) : ScreenshotGridEntry {
        override val leadItem: ScreenshotItem = items.maxByOrNull { it.qualityScore } ?: items.first()
        override val stableKey: String = "pile_$groupId"
    }
}

data class ScreenshotsViewerState(
    val items: List<ScreenshotItem>,
    val initialIndex: Int,
    val startInCompare: Boolean
)

data class ScreenshotsUiState(
    val screenshotsState: ResourceState<List<ScreenshotItem>> = ResourceState.Loading,
    val selectedFilter: ScreenshotFilter = ScreenshotFilter.ALL,
    val selectedAlbumFilter: ScreenshotAlbum? = null,
    val expandedStackIds: Set<String> = emptySet(),
    val selectedIds: Set<String> = emptySet(),
    val viewerState: ScreenshotsViewerState? = null,
    val showOrganizeSheet: Boolean = false,
    val showMoveSheet: Boolean = false,
    val showInfoSheet: Boolean = false,
    val showDeleteConfirm: Boolean = false,
    val pendingSingleDelete: ScreenshotItem? = null
) {
    val allItems: List<ScreenshotItem>
        get() = (screenshotsState as? ResourceState.Success)?.data ?: emptyList()

    val totalCount: Int get() = allItems.size

    val duplicateCount: Int
        get() = allItems
            .filter { it.duplicateGroupId != null }
            .groupBy { it.duplicateGroupId }
            .values
            .sumOf { (it.size - 1).coerceAtLeast(0) }

    val totalSizeBytes: Long
        get() = allItems.sumOf { it.sizeBytes }

    val filteredItems: List<ScreenshotItem>
        get() {
            val byAlbum = if (selectedAlbumFilter != null) {
                allItems.filter { it.album == selectedAlbumFilter }
            } else allItems
            return when (selectedFilter) {
                ScreenshotFilter.ALL -> byAlbum
                ScreenshotFilter.DUPLICATES -> byAlbum.filter { it.duplicateGroupId != null }
                ScreenshotFilter.SIMILAR -> byAlbum.filter { it.similarGroupId != null }
                ScreenshotFilter.OLD -> byAlbum.filter { it.isOld }
                ScreenshotFilter.JUNK -> byAlbum.filter { it.isJunk }
            }
        }

    val gridEntries: List<ScreenshotGridEntry>
        get() {
            val grouped = filteredItems.filter { it.duplicateGroupId != null }.groupBy { it.duplicateGroupId!! }
            val emittedGroups = mutableSetOf<String>()
            val result = mutableListOf<ScreenshotGridEntry>()
            for (item in filteredItems) {
                val gid = item.duplicateGroupId
                if (gid != null) {
                    val members = grouped[gid].orEmpty()
                    if (members.size > 1 && gid !in expandedStackIds) {
                        if (emittedGroups.add(gid)) {
                            result += ScreenshotGridEntry.DuplicatePile(gid, members)
                        }
                    } else {
                        result += ScreenshotGridEntry.Single(item, stackGroupId = if (members.size > 1) gid else null)
                    }
                } else {
                    result += ScreenshotGridEntry.Single(item)
                }
            }
            return result
        }

    val albumSummaries: List<AlbumSummary>
        get() = ScreenshotAlbum.entries.map { album ->
            val items = allItems.filter { it.album == album }
            AlbumSummary(album = album, count = items.size, totalBytes = items.sumOf { it.sizeBytes })
        }

    val selectedBytes: Long
        get() = allItems.filter { it.id in selectedIds }.sumOf { it.sizeBytes }
}

private data class ScreenshotTransient(
    val filter: ScreenshotFilter = ScreenshotFilter.ALL,
    val albumFilter: ScreenshotAlbum? = null,
    val expandedStacks: Set<String> = emptySet(),
    val selectedIds: Set<String> = emptySet(),
    val viewerState: ScreenshotsViewerState? = null,
    val showOrganize: Boolean = false,
    val showMove: Boolean = false,
    val showInfo: Boolean = false,
    val showDeleteConfirm: Boolean = false,
    val pendingSingleDelete: ScreenshotItem? = null,
    /** W8.5 — the system request awaiting the user's confirm/cancel. */
    val pendingSystemRequest: ScreenshotSystemRequest? = null
)

class ScreenshotsViewModel(
    private val repository: ScreenshotRepository
) : ViewModel() {

    private val transient = MutableStateFlow(ScreenshotTransient())
    private val _events = MutableSharedFlow<ScreenshotEvent>()
    val events: SharedFlow<ScreenshotEvent> = _events.asSharedFlow()

    val uiState: StateFlow<ScreenshotsUiState> = combine(
        repository.observeScreenshots(),
        transient
    ) { itemsState, trans ->
        val validIds = (itemsState as? ResourceState.Success)?.data?.map { it.id }?.toSet() ?: emptySet()
        ScreenshotsUiState(
            screenshotsState = itemsState,
            selectedFilter = trans.filter,
            selectedAlbumFilter = trans.albumFilter,
            expandedStackIds = trans.expandedStacks,
            selectedIds = trans.selectedIds.intersect(validIds),
            viewerState = trans.viewerState,
            showOrganizeSheet = trans.showOrganize,
            showMoveSheet = trans.showMove,
            showInfoSheet = trans.showInfo,
            showDeleteConfirm = trans.showDeleteConfirm,
            pendingSingleDelete = trans.pendingSingleDelete
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ScreenshotsUiState()
    )

    fun selectFilter(filter: ScreenshotFilter) {
        transient.value = transient.value.copy(filter = filter)
    }

    fun selectAlbumFilter(album: ScreenshotAlbum?) {
        transient.value = transient.value.copy(albumFilter = album, showOrganize = false)
    }

    fun toggleStackExpanded(groupId: String) {
        val current = transient.value.expandedStacks
        val next = if (groupId in current) current - groupId else current + groupId
        transient.value = transient.value.copy(expandedStacks = next)
    }

    fun toggleSelection(id: String) {
        val current = transient.value.selectedIds
        val next = if (id in current) current - id else current + id
        transient.value = transient.value.copy(selectedIds = next)
    }

    fun ensureSelected(id: String) {
        if (id !in transient.value.selectedIds) {
            transient.value = transient.value.copy(selectedIds = transient.value.selectedIds + id)
        }
    }

    fun clearSelection() {
        transient.value = transient.value.copy(selectedIds = emptySet())
    }

    fun keepBestInEachGroup() {
        val all = uiState.value.allItems
        val dupExtraIds = all
            .filter { it.duplicateGroupId != null }
            .groupBy { it.duplicateGroupId!! }
            .values
            .filter { it.size > 1 }
            .flatMap { group ->
                val best = group.maxByOrNull { it.qualityScore }
                group.filter { it.id != best?.id }.map { it.id }
            }
        val simExtraIds = all
            .filter { it.similarGroupId != null }
            .groupBy { it.similarGroupId!! }
            .values
            .filter { it.size > 1 }
            .flatMap { group ->
                val best = group.maxByOrNull { it.qualityScore }
                group.filter { it.id != best?.id }.map { it.id }
            }
        val toMark = (dupExtraIds + simExtraIds).toSet()
        if (toMark.isEmpty()) {
            viewModelScope.launch {
                _events.emit(ScreenshotEvent.ShowMessage("No redundant group copies left"))
            }
            return
        }
        val expandAll = all.mapNotNull { it.duplicateGroupId }.toSet()
        transient.value = transient.value.copy(
            selectedIds = toMark,
            expandedStacks = expandAll
        )
        val freed = all.filter { it.id in toMark }.sumOf { it.sizeBytes }
        viewModelScope.launch {
            _events.emit(
                ScreenshotEvent.ShowMessage(
                    "Kept best copy · ${toMark.size} extra selected (${Formatters.formatBytes(freed)})"
                )
            )
        }
    }

    fun openViewer(item: ScreenshotItem, startInCompare: Boolean = false) {
        val list = uiState.value.filteredItems
        val index = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        if (list.isEmpty()) return
        transient.value = transient.value.copy(
            viewerState = ScreenshotsViewerState(
                items = list,
                initialIndex = index,
                startInCompare = startInCompare
            )
        )
    }

    fun closeViewer() {
        transient.value = transient.value.copy(viewerState = null)
    }

    fun setShowOrganizeSheet(show: Boolean) {
        transient.value = transient.value.copy(showOrganize = show)
    }

    fun setShowMoveSheet(show: Boolean) {
        transient.value = transient.value.copy(showMove = show)
    }

    fun setShowInfoSheet(show: Boolean) {
        transient.value = transient.value.copy(showInfo = show)
    }

    fun setShowDeleteConfirm(show: Boolean) {
        transient.value = transient.value.copy(showDeleteConfirm = show)
    }

    fun confirmDeleteSelected() {
        val ids = transient.value.selectedIds
        if (ids.isEmpty()) return
        deleteIds(ids)
    }

    fun requestSingleDeleteFromViewer(item: ScreenshotItem) {
        transient.value = transient.value.copy(pendingSingleDelete = item)
    }

    fun dismissSingleDeleteConfirm() {
        transient.value = transient.value.copy(pendingSingleDelete = null)
    }

    fun confirmSingleDeleteFromViewer() {
        val target = transient.value.pendingSingleDelete ?: return
        transient.value = transient.value.copy(pendingSingleDelete = null)
        deleteSingleFromViewer(target)
    }

    fun deleteSingleFromViewer(item: ScreenshotItem) {
        deleteIds(setOf(item.id))
        closeViewer()
    }

    private fun deleteIds(ids: Set<String>) {
        viewModelScope.launch {
            repository.deleteScreenshots(ids)
                .onSuccess { token ->
                    transient.value = transient.value.copy(
                        selectedIds = emptySet(),
                        showDeleteConfirm = false
                    )
                    val bytes = token.removedItems.sumOf { it.sizeBytes }
                    _events.emit(
                        ScreenshotEvent.ShowUndo(
                            message = "Moved ${token.removedItems.size} screenshots (${Formatters.formatBytes(bytes)}) to trash",
                            token = token
                        )
                    )
                }
                .onFailure { error -> handleOperationFailure(error) }
        }
    }

    fun undoDelete(token: ScreenshotUndoToken) {
        viewModelScope.launch {
            repository.undoDelete(token)
                .onSuccess {
                    _events.emit(ScreenshotEvent.ShowMessage("Restored ${token.removedItems.size} screenshots"))
                }
                .onFailure { error -> handleOperationFailure(error) }
        }
    }

    /**
     * W8.5 — a repository failure that is a [ScreenshotSystemRequest]
     * means the operation needs the system's confirmation dialog (no
     * all-files access): remember it and ask the screen to launch it.
     * Any other failure is reported honestly instead of swallowed.
     */
    private suspend fun handleOperationFailure(error: Throwable) {
        val request = error as? ScreenshotSystemRequest
        if (request != null) {
            transient.value = transient.value.copy(pendingSystemRequest = request)
            _events.emit(ScreenshotEvent.RequestSystemConfirmation(request))
        } else {
            _events.emit(ScreenshotEvent.ShowMessage(error.message ?: "Operation failed"))
        }
    }

    /**
     * W8.5 — called by the screen with the system dialog's result for the
     * pending request. A cancel leaves everything untouched; a confirm
     * runs the matching `confirm*` repository call.
     */
    fun onSystemConfirmationResult(confirmed: Boolean) {
        val request = transient.value.pendingSystemRequest ?: return
        transient.value = transient.value.copy(pendingSystemRequest = null)
        if (!confirmed) {
            viewModelScope.launch {
                _events.emit(ScreenshotEvent.ShowMessage("Cancelled"))
            }
            return
        }
        viewModelScope.launch {
            when (request.kind) {
                com.shabab.rubidium.data.model.ScreenshotSystemRequestKind.TRASH -> {
                    repository.confirmTrashRequest(request.ids)
                        .onSuccess { token ->
                            transient.value = transient.value.copy(
                                selectedIds = emptySet(),
                                showDeleteConfirm = false
                            )
                            val bytes = token.removedItems.sumOf { it.sizeBytes }
                            _events.emit(
                                ScreenshotEvent.ShowUndo(
                                    message = "Moved ${token.removedItems.size} screenshots (${Formatters.formatBytes(bytes)}) to trash",
                                    token = token
                                )
                            )
                        }
                        .onFailure { error -> handleOperationFailure(error) }
                }
                com.shabab.rubidium.data.model.ScreenshotSystemRequestKind.UNTRASH -> {
                    repository.confirmUntrashRequest(request.ids)
                        .onSuccess {
                            _events.emit(
                                ScreenshotEvent.ShowMessage("Restored ${request.ids.size} screenshots")
                            )
                        }
                        .onFailure { error -> handleOperationFailure(error) }
                }
                com.shabab.rubidium.data.model.ScreenshotSystemRequestKind.WRITE -> {
                    val album = request.album
                    if (album == null) {
                        _events.emit(ScreenshotEvent.ShowMessage("Could not move screenshots"))
                        return@launch
                    }
                    repository.confirmMoveToAlbum(request.ids, album)
                        .onSuccess { count ->
                            transient.value = transient.value.copy(
                                selectedIds = emptySet(),
                                showMove = false,
                                showOrganize = false
                            )
                            _events.emit(
                                ScreenshotEvent.ShowMessage("Moved $count screenshot(s) to ${album.label}")
                            )
                        }
                        .onFailure { error -> handleOperationFailure(error) }
                }
                com.shabab.rubidium.data.model.ScreenshotSystemRequestKind.ORGANIZE_WRITE -> {
                    repository.confirmOrganize()
                        .onSuccess { counts -> emitOrganizeResult(counts) }
                        .onFailure { error -> handleOperationFailure(error) }
                }
                com.shabab.rubidium.data.model.ScreenshotSystemRequestKind.ORGANIZE_UNDO -> {
                    repository.confirmOrganizeUndo()
                        .onSuccess {
                            _events.emit(ScreenshotEvent.ShowMessage("Organize undone"))
                        }
                        .onFailure { error -> handleOperationFailure(error) }
                }
            }
        }
    }

    fun shareSelected() {
        val items = uiState.value.allItems.filter { it.id in transient.value.selectedIds }
        shareItems(items)
    }

    fun shareSingle(item: ScreenshotItem) {
        shareItems(listOf(item))
    }

    /**
     * W8.5 — shares the real files (content URIs, capped at 100). Sample
     * screenshots have no file behind them (blank contentUri) and cannot
     * be shared — that is said plainly instead of pretending to share.
     */
    private fun shareItems(items: List<ScreenshotItem>) {
        val shareable = items.filter { it.contentUri.isNotBlank() }.take(100)
        viewModelScope.launch {
            if (shareable.isEmpty()) {
                _events.emit(
                    ScreenshotEvent.ShowMessage("Nothing to share — these are sample screenshots")
                )
            } else {
                _events.emit(
                    ScreenshotEvent.ShareScreenshots(
                        uris = shareable.map { Uri.parse(it.contentUri) },
                        fileNames = shareable.map { it.title }
                    )
                )
            }
        }
    }

    fun moveSelectedToAlbum(album: ScreenshotAlbum) {
        val ids = transient.value.selectedIds
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.moveToAlbum(ids, album)
                .onSuccess { count ->
                    transient.value = transient.value.copy(
                        selectedIds = emptySet(),
                        showMove = false,
                        showOrganize = false
                    )
                    _events.emit(ScreenshotEvent.ShowMessage("Moved $count screenshot(s) to ${album.label}"))
                }
                .onFailure { error -> handleOperationFailure(error) }
        }
    }

    fun autoOrganizeAll() {
        viewModelScope.launch {
            repository.autoOrganizeAll()
                .onSuccess { counts -> emitOrganizeResult(counts) }
                .onFailure { error -> handleOperationFailure(error) }
        }
    }

    /** W8.5 — an empty counts map means nothing needed moving. */
    private suspend fun emitOrganizeResult(counts: Map<ScreenshotAlbum, Int>) {
        transient.value = transient.value.copy(showOrganize = false)
        val movedTotal = counts.values.sum()
        if (movedTotal == 0) {
            _events.emit(ScreenshotEvent.ShowMessage("Already organized"))
        } else {
            val albumsActive = counts.count { it.value > 0 }
            _events.emit(
                ScreenshotEvent.ShowOrganizeUndo(
                    "Organized $movedTotal screenshot(s) into $albumsActive album(s)"
                )
            )
        }
    }

    fun undoLastOrganize() {
        viewModelScope.launch {
            repository.undoLastOrganize()
                .onSuccess {
                    _events.emit(ScreenshotEvent.ShowMessage("Organize undone"))
                }
                .onFailure { error -> handleOperationFailure(error) }
        }
    }

    fun resetFilters() {
        transient.value = transient.value.copy(
            filter = ScreenshotFilter.ALL,
            albumFilter = null
        )
    }

    fun restoreSamples() {
        viewModelScope.launch {
            repository.restoreSamples()
            transient.value = transient.value.copy(
                filter = ScreenshotFilter.ALL,
                albumFilter = null,
                selectedIds = emptySet()
            )
            // W8.5 — the real repository re-reads the device; there are no
            // samples to restore, so the message says what it did.
            _events.emit(ScreenshotEvent.ShowMessage("Screenshots refreshed"))
        }
    }

    fun retry() {
        viewModelScope.launch {
            repository.refresh(simulateError = false)
        }
    }

    class Factory(private val repository: ScreenshotRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScreenshotsViewModel(repository) as T
        }
    }
}
