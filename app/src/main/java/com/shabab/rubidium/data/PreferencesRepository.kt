package com.shabab.rubidium.data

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
import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    val preferences: Flow<InstrumentPreferences>
    suspend fun setPack(packId: String)
    suspend fun setPlateStyle(plateStyle: PlateStyle)
    suspend fun setAppearanceMode(mode: AppearanceMode)
    suspend fun setDepthScale(scale: Float)
    suspend fun setRadiusScale(scale: Float)
    suspend fun setReducedMotion(enabled: Boolean)
    suspend fun setHighRefreshRate(enabled: Boolean)
    suspend fun setLivingBackground(mode: LivingBackgroundMode)
    suspend fun setLivingStrength(strength: LivingStrength)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setDensityMode(mode: DensityMode)
    suspend fun setMonitoringRate(rate: SamplingRate)
    suspend fun setTemperatureUnit(unit: TemperatureUnit)
    suspend fun setNetworkSpeedUnit(unit: NetworkSpeedUnit)
    suspend fun setPermissionGranted(kind: AppPermissionKind, granted: Boolean)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setUserName(name: String)
    suspend fun setDeviceNameOverride(name: String)
    suspend fun setSystemUiOverride(name: String)
    suspend fun setSimulatedAvailability(mode: SimulatedAvailability)
    suspend fun setBatteryMonitorEnabled(enabled: Boolean)
    suspend fun setSoundMeterCalibrationOffsetDb(offsetDb: Float)
    /**
     * W6.6 — speed-test provider + disclosure flag. Default no-op bodies so
     * the in-memory test repositories (which do not persist) keep compiling;
     * DataStorePreferencesRepository overrides both with real persistence.
     */
    suspend fun setSpeedTestProviderId(providerId: String) {}
    suspend fun setSpeedTestDisclosureShown(shown: Boolean) {}
    suspend fun recordRecentTool(toolId: String)
    suspend fun resetDefaults()
}
