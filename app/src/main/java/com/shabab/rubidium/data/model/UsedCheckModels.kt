package com.shabab.rubidium.data.model

import kotlinx.serialization.Serializable

enum class UsedCheckMode(
    val label: String,
    val subtitle: String,
    val durationEstimate: String
) {
    BUYING(
        label = "Buying",
        subtitle = "Verify IMEI, locks, hardware, sensors & specs before paying",
        durationEstimate = "9 steps · about 10 min"
    ),
    SELLING(
        label = "Selling",
        subtitle = "Back up, sign out, prove condition & reset safely",
        durationEstimate = "7 steps · about 6 min"
    )
}

@Serializable
enum class UsedCheckStatus(val label: String) {
    UNTESTED("Not checked"),
    PASS("Pass"),
    FAIL("Fail"),
    SKIPPED("Skipped")
}

enum class StepLedStatus(val label: String) {
    PENDING("Pending"),
    IN_PROGRESS("In progress"),
    PASS("Ready"),
    WARN("Skipped items"),
    FAIL("Issues")
}

enum class UsedCheckGrade(val label: String, val headline: String) {
    A("A", "Clean check — ready to buy"),
    B("B", "Mostly solid — minor points to negotiate"),
    C("C", "Noticeable wear or gaps — inspect & discount"),
    AVOID("Avoid", "Deal-breakers found — do not buy as-is")
}

enum class BatteryVerdictTier(val pillLabel: String, val guidance: String) {
    GOOD("Good", "85%+ capacity — healthy daily endurance"),
    FAIR("Fair", "80–84% — ask for a discount equal to a replacement"),
    REPLACE_SOON("Replace soon", "Under 80% — budget for an immediate battery swap"),
    /**
     * W10.4 — health is not estimable yet (fewer than 2 valid charge
     * sessions, or no sysfs gauge read). A phone with no battery data
     * must NOT grade as GOOD: the old code defaulted to 96% / 214
     * cycles whenever telemetry was missing. Null health caps the
     * buyer grade at C (see [UsedCheckConfig]).
     */
    NEEDS_TEST("Needs a charge test", "No health estimate yet — run the Charger tester to measure it")
}

enum class UsedCheckStepKind {
    IMEI_LOCKS,
    BODY_WATER,
    SCREEN_TESTS,
    BATTERY,
    CAMERAS_FLASH,
    AUDIO_BUTTONS,
    BIOMETRICS_SENSORS,
    CONNECTIVITY_SIM,
    SPEC_CHECK,
    SELL_BACKUP,
    SELL_ACCOUNTS,
    SELL_QUICK_CHECK,
    SELL_BATTERY,
    SELL_CONDITION,
    SELL_RESET,
    SELL_EXPORT
}

data class UsedCheckItemDef(
    val id: String,
    val title: String,
    val tip: String,
    val linkedTestId: String? = null,
    val isEarpieceHint: Boolean = false,
    val isWhiteWallHint: Boolean = false
)

data class UsedCheckStepDef(
    val id: String,
    val stepNumber: Int,
    val title: String,
    val summary: String,
    val kind: UsedCheckStepKind,
    val items: List<UsedCheckItemDef>
) {
    val autoTestIds: List<String>
        get() = items.mapNotNull { it.linkedTestId }.distinct()
}

@Serializable
data class UsedCheckPersistedState(
    val mode: UsedCheckMode = UsedCheckMode.BUYING,
    val hasStarted: Boolean = false,
    val completedVerdict: Boolean = false,
    val currentStepIndex: Int = 0,
    val buyingStatuses: Map<String, UsedCheckStatus> = emptyMap(),
    val sellingStatuses: Map<String, UsedCheckStatus> = emptyMap(),
    val checkNotes: Map<String, String> = emptyMap(),
    val boxImeiInput: String = "",
    val imeiOnlineChecked: Boolean = false,
    val imeiCheckerUrls: List<String> = DEFAULT_IMEI_CHECKERS,
    val attachedPhotoUris: List<String> = emptyList(),
    val inspectorNotes: String = "",
    val includeImeiInReport: Boolean = false,
    val exportFormat: ConditionExportFormat = ConditionExportFormat.PDF,
    val lastSavedReportPath: String? = null,
    val updatedAtMillis: Long = 0L
) {
    fun statusesFor(mode: UsedCheckMode): Map<String, UsedCheckStatus> =
        if (mode == UsedCheckMode.BUYING) buyingStatuses else sellingStatuses

    companion object {
        val DEFAULT_IMEI_CHECKERS = listOf(
            "https://www.imei.info/",
            "https://swappa.com/imei"
        )
    }
}

