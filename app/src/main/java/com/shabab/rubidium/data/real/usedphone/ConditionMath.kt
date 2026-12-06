package com.shabab.rubidium.data.real.usedphone

import com.shabab.rubidium.data.model.BackGlassCondition
import com.shabab.rubidium.data.model.BodyCondition
import com.shabab.rubidium.data.model.ConditionGrade
import com.shabab.rubidium.data.model.ConditionQuestionsInput
import com.shabab.rubidium.data.model.ResaleCurrency
import com.shabab.rubidium.data.model.ResaleEstimateRange
import com.shabab.rubidium.data.model.ScreenCondition
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * W10.4 — pure condition-report math. The score deductions are the
 * fake's (screen / body / back glass from the enums, buttons −14,
 * battery <85% −(85−health)/2 clamped 4..15, failed tests −8 each
 * max 24, spec diffs −6 each max 18, missing box/charger −2 each) —
 * with one correction: an unknown battery (null health) deducts
 * nothing and is reported as "Unknown" instead of the fake's
 * invented 96%. The resale formula is REPLACED by the W10.4 one:
 *
 *   estimate = price × ageFactor × gradeMultiplier
 *   ageFactor = max(0.25, 1 − 0.22 × ageYears)
 *   gradeMultiplier: A+ 1.0 / A 0.92 / B 0.80 / C 0.62
 *
 * shown as a ±8% range, labelled "Estimate, not a quote", in the
 * currency as typed. The fake's formula (0.85^age, multiplier
 * ranges, accessory/warranty bonuses) is superseded. Age comes from
 * the purchase date, else the matched spec's release year; with
 * neither, or with no original price, there is NO estimate — never
 * a guessed one (the fake defaulted to 1.4 years on a parse failure
 * and clamped "today" to 2026-11-20).
 *
 * Pure: no Android calls, no clock — [today] is injectable for tests.
 */
object ConditionMath {

    /** Score (0–100) + the lowering reasons, in display order. */
    fun score(
        questions: ConditionQuestionsInput,
        batteryHealthPercent: Int?,
        failedTestCount: Int,
        specDifferences: Int,
        hasReferenceSpec: Boolean
    ): Pair<Int, List<String>> {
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
        if (batteryHealthPercent != null && batteryHealthPercent < 85) {
            val batPenalty = ((85 - batteryHealthPercent) / 2).coerceIn(4, 15)
            score -= batPenalty
            reasons += "Battery health $batteryHealthPercent% (< 85%)"
        }
        if (failedTestCount > 0) {
            score -= (failedTestCount * 8).coerceAtMost(24)
            reasons += "$failedTestCount diagnostic test failure${if (failedTestCount == 1) "" else "s"}"
        }
        if (hasReferenceSpec && specDifferences > 0) {
            score -= (specDifferences * 6).coerceAtMost(18)
            reasons += "$specDifferences hardware spec difference${if (specDifferences == 1) "" else "s"}"
        }
        if (!questions.hasBox) {
            score -= 2
            reasons += "Original box missing"
        }
        if (!questions.hasCharger) {
            score -= 2
            reasons += "Original charger missing"
        }
        return score.coerceIn(0, 100) to reasons
    }

    fun gradeForScore(score: Int): ConditionGrade =
        ConditionGrade.entries.first { score >= it.minScore }

    /**
     * Age in years: from the purchase date when it parses, else from
     * the matched spec's release year, else null (no estimate). A
     * future purchase date is 0 years, never negative. Clamped to
     * 0..10 — the age factor floors at 0.25 anyway, so older phones
     * cannot push the estimate below a quarter of the price.
     */
    fun ageYears(
        purchaseDateIso: String,
        releaseYear: Int?,
        today: LocalDate = LocalDate.now()
    ): Float? {
        val fromPurchase = runCatching {
            val purchase = LocalDate.parse(purchaseDateIso.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
            val days = ChronoUnit.DAYS.between(purchase, today)
            if (days < 0) 0f else (days / 365.25f).coerceIn(0f, 10f)
        }.getOrNull()
        if (fromPurchase != null) return fromPurchase
        if (releaseYear != null && releaseYear <= today.year) {
            return (today.year - releaseYear).toFloat().coerceIn(0f, 10f)
        }
        return null
    }

    /** W10.4 age factor: max(0.25, 1 − 0.22 × ageYears). */
    fun ageFactor(ageYears: Float): Float =
        (1f - 0.22f * ageYears).coerceAtLeast(0.25f)

    /**
     * The ±8% resale range, or null when no estimate is possible (no
     * price entered, or the age is unknowable). Amounts are rounded
     * to the nearest 5, like the old range. The "Estimate, not a
     * quote" label is the caller's (screen / PDF), not part of the
     * range — the range itself is just numbers.
     */
    fun estimate(
        originalPriceInput: String,
        ageYears: Float?,
        grade: ConditionGrade,
        currency: ResaleCurrency
    ): ResaleEstimateRange? {
        val price = originalPriceInput.trim().replace(",", "").toFloatOrNull()
            ?.takeIf { it > 0f } ?: return null
        val age = ageYears ?: return null
        val center = price * ageFactor(age) * grade.resaleMultiplier
        val minAmt = ((center * 0.92f) / 5f).roundToInt() * 5
        val maxAmt = (((center * 1.08f) / 5f).roundToInt() * 5).coerceAtLeast(minAmt + 5)
        return ResaleEstimateRange(
            minAmount = minAmt.coerceAtLeast(1),
            maxAmount = maxAmt,
            currency = currency,
            ageYearsLabel = String.format(java.util.Locale.US, "%.1f yr", age)
        )
    }
}
