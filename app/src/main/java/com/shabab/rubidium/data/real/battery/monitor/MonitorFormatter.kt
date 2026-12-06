package com.shabab.rubidium.data.real.battery.monitor

import com.shabab.rubidium.data.model.BatteryStatsSnapshot
import com.shabab.rubidium.data.model.BatteryStatsWindow
import com.shabab.rubidium.data.model.BatteryWindowStats
import com.shabab.rubidium.data.real.BatteryReading
import com.shabab.rubidium.data.real.battery.engine.BatteryMathOps
import com.shabab.rubidium.data.real.watts
import com.shabab.rubidium.domain.Formatters
import java.util.Locale
import kotlin.math.roundToInt

/**
 * W9.2 — pure formatting of the battery-monitor notification.
 *
 * Given a [BatteryStatsSnapshot] (drain/screen/awake/deep-sleep/last
 * charge, from the W9.1 engine), the live [BatteryReading] (level,
 * current, temperature, power) and the user's [MonitorPrefs], produces
 * the exact [NotificationModel] the foreground service posts AND the
 * settings screen's preview renders — one formatter, two surfaces, so
 * the preview can never drift from the real notification.
 *
 * Honesty rules:
 * - Missing data renders as "—" in expanded rows and is skipped in the
 *   collapsed line — never a zero presented as a measurement. A drain
 *   of exactly 0 %/h means "no drop observed", not "0.0 %/h measured",
 *   so it is missing too.
 * - All numbers are formatted with [Locale.US]: in locales that use a
 *   comma decimal separator a drain rate would otherwise read "−6,2".
 * - The minus sign is U+2212 "−", matching the Franco-style samples in
 *   the settings screen.
 */
object MonitorFormatter {

    /** Collapsed line budget: lines are added in user order while they fit. */
    const val COLLAPSED_MAX_CHARS = 60

    /** Rendered for a missing value (expanded rows). */
    const val MISSING = "—"

    /** U+2212 minus sign, used for every negative number. */
    const val MINUS = "−"

    /** Screen-off updates: battery events only, at most this often. */
    const val SCREEN_OFF_MIN_INTERVAL_MS = 300_000L

    /** Sentinel from [BatteryStatsEngine.windowStats] when no charge session exists. */
    private const val NO_CHARGE_LABEL = "No charge recorded yet"

    /** One expanded row: label on the left, value on the right. */
    data class MonitorLine(
        val key: String,
        val label: String,
        /** "Label value" fragment used in the collapsed line. */
        val compactText: String,
        /** Value alone, used in the expanded row. */
        val expandedValue: String
    )

    data class NotificationModel(
        val collapsedLine: String,
        /** Every enabled line, in user order; missing values are "—". */
        val expandedLines: List<MonitorLine>,
        /** Status-bar icon text, e.g. "82", "−640", "38°", "18W". */
        val iconText: String,
        val levelPercent: Int,
        val isCharging: Boolean
    )

    /**
     * Formats the notification model.
     *
     * @param chargeTimeRemainingMs from
     * `BatteryManager.computeChargeTimeRemaining()` (API 28); null or
     * negative means unknown. Only used while charging.
     */
    fun format(
        snapshot: BatteryStatsSnapshot?,
        reading: BatteryReading,
        chargeTimeRemainingMs: Long?,
        prefs: MonitorPrefs
    ): NotificationModel {
        val window = snapshot?.windows?.get(BatteryStatsWindow.SINCE_UNPLUGGED)
            ?: snapshot?.windows?.get(BatteryStatsWindow.SINCE_FULL_CHARGE)
            ?: snapshot?.windows?.get(BatteryStatsWindow.SINCE_BOOT)
        val level = reading.levelPercent.coerceIn(0, 100)

        // Expanded rows: every enabled line, in the user's order.
        val rows = prefs.lineOrder
            .filter { it in prefs.enabledLines }
            .map { key -> lineOrMissing(key, window, reading, chargeTimeRemainingMs) }

        // Collapsed line: the first enabled lines WITH values, in user
        // order, while they fit the ~60-char budget.
        val collapsed = buildString {
            for (line in rows) {
                if (line.expandedValue == MISSING) continue
                val fragment = line.compactText
                val extra = if (isEmpty()) fragment.length else fragment.length + 3
                if (length + extra > COLLAPSED_MAX_CHARS) break
                if (isNotEmpty()) append(" · ")
                append(fragment)
            }
        }.ifEmpty { "Battery $level%" }

        return NotificationModel(
            collapsedLine = collapsed,
            expandedLines = rows,
            iconText = iconTextFor(prefs.iconMode, reading),
            levelPercent = level,
            isCharging = reading.isCharging
        )
    }

