package com.shabab.rubidium.data.model

import kotlinx.serialization.Serializable

@Serializable
data class ReferencePhoneSpec(
    val modelCode: String,
    val marketingName: String,
    val officialRamOptionsGb: List<Int>,
    val officialStorageOptionsGb: List<Int>,
    val chipset: String,
    val displayResolution: String,
    val refreshRatesHz: List<Int>,
    val batteryCapacityMah: Int,
    val cameraCount: Int,
    val hasNfc: Boolean,
    val has5g: Boolean,
    /**
     * W10.4 — verification honesty. `verified` is true ONLY when the
     * entry was checked against a real source (GSMArena / PhoneArena)
     * — an unverified entry is never presented as a real reference,
     * and the spec check never matches against one. The RB-2026 fake
     * entry was deleted from the asset, not marked unverified, so no
     * invented reference can be selected at all.
     */
    val verified: Boolean = false,
    /** Where the values were checked, e.g. "GSMArena / PhoneArena (checked 2026-12-06)". */
    val verifiedSource: String = "",
    /** Release year, for the condition-report age fallback. */
    val releaseYear: Int? = null,
    val ipRating: String? = null
)

enum class SpecCheckLed(val label: String) {
    MATCH("Match"),
    DIFFERENT("Different"),
    UNKNOWN("Unknown")
}

enum class SpecCheckField(val label: String) {
    RAM("RAM"),
    STORAGE("Storage"),
    CHIPSET("Chipset"),
    DISPLAY("Display"),
    BATTERY_CAPACITY("Battery capacity"),
    CAMERAS("Cameras"),
    NFC("NFC"),
    FIVE_G("5G")
}

data class SpecCheckRow(
    val field: SpecCheckField,
    val label: String,
    val detectedValue: String,
    val officialValue: String,
    val led: SpecCheckLed,
    val isEstimated: Boolean = false,
    val note: String? = null
)

data class SpecCheckSnapshot(
    val catalog: List<ReferencePhoneSpec>,
    val selectedCatalogModelCode: String? = null,
    val detectedModelCode: String,
    val detectedMarketingName: String,
    val matchedSpec: ReferencePhoneSpec? = null,
    val rows: List<SpecCheckRow> = emptyList(),
    val differenceCount: Int = 0,
    val unknownCount: Int = 0,
    val reportedModels: Set<String> = emptySet()
)

data class BatteryDailyLogEntry(
    val id: String,
    val dateIso: String,
    val dateLabel: String,
    val startLevelPct: Int,
    val endLevelPct: Int,
    val chargeSessions: Int,
    /** Null when the phone does not report a cycle count — never a guessed 0. */
    val cyclesAdded: Float?,
    val minTempC: Float?,
    val maxTempC: Float?,
    /** Null until ≥ 2 valid charge sessions (W9.3 estimator). */
    val estimatedCapacityMah: Int?
)

data class BatteryLogState(
    val dailySnapshotEnabled: Boolean = true,
    val lastSnapshotLabel: String = "No snapshots yet",
    /** Null until a design capacity is known (spec sheet or user-entered). */
    val designCapacityMah: Int? = null,
    /** Null until the W9.3 estimator has ≥ 2 valid charge sessions. */
    val currentEstimatedCapacityMah: Int? = null,
    val trend30dMah: List<Float>,
    val entries: List<BatteryDailyLogEntry>
)

enum class DataUsagePeriod(val label: String) {
    TODAY("Today"),
    DAYS_7("7 days"),
    MONTH("Month"),
    CYCLE("Cycle")
}

data class DataUsageDayPoint(
    val label: String,
    val wifiMb: Float,
    val mobileMb: Float
) {
    val totalMb: Float get() = wifiMb + mobileMb
}

data class DataUsagePlan(
    val monthlyLimitGb: Float = 50f,
    val billingCycleDay: Int = 1,
    val alertAt80Percent: Boolean = true,
    val alertAt100Percent: Boolean = true
)

