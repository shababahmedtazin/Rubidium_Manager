package com.shabab.rubidium.data.model

/**
 * W10.4 — the ONE pure used-check grading engine. It replaces both
 * duplicated graders (`UsedCheckEvaluator.evaluateBuyerVerdict` in the
 * model layer and `UsedVerdict.evaluate` in the UI layer, both
 * deleted in this slice): the ViewModel and the Verdict screen both
 * read the report this engine builds, so the grade on screen and the
 * grade in the PDF can never disagree again.
 *
 * Pure Kotlin: no Android calls, no clock, no I/O — every input is
 * passed in, so the whole table is unit-testable on the JVM.
 *
 * Scoring (W10.4): start at 100; failed required check −15, skipped
 * required check −5, battery Fair −8, battery Replace −20, bent
 * frame −15, cracked back glass −25, repair signs −10 each, any spec
 * mismatch −25 once. UNTESTED items deduct nothing — the verdict
 * screen shows their count, and the IMEI-unchecked / battery-unknown
 * caps below are what stop an unchecked phone grading A. Grade
 * thresholds: A ≥ 90, B ≥ 75, C ≥ 55, else Avoid; any triggered
 * deal-breaker caps the grade ([UsedCheckConfig.DEAL_BREAKERS]).
 *
 * Battery health is nullable throughout: null means "not estimable
 * yet" (fewer than 2 valid charge sessions, or no sysfs gauge read).
 * A phone with no battery data must NOT grade as GOOD — the old code
 * defaulted to 96% / 214 cycles (GOOD) whenever telemetry was
 * missing. With null health the tier is NEEDS_TEST, the verdict is
 * "Needs a charge test", and the grade caps at C.
 */
data class UsedCheckEngineInput(
    val statuses: Map<String, UsedCheckStatus>,
    val boxImeiInput: String = "",
    val savedImei1: String = "",
    val savedImei2: String = "",
    val batteryHealthPercent: Int? = null,
    val batteryCycles: Int? = null,
    /** Build-date age heuristic, in years; null when Build.TIME is unknown. */
    val phoneAgeYearsEstimate: Float? = null,
    /** W10.3 official-checker chip for the saved IMEI: BLOCKED. */
    val imeiOfficialBlocked: Boolean = false,
    /** W10.3 official-checker chip for the saved IMEI: NOT_REGISTERED. */
    val imeiOfficialNotRegistered: Boolean = false,
    /** W10.3 paid blacklist check: BLACKLISTED. */
    val imeiBlacklisted: Boolean = false,
    val specMatched: Boolean = false,
    val specDifferences: Int = 0
) {
    val imeiCompareState: ImeiCompareState
        get() = UsedCheckEvaluator.compareImeis(savedImei1, savedImei2, boxImeiInput)

    val imeiMatched: Boolean
        get() = imeiCompareState == ImeiCompareState.MATCH ||
            (imeiCompareState != ImeiCompareState.MISMATCH &&
                statuses["buy_imei_match"] == UsedCheckStatus.PASS)

    val imeiChecked: Boolean
        get() = (statuses["buy_imei_match"] ?: UsedCheckStatus.UNTESTED) !=
            UsedCheckStatus.UNTESTED ||
            imeiCompareState == ImeiCompareState.MATCH ||
            imeiCompareState == ImeiCompareState.MISMATCH
}

object UsedCheckEngine {

    /**
     * Battery step verdict. Tiers: ≥85 Good, 80–84 Fair, <80 Replace
     * soon; null health → NEEDS_TEST ("Needs a charge test").
     *
     * The replaced-battery note appears ONLY when the evidence
     * supports it: cycles > 300 with health ≥ 98, or cycles unknown
     * and the phone is > 2 years old (build-date heuristic, labelled
     * Estimated by the caller). The old evaluator attached the note
     * unconditionally — including to a 74% battery, where it is
     * nonsense.
     */
    fun evaluateBatteryVerdict(
        healthPercent: Int?,
        cycles: Int?,
        phoneAgeYearsEstimate: Float? = null
    ): UsedCheckBatteryVerdict {
        val tier = when {
            healthPercent == null -> BatteryVerdictTier.NEEDS_TEST
            healthPercent >= UsedCheckConfig.BATTERY_GOOD_AT -> BatteryVerdictTier.GOOD
            healthPercent >= UsedCheckConfig.BATTERY_FAIR_AT -> BatteryVerdictTier.FAIR
            else -> BatteryVerdictTier.REPLACE_SOON
        }
        val showReplacedNote = healthPercent != null && healthPercent >= 98 &&
            ((cycles != null && cycles > 300) ||
                (cycles == null && (phoneAgeYearsEstimate ?: 0f) > 2f))
        return UsedCheckBatteryVerdict(
            healthPercent = healthPercent,
            cycles = cycles,
            tier = tier,
            ageReplacementNote = if (showReplacedNote) {
                "Note: 100% health on an old phone may mean a replaced battery — verify repair signs."
            } else {
                ""
            }
        )
    }

