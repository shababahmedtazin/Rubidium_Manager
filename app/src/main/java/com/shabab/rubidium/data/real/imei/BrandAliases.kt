package com.shabab.rubidium.data.real.imei

import android.content.Context
import org.json.JSONObject

/**
 * W10.3 — brand aliases for [ModelMatcher].
 *
 * The asset (`assets/brand_aliases.json`) is authoritative; [BUILTIN]
 * is the fallback when the asset is missing or unparsable, so the
 * matcher still works. Both maps are lowercase key → canonical
 * lowercase brand. Sub-brands map to their parent (cmf → nothing)
 * because the TAC database and Build strings disagree on which name
 * a sub-brand phone reports.
 */
object BrandAliases {

    val BUILTIN: Map<String, String> = mapOf(
        "cmf" to "nothing",
        "nothing" to "nothing",
        "nothing technology" to "nothing",
        "mi" to "xiaomi",
        "redmi" to "xiaomi",
        "poco" to "xiaomi",
        "iqoo" to "vivo",
        "moto" to "motorola",
        "hmd" to "nokia",
        "hmd global" to "nokia",
        "sony ericsson" to "sony",
        "alcatel" to "tcl",
        "nubia" to "zte",
        "samsung electronics" to "samsung"
    )

    /**
     * Loads the asset map, falling back to [BUILTIN] on any failure.
     * The asset file is a JSON object `{"aliases": {...}}`; unknown
     * keys are ignored and a missing/empty `aliases` object yields
     * the fallback.
     */
    fun load(context: Context): Map<String, String> {
        return runCatching {
            val text = context.assets.open("brand_aliases.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            parse(text)
        }.getOrElse { BUILTIN }
    }

    /** Pure parse of the asset JSON text (unit-testable without assets). */
    fun parse(text: String): Map<String, String> {
        return runCatching {
            val root = JSONObject(text)
            val aliases = root.optJSONObject("aliases") ?: return BUILTIN
            val out = LinkedHashMap<String, String>()
            val keys = aliases.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = aliases.optString(key, "").trim().lowercase()
                val cleanKey = key.trim().lowercase()
                if (cleanKey.isNotEmpty() && value.isNotEmpty()) {
                    out[cleanKey] = value
                }
            }
            if (out.isEmpty()) BUILTIN else out
        }.getOrElse { BUILTIN }
    }
}
