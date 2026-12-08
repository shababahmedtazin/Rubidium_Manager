package com.shabab.rubidium.data.real.usedphone

import com.shabab.rubidium.data.ChargerReadingRecord
import com.shabab.rubidium.data.ChargerVerdict
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * W10.4 — the pure JSON form of charger readings (used by
 * [ChargerReadingsStore]). [ChargerReadingRecord] is not
 * `@Serializable`, so a small DTO carries the JSON form. Pure: no
 * Android calls, no DataStore — unit-testable on its own.
 *
 * Decoding is forgiving: bad JSON decodes to an empty list, a blank
 * id drops the record, and an unknown verdict falls back to the
 * watts rule instead of failing the whole list.
 */
@Serializable
internal data class ChargerReadingDto(
    val id: String,
    val name: String,
    val peakWatts: Float,
    val avgWatts: Float,
    val voltageV: Float,
    val currentMa: Int,
    val chargerType: String,
    val verdict: String,
    val timestampMillis: Long
)

internal const val MAX_CHARGER_READINGS = 50

private val chargerReadingsJson = Json { ignoreUnknownKeys = true }

fun encodeChargerReadings(records: List<ChargerReadingRecord>): String =
    chargerReadingsJson.encodeToString(records.map { it.toDto() })

fun decodeChargerReadings(jsonText: String): List<ChargerReadingRecord> = runCatching {
    chargerReadingsJson.decodeFromString<List<ChargerReadingDto>>(jsonText)
        .mapNotNull { it.toRecord() }
}.getOrDefault(emptyList())

private fun ChargerReadingRecord.toDto() = ChargerReadingDto(
    id = id,
    name = name,
    peakWatts = peakWatts,
    avgWatts = avgWatts,
    voltageV = voltageV,
    currentMa = currentMa,
    chargerType = chargerType,
    verdict = verdict.name,
    timestampMillis = timestampMillis
)

private fun ChargerReadingDto.toRecord(): ChargerReadingRecord? {
    if (id.isBlank()) return null
    return ChargerReadingRecord(
        id = id,
        name = name.ifBlank { "Charger reading" },
        peakWatts = peakWatts.coerceAtLeast(0f),
        avgWatts = avgWatts.coerceAtLeast(0f),
        voltageV = voltageV.coerceAtLeast(0f),
        currentMa = currentMa,
        chargerType = chargerType.ifBlank { "AC" },
        verdict = runCatching { ChargerVerdict.valueOf(verdict) }
            .getOrElse { ChargerVerdict.fromWatts(peakWatts.coerceAtLeast(0f)) },
        timestampMillis = timestampMillis
    )
}