data class UsedCheckResumeSummary(
    val mode: UsedCheckMode,
    val completedSteps: Int,
    val totalSteps: Int,
    val passedChecks: Int,
    val totalChecks: Int,
    val atVerdict: Boolean
) {
    val bannerTitle: String
        get() = if (atVerdict) {
            "View ${mode.label.lowercase()} verdict"
        } else {
            "Resume used check · ${(completedSteps + 1).coerceAtMost(totalSteps)} of $totalSteps"
        }
}

/**
 * W10.4 — health / cycles are nullable: null means "not estimable
 * yet", never a guessed number. See [UsedCheckEngine].
 */
data class UsedCheckBatteryVerdict(
    val healthPercent: Int?,
    val cycles: Int?,
    val tier: BatteryVerdictTier,
    val ageReplacementNote: String
)

data class UsedCheckVerdictReport(
    val grade: UsedCheckGrade,
    val batteryVerdict: UsedCheckBatteryVerdict,
    val dealBreakers: List<String>,
    val negotiationPoints: List<String>,
    val passCount: Int,
    val failCount: Int,
    val skipCount: Int,
    val untestedCount: Int,
    val specDifferences: Int,
    val specVerdictLabel: String,
    val imeiMatched: Boolean,
    val imeiChecked: Boolean
)

data class BuyerReportDocument(
    val generatedDateLabel: String,
    val marketingName: String,
    val modelCode: String,
    val osVersion: String,
    val memorySummary: String,
    val storageSummary: String,
    val maskedImei: String,
    val rawImeiForOptIn: String,
    val includeImei: Boolean,
    val format: ConditionExportFormat,
    val verdict: UsedCheckVerdictReport,
    val stepSummaries: List<BuyerReportStepLine>,
    val notes: String,
    val attachedPhotoUris: List<String>,
    /** W10.4 — per-item checklist lines (PASS/FAIL/SKIP words) for the PDF table. */
    val checklistLines: List<BuyerReportStepLine> = emptyList(),
    /** W10.4 — spec check rows for the PDF spec table. */
    val specRows: List<SpecCheckRow> = emptyList()
)

@Serializable
data class BuyerReportStepLine(
    val stepTitle: String,
    val statusLabel: String,
    val detail: String
)

/**
 * W10.4 — the completed used-check report snapshot, persisted in
 * DataStore (`used_check_report_json`) when the wizard reaches the
 * verdict, so the Buyer's report is reproducible from the snapshot
 * even after the live verdict inputs change. Health / cycles are
 * nullable (unknown = not estimable, never a guessed number).
 */
@Serializable
data class UsedCheckReportSnapshot(
    val grade: String,
    val gradeHeadline: String,
    val dealBreakers: List<String> = emptyList(),
    val negotiationPoints: List<String> = emptyList(),
    val passCount: Int = 0,
    val failCount: Int = 0,
    val skipCount: Int = 0,
    val untestedCount: Int = 0,
    val batteryHealthPercent: Int? = null,
    val batteryCycles: Int? = null,
    val batteryTierLabel: String = "",
    val specVerdictLabel: String = "",
    val specDifferences: Int = 0,
    val imeiMatched: Boolean = false,
    val imeiChecked: Boolean = false,
    val maskedImei: String = "",
    val marketingName: String = "",
    val modelCode: String = "",
    val notes: String = "",
    val generatedDateLabel: String = "",
    val stepLines: List<BuyerReportStepLine> = emptyList()
)

