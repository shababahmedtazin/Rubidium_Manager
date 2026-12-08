package com.shabab.rubidium.data.real.battery.monitor

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.monitorPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_monitor"
)

/**
 * W9.2 — line keys for the monitor notification.
 *
 * These strings are the single source of truth for line identity in the
 * data layer; the UI enum
 * [com.shabab.rubidium.ui.usedphone.BatteryMonitorMetric] uses the same
 * [key] values, so a stored order round-trips through the settings
 * screen unchanged. Never rename a key: stored orders reference them.
 */
object MonitorLineKey {
    const val ACTIVE_DRAIN = "active_drain"
    const val IDLE_DRAIN = "idle_drain"
    const val SCREEN_ON = "screen_on"
    const val SCREEN_OFF = "screen_off"
    const val AWAKE = "awake"
    const val DEEP_SLEEP = "deep_sleep"
    const val LAST_CHARGED = "last_charged"
    const val CURRENT_AND_POWER = "current_and_power"
    const val TEMPERATURE = "temperature"
    const val TIME_TO_FULL = "time_to_full"

    /** All known keys, in the default compact-line order. */
    val ALL: List<String> = listOf(
        ACTIVE_DRAIN,
        IDLE_DRAIN,
        SCREEN_ON,
        SCREEN_OFF,
        AWAKE,
        DEEP_SLEEP,
        LAST_CHARGED,
        CURRENT_AND_POWER,
        TEMPERATURE,
        TIME_TO_FULL
    )

    /** Lines enabled on first run (matches the settings screen defaults). */
    val DEFAULT_ENABLED: Set<String> = setOf(ACTIVE_DRAIN, IDLE_DRAIN, SCREEN_ON)
}

/** Status-bar icon metric. Names match the UI `StatusBarIconChoice`. */
enum class MonitorIconMode {
    LEVEL,
    CURRENT,
    TEMPERATURE,
    POWER
}

/**
 * W9.2 — persisted battery-monitor notification preferences.
 *
 * The master on/off flag is deliberately NOT here: it already lives in
 * the instrument prefs (`batteryMonitorEnabled`, owned by
 * [com.shabab.rubidium.data.service.BatteryMonitorController]) and a
 * second flag would drift from it. This store holds only the
 * notification's content and behaviour.
 */
data class MonitorPrefs(
    /** User's compact-line order (every known key, each exactly once). */
    val lineOrder: List<String> = MonitorLineKey.ALL,
    /** Lines shown in the notification (subset of [lineOrder]). */
    val enabledLines: Set<String> = MonitorLineKey.DEFAULT_ENABLED,
    /** Update interval in seconds; one of 30, 60, 300. */
    val intervalSec: Int = 60,
    val iconMode: MonitorIconMode = MonitorIconMode.LEVEL,
    val showOnLock: Boolean = true,
    val startOnBoot: Boolean = false
) {
    companion object {
        val INTERVAL_CHOICES_SEC: Set<Int> = setOf(30, 60, 300)
    }
}

class MonitorPrefsStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val LINE_ORDER = stringPreferencesKey("monitor_line_order")
        val ENABLED_LINES = stringPreferencesKey("monitor_enabled_lines")
        val INTERVAL_SEC = intPreferencesKey("monitor_interval_sec")
        val ICON_MODE = stringPreferencesKey("monitor_icon_mode")
        val SHOW_ON_LOCK = booleanPreferencesKey("monitor_show_on_lock")
        val START_ON_BOOT = booleanPreferencesKey("monitor_start_on_boot")
    }

    fun observe(): Flow<MonitorPrefs> =
        appContext.monitorPrefsDataStore.data.map { prefs ->
            MonitorPrefs(
                lineOrder = parseLineOrder(prefs[Keys.LINE_ORDER]),
                enabledLines = parseEnabledLines(prefs[Keys.ENABLED_LINES]),
                intervalSec = (prefs[Keys.INTERVAL_SEC] ?: 60)
                    .takeIf { it in MonitorPrefs.INTERVAL_CHOICES_SEC } ?: 60,
                iconMode = runCatching {
                    MonitorIconMode.valueOf(
                        prefs[Keys.ICON_MODE] ?: MonitorIconMode.LEVEL.name
                    )
                }.getOrDefault(MonitorIconMode.LEVEL),
                showOnLock = prefs[Keys.SHOW_ON_LOCK] ?: true,
                startOnBoot = prefs[Keys.START_ON_BOOT] ?: false
            )
        }

    /** One-shot read; null only when the DataStore read itself fails. */
    suspend fun readOnce(): MonitorPrefs? = runCatching {
        observe().first()
    }.getOrNull()

    suspend fun setLineOrder(order: List<String>) {
        val clean = cleanOrder(order)
        appContext.monitorPrefsDataStore.edit { prefs ->
            prefs[Keys.LINE_ORDER] = clean.joinToString(",")
        }
    }

    suspend fun setEnabledLines(enabled: Set<String>) {
        val clean = enabled.intersect(MonitorLineKey.ALL.toSet())
        appContext.monitorPrefsDataStore.edit { prefs ->
            prefs[Keys.ENABLED_LINES] = clean.sortedBy { MonitorLineKey.ALL.indexOf(it) }
                .joinToString(",")
        }
    }

    suspend fun setIntervalSec(intervalSec: Int) {
        val clean = intervalSec.takeIf { it in MonitorPrefs.INTERVAL_CHOICES_SEC } ?: 60
        appContext.monitorPrefsDataStore.edit { prefs ->
            prefs[Keys.INTERVAL_SEC] = clean
        }
    }

    suspend fun setIconMode(mode: MonitorIconMode) {
        appContext.monitorPrefsDataStore.edit { prefs ->
            prefs[Keys.ICON_MODE] = mode.name
        }
    }

    suspend fun setShowOnLock(show: Boolean) {
        appContext.monitorPrefsDataStore.edit { prefs ->
            prefs[Keys.SHOW_ON_LOCK] = show
        }
    }

    suspend fun setStartOnBoot(start: Boolean) {
        appContext.monitorPrefsDataStore.edit { prefs ->
            prefs[Keys.START_ON_BOOT] = start
        }
    }

    /**
     * Stored order, keeping only known keys in stored order and appending
     * any known key the stored value lacks (a corrupt store or a key added
     * by a later version must never drop a row from the drag list).
     * A missing key means "never set": the default order.
     */
    internal fun parseLineOrder(raw: String?): List<String> =
        Companion.parseLineOrder(raw)

    /**
     * A missing key means "never set": the default enabled set. A present
     * (even empty) value is the user's choice — including all-off.
     */
    internal fun parseEnabledLines(raw: String?): Set<String> =
        Companion.parseEnabledLines(raw)

    private fun cleanOrder(order: List<String>): List<String> = parseLineOrder(
        order.joinToString(",")
    )

    companion object {
        fun parseLineOrder(raw: String?): List<String> {
            if (raw == null) return MonitorLineKey.ALL
            val stored = raw.split(",").map { it.trim() }
                .filter { it.isNotEmpty() && it in MonitorLineKey.ALL }
                .distinct()
            return stored + (MonitorLineKey.ALL - stored.toSet())
        }

        fun parseEnabledLines(raw: String?): Set<String> {
            if (raw == null) return MonitorLineKey.DEFAULT_ENABLED
            return raw.split(",").map { it.trim() }
                .filter { it.isNotEmpty() && it in MonitorLineKey.ALL }
                .toSet()
        }
    }
}
