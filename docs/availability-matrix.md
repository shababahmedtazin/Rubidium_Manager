# Availability matrix — "Simulate availability" (W10.6)

Static audit (2026-12-06). The "Simulate availability" developer option
writes `InstrumentPreferences.simulatedAvailability` (Settings → About →
Developer options, behind 7 taps on the version). Two repositories read
it; the rest do not. There is **no app-wide decorator** wrapping every
real repository — the prompt's assumption was wrong about the real code,
and this table records the truth instead of inventing a decorator.

## Who honours the setting

| Repository | Honours sim? | How |
|---|---|---|
| `RealLabRepository` | YES — all modules | Every module flow combines `simulatedAvailability()` and replaces the real availability with `FakeLabCatalog.resolveAvailability(moduleId, sim)`; one-shot reads do the same. `LabModuleSpecs.effectiveAvailability` is the pure core. |
| `RealUtilityRepository` | YES — Wi-Fi analyzer only | `observeWifiAnalyzer` combines the sim flow and maps through `resolveSimulatedAvailability`. Ping hosts / speed test / charger comparisons do NOT read sim. |
| `RealSystemRepository` | NO | `observeSystem` has no availability field; the system stream keeps sampling at the Settings interval. |
| `RealHardwareRepository` | NO | Battery / sensors / display / Device info / Lab hub summary ignore sim. The charging-simulation setters are dev-only no-ops on the live UI (see remaining-fakes §1.1). |
| `RealFileRepository`, `RealDuplicateRepository`, `RealCleanRepository`, `RealScreenshotRepository`, `RealAppRepository` | NO | Files / Apps / Clean / Screenshots keep showing real data. |
| `RealBatteryStatsRepository`, `RealBatteryHealthRepository`, `RealBatteryHistoryRepository` | NO | Battery stats / health / history ignore sim. |
| `RealUsedPhoneRepository` | NO | Spec check / battery log / condition report ignore sim. |
| `DataStoreTestRepository` | YES — suite state only | `observeSuiteState` maps sim through `FakeLabCatalog.resolveAvailability("tests", sim)` for the test-suite availability banner. |

## Screen × state — static verification

"OK" means: the screen renders in that state without crashing, from the
code paths above. "Forced" means the screen actually shows the forced
state (banner / NeedsPermission / "—" values / "Not on this device").
Screens that ignore sim still render their real data — they do not crash,
but they do not demonstrate the forced state either.

| Screen | Available | NeedsPermission | Limited | Unsupported |
|---|---|---|---|---|
| Home (Now) | OK | OK — Lab hub summary is real, not forced; glance tiles keep sampling | OK | OK |
| Lab hub | OK, Forced | OK, Forced | OK, Forced | OK, Forced |
| Lab module (any) | OK, Forced | OK, Forced | OK, Forced | OK, Forced |
| Files | OK | OK (sim ignored) | OK (sim ignored) | OK (sim ignored) |
| Apps | OK | OK (sim ignored) | OK (sim ignored) | OK (sim ignored) |
| Tools | OK — hub modules Forced, system stream real | OK — hub modules Forced | OK — hub modules Forced | OK — hub modules Forced |
| Settings / About | OK | OK | OK | OK |
| Used-phone check | OK | OK (sim ignored) | OK (sim ignored) | OK (sim ignored) |
| Battery stats / health | OK | OK (sim ignored) | OK (sim ignored) | OK (sim ignored) |

Why "OK, not Forced" is not a crash risk: every screen that reads a
`LabAvailability` handles all four variants (Available / NeedsPermission /
Limited / Unsupported) — the Lab module content, the hub, and the
Tools registry all branch on the sealed type, and the non-Lab screens
never receive a forced state at all, so there is no branch to miss.

## Known gap (not fixed in W10.6)

An app-wide availability decorator was out of scope to retrofit safely
in this slice: most repository interfaces return no availability field
(`SystemSnapshot`, `FileNode`, `AppRecord`, …), so forcing a state
would mean changing every interface and every screen. The honest scope
is: sim is a **Lab + Wi-Fi-analyzer + test-suite** developer tool, and
the Settings copy should say so if it is ever reworded. If a future
slice wants full coverage, the design is: add an `availability` field
to each telemetry snapshot (or a `SimulatedAvailabilityGate` wrapper
in `RubidiumContainer` that swaps each repository for a
state-forcing decorator) — not a per-screen hack.

## On-device proof still pending (Shabab's side)

1. Settings → About → Developer options → Simulate availability →
   Needs permission: Lab hub shows the NeedsPermission banner on every
   module; Home / Files / Apps keep working.
2. Same for Limited and Unsupported; screenshot each state on Home,
   Lab hub, Files, Apps, Tools (acceptance check 2).
3. Set back to Available: every module returns to live data without
   an app restart.
