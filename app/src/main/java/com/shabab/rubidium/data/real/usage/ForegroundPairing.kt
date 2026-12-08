package com.shabab.rubidium.data.real.usage

/**
 * W7.3 — foreground-time pairing from UsageStats events.
 *
 * Pure: the caller maps UsageEvents.Event (MOVE_TO_FOREGROUND /
 * MOVE_TO_BACKGROUND) to [ForegroundEvent]; the pairing itself is plain
 * arithmetic, unit-tested for the edge cases.
 *
 * Edge cases (the prompt's acceptance list):
 * - Start in foreground: the first event for a package inside the window
 *   is a BACKGROUND with no prior FOREGROUND — the app was already
 *   foreground at windowStart, so time counts from windowStart.
 * - Missing pause: a FOREGROUND with no matching BACKGROUND by windowEnd
 *   counts to windowEnd.
 * - Duplicate FOREGROUND while already open is ignored; a BACKGROUND with
 *   nothing open and no prior time is treated as start-in-foreground
 *   (see above) — never negative, never double-counted.
 * - Events outside [windowStart, windowEnd) are clamped to the window.
 */
data class ForegroundEvent(
    val timeMs: Long,
    val packageName: String,
    val foreground: Boolean
)

object ForegroundPairing {

    fun pairForegroundMs(
        events: List<ForegroundEvent>,
        windowStart: Long,
        windowEnd: Long
    ): Map<String, Long> {
        require(windowEnd >= windowStart) { "windowEnd must be >= windowStart" }
        val totals = mutableMapOf<String, Long>()
        val openSince = mutableMapOf<String, Long>()
        val seen = mutableSetOf<String>()
        for (event in events.sortedBy { it.timeMs }) {
            val pkg = event.packageName
            if (event.foreground) {
                if (openSince[pkg] == null) {
                    openSince[pkg] = event.timeMs.coerceIn(windowStart, windowEnd)
                    seen += pkg
                }
            } else {
                val end = event.timeMs.coerceIn(windowStart, windowEnd)
                val start = openSince.remove(pkg)
                if (start != null) {
                    if (end > start) totals[pkg] = (totals[pkg] ?: 0L) + (end - start)
                } else if (pkg !in seen) {
                    // First event is a background: foreground since window start.
                    if (end > windowStart) {
                        totals[pkg] = (totals[pkg] ?: 0L) + (end - windowStart)
                    }
                    seen += pkg
                }
                // A background after a closed pair with no new foreground is
                // a duplicate — ignored.
            }
        }
        for ((pkg, start) in openSince) {
            if (windowEnd > start) totals[pkg] = (totals[pkg] ?: 0L) + (windowEnd - start)
        }
        return totals
    }
}
