package com.shabab.rubidium.domain

import androidx.compose.ui.text.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Locale-aware instrument formatting utilities with tabular numerals support.
 */
object FormatUtils {
    const val TABULAR_FIGURES_FEATURE = "tnum"

    fun TextStyle.withTabularFigures(): TextStyle =
        if (fontFeatureSettings == TABULAR_FIGURES_FEATURE) this
        else copy(fontFeatureSettings = TABULAR_FIGURES_FEATURE)

    fun integer(value: Int, locale: Locale = Locale.getDefault()): String =
        String.format(locale, "%d", value)

    fun decimal(
        value: Float,
        decimals: Int = 1,
        locale: Locale = Locale.getDefault()
    ): String = if (decimals <= 0) {
        String.format(locale, "%d", value.roundToInt())
    } else {
        String.format(locale, "%.${decimals}f", value)
    }

    /**
     * Decimal bytes formatted to 1 decimal place in GB or MB.
     */
    fun bytes(
        bytes: Long,
        locale: Locale = Locale.getDefault()
    ): String {
        val (value, unit) = bytesValueAndUnit(bytes, locale)
        return "$value $unit"
    }

    fun bytesValueAndUnit(
        bytes: Long,
        locale: Locale = Locale.getDefault()
    ): Pair<String, String> {
        val safe = bytes.coerceAtLeast(0L)
        return if (safe >= 1_000_000_000L) {
            String.format(locale, "%.1f", safe / 1_000_000_000.0) to "GB"
        } else {
            String.format(locale, "%.1f", safe / 1_000_000.0) to "MB"
        }
    }

