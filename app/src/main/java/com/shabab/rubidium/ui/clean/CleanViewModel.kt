package com.shabab.rubidium.ui.clean

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.CleanRepository
import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.AutoCleanFrequency
import com.shabab.rubidium.data.model.CleanCategory
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.real.clean.CleanMath
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.model.CleanUndoToken
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SmartCleanSuggestion
import com.shabab.rubidium.data.model.StorageInsightNode
import com.shabab.rubidium.domain.Formatters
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

sealed interface CleanEvent {
    data class ShowMessage(val message: String) : CleanEvent
    data class ShowUndo(val message: String, val token: CleanUndoToken) : CleanEvent
    data object OpenDuplicates : CleanEvent
    data class NavigateTool(val toolId: String) : CleanEvent
}

data class CleanUiState(
    val categoriesState: ResourceState<List<CleanCategory>> = ResourceState.Loading,
    val phase: CleanPhase = CleanPhase.Idle,
    val expandedCategoryIds: Set<CleanCategoryId> = emptySet(),
    val suggestions: List<SmartCleanSuggestion> = emptyList(),
    val suggestionsDismissedCount: Int = 0,
    val insights: List<StorageInsightNode> = emptyList(),
    val selectedInsight: StorageInsightNode? = null,
    val autoClean: AutoCleanConfig = AutoCleanConfig(),
    val showConfirmSheet: Boolean = false,
    val pendingSuggestionConfirm: SmartCleanSuggestion? = null
) {
    val categories: List<CleanCategory>
        get() = (categoriesState as? ResourceState.Success)?.data ?: emptyList()

    // Link categories (Duplicates, Unused apps) are never cleaned here,
    // so they count toward neither the header total nor the selection.
    val totalReclaimableBytes: Long
        get() = categories.filter { !it.id.isLinkOnly }.sumOf { it.sizeBytes }

    val selectedCategories: List<CleanCategory>
        get() = categories.filter { it.enabled && it.sizeBytes > 0L && !it.id.isLinkOnly }

    /** The confirm sheet's subtitle: low-risk items are purged after the
     * 10 s undo window, your-content items sit in trash for 30 days. */
    val confirmSubtitle: String
        get() {
            val ids = selectedCategories.map { it.id }.toSet()
            val hasLowRisk = ids.any { it in CleanMath.LOW_RISK_CATEGORY_IDS }
            val hasContent = ids.any { it in CleanMath.CONTENT_CATEGORY_IDS }
            return when {
                hasLowRisk && hasContent ->
                    "Junk & temp files are permanently deleted after 10 seconds; APKs & old files stay in trash for 30 days."
                hasLowRisk ->
                    "Permanently deleted after 10 seconds — undo is available until then."
                else ->
                    "Moved to trash for 30 days — nothing is permanently deleted yet."
            }
        }

    val selectedBytes: Long
        get() = selectedCategories.sumOf { it.sizeBytes }
}

private data class CleanTransientState(
    val phase: CleanPhase = CleanPhase.Idle,
    val expandedIds: Set<CleanCategoryId> = emptySet(),
    val selectedInsight: StorageInsightNode? = null,
    val showConfirmSheet: Boolean = false,
    val dismissedCount: Int = 0,
    val pendingSuggestionConfirm: SmartCleanSuggestion? = null
)

