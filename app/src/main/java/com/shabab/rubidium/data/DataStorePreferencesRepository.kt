package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.domain.normalizeUserName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.instrumentDataStore: DataStore<Preferences> by preferencesDataStore(name = "rubidium_instrument_prefs")

class DataStorePreferencesRepository(
    private val context: Context
) : PreferencesRepository {

    private object Keys {
        val PACK_ID = stringPreferencesKey("theme_pack_id")
        val LEGACY_PALETTE = stringPreferencesKey("palette_id")
        val PLATE_STYLE = stringPreferencesKey("plate_style")
        val APPEARANCE = stringPreferencesKey("appearance_mode")
        val DEPTH_SCALE = floatPreferencesKey("depth_scale")
        val RADIUS_SCALE = floatPreferencesKey("radius_scale")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val HIGH_REFRESH_RATE = booleanPreferencesKey("high_refresh_rate")
        val LIVING_BACKGROUND = stringPreferencesKey("living_background_mode")
        val LIVING_STRENGTH = stringPreferencesKey("living_strength")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val DENSITY = stringPreferencesKey("density_mode")
        val MONITORING_RATE = stringPreferencesKey("monitoring_rate")
        val TEMP_UNIT = stringPreferencesKey("temp_unit")
        val NET_UNIT = stringPreferencesKey("net_unit")
        val PERM_USAGE = booleanPreferencesKey("perm_usage_access")
        val PERM_FILES = booleanPreferencesKey("perm_all_files")
        val PERM_NOTIF = booleanPreferencesKey("perm_notifications")
        val PERM_WRITE = booleanPreferencesKey("perm_write_settings")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        val USER_NAME = stringPreferencesKey("user_name")
        val DEVICE_NAME_OVERRIDE = stringPreferencesKey("device_name_override")
        val SYSTEM_UI_OVERRIDE = stringPreferencesKey("system_ui_override")
        val SIMULATED_AVAILABILITY = stringPreferencesKey("simulated_availability")
        val BATTERY_MONITOR_ENABLED = booleanPreferencesKey("battery_monitor_enabled")
        val SOUND_METER_CALIBRATION_OFFSET_DB = floatPreferencesKey("sound_meter_calibration_offset_db")
        val SPEED_TEST_PROVIDER_ID = stringPreferencesKey("speed_test_provider_id")
        val SPEED_TEST_DISCLOSURE_SHOWN = booleanPreferencesKey("speed_test_disclosure_shown")
        val RECENT_TOOL_IDS = stringPreferencesKey("recent_tool_ids")
    }

    override val preferences: Flow<InstrumentPreferences> = context.instrumentDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            val rawPack = prefs[Keys.PACK_ID] ?: prefs[Keys.LEGACY_PALETTE]
            val packId = ThemePackIds.normalize(rawPack)
            val plateStyle = prefs[Keys.PLATE_STYLE]?.let { id ->
                runCatching { PlateStyle.valueOf(id) }.getOrNull()
            } ?: PlateStyle.PACK_DEFAULT
            val appearance = prefs[Keys.APPEARANCE]?.let { id ->
                runCatching { AppearanceMode.valueOf(id) }.getOrNull()
            } ?: AppearanceMode.SYSTEM
            val density = prefs[Keys.DENSITY]?.let { id ->
                runCatching { DensityMode.valueOf(id) }.getOrNull()
            } ?: DensityMode.COMFORTABLE
            val rate = prefs[Keys.MONITORING_RATE]?.let { id ->
                runCatching { SamplingRate.valueOf(id) }.getOrNull()
            } ?: SamplingRate.S_1
            val tempUnit = prefs[Keys.TEMP_UNIT]?.let { id ->
                runCatching { TemperatureUnit.valueOf(id) }.getOrNull()
            } ?: TemperatureUnit.CELSIUS
            val netUnit = prefs[Keys.NET_UNIT]?.let { id ->
                runCatching { NetworkSpeedUnit.valueOf(id) }.getOrNull()
            } ?: NetworkSpeedUnit.MB_PER_SEC

            val livingBackground = prefs[Keys.LIVING_BACKGROUND]?.let { id ->
                runCatching { LivingBackgroundMode.valueOf(id) }.getOrNull()
            } ?: LivingBackgroundMode.ON
            val livingStrength = prefs[Keys.LIVING_STRENGTH]?.let { id ->
                runCatching { LivingStrength.valueOf(id) }.getOrNull()
            } ?: LivingStrength.SUBTLE

            val simulatedAvailability = prefs[Keys.SIMULATED_AVAILABILITY]?.let { id ->
                runCatching { SimulatedAvailability.valueOf(id) }.getOrNull()
            } ?: SimulatedAvailability.AVAILABLE

            InstrumentPreferences(
                packId = packId,
                plateStyle = plateStyle,
                appearanceMode = appearance,
                depthScale = (prefs[Keys.DEPTH_SCALE] ?: 1.0f).coerceIn(0.4f, 1.6f),
                radiusScale = (prefs[Keys.RADIUS_SCALE] ?: 1.0f).coerceIn(0.8f, 1.2f),
                reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
                highRefreshRate = prefs[Keys.HIGH_REFRESH_RATE] ?: true,
                livingBackground = livingBackground,
                livingStrength = livingStrength,
                hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
                densityMode = density,
                monitoringRate = rate,
                temperatureUnit = tempUnit,
                networkSpeedUnit = netUnit,
                permUsageAccess = prefs[Keys.PERM_USAGE] ?: true,
                permAllFiles = prefs[Keys.PERM_FILES] ?: true,
                permNotifications = prefs[Keys.PERM_NOTIF] ?: false,
                permWriteSettings = prefs[Keys.PERM_WRITE] ?: false,
                onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
                userName = normalizeUserName(prefs[Keys.USER_NAME].orEmpty()),
                deviceNameOverride = prefs[Keys.DEVICE_NAME_OVERRIDE].orEmpty().trim().take(40),
                systemUiOverride = prefs[Keys.SYSTEM_UI_OVERRIDE].orEmpty().trim().take(40),
                simulatedAvailability = simulatedAvailability,
                batteryMonitorEnabled = prefs[Keys.BATTERY_MONITOR_ENABLED] ?: false,
                soundMeterCalibrationOffsetDb =
                    (prefs[Keys.SOUND_METER_CALIBRATION_OFFSET_DB] ?: 0f).coerceIn(-20f, 20f),
                speedTestProviderId = normalizeSpeedTestProviderId(prefs[Keys.SPEED_TEST_PROVIDER_ID]),
                speedTestDisclosureShown = prefs[Keys.SPEED_TEST_DISCLOSURE_SHOWN] ?: false,
                recentToolIds = prefs[Keys.RECENT_TOOL_IDS]
                    .orEmpty()
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .take(5)
            )
        }

    override suspend fun setPack(packId: String) {
        val normalized = ThemePackIds.normalize(packId)
        context.instrumentDataStore.edit {
            it[Keys.PACK_ID] = normalized
            it.remove(Keys.LEGACY_PALETTE)
        }
    }

    override suspend fun setPlateStyle(plateStyle: PlateStyle) {
        context.instrumentDataStore.edit { it[Keys.PLATE_STYLE] = plateStyle.name }
    }

    override suspend fun setAppearanceMode(mode: AppearanceMode) {
        context.instrumentDataStore.edit { it[Keys.APPEARANCE] = mode.name }
    }

    override suspend fun setDepthScale(scale: Float) {
        context.instrumentDataStore.edit { it[Keys.DEPTH_SCALE] = scale.coerceIn(0.4f, 1.6f) }
    }

    override suspend fun setRadiusScale(scale: Float) {
        context.instrumentDataStore.edit { it[Keys.RADIUS_SCALE] = scale.coerceIn(0.8f, 1.2f) }
    }

    override suspend fun setReducedMotion(enabled: Boolean) {
        context.instrumentDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    override suspend fun setHighRefreshRate(enabled: Boolean) {
        context.instrumentDataStore.edit { it[Keys.HIGH_REFRESH_RATE] = enabled }
    }

    override suspend fun setLivingBackground(mode: LivingBackgroundMode) {
        context.instrumentDataStore.edit { it[Keys.LIVING_BACKGROUND] = mode.name }
    }

    override suspend fun setLivingStrength(strength: LivingStrength) {
        context.instrumentDataStore.edit { it[Keys.LIVING_STRENGTH] = strength.name }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        context.instrumentDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    override suspend fun setDensityMode(mode: DensityMode) {
        context.instrumentDataStore.edit { it[Keys.DENSITY] = mode.name }
    }

    override suspend fun setMonitoringRate(rate: SamplingRate) {
        context.instrumentDataStore.edit { it[Keys.MONITORING_RATE] = rate.name }
    }

    override suspend fun setTemperatureUnit(unit: TemperatureUnit) {
        context.instrumentDataStore.edit { it[Keys.TEMP_UNIT] = unit.name }
    }

    override suspend fun setNetworkSpeedUnit(unit: NetworkSpeedUnit) {
        context.instrumentDataStore.edit { it[Keys.NET_UNIT] = unit.name }
    }

    override suspend fun setPermissionGranted(kind: AppPermissionKind, granted: Boolean) {
        context.instrumentDataStore.edit { prefs ->
            when (kind) {
                AppPermissionKind.USAGE_ACCESS -> prefs[Keys.PERM_USAGE] = granted
                AppPermissionKind.ALL_FILES -> prefs[Keys.PERM_FILES] = granted
                AppPermissionKind.NOTIFICATIONS -> prefs[Keys.PERM_NOTIF] = granted
                AppPermissionKind.WRITE_SETTINGS -> prefs[Keys.PERM_WRITE] = granted
            }
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        context.instrumentDataStore.edit { it[Keys.ONBOARDING_DONE] = completed }
    }

    override suspend fun setUserName(name: String) {
        val clean = normalizeUserName(name)
        context.instrumentDataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(Keys.USER_NAME) else prefs[Keys.USER_NAME] = clean
        }
    }

    override suspend fun setDeviceNameOverride(name: String) {
        val clean = name.trim().take(40)
        context.instrumentDataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(Keys.DEVICE_NAME_OVERRIDE) else prefs[Keys.DEVICE_NAME_OVERRIDE] = clean
        }
    }

    override suspend fun setSystemUiOverride(name: String) {
        val clean = name.trim().take(40)
        context.instrumentDataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(Keys.SYSTEM_UI_OVERRIDE) else prefs[Keys.SYSTEM_UI_OVERRIDE] = clean
        }
    }

    override suspend fun setSimulatedAvailability(mode: SimulatedAvailability) {
        context.instrumentDataStore.edit { it[Keys.SIMULATED_AVAILABILITY] = mode.name }
    }

    override suspend fun setBatteryMonitorEnabled(enabled: Boolean) {
        context.instrumentDataStore.edit { it[Keys.BATTERY_MONITOR_ENABLED] = enabled }
    }

    override suspend fun setSoundMeterCalibrationOffsetDb(offsetDb: Float) {
        context.instrumentDataStore.edit {
            it[Keys.SOUND_METER_CALIBRATION_OFFSET_DB] = offsetDb.coerceIn(-20f, 20f)
        }
    }

    override suspend fun setSpeedTestProviderId(providerId: String) {
        context.instrumentDataStore.edit {
            it[Keys.SPEED_TEST_PROVIDER_ID] = normalizeSpeedTestProviderId(providerId)
        }
    }

    /** Unknown or missing stored ids fall back to NDT7 (the default provider). */
    private fun normalizeSpeedTestProviderId(id: String?): String =
        if (id == "ndt7" || id == "cloudflare") id else "ndt7"

    override suspend fun setSpeedTestDisclosureShown(shown: Boolean) {
        context.instrumentDataStore.edit {
            it[Keys.SPEED_TEST_DISCLOSURE_SHOWN] = shown
        }
    }

    override suspend fun recordRecentTool(toolId: String) {
        val clean = toolId.trim()
        if (clean.isEmpty()) return
        context.instrumentDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_TOOL_IDS]
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != clean }
            val updated = (listOf(clean) + current).take(5)
            prefs[Keys.RECENT_TOOL_IDS] = updated.joinToString(",")
        }
    }

    override suspend fun resetDefaults() {
        context.instrumentDataStore.edit { prefs ->
            val keepOnboarding = prefs[Keys.ONBOARDING_DONE] ?: true
            val keepUserName = prefs[Keys.USER_NAME]
            prefs.clear()
            prefs[Keys.ONBOARDING_DONE] = keepOnboarding
            if (!keepUserName.isNullOrBlank()) prefs[Keys.USER_NAME] = keepUserName
        }
    }
}
