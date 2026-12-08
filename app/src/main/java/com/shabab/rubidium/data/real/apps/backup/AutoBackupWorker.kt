package com.shabab.rubidium.data.real.apps.backup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.real.work.WorkScheduler

/**
 * W10.2 — the periodic auto-backup worker (spec §6).
 *
 * Runs [RealBackupRepository.runAutoBackup]: only apps whose
 * versionCode/lastUpdateTime changed since the last backup are
 * copied, older versions beyond "keep last N" are pruned, and a
 * `file_ops` summary notification ("3 apps backed up") is posted
 * only when at least one app was actually backed up. Any failure is
 * logged and returns success: the periodic work runs again at the
 * next interval, and a retry loop must never spin against a broken
 * database or a revoked folder permission.
 *
 * Registered by [WorkScheduler] (unique periodic work, period from
 * the schedule frequency, `ExistingPeriodicWorkPolicy.UPDATE`).
 */
class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val repository = RealBackupRepository(
                applicationContext,
                RubidiumDatabase.get(applicationContext)
            )
            val backedUp = repository.runAutoBackup()
            if (backedUp > 0) {
                BackupNotifications.postAutoBackup(applicationContext, backedUp)
            }
            Log.i(WorkScheduler.TAG, "Auto-backup done: $backedUp apps backed up")
            Result.success()
        }.getOrElse { error ->
            Log.w(WorkScheduler.TAG, "Auto-backup failed, skipping until next run", error)
            Result.success()
        }
    }
}
