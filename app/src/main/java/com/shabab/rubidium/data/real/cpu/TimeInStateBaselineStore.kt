package com.shabab.rubidium.data.real.cpu

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.CpuClusterKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.tisBaselineDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_tis_baseline"
)

/**
 * W3.2 — persists one "Since reset" baseline string per CPU cluster
 * (see [TisBaseline] for the format). Kept in its own DataStore file so
 * the real implementation never touches the fake's lab prefs.
 */
class TimeInStateBaselineStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore get() = appContext.tisBaselineDataStore

    suspend fun load(cluster: CpuClusterKind): String? {
        val key = stringPreferencesKey("tis_baseline_${cluster.name.lowercase()}")
        return dataStore.data.map { it[key] }.first()
    }

    suspend fun save(cluster: CpuClusterKind, encoded: String) {
        val key = stringPreferencesKey("tis_baseline_${cluster.name.lowercase()}")
        dataStore.edit { it[key] = encoded }
    }

    suspend fun clearAll() {
        dataStore.edit { it.clear() }
    }
}