object UsedCheckCatalog {
    val buyingSteps: List<UsedCheckStepDef> = listOf(
        UsedCheckStepDef(
            id = "imei_locks",
            stepNumber = 1,
            title = "IMEI & Locks",
            summary = "Compare box/SIM tray IMEI, run blacklist lookup & confirm no locks",
            kind = UsedCheckStepKind.IMEI_LOCKS,
            items = listOf(
                UsedCheckItemDef(
                    id = "buy_imei_match",
                    title = "IMEI matches box or SIM tray",
                    tip = "Dial *#06# or inspect the SIM tray/box label and verify all 15 digits match."
                ),
                UsedCheckItemDef(
                    id = "buy_google_fmd_off",
                    title = "Seller signed out of Google & Find My Device is off",
                    tip = "Confirm no Google account remains in Settings > Passwords & accounts (FRP lock)."
                ),
                UsedCheckItemDef(
                    id = "buy_no_unpaid_financing",
                    title = "Not under unpaid financing or contract",
                    tip = "Check carrier balance status or online blacklist database before paying."
                ),
                UsedCheckItemDef(
                    id = "buy_carrier_sim_lock",
                    title = "Carrier lock: tried my own SIM",
                    tip = "Insert your own active SIM and confirm signal bars and data connect cleanly."
                )
            )
        ),
        UsedCheckStepDef(
            id = "body_water",
            stepNumber = 2,
            title = "Body & Water",
            summary = "Physical frame, glass, ports, repair signs & swollen battery table test",
            kind = UsedCheckStepKind.BODY_WATER,
            items = listOf(
                UsedCheckItemDef(
                    id = "buy_body_frame",
                    title = "Frame bends or gaps",
                    tip = "Sight along all four rails for bends, dents, or screen-to-frame separation."
                ),
                UsedCheckItemDef(
                    id = "buy_body_back",
                    title = "Back glass & lenses",
                    tip = "Inspect corners and camera rings for hairline cracks or dust under the glass."
                ),
                UsedCheckItemDef(
                    id = "buy_body_screws",
                    title = "Screws & seals",
                    tip = "Check visible screws and frame joints for stripped heads or pry marks."
                ),
                UsedCheckItemDef(
                    id = "buy_body_ports",
                    title = "Port corrosion & liquid indicators",
                    tip = "Shine a light in the USB-C port and SIM slot for oxidation or a pink LDI sticker."
                ),
                UsedCheckItemDef(
                    id = "buy_body_repair_signs",
                    title = "Signs of prior repair",
                    tip = "Look for lifted adhesive edges, loose buttons, or mismatched panel gaps."
                ),
                UsedCheckItemDef(
                    id = "buy_body_swollen_battery",
                    title = "Swollen battery check",
                    tip = "Place the phone flat on a table: does it spin, or is there any gap between screen and frame?"
                )
            )
        ),
        UsedCheckStepDef(
            id = "screen",
            stepNumber = 3,
            title = "Screen",
            summary = "Dead pixels, burn-in retention, touch drawing & multi-touch",
            kind = UsedCheckStepKind.SCREEN_TESTS,
            items = listOf(
                UsedCheckItemDef(
                    id = "lcd_color_dead_pixel",
                    title = "LCD color & dead pixel",
                    tip = "Cycle solid RGB/black/white frames to catch stuck or dead pixels.",
                    linkedTestId = "lcd_color_dead_pixel"
                ),
                UsedCheckItemDef(
                    id = "burn_in_check",
                    title = "Burn-in / image retention",
                    tip = "Look at uniform 50% gray after full white for nav-bar or keyboard ghosting.",
                    linkedTestId = "burn_in_check"
                ),
                UsedCheckItemDef(
                    id = "touch_drawing",
                    title = "Touch drawing",
                    tip = "Trace all four edges and diagonal lines without dead zones.",
                    linkedTestId = "touch_drawing"
                ),
                UsedCheckItemDef(
                    id = "multi_touch",
                    title = "Multi-touch",
                    tip = "Place multiple fingers simultaneously to verify multitouch tracking.",
                    linkedTestId = "multi_touch"
                )
            )
        ),
        UsedCheckStepDef(
            id = "battery",
            stepNumber = 4,
            title = "Battery",
            summary = "Health estimate, cycles, discount verdict & charger test",
            kind = UsedCheckStepKind.BATTERY,
            items = listOf(
                UsedCheckItemDef(
                    id = "buy_battery_health",
                    title = "Battery health & cycle count reviewed",
                    tip = "Under 85% merits a replacement discount; under 75% is a deal-breaker."
                ),
                UsedCheckItemDef(
                    id = "charger",
                    title = "Charge test",
                    tip = "Plug in your charger and verify AC/USB-PD handshake and positive mA current.",
                    linkedTestId = "charger"
                )
            )
        ),
        UsedCheckStepDef(
            id = "cameras_flash",
            stepNumber = 5,
            title = "Cameras & Flash",
            summary = "Every camera lens, rear flash & white wall spot inspection",
            kind = UsedCheckStepKind.CAMERAS_FLASH,
            items = listOf(
                UsedCheckItemDef(
                    id = "camera_preview",
                    title = "Camera preview per lens",
                    tip = "Switch between rear wide, ultrawide/tele, and front lenses and tap to focus.",
                    linkedTestId = "camera_preview"
                ),
                UsedCheckItemDef(
                    id = "flashlight",
                    title = "Flash / torch test",
                    tip = "Toggle the rear LED flash on and confirm steady illumination.",
                    linkedTestId = "flashlight"
                ),
                UsedCheckItemDef(
                    id = "buy_white_wall_spots",
                    title = "White wall spot test",
                    tip = "Aim the camera at a plain white wall and confirm zero dark dust spots or lens haze.",
                    linkedTestId = "camera_preview",
                    isWhiteWallHint = true
                )
            )
        ),
        UsedCheckStepDef(
            id = "audio_buttons",
            stepNumber = 6,
            title = "Audio & Buttons",
            summary = "Speaker, earpiece, mic, haptics, volume/power keys & jack",
            kind = UsedCheckStepKind.AUDIO_BUTTONS,
            items = listOf(
                UsedCheckItemDef(
                    id = "speaker",
                    title = "Speaker",
                    tip = "Listen for crackling or rattle at 20–60% volume.",
                    linkedTestId = "speaker"
                ),
                UsedCheckItemDef(
                    id = "buy_earpiece",
                    title = "Earpiece",
                    tip = "Switch audio output to Earpiece inside the speaker tester and hold to your ear.",
                    linkedTestId = "speaker",
                    isEarpieceHint = true
                ),
                UsedCheckItemDef(
                    id = "microphone",
                    title = "Microphone",
                    tip = "Speak and play back recording to ensure clear voice capture.",
                    linkedTestId = "microphone"
                ),
                UsedCheckItemDef(
                    id = "vibration",
                    title = "Vibration",
                    tip = "Trigger tick, buzz, and pulse patterns to rule out a loose motor.",
                    linkedTestId = "vibration"
                ),
                UsedCheckItemDef(
                    id = "buttons",
                    title = "Volume & media buttons",
                    tip = "Press Volume Up and Volume Down cleanly for crisp click response.",
                    linkedTestId = "buttons"
                ),
                UsedCheckItemDef(
                    id = "buy_power_button",
                    title = "Power button",
                    tip = "Press Power to turn the screen off and press again to wake.",
                    linkedTestId = "buttons"
                ),
                UsedCheckItemDef(
                    id = "headset_jack",
                    title = "Headphone jack (if present)",
                    tip = "Plug in headphones or tap 'No 3.5 mm jack' if this phone has USB-C audio only.",
                    linkedTestId = "headset_jack"
                )
            )
        ),
        UsedCheckStepDef(
            id = "biometrics_sensors",
            stepNumber = 7,
            title = "Biometrics & Sensors",
            summary = "Fingerprint/face unlock, proximity, light, gyro, accelerometer & compass",
            kind = UsedCheckStepKind.BIOMETRICS_SENSORS,
            items = listOf(
                UsedCheckItemDef(
                    id = "fingerprint",
                    title = "Fingerprint unlock",
                    tip = "Authenticate via BiometricPrompt or note Not supported if absent.",
                    linkedTestId = "fingerprint"
                ),
                UsedCheckItemDef(
                    id = "face_unlock",
                    title = "Face unlock",
                    tip = "Verify face biometric hardware flag & prompt if enrolled.",
                    linkedTestId = "face_unlock"
                ),
                UsedCheckItemDef(
                    id = "proximity",
                    title = "Proximity sensor",
                    tip = "Cover top bezel to confirm Near/Far transition for phone calls.",
                    linkedTestId = "proximity"
                ),
                UsedCheckItemDef(
                    id = "light",
                    title = "Light sensor",
                    tip = "Cover and illuminate top bezel to verify auto-brightness response.",
                    linkedTestId = "light"
                ),
                UsedCheckItemDef(
                    id = "gyroscope",
                    title = "Gyroscope",
                    tip = "Rotate smoothly across pitch, roll, and yaw axes.",
                    linkedTestId = "gyroscope"
                ),
                UsedCheckItemDef(
                    id = "accelerometer",
                    title = "Accelerometer",
                    tip = "Check flat +9.8 Z, face down -9.8 Z, and side tilt.",
                    linkedTestId = "accelerometer"
                ),
                UsedCheckItemDef(
                    id = "magnetometer",
                    title = "Compass (magnetometer)",
                    tip = "Draw a figure 8 to verify heading response and field strength.",
                    linkedTestId = "magnetometer"
                )
            )
        ),
        UsedCheckStepDef(
            id = "connectivity_sim",
            stepNumber = 8,
            title = "Connectivity & SIM",
            summary = "Wi-Fi, Bluetooth, GPS, NFC & guided call test with your SIM",
            kind = UsedCheckStepKind.CONNECTIVITY_SIM,
            items = listOf(
                UsedCheckItemDef(
                    id = "wifi_module",
                    title = "Wi-Fi",
                    tip = "Check adapter state, nearby access points, and HTTP latency.",
                    linkedTestId = "wifi_module"
                ),
                UsedCheckItemDef(
                    id = "bluetooth_module",
                    title = "Bluetooth",
                    tip = "Scan nearby Bluetooth accessories cleanly.",
                    linkedTestId = "bluetooth_module"
                ),
                UsedCheckItemDef(
                    id = "gps",
                    title = "GPS",
                    tip = "Confirm GNSS satellite visibility and position fix outdoors or near window.",
                    linkedTestId = "gps"
                ),
                UsedCheckItemDef(
                    id = "nfc",
                    title = "NFC",
                    tip = "Verify NFC controller readiness or tap a contactless card/tag.",
                    linkedTestId = "nfc"
                ),
                UsedCheckItemDef(
                    id = "call_function",
                    title = "Guided call test with your own SIM",
                    tip = "Place a non-emergency test call via the dialer and confirm two-way audio.",
                    linkedTestId = "call_function"
                )
            )
        ),
        UsedCheckStepDef(
            id = "spec_check",
            stepNumber = 9,
            title = "Spec Check",
            summary = "Confirm RAM, storage, SoC, display & battery match official specs",
            kind = UsedCheckStepKind.SPEC_CHECK,
            items = listOf(
                UsedCheckItemDef(
                    id = "buy_spec_authenticity",
                    title = "Official specs match detected hardware",
                    tip = "Compare detected values against official reference specs to rule out counterfeits or swapped parts."
                )
            )
        )
    )

