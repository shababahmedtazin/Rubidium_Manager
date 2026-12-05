package com.shabab.rubidium.data.fake

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuTimeInStateTelemetry
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.LabSpecSearchHit
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import java.io.IOException

private val Context.labDataStore: DataStore<Preferences> by preferencesDataStore(name = "rubidium_lab_prefs")

class FakeLabRepository(
    context: Context? = null,
    private val preferencesRepository: PreferencesRepository? = null,
    private val testRepository: TestRepository? = null
) : LabRepository {

    private object Keys {
        val PINNED_IDS = stringSetPreferencesKey("pinned_lab_module_ids")
        val RECENT_SEARCHES = stringPreferencesKey("lab_recent_searches")
    }

    private val appContext = context?.applicationContext
    private val fallbackPinned = MutableStateFlow<Set<String>>(emptySet())
    private val fallbackRecents = MutableStateFlow(listOf("Widevine", "refresh rate", "Vulkan"))
    private val hubRetryTrigger = MutableStateFlow(0)
    private val telemetryTick = MutableStateFlow(1L)
    private val clusterGovernors = MutableStateFlow(
        mapOf(
            CpuClusterKind.PRIME to "walt",
            CpuClusterKind.PERFORMANCE to "schedutil",
            CpuClusterKind.EFFICIENCY to "schedutil"
        )
    )
    private val wifiPermissionGranted = MutableStateFlow(false)
    private val wifiScanNonce = MutableStateFlow(0)
    private val bluetoothPermissionGranted = MutableStateFlow(false)
    private val bluetoothScanNonce = MutableStateFlow(0)
    private val cellRefreshNonce = MutableStateFlow(0)
    private val gnssPermissionGranted = MutableStateFlow(true)
    private val usbPortMode = MutableStateFlow(UsbPortMode.CHARGING)
    private val usbGrantedPeripheralIds = MutableStateFlow<Set<String>>(emptySet())
    private val activityRecognitionGranted = MutableStateFlow(false)
    private val sensorTestOutcomes = MutableStateFlow<Map<String, LabTestOutcome>>(emptyMap())
    private val sensorResetTicks = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val tisHasReset = MutableStateFlow(false)
    private val tisResetNonce = MutableStateFlow(0L)
    @Volatile
    private var latestTestSuiteSnapshot: HardwareTestSuiteState? = null

    private val liveTicks: Flow<Long> = flow {
        var tick = 1L
        while (currentCoroutineContext().isActive) {
            emit(tick++)
            delay(1_200L)
        }
    }

    private val simulatedAvailabilityFlow: Flow<SimulatedAvailability> =
        preferencesRepository?.preferences?.map { it.simulatedAvailability }
            ?: flowOf(InstrumentPreferences().simulatedAvailability)

    private fun sharedTicker(samplingRate: LabSamplingRate, paused: Boolean): Flow<Long> = flow {
        emit(telemetryTick.value)
        if (!paused) {
            while (currentCoroutineContext().isActive) {
                delay(samplingRate.millis)
                val next = telemetryTick.value + 1L
                telemetryTick.value = next
                emit(next)
            }
        }
    }

    override fun observePinnedIds(): Flow<Set<String>> {
        val ctx = appContext ?: return fallbackPinned
        return ctx.labDataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { it[Keys.PINNED_IDS] ?: emptySet() }
    }

    override fun observeRecentSearches(): Flow<List<String>> {
        val ctx = appContext ?: return fallbackRecents
        return ctx.labDataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { prefs ->
                val raw = prefs[Keys.RECENT_SEARCHES]
                if (raw.isNullOrBlank()) {
                    listOf("Widevine", "refresh rate", "Vulkan")
                } else {
                    raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }.take(6)
                }
            }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeHubModules(): Flow<ResourceState<List<LabModuleSpec>>> {
        val suiteFlow: Flow<HardwareTestSuiteState?> =
            testRepository?.observeSuiteState()?.map { it } ?: flowOf(null)
        return hubRetryTrigger.flatMapLatest {
            flow {
                emit(ResourceState.Loading)
                delay(400L)
                combine(
                    liveTicks,
                    simulatedAvailabilityFlow,
                    observePinnedIds(),
                    suiteFlow
                ) { tick, sim, pinned, suiteSnapshot ->
                    if (suiteSnapshot != null) {
                        latestTestSuiteSnapshot = suiteSnapshot
                    }
                    ResourceState.Success(
                        FakeLabCatalog.buildModules(
                            tick = tick,
                            simulatedAvailability = sim,
                            pinnedIds = pinned
                        )
                    )
                }.collect { emit(it) }
            }
        }
    }

    override fun observeModule(moduleId: String): Flow<ResourceState<LabModuleSpec>> {
        val canonicalId = if (moduleId == "usb") "haptics_usb" else moduleId
        return combine(
            liveTicks,
            simulatedAvailabilityFlow,
            observePinnedIds()
        ) { tick, sim, pinned ->
            val modules = FakeLabCatalog.buildModules(
                tick = tick,
                simulatedAvailability = sim,
                pinnedIds = pinned
            )
            val match = modules.firstOrNull { it.id == canonicalId }
            if (match != null) {
                ResourceState.Success(match)
            } else {
                ResourceState.Error("Unknown Hardware Lab module: $moduleId")
            }
        }
    }

    override fun observeSocTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<SocTelemetry>> {
        return combine(
            sharedTicker(samplingRate, paused),
            simulatedAvailabilityFlow,
            clusterGovernors
        ) { tick, sim, govs ->
            val avail = FakeLabCatalog.resolveAvailability("soc", sim)
            ResourceState.Success(FakeLabTelemetryCatalog.buildSoc(tick, avail, govs))
        }
    }

    override fun observeCpuTimeInState(): Flow<ResourceState<CpuTimeInStateTelemetry>> {
        return combine(
            simulatedAvailabilityFlow,
            tisHasReset,
            tisResetNonce
        ) { sim, hasReset, elapsed ->
            val avail = FakeLabCatalog.resolveAvailability("soc", sim)
            ResourceState.Success(
                FakeLabTelemetryCatalog.buildCpuTimeInState(
                    availability = avail,
                    hasResetBaseline = hasReset,
                    elapsedAfterResetSeconds = elapsed
                )
            )
        }
    }

    override fun observeMemoryTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<MemoryTelemetry>> {
        return combine(
            sharedTicker(samplingRate, paused),
            simulatedAvailabilityFlow
        ) { tick, sim ->
            val avail = FakeLabCatalog.resolveAvailability("memory", sim)
            ResourceState.Success(FakeLabTelemetryCatalog.buildMemory(tick, avail))
        }
    }

    override fun observeThermalTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<ThermalTelemetry>> {
        return combine(
            sharedTicker(samplingRate, paused),
            simulatedAvailabilityFlow
        ) { tick, sim ->
            val avail = FakeLabCatalog.resolveAvailability("thermal", sim)
            ResourceState.Success(FakeLabTelemetryCatalog.buildThermal(tick, sim, avail))
        }
    }

    override fun observeScreenTelemetry(): Flow<ResourceState<ScreenTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("display", sim)
            ResourceState.Success(FakeLabTelemetryCatalog.buildScreen(avail))
        }
    }

    override fun observeCameraTelemetry(): Flow<ResourceState<CameraTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("camera", sim)
            ResourceState.Success(FakeLabTelemetryCatalog.buildCamera(avail))
        }
    }

    override fun observeSystemTelemetry(): Flow<ResourceState<SystemModuleTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("os_build", sim)
            ResourceState.Success(FakeLabExtraTelemetryCatalog.buildSystem(avail))
        }
    }

    override fun observeStorageMountsTelemetry(): Flow<ResourceState<StorageMountsTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("storage", sim)
            ResourceState.Success(FakeLabExtraTelemetryCatalog.buildStorageMounts(avail))
        }
    }

    override fun observeCodecsDrmTelemetry(): Flow<ResourceState<CodecsDrmTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("drm", sim)
            ResourceState.Success(FakeLabExtraTelemetryCatalog.buildCodecsDrm(avail))
        }
    }

    override fun observeHardwareOverviewTelemetry(): Flow<ResourceState<HardwareOverviewTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("overview", sim)
            ResourceState.Success(FakeLabExtraTelemetryCatalog.buildHardwareOverview(avail))
        }
    }

    override fun observeComponentsTelemetry(): Flow<ResourceState<ComponentsTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("components", sim)
            ResourceState.Success(FakeLabExtraTelemetryCatalog.buildComponents(avail))
        }
    }

    override fun observeWifiTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<WifiTelemetry>> {
        return combine(
            sharedTicker(samplingRate, paused),
            simulatedAvailabilityFlow,
            wifiPermissionGranted,
            wifiScanNonce
        ) { tick, sim, perm, scanNonce ->
            val avail = FakeLabCatalog.resolveAvailability("wifi", sim)
            ResourceState.Success(
                FakeLabConnectivityTelemetryCatalog.buildWifi(
                    tick = tick,
                    availability = avail,
                    hasNearbyPermission = perm,
                    scanNonce = scanNonce
                )
            )
        }
    }

    override fun observeBluetoothTelemetry(): Flow<ResourceState<BluetoothTelemetry>> {
        return combine(
            simulatedAvailabilityFlow,
            bluetoothPermissionGranted,
            bluetoothScanNonce
        ) { sim, perm, scanNonce ->
            val avail = FakeLabCatalog.resolveAvailability("bluetooth", sim)
            ResourceState.Success(
                FakeLabConnectivityTelemetryCatalog.buildBluetooth(
                    availability = avail,
                    hasScanPermission = perm,
                    scanNonce = scanNonce
                )
            )
        }
    }

    override fun observeNetworkSimTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<NetworkSimTelemetry>> {
        return combine(
            sharedTicker(samplingRate, paused),
            simulatedAvailabilityFlow,
            cellRefreshNonce
        ) { tick, sim, refreshNonce ->
            val avail = FakeLabCatalog.resolveAvailability("cellular", sim)
            ResourceState.Success(
                FakeLabConnectivityTelemetryCatalog.buildNetworkSim(
                    tick = tick,
                    availability = avail,
                    refreshNonce = refreshNonce
                )
            )
        }
    }

    override fun observeGnssTelemetry(
        samplingRate: LabSamplingRate,
        liveActive: Boolean
    ): Flow<ResourceState<GnssTelemetry>> {
        return combine(
            sharedTicker(samplingRate, paused = !liveActive),
            simulatedAvailabilityFlow,
            gnssPermissionGranted
        ) { tick, sim, perm ->
            val avail = FakeLabCatalog.resolveAvailability("gnss", sim)
            ResourceState.Success(
                FakeLabConnectivityTelemetryCatalog.buildGnss(
                    tick = tick,
                    availability = avail,
                    hasLocationPermission = perm
                )
            )
        }
    }

    override fun observeUsbTelemetry(): Flow<ResourceState<UsbTelemetry>> {
        return combine(
            simulatedAvailabilityFlow,
            usbPortMode,
            usbGrantedPeripheralIds
        ) { sim, mode, granted ->
            val avail = FakeLabCatalog.resolveAvailability("haptics_usb", sim)
            ResourceState.Success(
                FakeLabConnectivityTelemetryCatalog.buildUsb(
                    availability = avail,
                    mode = mode,
                    grantedPeripheralIds = granted
                )
            )
        }
    }

    override fun observeSensorsTelemetry(
        samplingRate: LabSamplingRate,
        held: Boolean
    ): Flow<ResourceState<SensorsModuleTelemetry>> {
        return combine(
            sharedTicker(samplingRate, paused = held),
            simulatedAvailabilityFlow,
            activityRecognitionGranted,
            sensorTestOutcomes,
            sensorResetTicks
        ) { tick, sim, hasActivity, outcomes, resets ->
            val avail = FakeLabCatalog.resolveAvailability("sensors", sim)
            ResourceState.Success(
                FakeLabSensorsInputTestsCatalog.buildSensors(
                    tick = tick,
                    availability = avail,
                    hasActivityPermission = hasActivity,
                    testResults = outcomes,
                    resetBaselineTick = resets
                )
            )
        }
    }

    override fun observeInputTelemetry(): Flow<ResourceState<InputModuleTelemetry>> {
        return simulatedAvailabilityFlow.map { sim ->
            val avail = FakeLabCatalog.resolveAvailability("input", sim)
            ResourceState.Success(FakeLabSensorsInputTestsCatalog.buildInput(avail))
        }
    }

    override suspend fun togglePin(moduleId: String) {
        val ctx = appContext
        if (ctx == null) {
            val cur = fallbackPinned.value.toMutableSet()
            if (!cur.add(moduleId)) cur.remove(moduleId)
            fallbackPinned.value = cur
            return
        }
        ctx.labDataStore.edit { prefs ->
            val cur = (prefs[Keys.PINNED_IDS] ?: emptySet()).toMutableSet()
            if (!cur.add(moduleId)) cur.remove(moduleId)
            prefs[Keys.PINNED_IDS] = cur
        }
    }

    override suspend fun setPinned(moduleId: String, pinned: Boolean) {
        val ctx = appContext
        if (ctx == null) {
            val cur = fallbackPinned.value.toMutableSet()
            if (pinned) cur.add(moduleId) else cur.remove(moduleId)
            fallbackPinned.value = cur
            return
        }
        ctx.labDataStore.edit { prefs ->
            val cur = (prefs[Keys.PINNED_IDS] ?: emptySet()).toMutableSet()
            if (pinned) cur.add(moduleId) else cur.remove(moduleId)
            prefs[Keys.PINNED_IDS] = cur
        }
    }

    override suspend fun setClusterGovernor(cluster: CpuClusterKind, governor: String) {
        val next = clusterGovernors.value.toMutableMap()
        next[cluster] = governor
        clusterGovernors.value = next
    }

    override suspend fun resetCpuTimeInStateBaseline() {
        tisHasReset.value = true
        tisResetNonce.value = 0L
    }

    override suspend fun grantWifiPermission() {
        wifiPermissionGranted.value = true
    }

    override suspend fun triggerWifiScan() {
        wifiScanNonce.value += 1
    }

    override suspend fun grantBluetoothPermission() {
        bluetoothPermissionGranted.value = true
    }

    override suspend fun triggerBluetoothScan() {
        bluetoothScanNonce.value += 1
    }

    override suspend fun refreshCellInfo() {
        cellRefreshNonce.value += 1
    }

    override suspend fun grantGnssPermission() {
        gnssPermissionGranted.value = true
    }

    override suspend fun setUsbPortMode(mode: UsbPortMode) {
        usbPortMode.value = mode
    }

    override suspend fun grantUsbPeripheralAccess(peripheralId: String) {
        val next = usbGrantedPeripheralIds.value.toMutableSet()
        next.add(peripheralId)
        usbGrantedPeripheralIds.value = next
    }

    override suspend fun grantActivityRecognitionPermission() {
        activityRecognitionGranted.value = true
    }

    override fun isSensorTestSupported(sensorOrTestId: String): Boolean {
        val mappedTestId = when (sensorOrTestId) {
            "ambient_light" -> "light"
            else -> sensorOrTestId
        }
        if (mappedTestId == "humidity" || mappedTestId == "ambient_temp") return false
        return testRepository?.isTestSupported(mappedTestId) ?: true
    }

    override suspend fun recordSensorTestResult(
        sensorOrTestId: String,
        status: TestStatus,
        note: String?,
        measuredValues: Map<String, String>
    ) {
        val testId = when (sensorOrTestId) {
            "ambient_light" -> "light"
            else -> sensorOrTestId
        }
        val sensorEntryId = when (sensorOrTestId) {
            "light" -> "ambient_light"
            else -> sensorOrTestId
        }
        val outcome = when (status) {
            TestStatus.PASS -> LabTestOutcome.PASS
            TestStatus.FAIL -> LabTestOutcome.FAIL
            TestStatus.SKIPPED, TestStatus.NOT_SUPPORTED -> LabTestOutcome.SKIPPED
            TestStatus.UNTESTED -> LabTestOutcome.PENDING
        }
        val next = sensorTestOutcomes.value.toMutableMap()
        next[sensorEntryId] = outcome
        sensorTestOutcomes.value = next

        if (HardwareTestCatalog.findById(testId) != null) {
            testRepository?.saveResult(
                TestResult(
                    testId = testId,
                    status = status,
                    timestamp = System.currentTimeMillis(),
                    note = note,
                    measuredValues = measuredValues
                )
            )
        }
    }

    override suspend fun runSensorTest(sensorId: String): LabTestOutcome {
        val outcome = when (sensorId) {
            "humidity" -> LabTestOutcome.SKIPPED
            "step_counter" -> if (activityRecognitionGranted.value) LabTestOutcome.PASS else LabTestOutcome.FAIL
            else -> LabTestOutcome.PASS
        }
        val next = sensorTestOutcomes.value.toMutableMap()
        next[sensorId] = outcome
        sensorTestOutcomes.value = next
        return outcome
    }

    override suspend fun runAllSensorTests(): Map<String, LabTestOutcome> {
        val snapshot = FakeLabSensorsInputTestsCatalog.buildSensors(
            tick = telemetryTick.value,
            availability = LabAvailability.Available,
            hasActivityPermission = activityRecognitionGranted.value,
            testResults = sensorTestOutcomes.value,
            resetBaselineTick = sensorResetTicks.value
        )
        val results = snapshot.sensors.associate { entry ->
            val outcome = when {
                entry.availability is LabAvailability.Unsupported -> LabTestOutcome.SKIPPED
                entry.requiresActivityPermission && !activityRecognitionGranted.value -> LabTestOutcome.FAIL
                else -> LabTestOutcome.PASS
            }
            entry.id to outcome
        }
        sensorTestOutcomes.value = results
        return results
    }

    override suspend fun resetSensorHistory(sensorId: String) {
        val next = sensorResetTicks.value.toMutableMap()
        next[sensorId] = telemetryTick.value
        sensorResetTicks.value = next
    }

    override suspend fun recordSearch(query: String) {
        val clean = query.trim().take(36)
        if (clean.length < 2) return
        val ctx = appContext
        if (ctx == null) {
            val next = (listOf(clean) + fallbackRecents.value.filterNot { it.equals(clean, ignoreCase = true) }).take(6)
            fallbackRecents.value = next
            return
        }
        ctx.labDataStore.edit { prefs ->
            val existing = prefs[Keys.RECENT_SEARCHES]
                ?.split("|")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: listOf("Widevine", "refresh rate", "Vulkan")
            val next = (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) }).take(6)
            prefs[Keys.RECENT_SEARCHES] = next.joinToString("|")
        }
    }

    override suspend fun retryHub() {
        hubRetryTrigger.value += 1
    }

    override fun searchModulesAndSpecs(
        modules: List<LabModuleSpec>,
        query: String
    ): List<LabSpecSearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return modules.mapNotNull { mod ->
            val nameMatch = mod.name.contains(q, ignoreCase = true) ||
                mod.shortSummary.contains(q, ignoreCase = true) ||
                mod.heroSubtitle.contains(q, ignoreCase = true) ||
                mod.capabilityChips.any { it.contains(q, ignoreCase = true) }

            val allRows = mod.specGroups.flatMap { it.rows } + mod.advancedSpecs
            val matchingRows = allRows.filter { row ->
                val valToSearch = if (row.isSensitive) "" else row.value
                row.label.contains(q, ignoreCase = true) ||
                    valToSearch.contains(q, ignoreCase = true)
            }

            if (nameMatch || matchingRows.isNotEmpty()) {
                LabSpecSearchHit(
                    module = mod,
                    matchedModuleName = nameMatch,
                    matchingRows = matchingRows
                )
            } else {
                null
            }
        }
    }

    override fun buildModuleSummaryText(
        module: LabModuleSpec,
        includeSensitive: Boolean
    ): String {
        val sb = StringBuilder()
        sb.appendLine("${module.name} — ${module.heroValue}${module.heroUnit?.let { " $it" }.orEmpty()}")
        sb.appendLine(module.heroSubtitle)
        module.specGroups.forEach { group ->
            sb.appendLine()
            sb.appendLine("[${group.title}]")
            group.rows.forEach { row ->
                sb.appendLine("  ${row.label}: ${formatSpecValue(row, includeSensitive)}")
            }
        }
        if (module.advancedSpecs.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[Advanced]")
            module.advancedSpecs.forEach { row ->
                sb.appendLine("  ${row.label}: ${formatSpecValue(row, includeSensitive)}")
            }
        }
        return sb.toString().trim()
    }

    override fun generateReport(
        modules: List<LabModuleSpec>,
        selectedIds: Set<String>,
        format: LabReportFormat,
        includeSensitive: Boolean
    ): String {
        val snapshot = latestTestSuiteSnapshot
            ?: (testRepository as? DataStoreTestRepository)?.currentSuiteSnapshot()
        val chosen = modules.filter { it.id in selectedIds }.map { mod ->
            if (mod.id == "tests" && snapshot != null) {
                enrichTestsModuleWithSnapshot(mod, snapshot)
            } else {
                mod
            }
        }
        if (chosen.isEmpty()) return ""
        return when (format) {
            LabReportFormat.TEXT -> buildTextReport(chosen, includeSensitive)
            LabReportFormat.HTML -> buildHtmlReport(chosen, includeSensitive)
            LabReportFormat.PDF -> buildPdfLayoutReport(chosen, includeSensitive)
            LabReportFormat.JSON -> buildJsonReport(chosen, includeSensitive)
        }
    }

    private fun enrichTestsModuleWithSnapshot(
        module: LabModuleSpec,
        snapshot: HardwareTestSuiteState
    ): LabModuleSpec {
        val groups = snapshot.groupedItems.map { (group, items) ->
            com.shabab.rubidium.data.model.LabSpecGroupData(
                id = "tst_${group.name.lowercase()}",
                title = group.title,
                rows = items.map { item ->
                    val mvLabel = item.latestResult?.measuredValues
                        ?.takeIf { it.isNotEmpty() }
                        ?.entries
                        ?.joinToString(", ") { "${it.key}: ${it.value}" }
                    LabSpecEntry(
                        id = "tst_item_${item.def.id}",
                        label = item.def.title,
                        value = if (mvLabel != null) {
                            "${item.effectiveStatus.label} · $mvLabel"
                        } else {
                            item.effectiveStatus.label
                        }
                    )
                }
            )
        }.toMutableList()

        val perfRows = mutableListOf<LabSpecEntry>()
        val perfItems = snapshot.items.filter { it.def.group == com.shabab.rubidium.data.model.TestGroup.PERFORMANCE }
        perfItems.forEach { item ->
            val runs = snapshot.benchmarkHistory[item.def.id].orEmpty()
            val latestMetrics = item.latestResult?.measuredValues
                ?.takeIf { it.isNotEmpty() }
                ?.entries
                ?.joinToString(", ") { "${it.key}: ${it.value}" }
            if (latestMetrics != null || runs.isNotEmpty()) {
                val historyLabel = runs.take(3).joinToString(" | ") { run ->
                    val sec = run.secondaryLabel?.let { " ($it)" }.orEmpty()
                    "${run.primaryLabel}$sec"
                }
                val combined = listOfNotNull(
                    latestMetrics?.takeIf { it.isNotBlank() },
                    historyLabel.takeIf { it.isNotBlank() }?.let { "History: $it" }
                ).joinToString(" · ")
                perfRows += LabSpecEntry(
                    id = "tst_perf_${item.def.id}",
                    label = item.def.title,
                    value = combined.ifBlank { item.effectiveStatus.label }
                )
            }
        }
        if (perfRows.isNotEmpty()) {
            perfRows += LabSpecEntry(
                id = "tst_perf_scope_note",
                label = "Scope",
                value = "Scores and timings are relative to this app only"
            )
            groups += com.shabab.rubidium.data.model.LabSpecGroupData(
                id = "tst_performance_benchmarks",
                title = "Performance benchmarks (relative to this app only)",
                rows = perfRows
            )
        }

        return module.copy(
            heroValue = "${snapshot.testedCount} / ${snapshot.totalCount}",
            heroUnit = "tested",
            shortSummary = "${snapshot.passCount} passed · ${snapshot.failCount} failed · ${snapshot.skippedCount} skipped",
            specGroups = groups
        )
    }

    private fun formatSpecValue(row: LabSpecEntry, includeSensitive: Boolean): String {
        return when {
            row.isUnsupportedRow -> "Not on this device"
            row.isSensitive && !includeSensitive -> "•••• [Excluded]"
            else -> row.value
        }
    }

    private fun buildTextReport(modules: List<LabModuleSpec>, includeSensitive: Boolean): String {
        val sb = StringBuilder()
        sb.appendLine("RUBIDIUM HARDWARE LAB REPORT")
        sb.appendLine("Modules: ${modules.size} · Sensitive fields: ${if (includeSensitive) "Included" else "Redacted"}")
        sb.appendLine("========================================")
        modules.forEach { mod ->
            sb.appendLine()
            sb.appendLine("## ${mod.name} (${mod.group.title})")
            sb.appendLine("Summary: ${mod.shortSummary}")
            mod.specGroups.forEach { grp ->
                sb.appendLine("  ${grp.title}:")
                grp.rows.forEach { row ->
                    sb.appendLine("    - ${row.label}: ${formatSpecValue(row, includeSensitive)}")
                }
            }
            if (mod.advancedSpecs.isNotEmpty()) {
                sb.appendLine("  Advanced:")
                mod.advancedSpecs.forEach { row ->
                    sb.appendLine("    - ${row.label}: ${formatSpecValue(row, includeSensitive)}")
                }
            }
        }
        return sb.toString().trim()
    }

    private fun buildHtmlReport(modules: List<LabModuleSpec>, includeSensitive: Boolean): String {
        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE html>")
        sb.appendLine("<html><head><meta charset=\"utf-8\"><title>Rubidium Hardware Lab Report</title></head><body>")
        sb.appendLine("<h1>Rubidium Hardware Lab Report</h1>")
        sb.appendLine("<p>Modules: ${modules.size} &middot; Sensitive data: ${if (includeSensitive) "Included" else "Redacted"}</p>")
        modules.forEach { mod ->
            sb.appendLine("<section><h2>${escHtml(mod.name)}</h2><p>${escHtml(mod.shortSummary)}</p>")
            mod.specGroups.forEach { grp ->
                sb.appendLine("<h3>${escHtml(grp.title)}</h3><table>")
                grp.rows.forEach { row ->
                    val v = formatSpecValue(row, includeSensitive)
                    sb.appendLine("<tr><th>${escHtml(row.label)}</th><td>${escHtml(v)}</td></tr>")
                }
                sb.appendLine("</table>")
            }
            if (mod.advancedSpecs.isNotEmpty()) {
                sb.appendLine("<h3>Advanced</h3><table>")
                mod.advancedSpecs.forEach { row ->
                    val v = formatSpecValue(row, includeSensitive)
                    sb.appendLine("<tr><th>${escHtml(row.label)}</th><td>${escHtml(v)}</td></tr>")
                }
                sb.appendLine("</table>")
            }
            sb.appendLine("</section>")
        }
        sb.appendLine("</body></html>")
        return sb.toString().trim()
    }

    private fun buildPdfLayoutReport(modules: List<LabModuleSpec>, includeSensitive: Boolean): String {
        val sb = StringBuilder()
        sb.appendLine("%PDF-1.7 Printable Document Preview (A4)")
        sb.appendLine("Header: Rubidium Hardware Lab · ${modules.size} module(s)")
        sb.appendLine("Privacy: ${if (includeSensitive) "Sensitive IDs included" else "IMEI / serial / MAC / SSID redacted"}")
        sb.appendLine("----------------------------------------")
        modules.forEachIndexed { idx, mod ->
            sb.appendLine("Page Block ${idx + 1}: ${mod.name} — ${mod.heroValue}${mod.heroUnit?.let { " $it" }.orEmpty()}")
            (mod.specGroups.flatMap { it.rows } + mod.advancedSpecs).forEach { row ->
                sb.appendLine("  ${row.label}: ${formatSpecValue(row, includeSensitive)}")
            }
        }
        return sb.toString().trim()
    }

    private fun buildJsonReport(modules: List<LabModuleSpec>, includeSensitive: Boolean): String {
        val sb = StringBuilder()
        sb.appendLine("{")
        sb.appendLine("  \"generator\": \"Rubidium Hardware Lab\",")
        sb.appendLine("  \"includeSensitive\": $includeSensitive,")
        sb.appendLine("  \"moduleCount\": ${modules.size},")
        sb.appendLine("  \"modules\": [")
        modules.forEachIndexed { mIdx, mod ->
            sb.appendLine("    {")
            sb.appendLine("      \"id\": \"${escJson(mod.id)}\",")
            sb.appendLine("      \"name\": \"${escJson(mod.name)}\",")
            sb.appendLine("      \"group\": \"${escJson(mod.group.title)}\",")
            sb.appendLine("      \"summary\": \"${escJson(mod.shortSummary)}\",")
            sb.appendLine("      \"specs\": [")
            val allRows = mod.specGroups.flatMap { it.rows } + mod.advancedSpecs
            allRows.forEachIndexed { rIdx, row ->
                val v = formatSpecValue(row, includeSensitive)
                val comma = if (rIdx < allRows.lastIndex) "," else ""
                sb.appendLine("        {\"label\": \"${escJson(row.label)}\", \"value\": \"${escJson(v)}\"}$comma")
            }
            sb.appendLine("      ]")
            val mComma = if (mIdx < modules.lastIndex) "," else ""
            sb.appendLine("    }$mComma")
        }
        sb.appendLine("  ]")
        sb.appendLine("}")
        return sb.toString().trim()
    }

    private fun escHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun escJson(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}
