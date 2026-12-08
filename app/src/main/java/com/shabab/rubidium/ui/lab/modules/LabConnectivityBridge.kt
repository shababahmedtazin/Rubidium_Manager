package com.shabab.rubidium.ui.lab.modules

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.model.BluetoothTelemetry
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.InputDeviceEntry
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.KeyEventRecord
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.LabSensorEntry
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.data.model.UsbPortMode
import com.shabab.rubidium.data.model.UsbTelemetry
import com.shabab.rubidium.data.model.WifiTelemetry
import com.shabab.rubidium.ui.lab.LabModuleViewModel

internal fun connectivityPlateHeroOverride(
    moduleId: String,
    wifiTelemetry: WifiTelemetry?,
    bluetoothTelemetry: BluetoothTelemetry?,
    networkSimTelemetry: NetworkSimTelemetry?,
    gnssTelemetry: GnssTelemetry?,
    usbTelemetry: UsbTelemetry?,
    sensorsTelemetry: SensorsModuleTelemetry?,
    selectedSensorId: String?,
    onTestAllSensors: () -> Unit,
    inputTelemetry: InputModuleTelemetry?,
    maxPointersReached: Int,
    capturedKeyCount: Int,
    selectedHeroSubTab: String
): (@Composable ColumnScope.(LabModuleSpec) -> Unit)? = when (moduleId) {
    "wifi" -> wifiTelemetry?.let { wifi ->
        { mod -> WifiPlateHero(wifi = wifi, availability = mod.availability) }
    }
    "bluetooth" -> bluetoothTelemetry?.let { bt ->
        { mod -> BluetoothPlateHero(bt = bt, availability = mod.availability) }
    }
    "cellular" -> networkSimTelemetry?.let { net ->
        { mod ->
            NetworkSimPlateHero(
                telemetry = net,
                activeTab = selectedHeroSubTab.ifEmpty { "Mobile" },
                availability = mod.availability
            )
        }
    }
    "nfc_uwb" -> networkSimTelemetry?.let { net ->
        { mod ->
            NetworkSimPlateHero(
                telemetry = net,
                activeTab = "NFC & UWB",
                availability = mod.availability
            )
        }
    }
    "gnss" -> gnssTelemetry?.let { gnss ->
        { mod -> GnssPlateHero(gnss = gnss, availability = mod.availability) }
    }
    "haptics_usb", "usb" -> usbTelemetry?.let { usb ->
        { mod -> UsbPlateHero(usb = usb, availability = mod.availability) }
    }
    "sensors" -> sensorsTelemetry?.let { sen ->
        { mod ->
            val selected = selectedSensorId?.let { id -> sen.sensors.firstOrNull { it.id == id } }
            SensorsPlateHero(
                telemetry = sen,
                selectedSensor = selected,
                availability = mod.availability,
                onTestAll = onTestAllSensors
            )
        }
    }
    "input" -> inputTelemetry?.let { inp ->
        { mod ->
            InputPlateHero(
                telemetry = inp,
                activeTab = selectedHeroSubTab.ifEmpty { "Touch" },
                maxPointersReached = maxPointersReached,
                capturedKeyCount = capturedKeyCount,
                availability = mod.availability
            )
        }
    }
    else -> null
}

