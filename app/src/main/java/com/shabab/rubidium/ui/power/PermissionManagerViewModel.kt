package com.shabab.rubidium.ui.power

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.AppOpsMode
import com.shabab.rubidium.data.power.AppOpsRow
import com.shabab.rubidium.data.power.AutoRevertTimer
import com.shabab.rubidium.data.power.PermissionManagerRepository
import com.shabab.rubidium.data.power.PermissionRow
import com.shabab.rubidium.data.power.PowerLogRepository
import com.shabab.rubidium.data.power.PrivilegedShell
import com.shabab.rubidium.data.power.ResetAction
import com.shabab.rubidium.data.power.SecureSettingWrite
import com.shabab.rubidium.data.power.SecureSettingsPlanner
import com.shabab.rubidium.data.power.TogglesRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Power UI slice — Permission manager (W11.3): Permissions |
 * AppOps | Toggles.
 *
 * Mirrors the Freezer/Debloater ViewModels: the app list comes
 * from [AppRepository.observeApps], per-tab data lives in a
 * [MutableStateFlow] transient combined with the apps flow (two
 * flows — the VM-bundled coroutines jar only ships combine
 * overloads up to five), one-shot messages go through a
 * [SharedFlow], and Undo follows the Freezer pattern (the event
 * carries the [AllowedCommand]s; the screen calls [executeUndo]).
 *
 * Auto-revert: applying a density/size change starts an
 * [AutoRevertTimer] (15 s, [com.shabab.rubidium.data.power.AUTO_REVERT_AFTER_MS])
 * plus a 1 s ticker that drives the countdown in the dialog. The
 * revert itself runs under [NonCancellable] so leaving the screen
 * cannot cancel it mid-flight — [onScreenLeft] (called from the
 * screen's `DisposableEffect.onDispose`) reverts immediately when
 * the screen is left without confirming, so no pending revert is
 * ever left dangling. If the process dies inside the 15 s window
 * the override persists (a BootReceiver would be needed for full
 * safety — out of scope, noted in the slice report).
 */
enum class PermManTab(val label: String) {
    PERMISSIONS("Permissions"),
    APP_OPS("AppOps"),
    TOGGLES("Toggles")
}

sealed interface PermissionManagerEvent {
    data class ShowMessage(val message: String) : PermissionManagerEvent

    /**
     * The screen shows this as an Undo snackbar; tapping Undo
     * calls [PermissionManagerViewModel.executeUndo] with
     * [undoCommands]. For AppOps the command restores the mode
     * captured BEFORE the change (in-memory only — the AppOpsSet
     * `power_log` row carries no undo, so History Restore cannot
     * restore AppOps rows).
     */
    data class ShowUndo(val message: String, val undoCommands: List<AllowedCommand>) :
        PermissionManagerEvent
}

/** What the confirm dialog is asking about. */
sealed class PendingConfirm {
    data class PermissionChange(
        val pkg: String,
        val perm: String,
        val grant: Boolean,
        val appName: String
    ) : PendingConfirm()

    data class AppOpsChange(
        val pkg: String,
        val op: String,
        val newMode: AppOpsMode,
        val previousMode: AppOpsMode,
        val appName: String
    ) : PendingConfirm()

    data object GrantWriteSecure : PendingConfirm()
    data object ResetAll : PendingConfirm()
}

/** A density/size change waiting for "Keep this setting?". */
data class PendingDisplayChange(
    val label: String,
    val secondsLeft: Int,
    val revert: AllowedCommand
)

private data class PermManTransient(
    val selectedPackage: String? = null,
    val query: String = "",
    val permissions: List<PermissionRow> = emptyList(),
    val permissionsLoading: Boolean = false,
    val permissionsError: String? = null,
    /** True when the fixed-flag reader failed for the selected app. */
    val flagsUnknown: Boolean = false,
    val appOps: List<AppOpsRow> = emptyList(),
    val appOpsLoading: Boolean = false,
    val appOpsError: String? = null,
    val overview: Map<String, List<String>> = emptyMap(),
    val overviewLoading: Boolean = false,
    val overviewError: String? = null,
    val overviewLoaded: Boolean = false,
    val toggles: TogglesRead? = null,
    val togglesLoading: Boolean = false,
    val pendingConfirm: PendingConfirm? = null,
    val pendingDisplayChange: PendingDisplayChange? = null,
    /** A change exec is in flight — row buttons disable. */
    val busy: Boolean = false
)

data class PermissionManagerUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    val selectedPackage: String? = null,
    val query: String = "",
    val permissions: List<PermissionRow> = emptyList(),
    val permissionsLoading: Boolean = false,
    val permissionsError: String? = null,
    val flagsUnknown: Boolean = false,
    val appOps: List<AppOpsRow> = emptyList(),
    val appOpsLoading: Boolean = false,
    val appOpsError: String? = null,
    val overview: Map<String, List<String>> = emptyMap(),
    val overviewLoading: Boolean = false,
    val overviewError: String? = null,
    val overviewLoaded: Boolean = false,
    val toggles: TogglesRead? = null,
    val togglesLoading: Boolean = false,
    val pendingConfirm: PendingConfirm? = null,
    val pendingDisplayChange: PendingDisplayChange? = null,
    val busy: Boolean = false
) {
    val apps: List<AppRecord>
        get() = (appsState as? ResourceState.Success)?.data ?: emptyList()

    /** Apps after the picker search text (name or package, case-insensitive). */
    val filteredApps: List<AppRecord>
        get() {
            val q = query.trim()
            if (q.isEmpty()) return apps
            return apps.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
        }

    val selectedApp: AppRecord?
        get() = selectedPackage?.let { pkg -> apps.firstOrNull { it.packageName == pkg } }
}

