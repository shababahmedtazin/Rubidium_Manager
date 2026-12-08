package com.shabab.rubidium.data.real.usage

import android.content.Context
import android.util.Log
import com.shabab.rubidium.data.UsedPhoneRepository
import com.shabab.rubidium.data.local.DataUsageDayEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.DataUsageDayPoint
import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.model.DataUsagePlan
import com.shabab.rubidium.data.model.DataUsageSnapshot
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.PermissionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import java.time.LocalDate
import java.time.ZoneId

/**
 * W9.4 — real data-usage repository.
 *
 * Wraps the fake [UsedPhoneRepository] and overrides ONLY the
 * data-usage methods (the same wrap-the-fake pattern as
 * RealLabRepository / RealUtilityRepository); spec check, battery log
 * and condition report still come from the fake until W10 builds
 * RealUsedPhoneRepository.
 *
 * Device totals come from [NetworkStatsReader.deviceTotals] (W7.3's
 * reader, extended with a device-level query — no second NetworkStats
 * wrapper). The per-day chart queries one [deviceTotals] per day in
 * range (≤ 31 calls, IO) with completed days cached in Room
 * `data_usage_day`; today is always re-read and never cached (its
 * value is still growing). The per-app ranking is NOT computed here:
 * [com.shabab.rubidium.ui.usedphone.DataUsageViewModel] still builds
 * it from the W7.3 per-app series in AppRepository.
 *
 * Usage access missing → [ResourceState.Error] (the screen shows its
 * usage-access explainer instead — the ViewModel gates on the real
 * AppOps state, so an error here is never displayed as data). A
 * failed totals read is likewise an error, never zeros. Mobile
 * Limited → the snapshot carries `mobileLimited = true` and the
 * mobile/plan numbers are 0-but-unknown; the screen renders "—" and
 * disables the plan card.
 *
 * Alerts: after every successful snapshot load the shared
 * [DataUsageAlertChecker] runs once (throttled to one check per
 * 5 minutes per cycle, in-memory) — this is the "run once when the
 * screen opens" trigger; the 30-minute worker is the other trigger.
 */