internal fun connectivityBodyOverride(
    moduleId: String,
    viewModel: LabModuleViewModel,
    wifiTelemetry: WifiTelemetry?,
    bluetoothTelemetry: BluetoothTelemetry?,
    networkSimTelemetry: NetworkSimTelemetry?,
    gnssTelemetry: GnssTelemetry?,
    usbTelemetry: UsbTelemetry?,
    sensorsTelemetry: SensorsModuleTelemetry?,
    selectedSensorId: String?,
    isPaused: Boolean,
    onSelectSensor: (String) -> Unit,
    onClearSelectedSensor: () -> Unit,
    inputTelemetry: InputModuleTelemetry?,
    activePointers: List<TouchPointerSnapshot>,
    maxPointersReached: Int,
    gestureLog: List<TouchGestureEvent>,
    keyEvents: List<KeyEventRecord>,
    onPointersUpdated: (List<TouchPointerSnapshot>) -> Unit,
    onGestureDetected: (String, String) -> Unit,
    onOpenFullscreenTouchLab: () -> Unit,
    onResetTouchLab: () -> Unit,
    onRecordKeyEvent: (String, Int, String) -> Unit,
    onClearKeyEvents: () -> Unit,
    gnssLiveActive: Boolean,
    samplingRate: LabSamplingRate,
    imeiData: ImeiData,
    imeiRevealed: Boolean,
    selectedWifiChannelBand: String,
    onSelectWifiChannelBand: (String) -> Unit,
    onToggleImeiReveal: () -> Unit,
    onRequestBtScanSheet: () -> Unit,
    onOpenGnssPermissionSheet: () -> Unit,
    // W6.4 — real GNSS permission dialog launcher (LabModuleScreen).
    onGrantGnssPermission: () -> Unit = {},
    onSelectInputDevice: (InputDeviceEntry) -> Unit = {},
    onRunSensorTest: (String) -> Unit = { id -> viewModel.runSensorTest(id) },
    onTestAllSensors: () -> Unit = {},
    onOpenSensorInfoSheet: (LabSensorEntry) -> Unit = {},
    onOpenAllSensors: () -> Unit = {},
    measuredLatencyLabel: String? = null,
    onLatencySample: (Float) -> Unit = {},
    onOpenInfo: (String, String) -> Unit,
    onShowToast: (String) -> Unit
): (LazyListScope.(LabModuleSpec, String) -> Unit)? = when (moduleId) {
    "wifi" -> wifiTelemetry?.let { wifi ->
        { mod, _ ->
            wifiModuleItems(
                wifi = wifi.copy(availability = mod.availability),
                selectedChannelBand = selectedWifiChannelBand,
                onSelectChannelBand = onSelectWifiChannelBand,
                onGrantPermission = {
                    viewModel.grantWifiPermission()
                },
                onScan = viewModel::triggerWifiScan,
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast,
                isPaused = isPaused,
                samplingRate = samplingRate,
                onTogglePaused = viewModel::togglePaused,
                onSelectSamplingRate = viewModel::setSamplingRate
            )
        }
    }
    "bluetooth" -> bluetoothTelemetry?.let { bt ->
        { mod, _ ->
            bluetoothModuleItems(
                bt = bt.copy(availability = mod.availability),
                onGrantPermission = {
                    // W6.2 — only the fake's flag flip; in real mode the
                    // repository is a no-op and the banner already toasted.
                    // (Was: a "(UI only)" toast claiming the grant.)
                    viewModel.grantBluetoothPermission()
                },
                onRequestScanWithBanner = onRequestBtScanSheet,
                onScanNearby = viewModel::triggerBluetoothScan,
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast
            )
        }
    }
    "cellular" -> networkSimTelemetry?.let { net ->
        { mod, activeTab ->
            networkSimModuleItems(
                telemetry = net.copy(availability = mod.availability),
                activeTab = activeTab,
                imeiData = imeiData,
                imeiRevealed = imeiRevealed,
                onToggleImeiReveal = onToggleImeiReveal,
                onRefreshCellInfo = viewModel::refreshCellInfo,
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast,
                isPaused = isPaused,
                samplingRate = samplingRate,
                onTogglePaused = viewModel::togglePaused,
                onSelectSamplingRate = viewModel::setSamplingRate
            )
        }
    }
    "nfc_uwb" -> networkSimTelemetry?.let { net ->
        { mod, _ ->
            networkSimModuleItems(
                telemetry = net.copy(availability = mod.availability),
                activeTab = "NFC & UWB",
                imeiData = imeiData,
                imeiRevealed = imeiRevealed,
                onToggleImeiReveal = onToggleImeiReveal,
                onRefreshCellInfo = viewModel::refreshCellInfo,
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast
            )
        }
    }
    "gnss" -> gnssTelemetry?.let { gnss ->
        { mod, _ ->
            gnssModuleItems(
                gnss = gnss.copy(availability = mod.availability),
                liveActive = gnssLiveActive,
                samplingRate = samplingRate,
                onToggleLive = viewModel::toggleGnssLive,
                onSelectSamplingRate = viewModel::setSamplingRate,
                onGrantPermission = onGrantGnssPermission,
                onOpenPermissionExplainer = onOpenGnssPermissionSheet,
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast
            )
        }
    }
    "haptics_usb", "usb" -> usbTelemetry?.let { usb ->
        { mod, _ ->
            usbModuleItems(
                usb = usb.copy(availability = mod.availability),
                onSelectMode = { mode: UsbPortMode -> viewModel.setUsbPortMode(mode) },
                onGrantPeripheralAccess = { entry -> viewModel.grantUsbPeripheralAccess(entry.id) },
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast
            )
        }
    }
    "sensors" -> sensorsTelemetry?.let { sen ->
        { mod, _ ->
            sensorsModuleItems(
                telemetry = sen.copy(availability = mod.availability),
                selectedSensorId = selectedSensorId,
                samplingRate = samplingRate,
                isHeld = isPaused,
                onSelectSensor = onSelectSensor,
                onClearSelectedSensor = onClearSelectedSensor,
                onGrantActivityPermission = {
                    viewModel.grantActivityRecognitionPermission()
                    onShowToast("Activity recognition permission granted (UI only)")
                },
                onToggleHold = viewModel::togglePaused,
                onSelectSamplingRate = viewModel::setSamplingRate,
                onResetSensor = { id ->
                    viewModel.resetSensorHistory(id)
                    onShowToast("Sensor trace reset")
                },
                onRunSensorTest = onRunSensorTest,
                onTestAllSensors = onTestAllSensors,
                onOpenSensorInfoSheet = onOpenSensorInfoSheet,
                onOpenAllSensors = onOpenAllSensors,
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast
            )
        }
    }
    "input" -> inputTelemetry?.let { inp ->
        { mod, activeTab ->
            inputModuleItems(
                telemetry = inp.copy(availability = mod.availability),
                activeTab = activeTab,
                activePointers = activePointers,
                maxPointersReached = maxPointersReached,
                gestureLog = gestureLog,
                keyEvents = keyEvents,
                onPointersUpdated = onPointersUpdated,
                onGestureDetected = onGestureDetected,
                onOpenFullscreenTouchLab = onOpenFullscreenTouchLab,
                onResetTouchLab = onResetTouchLab,
                onRecordKeyEvent = onRecordKeyEvent,
                onClearKeyEvents = onClearKeyEvents,
                onSelectDevice = onSelectInputDevice,
                onOpenInfo = onOpenInfo,
                onShowToast = onShowToast,
                measuredLatencyLabel = measuredLatencyLabel,
                onLatencySample = onLatencySample
            )
        }
    }
    else -> null
}

