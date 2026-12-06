package com.shabab.rubidium.data.real.usage

import android.content.Context
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.ZoneId

/**
 * W9.4 — the shared plan-alert check.
 *
 * One function, two callers: the 30-minute [DataUsageCheckWorker]
 * and the data-usage screen itself (the repository runs it once when
 * the screen opens, so a threshold crossed while the app was closed
 * still surfaces without waiting for the next worker run). Both call
 * sites are best-effort: any failure is logged and the check simply
 * does not fire this time — the next run retries.
 *
 * The check never invents a notification: when usage access is off
 * the totals query returns null, when mobile is Limited the cycle
 * total is unknown, and when neither alert is enabled there is
 * nothing to evaluate — all three return without posting.
 */
object DataUsageAlertChecker {

    sealed interface CheckOutcome {
        data object NoAlertsEnabled : CheckOutcome
        data object TotalsUnavailable : CheckOutcome
        data object MobileLimited : CheckOutcome
        data object NotificationsDisabled : CheckOutcome
        data class NoThresholdCrossed(val usedPercent: Int) : CheckOutcome
        data class Fired(val fired80: Boolean, val fired100: Boolean, val usedPercent: Int) : CheckOutcome
    }

    /**
     * Reads the plan, measures this cycle's mobile use, evaluates the
     * once-per-cycle thresholds and posts + records whatever fires.
     * The notification is posted BEFORE its key is recorded, so a
     * crash between the two can only cause one duplicate — never a
     * lost alert.
     */
    suspend fun checkNow(
        context: Context,
        reader: NetworkStatsReader,
        planStore: DataUsagePlanStore,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): CheckOutcome {
        val plan = planStore.readOnce() ?: return CheckOutcome.TotalsUnavailable
        if (!plan.alert80 && !plan.alert100) return CheckOutcome.NoAlertsEnabled
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val cycleStart = DataUsageMath.cycleStartDate(today, plan.cycleDay)
        val cycleKey = DataUsageAlertEvaluator.cycleKey(cycleStart)
        val cycleStartMs = cycleStart.atStartOfDay(zone).toInstant().toEpochMilli()
        val totals = reader.deviceTotals(cycleStartMs, nowMs)
            ?: return CheckOutcome.TotalsUnavailable
        if (totals.mobileLimited) return CheckOutcome.MobileLimited
        val limitBytes = DataUsageMath.gbToBytes(plan.limitGb)
        val usedPercent = DataUsageMath.usedPercent(totals.mobileBytes, limitBytes)
        val decision = DataUsageAlertEvaluator.evaluate(
            DataUsageAlertInput(
                usedPercent = usedPercent,
                alert80Enabled = plan.alert80,
                alert100Enabled = plan.alert100,
                notifiedCycleKey80 = plan.notifiedCycleKey80,
                notifiedCycleKey100 = plan.notifiedCycleKey100,
                cycleKey = cycleKey
            )
        )
        if (!decision.fire80 && !decision.fire100) {
            return CheckOutcome.NoThresholdCrossed(usedPercent)
        }
        // Notifications off → post nothing AND record nothing: marking
        // the cycle "notified" for an alert that could not be delivered
        // would silently swallow it even if the user enables
        // notifications later in the same cycle. The screen's own
        // 80%/100% banner is the fallback until then.
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return CheckOutcome.NotificationsDisabled
        }
        val usedMb = DataUsageMath.bytesToMb(totals.mobileBytes)
        if (decision.fire80) {
            DataUsageNotifications.postPlanAlert(context, 80, usedPercent, plan.limitGb, usedMb)
            runCatching { planStore.markNotified80(cycleKey) }
                .onFailure { Log.w(TAG, "could not record 80% notification", it) }
        }
        if (decision.fire100) {
            DataUsageNotifications.postPlanAlert(context, 100, usedPercent, plan.limitGb, usedMb)
            runCatching { planStore.markNotified100(cycleKey) }
                .onFailure { Log.w(TAG, "could not record 100% notification", it) }
        }
        return CheckOutcome.Fired(decision.fire80, decision.fire100, usedPercent)
    }

    private const val TAG = "DataUsageAlertChecker"
}
