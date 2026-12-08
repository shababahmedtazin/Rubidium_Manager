package com.shabab.rubidium.data.real.usage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataUsagePlanDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_data_plan"
)

/**
 * W9.4 — persisted mobile-plan settings + once-per-cycle alert state.
 *
 * Defaults match the data-usage screen's first-run state (50 GB limit,
 * cycle day 1, both alerts on). Ranges match the screen: the limit is
 * clamped to 1..2000 GB and the cycle day to 1..28, exactly like the
 * fake's `updatePlanLimitGb` / `updateBillingCycleDay` did, so a
 * stored value from any version is always in range on read.
 *
 * The notified keys are the cycle start date (ISO, see
 * [DataUsageAlertEvaluator.cycleKey]): an alert fires only while the
 * stored key differs from the current cycle's key, so both thresholds
 * re-arm automatically when a new cycle starts or the cycle day
 * changes, and never re-fire inside one cycle.
 */
data class DataUsagePlanPrefs(
    val limitGb: Float = 50f,
    val cycleDay: Int = 1,
    val alert80: Boolean = true,
    val alert100: Boolean = true,
    /** Cycle key the 80% alert last fired in (null = never fired). */
    val notifiedCycleKey80: String? = null,
    /** Cycle key the 100% alert last fired in (null = never fired). */
    val notifiedCycleKey100: String? = null
) {
    companion object {
        const val LIMIT_MIN_GB = 1f
        const val LIMIT_MAX_GB = 2000f
        const val CYCLE_DAY_MIN = 1
        const val CYCLE_DAY_MAX = 28
    }
}

class DataUsagePlanStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val LIMIT_GB = floatPreferencesKey("data_plan_limit_gb")
        val CYCLE_DAY = intPreferencesKey("data_plan_cycle_day")
        val ALERT_80 = booleanPreferencesKey("data_plan_alert_80")
        val ALERT_100 = booleanPreferencesKey("data_plan_alert_100")
        val NOTIFIED_KEY_80 = stringPreferencesKey("data_plan_notified_key_80")
        val NOTIFIED_KEY_100 = stringPreferencesKey("data_plan_notified_key_100")
    }

    fun observe(): Flow<DataUsagePlanPrefs> =
        appContext.dataUsagePlanDataStore.data.map { prefs ->
            DataUsagePlanPrefs(
                limitGb = (prefs[Keys.LIMIT_GB] ?: 50f)
                    .coerceIn(DataUsagePlanPrefs.LIMIT_MIN_GB, DataUsagePlanPrefs.LIMIT_MAX_GB),
                cycleDay = (prefs[Keys.CYCLE_DAY] ?: 1)
                    .coerceIn(DataUsagePlanPrefs.CYCLE_DAY_MIN, DataUsagePlanPrefs.CYCLE_DAY_MAX),
                alert80 = prefs[Keys.ALERT_80] ?: true,
                alert100 = prefs[Keys.ALERT_100] ?: true,
                notifiedCycleKey80 = prefs[Keys.NOTIFIED_KEY_80],
                notifiedCycleKey100 = prefs[Keys.NOTIFIED_KEY_100]
            )
        }

    /** One-shot read; null only when the DataStore read itself fails. */
    suspend fun readOnce(): DataUsagePlanPrefs? = runCatching {
        observe().first()
    }.getOrNull()

    suspend fun setLimitGb(limitGb: Float) {
        val clean = limitGb.coerceIn(
            DataUsagePlanPrefs.LIMIT_MIN_GB, DataUsagePlanPrefs.LIMIT_MAX_GB
        )
        appContext.dataUsagePlanDataStore.edit { prefs ->
            prefs[Keys.LIMIT_GB] = clean
        }
    }

    suspend fun setCycleDay(day: Int) {
        val clean = day.coerceIn(
            DataUsagePlanPrefs.CYCLE_DAY_MIN, DataUsagePlanPrefs.CYCLE_DAY_MAX
        )
        appContext.dataUsagePlanDataStore.edit { prefs ->
            prefs[Keys.CYCLE_DAY] = clean
        }
    }

    suspend fun setAlerts(alert80: Boolean, alert100: Boolean) {
        appContext.dataUsagePlanDataStore.edit { prefs ->
            prefs[Keys.ALERT_80] = alert80
            prefs[Keys.ALERT_100] = alert100
        }
    }

    /** Records that the 80% alert fired in the cycle [cycleKey]. */
    suspend fun markNotified80(cycleKey: String) {
        appContext.dataUsagePlanDataStore.edit { prefs ->
            prefs[Keys.NOTIFIED_KEY_80] = cycleKey
        }
    }

    /** Records that the 100% alert fired in the cycle [cycleKey]. */
    suspend fun markNotified100(cycleKey: String) {
        appContext.dataUsagePlanDataStore.edit { prefs ->
            prefs[Keys.NOTIFIED_KEY_100] = cycleKey
        }
    }
}
