package com.shabab.rubidium.data.power

import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * W11.4 UI slice — Logcat buffers selectable in the viewer.
 * [bufferName] is the exact `-b` argument; the validator only
 * accepts these five ([CommandValidator.ALLOWED_LOGCAT_BUFFERS]).
 */
enum class LogBuffer(val bufferName: String, val label: String) {
    MAIN("main", "Main"),
    SYSTEM("system", "System"),
    CRASH("crash", "Crash"),
    EVENTS("events", "Events"),
    RADIO("radio", "Radio")
}

/**
 * W11.4 UI slice — Logcat capture / clear / pid resolution over
 * [PrivilegedShell]. This is the first consumer of the W11.4 pure
 * layer: snapshots come from `logcat -d` (there is NO live stream —
 * the AIDL stream method was not built in W11.4, so the viewer
 * refreshes on demand / on a timer instead), parsing goes through
 * [LogLineParser], and the ring buffer lives in the ViewModel
 * (confined to its single thread — see LogcatViewModel).
 *
 * All shell work runs on [Dispatchers.IO]; nothing here touches
 * the main thread, and nothing here holds shell output longer than
 * the call (the caller owns the parsed lines).
 */
class LogcatRepository(private val shell: PrivilegedShell) {

    /**
     * One snapshot: `logcat -d -t N -v threadtime -b <buffer>`.
     * Returns the parsed records, oldest first. A failed exec
     * (non-zero exit, transport failure) is a failed [Result]
     * with the shell's own summary — never an empty list passed
     * off as "no logs".
     */
    suspend fun capture(
        buffer: LogBuffer,
        maxLines: Int = SNAPSHOT_LINES
    ): Result<List<LogLine>> = withContext(Dispatchers.IO) {
        runCatching {
            val result = shell.exec(
                AllowedCommand.Logcat(snapshotArgs(buffer, maxLines))
            )
            if (!result.isSuccess) {
                throw IllegalStateException("logcat failed: ${result.summary()}")
            }
            LogLineParser.parseLines(result.stdout.lines())
        }
    }

    /**
     * `logcat -c`: empties the device log buffer. This CHANGES
     * state, so [PrivilegedShell.exec] audit-logs it to `power_log`
     * automatically; the screen confirms first. On success the
     * caller also clears its ring buffer.
     */
    suspend fun clear(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val result = shell.exec(AllowedCommand.Logcat(listOf("-c")))
            if (!result.isSuccess) {
                throw IllegalStateException("logcat -c failed: ${result.summary()}")
            }
        }
    }

    /**
     * `pidof <pkg>` → running pids, or an empty list when the
     * package has no running process (never an error — see
     * [PidOfParser]). The caller re-runs this whenever a
     * package/pid filter is (re-)applied: pids change on every
     * process restart.
     */
    suspend fun resolvePids(packageName: String): Result<List<Int>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val result = shell.exec(AllowedCommand.PidOf(packageName))
                if (!result.isSuccess && result.exitCode != 1) {
                    // pidof exits 1 with empty output when nothing
                    // is running; anything else is a real failure.
                    throw IllegalStateException("pidof failed: ${result.summary()}")
                }
                PidOfParser.parse(result.stdout)
            }
        }

    companion object {
        /** Snapshot size: 1000 lines per refresh (validator max 10000). */
        const val SNAPSHOT_LINES: Int = 1000

        /**
         * The exact snapshot argv for [buffer]. Pure — unit-tested.
         * [maxLines] is coerced to the validator's 1..10000 range
         * so the command can never be rejected for its count.
         */
        fun snapshotArgs(buffer: LogBuffer, maxLines: Int): List<String> {
            val count = maxLines.coerceIn(1, 10_000)
            return listOf(
                "-d", "-t", count.toString(),
                "-v", "threadtime", "-b", buffer.bufferName
            )
        }

        /**
         * One record back in threadtime text (the export format).
         * Pure — unit-tested. The tag is written as-is (no padding
         * is re-applied: the export is for reading, not re-parsing,
         * and padding would be lost on the next parse anyway).
         * Locale.US: a decimal comma in some locales would corrupt
         * the timestamp (W5 retro-pass lesson).
         */
        fun formatLogLine(line: LogLine): String {
            val time = "%02d-%02d %02d:%02d:%02d.%03d".format(
                Locale.US,
                line.month, line.day, line.hour,
                line.minute, line.second, line.millis
            )
            return "$time  ${line.pid}  ${line.tid} ${line.level.letter} " +
                "${line.tag}: ${line.message}"
        }

        /**
         * The export file body: the warning header (the constant
         * from [LogLineParser], so the wording cannot drift) plus
         * one threadtime line per record. Pure — unit-tested.
         */
        fun buildExportText(lines: List<LogLine>): String {
            val header = StringBuilder()
                .append("# Rubidium logcat export\n")
                .append("# ").append(LOGCAT_EXPORT_WARNING).append('\n')
                .append("# ").append(lines.size).append(" lines\n")
                .toString()
            if (lines.isEmpty()) return header
            return header + lines.joinToString("\n") { formatLogLine(it) } + "\n"
        }
    }
}
