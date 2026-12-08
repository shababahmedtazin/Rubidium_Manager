package com.shabab.rubidium.data.real.powertools

/**
 * W7.6 — system-properties parsing, diff and redaction.
 *
 * Pure: unit-tested in SystemPropsTest.
 *
 * The parser follows the getprop line format `[key]: [value]`. A line
 * that does not match starts a new entry only when it matches; any
 * other line is a continuation of the previous value (joined with
 * "\n") — getprop values can span lines. Empty values are KEPT (the
 * acceptance check compares the count against `adb shell getprop |
 * wc -l`).
 *
 * This intentionally does NOT reuse OemSkinDetector's cached reader:
 * that cache is keyed by app version and would hide live setting
 * changes (the Compare acceptance check toggles USB debugging and
 * expects the change to show). The viewer reads fresh on every scan.
 */
object SystemProps {

    private val LINE_REGEX = Regex("""^\[(.+?)\]: \[(.*)\]$""")
    private val OPEN_LINE_REGEX = Regex("""^\[(.+?)\]: \[(.*)$""")

    /** Keys whose values are identifying (redacted unless the user opts in). */
    private val SENSITIVE_KEY_REGEX = Regex(
        """(serial|imei|meid|mac|bt_addr|wifi.*addr|ro\.boot\.serialno)""",
        RegexOption.IGNORE_CASE
    )

    fun parseGetpropDump(rawDump: String): LinkedHashMap<String, String> {
        val result = linkedMapOf<String, String>()
        var openKey: String? = null
        rawDump.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd()
            val closed = LINE_REGEX.matchEntire(line)
            if (closed != null) {
                val key = closed.groupValues[1].trim()
                if (key.isNotEmpty()) {
                    result[key] = closed.groupValues[2]
                }
                openKey = null
                return@forEach
            }
            val open = OPEN_LINE_REGEX.matchEntire(line)
            if (open != null) {
                val key = open.groupValues[1].trim()
                if (key.isNotEmpty()) {
                    // Start of a multiline value — the closing bracket
                    // arrives on a later line.
                    result[key] = open.groupValues[2]
                    openKey = key
                } else {
                    openKey = null
                }
                return@forEach
            }
            val key = openKey
            if (key != null && line.isNotEmpty()) {
                // Continuation of a multiline value. A line ending in ']'
                // closes it (one bracket stripped — a value that itself
                // ends in ']' prints as ']]').
                if (line.endsWith("]")) {
                    result[key] = result.getValue(key) + "\n" + line.dropLast(1)
                    openKey = null
                } else {
                    result[key] = result.getValue(key) + "\n" + line
                }
            }
            // Otherwise: a junk line outside any open value — skipped.
        }
        return result
    }

    fun isSensitiveKey(key: String): Boolean = SENSITIVE_KEY_REGEX.containsMatchIn(key)

    /** Redacted display value when sensitive properties are hidden. */
    fun displayValue(key: String, value: String, showSensitive: Boolean): String {
        return if (!showSensitive && isSensitiveKey(key)) "•••" else value
    }

    fun searchProps(
        props: Map<String, String>,
        query: String
    ): List<Map.Entry<String, String>> {
        val q = query.trim()
        if (q.isEmpty()) return props.entries.toList()
        val lower = q.lowercase()
        return props.entries.filter { (key, value) ->
            key.lowercase().contains(lower) || value.lowercase().contains(lower)
        }
    }
}

enum class PropChangeKind(val label: String) {
    ADDED("Added"),
    REMOVED("Removed"),
    CHANGED("Changed")
}

data class PropChange(
    val key: String,
    val kind: PropChangeKind,
    val oldValue: String?,
    val newValue: String?
)

data class PropsDiff(
    val added: List<PropChange>,
    val removed: List<PropChange>,
    val changed: List<PropChange>
) {
    val totalChanges: Int get() = added.size + removed.size + changed.size
    val isEmpty: Boolean get() = totalChanges == 0

    fun asText(): String = buildString {
        if (isEmpty) {
            append("No differences.")
            return@buildString
        }
        if (added.isNotEmpty()) {
            appendLine("Added (${added.size}):")
            added.forEach { appendLine("  + ${it.key} = ${it.newValue}") }
        }
        if (removed.isNotEmpty()) {
            appendLine("Removed (${removed.size}):")
            removed.forEach { appendLine("  - ${it.key} (was ${it.oldValue})") }
        }
        if (changed.isNotEmpty()) {
            appendLine("Changed (${changed.size}):")
            changed.forEach { appendLine("  ~ ${it.key}: ${it.oldValue} → ${it.newValue}") }
        }
    }
}

/**
 * Diff [oldProps] against [newProps]. "Changed" means the key exists in
 * both with a different value. Pure.
 */
fun diffProps(
    oldProps: Map<String, String>,
    newProps: Map<String, String>
): PropsDiff {
    val added = mutableListOf<PropChange>()
    val removed = mutableListOf<PropChange>()
    val changed = mutableListOf<PropChange>()
    newProps.forEach { (key, newValue) ->
        val oldValue = oldProps[key]
        when {
            oldValue == null -> added += PropChange(key, PropChangeKind.ADDED, null, newValue)
            oldValue != newValue -> changed += PropChange(key, PropChangeKind.CHANGED, oldValue, newValue)
        }
    }
    oldProps.forEach { (key, oldValue) ->
        if (key !in newProps) removed += PropChange(key, PropChangeKind.REMOVED, oldValue, null)
    }
    return PropsDiff(added, removed, changed)
}
