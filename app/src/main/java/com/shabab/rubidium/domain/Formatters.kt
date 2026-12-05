package com.shabab.rubidium.domain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object Formatters {
    @Volatile
    var useFahrenheit: Boolean = false

    @Volatile
    var useMbps: Boolean = false

    fun formatPercent(value: Float): String = "${value.roundToInt()}%"

    fun formatCelsius(value: Float): String = if (useFahrenheit) {
        val f = value * 9f / 5f + 32f
        String.format(Locale.US, "%.1f°F", f)
    } else {
        String.format(Locale.US, "%.1f°C", value)
    }

    fun formatCelsiusCompact(value: Float): String = if (useFahrenheit) {
        val f = value * 9f / 5f + 32f
        String.format(Locale.US, "%.0f°", f)
    } else {
        String.format(Locale.US, "%.0f°", value)
    }

    fun formatNetDown(kbps: Int): String = if (useMbps) {
        val mbps = (kbps * 8f) / 1000f
        String.format(Locale.US, "%.1fMb", mbps)
    } else if (kbps >= 1024) {
        String.format(Locale.US, "%.1fM", kbps / 1024f)
    } else {
        "${kbps}K"
    }

    fun formatNetSpeedFull(kbps: Int): String = if (useMbps) {
        val mbps = (kbps * 8f) / 1000f
        if (mbps >= 1f) {
            String.format(Locale.US, "%.2f Mbps", mbps)
        } else {
            String.format(Locale.US, "%.0f Kbps", kbps * 8f)
        }
    } else if (kbps >= 1024) {
        String.format(Locale.US, "%.2f MB/s", kbps / 1024f)
    } else {
        "$kbps KB/s"
    }

    fun formatMbAsGbOrMb(mb: Int): String = if (mb >= 1024) {
        String.format(Locale.US, "%.1f GB", mb / 1024f)
    } else {
        "$mb MB"
    }

    fun formatSessionMb(mb: Float): String = if (mb >= 1024f) {
        String.format(Locale.US, "%.2f GB", mb / 1024f)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }

    fun formatBytes(bytes: Long): String {
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatBytesWholeGb(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f GB", gb)
    }

    fun formatDateCompact(millis: Long): String {
        val fmt = SimpleDateFormat("MMM d", Locale.US)
        return fmt.format(Date(millis))
    }

    fun formatDateTime(millis: Long): String {
        val fmt = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US)
        return fmt.format(Date(millis))
    }
}
