package com.shabab.rubidium.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.PermissionGrantAction
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.PermissionRowState
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.buildPermissionRows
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
import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.PrivilegedShell
import com.shabab.rubidium.data.real.imei.ImeiLookupKeys
import com.shabab.rubidium.data.real.imei.ImeiLookupKeysStore
import com.shabab.rubidium.domain.normalizeUserName
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val imeiData: ImeiData = ImeiData(),
    // W10.3 — the user's own lookup-provider keys (IMEI.org).
    val lookupKeys: ImeiLookupKeys = ImeiLookupKeys()
)

sealed interface SettingsEvent {
    data class ShowMessage(val message: String) : SettingsEvent
}

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val imeiStore: ImeiStore? = null,
    private val imeiLookupKeysStore: ImeiLookupKeysStore? = null,
    private val testRepository: TestRepository? = null,
    private val permissionManager: PermissionManager? = null,
    private val usedCheckRepository: UsedCheckRepository? = null,
    private val privilegedShell: PrivilegedShell? = null
) : ViewModel() {

    private val showResetDialogFlow = MutableStateFlow(false)
    private val showResetTestsDialogFlow = MutableStateFlow(false)
    private val retryTriggerFlow = MutableStateFlow(0)
    private val _events = MutableSharedFlow<SettingsEvent>()
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    /**
     * W10.6 — Permissions-center rows with REAL, current status from
     * [PermissionManager] (AppOps / checkSelfPermission /
     * PackageManager). Refreshed by [refreshPermissions] — the
     * Settings screen calls it on ON_RESUME, so revoking a permission
     * in system Settings and coming back updates the rows at once.
     * Without a manager (previews) the rows fall back to the stored
     * preference flags, which are only ever a preview stand-in.
     */
    private val _permissionRows = MutableStateFlow<List<PermissionRowState>>(emptyList())
    val permissionRows: StateFlow<List<PermissionRowState>> = _permissionRows.asStateFlow()

    init {
        refreshPermissions()
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            val manager = permissionManager
            _permissionRows.value = if (manager != null) {
                runCatching { manager.permissionRows() }.getOrElse { emptyList() }
            } else {
                // Preview fallback only (no manager): the stored
                // defaults, never presented as live status.
                val defaults = InstrumentPreferences()
                buildPermissionRows(
                    specialGranted = { kind -> defaults.isPermissionGranted(kind) },
                    runtimeGranted = { false },
                    canInstallUnknownApps = false
                )
            }
        }
    }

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

    private val lookupKeysFlow = imeiLookupKeysStore?.keysFlow ?: flowOf(ImeiLookupKeys())

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsState,
        showResetDialogFlow,
        showResetTestsDialogFlow,
        identityState,
        imeiFlow,
        lookupKeysFlow
    ) { args ->
        // Typed combine overloads only cover 2–5 flows in
        // kotlinx-coroutines 1.10.2 (verified against the published
        // jar: no 6+-flow overload exists), so the 6-flow combine
        // uses the vararg/array form with explicit casts — the same
        // pattern FilesViewModel already uses for its 7-flow combine.
        // The W10.3 note in docs/blockers.md claiming Gradle's
        // coroutines has the overloads was wrong: CI run #4 failed
        // with the identical error.
        @Suppress("UNCHECKED_CAST")
        val prefs = args[0] as ResourceState<InstrumentPreferences>
        val showReset = args[1] as Boolean
        val showResetTests = args[2] as Boolean
        val identity = args[3] as DeviceIdentitySnapshot?
        val imeis = args[4] as ImeiData
        val lookupKeys = args[5] as ImeiLookupKeys
        SettingsUiState(
            preferencesState = prefs,
            showResetDialog = showReset,
            showResetTestsDialog = showResetTests,
            deviceIdentity = identity,
            imeiData = imeis,
            lookupKeys = lookupKeys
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

    /**
     * W10.3 — saves the user's OWN IMEI.org key + service ID for
     * the optional paid blacklist check. Stored encrypted
     * (Keystore AES-GCM); never shipped in the app, never logged.
     * Blank clears that field.
     */
    fun saveLookupKeys(apiKey: String, serviceId: String) {
        val store = imeiLookupKeysStore ?: return
        viewModelScope.launch {
            val res = store.saveKeys(apiKey, serviceId)
            _events.emit(
                SettingsEvent.ShowMessage(
                    res.fold(
                        onSuccess = { keys ->
                            if (keys.hasBlacklistKey) "Lookup key saved — paid blacklist check enabled"
                            else "Lookup key cleared"
                        },
                        onFailure = { "Could not save key (secure storage unavailable)" }
                    )
                )
            )
        }
    }

    fun clearLookupKeys() {
        val store = imeiLookupKeysStore ?: return
        viewModelScope.launch {
            store.clearKeys()
            _events.emit(SettingsEvent.ShowMessage("Lookup keys cleared"))
        }
    }

    /**
     * W2.4 — "Dump identity" debug action (Settings → About →
     * Developer options). Writes identity-dump.json (no IMEI/serial)
     * to the app files dir and toasts its path; pull it with:
     *   adb shell run-as com.shabab.rubidium cat files/identity-dump.json > docs/identity-dump.json
     * Kept by default (Developer options only) — remove only if the
     * owner says so.
     */
    fun dumpIdentity() {
        val repo = deviceIdentityRepository
        viewModelScope.launch {
            if (repo == null) {
                _events.emit(SettingsEvent.ShowMessage("Identity not available"))
                return@launch
            }
            val result = repo.writeIdentityDump()
            _events.emit(
                SettingsEvent.ShowMessage(
                    result.fold(
                        onSuccess = { path -> "Identity dump written: $path" },
                        onFailure = { e -> "Identity dump failed: ${e.message ?: "unknown error"}" }
                    )
                )
            )
        }
    }

    /**
     * W11.1 acceptance check 3 (debug-only): runs `id` in the Shizuku
     * user service and shows the result — expect uid=2000(shell) or
     * 0(root). Gated on BuildConfig.DEBUG: release builds never offer
     * it and this function no-ops there. The result text is shown
     * under the button in Developer options.
     */
    private val _shizukuIdResult = MutableStateFlow<String?>(null)
    val shizukuIdResult: StateFlow<String?> = _shizukuIdResult.asStateFlow()

    fun runShizukuId() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch {
            val shell = privilegedShell
            if (shell == null) {
                _shizukuIdResult.value = "No privileged shell (fake mode)"
                return@launch
            }
            val result = runCatching { shell.exec(AllowedCommand.Debug) }
                .getOrElse { e ->
                    _shizukuIdResult.value = "Failed: ${e.message ?: "unknown error"}"
                    return@launch
                }
            _shizukuIdResult.value = if (result.isSuccess) {
                result.stdout.trim()
            } else {
                "exit=${result.exitCode}: ${result.stderr.trim().take(200)}"
            }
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

    fun setSpeedTestProviderId(providerId: String) {
        viewModelScope.launch {
            preferencesRepository.setSpeedTestProviderId(providerId)
        }
    }

    fun setSpeedTestDisclosureShown(shown: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSpeedTestDisclosureShown(shown)
        }
    }

    /**
     * W10.6 — records the user's choice for a special-access kind in
     * the stored flags (preview fallback / rationale flow). This does
     * NOT grant anything: special access can only be granted in the
     * system Settings screen ([PermissionManager.settingsIntent]) and
     * runtime permissions only through the system request dialog.
     * Screens must open the real grant flow and then call
     * [refreshPermissions]; the stored flag is never shown as status.
     */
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

    /**
     * W10.6 — the system Intent for a grant action that needs one
     * (special access / app settings / install-unknown-apps). Runtime
     * requests return null: the screen launches the permission
     * dialog for those instead.
     */
    fun grantIntent(action: PermissionGrantAction): android.content.Intent? {
        val manager = permissionManager ?: return null
        return when (action) {
            is PermissionGrantAction.SpecialSettings -> manager.settingsIntent(action.kind)
            is PermissionGrantAction.RuntimeRequest -> null
            PermissionGrantAction.AppSettings -> manager.appSettingsIntent()
            PermissionGrantAction.ManageUnknownAppSources -> manager.installUnknownAppsIntent()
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
            // W10.6 — clears the test results (incl. run history, so
            // the Hub LEDs clear) AND the used-check progress, so a
            // reset returns both the test suite and the buying/selling
            // flow to a clean slate.
            testRepository?.resetAllResults()
            usedCheckRepository?.resetRun()
            _events.emit(SettingsEvent.ShowMessage("Hardware test results cleared"))
        }
    }

    class Factory(
        private val preferencesRepository: PreferencesRepository,
        private val deviceIdentityRepository: DeviceIdentityRepository? = null,
        private val imeiStore: ImeiStore? = null,
        private val imeiLookupKeysStore: ImeiLookupKeysStore? = null,
        private val testRepository: TestRepository? = null,
        private val permissionManager: PermissionManager? = null,
        private val usedCheckRepository: UsedCheckRepository? = null,
        private val privilegedShell: PrivilegedShell? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                preferencesRepository = preferencesRepository,
                deviceIdentityRepository = deviceIdentityRepository,
                imeiStore = imeiStore,
                imeiLookupKeysStore = imeiLookupKeysStore,
                testRepository = testRepository,
                permissionManager = permissionManager,
                usedCheckRepository = usedCheckRepository,
                privilegedShell = privilegedShell
            ) as T
        }
    }
}
