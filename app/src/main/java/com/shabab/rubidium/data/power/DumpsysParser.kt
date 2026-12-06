package com.shabab.rubidium.data.power

import java.util.Locale

/**
 * W11.4 — pure helpers for the Dumpsys viewer.
 *
 * Formats (AOSP `dumpsys`, developer.android.com/tools/dumpsys):
 * `dumpsys -l` prints one header line and then one service name
 * per line, two spaces indented:
 * ```
 * Currently running services:
 *   DockObserver
 *   SurfaceFlinger
 *   accessibility
 *   activity
 *   battery
 *   …
 * ```
 * The list varies by Android version and OEM skin; the only
 * stable core is the header + indented names. [DumpsysParser]
 * therefore keeps every line after the header that matches the
 * same service-name rule [CommandValidator] enforces
 * ([CommandValidator.DUMPSYS_SERVICE_REGEX]) and skips the rest —
 * a name the list parser keeps always passes the validator, so
 * the viewer can build [AllowedCommand.Dumpsys] from the list
 * without ever accepting free text.
 *
 * Tolerant by design (same rule as [AppOpsParser]): unknown lines
 * are skipped, never crashed on; output without the header parses
 * to an empty list.
 */

/**
 * Warning the Dumpsys export must carry in its file header (W11.4
 * prompt item 4, verbatim phrase "dumpsys can include account
 * names and device identifiers"). The export itself is UI work
 * (CreateDocument); this constant is the single source of the
 * wording so the UI cannot drift from it.
 */
const val DUMPSYS_EXPORT_WARNING =
    "Warning: dumpsys can include account names and device " +
        "identifiers. Do not share this file."

object DumpsysParser {

    private const val LIST_HEADER = "Currently running services:"

    /**
     * Parses `dumpsys -l` stdout into service names, first-seen
     * order, duplicates dropped. Lines before the header, blank
     * lines, and lines that are not valid service names are
     * skipped. Empty output (or output without the header) parses
     * to an empty list.
     */
    fun parseServiceList(output: String): List<String> {
        val seen = LinkedHashSet<String>()
        var inList = false
        for (rawLine in output.lineSequence()) {
            val line = rawLine.trim()
            if (!inList) {
                if (line == LIST_HEADER) inList = true
                continue
            }
            if (line.isEmpty()) continue
            if (!CommandValidator.DUMPSYS_SERVICE_REGEX.matches(line)) continue
            if (".." in line) continue
            seen += line
        }
        return seen.toList()
    }
}

/**
 * One of the prompt's popular Dumpsys shortcuts.
 *
 * @param label the shortcut's display name.
 * @param service the service to dump (must appear in the
 *   `dumpsys -l` list on the device; the viewer only offers
 *   shortcuts whose service is actually listed).
 * @param args extra argv for the dump, from the prompt only
 *   (`processes`, `displays`, or a package argument).
 * @param requiresPackage true for `package <pkg>`: the viewer
 *   must ask the user to pick an app first.
 * @param summaryOnly true for `batterystats`: the full dump is
 *   enormous, so the viewer shows only its summary section.
 *   No pure summary extractor exists yet — the batterystats
 *   format has no stable section delimiter to parse against —
 *   so the 5 MB truncation cap is the safety net until the UI
 *   slice defines what "summary" means on a real device.
 */
data class DumpsysShortcut(
    val label: String,
    val service: String,
    val args: List<String> = emptyList(),
    val requiresPackage: Boolean = false,
    val summaryOnly: Boolean = false
) {
    /**
     * Builds the [AllowedCommand] for this shortcut, or null when
     * it cannot run: a package shortcut without a package, or a
     * command [CommandValidator] rejects. [packageExists] is the
     * live PackageManager check from the caller; it defaults to
     * "installed" for tests and shortcut listing only.
     */
    fun toCommand(
        packageName: String? = null,
        packageExists: (String) -> Boolean = { true }
    ): AllowedCommand.Dumpsys? {
        val fullArgs = if (requiresPackage) {
            if (packageName.isNullOrBlank()) return null
            args + packageName
        } else {
            args
        }
        val command = AllowedCommand.Dumpsys(service, fullArgs)
        if (CommandValidator.validate(command, packageExists).isNotEmpty()) return null
        return command
    }
}

/**
 * The prompt's popular shortcuts, in the prompt's order. Only
 * these services + args are ever offered as shortcuts; anything
 * else comes from the live `dumpsys -l` list, never from free
 * text.
 */
