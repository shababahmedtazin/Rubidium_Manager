package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppUndoToken
import com.shabab.rubidium.data.model.ApkSharePreparation
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupDestination
import com.shabab.rubidium.data.model.BackupProgressState
import com.shabab.rubidium.data.model.BackupUndoToken
import com.shabab.rubidium.data.model.ResourceState
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

class FakeAppRepository : AppRepository {

    private var currentApps: List<AppRecord> = FakeAppSeedCatalog.buildSeedApps()
    private val appsState = MutableStateFlow<ResourceState<List<AppRecord>>>(
        ResourceState.Success(currentApps)
    )
    private val usageAccessState = MutableStateFlow(true)
    private var currentBackups: List<AppBackupRecord> = buildSeedBackups(currentApps)
    private val backupsState = MutableStateFlow<ResourceState<List<AppBackupRecord>>>(
        ResourceState.Success(currentBackups)
    )
    private val scheduleState = MutableStateFlow(AutoBackupSchedule())

    private val appUndoMap = mutableMapOf<String, List<AppRecord>>()
    private val backupUndoMap = mutableMapOf<String, List<AppBackupRecord>>()

    override fun observeApps(): Flow<ResourceState<List<AppRecord>>> = appsState.asStateFlow()

    override fun observeUsageAccessGranted(): Flow<Boolean> = usageAccessState.asStateFlow()

    override fun observeBackups(): Flow<ResourceState<List<AppBackupRecord>>> =
        backupsState.asStateFlow()

    override fun observeAutoBackupSchedule(): Flow<AutoBackupSchedule> =
        scheduleState.asStateFlow()

    /** W7.2 — the Fake's records are already fully detailed. */
    override fun getAppDetail(packageName: String): Flow<ResourceState<AppRecord>> = flow {
        emit(ResourceState.Loading)
        val app = currentApps.firstOrNull { it.packageName == packageName }
        if (app == null) emit(ResourceState.Error("Package not found"))
        else emit(ResourceState.Success(app))
    }

    override suspend fun launchApp(packageName: String): Result<String> {
        val app = currentApps.firstOrNull { it.packageName == packageName }
            ?: return Result.failure(IllegalArgumentException("Package not found"))
        val now = System.currentTimeMillis()
        currentApps = currentApps.map {
            if (it.packageName == packageName) it.copy(lastUsedMillis = now) else it
        }
        appsState.value = ResourceState.Success(currentApps)
        return Result.success("Launched ${app.name}")
    }

    override suspend fun uninstallApps(packageNames: Set<String>): Result<AppUndoToken> {
        if (packageNames.isEmpty()) return Result.failure(IllegalArgumentException("No apps selected"))
        val targets = currentApps.filter { it.packageName in packageNames }
        val userTargets = targets.filterNot { it.isSystem }
        if (userTargets.isEmpty()) {
            return Result.failure(IllegalStateException("System apps are protected and cannot be uninstalled"))
        }
        val tokenId = UUID.randomUUID().toString()
        appUndoMap[tokenId] = currentApps
        val removablePackages = userTargets.map { it.packageName }.toSet()
        currentApps = currentApps.filterNot { it.packageName in removablePackages }
        appsState.value = ResourceState.Success(currentApps)
        return Result.success(AppUndoToken(tokenId, userTargets))
    }

    /**
     * W7.4 — the demo data has no real APK files on the device, so there
     * is nothing to copy or share. Real apps go through RealAppRepository.
     */
    override suspend fun prepareApkShare(
        packageNames: Set<String>,
        onProgress: (label: String, fraction: Float) -> Unit
    ): Result<ApkSharePreparation> =
        Result.failure(
            IllegalStateException("The demo data has no real APK files — sharing works with real apps only")
        )

    override suspend fun undoUninstall(token: AppUndoToken): Result<Unit> {
        val snapshot = appUndoMap.remove(token.id)
            ?: return Result.failure(IllegalStateException("Undo expired"))
        currentApps = snapshot
        appsState.value = ResourceState.Success(currentApps)
        return Result.success(Unit)
    }

    override suspend fun clearAppCache(packageName: String): Result<Long> {
        val target = currentApps.firstOrNull { it.packageName == packageName }
            ?: return Result.failure(IllegalArgumentException("Package not found"))
        val freed = target.cacheSizeBytes
        currentApps = currentApps.map {
            if (it.packageName == packageName) it.copy(cacheSizeBytes = 0L) else it
        }
        appsState.value = ResourceState.Success(currentApps)
        return Result.success(freed)
    }

