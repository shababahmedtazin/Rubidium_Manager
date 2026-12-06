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
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps
import com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine
import com.shabab.rubidium.data.real.readBatteryReading
import java.util.concurrent.TimeUnit

/**
 * W9.6 — the 15-minute battery safety worker.
 *
 * The monitor service's heartbeat is a coroutine `delay` while awake,
 * so Doze and a killed process leave gaps. This worker is the safety
 * net: every 15 minutes it writes a sample only when the last one is
 * older than 20 minutes ([BatteryStatsEngine.writeSampleIfStale],
 * the W9.1 hook) and prunes retention (samples 14 days, intervals 90
 * days — the W9.1 rule; daily rows are kept forever and are never
 * pruned here).
 *
 * The sample is built exactly like the service's (`BatteryMonitorService`
 * `takeSample`): the sticky battery intent via [readBatteryReading], screen state from
 * `PowerManager.isInteractive`, elapsed/uptime from [SystemClock]. The
 * engine is restored from Room first so an open session resumes from
 * its row instead of opening a duplicate. The stale check means the
 * worker almost never runs while the service is alive, so the two
 * engine instances (service + worker) practically never write
 * concurrently.
 *
 * Best-effort like the other workers: any failure is logged and
 * returns success — the periodic work runs again in 15 minutes.
 *
 * Registered by [WorkScheduler] (15-minute unique periodic work).
 * No exact alarms; no wake locks.
 */
class BatterySafetyWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return runCatching {
            val database = RubidiumDatabase.get(context)
            val engine = BatteryStatsEngine(database)
            engine.restore()
            val now = System.currentTimeMillis()
            val wrote = engine.writeSampleIfStale(now) { buildSample(context, now) }
            engine.pruneRetention(now)
            Log.i(
                WorkScheduler.TAG,
                "Battery safety: sample written=$wrote, retention pruned"
            )
            Result.success()
        }.getOrElse { error ->
            Log.w(WorkScheduler.TAG, "Battery safety worker failed", error)
            Result.success()
        }
    }

    private fun buildSample(context: Context, nowMs: Long): BatterySampleEntity? {
        val reading = context.readBatteryReading()
        if (reading.levelPercent < 0) return null
        val powerManager =
            context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return BatterySampleEntity(
            timestampEpochMs = nowMs,
            levelPercent = reading.levelPercent,
            isCharging = reading.isCharging,
            tempC = reading.tempC,
            voltageMv = reading.voltageMv.coerceAtLeast(-1),
            currentMa = BatteryMathOps.normalizeCurrentUa(reading.currentNowUa)?.let { it / 1000 },
            screenOn = powerManager.isInteractive,
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            uptimeMs = SystemClock.uptimeMillis(),
            chargeCounterUah = reading.chargeCounterUah,
            plugged = reading.plugged,
            status = reading.status
        )
    }
}

/** Scheduling entry points for the safety worker (owned by [WorkScheduler]). */
object BatterySafetyScheduler {

    /** Unique periodic-work name (also what W9.6 cancels on teardown). */
    const val UNIQUE_WORK_NAME = "battery_safety"

    /** Enqueues the 15-minute periodic work. `UPDATE` keeps its identity. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<BatterySafetyWorker>(
            15, TimeUnit.MINUTES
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
