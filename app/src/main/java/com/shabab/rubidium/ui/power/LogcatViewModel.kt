package com.shabab.rubidium.ui.power

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.power.LogBuffer
import com.shabab.rubidium.data.power.LogFilter
import com.shabab.rubidium.data.power.LogFilterPresets
import com.shabab.rubidium.data.power.LogLevel
import com.shabab.rubidium.data.power.LogLine
import com.shabab.rubidium.data.power.LogRingBuffer
import com.shabab.rubidium.data.power.LogcatRepository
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W11.4 UI slice — Logcat viewer ViewModel.
 *
 * Static capture + refresh only: there is NO live stream (the AIDL
 * stream method was not built in W11.4). A snapshot is taken on
 * entry and on every manual Refresh; an optional auto-refresh
 * re-snapshots every [AUTO_REFRESH_INTERVAL_MS] while the screen
 * is visible, auto-refresh is on, and the view is not paused.
 *
 * Threading: the [LogRingBuffer] is NOT thread-safe, so every
 * access happens on [viewModelScope]'s (main) dispatcher only.
 * Parsing happens on IO inside the repository and only the parsed
 * list crosses back to the main thread. Filter text is debounced
 * 200 ms ([FILTER_DEBOUNCE_MS]) before the filtered list is
 * recomputed; the raw text fields update immediately so typing
 * never lags.
 *
 * First-use warning: [LogcatUiState.showWarning] is raised once
 * per ViewModel lifetime; acknowledgement is in-memory only
 * (no DataStore — no existing store fits a per-screen warning,
 * and the task forbids inventing one).
 */
enum class LogcatPreset(val label: String) {
    NONE("All"),
    CRASHES("Crashes"),
    ANR("ANR"),
    RUBIDIUM("Rubidium"),
    PACKAGE("App")
}

sealed interface LogcatEvent {
    data class ShowMessage(val message: String) : LogcatEvent
}

data class LogcatUiState(
    val buffer: LogBuffer = LogBuffer.MAIN,
    /** Filtered lines, oldest first (the list the screen renders). */
    val lines: List<LogLine> = emptyList(),
    /** Lines held in the ring buffer before filtering. */
    val totalLines: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,
    val minLevel: LogLevel = LogLevel.VERBOSE,
    val tagQuery: String = "",
    val messageQuery: String = "",
    val regexQuery: String = "",
    val regexError: String? = null,
    val preset: LogcatPreset = LogcatPreset.NONE,
    /** The app chosen for the PACKAGE preset (null otherwise). */
    val packageFilter: AppRecord? = null,
    /** Pids the current pid-based preset resolved to. */
    val packagePids: Set<Int> = emptySet(),
    val packageResolving: Boolean = false,
    val autoRefresh: Boolean = false,
    val paused: Boolean = false,
    val screenVisible: Boolean = false,
    /** Indices into [lines] the user tapped to select. */
    val selectedIndices: Set<Int> = emptySet(),
    val showClearConfirm: Boolean = false,
    val showWarning: Boolean = false,
    val warningAcknowledged: Boolean = false,
    val showAppPicker: Boolean = false,
    val pickerApps: List<AppRecord> = emptyList(),
    val pickerQuery: String = "",
    val pickerLoading: Boolean = false,
    val lastRefreshMillis: Long? = null
) {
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
}

