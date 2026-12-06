package com.shabab.rubidium.data.real.clean

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.AutoCleanFrequency
import com.shabab.rubidium.data.model.CleanCategoryId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.cleanSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_clean"
)

/**
 * W8.4 — persisted Clean settings (DataStore).
 *
 * Three things live here, all read by the repository and (for auto-clean)
 * consumed by W9.6:
 * - the auto-clean config (enabled, frequency, free-space threshold %);
 * - smart-suggestion dismissals (suggestion id → dismissed-at ms; a
 *   dismissal expires after [CleanMath.SUGGESTION_DISMISS_TTL_MS]);
 * - per-category enabled flags (the user's toggles survive a restart).
 *
 * JSON via org.json, following [com.shabab.rubidium.data.real.files.FileIndexCache]:
 * the dismissal map is a JSONObject, the disabled-category set a JSONArray
 * of enum names. Corrupt values fall back to empty (never crash the Clean
 * screen over a preference).
 */
class CleanSettingsStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val AUTO_CLEAN_ENABLED = booleanPreferencesKey("auto_clean_enabled")
        val AUTO_CLEAN_FREQUENCY = stringPreferencesKey("auto_clean_frequency")
        val AUTO_CLEAN_THRESHOLD = intPreferencesKey("auto_clean_threshold")
        val DISMISSED_SUGGESTIONS = stringPreferencesKey("dismissed_suggestions_json")
        val DISABLED_CATEGORIES = stringPreferencesKey("disabled_categories_json")
        val PENDING_PURGES = stringPreferencesKey("pending_purges_json")
    }

    fun observeAutoClean(): Flow<AutoCleanConfig> =
        appContext.cleanSettingsDataStore.data.map { prefs ->
            val frequency = runCatching {
                AutoCleanFrequency.valueOf(
                    prefs[Keys.AUTO_CLEAN_FREQUENCY] ?: AutoCleanFrequency.WEEKLY.name
                )
            }.getOrDefault(AutoCleanFrequency.WEEKLY)
            AutoCleanConfig(
                enabled = prefs[Keys.AUTO_CLEAN_ENABLED] ?: true,
                frequency = frequency,
                thresholdPercent = (prefs[Keys.AUTO_CLEAN_THRESHOLD] ?: 85).coerceIn(1, 99)
            )
        }

    suspend fun updateAutoClean(config: AutoCleanConfig) {
        appContext.cleanSettingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_CLEAN_ENABLED] = config.enabled
            prefs[Keys.AUTO_CLEAN_FREQUENCY] = config.frequency.name
            prefs[Keys.AUTO_CLEAN_THRESHOLD] = config.thresholdPercent.coerceIn(1, 99)
        }
    }

    /** Suggestion id → dismissed-at ms (expired entries are filtered by the caller). */
    fun observeDismissedSuggestions(): Flow<Map<String, Long>> =
        appContext.cleanSettingsDataStore.data.map { prefs ->
            runCatching {
                val json = JSONObject(prefs[Keys.DISMISSED_SUGGESTIONS] ?: "{}")
                val out = mutableMapOf<String, Long>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    out[key] = json.optLong(key, 0L)
                }
                out.toMap()
            }.getOrDefault(emptyMap())
        }

    suspend fun dismissSuggestion(id: String, atMs: Long = System.currentTimeMillis()) {
        appContext.cleanSettingsDataStore.edit { prefs ->
            val json = runCatching {
                JSONObject(prefs[Keys.DISMISSED_SUGGESTIONS] ?: "{}")
            }.getOrDefault(JSONObject())
            json.put(id, atMs)
            prefs[Keys.DISMISSED_SUGGESTIONS] = json.toString()
        }
    }

    /** Clears every dismissal, so the current scan's suggestions return. */
    suspend fun restoreSuggestions() {
        appContext.cleanSettingsDataStore.edit { prefs ->
            prefs.remove(Keys.DISMISSED_SUGGESTIONS)
        }
    }

    /** Category ids the user switched off (everything else is enabled). */
    fun observeDisabledCategories(): Flow<Set<CleanCategoryId>> =
        appContext.cleanSettingsDataStore.data.map { prefs ->
            runCatching {
                val arr = JSONArray(prefs[Keys.DISABLED_CATEGORIES] ?: "[]")
                val out = mutableSetOf<CleanCategoryId>()
                for (i in 0 until arr.length()) {
                    runCatching { CleanCategoryId.valueOf(arr.optString(i)) }
                        .onSuccess { out.add(it) }
                }
                out.toSet()
            }.getOrDefault(emptySet())
        }

    suspend fun setCategoryEnabled(id: CleanCategoryId, enabled: Boolean) {
        appContext.cleanSettingsDataStore.edit { prefs ->
            val out = runCatching {
                val arr = JSONArray(prefs[Keys.DISABLED_CATEGORIES] ?: "[]")
                val set = mutableSetOf<String>()
                for (i in 0 until arr.length()) set.add(arr.optString(i))
                set
            }.getOrDefault(mutableSetOf())
            if (enabled) out.remove(id.name) else out.add(id.name)
            val arr = JSONArray()
            out.sorted().forEach { arr.put(it) }
            prefs[Keys.DISABLED_CATEGORIES] = arr.toString()
        }
    }

    // ---------------------------------------------------------- pending purges

    /**
     * A low-risk clean whose 10 s undo window is still open (or was open
     * when the app died): the trash ids to permanently purge, the claimed
     * freed bytes (for the measured-freed comparison) and the earliest
     * purge time. The repository launches the purge from this record; the
     * record survives a process death, so a clean is never left half-done.
     */
    data class PendingPurge(
        val tokenId: String,
        val lowRiskTrashIds: List<String>,
        val claimedBytes: Long,
        val purgeAtMs: Long,
        /**
         * W9.6 — true when the purge belongs to an auto-clean run (24 h
         * grace). Only auto-clean purges are due-purged by the daily
         * TrashPurgeWorker; manual cleans stay owned by the repository's
         * app-open sweep, so a worker can never race an open 10 s Undo
         * window. Old records (pre-W9.6) read false.
         */
        val autoClean: Boolean = false
    )

    fun observePendingPurges(): Flow<List<PendingPurge>> =
        appContext.cleanSettingsDataStore.data.map { prefs ->
            runCatching {
                val json = JSONObject(prefs[Keys.PENDING_PURGES] ?: "{}")
                val out = mutableListOf<PendingPurge>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val tokenId = keys.next()
                    val o = json.optJSONObject(tokenId) ?: continue
                    val ids = mutableListOf<String>()
                    val arr = o.optJSONArray("ids")
                    if (arr != null) {
                        for (i in 0 until arr.length()) ids.add(arr.optString(i))
                    }
                    out.add(
                        PendingPurge(
                            tokenId = tokenId,
                            lowRiskTrashIds = ids,
                            claimedBytes = o.optLong("claimedBytes", 0L),
                            purgeAtMs = o.optLong("purgeAtMs", 0L),
                            autoClean = o.optBoolean("autoClean", false)
                        )
                    )
                }
                out.toList()
            }.getOrDefault(emptyList())
        }

    suspend fun savePendingPurge(entry: PendingPurge) {
        appContext.cleanSettingsDataStore.edit { prefs ->
            val json = runCatching {
                JSONObject(prefs[Keys.PENDING_PURGES] ?: "{}")
            }.getOrDefault(JSONObject())
            val o = JSONObject()
            val arr = JSONArray()
            entry.lowRiskTrashIds.forEach { arr.put(it) }
            o.put("ids", arr)
            o.put("claimedBytes", entry.claimedBytes)
            o.put("purgeAtMs", entry.purgeAtMs)
            o.put("autoClean", entry.autoClean)
            json.put(entry.tokenId, o)
            prefs[Keys.PENDING_PURGES] = json.toString()
        }
    }

    suspend fun removePendingPurge(tokenId: String) {
        appContext.cleanSettingsDataStore.edit { prefs ->
            val json = runCatching {
                JSONObject(prefs[Keys.PENDING_PURGES] ?: "{}")
            }.getOrDefault(JSONObject())
            json.remove(tokenId)
            prefs[Keys.PENDING_PURGES] = json.toString()
        }
    }
}
