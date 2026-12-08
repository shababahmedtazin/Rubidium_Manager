package com.shabab.rubidium.data.real.battery.alarms

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shabab.rubidium.data.local.RubidiumDatabase
import java.util.concurrent.TimeUnit

/**
 * W9.3 — the daily morning-report worker.
 *
 * A `PeriodicWorkRequest` every 24 h with an initial delay to the next
 * HH:mm (see [MorningReportFormatter.nextDelayMs]); WorkManager
 * delivers it within ~15 minutes of the chosen time. The worker reads
 * the overnight window from Room (22:00 → report time), formats it
 * with the SAME formatter the settings preview uses, and posts it on
 * the `battery_report` channel. When the window holds less than 3
 * hours of data (or no night interval to quote) it posts nothing.
 *
 * The worker is best-effort daily content: any failure (Room/DataStore
 * read error) is logged and returns success — the periodic work runs
 * again tomorrow, and a retry loop must never spin against a broken
 * database. It is NOT registered here: [MorningReportScheduler] only
 * exposes the schedule/cancel calls, and W9.6's `WorkScheduler`
 * registers them (on launch, on time change, on boot).
 */
class MorningReportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return runCatching {
            val prefs = AlarmPrefsStore(context).readOnce()
            if (prefs == null || !prefs.morningReportEnabled) return Result.success()
            val database = RubidiumDatabase.get(context)
            val data = MorningReportDataBuilder.build(
                database,
                System.currentTimeMillis(),
                prefs.reportHour,
                prefs.reportMinute
            )
            if (!data.hasEnoughData) return Result.success()
            AlarmNotifications.postMorningReport(
                context,
                MorningReportFormatter.format(data)
            )
            Result.success()
        }.getOrElse { error ->
            Log.w(TAG, "Morning report failed, skipping until tomorrow", error)
            Result.success()
        }
    }

    companion object {
        private const val TAG = "MorningReportWorker"
    }
}

/**
 * W9.3 — scheduling entry points for the morning report.
 *
 * Exposed for W9.6's `WorkScheduler` (which registers the work on
 * launch, re-schedules it when the report time changes, and re-asserts
 * it on boot). Nothing in W9.3 calls [schedule]: the alarms screen
 * only persists the time, and registration stays a W9.6 job.
 */
object MorningReportScheduler {

    /** Unique periodic-work name (also what W9.6 cancels on toggle-off). */
    const val UNIQUE_WORK_NAME = "morning_report"

    /**
     * Enqueues the 24 h periodic work (or cancels it when the report
     * is off). `UPDATE` keeps the existing work's identity while
     * applying a new initial delay when the time changes.
     */
    fun schedule(context: Context, prefs: AlarmPrefs) {
        if (!prefs.morningReportEnabled) {
            cancel(context)
            return
        }
        val delayMs = MorningReportFormatter.nextDelayMs(
            System.currentTimeMillis(),
            prefs.reportHour,
            prefs.reportMinute
        )
        val request = PeriodicWorkRequestBuilder<MorningReportWorker>(
            24, TimeUnit.HOURS
        )
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** Cancels the periodic work (report off, or W9.6 teardown). */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
