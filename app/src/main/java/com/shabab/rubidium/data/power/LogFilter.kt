package com.shabab.rubidium.data.power

/**
 * W11.4 — pure logcat filter predicates (the viewer applies these
 * to the ring buffer; the 200 ms debounce and the UI state live in
 * the future screen, not here).
 *
 * All conditions AND together; a null/blank condition is no filter.
 * `tagContains` / `messageContains` are case-insensitive (a phone
 * viewer search that misses "androidruntime" for "AndroidRuntime"
 * is the worse default; the UI slice may add a case toggle later).
 * `messageRegex` is compiled by the caller via
 * [validateMessageRegex] — an invalid pattern compiles to null
 * (no filter) instead of throwing.
 *
 * The prompt's quick-filter chips are presets, not separate
 * machinery: [crashesOnly] matches the crash stream (an Error+
 * line tagged `AndroidRuntime`, or any line carrying the runtime's
 * exact `FATAL EXCEPTION` header — stack-trace lines are
 * `AndroidRuntime`-tagged, so the whole trace is caught by the tag
 * half), [anrOnly] matches the ActivityManager's exact `ANR in`
 * phrase. Both phrases are exact constants, so those two checks
 * are case-sensitive, unlike the free-text contains checks.
 */
data class LogFilter(
    val minLevel: LogLevel = LogLevel.VERBOSE,
    val tagContains: String? = null,
    val messageContains: String? = null,
    val messageRegex: Regex? = null,
    val pids: Set<Int>? = null,
    val crashesOnly: Boolean = false,
    val anrOnly: Boolean = false
) {
    fun matches(line: LogLine): Boolean {
        if (line.level.severity < minLevel.severity) return false
        if (crashesOnly) {
            if (line.level.severity < LogLevel.ERROR.severity) return false
            if (line.tag != "AndroidRuntime" &&
                "FATAL EXCEPTION" !in line.message
            ) return false
        }
        if (anrOnly && "ANR in" !in line.message) return false
        val tagNeedle = tagContains?.takeIf { it.isNotBlank() }
        if (tagNeedle != null &&
            !line.tag.contains(tagNeedle, ignoreCase = true)
        ) return false
        val messageNeedle = messageContains?.takeIf { it.isNotBlank() }
        if (messageNeedle != null &&
            !line.message.contains(messageNeedle, ignoreCase = true)
        ) return false
        if (messageRegex != null &&
            !messageRegex.containsMatchIn(line.message)
        ) return false
        if (pids != null && line.pid !in pids) return false
        return true
    }

    companion object {
        /**
         * Compiles a message regex, or null when the pattern is
         * blank or invalid. Never throws — the UI validates the
         * user's input with this instead of crashing on it.
         */
        fun validateMessageRegex(pattern: String): Regex? {
            if (pattern.isBlank()) return null
            return runCatching { Regex(pattern) }.getOrNull()
        }
    }
}

/**
 * The prompt's quick-filter chips as [LogFilter] values.
 * [rubidium] takes a pid snapshot: pids change on every process
 * restart, so the caller re-resolves it via
 * [AllowedCommand.PidOf] whenever the chip is (re-)applied.
 */
object LogFilterPresets {

    /** "Crashes": the AndroidRuntime error stream + FATAL EXCEPTION. */
    fun crashes(): LogFilter =
        LogFilter(minLevel = LogLevel.ERROR, crashesOnly = true)

    /** "ANR": lines reporting an app-not-responding. */
    fun anr(): LogFilter = LogFilter(anrOnly = true)

    /** "Rubidium": only lines from this app's own process. */
    fun rubidium(ownPid: Int): LogFilter {
        require(ownPid > 0) { "ownPid must be a real pid, got $ownPid" }
        return LogFilter(pids = setOf(ownPid))
    }
}
