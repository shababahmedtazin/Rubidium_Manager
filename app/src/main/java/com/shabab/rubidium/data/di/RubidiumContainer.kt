package com.shabab.rubidium.data.di

import android.content.Context
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.CleanRepository
import com.shabab.rubidium.data.DataStorePreferencesRepository
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.DataStoreUsedCheckRepository
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DuplicateRepository
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.ScreenshotRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.UsedPhoneRepository
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.capability.CapabilityProbe
import com.shabab.rubidium.data.capability.CapabilityStore
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeDuplicateRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeLabRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeBatteryStatsRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.fake.FakeUsedPhoneRepository
import com.shabab.rubidium.data.fake.FakeUtilityRepository
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.BatteryStatsRepository
import com.shabab.rubidium.data.real.RealBatteryStatsRepository
import com.shabab.rubidium.data.real.battery.alarms.AlarmPrefsStore
import com.shabab.rubidium.data.real.home.RealResumeRepository
import com.shabab.rubidium.data.real.home.RealSuggestionInputs
import com.shabab.rubidium.data.ResumeRepository
import com.shabab.rubidium.data.real.security.SecurityAuditRepository
import com.shabab.rubidium.data.real.storage.StorageTelemetryReader
import com.shabab.rubidium.data.real.thermal.RealThermalRepository
import com.shabab.rubidium.data.real.RealSecurityStatusRepository
import com.shabab.rubidium.data.real.usedphone.RealUsedPhoneRepository
import com.shabab.rubidium.domain.home.SuggestionInputs
import com.shabab.rubidium.domain.home.SuggestionInputsProvider
import com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine
import com.shabab.rubidium.data.power.PowerLogRepository
import com.shabab.rubidium.data.power.PrivilegedShell
import com.shabab.rubidium.data.power.ShizukuDetector
import com.shabab.rubidium.data.power.ShizukuPrivilegedShell
import com.shabab.rubidium.data.real.battery.health.RealBatteryHealthRepository
import com.shabab.rubidium.data.real.battery.history.RealBatteryHistoryRepository
import com.shabab.rubidium.data.real.clean.RealCleanRepository
import com.shabab.rubidium.data.real.screenshots.RealScreenshotRepository
import com.shabab.rubidium.data.real.RealHardwareRepository
import com.shabab.rubidium.data.real.RealLabRepository
import com.shabab.rubidium.data.real.RealSystemRepository
import com.shabab.rubidium.data.real.SamplingHub
import com.shabab.rubidium.data.real.imei.ImeiLookupKeysStore
import com.shabab.rubidium.data.real.imei.ImeiOrgBlacklistProvider
import com.shabab.rubidium.data.real.imei.OfficialCheckerResultsStore
import com.shabab.rubidium.data.real.imei.TacLookupService
import com.shabab.rubidium.data.real.report.RealReportRepository
import com.shabab.rubidium.data.real.report.ReportRepository
import com.shabab.rubidium.data.real.apps.RealAppRepository
import com.shabab.rubidium.data.real.files.RealDuplicateRepository
import com.shabab.rubidium.data.real.files.RealFileRepository
import com.shabab.rubidium.data.real.connectivity.TelephonyTelemetryReader
import com.shabab.rubidium.data.real.connectivity.WifiTelemetryReader
import com.shabab.rubidium.data.real.utility.RealUtilityRepository

/**
 * Slice 0 — service locator.
 *
 * [useRealData] selects real implementations where one exists (default true).
 * Repositories without a real implementation yet still resolve to their Fake
 * (previews + the "Simulate availability" dev option keep working); each
 * factory below names the slice that will provide the real one.
 *
 * Real today: preferences, test results, used-check, device identity,
 * battery stats, system telemetry, battery telemetry (Slice 0 step 4),
 * Lab System module (W2.1), files index + trash + ops (W8.1/W8.2),
 * clean (W8.4: walk + duplicate summary + unused apps + own-cache split),
 * screenshots (W8.5: MediaStore + dHash + albums + organize),
 * apps backup/restore (W10.2: APK + splits, Room index, workers).
 * Still fake after that: apps (nothing — list, detail and backup are
 * real now),
 * lab (except the W2 modules as they land), used-phone (data usage
 * real since W9.4; spec check / battery log / condition report until
 * W10), utility (W2–W11 replace them one slice at a time, same interfaces).
 */
