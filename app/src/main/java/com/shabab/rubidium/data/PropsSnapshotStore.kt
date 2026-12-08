package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * W7.6 — index of saved system-properties snapshots.
 *
 * Mirrors [SignatureSnapshotStore]: the snapshot bodies are JSON files
 * in filesDir/propsnaps/<id>.json; this DataStore holds only the
 * metadata (id, editable name, created time) so the list stays cheap.
 */
@Serializable
data class PropsSnapshotMeta(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val propCount: Int
)

private val Context.propsSnapshotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_propsnaps"
)

class PropsSnapshotStore(private val context: Context) {

    private val indexKey = stringPreferencesKey("propsnap_index")
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun loadIndex(): List<PropsSnapshotMeta> {
        val raw = context.propsSnapshotDataStore.data.first()[indexKey].orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<PropsSnapshotMeta>>(raw) }
            .getOrDefault(emptyList())
    }

    suspend fun saveIndex(metas: List<PropsSnapshotMeta>) {
        context.propsSnapshotDataStore.edit { prefs ->
            prefs[indexKey] = json.encodeToString(metas)
        }
    }

    suspend fun upsert(meta: PropsSnapshotMeta) {
        val current = loadIndex().filter { it.id != meta.id }
        saveIndex((current + meta).sortedByDescending { it.createdAtMillis })
    }

    suspend fun rename(id: String, newName: String) {
        saveIndex(loadIndex().map { if (it.id == id) it.copy(name = newName) else it })
    }

    suspend fun remove(id: String) {
        saveIndex(loadIndex().filter { it.id != id })
    }
}
