package com.shabab.rubidium.ui.lab

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.fake.FakeLabCatalog
import com.shabab.rubidium.data.model.BatteryChargerType
import com.shabab.rubidium.data.model.BatteryHealthSnapshot
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.DeviceInfoSnapshot
import com.shabab.rubidium.data.model.DeviceInfoTab
import com.shabab.rubidium.data.model.DisplayCalibration
import com.shabab.rubidium.data.model.DisplayPanelInfo
import com.shabab.rubidium.data.model.DisplayPreset
import com.shabab.rubidium.data.model.DisplayTestPattern
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SensorRate
import com.shabab.rubidium.data.model.SensorReading
import com.shabab.rubidium.data.model.SensorTestStatus
import com.shabab.rubidium.data.model.SystemBrightnessState
import com.shabab.rubidium.data.real.battery.health.RealBatteryHealthRepository
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DeviceInfoUiState(
    val selectedTab: DeviceInfoTab = DeviceInfoTab.SOC,
    val infoState: ResourceState<DeviceInfoSnapshot> = ResourceState.Loading,
    val realIdentity: DeviceIdentitySnapshot? = null,
    val detectedMarketingName: String = "",
    val effectiveDeviceTitle: String = "Device",
    val deviceNameOverride: String = "",
    val systemUiOverride: String = "",
    val imeiData: ImeiData = ImeiData(),
    val revealSensitiveIdentifiers: Boolean = false,
    val isVaultEncrypted: Boolean = false
)

