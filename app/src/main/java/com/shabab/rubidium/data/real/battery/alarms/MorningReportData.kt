package com.shabab.rubidium.data.real.battery.alarms

import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.real.battery.engine.BatteryIntervalInput
import com.shabab.rubidium.data.real.battery.engine.BatteryIntervalKind
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps

/**
 * W9.3 — builds the overnight data the morning report prints.
 *
 * Shared by [MorningReportWorker] (the posted notification) and the
 * alarms screen's preview (via its ViewModel), so the preview can
 * never drift from the notification.
 *
 * Window: 22:00 → report time (see [MorningReportFormatter.overnightWindow]).
 * "Enough data" needs BOTH: at least 3 hours of interval coverage in
 * the window, and a night-time screen-off unplugged interval to quote
 * (the longest one, via [BatteryMathOps.overnightDrain]). Without
 * either, the report is skipped — the screen was on all night, or the
 * phone was charging, or the monitor has not run long enough.
 */
object MorningReportDataBuilder {

    suspend fun build(
        database: RubidiumDatabase,
        nowMs: Long,
        reportHour: Int,
        reportMinute: Int
    ): OvernightReportData {
        val (windowStart, windowEnd) = MorningReportFormatter.overnightWindow(
            nowMs, reportHour, reportMinute
        )
        val entities = database.batteryIntervalDao().since(windowStart)
            .filter { it.endTs > windowStart && it.startTs < windowEnd }
        val coverageMs = entities.sumOf { entity ->
            val start = maxOf(entity.startTs, windowStart)
            val end = minOf(entity.endTs, windowEnd)
            (end - start).coerceAtLeast(0L)
        }
        val inputs = entities.map { entity ->
            BatteryIntervalInput(
                startTsMs = entity.startTs,
                endTsMs = entity.endTs,
                kind = if (entity.kind == BatteryIntervalKind.SCREEN_ON.name) {
                    BatteryIntervalKind.SCREEN_ON
                } else {
                    BatteryIntervalKind.SCREEN_OFF
                },
                plugged = entity.plugged,
                startLevelFrac = entity.startLevelFrac,
                endLevelFrac = entity.endLevelFrac,
                dElapsedMs = entity.dElapsedMs,
                dUptimeMs = entity.dUptimeMs,
                levelFromCounter = entity.levelFromCounter
            )
        }
        val overnight = BatteryMathOps.overnightDrain(inputs)
        val screenOnCount = entities.count {
            it.kind == BatteryIntervalKind.SCREEN_ON.name
        }
        val hasEnoughData = coverageMs >= MorningReportFormatter.MIN_DATA_MS &&
            overnight != null
        return OvernightReportData(
            dropPercent = overnight?.dropPercent ?: 0f,
            durationMs = overnight?.durationMs ?: 0L,
            idleDrainPerHour = overnight?.idleDrainPerHour ?: 0f,
            screenOnCount = screenOnCount,
            hasEnoughData = hasEnoughData
        )
    }
}
