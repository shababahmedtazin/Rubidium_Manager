package com.shabab.rubidium.data.real.apps.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.real.work.WorkSchedulePolicy
import java.util.concurrent.TimeUnit

/** Scheduling entry points for auto-backup (owned by [com.shabab.rubidium.data.real.work.WorkScheduler]). */
object AutoBackupScheduler {

    /** Unique periodic-work name (also what WorkScheduler cancels on toggle-off). */
    const val UNIQUE_WORK_NAME = "auto_backup"

    /**
     * Enqueues the periodic work for [schedule] (or cancels it when
     * auto-backup is off). `UPDATE` keeps the existing work's identity
     * while applying a new period when the frequency changes.
     */
    fun schedule(context: Context, schedule: AutoBackupSchedule) {
        when (val decision = WorkSchedulePolicy.autoBackupDecision(schedule)) {
            is WorkSchedulePolicy.AutoBackupDecision.Schedule -> {
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .apply {
                        if (decision.requireWifi) {
                            setRequiredNetworkType(NetworkType.UNMETERED)
                        }
                        if (decision.requireCharging) {
                            setRequiresCharging(true)
                        }
                    }
                    .build()
                val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
                    decision.periodDays, TimeUnit.DAYS
                )
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
            WorkSchedulePolicy.AutoBackupDecision.Cancel -> cancel(context)
        }
    }

    /** Cancels the periodic work (auto-backup off, or W10.6 teardown). */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