class DeviceInfoViewModel(
    private val hardwareRepository: HardwareRepository,
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val preferencesRepository: PreferencesRepository? = null,
    private val imeiStore: ImeiStore? = null
) : ViewModel() {
    private val selectedTab = MutableStateFlow(DeviceInfoTab.SOC)
    private val refreshTrigger = MutableStateFlow(0)
    private val revealSensitive = MutableStateFlow(false)
    private var revealAutoHideJob: Job? = null
    private var clipboardClearJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val infoFlow = refreshTrigger.flatMapLatest {
        hardwareRepository.observeDeviceInfo()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val identityFlow = refreshTrigger.flatMapLatest {
        deviceIdentityRepository?.observeIdentity() ?: flowOf(null)
    }

    private val prefsFlow = preferencesRepository?.preferences ?: flowOf(InstrumentPreferences())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val imeiFlow = refreshTrigger.flatMapLatest {
        imeiStore?.imeiFlow ?: flowOf(ImeiData())
    }

    private val configMetaFlow = combine(
        revealSensitive,
        prefsFlow,
        imeiFlow
    ) { revealed, prefs, imeis ->
        Triple(revealed, prefs, imeis)
    }

    val uiState: StateFlow<DeviceInfoUiState> = combine(
        selectedTab,
        infoFlow,
        identityFlow,
        configMetaFlow
    ) { tab, info, realId, meta ->
        val (revealed, prefs, storeImeis) = meta
        val detectedName = realId?.marketingName?.takeIf { it.isNotBlank() }
            ?: Build.MODEL.orEmpty().ifBlank { "Device" }
        val effectiveName = prefs.deviceNameOverride.trim().ifBlank { detectedName }
        val effectiveRealId = realId?.let { id ->
            val effectiveUi = prefs.systemUiOverride.trim().ifBlank { id.systemUi }
            val updatedSystemSpecs = id.systemSpecs.map { spec ->
                when (spec.id) {
                    "real_sys_marketing" -> spec.copy(value = effectiveName)
                    "real_sys_ui" -> spec.copy(value = effectiveUi)
                    else -> spec
                }
            }
            id.copy(
                modelHeadline = effectiveName,
                marketingName = effectiveName,
                systemUi = effectiveUi,
                systemSpecs = updatedSystemSpecs
            )
        }

        val resolvedImeis = if (imeiStore != null) {
            storeImeis
        } else {
            val ids = realId?.protectedIdentifiers.orEmpty()
            ImeiData(
                imei1 = ids.firstOrNull { it.id == "id_imei_1" }?.unmaskedValue.orEmpty(),
                imei2 = ids.firstOrNull { it.id == "id_imei_2" }?.unmaskedValue.orEmpty()
            )
        }

        val mergedInfo = if (effectiveRealId != null && info is ResourceState.Success) {
            val base = info.data
            val mergedTabs = base.specsByTab.toMutableMap()
            if (effectiveRealId.socSpecs.isNotEmpty()) {
                mergedTabs[DeviceInfoTab.SOC] = effectiveRealId.socSpecs
            }
            if (effectiveRealId.memorySpecs.isNotEmpty()) {
                mergedTabs[DeviceInfoTab.MEMORY] = effectiveRealId.memorySpecs
            }
            if (effectiveRealId.batterySpecs.isNotEmpty()) {
                mergedTabs[DeviceInfoTab.BATTERY] = effectiveRealId.batterySpecs
            }
            if (effectiveRealId.systemSpecs.isNotEmpty()) {
                mergedTabs[DeviceInfoTab.SYSTEM] = effectiveRealId.systemSpecs
            }
            ResourceState.Success(
                base.copy(
                    socName = effectiveRealId.modelHeadline,
                    socSubtitle = effectiveRealId.socSummary.ifBlank { base.socSubtitle },
                    specsByTab = mergedTabs
                )
            )
        } else {
            info
        }
        DeviceInfoUiState(
            selectedTab = tab,
            infoState = mergedInfo,
            realIdentity = effectiveRealId,
            detectedMarketingName = detectedName,
            effectiveDeviceTitle = effectiveName,
            deviceNameOverride = prefs.deviceNameOverride,
            systemUiOverride = prefs.systemUiOverride,
            imeiData = resolvedImeis,
            revealSensitiveIdentifiers = revealed,
            isVaultEncrypted = deviceIdentityRepository?.isEncryptedAtRest() ?: false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = DeviceInfoUiState()
    )

    fun selectTab(tab: DeviceInfoTab) {
        selectedTab.value = tab
    }

    fun toggleSensitiveIdentifiers() {
        val next = !revealSensitive.value
        revealSensitive.value = next
        revealAutoHideJob?.cancel()
        if (next) {
            revealAutoHideJob = viewModelScope.launch {
                delay(IMEI_REVEAL_TIMEOUT_MS)
                revealSensitive.value = false
            }
        }
    }

    fun maskSensitiveIdentifiers() {
        revealAutoHideJob?.cancel()
        revealSensitive.value = false
    }

    fun setDeviceNameOverride(overrideName: String) {
        val repo = preferencesRepository ?: return
        viewModelScope.launch {
            repo.setDeviceNameOverride(overrideName)
        }
    }

    fun saveImeis(imei1Raw: String, imei2Raw: String, onResult: (Boolean, String) -> Unit) {
        val store = imeiStore
        if (store == null) {
            onResult(false, "Secure IMEI storage unavailable")
            return
        }
        viewModelScope.launch {
            val result = store.saveImeis(imei1Raw, imei2Raw)
            if (result.isSuccess) {
                runCatching { deviceIdentityRepository?.refreshSnapshot() }
                refreshTrigger.value += 1
                val saved = result.getOrThrow()
                onResult(
                    true,
                    if (saved.hasAny) "IMEI encrypted and saved on device" else "Saved IMEIs cleared"
                )
            } else {
                onResult(false, result.exceptionOrNull()?.message ?: "Invalid 15-digit IMEI")
            }
        }
    }

    fun copySensitiveClipboard(context: Context, label: String, value: String) {
        val appCtx = context.applicationContext
        val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, value).apply {
            val flagKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                "android.content.extra.IS_SENSITIVE"
            }
            description.extras = PersistableBundle().apply {
                putBoolean(flagKey, true)
            }
        }
        cm.setPrimaryClip(clip)
        clipboardClearJob?.cancel()
        clipboardClearJob = viewModelScope.launch {
            delay(CLIPBOARD_CLEAR_DELAY_MS)
            val activeText = runCatching {
                cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            }.getOrNull()
            if (activeText == value) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        cm.clearPrimaryClip()
                    } else {
                        cm.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            }
        }
    }

    fun buildAboutReport(includeImei: Boolean): String {
        val state = uiState.value
        val id = state.realIdentity
        val imeis = state.imeiData
        return buildString {
            appendLine("=== ${state.effectiveDeviceTitle} — About Device ===")
            appendLine()
            appendLine("[Identity]")
            appendLine("Marketing name: ${state.effectiveDeviceTitle}")
            appendLine("Model code: ${id?.modelCode?.ifBlank { "—" } ?: "—"}")
            appendLine("Codename: ${id?.codename?.ifBlank { "—" } ?: "—"}")
            appendLine("Brand: ${id?.brandName?.ifBlank { "—" } ?: "—"}")
            appendLine("Manufacturer: ${id?.manufacturerName?.ifBlank { "—" } ?: "—"}")
            appendLine()
            appendLine("[Software]")
            val androidText = if (id != null && id.androidRelease.isNotBlank() && id.androidSdkInt > 0) {
                "Android ${id.androidRelease} · API ${id.androidSdkInt}"
            } else "—"
            appendLine("Android: $androidText")
            appendLine("System UI: ${id?.systemUi?.ifBlank { "—" } ?: "—"}")
            appendLine("Security patch: ${id?.securityPatch?.ifBlank { "—" } ?: "—"}")
            appendLine("Kernel: ${id?.kernelVersion?.ifBlank { "—" } ?: "—"}")
            appendLine("Google Play services: ${id?.googlePlayServicesVersion?.ifBlank { "—" } ?: "—"}")
            appendLine()
            appendLine("[Build]")
            appendLine("Build number: ${id?.buildNumber?.ifBlank { "—" } ?: "—"}")
            appendLine("Build ID: ${id?.buildId?.ifBlank { "—" } ?: "—"}")
            appendLine("Incremental: ${id?.incremental?.ifBlank { "—" } ?: "—"}")
            appendLine("Fingerprint: ${id?.fingerprint?.ifBlank { "—" } ?: "—"}")
            val typeTags = if (id != null && (id.buildType.isNotBlank() || id.buildTags.isNotBlank())) {
                "${id.buildType} · ${id.buildTags}"
            } else "—"
            appendLine("Type / Tags: $typeTags")
            appendLine("Build date: ${id?.buildDateFormatted?.ifBlank { "—" } ?: "—"}")
            appendLine("Bootloader: ${id?.bootloader?.ifBlank { "—" } ?: "—"}")
            appendLine("Baseband: ${id?.basebandVersion?.ifBlank { "—" } ?: "—"}")
            appendLine("Treble: ${id?.trebleStatus?.ifBlank { "—" } ?: "—"}")
            appendLine("A/B: ${id?.abPartitions?.ifBlank { "—" } ?: "—"}")
            appendLine()
            appendLine("[Hardware]")
            appendLine("Chipset: ${id?.chipset?.ifBlank { "—" } ?: "—"}")
            appendLine("ABIs: ${id?.supportedAbis?.ifBlank { "—" } ?: "—"}")
            val ramText = if (id != null && id.ramTotalBytes > 0L) {
                "${Formatters.formatBytes(id.ramTotalBytes)} usable · ${id.ramVariantGb} GB variant (Estimated)"
            } else "—"
            val romText = if (id != null && id.storageTotalBytes > 0L) {
                "${Formatters.formatBytes(id.storageTotalBytes)} usable · ${id.romVariantGb} GB variant (Estimated)"
            } else "—"
            val uptimeText = if (id != null && id.uptimeMillis > 0L) {
                RealDeviceIdentityRepository.formatUptime(id.uptimeMillis)
            } else "—"
            appendLine("RAM: $ramText")
            appendLine("Storage: $romText")
            appendLine("Uptime: $uptimeText")
            appendLine()
            appendLine("[Security]")
            if (includeImei && imeis.hasAny) {
                if (imeis.imei1.isNotEmpty()) appendLine("IMEI 1: ${imeis.imei1}")
                if (imeis.imei2.isNotEmpty()) appendLine("IMEI 2: ${imeis.imei2}")
            } else {
                appendLine("IMEI: Excluded from report")
            }
            appendLine("Serial: Not available to apps on Android 10+")
        }.trimEnd()
    }

    fun retry() {
        viewModelScope.launch {
            hardwareRepository.refresh(simulateError = false)
            runCatching { deviceIdentityRepository?.refreshSnapshot() }
            refreshTrigger.value += 1
        }
    }

    fun simulateError() {
        viewModelScope.launch {
            hardwareRepository.refresh(simulateError = true)
        }
    }

    class Factory(
        private val repo: HardwareRepository,
        private val deviceIdentityRepository: DeviceIdentityRepository? = null,
        private val preferencesRepository: PreferencesRepository? = null,
        private val imeiStore: ImeiStore? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            DeviceInfoViewModel(repo, deviceIdentityRepository, preferencesRepository, imeiStore) as T
    }

    companion object {
        const val IMEI_REVEAL_TIMEOUT_MS = 15_000L
        const val CLIPBOARD_CLEAR_DELAY_MS = 60_000L
    }
}

