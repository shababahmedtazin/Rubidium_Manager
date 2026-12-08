# Home "At a glance" — data audit (W9.5)

Written 2026-12-06 as part of W9.5.7. Every row was verified against
the code named here, not against the frontend audit's claims.

Production wiring: `RubidiumApp` passes the container's
`hardwareRepository`, `fileRepository` and `systemRepository` into
`NowScreen`, which passes them into `HomeAtAGlanceSection`
(`ui/now/HomeSections.kt`). The `Fake*Repository` defaults on the tile
parameters are **previews only** — they are never used on the Home
screen in production. The one exception is the Security tile (see
below): it builds its own repository locally instead of taking the
container's.

## Refresh policy (all six tiles)

- Collection is lifecycle-gated: every tile reads its flow with
  `collectAsGlanceState`, which is `collectAsStateWithLifecycle`
  with `minActiveState = STARTED` (`ui/now/GlanceTileBase.kt`).
  Below STARTED (Home not visible, app in background, screen off)
  the collector stops, and because all of these are cold flows the
  repository polling stops with it.
- Storage / Memory / Heat / Network additionally pass
  `isPaused = !rememberGlanceVisible()` into
  `SystemRepository.observeSystem`. `rememberGlanceVisible()` is true
  only while the lifecycle is at least STARTED. In
  `RealSystemRepository.observeSystem` a paused flow
  `awaitCancellation()`s — no hub subscription, no sampling.
- Net effect, verified from code: **1 Hz only while Home is visible
  and the screen is on; paused otherwise.** Battery and Security do
  not take an `isPaused` flag, but their 1 s loops are cold flows
  gated by the same STARTED collection, so they stop identically.
- Tile visibility itself (which of the six show) is persisted by the
  Edit Home sheet in `HomeLayoutPrefs` (`rubidium_home_layout_prefs`
  DataStore) — see the W9.5 investigation notes in `docs/blockers.md`.

## The six tiles

### Battery

- **Repository:** `HardwareRepository.observeBatteryTelemetry()`
  (`data/real/RealHardwareRepository.kt`) — 1 s loop
  (`delay(1000)`), `BatteryManager` reading via W1
  `Context.readBatteryReading()`. `chargeWatts` is already `0f`
  while discharging (`RealHardwareRepository.kt:425`).
- **Shown:** level %, charge watts, charging state, time estimate
  (`BatteryTelemetry.timeEstimateLabel`).
- **Attention:** level < 20% (`BATTERY_ATTENTION_BELOW_PCT`).
- **W9.5 fix:** the tile forced `chargeWatts` to at least 1 W
  (`coerceAtLeast(1)`), so a discharging phone showed "1 W".
  Now `coerceAtLeast(0)` — 0 W while discharging.
- **Known gap:** until the first emission the tile flashes its
  hardcoded defaults — 82%, 18 W, "40 min to full". Transient
  (first emission replaces it within ~1 s), but it is invented
  data on screen for that moment.

### Storage

- **Repository:** `FileRepository.observeNodes()` (W8 file index,
  a `StateFlow` — emits when the index changes) for the breakdown,
  plus `SystemRepository.observeSystem(S_1, isPaused)` as fallback
  for the used percent (`SystemSnapshot.storagePercent`).
- **Shown:** free headline, used % and bytes, four category
  fractions (Apps / Video / Images / Other) from
  `FilesViewModel.storageBreakdown`.
- **Attention:** used > 90% (`STORAGE_ATTENTION_ABOVE_PCT`).
- **Known gap:** when the node list is empty **and** no system
  snapshot has arrived, `computeStorageGlanceUi` falls back to
  `85f` (`fallbackSystemPercent ?: 85f`) with the default category
  fractions — an invented 85% used. Normally transient (first
  emission), but if both sources ever fail it sticks. There is no
  "no data" tile state; adding one is a UI change, out of W9.5
  scope.

### Memory

- **Repository:** `SystemRepository.observeSystem(S_1,
  isPaused = !isVisible)` — RAM from `/proc/meminfo`
  (`SystemSnapshot.ramTotalMb / ramFreeMb / ramUsedMb /
  ramPercent`).
- **Shown:** free text, used / total bytes, used %.
- **Attention:** used > 88% (i.e. free < 12% of total,
  `MEMORY_ATTENTION_ABOVE_PCT`).
