# Lifecycle audit (W10.6)

Static audit (2026-12-06) of every `registerReceiver`,
`registerListener`, `registerCallback`, `AudioRecord`, `Camera`,
`LocationManager.request*`, `startDiscovery` and `ContentObserver`
in `app/src/main/java`. Each entry names the matching release and
where it is tied to lifecycle. No leaked registration was found in
production code; the two app-lifetime observers are intentional (see
§2). On-device `dumpsys` proof is still pending — see §3.

## 1. Paired register / release

| Registration | Release | Tied to |
|---|---|---|
| `SensorLiveSource` — `SensorManager.registerListener` (live sensor flow) | `unregisterListener` in `awaitClose` | Flow collection; leaving the screen cancels the flow |
| `SensorLiveSource` — one-shot probe `registerListener` | immediate `unregisterListener` after the probe read | Same function |
| `RealHardwareRepository` legacy sensors — `startLegacyListeners` registers all legacy sensors | `stopLegacyListeners` in the `finally` of `observeSensors` | Flow collection |
| `RealThermalRepository.registerListener` | `unregisterListener`, via `RealLabRepository` `.onStart { register }` / `.onCompletion { unregister }` | Thermal module flow collection |
| `AudioDeviceReader.registerCallback` | `unregisterCallback`, via `RealLabRepository` `.onStart` / `.onCompletion` | Audio module flow collection |
| `DisplayTelemetryReader` brightness `ContentObserver` | `unregisterContentObserver` in `awaitClose` | Flow collection |
| `SystemBrightnessSource` `ContentObserver` | `unregisterContentObserver` in `awaitClose` | Flow collection |
| `WifiTelemetryReader` — `registerNetworkCallback`, `registerScanResultsCallback` | `unregisterNetworkCallback` / `unregisterScanResultsCallback` on release | Refcounted acquire/release by the Lab Wi-Fi module |
| `TelephonyTelemetryReader` — `TelephonyCallback` | unregister on `release()` | Refcounted acquire/release |
| `BluetoothTelemetryReader` — state `BroadcastReceiver` + BLE `startScan` + classic `startDiscovery` | `stopScan()` (BLE `stopScan` + `cancelDiscovery` + `unregisterReceiver`) in `release()`; a 10 s `scanStopJob` stops scans even if the caller forgets | Refcounted acquire/release; scan auto-stops after 10 s |
| `GnssTelemetryReader` — `requestLocationUpdates` + `registerGnssStatusCallback` | `removeUpdates` + `unregisterGnssStatusCallback` in `stop()`; `RealLabRepository.observeGnssTelemetry` calls `stop()` in `.onCompletion` | GNSS module flow collection |
| `UsbTelemetryReader` — USB `BroadcastReceiver` | `unregisterReceiver` in `release()` | Refcounted acquire/release |
| `RealAppRepository` package `BroadcastReceiver` | `unregisterReceiver` in `releasePackageReceiver()` | Refcounted acquire/release around `observeApps` |
| `BatteryMonitorService` — battery `BroadcastReceiver` | `unregisterReceiver` in `onDestroy` | Service lifecycle |
| `CameraPreviewTest` — `ProcessCameraProvider.bindToLifecycle` | `unbindAll()` in `DisposableEffect.onDispose` and on stop | Composable lifecycle |
| `SoundAudioTests` / `SoundMicArrayLoopbackTests` — `AudioRecord` via `openRawAudioRecord`, `AudioTrack` | `audioRecord?.release()` / `track?.release()` in `finally` / stop paths | Test stop |
| `ConnectivityLocationNfcTests` — `requestLocationUpdates` + `registerGnssStatusCallback` | `stopListeners()` (`removeUpdates` + `unregisterGnssStatusCallback`) on `ON_PAUSE` and `onDispose` | Lifecycle observer + `DisposableEffect` |
| `ConnectivityRadioTests`, `ConnectivityTelephonyPowerTests`, `ControlsExtendedTests`, `ControlsHardwareTests`, `PowerAndUsbTests` — `registerReceiver` | `unregisterReceiver` in `finally` / `onDispose` | Test stop |
| `AmbientHost` — brightness `ContentObserver` + battery `BroadcastReceiver` | `unregisterContentObserver` / `unregisterReceiver` in `DisposableEffect.onDispose` | Composable lifecycle |
| `AtomicMetalFinish` — `SensorManager.registerListener` (ambient tilt) | `unregisterListener` in `DisposableEffect.onDispose` | Composable lifecycle |
| `CapabilityProbe`, `RealDeviceIdentityRepository`, `BatteryReadings` — `registerReceiver(null, ACTION_BATTERY_CHANGED)` | None needed: a null receiver only reads the sticky intent, it registers nothing | One-shot read |
| `UsbTelemetryReader.readStickyUsbState` — `registerReceiver(null, ACTION_USB_STATE)` | None needed (same sticky-read pattern) | One-shot read |

## 2. Intentional app-lifetime registrations (not leaks)

| Registration | Why it is never unregistered |
|---|---|
| `RealFileRepository` — `ContentObserver` on `MediaStore.Files` (registered in `init`) | The repository is a process-lifetime singleton owned by `RubidiumContainer`; the observer is what keeps the file index live. Unregistering it would break the Files home numbers. It holds no sensor, camera, audio or location resource — `dumpsys` for those subsystems is unaffected. |
| `RealScreenshotRepository` — `ContentObserver` on `MediaStore.Images` (registered in `init`) | Same: process-lifetime singleton; the observer is what re-scans on new screenshots. No sensor/camera/audio/location resource held. |

Both observers are registered once per process (the container builds
each repository once) and die with the process. If a future change
ever makes either repository short-lived, it must gain a `close()` that
unregisters its observer.

## 3. On-device verification still pending (Shabab's side)

Static audit cannot prove the runtime holds nothing. After a
5-minute tour of all tabs and tools, returning Home, run:

```
adb shell dumpsys sensorservice | grep -i rubidium
adb shell dumpsys media.camera | grep -i rubidium
adb shell dumpsys audio | grep -i rubidium
adb shell dumpsys location | grep -i rubidium
```

Expected: no Rubidium sensor listeners, no camera clients, no audio
recording clients, no location listeners. Note the dumpsys commands
show nothing held even for the two §2 observers — they are
`ContentObserver`s on MediaStore, not sensor/camera/audio/location
registrations, so they never appear in these four dumps.
