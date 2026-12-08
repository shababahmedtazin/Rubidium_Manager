package com.shabab.rubidium.data.power

/**
 * W11.4 — pure parser for `pidof <pkg>` stdout.
 *
 * `pidof` prints the running pids of the package on one line,
 * space-separated (`"1234 5678"`), or nothing at all when the
 * package has no running process (exit code 1). Pids change on
 * every process restart — the caller re-runs
 * [AllowedCommand.PidOf] whenever the package filter is
 * (re-)applied, and treats an empty result as "not running", never
 * as an error. Tolerant: non-numeric tokens are skipped, never
 * crashed on.
 */
object PidOfParser {

    /**
     * Parses `pidof` stdout into pids, first-seen order, duplicates
     * dropped. Empty output (or output with no valid pid) parses to
     * an empty list.
     */
    fun parse(output: String): List<Int> {
        val seen = LinkedHashSet<Int>()
        for (token in output.trim().split(Regex("\\s+"))) {
            if (token.isEmpty()) continue
            val pid = token.toIntOrNull() ?: continue
            if (pid <= 0) continue
            seen += pid
        }
        return seen.toList()
    }
}
