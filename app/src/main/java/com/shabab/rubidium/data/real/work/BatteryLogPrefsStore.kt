package com.shabab.rubidium.data.real.work

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.batteryLogPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_battery_log"
)

/**
 * W9.6 — persisted Battery log switch ("Log a daily snapshot").
 *
 * The Battery log screen is still fake-backed until W10 builds
 * RealUsedPhoneRepository, so the switch lives in the fake's in-memory
 * state — but a WorkManager worker cannot read in-memory state. This
 * store is the bridge: the fake persists every toggle here and reads
 * it back in `observeBatteryLog`, so the switch the user sees and the
 * flag [DailyBatterySnapshotWorker] reads can never disagree. W10's
 * real repository must own this store (same file, same key) instead of
 * the fake. Default true, matching the screen's first-run state.
 */
class BatteryLogPrefsStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val DAILY_SNAPSHOT_ENABLED = booleanPreferencesKey("daily_snapshot_enabled")
    }

    fun observeDailySnapshotEnabled(): Flow<Boolean> =
        appContext.batteryLogPrefsDataStore.data.map { prefs ->
            prefs[Keys.DAILY_SNAPSHOT_ENABLED] ?: true
        }

    suspend fun readOnce(): Boolean? = runCatching {
        observeDailySnapshotEnabled().first()
    }.getOrNull()

    suspend fun setDailySnapshotEnabled(enabled: Boolean) {
        appContext.batteryLogPrefsDataStore.edit { prefs ->
            prefs[Keys.DAILY_SNAPSHOT_ENABLED] = enabled
        }
    }
}
