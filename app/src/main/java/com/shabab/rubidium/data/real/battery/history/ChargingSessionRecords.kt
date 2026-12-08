package com.shabab.rubidium.data.real.battery.history

import com.shabab.rubidium.data.local.BatterySampleEntity
import com.shabab.rubidium.data.local.BatterySessionEntity
import com.shabab.rubidium.data.model.ChargingSessionRecord
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * W10.1b — charging sessions from the real W9.1 engine.
 *
 * The Room `battery_sessions` table (written by [com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine]
 * while the monitor service runs) is the only source. Before W10.1b
 * the Battery module showed five seeded sessions ("Today 08:10–08:42,
 * 54% → 82%, 18.4 W" …) from the fake; with no recorded sessions the
 * list is empty (the screen already has its empty state) — never
 * seeded.
 *
 * Peak watts is the highest |current| × voltage over the samples
 * inside the session window; when the window has no samples with a
 * current reading it falls back to the engine's stored session mean
 * (`avgPowerWatts`), and to 0 when even that is absent.
 */
object ChargingSessionRecords {

    /** Maps the most recent completed charge sessions (newest first). */
    fun toRecords(
        sessions: List<BatterySessionEntity>,
        samples: List<BatterySampleEntity>,
        nowMs: Long
    ): List<ChargingSessionRecord> =
        sessions.map { toRecord(it, samples, nowMs) }

    fun toRecord(
        session: BatterySessionEntity,
        samples: List<BatterySampleEntity>,
        nowMs: Long
    ): ChargingSessionRecord {
        val endTs = session.endTs ?: session.startTs
        val startPct = (session.startLevelFrac * 100f).roundToInt().coerceIn(0, 100)
        val endPct = ((session.endLevelFrac ?: session.startLevelFrac) * 100f).roundToInt().coerceIn(0, 100)
        return ChargingSessionRecord(
            id = "chg_${session.id}",
            dateLabel = dateLabel(endTs, nowMs),
            windowLabel = "${timeLabel(session.startTs)} – ${timeLabel(endTs)}",
            rangeLabel = "$startPct% -> $endPct%",
            peakWatts = peakWatts(session, samples),
            durationLabel = durationLabel(endTs - session.startTs)
        )
    }

    /** "Today" / "Yesterday" / "Nov 12" for the session's end. */
    fun dateLabel(ts: Long, nowMs: Long): String {
        val day = Calendar.getInstance().apply { timeInMillis = ts }.dayOfYearKey()
        val today = Calendar.getInstance().apply { timeInMillis = nowMs }.dayOfYearKey()
        val yesterday = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, -1)
        }.dayOfYearKey()
        return when (day) {
            today -> "Today"
            yesterday -> "Yesterday"
            else -> SimpleDateFormat("MMM d", Locale.US).format(Date(ts))
        }
    }

    private fun Calendar.dayOfYearKey(): String =
        "${get(Calendar.YEAR)}-${get(Calendar.DAY_OF_YEAR)}"

    private fun timeLabel(ts: Long): String =
        SimpleDateFormat("HH:mm", Locale.US).format(Date(ts))

    /** "32m" / "1h 5m" for a session length in ms. */
    fun durationLabel(spanMs: Long): String {
        val minutes = (spanMs.coerceAtLeast(0L) / 60_000L).toInt()
        return if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"
    }

    /** Highest |current| × voltage inside the session window, else the stored session mean, else 0. */
    fun peakWatts(session: BatterySessionEntity, samples: List<BatterySampleEntity>): Float {
        val endTs = session.endTs ?: session.startTs
        var peak = 0f
        for (sample in samples) {
            if (sample.timestampEpochMs < session.startTs || sample.timestampEpochMs > endTs) continue
            val currentMa = sample.currentMa ?: continue
            if (sample.voltageMv <= 0) continue
            val watts = kotlin.math.abs(currentMa / 1000f) * (sample.voltageMv / 1000f)
            if (watts > peak) peak = watts
        }
        if (peak > 0f) return peak
        return session.avgPowerWatts ?: 0f
    }
}
