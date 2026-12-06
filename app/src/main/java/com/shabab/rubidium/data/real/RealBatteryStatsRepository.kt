package com.shabab.rubidium.data.real

import android.content.Context
import android.os.BatteryManager
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.BatteryStatsRepository
import com.shabab.rubidium.data.model.BatteryStatsSnapshot
import com.shabab.rubidium.data.model.BatteryStatsWindow
import com.shabab.rubidium.data.model.BatteryWindowStats
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.engine.BatteryMath
import com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * W9.1 — real battery statistics, rebuilt on [BatteryStatsEngine].
 *
 * Current values come from the sticky battery intent (no permission
 * needed). History, drain rates, awake/deep-sleep and charge spans come
 * from the engine's Room tables (samples, intervals, baselines,
 * sessions), written by
 * [com.shabab.rubidium.data.service.BatteryMonitorService].
 *
 * Honesty rules, enforced here and in the engine:
 * - A window with too little data (< 20 min span or < 2 samples) is
 *   OMITTED from the map — the screen falls back to the first available
 *   window, and shows its empty state when no window has data yet.
 *   Never invent a drain rate.
 * - Awake / deep-sleep / held-awake are REAL now: uptime-vs-elapsed
 *   inside screen-off intervals (W9.1). Intervals that predate the
 *   uptime columns count as fully awake, never as invented sleep.
 * - Drain is labelled "Estimated" by the screen whenever the engine's
 *   intervals used the integer level instead of the charge counter.
 * - Charge speed is the mean |current| × voltage over the last
 *   completed charge session; without one it reports 0 W. Overnight
 *   drain is the longest night-time screen-off interval.
 */
class RealBatteryStatsRepository(
    context: Context,
    private val database: RubidiumDatabase = RubidiumDatabase.get(context),
    private val engine: BatteryStatsEngine = BatteryStatsEngine(database)
) : BatteryStatsRepository {

    private val appContext = context.applicationContext
    private val refreshTrigger = MutableStateFlow(0)

    private companion object {
        const val SAMPLE_RETENTION_MS = BatteryMath.SAMPLE_RETENTION_MS
    }

    override fun observeBatteryStats(): Flow<ResourceState<BatteryStatsSnapshot>> {
        val samplesFlow = database.batterySampleDao()
            .observeSince(System.currentTimeMillis() - SAMPLE_RETENTION_MS)
        val tickerFlow = flow {
            while (true) {
                emit(System.currentTimeMillis())
                delay(60_000L)
            }
        }
        return combine(samplesFlow, tickerFlow, refreshTrigger) { _, _, _ ->
            buildSnapshot()
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun refresh() {
        refreshTrigger.value += 1
    }

    /**
     * W9.2 — one-shot snapshot for the monitor service's notification
     * (same builder as the flow, no ticker). Returns an Error when the
     * battery state is unreadable; the service then posts with live
     * values only.
     */
    suspend fun snapshotNow(): ResourceState<BatteryStatsSnapshot> = buildSnapshot()

    private suspend fun buildSnapshot(): ResourceState<BatteryStatsSnapshot> {
        val reading = appContext.readBatteryReading()
        if (reading.levelPercent < 0) {
            return ResourceState.Error("Battery state unreadable on this device.")
        }
        val now = System.currentTimeMillis()
        val bootWallMs = engine.bootWallMs(now)

        val windows = linkedMapOf<BatteryStatsWindow, BatteryWindowStats>()
        for (window in BatteryStatsWindow.entries) {
            engine.windowStats(window, now, bootWallMs)?.let { windows[window] = it }
        }
        val history = engine.history24h(now)

        val statusSummary = when {
            reading.status == BatteryManager.BATTERY_STATUS_FULL -> "Full"
            reading.isCharging -> "Charging"
            else -> "Discharging"
        }

        return ResourceState.Success(
            BatteryStatsSnapshot(
                currentLevelPercent = reading.levelPercent,
                isCharging = reading.isCharging,
                statusSummary = statusSummary,
                windows = windows,
                history24h = history
            )
        )
    }

    /** Prunes samples/intervals past retention (called by the monitor service). */
    suspend fun pruneOldSamples() = withContext(Dispatchers.IO) {
        engine.pruneRetention(System.currentTimeMillis())
    }
}
