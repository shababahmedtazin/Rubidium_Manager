package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppUndoToken
import com.shabab.rubidium.data.model.ApkSharePreparation
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupDestination
import com.shabab.rubidium.data.model.BackupDestinationState
import com.shabab.rubidium.data.model.BackupProgressState
import com.shabab.rubidium.data.model.BackupUndoToken
import com.shabab.rubidium.data.model.ResourceState
import kotlinx.coroutines.flow.Flow

interface AppRepository {
    fun observeApps(): Flow<ResourceState<List<AppRecord>>>
    fun observeUsageAccessGranted(): Flow<Boolean>
    fun observeBackups(): Flow<ResourceState<List<AppBackupRecord>>>
    fun observeAutoBackupSchedule(): Flow<AutoBackupSchedule>

    /**
     * W7.1 — real app icon, lazily loaded per visible row (96 px Bitmap).
     * Null = no icon available (the row keeps its placeholder squircle).
     * The Fake returns null; RealAppRepository caches in an LRU.
     */
    suspend fun getAppIcon(packageName: String): android.graphics.Bitmap? = null

    /**
     * W7.2 — full detail record for one package (signing, permissions,
     * components, native libraries). The Real repo loads it on demand and
     * patches the list state so the detail screen updates; the Fake returns
     * its already-detailed record.
     */
    fun getAppDetail(packageName: String): Flow<ResourceState<AppRecord>>

    /**
     * W7.3 — true when Android hides per-app mobile data on this phone
     * (the null-subscriber query fails and no subscriber id is readable).
     * The Fake never limits mobile data.
     */
    fun observeMobileDataLimited(): Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)

    suspend fun launchApp(packageName: String): Result<String>

    /**
     * W7.4 — true when uninstall goes through the system dialog
     * (ACTION_DELETE + EXTRA_RETURN_RESULT, driven from the UI). The Fake
     * removes rows itself, so it stays false there.
     */
    fun usesSystemUninstallDialog(): Boolean = false

    /**
     * W7.4 — true when the app has a launcher screen and may be launched
     * (never Rubidium itself). The detail screen disables Launch otherwise.
     */
    fun canLaunch(packageName: String): Boolean = true

    /**
     * W7.4 — copy the base APK(s) to the share cache and expose them via
     * FileProvider. Progress is reported only for files over 50 MB.
     * The Fake has no real APK files and fails honestly.
     */
    suspend fun prepareApkShare(
        packageNames: Set<String>,
        onProgress: (label: String, fraction: Float) -> Unit = { _, _ -> }
    ): Result<ApkSharePreparation> =
        Result.failure(UnsupportedOperationException("APK sharing is not available here"))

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

    /**
     * W10.2 — the picked backup destination (SAF tree Uri or plain
     * path). The Fake never has one; the Real repo reads it from its
     * DataStore.
     */
    fun observeBackupDestination(): Flow<BackupDestinationState> =
        kotlinx.coroutines.flow.flowOf(BackupDestinationState())

    /**
     * W10.2 — store a SAF tree the UI already persisted (see
     * BackupRestoreScreen) and validate it is writable. Returns the
     * folder display name on success. The Fake fails honestly.
     */
    suspend fun setBackupFolder(folderUri: String, folderName: String): Result<String> =
        Result.failure(UnsupportedOperationException("Backup folder is not available here"))

    /** W10.2 — re-check the stored destination is still writable. */
    suspend fun validateBackupDestination(): Result<String> =
        Result.failure(UnsupportedOperationException("Backup folder is not available here"))

    /**
     * W10.2 — re-scan the destination folder for manifest.json files
     * (recovers backups after a reinstall, when Room is gone) and
     * refresh the Restore tab. No-op on the Fake.
     */
    suspend fun rescanBackups() {}

    /**
     * W10.2 — stage the backup's base.apk for sharing via FileProvider
     * (splits are not shared — the message says to restore instead).
     * The Fake has no real APK files and fails honestly.
     */
    suspend fun prepareBackupShare(backupId: String): Result<ApkSharePreparation> =
        Result.failure(UnsupportedOperationException("Backup sharing is not available here"))

    suspend fun updateAutoBackupSchedule(transform: (AutoBackupSchedule) -> AutoBackupSchedule)
    suspend fun refresh(simulateError: Boolean = false)
}