class RubidiumContainer(
    context: Context,
    val useRealData: Boolean = true
) {
    private val appContext = context.applicationContext

    /**
     * W9.5 — Room database. Declared FIRST among the repositories:
     * `by lazy` delegates are initialised in declaration order, so a
     * lazy val read from an earlier property's factory (as
     * createFileRepository/createCleanRepository/createBatteryStatsRepository
     * do) throws NullPointerException — the container used to declare
     * this at the bottom and crashed on construction with
     * useRealData = true. Lazy still defers the Room build until first
     * access; only the declaration moved.
     */
    val database: RubidiumDatabase by lazy { RubidiumDatabase.get(appContext) }

    /**
     * W11.1 — Shizuku power mode. Declared right after [database]:
     * [powerLogRepository] reads it, and [privilegedShell] needs both
     * the detector and the log. Nothing here binds eagerly: the
     * detector only probes PackageManager on construction, and the
     * user service binds on first `ensureBound()` when Shizuku is
     * Ready. Not gated on [useRealData]: the detector reports the real
     * Shizuku state even in fake mode (there is no fake Shizuku).
     */
    val shizukuDetector: ShizukuDetector = ShizukuDetector.get(appContext)
    val powerLogRepository: PowerLogRepository = PowerLogRepository(database)
    val privilegedShell: PrivilegedShell =
        ShizukuPrivilegedShell(appContext, shizukuDetector, powerLogRepository)

    val permissionManager: PermissionManager = PermissionManager(appContext)
    val capabilityProbe: CapabilityProbe = CapabilityProbe(appContext)
    val capabilityStore: CapabilityStore = CapabilityStore(appContext)

    val preferencesRepository: PreferencesRepository = DataStorePreferencesRepository(appContext)
    val testRepository: TestRepository = DataStoreTestRepository(
        context = appContext,
        preferencesRepository = preferencesRepository
    )
    val usedCheckRepository: UsedCheckRepository = DataStoreUsedCheckRepository(appContext)

    /** W3.2 — one shared ticker for every live sampler (Lab + Performance).
     * Declared BEFORE the repositories that use it: property initializers
     * run in declaration order, and createLabRepository() /
     * createUtilityRepository() pass this hub to their constructors — if
     * it were declared after them (as it was until W6.1) it would still
     * be null when they run and the app would crash on startup with a
     * null-parameter check. */
    val samplingHub: SamplingHub = SamplingHub()

    val systemRepository: SystemRepository = createSystemRepository()
    val fileRepository: FileRepository = createFileRepository()
    val duplicateRepository: DuplicateRepository = createDuplicateRepository()
    // Declared BEFORE cleanRepository: createCleanRepository() passes it
    // to the real Clean repo (unused-apps category).
    val appRepository: AppRepository = createAppRepository()
    val cleanRepository: CleanRepository = createCleanRepository()
    val screenshotRepository: ScreenshotRepository = createScreenshotRepository()

    /**
     * W10.1b — ORDER MATTERS (same trap as samplingHub above):
     * [createHardwareRepository] passes the Wi-Fi / telephony
     * readers into the real Hardware repository (Device info
     * NETWORK tab) and [createLabRepository] passes [imeiStore]
     * into the real Lab repository (IMEI rows), so both readers
     * and the store must be declared BEFORE the repositories that
     * use them — property initializers run in declaration order.
     */
    /** W6.1 — one Wi-Fi reader shared by the Lab module and the analyzer. */
    val wifiTelemetryReader: WifiTelemetryReader = WifiTelemetryReader(appContext)

    /** W6.3 — one telephony reader shared by the Lab module and the Home Network tile. */
    val telephonyTelemetryReader: TelephonyTelemetryReader = TelephonyTelemetryReader(appContext)

    val hardwareRepository: HardwareRepository = createHardwareRepository()

    val imeiStore: ImeiStore = ImeiStore(appContext)

    /**
     * W10.3 — IMEI helper: offline TAC lookup (Osmocom CSV),
     * the user's own lookup-provider keys (IMEI.org, encrypted),
     * and per-IMEI official-checker results (SHA-256-keyed, no
     * IMEI stored). Declared after [imeiStore]; the used-check
     * ViewModel takes them as optional constructor params.
     */
    val tacLookupService: TacLookupService = TacLookupService(appContext)
    val imeiLookupKeysStore: ImeiLookupKeysStore = ImeiLookupKeysStore(appContext)
    val officialCheckerResultsStore: OfficialCheckerResultsStore = OfficialCheckerResultsStore(appContext)
    val blacklistProvider: ImeiOrgBlacklistProvider = ImeiOrgBlacklistProvider()

    val labRepository: LabRepository = createLabRepository()
    val deviceIdentityRepository: DeviceIdentityRepository = RealDeviceIdentityRepository(
        context = appContext,
        imeiStore = imeiStore
    )

    /**
     * W10.1 — real report builder (model + writers + PDF + history).
     * Declared after [labRepository] and [deviceIdentityRepository]:
     * it reads module snapshots from the Lab repository and the
     * header from the identity repository. Not gated on
     * [useRealData]: with the fake Lab repository it still builds
     * real writers/history over the fake snapshots (previews keep
     * working).
     */
    val reportRepository: ReportRepository = RealReportRepository(
        context = appContext,
        labRepository = labRepository,
        identityRepository = deviceIdentityRepository,
        database = database,
        testsSnapshot = {
            (testRepository as? DataStoreTestRepository)?.currentSuiteSnapshot()
        }
    )
    /**
     * W9.3 — real battery history / health repositories (Room-backed).
     * Declared BEFORE [usedPhoneRepository]: [createUsedPhoneRepository]
     * passes [batteryHealthRepository] into RealUsedPhoneRepository,
     * and property initialisers run in declaration order — declared
     * below, it was still null and the app crashed on launch with
     * NPE "parameter batteryHealthRepository" (logcat 2026-12-07).
     * Same trap as the W9.5 [database] ordering above.
     * Not gated on [useRealData]: the fakes were removed with the W9.3
     * screen wiring, so these screens always show real (possibly
     * empty) data. Shared instances: the Battery module reads health
     * from the same [batteryHealthRepository] the Health screen uses.
     */
    val batteryHistoryRepository: RealBatteryHistoryRepository =
        RealBatteryHistoryRepository(appContext)
    val batteryHealthRepository: RealBatteryHealthRepository =
        RealBatteryHealthRepository(appContext)

    val usedPhoneRepository: UsedPhoneRepository = createUsedPhoneRepository()
    val utilityRepository: UtilityRepository = createUtilityRepository()
    val batteryStatsRepository: BatteryStatsRepository = createBatteryStatsRepository()

    /** W9.3 — alarm settings store (thresholds, alert mode, report time, rated capacity). */
    val alarmPrefsStore: AlarmPrefsStore = AlarmPrefsStore(appContext)

    /**
     * W9.5 — Home suggestion inputs + the repositories that feed them.
     * The storage/thermal readers are separate instances from the Lab
     * repository's (both are cheap, stateless reads with their own
     * caches); the security-status and audit repositories are shared
     * with the Security glance tile and the audit screens' logic.
     * [suggestionInputsProvider] is Real when [useRealData] is on;
     * with it off the provider returns the old fake defaults, so
     * previews and "Simulate availability" keep working.
     */
    val storageTelemetryReader: StorageTelemetryReader = StorageTelemetryReader(appContext)
    val thermalRepository: RealThermalRepository = RealThermalRepository(appContext)
    val securityStatusRepository: RealSecurityStatusRepository =
        RealSecurityStatusRepository(appContext)
    val securityAuditRepository: SecurityAuditRepository = SecurityAuditRepository(appContext)

    val suggestionInputsProvider: SuggestionInputsProvider =
        if (useRealData) {
            RealSuggestionInputs(
                context = appContext,
                storageReader = storageTelemetryReader,
                thermalReader = thermalRepository,
                batteryEngine = BatteryStatsEngine(database),
                testRepository = testRepository,
                securityStatusRepository = securityStatusRepository,
                securityAuditRepository = securityAuditRepository,
                batteryHealthRepository = batteryHealthRepository,
                appRepository = appRepository,
                permissionManager = permissionManager,
                homeUsageStore = HomeUsageStore.get(appContext)
            )
        } else {
            object : SuggestionInputsProvider {
                override suspend fun loadInputs(nowMillis: Long): SuggestionInputs =
                    SuggestionInputs.fakeDefault(nowMillis)
            }
        }

    /**
     * W9.5 — real Continue resume entry (not gated on [useRealData]:
     * its sources are real DataStore state, and there is no fake data
     * to fall back to — the old Fake always emitted null).
     */
    val resumeRepository: ResumeRepository = RealResumeRepository(
        testRepository = testRepository,
        usedCheckRepository = usedCheckRepository,
        homeUsageStore = HomeUsageStore.get(appContext)
    )

    private fun createLabRepository(): LabRepository {
        val fake = FakeLabRepository(
            context = appContext,
            preferencesRepository = preferencesRepository,
            testRepository = testRepository
        )
        // W2: RealLabRepository wraps the fake and replaces one telemetry
        // method per sub-slice. W2.1: System module real; memory/storage/
        // overview/components still fake (W2.2–W2.5).
        // W4.1: Sensors module real (SensorTelemetryReader).
        // W6.1: Wi-Fi module real (shared WifiTelemetryReader).
        // W6.3: Network & SIM module real (shared TelephonyTelemetryReader).
        // W10.1b: hub + module specs real (observeHubModules /
        // observeModule built from the real telemetry readers) and the
        // user-entered IMEIs from imeiStore for the Device Identity /
        // Network & SIM specs.
        return if (useRealData) {
            RealLabRepository(
                context = appContext,
                delegate = fake,
                preferencesRepository = preferencesRepository,
                samplingHub = samplingHub,
                testRepository = testRepository,
                wifiReader = wifiTelemetryReader,
                telephonyReader = telephonyTelemetryReader,
                imeiStore = imeiStore
            )
        } else {
            fake
        }
    }

    private fun createSystemRepository(): SystemRepository =
        // Slice 0 step 4: real (BatteryManager, /proc, StatFs, TrafficStats).
        // CPU/process fields Limited until W3.
        if (useRealData) RealSystemRepository(appContext, samplingHub) else FakeSystemRepository()

    private fun createFileRepository(): FileRepository =
        // W8.1: real index (filesystem walk / MediaStore fallback),
        // trash, clipboard, copy/move/compress.
        if (useRealData) RealFileRepository(appContext, database, permissionManager) else FakeFileRepository()

    private fun createDuplicateRepository(): DuplicateRepository =
        // W8.3: real 3-stage duplicate scan (Room file_hash cache,
        // DataStore summary); the Fake just completes with no groups
        // (its file index seeds its groups directly).
        if (useRealData) RealDuplicateRepository(appContext, database, permissionManager) else FakeDuplicateRepository()

    private fun createCleanRepository(): CleanRepository =
        // W8.4: real (filesystem walk + duplicate summary + unused apps +
        // own-cache split); the Fake stays for useRealData = false.
        if (useRealData) {
            RealCleanRepository(
                context = appContext,
                database = database,
                permissionManager = permissionManager,
                duplicateRepository = duplicateRepository,
                appRepository = appRepository
            )
        } else {
            FakeCleanRepository()
        }

    private fun createScreenshotRepository(): ScreenshotRepository =
        // W8.5: real (MediaStore + dHash + Room hash cache + albums +
        // organize); the Fake stays for useRealData = false.
        if (useRealData) {
            RealScreenshotRepository(
                context = appContext,
                database = database,
                permissionManager = permissionManager
            )
        } else {
            FakeScreenshotRepository()
        }

    private fun createAppRepository(): AppRepository =
        // W7.1: real PackageManager list. W10.2: backup/restore is real
        // too (RealBackupRepository inside RealAppRepository, Room
        // backup_index + SAF folder + workers); the Fake stays for
        // useRealData = false (previews / "Simulate availability").
        if (useRealData) RealAppRepository(appContext, database = database) else FakeAppRepository()

    private fun createHardwareRepository(): HardwareRepository =
        // Slice 0 step 4: real battery telemetry, rest delegated to the
        // fake until W3/W5.
        // W10.1b: real Device info + Lab hub summary (observeDeviceInfo /
        // observeLabHubSummary built from the real readers) and real
        // charging sessions from the W9.1 Room engine. The shared
        // Wi-Fi / telephony readers are passed in so the Device info
        // NETWORK tab does not register a second set of callbacks.
        if (useRealData) {
            RealHardwareRepository(
                context = appContext,
                database = database,
                testRepository = testRepository,
                wifiReader = wifiTelemetryReader,
                telephonyReader = telephonyTelemetryReader
            )
        } else {
            FakeHardwareRepository()
        }

    private fun createUsedPhoneRepository(): UsedPhoneRepository {
        // W10.4: spec check, battery log and condition report are real
        // (RealUsedPhoneRepository); data usage still forwards to
        // RealDataUsageRepository inside it. The fake remains for
        // useRealData = false.
        val fake = FakeUsedPhoneRepository(
            context = appContext,
            deviceIdentityRepository = deviceIdentityRepository,
            hardwareRepository = hardwareRepository,
            appRepository = appRepository,
            testRepository = testRepository
        )
        return if (useRealData) {
            RealUsedPhoneRepository(
                context = appContext,
                database = database,
                deviceIdentityRepository = deviceIdentityRepository,
                testRepository = testRepository,
                batteryHealthRepository = batteryHealthRepository,
                imeiStore = imeiStore,
                fakeDelegate = fake
            )
        } else {
            fake
        }
    }

    private fun createUtilityRepository(): UtilityRepository {
        // W6.1: real Wi-Fi analyzer (RealUtilityRepository wraps the
        // fake; ping hosts are owned here in-memory). W10.4: charger
        // comparisons are persisted in DataStore by the real repo.
        // Everything else in the utility repo stays fake until its slice.
        val fake = FakeUtilityRepository(
            preferencesRepository = preferencesRepository
        )
        return if (useRealData) {
            RealUtilityRepository(
                appContext,
                fake,
                preferencesRepository,
                wifiTelemetryReader,
                samplingHub
            )
        } else {
            fake
        }
    }

    private fun createBatteryStatsRepository(): BatteryStatsRepository =
        // W9.1: real (BatteryStatsEngine over Room intervals/baselines/
        // sessions, fed by the monitor service). The Fake stays for
        // useRealData = false.
        if (useRealData) {
            RealBatteryStatsRepository(appContext, database, BatteryStatsEngine(database))
        } else {
            FakeBatteryStatsRepository()
        }
}
