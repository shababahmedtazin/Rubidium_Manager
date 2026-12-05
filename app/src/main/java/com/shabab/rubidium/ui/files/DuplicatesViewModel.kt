package com.shabab.rubidium.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.model.DuplicateFilter
import com.shabab.rubidium.data.model.DuplicateGroup
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SmartSelectRule
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DuplicateScanProgress(
    val isScanning: Boolean = true,
    val filesScanned: Int = 0,
    val totalFiles: Int = 0,
    val duplicatesFound: Int = 0,
    val wastedBytes: Long = 0L
)

data class DuplicatesUiState(
    val nodesState: ResourceState<List<FileNode>> = ResourceState.Loading,
    val scanProgress: DuplicateScanProgress = DuplicateScanProgress(),
    val selectedFilter: DuplicateFilter = DuplicateFilter.ALL,
    val markedForDeletionIds: Set<String> = emptySet(),
    val showConfirmSheet: Boolean = false
)

sealed interface DuplicatesEvent {
    data class ShowMessage(val message: String) : DuplicatesEvent
    data class ShowUndoTrash(val message: String, val undoToken: String) : DuplicatesEvent
}

class DuplicatesViewModel(
    private val fileRepository: FileRepository
) : ViewModel() {

    private val scanProgressFlow = MutableStateFlow(DuplicateScanProgress())
    private val selectedFilterFlow = MutableStateFlow(DuplicateFilter.ALL)
    private val markedIdsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val showConfirmSheetFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<DuplicatesEvent>()
    val events: SharedFlow<DuplicatesEvent> = _events.asSharedFlow()

    private var scanJob: Job? = null

    val uiState: StateFlow<DuplicatesUiState> = combine(
        fileRepository.observeNodes(),
        scanProgressFlow,
        selectedFilterFlow,
        markedIdsFlow,
        showConfirmSheetFlow
    ) { nodesState, scan, filter, marked, confirm ->
        DuplicatesUiState(
            nodesState = nodesState,
            scanProgress = scan,
            selectedFilter = filter,
            markedForDeletionIds = marked,
            showConfirmSheet = confirm
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DuplicatesUiState()
    )

    init {
        startScan()
    }

    fun startScan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val state = fileRepository.observeNodes().first()
            val allNodes = (state as? ResourceState.Success)?.data ?: emptyList()
            val groups = FilesViewModel.computeDuplicateGroups(allNodes)
            val totalFiles = allNodes.size.coerceAtLeast(1)
            val totalDupCopies = groups.sumOf { it.files.size - 1 }
            val totalWasted = groups.sumOf { it.wastedBytes }

            val steps = 16
            for (step in 1..steps) {
                val frac = step.toFloat() / steps.toFloat()
                scanProgressFlow.value = DuplicateScanProgress(
                    isScanning = step < steps,
                    filesScanned = (totalFiles * frac).toInt(),
                    totalFiles = totalFiles,
                    duplicatesFound = (totalDupCopies * frac).toInt(),
                    wastedBytes = (totalWasted * frac).toLong()
                )
                delay(85L)
            }
            applyDefaultSelection(groups)
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        scanProgressFlow.value = scanProgressFlow.value.copy(isScanning = false)
    }

    fun clearSelection() {
        markedIdsFlow.value = emptySet()
    }

    private fun applyDefaultSelection(groups: List<DuplicateGroup>) {
        val marked = mutableSetOf<String>()
        for (group in groups) {
            val keeper = group.files.maxWithOrNull(
                compareBy<FileNode> { it.folderQualityRank }.thenBy { -it.modifiedMillis }
            )
            group.files.filter { it.id != keeper?.id }.forEach { marked.add(it.id) }
        }
        markedIdsFlow.value = marked
    }

    fun selectFilter(filter: DuplicateFilter) {
        selectedFilterFlow.value = filter
    }

    fun toggleFileSelection(fileId: String) {
        val cur = markedIdsFlow.value
        markedIdsFlow.value = if (fileId in cur) cur - fileId else cur + fileId
    }

    fun applySmartSelect(group: DuplicateGroup, rule: SmartSelectRule) {
        val keeper = when (rule) {
            SmartSelectRule.KEEP_OLDEST -> group.files.minByOrNull { it.modifiedMillis }
            SmartSelectRule.KEEP_NEWEST -> group.files.maxByOrNull { it.modifiedMillis }
            SmartSelectRule.KEEP_BEST_FOLDER -> group.files.maxWithOrNull(
                compareBy<FileNode> { it.folderQualityRank }.thenBy { -it.modifiedMillis }
            )
        }
        val groupFileIds = group.files.map { it.id }.toSet()
        val updated = (markedIdsFlow.value - groupFileIds).toMutableSet()
        group.files.filter { it.id != keeper?.id }.forEach { updated.add(it.id) }
        markedIdsFlow.value = updated
        viewModelScope.launch {
            _events.emit(DuplicatesEvent.ShowMessage("${group.title}: ${rule.label}"))
        }
    }

    fun setShowConfirmSheet(show: Boolean) {
        showConfirmSheetFlow.value = show
    }

    fun confirmDeleteMarked(allNodes: List<FileNode>) {
        val ids = markedIdsFlow.value.toList()
        if (ids.isEmpty()) return
        val bytes = allNodes.filter { it.id in ids }.sumOf { it.sizeBytes }
        showConfirmSheetFlow.value = false
        markedIdsFlow.value = emptySet()
        viewModelScope.launch {
            fileRepository.deleteNodesToTrash(ids).onSuccess { token ->
                _events.emit(
                    DuplicatesEvent.ShowUndoTrash(
                        message = "Moved ${ids.size} duplicates (${Formatters.formatBytes(bytes)}) to 30-day trash",
                        undoToken = token
                    )
                )
            }
        }
    }

    fun undoDelete(token: String) {
        viewModelScope.launch {
            fileRepository.undoDelete(token).onSuccess {
                val state = fileRepository.observeNodes().first()
                val allNodes = (state as? ResourceState.Success)?.data ?: emptyList()
                applyDefaultSelection(FilesViewModel.computeDuplicateGroups(allNodes))
                _events.emit(DuplicatesEvent.ShowMessage("Restored duplicates from trash"))
            }
        }
    }

    fun retry() {
        viewModelScope.launch {
            fileRepository.recover()
            startScan()
        }
    }

    class Factory(private val fileRepository: FileRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DuplicatesViewModel(fileRepository) as T
        }
    }
}
