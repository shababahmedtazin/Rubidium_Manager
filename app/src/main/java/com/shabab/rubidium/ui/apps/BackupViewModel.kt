package com.shabab.rubidium.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupDestinationState
import com.shabab.rubidium.data.model.BackupFrequency
import com.shabab.rubidium.data.model.BackupProgressState
import com.shabab.rubidium.data.model.BackupUndoToken
import com.shabab.rubidium.data.model.ResourceState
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

enum class BackupTab(val label: String) {
    BACKUP("Backup"),
    RESTORE("Restore")
}

sealed interface BackupEvent {
    data class ShowMessage(val message: String) : BackupEvent
    data class ShowUndo(val message: String, val token: BackupUndoToken) : BackupEvent
    /** W10.2 — share a backup's base.apk (FileProvider URIs). */
    data class ShareBackup(val uris: List<android.net.Uri>, val fileNames: List<String>) :
        BackupEvent
}

data class BackupUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    val backupsState: ResourceState<List<AppBackupRecord>> = ResourceState.Loading,
    val schedule: AutoBackupSchedule = AutoBackupSchedule(),
    val selectedTab: BackupTab = BackupTab.BACKUP,
    val checkedPackages: Set<String> = emptySet(),
    val apkOnly: Boolean = false,
    val includeSplits: Boolean = true,
    /** W10.2 — the picked backup folder (SAF tree or plain path). */
    val destination: BackupDestinationState = BackupDestinationState(),
    /** W10.2 — last folder-validation failure, or null when valid/unchecked. */
    val destinationError: String? = null,
    val progress: BackupProgressState? = null,
    val pendingDeleteBackup: AppBackupRecord? = null
) {
    val userApps: List<AppRecord>
        get() = ((appsState as? ResourceState.Success)?.data ?: emptyList()).filter { !it.isSystem }

    val backups: List<AppBackupRecord>
        get() = (backupsState as? ResourceState.Success)?.data ?: emptyList()

    val selectedBytes: Long
        get() = userApps
            .filter { it.packageName in checkedPackages }
            .sumOf { app ->
                if (includeSplits) app.apkSizeBytes + (app.apkSizeBytes * 0.25).toLong() else app.apkSizeBytes
            }
}

private data class BackupTransient(
    val tab: BackupTab = BackupTab.BACKUP,
    val checkedPackages: Set<String> = emptySet(),
    val apkOnly: Boolean = false,
    val includeSplits: Boolean = true,
    val destinationError: String? = null,
    val progress: BackupProgressState? = null,
    val pendingDeleteBackup: AppBackupRecord? = null
)

