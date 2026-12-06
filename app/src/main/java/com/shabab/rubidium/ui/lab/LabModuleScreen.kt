package com.shabab.rubidium.ui.lab

import android.Manifest
import android.app.Activity
import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.CpuCoreTelemetry
import com.shabab.rubidium.data.model.DisplayTestPattern
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.InputDeviceEntry
import com.shabab.rubidium.data.model.KeyEventRecord
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabSensorEntry
import com.shabab.rubidium.data.model.MediaCodecSpec
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.ModuleScaffold
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import kotlin.math.roundToInt
import com.shabab.rubidium.ui.lab.modules.AllSensorsDialog
import com.shabab.rubidium.ui.lab.modules.BluetoothScanPermissionSheet
import com.shabab.rubidium.ui.lab.modules.CameraPlateHero
import com.shabab.rubidium.ui.lab.modules.CameraPreviewPermissionSheet
import com.shabab.rubidium.ui.lab.modules.CodecDetailSheet
import com.shabab.rubidium.ui.lab.modules.CodecHwFilter
import com.shabab.rubidium.ui.lab.modules.CodecRoleFilter
import com.shabab.rubidium.ui.lab.modules.CodecsDrmPlateHero
import com.shabab.rubidium.ui.lab.modules.ComponentsPlateHero
import com.shabab.rubidium.ui.lab.modules.CoreDetailSheet
import com.shabab.rubidium.ui.lab.modules.FullscreenTouchLabDialog
import com.shabab.rubidium.ui.lab.modules.GnssPermissionExplainerSheet
import com.shabab.rubidium.ui.lab.modules.InputDeviceDetailSheet
import com.shabab.rubidium.ui.lab.modules.MemoryPlateHero
import com.shabab.rubidium.ui.lab.modules.OverviewPlateHero
import com.shabab.rubidium.ui.lab.modules.ScreenPlateHero
import com.shabab.rubidium.ui.lab.modules.SensorInfoSheet
import com.shabab.rubidium.ui.lab.modules.SensorsTestAllSummarySheet
import com.shabab.rubidium.ui.lab.modules.SocPlateHero
import com.shabab.rubidium.ui.lab.modules.StorageMountsPlateHero
import com.shabab.rubidium.ui.lab.modules.SystemDetectionDetailsSheet
import com.shabab.rubidium.ui.lab.modules.SystemPlateHero
import com.shabab.rubidium.ui.lab.modules.ThermalPlateHero
import com.shabab.rubidium.ui.lab.modules.TouchGestureEvent
import com.shabab.rubidium.ui.lab.modules.TouchPointerSnapshot
import com.shabab.rubidium.ui.lab.modules.buildCameraLensClipboardText
import com.shabab.rubidium.ui.lab.modules.buildSystemReportText
import com.shabab.rubidium.ui.lab.modules.cameraModuleItems
import com.shabab.rubidium.ui.lab.modules.codecsDrmModuleItems
import com.shabab.rubidium.ui.lab.modules.componentsModuleItems
import com.shabab.rubidium.ui.lab.modules.connectivityBodyOverride
import com.shabab.rubidium.ui.lab.modules.connectivityPlateHeroOverride
import com.shabab.rubidium.ui.lab.modules.memoryModuleItems
import com.shabab.rubidium.ui.lab.modules.overviewModuleItems
import com.shabab.rubidium.ui.lab.modules.screenModuleItems
import com.shabab.rubidium.ui.lab.modules.socModuleItems
import com.shabab.rubidium.ui.lab.modules.storageMountsModuleItems
import com.shabab.rubidium.ui.lab.modules.systemModuleItems
import com.shabab.rubidium.ui.lab.modules.thermalModuleItems
import com.shabab.rubidium.ui.lab.tests.HardwareSensorTestBody
import com.shabab.rubidium.ui.lab.tests.TestScaffold

private val interactiveSensorTestQueueIds = listOf(
    "accelerometer",
    "gyroscope",
    "magnetometer",
    "proximity",
    "light",
    "barometer",
    "step_counter"
)

private fun mapSensorIdToHardwareTestId(sensorId: String): String = when (sensorId) {
    "ambient_light" -> "light"
    else -> sensorId
}

