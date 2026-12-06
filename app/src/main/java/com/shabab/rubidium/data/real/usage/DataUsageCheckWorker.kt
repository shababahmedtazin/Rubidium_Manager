package com.shabab.rubidium.data.real.usage

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * W9.4 — the periodic plan-alert worker.
 *
 * Every 30 minutes (battery-not-low constraint) it runs the shared
 * [DataUsageAlertChecker]: cycle mobile use vs the plan limit, firing
 * the 80% / 100% notifications once per cycle. Best-effort daily
 * content like the morning report: any failure is logged and returns
 * success — the periodic work runs again in 30 minutes, and a retry
 * loop must never spin against a broken database.
 *
 * It is NOT registered here: [DataUsageCheckScheduler] only exposes
 * the schedule/cancel calls, and W9.6's `WorkScheduler` registers
 * them (on launch and on boot).
 */
class DataUsageCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return runCatching {
            val planStore = DataUsagePlanStore(context)
            val reader = NetworkStatsReader(context, context.packageManager)
            DataUsageAlertChecker.checkNow(context, reader, planStore)
            Result.success()
        }.getOrElse { error ->
            Log.w(TAG, "Data usage check failed, skipping until next run", error)
            Result.success()
        }
    }

    companion object {
        private const val TAG = "DataUsageCheckWorker"
    }
}

/**
 * W9.4 — scheduling entry points for the plan-alert worker.
 *
 * Exposed for W9.6's `WorkScheduler`. Nothing in W9.4 calls
 * [schedule]: the data-usage screen only persists the plan, and
 * registration stays a W9.6 job.
 */
object DataUsageCheckScheduler {

    /** Unique periodic-work name (also what W9.6 cancels on toggle-off). */
    const val UNIQUE_WORK_NAME = "data_usage_check"

    /**
     * Enqueues the 30-minute periodic work. `UPDATE` keeps the
     * existing work's identity while applying the constraint set.
     */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<DataUsageCheckWorker>(
            30, TimeUnit.MINUTES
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

    /** Cancels the periodic work (W9.6 teardown). */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
