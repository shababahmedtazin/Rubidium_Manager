package com.shabab.rubidium.data.real.imei

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * W10.3 — offline TAC provider over the bundled Osmocom TAC
 * database (`assets/tac_db.csv`, CC-BY-SA 3.0 — see
 * docs/imei-providers.md §1 and About → Licenses & data sources).
 *
 * Shipped file (downloaded 2026-12-06 from
 * http://tacdb.osmocom.org/export/tacdb.csv): 3,186,491 bytes,
 * 22,527 records / 22,524 unique TACs (3 records duplicate another
 * TAC with a leading space; first row wins). The whole file ships — at
 * ~3 MB no brand filtering was needed, and filtering would have lost
 * coverage for arbitrary seller phones.
 *
 * Coverage gap (measured on the shipped file): the database skews
 * to old phones (Nokia 7,559 / Motorola 2,636 / Samsung 1,441)
 * and has ZERO rows for Nothing, CMF, Vivo, Realme, Infinix,
 * Tecno, itel and HMD, and only 17 for Xiaomi. A TAC that is not
 * in the file returns null → Unknown, never a guessed model.
 * The verified supplement (`assets/tac_supplement.json`,
 * `SupplementTacProvider`, layered over this provider by
 * `CompositeTacProvider`) closes the gap for Nothing/CMF, Vivo,
 * Realme, Infinix and Tecno (109 TACs, verified 2026-12-06);
 * itel and HMD remain uncovered.
 *
 * The file is parsed once, lazily, on first lookup, on IO; the
 * index is a plain in-memory map (~22.5k entries).
 */
class OfflineTacProvider(
    private val context: Context,
    private val assetName: String = "tac_db.csv"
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
                    TacCsvParser.parse(reader.readText())
                }
            }.getOrElse { TacCsvParseResult(emptyMap(), 0) }
            loadedRowCount = parsed.rows.size
            skippedRowCount = parsed.skipped
            val built = parsed.rows
            index = built
            return built
        }
    }
}

data class TacCsvParseResult(
    val rows: Map<String, TacResult>,
    val skipped: Int
)

/**
 * Pure parser for the Osmocom TAC CSV. Format (8 columns):
 * `tac,manufacturer,model,contributor,comment,gsmarenaModel,
 * gsmarenaBrand,aka` — the first line is a copyright comment, the
 * second is the header. Fields may be quoted; quoted fields may
 * contain commas and embedded newlines (the `aka` column does).
 * TACs are kept as strings: leading zeros exist (e.g. `01194800`).
 *
 * Malformed rows (wrong column count, non-8-digit TAC, blank
 * brand/model) are skipped and counted, never trusted.
 */
object TacCsvParser {

    fun parse(text: String): TacCsvParseResult {
        val records = splitRecords(text)
        val rows = LinkedHashMap<String, TacResult>()
        var skipped = 0
        for (record in records) {
            val fields = splitFields(record)
            if (fields.isEmpty()) continue
            val first = fields[0].trim()
            // Copyright comment line and header row — not data.
            if (first == "tac" || first.startsWith("Osmocom TAC database")) continue
            if (!first.all { it.isDigit() }) {
                skipped++
                continue
            }
            if (fields.size != 8) {
                skipped++
                continue
            }
            val tac = first
            val brand = fields[1].trim()
            val model = fields[2].trim()
            if (tac.length != 8 || brand.isEmpty() || model.isEmpty()) {
                skipped++
                continue
            }
            val aka = fields[7].split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            // First row wins on a duplicate TAC (the shipped file has
            // none — verified 2026-12-06 — but stay deterministic).
            if (!rows.containsKey(tac)) {
                rows[tac] = TacResult(
                    brand = brand,
                    model = model,
                    marketingName = aka.firstOrNull() ?: model,
                    akaNames = aka
                )
            }
        }
        return TacCsvParseResult(rows = rows, skipped = skipped)
    }

    /**
     * Splits raw CSV text into records on newlines outside quotes.
     * Handles LF and CRLF; a closing quote followed by a doubled
     * quote (`""`) is an escaped quote, not the end of the field.
     */
    fun splitRecords(text: String): List<String> {
        val records = ArrayList<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        current.append("\"\"")
                        i += 2
                    } else {
                        inQuotes = !inQuotes
                        current.append(c)
                        i++
                    }
                }
                c == '\n' && !inQuotes -> {
                    records.add(current.toString())
                    current.clear()
                    i++
                }
                c == '\r' && !inQuotes -> {
                    // CRLF: drop the CR, the LF ends the record.
                    i++
                }
                else -> {
                    current.append(c)
                    i++
                }
            }
        }
        if (current.isNotEmpty()) records.add(current.toString())
        return records
    }

    /** Splits one record on commas outside quotes; unquotes fields. */
    fun splitFields(record: String): List<String> {
        val fields = ArrayList<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < record.length) {
            val c = record[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < record.length && record[i + 1] == '"') {
                        current.append('"')
                        i += 2
                    } else {
                        inQuotes = !inQuotes
                        i++
                    }
                }
                c == ',' && !inQuotes -> {
                    fields.add(current.toString())
                    current.clear()
                    i++
                }
                else -> {
                    current.append(c)
                    i++
                }
            }
        }
        fields.add(current.toString())
        return fields
    }
}