data class DataUsageSnapshot(
    val period: DataUsagePeriod = DataUsagePeriod.CYCLE,
    val wifiTotalMb: Float = 0f,
    val mobileTotalMb: Float = 0f,
    val dailyBreakdown: List<DataUsageDayPoint> = emptyList(),
    val plan: DataUsagePlan = DataUsagePlan(),
    val cycleMobileUsedMb: Float = 0f,
    val dailyBudgetMb: Float = 0f,
    val cycleUsedPercent: Int = 0,
    val cycleDaysRemaining: Int = 12,
    val alert80Triggered: Boolean = false,
    val alert100Triggered: Boolean = false,
    /**
     * W9.4 — true when Android hides the mobile totals on this phone
     * (the null-subscriber query is empty with a SIM active and the
     * real subscriber id is unreadable). [mobileTotalMb],
     * [cycleMobileUsedMb], [dailyBudgetMb] and [cycleUsedPercent] are
     * then 0 and must be shown as unknown, never as real zeros.
     */
    val mobileLimited: Boolean = false,
    /**
     * W9.4 — days elapsed in the current billing cycle, today
     * included; the per-app ranking takes this many trailing days of
     * the W7.3 30-day series for the CYCLE period. Default 19 is the
     * fake's historic approximation (its CYCLE ranking used
     * `takeLast(19)`); the real repository always sets the real value.
     */
    val cycleDaysElapsed: Int = 19,
    /**
     * W9.4 — day of the month today (days elapsed in the calendar
     * month); the per-app ranking takes this many trailing days for
     * the MONTH period. Default 30 is the fake's historic behaviour
     * (its MONTH ranking summed the whole 30-day series); the real
     * repository always sets the real value.
     */
    val monthDaysElapsed: Int = 30
)

enum class ConditionWizardStep(val stepNumber: Int, val title: String) {
    OVERVIEW(1, "Overview"),
    QUESTIONS(2, "Condition"),
    RESULT(3, "Result"),
    SHARE(4, "Share")
}

enum class ScreenCondition(val label: String, val deduction: Int) {
    LIKE_NEW("Like new", 0),
    LIGHT_SCRATCHES("Light scratches", 8),
    CRACKED("Cracked", 28)
}

enum class BodyCondition(val label: String, val deduction: Int) {
    LIKE_NEW("Like new", 0),
    MARKS("Marks", 7),
    DENTS("Dents", 16)
}

enum class BackGlassCondition(val label: String, val deduction: Int) {
    INTACT("Intact", 0),
    MARKS("Light marks", 6),
    CRACKED("Cracked", 18)
}

enum class ResaleCurrency(val code: String, val symbol: String) {
    USD("USD", "$"),
    EUR("EUR", "€"),
    GBP("GBP", "£"),
    BDT("BDT", "৳")
}

enum class ConditionGrade(
    val label: String,
    val summary: String,
    val minScore: Int,
    val multiplierLow: Float,
    val multiplierHigh: Float,
    /** W10.4 single resale multiplier (replaces the low/high range). */
    val resaleMultiplier: Float
) {
    A_PLUS("A+", "Mint condition with strong battery and clean checks", 92, 0.86f, 0.94f, 1.0f),
    A("A", "Clean daily wear with solid hardware health", 80, 0.75f, 0.84f, 0.92f),
    B("B", "Noticeable wear or worn battery affects value", 62, 0.58f, 0.70f, 0.80f),
    C("C", "Significant physical wear, repairs, or test faults", 0, 0.36f, 0.50f, 0.62f)
}

enum class ConditionExportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF", "pdf", "application/pdf"),
    IMAGE("Image", "png", "image/png")
}

data class ConditionQuestionsInput(
    val screen: ScreenCondition = ScreenCondition.LIKE_NEW,
    val body: BodyCondition = BodyCondition.LIKE_NEW,
    val backGlass: BackGlassCondition = BackGlassCondition.INTACT,
    val buttonsAllWorking: Boolean = true,
    val hasBox: Boolean = true,
    val hasCharger: Boolean = true,
    val warrantyMonthsLeft: Int = 6,
    /** Empty = not entered; a purchase date is never invented (W10.4). */
    val purchaseDateIso: String = "",
    val originalPriceInput: String = "",
    val currency: ResaleCurrency = ResaleCurrency.USD
)

data class ResaleEstimateRange(
    val minAmount: Int,
    val maxAmount: Int,
    val currency: ResaleCurrency,
    val ageYearsLabel: String
)

data class ConditionOverviewSummary(
    val marketingName: String,
    val modelCode: String,
    val osVersion: String,
    val storageSummary: String,
    val ramSummary: String,
    val maskedImei: String,
    val rawImeiForOptIn: String,
    val testsPassedCount: Int,
    val testsFailedCount: Int,
    val testsTotalCount: Int,
    val failedTestTitles: List<String>,
    /** Null when health is not estimable yet — never a guessed number. */
    val batteryHealthPercent: Int?,
    val batteryCycles: Int?,
    val specVerdictLabel: String,
    val specDifferencesCount: Int,
    val hasReferenceSpec: Boolean
)

data class ConditionResultSummary(
    val grade: ConditionGrade,
    val score: Int,
    val loweringReasons: List<String>,
    val resaleEstimate: ResaleEstimateRange?
)

data class ConditionReportSnapshot(
    val overview: ConditionOverviewSummary,
    val questions: ConditionQuestionsInput,
    val result: ConditionResultSummary,
    val includeImei: Boolean = false,
    val exportFormat: ConditionExportFormat = ConditionExportFormat.PDF,
    val generatedDateLabel: String = "2026-11-20"
)
