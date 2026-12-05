package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppUndoToken
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupDestination
import com.shabab.rubidium.data.model.BackupProgressState
import com.shabab.rubidium.data.model.BackupUndoToken
import com.shabab.rubidium.data.model.ResourceState
import kotlinx.coroutines.flow.Flow

interface AppRepository {
    fun observeApps(): Flow<ResourceState<List<AppRecord>>>
    fun observeUsageAccessGranted(): Flow<Boolean>
    fun observeBackups(): Flow<ResourceState<List<AppBackupRecord>>>
    fun observeAutoBackupSchedule(): Flow<AutoBackupSchedule>

    suspend fun launchApp(packageName: String): Result<String>
    suspend fun uninstallApps(packageNames: Set<String>): Result<AppUndoToken>
    suspend fun undoUninstall(token: AppUndoToken): Result<Unit>
    suspend fun clearAppCache(packageName: String): Result<Long>
    suspend fun togglePermission(packageName: String, permissionId: String): Result<Boolean>
    suspend fun setUsageAccessGranted(granted: Boolean)

    fun runBackup(
        packageNames: Set<String>,
        includeSplits: Boolean,
        destination: BackupDestination,
        stepDelayMs: Long = 220L
    ): Flow<BackupProgressState>

    suspend fun restoreBackup(backupId: String): Result<String>
    suspend fun deleteBackup(backupId: String): Result<BackupUndoToken>
    suspend fun undoDeleteBackup(token: BackupUndoToken): Result<Unit>
    suspend fun updateAutoBackupSchedule(transform: (AutoBackupSchedule) -> AutoBackupSchedule)
    suspend fun refresh(simulateError: Boolean = false)
}
