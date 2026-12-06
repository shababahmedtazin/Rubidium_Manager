package com.shabab.rubidium.data.power

/**
 * W11.4 — pure parser for `logcat -v threadtime` output.
 *
 * Format (AOSP `logcat`, threadtime is the default format; also
 * documented on developer.android.com/tools/logcat):
 * ```
 * MM-DD HH:MM:SS.mmm  PID  TID LEVEL TAG: message
 * 12-06 08:54:28.123  1234  1234 D MyApp: something happened
 * ```
 * The date/time is the device's own local time (no time zone is
 * printed). Levels are V D I W E F, lowest to highest severity;
 * `S` (silent) is a filter-spec letter only and is never printed.
 * The tag is padded with spaces before the colon (`MyApp   : …`)
 * and may itself contain spaces — everything up to the FIRST
 * `": "` is the tag. The message may contain anything, including
 * further `": "` sequences and newlines (a multi-line message
 * arrives as one log record whose later lines carry no header).
 *
 * Not every line is a record: buffer banners
 * (`--------- beginning of main`, `--------- switch to system`)
 * and `logcat: …` notices are the log's own framing, not records.
 * [parseLines] folds a non-record, non-banner line into the
 * previous record's message (a stack-trace continuation); a
 * continuation with no previous record is dropped, never invented
 * into a record.
 *
 * Tolerant by design (same rule as [AppOpsParser]): anything that
 * does not match the shape is skipped or folded, never crashed on —
 * shell output varies by OEM and Android version, and a parse
 * failure must degrade to fewer lines, not a crash in the (future)
 * UI.
 */

/** Log levels in severity order, exactly as logcat prints them. */
enum class LogLevel(val letter: Char, val severity: Int) {
    VERBOSE('V', 0),
    DEBUG('D', 1),
    INFO('I', 2),
    WARN('W', 3),
    ERROR('E', 4),
    FATAL('F', 5);

    companion object {
        fun fromLetter(letter: Char): LogLevel? =
            entries.firstOrNull { it.letter == letter }
    }
}

/**
 * One parsed threadtime record.
 *
 * @param month day-of-year fields are the device-local date as
 *   printed (1-based month/day); the year is not printed by
 *   threadtime, so it is deliberately absent — never guessed.
 * @param message the full message including folded continuation
 *   lines, joined with `\n` (a Java/Kotlin stack trace stays one
 *   record).
 */
data class LogLine(
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int,
    val millis: Int,
    val pid: Int,
    val tid: Int,
    val level: LogLevel,
    val tag: String,
    val message: String
)

/**
 * Warning the Logcat export must carry in its file header (W11.4
 * prompt item 1, verbatim phrase "Logs may contain personal data").
 * The export itself is UI work (CreateDocument); this constant is
 * the single source of the wording so the UI cannot drift from it.
 */
const val LOGCAT_EXPORT_WARNING =
    "Logs may contain personal data — do not share this file."

object LogLineParser {

    private val THREADTIME_REGEX = Regex(
        "^(\\d{2})-(\\d{2}) (\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3})" +
            "\\s+(\\d+)\\s+(\\d+)\\s+([VDIWEF])\\s+(.*)$"
    )
    private const val BANNER_PREFIX = "---------"
    private const val LOGCAT_NOTICE_PREFIX = "logcat:"

    /**
     * Parses one line. Returns null for anything that is not a
     * threadtime record: blank lines, buffer banners, `logcat:`
     * notices, and lines whose fields fail the range checks. Null
     * does NOT mean "continuation" — use [parseLines] for folding.
     */
    fun parseLine(line: String): LogLine? {
        val match = THREADTIME_REGEX.find(line) ?: return null
        val values = match.groupValues
        val month = values[1].toInt()
        val day = values[2].toInt()
        val hour = values[3].toInt()
        val minute = values[4].toInt()
        val second = values[5].toInt()
        val millis = values[6].toInt()
        // Range checks: a line that looks like a timestamp but is
        // not one (e.g. a message echoing a date) must not become
        // a record with an impossible time.
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 ||
            minute !in 0..59 || second !in 0..60 || millis !in 0..999
        ) return null
        val pid = values[7].toIntOrNull() ?: return null
        val tid = values[8].toIntOrNull() ?: return null
        if (pid < 0 || tid < 0) return null
        val level = LogLevel.fromLetter(values[9].single()) ?: return null
        val rest = values[10]
        // First ": " splits tag from message; the tag is padded
        // with spaces in the raw output, so it is trimmed. A record
        // with no ": " at all (odd tag, empty message) keeps the
        // whole rest as the tag.
        val colon = rest.indexOf(": ")
        val tag: String
        val message: String
        if (colon >= 0) {
            tag = rest.substring(0, colon).trimEnd()
            message = rest.substring(colon + 2)
        } else {
            tag = rest.trim()
            message = ""
        }
        return LogLine(
            month = month, day = day, hour = hour, minute = minute,
            second = second, millis = millis, pid = pid, tid = tid,
            level = level, tag = tag, message = message
        )
    }

    /** True for logcat's own framing lines (never records, never continuations). */
    fun isBannerLine(line: String): Boolean {
        val trimmed = line.trimStart()
        return trimmed.startsWith(BANNER_PREFIX) ||
            trimmed.startsWith(LOGCAT_NOTICE_PREFIX)
    }

    /**
     * Parses a whole snapshot/stream chunk, folding multi-line
     * messages. A non-record line that is not a banner and not
     * blank is a continuation of the previous record (its message
     * gains `"\n" + line`); with no previous record it is dropped.
     * Order is preserved; nothing is re-sorted.
     */
    fun parseLines(lines: Iterable<String>): List<LogLine> {
        val records = mutableListOf<LogLine>()
        for (rawLine in lines) {
            val line = rawLine.trimEnd()
            if (line.isBlank()) continue
            val parsed = parseLine(line)
            if (parsed != null) {
                records += parsed
                continue
            }
            if (isBannerLine(line)) continue
            val last = records.lastOrNull() ?: continue
            records[records.lastIndex] =
                last.copy(message = last.message + "\n" + line)
        }
        return records
    }
}
