# Performance sweep (W10.6)

No numbers are invented here: this VM cannot run the app or `adb`,
so every figure below is explicitly **to be measured on device**.
The commands, the static audit findings and the fixes are the
deliverable of this slice; the before/after table is filled in on
Shabab's PC/phone.

## How to measure (on device)

Cold start (run 3×, take the median — first launch after install is
always slower):

```
adb shell am start -W -n com.shabab.rubidium/.MainActivity
```

Home first frame / frame timing:

```
adb shell dumpsys gfxinfo com.shabab.rubidium framestats
```

Apps list first rows and Files home numbers are eyeballed on device
with a stopwatch-free check: open the tab, the first rows must appear
without a visible stall; the exact timings go in the table below when
measured.

## Before / after — TO BE MEASURED ON DEVICE

| Metric | Before (W10.6) | After (W10.6) | Notes |
|---|---|---|---|
| Cold start (`am start -W`, TotalTime) | — | — | |
| Home first frame | — | — | |
| Apps list first rows visible | — | — | |
| Files home numbers visible | — | — | |

## StrictMode (debug builds)

`RubidiumApplication.onCreate` now enables StrictMode in debug only
(`BuildConfig.DEBUG`, penaltyLog — never a crash):

- Thread policy: `detectDiskReads`, `detectDiskWrites`, `detectNetwork`.
- VM policy: `detectLeakedSqlLiteObjects`, `detectLeakedClosableObjects`,
  `detectActivityLeaks`.

Run the debug build, tour Home → Lab → Files → Apps → Tools, then:

```
adb logcat -d | grep -i strictmode
```

Every violation whose stack passes through `com.shabab.rubidium`
code is a W10.6 follow-up; violations inside AndroidX / the OS are
recorded and left alone. Release builds never enable StrictMode.

## Static main-thread IO audit

Method: grepped `ui/` and `data/real/` for `BitmapFactory`,
`decodeStream`, `readText()`, `readBytes()`, `remember { …load… }`,
`runBlocking` and `Thread.sleep`, and checked every repository flow
for a missing `flowOn(Dispatchers.IO)`.

| Finding | Verdict |
|---|---|
| `ImeiHelperStep` read `assets/imei_checkers.json` inside `remember()` during composition | **BUG, fixed in W10.6:** `ImeiCheckers.loadCheckersAsync` (Dispatchers.IO) + `produceState`; the official-checker card is hidden until the load lands. |
| `DeviceArt` full-size decode on the main thread | Already fixed in W10.5 (async `produceState` + `ImageDecoder.setTargetSize` + LRU). |
| `ReportExport` photo decode (`BitmapFactory.decodeStream`, downsampled) | OK: runs inside `withContext(Dispatchers.IO)` in the suspend PDF writers. |
| `RealLabRepository` / `RealSystemRepository` telemetry flows | OK: every flow ends in `.flowOn(Dispatchers.IO)`; `SamplingHub` ticks on `Dispatchers.Default`. |
| `RubidiumApplication.onCreate` | OK: capability probe, monitor restart, `WorkScheduler.ensureAll` and cache cleanups all run in `applicationScope.launch(Dispatchers.IO)`. |
| `runBlocking` / `Thread.sleep` in production code | None found. |
| DataStore reads on the main thread | None found: screens read preferences through `collectAsStateWithLifecycle` (suspending DataStore flow, collected off the composition thread). |

Remaining known main-thread-adjacent work (not IO, recorded not fixed):
the `SamplingHub` ticker and the Lab one-shot readers run on
`Dispatchers.Default`/`IO` as above; the Compose-side `remember`
computations (formatters, `LabModuleSpecs` text) are pure CPU on
small inputs.
