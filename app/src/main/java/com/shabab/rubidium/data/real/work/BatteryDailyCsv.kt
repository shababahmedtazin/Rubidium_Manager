package com.shabab.rubidium.data.real.work

import com.shabab.rubidium.data.local.BatteryDailyEntity
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * W9.6 — CSV export for the Room daily rows.
 *
 * Same columns as the Battery log screen's existing export, plus the
 * two screen-time columns the Room rows carry (`screen_on_ms`,
 * `screen_off_ms`). Rows are newest-first, matching the log screen's
 * entry order. Unknown values are empty fields, never zeros or "—":
 * an empty `cycles_added` means the phone does not report a cycle
 * count, not that zero cycles were added.
 */
object BatteryDailyCsv {

    const val HEADER =
        "date,start_level_pct,end_level_pct,charge_sessions,cycles_added," +
            "min_temp_c,max_temp_c,estimated_capacity_mah,screen_on_ms,screen_off_ms"

    fun build(
        rows: List<BatteryDailyEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = buildString {
        appendLine(HEADER)
        for (row in rows.sortedByDescending { it.dayStartMs }) {
            val date = Instant.ofEpochMilli(row.dayStartMs)
                .atZone(zoneId).toLocalDate().toString()
            val cycles = row.cyclesAdded?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
            val minTemp = row.minTempC?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
            val maxTemp = row.maxTempC?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
            val capacityMah = row.estCapacityUah?.let { (it / 1000L).toString() }.orEmpty()
            appendLine(
                listOf(
                    date,
                    row.startLevelPct.toString(),
                    row.endLevelPct.toString(),
                    row.chargeSessions.toString(),
                    cycles,
                    minTemp,
                    maxTemp,
                    capacityMah,
                    row.screenOnMs.toString(),
                    row.screenOffMs.toString()
                ).joinToString(",")
            )
        }
    }.trimEnd()
}
