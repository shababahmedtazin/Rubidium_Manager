package com.shabab.rubidium.data.real.cpu

import android.content.Context
import android.os.Build
import org.json.JSONObject

/**
 * W3.1 — SoC database (assets/soc_db.json) and the microarchitecture table
 * (assets/cpu_parts.json).
 *
 * The database is keyed by SOC_MODEL (e.g. "SM7635") and, where known, by
 * the board platform (Build.HARDWARE, e.g. "parrot"). Only facts that are
 * certain are shipped: a missing node/foundry/gpu renders as "—" in the
 * UI, never a guess. Parsing follows the OemSkinDetector pattern
 * (org.json, pure parse function + cached asset load).
 */
data class SocDbEntry(
    val marketingName: String,
    /** e.g. "4 nm" — null when the node is not certain. */
    val processNode: String?,
    /** e.g. "N4P" — null when the node revision is not certain. */
    val nodeDetail: String?,
    /** e.g. "TSMC" — null when the foundry is not certain. */
    val foundry: String?,
    /** e.g. "Adreno 810" — null when the GPU is not certain. */
    val gpu: String?
)

object SocDb {

    private const val SOC_DB_ASSET = "soc_db.json"
    private const val CPU_PARTS_ASSET = "cpu_parts.json"

    @Volatile
    private var socDbCache: Map<String, SocDbEntry>? = null

    @Volatile
    private var cpuPartsCache: Map<String, String>? = null

    fun loadSocDb(context: Context): Map<String, SocDbEntry> {
        socDbCache?.let { return it }
        val raw = runCatching {
            context.assets.open(SOC_DB_ASSET).bufferedReader().use { it.readText() }
        }.getOrDefault("{}")
        return parseSocDbJson(raw).also { socDbCache = it }
    }

    fun parseSocDbJson(rawJson: String): Map<String, SocDbEntry> = runCatching {
        val root = JSONObject(rawJson)
        val map = linkedMapOf<String, SocDbEntry>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = root.optJSONObject(key) ?: continue
            val marketing = obj.optString("marketing").trim()
            if (marketing.isEmpty()) continue
            map[key] = SocDbEntry(
                marketingName = marketing,
                processNode = obj.optString("node").trim().takeIf { it.isNotEmpty() },
                nodeDetail = obj.optString("nodeDetail").trim().takeIf { it.isNotEmpty() },
                foundry = obj.optString("foundry").trim().takeIf { it.isNotEmpty() },
                gpu = obj.optString("gpu").trim().takeIf { it.isNotEmpty() }
            )
        }
        map
    }.getOrDefault(emptyMap())

    /** SOC_MODEL first, then the board platform; null when neither matches. */
    fun lookup(
        db: Map<String, SocDbEntry>,
        socModel: String?,
        platform: String?
    ): SocDbEntry? {
        if (!socModel.isNullOrBlank()) {
            db[socModel.trim()]?.let { return it }
        }
        if (!platform.isNullOrBlank()) {
            db[platform.trim()]?.let { return it }
        }
        return null
    }

    /**
     * Microarchitecture table from assets/cpu_parts.json, keyed
     * "0x41:0xd81" → "Cortex-A720". Falls back to [CpuinfoParser] built-in
     * table when the asset is missing, so a missing asset never breaks
     * the SoC tab.
     */
    fun loadCpuParts(context: Context): Map<String, String> {
        cpuPartsCache?.let { return it }
        val raw = runCatching {
            context.assets.open(CPU_PARTS_ASSET).bufferedReader().use { it.readText() }
        }.getOrDefault("{}")
        val parsed = parseCpuPartsJson(raw)
        val merged = CpuinfoParser.CPU_PART_TABLE.entries.associate { (part, name) ->
            "0x41:0x${part.toString(16)}" to name
        } + parsed
        return merged.also { cpuPartsCache = it }
    }

    fun parseCpuPartsJson(rawJson: String): Map<String, String> = runCatching {
        val root = JSONObject(rawJson)
        val map = linkedMapOf<String, String>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = root.optString(key).trim()
            if (key.isNotBlank() && value.isNotBlank()) map[key] = value
        }
        map
    }.getOrDefault(emptyMap())

    /** Convenience: microarchitecture name from the loaded table. */
    fun microarchitectureName(parts: Map<String, String>, implementer: Int?, part: Int?): String? {
        if (implementer == null || part == null) return null
        val key = "0x${implementer.toString(16)}:0x${part.toString(16)}"
        return parts[key] ?: CpuinfoParser.microarchitectureName(implementer, part)
    }

    /** The SoC model string for this device (Build.SOC_MODEL, API 31+). */
    fun currentSocModel(): String? =
        runCatching { Build.SOC_MODEL }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
}
