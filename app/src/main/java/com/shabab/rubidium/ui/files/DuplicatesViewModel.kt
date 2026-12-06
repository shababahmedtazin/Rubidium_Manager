package com.shabab.rubidium.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.DuplicateRepository
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.model.DuplicateFilter
import com.shabab.rubidium.data.model.DuplicateGroup
import com.shabab.rubidium.data.model.DuplicateSummary
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SmartSelectRule
import com.shabab.rubidium.data.real.files.DuplicateMath
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.Job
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
    val wastedBytes: Long = 0L,
    /** The directory currently being walked/hashed (live counter, W8.3). */
    val currentDir: String = ""
)

data class DuplicatesUiState(
    val nodesState: ResourceState<List<FileNode>> = ResourceState.Loading,
    val scanProgress: DuplicateScanProgress = DuplicateScanProgress(),
    val selectedFilter: DuplicateFilter = DuplicateFilter.ALL,
    val markedForDeletionIds: Set<String> = emptySet(),
    val showConfirmSheet: Boolean = false,
    /** True when the scan ran MediaStore-scoped (no all-files access). */
    val limited: Boolean = false,
    /** The last finished scan's persisted summary (null until the first scan). */
    val lastSummary: DuplicateSummary? = null
)

sealed interface DuplicatesEvent {
    data class ShowMessage(val message: String) : DuplicatesEvent
    data class ShowUndoTrash(val message: String, val undoToken: String) : DuplicatesEvent
}

class DuplicatesViewModel(
    private val fileRepository: FileRepository,
    private val duplicateRepository: DuplicateRepository
) : ViewModel() {

    private val scanProgressFlow = MutableStateFlow(DuplicateScanProgress())
    private val selectedFilterFlow = MutableStateFlow(DuplicateFilter.ALL)
    private val markedIdsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val showConfirmSheetFlow = MutableStateFlow(false)
    private val limitedFlow = MutableStateFlow(false)
    private val lastSummaryFlow = MutableStateFlow<DuplicateSummary?>(null)

    private val _events = MutableSharedFlow<DuplicatesEvent>()
    val events: SharedFlow<DuplicatesEvent> = _events.asSharedFlow()

    private var scanJob: Job? = null

    val uiState: StateFlow<DuplicatesUiState> = combine(
        fileRepository.observeNodes(),
        scanProgressFlow,
        selectedFilterFlow,
        markedIdsFlow,
        showConfirmSheetFlow,
        limitedFlow,
        lastSummaryFlow
    ) { arr ->
        // Array form, like FilesViewModel: the typed combine overloads only
        // cover up to 5 flows in the coroutines version on this VM.
        @Suppress("UNCHECKED_CAST")
        DuplicatesUiState(
            nodesState = arr[0] as ResourceState<List<FileNode>>,
            scanProgress = arr[1] as DuplicateScanProgress,
            selectedFilter = arr[2] as DuplicateFilter,
            markedForDeletionIds = arr[3] as Set<String>,
            showConfirmSheet = arr[4] as Boolean,
            limited = arr[5] as Boolean,
            lastSummary = arr[6] as DuplicateSummary?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DuplicatesUiState()
    )

    init {
        // Collected separately (not in the combine): the Fake's
        // observeIndexMeta is an empty flow that never emits, and a combine
        // waits for every flow's first value — the UI would never appear.
        viewModelScope.launch {
            fileRepository.observeIndexMeta().collect { meta ->
                limitedFlow.value = meta?.limited ?: false
            }
        }
        viewModelScope.launch {
            duplicateRepository.observeSummary().collect { summary ->
                lastSummaryFlow.value = summary
            }
        }
        startScan()
    }

    /**
     * W8.3 — a real scan: live counters come from the repository's flow
     * (walk → partial hash → full hash), not from an interpolated timer.
     * On DONE the groups are stamped onto the index (path → hash) so the
     * screen and the Files home row derive the same groups from the nodes,
     * then the default selection (keep best folder) is applied.
     * Cancelling the job cancels the scan's flow mid-hash; no DONE state
     * arrives and nothing is stamped.
     */
    fun startScan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            duplicateRepository.scan().collect { state ->
                scanProgressFlow.value = DuplicateScanProgress(
                    isScanning = state.isScanning,
                    filesScanned = state.filesScanned,
                    totalFiles = state.totalFiles,
                    duplicatesFound = state.groupsFound,
                    wastedBytes = state.wastedBytes,
                    currentDir = state.currentDir
                )
                limitedFlow.value = state.limited
                if (state.phase == DuplicateRepository.ScanState.Phase.DONE) {
                    val groups = state.groups.orEmpty()
                    if (groups.isNotEmpty()) {
                        val stamp = mutableMapOf<String, String>()
                        for (group in groups) {
                            for (file in group.files) stamp[file.path] = group.hash
                        }
                        fileRepository.applyDuplicateGroups(stamp)
                    }
                    val nodesState = fileRepository.observeNodes().first()
                    val allNodes = (nodesState as? ResourceState.Success)?.data ?: emptyList()
                    applyDefaultSelection(FilesViewModel.computeDuplicateGroups(allNodes))
                }
            }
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
            val keeper = DuplicateMath.smartSelectKeeper(
                group.files.map {
                    DuplicateMath.SelectCandidate(it.id, it.folderQualityRank, it.modifiedMillis)
                },
                SmartSelectRule.KEEP_BEST_FOLDER
            )
            group.files.filter { it.id != keeper?.id }.forEach { marked.add(it.id) }
        }
        markedIdsFlow.value = marked
    }

    fun selectFilter(filter: DuplicateFilter) {
        selectedFilterFlow.value = filter
    }

    /**
     * W8.3 — the never-delete-all invariant (prompt §5): marking the last
     * unmarked file of a group is refused with a message, so at least one
     * copy always survives. Unmarking is always allowed.
     */
    fun toggleFileSelection(group: DuplicateGroup, fileId: String) {
        val groupIds = group.files.map { it.id }.toSet()
        when (val result = DuplicateMath.toggleSelection(markedIdsFlow.value, groupIds, fileId)) {
            is DuplicateMath.ToggleResult.Allowed -> markedIdsFlow.value = result.marked
            DuplicateMath.ToggleResult.BlockedWouldDeleteAll -> viewModelScope.launch {
                _events.emit(
                    DuplicatesEvent.ShowMessage(
                        "Keep at least one copy — a group can't be fully deleted"
                    )
                )
            }
        }
    }

    fun applySmartSelect(group: DuplicateGroup, rule: SmartSelectRule) {
        val keeper = DuplicateMath.smartSelectKeeper(
            group.files.map {
                DuplicateMath.SelectCandidate(it.id, it.folderQualityRank, it.modifiedMillis)
            },
            rule
        )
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

    class Factory(
        private val fileRepository: FileRepository,
        private val duplicateRepository: DuplicateRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DuplicatesViewModel(fileRepository, duplicateRepository) as T
        }
    }
}