    /** Full buyer verdict for the given input. */
    fun evaluate(input: UsedCheckEngineInput): UsedCheckVerdictReport {
        val statuses = input.statuses
        val allItems = UsedCheckCatalog.buyingSteps.flatMap { it.items }
        var passCount = 0
        var failCount = 0
        var skipCount = 0
        var untestedCount = 0
        allItems.forEach { item ->
            when (statuses[item.id] ?: UsedCheckStatus.UNTESTED) {
                UsedCheckStatus.PASS -> passCount++
                UsedCheckStatus.FAIL -> failCount++
                UsedCheckStatus.SKIPPED -> skipCount++
                UsedCheckStatus.UNTESTED -> untestedCount++
            }
        }

        val batteryVerdict = evaluateBatteryVerdict(
            healthPercent = input.batteryHealthPercent,
            cycles = input.batteryCycles,
            phoneAgeYearsEstimate = input.phoneAgeYearsEstimate
        )

        val triggered = UsedCheckConfig.DEAL_BREAKERS.filter { it.triggeredBy(input) }
        val dealBreakers = triggered.map { it.message(input) }

        var score = 100
        allItems.forEach { item ->
            val status = statuses[item.id] ?: UsedCheckStatus.UNTESTED
            when (status) {
                UsedCheckStatus.FAIL -> {
                    val bodyDeduction = UsedCheckConfig.BODY_DEDUCTIONS[item.id]
                    score -= when {
                        bodyDeduction != null -> bodyDeduction
                        item.id in UsedCheckConfig.NO_GENERIC_FAIL_DEDUCTION -> 0
                        else -> UsedCheckConfig.DEDUCT_FAILED_REQUIRED
                    }
                }
                UsedCheckStatus.SKIPPED -> score -= UsedCheckConfig.DEDUCT_SKIPPED_REQUIRED
                else -> Unit
            }
        }
        when (batteryVerdict.tier) {
            BatteryVerdictTier.FAIR -> score -= UsedCheckConfig.DEDUCT_BATTERY_FAIR
            BatteryVerdictTier.REPLACE_SOON -> score -= UsedCheckConfig.DEDUCT_BATTERY_REPLACE
            else -> Unit
        }
        if (input.specMatched && input.specDifferences > 0) {
            score -= UsedCheckConfig.DEDUCT_SPEC_MISMATCH
        }
        score = score.coerceIn(0, 100)

        val pointsGrade = when {
            score >= UsedCheckConfig.GRADE_A_MIN -> UsedCheckGrade.A
            score >= UsedCheckConfig.GRADE_B_MIN -> UsedCheckGrade.B
            score >= UsedCheckConfig.GRADE_C_MIN -> UsedCheckGrade.C
            else -> UsedCheckGrade.AVOID
        }
        // Caps: the worst (highest-ordinal) triggered cap wins.
        // Grade ordinals: A=0, B=1, C=2, AVOID=3 — higher is worse.
        val grade = triggered
            .map { it.cap }
            .fold(pointsGrade) { acc, cap -> if (cap.ordinal > acc.ordinal) cap else acc }

        val negotiationPoints = buildList {
            val health = input.batteryHealthPercent
            when {
                health == null -> add(
                    "Battery health not estimable yet — run the Charger tester before paying"
                )
                health in UsedCheckConfig.BATTERY_FAIR_AT until UsedCheckConfig.BATTERY_GOOD_AT ->
                    add("Battery at $health%: ask for a discount equal to a replacement")
                health in UsedCheckConfig.BATTERY_DEAL_BREAKER_BELOW until UsedCheckConfig.BATTERY_FAIR_AT ->
                    add("Battery $health%: replace soon — deduct full battery replacement cost")
            }
            if (input.specMatched && input.specDifferences > 0) {
                val noun = if (input.specDifferences == 1) "difference" else "differences"
                add(
                    "${input.specDifferences} hardware spec $noun: " +
                        "confirm original parts & ask for a discount"
                )
            }
            val bodyTitles = UsedCheckCatalog.buyingSteps.getOrNull(1)
                ?.items?.associate { it.id to it.title }.orEmpty()
            UsedCheckConfig.BODY_DEDUCTIONS.keys.forEach { id ->
                if (statuses[id] == UsedCheckStatus.FAIL) {
                    val label = bodyTitles[id] ?: id
                    add("$label defect: negotiate repair or cosmetic discount")
                }
            }
            val dealBreakerIds = setOf(
                "buy_imei_match",
                "buy_body_swollen_battery",
                "fingerprint",
                "face_unlock",
                "touch_drawing",
                "multi_touch",
                "burn_in_check",
                "buy_google_fmd_off",
                "buy_no_unpaid_financing",
                "buy_carrier_sim_lock",
                "wifi_module",
                "call_function",
                "buy_body_ports"
            )
            allItems.forEach { item ->
                if (statuses[item.id] == UsedCheckStatus.FAIL &&
                    item.id !in dealBreakerIds &&
                    item.id !in UsedCheckConfig.BODY_DEDUCTIONS.keys &&
                    item.id !in UsedCheckConfig.NO_GENERIC_FAIL_DEDUCTION
                ) {
                    add("${item.title} failed: factor repair or accessory cost into your offer")
                }
            }
            if (skipCount > 0) {
                val noun = if (skipCount == 1) "check" else "checks"
                add("$skipCount $noun skipped: verify before handing over cash")
            }
        }

        val specLabel = when {
            !input.specMatched -> "No reference spec matched"
            input.specDifferences == 0 -> "Everything matches"
            else -> "${input.specDifferences} differences detected"
        }

        return UsedCheckVerdictReport(
            grade = grade,
            batteryVerdict = batteryVerdict,
            dealBreakers = dealBreakers,
            negotiationPoints = negotiationPoints,
            passCount = passCount,
            failCount = failCount,
            skipCount = skipCount,
            untestedCount = untestedCount,
            specDifferences = input.specDifferences,
            specVerdictLabel = specLabel,
            imeiMatched = input.imeiMatched,
            imeiChecked = input.imeiChecked
        )
    }
}
