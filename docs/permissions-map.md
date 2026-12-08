# Permissions map (W10.6)

Every permission in `app/src/main/AndroidManifest.xml`, mapped to the
feature that needs it. Dangerous / runtime permissions are requested
in-app from the Permissions center or the screen that needs them;
special-access permissions open their system Settings screen; normal
permissions need no prompt. Reviewed 2026-12-06 against the manifest
and the code that uses each permission.

## Runtime (dangerous) — requested in-app

| Permission | Feature | Requested from |
|---|---|---|
| `CAMERA` | Camera tests, camera Lab module, photo capture in used-check | Permissions center (Camera row), Lab module screen |
| `RECORD_AUDIO` | Microphone tests, sound meter, acoustic loopback | Permissions center (Microphone row), Lab audio tests |
| `ACCESS_FINE_LOCATION` | Wi-Fi scans, GNSS, location Lab module | Permissions center (Location row), Lab GNSS / Wi-Fi screens |
| `ACCESS_COARSE_LOCATION` | Wi-Fi scans, nearby-device features | Permissions center (Location row) |
| `NEARBY_WIFI_DEVICES` | Wi-Fi scan result names (Android 12+) | Permissions center (Nearby devices row), Lab Wi-Fi screen |
| `BLUETOOTH_SCAN` (`neverForLocation`) | Bluetooth discovery (never derives location) | Permissions center (Bluetooth row), Lab Bluetooth screen |
| `BLUETOOTH_CONNECT` | Bluetooth device details | Permissions center (Bluetooth row), Lab Bluetooth screen |
| `READ_PHONE_STATE` | SIM / network / call diagnostics, telephony module | Permissions center (Phone state row), Lab Network & SIM |
| `ACTIVITY_RECOGNITION` | Step-counter test | Permissions center (Activity recognition row), sensor tests |
| `POST_NOTIFICATIONS` | Battery monitor / alarms / data-plan notifications | Permissions center (Notifications row — status via `NotificationManagerCompat.areNotificationsEnabled()`); also the runtime request on Android 13+ |
| `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_MEDIA_AUDIO` | Limited (MediaStore-scoped) file index + screenshots when all-files access is off | Files / Screenshots (MediaStore fallback) |

## Special access — granted only in system Settings

| Permission / access | Feature | System screen |
|---|---|---|
| Usage access (`PACKAGE_USAGE_STATS`, AppOps) | Per-app foreground time, drain metrics, unused apps | `Settings.ACTION_USAGE_ACCESS_SETTINGS` |
| All-files access (`MANAGE_EXTERNAL_STORAGE`) | Full file walk, cleaner, duplicate finder, APKs | `Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` |
| Write settings (`WRITE_SETTINGS`) | Display calibration + brightness presets | `Settings.ACTION_MANAGE_WRITE_SETTINGS` |
| Install unknown apps (`REQUEST_INSTALL_PACKAGES`) | APK inspector / backup restore installs via PackageInstaller | `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` |

## Normal permissions — no prompt

| Permission | Feature |
|---|---|
| `INTERNET` | TAC blacklist check (user key), NDT7 speed test, TCP ping |
| `ACCESS_NETWORK_STATE` | Connectivity / network-type reads |
| `CHANGE_NETWORK_STATE` | Cellular data check (requests a cellular network) |
| `ACCESS_WIFI_STATE` / `CHANGE_WIFI_STATE` | Wi-Fi state + analyzer |
| `HIGH_SAMPLING_RATE_SENSORS` | Fastest sensor sampling |
| `MODIFY_AUDIO_SETTINGS` | Audio routing for loopback / sound tests |
| `USE_BIOMETRIC` | Biometric unlock test |
| `NFC` | NFC presence / tag test |
| `VIBRATE` | Haptics |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_DATA_SYNC` + `FOREGROUND_SERVICE_SPECIAL_USE` | Battery monitor foreground service (specialUse) + backup/data-sync workers |
| `RECEIVE_BOOT_COMPLETED` | Restart the battery monitor after reboot |
| `QUERY_ALL_PACKAGES` | Full installed-apps list (personal sideload build) |
| `REQUEST_DELETE_PACKAGES` | System uninstall dialog |
| `READ_EXTERNAL_STORAGE` (maxSdkVersion 32) | Media read on API ≤ 32 only |

## Notes

- `BLUETOOTH_SCAN` carries `neverForLocation`: the app never derives
  physical location from Bluetooth scan results, so no location
  permission is needed alongside it for discovery.
- No permission in the manifest is unused: every entry above names its
  feature. `POST_NOTIFICATIONS` is the only one that is both a runtime
  permission and a special-access-style check (notification enablement).
- The stored DataStore permission flags (`permUsageAccess` etc.) are
  NOT a source of truth since W10.6 — the Permissions center reads
  live status from `PermissionManager` (see `docs/blockers.md`, W10.6).
