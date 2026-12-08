package com.shabab.rubidium.data.real.battery.health

import android.content.Context
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.BatteryChargeBandWear
import com.shabab.rubidium.data.model.BatteryHealthRepository
import com.shabab.rubidium.data.model.BatteryHealthSnapshot
import com.shabab.rubidium.data.model.BatteryHealthVerdict
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefsStore
import com.shabab.rubidium.data.real.readCycleCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * W9.3 — real battery health from the OS report or charging sessions.
 *
 * Sources (prompt order):
 * 1. `BATTERY_PROPERTY_STATE_OF_HEALTH` (API 34) in 1..100 → the
 *    primary "reported health %" ("Reported by Android").
 * 2. Otherwise the [BatteryHealthEstimator] median of the last 5 valid
 *    charging sessions against the resolved design capacity
 *    (spec sheet → user-entered rated capacity). Shown only after ≥ 2
 *    valid sessions; otherwise the snapshot carries the "needs N more
 *    charges" note and no health %.
 * 3. Design capacity unknown → the estimated capacity in mAh only, and
 *    the screen offers "Add rated capacity".
 *
 * Cycles come from `EXTRA_CYCLE_COUNT` (API 34) only — never estimated.
 * The static wear-by-charge-band chart is educational content (the tip
 * panel), not measured data: the same multipliers for every phone.
 *
 * [healthSummary] is the same snapshot the Battery module's health rows
 * read, so the module and the Health screen can never disagree.
 */
class RealBatteryHealthRepository(
    context: Context,
    private val database: RubidiumDatabase = RubidiumDatabase.get(context)
) : BatteryHealthRepository {

    private val appContext = context.applicationContext
    private val alarmPrefsStore = AlarmPrefsStore(appContext)
    private val refreshTrigger = MutableStateFlow(0)

    override fun observeBatteryHealth(): Flow<ResourceState<BatteryHealthSnapshot>> {
        val tickerFlow = flow {
            while (true) {
                emit(System.currentTimeMillis())
                delay(HEALTH_TICK_MS)
            }
        }
        return combine(tickerFlow, refreshTrigger) { _, _ ->
            buildSnapshot()
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun refresh() {
        refreshTrigger.value += 1
    }

    /** The same snapshot the Battery module's health rows read. */
    suspend fun healthSummary(): ResourceState<BatteryHealthSnapshot> = buildSnapshot()

    /** Persists the user-entered rated capacity (null clears it). */
    suspend fun setRatedCapacityMah(mah: Int?) {
        alarmPrefsStore.setRatedCapacityMah(mah)
        refreshTrigger.value += 1
    }

    private suspend fun buildSnapshot(): ResourceState<BatteryHealthSnapshot> =
        runCatching {
            val cycles = appContext.readCycleCount()
            val designCapacityMah = DesignCapacityResolver.resolve(
                appContext.loadSpecDesignCapacityMah(),
                alarmPrefsStore.readOnce()?.ratedCapacityMah
            )
            val chargeSessions = database.batterySessionDao()
                .recentCompletedCharge(HEALTH_SESSIONS)
            val inputs = chargeSessions.map { buildChargeSessionInput(database, it) }
            // No OS-reported SOH: BATTERY_PROPERTY_STATE_OF_HEALTH is
            // @SystemApi (see BatteryReadings.kt) — the estimator is the
            // only source, so reportedByAndroid is always false here.
            val estimate = BatteryHealthEstimator.estimateHealth(
                null, inputs, designCapacityMah
            )
            val lastSession = chargeSessions.firstOrNull()
            val lastWear = lastSession?.let {
                BatteryHealthEstimator.wearForSession(
                    buildChargeSessionInput(database, it), designCapacityMah
                )
            }
            val lastSpan = lastSession?.let {
                val from = (it.startLevelFrac * 100f).toInt().coerceIn(0, 100)
                val to = ((it.endLevelFrac ?: it.startLevelFrac) * 100f).toInt().coerceIn(0, 100)
                "$from% → $to%"
            } ?: "—"
            ResourceState.Success(
                BatteryHealthSnapshot(
                    healthPercent = estimate.healthPercent,
                    verdict = estimate.verdict?.let { verdict ->
                        when (verdict) {
                            com.shabab.rubidium.data.real.battery.health.BatteryHealthVerdict.GOOD ->
                                BatteryHealthVerdict.GOOD
                            com.shabab.rubidium.data.real.battery.health.BatteryHealthVerdict.FAIR ->
                                BatteryHealthVerdict.FAIR
                            com.shabab.rubidium.data.real.battery.health.BatteryHealthVerdict.REPLACE_SOON ->
                                BatteryHealthVerdict.REPLACE_SOON
                        }
                    },
                    estimatedCapacityMah = estimate.estimatedCapacityMah,
                    designCapacityMah = estimate.designCapacityMah,
                    chargeCycles = cycles,
                    lastSessionWearPercent = lastWear?.second,
                    lastSessionSpanLabel = lastSpan,
                    remainingChargesForStable = estimate.sessionsNeeded,
                    minChargeSpanPercent = MIN_CHARGE_SPAN_PERCENT,
                    wearByChargeBand = STATIC_WEAR_BANDS,
                    reportedByAndroid = estimate.source == BatteryHealthSource.REPORTED_BY_ANDROID
                )
            )
        }.getOrElse { error ->
            ResourceState.Error("Battery health unreadable: ${error.message}")
        }

    companion object {
        /** Re-query while the screen is visible (a charge may complete). */
        const val HEALTH_TICK_MS = 60_000L

        /** Sessions feeding the median (the estimator takes the newest 5). */
        const val HEALTH_SESSIONS = 10

        /** Minimum charge span for a valid session (prompt rule). */
        const val MIN_CHARGE_SPAN_PERCENT = 30

        /**
         * Static wear-by-charge-band explainer (tip panel). Relative wear
         * multipliers for lithium-ion charging bands — the same for every
         * phone, not measured data.
         */
        val STATIC_WEAR_BANDS: List<BatteryChargeBandWear> = listOf(
            BatteryChargeBandWear("20–40%", "0.2x", 0.16f, false),
            BatteryChargeBandWear("40–60%", "0.3x", 0.25f, false),
            BatteryChargeBandWear("60–80%", "0.5x", 0.42f, false),
            BatteryChargeBandWear("80–100%", "1.2x+", 1.00f, true)
        )
    }
}
