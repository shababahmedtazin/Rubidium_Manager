package com.shabab.rubidium.ui.usedcheck

import com.shabab.rubidium.data.model.UsedCheckGrade

/**
 * W10.4 — the duplicate grader is gone. Grading lives in exactly
 * one place now: the pure [com.shabab.rubidium.data.model.UsedCheckEngine]
 * (driven by the UsedCheckConfig table). This object keeps only the
 * verdict-screen animation helpers (count-up rank, grade display
 * step), which are presentation, not grading.
 */
object UsedVerdict {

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
