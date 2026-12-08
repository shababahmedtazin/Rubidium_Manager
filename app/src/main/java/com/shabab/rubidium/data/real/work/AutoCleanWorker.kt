package com.shabab.rubidium.data.real.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.real.clean.AppCacheReader
import com.shabab.rubidium.data.real.clean.CleanExecutor
import com.shabab.rubidium.data.real.clean.CleanMath
import com.shabab.rubidium.data.real.clean.CleanScanner
import com.shabab.rubidium.data.real.clean.CleanSettingsStore
import com.shabab.rubidium.data.real.files.StorageTotalsReader
import com.shabab.rubidium.data.real.files.TrashRepository
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * W9.6 — the scheduled auto-clean worker.
 *
 * From the Clean settings (enabled, Daily/Weekly/Monthly, threshold %):
 * runs only when storage used% is at or above the threshold, only with
 * all-files access, and only over the LOW-RISK categories (junk,
 * temp/logs, empty folders, Rubidium's own cache) through
 * [CleanExecutor]. User-content categories are never touched; link
 * categories (Duplicates, Unused apps) are never passed here.
 *
 * No Undo window — but nothing is deleted outright either: the moved
 * items sit in the Rubidium trash for a 24 h grace
 * ([WorkSchedulePolicy.AUTO_CLEAN_GRACE_MS]) and are permanently purged
 * by the daily [TrashPurgeWorker] once the grace has passed. The
 * pending purge survives a process death (stored in
 * [CleanSettingsStore]); the repository's app-open sweep also picks it
 * up. The notification reports the MEASURED moved bytes (the trash
 * rows' sizes at move time, never the scan's estimates) and says the
 * space frees when the grace expires.
 *
 * Skips silently when auto-clean is off, when storage is below the
 * threshold, or when all-files access is missing (posts nothing in
 * the last case — no notification for a clean that never ran). Any
 * failure is logged and returns success: the periodic work runs again
 * at the next interval, and a retry loop must never spin against a
 * broken database.
 *
 * Registered by [WorkScheduler] (unique periodic work, period from the
 * frequency, `ExistingPeriodicWorkPolicy.UPDATE`).
 */
class AutoCleanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return runCatching {
            val settingsStore = CleanSettingsStore(context)
            val config = settingsStore.observeAutoClean().first()
            if (!config.enabled) {
                Log.i(WorkScheduler.TAG, "Auto-clean skipped: disabled in Clean settings")
                return Result.success()
            }
            val permissionManager = PermissionManager(context)
            if (!permissionManager.isSpecialAccessGranted(AppPermissionKind.ALL_FILES)) {
                // No notification: nothing ran, nothing to report.
                Log.i(WorkScheduler.TAG, "Auto-clean skipped: all-files access missing")
                return Result.success()
            }
            val totals = runCatching { StorageTotalsReader(context).readTotals() }.getOrNull()
            val usedPercent = totals?.let {
                WorkSchedulePolicy.usedPercent(it.totalBytes, it.freeBytes)
            }
            if (!WorkSchedulePolicy.shouldAutoClean(usedPercent, config.thresholdPercent)) {
                Log.i(
                    WorkScheduler.TAG,
                    "Auto-clean skipped: storage ${usedPercent?.let { "$it%" } ?: "unknown"} " +
                        "below threshold ${config.thresholdPercent}%"
                )
                return Result.success()
            }
            val database = RubidiumDatabase.get(context)
            val trashRepository = TrashRepository(context, database)
            val scanner = CleanScanner(context, permissionManager)
            val scan = scanner.scan {}
            val itemsByCategory = CleanMath.LOW_RISK_CATEGORY_IDS.associateWith { id ->
                if (id == CleanCategoryId.APP_CACHE) {
                    AppCacheReader.ownCacheItems(context)
                } else {
                    scan.fullItems[id].orEmpty()
                }
            }
            val outcome = CleanExecutor(trashRepository).moveToTrash(
                CleanMath.LOW_RISK_CATEGORY_IDS,
                itemsByCategory
            ) {}
            if (outcome.movedCount == 0) {
                Log.i(
                    WorkScheduler.TAG,
                    "Auto-clean: storage at ${usedPercent}% but no low-risk items found"
                )
                return Result.success()
            }
            val entry = CleanSettingsStore.PendingPurge(
                tokenId = UUID.randomUUID().toString(),
                lowRiskTrashIds = outcome.lowRiskIds,
                claimedBytes = outcome.claimedLowRiskBytes,
                purgeAtMs = System.currentTimeMillis() + WorkSchedulePolicy.AUTO_CLEAN_GRACE_MS,
                autoClean = true
            )
            settingsStore.savePendingPurge(entry)
            AutoCleanNotifications.postAutoClean(
                context,
                outcome.claimedLowRiskBytes,
                outcome.movedCount
            )
            Log.i(
                WorkScheduler.TAG,
                "Auto-clean: moved ${outcome.movedCount} low-risk items " +
                    "(${outcome.claimedLowRiskBytes} bytes measured) to trash, " +
                    "purge in 24 h"
            )
            Result.success()
        }.getOrElse { error ->
            Log.w(WorkScheduler.TAG, "Auto-clean failed, skipping until next run", error)
            Result.success()
        }
    }
}

/** Scheduling entry points for auto-clean (owned by [WorkScheduler]). */
object AutoCleanScheduler {

    /** Unique periodic-work name (also what W9.6 cancels on toggle-off). */
    const val UNIQUE_WORK_NAME = "auto_clean"

    /**
     * Enqueues the periodic work for [config] (or cancels it when
     * auto-clean is off). `UPDATE` keeps the existing work's identity
     * while applying a new period when the frequency changes.
     */
    fun schedule(context: Context, config: AutoCleanConfig) {
        when (val decision = WorkSchedulePolicy.autoCleanDecision(config)) {
            is WorkSchedulePolicy.AutoCleanDecision.Schedule -> {
                val request = PeriodicWorkRequestBuilder<AutoCleanWorker>(
                    decision.periodDays, TimeUnit.DAYS
                )
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiresBatteryNotLow(true)
                            .build()
                    )
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
            WorkSchedulePolicy.AutoCleanDecision.Cancel -> cancel(context)
        }
    }

    /** Cancels the periodic work (auto-clean off, or W9.6 teardown). */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
