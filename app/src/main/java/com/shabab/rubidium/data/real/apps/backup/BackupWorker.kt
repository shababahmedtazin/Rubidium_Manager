package com.shabab.rubidium.data.real.apps.backup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.real.work.WorkScheduler

/**
 * W10.2 — the manual backup worker (spec §3).
 *
 * One-time, foreground (`dataSync` — the foreground-service type is
 * declared by the WorkManager library manifest, as for the W9.6
 * workers; `FOREGROUND_SERVICE_DATA_SYNC` is in the app manifest).
 * The repository enqueues it from `runBackup` and observes its
 * WorkInfo for progress; the UI cancels through the same WorkManager
 * id, and the engine deletes the partial folder on cancellation.
 *
 * Progress is posted per app (`currentApp`, `completed`, `total`,
 * `bytesCopied`, `bytesTotal`); the output carries the verified
 * `succeeded` count and the `failed` "Label — reason" list, so the
 * "N apps safe" copy counts verified apps only. A failure inside one
 * app never fails the work — it is recorded and the run continues
 * (the engine's contract); the work itself fails only when it cannot
 * start at all (no folder, no readable APKs).
 */
class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        setForeground(
            BackupNotifications.foregroundInfo(applicationContext, "Starting backup…", 0, 0)
        )
        val packageNames = inputData.getStringArray(KEY_PACKAGES).orEmpty()
        val includeSplits = inputData.getBoolean(KEY_INCLUDE_SPLITS, true)
        if (packageNames.isEmpty()) {
            Log.i(WorkScheduler.TAG, "Backup skipped: no apps selected")
            return Result.success()
        }
        val repository = RealBackupRepository(
            applicationContext,
            RubidiumDatabase.get(applicationContext)
        )
        val apps = packageNames.mapNotNull { pkg ->
            runCatching { repository.loadBackupAppInfo(pkg) }.getOrNull()
        }
        if (apps.isEmpty()) {
            Log.w(WorkScheduler.TAG, "Backup failed: no selected app could be read")
            return Result.failure()
        }
        val result = repository.backupApps(apps, includeSplits) { progress ->
            setProgress(
                workDataOf(
                    KEY_CURRENT_APP to progress.currentAppName,
                    KEY_COMPLETED to progress.completed,
                    KEY_TOTAL to progress.total,
                    KEY_BYTES_COPIED to progress.bytesCopied,
                    KEY_BYTES_TOTAL to progress.bytesTotal
                )
            )
            setForeground(
                BackupNotifications.foregroundInfo(
                    applicationContext,
                    progress.currentAppName,
                    progress.completed,
                    progress.total
                )
            )
        }
        Log.i(
            WorkScheduler.TAG,
            "Backup done: ${result.succeeded} apps safe, ${result.failed.size} failed"
        )
        return Result.success(
            workDataOf(
                KEY_SUCCEEDED to result.succeeded,
                KEY_FAILED to result.failed.toTypedArray()
            )
        )
    }

    companion object {
        const val KEY_PACKAGES = "packageNames"
        const val KEY_INCLUDE_SPLITS = "includeSplits"
        const val KEY_CURRENT_APP = "currentApp"
        const val KEY_COMPLETED = "completed"
        const val KEY_TOTAL = "total"
        const val KEY_BYTES_COPIED = "bytesCopied"
        const val KEY_BYTES_TOTAL = "bytesTotal"
        const val KEY_SUCCEEDED = "succeeded"
        const val KEY_FAILED = "failed"
    }
}
