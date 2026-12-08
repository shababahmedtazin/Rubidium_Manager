package com.shabab.rubidium.ui.power

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.DUMPSYS_EXPORT_WARNING
import com.shabab.rubidium.data.power.DumpsysParser
import com.shabab.rubidium.data.power.DumpsysShortcut
import com.shabab.rubidium.data.power.DumpsysShortcuts
import com.shabab.rubidium.data.power.DumpsysTruncation
import com.shabab.rubidium.data.power.PrivilegedShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pure: 0-based line indices whose text contains [query]
 * (case-insensitive). A blank query matches nothing — the viewer
 * shows no match count and no jump buttons until the user types.
 * Unit-tested in LogcatUiTest.
 */
fun findTextMatches(lines: List<String>, query: String): List<Int> {
    if (query.isBlank()) return emptyList()
    return lines.indices.filter { lines[it].contains(query, ignoreCase = true) }
}

/**
 * Pure: the export file body for a dumpsys dump — the warning
 * header (the constant from [DumpsysParser], so the wording cannot
 * drift) plus the dump itself. Unit-tested in LogcatUiTest.
 */
fun buildDumpsysExportText(
    service: String,
    args: List<String>,
    truncated: Boolean,
    text: String
): String {
    val header = StringBuilder()
        .append("# Rubidium dumpsys export: dumpsys ")
        .append(service)
        .append(if (args.isEmpty()) "" else " " + args.joinToString(" "))
        .append('\n')
        .append("# ").append(DUMPSYS_EXPORT_WARNING).append('\n')
        .append("# Output truncated at 5 MB: ").append(truncated).append('\n')
        .toString()
    return header + text + "\n"
}

sealed interface DumpsysEvent {
    data class ShowMessage(val message: String) : DumpsysEvent
}

data class DumpsysUiState(
    /** Services from `dumpsys -l`, first-seen order. */
    val services: List<String> = emptyList(),
    val servicesLoading: Boolean = false,
    val serviceQuery: String = "",
    val selectedService: String? = null,
    val selectedArgs: List<String> = emptyList(),
    /** The open dump, split into lines (never one giant Text). */
    val outputLines: List<String> = emptyList(),
    val outputTruncated: Boolean = false,
    val outputBytes: Int = 0,
    val outputLoading: Boolean = false,
    val error: String? = null,
    val searchQuery: String = "",
    /** Line indices matching [searchQuery]. */
    val matchIndices: List<Int> = emptyList(),
    /** Position into [matchIndices] (-1 = no current match). */
    val currentMatchPosition: Int = -1,
    /** True when the open dump is the batterystats shortcut: there
     * is no summary extractor yet, so the raw dump is shown and
     * the screen says so. */
    val batterystatsNote: Boolean = false,
    val showWarning: Boolean = false,
    val warningAcknowledged: Boolean = false,
    val showAppPicker: Boolean = false,
    val pickerApps: List<AppRecord> = emptyList(),
    val pickerQuery: String = "",
    val pickerLoading: Boolean = false,
    /** Shortcut waiting on an app pick (package / meminfo). */
    val pendingShortcut: DumpsysShortcut? = null
) {
    /** Services after the list's own search (name contains, case-insensitive). */
    val visibleServices: List<String>
        get() {
            val q = serviceQuery.trim()
            if (q.isEmpty()) return services
            return services.filter { it.contains(q, ignoreCase = true) }
        }

    /** Shortcuts whose service actually exists on this device. */
    val availableShortcuts: List<DumpsysShortcut>
        get() = DumpsysShortcuts.ALL.filter { it.service in services }

    /** Picker rows after the picker's own search (name or package). */
    val pickerVisibleApps: List<AppRecord>
        get() {
            val q = pickerQuery.trim()
            if (q.isEmpty()) return pickerApps
            return pickerApps.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
        }

    /** The line index of the current match, or null. */
    val currentMatchLine: Int?
        get() = matchIndices.getOrNull(currentMatchPosition)
}

