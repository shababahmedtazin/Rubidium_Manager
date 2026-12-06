package com.shabab.rubidium.ui.power

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.local.PowerLogEntity
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.DisabledListRead
import com.shabab.rubidium.data.power.FreezerAppRow
import com.shabab.rubidium.data.power.FreezerFilter
import com.shabab.rubidium.data.power.FreezerOutcome
import com.shabab.rubidium.data.power.FreezerRepository
import com.shabab.rubidium.data.power.FreezerRules
import com.shabab.rubidium.data.power.PowerLogRepository
import com.shabab.rubidium.data.power.PrivilegedShell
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

/**
 * Power UI slice — Freezer (W11.2 item 1).
 *
 * Combines the app list ([AppRepository.observeApps] — the Real repo
 * already refreshes on `ACTION_PACKAGE_CHANGED`, so no receiver is
 * registered here) with the frozen-state cross-check
 * (`PackageManager` enabled setting + `pm list packages -d`), the
 * live protected set, and the Freezer slice of `power_log`.
 *
 * Frozen state is re-read whenever the installed package set changes
 * and after every freeze / unfreeze / restore / batch, so the list
 * never shows a stale state. A transport failure while reading the
 * disabled list (Shizuku died) keeps the previous set and sets no
 * error — the screen falls back to its locked state on its own.
 */
data class FreezerBatchProgress(
    val done: Int,
    val total: Int,
    val currentLabel: String
)

data class FreezerPendingAction(
    val packageName: String,
    val appName: String,
    val freeze: Boolean
)

data class FreezerUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    /** All rows, unfiltered — for the counts. */
    val allRows: List<FreezerAppRow> = emptyList(),
    /** Rows after the search text + filter chips. */
    val rows: List<FreezerAppRow> = emptyList(),
    val query: String = "",
    val filter: FreezerFilter = FreezerFilter.ALL,
    val selectedPackages: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    val protectedPackages: Set<String> = emptySet(),
    /** Last non-transport failure reading the disabled list, or null. */
    val disabledListError: String? = null,
    val isRefreshing: Boolean = false,
    val batchProgress: FreezerBatchProgress? = null,
    val pendingAction: FreezerPendingAction? = null,
    /** Packages with a freeze/unfreeze exec in flight (row buttons disable). */
    val busyPackages: Set<String> = emptySet(),
    val history: List<PowerLogEntity> = emptyList(),
    /** History rows with a Restore exec in flight. */
    val restoringRowIds: Set<Long> = emptySet()
) {
    val totalCount: Int get() = allRows.size
    val frozenCount: Int get() = allRows.count { it.isFrozen }
}

sealed interface FreezerEvent {
    data class ShowMessage(val message: String) : FreezerEvent

    /**
     * The screen shows this as an Undo snackbar; tapping Undo calls
     * [FreezerViewModel.executeUndo] with [undoCommands].
     */
    data class ShowUndo(val message: String, val undoCommands: List<AllowedCommand>) :
        FreezerEvent
}

private data class FreezerTransient(
    val query: String = "",
    val filter: FreezerFilter = FreezerFilter.ALL,
    val selectedPackages: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    val disabledListError: String? = null,
    val isRefreshing: Boolean = false,
    val batchProgress: FreezerBatchProgress? = null,
    val pendingAction: FreezerPendingAction? = null,
    val busyPackages: Set<String> = emptySet(),
    val restoringRowIds: Set<Long> = emptySet()
)

