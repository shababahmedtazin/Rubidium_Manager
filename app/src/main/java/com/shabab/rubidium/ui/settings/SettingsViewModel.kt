package com.shabab.rubidium.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.domain.normalizeUserName
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val preferencesState: ResourceState<InstrumentPreferences> = ResourceState.Loading,
    val showResetDialog: Boolean = false,
    val showResetTestsDialog: Boolean = false,
    val deviceIdentity: DeviceIdentitySnapshot? = null,
    val imeiData: ImeiData = ImeiData()
)

sealed interface SettingsEvent {
    data class ShowMessage(val message: String) : SettingsEvent
}

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val imeiStore: ImeiStore? = null,
    private val testRepository: TestRepository? = null
) : ViewModel() {

    private val showResetDialogFlow = MutableStateFlow(false)
    private val showResetTestsDialogFlow = MutableStateFlow(false)
    private val retryTriggerFlow = MutableStateFlow(0)
    private val _events = MutableSharedFlow<SettingsEvent>()
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val prefsState = retryTriggerFlow.flatMapLatest {
        preferencesRepository.preferences
            .map<InstrumentPreferences, ResourceState<InstrumentPreferences>> { ResourceState.Success(it) }
            .catch { emit(ResourceState.Error(it.message ?: "Failed to read DataStore")) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val identityState = retryTriggerFlow.flatMapLatest {
        deviceIdentityRepository?.observeIdentity() ?: flowOf(null)
    }

    private val imeiFlow = imeiStore?.imeiFlow ?: flowOf(ImeiData())

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsState,
        showResetDialogFlow,
        showResetTestsDialogFlow,
        identityState,
        imeiFlow
    ) { prefs, showReset, showResetTests, identity, imeis ->
        SettingsUiState(
            preferencesState = prefs,
            showResetDialog = showReset,
            showResetTestsDialog = showResetTests,
            deviceIdentity = identity,
            imeiData = imeis
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState()
    )

    fun setUserName(name: String) {
        viewModelScope.launch {
            val clean = normalizeUserName(name)
            preferencesRepository.setUserName(clean)
        }
    }

    fun setDeviceNameOverride(name: String) {
        viewModelScope.launch {
            preferencesRepository.setDeviceNameOverride(name)
            val clean = name.trim()
            _events.emit(
                SettingsEvent.ShowMessage(
                    if (clean.isEmpty()) "Device name set to Auto" else "Device name updated"
                )
            )
        }
    }

    fun setSystemUiOverride(name: String) {
        viewModelScope.launch {
            preferencesRepository.setSystemUiOverride(name)
            val clean = name.trim()
            _events.emit(
                SettingsEvent.ShowMessage(
                    if (clean.isEmpty()) "System UI detection set to Auto" else "System UI updated"
                )
            )
        }
    }

    fun saveImeis(imei1Raw: String, imei2Raw: String) {
        val store = imeiStore ?: return
        viewModelScope.launch {
            val res = store.saveImeis(imei1Raw, imei2Raw)
            if (res.isSuccess) {
                val saved = res.getOrThrow()
                _events.emit(
                    SettingsEvent.ShowMessage(
                        if (saved.hasAny) "IMEI encrypted and saved on device" else "Saved IMEIs cleared"
                    )
                )
            } else {
                _events.emit(
                    SettingsEvent.ShowMessage(
                        res.exceptionOrNull()?.message ?: "Invalid 15-digit IMEI"
                    )
                )
            }
        }
    }

    fun clearImeis() {
        val store = imeiStore ?: return
        viewModelScope.launch {
            store.clearImeis()
            _events.emit(SettingsEvent.ShowMessage("Saved IMEIs cleared"))
        }
    }

    fun setPack(packId: String) {
        viewModelScope.launch {
            preferencesRepository.setPack(packId)
        }
    }

    fun setPlateStyle(plateStyle: PlateStyle) {
        viewModelScope.launch {
            preferencesRepository.setPlateStyle(plateStyle)
        }
    }

    fun setAppearanceMode(mode: AppearanceMode) {
        viewModelScope.launch {
            preferencesRepository.setAppearanceMode(mode)
        }
    }

    fun setLivingBackground(mode: LivingBackgroundMode) {
        viewModelScope.launch {
            preferencesRepository.setLivingBackground(mode)
        }
    }

    fun setLivingStrength(strength: LivingStrength) {
        viewModelScope.launch {
            preferencesRepository.setLivingStrength(strength)
        }
    }

    fun setDepthScale(scale: Float) {
        viewModelScope.launch {
            preferencesRepository.setDepthScale(scale)
        }
    }

    fun setRadiusScale(scale: Float) {
        viewModelScope.launch {
            preferencesRepository.setRadiusScale(scale)
        }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setReducedMotion(enabled)
        }
    }

    fun setHighRefreshRate(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHighRefreshRate(enabled)
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHapticsEnabled(enabled)
        }
    }

    fun setDensityMode(mode: DensityMode) {
        viewModelScope.launch {
            preferencesRepository.setDensityMode(mode)
        }
    }

    fun setMonitoringRate(rate: SamplingRate) {
        viewModelScope.launch {
            preferencesRepository.setMonitoringRate(rate)
            _events.emit(SettingsEvent.ShowMessage("Sampling interval set to ${rate.label}"))
        }
    }

    fun setTemperatureUnit(unit: TemperatureUnit) {
        viewModelScope.launch {
            preferencesRepository.setTemperatureUnit(unit)
        }
    }

    fun setNetworkSpeedUnit(unit: NetworkSpeedUnit) {
        viewModelScope.launch {
            preferencesRepository.setNetworkSpeedUnit(unit)
        }
    }

    fun togglePermission(kind: AppPermissionKind, currentlyGranted: Boolean) {
        val next = !currentlyGranted
        viewModelScope.launch {
            preferencesRepository.setPermissionGranted(kind, next)
            _events.emit(
                SettingsEvent.ShowMessage(
                    if (next) "${kind.title} granted" else "${kind.title} revoked"
                )
            )
        }
    }

    fun grantPermission(kind: AppPermissionKind) {
        viewModelScope.launch {
            preferencesRepository.setPermissionGranted(kind, true)
            _events.emit(SettingsEvent.ShowMessage("${kind.title} granted"))
        }
    }

    fun grantAllPermissions() {
        viewModelScope.launch {
            AppPermissionKind.entries.forEach { kind ->
                preferencesRepository.setPermissionGranted(kind, true)
            }
            _events.emit(SettingsEvent.ShowMessage("All instrument permissions granted"))
        }
    }

    fun setOnboardingCompleted(completed: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setOnboardingCompleted(completed)
        }
    }

    fun setSimulatedAvailability(mode: SimulatedAvailability) {
        viewModelScope.launch {
            preferencesRepository.setSimulatedAvailability(mode)
            _events.emit(SettingsEvent.ShowMessage("Lab availability: ${mode.label}"))
        }
    }

    fun retry() {
        retryTriggerFlow.value += 1
    }

    fun requestReset(show: Boolean) {
        showResetDialogFlow.value = show
    }

    fun confirmReset() {
        showResetDialogFlow.value = false
        viewModelScope.launch {
            preferencesRepository.resetDefaults()
            _events.emit(SettingsEvent.ShowMessage("Instrument preferences restored"))
        }
    }

    fun requestResetTests(show: Boolean) {
        showResetTestsDialogFlow.value = show
    }

    fun confirmResetTests() {
        showResetTestsDialogFlow.value = false
        viewModelScope.launch {
            testRepository?.resetAllResults()
            _events.emit(SettingsEvent.ShowMessage("Hardware test results cleared"))
        }
    }

    class Factory(
        private val preferencesRepository: PreferencesRepository,
        private val deviceIdentityRepository: DeviceIdentityRepository? = null,
        private val imeiStore: ImeiStore? = null,
        private val testRepository: TestRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                preferencesRepository = preferencesRepository,
                deviceIdentityRepository = deviceIdentityRepository,
                imeiStore = imeiStore,
                testRepository = testRepository
            ) as T
        }
    }
}
