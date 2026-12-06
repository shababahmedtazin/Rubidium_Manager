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
import com.shabab.rubidium.data.power.CommandValidator
import com.shabab.rubidium.data.power.DebloatDb
import com.shabab.rubidium.data.power.DebloatDbLoadResult
import com.shabab.rubidium.data.power.DebloatEntry
import com.shabab.rubidium.data.power.DebloatGating
import com.shabab.rubidium.data.power.DebloatSafety
import com.shabab.rubidium.data.power.PowerLogRepository
import com.shabab.rubidium.data.power.PowerLogUndo
import com.shabab.rubidium.data.power.PrivilegedShell
import com.shabab.rubidium.data.power.ShellResult
import com.shabab.rubidium.data.power.resolveProtectedPackages
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DebloatTab(val label: String) {
    APPS("Apps"),
    HISTORY("History")
}

enum class DebloatFilter(val label: String) {
    ALL("All"),
    REMOVABLE("Removable"),
    NOT_RATED("Not rated")
}

/**
 * One system app on the Debloater list. [entry] is null for installed
 * system apps the DB does not rate ("Not rated"); [removable] and
 * [blockReason] are computed once, at row build time, from
 * [DebloatGating] — the screen never re-decides removability.
 */
data class DebloatRow(
    val app: AppRecord,
    val entry: DebloatEntry?,
    val isProtected: Boolean,
    val removable: Boolean,
    val blockReason: String?
) {
    val packageName: String get() = app.packageName
    val label: String get() = entry?.label ?: app.name
    val safety: DebloatSafety? get() = entry?.safety
    val needsTypedConfirmation: Boolean
        get() = entry != null && DebloatGating.needsTypedConfirmation(entry)
}

sealed interface DebloaterEvent {
    data class ShowMessage(val message: String) : DebloaterEvent
    /** Removal succeeded; the action restores the package. */
    data class ShowUndo(val message: String, val packageName: String) : DebloaterEvent
}

data class DebloaterUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    val rows: List<DebloatRow> = emptyList(),
    val history: List<PowerLogEntity> = emptyList(),
    val dbEntryCount: Int = 0,
    val dbRejectedCount: Int = 0,
    val dbLoadError: String? = null,
    val selectedTab: DebloatTab = DebloatTab.APPS,
    val filter: DebloatFilter = DebloatFilter.ALL,
    val searchQuery: String = "",
    val pendingRemove: DebloatRow? = null,
    val expertTypedText: String = "",
    val busyPackages: Set<String> = emptySet(),
    val restoringIds: Set<Long> = emptySet()
) {
    /** Rows after the search + filter chips, name first. */
    val visibleRows: List<DebloatRow>
        get() {
            val query = searchQuery.trim().lowercase()
            return rows.filter { row ->
                val matchesFilter = when (filter) {
                    DebloatFilter.ALL -> true
                    DebloatFilter.REMOVABLE -> row.removable
                    DebloatFilter.NOT_RATED -> row.entry == null
                }
                val matchesQuery = query.isEmpty() ||
                    row.app.name.lowercase().contains(query) ||
                    row.packageName.lowercase().contains(query) ||
                    (row.entry?.label?.lowercase()?.contains(query) == true)
                matchesFilter && matchesQuery
            }
        }

    val removableCount: Int get() = rows.count { it.removable }
    val notRatedCount: Int get() = rows.count { it.entry == null }
}

private data class DebloaterTransient(
    val tab: DebloatTab = DebloatTab.APPS,
    val filter: DebloatFilter = DebloatFilter.ALL,
    val searchQuery: String = "",
    val pendingRemove: DebloatRow? = null,
    val expertTypedText: String = "",
    val busyPackages: Set<String> = emptySet(),
    val restoringIds: Set<Long> = emptySet()
)

/**
 * Power UI slice — Debloater (W11.2, screen 2 of 4).
 *
 * System apps only: [AppRepository.observeApps] filtered to
 * `isSystem` — user apps are never debloat candidates. Removal is
 * [AllowedCommand.PmUninstallKeepData] (`pm uninstall -k --user 0`,
 * reversible via [AllowedCommand.PmInstallExisting]) through
 * [PrivilegedShell], which also writes the audit row the History tab
 * reads. Every failure surfaces the real [ShellResult] message;
 * success is never assumed — the result's exit code decides.
 *
 * The DB is loaded once in init (IO) and the protected set is
 * resolved live ([resolveProtectedPackages]); both are inputs to the
 * row build, so a row's removability never changes under the screen.
 */
