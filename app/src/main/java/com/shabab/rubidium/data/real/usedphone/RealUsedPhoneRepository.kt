package com.shabab.rubidium.data.real.usedphone

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.telephony.TelephonyManager
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedPhoneRepository
import com.shabab.rubidium.data.local.BatteryDailyEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.BatteryDailyLogEntry
import com.shabab.rubidium.data.model.BatteryHealthSnapshot
import com.shabab.rubidium.data.model.BatteryLogState
import com.shabab.rubidium.data.model.BatteryHealthRepository
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionOverviewSummary
import com.shabab.rubidium.data.model.ConditionQuestionsInput
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import com.shabab.rubidium.data.model.ConditionResultSummary
import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.model.DataUsageSnapshot
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.ReferencePhoneSpec
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SpecCheckLed
import com.shabab.rubidium.data.model.SpecCheckSnapshot
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.real.display.DisplayTelemetryReader
import com.shabab.rubidium.data.real.readBatteryReading
import com.shabab.rubidium.data.real.readCycleCount
import com.shabab.rubidium.data.real.usage.RealDataUsageRepository
import com.shabab.rubidium.data.real.work.BatteryDailyCsv
import com.shabab.rubidium.data.real.work.BatteryLogPrefsStore
import com.shabab.rubidium.data.real.work.DailySnapshotAggregator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * W10.4 — the real `UsedPhoneRepository`. Replaces the fake's invented
 * spec/battery-log/condition values (remaining-fakes.md §1.3) with
 * readings from the real Lab repos:
 *
 * - **Spec check:** detected RAM/storage/chipset from
 *   [DeviceIdentityRepository], display resolution + max refresh from
 *   [DisplayTelemetryReader], physical camera count from `CameraManager`
 *   (logical multi-cameras expanded via `physicalCameraIds`), NFC from
 *   `PackageManager`, 5G from `TelephonyManager`'s NR bitmask, battery
 *   capacity from the sysfs `charge_full_design` gauge. Matching is
 *   against VERIFIED reference entries only — the RB-2026 fake entry
 *   was deleted from the asset, and an unverified entry can never be
 *   matched or selected.
 * - **Battery log:** the real Room `battery_daily` rows (W9.6) +
 *   [BatteryDailyCsv] for the export; `captureDailySnapshot` reuses
 *   [DailySnapshotAggregator] for today (the periodic worker's
 *   yesterday-first logic is untouched). Owns [BatteryLogPrefsStore]
 *   (same file `rubidium_battery_log`, same key).
 * - **Condition report:** real overview (identity, suite counts/failed
 *   titles, nullable W9.3 battery health, own spec flow, IMEI from
 *   [ImeiStore] with the short report mask) + [ConditionMath]; the
 *   resale estimate is the W10.4 formula, never the fake's.
 * - **Data usage:** forwarded to an internal [RealDataUsageRepository]
 *   (unchanged from W9.4).
 *
 * A day with no battery samples never gets an invented row, and a
 * value the phone cannot report produces an UNKNOWN LED / "Unknown"
 * text, never a guessed number.
 */
