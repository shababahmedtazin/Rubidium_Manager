# Remaining fakes — final grep audit (W9.5.8, updated W10.6)

Written 2026-12-06 as part of W9.5.8, updated for the W10.6 final
audit. Method: `grep -rn "Fake[A-Z]"` over `app/src/main/java`,
then traced every hit back to the production service locator
(`RubidiumContainer`, `useRealData = true`, the default the app
launches with) to decide whether it can reach the user.
**Honest headline: the app is NOT fake-free in production.**
The fakes below are user-visible on a real phone today. W9.5 fixed
the ones inside its own scope (suggestions, resume, Home usage,
Power LEDs, glance floors) plus one cheap audit fix (charger seeds,
§1.2); W10 fixed §1.2 persistence, §1.3, §1.4 and §1.6; W10.6 fixed
the charge-limit split (§1.1) and the Permissions-center stored-flag
status (§1.8). What is left is listed here, not hidden.

Counts: `data/fake/` holds 18 files. Of the repositories the
container builds with `useRealData = true`, **1 still delegates
live user-facing methods to a fake**: `RealHardwareRepository`
(the `HardwareRepository` methods it does not override — see
§1.1, now only the dev simulation setters and `refresh`).
**Fixed in W10.4:** `RealUtilityRepository` charger
comparisons are now persisted in DataStore (§1.2), and the spec
check / battery log / condition report are now real via
`RealUsedPhoneRepository` (§1.3). `RealLabRepository`
delegates only static catalog + availability simulation, no
measurements.

## 1. Reachable in production (useRealData = true)

### 1.1 FakeHardwareRepository — via RealHardwareRepository (`by` delegation)

`RealHardwareRepository` now overrides battery telemetry, sensors,
display panel / calibration / brightness, **Device info
(`observeDeviceInfo`, W10.1b), the Lab hub summary
(`observeLabHubSummary`, W10.1b) and the charging history on
`BatteryTelemetry` (W10.1b, from the W9.1 Room `battery_sessions`
engine). Everything else in `HardwareRepository` still falls
through to a fresh `FakeHardwareRepository()`.

- **`observeDeviceInfo`** — **fixed in W10.1b:** real CPU cores /
  clusters from the SoC reader, real storage/memory/screen/network
  rows (`DeviceInfoSpecs`); a value with no real source reads "—".
  The invented 4× EFF / 3× PERF / 1× PRIME clusters and the five
  seeded charging sessions are gone.
- **`observeLabHubSummary`** — **fixed in W10.1b:** headline from
  the real module telemetry (`DeviceInfoSpecs.buildLabHubSummary`);
  no source → "—". The seeded "RB-8400G · 4nm" headline is gone.
- **Charging-simulation setters** (`setChargingSimulation`,
  `setChargerTypeSimulation`, `resetBatterySessionStats` paths
  through the fake) — dev simulation only. In production the
  fake's battery flow is unused (`RealHardwareRepository`
  overrides `observeBatteryTelemetry` with the real reading), so
  these are no-ops on the live UI, not fake data.
- **Charge limit — fixed in W10.6:** `setChargeLimitAlert` used to
  delegate to the fake (whose `chargeLimitPct`, default 85, nothing
  real ever read) while `buildTelemetry()` hardcoded
  `chargeLimitAlertPct = 80` — so the Battery screen slider and the
  real W9.3 charge-limit alarm (`AlarmPrefsStore`, default 80)
  could disagree. `RealHardwareRepository` now overrides
  `setChargeLimitAlert` (persists via `AlarmPrefsStore`, cached
  because telemetry builds 1/s) and reads the limit back from the
  same store. One slider, one alarm, one value.
