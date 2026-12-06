package com.shabab.rubidium.data.model

/**
 * W10.4 — the used-check grading table. ONE table drives the pure
 * [UsedCheckEngine]: every deal-breaker, deduction and threshold
 * lives here so the UI grader and the model grader can never drift
 * apart again (audit: `UsedVerdict.evaluate` vs
 * `UsedCheckEvaluator.evaluateBuyerVerdict` were the same thresholds
 * with slightly different wording — both are deleted in W10.4).
 *
 * A deal-breaker caps the grade: [UsedCheckGrade.AVOID] means
 * "do not buy as-is"; [UsedCheckGrade.C] means the verdict can be
 * at most C (a warning, not a red flag — an unchecked IMEI or an
 * unmeasurable battery). The engine applies the worst (lowest)
 * cap across all triggered rules.
 */
object UsedCheckConfig {

    /** Grade thresholds on the 0–100 score, after caps. */
    const val GRADE_A_MIN = 90
    const val GRADE_B_MIN = 75
    const val GRADE_C_MIN = 55

    /** Points deducted for one failed required check (not a body item). */
    const val DEDUCT_FAILED_REQUIRED = 15

    /** Points deducted for one skipped required check. */
    const val DEDUCT_SKIPPED_REQUIRED = 5

    /** Battery Fair (80–84%) deduction. */
    const val DEDUCT_BATTERY_FAIR = 8

    /** Battery Replace soon (<80%) deduction. */
    const val DEDUCT_BATTERY_REPLACE = 20

    /** Bent frame (`buy_body_frame` FAIL). */
    const val DEDUCT_BENT_FRAME = 15

    /** Cracked back glass / lenses (`buy_body_back` FAIL). */
    const val DEDUCT_CRACKED_BACK = 25

    /** Repair signs (`buy_body_screws` / `buy_body_repair_signs` FAIL, each). */
    const val DEDUCT_REPAIR_SIGNS = 10

    /** Any spec mismatch (a RAM / storage / chipset row Different), once. */
    const val DEDUCT_SPEC_MISMATCH = 25

    /** Battery health below which the phone is a deal-breaker. */
    const val BATTERY_DEAL_BREAKER_BELOW = 75

    /** Battery health at/above which the tier is Good. */
    const val BATTERY_GOOD_AT = 85

    /** Battery health at/above which the tier is Fair (below Good). */
    const val BATTERY_FAIR_AT = 80

    /**
     * One deal-breaker rule: when [triggeredBy] holds for the engine
     * input, its [message] joins the deal-breakers list and the grade
     * is capped at [cap].
     */
    data class DealBreakerRule(
        val id: String,
        val cap: UsedCheckGrade,
        val triggeredBy: (UsedCheckEngineInput) -> Boolean,
        val message: (UsedCheckEngineInput) -> String
    )

