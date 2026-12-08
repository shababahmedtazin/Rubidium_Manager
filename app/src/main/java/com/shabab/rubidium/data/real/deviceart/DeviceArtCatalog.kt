package com.shabab.rubidium.data.real.deviceart

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * W10.5 — device-art catalog (`assets/devices.json`).
 *
 * Pure parse + resolve; the only Android touch is [load], which reads
 * the asset. No image is ever invented here: an entry whose `front` /
 * `back` is null (or whose file is missing from the APK) simply has no
 * bundled art, and the caller falls back to the procedural art.
 *
 * Schema (top-level JSON array; unknown keys ignored):
 * ```
 * [{
 *   "models": ["A069"], "marketingName": "Nothing Phone (4a)",
 *   "brand": "Nothing",
 *   "front": "device_art/nothing-phone-4a_front.webp",  // nullable
 *   "back": "device_art/nothing-phone-4a_back.webp",    // nullable
 *   "source": "Nothing press kit", "license": "© Nothing",
 *   "attribution": "", "verified": false
 * }]
 * ```
 * `front` / `back` are asset-relative paths (under `assets/`), never
 * absolute paths and never URLs.
 */
data class DeviceArtEntry(
    val models: List<String> = emptyList(),
    val marketingName: String = "",
    val brand: String = "",
    val front: String? = null,
    val back: String? = null,
    val source: String = "",
    val license: String = "",
    val attribution: String = "",
    val verified: Boolean = false
) {
    /** Asset-relative path for [side], or null when this entry has none. */
    fun pathFor(side: DeviceArtSide): String? = when (side) {
        DeviceArtSide.FRONT -> front
        DeviceArtSide.BACK -> back
    }

    /** True when the entry names at least one bundled image. */
    fun hasAnyArt(): Boolean = front != null || back != null
}

enum class DeviceArtSide { FRONT, BACK }

object DeviceArtCatalog {

    const val ASSET_PATH = "devices.json"

    /**
     * Normalizes a model string for lookup: lowercase, runs of
     * non-alphanumerics become one `_`, leading/trailing `_` trimmed.
     * "Nothing Phone (4a)" -> "nothing_phone_4a"; "A069" -> "a069".
     * Same rule the old `DeviceArt` asset lookup used, so slugs and
     * user-photo filenames stay compatible with it — except the old
     * code cut at the first "(" (`substringBefore`), which collapsed
     * "Nothing Phone (4a)" and "Nothing Phone (2)" to the same key;
     * the parentheses are kept here so the marketing-name fallback
     * cannot match the wrong generation.
     */
    fun normalizeModel(raw: String): String =
        raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')

    /**
     * Model-code candidates from a display string. `aboutModel` arrives
     * as "Nothing Phone (4a) (A069)": the code in the LAST parentheses
     * is the model code, the text before it is the marketing name.
     * Returns the code first (most specific), then the raw string.
     */
    fun modelCandidates(displayModel: String, buildModel: String = ""): List<String> {
        val out = ArrayList<String>()
        val codeInParens = Regex("\\(([^()]*)\\)\\s*$")
            .find(displayModel.trim())?.groupValues?.getOrNull(1)?.trim()
        if (!codeInParens.isNullOrBlank()) out.add(codeInParens)
        if (buildModel.isNotBlank()) out.add(buildModel)
        if (displayModel.isNotBlank()) out.add(displayModel)
        return out.filter { it.isNotBlank() }.distinct()
    }

    /** Slug for user-photo filenames in `filesDir/device_art/`. */
    fun slugFor(model: String): String {
        val code = modelCandidates(model).firstOrNull().orEmpty()
        return normalizeModel(code.ifBlank { model }).ifBlank { "unknown" }
    }

    /** Pure parse of the `devices.json` text. Malformed text -> empty list, never a throw. */
    fun parse(text: String): List<DeviceArtEntry> {
        return runCatching {
            val array = org.json.JSONArray(text)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(parseEntry(obj))
                }
            }
        }.getOrElse { emptyList() }
    }

    private fun parseEntry(obj: JSONObject): DeviceArtEntry {
        val models = buildList {
            val arr = obj.optJSONArray("models")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.optString(i, "").trim()
                    if (m.isNotEmpty()) add(m)
                }
            }
        }
        // Tolerate a single-string "model" instead of the "models" array.
        val single = obj.optString("model", "").trim()
        val allModels = if (models.isEmpty() && single.isNotEmpty()) listOf(single) else models
        return DeviceArtEntry(
            models = allModels,
            marketingName = obj.optString("marketingName", "").trim(),
            brand = obj.optString("brand", "").trim(),
            front = obj.optString("front", "").trim().ifEmpty { null },
            back = obj.optString("back", "").trim().ifEmpty { null },
            source = obj.optString("source", "").trim(),
            license = obj.optString("license", "").trim(),
            attribution = obj.optString("attribution", "").trim(),
            verified = obj.optBoolean("verified", false)
        )
    }

    /** Loads the catalog from assets. Missing/unreadable asset -> empty list, never a throw. */
    fun load(context: Context): List<DeviceArtEntry> {
        return runCatching {
            context.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { parse(it.readText()) }
        }.getOrElse { emptyList() }
    }

    /**
     * Fallback chain: exact model-code match (any candidate) ->
     * marketing-name match -> null (caller shows procedural art).
     * Matching is case-insensitive on normalized strings; a marketing
     * name matches when the normalized names are equal or one contains
     * the other, so "Nothing Phone (4a)" matches "Nothing Phone 4a".
     */
    fun resolve(
        entries: List<DeviceArtEntry>,
        modelCandidates: List<String>,
        marketingName: String = ""
    ): DeviceArtEntry? {
        if (entries.isEmpty()) return null
        val wanted = modelCandidates.map { normalizeModel(it) }.filter { it.isNotBlank() }.toSet()
        if (wanted.isNotEmpty()) {
            for (entry in entries) {
                val entryModels = entry.models.map { normalizeModel(it) }.toSet()
                if (entryModels.any { it in wanted }) return entry
            }
        }
        val wantedName = normalizeModel(marketingName)
        if (wantedName.isNotBlank()) {
            for (entry in entries) {
                val entryName = normalizeModel(entry.marketingName)
                if (entryName.isNotEmpty() &&
                    (entryName == wantedName || entryName.contains(wantedName) || wantedName.contains(entryName))
                ) return entry
            }
        }
        return null
    }
}
