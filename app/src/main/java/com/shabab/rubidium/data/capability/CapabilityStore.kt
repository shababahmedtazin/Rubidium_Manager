package com.shabab.rubidium.data.capability

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.capabilityDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_capabilities"
)

/**
 * Slice 0 — persists the capability-probe report JSON on device.
 * Kept in its own DataStore file so the probe result survives independently
 * of the instrument preferences.
 */
class CapabilityStore(private val context: Context) {

    private object Keys {
        val REPORT_JSON = stringPreferencesKey("capabilities_report_json")
    }

    /** The last probe report JSON, or null if the probe has never run. */
    val reportJson: Flow<String?> = context.capabilityDataStore.data
        .map { prefs -> prefs[Keys.REPORT_JSON] }

    suspend fun saveReport(json: String) {
        context.capabilityDataStore.edit { prefs ->
            prefs[Keys.REPORT_JSON] = json
        }
    }

    suspend fun clear() {
        context.capabilityDataStore.edit { prefs ->
            prefs.remove(Keys.REPORT_JSON)
        }
    }
}