class FreezerViewModel(
    context: Context,
    private val appRepository: AppRepository,
    privilegedShell: PrivilegedShell,
    powerLogRepository: PowerLogRepository
) : ViewModel() {

    private val appContext = context.applicationContext
    private val repository = FreezerRepository(
        appContext,
        privilegedShell,
        powerLogRepository,
        appRepository
    )

    private val transient = MutableStateFlow(FreezerTransient())

    /** `pm list packages -d` output, last good read. */
    private val disabledPackages = MutableStateFlow<Set<String>>(emptySet())

    /** `PackageManager.getApplicationEnabledSetting` per package, last good read. */
    private val enabledSettings = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Live protected set (static deny-list + home/dialer/SMS/keyboard). */
    private val protectedPackages = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The two frozen sources merged into one flow, so the main
     * combine below stays at five inputs (the kotlinc-bundled
     * coroutines jar on this VM only ships combine overloads up to
     * five flows; the Gradle build has up to twenty — the nesting
     * keeps both green).
     */
    private val frozenState = combine(disabledPackages, enabledSettings) { disabled, settings ->
        FreezerRules.mergeFrozenState(settings, disabled)
    }

    private val _events = MutableSharedFlow<FreezerEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<FreezerEvent> = _events.asSharedFlow()

    private var refreshJob: Job? = null
    private var batchJob: Job? = null

    /** Last installed package set seen, so the frozen state is only re-read on change. */
    private var lastPackageSet: Set<String> = emptySet()

    val uiState: StateFlow<FreezerUiState> = combine(
        repository.observeApps(),
        frozenState,
        protectedPackages,
        repository.observeHistory(),
        transient
    ) { apps, frozen, protected, history, trans ->
        val appsList = (apps as? ResourceState.Success)?.data ?: emptyList()
        val allRows = FreezerRules.buildRows(appsList, frozen, protected)
        // A selection never keeps packages that vanished from the list.
        val validSelected = trans.selectedPackages.intersect(allRows.map { it.packageName }.toSet())
        FreezerUiState(
            appsState = apps,
            allRows = allRows,
            rows = FreezerRules.applyFilter(allRows, trans.query, trans.filter),
            query = trans.query,
            filter = trans.filter,
            selectedPackages = validSelected,
            selectionMode = trans.selectionMode,
            protectedPackages = protected,
            disabledListError = trans.disabledListError,
            isRefreshing = trans.isRefreshing,
            batchProgress = trans.batchProgress,
            pendingAction = trans.pendingAction,
            busyPackages = trans.busyPackages,
            history = history,
            restoringRowIds = trans.restoringRowIds
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FreezerUiState()
    )

    init {
        // Re-read the frozen state when the installed set changes
        // (install / uninstall / update arrive through the Real repo's
        // package receiver). Enrichment-only updates keep the same
        // set and do not trigger a privileged re-read.
        viewModelScope.launch {
            repository.observeApps().collect { state ->
                val pkgs = (state as? ResourceState.Success)?.data
                    ?.map { it.packageName }?.toSet() ?: emptySet()
                if (pkgs != lastPackageSet) {
                    lastPackageSet = pkgs
                    refreshFrozenState()
                }
            }
        }
        refreshFrozenState()
    }

    // -- search / filter / selection -------------------------------------

    fun setQuery(query: String) {
        transient.value = transient.value.copy(query = query)
    }

    fun setFilter(filter: FreezerFilter) {
        transient.value = transient.value.copy(filter = filter)
    }

    fun setSelectionMode(enabled: Boolean) {
        transient.value = transient.value.copy(
            selectionMode = enabled,
            selectedPackages = if (enabled) transient.value.selectedPackages else emptySet()
        )
    }

    fun toggleSelect(packageName: String) {
        val current = transient.value.selectedPackages
        val next = if (packageName in current) current - packageName else current + packageName
        transient.value = transient.value.copy(selectedPackages = next)
    }

    fun selectAllVisibleOrClear() {
        val visible = uiState.value.rows
            .filter { !it.isFrozen && !it.isProtected }
            .map { it.packageName }.toSet()
        val current = transient.value.selectedPackages
        val next = if (visible.isNotEmpty() && visible.all { it in current }) {
            current - visible
        } else {
            current + visible
        }
        transient.value = transient.value.copy(selectedPackages = next)
    }

    fun clearSelection() {
        transient.value = transient.value.copy(selectedPackages = emptySet())
    }

    // -- frozen-state refresh --------------------------------------------

    /**
     * Re-reads the protected set, the disabled list and the enabled
     * settings for the current package set. A transport failure on
     * the disabled-list read keeps the previous set and reports no
     * error (Shizuku is simply not up — the screen is locked then);
     * a real `pm` failure is shown.
     */
    fun refreshFrozenState() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            transient.value = transient.value.copy(isRefreshing = true)
            protectedPackages.value = repository.protectedPackages()
            when (val read = repository.refreshDisabledPackages()) {
                is DisabledListRead.Ok -> {
                    disabledPackages.value = read.packages
                    transient.value = transient.value.copy(disabledListError = null)
                }
                is DisabledListRead.Err -> {
                    if (!read.transportFailure) {
                        transient.value = transient.value.copy(disabledListError = read.message)
                    }
                }
            }
            enabledSettings.value =
                repository.readEnabledSettings(lastPackageSet.toList())
            transient.value = transient.value.copy(isRefreshing = false)
        }
    }

    fun retry() {
        viewModelScope.launch { appRepository.refresh(simulateError = false) }
        refreshFrozenState()
    }

    // -- single freeze / unfreeze -----------------------------------------

    fun requestFreeze(packageName: String) {
        val row = uiState.value.allRows.firstOrNull { it.packageName == packageName } ?: return
        if (row.isProtected) {
            viewModelScope.launch {
                _events.emit(FreezerEvent.ShowMessage("${row.name} is protected and cannot be frozen"))
            }
            return
        }
        if (row.isFrozen) return
        transient.value = transient.value.copy(
            pendingAction = FreezerPendingAction(packageName, row.name, freeze = true)
        )
    }

    fun requestUnfreeze(packageName: String) {
        val row = uiState.value.allRows.firstOrNull { it.packageName == packageName } ?: return
        if (row.isProtected) {
            viewModelScope.launch {
                _events.emit(FreezerEvent.ShowMessage("${row.name} is protected and cannot be changed"))
            }
            return
        }
        if (!row.isFrozen) return
        transient.value = transient.value.copy(
            pendingAction = FreezerPendingAction(packageName, row.name, freeze = false)
        )
    }

    fun dismissPendingAction() {
        transient.value = transient.value.copy(pendingAction = null)
    }

    fun confirmPendingAction() {
        val action = transient.value.pendingAction ?: return
        transient.value = transient.value.copy(pendingAction = null)
        viewModelScope.launch {
            transient.value = transient.value.copy(
                busyPackages = transient.value.busyPackages + action.packageName
            )
            val outcome = if (action.freeze) {
                repository.freeze(action.packageName)
            } else {
                repository.unfreeze(action.packageName)
            }
            transient.value = transient.value.copy(
                busyPackages = transient.value.busyPackages - action.packageName
            )
            when (outcome) {
                is FreezerOutcome.Ok -> {
                    val undo = if (action.freeze) {
                        AllowedCommand.PmEnable(action.packageName)
                    } else {
                        AllowedCommand.PmDisableUser(action.packageName)
                    }
                    _events.emit(
                        FreezerEvent.ShowUndo(
                            message = if (action.freeze) {
                                "Froze ${action.appName}"
                            } else {
                                "Unfroze ${action.appName}"
                            },
                            undoCommands = listOf(undo)
                        )
                    )
                }
                is FreezerOutcome.Err -> {
                    _events.emit(FreezerEvent.ShowMessage(outcome.message))
                }
            }
            refreshFrozenState()
        }
    }

    // -- batch freeze -------------------------------------------------------

    /**
     * Freezes every selected, non-frozen, non-protected app in
     * sequence. A per-app failure is recorded and the batch continues
     * with the next app; a transport failure (Shizuku stopped
     * mid-batch) stops the batch immediately. The final message
     * reports exactly which outcome happened, and the Undo snackbar
     * restores only the apps that actually froze.
     */
    fun startBatchFreeze() {
        val targets = uiState.value.allRows.filter {
            it.packageName in transient.value.selectedPackages && !it.isFrozen && !it.isProtected
        }
        if (targets.isEmpty()) {
            viewModelScope.launch {
                _events.emit(
                    FreezerEvent.ShowMessage("Select at least one app that can be frozen")
                )
            }
            return
        }
        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            val succeeded = mutableListOf<String>()
            var firstError: String? = null
            var stoppedEarly = false
            transient.value = transient.value.copy(
                batchProgress = FreezerBatchProgress(
                    done = 0,
                    total = targets.size,
                    currentLabel = targets.first().name
                )
            )
            for ((index, row) in targets.withIndex()) {
                transient.value = transient.value.copy(
                    batchProgress = FreezerBatchProgress(
                        done = index,
                        total = targets.size,
                        currentLabel = row.name
                    )
                )
                when (val outcome = repository.freeze(row.packageName)) {
                    is FreezerOutcome.Ok -> succeeded += row.packageName
                    is FreezerOutcome.Err -> {
                        if (firstError == null) firstError = outcome.message
                        if (outcome.transportFailure) {
                            stoppedEarly = true
                            break
                        }
                    }
                }
            }
            transient.value = transient.value.copy(
                batchProgress = null,
                selectedPackages = transient.value.selectedPackages - succeeded.toSet()
            )
            val summary = buildString {
                append("Froze ${succeeded.size} of ${targets.size}")
                if (stoppedEarly) append(" — Shizuku stopped, batch ended early")
                if (firstError != null) append(" — $firstError")
            }
            if (succeeded.isNotEmpty()) {
                _events.emit(
                    FreezerEvent.ShowUndo(
                        message = summary,
                        undoCommands = succeeded.map { AllowedCommand.PmEnable(it) }
                    )
                )
            } else {
                _events.emit(FreezerEvent.ShowMessage(summary))
            }
            refreshFrozenState()
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
        transient.value = transient.value.copy(batchProgress = null)
    }

    // -- undo / history restore ---------------------------------------------

    /**
     * Runs the undo commands from a [FreezerEvent.ShowUndo] in
     * sequence and reports the real outcome. A transport failure
     * stops the sequence; the apps already restored stay restored.
     */
    fun executeUndo(commands: List<AllowedCommand>) {
        if (commands.isEmpty()) return
        viewModelScope.launch {
            var restored = 0
            var firstError: String? = null
            var stoppedEarly = false
            for (command in commands) {
                when (val outcome = repository.execCommand(command)) {
                    is FreezerOutcome.Ok -> restored++
                    is FreezerOutcome.Err -> {
                        if (firstError == null) firstError = outcome.message
                        if (outcome.transportFailure) {
                            stoppedEarly = true
                            break
                        }
                    }
                }
            }
            val message = when {
                restored == commands.size -> "Undone"
                restored > 0 -> "Undid $restored of ${commands.size}" +
                    if (stoppedEarly) " — Shizuku stopped" else " — $firstError"
                else -> firstError ?: "Could not undo"
            }
            _events.emit(FreezerEvent.ShowMessage(message))
            refreshFrozenState()
        }
    }

    /**
     * Runs a History row's stored undo command. A row with no
     * stored undo (or an unparsable one) never reaches here — the
     * screen shows no Restore button for it — but this guards
     * anyway and reports instead of executing anything unparsed.
     */
    fun restoreHistory(row: PowerLogEntity) {
        viewModelScope.launch {
            transient.value = transient.value.copy(
                restoringRowIds = transient.value.restoringRowIds + row.id
            )
            val outcome = repository.restore(row)
            transient.value = transient.value.copy(
                restoringRowIds = transient.value.restoringRowIds - row.id
            )
            when (outcome) {
                null -> _events.emit(
                    FreezerEvent.ShowMessage("This entry has nothing to restore")
                )
                is FreezerOutcome.Ok -> _events.emit(
                    FreezerEvent.ShowMessage("Restored")
                )
                is FreezerOutcome.Err -> _events.emit(
                    FreezerEvent.ShowMessage(outcome.message)
                )
            }
            refreshFrozenState()
        }
    }

    class Factory(
        private val context: Context,
        private val appRepository: AppRepository,
        private val privilegedShell: PrivilegedShell,
        private val powerLogRepository: PowerLogRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FreezerViewModel(
                context,
                appRepository,
                privilegedShell,
                powerLogRepository
            ) as T
        }
    }
}