/**
 * W11.4 UI slice — Dumpsys viewer ViewModel.
 *
 * Memory safety: the dump is loaded on IO (exec + the 5 MB
 * [DumpsysTruncation] cap + the split into lines all happen off
 * the main thread); only the finished line list crosses over to
 * state. The service-side shell already caps raw output at 1 MB
 * ([ShellExecutor.DEFAULT_MAX_OUTPUT_BYTES]), so the 5 MB cap is
 * a safety net that the shell path never reaches — it still
 * applies, because a future transport could hand back more.
 *
 * The service name for [AllowedCommand.Dumpsys] always comes from
 * the parsed `dumpsys -l` list (or from [DumpsysShortcuts]), never
 * from free text; package arguments come from the app picker and
 * are existence-checked before the command is built.
 *
 * First-use warning: same in-memory pattern as LogcatViewModel
 * (shown once per ViewModel lifetime, no DataStore).
 */
class DumpsysViewModel(
    private val shell: PrivilegedShell,
    private val appRepository: AppRepository,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext

    private val _uiState = MutableStateFlow(DumpsysUiState())
    val uiState: StateFlow<DumpsysUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<DumpsysEvent>()
    val events: SharedFlow<DumpsysEvent> = _events.asSharedFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var pickerJob: Job? = null
    private var servicesLoaded = false

    private fun update(transform: (DumpsysUiState) -> DumpsysUiState) {
        _uiState.value = transform(_uiState.value)
    }

    // -- lifecycle -------------------------------------------------

    /** First-use warning, raised once per ViewModel lifetime. */
    fun maybeShowWarning() {
        val state = _uiState.value
        if (!state.warningAcknowledged && !state.showWarning) {
            update { it.copy(showWarning = true) }
        }
    }

    fun acknowledgeWarning() {
        update { it.copy(showWarning = false, warningAcknowledged = true) }
    }

    /** Loads the service list once (the screen calls this when Ready). */
    fun loadServicesIfNeeded() {
        if (servicesLoaded || loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            update { it.copy(servicesLoading = true, error = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val shellResult = shell.exec(AllowedCommand.DumpsysList)
                    if (!shellResult.isSuccess) {
                        throw IllegalStateException(
                            "dumpsys -l failed: ${shellResult.summary()}"
                        )
                    }
                    DumpsysParser.parseServiceList(shellResult.stdout)
                }
            }
            result
                .onSuccess { services ->
                    servicesLoaded = true
                    update { it.copy(services = services, servicesLoading = false) }
                }
                .onFailure { err ->
                    update {
                        it.copy(
                            servicesLoading = false,
                            error = err.message ?: "Could not list services"
                        )
                    }
                    _events.emit(
                        DumpsysEvent.ShowMessage(
                            err.message ?: "Could not list services"
                        )
                    )
                }
        }
    }

    fun setServiceQuery(query: String) {
        update { it.copy(serviceQuery = query) }
    }

    // -- opening a dump --------------------------------------------

    /** Opens a service straight from the list (no args). */
    fun openService(service: String) {
        if (service !in _uiState.value.services) {
            viewModelScope.launch {
                _events.emit(DumpsysEvent.ShowMessage("Unknown service: $service"))
            }
            return
        }
        openDump(service, emptyList(), batterystatsNote = false)
    }

    /**
     * Runs a shortcut. Package shortcuts (package / meminfo) open
     * the app picker first and wait for [selectPackageForShortcut];
     * the rest open immediately — but only when their service is
     * actually listed on this device.
     */
    fun openShortcut(shortcut: DumpsysShortcut) {
        if (shortcut.service !in _uiState.value.services) {
            viewModelScope.launch {
                _events.emit(
                    DumpsysEvent.ShowMessage(
                        "Service ${shortcut.service} is not on this device"
                    )
                )
            }
            return
        }
        if (shortcut.requiresPackage) {
            update { it.copy(pendingShortcut = shortcut) }
            openAppPicker()
            return
        }
        openDump(shortcut.service, shortcut.args, batterystatsNote = shortcut.summaryOnly)
    }

    private fun openDump(service: String, args: List<String>, batterystatsNote: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            update {
                it.copy(
                    selectedService = service,
                    selectedArgs = args,
                    outputLines = emptyList(),
                    outputTruncated = false,
                    outputBytes = 0,
                    outputLoading = true,
                    error = null,
                    searchQuery = "",
                    matchIndices = emptyList(),
                    currentMatchPosition = -1,
                    batterystatsNote = batterystatsNote
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val shellResult = shell.exec(AllowedCommand.Dumpsys(service, args))
                    if (!shellResult.isSuccess) {
                        throw IllegalStateException(
                            "dumpsys $service failed: ${shellResult.summary()}"
                        )
                    }
                    // Truncation + line split on IO: the dump can
                    // be megabytes, and no whole-output String work
                    // happens on the main thread.
                    val truncated = DumpsysTruncation.truncate(shellResult.stdout)
                    truncated.text.split('\n') to truncated
                }
            }
            result
                .onSuccess { (lines, truncated) ->
                    update {
                        it.copy(
                            outputLines = lines,
                            outputTruncated = truncated.truncated,
                            outputBytes = truncated.originalBytes,
                            outputLoading = false
                        )
                    }
                }
                .onFailure { err ->
                    update {
                        it.copy(
                            outputLoading = false,
                            error = err.message ?: "Could not read $service"
                        )
                    }
                    _events.emit(
                        DumpsysEvent.ShowMessage(
                            err.message ?: "Could not read $service"
                        )
                    )
                }
        }
    }

    /** Back to the service list (keeps the list, drops the dump). */
    fun closeService() {
        loadJob?.cancel()
        searchJob?.cancel()
        update {
            it.copy(
                selectedService = null,
                selectedArgs = emptyList(),
                outputLines = emptyList(),
                outputTruncated = false,
                outputBytes = 0,
                outputLoading = false,
                searchQuery = "",
                matchIndices = emptyList(),
                currentMatchPosition = -1,
                batterystatsNote = false
            )
        }
    }

    // -- in-output search ------------------------------------------

    /**
     * Match scan on [Dispatchers.Default], debounced 200 ms: a
     * multi-megabyte dump must not block the main thread on every
     * keystroke. The newest query wins (older scans are cancelled).
     */
    fun setSearchQuery(query: String) {
        update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val lines = _uiState.value.outputLines
            val matches = withContext(Dispatchers.Default) {
                findTextMatches(lines, query)
            }
            // The dump may have changed while scanning; only apply
            // when the query is still the one that was scanned.
            if (_uiState.value.searchQuery != query) return@launch
            update {
                it.copy(
                    matchIndices = matches,
                    currentMatchPosition = if (matches.isEmpty()) -1 else 0
                )
            }
        }
    }

    fun jumpToNextMatch() {
        val state = _uiState.value
        if (state.matchIndices.isEmpty()) return
        val next = (state.currentMatchPosition + 1) % state.matchIndices.size
        update { it.copy(currentMatchPosition = next) }
    }

    fun jumpToPreviousMatch() {
        val state = _uiState.value
        if (state.matchIndices.isEmpty()) return
        val prev = if (state.currentMatchPosition <= 0) {
            state.matchIndices.size - 1
        } else {
            state.currentMatchPosition - 1
        }
        update { it.copy(currentMatchPosition = prev) }
    }

    // -- copy / export ---------------------------------------------

    /**
     * Text for the clipboard, or null when there is nothing safe
     * to copy: a selected match line is copied; otherwise the whole
     * dump is copied only when it fits in [COPY_MAX_CHARS] — a
     * multi-megabyte dump goes through Export instead (the screen
     * shows the reason). Copying is a screen job; this only
     * builds the text. The join runs on IO: the dump can be
     * megabytes, and no whole-output String work happens on the
     * main thread.
     */
    suspend fun copyText(): String? {
        val state = _uiState.value
        val current = state.currentMatchLine?.let { state.outputLines.getOrNull(it) }
        if (current != null) return current
        if (state.outputLines.isEmpty()) return null
        val whole = withContext(Dispatchers.IO) {
            state.outputLines.joinToString("\n")
        }
        if (whole.length > COPY_MAX_CHARS) {
            _events.emit(
                DumpsysEvent.ShowMessage(
                    "Output is too large to copy — export it instead"
                )
            )
            return null
        }
        return whole
    }

    /**
     * Export text for the open dump, with the warning header.
     * The join runs on IO (see [copyText]).
     */
    suspend fun exportText(): String? {
        val state = _uiState.value
        val service = state.selectedService ?: return null
        val text = withContext(Dispatchers.IO) {
            state.outputLines.joinToString("\n")
        }
        return buildDumpsysExportText(
            service = service,
            args = state.selectedArgs,
            truncated = state.outputTruncated,
            text = text
        )
    }

    fun exportFileName(): String? {
        val service = _uiState.value.selectedService ?: return null
        return "dumpsys-$service-${System.currentTimeMillis()}.txt"
    }

    // -- app picker ------------------------------------------------

    fun openAppPicker() {
        update { it.copy(showAppPicker = true, pickerLoading = true) }
        pickerJob?.cancel()
        pickerJob = viewModelScope.launch {
            val first = withContext(Dispatchers.IO) {
                runCatching {
                    appRepository.observeApps().first { it !is ResourceState.Loading }
                }.getOrNull()
            }
            when (first) {
                is ResourceState.Success -> update {
                    it.copy(
                        pickerApps = first.data.sortedBy { app -> app.name.lowercase() },
                        pickerLoading = false
                    )
                }
                is ResourceState.Error -> {
                    update {
                        it.copy(
                            pickerLoading = false,
                            showAppPicker = false,
                            pendingShortcut = null
                        )
                    }
                    _events.emit(DumpsysEvent.ShowMessage(first.message))
                }
                else -> update { it.copy(pickerLoading = false) }
            }
        }
    }

    fun dismissAppPicker() {
        pickerJob?.cancel()
        update { it.copy(showAppPicker = false, pendingShortcut = null) }
    }

    fun setPickerQuery(query: String) {
        update { it.copy(pickerQuery = query) }
    }

    /**
     * Runs the pending package shortcut for the picked app. The
     * command is built through [DumpsysShortcut.toCommand], which
     * validates it (package must be installed); a null result
     * means validation refused it and nothing is executed.
     */
    fun selectPackageForShortcut(app: AppRecord) {
        val shortcut = _uiState.value.pendingShortcut
        pickerJob?.cancel()
        update { it.copy(showAppPicker = false, pendingShortcut = null) }
        if (shortcut == null) return
        val command = shortcut.toCommand(
            packageName = app.packageName,
            packageExists = { pkg ->
                runCatching {
                    appContext.packageManager.getPackageInfo(pkg, 0)
                    true
                }.getOrDefault(false)
            }
        )
        if (command == null) {
            viewModelScope.launch {
                _events.emit(
                    DumpsysEvent.ShowMessage(
                        "Could not run ${shortcut.label} for ${app.name}"
                    )
                )
            }
            return
        }
        openDump(command.service, command.args, batterystatsNote = shortcut.summaryOnly)
    }

    override fun onCleared() {
        loadJob?.cancel()
        searchJob?.cancel()
        pickerJob?.cancel()
        super.onCleared()
    }

    companion object {
        /** In-output search debounce. */
        const val SEARCH_DEBOUNCE_MS: Long = 200L

        /** Largest dump the clipboard will take (else Export). */
        const val COPY_MAX_CHARS: Int = 100_000
    }

    class Factory(
        private val shell: PrivilegedShell,
        private val appRepository: AppRepository,
        private val context: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DumpsysViewModel(shell, appRepository, context) as T
        }
    }
}
