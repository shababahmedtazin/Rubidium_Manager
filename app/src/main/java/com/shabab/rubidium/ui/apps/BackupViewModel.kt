package com.shabab.rubidium.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupDestination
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
}

data class BackupUiState(
    val appsState: ResourceState<List<AppRecord>> = ResourceState.Loading,
    val backupsState: ResourceState<List<AppBackupRecord>> = ResourceState.Loading,
    val schedule: AutoBackupSchedule = AutoBackupSchedule(),
    val selectedTab: BackupTab = BackupTab.BACKUP,
    val checkedPackages: Set<String> = emptySet(),
    val apkOnly: Boolean = false,
    val includeSplits: Boolean = true,
    val destination: BackupDestination = BackupDestination.INTERNAL,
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
    val destination: BackupDestination = BackupDestination.INTERNAL,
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
        transient
    ) { apps, backups, schedule, trans ->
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
            destination = trans.destination,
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

    fun selectDestination(destination: BackupDestination) {
        transient.value = transient.value.copy(destination = destination)
    }

    fun startBackup() {
        val targets = uiState.value.checkedPackages
        if (targets.isEmpty()) {
            viewModelScope.launch {
                _events.emit(BackupEvent.ShowMessage("Select at least one app to back up"))
            }
            return
        }
        backupJob?.cancel()
        backupJob = viewModelScope.launch {
            repository.runBackup(
                packageNames = targets,
                includeSplits = transient.value.includeSplits,
                destination = transient.value.destination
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
    }

    fun restoreBackup(record: AppBackupRecord) {
        viewModelScope.launch {
            repository.restoreBackup(record.id).onSuccess { msg ->
                _events.emit(BackupEvent.ShowMessage(msg))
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
            repository.deleteBackup(record.id).onSuccess { token ->
                _events.emit(
                    BackupEvent.ShowUndo("Moved ${record.appName} backup to trash", token)
                )
            }
        }
    }

    fun undoDeleteBackup(token: BackupUndoToken) {
        viewModelScope.launch {
            repository.undoDeleteBackup(token).onSuccess {
                _events.emit(BackupEvent.ShowMessage("Backup restored"))
            }
        }
    }

    fun shareBackup(record: AppBackupRecord) {
        viewModelScope.launch {
            _events.emit(BackupEvent.ShowMessage("Sharing ${record.appName} v${record.versionName} APK"))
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

    fun setScheduleDestination(destination: BackupDestination) {
        viewModelScope.launch {
            repository.updateAutoBackupSchedule { it.copy(destination = destination) }
        }
    }

    fun retry() {
        viewModelScope.launch {
            repository.refresh(simulateError = false)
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
