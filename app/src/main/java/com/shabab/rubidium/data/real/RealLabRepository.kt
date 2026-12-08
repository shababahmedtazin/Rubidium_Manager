package com.shabab.rubidium.data.real

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.SecurityStatusMath
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.fake.FakeLabCatalog
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.real.lab.LabModuleSpecs
import com.shabab.rubidium.data.real.report.HtmlWriter
import com.shabab.rubidium.data.real.report.JsonWriter
import com.shabab.rubidium.data.real.report.ReportHeader
import com.shabab.rubidium.data.real.report.ReportModelBuilder
import com.shabab.rubidium.data.real.report.TextWriter
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.CodecsDrmTelemetry
import com.shabab.rubidium.data.model.CpuClusterKind
import com.shabab.rubidium.data.model.CpuTimeInStateTelemetry
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.MemoryTelemetry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenTelemetry
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.data.model.SocTelemetry
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.model.SystemModuleTelemetry
import com.shabab.rubidium.data.model.ComponentsTelemetry
import com.shabab.rubidium.data.model.HardwareOverviewTelemetry
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.StorageMountsTelemetry
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.data.real.audio.AudioDeviceReader
import com.shabab.rubidium.data.real.camera.CameraTelemetryReader
import com.shabab.rubidium.data.real.codecs.CodecTelemetryReader
import com.shabab.rubidium.data.real.connectivity.BluetoothTelemetryReader
import com.shabab.rubidium.data.real.connectivity.GnssTelemetryReader
import com.shabab.rubidium.data.real.connectivity.TelephonyTelemetryReader
import com.shabab.rubidium.data.real.connectivity.UsbTelemetryReader
import com.shabab.rubidium.data.real.connectivity.WifiTelemetryReader
import com.shabab.rubidium.data.real.drm.DrmReader
import com.shabab.rubidium.data.real.cpu.CpuTelemetryReader
import com.shabab.rubidium.data.real.cpu.TimeInStateReader
import com.shabab.rubidium.data.real.display.DisplayTelemetryReader
import com.shabab.rubidium.data.real.input.InputTelemetryReader
import com.shabab.rubidium.data.real.sensors.SensorTelemetryReader
import com.shabab.rubidium.data.real.thermal.RealThermalRepository
import com.shabab.rubidium.data.real.hardware.HardwareTelemetryReader
import com.shabab.rubidium.data.real.memory.MemoryTelemetryReader
import com.shabab.rubidium.data.real.storage.StorageTelemetryReader
import com.shabab.rubidium.data.real.system.SystemSnapshotReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * W2 — real Hardware Lab telemetry, one module at a time.
 *
 * The repository wraps [FakeLabRepository][com.shabab.rubidium.data.fake.FakeLabRepository]
 * and overrides one telemetry method per W2 sub-slice; every other method
 * delegates, so modules without a real source yet keep the fake behaviour
 * (previews + the "Simulate availability" dev option keep working).
 *
 * Real today (W2.1): System module (os_build).
 * Real today (W2.2): Memory module.
 * Real today (W2.3): Storage & Mounts module.
 * Real today (W2.5): Overview + Components modules.
 * Real today (W3.1): SoC & CPU module (cpufreq, /proc/cpuinfo, SoC DB).
 * Real today (W3.2): Time in state (cpufreq stats, app-side fallback).
 * Real today (W3.3): GPU tab (EGL probe, Vulkan features, sysfs counters).
 * Real today (W3.4): Thermal module (PowerManager status/headroom,
 * thermal zones, battery temp, Room throttling events).
 * Real today (W4.1): Sensors module (SensorManager enumeration +
 * live values, trigger re-arm, step-counter permission gating).
 * Real today (W4.3): Screen module (Display/DisplayMetrics/
 * WindowMetrics, DisplayManager listener + brightness ContentObserver).
 * Real today (W4.4): Input module (InputManager devices + live
 * plug/unplug listener, VibratorManager primitives; max pointers and
 * actuator model are NOT exposed by Android — reported honestly).
 * Real today (W5.1): Camera module (CameraManager characteristics;
 * no camera device is opened here).
 * Real today (W6.1): Wi-Fi module (ConnectivityManager network callback
 * + WifiManager scans, via WifiTelemetryReader) and the Wi-Fi analyzer
 * (RealUtilityRepository, same reader).
 * Real today (W6.2): Bluetooth module (adapter + LE features + profile
 * proxies + bonded devices + 10 s BLE/classic scan, via
 * BluetoothTelemetryReader).
 * Still fake: everything else (W6.3–W11, except the W6 modules as they land).
 *
 * The "Simulate availability" dev setting is honoured the same way the fake
 * does: when it is not AVAILABLE, the telemetry's availability is replaced
 * with the simulated one, so each state can be previewed without a device
 * that actually has that state. The underlying values stay real.
 */
