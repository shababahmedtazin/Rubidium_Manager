package com.shabab.rubidium.data.real.battery.history

import android.content.Context
import com.shabab.rubidium.data.local.BatterySessionEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.BatteryHistoryRepository
import com.shabab.rubidium.data.model.BatterySessionKind
import com.shabab.rubidium.data.model.BatterySessionRecord
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefsStore
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps
import com.shabab.rubidium.data.real.battery.health.BatteryHealthEstimator
import com.shabab.rubidium.data.real.battery.health.DesignCapacityResolver
import com.shabab.rubidium.data.real.battery.health.buildChargeSessionInput
import com.shabab.rubidium.data.real.battery.health.loadSpecDesignCapacityMah
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * W9.3 — real battery history from the W9.1 engine's Room tables.
 *
 * One row per charge/discharge session (newest first, most recent 60):
 * - charge: from→to, duration, avg W (mean |current| × voltage over the
 *   session's charging samples, stored by the engine), wear = the
 *   capacity deficit that session's charge counter implies, in % of
 *   design (null when the session is invalid or the design is unknown);
 * - discharge: from→to, duration, avg drain %/h, screen-on share from
 *   the intervals overlapping the session.
 * The detail sheet's LineChart reads the session's stored compact
 * points (≤ 120); the still-open session builds its curve live from
 * its samples instead (its row has no stored points yet).
 *
 * Delete restores: [deleteSession] returns the deleted row so the
 * screen's Undo can put it back with its original id; [clearAllSessions]
 * returns every deleted row for the same reason. Deleting history only
 * touches `battery_sessions` — samples and intervals (the stats
 * screen's source) are untouched.
 */
class RealBatteryHistoryRepository(
    context: Context,
    private val database: RubidiumDatabase = RubidiumDatabase.get(context)
) : BatteryHistoryRepository {

    private val appContext = context.applicationContext
    private val refreshTrigger = MutableStateFlow(0)

    override fun observeSessions(): Flow<ResourceState<List<BatterySessionRecord>>> {
        val tickerFlow = flow {
            while (true) {
                emit(System.currentTimeMillis())
                delay(HISTORY_TICK_MS)
            }
        }
        return combine(tickerFlow, refreshTrigger) { _, _ ->
            buildRecords()
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun refresh() {
        refreshTrigger.value += 1
    }

    /** Deletes one session; returns the row so Undo can restore it. */
    suspend fun deleteSession(id: Long): BatterySessionEntity? {
        val row = database.batterySessionDao().getById(id) ?: return null
        database.batterySessionDao().deleteById(id)
        refreshTrigger.value += 1
        return row
    }

    /** Restores a session deleted by [deleteSession] (original id kept). */
    suspend fun restoreSession(session: BatterySessionEntity) {
        database.batterySessionDao().insertEntity(session)
        refreshTrigger.value += 1
    }

    /** Deletes every session; returns the rows so Undo can restore them. */
    suspend fun clearAllSessions(): List<BatterySessionEntity> {
        val rows = database.batterySessionDao().recent(HISTORY_LIMIT)
        database.batterySessionDao().clearAll()
        refreshTrigger.value += 1
        return rows
    }

    /** Restores sessions deleted by [clearAllSessions]. */
    suspend fun restoreSessions(sessions: List<BatterySessionEntity>) {
        sessions.forEach { database.batterySessionDao().insertEntity(it) }
        refreshTrigger.value += 1
    }

    private suspend fun buildRecords(): ResourceState<List<BatterySessionRecord>> =
        runCatching {
            val nowMs = System.currentTimeMillis()
            val sessions = database.batterySessionDao().recent(HISTORY_LIMIT)
            val lastLevel = database.batterySampleDao().lastSample()?.levelPercent
            val designCapacityMah = DesignCapacityResolver.resolve(
                appContext.loadSpecDesignCapacityMah(),
                AlarmPrefsStore(appContext).readOnce()?.ratedCapacityMah
            )
            val records = sessions.map { session ->
                buildRecord(session, nowMs, lastLevel, designCapacityMah)
            }
            ResourceState.Success(records)
        }.getOrElse { error ->
            ResourceState.Error("Battery history unreadable: ${error.message}")
        }

    private suspend fun buildRecord(
        session: BatterySessionEntity,
        nowMs: Long,
        lastLevel: Int?,
        designCapacityMah: Int?
    ): BatterySessionRecord {
        val isCharge = session.kind == "CHARGE"
        val endTs = session.endTs ?: nowMs
        val fromPercent = (session.startLevelFrac * 100f).toInt().coerceIn(0, 100)
        val endFrac = session.endLevelFrac
        val toPercent = if (endFrac != null) {
            (endFrac * 100f).toInt().coerceIn(0, 100)
        } else {
            lastLevel ?: fromPercent
        }
        val samples = database.batterySampleDao().between(session.startTs, endTs)
        val intervals = database.batteryIntervalDao().between(session.startTs, endTs)
        val peakTemp = samples.mapNotNull { it.tempC }.maxOrNull()
        val screenOnShare = screenOnSharePercent(intervals, session.startTs, endTs)
        val wearPercent = if (isCharge) {
            val input = buildChargeSessionInput(database, session)
            BatteryHealthEstimator.wearForSession(input, designCapacityMah)?.second
        } else {
            null
        }
        val avgDrainPerHour = if (!isCharge) {
            val hours = (endTs - session.startTs) / 3_600_000f
            val drop = fromPercent - toPercent
            if (hours > 0f && drop > 0) drop / hours else null
        } else {
            null
        }
        val curvePoints = if (session.chartPointsJson.isNotBlank()) {
            BatteryMathOps.decodeChartPoints(session.chartPointsJson)
                .map { it.levelFrac * 100f }
        } else {
            // Still-open session: no stored points yet — downsample its samples.
            BatteryMathOps.downsample(
                samples.map {
                    com.shabab.rubidium.data.real.battery.engine.ChartPoint(
                        it.timestampEpochMs, it.levelPercent / 100f
                    )
                }
            ).map { it.levelFrac * 100f }
        }
        return BatterySessionRecord(
            id = session.id.toString(),
            kind = if (isCharge) BatterySessionKind.CHARGE else BatterySessionKind.DISCHARGE,
            whenLabel = whenLabel(session.startTs, endTs, session.endTs == null, nowMs),
            fromPercent = fromPercent,
            toPercent = toPercent,
            durationLabel = formatSessionDuration(endTs - session.startTs),
            avgWatts = session.avgPowerWatts,
            avgDrainPerHour = avgDrainPerHour,
            peakTempCelsius = peakTemp,
            estimatedWearPercent = wearPercent,
            curvePoints = curvePoints,
            screenOnSharePercent = screenOnShare
        )
    }

    companion object {
        /** Most recent sessions shown (bounds the per-session queries). */
        const val HISTORY_LIMIT = 60

        /** Re-query while the screen is visible (a session may close). */
        const val HISTORY_TICK_MS = 60_000L
    }
}

/** "12h 00m", "1h 18m", "47m" — matches the history card's style. */
fun formatSessionDuration(durationMs: Long): String {
    val totalMinutes = (durationMs.coerceAtLeast(0L) / 60_000L).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        String.format(Locale.US, "%dh %02dm", hours, minutes)
    } else {
        String.format(Locale.US, "%dm", minutes)
    }
}

/** "Today · 07:15 → 23:40" / "Yesterday · 10:20 → Now" / "3 days ago · …". */
fun whenLabel(
    startTs: Long,
    endTs: Long,
    isOpen: Boolean,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault()
): String {
    val startDay = Instant.ofEpochMilli(startTs).atZone(zoneId).toLocalDate()
    val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
    val daysAgo = java.time.temporal.ChronoUnit.DAYS.between(startDay, today).toInt()
    val dayLabel = when {
        daysAgo <= 0 -> "Today"
        daysAgo == 1 -> "Yesterday"
        daysAgo <= 6 -> "$daysAgo days ago"
        else -> startDay.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
    }
    val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val startTime = Instant.ofEpochMilli(startTs).atZone(zoneId).format(timeFormat)
    val endTime = if (isOpen) {
        "Now"
    } else {
        Instant.ofEpochMilli(endTs).atZone(zoneId).format(timeFormat)
    }
    return "$dayLabel · $startTime → $endTime"
}

/**
 * Screen-on share of a session window: screen-on interval time ÷ total
 * interval time, clipped to the window. Null when no interval covers
 * the window (nothing to share).
 */
fun screenOnSharePercent(
    intervals: List<com.shabab.rubidium.data.local.BatteryIntervalEntity>,
    fromTs: Long,
    toTs: Long
): Float? {
    var screenOnMs = 0L
    var totalMs = 0L
    for (interval in intervals) {
        val start = maxOf(interval.startTs, fromTs)
        val end = minOf(interval.endTs, toTs)
        val span = (end - start).coerceAtLeast(0L)
        if (span == 0L) continue
        totalMs += span
        if (interval.kind == "SCREEN_ON") screenOnMs += span
    }
    if (totalMs == 0L) return null
    return (screenOnMs * 100f / totalMs).coerceIn(0f, 100f)
}
