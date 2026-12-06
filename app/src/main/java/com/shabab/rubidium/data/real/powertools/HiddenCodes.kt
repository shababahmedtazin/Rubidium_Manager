package com.shabab.rubidium.data.real.powertools

import org.json.JSONObject

/**
 * W7.6 — hidden (dialer / activity) codes.
 *
 * Pure: unit-tested in HiddenCodesTest.
 *
 * The seed asset (`assets/hidden_codes.json`) holds ONLY safe,
 * widely-known entries. NEVER add a code that wipes, formats, resets
 * the phone, or changes IMEI/modem. Entries are validated on load:
 * malformed ones (missing code/title, unknown kind/risk, empty code)
 * are rejected and counted, never shown.
 */
enum class HiddenCodeRisk(val label: String) {
    LOW("Low"),
    MEDIUM("Med"),
    HIGH("High")
}

enum class HiddenCodeKind {
    DIALER,
    ACTIVITY
}

data class HiddenCodeEntry(
    val code: String,
    val title: String,
    val description: String,
    /** Lower-case manufacturer names this entry is specific to; empty = any phone. */
    val manufacturers: List<String> = emptyList(),
    val risk: HiddenCodeRisk = HiddenCodeRisk.LOW,
    val kind: HiddenCodeKind = HiddenCodeKind.DIALER,
    /** Activity entries only: "com.android.settings/.RadioInfo". */
    val component: String? = null,
    val minSdk: Int? = null
) {
    val isGeneric: Boolean get() = manufacturers.isEmpty()
}

data class HiddenCodeLoadResult(
    val entries: List<HiddenCodeEntry>,
    val rejectedCount: Int
)

object HiddenCodes {

    /**
     * Parse the hidden_codes.json asset. The top level is
     * `{"codes": [{code, title, description, manufacturers[], risk,
     * kind, component?, minSdk?}]}`. Malformed entries are skipped and
     * counted; a malformed file yields an empty list.
     */
    fun parseHiddenCodes(jsonText: String): HiddenCodeLoadResult {
        if (jsonText.isBlank()) return HiddenCodeLoadResult(emptyList(), 0)
        return runCatching {
            val obj = JSONObject(jsonText)
            val arr = obj.optJSONArray("codes") ?: return HiddenCodeLoadResult(emptyList(), 0)
            val entries = mutableListOf<HiddenCodeEntry>()
            var rejected = 0
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i)
                val parsed = item?.let { parseEntry(it) }
                if (parsed != null) entries += parsed else rejected++
            }
            HiddenCodeLoadResult(entries, rejected)
        }.getOrDefault(HiddenCodeLoadResult(emptyList(), 0))
    }

    private fun parseEntry(obj: JSONObject): HiddenCodeEntry? {
        val code = obj.optString("code", "").trim()
        val title = obj.optString("title", "").trim()
        if (code.isEmpty() || title.isEmpty()) return null
        val kind = when (obj.optString("kind", "dialer").lowercase()) {
            "dialer" -> HiddenCodeKind.DIALER
            "activity" -> HiddenCodeKind.ACTIVITY
            else -> return null
        }
        val risk = when (obj.optString("risk", "Low").lowercase()) {
            "low" -> HiddenCodeRisk.LOW
            "med", "medium" -> HiddenCodeRisk.MEDIUM
            "high" -> HiddenCodeRisk.HIGH
            else -> return null
        }
        val component = obj.optString("component", "").trim().ifEmpty { null }
        if (kind == HiddenCodeKind.ACTIVITY && component.isNullOrBlank()) return null
        val manufacturers = mutableListOf<String>()
        val mArr = obj.optJSONArray("manufacturers")
        if (mArr != null) {
            for (i in 0 until mArr.length()) {
                val m = mArr.optString(i, "").trim().lowercase()
                if (m.isNotEmpty()) manufacturers += m
            }
        }
        val minSdk = if (obj.has("minSdk")) {
            val v = obj.optInt("minSdk", -1)
            if (v < 0) return null else v
        } else {
            null
        }
        return HiddenCodeEntry(
            code = code,
            title = title,
            description = obj.optString("description", "").trim(),
            manufacturers = manufacturers,
            risk = risk,
            kind = kind,
            component = component,
            minSdk = minSdk
        )
    }

    /**
     * The "Show only my manufacturer" filter: generic entries always
     * show; manufacturer-specific ones show only when the phone's
     * manufacturer or brand (lower-case) is in the entry's list.
     * Nothing/CMF phones report manufacturer "Nothing" (brand "Nothing").
     */
    fun isForManufacturer(
        entry: HiddenCodeEntry,
        manufacturer: String,
        brand: String
    ): Boolean {
        if (entry.isGeneric) return true
        val m = manufacturer.trim().lowercase()
        val b = brand.trim().lowercase()
        return m in entry.manufacturers || b in entry.manufacturers
    }

    /** Split an activity component string ("pkg/.Cls" or "pkg/pkg.Cls"). */
    fun parseComponent(component: String): Pair<String, String>? {
        val idx = component.indexOf('/')
        if (idx <= 0 || idx == component.length - 1) return null
        val pkg = component.substring(0, idx)
        val cls = component.substring(idx + 1)
        val className = if (cls.startsWith(".")) pkg + cls else cls
        if (pkg.isBlank() || className.isBlank()) return null
        return pkg to className
    }
}
