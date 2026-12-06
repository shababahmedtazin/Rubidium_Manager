package com.shabab.rubidium.data.real.apps.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupFrequency
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.backupSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_backup"
)

/**
 * W10.2 — persisted backup destination + auto-backup schedule
 * (DataStore, following [com.shabab.rubidium.data.real.clean.CleanSettingsStore]).
 *
 * Destination (spec §1): either a SAF tree Uri (persisted with
 * `takePersistableUriPermission` by the UI layer before it reaches
 * here — the store only keeps the string) or a plain path, used only
 * when all-files access is granted. Nothing here is a default that
 * pretends a backup exists: with no folder stored, the Backup screen
 * shows "Choose a backup folder" and Start is refused with that
 * message. The picker is opened with
 * `Documents/RubidiumBackups` as the suggested location (see
 * [com.shabab.rubidium.ui.apps.BackupRestoreScreen]).
 *
 * The schedule (spec §6) is the same [AutoBackupSchedule] the UI
 * already edits (enabled, Daily/Weekly/Monthly, scope All/Selected,
 * keep-last-N, Wi-Fi/charging constraints); the selected-package set
 * is a JSON array string, like the Clean store's disabled-category
 * set. Corrupt values fall back to the defaults, never crash.
 */
class BackupDestinationStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val FOLDER_NAME = stringPreferencesKey("backup_folder_name")
        val PLAIN_PATH = stringPreferencesKey("backup_plain_path")
        val INCLUDE_SPLITS = booleanPreferencesKey("backup_include_splits")
        val AUTO_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val AUTO_FREQUENCY = stringPreferencesKey("auto_backup_frequency")
        val AUTO_SCOPE_ALL = booleanPreferencesKey("auto_backup_scope_all")
        val AUTO_SELECTED = stringPreferencesKey("auto_backup_selected_json")
        val AUTO_KEEP_LAST_N = intPreferencesKey("auto_backup_keep_last_n")
        val AUTO_REQUIRE_WIFI = booleanPreferencesKey("auto_backup_require_wifi")
        val AUTO_REQUIRE_CHARGING = booleanPreferencesKey("auto_backup_require_charging")
    }

    /** The persisted destination, or null when the user never picked one. */
    data class DestinationState(
        val folderUri: String? = null,
        val folderName: String? = null,
        val plainPath: String? = null,
        val includeSplits: Boolean = true
    ) {
        val hasDestination: Boolean get() = folderUri != null || plainPath != null
    }

    fun observeDestination(): Flow<DestinationState> =
        appContext.backupSettingsDataStore.data.map { prefs ->
            DestinationState(
                folderUri = prefs[Keys.FOLDER_URI],
                folderName = prefs[Keys.FOLDER_NAME],
                plainPath = prefs[Keys.PLAIN_PATH],
                includeSplits = prefs[Keys.INCLUDE_SPLITS] ?: true
            )
        }

    suspend fun readDestinationOnce(): DestinationState =
        observeDestination().first()

    suspend fun saveFolder(folderUri: String, folderName: String) {
        appContext.backupSettingsDataStore.edit { prefs ->
            prefs[Keys.FOLDER_URI] = folderUri
            prefs[Keys.FOLDER_NAME] = folderName
            prefs.remove(Keys.PLAIN_PATH)
        }
    }

    suspend fun savePlainPath(path: String) {
        appContext.backupSettingsDataStore.edit { prefs ->
            prefs[Keys.PLAIN_PATH] = path
            prefs.remove(Keys.FOLDER_URI)
            prefs.remove(Keys.FOLDER_NAME)
        }
    }

    suspend fun clearDestination() {
        appContext.backupSettingsDataStore.edit { prefs ->
            prefs.remove(Keys.FOLDER_URI)
            prefs.remove(Keys.FOLDER_NAME)
            prefs.remove(Keys.PLAIN_PATH)
        }
    }

    suspend fun saveIncludeSplits(include: Boolean) {
        appContext.backupSettingsDataStore.edit { prefs ->
            prefs[Keys.INCLUDE_SPLITS] = include
        }
    }

    fun observeSchedule(): Flow<AutoBackupSchedule> =
        appContext.backupSettingsDataStore.data.map { prefs ->
            val frequency = runCatching {
                BackupFrequency.valueOf(
                    prefs[Keys.AUTO_FREQUENCY] ?: BackupFrequency.WEEKLY.name
                )
            }.getOrDefault(BackupFrequency.WEEKLY)
            AutoBackupSchedule(
                enabled = prefs[Keys.AUTO_ENABLED] ?: false,
                frequency = frequency,
                scopeAll = prefs[Keys.AUTO_SCOPE_ALL] ?: true,
                selectedPackages = readSelectedPackages(prefs[Keys.AUTO_SELECTED]),
                keepLastVersions = (prefs[Keys.AUTO_KEEP_LAST_N] ?: 3).coerceIn(1, 10),
                requireWifi = prefs[Keys.AUTO_REQUIRE_WIFI] ?: false,
                requireCharging = prefs[Keys.AUTO_REQUIRE_CHARGING] ?: false
            )
        }

    suspend fun readScheduleOnce(): AutoBackupSchedule =
        observeSchedule().first()

    suspend fun updateSchedule(transform: (AutoBackupSchedule) -> AutoBackupSchedule) {
        val current = readScheduleOnce()
        val next = transform(current)
        appContext.backupSettingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_ENABLED] = next.enabled
            prefs[Keys.AUTO_FREQUENCY] = next.frequency.name
            prefs[Keys.AUTO_SCOPE_ALL] = next.scopeAll
            prefs[Keys.AUTO_SELECTED] = JSONArray(next.selectedPackages.toList()).toString()
            prefs[Keys.AUTO_KEEP_LAST_N] = next.keepLastVersions.coerceIn(1, 10)
            prefs[Keys.AUTO_REQUIRE_WIFI] = next.requireWifi
            prefs[Keys.AUTO_REQUIRE_CHARGING] = next.requireCharging
        }
    }

    private fun readSelectedPackages(json: String?): Set<String> {
        if (json.isNullOrBlank()) return emptySet()
        return runCatching {
            val arr = JSONArray(json)
            val out = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i, "")
                if (pkg.isNotBlank()) out += pkg
            }
            out.toSet()
        }.getOrDefault(emptySet())
    }
}