class BatteryViewModel(
    private val hardwareRepository: HardwareRepository,
    private val preferencesRepository: PreferencesRepository? = null,
    private val healthRepository: RealBatteryHealthRepository? = null
) : ViewModel() {
    private val refreshTrigger = MutableStateFlow(0)
    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private var forceNextUpdate = true

    /**
     * W9.3 — session-estimated health for the module's Health rows
     * (same repository instance the Health screen uses). Null while
     * no health repository is wired; the screen then falls back to the
     * sysfs telemetry values.
     */
    val healthState: StateFlow<ResourceState<BatteryHealthSnapshot>?> =
        if (healthRepository != null) {
            healthRepository.observeBatteryHealth()
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5000L),
                    initialValue = ResourceState.Loading
                )
        } else {
            MutableStateFlow(null)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    val telemetryState: StateFlow<ResourceState<BatteryTelemetry>> = refreshTrigger.flatMapLatest {
        hardwareRepository.observeBatteryTelemetry()
            .filter { state ->
                val allow = !_isPaused.value || forceNextUpdate || state !is ResourceState.Success
                if (state is ResourceState.Success && allow) {
                    forceNextUpdate = false
                }
                allow
            }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ResourceState.Loading
    )

    /**
     * Slice 0 step 4 — availability is the simulated availability COMBINED
     * with what the real telemetry can actually measure: when the fuel
     * gauge does not report health / cycles / capacity (sysfs unreadable),
     * battery details are Limited even if the simulation says Available —
     * the screen masks those values instead of showing -1.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val availabilityState: StateFlow<LabAvailability> =
        combine(
            (preferencesRepository?.preferences ?: flowOf(InstrumentPreferences())),
            telemetryState
        ) { prefs, telemetry ->
            val simulated = FakeLabCatalog.resolveAvailability("battery", prefs.simulatedAvailability)
            if (simulated != LabAvailability.Available) {
                simulated
            } else {
                val data = (telemetry as? ResourceState.Success)?.data
                if (data != null && data.healthPercent < 0) {
                    LabAvailability.Limited("Battery gauge does not report health, cycles or capacity.")
                } else {
                    simulated
                }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LabAvailability.Available
        )

    fun togglePaused() {
        _isPaused.value = !_isPaused.value
        if (!_isPaused.value) {
            forceNextUpdate = true
        }
    }

    fun setChargingSimulation(charging: Boolean) {
        viewModelScope.launch {
            forceNextUpdate = true
            hardwareRepository.setChargingSimulation(charging)
        }
    }

    fun setChargerTypeSimulation(chargerType: BatteryChargerType) {
        viewModelScope.launch {
            forceNextUpdate = true
            hardwareRepository.setChargerTypeSimulation(chargerType)
        }
    }

    fun setChargeLimitAlert(percent: Int) {
        viewModelScope.launch {
            forceNextUpdate = true
            hardwareRepository.setChargeLimitAlert(percent)
        }
    }

    fun resetSessionStats(clearHealthHistory: Boolean = false) {
        viewModelScope.launch {
            forceNextUpdate = true
            hardwareRepository.resetBatterySessionStats(clearHealthHistory)
        }
    }

    fun retry() {
        viewModelScope.launch {
            forceNextUpdate = true
            hardwareRepository.refresh(simulateError = false)
            refreshTrigger.value += 1
        }
    }

    fun simulateError() {
        viewModelScope.launch {
            forceNextUpdate = true
            hardwareRepository.refresh(simulateError = true)
        }
    }

    class Factory(
        private val repo: HardwareRepository,
        private val preferencesRepository: PreferencesRepository? = null,
        private val healthRepository: RealBatteryHealthRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            BatteryViewModel(repo, preferencesRepository, healthRepository) as T
    }
}

data class SensorsUiState(
    val rate: SensorRate = SensorRate.NORMAL,
    val sensorsState: ResourceState<List<SensorReading>> = ResourceState.Loading,
    val isTestingAll: Boolean = false,
    val testSummary: Pair<Int, Int>? = null
)

class SensorsViewModel(
    private val hardwareRepository: HardwareRepository
) : ViewModel() {
    private val rate = MutableStateFlow(SensorRate.NORMAL)
    private val isTestingAll = MutableStateFlow(false)
    private val singleTestSensorId = MutableStateFlow<String?>(null)
    private val testSummary = MutableStateFlow<Pair<Int, Int>?>(null)
    private val refreshTrigger = MutableStateFlow(0)
    private var testAllJob: Job? = null

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val sensorsFlow = combine(rate, refreshTrigger) { r, _ -> r }.flatMapLatest { r ->
        hardwareRepository.observeSensors(r)
    }

    val uiState: StateFlow<SensorsUiState> = combine(
        rate,
        sensorsFlow,
        isTestingAll,
        singleTestSensorId,
        testSummary
    ) { r, sensors, testingAll, singleId, summary ->
        val normalizedSensors = if (!testingAll && singleId == null && sensors is ResourceState.Success) {
            ResourceState.Success(
                sensors.data.map { reading ->
                    if (reading.testStatus == SensorTestStatus.RUNNING) {
                        reading.copy(testStatus = SensorTestStatus.IDLE, testNote = "Ready")
                    } else {
                        reading
                    }
                }
            )
        } else {
            sensors
        }
        SensorsUiState(
            rate = r,
            sensorsState = normalizedSensors,
            isTestingAll = testingAll,
            testSummary = summary
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = SensorsUiState()
    )

    fun selectRate(next: SensorRate) {
        rate.value = next
    }

    fun resetMinMax(sensorId: String) {
        viewModelScope.launch {
            hardwareRepository.resetSensorMinMax(sensorId)
            _events.emit("Min & Max bounds reset")
        }
    }

    fun runTest(sensorId: String, sensorName: String) {
        viewModelScope.launch {
            singleTestSensorId.value = sensorId
            try {
                val passed = hardwareRepository.runSensorTest(sensorId).getOrDefault(false)
                _events.emit(if (passed) "$sensorName passed diagnostic test" else "$sensorName failed threshold")
            } finally {
                if (singleTestSensorId.value == sensorId) {
                    singleTestSensorId.value = null
                }
            }
        }
    }

    fun runAllTests() {
        if (isTestingAll.value) return
        testAllJob?.cancel()
        testAllJob = viewModelScope.launch {
            isTestingAll.value = true
            testSummary.value = null
            try {
                val result = hardwareRepository.runAllSensorTests().getOrNull()
                testSummary.value = result
            } finally {
                isTestingAll.value = false
            }
        }
    }

    fun cancelAllTests() {
        if (!isTestingAll.value && testAllJob == null) return
        testAllJob?.cancel()
        testAllJob = null
        isTestingAll.value = false
        viewModelScope.launch {
            _events.emit("Sensor suite check cancelled")
        }
    }

    fun dismissTestSummary() {
        testSummary.value = null
    }

    fun retry() {
        viewModelScope.launch {
            hardwareRepository.refresh(simulateError = false)
            refreshTrigger.value += 1
        }
    }

    fun simulateError() {
        viewModelScope.launch {
            hardwareRepository.refresh(simulateError = true)
        }
    }

    class Factory(private val repo: HardwareRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SensorsViewModel(repo) as T
    }
}

data class DisplayUiState(
    val panel: DisplayPanelInfo = DisplayPanelInfo(
        resolution = "2400 × 1080 px",
        density = "440 dpi (xxhdpi)",
        refreshRate = "120 Hz LTPO",
        hdr = "HDR10+ · HLG",
        gamut = "DCI-P3 100%",
        diagonal = "6.55 in AMOLED"
    ),
    val calibration: DisplayCalibration = DisplayCalibration(),
    val brightness: SystemBrightnessState = SystemBrightnessState(),
    val activeTest: DisplayTestPattern? = null,
    val showSaveDialog: Boolean = false
)

class DisplayViewModel(
    private val hardwareRepository: HardwareRepository
) : ViewModel() {
    private val activeTest = MutableStateFlow<DisplayTestPattern?>(null)
    private val showSaveDialog = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<DisplayUiState> = combine(
        hardwareRepository.observeDisplayPanel(),
        hardwareRepository.observeDisplayCalibration(),
        hardwareRepository.observeSystemBrightness(),
        activeTest,
        showSaveDialog
    ) { panel, calibration, brightness, test, saveOpen ->
        DisplayUiState(
            panel = panel,
            calibration = calibration,
            brightness = brightness,
            activeTest = test,
            showSaveDialog = saveOpen
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = DisplayUiState()
    )

    fun applyPreset(preset: DisplayPreset) {
        viewModelScope.launch {
            hardwareRepository.applyDisplayPreset(preset)
        }
    }

    fun updateCalibration(transform: (DisplayCalibration) -> DisplayCalibration) {
        viewModelScope.launch {
            hardwareRepository.updateDisplayCalibration(transform)
        }
    }

    fun openSaveDialog() {
        showSaveDialog.value = true
    }

    fun closeSaveDialog() {
        showSaveDialog.value = false
    }

    fun saveProfile(name: String) {
        viewModelScope.launch {
            val msg = hardwareRepository.saveDisplayProfile(name).getOrDefault("Profile saved")
            showSaveDialog.value = false
            _events.emit(msg)
        }
    }

    fun resetCalibration() {
        viewModelScope.launch {
            hardwareRepository.resetDisplayCalibration()
            _events.emit("Display calibration reset to Natural")
        }
    }

    /** W4.3 — system brightness. Writing needs WRITE_SETTINGS; the
     *  repository returns a failure Result when it is not granted. */
    fun setSystemBrightness(value255: Int) {
        viewModelScope.launch {
            val result = hardwareRepository.setSystemBrightness(value255)
            if (result.isFailure) {
                _events.emit("Brightness needs the “Modify system settings” permission")
            }
        }
    }

    fun setSystemBrightnessAuto(auto: Boolean) {
        viewModelScope.launch {
            val result = hardwareRepository.setSystemBrightnessAuto(auto)
            if (result.isFailure) {
                _events.emit("Brightness mode needs the “Modify system settings” permission")
            }
        }
    }

    fun startTest(pattern: DisplayTestPattern) {
        activeTest.value = pattern
    }

    fun nextTest() {
        val current = activeTest.value ?: return
        val entries = DisplayTestPattern.entries
        val nextIndex = entries.indexOf(current) + 1
        activeTest.value = if (nextIndex < entries.size) entries[nextIndex] else null
    }

    fun exitTest() {
        activeTest.value = null
    }

    class Factory(private val repo: HardwareRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = DisplayViewModel(repo) as T
    }
}