- **Known gap:** `totalGb` is floored at `1f`, so a snapshot with
  an unreadable total would show 1 GB total. Only reachable when
  the snapshot itself is broken. Defaults until first emission:
  3.1 GB free / 8.9 GB used / 12.0 GB total.

### Heat

- **Repository:** `SystemRepository.observeSystem(S_1,
  isPaused = !isVisible)` — `SystemSnapshot.cpuTempC` plus the
  W3.4 thermal status (`ThermalStatus` NONE / LIGHT / MODERATE /
  SEVERE, from `RealThermalRepository`).
- **Shown:** temperature (C or F per `Formatters`), mood label.
  Mood: at status NONE, <35 °C Cool, 35–40 °C Warm, >40 °C Hot;
  LIGHT → Warm, MODERATE → Moderate, SEVERE → Hot.
- **Attention:** status MODERATE or SEVERE, **or** temp > 40 °C.
- **Known gap:** defaults until first emission: 38 °C, "Warm".

### Network

- **Repository:** `SystemRepository.observeSystem(S_1,
  isPaused = !isVisible)` for throughput (`netDownKbps /
  netUpKbps`, `netTransport`), plus W6.3 readers for signal:
  `WifiTelemetryReader.readSignalBars()` on Wi-Fi,
  `TelephonyTelemetryReader.readMobileSignalLevel()` on mobile
  (and `readOperatorText()` for the operator label). The tile
  takes the container's readers when passed, otherwise builds
  local ones from `LocalContext` — the reads need no callbacks
  (cached connection info / direct signal getter).
- **Shown:** down speed, transport, up speed, operator on mobile,
  signal bars.
- **Attention:** none — `isAttention = false` always.
- **W9.5 fix:** down/up were floored at 0.1 Mbps
  (`coerceAtLeast(0.1f)`), so an idle connection showed a phantom
  "0.1 Mbps". Now `coerceAtLeast(0f)`.
- **Known gap:** when neither reader can report bars (no
  permission / no SIM / fake mode) the tile falls back to
  speed-derived bars (≥10 Mbps → 4, ≥5 → 3, ≥1.5 → 2, else 1) —
  a guess, labelled as fallback in code. Defaults until first
  emission: 12.4 Mbps down / 2.8 Mbps up, 4 bars, Wi-Fi.

### Security

- **Repository:** `RealSecurityStatusRepository.observeSecurityStatus()`
  (W2.4) — 1 s loop (`POLL_MS = 1_000L`): patch date from
  `Build.VERSION.SECURITY_PATCH`, bootloader/dev-options/USB-debug
  from getprop + `Settings.Global`.
- **Shown:** patch age ("Nmo"), "Patch · <age>" (+ "USB debug on"
  when set), three dots: patch healthy / bootloader locked /
  dev-or-ADB active.
- **Attention:** patch age > 90 days (`PATCH_ATTENTION_AGE_DAYS`)
  **or** USB debugging on.
- **Wiring note:** unlike the other five tiles, `HomeAtAGlanceSection`
  calls `SecurityGlanceTile` **without** a repository argument, so
  the tile constructs its own `RealSecurityStatusRepository(context)`
  locally. The data is real, but it bypasses the container — the
  container's `securityStatusRepository` is not the instance the
  tile reads. `NowScreen` takes no security-repo parameter at all.
  Unifying that is a one-line wiring change, left for a later slice
  because it touches the `NowScreen` call sites.
- **Known gap:** `bootloaderLocked = status.bootloaderLocked ?: true`
  — an unreadable bootloader reads as *locked*. The System module
  shows "—" for unknown instead; the tile assumes locked. Defaults
  until first emission are honest: patch "—".

## Verification on this VM (W9.5.7)

- The 1 W and 0.1 Mbps fixes are one-line data-binding changes in
  `GlanceTilesA.kt` / `GlanceTilesB.kt`; they are covered by the
  targeted kotlinc data-layer check (0 errors) and the UI check
  (known Compose cascade only, no W9.5 symbol) — see
  `~/workspace/rb-kotlinc-logs/w95-data-check.log` and
  `w95-ui-check.log`.
- The 1 Hz-only-while-visible behaviour is verified from code
  (paths above), **not** by running the app — Gradle does not run
  on this VM. On-device check pending on Shabab's PC/phone:
  open Home, confirm tiles tick ~1/s; press Home / turn the
  screen off, confirm no further sampling (battery / profiler).