    /**
     * Duration formatted like "2h 14m", "45m", or "45s".
     */
    fun duration(
        totalSeconds: Long,
        locale: Locale = Locale.getDefault()
    ): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return when {
            hours > 0L -> String.format(locale, "%dh %dm", hours, minutes)
            minutes > 0L && seconds > 0L -> String.format(locale, "%dm %ds", minutes, seconds)
            minutes > 0L -> String.format(locale, "%dm", minutes)
            else -> String.format(locale, "%ds", seconds)
        }
    }

    fun durationMinutes(
        totalMinutes: Int,
        locale: Locale = Locale.getDefault()
    ): String = duration(totalMinutes.coerceAtLeast(0) * 60L, locale)

    fun durationMillis(
        millis: Long,
        locale: Locale = Locale.getDefault()
    ): String = duration(millis.coerceAtLeast(0L) / 1000L, locale)

    fun percent(
        value: Float,
        decimals: Int = 0,
        locale: Locale = Locale.getDefault()
    ): String = if (decimals <= 0) {
        String.format(locale, "%d%%", value.roundToInt())
    } else {
        String.format(locale, "%.${decimals}f%%", value)
    }

    fun percent(
        value: Int,
        locale: Locale = Locale.getDefault()
    ): String = String.format(locale, "%d%%", value)

    fun temperature(
        celsius: Float,
        useFahrenheit: Boolean = Formatters.useFahrenheit,
        decimals: Int = 1,
        locale: Locale = Locale.getDefault()
    ): String {
        val (value, unit) = temperatureValueAndUnit(
            celsius = celsius,
            useFahrenheit = useFahrenheit,
            decimals = decimals,
            locale = locale
        )
        return "$value$unit"
    }

    fun temperatureValueAndUnit(
        celsius: Float,
        useFahrenheit: Boolean = Formatters.useFahrenheit,
        decimals: Int = 0,
        locale: Locale = Locale.getDefault()
    ): Pair<String, String> {
        val converted = if (useFahrenheit) celsius * 9f / 5f + 32f else celsius
        val valueText = if (decimals <= 0) {
            String.format(locale, "%d", converted.roundToInt())
        } else {
            String.format(locale, "%.${decimals}f", converted)
        }
        val unit = if (useFahrenheit) "°F" else "°C"
        return valueText to unit
    }

    fun speed(
        bytesPerSec: Double,
        useMbps: Boolean = Formatters.useMbps,
        decimals: Int = 1,
        locale: Locale = Locale.getDefault()
    ): String {
        val (value, unit) = speedValueAndUnit(
            bytesPerSec = bytesPerSec,
            useMbps = useMbps,
            decimals = decimals,
            locale = locale
        )
        return "$value $unit"
    }

    fun speedValueAndUnit(
        bytesPerSec: Double,
        useMbps: Boolean = Formatters.useMbps,
        decimals: Int = 1,
        locale: Locale = Locale.getDefault()
    ): Pair<String, String> {
        val safe = bytesPerSec.coerceAtLeast(0.0)
        return if (useMbps) {
            val mbps = (safe * 8.0) / 1_000_000.0
            String.format(locale, "%.${decimals}f", mbps) to "Mbps"
        } else {
            val mbPerSec = safe / 1_000_000.0
            String.format(locale, "%.${decimals}f", mbPerSec) to "MB/s"
        }
    }

    fun speedFromKbps(
        kilobytesPerSec: Int,
        useMbps: Boolean = Formatters.useMbps,
        decimals: Int = 1,
        locale: Locale = Locale.getDefault()
    ): String = speed(
        bytesPerSec = kilobytesPerSec.coerceAtLeast(0) * 1_000.0,
        useMbps = useMbps,
        decimals = decimals,
        locale = locale
    )

    fun speedFromMbps(
        megabitsPerSec: Float,
        useMbps: Boolean = Formatters.useMbps,
        decimals: Int = 1,
        locale: Locale = Locale.getDefault()
    ): String {
        val (value, unit) = speedValueAndUnitFromMbps(
            megabitsPerSec = megabitsPerSec,
            useMbps = useMbps,
            decimals = decimals,
            locale = locale
        )
        return "$value $unit"
    }

    fun speedValueAndUnitFromMbps(
        megabitsPerSec: Float,
        useMbps: Boolean = Formatters.useMbps,
        decimals: Int = 1,
        locale: Locale = Locale.getDefault()
    ): Pair<String, String> {
        val safe = megabitsPerSec.coerceAtLeast(0f)
        return if (useMbps) {
            String.format(locale, "%.${decimals}f", safe) to "Mbps"
        } else {
            String.format(locale, "%.${decimals}f", safe / 8f) to "MB/s"
        }
    }

    fun relativeTime(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        val diffSeconds = ((nowMillis - timestampMillis).coerceAtLeast(0L)) / 1000L
        return when {
            diffSeconds < 10L -> "just now"
            diffSeconds < 60L -> String.format(locale, "%d seconds ago", diffSeconds)
            diffSeconds < 3600L -> {
                val mins = diffSeconds / 60L
                if (mins == 1L) String.format(locale, "%d minute ago", mins)
                else String.format(locale, "%d minutes ago", mins)
            }
            diffSeconds < 86_400L -> {
                val hours = diffSeconds / 3600L
                if (hours == 1L) String.format(locale, "%d hour ago", hours)
                else String.format(locale, "%d hours ago", hours)
            }
            else -> relativeTimeFromDays(diffSeconds / 86_400L, locale)
        }
    }

    fun relativeTimeFromDays(
        daysAgo: Long,
        locale: Locale = Locale.getDefault()
    ): String {
        val d = daysAgo.coerceAtLeast(0L)
        return when {
            d == 0L -> "today"
            d == 1L -> String.format(locale, "%d day ago", d)
            d < 30L -> String.format(locale, "%d days ago", d)
            d < 365L -> {
                val months = (d / 30L).coerceAtLeast(1L)
                if (months == 1L) String.format(locale, "%d month ago", months)
                else String.format(locale, "%d months ago", months)
            }
            else -> {
                val years = (d / 365L).coerceAtLeast(1L)
                if (years == 1L) String.format(locale, "%d year ago", years)
                else String.format(locale, "%d years ago", years)
            }
        }
    }
}