    val sellingSteps: List<UsedCheckStepDef> = listOf(
        UsedCheckStepDef(
            id = "sell_backup",
            stepNumber = 1,
            title = "Backup reminder",
            summary = "Make sure photos, chats, and 2FA tokens are safely backed up",
            kind = UsedCheckStepKind.SELL_BACKUP,
            items = listOf(
                UsedCheckItemDef(
                    id = "sell_backup_photos_files",
                    title = "Photos, downloads & local documents backed up",
                    tip = "Verify cloud sync or copy DCIM and Documents folders to an external drive."
                ),
                UsedCheckItemDef(
                    id = "sell_backup_2fa",
                    title = "Authenticator codes & banking apps transferred",
                    tip = "Export TOTP secrets and check passkeys before wiping this phone."
                )
            )
        ),
        UsedCheckStepDef(
            id = "sell_accounts",
            stepNumber = 2,
            title = "Accounts & SIM/SD",
            summary = "Sign out of Google & Find My Device; eject SIM & memory cards",
            kind = UsedCheckStepKind.SELL_ACCOUNTS,
            items = listOf(
                UsedCheckItemDef(
                    id = "sell_signout_google",
                    title = "Signed out of Google & Find My Device disabled",
                    tip = "Prevent Factory Reset Protection (FRP) lock for the next owner."
                ),
                UsedCheckItemDef(
                    id = "sell_remove_sim_sd",
                    title = "Removed SIM card & microSD card",
                    tip = "Eject the tray and double check no physical card stays in the slot."
                )
            )
        ),
        UsedCheckStepDef(
            id = "sell_quick_check",
            stepNumber = 3,
            title = "Quick check",
            summary = "Run the 13-test quick hardware checkup as buyer proof",
            kind = UsedCheckStepKind.SELL_QUICK_CHECK,
            items = HardwareTestCatalog.QUICK_CHECK_TEST_IDS.mapNotNull { id ->
                HardwareTestCatalog.findById(id)?.let { def ->
                    UsedCheckItemDef(
                        id = def.id,
                        title = def.title,
                        tip = def.shortDescription,
                        linkedTestId = def.id
                    )
                }
            }
        ),
        UsedCheckStepDef(
            id = "sell_battery",
            stepNumber = 4,
            title = "Battery verdict",
            summary = "Document current battery health estimate & cycle count honestly",
            kind = UsedCheckStepKind.SELL_BATTERY,
            items = listOf(
                UsedCheckItemDef(
                    id = "sell_battery_documented",
                    title = "Battery health estimate & cycles recorded",
                    tip = "Share battery tier transparently in your listing."
                )
            )
        ),
        UsedCheckStepDef(
            id = "sell_condition",
            stepNumber = 5,
            title = "Condition grade",
            summary = "Complete physical grading & optional resale range in Condition Report",
            kind = UsedCheckStepKind.SELL_CONDITION,
            items = listOf(
                UsedCheckItemDef(
                    id = "sell_condition_graded",
                    title = "Condition questions & grade finalized",
                    tip = "Open Condition Report to verify deductions and resale estimate."
                )
            )
        ),
        UsedCheckStepDef(
            id = "sell_reset",
            stepNumber = 6,
            title = "Factory reset guidance",
            summary = "Erase all data cleanly once payment and report export are complete",
            kind = UsedCheckStepKind.SELL_RESET,
            items = listOf(
                UsedCheckItemDef(
                    id = "sell_reset_ready",
                    title = "Ready to erase all data after export",
                    tip = "Open Settings > System > Reset options only after sharing your report."
                )
            )
        ),
        UsedCheckStepDef(
            id = "sell_export",
            stepNumber = 7,
            title = "Export Condition report",
            summary = "Save or share PDF/Image proof of device health before handoff",
            kind = UsedCheckStepKind.SELL_EXPORT,
            items = listOf(
                UsedCheckItemDef(
                    id = "sell_report_exported",
                    title = "Condition report saved or shared",
                    tip = "IMEI stays excluded unless you opt in explicitly."
                )
            )
        )
    )