object DumpsysShortcuts {
    val ALL: List<DumpsysShortcut> = listOf(
        DumpsysShortcut(label = "Battery", service = "battery"),
        DumpsysShortcut(
            label = "Battery stats", service = "batterystats",
            summaryOnly = true
        ),
        DumpsysShortcut(label = "Memory", service = "meminfo"),
        DumpsysShortcut(
            label = "Activity processes", service = "activity",
            args = listOf("processes")
        ),
        DumpsysShortcut(
            label = "Package", service = "package",
            requiresPackage = true
        ),
        DumpsysShortcut(
            label = "Window displays", service = "window",
            args = listOf("displays")
        ),
        DumpsysShortcut(label = "Wi-Fi", service = "wifi"),
        DumpsysShortcut(label = "Connectivity", service = "connectivity"),
        DumpsysShortcut(label = "Thermal", service = "thermalservice"),
        DumpsysShortcut(label = "Sensors", service = "sensorservice")
    )
}

/** A [DumpsysTruncation.truncate] result. */
data class TruncatedOutput(
    val text: String,
    val truncated: Boolean,
    val originalBytes: Int
)

/**
 * W11.4 — the 5 MB dumpsys output cap.
 *
 * Dumpsys output for big services (activity, window, package)
 * runs to thousands of lines; the viewer never holds more than
 * [MAX_BYTES] of it. Truncation keeps whole lines and appends a
 * notice naming the cap, so the viewer can show "Output
 * truncated" instead of silently cutting mid-line. A single line
 * longer than the budget is cut at a UTF-8 byte boundary (a cut
 * multi-byte character decodes as U+FFFD, never as a crash).
 * Measured in UTF-8 bytes, not characters — a dump full of
 * non-ASCII text must not exceed the cap by character count.
 */
object DumpsysTruncation {

    /** Prompt-fixed cap: 5 MB. */
    const val MAX_BYTES: Int = 5 * 1024 * 1024

    fun truncate(output: String, maxBytes: Int = MAX_BYTES): TruncatedOutput {
        require(maxBytes > 0) { "maxBytes must be positive, got $maxBytes" }
        val originalBytes = output.toByteArray(Charsets.UTF_8).size
        if (originalBytes <= maxBytes) {
            return TruncatedOutput(output, truncated = false, originalBytes)
        }
        val notice = "\n\n[Output truncated — showing the first " +
            "${formatBytes(maxBytes)} of ${formatBytes(originalBytes)}]"
        val noticeBytes = notice.toByteArray(Charsets.UTF_8).size
        if (maxBytes <= noticeBytes) {
            // Absurdly small budget (tests only): the notice alone.
            return TruncatedOutput(
                cutToBytes(notice, maxBytes),
                truncated = true, originalBytes
            )
        }
        val budget = maxBytes - noticeBytes
        val kept = StringBuilder()
        var used = 0
        for (line in output.lineSequence()) {
            val lineBytes = (line + "\n").toByteArray(Charsets.UTF_8).size
            if (used + lineBytes > budget) break
            kept.appendLine(line)
            used += lineBytes
        }
        if (kept.isEmpty()) {
            // The first line alone exceeds the budget: cut it.
            return TruncatedOutput(
                cutToBytes(output, budget) + notice,
                truncated = true, originalBytes
            )
        }
        return TruncatedOutput(
            kept.toString().trimEnd('\n') + notice,
            truncated = true,
            originalBytes = originalBytes
        )
    }

    /**
     * Cuts [text] to at most [maxBytes] UTF-8 bytes. A cut that
     * splits a multi-byte character decodes it as U+FFFD, which is
     * 3 bytes where the split fragment was 1 — so the result is
     * re-checked and trimmed until it really fits. Without this
     * the truncated output could exceed its own cap.
     */
    private fun cutToBytes(text: String, maxBytes: Int): String {
        var cut = text.toByteArray(Charsets.UTF_8)
            .copyOf(maxBytes).toString(Charsets.UTF_8)
        while (cut.toByteArray(Charsets.UTF_8).size > maxBytes && cut.isNotEmpty()) {
            cut = cut.dropLast(1)
        }
        return cut
    }

    internal fun formatBytes(bytes: Int): String = when {
        // Locale.US: a decimal comma in some locales would corrupt
        // the notice (W5 retro-pass lesson — never format numbers
        // with the device default locale).
        bytes >= 1024 * 1024 -> "%.1f MB".format(Locale.US, bytes.toDouble() / (1024 * 1024))
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes bytes"
    }
}