    override suspend fun togglePermission(packageName: String, permissionId: String): Result<Boolean> {
        var newState = false
        var found = false
        currentApps = currentApps.map { app ->
            if (app.packageName == packageName) {
                app.copy(
                    permissions = app.permissions.map { perm ->
                        if (perm.id == permissionId) {
                            found = true
                            newState = !perm.granted
                            perm.copy(granted = newState)
                        } else perm
                    }
                )
            } else app
        }
        if (!found) return Result.failure(IllegalArgumentException("Permission not found"))
        appsState.value = ResourceState.Success(currentApps)
        return Result.success(newState)
    }

    override suspend fun setUsageAccessGranted(granted: Boolean) {
        usageAccessState.value = granted
    }

    override fun runBackup(
        packageNames: Set<String>,
        includeSplits: Boolean,
        destination: BackupDestination,
        stepDelayMs: Long
    ): Flow<BackupProgressState> = flow {
        val selected = currentApps.filter { it.packageName in packageNames }
        val total = selected.size.coerceAtLeast(1)
        val now = System.currentTimeMillis()
        val createdRecords = mutableListOf<AppBackupRecord>()

        selected.forEachIndexed { idx, app ->
            emit(
                BackupProgressState(
                    currentAppName = app.name,
                    completed = idx + 1,
                    total = total,
                    isDone = false
                )
            )
            if (stepDelayMs > 0L) delay(stepDelayMs)
            val bundleSize = if (includeSplits) {
                app.apkSizeBytes + (app.apkSizeBytes * 0.25).toLong()
            } else {
                app.apkSizeBytes
            }
            createdRecords += AppBackupRecord(
                id = "bk_${app.packageName}_${now}_$idx",
                appName = app.name,
                packageName = app.packageName,
                versionName = app.versionName,
                sizeBytes = bundleSize,
                backedUpMillis = now,
                includesSplits = includeSplits,
                destination = destination,
                hueIndex = app.hueIndex
            )
        }

        val replacedPackages = createdRecords.map { it.packageName }.toSet()
        currentBackups = createdRecords + currentBackups.filterNot { it.packageName in replacedPackages }
        backupsState.value = ResourceState.Success(currentBackups)

        emit(
            BackupProgressState(
                currentAppName = selected.lastOrNull()?.name ?: "",
                completed = selected.size,
                total = selected.size,
                isDone = true
            )
        )
    }

    override suspend fun restoreBackup(backupId: String): Result<String> {
        val record = currentBackups.firstOrNull { it.id == backupId }
            ?: return Result.failure(IllegalArgumentException("Backup record not found"))
        return Result.success("Restored ${record.appName} v${record.versionName}")
    }

    override suspend fun deleteBackup(backupId: String): Result<BackupUndoToken> {
        val target = currentBackups.firstOrNull { it.id == backupId }
            ?: return Result.failure(IllegalArgumentException("Backup not found"))
        val tokenId = UUID.randomUUID().toString()
        backupUndoMap[tokenId] = currentBackups
        currentBackups = currentBackups.filterNot { it.id == backupId }
        backupsState.value = ResourceState.Success(currentBackups)
        return Result.success(BackupUndoToken(tokenId, listOf(target)))
    }

    override suspend fun undoDeleteBackup(token: BackupUndoToken): Result<Unit> {
        val snapshot = backupUndoMap.remove(token.id)
            ?: return Result.failure(IllegalStateException("Undo expired"))
        currentBackups = snapshot
        backupsState.value = ResourceState.Success(currentBackups)
        return Result.success(Unit)
    }

    override suspend fun updateAutoBackupSchedule(transform: (AutoBackupSchedule) -> AutoBackupSchedule) {
        scheduleState.update(transform)
    }

    override suspend fun refresh(simulateError: Boolean) {
        appsState.value = ResourceState.Loading
        delay(220L)
        if (simulateError) {
            appsState.value = ResourceState.Error("Package manager index timed out. Tap retry.")
        } else {
            appsState.value = ResourceState.Success(currentApps)
        }
    }

    private fun buildSeedBackups(apps: List<AppRecord>): List<AppBackupRecord> {
        val now = 1742000000000L
        val day = 86_400_000L
        val destinations = BackupDestination.entries
        return apps.filter { !it.isSystem }.take(6).mapIndexed { idx, app ->
            AppBackupRecord(
                id = "bk_seed_$idx",
                appName = app.name,
                packageName = app.packageName,
                versionName = app.versionName,
                sizeBytes = app.apkSizeBytes + if (idx % 2 == 0) app.apkSizeBytes / 4 else 0L,
                backedUpMillis = now - (idx + 1) * 2 * day,
                includesSplits = idx % 2 == 0,
                destination = destinations[idx % destinations.size],
                hueIndex = app.hueIndex
            )
        }
    }
}