    /**
     * Status-bar icon text for the chosen metric. Missing data is "—",
     * never a zero.
     */
    fun iconTextFor(mode: MonitorIconMode, reading: BatteryReading): String {
        return when (mode) {
            MonitorIconMode.LEVEL -> reading.levelPercent
                .takeIf { it >= 0 }?.toString() ?: MISSING
            MonitorIconMode.CURRENT -> {
                val ma = BatteryMathOps.normalizeCurrentUa(reading.currentNowUa)
                    ?.let { it / 1000 }
                ma?.let { formatSignedInt(it) } ?: MISSING
            }
            MonitorIconMode.TEMPERATURE -> reading.tempC
                ?.let { "${it.roundToInt()}°" } ?: MISSING
            MonitorIconMode.POWER -> reading.watts()
                ?.let { formatWattsShort(kotlin.math.abs(it)) } ?: MISSING
        }
    }

    /**
     * Whether the service should post a notification update right now.
     *
     * Screen on: every [intervalSec]. Screen off: only on battery
     * events, and at most every 5 minutes. A first update (no previous
     * update) always goes out, and a clock moving backwards never stalls
     * updates.
     */
    fun shouldUpdateNow(
        screenOn: Boolean,
        nowMs: Long,
        lastUpdateMs: Long,
        intervalSec: Int,
        isBatteryEvent: Boolean
    ): Boolean {
        if (lastUpdateMs <= 0L) return true
        val elapsed = nowMs - lastUpdateMs
        if (elapsed < 0L) return true
        return if (screenOn) {
            elapsed >= intervalSec.coerceAtLeast(1) * 1000L
        } else {
            isBatteryEvent && elapsed >= SCREEN_OFF_MIN_INTERVAL_MS
        }
    }

    /** Boot decision: the monitor restarts only when the user left it on AND asked for boot start. */
    fun shouldStartOnBoot(monitorEnabled: Boolean, startOnBoot: Boolean): Boolean =
        monitorEnabled && startOnBoot

    // ------------------------------------------------------------- lines

    private fun lineOrMissing(
        key: String,
        window: BatteryWindowStats?,
        reading: BatteryReading,
        chargeTimeRemainingMs: Long?
    ): MonitorLine {
        val built = buildLine(key, window, reading, chargeTimeRemainingMs)
        return built ?: MonitorLine(
            key = key,
            label = labelFor(key),
            compactText = "${labelFor(key)} $MISSING",
            expandedValue = MISSING
        )
    }