class CleanViewModel(
    private val repository: CleanRepository,
    /**
     * W9.6 — called after the auto-clean config changes (toggle /
     * frequency) so the caller can re-assert the scheduled work. The
     * threshold needs no reschedule (the worker reads it at run time).
     * Null in tests / previews that have no WorkManager.
     */
    private val onAutoCleanChanged: (() -> Unit)? = null
) : ViewModel() {

    private val transient = MutableStateFlow(CleanTransientState())
    private val _events = MutableSharedFlow<CleanEvent>()
    val events: SharedFlow<CleanEvent> = _events.asSharedFlow()

    private var scanJob: Job? = null
    private var cleanJob: Job? = null
    private var lastHandledNonce: Long = -1L

    val uiState: StateFlow<CleanUiState> = combine(
        repository.observeCategories(),
        repository.observeSuggestions(),
        repository.observeInsights(),
        repository.observeAutoClean(),
        transient
    ) { catsState, suggestions, insights, autoClean, trans ->
        CleanUiState(
            categoriesState = catsState,
            phase = trans.phase,
            expandedCategoryIds = trans.expandedIds,
            suggestions = suggestions,
            suggestionsDismissedCount = trans.dismissedCount,
            insights = insights,
            selectedInsight = trans.selectedInsight,
            autoClean = autoClean,
            showConfirmSheet = trans.showConfirmSheet,
            pendingSuggestionConfirm = trans.pendingSuggestionConfirm
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CleanUiState()
    )

    fun handleAutoStart(autoStartScan: Boolean, scanNonce: Long) {
        if (autoStartScan && scanNonce != lastHandledNonce) {
            lastHandledNonce = scanNonce
            startScan()
        }
    }

    fun startScan() {
        cleanJob?.cancel()
        scanJob?.cancel()
        transient.value = transient.value.copy(showConfirmSheet = false)
        scanJob = viewModelScope.launch {
            repository.runScan().collect { nextPhase ->
                transient.value = transient.value.copy(phase = nextPhase)
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        transient.value = transient.value.copy(phase = CleanPhase.Idle)
    }

    fun cancelCleaning() {
        cleanJob?.cancel()
        cleanJob = null
        transient.value = transient.value.copy(phase = CleanPhase.Results)
    }

    fun toggleCategory(id: CleanCategoryId, enabled: Boolean) {
        viewModelScope.launch {
            repository.setCategoryEnabled(id, enabled)
        }
    }

    fun onCategoryRowClick(category: CleanCategory) {
        if (category.id.isDuplicateLink) {
            viewModelScope.launch { _events.emit(CleanEvent.OpenDuplicates) }
            return
        }
        if (category.id.isLinkOnly) {
            // Unused apps: a link to the Apps list, not a cleanable category.
            viewModelScope.launch { _events.emit(CleanEvent.NavigateTool("apps")) }
            return
        }
        val current = transient.value.expandedIds
        val next = if (category.id in current) current - category.id else current + category.id
        transient.value = transient.value.copy(expandedIds = next)
    }

    fun openConfirmSheet() {
        if (uiState.value.selectedBytes <= 0L) {
            viewModelScope.launch {
                _events.emit(CleanEvent.ShowMessage("Select at least one category to clean"))
            }
            return
        }
        transient.value = transient.value.copy(showConfirmSheet = true)
    }

    fun dismissConfirmSheet() {
        transient.value = transient.value.copy(showConfirmSheet = false)
    }

    fun startCleaning() {
        val selectedIds = uiState.value.selectedCategories.map { it.id }.toSet()
        if (selectedIds.isEmpty()) return
        transient.value = transient.value.copy(showConfirmSheet = false)
        scanJob?.cancel()
        cleanJob?.cancel()
        cleanJob = viewModelScope.launch {
            repository.runClean(selectedIds).collect { nextPhase ->
                transient.value = transient.value.copy(phase = nextPhase)
                if (nextPhase is CleanPhase.Success && !nextPhase.summary.freedMeasured) {
                    val freedLabel = Formatters.formatBytes(nextPhase.summary.freedBytes)
                    _events.emit(
                        CleanEvent.ShowUndo(
                            message = "$freedLabel moved to trash",
                            token = nextPhase.summary.undoToken
                        )
                    )
                }
            }
        }
    }

    fun undoClean(token: CleanUndoToken) {
        viewModelScope.launch {
            repository.undoLastClean(token).onSuccess {
                transient.value = transient.value.copy(phase = CleanPhase.Results)
                _events.emit(CleanEvent.ShowMessage("Restored ${Formatters.formatBytes(token.freedBytes)} from trash"))
            }.onFailure { err ->
                _events.emit(CleanEvent.ShowMessage(err.message ?: "Undo expired"))
            }
        }
    }

    fun finishSuccess() {
        transient.value = transient.value.copy(phase = CleanPhase.Idle)
    }

    fun emptyTrashNow() {
        viewModelScope.launch {
            repository.emptyTrashNow().onSuccess { freed ->
                transient.value = transient.value.copy(phase = CleanPhase.Idle)
                _events.emit(
                    CleanEvent.ShowMessage("Trash emptied — freed ${Formatters.formatBytes(freed)}")
                )
            }.onFailure { err ->
                _events.emit(CleanEvent.ShowMessage(err.message ?: "Couldn't empty trash"))
            }
        }
    }

    fun shareSummary(summaryBytes: Long) {
        val formatted = Formatters.formatBytes(summaryBytes)
        viewModelScope.launch {
            _events.emit(CleanEvent.ShowMessage("Summary shared: Freed $formatted on Rubidium"))
        }
    }

    fun dismissSuggestion(id: String) {
        viewModelScope.launch {
            repository.dismissSuggestion(id)
            transient.value = transient.value.copy(
                dismissedCount = transient.value.dismissedCount + 1
            )
            _events.emit(CleanEvent.ShowMessage("Suggestion dismissed"))
        }
    }

    fun restoreSuggestions() {
        viewModelScope.launch {
            repository.restoreSuggestions()
            transient.value = transient.value.copy(dismissedCount = 0)
            _events.emit(CleanEvent.ShowMessage("Smart suggestions restored"))
        }
    }

    fun triggerSuggestion(suggestion: SmartCleanSuggestion) {
        if (suggestion.targetToolId != null) {
            viewModelScope.launch {
                _events.emit(CleanEvent.NavigateTool(suggestion.targetToolId))
            }
        } else {
            transient.value = transient.value.copy(pendingSuggestionConfirm = suggestion)
        }
    }

    fun dismissSuggestionConfirm() {
        transient.value = transient.value.copy(pendingSuggestionConfirm = null)
    }

    fun confirmPendingSuggestion() {
        val suggestion = transient.value.pendingSuggestionConfirm ?: return
        transient.value = transient.value.copy(pendingSuggestionConfirm = null)
        viewModelScope.launch {
            repository.applySuggestion(suggestion.id).onSuccess { msg ->
                _events.emit(CleanEvent.ShowMessage(msg))
            }
        }
    }

    fun openInsightDrillDown(node: StorageInsightNode) {
        transient.value = transient.value.copy(selectedInsight = node)
    }

    fun dismissInsightDrillDown() {
        transient.value = transient.value.copy(selectedInsight = null)
    }

    fun navigateFromInsight(toolId: String) {
        transient.value = transient.value.copy(selectedInsight = null)
        viewModelScope.launch {
            if (toolId == "clean") {
                startScan()
            } else {
                _events.emit(CleanEvent.NavigateTool(toolId))
            }
        }
    }

    fun setAutoCleanEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAutoClean { it.copy(enabled = enabled) }
            onAutoCleanChanged?.invoke()
            _events.emit(CleanEvent.ShowMessage(if (enabled) "Auto-clean enabled" else "Auto-clean paused"))
        }
    }

    fun setAutoCleanFrequency(freq: AutoCleanFrequency) {
        viewModelScope.launch {
            repository.updateAutoClean { it.copy(frequency = freq) }
            onAutoCleanChanged?.invoke()
            _events.emit(CleanEvent.ShowMessage("Auto-clean set to ${freq.label}"))
        }
    }

    fun setAutoCleanThreshold(threshold: Int) {
        viewModelScope.launch {
            repository.updateAutoClean { it.copy(thresholdPercent = threshold.coerceIn(65, 95)) }
        }
    }

    fun retry() {
        viewModelScope.launch {
            repository.refresh(simulateError = false)
        }
    }

    class Factory(
        private val repository: CleanRepository,
        private val onAutoCleanChanged: (() -> Unit)? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CleanViewModel(repository, onAutoCleanChanged) as T
        }
    }
}