class RealDataUsageRepository(
    context: Context,
    delegate: UsedPhoneRepository
) : UsedPhoneRepository by delegate {

    private val appContext = context.applicationContext
    private val database: RubidiumDatabase = RubidiumDatabase.get(appContext)
    private val networkStatsReader = NetworkStatsReader(appContext, appContext.packageManager)
    private val planStore = DataUsagePlanStore(appContext)
    private val permissionManager = PermissionManager(appContext)

    private val periodFlow = MutableStateFlow(DataUsagePeriod.CYCLE)
    private val refreshTick = MutableStateFlow(0L)
    private val errorFlow = MutableStateFlow(false)

    /** In-memory throttle for the screen-open alert check. */
    private var lastAlertCheckMs: Long = 0L
    private var lastAlertCheckCycleKey: String? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeDataUsage(): Flow<ResourceState<DataUsageSnapshot>> =
        combine(periodFlow, planStore.observe(), refreshTick, errorFlow) { period, plan, _, hasError ->
            DataUsageLoadRequest(period, plan, hasError)
        }.transformLatest { request ->
            if (request.hasError) {
                emit(ResourceState.Error("Network traffic counters failed to respond"))
                return@transformLatest
            }
            emit(ResourceState.Loading)
            emit(loadSnapshot(request.period, request.plan))
            checkAlertsOnce(request.plan)
        }.flowOn(Dispatchers.IO)

    override suspend fun selectDataUsagePeriod(period: DataUsagePeriod) {
        periodFlow.value = period
    }

    override suspend fun updatePlanLimitGb(limitGb: Float) {
        planStore.setLimitGb(limitGb)
    }

    override suspend fun updateBillingCycleDay(day: Int) {
        planStore.setCycleDay(day)
    }

    override suspend fun setPlanAlerts(alert80: Boolean, alert100: Boolean) {
        planStore.setAlerts(alert80, alert100)
    }

    override suspend fun refreshDataUsage(simulateError: Boolean) {
        errorFlow.value = simulateError
        refreshTick.value = System.currentTimeMillis()
    }

    private suspend fun loadSnapshot(
        period: DataUsagePeriod,
        plan: DataUsagePlanPrefs
    ): ResourceState<DataUsageSnapshot> {
        if (permissionManager.specialAccessStatus(AppPermissionKind.USAGE_ACCESS)
            !is LabAvailability.Available
        ) {
            return ResourceState.Error("Usage access is off")
        }
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val cycleStart = DataUsageMath.cycleStartDate(today, plan.cycleDay)
        val cycleStartMs = cycleStart.atStartOfDay(zone).toInstant().toEpochMilli()
        val periodStartMs = DataUsageMath.periodStartMs(period, nowMs, plan.cycleDay, zone)
        val totals = networkStatsReader.deviceTotals(periodStartMs, nowMs)
            ?: return ResourceState.Error("Couldn't read network totals")
        // The cycle total is a second window unless the period IS the cycle.
        val cycleTotals = if (period == DataUsagePeriod.CYCLE) {
            totals
        } else {
            networkStatsReader.deviceTotals(cycleStartMs, nowMs)
                ?: return ResourceState.Error("Couldn't read cycle totals")
        }
        val mobileLimited = totals.mobileLimited || cycleTotals.mobileLimited
        val daily = loadDailyBreakdown(period, nowMs, plan.cycleDay, zone)
        val limitBytes = DataUsageMath.gbToBytes(plan.limitGb)
        val usedMobileBytes = if (mobileLimited) 0L else cycleTotals.mobileBytes
        val usedPct = if (mobileLimited) 0
        else DataUsageMath.usedPercent(usedMobileBytes, limitBytes)
        val daysLeft = DataUsageMath.cycleDaysRemaining(today, plan.cycleDay)
        return ResourceState.Success(
            DataUsageSnapshot(
                period = period,
                wifiTotalMb = DataUsageMath.bytesToMb(totals.wifiBytes),
                mobileTotalMb = DataUsageMath.bytesToMb(totals.mobileBytes),
                dailyBreakdown = daily,
                plan = DataUsagePlan(
                    monthlyLimitGb = plan.limitGb,
                    billingCycleDay = plan.cycleDay,
                    alertAt80Percent = plan.alert80,
                    alertAt100Percent = plan.alert100
                ),
                cycleMobileUsedMb = DataUsageMath.bytesToMb(usedMobileBytes),
                dailyBudgetMb = if (mobileLimited) 0f else
                    DataUsageMath.dailyBudgetMb(limitBytes, usedMobileBytes, daysLeft),
                cycleUsedPercent = usedPct,
                cycleDaysRemaining = daysLeft,
                alert80Triggered = plan.alert80 && usedPct >= 80,
                alert100Triggered = plan.alert100 && usedPct >= 100,
                mobileLimited = mobileLimited,
                cycleDaysElapsed = DataUsageMath.cycleDaysElapsed(today, plan.cycleDay),
                monthDaysElapsed = today.dayOfMonth
            )
        )
    }

    /**
     * Per-day chart: one device-totals query per day in range.
     * Completed days come from the Room cache when present; today is
     * always re-read and never cached. A day whose query fails falls
     * back to 0 for that bar only (the period totals above already
     * succeeded, so this is a transient read — the totals stay
     * correct and the bar is re-read on the next load).
     */
    private suspend fun loadDailyBreakdown(
        period: DataUsagePeriod,
        nowMs: Long,
        cycleDay: Int,
        zone: ZoneId
    ): List<DataUsageDayPoint> {
        val windows = DataUsageMath.dayWindowsForPeriod(period, nowMs, cycleDay, zone)
        val dao = database.dataUsageDayDao()
        val todayStartMs = UsageWindows.todayStart(nowMs, zone)
        // Prune rows older than 35 days (best-effort; the cache is a
        // performance aid, never the source of truth).
        runCatching {
            val cutoff = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
                .minusDays(35).atStartOfDay(zone).toInstant().toEpochMilli()
            dao.pruneOlderThan(cutoff)
        }.onFailure { Log.w(TAG, "data_usage_day prune failed", it) }
        return windows.map { window ->
            val isToday = window.startMs == todayStartMs
            if (!isToday) {
                val cached = runCatching { dao.get(window.startMs) }.getOrNull()
                if (cached != null) {
                    return@map DataUsageDayPoint(
                        window.label,
                        DataUsageMath.bytesToMb(cached.wifiBytes),
                        DataUsageMath.bytesToMb(cached.mobileBytes)
                    )
                }
            }
            val dayTotals = networkStatsReader.deviceTotals(
                window.startMs,
                minOf(window.endMs, nowMs)
            )
            if (dayTotals == null) {
                Log.w(TAG, "day totals failed for ${window.label}, showing 0 for that bar")
                DataUsageDayPoint(window.label, 0f, 0f)
            } else {
                // Cache completed days only, and only when mobile was
                // not Limited (a Limited day's mobile 0 is not real).
                if (!isToday && !dayTotals.mobileLimited) {
                    runCatching {
                        dao.upsert(
                            DataUsageDayEntity(window.startMs, dayTotals.wifiBytes, dayTotals.mobileBytes)
                        )
                    }.onFailure { Log.w(TAG, "data_usage_day upsert failed", it) }
                }
                DataUsageDayPoint(
                    window.label,
                    DataUsageMath.bytesToMb(dayTotals.wifiBytes),
                    DataUsageMath.bytesToMb(dayTotals.mobileBytes)
                )
            }
        }
    }

    /**
     * The screen-open alert trigger (throttled: at most once per
     * 5 minutes per cycle — plan edits re-emit the flow and must not
     * re-run the check every time; the DataStore notified keys are
     * the real once-per-cycle guard).
     */
    private suspend fun checkAlertsOnce(plan: DataUsagePlanPrefs) {
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val cycleKey = DataUsageAlertEvaluator.cycleKey(
            DataUsageMath.cycleStartDate(today, plan.cycleDay)
        )
        if (nowMs - lastAlertCheckMs < ALERT_CHECK_THROTTLE_MS &&
            lastAlertCheckCycleKey == cycleKey
        ) {
            return
        }
        lastAlertCheckMs = nowMs
        lastAlertCheckCycleKey = cycleKey
        runCatching {
            DataUsageAlertChecker.checkNow(appContext, networkStatsReader, planStore, nowMs, zone)
        }.onFailure { Log.w(TAG, "screen-open data-usage alert check failed", it) }
    }

    private data class DataUsageLoadRequest(
        val period: DataUsagePeriod,
        val plan: DataUsagePlanPrefs,
        val hasError: Boolean
    )

    companion object {
        private const val TAG = "RealDataUsageRepository"
        private const val ALERT_CHECK_THROTTLE_MS = 5 * 60_000L
    }
}
