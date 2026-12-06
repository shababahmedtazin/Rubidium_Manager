package com.shabab.rubidium.data.power

/**
 * W11.3 — pure parsers for `appops` shell output.
 *
 * Formats are taken from AOSP master (`AppOpsService` shell cases),
 * not from memory:
 *
 * `appops get <pkg>` prints one line per recorded op, uid block
 * first, then the package block:
 * ```
 * Uid mode: CAMERA: allow; time=+1h2m3s ago; duration=+5s ago
 * RECORD_AUDIO: ignore; time=+2d ago
 * ```
 * The `Uid mode: ` prefix is printed ONCE per uid block, before its
 * first entry — so only that line proves uid scope (see
 * [AppOpsRow.uidMode]). `; time=` / `; rejectTime=` /
 * `; duration=` / ` (running)` suffixes are opaque here: the
 * Permission manager only needs op + mode. A package with no recorded
 * ops prints `No operations.` (plus a `Default mode: <mode>` line
 * when a single op was queried, which our `AppOpsGet` never does).
 *
 * `appops query-op <OP> <MODE>` prints one package name per line, or
 * `No operations.` when nothing matches.
 *
 * Both parsers are tolerant by design: anything that does not match
 * the expected shape is skipped, never crashed on — shell output
 * varies by OEM and Android version, and a parse failure must degrade
 * to an empty list, not a crash in the (future) UI.
 */

/**
 * App-op modes, exactly as `AppOpsManager.MODE_NAMES` prints them
 * (`modeToName`): allow = MODE_ALLOWED (0), ignore = MODE_IGNORED
 * (1), **deny = MODE_ERRORED (2)** — the shell spells the errored
 * mode "deny", never "errored" — default = MODE_DEFAULT (3),
 * foreground = MODE_FOREGROUND (4). `AppOpsSet` only ever writes
 * allow/ignore/deny/foreground (see
 * [CommandValidator.ALLOWED_APP_OP_MODES]); `default` is a value a
 * `get` can report, not one we set.
 */
enum class AppOpsMode(val modeName: String) {
    ALLOW("allow"),
    IGNORE("ignore"),
    DENY("deny"),
    DEFAULT("default"),
    FOREGROUND("foreground");

    companion object {
        fun fromName(name: String): AppOpsMode? =
            entries.firstOrNull { it.modeName == name }
    }
}

/**
 * One recorded op for one package.
 *
 * @param op op name as printed, e.g. `CAMERA`, `READ_CLIPBOARD`.
 * @param mode the mode `appops get` reported for it.
 * @param uidMode true only when this line carried the `Uid mode: `
 *   prefix. AOSP prints that prefix once per uid block, so when a
 *   package has uid-level modes for 2+ ops only the first row is
 *   marked uid-scope; the rest parse as package-scope even though
 *   they belong to the uid block. The mode VALUES are all correct —
 *   only the scope tag of 2nd+ uid rows is uncertain. Uid mode
 *   overrides package mode (AOSP comment on the `get` case), so a
 *   future repository that needs exact attribution must query the
 *   uid separately (`appops get <uid>`); this parser never invents
 *   scope it cannot prove from the text.
 */
data class AppOpsRow(
    val op: String,
    val mode: AppOpsMode,
    val uidMode: Boolean
)

object AppOpsParser {

    private val GET_ROW_REGEX =
        Regex("^(?:Uid mode: )?([A-Z][A-Z0-9_]*):\\s+(allow|ignore|deny|default|foreground)\\b")
    private const val UID_MODE_PREFIX = "Uid mode: "

    /**
     * Parses `appops get <pkg>` stdout into rows. Duplicate ops are
     * kept: the same op can appear once as a uid-mode row and once
     * as a package-mode row, and dropping either would hide the
     * override. Unknown lines (`No operations.`, `Default mode: …`,
     * OEM extras) are skipped.
     */
    fun parseAppOpsGet(output: String): List<AppOpsRow> {
        val rows = mutableListOf<AppOpsRow>()
        for (rawLine in output.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val match = GET_ROW_REGEX.find(line) ?: continue
            val mode = AppOpsMode.fromName(match.groupValues[2]) ?: continue
            rows += AppOpsRow(
                op = match.groupValues[1],
                mode = mode,
                uidMode = line.startsWith(UID_MODE_PREFIX)
            )
        }
        return rows
    }

    /**
     * Parses `appops query-op <OP> <MODE>` stdout into package names.
     * Each line must be a valid package name; anything else
     * (`No operations.`, blank lines, unexpected output) is skipped.
     * Duplicates are dropped, first-seen order kept — the output
     * order is the system's, not ours to re-sort.
     */
    fun parseAppOpsQueryOp(output: String): List<String> {
        val seen = LinkedHashSet<String>()
        for (rawLine in output.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (!CommandValidator.PACKAGE_REGEX.matches(line)) continue
            seen += line
        }
        return seen.toList()
    }
}