class RealLabRepository(
    context: Context,
    private val delegate: LabRepository,
    private val preferencesRepository: PreferencesRepository? = null,
    private val samplingHub: SamplingHub = SamplingHub(),
    private val testRepository: TestRepository? = null,
    // W6.1 — shared with RealUtilityRepository (Wi-Fi analyzer) so both
    // screens read one reader and one set of callbacks. Defaults to a
    // fresh reader when the container does not pass one.
    private val wifiReader: WifiTelemetryReader = WifiTelemetryReader(context),
    // W6.2 — only this repository uses the Bluetooth reader, so the
    // default (a fresh reader) is the normal path.
    private val bluetoothReader: BluetoothTelemetryReader = BluetoothTelemetryReader(context),
    // W6.3 — shared with the Home Network tile (GlanceTilesB reads the
    // mobile signal level + operator through the same reader).
    // Defaults to a fresh reader when the container does not pass one.
    private val telephonyReader: TelephonyTelemetryReader = TelephonyTelemetryReader(context),
    // W6.4 — only this repository uses the GNSS reader, so the default
    // (a fresh reader) is the normal path.
    private val gnssReader: GnssTelemetryReader = GnssTelemetryReader(context),
    // W6.5 — only this repository uses the USB reader, so the default
    // (a fresh reader) is the normal path.
    private val usbReader: UsbTelemetryReader = UsbTelemetryReader(context),
    // W10.1b — user-entered IMEIs for the Device Identity / Network &
    // SIM specs. Optional: without it the IMEI rows read "—".
    // (Passed by the container, which declares imeiStore before the
    // lab repository — see RubidiumContainer.)
    private val imeiStore: ImeiStore? = null
) : LabRepository by delegate {

    private val appContext = context.applicationContext
    private val systemReader = SystemSnapshotReader(appContext)
    private val memoryReader = MemoryTelemetryReader(appContext)
    private val storageReader = StorageTelemetryReader(appContext)
    private val hardwareReader = HardwareTelemetryReader(appContext)
    private val cpuReader = CpuTelemetryReader(appContext)
    private val tisReader = TimeInStateReader(appContext)
    private val thermalReader = RealThermalRepository(appContext)
    private val sensorReader = SensorTelemetryReader(appContext, testRepository, samplingHub)
    private val displayReader = DisplayTelemetryReader(appContext, testRepository)
    private val inputReader = InputTelemetryReader(appContext)
    private val cameraReader = CameraTelemetryReader(appContext)
    private val codecReader = CodecTelemetryReader(appContext)
    private val drmReader = DrmReader()
    private val audioReader = AudioDeviceReader(appContext)

    private fun simulatedAvailability(): Flow<SimulatedAvailability> =
        preferencesRepository?.preferences?.map { it.simulatedAvailability }
            ?: flowOf(SimulatedAvailability.AVAILABLE)

    /**
     * W2.1 — real System module telemetry. Re-emits every 1 s while
     * collected so the uptime label ticks; the static fields are cached
     * inside the reader until process death. Collection stops when the
     * screen leaves (LabViewModel uses WhileSubscribed(5000)).
     */
    override fun observeSystemTelemetry(): Flow<ResourceState<SystemModuleTelemetry>> =
        combine(uptimeTicker(), simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = systemReader.read()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("os_build", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .flowOn(Dispatchers.IO)

    private fun uptimeTicker(): Flow<Long> =
        samplingHub.ticks(1_000L).map { SystemClock.elapsedRealtime() }

    /**
     * W3.2 — real time in state. Ticks every second while collected so
     * the app-side fallback (when a kernel has no time_in_state file)
     * samples the current frequency once per second; hardware counters
     * are re-read on the same tick.
     */
    override fun observeCpuTimeInState(): Flow<ResourceState<CpuTimeInStateTelemetry>> =
        combine(samplingHub.ticks(1_000L), simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = tisReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("time_in_state", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .flowOn(Dispatchers.IO)

    /** W3.2 — snapshot the current hardware counters as the new baseline. */
    override suspend fun resetCpuTimeInStateBaseline() {
        withContext(Dispatchers.IO) { tisReader.resetBaseline() }
    }

    /**
     * W3.4 — real Thermal module telemetry. Samples every
     * [samplingRate] while not [paused]; the PowerManager thermal
     * listener is registered when the flow is collected and
     * unregistered when collection stops (leaving the screen), so
     * status changes are caught live and logged to Room.
     */
    override fun observeThermalTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<ThermalTelemetry>> =
        combine(samplingTicker(samplingRate, paused), simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = thermalReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("thermal", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .onStart { thermalReader.registerListener() }
            .onCompletion { thermalReader.unregisterListener() }
            .flowOn(Dispatchers.IO)

    /**
     * W3.1 — real SoC & CPU module telemetry. Samples every [samplingRate]
     * while not [paused]; the reader keeps the per-core 60-sample MHz
     * history. The GPU block is still a placeholder until W3.3.
     */
    override fun observeSocTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<SocTelemetry>> =
        combine(samplingTicker(samplingRate, paused), simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = cpuReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("soc", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .flowOn(Dispatchers.IO)

    /**
     * W3.1 — attempt the governor write on the cluster's first CPU.
     * Writing scaling_governor needs root on stock Android; a failed
     * write is logged and the next tick re-reads the real governor, so
     * the chips self-correct instead of showing a governor that never
     * applied. (The fake's in-memory governor state is not touched in
     * real mode.)
     */
    override suspend fun setClusterGovernor(cluster: CpuClusterKind, governor: String) {
        withContext(Dispatchers.IO) {
            val ok = cpuReader.topology().trySetGovernor(cluster, governor)
            if (!ok) {
                Log.w(TAG, "Governor write failed for $cluster -> $governor (needs root?)")
            }
        }
    }

    /**
     * W2.2 — real Memory module telemetry. Samples every [samplingRate]
     * while not [paused]; when paused it emits once and stops, like the
     * fake's ticker (the ViewModel recreates the flow when pause flips).
     * The reader keeps the rolling 120-sample used-% history.
     */
    override fun observeMemoryTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<MemoryTelemetry>> =
        combine(samplingTicker(samplingRate, paused), simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = memoryReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("memory", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .flowOn(Dispatchers.IO)

    /**
     * W3.2 — the shared [SamplingHub] ticker. When paused it emits once
     * and stops (no hub subscription, so sampling stops); the ViewModel
     * recreates the flow when pause flips.
     */
    private fun samplingTicker(samplingRate: LabSamplingRate, paused: Boolean): Flow<Long> =
        if (paused) flowOf(0L) else samplingHub.ticks(samplingRate.millis)

    /**
     * W2.3 — real Storage & Mounts telemetry. One-shot per collection;
     * the reader caches for 15 s and the ViewModel re-collects on resume
     * (WhileSubscribed(5000)), so the values refresh when returning to
     * the module without polling.
     */
    override fun observeStorageMountsTelemetry(): Flow<ResourceState<StorageMountsTelemetry>> =
        simulatedAvailability().map { sim ->
            val telemetry = storageReader.readSnapshot()
            val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                telemetry.availability
            } else {
                FakeLabCatalog.resolveAvailability("storage", sim)
            }
            ResourceState.Success(telemetry.copy(availability = availability))
        }.flowOn(Dispatchers.IO)

    /**
     * W2.5 — real Overview + Components telemetry. One-shot per
     * collection; the reader caches for 15 s and the ViewModel
     * re-collects on resume (WhileSubscribed(5000)).
     */
    override fun observeHardwareOverviewTelemetry(): Flow<ResourceState<HardwareOverviewTelemetry>> =
        simulatedAvailability().map { sim ->
            val telemetry = hardwareReader.readOverview()
            val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                telemetry.availability
            } else {
                FakeLabCatalog.resolveAvailability("overview", sim)
            }
            ResourceState.Success(telemetry.copy(availability = availability))
        }.flowOn(Dispatchers.IO)

    override fun observeComponentsTelemetry(): Flow<ResourceState<ComponentsTelemetry>> =
        simulatedAvailability().map { sim ->
            val telemetry = hardwareReader.readComponents()
            val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                telemetry.availability
            } else {
                FakeLabCatalog.resolveAvailability("components", sim)
            }
            ResourceState.Success(telemetry.copy(availability = availability))
        }.flowOn(Dispatchers.IO)

    /**
     * W4.1 — real Sensors module telemetry. The reader registers one
     * live listener per sensor while collected and rebuilds the entries
     * on every UI tick; Hold freezes the displayed values (the reader
     * re-emits its last real telemetry first). Test outcomes come from
     * the persisted suite state plus direct stream verifications.
     */
    override fun observeSensorsTelemetry(
        samplingRate: LabSamplingRate,
        held: Boolean
    ): Flow<ResourceState<SensorsModuleTelemetry>> =
        combine(
            sensorReader.observe(samplingRate, held),
            simulatedAvailability()
        ) { state, sim ->
            if (state is ResourceState.Success && sim != SimulatedAvailability.AVAILABLE) {
                val avail = FakeLabCatalog.resolveAvailability("sensors", sim)
                state.copy(data = state.data.copy(availability = avail))
            } else {
                state
            }
        }.flowOn(Dispatchers.IO)

    /**
     * W4.3 — real Screen module telemetry. The reader re-reads live when
     * the system switches refresh rate (DisplayManager listener) or the
     * system brightness slider moves (ContentObserver); the panel-type
     * estimate follows the panel_type_check test result.
     */
    override fun observeScreenTelemetry(): Flow<ResourceState<ScreenTelemetry>> =
        combine(
            displayReader.observe(),
            simulatedAvailability()
        ) { state, sim ->
            if (state is ResourceState.Success && sim != SimulatedAvailability.AVAILABLE) {
                val avail = FakeLabCatalog.resolveAvailability("display", sim)
                state.copy(data = state.data.copy(availability = avail))
            } else {
                state
            }
        }.flowOn(Dispatchers.IO)

    /**
     * W4.4 — real Input module telemetry. Devices come from InputManager
     * (live plug/unplug while collected); haptics from VibratorManager.
     * Max pointers stays null — no public API exposes the hardware max —
     * and latency stays "—" here: it is measured live in the Touch tab
     * from MotionEvent dispatch delays, not in the repository.
     */
    override fun observeInputTelemetry(): Flow<ResourceState<InputModuleTelemetry>> =
        combine(
            inputReader.observeDevices(),
            simulatedAvailability()
        ) { devices, sim ->
            ResourceState.Success(buildInputTelemetry(devices, sim))
        }.flowOn(Dispatchers.IO)

    /**
     * W5.1 — real Camera module telemetry. One-shot per collection;
     * characteristics are cached inside the reader for the process
     * (they cannot change while the app runs) and the ViewModel
     * re-collects on resume (WhileSubscribed(5000)).
     */
    override fun observeCameraTelemetry(): Flow<ResourceState<CameraTelemetry>> =
        simulatedAvailability().map { sim ->
            val telemetry = cameraReader.read()
            val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                telemetry.availability
            } else {
                FakeLabCatalog.resolveAvailability("camera", sim)
            }
            ResourceState.Success(telemetry.copy(availability = availability))
        }.flowOn(Dispatchers.IO)

    /**
     * W5.3/W5.4 — real codecs (MediaCodecList), real DRM (MediaDrm) and
     * real audio devices (AudioManager). Re-reads on every device
     * plug/unplug via AudioDeviceCallback; the callback is registered
     * while the flow is collected and unregistered on completion.
     */
    override fun observeCodecsDrmTelemetry(): Flow<ResourceState<CodecsDrmTelemetry>> =
        combine(delegate.observeCodecsDrmTelemetry(), audioReader.deviceChanges) { state, _ -> state }
            .map { state ->
                val base = (state as? ResourceState.Success)?.data ?: return@map state
                val drm = drmReader.readDrm()
                val (spatializerSupported, spatializerDetails) = audioReader.readSpatializer()
                ResourceState.Success(
                    base.copy(
                        codecs = codecReader.readCodecs(),
                        widevineVendor = drm.widevineVendor,
                        widevineVersion = drm.widevineVersion,
                        widevineSecurityLevel = drm.widevineSecurityLevel,
                        widevineSystemId = drm.widevineSystemId,
                        widevineMaxHdcp = drm.widevineMaxHdcp,
                        clearKeyVersion = drm.clearKeyVersion,
                        clearKeyStatus = drm.clearKeyStatus,
                        playReadyStatus = drm.playReadyStatus,
                        audioDevices = audioReader.readDevices(),
                        spatializerSupported = spatializerSupported,
                        spatializerDetails = spatializerDetails,
                        audioCapabilitiesSummary = audioReader.readAudioCapabilitiesSummary()
                    )
                )
            }
            .onStart { audioReader.registerCallback() }
            .onCompletion { audioReader.unregisterCallback() }
            .flowOn(Dispatchers.IO)

    /**
     * W6.1 — real Wi-Fi module telemetry. Samples every [samplingRate]
     * while not [paused]; the reader registers its network + scan
     * callbacks while the flow is collected and unregisters on
     * completion (leaving the screen), and fires one best-effort scan
     * on the first collection. The "Simulate availability" dev setting
     * is honoured the same way as the other modules.
     */
    override fun observeWifiTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<WifiTelemetry>> =
        combine(samplingTicker(samplingRate, paused), simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = wifiReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("wifi", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .onStart { wifiReader.acquire() }
            .onCompletion { wifiReader.release() }
            .flowOn(Dispatchers.IO)

    /**
     * W6.1 — the real permission request is owned by the UI: the Wi-Fi
     * module's permission banner launches the system dialog through an
     * ActivityResultLauncher (FINE_LOCATION primary, NEARBY_WIFI_DEVICES
     * fallback). There is nothing for the repository to flip — the next
     * tick re-reads the live permission state. Kept explicit (not
     * delegated to the fake) so the fake's in-memory flag is never
     * mistaken for a real grant.
     */
    override suspend fun grantWifiPermission() {
        Log.d(TAG, "grantWifiPermission: no-op in real mode — the UI launcher requests it")
    }

    /** W6.1 — user-pressed Scan: one platform scan, throttled by Android. */
    override suspend fun triggerWifiScan() {
        withContext(Dispatchers.IO) { wifiReader.triggerScan() }
    }

    /**
     * W6.2 — real Bluetooth module telemetry. Event-driven, not ticked:
     * the reader bumps [BluetoothTelemetryReader.changes] on scan hits,
     * profile-probe completion and adapter-state changes, and the flow
     * re-emits on each bump. The reader registers its state/ACL
     * receiver while the flow is collected and unregisters (stopping
     * any scan) on completion.
     */
    override fun observeBluetoothTelemetry(): Flow<ResourceState<BluetoothTelemetry>> =
        combine(bluetoothReader.changes, simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = bluetoothReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("bluetooth", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .onStart { bluetoothReader.acquire() }
            .onCompletion { bluetoothReader.release() }
            .flowOn(Dispatchers.IO)

    /**
     * W6.2 — the real permission request is owned by the UI: the
     * Bluetooth module's banner and the scan permission sheet launch
     * the system dialog through an ActivityResultLauncher
     * (BLUETOOTH_SCAN + BLUETOOTH_CONNECT). Nothing to flip here.
     */
    override suspend fun grantBluetoothPermission() {
        Log.d(TAG, "grantBluetoothPermission: no-op in real mode — the UI launcher requests it")
    }

    /** W6.2 — user-pressed Scan nearby: one 10 s BLE + classic scan. */
    override suspend fun triggerBluetoothScan() {
        withContext(Dispatchers.IO) { bluetoothReader.triggerScan() }
    }

    /**
     * W6.3 — real Network & SIM module telemetry. Ticked at the chosen
     * rate (signal dBm moves) and re-emitted on [TelephonyTelemetryReader.changes]
     * (callback events + cell-list refreshes). The reader registers its
     * TelephonyCallback while the flow is collected and unregisters on
     * completion (leaving the screen), and fires one best-effort cell
     * refresh on the first collection. The "Simulate availability" dev
     * setting is honoured the same way as the other modules.
     */
    override fun observeNetworkSimTelemetry(
        samplingRate: LabSamplingRate,
        paused: Boolean
    ): Flow<ResourceState<NetworkSimTelemetry>> =
        combine(
            samplingTicker(samplingRate, paused),
            telephonyReader.changes,
            simulatedAvailability()
        ) { _, _, sim -> sim }
            .map { sim ->
                val telemetry = telephonyReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("cellular", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .onStart {
                telephonyReader.acquire()
                telephonyReader.refreshCellInfo()
            }
            .onCompletion { telephonyReader.release() }
            .flowOn(Dispatchers.IO)

    /** W6.3 — user-pressed Refresh on the Cell Info card: one platform cell refresh (3 s throttle). */
    override suspend fun refreshCellInfo() {
        withContext(Dispatchers.IO) { telephonyReader.refreshCellInfo() }
    }

    /**
     * W6.4 — real Location (GNSS) module telemetry. Ticked at the
     * chosen rate while live is on (paused — one initial emission —
     * while live is off) and re-emitted on [GnssTelemetryReader.changes]
     * (satellite status, location, first fix). The reader starts
     * listening on the first collection when liveActive is true and
     * stops on completion (leaving the screen or toggling Stop); the
     * ViewModel re-creates this flow when liveActive flips. The
     * "Simulate availability" dev setting is honoured the same way as
     * the other modules.
     */
    override fun observeGnssTelemetry(
        samplingRate: LabSamplingRate,
        liveActive: Boolean
    ): Flow<ResourceState<GnssTelemetry>> =
        combine(
            samplingTicker(samplingRate, paused = !liveActive),
            gnssReader.changes,
            simulatedAvailability()
        ) { _, _, sim -> sim }
            .map { sim ->
                val telemetry = gnssReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("gnss", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .onStart {
                if (liveActive) gnssReader.start()
            }
            .onCompletion { gnssReader.stop() }
            .flowOn(Dispatchers.IO)

    /**
     * W6.4 — the real permission request is owned by the UI: the GNSS
     * module's explainer sheet and the scaffold banner launch the
     * system dialog through an ActivityResultLauncher
     * (ACCESS_FINE_LOCATION). Nothing to flip here — the next tick
     * re-reads the live permission state.
     */
    override suspend fun grantGnssPermission() {
        Log.d(TAG, "grantGnssPermission: no-op in real mode — the UI launcher requests it")
    }

    /**
     * W6.5 — real USB module telemetry. Event-driven, not ticked: the
     * reader bumps [UsbTelemetryReader.changes] on USB_STATE, attach /
     * detach and permission results, and the flow re-emits on each
     * bump. The reader registers its broadcast receiver while the flow
     * is collected and unregisters on completion (leaving the screen).
     * The "Simulate availability" dev setting is honoured the same way
     * as the other modules.
     */
    override fun observeUsbTelemetry(): Flow<ResourceState<UsbTelemetry>> =
        combine(usbReader.changes, simulatedAvailability()) { _, sim -> sim }
            .map { sim ->
                val telemetry = usbReader.readSnapshot()
                val availability = if (sim == SimulatedAvailability.AVAILABLE) {
                    telemetry.availability
                } else {
                    FakeLabCatalog.resolveAvailability("haptics_usb", sim)
                }
                ResourceState.Success(telemetry.copy(availability = availability))
            }
            .onStart { usbReader.acquire() }
            .onCompletion { usbReader.release() }
            .flowOn(Dispatchers.IO)

    /**
     * W6.5 — the USB function cannot be changed by apps (no public
     * API); the mode follows the system USB notification. No-op in
     * real mode — the fake flips its preview state.
     */
    override suspend fun setUsbPortMode(mode: UsbPortMode) {
        Log.d(TAG, "setUsbPortMode: no-op in real mode — change the mode from the system USB notification")
    }

    /** W6.5 — user-pressed "Grant access": real UsbManager permission request for that device. */
    override suspend fun grantUsbPeripheralAccess(peripheralId: String) {
        withContext(Dispatchers.IO) { usbReader.requestPeripheralAccess(peripheralId) }
    }

    /** W4.1 — clear a sensor's chart history (detail Reset button). */
    override suspend fun resetSensorHistory(sensorId: String) {
        sensorReader.resetHistory(sensorId)
    }

    /**
     * W4.1 — direct stream verification for sensors without an
     * interactive test screen: PASS when live events arrive within
     * 1.5 s, FAIL when the stream stays silent, SKIPPED when the
     * hardware is absent. The outcome is recorded so the module and
     * the test hub both show it.
     */
    override suspend fun runSensorTest(sensorId: String): LabTestOutcome {
        val outcome = sensorReader.verifySensor(sensorId)
        sensorReader.recordDirectOutcome(sensorId, outcome)
        recordSensorTestResult(
            sensorOrTestId = sensorId,
            status = outcome.toTestStatus(),
            note = when (outcome) {
                LabTestOutcome.PASS -> "Live sensor stream verified"
                LabTestOutcome.FAIL -> "No data within 1.5 s of registration"
                LabTestOutcome.SKIPPED -> "Hardware absent"
                LabTestOutcome.PENDING -> null
            }
        )
        return outcome
    }

    /** W4.1 — verify every listed sensor; unsupported ones are SKIPPED, not FAIL. */
    override suspend fun runAllSensorTests(): Map<String, LabTestOutcome> {
        val results = sensorReader.verifyAllSensors()
        for ((sensorId, outcome) in results) {
            recordSensorTestResult(
                sensorOrTestId = sensorId,
                status = outcome.toTestStatus(),
                note = when (outcome) {
                    LabTestOutcome.PASS -> "Live sensor stream verified"
                    LabTestOutcome.FAIL -> "No data within 1.5 s of registration"
                    LabTestOutcome.SKIPPED -> "Hardware absent"
                    LabTestOutcome.PENDING -> null
                }
            )
        }
        return results
    }

    private fun LabTestOutcome.toTestStatus(): TestStatus = when (this) {
        LabTestOutcome.PASS -> TestStatus.PASS
        LabTestOutcome.FAIL -> TestStatus.FAIL
        LabTestOutcome.SKIPPED -> TestStatus.NOT_SUPPORTED
        LabTestOutcome.PENDING -> TestStatus.UNTESTED
    }

    /**
     * W10.1b — real Lab hub + module specs.
     *
     * Until W10.1b these two methods fell through to the fake, so the
     * hub heroes, the module detail headers and every report row came
     * from FakeLabCatalog's sine-wave values. Now each spec is built
     * from the real telemetry readers above (see
     * [LabModuleSpecs]) — one-shot snapshot reads, so the hub never
     * registers sensor / GNSS / Wi-Fi / Bluetooth listeners just by
     * being open (the module screens own those lifecycles through
     * their own telemetry flows).
     *
     * Speed: the report builder waits at most 5 s per module for the
     * first Success, so every read is bounded ([READ_TIMEOUT_MS]) and
     * runs concurrently; a part with no data yet becomes a
     * "Not collected" placeholder, never a block, never an invented
     * value. The hub re-reads every [HUB_REFRESH_MS]; a single module
     * re-reads every [MODULE_REFRESH_MS] while its screen is open.
     */
    override fun observeHubModules(): Flow<ResourceState<List<LabModuleSpec>>> {
        val ticker = flow {
            while (true) {
                emit(0L)
                delay(HUB_REFRESH_MS)
            }
        }
        return combine(
            ticker,
            simulatedAvailability(),
            observePinnedIds(),
            hubRetryTrigger
        ) { _, sim, pinned, _ ->
            val bundle = readBundle(sim, pinned)
            ResourceState.Success(LabModuleSpecs.buildAll(bundle))
        }.flowOn(Dispatchers.IO)
    }

    override fun observeModule(moduleId: String): Flow<ResourceState<LabModuleSpec>> {
        val canonicalId = if (moduleId == "usb") "haptics_usb" else moduleId
        if (canonicalId !in LabModuleSpecs.MODULE_IDS) {
            return flowOf(ResourceState.Error("Unknown Hardware Lab module: $moduleId"))
        }
        return flow {
            while (true) {
                val sim = simulatedAvailability().first()
                val pinned = observePinnedIds().first()
                val bundle = readBundle(sim, pinned, setOf(canonicalId))
                LabModuleSpecs.buildOne(canonicalId, bundle)?.let { spec ->
                    emit(ResourceState.Success(spec))
                }
                delay(MODULE_REFRESH_MS)
            }
        }.flowOn(Dispatchers.IO)
    }

    /** W10.1b — forces an immediate hub rebuild (the fake's retry trigger is unused in real mode). */
    override suspend fun retryHub() {
        hubRetryTrigger.value += 1
    }

    private val hubRetryTrigger = MutableStateFlow(0)

    /**
     * Reads one [LabModuleSpecs.LabBundle] for the requested modules
     * only (the hub passes all ids). Each source runs concurrently
     * with a [READ_TIMEOUT_MS] cap; a slow or failing source yields
     * null, which the mappers render as "Not collected".
     */
    private suspend fun readBundle(
        sim: SimulatedAvailability,
        pinned: Set<String>,
        only: Set<String> = LabModuleSpecs.MODULE_IDS.toSet()
    ): LabModuleSpecs.LabBundle = withContext(Dispatchers.IO) {
        fun needs(vararg ids: String) = ids.any { it in only }
        val system = async { if (needs("overview", "device_id", "os_build", "security", "cellular")) readOrNull { systemReader.read() } else null }
        val soc = async { if (needs("soc", "gpu", "device_id")) readOrNull { cpuReader.readSnapshot() } else null }
        val memory = async { if (needs("memory")) readOrNull { memoryReader.readSnapshot() } else null }
        val storage = async { if (needs("storage")) readOrNull { storageReader.readSnapshot() } else null }
        val overview = async { if (needs("overview")) readOrNull { hardwareReader.readOverview() } else null }
        val components = async { if (needs("components")) readOrNull { hardwareReader.readComponents() } else null }
        val thermal = async { if (needs("thermal")) readOrNull { thermalReader.readSnapshot() } else null }
        val screen = async { if (needs("overview", "display")) readOrNull { displayReader.readSnapshot() } else null }
        val camera = async { if (needs("camera")) readOrNull { cameraReader.read() } else null }
        val codecs = async { if (needs("drm", "audio")) readOrNull { readCodecsOneShot(sim) } else null }
        val wifi = async { if (needs("wifi")) readOrNull { wifiReader.readSnapshot() } else null }
        val bluetooth = async { if (needs("bluetooth")) readOrNull { bluetoothReader.readSnapshot() } else null }
        val networkSim = async { if (needs("cellular", "nfc_uwb")) readOrNull { telephonyReader.readSnapshot() } else null }
        val gnss = async { if (needs("gnss")) readOrNull { gnssReader.readSnapshot() } else null }
        val usb = async { if (needs("haptics_usb")) readOrNull { usbReader.readSnapshot() } else null }
        val sensors = async { if (needs("sensors")) readOrNull { sensorReader.readSnapshot() } else null }
        val input = async { if (needs("input", "haptics_usb")) readOrNull { readInputOneShot(sim) } else null }
        val tests = async {
            if (needs("tests")) (testRepository as? DataStoreTestRepository)?.currentSuiteSnapshot() else null
        }
        val imei = async { if (needs("device_id", "cellular")) readImeis() else ImeiData() }
        val serial = async { if (needs("device_id")) readSerial() else LabModuleSpecs.DASH }
        val security = async {
            if (!needs("security")) {
                null
            } else {
                val sys = system.await()
                sys?.let { readSecurityInputs(it) }
            }
        }
        LabModuleSpecs.LabBundle(
            system = system.await(),
            soc = soc.await(),
            memory = memory.await(),
            storage = storage.await(),
            overview = overview.await(),
            components = components.await(),
            thermal = thermal.await(),
            screen = screen.await(),
            camera = camera.await(),
            codecs = codecs.await(),
            wifi = wifi.await(),
            bluetooth = bluetooth.await(),
            networkSim = networkSim.await(),
            gnss = gnss.await(),
            usb = usb.await(),
            sensors = sensors.await(),
            input = input.await(),
            testsSnapshot = tests.await(),
            imei = imei.await(),
            serial = serial.await(),
            security = security.await(),
            sim = sim,
            pinned = pinned
        )
    }

    /** Null on timeout / failure — never throws, never blocks the bundle. Real cancellation still propagates. */
    private suspend fun <T> readOrNull(block: suspend () -> T): T? {
        return try {
            withTimeoutOrNull(READ_TIMEOUT_MS) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Telemetry read failed", e)
            null
        }
    }

    /**
     * W10.1b — one-shot codecs + DRM + audio snapshot (the same three
     * readers observeCodecsDrmTelemetry uses, without the delegate
     * flow or the AudioDeviceCallback — the availability is derived
     * here: real when codecs report, Limited when none do).
     */
    private fun readCodecsOneShot(sim: SimulatedAvailability): CodecsDrmTelemetry {
        val codecs = codecReader.readCodecs()
        val drm = drmReader.readDrm()
        val (spatializerSupported, spatializerDetails) = audioReader.readSpatializer()
        val availability = if (sim != SimulatedAvailability.AVAILABLE) {
            FakeLabCatalog.resolveAvailability("drm", sim)
        } else if (codecs.isNotEmpty()) {
            LabAvailability.Available
        } else {
            LabAvailability.Limited("No codecs reported")
        }
        return CodecsDrmTelemetry(
            availability = availability,
            codecs = codecs,
            widevineVendor = drm.widevineVendor,
            widevineVersion = drm.widevineVersion,
            widevineSecurityLevel = drm.widevineSecurityLevel,
            widevineSystemId = drm.widevineSystemId,
            widevineMaxHdcp = drm.widevineMaxHdcp,
            clearKeyVersion = drm.clearKeyVersion,
            clearKeyStatus = drm.clearKeyStatus,
            playReadyStatus = drm.playReadyStatus,
            audioDevices = audioReader.readDevices(),
            spatializerSupported = spatializerSupported,
            spatializerDetails = spatializerDetails,
            audioCapabilitiesSummary = audioReader.readAudioCapabilitiesSummary()
        )
    }

    /** W10.1b — one-shot input snapshot: current devices + haptics, no listener registration. */
    private suspend fun readInputOneShot(sim: SimulatedAvailability): InputModuleTelemetry {
        val devices = inputReader.observeDevices().first()
        return buildInputTelemetry(devices, sim)
    }

    /** Shared by observeInputTelemetry (live) and readInputOneShot (snapshot). */
    private fun buildInputTelemetry(
        devices: List<com.shabab.rubidium.data.model.InputDeviceEntry>,
        sim: SimulatedAvailability
    ): InputModuleTelemetry {
        val haptics = inputReader.readHaptics()
        val external = devices.count { it.isExternal }
        return InputModuleTelemetry(
            availability = FakeLabCatalog.resolveAvailability("input", sim),
            maxSupportedPointers = null,
            touchLatencyValue = "—",
            touchLatencyInfoTitle = "Input-to-app delay (estimate)",
            touchLatencyInfoBody = "Average of SystemClock.uptimeMillis() − " +
                "MotionEvent.eventTime over touches in the Touch lab. " +
                "It measures dispatch delay inside the app, not " +
                "touch-to-photon latency — the digitizer and display " +
                "pipeline cannot be measured without external hardware.",
            devices = devices,
            externalPeripheralSummary = if (external == 0) {
                "No external peripherals connected"
            } else {
                "$external external connected (estimated)"
            },
            externalPeripheralCount = external,
            hapticsActuator = haptics.actuator,
            hapticsAmplitudeControl = haptics.amplitudeControl,
            hapticsPrimitives = haptics.primitives,
            hapticsEnvelopeSupport = haptics.envelopeSupport
        )
    }

    /** W10.1b — user-entered IMEIs from the vault; empty when nothing was ever saved. */
    private suspend fun readImeis(): ImeiData =
        runCatching { imeiStore?.readImeis() ?: ImeiData() }.getOrDefault(ImeiData())

    /**
     * W10.1b — best-effort hardware serial. Build.getSerial() needs
     * READ_PHONE_STATE and returns "unknown" without it; either way
     * the row reads "—" instead of a fabricated serial.
     */
    private fun readSerial(): String {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return LabModuleSpecs.DASH
        }
        return runCatching { android.os.Build.getSerial() }.getOrNull()
            ?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            ?: LabModuleSpecs.DASH
    }

    /** W10.1b — Security module inputs from PackageManager / BiometricManager. */
    private fun readSecurityInputs(system: SystemModuleTelemetry): LabModuleSpecs.SecurityModuleInputs {
        val pm = appContext.packageManager
        val strongBox = pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        val fingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val biometricClass = runCatching {
            val bm = appContext.getSystemService(BiometricManager::class.java) ?: return@runCatching LabModuleSpecs.DASH
            when (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
                BiometricManager.BIOMETRIC_SUCCESS -> "Class 3 (Strong)"
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No biometric hardware"
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Not enrolled"
                else -> when (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)) {
                    BiometricManager.BIOMETRIC_SUCCESS -> "Class 2 (Weak)"
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No biometric hardware"
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Not enrolled"
                    else -> LabModuleSpecs.DASH
                }
            }
        }.getOrDefault(LabModuleSpecs.DASH)
        return LabModuleSpecs.SecurityModuleInputs(
            strongBoxSupported = strongBox,
            fingerprintSupported = fingerprint,
            biometricClass = biometricClass,
            patchAgeDays = SecurityStatusMath.computePatchAgeDays(system.securityPatch)
        )
    }

    /**
     * W10.1 — real report writers. The model is built from the given
     * module specs (the same snapshot the hub renders) with the
     * "tests" module enriched from the real suite state; sensitive
     * rows are omitted by the builder when the switch is off, and the
     * footer says so. PDF has no String form: Copy for PDF returns
     * the text rendering (the printable equivalent) — real PDF bytes
     * come from ReportRepository.writeFile.
     */
    override fun buildModuleSummaryText(
        module: LabModuleSpec,
        includeSensitive: Boolean
    ): String {
        val header = ReportHeader.fromBuild(BuildConfig.VERSION_NAME)
        val enriched = enrichTestsModuleIfNeeded(module)
        val model = ReportModelBuilder.fromModules(
            modules = listOf(enriched),
            header = header,
            includeSensitive = includeSensitive
        )
        return TextWriter.write(model)
    }

    override fun generateReport(
        modules: List<LabModuleSpec>,
        selectedIds: Set<String>,
        format: LabReportFormat,
        includeSensitive: Boolean
    ): String {
        val chosen = modules.filter { it.id in selectedIds }.map { enrichTestsModuleIfNeeded(it) }
        if (chosen.isEmpty()) return ""
        val header = ReportHeader.fromBuild(BuildConfig.VERSION_NAME)
        val model = ReportModelBuilder.fromModules(
            modules = chosen,
            header = header,
            includeSensitive = includeSensitive
        )
        return when (format) {
            LabReportFormat.TEXT -> TextWriter.write(model)
            LabReportFormat.HTML -> HtmlWriter.write(model)
            LabReportFormat.JSON -> JsonWriter.write(model)
            LabReportFormat.PDF -> TextWriter.write(model)
        }
    }

    private fun enrichTestsModuleIfNeeded(module: LabModuleSpec): LabModuleSpec {
        if (module.id != "tests") return module
        val snapshot = (testRepository as? DataStoreTestRepository)?.currentSuiteSnapshot()
            ?: return module
        return ReportModelBuilder.enrichTestsModule(module, snapshot)
    }

    companion object {
        private const val TAG = "RealLabRepository"

        /** Per-source read cap inside a bundle build (report builder allows 5 s per module). */
        private const val READ_TIMEOUT_MS = 1_500L

        /** Hub snapshot refresh while the hub / Tools screen is open. */
        private const val HUB_REFRESH_MS = 5_000L

        /** Single-module snapshot refresh while its screen is open. */
        private const val MODULE_REFRESH_MS = 2_000L
    }
}
