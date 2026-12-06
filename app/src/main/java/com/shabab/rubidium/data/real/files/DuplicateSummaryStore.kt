package com.shabab.rubidium.data.real.files

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.DuplicateSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.duplicateSummaryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_duplicate_summary"
)

/**
 * W8.3 — the last duplicate scan's result, persisted in DataStore (prompt
 * §7): the Files home "Duplicates" row and the Clean "Duplicates" category
 * (W8.4) read it without re-scanning. Null until the first scan finishes.
 */
class DuplicateSummaryStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val GROUPS = intPreferencesKey("duplicate_groups")
        val WASTED_BYTES = longPreferencesKey("duplicate_wasted_bytes")
        val SCANNED_AT_MS = longPreferencesKey("duplicate_scanned_at_ms")
    }

    fun observe(): Flow<DuplicateSummary?> =
        appContext.duplicateSummaryDataStore.data.map { prefs ->
            val groups = prefs[Keys.GROUPS] ?: return@map null
            DuplicateSummary(
                groups = groups,
                wastedBytes = prefs[Keys.WASTED_BYTES] ?: 0L,
                scannedAtMs = prefs[Keys.SCANNED_AT_MS] ?: 0L
            )
        }

    suspend fun save(summary: DuplicateSummary) {
        appContext.duplicateSummaryDataStore.edit { prefs ->
            prefs[Keys.GROUPS] = summary.groups
            prefs[Keys.WASTED_BYTES] = summary.wastedBytes
            prefs[Keys.SCANNED_AT_MS] = summary.scannedAtMs
        }
    }

    suspend fun clear() {
        appContext.duplicateSummaryDataStore.edit { prefs ->
            prefs.remove(Keys.GROUPS)
            prefs.remove(Keys.WASTED_BYTES)
            prefs.remove(Keys.SCANNED_AT_MS)
        }
    }
}
