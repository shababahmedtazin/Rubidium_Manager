package com.shabab.rubidium.data.fake

import android.content.Context
import android.os.Build
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedPhoneRepository
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.BackGlassCondition
import com.shabab.rubidium.data.model.BatteryDailyLogEntry
import com.shabab.rubidium.data.model.BatteryLogState
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.BodyCondition
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionGrade
import com.shabab.rubidium.data.model.ConditionOverviewSummary
import com.shabab.rubidium.data.model.ConditionQuestionsInput
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import com.shabab.rubidium.data.model.ConditionResultSummary
import com.shabab.rubidium.data.model.DataUsageDayPoint
import com.shabab.rubidium.data.model.DataUsagePeriod
import com.shabab.rubidium.data.model.DataUsagePlan
import com.shabab.rubidium.data.model.DataUsageSnapshot
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.ReferencePhoneSpec
import com.shabab.rubidium.data.model.ResaleEstimateRange
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenCondition
import com.shabab.rubidium.data.model.SpecCheckField
import com.shabab.rubidium.data.model.SpecCheckLed
import com.shabab.rubidium.data.model.SpecCheckRow
import com.shabab.rubidium.data.model.SpecCheckSnapshot
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.real.work.BatteryLogPrefsStore
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

class FakeUsedPhoneRepository(
    context: Context? = null,
    private val deviceIdentityRepository: DeviceIdentityRepository? = null,
    private val hardwareRepository: HardwareRepository = FakeHardwareRepository(),
    private val appRepository: AppRepository = FakeAppRepository(),
    private val testRepository: TestRepository? = null
) : UsedPhoneRepository {

    private val appContext = context?.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    private val specCatalog: List<ReferencePhoneSpec> by lazy { loadReferenceSpecsFromAssets() }
    private val selectedCatalogModel = MutableStateFlow<String?>(null)
    private val simulatedDetectedModel = MutableStateFlow<String?>(null)
    private val reportedModels = MutableStateFlow<Set<String>>(emptySet())
    private val specError = MutableStateFlow(false)

    private val batteryLogError = MutableStateFlow(false)
    private val batteryLogState = MutableStateFlow(buildInitialBatteryLog())

    private val dataUsagePeriod = MutableStateFlow(DataUsagePeriod.CYCLE)
    private val dataUsagePlan = MutableStateFlow(DataUsagePlan())
    private val dataUsageError = MutableStateFlow(false)

    private val conditionQuestions = MutableStateFlow(ConditionQuestionsInput())
    private val conditionIncludeImei = MutableStateFlow(false)
    private val conditionFormat = MutableStateFlow(ConditionExportFormat.PDF)
    private val conditionError = MutableStateFlow(false)

    private data class DetectedHardwareSpecs(
        val modelCode: String,
        val marketingName: String,
        val usableRamGb: Float,
        val usableStorageGb: Float,
        val chipset: String,
        val displayResolution: String,
        val maxRefreshHz: Int,
        val batteryCapacityMah: Int?,
        val cameraCount: Int?,
        val hasNfc: Boolean?,
        val has5g: Boolean?
    )

    private val identityFlow: Flow<DeviceIdentitySnapshot?> =
        deviceIdentityRepository?.observeIdentity() ?: flowOf(null)

    private val batteryTelemetryFlow: Flow<ResourceState<BatteryTelemetry>> =
        hardwareRepository.observeBatteryTelemetry()

    private val appsFlow: Flow<ResourceState<List<AppRecord>>> =
        appRepository.observeApps()

    private val suiteFlow: Flow<HardwareTestSuiteState> =
        testRepository?.observeSuiteState() ?: flowOf(HardwareTestSuiteState(items = emptyList()))

    override fun observeSpecCheck(): Flow<ResourceState<SpecCheckSnapshot>> = combine(
        identityFlow,
        selectedCatalogModel,
        simulatedDetectedModel,
        reportedModels,
        specError
    ) { identity, selectedCode, simDetectedCode, reported, hasError ->
        if (hasError) {
            ResourceState.Error("Unable to load official reference catalog")
        } else {
            val detected = buildDetectedHardware(identity, simDetectedCode)
            val targetCode = selectedCode ?: detected.modelCode
            val matched = findCatalogMatch(targetCode)
            val rows = if (matched != null) evaluateSpecRows(detected, matched) else emptyList()
            val diffCount = rows.count { it.led == SpecCheckLed.DIFFERENT }
            val unknownCount = rows.count { it.led == SpecCheckLed.UNKNOWN }
            ResourceState.Success(
                SpecCheckSnapshot(
                    catalog = specCatalog,
                    selectedCatalogModelCode = selectedCode,
                    detectedModelCode = detected.modelCode,
                    detectedMarketingName = detected.marketingName,
                    matchedSpec = matched,
                    rows = rows,
                    differenceCount = diffCount,
                    unknownCount = unknownCount,
                    reportedModels = reported
                )
            )
        }
    }

    override suspend fun selectSpecCatalogModel(modelCode: String?) {
        selectedCatalogModel.value = modelCode
    }

    override suspend fun setSimulatedDetectedModelCode(modelCode: String?) {
        simulatedDetectedModel.value = modelCode
    }

    override suspend fun reportUnknownModel(modelCode: String): Result<String> {
        val clean = modelCode.trim().ifBlank { "Unknown model" }
        reportedModels.update { it + clean }
        return Result.success("Queued $clean for catalog review")
    }

    override suspend fun refreshSpecCheck(simulateError: Boolean) {
        specError.value = simulateError
        delay(120L)
    }

    override fun observeBatteryLog(): Flow<ResourceState<BatteryLogState>> = combine(
        batteryLogState,
        batteryLogError,
        // W9.6 — the persisted switch is the source of truth for the
        // daily-snapshot flag (the worker reads the same store). The
        // in-memory state still updates immediately on toggle; this
        // re-applies the stored value so a restart can never show the
        // switch on while the worker is off. No context (tests /
        // previews) keeps the old in-memory-only behaviour.
        appContext?.let { BatteryLogPrefsStore(it).observeDailySnapshotEnabled() }
            ?: flowOf(true)
    ) { log, hasError, storedEnabled ->
        if (hasError) {
            ResourceState.Error("Battery cycle history log unavailable")
        } else {
            ResourceState.Success(log.copy(dailySnapshotEnabled = storedEnabled))
        }
    }

    override suspend fun setDailySnapshotEnabled(enabled: Boolean) {
        batteryLogState.update { it.copy(dailySnapshotEnabled = enabled) }
        // W9.6 — persist for the DailyBatterySnapshotWorker (W10's real
        // repository takes over this write).
        appContext?.let { BatteryLogPrefsStore(it).setDailySnapshotEnabled(enabled) }
    }

    override suspend fun captureDailySnapshot(): Result<BatteryDailyLogEntry> {
        val current = batteryLogState.value
        val existingToday = current.entries.firstOrNull { it.dateLabel == "Today" }
        val newEntry = if (existingToday != null) {
            existingToday.copy(
                endLevelPct = (existingToday.endLevelPct + 3).coerceAtMost(98),
                chargeSessions = existingToday.chargeSessions + 1,
                // Null stays null: a missing cycle count / max temp is
                // never replaced with a guessed 0 (see
                // BatteryDailyLogEntry).
                cyclesAdded = existingToday.cyclesAdded?.let { ((it + 0.14f) * 100f).roundToInt() / 100f },
                maxTempC = existingToday.maxTempC?.let { (it + 0.4f).coerceAtMost(40.5f) }
            )
        } else {
            BatteryDailyLogEntry(
                id = "bat_log_today",
                dateIso = "2026-11-20",
                dateLabel = "Today",
                startLevelPct = 46,
                endLevelPct = 82,
                chargeSessions = 1,
                cyclesAdded = 0.42f,
                minTempC = 28.4f,
                maxTempC = 35.1f,
                estimatedCapacityMah = current.currentEstimatedCapacityMah
            )
        }
        val updatedEntries = listOf(newEntry) + current.entries.filterNot { it.dateLabel == "Today" }
        // No estimated capacity yet (null until ≥ 2 valid sessions):
        // keep the trend unchanged instead of inventing a 0 mAh point.
        val updatedTrend = newEntry.estimatedCapacityMah?.let {
            current.trend30dMah.dropLast(1) + it.toFloat()
        } ?: current.trend30dMah
        batteryLogState.value = current.copy(
            lastSnapshotLabel = "Today · Just now",
            trend30dMah = updatedTrend,
            entries = updatedEntries
        )
        return Result.success(newEntry)
    }

    override fun buildBatteryLogCsv(state: BatteryLogState): String = buildString {
        appendLine("date,start_level_pct,end_level_pct,charge_sessions,cycles_added,min_temp_c,max_temp_c,estimated_capacity_mah")
        state.entries.forEach { entry ->
            appendLine(
                String.format(
                    Locale.US,
                    "%s,%d,%d,%d,%.2f,%.1f,%.1f,%d",
                    entry.dateIso,
                    entry.startLevelPct,
                    entry.endLevelPct,
                    entry.chargeSessions,
                    entry.cyclesAdded,
                    entry.minTempC,
                    entry.maxTempC,
                    entry.estimatedCapacityMah
                )
            )
        }
    }.trimEnd()

    override suspend fun refreshBatteryLog(simulateError: Boolean) {
        batteryLogError.value = simulateError
        delay(120L)
    }

    override fun observeDataUsage(): Flow<ResourceState<DataUsageSnapshot>> = combine(
        appsFlow,
        dataUsagePeriod,
        dataUsagePlan,
        dataUsageError
    ) { appsRes, period, plan, hasError ->
        when {
            hasError -> ResourceState.Error("Network traffic counters failed to respond")
            appsRes is ResourceState.Error -> ResourceState.Error(appsRes.message)
            appsRes is ResourceState.Success -> {
                ResourceState.Success(buildDataUsageSnapshot(appsRes.data, period, plan))
            }
            else -> ResourceState.Loading
        }
    }

    override suspend fun selectDataUsagePeriod(period: DataUsagePeriod) {
        dataUsagePeriod.value = period
    }

    override suspend fun updatePlanLimitGb(limitGb: Float) {
        val clamped = limitGb.coerceIn(1f, 2000f)
        dataUsagePlan.update { it.copy(monthlyLimitGb = clamped) }
    }

    override suspend fun updateBillingCycleDay(day: Int) {
        val clamped = day.coerceIn(1, 28)
        dataUsagePlan.update { it.copy(billingCycleDay = clamped) }
    }

    override suspend fun setPlanAlerts(alert80: Boolean, alert100: Boolean) {
        dataUsagePlan.update {
            it.copy(alertAt80Percent = alert80, alertAt100Percent = alert100)
        }
    }

    override suspend fun refreshDataUsage(simulateError: Boolean) {
        dataUsageError.value = simulateError
        appRepository.refresh(simulateError = simulateError)
    }

    override fun observeConditionReport(): Flow<ResourceState<ConditionReportSnapshot>> {
        val telemetrySafeFlow: Flow<BatteryTelemetry?> = batteryTelemetryFlow.map {
            (it as? ResourceState.Success)?.data
        }
        val baseInputsFlow = combine(
            identityFlow,
            suiteFlow,
            telemetrySafeFlow,
            observeSpecCheck()
        ) { identity, suite, bat, specRes ->
            Quad(identity, suite, bat, (specRes as? ResourceState.Success)?.data)
        }
        return combine(
            baseInputsFlow,
            conditionQuestions,
            conditionIncludeImei,
            conditionFormat,
            conditionError
        ) { quad, questions, includeImei, format, hasError ->
            if (hasError) {
                ResourceState.Error("Condition evaluation interrupted")
            } else {
                val (identity, suite, bat, specSnap) = quad
                ResourceState.Success(
                    buildConditionReport(
                        identity = identity,
                        suite = suite,
                        batteryTelemetry = bat,
                        specSnapshot = specSnap,
                        questions = questions,
                        includeImei = includeImei,
                        format = format
                    )
                )
            }
        }
    }

    override suspend fun updateConditionQuestions(transform: (ConditionQuestionsInput) -> ConditionQuestionsInput) {
        conditionQuestions.update(transform)
    }

    override suspend fun setConditionIncludeImei(include: Boolean) {
        conditionIncludeImei.value = include
    }

    override suspend fun setConditionExportFormat(format: ConditionExportFormat) {
        conditionFormat.value = format
    }

    override suspend fun refreshConditionReport(simulateError: Boolean) {
        conditionError.value = simulateError
        delay(120L)
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun buildDetectedHardware(
        identity: DeviceIdentitySnapshot?,
        simulatedCode: String?
    ): DetectedHardwareSpecs {
        val rawModel = simulatedCode ?: identity?.modelCode?.takeIf { it.isNotBlank() }
            ?: Build.MODEL.orEmpty().ifBlank { "RB-2026" }
        val usableRamGb = if (identity != null && identity.ramTotalBytes > 0L) {
            (identity.ramTotalBytes / 1_073_741_824f).coerceIn(2f, 32f)
        } else {
            11.3f // Realistic 12 GB usable RAM after kernel carveouts
        }
        val usableStorageGb = if (identity != null && identity.storageTotalBytes > 0L) {
            (identity.storageTotalBytes / 1_000_000_000f).coerceIn(32f, 1024f)
        } else {
            232.0f // Realistic 256 GB UFS usable capacity
        }
        val detectedChip = identity?.chipset
            ?.takeIf {
                it.isNotBlank() &&
                    !it.equals("unknown", ignoreCase = true) &&
                    !it.equals("ranchu", ignoreCase = true) &&
                    !it.equals("goldfish", ignoreCase = true)
            }
            ?: "RB-8400G"
        val resolvedMarketing = specCatalog.firstOrNull {
            it.modelCode.equals(rawModel, ignoreCase = true)
        }?.marketingName ?: identity?.marketingName?.takeIf { it.isNotBlank() } ?: rawModel

        return DetectedHardwareSpecs(
            modelCode = rawModel,
            marketingName = resolvedMarketing,
            usableRamGb = usableRamGb,
            usableStorageGb = usableStorageGb,
            chipset = detectedChip,
            displayResolution = "2400 × 1080",
            maxRefreshHz = 120,
            batteryCapacityMah = 5000,
            cameraCount = 4,
            hasNfc = true,
            has5g = true
        )
    }

    private fun findCatalogMatch(code: String): ReferencePhoneSpec? {
        return specCatalog.firstOrNull {
            it.modelCode.equals(code, ignoreCase = true) ||
                it.marketingName.equals(code, ignoreCase = true)
        }
    }

    private fun evaluateSpecRows(
        detected: DetectedHardwareSpecs,
        official: ReferencePhoneSpec
    ): List<SpecCheckRow> {
        val ramMatches = matchesUsableRam(detected.usableRamGb, official.officialRamOptionsGb)
        val storageMatches = matchesUsableStorage(detected.usableStorageGb, official.officialStorageOptionsGb)
        val chipsetMatches = normalizeToken(detected.chipset) == normalizeToken(official.chipset) ||
            normalizeToken(detected.chipset).contains(normalizeToken(official.chipset)) ||
            normalizeToken(official.chipset).contains(normalizeToken(detected.chipset))
        val resNormalizedDetected = normalizeResolution(detected.displayResolution)
        val resNormalizedOfficial = normalizeResolution(official.displayResolution)
        val displayMatches = resNormalizedDetected == resNormalizedOfficial &&
            official.refreshRatesHz.any { it == detected.maxRefreshHz }
        val batMatches = detected.batteryCapacityMah?.let { detBat ->
            abs(detBat - official.batteryCapacityMah) <= (official.batteryCapacityMah * 0.05f)
        }
        val camMatches = detected.cameraCount?.let { it == official.cameraCount }
        val nfcMatches = detected.hasNfc?.let { it == official.hasNfc }
        val has5gMatches = detected.has5g?.let { it == official.has5g }

        return listOf(
            SpecCheckRow(
                field = SpecCheckField.RAM,
                label = SpecCheckField.RAM.label,
                detectedValue = "${String.format(Locale.US, "%.1f", detected.usableRamGb)} GB usable (Estimated)",
                officialValue = "${official.officialRamOptionsGb.joinToString(" / ")} GB (Estimated tolerance)",
                led = if (ramMatches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT,
                isEstimated = true,
                note = "System kernel & GPU carveouts reduce reported usable RAM from physical DRAM."
            ),
            SpecCheckRow(
                field = SpecCheckField.STORAGE,
                label = SpecCheckField.STORAGE.label,
                detectedValue = "${String.format(Locale.US, "%.0f", detected.usableStorageGb)} GB usable (Estimated)",
                officialValue = "${official.officialStorageOptionsGb.joinToString(" / ")} GB (Estimated tolerance)",
                led = if (storageMatches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT,
                isEstimated = true,
                note = "System A/B partitions and formatting reserve ~8–15% of raw NAND."
            ),
            SpecCheckRow(
                field = SpecCheckField.CHIPSET,
                label = SpecCheckField.CHIPSET.label,
                detectedValue = detected.chipset,
                officialValue = official.chipset,
                led = if (chipsetMatches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT
            ),
            SpecCheckRow(
                field = SpecCheckField.DISPLAY,
                label = SpecCheckField.DISPLAY.label,
                detectedValue = "${detected.displayResolution} · ${detected.maxRefreshHz} Hz",
                officialValue = "${official.displayResolution} · ${official.refreshRatesHz.joinToString("/")} Hz",
                led = if (displayMatches) SpecCheckLed.MATCH else SpecCheckLed.DIFFERENT
            ),
            SpecCheckRow(
                field = SpecCheckField.BATTERY_CAPACITY,
                label = SpecCheckField.BATTERY_CAPACITY.label,
                detectedValue = detected.batteryCapacityMah?.let { "%,d mAh".format(Locale.US, it) } ?: "Unknown",
                officialValue = "%,d mAh".format(Locale.US, official.batteryCapacityMah),
                led = when (batMatches) {
                    true -> SpecCheckLed.MATCH
                    false -> SpecCheckLed.DIFFERENT
                    null -> SpecCheckLed.UNKNOWN
                }
            ),
            SpecCheckRow(
                field = SpecCheckField.CAMERAS,
                label = SpecCheckField.CAMERAS.label,
                detectedValue = detected.cameraCount?.let { "$it sensors" } ?: "Unknown",
                officialValue = "${official.cameraCount} sensors",
                led = when (camMatches) {
                    true -> SpecCheckLed.MATCH
                    false -> SpecCheckLed.DIFFERENT
                    null -> SpecCheckLed.UNKNOWN
                }
            ),
            SpecCheckRow(
                field = SpecCheckField.NFC,
                label = SpecCheckField.NFC.label,
                detectedValue = detected.hasNfc?.let { if (it) "Supported" else "Absent" } ?: "Unknown",
                officialValue = if (official.hasNfc) "Supported" else "Absent",
                led = when (nfcMatches) {
                    true -> SpecCheckLed.MATCH
                    false -> SpecCheckLed.DIFFERENT
                    null -> SpecCheckLed.UNKNOWN
                }
            ),
            SpecCheckRow(
                field = SpecCheckField.FIVE_G,
                label = SpecCheckField.FIVE_G.label,
                detectedValue = detected.has5g?.let { if (it) "NR 5G Capable" else "4G LTE only" } ?: "Unknown",
                officialValue = if (official.has5g) "NR 5G Capable" else "4G LTE only",
                led = when (has5gMatches) {
                    true -> SpecCheckLed.MATCH
                    false -> SpecCheckLed.DIFFERENT
                    null -> SpecCheckLed.UNKNOWN
                }
            )
        )
    }

    private fun buildDataUsageSnapshot(
        apps: List<AppRecord>,
        period: DataUsagePeriod,
        plan: DataUsagePlan
    ): DataUsageSnapshot {
        val wifiTotalMb: Float
        val mobileTotalMb: Float
        val breakdown: List<DataUsageDayPoint>

        val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        when (period) {
            DataUsagePeriod.TODAY -> {
                wifiTotalMb = apps.sumOf { it.wifiMbToday.toDouble() }.toFloat()
                mobileTotalMb = apps.sumOf { it.mobileMbToday.toDouble() }.toFloat()
                val slotWeights = listOf(0.08f, 0.14f, 0.22f, 0.18f, 0.24f, 0.14f)
                val slotLabels = listOf("04h", "08h", "12h", "16h", "20h", "Now")
                breakdown = slotLabels.mapIndexed { idx, lbl ->
                    DataUsageDayPoint(
                        label = lbl,
                        wifiMb = wifiTotalMb * slotWeights[idx],
                        mobileMb = mobileTotalMb * slotWeights[idx]
                    )
                }
            }
            DataUsagePeriod.DAYS_7 -> {
                val dailyWifi = (0 until 7).map { offset ->
                    val dayIdx = 23 + offset
                    apps.sumOf { (it.wifi30dMb.getOrNull(dayIdx) ?: it.wifiMbToday).toDouble() }.toFloat()
                }
                val dailyMobile = (0 until 7).map { offset ->
                    val dayIdx = 23 + offset
                    apps.sumOf { (it.mobile30dMb.getOrNull(dayIdx) ?: it.mobileMbToday).toDouble() }.toFloat()
                }
                wifiTotalMb = dailyWifi.sum()
                mobileTotalMb = dailyMobile.sum()
                breakdown = dayNames.mapIndexed { idx, lbl ->
                    DataUsageDayPoint(lbl, dailyWifi[idx], dailyMobile[idx])
                }
            }
            DataUsagePeriod.MONTH -> {
                wifiTotalMb = apps.sumOf { it.wifi30dMb.sum().toDouble() }.toFloat()
                mobileTotalMb = apps.sumOf { it.mobile30dMb.sum().toDouble() }.toFloat()
                breakdown = listOf("W1", "W2", "W3", "W4", "D29", "D30").mapIndexed { idx, lbl ->
                    val w = if (idx < 4) 0.22f else 0.06f
                    DataUsageDayPoint(lbl, wifiTotalMb * w, mobileTotalMb * w)
                }
            }
            DataUsagePeriod.CYCLE -> {
                // Realistic active billing cycle (~19 days elapsed, ~11 days remaining)
                val cycleDaysElapsed = 19
                val dailyWifi = (0 until 7).map { idx ->
                    val dayIdx = (30 - 7 + idx).coerceIn(0, 29)
                    apps.sumOf { (it.wifi30dMb.getOrNull(dayIdx) ?: it.wifiMbToday).toDouble() }.toFloat()
                }
                val dailyMobile = (0 until 7).map { idx ->
                    val dayIdx = (30 - 7 + idx).coerceIn(0, 29)
                    apps.sumOf { (it.mobile30dMb.getOrNull(dayIdx) ?: it.mobileMbToday).toDouble() }.toFloat()
                }
                wifiTotalMb = apps.sumOf { it.wifi30dMb.takeLast(cycleDaysElapsed).sum().toDouble() }.toFloat()
                mobileTotalMb = apps.sumOf { it.mobile30dMb.takeLast(cycleDaysElapsed).sum().toDouble() }.toFloat()
                breakdown = dayNames.mapIndexed { idx, lbl ->
                    DataUsageDayPoint(lbl, dailyWifi[idx], dailyMobile[idx])
                }
            }
        }

        val cycleMobileUsedMb = apps.sumOf { it.mobile30dMb.takeLast(19).sum().toDouble() }.toFloat()
        val limitMb = (plan.monthlyLimitGb * 1024f).coerceAtLeast(1024f)
        val usedPct = ((cycleMobileUsedMb / limitMb) * 100f).roundToInt().coerceAtLeast(0)
        val remainingDays = ((29 - (plan.billingCycleDay % 18)).coerceIn(4, 28))
        val dailyBudgetMb = ((limitMb - cycleMobileUsedMb).coerceAtLeast(0f)) / remainingDays.toFloat()

        return DataUsageSnapshot(
            period = period,
            wifiTotalMb = wifiTotalMb,
            mobileTotalMb = mobileTotalMb,
            dailyBreakdown = breakdown,
            plan = plan,
            cycleMobileUsedMb = cycleMobileUsedMb,
            dailyBudgetMb = dailyBudgetMb,
            cycleUsedPercent = usedPct,
            cycleDaysRemaining = remainingDays,
            alert80Triggered = plan.alertAt80Percent && usedPct >= 80,
            alert100Triggered = plan.alertAt100Percent && usedPct >= 100
        )
    }

    private fun buildConditionReport(
        identity: DeviceIdentitySnapshot?,
        suite: HardwareTestSuiteState,
        batteryTelemetry: BatteryTelemetry?,
        specSnapshot: SpecCheckSnapshot?,
        questions: ConditionQuestionsInput,
        includeImei: Boolean,
        format: ConditionExportFormat
    ): ConditionReportSnapshot {
        val detectedModel = identity?.modelCode?.takeIf { it.isNotBlank() } ?: Build.MODEL.orEmpty().ifBlank { "RB-2026" }
        val marketingName = identity?.marketingName?.takeIf { it.isNotBlank() } ?: "Rubidium Reference Phone"
        val osVersion = identity?.osSummary?.takeIf { it.isNotBlank() } ?: "Android ${Build.VERSION.RELEASE ?: "15"}"
        val ramGb = identity?.ramVariantGb ?: 12
        val romGb = identity?.romVariantGb ?: 256
        val protectedImei = identity?.protectedIdentifiers?.firstOrNull { it.id == "id_imei_1" }
        val maskedImei = protectedImei?.maskedValue ?: "•••• •••• •••• 4821"
        val rawImei = protectedImei?.unmaskedValue?.takeIf { it.isNotBlank() } ?: "354912110844821"

        val totalTests = suite.totalCount.coerceAtLeast(HardwareTestCatalog.definitions.size)
        val passedCount = suite.passCount
        val failedList = suite.items
            .filter { it.effectiveStatus == TestStatus.FAIL }
            .map { it.def.title }

        val batteryHealthPct = batteryTelemetry?.healthPercent ?: 96
        val batteryCycles = batteryTelemetry?.cycles ?: 214
        val specHasMatch = specSnapshot?.matchedSpec != null
        val specDiffs = specSnapshot?.differenceCount ?: 0
        val specVerdict = when {
            !specHasMatch -> "No reference profile matched"
            specDiffs == 0 -> "Everything matches"
            else -> "$specDiffs differences detected"
        }

        // Compute Condition Score & Deductions
        var score = 100
        val reasons = mutableListOf<String>()

        if (questions.screen != ScreenCondition.LIKE_NEW) {
            score -= questions.screen.deduction
            reasons += "Screen: ${questions.screen.label}"
        }
        if (questions.body != BodyCondition.LIKE_NEW) {
            score -= questions.body.deduction
            reasons += "Body: ${questions.body.label}"
        }
        if (questions.backGlass != BackGlassCondition.INTACT) {
            score -= questions.backGlass.deduction
            reasons += "Back glass: ${questions.backGlass.label}"
        }
        if (!questions.buttonsAllWorking) {
            score -= 14
            reasons += "Buttons not all working"
        }
        if (batteryHealthPct < 85) {
            val batPenalty = ((85 - batteryHealthPct) / 2).coerceIn(4, 15)
            score -= batPenalty
            reasons += "Battery health $batteryHealthPct% (< 85%)"
        }
        if (failedList.isNotEmpty()) {
            val testPenalty = (failedList.size * 8).coerceAtMost(24)
            score -= testPenalty
            reasons += "${failedList.size} diagnostic test failure${if (failedList.size == 1) "" else "s"}"
        }
        if (specHasMatch && specDiffs > 0) {
            score -= (specDiffs * 6).coerceAtMost(18)
            reasons += "$specDiffs hardware spec difference${if (specDiffs == 1) "" else "s"}"
        }
        if (!questions.hasBox) {
            score -= 2
            reasons += "Original box missing"
        }
        if (!questions.hasCharger) {
            score -= 2
            reasons += "Original charger missing"
        }
        score = score.coerceIn(0, 100)

        val grade = ConditionGrade.entries.first { score >= it.minScore }

        val parsedPrice = questions.originalPriceInput.trim()
            .replace(",", "")
            .toFloatOrNull()
        val resale = if (parsedPrice != null && parsedPrice > 0f) {
            val ageYears = computeAgeYears(questions.purchaseDateIso)
            val ageFactor = 0.85f.pow(ageYears).coerceIn(0.28f, 0.96f)
            val accessoryBonus = (if (questions.hasBox) 0.02f else 0f) + (if (questions.hasCharger) 0.02f else 0f)
            val warrantyBonus = if (questions.warrantyMonthsLeft >= 6) 0.03f else 0f
            val lowMult = (grade.multiplierLow * ageFactor + accessoryBonus * 0.5f).coerceIn(0.15f, 0.92f)
            val highMult = (grade.multiplierHigh * ageFactor + accessoryBonus + warrantyBonus).coerceIn(lowMult + 0.04f, 0.95f)
            val minAmt = ((parsedPrice * lowMult) / 5f).roundToInt() * 5
            val maxAmt = (((parsedPrice * highMult) / 5f).roundToInt() * 5).coerceAtLeast(minAmt + 5)
            ResaleEstimateRange(
                minAmount = minAmt.coerceAtLeast(1),
                maxAmount = maxAmt,
                currency = questions.currency,
                ageYearsLabel = String.format(Locale.US, "%.1f yr", ageYears)
            )
        } else {
            null
        }

        return ConditionReportSnapshot(
            overview = ConditionOverviewSummary(
                marketingName = marketingName,
                modelCode = detectedModel,
                osVersion = osVersion,
                storageSummary = "$romGb GB (Estimated)",
                ramSummary = "$ramGb GB (Estimated)",
                maskedImei = maskedImei,
                rawImeiForOptIn = rawImei,
                testsPassedCount = passedCount,
                testsFailedCount = failedList.size,
                testsTotalCount = totalTests,
                failedTestTitles = failedList,
                batteryHealthPercent = batteryHealthPct,
                batteryCycles = batteryCycles,
                specVerdictLabel = specVerdict,
                specDifferencesCount = specDiffs,
                hasReferenceSpec = specHasMatch
            ),
            questions = questions,
            result = ConditionResultSummary(
                grade = grade,
                score = score,
                loweringReasons = reasons,
                resaleEstimate = resale
            ),
            includeImei = includeImei,
            exportFormat = format,
            generatedDateLabel = "2026-11-20"
        )
    }

    private fun computeAgeYears(purchaseDateIso: String): Float {
        return runCatching {
            val purchase = LocalDate.parse(purchaseDateIso.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
            val today = LocalDate.of(2026, 11, 20)
            val days = ChronoUnit.DAYS.between(purchase, today).coerceIn(30L, 2500L)
            (days / 365.25f).coerceIn(0.1f, 7.0f)
        }.getOrDefault(1.4f)
    }

    private fun loadReferenceSpecsFromAssets(): List<ReferencePhoneSpec> {
        val loaded = runCatching {
            appContext?.assets?.open("reference_specs.json")?.bufferedReader()?.use { reader ->
                json.decodeFromString<List<ReferencePhoneSpec>>(reader.readText())
            }
        }.getOrNull()
        if (!loaded.isNullOrEmpty()) return loaded
        return DEFAULT_FALLBACK_SPECS
    }

    private fun buildInitialBatteryLog(): BatteryLogState {
        val trend = (0 until 30).map { idx ->
            (4850f - idx * 2.1f + if (idx % 3 == 0) 6f else -3f).coerceIn(4720f, 4880f)
        }
        val entries = listOf(
            BatteryDailyLogEntry("bat_d1", "2026-11-19", "Yesterday", 31, 85, 1, 0.54f, 27.8f, 36.2f, 4790),
            BatteryDailyLogEntry("bat_d2", "2026-11-18", "Nov 18", 22, 94, 1, 0.72f, 28.2f, 38.4f, 4792),
            BatteryDailyLogEntry("bat_d3", "2026-11-17", "Nov 17", 40, 88, 2, 0.65f, 26.9f, 34.7f, 4795),
            BatteryDailyLogEntry("bat_d4", "2026-11-16", "Nov 16", 18, 96, 1, 0.78f, 28.5f, 39.1f, 4798),
            BatteryDailyLogEntry("bat_d5", "2026-11-15", "Nov 15", 35, 82, 1, 0.47f, 27.1f, 33.9f, 4800),
            BatteryDailyLogEntry("bat_d6", "2026-11-14", "Nov 14", 27, 90, 2, 0.68f, 27.4f, 36.8f, 4804),
            BatteryDailyLogEntry("bat_d7", "2026-11-13", "Nov 13", 15, 100, 1, 0.85f, 28.9f, 39.6f, 4808)
        )
        return BatteryLogState(
            dailySnapshotEnabled = true,
            lastSnapshotLabel = "Yesterday · 23:45",
            designCapacityMah = 5000,
            currentEstimatedCapacityMah = 4790,
            trend30dMah = trend,
            entries = entries
        )
    }

    companion object {
        internal fun matchesUsableRam(detectedGb: Float, officialOptionsGb: List<Int>): Boolean {
            return officialOptionsGb.any { opt ->
                val minUsable = opt * 0.78f
                val maxUsable = opt * 1.06f
                detectedGb in minUsable..maxUsable
            }
        }

        internal fun matchesUsableStorage(detectedGb: Float, officialOptionsGb: List<Int>): Boolean {
            return officialOptionsGb.any { opt ->
                val minUsable = opt * 0.72f
                val maxUsable = opt * 1.05f
                detectedGb in minUsable..maxUsable
            }
        }

        private fun normalizeToken(raw: String): String =
            raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

        private fun normalizeResolution(raw: String): String =
            raw.lowercase(Locale.US)
                .replace("×", "x")
                .replace(Regex("[^0-9x]"), "")

        private val DEFAULT_FALLBACK_SPECS = listOf(
            ReferencePhoneSpec(
                modelCode = "RB-2026",
                marketingName = "Rubidium Reference Phone",
                officialRamOptionsGb = listOf(8, 12),
                officialStorageOptionsGb = listOf(128, 256),
                chipset = "RB-8400G",
                displayResolution = "2400 × 1080",
                refreshRatesHz = listOf(60, 120),
                batteryCapacityMah = 5000,
                cameraCount = 4,
                hasNfc = true,
                has5g = true
            )
        )
    }
}