class DebloaterViewModel(
    private val appRepository: AppRepository,
    private val shell: PrivilegedShell,
    private val powerLogRepository: PowerLogRepository,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext

    private val transient = MutableStateFlow(DebloaterTransient())
    private val _events = MutableSharedFlow<DebloaterEvent>()
    val events: SharedFlow<DebloaterEvent> = _events.asSharedFlow()

    /** Loaded once in init; the DB never changes while the app runs. */
    private val dbState = MutableStateFlow(
        Triple(emptyList<DebloatEntry>(), 0, null as String?)
    )

    private val protectedState = MutableStateFlow(emptySet<String>())

    init {
        viewModelScope.launch {
            val loaded = runCatching { DebloatDb.load(appContext) }
                .getOrElse {
                    // load() already catches IO/parse errors, so this
                    // is only a defensive net — never crash init.
                    DebloatDbLoadResult(
                        entries = emptyList(), rejectedCount = 0,
                        loadError = it.message ?: "Could not read debloat_db.json"
                    )
                }
            dbState.value = Triple(loaded.entries, loaded.rejectedCount, loaded.loadError)
            protectedState.value = runCatching {
                resolveProtectedPackages(appContext)
            }.getOrDefault(emptySet())
        }
    }

    val uiState: StateFlow<DebloaterUiState> = combine(
        appRepository.observeApps(),
        powerLogRepository.history(),
        dbState,
        protectedState,
        transient
    ) { apps, history, db, protected, trans ->
        val (entries, rejected, loadError) = db
        val byPackage = entries.associateBy { it.packageName }
        val systemApps = ((apps as? ResourceState.Success)?.data ?: emptyList())
            .filter { it.isSystem }
        val rows = systemApps.map { app ->
            val entry = byPackage[app.packageName]
            val isProtected = app.packageName in CommandValidator.STATIC_DENY_LIST ||
                app.packageName in protected
            // The gating function also checks the deny-list, but the
            // row needs the protected flag for its "Protected" pill;
            // pass the full set so the reason names the right cause.
            val allProtected = CommandValidator.STATIC_DENY_LIST + protected
            DebloatRow(
                app = app,
                entry = entry,
                isProtected = isProtected,
                removable = DebloatGating.canRemove(entry, allProtected),
                blockReason = DebloatGating.blockReason(entry, allProtected)
            )
        }.sortedWith(
            // Removable first, then rated, then not rated — each group
            // alphabetical, so the list is stable across refreshes.
            compareByDescending<DebloatRow> { it.removable }
                .thenByDescending { it.entry != null }
                .thenBy { it.app.name.lowercase() }
        )
        DebloaterUiState(
            appsState = apps,
            rows = rows,
            history = history.filter { it.command in HISTORY_COMMANDS },
            dbEntryCount = entries.size,
            dbRejectedCount = rejected,
            dbLoadError = loadError,
            selectedTab = trans.tab,
            filter = trans.filter,
            searchQuery = trans.searchQuery,
            pendingRemove = trans.pendingRemove,
            expertTypedText = trans.expertTypedText,
            busyPackages = trans.busyPackages,
            restoringIds = trans.restoringIds
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DebloaterUiState()
    )

    fun selectTab(tab: DebloatTab) {
        transient.value = transient.value.copy(tab = tab)
    }

    fun setFilter(filter: DebloatFilter) {
        transient.value = transient.value.copy(filter = filter)
    }

    fun setSearchQuery(query: String) {
        transient.value = transient.value.copy(searchQuery = query)
    }

    fun requestRemove(row: DebloatRow) {
        if (!row.removable) {
            viewModelScope.launch {
                _events.emit(
                    DebloaterEvent.ShowMessage(
                        row.blockReason ?: "This app can't be removed"
                    )
                )
            }
            return
        }
        transient.value = transient.value.copy(
            pendingRemove = row, expertTypedText = ""
        )
    }

    fun dismissRemoveDialog() {
        transient.value = transient.value.copy(
            pendingRemove = null, expertTypedText = ""
        )
    }

    fun setExpertTypedText(text: String) {
        transient.value = transient.value.copy(expertTypedText = text)
    }

    /**
     * Runs the pending removal. Expert entries need the exact package
     * name typed (case-sensitive) — the screen disables Confirm until
     * it matches, and this re-checks, so a stale dialog state can
     * never remove an Expert app unchecked.
     */
    fun confirmRemove() {
        val row = transient.value.pendingRemove ?: return
        val entry = row.entry ?: return
        if (entry.safety == DebloatSafety.EXPERT &&
            transient.value.expertTypedText != row.packageName
        ) {
            viewModelScope.launch {
                _events.emit(
                    DebloaterEvent.ShowMessage(
                        "Type the exact package name (${row.packageName}) to confirm"
                    )
                )
            }
            return
        }
        if (!row.removable) {
            viewModelScope.launch {
                _events.emit(
                    DebloaterEvent.ShowMessage(
                        row.blockReason ?: "This app can't be removed"
                    )
                )
            }
            return
        }
        transient.value = transient.value.copy(
            pendingRemove = null,
            expertTypedText = "",
            busyPackages = transient.value.busyPackages + row.packageName
        )
        viewModelScope.launch {
            try {
                val result = shell.exec(
                    AllowedCommand.PmUninstallKeepData(row.packageName)
                )
                if (result.isSuccess) {
                    _events.emit(
                        DebloaterEvent.ShowUndo(
                            message = "Removed ${row.label} — you can restore it from History",
                            packageName = row.packageName
                        )
                    )
                    // The package receiver updates the list; refresh
                    // is a belt-and-braces re-read, never fatal.
                    runCatching { appRepository.refresh() }
                } else {
                    _events.emit(
                        DebloaterEvent.ShowMessage(
                            "Could not remove ${row.label}: ${resultMessage(result)}"
                        )
                    )
                }
            } catch (error: IllegalArgumentException) {
                // Validation refused the command (deny-list, not
                // installed any more): the real reason is the message.
                _events.emit(
                    DebloaterEvent.ShowMessage(
                        "Could not remove ${row.label}: " +
                            (error.message ?: "command rejected")
                    )
                )
            } catch (error: Exception) {
                _events.emit(
                    DebloaterEvent.ShowMessage(
                        "Could not remove ${row.label}: " +
                            (error.message ?: "unknown error")
                    )
                )
            } finally {
                transient.value = transient.value.copy(
                    busyPackages = transient.value.busyPackages - row.packageName
                )
            }
        }
    }

    /** Restore a just-removed package (Undo snackbar action). */
    fun restorePackage(packageName: String) {
        viewModelScope.launch {
            restore(packageName, onRestored = {
                _events.emit(DebloaterEvent.ShowMessage("Restored $packageName"))
                runCatching { appRepository.refresh() }
            })
        }
    }

    /**
     * Restore from a History row. The screen only shows the button
     * when [PowerLogUndo.parse] returns non-null; a null parse here
     * (a row whose undo is missing or unrecognised) is a no-op —
     * an unrecognised string is never executed.
     */
    fun restoreFromHistory(row: PowerLogEntity) {
        val undoText = row.undoCommand ?: return
        val command = PowerLogUndo.parse(undoText) ?: return
        if (command !is AllowedCommand.PmInstallExisting) return
        transient.value = transient.value.copy(
            restoringIds = transient.value.restoringIds + row.id
        )
        viewModelScope.launch {
            try {
                restore(command.pkg, onRestored = {
                    _events.emit(
                        DebloaterEvent.ShowMessage("Restored ${command.pkg}")
                    )
                    runCatching { appRepository.refresh() }
                })
            } finally {
                transient.value = transient.value.copy(
                    restoringIds = transient.value.restoringIds - row.id
                )
            }
        }
    }

    private suspend fun restore(
        packageName: String,
        onRestored: suspend () -> Unit
    ) {
        try {
            val result = shell.exec(AllowedCommand.PmInstallExisting(packageName))
            if (result.isSuccess) {
                onRestored()
            } else {
                _events.emit(
                    DebloaterEvent.ShowMessage(
                        "Could not restore $packageName: ${resultMessage(result)}"
                    )
                )
            }
        } catch (error: IllegalArgumentException) {
            _events.emit(
                DebloaterEvent.ShowMessage(
                    "Could not restore $packageName: " +
                        (error.message ?: "command rejected")
                )
            )
        } catch (error: Exception) {
            _events.emit(
                DebloaterEvent.ShowMessage(
                    "Could not restore $packageName: " +
                        (error.message ?: "unknown error")
                )
            )
        }
    }

    fun retry() {
        viewModelScope.launch { appRepository.refresh(simulateError = false) }
    }

    /**
     * The real failure message: the first stderr line when there is
     * one (pm prints "Failure [...]" there), else the audit summary
     * ("exit=N"). Never a guessed reason.
     */
    private fun resultMessage(result: ShellResult): String {
        val firstError = result.stderr.lineSequence()
            .firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (firstError.isNotEmpty()) firstError.take(300) else result.summary()
    }

    class Factory(
        private val appRepository: AppRepository,
        private val shell: PrivilegedShell,
        private val powerLogRepository: PowerLogRepository,
        private val context: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DebloaterViewModel(appRepository, shell, powerLogRepository, context) as T
        }
    }

    companion object {
        /** power_log commands the History tab shows (W11.2). */
        val HISTORY_COMMANDS: Set<String> = setOf(
            "pm-uninstall-keep-data",
            "pm-install-existing"
        )
    }
}