class PermissionManagerViewModel(
    context: Context,
    private val appRepository: AppRepository,
    privilegedShell: PrivilegedShell,
    powerLogRepository: PowerLogRepository
) : ViewModel() {

    private val appContext = context.applicationContext
    private val repository = PermissionManagerRepository(
        appContext,
        privilegedShell,
        powerLogRepository,
        appRepository
    )

    private val transient = MutableStateFlow(PermManTransient())

    private val _events = MutableSharedFlow<PermissionManagerEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<PermissionManagerEvent> = _events.asSharedFlow()

    private var loadJob: Job? = null
    private var overviewJob: Job? = null
    private var togglesJob: Job? = null
    private var tickerJob: Job? = null

    private val autoRevertTimer = AutoRevertTimer { System.currentTimeMillis() }

    /** The revert command of the unconfirmed display change, if any. */
    private var pendingDisplayRevert: AllowedCommand? = null

    val uiState: StateFlow<PermissionManagerUiState> = combine(
        repository.observeApps(),
        transient
    ) { apps, trans ->
        // A selection never keeps a package that vanished from the list.
        val validSelected = trans.selectedPackage?.takeIf { pkg ->
            ((apps as? ResourceState.Success)?.data ?: emptyList())
                .any { it.packageName == pkg }
        }
        PermissionManagerUiState(
            appsState = apps,
            selectedPackage = validSelected,
            query = trans.query,
            permissions = if (validSelected == null) emptyList() else trans.permissions,
            permissionsLoading = trans.permissionsLoading,
            permissionsError = trans.permissionsError,
            flagsUnknown = trans.flagsUnknown,
            appOps = if (validSelected == null) emptyList() else trans.appOps,
            appOpsLoading = trans.appOpsLoading,
            appOpsError = trans.appOpsError,
            overview = trans.overview,
            overviewLoading = trans.overviewLoading,
            overviewError = trans.overviewError,
            overviewLoaded = trans.overviewLoaded,
            toggles = trans.toggles,
            togglesLoading = trans.togglesLoading,
            pendingConfirm = trans.pendingConfirm,
            pendingDisplayChange = trans.pendingDisplayChange,
            busy = trans.busy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PermissionManagerUiState()
    )

    // ---- picker ----

    fun setQuery(query: String) {
        transient.value = transient.value.copy(query = query)
    }

    fun selectApp(pkg: String) {
        if (transient.value.selectedPackage == pkg) return
        transient.value = transient.value.copy(
            selectedPackage = pkg,
            permissions = emptyList(),
            permissionsError = null,
            flagsUnknown = false,
            appOps = emptyList(),
            appOpsError = null
        )
        reloadSelectedApp()
    }

    /** Re-reads permissions + AppOps for the selected app. */
    fun reloadSelectedApp() {
        val pkg = transient.value.selectedPackage ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            transient.value = transient.value.copy(
                permissionsLoading = true,
                appOpsLoading = true
            )
            val perms = repository.loadPermissions(pkg)
            val ops = repository.loadAppOps(pkg)
            transient.value = transient.value.copy(
                permissionsLoading = false,
                appOpsLoading = false,
                permissions = perms.getOrElse { emptyList() },
                permissionsError = perms.exceptionOrNull()?.message,
                flagsUnknown = perms.getOrNull()
                    ?.any { it.flagsSource == com.shabab.rubidium.data.power.PermissionFlagsSource.UNKNOWN }
                    ?: false,
                appOps = ops.getOrElse { emptyList() },
                appOpsError = ops.exceptionOrNull()?.message
            )
        }
    }

    // ---- AppOps overview ----

    /** Loads the cross-app overview once (AppOps tab first shown). */
    fun onAppOpsTabShown() {
        if (transient.value.overviewLoaded || transient.value.overviewLoading) return
        refreshOverview()
    }

    fun refreshOverview() {
        overviewJob?.cancel()
        overviewJob = viewModelScope.launch {
            transient.value = transient.value.copy(overviewLoading = true, overviewError = null)
            val result = repository.loadCrossAppOverview()
            transient.value = transient.value.copy(
                overviewLoading = false,
                overviewLoaded = result.isSuccess,
                overview = result.getOrNull()?.results ?: transient.value.overview,
                overviewError = result.exceptionOrNull()?.message
                    ?: result.getOrNull()?.errors?.entries
                        ?.joinToString("; ") { (op, msg) -> "$op: $msg" }
                        ?.takeIf { it.isNotEmpty() }
            )
        }
    }

    // ---- Permissions / AppOps changes (confirm → exec → Undo) ----

    fun requestPermissionChange(row: PermissionRow, grant: Boolean) {
        val pkg = transient.value.selectedPackage ?: return
        val appName = uiState.value.selectedApp?.name ?: pkg
        transient.value = transient.value.copy(
            pendingConfirm = PendingConfirm.PermissionChange(pkg, row.name, grant, appName)
        )
    }

    fun requestAppOpsChange(row: AppOpsRow, newMode: AppOpsMode) {
        val pkg = transient.value.selectedPackage ?: return
        if (newMode == row.mode) return
        val appName = uiState.value.selectedApp?.name ?: pkg
        transient.value = transient.value.copy(
            pendingConfirm = PendingConfirm.AppOpsChange(pkg, row.op, newMode, row.mode, appName)
        )
    }

    fun dismissPendingConfirm() {
        transient.value = transient.value.copy(pendingConfirm = null)
    }

    fun confirmPending() {
        val pending = transient.value.pendingConfirm ?: return
        transient.value = transient.value.copy(pendingConfirm = null, busy = true)
        viewModelScope.launch {
            try {
                when (pending) {
                    is PendingConfirm.PermissionChange -> {
                        val result = repository.setPermission(pending.pkg, pending.perm, pending.grant)
                        result
                            .onSuccess {
                                val verb = if (pending.grant) "granted" else "revoked"
                                val undo = if (pending.grant) {
                                    AllowedCommand.PmRevoke(pending.pkg, pending.perm)
                                } else {
                                    AllowedCommand.PmGrant(pending.pkg, pending.perm)
                                }
                                _events.emit(
                                    PermissionManagerEvent.ShowUndo(
                                        "${pending.perm} $verb for ${pending.appName}",
                                        listOf(undo)
                                    )
                                )
                                reloadSelectedApp()
                            }
                            .onFailure { _events.emit(PermissionManagerEvent.ShowMessage(it.message ?: "Change failed")) }
                    }
                    is PendingConfirm.AppOpsChange -> {
                        val result = repository.setAppOps(
                            pending.pkg, pending.op, pending.newMode.modeName
                        )
                        result
                            .onSuccess {
                                // Previous mode captured BEFORE the change:
                                // the undo restores it (in-memory only).
                                val undo = AllowedCommand.AppOpsSet(
                                    pending.pkg, pending.op, pending.previousMode.modeName
                                )
                                _events.emit(
                                    PermissionManagerEvent.ShowUndo(
                                        "${pending.op} set to ${pending.newMode.modeName} for ${pending.appName}",
                                        listOf(undo)
                                    )
                                )
                                reloadSelectedApp()
                                if (transient.value.overviewLoaded) refreshOverview()
                            }
                            .onFailure { _events.emit(PermissionManagerEvent.ShowMessage(it.message ?: "Change failed")) }
                    }
                    is PendingConfirm.GrantWriteSecure -> {
                        val result = repository.grantSelfWriteSecure()
                        result
                            .onSuccess {
                                refreshToggles()
                                _events.emit(
                                    PermissionManagerEvent.ShowMessage(
                                        "Access granted — the toggles below are live now"
                                    )
                                )
                            }
                            .onFailure {
                                _events.emit(
                                    PermissionManagerEvent.ShowMessage(
                                        "Grant failed: ${it.message}"
                                    )
                                )
                            }
                    }
                    is PendingConfirm.ResetAll -> resetAllNow()
                }
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    /** Runs the Undo snackbar's commands, then re-reads the affected tab. */
    fun executeUndo(commands: List<AllowedCommand>) {
        if (commands.isEmpty()) return
        transient.value = transient.value.copy(busy = true)
        viewModelScope.launch {
            try {
                var firstFailure: String? = null
                for (command in commands) {
                    repository.execDisplayCommand(command)
                        .onFailure { firstFailure = firstFailure ?: it.message }
                }
                if (firstFailure == null) {
                    _events.emit(PermissionManagerEvent.ShowMessage("Undone"))
                } else {
                    _events.emit(PermissionManagerEvent.ShowMessage("Undo failed: $firstFailure"))
                }
                reloadSelectedApp()
                if (transient.value.overviewLoaded) refreshOverview()
                if (transient.value.toggles != null) refreshToggles()
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    // ---- Toggles tab ----

    fun refreshToggles() {
        togglesJob?.cancel()
        togglesJob = viewModelScope.launch {
            transient.value = transient.value.copy(togglesLoading = true)
            val read = withContext(Dispatchers.IO) { repository.readToggles() }
            transient.value = transient.value.copy(togglesLoading = false, toggles = read)
        }
    }

    fun requestGrantWriteSecure() {
        transient.value = transient.value.copy(pendingConfirm = PendingConfirm.GrantWriteSecure)
    }

    private fun writeToggle(
        write: SecureSettingWrite,
        successMessage: String
    ) {
        transient.value = transient.value.copy(busy = true)
        viewModelScope.launch {
            try {
                repository.writeSetting(write)
                    .onSuccess {
                        refreshToggles()
                        _events.emit(PermissionManagerEvent.ShowMessage(successMessage))
                    }
                    .onFailure {
                        _events.emit(
                            PermissionManagerEvent.ShowMessage(
                                "Could not change this setting: ${it.message}"
                            )
                        )
                    }
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    fun setAnimationScale(key: String, value: Float) {
        writeToggle(
            SecureSettingWrite(
                com.shabab.rubidium.data.power.SettingsTable.GLOBAL, key, value.toString()
            ),
            "Animation scale set to $value"
        )
    }

    fun setShowTouches(enabled: Boolean) {
        writeToggle(
            SecureSettingWrite(
                com.shabab.rubidium.data.power.SettingsTable.SYSTEM,
                SecureSettingsPlanner.KEY_SHOW_TOUCHES,
                if (enabled) "1" else "0"
            ),
            if (enabled) "Show touches on" else "Show touches off"
        )
    }

    fun setPointerLocation(enabled: Boolean) {
        writeToggle(
            SecureSettingWrite(
                com.shabab.rubidium.data.power.SettingsTable.SYSTEM,
                SecureSettingsPlanner.KEY_POINTER_LOCATION,
                if (enabled) "1" else "0"
            ),
            if (enabled) "Pointer location on" else "Pointer location off"
        )
    }

    fun setStayAwake(enabled: Boolean) {
        writeToggle(
            SecureSettingWrite(
                com.shabab.rubidium.data.power.SettingsTable.GLOBAL,
                SecureSettingsPlanner.KEY_STAY_ON_WHILE_PLUGGED_IN,
                if (enabled) SecureSettingsPlanner.STAY_AWAKE_ALL.toString()
                else SecureSettingsPlanner.STAY_AWAKE_OFF.toString()
            ),
            if (enabled) "Stay awake while charging on" else "Stay awake off"
        )
    }

    /** Per-toggle "Reset to default" (planner's own reset action). */
    fun resetSetting(key: String) {
        val action = SecureSettingsPlanner.defaultResetActionFor(key) ?: return
        transient.value = transient.value.copy(busy = true)
        viewModelScope.launch {
            try {
                when (action) {
                    is ResetAction.WriteSetting -> {
                        repository.writeSetting(action.write)
                            .onSuccess {
                                refreshToggles()
                                _events.emit(PermissionManagerEvent.ShowMessage("Reset to default"))
                            }
                            .onFailure {
                                _events.emit(
                                    PermissionManagerEvent.ShowMessage(
                                        "Could not reset: ${it.message}"
                                    )
                                )
                            }
                    }
                    is ResetAction.RunCommand -> {
                        repository.execDisplayCommand(action.command)
                            .onSuccess {
                                refreshToggles()
                                _events.emit(PermissionManagerEvent.ShowMessage("Reset to default"))
                            }
                            .onFailure {
                                _events.emit(
                                    PermissionManagerEvent.ShowMessage(
                                        "Could not reset: ${it.message}"
                                    )
                                )
                            }
                    }
                }
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    fun requestResetAll() {
        transient.value = transient.value.copy(pendingConfirm = PendingConfirm.ResetAll)
    }

    private suspend fun resetAllNow() {
        val snapshot = transient.value.toggles?.snapshot
        if (snapshot == null) {
            _events.emit(PermissionManagerEvent.ShowMessage("Could not read the current settings — try again"))
            return
        }
        val result = repository.resetAll(snapshot)
        result
            .onSuccess { outcome ->
                refreshToggles()
                val message = buildString {
                    append("Reset all: ${outcome.succeeded} of ${outcome.attempted} changes applied")
                    if (outcome.failures.isNotEmpty()) {
                        append(" — failed: ${outcome.failures.joinToString("; ")}")
                    }
                    if (outcome.unknownKeys.isNotEmpty()) {
                        append(" (could not read: ${outcome.unknownKeys.joinToString(", ")})")
                    }
                }
                _events.emit(PermissionManagerEvent.ShowMessage(message))
            }
            .onFailure {
                _events.emit(
                    PermissionManagerEvent.ShowMessage("Reset all failed: ${it.message}")
                )
            }
    }

    // ---- Density / size + 15 s auto-revert ----

    /** Applies a density change of [percentDelta]% (e.g. -10 / +10) with auto-revert. */
    fun applyDensityPercent(percentDelta: Int) {
        val toggles = transient.value.toggles ?: return
        val current = toggles.currentDensityDpi
        if (current <= 0) {
            viewModelScope.launch {
                _events.emit(PermissionManagerEvent.ShowMessage("Could not read the current density"))
            }
            return
        }
        val requested = current * (100 + percentDelta) / 100
        transient.value = transient.value.copy(busy = true)
        viewModelScope.launch {
            try {
                repository.applyDensity(requested, current)
                    .onSuccess { plan ->
                        startAutoRevert(
                            revert = plan.revert,
                            label = "Density $requested dpi",
                            timeoutMs = plan.autoRevertAfterMs
                        )
                    }
                    .onFailure {
                        _events.emit(PermissionManagerEvent.ShowMessage(it.message ?: "Density change failed"))
                    }
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    /** Applies a size change of [percentDelta]% on both dimensions with auto-revert. */
    fun applySizePercent(percentDelta: Int) {
        val toggles = transient.value.toggles ?: return
        val (currentWidth, currentHeight) = toggles.currentSizePx
        if (currentWidth <= 0 || currentHeight <= 0) {
            viewModelScope.launch {
                _events.emit(PermissionManagerEvent.ShowMessage("Could not read the current screen size"))
            }
            return
        }
        val requestedWidth = currentWidth * (100 + percentDelta) / 100
        val requestedHeight = currentHeight * (100 + percentDelta) / 100
        transient.value = transient.value.copy(busy = true)
        viewModelScope.launch {
            try {
                repository.applySize(requestedWidth, requestedHeight, currentWidth, currentHeight)
                    .onSuccess { plan ->
                        startAutoRevert(
                            revert = plan.revert,
                            label = "Size ${requestedWidth}x$requestedHeight",
                            timeoutMs = plan.autoRevertAfterMs
                        )
                    }
                    .onFailure {
                        _events.emit(PermissionManagerEvent.ShowMessage(it.message ?: "Size change failed"))
                    }
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    fun resetDensity() {
        transient.value = transient.value.copy(busy = true)
        viewModelScope.launch {
            try {
                repository.resetDensity()
                    .onSuccess {
                        refreshToggles()
                        _events.emit(PermissionManagerEvent.ShowMessage("Density reset to default"))
                    }
                    .onFailure {
                        _events.emit(PermissionManagerEvent.ShowMessage("Could not reset density: ${it.message}"))
                    }
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    fun resetSize() {
        transient.value = transient.value.copy(busy = true)
        viewModelScope.launch {
            try {
                repository.resetSize()
                    .onSuccess {
                        refreshToggles()
                        _events.emit(PermissionManagerEvent.ShowMessage("Size reset to default"))
                    }
                    .onFailure {
                        _events.emit(PermissionManagerEvent.ShowMessage("Could not reset size: ${it.message}"))
                    }
            } finally {
                transient.value = transient.value.copy(busy = false)
            }
        }
    }

    /** "Keep this setting?" — the change stands, the timer is gone. */
    fun confirmDisplayChange() {
        val pending = transient.value.pendingDisplayChange ?: return
        cancelAutoRevertJobs()
        pendingDisplayRevert = null
        transient.value = transient.value.copy(pendingDisplayChange = null)
        viewModelScope.launch {
            _events.emit(PermissionManagerEvent.ShowMessage("Kept ${pending.label}"))
        }
    }

    /** Dialog dismissed / Back — revert right now instead of at the deadline. */
    fun cancelDisplayChange() {
        revertDisplayChangeNow("Change not kept")
    }

    /**
     * Called from the screen's `DisposableEffect.onDispose`: if a
     * display change is still unconfirmed, revert it immediately —
     * never leave a pending density revert dangling.
     */
    fun onScreenLeft() {
        if (pendingDisplayRevert != null) {
            revertDisplayChangeNow("Display change reverted — the screen was left without confirming it")
        }
    }

    override fun onCleared() {
        // Stop the countdown; the revert itself is the screen's
        // onDispose job (onScreenLeft) — by the time the ViewModel
        // is cleared that has already run or the process is gone.
        cancelAutoRevertJobs()
        super.onCleared()
    }

    private fun startAutoRevert(revert: AllowedCommand, label: String, timeoutMs: Long) {
        cancelAutoRevertJobs()
        pendingDisplayRevert = revert
        autoRevertTimer.start(timeoutMs)
        transient.value = transient.value.copy(
            pendingDisplayChange = PendingDisplayChange(
                label = label,
                secondsLeft = (timeoutMs / 1_000L).toInt(),
                revert = revert
            )
        )
        tickerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                val remaining = autoRevertTimer.remainingMs() ?: break
                if (remaining <= 0L) {
                    revertDisplayChangeNow("Auto-reverted $label after 15 s")
                    break
                }
                val secondsLeft = ((remaining + 999L) / 1_000L).toInt()
                transient.value = transient.value.copy(
                    pendingDisplayChange = transient.value.pendingDisplayChange
                        ?.copy(secondsLeft = secondsLeft)
                )
            }
        }
    }

    private fun revertDisplayChangeNow(message: String) {
        val revert = pendingDisplayRevert ?: return
        cancelAutoRevertJobs()
        pendingDisplayRevert = null
        transient.value = transient.value.copy(pendingDisplayChange = null)
        // NonCancellable: leaving the screen (which cancels
        // viewModelScope) must not cancel the revert mid-flight.
        viewModelScope.launch {
            withContext(NonCancellable) {
                repository.execDisplayCommand(revert)
            }
            if (transient.value.toggles != null) refreshToggles()
            _events.emit(PermissionManagerEvent.ShowMessage(message))
        }
    }

    private fun cancelAutoRevertJobs() {
        tickerJob?.cancel()
        tickerJob = null
        autoRevertTimer.cancel()
    }

    class Factory(
        private val context: Context,
        private val appRepository: AppRepository,
        private val privilegedShell: PrivilegedShell,
        private val powerLogRepository: PowerLogRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PermissionManagerViewModel(
                context,
                appRepository,
                privilegedShell,
                powerLogRepository
            ) as T
        }
    }
}