class RealUsedPhoneRepository(
    context: Context,
    private val database: RubidiumDatabase = RubidiumDatabase.get(context),
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val testRepository: TestRepository,
    private val batteryHealthRepository: BatteryHealthRepository,
    private val imeiStore: ImeiStore? = null,
    fakeDelegate: UsedPhoneRepository
) : UsedPhoneRepository {

    private val appContext = context.applicationContext
    private val dataUsageRepository = RealDataUsageRepository(appContext, fakeDelegate)
    private val specCheckStore = SpecCheckStore(appContext)
    private val conditionQuestionsStore = ConditionQuestionsStore(appContext)
    private val batteryLogPrefsStore = BatteryLogPrefsStore(appContext)

    private val refreshTick = MutableStateFlow(0L)
    private val specError = MutableStateFlow(false)
    private val batteryLogError = MutableStateFlow(false)
    private val conditionError = MutableStateFlow(false)

    @Volatile
    private var latestBatteryRows: List<BatteryDailyEntity> = emptyList()

    private val json = Json { ignoreUnknownKeys = true }

    private data class SpecInputs(
        val identity: DeviceIdentitySnapshot?,
        val selection: String?,
        val simulated: String?
    )

    private data class DeviceInputs(
        val identity: DeviceIdentitySnapshot?,
        val suite: HardwareTestSuiteState
    )

    private data class PrefsInputs(
        val questions: ConditionQuestionsInput,
        val includeImei: Boolean,
        val format: ConditionExportFormat
    )

    private data class ConditionInputs(
        val device: DeviceInputs,
        val prefs: PrefsInputs,
        val spec: ResourceState<SpecCheckSnapshot>
    )

    // ------------------------------------------------------------------
    // Data usage — forwarded unchanged to RealDataUsageRepository (W9.4).
    // ------------------------------------------------------------------

    override fun observeDataUsage(): Flow<ResourceState<DataUsageSnapshot>> =
        dataUsageRepository.observeDataUsage()

    override suspend fun selectDataUsagePeriod(period: DataUsagePeriod) =
        dataUsageRepository.selectDataUsagePeriod(period)

    override suspend fun updatePlanLimitGb(limitGb: Float) =
        dataUsageRepository.updatePlanLimitGb(limitGb)

    override suspend fun updateBillingCycleDay(day: Int) =
        dataUsageRepository.updateBillingCycleDay(day)

    override suspend fun setPlanAlerts(alert80: Boolean, alert100: Boolean) =
        dataUsageRepository.setPlanAlerts(alert80, alert100)

    override suspend fun refreshDataUsage(simulateError: Boolean) =
        dataUsageRepository.refreshDataUsage(simulateError)

    // ------------------------------------------------------------------
    // Spec authenticity check.
    // ------------------------------------------------------------------

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSpecCheck(): Flow<ResourceState<SpecCheckSnapshot>> {
        val identityFlow: Flow<DeviceIdentitySnapshot?> =
            deviceIdentityRepository?.observeIdentity() ?: flowOf(null)
        return combine(
            identityFlow,
            specCheckStore.observeSelection(),
            specCheckStore.observeSimulated(),
            refreshTick
        ) { identity, selection, simulated, _ ->
            SpecInputs(identity, selection, simulated)
        }.transformLatest { inputs ->
            emit(ResourceState.Loading)
            if (specError.value) {
                emit(ResourceState.Error("Spec check unavailable (simulated error)"))
                return@transformLatest
            }
            emit(loadSpecCheck(inputs))
        }.flowOn(Dispatchers.IO)
    }

    private suspend fun loadSpecCheck(inputs: SpecInputs): ResourceState<SpecCheckSnapshot> =
        runCatching {
            val catalog = loadVerifiedReferenceSpecs()
            val detectedModelCode = inputs.simulated?.trim()?.takeIf { it.isNotEmpty() }
                ?: inputs.identity?.modelCode?.trim()?.takeIf { it.isNotEmpty() }
                ?: Build.MODEL.orEmpty().trim().takeIf { it.isNotEmpty() }
                ?: "Unknown model"
            val detected = buildDetectedValues(inputs.identity)
            val matched = inputs.selection?.let { code ->
                catalog.firstOrNull { it.modelCode.equals(code, ignoreCase = true) }
            } ?: catalog.firstOrNull {
                it.modelCode.equals(detectedModelCode, ignoreCase = true)
            }
            val rows = matched?.let { SpecCheckMath.evaluateSpecRows(detected, it) }
                ?: emptyList()
            val reported = specCheckStore.observeReported().first()
            ResourceState.Success(
                SpecCheckSnapshot(
                    catalog = catalog,
                    selectedCatalogModelCode = matched?.modelCode
                        ?: inputs.selection,
                    detectedModelCode = detectedModelCode,
                    detectedMarketingName = inputs.identity?.marketingName
                        ?.takeIf { it.isNotBlank() }
                        ?: detectedModelCode,
                    matchedSpec = matched,
                    rows = rows,
                    differenceCount = rows.count { it.led == SpecCheckLed.DIFFERENT },
                    unknownCount = rows.count { it.led == SpecCheckLed.UNKNOWN },
                    reportedModels = reported
                )
            )
        }.getOrElse {
            ResourceState.Error("Spec check unreadable: ${it.message}")
        }

    /**
     * Verified entries only. The asset is read fresh on every load so a
     * catalog Shabab edits on the PC is picked up without a reinstall
     * rebuild — and if the asset is missing or unreadable the catalog
     * is EMPTY (\"No reference data\"), never the RB-2026 fake fallback
     * the fake used.
     */
    private fun loadVerifiedReferenceSpecs(): List<ReferencePhoneSpec> =
        runCatching {
            appContext.assets.open("reference_specs.json").bufferedReader().use { reader ->
                json.decodeFromString<List<ReferencePhoneSpec>>(reader.readText())
            }
        }.getOrNull().orEmpty().filter { it.verified }

    private fun buildDetectedValues(identity: DeviceIdentitySnapshot?): DetectedSpecValues {
        val usableRamGb = identity?.ramTotalBytes?.takeIf { it > 0L }?.let { bytes ->
            (bytes / 1_073_741_824f).coerceIn(2f, 32f)
        }
        val usableStorageGb = identity?.storageTotalBytes?.takeIf { it > 0L }?.let { bytes ->
            (bytes / 1_000_000_000f).coerceIn(32f, 1024f)
        }
        val chipset = identity?.chipset?.trim()?.takeIf { it.isNotEmpty() }
            ?.takeUnless { it.lowercase(Locale.US) in setOf("unknown", "ranchu", "goldfish") }
        val display = runCatching { DisplayTelemetryReader(appContext).readSnapshot() }.getOrNull()
        val maxRefreshHz = display?.let { snap ->
            snap.supportedModes.mapNotNull { chip ->
                Regex("""(\d+)\s*Hz""").find(chip)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }.maxOrNull() ?: snap.currentRefreshHz.takeIf { it > 0 }
        }
        // Sysfs design capacity is a genuine gauge read of the fitted
        // battery — the right DETECTED value for a spec check. (It must
        // NOT stand in for the *rated* capacity in the W9.3 health
        // estimator; that rule is unchanged.)
        val batteryCapacityMah = runCatching {
            appContext.readBatteryReading().designCapacityMah
        }.getOrNull()
        return DetectedSpecValues(
            usableRamGb = usableRamGb,
            variantRamGb = identity?.ramVariantGb?.takeIf { it > 0 },
            usableStorageGb = usableStorageGb,
            variantStorageGb = identity?.romVariantGb?.takeIf { it > 0 },
            chipset = chipset,
            displayWidthPx = display?.widthPx?.takeIf { it > 0 },
            displayHeightPx = display?.heightPx?.takeIf { it > 0 },
            maxRefreshHz = maxRefreshHz,
            batteryCapacityMah = batteryCapacityMah,
            cameraCount = readPhysicalCameraCount(),
            hasNfc = runCatching {
                appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)
            }.getOrNull(),
            has5g = readHas5g()
        )
    }

    /** Total physical lenses, front + rear: a logical multi-camera counts as its physical lenses. */
    private fun readPhysicalCameraCount(): Int? = runCatching {
        val manager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        var count = 0
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            val isLogical = capabilities?.contains(
                CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA
            ) == true
            count += if (isLogical) chars.physicalCameraIds.size.coerceAtLeast(1) else 1
        }
        count.takeIf { it > 0 }
    }.getOrNull()

    /** 5G support from the supported radio-access bitmask; null when the radio reports nothing. */
    private fun readHas5g(): Boolean? = runCatching {
        val telephony = appContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val family = telephony.supportedRadioAccessFamily
        if (family == 0L) null else (family and TelephonyManager.NETWORK_TYPE_BITMASK_NR) != 0L
    }.getOrNull()

    override suspend fun selectSpecCatalogModel(modelCode: String?) {
        specCheckStore.selectCatalogModel(modelCode)
        refreshTick.value = System.currentTimeMillis()
    }

    override suspend fun setSimulatedDetectedModelCode(modelCode: String?) {
        specCheckStore.setSimulatedDetectedModelCode(modelCode)
        refreshTick.value = System.currentTimeMillis()
    }

    override suspend fun reportUnknownModel(modelCode: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val code = modelCode.trim().ifEmpty { "Unknown model" }
                val identity = deviceIdentityRepository?.observeIdentity()?.firstOrNull()
                val detected = buildDetectedValues(identity)
                specCheckStore.markReported(code)
                buildString {
                    appendLine("Rubidium reference-spec report")
                    appendLine("Model: $code")
                    append("Detected: ")
                    append(detectedSummary(detected))
                    appendLine()
                    append("(No IMEI included.)")
                }
            }
        }

    private fun detectedSummary(detected: DetectedSpecValues): String {
        val ram = detected.usableRamGb?.let { "%.1f GB usable".format(Locale.US, it) }
            ?: detected.variantRamGb?.let { "$it GB (variant)" } ?: "Unknown"
        val storage = detected.usableStorageGb?.let { "%.0f GB usable".format(Locale.US, it) }
            ?: detected.variantStorageGb?.let { "$it GB (variant)" } ?: "Unknown"
        val display = if (detected.displayWidthPx != null && detected.displayHeightPx != null) {
            "${detected.displayWidthPx} × ${detected.displayHeightPx}" +
                (detected.maxRefreshHz?.let { " · $it Hz max" } ?: "")
        } else {
            "Unknown"
        }
        val battery = detected.batteryCapacityMah?.let { "$it mAh" } ?: "Unknown"
        val cameras = detected.cameraCount?.toString() ?: "Unknown"
        val nfc = detected.hasNfc?.let { if (it) "Yes" else "No" } ?: "Unknown"
        val fiveG = detected.has5g?.let { if (it) "Yes" else "No" } ?: "Unknown"
        return "RAM $ram · Storage $storage · Chipset ${detected.chipset ?: "Unknown"}" +
            " · Display $display · Battery $battery · Cameras $cameras" +
            " · NFC $nfc · 5G $fiveG"
    }

    override suspend fun refreshSpecCheck(simulateError: Boolean) {
        specError.value = simulateError
        refreshTick.value = System.currentTimeMillis()
    }

    // ------------------------------------------------------------------
    // Battery log — real Room battery_daily rows (W9.6).
    // ------------------------------------------------------------------

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeBatteryLog(): Flow<ResourceState<BatteryLogState>> {
        return combine(
            batteryLogPrefsStore.observeDailySnapshotEnabled(),
            refreshTick
        ) { enabled, _ -> enabled }
            .transformLatest { enabled ->
                emit(ResourceState.Loading)
                if (batteryLogError.value) {
                    emit(ResourceState.Error("Battery log unavailable (simulated error)"))
                    return@transformLatest
                }
                emit(loadBatteryLog(enabled))
            }.flowOn(Dispatchers.IO)
    }

    private suspend fun loadBatteryLog(enabled: Boolean): ResourceState<BatteryLogState> =
        runCatching {
            val rows = database.batteryDailyDao().recent(30)
            latestBatteryRows = rows
            val health = currentHealthSnapshot()
            ResourceState.Success(
                BatteryLogState(
                    dailySnapshotEnabled = enabled,
                    lastSnapshotLabel = rows.firstOrNull()?.let { dateLabel(it.dayStartMs) }
                        ?: "No snapshots yet",
                    designCapacityMah = health?.designCapacityMah,
                    currentEstimatedCapacityMah = health?.estimatedCapacityMah,
                    trend30dMah = DailySnapshotAggregator.trendMah(rows),
                    entries = rows.map(::toBatteryLogEntry)
                )
            )
        }.getOrElse {
            ResourceState.Error("Battery log unreadable: ${it.message}")
        }

    private fun toBatteryLogEntry(row: BatteryDailyEntity): BatteryDailyLogEntry {
        val date = Instant.ofEpochMilli(row.dayStartMs)
            .atZone(ZoneId.systemDefault()).toLocalDate()
        return BatteryDailyLogEntry(
            id = "bat_${row.dayStartMs}",
            dateIso = date.toString(),
            dateLabel = dateLabel(row.dayStartMs),
            startLevelPct = row.startLevelPct,
            endLevelPct = row.endLevelPct,
            chargeSessions = row.chargeSessions,
            cyclesAdded = row.cyclesAdded,
            minTempC = row.minTempC,
            maxTempC = row.maxTempC,
            estimatedCapacityMah = row.estCapacityUah?.let { (it / 1000L).toInt() }
        )
    }

    private fun dateLabel(dayStartMs: Long): String {
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(dayStartMs).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> date.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
        }
    }

    override suspend fun setDailySnapshotEnabled(enabled: Boolean) {
        batteryLogPrefsStore.setDailySnapshotEnabled(enabled)
        refreshTick.value = System.currentTimeMillis()
    }

    /**
     * On-demand snapshot for TODAY (the periodic worker's
     * yesterday-first logic is untouched). Throws when there are no
     * samples yet today — a day with no samples never gets an invented
     * 0% → 0% row.
     */
    override suspend fun captureDailySnapshot(): Result<BatteryDailyLogEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                val now = System.currentTimeMillis()
                val (start, end) = DailySnapshotAggregator.dayWindowMs(now)
                val samples = database.batterySampleDao().between(start, end)
                if (samples.isEmpty()) {
                    throw IllegalStateException("No battery samples yet today")
                }
                val sessions = database.batterySessionDao()
                    .completedChargeBetween(start, end)
                val intervals = database.batteryIntervalDao().between(start, end)
                val cycleNow = runCatching { appContext.readCycleCount() }.getOrNull()
                val prevCycle = database.batteryDailyDao()
                    .latestBefore(start)?.cycleCountAtSnapshot
                val estUah = currentHealthSnapshot()
                    ?.estimatedCapacityMah?.let { it * 1000L }
                val row = DailySnapshotAggregator.build(
                    dayStartMs = start,
                    dayEndMs = end,
                    samples = samples,
                    chargeSessions = sessions,
                    intervals = intervals,
                    cycleCountNow = cycleNow,
                    prevCycleCount = prevCycle,
                    estCapacityUah = estUah
                ) ?: throw IllegalStateException("No battery samples yet today")
                database.batteryDailyDao().upsert(row)
                latestBatteryRows = database.batteryDailyDao().recent(30)
                refreshTick.value = System.currentTimeMillis()
                toBatteryLogEntry(row)
            }
        }

    override fun buildBatteryLogCsv(state: BatteryLogState): String =
        BatteryDailyCsv.build(latestBatteryRows)

    override suspend fun refreshBatteryLog(simulateError: Boolean) {
        batteryLogError.value = simulateError
        refreshTick.value = System.currentTimeMillis()
    }

    // ------------------------------------------------------------------
    // Condition report — real overview + ConditionMath.
    // ------------------------------------------------------------------

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeConditionReport(): Flow<ResourceState<ConditionReportSnapshot>> {
        val identityFlow: Flow<DeviceIdentitySnapshot?> =
            deviceIdentityRepository?.observeIdentity() ?: flowOf(null)
        val deviceFlow = combine(
            identityFlow,
            testRepository.observeSuiteState(),
            refreshTick
        ) { identity, suite, _ -> DeviceInputs(identity, suite) }
        val prefsFlow = combine(
            conditionQuestionsStore.observeQuestions(),
            conditionQuestionsStore.observeIncludeImei(),
            conditionQuestionsStore.observeExportFormat()
        ) { questions, includeImei, format -> PrefsInputs(questions, includeImei, format) }
        return combine(deviceFlow, prefsFlow, observeSpecCheck(), refreshTick) { device, prefs, spec, _ ->
            ConditionInputs(device, prefs, spec)
        }.transformLatest { inputs ->
            emit(ResourceState.Loading)
            if (conditionError.value) {
                emit(ResourceState.Error("Condition report unavailable (simulated error)"))
                return@transformLatest
            }
            emit(loadConditionReport(inputs))
        }.flowOn(Dispatchers.IO)
    }

    private suspend fun loadConditionReport(
        inputs: ConditionInputs
    ): ResourceState<ConditionReportSnapshot> = runCatching {
        val identity = inputs.device.identity
        val suite = inputs.device.suite
        val questions = inputs.prefs.questions
        val health = currentHealthSnapshot()
        val spec = (inputs.spec as? ResourceState.Success)?.data
        val imeis = runCatching { imeiStore?.readImeis() }.getOrNull()
        val (maskedImei, rawImei) = resolveImei(imeis, identity)
        val specVerdictLabel = when {
            spec?.matchedSpec == null -> "No reference data"
            spec.differenceCount > 0 -> "Spec differences found"
            spec.unknownCount > 0 -> "Some values unknown"
            else -> "All specs match"
        }
        val failedTitles = suite.supportedItems
            .filter { it.effectiveStatus == TestStatus.FAIL }
            .map { it.def.title }
        val overview = ConditionOverviewSummary(
            marketingName = identity?.marketingName?.takeIf { it.isNotBlank() }
                ?: "Unknown model",
            modelCode = identity?.modelCode?.takeIf { it.isNotBlank() }
                ?: "Unknown model",
            osVersion = identity?.osSummary?.takeIf { it.isNotBlank() }
                ?: "Android ${Build.VERSION.RELEASE}",
            storageSummary = identity?.let { "${it.romVariantGb} GB" } ?: "—",
            ramSummary = identity?.let { "${it.ramVariantGb} GB" } ?: "—",
            maskedImei = maskedImei,
            rawImeiForOptIn = rawImei,
            testsPassedCount = suite.passCount,
            testsFailedCount = suite.failCount,
            testsTotalCount = suite.totalCount.coerceAtLeast(HardwareTestCatalog.definitions.size),
            failedTestTitles = failedTitles,
            batteryHealthPercent = health?.healthPercent,
            batteryCycles = health?.chargeCycles,
            specVerdictLabel = specVerdictLabel,
            specDifferencesCount = spec?.differenceCount ?: 0,
            hasReferenceSpec = spec?.matchedSpec != null
        )
        val (score, reasons) = ConditionMath.score(
            questions = questions,
            batteryHealthPercent = health?.healthPercent,
            failedTestCount = suite.failCount,
            specDifferences = spec?.differenceCount ?: 0,
            hasReferenceSpec = spec?.matchedSpec != null
        )
        val grade = ConditionMath.gradeForScore(score)
        val age = ConditionMath.ageYears(
            purchaseDateIso = questions.purchaseDateIso,
            releaseYear = spec?.matchedSpec?.releaseYear
        )
        val estimate = ConditionMath.estimate(
            originalPriceInput = questions.originalPriceInput,
            ageYears = age,
            grade = grade,
            currency = questions.currency
        )
        ResourceState.Success(
            ConditionReportSnapshot(
                overview = overview,
                questions = questions,
                result = ConditionResultSummary(
                    grade = grade,
                    score = score,
                    loweringReasons = reasons,
                    resaleEstimate = estimate
                ),
                includeImei = inputs.prefs.includeImei,
                exportFormat = inputs.prefs.format,
                generatedDateLabel = LocalDate.now().toString()
            )
        )
    }.getOrElse {
        ResourceState.Error("Condition report unreadable: ${it.message}")
    }

    /**
     * IMEI for the report: the encrypted [ImeiStore] first, the identity
     * snapshot's vaulted identifier as a fallback. Never invented —
     * "Not saved" with an empty raw value when the user never saved one.
     */
    private fun resolveImei(
        imeis: ImeiData?,
        identity: DeviceIdentitySnapshot?
    ): Pair<String, String> {
        val raw = imeis?.imei1?.takeIf { it.isNotBlank() }
            ?: identity?.protectedIdentifiers
                ?.firstOrNull { it.id == "id_imei_1" }
                ?.unmaskedValue?.takeIf { it.isNotBlank() }
            ?: ""
        val masked = if (raw.isNotBlank()) ImeiData.maskImeiShort(raw) else "Not saved"
        return masked to raw
    }

    override suspend fun updateConditionQuestions(
        transform: (ConditionQuestionsInput) -> ConditionQuestionsInput
    ) {
        conditionQuestionsStore.updateQuestions(transform)
        refreshTick.value = System.currentTimeMillis()
    }

    override suspend fun setConditionIncludeImei(include: Boolean) {
        conditionQuestionsStore.setIncludeImei(include)
        refreshTick.value = System.currentTimeMillis()
    }

    override suspend fun setConditionExportFormat(format: ConditionExportFormat) {
        conditionQuestionsStore.setExportFormat(format)
        refreshTick.value = System.currentTimeMillis()
    }

    override suspend fun refreshConditionReport(simulateError: Boolean) {
        conditionError.value = simulateError
        refreshTick.value = System.currentTimeMillis()
    }

    // ------------------------------------------------------------------
    // Shared helpers.
    // ------------------------------------------------------------------

    /**
     * The W9.3 session estimate via the interface flow: the flow's first
     * emission is the current snapshot (Success or Error) — there is no
     * `healthSummary()` on the interface, only on the implementation.
     * `.first()` cancels the ticker after that emission.
     */
    private suspend fun currentHealthSnapshot(): BatteryHealthSnapshot? {
        val state = batteryHealthRepository.observeBatteryHealth().first()
        return (state as? ResourceState.Success)?.data
    }
}
