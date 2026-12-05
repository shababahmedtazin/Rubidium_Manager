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

private val Context.signatureSnapshotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_signature_snapshots"
)

@Serializable
data class SignatureSnapshotRecord(
    val hashesByPackage: Map<String, String> = emptyMap(),
    val lastScanAtMillis: Long = 0L
)

data class SignatureDiffResult(
    val changedPackages: Set<String> = emptySet(),
    val newlyObservedPackages: Set<String> = emptySet(),
    val hadPreviousSnapshot: Boolean = false,
    val previousScanAtMillis: Long = 0L
)

class SignatureSnapshotStore(
    context: Context? = null
) {
    private val appContext = context?.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var inMemoryRecord = SignatureSnapshotRecord()

    private object Keys {
        val SNAPSHOT_JSON = stringPreferencesKey("signature_snapshot_json")
    }

    val snapshotFlow: Flow<SignatureSnapshotRecord>
        get() = appContext?.signatureSnapshotDataStore?.data
            ?.catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            ?.map { prefs -> decodeRecord(prefs[Keys.SNAPSHOT_JSON]) }
            ?: kotlinx.coroutines.flow.flowOf(inMemoryRecord)

    suspend fun readSnapshot(): SignatureSnapshotRecord {
        return if (appContext != null) {
            snapshotFlow.first()
        } else {
            inMemoryRecord
        }
    }

    suspend fun compareAndSave(
        currentHashes: Map<String, String>,
        scanTimeMs: Long = System.currentTimeMillis()
    ): SignatureDiffResult {
        var result = SignatureDiffResult()
        if (appContext != null) {
            appContext.signatureSnapshotDataStore.edit { prefs ->
                val previous = decodeRecord(prefs[Keys.SNAPSHOT_JSON])
                result = computeDiff(previous, currentHashes)
                val next = SignatureSnapshotRecord(
                    hashesByPackage = currentHashes,
                    lastScanAtMillis = scanTimeMs
                )
                prefs[Keys.SNAPSHOT_JSON] = json.encodeToString(next)
            }
        } else {
            result = computeDiff(inMemoryRecord, currentHashes)
            inMemoryRecord = SignatureSnapshotRecord(
                hashesByPackage = currentHashes,
                lastScanAtMillis = scanTimeMs
            )
        }
        return result
    }

    private fun decodeRecord(raw: String?): SignatureSnapshotRecord {
        if (raw.isNullOrBlank()) return SignatureSnapshotRecord()
        return runCatching { json.decodeFromString<SignatureSnapshotRecord>(raw) }
            .getOrDefault(SignatureSnapshotRecord())
    }

    companion object {
        @Volatile
        private var instance: SignatureSnapshotStore? = null

        fun get(context: Context): SignatureSnapshotStore {
            return instance ?: synchronized(this) {
                instance ?: SignatureSnapshotStore(context.applicationContext).also { instance = it }
            }
        }

        fun computeDiff(
            previous: SignatureSnapshotRecord,
            currentHashes: Map<String, String>
        ): SignatureDiffResult {
            val prevMap = previous.hashesByPackage
            if (prevMap.isEmpty()) {
                return SignatureDiffResult(
                    changedPackages = emptySet(),
                    newlyObservedPackages = currentHashes.keys,
                    hadPreviousSnapshot = false,
                    previousScanAtMillis = previous.lastScanAtMillis
                )
            }

            val changed = LinkedHashSet<String>()
            val newlyObserved = LinkedHashSet<String>()

            currentHashes.forEach { (pkg, hash) ->
                val prior = prevMap[pkg]
                when {
                    prior == null -> newlyObserved.add(pkg)
                    !prior.equals(hash, ignoreCase = true) -> changed.add(pkg)
                }
            }

            return SignatureDiffResult(
                changedPackages = changed,
                newlyObservedPackages = newlyObserved,
                hadPreviousSnapshot = true,
                previousScanAtMillis = previous.lastScanAtMillis
            )
        }
    }
}
