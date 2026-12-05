package com.shabab.rubidium.ui.usedcheck

import com.shabab.rubidium.data.model.ImeiCompareState
import com.shabab.rubidium.data.model.UsedCheckCatalog
import com.shabab.rubidium.data.model.UsedCheckEvaluator
import com.shabab.rubidium.data.model.UsedCheckGrade
import com.shabab.rubidium.data.model.UsedCheckPersistedState
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.data.model.UsedCheckVerdictReport

data class UsedVerdictInput(
    val persisted: UsedCheckPersistedState,
    val savedImei1: String = "",
    val savedImei2: String = "",
    val batteryHealthPercent: Int,
    val batteryCycles: Int,
    val specDifferences: Int = 0,
    val specMatched: Boolean = true
)

/**
 * Pure Kotlin grading engine for the Used Phone Buyer checkup.
 * Assigns A / B / C / Avoid, collects red Deal-breakers, and builds plain-language
 * Negotiation points. Skipped or unsupported checks never trigger failures.
 */
object UsedVerdict {

    private val dealBreakerCheckIds = setOf(
        "buy_imei_match",
        "buy_body_swollen_battery",
        "fingerprint",
        "face_unlock",
        "touch_drawing",
        "multi_touch",
        "burn_in_check",
        "buy_google_fmd_off",
        "buy_no_unpaid_financing",
        "buy_carrier_sim_lock"
    )

    private val bodyWearCheckIds = listOf(
        "buy_body_frame",
        "buy_body_back",
        "buy_body_screws",
        "buy_body_ports",
        "buy_body_repair_signs"
    )

    fun evaluate(input: UsedVerdictInput): UsedCheckVerdictReport {
        val statuses = input.persisted.buyingStatuses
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

        val batteryVerdict = UsedCheckEvaluator.evaluateBatteryVerdict(
            healthPercent = input.batteryHealthPercent,
            cycles = input.batteryCycles
        )
        val compareState = UsedCheckEvaluator.compareImeis(
            savedImei1 = input.savedImei1,
            savedImei2 = input.savedImei2,
            boxInput = input.persisted.boxImeiInput
        )
        val imeiStatus = statuses["buy_imei_match"] ?: UsedCheckStatus.UNTESTED
        val imeiMatched = compareState == ImeiCompareState.MATCH ||
            (compareState != ImeiCompareState.MISMATCH && imeiStatus == UsedCheckStatus.PASS)
        val imeiChecked = imeiStatus != UsedCheckStatus.UNTESTED ||
            compareState == ImeiCompareState.MATCH ||
            compareState == ImeiCompareState.MISMATCH

        val dealBreakers = buildList {
            when {
                compareState == ImeiCompareState.MISMATCH || imeiStatus == UsedCheckStatus.FAIL ->
                    add("IMEI mismatch between phone and box or SIM tray")
                !imeiChecked || imeiStatus == UsedCheckStatus.SKIPPED ->
                    add("IMEI not checked or skipped — verify before paying")
            }
            if (input.batteryHealthPercent < 75) {
                add("Battery health is ${input.batteryHealthPercent}% (under 75%)")
            }
            if (statuses["buy_body_swollen_battery"] == UsedCheckStatus.FAIL) {
                add("Swollen battery check failed — safety hazard")
            }
            if (statuses["fingerprint"] == UsedCheckStatus.FAIL || statuses["face_unlock"] == UsedCheckStatus.FAIL) {
                add("Failed biometrics (fingerprint or face unlock)")
            }
            if (statuses["touch_drawing"] == UsedCheckStatus.FAIL || statuses["multi_touch"] == UsedCheckStatus.FAIL) {
                add("Failed touch screen check")
            }
            if (statuses["burn_in_check"] == UsedCheckStatus.FAIL) {
                add("Severe screen burn-in or image retention")
            }
            if (statuses["buy_google_fmd_off"] == UsedCheckStatus.FAIL) {
                add("Google account or Find My Device lock still active")
            }
            if (statuses["buy_no_unpaid_financing"] == UsedCheckStatus.FAIL) {
                add("Possible unpaid financing or carrier blacklist block")
            }
            if (statuses["buy_carrier_sim_lock"] == UsedCheckStatus.FAIL) {
                add("Carrier SIM lock rejected your SIM card")
            }
        }

        val negotiationPoints = buildList {
            if (input.batteryHealthPercent in 80..84) {
                add("Battery ${input.batteryHealthPercent}%: ask for the replacement cost")
            } else if (input.batteryHealthPercent in 75..79) {
                add("Battery ${input.batteryHealthPercent}%: ask for a full battery replacement discount")
            }
            if (input.specMatched && input.specDifferences > 0) {
                val noun = if (input.specDifferences == 1) "difference" else "differences"
                add("${input.specDifferences} spec $noun: confirm original parts and ask for a discount")
            }
            val bodyTitles = UsedCheckCatalog.buyingSteps
                .getOrNull(1)
                ?.items
                ?.associate { it.id to it.title }
                .orEmpty()
            bodyWearCheckIds.forEach { id ->
                if (statuses[id] == UsedCheckStatus.FAIL) {
                    val label = bodyTitles[id] ?: id
                    add("$label: ask for a cosmetic or repair discount")
                }
            }
            allItems.forEach { item ->
                if (statuses[item.id] == UsedCheckStatus.FAIL &&
                    item.id !in dealBreakerCheckIds &&
                    item.id !in bodyWearCheckIds
                ) {
                    add("${item.title} failed: deduct the repair cost from your offer")
                }
            }
            if (skipCount > 0) {
                val itemNoun = if (skipCount == 1) "item" else "items"
                add("$skipCount $itemNoun skipped: test before handing over cash")
            }
        }

        val grade = when {
            dealBreakers.isNotEmpty() -> UsedCheckGrade.AVOID
            failCount >= 2 ||
                skipCount >= 5 ||
                input.batteryHealthPercent < 80 ||
                (input.specMatched && input.specDifferences > 0) -> UsedCheckGrade.C
            failCount == 1 ||
                skipCount in 1..4 ||
                input.batteryHealthPercent in 80..84 -> UsedCheckGrade.B
            else -> UsedCheckGrade.A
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
            imeiMatched = imeiMatched,
            imeiChecked = imeiChecked
        )
    }

    fun targetCountUpRank(grade: UsedCheckGrade): Int = when (grade) {
        UsedCheckGrade.AVOID -> 1
        UsedCheckGrade.C -> 2
        UsedCheckGrade.B -> 3
        UsedCheckGrade.A -> 4
    }

    fun displayGradeForStep(step: Int, target: UsedCheckGrade): String {
        if (target == UsedCheckGrade.AVOID) {
            return if (step <= 0) "—" else "Avoid"
        }
        return when (step) {
            0 -> "—"
            1 -> "C"
            2 -> if (target == UsedCheckGrade.C) "C" else "B"
            else -> target.label
        }
    }
}
