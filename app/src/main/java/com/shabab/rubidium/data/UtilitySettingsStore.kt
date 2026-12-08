package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.utilitySettingsDataStore: DataStore<Preferences> by
preferencesDataStore(name = "utility_settings_prefs")

/**
 * W4.6 — per-tool utility settings, persisted in their own DataStore
 * file so they survive an app restart. No data leaves the device.
 *
 * - Bubble level zero offsets, per screen orientation (portrait /
 *   landscape have different natural rests).
 * - Altimeter sea-level reference pressure (default 1013.25 hPa).
 */
data class UtilitySettings(
    val bubbleOffsetPortraitX: Float = 0f,
    val bubbleOffsetPortraitY: Float = 0f,
    val bubbleOffsetLandscapeX: Float = 0f,
    val bubbleOffsetLandscapeY: Float = 0f,
    val altimeterSeaLevelHpa: Float = 1013.25f
)

class UtilitySettingsStore(private val context: Context) {

    private object Keys {
        val BUBBLE_PORTRAIT_X = floatPreferencesKey("bubble_portrait_x")
        val BUBBLE_PORTRAIT_Y = floatPreferencesKey("bubble_portrait_y")
        val BUBBLE_LANDSCAPE_X = floatPreferencesKey("bubble_landscape_x")
        val BUBBLE_LANDSCAPE_Y = floatPreferencesKey("bubble_landscape_y")
        val ALTIMETER_SEA_LEVEL = floatPreferencesKey("altimeter_sea_level_hpa")
    }

    val settings: Flow<UtilitySettings> =
        context.utilitySettingsDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                UtilitySettings(
                    bubbleOffsetPortraitX = prefs[Keys.BUBBLE_PORTRAIT_X] ?: 0f,
                    bubbleOffsetPortraitY = prefs[Keys.BUBBLE_PORTRAIT_Y] ?: 0f,
                    bubbleOffsetLandscapeX = prefs[Keys.BUBBLE_LANDSCAPE_X] ?: 0f,
                    bubbleOffsetLandscapeY = prefs[Keys.BUBBLE_LANDSCAPE_Y] ?: 0f,
                    altimeterSeaLevelHpa = prefs[Keys.ALTIMETER_SEA_LEVEL] ?: 1013.25f
                )
            }

    suspend fun saveBubbleOffset(portrait: Boolean, xDeg: Float, yDeg: Float) {
        context.utilitySettingsDataStore.edit { prefs ->
            if (portrait) {
                prefs[Keys.BUBBLE_PORTRAIT_X] = xDeg
                prefs[Keys.BUBBLE_PORTRAIT_Y] = yDeg
            } else {
                prefs[Keys.BUBBLE_LANDSCAPE_X] = xDeg
                prefs[Keys.BUBBLE_LANDSCAPE_Y] = yDeg
            }
        }
    }

    suspend fun saveAltimeterSeaLevel(hpa: Float) {
        context.utilitySettingsDataStore.edit { prefs ->
            prefs[Keys.ALTIMETER_SEA_LEVEL] = hpa
        }
    }
}