@Composable
fun LabModuleScreen(
    viewModel: LabModuleViewModel,
    fallbackTitle: String,
    onBack: () -> Unit,
    onOpenReportBuilder: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenModule: (String) -> Unit = {},
    onOpenCpuMonitor: () -> Unit = {},
    onOpenCpuTimeInState: () -> Unit = {},
    onOpenDisplayTests: () -> Unit = {},
    onOpenCalibration: () -> Unit = {},
    initialSensorId: String? = null
) {
    val moduleState by viewModel.moduleState.collectAsStateWithLifecycle()
    val samplingRate by viewModel.samplingRate.collectAsStateWithLifecycle()
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()
    val useFahrenheit by viewModel.useFahrenheit.collectAsStateWithLifecycle()

    val overviewState by viewModel.overviewState.collectAsStateWithLifecycle()
    val socState by viewModel.socState.collectAsStateWithLifecycle()
    val memoryState by viewModel.memoryState.collectAsStateWithLifecycle()
    val thermalState by viewModel.thermalState.collectAsStateWithLifecycle()
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val cameraState by viewModel.cameraState.collectAsStateWithLifecycle()
    val systemState by viewModel.systemState.collectAsStateWithLifecycle()
    val storageMountsState by viewModel.storageMountsState.collectAsStateWithLifecycle()
    val codecsDrmState by viewModel.codecsDrmState.collectAsStateWithLifecycle()
    val componentsState by viewModel.componentsState.collectAsStateWithLifecycle()
    val wifiState by viewModel.wifiState.collectAsStateWithLifecycle()
    val bluetoothState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val networkSimState by viewModel.networkSimState.collectAsStateWithLifecycle()
    val gnssState by viewModel.gnssState.collectAsStateWithLifecycle()
    val usbState by viewModel.usbState.collectAsStateWithLifecycle()
    val sensorsState by viewModel.sensorsState.collectAsStateWithLifecycle()
    val inputState by viewModel.inputState.collectAsStateWithLifecycle()
    val gnssLiveActive by viewModel.gnssLiveActive.collectAsStateWithLifecycle()
    val imeiData by viewModel.imeiDataState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()

    // W6.1 — module-level permission grant for the Wi-Fi module: the real
    // system dialog (FINE_LOCATION primary, NEARBY_WIFI_DEVICES fallback).
    // The in-module banner has its own launcher; this one covers the
    // ModuleScaffold's top-level availability banner (e.g. when the dev
    // "Simulate availability" setting forces NeedsPermission).
    val wifiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.any { it }
        if (granted) {
            viewModel.grantWifiPermission()
            onShowSnackbar("Wi-Fi permission granted")
        } else {
            onShowSnackbar("Permission denied — link speed and capabilities still work")
        }
    }

    // W6.2 — module-level permission grant for the Bluetooth module: the
    // real system dialog (BLUETOOTH_SCAN + BLUETOOTH_CONNECT). Same
    // shape as the Wi-Fi launcher above; the in-module banner has its
    // own launcher, this one covers the ModuleScaffold's top-level
    // availability banner and the scan permission sheet. When the sheet
    // asked for a scan after the grant, the scan starts here, in the
    // dialog's result callback — not before the user answers.
    var btScanAfterGrant by remember { mutableStateOf(false) }
    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.any { it }
        if (granted) {
            viewModel.grantBluetoothPermission()
            if (btScanAfterGrant) {
                btScanAfterGrant = false
                viewModel.triggerBluetoothScan()
                onShowSnackbar("Bluetooth permission granted · Scanning nearby devices")
            } else {
                onShowSnackbar("Bluetooth permission granted")
            }
        } else {
            btScanAfterGrant = false
            onShowSnackbar("Permission denied — adapter info and LE features still work")
        }
    }

    // W6.3 — module-level permission grant for the Network & SIM module:
    // the real system dialog (READ_PHONE_STATE for SIM/signal, plus
    // ACCESS_FINE_LOCATION for the cell tower list). Same shape as the
    // Wi-Fi/Bluetooth launchers; this one covers the ModuleScaffold's
    // top-level availability banner. There is no repo method to call —
    // the next telemetry tick re-reads the live permission state.
    val phonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.any { it }
        if (granted) {
            onShowSnackbar("Phone permission granted")
        } else {
            onShowSnackbar("Permission denied — SIM state and phone count still show")
        }
    }

    // W6.4 — real GNSS permission grant: the system dialog
    // (ACCESS_FINE_LOCATION), launched from the explainer sheet, the
    // in-module banner and the scaffold banner. On grant the repo call
    // is a no-op in real mode (the next tick re-reads the live
    // permission); in fake mode it flips the fake's flag.
    val gnssPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.grantGnssPermission()
            onShowSnackbar("Location permission granted")
        } else {
            onShowSnackbar("Permission denied — GNSS capability flags still work")
        }
    }

    // W6.4 — keep the screen on only while the Location module is
    // visible and live tracking is active; the flag clears on leaving
    // the module or toggling Stop.
    val localView = LocalView.current
    DisposableEffect(localView, viewModel.moduleId, gnssLiveActive) {
        val keepOn = viewModel.moduleId == "gnss" && gnssLiveActive
        if (keepOn) {
            localView.keepScreenOn = true
            runCatching {
                (localView.context as? Activity)?.window?.addFlags(
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
            }
        }
        onDispose {
            localView.keepScreenOn = false
            runCatching {
                (localView.context as? Activity)?.window?.clearFlags(
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
            }
        }
    }

    var selectedCoreId by remember { mutableStateOf<Int?>(null) }
    var gpuExtQuery by rememberSaveable { mutableStateOf("") }
    var localInfoSheet by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedThermalZoneIds by rememberSaveable {
        mutableStateOf(listOf("tz_cpu_big", "tz_gpu", "tz_skin_f"))
    }
    var thermalSearchQuery by rememberSaveable { mutableStateOf("") }
    var thermalSortMode by rememberSaveable { mutableStateOf(com.shabab.rubidium.ui.lab.modules.ThermalSortMode.NAME) }
    var thermalRawZoneNames by rememberSaveable { mutableStateOf(false) }
    var showRefreshRateTest by rememberSaveable { mutableStateOf(false) }
    var selectedCameraLensId by rememberSaveable { mutableStateOf("") }
    var flashlightOn by remember { mutableStateOf(false) }
    var showCameraPermissionSheet by rememberSaveable { mutableStateOf(false) }

    // W5.1 — real torch via CameraManager. The switch in the Camera
    // module is no longer simulated: toggling calls setTorchMode on the
    // selected lens's camera id; a TorchCallback keeps the switch in
    // sync if another app takes the torch, and leaving the module
    // turns the LED off. "Camera in use" is reported, never swallowed.
    val cameraManager = remember(context) {
        context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    }
    var currentTorchId by remember { mutableStateOf<String?>(null) }
    fun applyTorch(id: String?, enabled: Boolean): Boolean {
        if (id == null) return false
        val cm = cameraManager ?: return false
        return try {
            cm.setTorchMode(id, enabled)
            currentTorchId = if (enabled) id else null
            true
        } catch (e: CameraAccessException) {
            false
        } catch (e: IllegalArgumentException) {
            // Unknown camera id — never crash on a stale id.
            false
        }
    }
    DisposableEffect(viewModel.moduleId, cameraManager) {
        val cm = cameraManager
        var callback: CameraManager.TorchCallback? = null
        if (viewModel.moduleId == "camera" && cm != null) {
            callback = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (currentTorchId == cameraId && enabled != flashlightOn) {
                        flashlightOn = enabled
                    }
                }

                override fun onTorchModeUnavailable(cameraId: String) {
                    if (currentTorchId == cameraId && flashlightOn) {
                        flashlightOn = false
                    }
                }
            }
            runCatching { cm.registerTorchCallback(callback, null) }
        }
        onDispose {
            callback?.let { runCatching { cm?.unregisterTorchCallback(it) } }
            val id = currentTorchId
            if (id != null) {
                runCatching { cm?.setTorchMode(id, false) }
                currentTorchId = null
            }
            flashlightOn = false
        }
    }

    var selectedHeroSubTab by rememberSaveable(viewModel.moduleId) {
        mutableStateOf(
            when (viewModel.moduleId) {
                "storage" -> "Storage"
                "drm" -> "Video"
                "cellular" -> "Mobile"
                "nfc_uwb" -> "NFC & UWB"
                "input" -> "Touch"
                else -> ""
            }
        )
    }
    var showSystemDetectionSheet by rememberSaveable { mutableStateOf(false) }
    var showSystemDeviceFeatures by rememberSaveable { mutableStateOf(false) }
    var storageFsFilter by rememberSaveable { mutableStateOf("All") }
    var hidePseudoFs by rememberSaveable { mutableStateOf(false) }
    var codecQuery by rememberSaveable { mutableStateOf("") }
    var codecRoleFilter by rememberSaveable { mutableStateOf(CodecRoleFilter.ALL) }
    var codecHwFilter by rememberSaveable { mutableStateOf(CodecHwFilter.ALL) }
    var selectedCodec by remember { mutableStateOf<MediaCodecSpec?>(null) }
    var componentsRootMode by rememberSaveable { mutableStateOf(false) }
    var componentsShowBusAddresses by rememberSaveable { mutableStateOf(false) }
    var selectedWifiChannelBand by rememberSaveable { mutableStateOf("6 GHz") }
    var showBtScanPermissionSheet by rememberSaveable { mutableStateOf(false) }
    var imeiRevealed by rememberSaveable { mutableStateOf(false) }
    var showGnssPermissionSheet by rememberSaveable { mutableStateOf(false) }

    // Sensors & Input interactive state
    var selectedSensorId by rememberSaveable(viewModel.moduleId, initialSensorId) {
        mutableStateOf(initialSensorId)
    }
    var showSensorsTestAllSheet by rememberSaveable { mutableStateOf(false) }
    var activeTouchPointers by remember { mutableStateOf<List<TouchPointerSnapshot>>(emptyList()) }
    var maxPointersReached by rememberSaveable { mutableIntStateOf(0) }
    var gestureLog by remember { mutableStateOf<List<TouchGestureEvent>>(emptyList()) }
    // W4.4 — running input-to-app delay average, sampled per touch event
    // in the tracker surface (uptimeMillis − event uptime). Reset with
    // the touch lab; never a touch-to-photon claim.
    var latencySumMs by remember { mutableFloatStateOf(0f) }
    var latencySamples by remember { mutableIntStateOf(0) }
    val measuredLatencyLabel: String? = if (latencySamples > 0) {
        "${(latencySumMs / latencySamples).roundToInt()} ms avg · n=$latencySamples"
    } else {
        null
    }
    val onLatencySample: (Float) -> Unit = { sample ->
        latencySumMs += sample
        latencySamples += 1
    }
    var gestureNonce by remember { mutableLongStateOf(1L) }
    var showFullscreenTouchLab by rememberSaveable { mutableStateOf(false) }
    var capturedKeyEvents by remember { mutableStateOf<List<KeyEventRecord>>(emptyList()) }
    var keyEventNonce by remember { mutableLongStateOf(1L) }
    var selectedInputDevice by remember { mutableStateOf<InputDeviceEntry?>(null) }
    var selectedSensorInfo by remember { mutableStateOf<LabSensorEntry?>(null) }
    var showAllSensorsDialog by rememberSaveable { mutableStateOf(false) }
    var sensorTestQueue by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var sensorTestQueueIndex by rememberSaveable { mutableIntStateOf(0) }
    var sensorTestQueueIsWizard by rememberSaveable { mutableStateOf(false) }

    val launchSingleSensorTest: (String) -> Unit = { rawId ->
        val mappedId = mapSensorIdToHardwareTestId(rawId)
        if (mappedId in interactiveSensorTestQueueIds && HardwareTestCatalog.findById(mappedId) != null) {
            sensorTestQueue = listOf(mappedId)
            sensorTestQueueIndex = 0
            sensorTestQueueIsWizard = false
        } else {
            viewModel.runSensorTest(rawId)
            onShowSnackbar("Verified sensor telemetry stream")
        }
    }

    val launchTestAllSensors: () -> Unit = {
        val supported = mutableListOf<String>()
        interactiveSensorTestQueueIds.forEach { testId ->
            if (viewModel.isSensorTestSupported(testId)) {
                supported.add(testId)
            } else {
                viewModel.recordSensorTestResult(
                    sensorOrTestId = testId,
                    status = TestStatus.NOT_SUPPORTED,
                    note = "Hardware absent"
                )
            }
        }
        viewModel.recordSensorTestResult("humidity", TestStatus.NOT_SUPPORTED, "Hardware absent")
        showSensorsTestAllSheet = false
        if (supported.isEmpty()) {
            showSensorsTestAllSheet = true
        } else {
            sensorTestQueue = supported
            sensorTestQueueIndex = 0
            sensorTestQueueIsWizard = true
        }
    }

    BackHandler(enabled = selectedSensorId != null && viewModel.moduleId == "sensors") {
        selectedSensorId = null
    }

    val overviewTelemetry = (overviewState as? ResourceState.Success)?.data
    val socTelemetry = (socState as? ResourceState.Success)?.data
    val memoryTelemetry = (memoryState as? ResourceState.Success)?.data
    val thermalTelemetry = (thermalState as? ResourceState.Success)?.data
    val screenTelemetry = (screenState as? ResourceState.Success)?.data
    val cameraTelemetry = (cameraState as? ResourceState.Success)?.data
    val systemTelemetry = (systemState as? ResourceState.Success)?.data
    val storageMountsTelemetry = (storageMountsState as? ResourceState.Success)?.data
    val codecsDrmTelemetry = (codecsDrmState as? ResourceState.Success)?.data
    val componentsTelemetry = (componentsState as? ResourceState.Success)?.data
    val wifiTelemetry = (wifiState as? ResourceState.Success)?.data
    val bluetoothTelemetry = (bluetoothState as? ResourceState.Success)?.data
    val networkSimTelemetry = (networkSimState as? ResourceState.Success)?.data
    val gnssTelemetry = (gnssState as? ResourceState.Success)?.data
    val usbTelemetry = (usbState as? ResourceState.Success)?.data
    val sensorsTelemetry = (sensorsState as? ResourceState.Success)?.data
    val inputTelemetry = (inputState as? ResourceState.Success)?.data

    val plateHeroOverride: (@Composable androidx.compose.foundation.layout.ColumnScope.(LabModuleSpec) -> Unit)? =
        when (viewModel.moduleId) {
            "overview" -> overviewTelemetry?.let { ov ->
                { mod -> OverviewPlateHero(overview = ov, availability = mod.availability) }
            }
            "soc" -> socTelemetry?.let { soc ->
                { mod -> SocPlateHero(soc = soc, availability = mod.availability) }
            }
            "memory" -> memoryTelemetry?.let { mem ->
                { mod -> MemoryPlateHero(memory = mem, availability = mod.availability) }
            }
            "thermal" -> thermalTelemetry?.let { thm ->
                { mod ->
                    ThermalPlateHero(
                        thermal = thm,
                        useFahrenheit = useFahrenheit,
                        availability = mod.availability,
                        rawZoneNames = thermalRawZoneNames
                    )
                }
            }
            "display" -> screenTelemetry?.let { scr ->
                { mod -> ScreenPlateHero(screen = scr, availability = mod.availability) }
            }
            "camera" -> cameraTelemetry?.let { cam ->
                { mod -> CameraPlateHero(camera = cam, availability = mod.availability) }
            }
            "os_build" -> systemTelemetry?.let { sys ->
                { mod -> SystemPlateHero(system = sys, availability = mod.availability) }
            }
            "storage" -> storageMountsTelemetry?.let { sto ->
                { mod ->
                    StorageMountsPlateHero(
                        storage = sto,
                        activeTab = selectedHeroSubTab.ifEmpty { "Storage" },
                        availability = mod.availability
                    )
                }
            }
            "drm" -> codecsDrmTelemetry?.let { drm ->
                { mod ->
                    CodecsDrmPlateHero(
                        telemetry = drm,
                        activeTab = selectedHeroSubTab.ifEmpty { "Video" },
                        availability = mod.availability
                    )
                }
            }
            "components" -> componentsTelemetry?.let { cmp ->
                { mod -> ComponentsPlateHero(components = cmp, availability = mod.availability) }
            }
            else -> connectivityPlateHeroOverride(
                moduleId = viewModel.moduleId,
                wifiTelemetry = wifiTelemetry,
                bluetoothTelemetry = bluetoothTelemetry,
                networkSimTelemetry = networkSimTelemetry,
                gnssTelemetry = gnssTelemetry,
                usbTelemetry = usbTelemetry,
                sensorsTelemetry = sensorsTelemetry,
                selectedSensorId = selectedSensorId,
                onTestAllSensors = launchTestAllSensors,
                inputTelemetry = inputTelemetry,
                maxPointersReached = maxPointersReached,
                capturedKeyCount = capturedKeyEvents.size,
                selectedHeroSubTab = selectedHeroSubTab
            )
        }

    val customBodyOverride: (LazyListScope.(LabModuleSpec, String) -> Unit)? =
        when (viewModel.moduleId) {
            "overview" -> overviewTelemetry?.let { ov ->
                { mod, _ ->
                    overviewModuleItems(
                        overview = ov.copy(availability = mod.availability),
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "soc" -> socTelemetry?.let { soc ->
                { mod, activeTab ->
                    socModuleItems(
                        soc = soc.copy(availability = mod.availability),
                        activeTab = activeTab,
                        isPaused = isPaused,
                        samplingRate = samplingRate,
                        gpuExtQuery = gpuExtQuery,
                        onTogglePaused = viewModel::togglePaused,
                        onSelectSamplingRate = viewModel::setSamplingRate,
                        onSelectCore = { core -> selectedCoreId = core.index },
                        onSelectGovernor = viewModel::selectClusterGovernor,
                        onOpenCpuMonitor = onOpenCpuMonitor,
                        onOpenCpuTimeInState = onOpenCpuTimeInState,
                        onGpuExtQueryChange = { gpuExtQuery = it },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "memory" -> memoryTelemetry?.let { mem ->
                { mod, _ ->
                    memoryModuleItems(
                        memory = mem.copy(availability = mod.availability),
                        isPaused = isPaused,
                        samplingRate = samplingRate,
                        onTogglePaused = viewModel::togglePaused,
                        onSelectSamplingRate = viewModel::setSamplingRate,
                        onOpenStorageModule = { onOpenModule("storage") },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "thermal" -> thermalTelemetry?.let { thm ->
                { mod, _ ->
                    thermalModuleItems(
                        thermal = thm.copy(availability = mod.availability),
                        isPaused = isPaused,
                        samplingRate = samplingRate,
                        useFahrenheit = useFahrenheit,
                        selectedZoneIds = selectedThermalZoneIds.toSet(),
                        searchQuery = thermalSearchQuery,
                        sortMode = thermalSortMode,
                        rawZoneNames = thermalRawZoneNames,
                        onTogglePaused = viewModel::togglePaused,
                        onSelectSamplingRate = viewModel::setSamplingRate,
                        onSelectUnit = viewModel::setUseFahrenheit,
                        onToggleZoneSeries = { zoneId ->
                            val current = selectedThermalZoneIds.toMutableList()
                            if (zoneId in current) {
                                if (current.size > 1) current.remove(zoneId)
                            } else {
                                current.add(zoneId)
                            }
                            selectedThermalZoneIds = current
                        },
                        onSearchQueryChange = { thermalSearchQuery = it },
                        onSelectSortMode = { thermalSortMode = it },
                        onToggleRawZoneNames = { thermalRawZoneNames = it },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "display" -> screenTelemetry?.let { scr ->
                { mod, _ ->
                    screenModuleItems(
                        screen = scr.copy(availability = mod.availability),
                        onOpenDisplayTests = onOpenDisplayTests,
                        onOpenCalibration = onOpenCalibration,
                        onStartRefreshRateTest = { showRefreshRateTest = true },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "camera" -> cameraTelemetry?.let { cam ->
                { mod, _ ->
                    cameraModuleItems(
                        camera = cam.copy(availability = mod.availability),
                        selectedLensId = selectedCameraLensId,
                        flashlightOn = flashlightOn,
                        onSelectLens = { lensId ->
                            selectedCameraLensId = lensId
                            val picked = cam.lenses.firstOrNull { it.id == lensId }
                            if (picked != null && !picked.hasTorchHardware && flashlightOn) {
                                currentTorchId?.let { applyTorch(it, false) }
                                flashlightOn = false
                            }
                        },
                        onToggleFlashlight = { enabled ->
                            val lens = cam.lenses.firstOrNull { it.id == selectedCameraLensId }
                                ?: cam.lenses.firstOrNull { it.hasTorchHardware }
                            val torchId = lens?.camera2Id
                            // Meticulous fix: "Camera in use" was shown
                            // even when the real reason was "no flash LED";
                            // and OFF was claimed even when turning off
                            // failed. Each outcome now says what happened.
                            if (enabled && torchId == null) {
                                onShowSnackbar("No flash LED on this device")
                            } else if (enabled && torchId != null && applyTorch(torchId, true)) {
                                flashlightOn = true
                                onShowSnackbar("Flashlight test ON")
                            } else if (!enabled) {
                                val id = currentTorchId
                                if (id == null || applyTorch(id, false)) {
                                    flashlightOn = false
                                    onShowSnackbar("Flashlight test OFF")
                                } else {
                                    onShowSnackbar("Could not turn off — camera in use")
                                }
                            } else {
                                onShowSnackbar("Camera in use")
                            }
                        },
                        onOpenPreviewPermissionSheet = { showCameraPermissionSheet = true },
                        onCopyCameraSpecs = { lens ->
                            triggerHaptic(false)
                            copyLabTextToClipboard(
                                context = context,
                                label = "${lens.chipLabel} Camera2 specs",
                                value = buildCameraLensClipboardText(lens),
                                isSensitive = false
                            )
                            onShowSnackbar("Copied ${lens.chipLabel} specs")
                        },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "os_build" -> systemTelemetry?.let { sys ->
                { mod, _ ->
                    systemModuleItems(
                        system = sys.copy(availability = mod.availability),
                        onCopyAll = {
                            triggerHaptic(false)
                            copyLabTextToClipboard(
                                context = context,
                                label = "System report",
                                value = buildSystemReportText(sys),
                                isSensitive = false
                            )
                            onShowSnackbar("Copied System details")
                        },
                        onOpenDetectionDetails = { showSystemDetectionSheet = true },
                        onOpenDeviceFeatures = { showSystemDeviceFeatures = true },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "storage" -> storageMountsTelemetry?.let { sto ->
                { mod, activeTab ->
                    storageMountsModuleItems(
                        storage = sto.copy(availability = mod.availability),
                        activeTab = activeTab,
                        selectedFsFilter = storageFsFilter,
                        hidePseudoFs = hidePseudoFs,
                        onSelectFsFilter = { storageFsFilter = it },
                        onToggleHidePseudo = { hidePseudoFs = it },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "drm" -> codecsDrmTelemetry?.let { drm ->
                { mod, activeTab ->
                    codecsDrmModuleItems(
                        telemetry = drm.copy(availability = mod.availability),
                        activeTab = activeTab,
                        codecQuery = codecQuery,
                        roleFilter = codecRoleFilter,
                        hwFilter = codecHwFilter,
                        onQueryChange = { codecQuery = it },
                        onSelectRoleFilter = { codecRoleFilter = it },
                        onSelectHwFilter = { codecHwFilter = it },
                        onSelectCodec = { selectedCodec = it },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            "components" -> componentsTelemetry?.let { cmp ->
                { mod, _ ->
                    componentsModuleItems(
                        components = cmp.copy(availability = mod.availability),
                        rootModeEnabled = componentsRootMode,
                        showBusAddresses = componentsShowBusAddresses,
                        onToggleRootMode = { componentsRootMode = it },
                        onToggleShowAddresses = { componentsShowBusAddresses = it },
                        onOpenInfo = { t, b -> localInfoSheet = t to b },
                        onShowToast = onShowSnackbar
                    )
                }
            }
            else -> connectivityBodyOverride(
                moduleId = viewModel.moduleId,
                viewModel = viewModel,
                wifiTelemetry = wifiTelemetry,
                bluetoothTelemetry = bluetoothTelemetry,
                networkSimTelemetry = networkSimTelemetry,
                gnssTelemetry = gnssTelemetry,
                usbTelemetry = usbTelemetry,
                sensorsTelemetry = sensorsTelemetry,
                selectedSensorId = selectedSensorId,
                isPaused = isPaused,
                onSelectSensor = { id -> selectedSensorId = id },
                onClearSelectedSensor = { selectedSensorId = null },
                inputTelemetry = inputTelemetry,
                activePointers = activeTouchPointers,
                maxPointersReached = maxPointersReached,
                gestureLog = gestureLog,
                keyEvents = capturedKeyEvents,
                onPointersUpdated = { next ->
                    activeTouchPointers = next
                    if (next.size > maxPointersReached) maxPointersReached = next.size
                },
                onGestureDetected = { kind, detail ->
                    val id = gestureNonce++
                    gestureLog = (listOf(TouchGestureEvent(id, kind, detail)) + gestureLog).take(12)
                },
                onOpenFullscreenTouchLab = { showFullscreenTouchLab = true },
                onResetTouchLab = {
                    activeTouchPointers = emptyList()
                    maxPointersReached = 0
                    gestureLog = emptyList()
                    latencySumMs = 0f
                    latencySamples = 0
                    onShowSnackbar("Touch lab reset")
                },
                onRecordKeyEvent = { name, code, action ->
                    val id = keyEventNonce++
                    val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
                    capturedKeyEvents = (listOf(KeyEventRecord(id, name, code, action, ts)) + capturedKeyEvents).take(16)
                },
                onClearKeyEvents = {
                    capturedKeyEvents = emptyList()
                    onShowSnackbar("Key log cleared")
                },
                gnssLiveActive = gnssLiveActive,
                samplingRate = samplingRate,
                imeiData = imeiData,
                imeiRevealed = imeiRevealed,
                selectedWifiChannelBand = selectedWifiChannelBand,
                onSelectWifiChannelBand = { selectedWifiChannelBand = it },
                onToggleImeiReveal = { imeiRevealed = !imeiRevealed },
                onRequestBtScanSheet = { showBtScanPermissionSheet = true },
                onOpenGnssPermissionSheet = { showGnssPermissionSheet = true },
                onGrantGnssPermission = {
                    gnssPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                },
                onSelectInputDevice = { dev -> selectedInputDevice = dev },
                onRunSensorTest = launchSingleSensorTest,
                onTestAllSensors = launchTestAllSensors,
                onOpenSensorInfoSheet = { sen -> selectedSensorInfo = sen },
                onOpenAllSensors = { showAllSensorsDialog = true },
                measuredLatencyLabel = measuredLatencyLabel,
                onLatencySample = onLatencySample,
                onOpenInfo = { t, b -> localInfoSheet = t to b },
                onShowToast = onShowSnackbar
            )
        }

    val useControlledSubTab = viewModel.moduleId in setOf("storage", "drm", "cellular", "input")

    ModuleScaffold(
        moduleState = moduleState,
        fallbackTitle = fallbackTitle,
        onBack = {
            if (selectedSensorId != null && viewModel.moduleId == "sensors") {
                selectedSensorId = null
            } else {
                onBack()
            }
        },
        onCopySection = { mod ->
            triggerHaptic(false)
            copyLabTextToClipboard(
                context = context,
                label = mod.name,
                value = viewModel.buildSectionText(mod),
                isSensitive = false
            )
            onShowSnackbar("Copied ${mod.name} summary")
        },
        onOpenReportBuilder = onOpenReportBuilder,
        onShowToast = onShowSnackbar,
        onRetry = viewModel::retry,
        onGrantPermission = { mod ->
            when (mod.id) {
                "wifi" -> {
                    wifiPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.NEARBY_WIFI_DEVICES
                        )
                    )
                }
                "bluetooth" -> {
                    btPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.BLUETOOTH_SCAN,
                            Manifest.permission.BLUETOOTH_CONNECT
                        )
                    )
                }
                "cellular", "nfc_uwb" -> {
                    // W6.3 — the Network & SIM (and NFC & UWB, same
                    // telemetry) banner: phone state for SIM/signal, fine
                    // location for the cell tower list.
                    phonePermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_PHONE_STATE,
                            Manifest.permission.ACCESS_FINE_LOCATION
                        )
                    )
                }
                "gnss" -> {
                    // W6.4 — real system dialog (was a "(UI only)" toast).
                    gnssPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                }
                "sensors" -> { viewModel.grantActivityRecognitionPermission(); onShowSnackbar("Activity recognition permission granted (UI only)") }
                else -> onShowSnackbar("Permission request preview (UI only)")
            }
        },
        externalSelectedTab = if (useControlledSubTab) selectedHeroSubTab else null,
        onSelectTab = if (useControlledSubTab) { { selectedHeroSubTab = it } } else null,
        suppressDefaultAdvanced = viewModel.moduleId == "display",
        plateHeroOverride = plateHeroOverride,
        customBodyOverride = customBodyOverride,
        modifier = modifier
    )

    val activeCore: CpuCoreTelemetry? = remember(selectedCoreId, socTelemetry) {
        selectedCoreId?.let { id -> socTelemetry?.allCores?.firstOrNull { it.index == id } }
    }
    if (activeCore != null) {
        CoreDetailSheet(
            core = activeCore,
            onOpenCpuMonitor = onOpenCpuMonitor,
            onOpenCpuTimeInState = onOpenCpuTimeInState,
            onDismiss = { selectedCoreId = null },
            onShowToast = onShowSnackbar
        )
    }

    if (showRefreshRateTest) {
        DisplayFullscreenTestOverlay(
            pattern = DisplayTestPattern.REFRESH_RATE,
            onNextTest = { showRefreshRateTest = false },
            onExit = { showRefreshRateTest = false }
        )
    }

    if (showCameraPermissionSheet) {
        val activeLens = cameraTelemetry?.lenses?.firstOrNull { it.id == selectedCameraLensId }
            ?: cameraTelemetry?.lenses?.firstOrNull()
        CameraPreviewPermissionSheet(
            lensLabel = activeLens?.chipLabel ?: "selected",
            onGrantPreviewOnly = {
                showCameraPermissionSheet = false
                onShowSnackbar("Camera preview ready for ${activeLens?.chipLabel ?: "Camera"} (UI only)")
            },
            onDismiss = { showCameraPermissionSheet = false }
        )
    }

    if (showSystemDetectionSheet && systemTelemetry != null) {
        SystemDetectionDetailsSheet(
            system = systemTelemetry,
            onCopyProperties = { payload ->
                triggerHaptic(false)
                copyLabTextToClipboard(
                    context = context,
                    label = "Detection properties",
                    value = payload,
                    isSensitive = false
                )
                onShowSnackbar("Copied detection properties")
            },
            onDismiss = { showSystemDetectionSheet = false }
        )
    }

    if (showSystemDeviceFeatures && systemTelemetry != null) {
        com.shabab.rubidium.ui.lab.modules.SystemDeviceFeaturesDialog(
            system = systemTelemetry,
            onShowToast = onShowSnackbar,
            onDismiss = { showSystemDeviceFeatures = false }
        )
    }

    selectedCodec?.let { codec ->
        CodecDetailSheet(
            codec = codec,
            onDismiss = { selectedCodec = null },
            onShowToast = onShowSnackbar
        )
    }

    if (showBtScanPermissionSheet) {
        BluetoothScanPermissionSheet(
            onGrantAndScan = {
                showBtScanPermissionSheet = false
                // W6.2 — the real dialog first; the scan starts in the
                // launcher's result callback only if the user grants.
                btScanAfterGrant = true
                btPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.BLUETOOTH_SCAN,
                        Manifest.permission.BLUETOOTH_CONNECT
                    )
                )
            },
            onDismiss = { showBtScanPermissionSheet = false }
        )
    }

    if (showGnssPermissionSheet) {
        GnssPermissionExplainerSheet(
            hasPermission = gnssTelemetry?.hasLocationPermission == true,
            onGrantPermission = {
                showGnssPermissionSheet = false
                // W6.4 — real system dialog (was a "(UI only)" toast).
                gnssPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            },
            onDismiss = { showGnssPermissionSheet = false }
        )
    }

    if (showSensorsTestAllSheet && sensorsTelemetry != null) {
        SensorsTestAllSummarySheet(
            sensors = sensorsTelemetry.sensors,
            onRunAllAgain = {
                showSensorsTestAllSheet = false
                launchTestAllSensors()
            },
            onCopySummary = {
                triggerHaptic(false)
                val summaryText = sensorsTelemetry.sensors.joinToString("\n") {
                    "${it.name}: ${it.testOutcome.label}"
                }
                copyLabTextToClipboard(
                    context = context,
                    label = "Sensors self-test",
                    value = summaryText,
                    isSensitive = false
                )
                onShowSnackbar("Copied sensor test summary")
            },
            onDismiss = { showSensorsTestAllSheet = false }
        )
    }

    val activeSensorTestId = sensorTestQueue.getOrNull(sensorTestQueueIndex)
    val activeSensorTestDef = activeSensorTestId?.let { HardwareTestCatalog.findById(it) }
    if (viewModel.moduleId == "sensors" && activeSensorTestDef != null) {
        val isSupported = viewModel.isSensorTestSupported(activeSensorTestDef.id)
        TestScaffold(
            test = activeSensorTestDef,
            previousResult = null,
            isSupported = isSupported,
            wizardStepNumber = if (sensorTestQueueIsWizard) sensorTestQueueIndex + 1 else null,
            wizardTotalSteps = if (sensorTestQueueIsWizard) sensorTestQueue.size else null,
            onComplete = { status, note, measuredValues ->
                viewModel.recordSensorTestResult(
                    sensorOrTestId = activeSensorTestDef.id,
                    status = status,
                    note = note,
                    measuredValues = measuredValues
                )
                val nextIndex = sensorTestQueueIndex + 1
                if (nextIndex < sensorTestQueue.size) {
                    sensorTestQueueIndex = nextIndex
                } else {
                    val finishedWizard = sensorTestQueueIsWizard
                    sensorTestQueue = emptyList()
                    sensorTestQueueIndex = 0
                    sensorTestQueueIsWizard = false
                    if (finishedWizard) {
                        showSensorsTestAllSheet = true
                    } else {
                        onShowSnackbar("${activeSensorTestDef.title}: ${status.label}")
                    }
                }
            },
            onPauseOrExit = {
                sensorTestQueue = emptyList()
                sensorTestQueueIndex = 0
                sensorTestQueueIsWizard = false
            }
        ) {
            HardwareSensorTestBody(activeSensorTestDef.id)
        }
    }

    if (showFullscreenTouchLab) {
        FullscreenTouchLabDialog(
            activePointers = activeTouchPointers,
            maxPointersReached = maxPointersReached,
            gestureLog = gestureLog,
            onPointersUpdated = { next ->
                activeTouchPointers = next
                if (next.size > maxPointersReached) maxPointersReached = next.size
            },
            onGestureDetected = { kind, detail ->
                val id = gestureNonce++
                gestureLog = (listOf(TouchGestureEvent(id, kind, detail)) + gestureLog).take(12)
            },
            onReset = {
                activeTouchPointers = emptyList()
                maxPointersReached = 0
                gestureLog = emptyList()
                latencySumMs = 0f
                latencySamples = 0
                onShowSnackbar("Touch lab reset")
            },
            onDismiss = { showFullscreenTouchLab = false },
            onLatencySample = onLatencySample
        )
    }

    selectedInputDevice?.let { dev ->
        InputDeviceDetailSheet(
            device = dev,
            onDismiss = { selectedInputDevice = null },
            onShowToast = onShowSnackbar
        )
    }

    selectedSensorInfo?.let { sensor ->
        SensorInfoSheet(
            sensor = sensor,
            onOpenLiveView = { selectedSensorId = sensor.id },
            onDismiss = { selectedSensorInfo = null },
            onShowToast = onShowSnackbar
        )
    }

    if (showAllSensorsDialog && sensorsTelemetry != null) {
        AllSensorsDialog(
            telemetry = sensorsTelemetry,
            onSelectSensor = { id -> selectedSensorId = id },
            onGrantActivityPermission = {
                viewModel.grantActivityRecognitionPermission()
                onShowSnackbar("Activity recognition permission granted (UI only)")
            },
            onOpenInfo = { t, b -> localInfoSheet = t to b },
            onDismiss = { showAllSensorsDialog = false }
        )
    }

    localInfoSheet?.let { (title, body) ->
        InfoSheet(
            title = title,
            explanation = body,
            onDismiss = { localInfoSheet = null }
        )
    }
}


