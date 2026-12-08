package com.shabab.rubidium.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.model.TrashedItem
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TrashEvent {
    data class ShowMessage(val message: String) : TrashEvent
}

data class TrashUiState(
    val items: List<TrashedItem> = emptyList(),
    val isLoading: Boolean = true,
    val showEmptyConfirm: Boolean = false,
    val pendingDelete: TrashedItem? = null
)

/**
 * W8.2 — Trash screen: restore or permanently delete trashed items.
 * The list comes from the Room trash table via [FileRepository.listTrash];
 * restoring re-indexes the file list (the repo rebuilds after restore).
 */
class TrashViewModel(private val fileRepository: FileRepository) : ViewModel() {

    private val itemsFlow = MutableStateFlow<List<TrashedItem>>(emptyList())
    private val loadingFlow = MutableStateFlow(true)
    private val showEmptyConfirmFlow = MutableStateFlow(false)
    private val pendingDeleteFlow = MutableStateFlow<TrashedItem?>(null)

    private val _events = MutableSharedFlow<TrashEvent>()
    val events: SharedFlow<TrashEvent> = _events.asSharedFlow()

    val uiState: StateFlow<TrashUiState> = combine(
        itemsFlow,
        loadingFlow,
        showEmptyConfirmFlow,
        pendingDeleteFlow
    ) { items, loading, emptyConfirm, pending ->
        TrashUiState(
            items = items,
            isLoading = loading,
            showEmptyConfirm = emptyConfirm,
            pendingDelete = pending
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TrashUiState()
    )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            loadingFlow.value = true
            itemsFlow.value = fileRepository.listTrash()
            loadingFlow.value = false
        }
    }

    fun restoreItem(item: TrashedItem) {
        viewModelScope.launch {
            val restored = fileRepository.restoreTrash(listOf(item.id))
            if (restored.isNotEmpty()) {
                _events.emit(TrashEvent.ShowMessage("Restored ${item.name}"))
            } else {
                _events.emit(TrashEvent.ShowMessage("Could not restore ${item.name}"))
            }
            refresh()
        }
    }

    fun setShowEmptyConfirm(show: Boolean) {
        showEmptyConfirmFlow.value = show
    }

    fun setPendingDelete(item: TrashedItem?) {
        pendingDeleteFlow.value = item
    }

    fun confirmDeletePending() {
        val item = pendingDeleteFlow.value ?: return
        pendingDeleteFlow.value = null
        viewModelScope.launch {
            fileRepository.deleteTrashForever(listOf(item.id))
            _events.emit(TrashEvent.ShowMessage("Deleted ${item.name} forever"))
            refresh()
        }
    }

    fun confirmEmptyTrash() {
        showEmptyConfirmFlow.value = false
        viewModelScope.launch {
            val deleted = fileRepository.emptyTrash()
            _events.emit(TrashEvent.ShowMessage("Emptied trash ($deleted item(s))"))
            refresh()
        }
    }

    class Factory(private val fileRepository: FileRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TrashViewModel(fileRepository) as T
        }
    }
}