- **`refresh(simulateError)`** — still delegates to the fake (sets
  the fake's error flag, which the real telemetry flow never reads).
  No user-visible effect in production; the Lab "simulate error"
  path is dev-only.
- **Real in this repo:** battery telemetry, sensors, display
  panel/calibration, brightness — including real brightness writes
  (`SystemBrightnessSource` writes `Settings.System`) — plus, since
  W10.1b, Device info, the Lab hub summary and the charging
  history (above), and since W10.6 the charge limit.

### 1.2 FakeUtilityRepository — via RealUtilityRepository (`by` delegation)

`RealUtilityRepository` overrides Wi-Fi analysis, ping hosts,
the speed-test flow, **and charger comparisons (W10.4)**. Only
the methods no slice has owned yet still fall through to the
fake.

- **`observeChargerComparisons`** — **fixed in W9.5.8:** the
  flow was seeded with three hardcoded records ("45W brick +
  USB-C cable" 38.4 W, "20W travel cube" 18.6 W, "Laptop USB-A
  port" 4.4 W) that the Charger Tester screen showed as the
  user's own saved readings. The seeds are removed; the list
  now starts empty (the screen already had its "No saved charger
  readings" empty state) and only real saves appear.
  **Fixed in W10.4:** saves are persisted in DataStore
  (`rubidium_charger_readings`, via `ChargerReadingsStore` —
  JSON list, sorted by peak watts, cap 50) — they survive
  process death. The used-check charger dialog is wired to the
  real repository (`UsedStepsBodyScreenBattery.kt` takes the
  container's `utilityRepository`); it no longer builds a bare
  `FakeUtilityRepository`.
  - Side note: the container comment claiming "ping + charger
    comparisons inside the fake are already real" was wrong
    about the charger seeds (W9.5) and is corrected in W10.4
    (see `docs/blockers.md`).
- **Ping hosts / speed test** — owned by `RealUtilityRepository`
  itself (W6.6): real TCP ping, NDT7 speed test. Not fake.
- The `ui/utility/sensors/` copies (`ChargerTesterScreen.kt`,
  `WifiAnalyzerScreen.kt`) are **dead files** — superseded by
  `ui/utility/ChargerTesterScreen.kt` and
  `ui/utility/WifiAndSpeedScreens.kt`, which the app actually
  navigates to. Their `FakeUtilityRepository()` defaults never
  run. Left for a later cleanup pass.

### 1.3 FakeUsedPhoneRepository — via RealUsedPhoneRepository (real since W10.4)

`RealUsedPhoneRepository` is real since W10.4 (container returns
it when `useRealData = true`); data usage still forwards to an
internal `RealDataUsageRepository`. The fake remains only for
`useRealData = false` / previews.

- `observeSpecCheck` (spec check) — **real since W10.4:** detected
  RAM/storage/chipset from the identity repo, display from
  `DisplayTelemetryReader`, physical camera count from
  `CameraManager`, NFC from `PackageManager`, 5G from the
  `TelephonyManager` NR bitmask, battery capacity from sysfs
  `charge_full_design`; matched against **verified** reference
  entries only (the RB-2026 fake entry was deleted from
  `reference_specs.json`). Unknown values are Unknown LEDs,
  never invented numbers.
- `observeBatteryLog` (battery log) — **real since W10.4:** the
  Room `battery_daily` rows (W9.6) + `BatteryDailyCsv`; the
  export comes from the same rows.
- `observeConditionReport` (condition report) — **real since
  W10.4:** real overview (identity, suite counts, nullable W9.3
  battery, own spec flow, IMEI from `ImeiStore`) + `ConditionMath`
  with the W10.4 resale formula (`price × ageFactor ×
  gradeMultiplier`, ±8% range, "Estimate, not a quote").
  Owner: W10 (done).

### 1.4 FakeAppRepository — via RealAppRepository

App list itself is real (PackageManager, W7.1). **Backup & restore is
real since W10.2** (`RealBackupRepository` — APK + splits copy with
SHA-256 manifest, Room `backup_index`, WorkManager backup/auto-backup
workers, SAF destination). The `FakeAppRepository` backup methods
(`observeBackups`, `observeAutoBackupSchedule`, `runBackup`,
`restoreBackup`, `deleteBackup`, `undoDeleteBackup`,
`updateAutoBackupSchedule`) remain only as the fallback when
`RealAppRepository` has no database (previews / `useRealData = false`),
and as the Fake's own implementation. Owner: W10.2 (done).

### 1.5 FakeLabRepository — via RealLabRepository (static data only)

Every Lab telemetry module is real now (System W2.1, Sensors
W4.1, Wi-Fi W6.1, Network & SIM W6.3, thermal/SoC/memory/
storage/codecs/components/camera/screen/input/GNSS/USB — see
`RealLabRepository` overrides). **Since W10.1b the hub and module
specs are real too** (`observeHubModules` / `observeModule` built
from the real telemetry via `LabModuleSpecs`); only the static
identity table (names, groups, shapes, icons, sub-tabs) still
comes from a catalog, and `FakeLabCatalog.buildModules` still
backs the fake path (`useRealData = false` / previews). What still
delegates to the fake:

- `observePinnedIds` / `observeRecentSearches` / `togglePin` /
  `setPinned` — DataStore-persisted (`labDataStore`), real
  persistence; only the plumbing lives in the fake class.
- `FakeLabCatalog.resolveAvailability` — availability
  simulation: the intentional "Simulate availability" dev
  option plus the NeedsPermission mapping. Also used by
  `DataStoreTestRepository` (`observeSuiteState`) and
  `LabViewModels` (battery module). Intentional, not fake data.
- `isSensorTestSupported`, `recordSensorTestResult`,
  `grantActivityRecognitionPermission` — small stubs, no
  user-facing numbers.

### 1.6 ImeiCheckers.fakeLookupModel — IMEI model "lookup" — RESOLVED in W10.3 (2026-12-06)

`fakeLookupModel` and `FakeModelLookupResult` are **deleted**.
Model lookup is now real: `TacLookupService` + `OfflineTacProvider`
over the bundled Osmocom TAC database (`assets/tac_db.csv`, 22,524
unique TACs, CC-BY-SA 3.0), compared with the phone the app runs on
by the pure `ModelMatcher` (brand aliases from
`assets/brand_aliases.json`), output Match / Different / Unknown.
There is deliberately **no online TAC provider**: no free TAC API
allows in-app use (see `docs/imei-providers.md` §2–§3), so the
offline database is the lookup. The NEIR checker list itself
(`loadCheckers`) was already real — asset JSON with the official
`neir.btrc.gov.bd` SMS/USSD/web methods, or the built-in default —
and is now joined by a real Custom Tab launcher, per-IMEI result
persistence, and an optional paid IMEI.org blacklist check.

### 1.7 FakeSecurityStatusRepository

Zero usages outside its own file. Dead code; delete in a cleanup
pass.

## 2. Previews / useRealData = false only (NOT reachable in production)

- Container `useRealData = false` branches:
  `FakeSystemRepository`, `FakeFileRepository`,
  `FakeDuplicateRepository`, `FakeCleanRepository`,
  `FakeScreenshotRepository`, `FakeBatteryStatsRepository`,
  `FakeAppRepository`, `FakeLabRepository`,
  `FakeUsedPhoneRepository`, `FakeUtilityRepository`. These exist
  for `@Preview`s and the "Simulate availability" dev option.
- Composable default parameters (previews only — `RubidiumApp`
  passes the container's real repos in production): `NowScreen`,
  `HomeAtAGlanceSection`, `BatteryGlanceTile`,
  `StorageGlanceTile`, `MemoryGlanceTile`, `HeatGlanceTile`,
  `NetworkGlanceTile` (`FakeHardwareRepository` /
  `FakeFileRepository` / `FakeSystemRepository`),
  `BatteryStatsScreen` (`FakeBatteryStatsRepository`),
  `ToolsViewModel` (`labRepository = FakeLabRepository()` —
  production passes `container.labRepository`).
- `SuggestionRules.fakeDefault()` / `allClear()` — used only by
  the `useRealData = false` suggestion provider. The old
  `FakeResumeRepository` was deleted in W9.5.4; there never was
  a `FakeSuggestionInputs` class.
- `ScreenshotThumbnailArt` (`ScreenshotFakeUiArt`) — decorative
  placeholder art drawn when a screenshot has no thumbnail, not
  data.
- `FakeLabCatalog` / `FakeLabTelemetryCatalog` /
  `FakeLabConnectivityTelemetryCatalog` /
  `FakeLabExtraTelemetryCatalog` /
  `FakeLabSensorsInputTestsCatalog` / `FakeAppSeedCatalog` —
  spec/reference data feeding the fake repositories and the
  availability mapping; reachable only through the fakes above,
  except two direct production uses of the static catalog:
  `LabHubScreen` falls back to `FakeLabCatalog.MODULE_COUNT`
  (23) for the loaded-module count before the first emission,
  and `LabViewModels` calls `resolveAvailability` (§1.5).

## 3. What W9.5 changed in this picture

- Suggestions: real inputs (`RealSuggestionInputs`) — done.
- Resume: real (`RealResumeRepository`), fake deleted — done.
- Home usage: single recording point, starter gate at 5 opens — done.
- Power LEDs: real root heuristic shared with the System module — done.
- Glance tiles: Battery 1 W floor and Network 0.1 Mbps floor removed — done.
- Charger comparison seeds: removed (this slice, §1.2).
- Still fake in production after W9.5: §1.1 (device info + Lab
  hub summary — **fixed in W10.1b**, see §1.1), §1.2 persistence,
  §1.3, §1.4, §1.6 — all owned by W10 / W5 / the Lab follow-ups,
  listed above with owners.

## 4. W10.6 final audit (2026-12-06)

- **Real/fake flag:** `RubidiumContainer(useRealData = true)` is the
  default, and `RubidiumApp` constructs it with no argument — the app
  launches real in **both** debug and release builds. `useRealData =
  false` is reachable only from `@Preview`s and the "Simulate
  availability" dev option, never from a launch path.
- **§1.8 — Permissions-center status (new):** the center used to show
  the stored DataStore booleans (`permUsageAccess` etc.), which only
  recorded that a rationale screen was tapped — a revoked permission
  could show "Granted", and tapping Grant just flipped the flag.
  Fixed in W10.6: `PermissionManager.permissionRows()` reads live
  status (AppOps / `checkSelfPermission` / `PackageManager`), the
  center refreshes on `ON_RESUME`, and Grant opens the real system
  screen or the runtime dialog. The stored flags remain only as a
  preview fallback and are never shown as status.
- **§1.1 charge limit:** fixed in W10.6 (see §1.1).
- **Still reachable in release builds** (listed with reasons):
  1. `RealHardwareRepository` → fake for `setChargingSimulation` /
     `setChargerTypeSimulation` (dev simulation setters; no-ops on
     the live UI) and `refresh(simulateError)` (dev-only error flag).
  2. `RealLabRepository` → fake for the static module catalog
     (names, groups, shapes, icons) and `FakeLabCatalog.resolveAvailability`
     (the intentional "Simulate availability" mapping); no
     measurements come from the fake.
  3. `RealUtilityRepository` → fake for the utility methods no slice
     has owned yet (the real repo overrides Wi-Fi analysis, ping,
     speed test and charger comparisons).
  4. `RealUsedPhoneRepository` → fake only as the `useRealData =
     false` fallback; data usage forwards to the real
     `RealDataUsageRepository`.
  5. `FakeLabCatalog.MODULE_COUNT` (23) as the Lab hub's
     loaded-module count before the first emission (one integer,
     replaced on first emit).
  6. `ScreenshotFakeUiArt` — decorative placeholder art for
     screenshots without thumbnails, not data.
  7. Dead code still present (not reachable): `FakeSecurityStatusRepository`
     (zero usages), the `ui/utility/sensors/` copies of
     `ChargerTesterScreen` / `WifiAnalyzerScreen`, the fake's
     `DEFAULT_FALLBACK_SPECS` (RB-2026) in `FakeUsedPhoneRepository`.
     Deletion is a cleanup pass, not a behaviour change.
- **Not fakes:** the procedural `DeviceArt` fallback (W10.5) is
  decorative placeholder art; `SuggestionRules.fakeDefault()` /
  `allClear()` run only on the `useRealData = false` path.