    /** The full deal-breaker table, in display order. */
    val DEAL_BREAKERS: List<DealBreakerRule> = listOf(
        DealBreakerRule(
            id = "imei_mismatch",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { input ->
                input.imeiCompareState == ImeiCompareState.MISMATCH ||
                    input.statuses["buy_imei_match"] == UsedCheckStatus.FAIL
            },
            message = { "IMEI mismatch between device and box/SIM tray" }
        ),
        DealBreakerRule(
            id = "imei_official_blocked",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.imeiOfficialBlocked },
            message = { "Official checker reports this IMEI as blocked" }
        ),
        DealBreakerRule(
            id = "imei_official_not_registered",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.imeiOfficialNotRegistered },
            message = { "Official checker reports this IMEI as not registered" }
        ),
        DealBreakerRule(
            id = "imei_blacklisted",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.imeiBlacklisted },
            message = { "IMEI is reported blacklisted" }
        ),
        DealBreakerRule(
            id = "battery_low",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { input ->
                val health = input.batteryHealthPercent
                health != null && health < BATTERY_DEAL_BREAKER_BELOW
            },
            message = { input ->
                "Battery health is ${input.batteryHealthPercent}% (under 75% threshold)"
            }
        ),
        DealBreakerRule(
            id = "swollen_battery",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["buy_body_swollen_battery"] == UsedCheckStatus.FAIL },
            message = { "Possible swollen battery detected" }
        ),
        DealBreakerRule(
            id = "biometrics_fail",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { input ->
                input.statuses["fingerprint"] == UsedCheckStatus.FAIL ||
                    input.statuses["face_unlock"] == UsedCheckStatus.FAIL
            },
            message = { "Failed biometrics check" }
        ),
        DealBreakerRule(
            id = "touch_fail",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { input ->
                input.statuses["touch_drawing"] == UsedCheckStatus.FAIL ||
                    input.statuses["multi_touch"] == UsedCheckStatus.FAIL
            },
            message = { "Failed touch screen responsiveness check" }
        ),
        DealBreakerRule(
            id = "burn_in",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["burn_in_check"] == UsedCheckStatus.FAIL },
            message = { "Severe screen burn-in or image retention" }
        ),
        DealBreakerRule(
            id = "fmd_lock",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["buy_google_fmd_off"] == UsedCheckStatus.FAIL },
            message = { "Seller account or Find My Device lock still active" }
        ),
        DealBreakerRule(
            id = "financing",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["buy_no_unpaid_financing"] == UsedCheckStatus.FAIL },
            message = { "Possible unpaid financing or carrier block" }
        ),
        DealBreakerRule(
            id = "sim_lock",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["buy_carrier_sim_lock"] == UsedCheckStatus.FAIL },
            message = { "Carrier SIM lock rejected your SIM" }
        ),
        DealBreakerRule(
            id = "wifi_fail",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["wifi_module"] == UsedCheckStatus.FAIL },
            message = { "Wi-Fi module failed" }
        ),
        DealBreakerRule(
            id = "call_fail",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["call_function"] == UsedCheckStatus.FAIL },
            message = { "Call test failed — cellular voice not working" }
        ),
        DealBreakerRule(
            id = "water_damage",
            cap = UsedCheckGrade.AVOID,
            triggeredBy = { it.statuses["buy_body_ports"] == UsedCheckStatus.FAIL },
            message = { "Water-damage signs (port corrosion / liquid indicator)" }
        ),
        // Warnings that cap the grade at C instead of forcing Avoid.
        DealBreakerRule(
            id = "imei_unchecked",
            cap = UsedCheckGrade.C,
            triggeredBy = { input ->
                !input.imeiChecked ||
                    input.statuses["buy_imei_match"] == UsedCheckStatus.SKIPPED
            },
            message = { "IMEI not checked or skipped — verify before paying" }
        ),
        DealBreakerRule(
            id = "battery_unknown",
            cap = UsedCheckGrade.C,
            triggeredBy = { it.batteryHealthPercent == null },
            message = { "Battery health not estimable — needs a charge test" }
        )
    )

    /**
     * Body items with their own deduction instead of the generic
     * failed-required −15. `buy_body_ports` and
     * `buy_body_swollen_battery` are deal-breakers, so they have no
     * deduction (the grade is Avoid regardless).
     */
    val BODY_DEDUCTIONS: Map<String, Int> = mapOf(
        "buy_body_frame" to DEDUCT_BENT_FRAME,
        "buy_body_back" to DEDUCT_CRACKED_BACK,
        "buy_body_screws" to DEDUCT_REPAIR_SIGNS,
        "buy_body_repair_signs" to DEDUCT_REPAIR_SIGNS
    )

    /**
     * Items excluded from the generic failed-required deduction:
     * `buy_spec_authenticity` is covered by the single spec-mismatch
     * deduction ([DEDUCT_SPEC_MISMATCH]) when the spec check has
     * differences, so counting it again would double-charge the same
     * fault.
     */
    val NO_GENERIC_FAIL_DEDUCTION: Set<String> = setOf("buy_spec_authenticity")
}
