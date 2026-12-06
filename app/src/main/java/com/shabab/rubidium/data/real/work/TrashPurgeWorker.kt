package com.shabab.rubidium.data.real.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.real.clean.CleanSettingsStore
import com.shabab.rubidium.data.real.files.TrashRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * W9.6 — the daily trash purge worker.
 *
 * Three sweeps, all best-effort (any failure is logged and returns
 * success — the periodic work runs again tomorrow, and a retry loop
 * must never spin against a broken database):
 * 1. [TrashRepository.purgeExpired] — items older than the 30-day
 *    retention (permanently deleted, Room rows removed).
 * 2. [TrashRepository.removeMissingRows] — Room rows whose trashed
 *    file is already gone (deleted outside the app); the trash dir is
 *    the truth on disk, so a row pointing at nothing must not linger
 *    until its expiry.
 * 3. Due auto-clean grace purges — auto-clean moves low-risk items to
 *    trash with a 24 h grace ([WorkSchedulePolicy.AUTO_CLEAN_GRACE_MS]);
 *    once the grace has passed, the rows are permanently deleted and
 *    the pending-purge record removed. Only auto-clean entries are
 *    due-purged here: manual cleans' 10 s Undo window stays owned by
 *    the repository's app-open sweep, so a daily worker can never race
 *    an open Undo.
 *
 * Registered by [WorkScheduler] (daily unique periodic work).
 */
class TrashPurgeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return runCatching {
            val database = RubidiumDatabase.get(context)
            val trashRepository = TrashRepository(context, database)
            val now = System.currentTimeMillis()
            val purgedExpired = trashRepository.purgeExpired(now)
            val missingRows = trashRepository.removeMissingRows()
            val gracePurged = purgeDueAutoCleanGrace(context, trashRepository, now)
            Log.i(
                WorkScheduler.TAG,
                "Trash purge: purged $purgedExpired expired items, " +
                    "removed $missingRows missing rows, " +
                    "grace-purged $gracePurged auto-clean items"
            )
            Result.success()
        }.getOrElse { error ->
            Log.w(WorkScheduler.TAG, "Trash purge failed, skipping until tomorrow", error)
            Result.success()
        }
    }

    private suspend fun purgeDueAutoCleanGrace(
        context: Context,
        trashRepository: TrashRepository,
        nowMs: Long
    ): Int {
        val store = CleanSettingsStore(context)
        val pending = runCatching { store.observePendingPurges().first() }.getOrNull()
            ?: return 0
        var purged = 0
        for (entry in pending) {
            if (!WorkSchedulePolicy.isGracePurgeDue(entry.autoClean, entry.purgeAtMs, nowMs)) {
                continue
            }
            runCatching {
                purged += trashRepository.deleteForever(entry.lowRiskTrashIds)
                store.removePendingPurge(entry.tokenId)
            }.onFailure { error ->
                Log.w(WorkScheduler.TAG, "Grace purge failed for ${entry.tokenId}", error)
            }
        }
        return purged
    }
}

/** Scheduling entry points for the trash purge (owned by [WorkScheduler]). */
object TrashPurgeScheduler {

    /** Unique periodic-work name (also what W9.6 cancels on teardown). */
    const val UNIQUE_WORK_NAME = "trash_purge"

    /** Enqueues the daily periodic work. `UPDATE` keeps its identity. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<TrashPurgeWorker>(
            24, TimeUnit.HOURS
        ).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** Cancels the periodic work (W9.6 teardown). */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