    fun stepsFor(mode: UsedCheckMode): List<UsedCheckStepDef> =
        if (mode == UsedCheckMode.BUYING) buyingSteps else sellingSteps
}

object UsedCheckEvaluator {
    // W10.4 — evaluateBatteryVerdict / evaluateBuyerVerdict are
    // deleted: the grading engine is now the single pure
    // UsedCheckEngine (data/model/UsedCheckEngine.kt), driven by the
    // UsedCheckConfig table. The helpers below stay — stepLed feeds
    // the step LEDs, compareImeis feeds the IMEI compare, and
    // extractDigits is shared by both.
    fun stepLed(step: UsedCheckStepDef, statuses: Map<String, UsedCheckStatus>): StepLedStatus {
        val list = step.items.map { statuses[it.id] ?: UsedCheckStatus.UNTESTED }
        if (list.any { it == UsedCheckStatus.FAIL }) return StepLedStatus.FAIL
        if (list.all { it == UsedCheckStatus.UNTESTED }) return StepLedStatus.PENDING
        if (list.any { it == UsedCheckStatus.UNTESTED }) return StepLedStatus.IN_PROGRESS
        if (list.any { it == UsedCheckStatus.SKIPPED }) return StepLedStatus.WARN
        return StepLedStatus.PASS
    }

    fun extractDigits(raw: String): String = raw.filter { it.isDigit() }

    fun compareImeis(savedImei1: String, savedImei2: String, boxInput: String): ImeiCompareState {
        val boxDigits = extractDigits(boxInput)
        val s1 = extractDigits(savedImei1)
        val s2 = extractDigits(savedImei2)
        if (s1.isEmpty() && s2.isEmpty()) return ImeiCompareState.NO_PHONE_IMEI
        if (boxDigits.length < 15) return ImeiCompareState.PENDING_BOX_INPUT
        return if (boxDigits == s1 || (s2.isNotEmpty() && boxDigits == s2)) {
            ImeiCompareState.MATCH
        } else {
            ImeiCompareState.MISMATCH
        }
    }

}

enum class ImeiCompareState(val label: String) {
    NO_PHONE_IMEI("Add phone IMEI first"),
    PENDING_BOX_INPUT("Enter 15-digit box/SIM tray IMEI"),
    MATCH("Match"),
    MISMATCH("Mismatch")
}
