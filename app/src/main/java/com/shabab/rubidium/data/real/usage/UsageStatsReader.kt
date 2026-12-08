package com.shabab.rubidium.data.real.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.util.Log

/**
 * W7.3 — UsageStatsManager reads.
 *
 * - Daily buckets (INTERVAL_DAILY) for the last N days: foreground ms,
 *   foreground-service ms (API 29+) and last-used per package per day.
 * - Today's foreground ms from MOVE_TO_FOREGROUND / MOVE_TO_BACKGROUND
 *   event pairing (see ForegroundPairing for the edge cases).
 *
 * Everything returns empty on error / without usage access — never throws
 * into the caller.
 */
class UsageStatsReader(context: Context) {

    private val usageStatsManager =
        context.applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    data class DailyStat(
        val packageName: String,
        val dayStartMs: Long,
        val fgMs: Long,
        val fgServiceMs: Long,
        val lastUsedMs: Long
    )

    /** INTERVAL_DAILY buckets for the last [days] days. */
    fun dailyStats(days: Int, nowMs: Long = System.currentTimeMillis()): List<DailyStat> {
        if (days < 1) return emptyList()
        val windows = UsageWindows.dayWindows(days, nowMs)
        val start = windows.first().first
        return runCatching {
            usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, nowMs)
                .mapNotNull { stat ->
                    val dayStart = UsageWindows.dayStart(stat.firstTimeStamp)
                    if (windows.none { (s, e) -> dayStart in s until e }) return@mapNotNull null
                    DailyStat(
                        packageName = stat.packageName,
                        dayStartMs = dayStart,
                        fgMs = stat.totalTimeInForeground,
                        fgServiceMs = stat.totalTimeForegroundServiceUsed,
                        lastUsedMs = stat.lastTimeUsed
                    )
                }
        }.onFailure { Log.w(TAG, "queryUsageStats failed", it) }.getOrDefault(emptyList())
    }

    /** Foreground ms per package today, from event pairing. */
    fun foregroundMsToday(nowMs: Long = System.currentTimeMillis()): Map<String, Long> {
        val start = UsageWindows.todayStart(nowMs)
        val events = runCatching {
            val usageEvents = usageStatsManager.queryEvents(start, nowMs)
            val event = UsageEvents.Event()
            val collected = mutableListOf<ForegroundEvent>()
            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.MOVE_TO_FOREGROUND ->
                        collected += ForegroundEvent(event.timeStamp, event.packageName, true)
                    UsageEvents.Event.MOVE_TO_BACKGROUND ->
                        collected += ForegroundEvent(event.timeStamp, event.packageName, false)
                }
            }
            collected
        }.onFailure { Log.w(TAG, "queryEvents failed", it) }.getOrDefault(emptyList())
        return ForegroundPairing.pairForegroundMs(events, start, nowMs)
    }

    companion object {
        private const val TAG = "UsageStatsReader"
    }
}
