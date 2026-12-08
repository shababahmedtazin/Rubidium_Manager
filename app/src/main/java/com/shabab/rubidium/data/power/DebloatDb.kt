package com.shabab.rubidium.data.power

import android.content.Context
import org.json.JSONObject

/**
 * Power UI slice — Debloater database (W11.2).
 *
 * The asset (`assets/debloat_db.json`) holds the rating list in the
 * W11.2 schema: {package, label, description, safety:
 * Recommended|Advanced|Expert|Unsafe, source, brand?[]} plus a
 * `verified` flag and a `metadata` block. See
 * `docs/debloat-sources.md` for why the UAD-ng list was NOT imported
 * (GPL-3.0 copyleft; Rubidium is not GPL-licensed) and why the asset
 * currently holds only an unverified seed.
 *
 * Safety rules enforced here (pure, unit-tested in DebloatDbTest):
 * - a row is rejected on load — skipped and counted, never a crash —
 *   when the package shape is bad, the safety value is unknown, or a
 *   required field (package, label, description, safety, source) is
 *   missing/blank; a duplicate package keeps the first row and counts
 *   the later ones as rejected;
 * - `verified` defaults to false when absent: an entry is removable
 *   only when it was explicitly verified by a trusted source;
 * - [DebloatGating.canRemove] is the single place that decides
 *   removability, and it also enforces the W11 deny-list.
 *
 * Parsing mirrors [HiddenCodes.parseHiddenCodes] (org.json, same
 * asset style as the other 12 JSON assets): opt* accessors, one
 * row at a time, malformed file → empty list + load error.
 */
enum class DebloatSafety(val label: String) {
    RECOMMENDED("Recommended"),
    ADVANCED("Advanced"),
    EXPERT("Expert"),
    UNSAFE("Unsafe")
}

data class DebloatEntry(
    val packageName: String,
    val label: String,
    val description: String,
    val safety: DebloatSafety,
    val source: String,
    /** Lower-case brand names (e.g. "samsung"); empty = any phone. */
    val brands: List<String> = emptyList(),
    /**
     * False = unverified seed: the rating is provisional and the
     * entry is NEVER removable (see [DebloatGating]). Only entries
     * from a trusted, compatibly-licensed list carry true.
     */
    val verified: Boolean = false
)

data class DebloatDbLoadResult(
    val entries: List<DebloatEntry>,
    val rejectedCount: Int,
    /** Non-null when the asset could not be read or parsed at all. */
    val loadError: String? = null
) {
    /** Entries keyed by package, for matching installed packages. */
    val byPackage: Map<String, DebloatEntry> get() = entries.associateBy { it.packageName }
}

object DebloatDb {

    const val ASSET_NAME: String = "debloat_db.json"

    /**
     * Load the asset. An unreadable asset or a malformed top level
     * yields an empty list with [DebloatDbLoadResult.loadError] set —
     * the screen then shows the error instead of an empty list that
     * would look like "no bloatware found".
     */
    fun load(context: Context): DebloatDbLoadResult {
        return runCatching {
            val text = context.assets.open(ASSET_NAME)
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            parse(text)
        }.getOrElse { error ->
            DebloatDbLoadResult(
                entries = emptyList(),
                rejectedCount = 0,
                loadError = error.message ?: "Could not read $ASSET_NAME"
            )
        }
    }

