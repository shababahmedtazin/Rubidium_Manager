package com.shabab.rubidium.data.real.usedphone

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.specCheckDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_spec_check"
)

/**
 * W10.4 — spec-check selection state: the manually selected catalog model
 * (null = auto-match by detected model code), the simulated detected model
 * code (dev override, used by the fake path's dev tools and kept here so
 * the real path can honour it), and the set of model codes the user has
 * reported as missing from the catalog.
 */
class SpecCheckStore(context: Context) {
    private val appContext = context.applicationContext

    private object Keys {
        val SELECTED_CATALOG_MODEL = stringPreferencesKey("spec_selected_catalog_model")
        val SIMULATED_DETECTED_MODEL = stringPreferencesKey("spec_simulated_detected_model")
        val REPORTED_MODEL_CODES = stringSetPreferencesKey("spec_reported_model_codes")
    }

    fun observeSelection(): Flow<String?> =
        appContext.specCheckDataStore.data.map { prefs ->
            prefs[Keys.SELECTED_CATALOG_MODEL]
        }

    fun observeSimulated(): Flow<String?> =
        appContext.specCheckDataStore.data.map { prefs ->
            prefs[Keys.SIMULATED_DETECTED_MODEL]
        }

    fun observeReported(): Flow<Set<String>> =
        appContext.specCheckDataStore.data.map { prefs ->
            prefs[Keys.REPORTED_MODEL_CODES] ?: emptySet()
        }

    suspend fun selectCatalogModel(modelCode: String?) {
        appContext.specCheckDataStore.edit { prefs ->
            if (modelCode.isNullOrBlank()) {
                prefs.remove(Keys.SELECTED_CATALOG_MODEL)
            } else {
                prefs[Keys.SELECTED_CATALOG_MODEL] = modelCode
            }
        }
    }

    suspend fun setSimulatedDetectedModelCode(modelCode: String?) {
        appContext.specCheckDataStore.edit { prefs ->
            if (modelCode.isNullOrBlank()) {
                prefs.remove(Keys.SIMULATED_DETECTED_MODEL)
            } else {
                prefs[Keys.SIMULATED_DETECTED_MODEL] = modelCode
            }
        }
    }

    suspend fun markReported(modelCode: String) {
        val code = modelCode.trim()
        if (code.isEmpty()) return
        appContext.specCheckDataStore.edit { prefs ->
            val current = prefs[Keys.REPORTED_MODEL_CODES] ?: emptySet()
            prefs[Keys.REPORTED_MODEL_CODES] = current + code
        }
    }
}
