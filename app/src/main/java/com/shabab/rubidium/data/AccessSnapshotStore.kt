package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.accessSnapshotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_access_snapshots"
)

/**
 * W7.5 — snapshot of the enabled elevated-access grants (accessibility
 * services, notification listeners, device admins). The special-access
 * audit diffs against it so newly enabled grants are flagged "New".
 * Mirrors [SignatureSnapshotStore]; the last diff's new ids are kept in
 * the record so the Home Suggestions (W9.5) can read them without a scan.
 * The diff itself is pure ([computeAccessDiff]) and unit-tested.
 */
@Serializable
data class AccessSnapshotRecord(
    val accessibilityIds: List<String> = emptyList(),
    val listenerIds: List<String> = emptyList(),
    val adminIds: List<String> = emptyList(),
    val lastNewIds: List<String> = emptyList(),
    /** W7.5 — package names of the last diff's new grants (Home, W9.5). */
    val lastNewPackages: List<String> = emptyList(),
    val lastScanAtMillis: Long = 0L
) {
    fun toSnapshot(): AccessSnapshot = AccessSnapshot(
        accessibilityIds = accessibilityIds,
        listenerIds = listenerIds,
        adminIds = adminIds,
        lastScanAtMillis = lastScanAtMillis
    )
}

class AccessSnapshotStore(
    context: Context? = null
) {
    private val appContext = context?.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var inMemoryRecord = AccessSnapshotRecord()

    private object Keys {
        val SNAPSHOT_JSON = stringPreferencesKey("access_snapshot_json")
    }

    val snapshotFlow: Flow<AccessSnapshotRecord>
        get() = appContext?.accessSnapshotDataStore?.data
            ?.catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            ?.map { prefs -> decodeRecord(prefs[Keys.SNAPSHOT_JSON]) }
            ?: kotlinx.coroutines.flow.flowOf(inMemoryRecord)

    suspend fun readSnapshot(): AccessSnapshotRecord {
        return if (appContext != null) {
            snapshotFlow.first()
        } else {
            inMemoryRecord
        }
    }

    suspend fun compareAndSave(
        current: AccessSnapshotRecord,
        scanTimeMs: Long = System.currentTimeMillis(),
        /** W7.5 — package names of the new grants, for the Home screen (W9.5). */
        newPackages: List<String> = emptyList()
    ): AccessDiff {
        var result = AccessDiff()
        if (appContext != null) {
            appContext.accessSnapshotDataStore.edit { prefs ->
                val previous = decodeRecord(prefs[Keys.SNAPSHOT_JSON])
                result = computeAccessDiff(previous.toSnapshot(), current.toSnapshot())
                val next = current.copy(
                    lastNewIds = result.allNewIds.toList(),
                    lastNewPackages = newPackages,
                    lastScanAtMillis = scanTimeMs
                )
                prefs[Keys.SNAPSHOT_JSON] = json.encodeToString(next)
            }
        } else {
            result = computeAccessDiff(inMemoryRecord.toSnapshot(), current.toSnapshot())
            inMemoryRecord = current.copy(
                lastNewIds = result.allNewIds.toList(),
                lastNewPackages = newPackages,
                lastScanAtMillis = scanTimeMs
            )
        }
        return result
    }

    private fun decodeRecord(raw: String?): AccessSnapshotRecord {
        if (raw.isNullOrBlank()) return AccessSnapshotRecord()
        return runCatching { json.decodeFromString<AccessSnapshotRecord>(raw) }
            .getOrDefault(AccessSnapshotRecord())
    }

    companion object {
        @Volatile
        private var instance: AccessSnapshotStore? = null

        fun get(context: Context): AccessSnapshotStore {
            return instance ?: synchronized(this) {
                instance ?: AccessSnapshotStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
