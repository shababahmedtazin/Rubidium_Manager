package com.shabab.rubidium.data.real.usedphone

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.ChargerReadingRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.chargerReadingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_charger_readings"
)

/**
 * W10.4 (extra item 8, remaining-fakes.md §1.2) — charger readings are
 * persisted in DataStore instead of living in a `MutableStateFlow` that
 * vanishes on process death.
 *
 * The list starts empty (W9.5 seed removal) and is kept sorted by peak
 * watts, capped at [MAX_CHARGER_READINGS]. The JSON form lives in the
 * pure [ChargerReadingJson] helpers so it is unit-testable without a
 * DataStore.
 */

class ChargerReadingsStore(context: Context) {
    private val appContext = context.applicationContext

    private object Keys {
        val READINGS_JSON = stringPreferencesKey("charger_readings_json")
    }

    fun observe(): Flow<List<ChargerReadingRecord>> =
        appContext.chargerReadingsDataStore.data.map { prefs ->
            prefs[Keys.READINGS_JSON]?.let(::decodeChargerReadings) ?: emptyList()
        }

    suspend fun save(record: ChargerReadingRecord) {
        mutate { current ->
            (current.filterNot { it.id == record.id } + record)
                .sortedByDescending { it.peakWatts }
                .take(MAX_CHARGER_READINGS)
        }
    }

    suspend fun delete(id: String) {
        mutate { current -> current.filterNot { it.id == id } }
    }

    suspend fun clear() {
        appContext.chargerReadingsDataStore.edit { prefs ->
            prefs.remove(Keys.READINGS_JSON)
        }
    }

    private suspend fun mutate(transform: (List<ChargerReadingRecord>) -> List<ChargerReadingRecord>) {
        appContext.chargerReadingsDataStore.edit { prefs ->
            val current = prefs[Keys.READINGS_JSON]?.let(::decodeChargerReadings)
                ?: emptyList()
            prefs[Keys.READINGS_JSON] = encodeChargerReadings(transform(current))
        }
    }
}
