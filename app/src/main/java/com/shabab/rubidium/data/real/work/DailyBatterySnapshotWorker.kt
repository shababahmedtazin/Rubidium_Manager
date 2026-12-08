package com.shabab.rubidium.data.real.work

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps
import com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine
import com.shabab.rubidium.data.real.battery.health.RealBatteryHealthRepository
import com.shabab.rubidium.data.real.readBatteryReading
import com.shabab.rubidium.data.real.readCycleCount
import java.util.concurrent.TimeUnit

/**
 * W9.6 — the daily battery snapshot worker.
 *
 * Only when "Log a daily snapshot" is on ([BatteryLogPrefsStore]).
 * Snapshots the last completed local day (yesterday) when it has
 * samples, else today when it has samples, else writes nothing — a
 * day with no samples never gets an invented 0% → 0% row. The row is
 * upserted by day, so a re-run replaces it instead of duplicating it.
 *
 * Fields come from the W9.1 engine data: levels and temperatures from
 * the day's samples, charge sessions from completed CHARGE sessions
 * overlapping the day, screen on/off from the day's closed intervals
 * (clipped to the window; the still-open interval is excluded, as in
 * W9.5's idle drain), the capacity estimate from the W9.3
 * session-median estimator, and the cycle delta from
 * `EXTRA_CYCLE_COUNT` against the previous row's anchor (null when the
 * phone does not report a count). Daily rows are kept forever.
 *
 * Best-effort like the other workers: any failure is logged and
 * returns success — the periodic work runs again tomorrow.
 *
 * Registered by [WorkScheduler] (daily unique periodic work).
 */
class DailyBatterySnapshotWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return runCatching {
            val enabled = BatteryLogPrefsStore(context).readOnce() ?: true
            if (!enabled) {
                Log.i(WorkScheduler.TAG, "Daily snapshot skipped: disabled in Battery log")
                return Result.success()
            }
            val database = RubidiumDatabase.get(context)
            val now = System.currentTimeMillis()
            val yesterdayWindow = DailySnapshotAggregator.yesterdayWindowMs(now)
            val todayWindow = DailySnapshotAggregator.dayWindowMs(now)
            val yesterdaySamples = database.batterySampleDao()
                .between(yesterdayWindow.first, yesterdayWindow.second)
            val todaySamples = database.batterySampleDao()
                .between(todayWindow.first, todayWindow.second)
            val window = DailySnapshotAggregator.chooseSnapshotWindow(
                now,
                yesterdaySamples.isNotEmpty(),
                todaySamples.isNotEmpty()
            )
            if (window == null) {
                Log.i(WorkScheduler.TAG, "Daily snapshot skipped: no battery samples yet")
                return Result.success()
            }
            val samples = if (window == yesterdayWindow) yesterdaySamples else todaySamples
            val sessions = database.batterySessionDao()
                .completedChargeBetween(window.first, window.second)
            val intervals = database.batteryIntervalDao()
                .between(window.first, window.second)
            val estCapacityUah = runCatching {
                val health = RealBatteryHealthRepository(context, database).healthSummary()
                (health as? ResourceState.Success)?.data?.estimatedCapacityMah
                    ?.let { it * 1000L }
            }.getOrNull()
            val cycleCountNow = runCatching { context.readCycleCount() }.getOrNull()
            val prevCycleCount = database.batteryDailyDao()
                .latestBefore(window.first)?.cycleCountAtSnapshot
            val row = DailySnapshotAggregator.build(
                dayStartMs = window.first,
                dayEndMs = window.second,
                samples = samples,
                chargeSessions = sessions,
                intervals = intervals,
                cycleCountNow = cycleCountNow,
                prevCycleCount = prevCycleCount,
                estCapacityUah = estCapacityUah
            )
            if (row == null) {
                Log.i(WorkScheduler.TAG, "Daily snapshot skipped: no samples in the chosen day")
                return Result.success()
            }
            database.batteryDailyDao().upsert(row)
            Log.i(
                WorkScheduler.TAG,
                "Daily snapshot: wrote day ${row.dayStartMs} " +
                    "(${row.startLevelPct}% → ${row.endLevelPct}%, " +
                    "${row.chargeSessions} charge sessions, " +
                    "capacity ${row.estCapacityUah?.let { "${it / 1000} mAh" } ?: "unknown"})"
            )
            Result.success()
        }.getOrElse { error ->
            Log.w(WorkScheduler.TAG, "Daily snapshot failed, skipping until tomorrow", error)
            Result.success()
        }
    }
}

/** Scheduling entry points for the daily snapshot (owned by [WorkScheduler]). */
object DailySnapshotScheduler {

    /** Unique periodic-work name (also what W9.6 cancels on toggle-off). */
    const val UNIQUE_WORK_NAME = "daily_battery_snapshot"

    /** Enqueues the daily periodic work (or cancels it when the switch is off). */
    fun schedule(context: Context, enabled: Boolean) {
        if (!enabled) {
            cancel(context)
            return
        }
        val request = PeriodicWorkRequestBuilder<DailyBatterySnapshotWorker>(
            24, TimeUnit.HOURS
        ).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** Cancels the periodic work (switch off, or W9.6 teardown). */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