class LogcatViewModel(
    private val repository: LogcatRepository,
    private val appRepository: AppRepository,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext
    private val ownPackageName: String = appContext.packageName

    private val _uiState = MutableStateFlow(LogcatUiState())
    val uiState: StateFlow<LogcatUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<LogcatEvent>()
    val events: SharedFlow<LogcatEvent> = _events.asSharedFlow()

    /**
     * The ring buffer. Confined to viewModelScope's dispatcher:
     * every read/write below runs on it (capture results are
     * parsed on IO and only the parsed list crosses over).
     */
    private val ringBuffer = LogRingBuffer()

    private var filterJob: Job? = null
    private var autoRefreshJob: Job? = null
    private var pickerJob: Job? = null
    private var captureJob: Job? = null

    private fun update(transform: (LogcatUiState) -> LogcatUiState) {
        _uiState.value = transform(_uiState.value)
    }

    // -- lifecycle -------------------------------------------------

    /**
     * Called by the screen on entry/dispose. Auto-refresh only
     * runs while the screen is composed; leaving the screen stops
     * all work (the loop job is cancelled, in-flight captures are
     * left to finish harmlessly — they only write state).
     */
    fun setScreenVisible(visible: Boolean) {
        update { it.copy(screenVisible = visible) }
        updateAutoRefreshLoop()
        if (visible) maybeShowWarning()
    }

    /** First snapshot when the screen opens with an empty buffer. */
    fun refreshIfEmpty() {
        if (ringBuffer.size == 0 && captureJob?.isActive != true) refresh()
    }

    private fun maybeShowWarning() {
        val state = _uiState.value
        if (!state.warningAcknowledged && !state.showWarning) {
            update { it.copy(showWarning = true) }
        }
    }

    fun acknowledgeWarning() {
        update { it.copy(showWarning = false, warningAcknowledged = true) }
    }

    // -- capture ---------------------------------------------------

    fun refresh() {
        if (captureJob?.isActive == true) return
        captureJob = viewModelScope.launch {
            update { it.copy(isLoading = true, error = null) }
            repository.capture(_uiState.value.buffer)
                .onSuccess { records ->
                    // Main dispatcher only: ring-buffer write.
                    ringBuffer.clear()
                    ringBuffer.addAll(records)
                    applyFilters()
                    update {
                        it.copy(
                            isLoading = false,
                            lastRefreshMillis = System.currentTimeMillis()
                        )
                    }
                }
                .onFailure { err ->
                    update {
                        it.copy(
                            isLoading = false,
                            error = err.message ?: "Could not read logs"
                        )
                    }
                    _events.emit(
                        LogcatEvent.ShowMessage(
                            err.message ?: "Could not read logs"
                        )
                    )
                }
        }
    }

    fun setBuffer(buffer: LogBuffer) {
        if (buffer == _uiState.value.buffer) return
        update { it.copy(buffer = buffer) }
        refresh()
    }

    // -- filters ---------------------------------------------------

    fun setMinLevel(level: LogLevel) {
        update { it.copy(minLevel = level) }
        applyFilters()
    }

    fun setTagQuery(query: String) {
        update { it.copy(tagQuery = query) }
        debounceFilters()
    }

    fun setMessageQuery(query: String) {
        update { it.copy(messageQuery = query) }
        debounceFilters()
    }

    /**
     * Validated with [LogFilter.validateMessageRegex]: an invalid
     * pattern sets [LogcatUiState.regexError] and applies NO regex
     * filter — it never throws, and the rest of the filters keep
     * working.
     */
    fun setRegexQuery(query: String) {
        val compiled = LogFilter.validateMessageRegex(query)
        val error = if (query.isNotBlank() && compiled == null) {
            "Invalid regex — check the pattern"
        } else {
            null
        }
        update { it.copy(regexQuery = query, regexError = error) }
        debounceFilters()
    }

    private fun debounceFilters() {
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            delay(FILTER_DEBOUNCE_MS)
            applyFilters()
        }
    }

    fun applyPreset(preset: LogcatPreset) {
        when (preset) {
            LogcatPreset.NONE -> {
                update {
                    it.copy(
                        preset = LogcatPreset.NONE,
                        packageFilter = null,
                        packagePids = emptySet()
                    )
                }
                applyFilters()
            }
            LogcatPreset.CRASHES, LogcatPreset.ANR -> {
                update {
                    it.copy(
                        preset = preset,
                        packageFilter = null,
                        packagePids = emptySet()
                    )
                }
                applyFilters()
            }
            LogcatPreset.RUBIDIUM -> {
                update { it.copy(preset = LogcatPreset.RUBIDIUM, packageResolving = true) }
                resolvePidsForPreset(ownPackageName, label = "Rubidium")
            }
            LogcatPreset.PACKAGE -> openAppPicker()
        }
    }

    /**
     * Re-resolves pids on EVERY apply: pids change on process
     * restart, so a cached pid would silently filter out the
     * restarted process's lines.
     */
    private fun resolvePidsForPreset(packageName: String, label: String) {
        viewModelScope.launch {
            repository.resolvePids(packageName)
                .onSuccess { pids ->
                    update {
                        it.copy(
                            packagePids = pids.toSet(),
                            packageResolving = false
                        )
                    }
                    if (pids.isEmpty()) {
                        _events.emit(
                            LogcatEvent.ShowMessage("$label is not running")
                        )
                    }
                    applyFilters()
                }
                .onFailure { err ->
                    update { it.copy(packageResolving = false) }
                    _events.emit(
                        LogcatEvent.ShowMessage(
                            err.message ?: "Could not find $label"
                        )
                    )
                    applyFilters()
                }
        }
    }

    fun clearPreset() = applyPreset(LogcatPreset.NONE)

    /**
     * Builds the effective filter: the preset contributes its
     * base (crashesOnly / anrOnly / pids, and the stricter of the
     * two min-levels), the manual fields AND on top of it.
     */
    private fun buildFilter(state: LogcatUiState): LogFilter {
        val base = when (state.preset) {
            LogcatPreset.CRASHES -> LogFilterPresets.crashes()
            LogcatPreset.ANR -> LogFilterPresets.anr()
            LogcatPreset.RUBIDIUM, LogcatPreset.PACKAGE ->
                LogFilter(pids = state.packagePids)
            LogcatPreset.NONE -> LogFilter()
        }
        val minLevel = if (state.minLevel.severity >= base.minLevel.severity) {
            state.minLevel
        } else {
            base.minLevel
        }
        return LogFilter(
            minLevel = minLevel,
            tagContains = state.tagQuery.takeIf { it.isNotBlank() },
            messageContains = state.messageQuery.takeIf { it.isNotBlank() },
            messageRegex = LogFilter.validateMessageRegex(state.regexQuery),
            pids = base.pids,
            crashesOnly = base.crashesOnly,
            anrOnly = base.anrOnly
        )
    }

    /** Main dispatcher only: reads the ring buffer + writes state. */
    private fun applyFilters() {
        val state = _uiState.value
        val filter = buildFilter(state)
        val snapshot = ringBuffer.snapshot()
        val filtered = snapshot.filter { line -> filter.matches(line) }
        update {
            it.copy(
                lines = filtered,
                totalLines = snapshot.size,
                // Selection refers to filtered indices; a re-filter
                // can only shrink the list, so drop stale indices.
                selectedIndices = it.selectedIndices.filter { idx ->
                    idx < filtered.size
                }.toSet()
            )
        }
    }

    // -- auto-refresh / pause --------------------------------------

    fun setAutoRefresh(enabled: Boolean) {
        update { it.copy(autoRefresh = enabled) }
        updateAutoRefreshLoop()
    }

    /** Pause freezes the auto-refresh loop (manual Refresh still works). */
    fun setPaused(paused: Boolean) {
        update { it.copy(paused = paused) }
        updateAutoRefreshLoop()
    }

    private fun updateAutoRefreshLoop() {
        val state = _uiState.value
        autoRefreshJob?.cancel()
        autoRefreshJob = null
        if (!state.screenVisible || !state.autoRefresh || state.paused) return
        autoRefreshJob = viewModelScope.launch {
            while (isActive) {
                delay(AUTO_REFRESH_INTERVAL_MS)
                if (!isActive) break
                // Skip a tick while a capture is already running
                // rather than queueing snapshots.
                if (captureJob?.isActive != true) refresh()
            }
        }
    }

    // -- selection / copy / export ---------------------------------

    fun toggleSelected(index: Int) {
        update {
            val next = it.selectedIndices.toMutableSet()
            if (index in next) next -= index else next += index
            it.copy(selectedIndices = next)
        }
    }

    fun clearSelection() {
        update { it.copy(selectedIndices = emptySet()) }
    }

    /**
     * The selected lines as export-format text, or null when
     * nothing is selected (the screen then tells the user to tap
     * a line first). Copying is a screen job (ClipboardManager);
     * this only builds the text. The join runs on IO: a
     * select-all can hold 5000 lines, and no whole-text build
     * happens on the main thread.
     */
    suspend fun selectedText(): String? {
        val state = _uiState.value
        if (state.selectedIndices.isEmpty()) return null
        val selected = state.selectedIndices.sorted()
            .mapNotNull { state.lines.getOrNull(it) }
        if (selected.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            selected.joinToString("\n") { LogcatRepository.formatLogLine(it) }
        }
    }

    /**
     * Export text for the whole buffer (last 5000 lines), with the
     * warning header. The snapshot is taken on the main thread
     * (ring-buffer confinement); the text build runs on IO.
     */
    suspend fun exportText(): String {
        val snapshot = ringBuffer.snapshot()
        return withContext(Dispatchers.IO) {
            LogcatRepository.buildExportText(snapshot)
        }
    }

    fun exportFileName(): String {
        val buffer = _uiState.value.buffer.bufferName
        return "logcat-$buffer-${System.currentTimeMillis()}.txt"
    }

    // -- clear -----------------------------------------------------

    fun requestClear() {
        update { it.copy(showClearConfirm = true) }
    }

    fun dismissClearConfirm() {
        update { it.copy(showClearConfirm = false) }
    }

    /**
     * `logcat -c` via the repository (audit-logged by the shell).
     * On success the ring buffer is emptied too; on failure the
     * buffer is left untouched and the reason is shown.
     */
    fun confirmClear() {
        update { it.copy(showClearConfirm = false) }
        viewModelScope.launch {
            repository.clear()
                .onSuccess {
                    ringBuffer.clear()
                    applyFilters()
                    _events.emit(LogcatEvent.ShowMessage("Log buffer cleared"))
                }
                .onFailure { err ->
                    _events.emit(
                        LogcatEvent.ShowMessage(
                            err.message ?: "Could not clear the log buffer"
                        )
                    )
                }
        }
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
                    update { it.copy(pickerLoading = false, showAppPicker = false) }
                    _events.emit(LogcatEvent.ShowMessage(first.message))
                }
                else -> update { it.copy(pickerLoading = false) }
            }
        }
    }

    fun dismissAppPicker() {
        pickerJob?.cancel()
        // Closing the picker without choosing cancels the PACKAGE
        // preset application (unless an app was already chosen).
        update {
            val preset = if (it.packageFilter == null) {
                LogcatPreset.NONE
            } else {
                it.preset
            }
            it.copy(showAppPicker = false, preset = preset)
        }
    }

    fun setPickerQuery(query: String) {
        update { it.copy(pickerQuery = query) }
    }

    fun selectPackage(app: AppRecord) {
        pickerJob?.cancel()
        update {
            it.copy(
                showAppPicker = false,
                preset = LogcatPreset.PACKAGE,
                packageFilter = app,
                packageResolving = true
            )
        }
        resolvePidsForPreset(app.packageName, label = app.name)
    }

    override fun onCleared() {
        filterJob?.cancel()
        autoRefreshJob?.cancel()
        pickerJob?.cancel()
        captureJob?.cancel()
        super.onCleared()
    }

    companion object {
        /** Filter text debounce (W11.4 prompt: 200 ms). */
        const val FILTER_DEBOUNCE_MS: Long = 200L

        /** Auto-refresh interval (prompt: every 3 s, default OFF). */
        const val AUTO_REFRESH_INTERVAL_MS: Long = 3_000L
    }

    class Factory(
        private val repository: LogcatRepository,
        private val appRepository: AppRepository,
        private val context: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LogcatViewModel(repository, appRepository, context) as T
        }
    }
}