    /** Builds a line with a real value, or null when its data is missing. */
    private fun buildLine(
        key: String,
        window: BatteryWindowStats?,
        reading: BatteryReading,
        chargeTimeRemainingMs: Long?
    ): MonitorLine? = when (key) {
        MonitorLineKey.ACTIVE_DRAIN -> window?.activeDrainPerHour
            ?.takeIf { it > 0f }
            ?.let { drain ->
                val value = "${MINUS}${formatDecimal(drain)} %/h"
                MonitorLine(key, "Active drain", "Active $value", value)
            }
        MonitorLineKey.IDLE_DRAIN -> window?.idleDrainPerHour
            ?.takeIf { it > 0f }
            ?.let { drain ->
                val value = "${MINUS}${formatDecimal(drain)} %/h"
                MonitorLine(key, "Idle drain", "Idle $value", value)
            }
        MonitorLineKey.SCREEN_ON -> window?.let {
            val value = formatDurationMinutes(it.screenOnMinutes)
            MonitorLine(key, "Screen on", "Screen on $value", value)
        }
        MonitorLineKey.SCREEN_OFF -> window?.let {
            val value = formatDurationMinutes(it.screenOffMinutes)
            MonitorLine(key, "Screen off", "Screen off $value", value)
        }
        MonitorLineKey.AWAKE -> window?.let {
            val value = formatDurationMinutes(it.awakeMinutes)
            MonitorLine(key, "Awake", "Awake $value", value)
        }
        MonitorLineKey.DEEP_SLEEP -> window?.let {
            val value = formatDurationMinutes(it.deepSleepMinutes)
            val expanded = if (it.screenOffMinutes > 0) {
                "$value (${it.deepSleepPercentOfScreenOff}%)"
            } else {
                value
            }
            MonitorLine(key, "Deep sleep", "Deep sleep $value", expanded)
        }
        MonitorLineKey.LAST_CHARGED -> window
            ?.takeIf { it.lastChargedAgoLabel != NO_CHARGE_LABEL }
            ?.let {
                val compact = "Charged ${it.lastChargedAgoLabel}"
                val expanded =
                    "${it.lastChargedAgoLabel} · ${it.lastChargeFromPercent}% to ${it.lastChargeToPercent}%"
                MonitorLine(key, "Last charged", compact, expanded)
            }
        MonitorLineKey.CURRENT_AND_POWER -> {
            val ma = BatteryMathOps.normalizeCurrentUa(reading.currentNowUa)
                ?.let { it / 1000 }
            ma?.let {
                // Current carries the direction (negative = discharging);
                // power is the magnitude — "−420 mA · 1.6 W", never "−1.6 W".
                val watts = reading.watts()?.let { kotlin.math.abs(it) }
                val value = if (watts != null) {
                    "${formatSignedInt(it)} mA · ${formatWatts(watts)} W"
                } else {
                    "${formatSignedInt(it)} mA"
                }
                MonitorLine(key, "Current and power", value, value)
            }
        }
        MonitorLineKey.TEMPERATURE -> reading.tempC?.let { temp ->
            val value = Formatters.formatCelsius(temp)
            MonitorLine(key, "Temperature", value, value)
        }
        MonitorLineKey.TIME_TO_FULL -> {
            val remainingMs = chargeTimeRemainingMs
                ?.takeIf { it >= 0L }
            if (reading.isCharging && remainingMs != null) {
                val value = formatDurationMillis(remainingMs)
                MonitorLine(key, "Time to full", "Full in $value", "$value remaining")
            } else {
                null
            }
        }
        else -> null
    }

    private fun labelFor(key: String): String = when (key) {
        MonitorLineKey.ACTIVE_DRAIN -> "Active drain"
        MonitorLineKey.IDLE_DRAIN -> "Idle drain"
        MonitorLineKey.SCREEN_ON -> "Screen on"
        MonitorLineKey.SCREEN_OFF -> "Screen off"
        MonitorLineKey.AWAKE -> "Awake"
        MonitorLineKey.DEEP_SLEEP -> "Deep sleep"
        MonitorLineKey.LAST_CHARGED -> "Last charged"
        MonitorLineKey.CURRENT_AND_POWER -> "Current and power"
        MonitorLineKey.TEMPERATURE -> "Temperature"
        MonitorLineKey.TIME_TO_FULL -> "Time to full"
        else -> key
    }

    // ------------------------------------------------------------- numbers

    /** "2h 14m", "45m", "0m". */
    fun formatDurationMinutes(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val minutes = safe % 60
        return if (hours > 0) {
            String.format(Locale.US, "%dh %dm", hours, minutes)
        } else {
            String.format(Locale.US, "%dm", minutes)
        }
    }

    /** "48m", "1h 5m" from a millisecond duration. */
    fun formatDurationMillis(millis: Long): String =
        formatDurationMinutes((millis.coerceAtLeast(0L) / 60_000L).toInt())

    /** One decimal, Locale.US: "6.2", "31.4". */
    fun formatDecimal(value: Float): String =
        String.format(Locale.US, "%.1f", value)

    /** Signed integer with the U+2212 minus: "−640", "420". */
    fun formatSignedInt(value: Int): String =
        if (value < 0) "$MINUS${-value}" else value.toString()

    /** Watts with one decimal: "1.6". */
    fun formatWatts(watts: Float): String = formatDecimal(watts)

    /** Short watts for the status-bar icon: "18W" (≥ 10 W), "1.6W" (< 10 W). */
    fun formatWattsShort(watts: Float): String =
        if (watts >= 10f) {
            "${watts.roundToInt()}W"
        } else {
            "${formatDecimal(watts)}W"
        }
}