    /**
     * Parse the asset text. The top level must be an object with an
     * `"entries"` array; anything else yields an empty list (a blank
     * file is empty, not an error — it simply rates nothing). Each
     * malformed row is skipped and counted.
     */
    fun parse(jsonText: String): DebloatDbLoadResult {
        if (jsonText.isBlank()) return DebloatDbLoadResult(emptyList(), 0)
        return runCatching {
            val obj = JSONObject(jsonText)
            val arr = obj.optJSONArray("entries")
                ?: return DebloatDbLoadResult(emptyList(), 0)
            val entries = mutableListOf<DebloatEntry>()
            val seen = mutableSetOf<String>()
            var rejected = 0
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i)
                val parsed = item?.let { parseEntry(it) }
                if (parsed == null) {
                    rejected++
                } else if (!seen.add(parsed.packageName)) {
                    // Duplicate package: keep the first row, count the rest.
                    rejected++
                } else {
                    entries += parsed
                }
            }
            DebloatDbLoadResult(entries, rejected)
        }.getOrElse { error ->
            DebloatDbLoadResult(
                entries = emptyList(),
                rejectedCount = 0,
                loadError = error.message ?: "Could not parse $ASSET_NAME"
            )
        }
    }

    /** The W11.2 safety strings, case-insensitive; null = unknown. */
    fun parseSafety(raw: String): DebloatSafety? = when (raw.trim().lowercase()) {
        "recommended" -> DebloatSafety.RECOMMENDED
        "advanced" -> DebloatSafety.ADVANCED
        "expert" -> DebloatSafety.EXPERT
        "unsafe" -> DebloatSafety.UNSAFE
        else -> null
    }

    private fun parseEntry(obj: JSONObject): DebloatEntry? {
        val packageName = obj.optString("package", "").trim()
        val label = obj.optString("label", "").trim()
        val description = obj.optString("description", "").trim()
        val source = obj.optString("source", "").trim()
        // Required fields: a row without any of these cannot be shown
        // in a confirm dialog honestly, so it is rejected, not guessed.
        if (packageName.isEmpty() || label.isEmpty() ||
            description.isEmpty() || source.isEmpty()
        ) {
            return null
        }
        // Package shape uses the same rule as every privileged
        // command (W11 header): an odd shape can never be executed.
        if (!CommandValidator.PACKAGE_REGEX.matches(packageName)) return null
        val safety = parseSafety(obj.optString("safety", "")) ?: return null
        val brands = mutableListOf<String>()
        val brandArr = obj.optJSONArray("brand")
        if (brandArr != null) {
            for (i in 0 until brandArr.length()) {
                val brand = brandArr.optString(i, "").trim().lowercase()
                if (brand.isNotEmpty()) brands += brand
            }
        }
        // Absent `verified` means unverified: the safe default is
        // "not removable" (see docs/debloat-sources.md).
        return DebloatEntry(
            packageName = packageName,
            label = label,
            description = description,
            safety = safety,
            source = source,
            brands = brands,
            verified = obj.optBoolean("verified", false)
        )
    }

    /** The DB entries for packages that are actually installed. */
    fun matchInstalled(
        entries: List<DebloatEntry>,
        installedPackages: Collection<String>
    ): List<DebloatEntry> {
        if (entries.isEmpty() || installedPackages.isEmpty()) return emptyList()
        val installed = installedPackages.toSet()
        return entries.filter { it.packageName in installed }
    }
}

/**
 * Pure safety-gating rules for one DB entry (unit-tested).
 *
 * @param protectedPackages the dynamic protected set (current home
 *   app, default dialer/SMS/keyboard — see
 *   [resolveProtectedPackages]) on top of the static deny-list.
 *   Pass empty when the caller has not resolved it; the static
 *   deny-list is always enforced.
 */
object DebloatGating {

    /** True only when the entry may be offered for removal at all. */
    fun canRemove(
        entry: DebloatEntry?,
        protectedPackages: Set<String> = emptySet()
    ): Boolean = blockReason(entry, protectedPackages) == null

    /**
     * True when removal needs the second, typed confirmation (the
     * user must type the exact package name, case-sensitive). Only
     * meaningful when [canRemove] is true.
     */
    fun needsTypedConfirmation(entry: DebloatEntry): Boolean =
        entry.safety == DebloatSafety.EXPERT

    /**
     * Why this entry cannot be removed, or null when it can. The
     * string is shown to the user, so it must name the real reason —
     * never a generic "not allowed".
     */
    fun blockReason(
        entry: DebloatEntry?,
        protectedPackages: Set<String> = emptySet()
    ): String? {
        if (entry == null) return "Not rated — no trusted source rates this app"
        if (!entry.verified) {
            return "Unverified — this rating is a provisional seed, not a trusted source"
        }
        if (entry.packageName in CommandValidator.STATIC_DENY_LIST) {
            return "Protected — this package must never be touched"
        }
        if (entry.packageName in protectedPackages) {
            return "Protected — this is your home app, dialer, SMS app or keyboard"
        }
        if (entry.safety == DebloatSafety.UNSAFE) {
            return "Unsafe — removing this app can break the phone"
        }
        return null
    }
}
