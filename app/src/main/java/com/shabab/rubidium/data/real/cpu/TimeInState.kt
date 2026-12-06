package com.shabab.rubidium.data.real.cpu

import kotlin.math.max

/**
 * W3.2 — pure time-in-state logic: /proc/cpufreq stats parsing, the
 * "Since reset" baseline codec, and the idle-time derivation.
 * No Android imports, so these run in plain JVM unit tests.
 *
 * A time_in_state line is "freqKHz ticks" where one tick is 10 ms, so
 * seconds = ticks / 100. The deep-sleep row is derived, never read:
 * elapsed time since boot (or since the baseline) minus the sum of all
 * tracked frequency rows, clamped at zero.
 */
object TimeInState {

    /** Parse stats/time_in_state text into frequency MHz → seconds. */
    fun parseTimeInState(text: String): Map<Int, Long> {
        val result = linkedMapOf<Int, Long>()
        for (line in text.lines()) {
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2) continue
            val khz = parts[0].toLongOrNull() ?: continue
            val ticks = parts[1].toLongOrNull() ?: continue
            if (khz <= 0 || ticks < 0) continue
            val mhz = (khz / 1000).toInt()
            result[mhz] = (result[mhz] ?: 0L) + ticks / 100
        }
        return result
    }

    /** Raw counters minus the baseline, never negative. */
    fun diffCounters(
        raw: Map<Int, Long>,
        baseline: Map<Int, Long>?
    ): Map<Int, Long> {
        if (baseline == null) return raw.mapValues { 0L }
        return raw.mapValues { (freq, seconds) ->
            max(0L, seconds - (baseline[freq] ?: 0L))
        }
    }

    /** Idle / deep-sleep seconds: elapsed time minus tracked time, ≥ 0. */
    fun idleSeconds(elapsedSeconds: Long, trackedSeconds: Long): Long =
        max(0L, elapsedSeconds - trackedSeconds)
}

/**
 * The "Since reset" baseline, stored as one DataStore string per cluster:
 * "bootCount|elapsedRealtimeMs|freq:secs,freq:secs". A stored baseline
 * from a different boot is ignored — a reboot invalidates it.
 */
object TisBaseline {

    data class Decoded(
        val bootCount: Int,
        val elapsedRealtimeMs: Long,
        val counters: Map<Int, Long>
    )

    fun encode(
        bootCount: Int,
        elapsedRealtimeMs: Long,
        counters: Map<Int, Long>
    ): String {
        val body = counters.entries
            .sortedBy { it.key }
            .joinToString(",") { (freq, secs) -> "$freq:$secs" }
        return "$bootCount|$elapsedRealtimeMs|$body"
    }

    /** Null when the string is malformed or from a different boot. */
    fun decode(encoded: String, currentBootCount: Int): Decoded? {
        val parts = encoded.split("|")
        if (parts.size != 3) return null
        val bootCount = parts[0].toIntOrNull() ?: return null
        if (bootCount != currentBootCount) return null
        val elapsedMs = parts[1].toLongOrNull() ?: return null
        if (elapsedMs < 0) return null
        val counters = linkedMapOf<Int, Long>()
        val body = parts[2].trim()
        if (body.isNotEmpty()) {
            for (pair in body.split(",")) {
                val kv = pair.split(":")
                if (kv.size != 2) return null
                val freq = kv[0].toIntOrNull() ?: return null
                val secs = kv[1].toLongOrNull() ?: return null
                if (freq < 0 || secs < 0) return null
                counters[freq] = secs
            }
        }
        return Decoded(bootCount, elapsedMs, counters)
    }
}
