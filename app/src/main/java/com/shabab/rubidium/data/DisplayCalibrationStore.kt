package com.shabab.rubidium.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.DisplayCalibration
import com.shabab.rubidium.data.model.DisplayPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.displayCalibrationDataStore: DataStore<Preferences> by
preferencesDataStore(name = "display_calibration_prefs")

/**
 * W4.3 — display calibration profiles, persisted in their own DataStore
 * file so a saved profile survives an app restart (the fake kept it in
 * memory only). The values are preview-only: Android gives apps no API
 * to change system colours, so these numbers only drive the preview card
 * on the Display screen.
 */
class DisplayCalibrationStore(private val context: Context) {

    private object Keys {
        val BRIGHTNESS = floatPreferencesKey("cal_brightness")
        val WARMTH = floatPreferencesKey("cal_warmth")
        val RED_TINT = floatPreferencesKey("cal_red_tint")
        val GREEN_TINT = floatPreferencesKey("cal_green_tint")
        val BLUE_TINT = floatPreferencesKey("cal_blue_tint")
        val SATURATION = floatPreferencesKey("cal_saturation")
        val CONTRAST = floatPreferencesKey("cal_contrast")
        val GAMMA = floatPreferencesKey("cal_gamma")
        val ACTIVE_PRESET = stringPreferencesKey("cal_active_preset")
        val PROFILE_NAME = stringPreferencesKey("cal_profile_name")
        val SAVED_AT = stringPreferencesKey("cal_saved_at")
    }

    val calibration: Flow<DisplayCalibration> =
        context.displayCalibrationDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                val defaults = DisplayCalibration()
                DisplayCalibration(
                    brightness = prefs[Keys.BRIGHTNESS] ?: defaults.brightness,
                    warmth = prefs[Keys.WARMTH] ?: defaults.warmth,
                    redTint = prefs[Keys.RED_TINT] ?: defaults.redTint,
                    greenTint = prefs[Keys.GREEN_TINT] ?: defaults.greenTint,
                    blueTint = prefs[Keys.BLUE_TINT] ?: defaults.blueTint,
                    saturation = prefs[Keys.SATURATION] ?: defaults.saturation,
                    contrast = prefs[Keys.CONTRAST] ?: defaults.contrast,
                    gamma = prefs[Keys.GAMMA] ?: defaults.gamma,
                    activePreset = prefs[Keys.ACTIVE_PRESET]?.let { name ->
                        runCatching { DisplayPreset.valueOf(name) }.getOrNull()
                    } ?: defaults.activePreset,
                    savedProfileName = prefs[Keys.PROFILE_NAME] ?: defaults.savedProfileName,
                    savedAtLabel = prefs[Keys.SAVED_AT] ?: defaults.savedAtLabel
                )
            }

    suspend fun save(calibration: DisplayCalibration) {
        context.displayCalibrationDataStore.edit { prefs ->
            prefs[Keys.BRIGHTNESS] = calibration.brightness
            prefs[Keys.WARMTH] = calibration.warmth
            prefs[Keys.RED_TINT] = calibration.redTint
            prefs[Keys.GREEN_TINT] = calibration.greenTint
            prefs[Keys.BLUE_TINT] = calibration.blueTint
            prefs[Keys.SATURATION] = calibration.saturation
            prefs[Keys.CONTRAST] = calibration.contrast
            prefs[Keys.GAMMA] = calibration.gamma
            prefs[Keys.ACTIVE_PRESET] = calibration.activePreset?.name ?: ""
            prefs[Keys.PROFILE_NAME] = calibration.savedProfileName
            prefs[Keys.SAVED_AT] = calibration.savedAtLabel
        }
    }

    /** "Saved 5 Dec, 18:32" — a real timestamp, not "just now". */
    fun savedAtNowLabel(): String =
        SimpleDateFormat("d MMM, HH:mm", Locale.US).format(Date()).let { "Saved $it" }
}