class BackupViewModel(
    private val repository: AppRepository,
    preselectedPackages: List<String> = emptyList()
) : ViewModel() {

    private val transient = MutableStateFlow(
        BackupTransient(
            checkedPackages = if (preselectedPackages.isNotEmpty()) {
                preselectedPackages.toSet()
            } else {
                setOf(
                    "org.thoughtcrime.securesms",
                    "com.spotify.music",
                    "org.mozilla.fenix",
                    "md.obsidian",
                    "com.discord",
                    "org.videolan.vlc",
                    "com.whatsapp",
                    "org.telegram.messenger",
                    "ch.protonmail.android",
                    "com.duolingo",
                    "com.termux",
                    "com.onepassword.android"
                )
            }
        )
    )
    private val _events = MutableSharedFlow<BackupEvent>()
    val events: SharedFlow<BackupEvent> = _events.asSharedFlow()

    private var backupJob: Job? = null

    val uiState: StateFlow<BackupUiState> = combine(
        repository.observeApps(),
        repository.observeBackups(),
        repository.observeAutoBackupSchedule(),
        repository.observeBackupDestination(),
        transient
    ) { apps, backups, schedule, destination, trans ->
        val validUserPkgs = ((apps as? ResourceState.Success)?.data ?: emptyList())
            .filter { !it.isSystem }
            .map { it.packageName }
            .toSet()
        BackupUiState(
            appsState = apps,
            backupsState = backups,
            schedule = schedule,
            selectedTab = trans.tab,
            checkedPackages = trans.checkedPackages.intersect(validUserPkgs),
            apkOnly = trans.apkOnly,
            includeSplits = trans.includeSplits,
            destination = destination,
            destinationError = trans.destinationError,
            progress = trans.progress,
            pendingDeleteBackup = trans.pendingDeleteBackup
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BackupUiState()
    )

    fun selectTab(tab: BackupTab) {
        transient.value = transient.value.copy(tab = tab)
        if (tab == BackupTab.RESTORE) {
            // Re-scan the destination folder so backups made outside
            // the app (or recovered after a reinstall) appear.
            viewModelScope.launch { repository.rescanBackups() }
        }
    }

    fun togglePackage(packageName: String) {
        val current = transient.value.checkedPackages
        val next = if (packageName in current) current - packageName else current + packageName
        transient.value = transient.value.copy(checkedPackages = next)
    }

    fun selectAllOrClear() {
        val allUser = uiState.value.userApps.map { it.packageName }.toSet()
        val next = if (transient.value.checkedPackages.size == allUser.size) emptySet() else allUser
        transient.value = transient.value.copy(checkedPackages = next)
    }

    fun setApkOnly(enabled: Boolean) {
        transient.value = transient.value.copy(apkOnly = enabled, includeSplits = !enabled)
    }

    fun setIncludeSplits(enabled: Boolean) {
        transient.value = transient.value.copy(includeSplits = enabled, apkOnly = !enabled)
    }

    /**
     * W10.2 — the screen already persisted the tree Uri (via
     * takePersistableUriPermission) before calling this; the
     * repository stores it and validates it is writable.
     */
    fun setBackupFolder(folderUri: String, folderName: String) {
        viewModelScope.launch {
            repository.setBackupFolder(folderUri, folderName)
                .onSuccess {
                    transient.value = transient.value.copy(destinationError = null)
                }
                .onFailure { err ->
                    transient.value = transient.value.copy(
                        destinationError = err.message ?: "Could not use this folder"
                    )
                    _events.emit(
                        BackupEvent.ShowMessage(err.message ?: "Could not use this folder")
                    )
                }
        }
    }

    fun startBackup() {
        val targets = uiState.value.checkedPackages
        if (targets.isEmpty()) {
            viewModelScope.launch {
                _events.emit(BackupEvent.ShowMessage("Select at least one app to back up"))
            }
            return
        }
        if (!uiState.value.destination.hasDestination) {
            viewModelScope.launch {
                _events.emit(BackupEvent.ShowMessage("Choose a backup folder first"))
            }
            return
        }
        backupJob?.cancel()
        backupJob = viewModelScope.launch {
            repository.runBackup(
                packageNames = targets,
                includeSplits = transient.value.includeSplits,
                destination = uiState.value.schedule.destination
            ).collect { progress ->
                transient.value = transient.value.copy(progress = progress)
            }
        }
    }

    fun dismissProgressSheet() {
        backupJob?.cancel()
        transient.value = transient.value.copy(progress = null)
    }

    fun finishBackupToRestore() {
        transient.value = transient.value.copy(progress = null, tab = BackupTab.RESTORE)
        viewModelScope.launch { repository.rescanBackups() }
    }

    fun restoreBackup(record: AppBackupRecord) {
        viewModelScope.launch {
            repository.restoreBackup(record.id)
                .onSuccess { msg ->
                    _events.emit(BackupEvent.ShowMessage(msg))
                }
                .onFailure { err ->
                    // W10.2 bug fix: the old code swallowed restore
                    // failures (onSuccess only) — a refused restore
                    // (signer / downgrade / ABI / integrity) showed
                    // nothing at all. The reason is the message now.
                    _events.emit(
                        BackupEvent.ShowMessage(err.message ?: "Restore failed")
                    )
                }
        }
    }

    fun requestDeleteBackup(record: AppBackupRecord) {
        transient.value = transient.value.copy(pendingDeleteBackup = record)
    }

    fun dismissDeleteBackupDialog() {
        transient.value = transient.value.copy(pendingDeleteBackup = null)
    }

    fun confirmDeleteBackup() {
        val target = transient.value.pendingDeleteBackup ?: return
        transient.value = transient.value.copy(pendingDeleteBackup = null)
        deleteBackup(target)
    }

    fun deleteBackup(record: AppBackupRecord) {
        viewModelScope.launch {
            repository.deleteBackup(record.id)
                .onSuccess { token ->
                    _events.emit(
                        BackupEvent.ShowUndo("Moved ${record.appName} backup to trash", token)
                    )
                }
                .onFailure { err ->
                    _events.emit(
                        BackupEvent.ShowMessage(err.message ?: "Could not delete backup")
                    )
                }
        }
    }

    fun undoDeleteBackup(token: BackupUndoToken) {
        viewModelScope.launch {
            repository.undoDeleteBackup(token)
                .onSuccess {
                    _events.emit(BackupEvent.ShowMessage("Backup restored"))
                }
                .onFailure { err ->
                    _events.emit(
                        BackupEvent.ShowMessage(err.message ?: "Could not undo the delete")
                    )
                }
        }
    }

    /** W10.2 — shares the backup's base.apk (splits are not shared). */
    fun shareBackup(record: AppBackupRecord) {
        viewModelScope.launch {
            repository.prepareBackupShare(record.id)
                .onSuccess { prep ->
                    _events.emit(BackupEvent.ShareBackup(prep.uris, prep.fileNames))
                }
                .onFailure { err ->
                    _events.emit(
                        BackupEvent.ShowMessage(err.message ?: "Could not share backup")
                    )
                }
        }
    }

    fun setScheduleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAutoBackupSchedule { it.copy(enabled = enabled) }
        }
    }

    fun setScheduleFrequency(frequency: BackupFrequency) {
        viewModelScope.launch {
            repository.updateAutoBackupSchedule { it.copy(frequency = frequency) }
        }
    }

    /** W10.2 — keep the newest N versions per app (1..10). */
    fun setScheduleKeepLastVersions(keepLastN: Int) {
        viewModelScope.launch {
            repository.updateAutoBackupSchedule {
                it.copy(keepLastVersions = keepLastN.coerceIn(1, 10))
            }
        }
    }

    /**
     * W10.2 — All user apps vs Selected. Switching to Selected
     * snapshots the packages currently checked on the Backup tab into
     * the schedule, so auto-backup has a concrete list to work from.
     */
    fun setScheduleScopeAll(scopeAll: Boolean) {
        viewModelScope.launch {
            val selected = if (scopeAll) {
                emptySet()
            } else {
                uiState.value.checkedPackages.ifEmpty {
                    uiState.value.schedule.selectedPackages
                }
            }
            repository.updateAutoBackupSchedule {
                it.copy(scopeAll = scopeAll, selectedPackages = selected)
            }
        }
    }

    fun setScheduleRequireWifi(requireWifi: Boolean) {
        viewModelScope.launch {
            repository.updateAutoBackupSchedule { it.copy(requireWifi = requireWifi) }
        }
    }

    fun setScheduleRequireCharging(requireCharging: Boolean) {
        viewModelScope.launch {
            repository.updateAutoBackupSchedule { it.copy(requireCharging = requireCharging) }
        }
    }

    fun retry() {
        viewModelScope.launch {
            repository.refresh(simulateError = false)
            repository.rescanBackups()
        }
    }

    class Factory(
        private val repository: AppRepository,
        private val preselectedPackages: List<String> = emptyList()
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BackupViewModel(repository, preselectedPackages) as T
        }
    }
}
