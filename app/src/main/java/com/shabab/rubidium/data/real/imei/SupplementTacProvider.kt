package com.shabab.rubidium.data.real.imei

import android.content.Context
import org.json.JSONObject

/**
 * Finishing pass — verified TAC supplement over the bundled
 * Osmocom database (`assets/tac_supplement.json`).
 *
 * Why it exists: the Osmocom TAC database has ZERO rows for
 * Nothing, CMF, Vivo, Realme, Infinix and Tecno, so a Nothing
 * Phone (4a) looked up as Unknown. The supplement carries TACs
 * verified against Grameenphone's WiFi-calling supported-devices
 * page (grameenphone.com/wifi-calling-supported-devices), read
 * from the page's table 2026-12-06; TAC 35025530 is independently
 * confirmed by mymobile.com.au. Every entry is 8 digits, unique
 * in the file, and absent from `tac_db.csv` (checked when the
 * file was written — see its top-level `note`).
 *
 * A TAC identifies the model a number range was allocated to; it
 * never proves a particular phone is genuine. The file's `source`
 * field records where each TAC was verified — the parser keeps
 * brand/model/marketing name only, because [TacResult] has no
 * source field and the UI shows the model, not the provenance.
 *
 * The Osmocom file itself is NEVER edited: the supplement is a
 * separate asset, layered over it by [CompositeTacProvider].
 * Malformed rows (wrong TAC, blank brand/model, duplicates) are
 * skipped and counted, never trusted — same rule as
 * [TacCsvParser].
 */
class SupplementTacProvider(
    private val context: Context,
    private val assetName: String = "tac_supplement.json"
) : TacLookupProvider {

    private val lock = Any()

    @Volatile
    private var index: Map<String, TacResult>? = null

    /** Rows parsed on the last load (0 until the first load). */
    @Volatile
    var loadedRowCount: Int = 0
        private set

    /** Malformed rows skipped on the last load. */
    @Volatile
    var skippedRowCount: Int = 0
        private set

    override suspend fun lookup(tac: String): TacResult? {
        if (tac.length != 8 || !tac.all { it.isDigit() }) return null
        return load()[tac]
    }

    /** Loads (once) and returns the TAC → result index. */
    fun load(): Map<String, TacResult> {
        index?.let { return it }
        synchronized(lock) {
            index?.let { return it }
            val parsed = runCatching {
                context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { reader ->
                    SupplementTacParser.parse(reader.readText())
                }
            }.getOrElse { SupplementTacParseResult(emptyMap(), 0) }
            loadedRowCount = parsed.rows.size
            skippedRowCount = parsed.skipped
            val built = parsed.rows
            index = built
            return built
        }
    }
}

data class SupplementTacParseResult(
    val rows: Map<String, TacResult>,
    val skipped: Int
)

/**
 * Pure parser for the supplement JSON. Format:
 * `{"version": 1, "source": "…", "note": "…", "entries": [
 *   {"tac": "35025530", "brand": "Nothing", "model": "Phone (4a)",
 *    "marketing_name": "Nothing Phone (4a)", "source": "grameenphone.com"}
 * ]}`.
 * `marketing_name` is optional — when absent it defaults to
 * `"$brand $model"` — but CMF rows carry it explicitly, because
 * the real marketing name is "CMF Phone 1", not "Nothing CMF
 * Phone 1". Extra fields (notably per-entry `source`) are ignored
 * by the parser; they exist for human audit of the file.
 */
object SupplementTacParser {

    fun parse(text: String): SupplementTacParseResult {
        val rows = LinkedHashMap<String, TacResult>()
        var skipped = 0
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: return SupplementTacParseResult(emptyMap(), 0)
        val entries = root.optJSONArray("entries")
            ?: return SupplementTacParseResult(emptyMap(), 0)
        for (i in 0 until entries.length()) {
            val obj = entries.optJSONObject(i)
            if (obj == null) {
                skipped++
                continue
            }
            val tac = obj.optString("tac", "").trim()
            val brand = obj.optString("brand", "").trim()
            val model = obj.optString("model", "").trim()
            val marketing = obj.optString("marketing_name", "").trim()
            if (tac.length != 8 || !tac.all { it.isDigit() } || brand.isEmpty() || model.isEmpty()) {
                skipped++
                continue
            }
            // First row wins on a duplicate TAC — stay deterministic.
            if (rows.containsKey(tac)) {
                skipped++
                continue
            }
            rows[tac] = TacResult(
                brand = brand,
                model = model,
                marketingName = marketing.ifEmpty { "$brand $model" },
                akaNames = emptyList()
            )
        }
        return SupplementTacParseResult(rows = rows, skipped = skipped)
    }
}
