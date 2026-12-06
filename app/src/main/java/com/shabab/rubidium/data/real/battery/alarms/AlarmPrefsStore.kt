package com.shabab.rubidium.data.real.battery.alarms

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.real.battery.health.DesignCapacityResolver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.alarmPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_battery_alarms"
)

/**
 * W9.3 — persisted battery-alarm + morning-report settings.
 *
 * Defaults match the alarms screen's first-run state (charge limit 80%,
 * low battery 15%, temperature 42 °C, alert Both, morning report 07:00).
 * Ranges match the screen's sliders; out-of-range stored values are
 * clamped on read, never trusted.
 *
 * The same store also holds the evaluator's durable [AlarmState]
 * (separate keys, same file) and the user-entered rated capacity from
 * the Health screen. The rated capacity is validated by
 * [DesignCapacityResolver]: an invalid value is never stored.
 */
data class AlarmPrefs(
    val chargeLimitEnabled: Boolean = true,
    val chargeLimitPercent: Int = 80,
    val lowBatteryEnabled: Boolean = true,
    val lowBatteryPercent: Int = 15,
    val tempAlarmEnabled: Boolean = true,
    val tempAlarmCelsius: Int = 42,
    val alertMode: AlarmAlertMode = AlarmAlertMode.BOTH,
    val morningReportEnabled: Boolean = true,
    val reportHour: Int = 7,
    val reportMinute: Int = 0,
    /** User-entered rated capacity (mAh), null when never set. */
    val ratedCapacityMah: Int? = null
) {
    fun toAlarmSettings(): AlarmSettings = AlarmSettings(
        chargeLimitEnabled = chargeLimitEnabled,
        chargeLimitPercent = chargeLimitPercent,
        lowBatteryEnabled = lowBatteryEnabled,
        lowBatteryPercent = lowBatteryPercent,
        tempAlarmEnabled = tempAlarmEnabled,
        tempAlarmCelsius = tempAlarmCelsius,
        alertMode = alertMode
    )

    companion object {
        /** Slider ranges (must match the alarms screen). */
        const val CHARGE_LIMIT_MIN = 50
        const val CHARGE_LIMIT_MAX = 100
        const val LOW_BATTERY_MIN = 5
        const val LOW_BATTERY_MAX = 40
        const val TEMP_MIN_C = 35
        const val TEMP_MAX_C = 55
    }
}

class AlarmPrefsStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val CHARGE_LIMIT_ENABLED = booleanPreferencesKey("alarm_charge_limit_enabled")
        val CHARGE_LIMIT_PERCENT = intPreferencesKey("alarm_charge_limit_percent")
        val LOW_BATTERY_ENABLED = booleanPreferencesKey("alarm_low_battery_enabled")
        val LOW_BATTERY_PERCENT = intPreferencesKey("alarm_low_battery_percent")
        val TEMP_ENABLED = booleanPreferencesKey("alarm_temp_enabled")
        val TEMP_CELSIUS = intPreferencesKey("alarm_temp_celsius")
        val ALERT_MODE = stringPreferencesKey("alarm_alert_mode")
        val MORNING_REPORT_ENABLED = booleanPreferencesKey("alarm_morning_report_enabled")
        val REPORT_HOUR = intPreferencesKey("alarm_report_hour")
        val REPORT_MINUTE = intPreferencesKey("alarm_report_minute")
        val RATED_CAPACITY_MAH = intPreferencesKey("alarm_rated_capacity_mah")
        // Durable evaluator state (W9.3): survives a service restart.
        val STATE_CHARGE_FIRED = booleanPreferencesKey("alarm_state_charge_fired")
        val STATE_LOW_FIRED = booleanPreferencesKey("alarm_state_low_fired")
        // -1 = temperature alarm armed (never fired / re-armed).
        val STATE_TEMP_FIRED_AT = longPreferencesKey("alarm_state_temp_fired_at")
    }

    fun observe(): Flow<AlarmPrefs> =
        appContext.alarmPrefsDataStore.data.map { prefs ->
            AlarmPrefs(
                chargeLimitEnabled = prefs[Keys.CHARGE_LIMIT_ENABLED] ?: true,
                chargeLimitPercent = (prefs[Keys.CHARGE_LIMIT_PERCENT] ?: 80)
                    .coerceIn(AlarmPrefs.CHARGE_LIMIT_MIN, AlarmPrefs.CHARGE_LIMIT_MAX),
                lowBatteryEnabled = prefs[Keys.LOW_BATTERY_ENABLED] ?: true,
                lowBatteryPercent = (prefs[Keys.LOW_BATTERY_PERCENT] ?: 15)
                    .coerceIn(AlarmPrefs.LOW_BATTERY_MIN, AlarmPrefs.LOW_BATTERY_MAX),
                tempAlarmEnabled = prefs[Keys.TEMP_ENABLED] ?: true,
                tempAlarmCelsius = (prefs[Keys.TEMP_CELSIUS] ?: 42)
                    .coerceIn(AlarmPrefs.TEMP_MIN_C, AlarmPrefs.TEMP_MAX_C),
                alertMode = runCatching {
                    AlarmAlertMode.valueOf(prefs[Keys.ALERT_MODE] ?: AlarmAlertMode.BOTH.name)
                }.getOrDefault(AlarmAlertMode.BOTH),
                morningReportEnabled = prefs[Keys.MORNING_REPORT_ENABLED] ?: true,
                reportHour = (prefs[Keys.REPORT_HOUR] ?: 7).coerceIn(0, 23),
                reportMinute = (prefs[Keys.REPORT_MINUTE] ?: 0).coerceIn(0, 59),
                ratedCapacityMah = prefs[Keys.RATED_CAPACITY_MAH]
                    ?.takeIf { DesignCapacityResolver.isValidUserCapacity(it) }
            )
        }

    /** One-shot read; null only when the DataStore read itself fails. */
    suspend fun readOnce(): AlarmPrefs? = runCatching {
        observe().first()
    }.getOrNull()

    /** One-shot read of the persisted evaluator state (null = never saved). */
    suspend fun readAlarmStateOnce(): AlarmState? = runCatching {
        appContext.alarmPrefsDataStore.data.first().let { prefs ->
            val hasAny = prefs[Keys.STATE_CHARGE_FIRED] != null ||
                prefs[Keys.STATE_LOW_FIRED] != null ||
                prefs[Keys.STATE_TEMP_FIRED_AT] != null
            if (!hasAny) return@runCatching null
            AlarmState(
                chargeLimitFired = prefs[Keys.STATE_CHARGE_FIRED] ?: false,
                lowBatteryFired = prefs[Keys.STATE_LOW_FIRED] ?: false,
                tempFiredAtMs = prefs[Keys.STATE_TEMP_FIRED_AT]
                    ?.takeIf { it >= 0L }
            )
        }
    }.getOrNull()

    /** Persists the evaluator state after an evaluation that changed it. */
    suspend fun saveAlarmState(state: AlarmState) {
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.STATE_CHARGE_FIRED] = state.chargeLimitFired
            prefs[Keys.STATE_LOW_FIRED] = state.lowBatteryFired
            prefs[Keys.STATE_TEMP_FIRED_AT] = state.tempFiredAtMs ?: -1L
        }
    }

    suspend fun setChargeLimitEnabled(enabled: Boolean) {
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.CHARGE_LIMIT_ENABLED] = enabled
        }
    }

    suspend fun setChargeLimitPercent(percent: Int) {
        val clean = percent.coerceIn(AlarmPrefs.CHARGE_LIMIT_MIN, AlarmPrefs.CHARGE_LIMIT_MAX)
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.CHARGE_LIMIT_PERCENT] = clean
        }
    }

    suspend fun setLowBatteryEnabled(enabled: Boolean) {
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.LOW_BATTERY_ENABLED] = enabled
        }
    }

    suspend fun setLowBatteryPercent(percent: Int) {
        val clean = percent.coerceIn(AlarmPrefs.LOW_BATTERY_MIN, AlarmPrefs.LOW_BATTERY_MAX)
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.LOW_BATTERY_PERCENT] = clean
        }
    }

    suspend fun setTempAlarmEnabled(enabled: Boolean) {
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.TEMP_ENABLED] = enabled
        }
    }

    suspend fun setTempAlarmCelsius(celsius: Int) {
        val clean = celsius.coerceIn(AlarmPrefs.TEMP_MIN_C, AlarmPrefs.TEMP_MAX_C)
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.TEMP_CELSIUS] = clean
        }
    }

    suspend fun setAlertMode(mode: AlarmAlertMode) {
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.ALERT_MODE] = mode.name
        }
    }

    suspend fun setMorningReportEnabled(enabled: Boolean) {
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.MORNING_REPORT_ENABLED] = enabled
        }
    }

    suspend fun setReportTime(hour: Int, minute: Int) {
        appContext.alarmPrefsDataStore.edit { prefs ->
            prefs[Keys.REPORT_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.REPORT_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    /**
     * Stores the user-entered rated capacity, or clears it when null.
     * An invalid value is ignored (never stored as a bogus rating).
     */
    suspend fun setRatedCapacityMah(mah: Int?) {
        if (mah != null && !DesignCapacityResolver.isValidUserCapacity(mah)) return
        appContext.alarmPrefsDataStore.edit { prefs ->
            if (mah == null) {
                prefs.remove(Keys.RATED_CAPACITY_MAH)
            } else {
                prefs[Keys.RATED_CAPACITY_MAH] = mah
            }
        }
    }
}
