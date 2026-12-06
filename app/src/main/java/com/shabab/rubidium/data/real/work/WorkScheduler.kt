package com.shabab.rubidium.data.real.work

import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.shabab.rubidium.data.real.apps.backup.AutoBackupScheduler
import com.shabab.rubidium.data.real.apps.backup.AutoBackupWorker
import com.shabab.rubidium.data.real.apps.backup.BackupDestinationStore
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefsStore
import com.shabab.rubidium.data.real.battery.alarms.MorningReportScheduler
import com.shabab.rubidium.data.real.clean.CleanSettingsStore
import com.shabab.rubidium.data.real.usage.DataUsageCheckScheduler
import kotlinx.coroutines.flow.first

/**
 * W9.6 — the one WorkManager registry.
 *
 * Owns every periodic job in the app: the three workers defined in
 * earlier slices ([DataUsageCheckScheduler], [MorningReportScheduler])
 * are REGISTERED here, and the three new ones
 * ([TrashPurgeScheduler], [AutoCleanScheduler],
 * [DailySnapshotScheduler], [BatterySafetyScheduler]) live here too.
 * All unique periodic work uses `ExistingPeriodicWorkPolicy.UPDATE`,
 * so re-asserting the same schedule is idempotent — `ensureAll` can
 * run on every launch and every boot without duplicating work.
 * (WorkManager's periodic work survives a reboot by itself; `ensureAll`
 * only re-asserts the unique names and re-reads the settings that
 * decide whether each job should exist at all.)
 *
 * Call sites: [com.shabab.rubidium.RubidiumApplication.onCreate]
 * (app launch) and [com.shabab.rubidium.data.service.BootReceiver]
 * (after boot). Config-change hooks call the narrower `ensure*`
 * functions instead of re-asserting everything.
 *
 * Every worker logs its last run + result to logcat tag [TAG]
 * (`RubidiumWork` — spelled exactly; the prompt warns against the
 * typo "RubiumWork"). No exact alarms; no wake locks.
 */
object WorkScheduler {

    /** Logcat tag every worker logs its last run + result under. */
    const val TAG = "RubidiumWork"

    /** The seven scheduled jobs (labels are the Developer-options rows). */
    enum class ScheduledJob(val uniqueName: String, val label: String) {
        TRASH_PURGE(TrashPurgeScheduler.UNIQUE_WORK_NAME, "Trash purge"),
        AUTO_CLEAN(AutoCleanScheduler.UNIQUE_WORK_NAME, "Auto-clean"),
        DAILY_SNAPSHOT(DailySnapshotScheduler.UNIQUE_WORK_NAME, "Daily battery snapshot"),
        BATTERY_SAFETY(BatterySafetyScheduler.UNIQUE_WORK_NAME, "Battery safety"),
        DATA_USAGE_CHECK(DataUsageCheckScheduler.UNIQUE_WORK_NAME, "Data usage check"),
        MORNING_REPORT(MorningReportScheduler.UNIQUE_WORK_NAME, "Morning report"),
        AUTO_BACKUP(AutoBackupScheduler.UNIQUE_WORK_NAME, "Auto-backup")
    }

    /**
     * Re-asserts every job: unconditional ones (trash purge, battery
     * safety, data-usage check) are always scheduled; conditional ones
     * (auto-clean, daily snapshot, morning report) are scheduled or
     * cancelled from their current settings. Safe to call on every
     * launch and every boot. Never throws — a failure here must not
     * block app start or the monitor restart.
     */
    suspend fun ensureAll(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            TrashPurgeScheduler.schedule(appContext)
            BatterySafetyScheduler.schedule(appContext)
            DataUsageCheckScheduler.schedule(appContext)
            ensureAutoClean(appContext)
            ensureDailySnapshot(appContext)
            ensureMorningReport(appContext)
            ensureAutoBackup(appContext)
            Log.i(TAG, "WorkScheduler.ensureAll: all jobs re-asserted")
        }.onFailure { error ->
            Log.w(TAG, "WorkScheduler.ensureAll failed", error)
        }
    }

    /** Re-asserts only auto-backup (schedule toggle / frequency change). */
    suspend fun ensureAutoBackup(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            val schedule = BackupDestinationStore(appContext).readScheduleOnce()
            AutoBackupScheduler.schedule(appContext, schedule)
        }.onFailure { error ->
            Log.w(TAG, "WorkScheduler.ensureAutoBackup failed", error)
        }
    }

    /** Re-asserts only auto-clean (Clean settings toggle / frequency change). */
    suspend fun ensureAutoClean(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            val config = CleanSettingsStore(appContext).observeAutoClean().first()
            AutoCleanScheduler.schedule(appContext, config)
        }.onFailure { error ->
            Log.w(TAG, "WorkScheduler.ensureAutoClean failed", error)
        }
    }

    /** Re-asserts only the daily snapshot (Battery log switch change). */
    suspend fun ensureDailySnapshot(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            val enabled = BatteryLogPrefsStore(appContext).readOnce() ?: true
            DailySnapshotScheduler.schedule(appContext, enabled)
        }.onFailure { error ->
            Log.w(TAG, "WorkScheduler.ensureDailySnapshot failed", error)
        }
    }

    /** Re-asserts only the morning report (alarms time / toggle change). */
    suspend fun ensureMorningReport(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            val prefs = AlarmPrefsStore(appContext).readOnce()
            if (prefs != null) {
                MorningReportScheduler.schedule(appContext, prefs)
            }
        }.onFailure { error ->
            Log.w(TAG, "WorkScheduler.ensureMorningReport failed", error)
        }
    }

    /**
     * Runs one job right now (Settings → Developer options, "Run job
     * now"). Enqueues a one-time request for the job's worker — the
     * SAME worker class, so every gate still applies (threshold,
     * all-files access, snapshot switch). Replaces a previous run-now
     * request for the same job.
     */
    fun runNow(context: Context, job: ScheduledJob) {
        val appContext = context.applicationContext
        runCatching {
            val request = when (job) {
                ScheduledJob.TRASH_PURGE ->
                    OneTimeWorkRequestBuilder<TrashPurgeWorker>().build()
                ScheduledJob.AUTO_CLEAN ->
                    OneTimeWorkRequestBuilder<AutoCleanWorker>().build()
                ScheduledJob.DAILY_SNAPSHOT ->
                    OneTimeWorkRequestBuilder<DailyBatterySnapshotWorker>().build()
                ScheduledJob.BATTERY_SAFETY ->
                    OneTimeWorkRequestBuilder<BatterySafetyWorker>().build()
                ScheduledJob.DATA_USAGE_CHECK ->
                    OneTimeWorkRequestBuilder<com.shabab.rubidium.data.real.usage.DataUsageCheckWorker>().build()
                ScheduledJob.MORNING_REPORT ->
                    OneTimeWorkRequestBuilder<com.shabab.rubidium.data.real.battery.alarms.MorningReportWorker>().build()
                ScheduledJob.AUTO_BACKUP ->
                    OneTimeWorkRequestBuilder<AutoBackupWorker>().build()
            }
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                "run_now_${job.uniqueName}",
                ExistingWorkPolicy.REPLACE,
                request
            )
            Log.i(TAG, "Run job now: ${job.label}")
        }.onFailure { error ->
            Log.w(TAG, "Run job now failed: ${job.label}", error)
        }
    }
}
