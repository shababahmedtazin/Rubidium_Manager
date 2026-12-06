package com.shabab.rubidium.data.real.usage

/**
 * W7.3 — battery estimate scoring.
 *
 * Android exposes no per-app battery drain to apps, so the estimate is
 * labelled as such everywhere it is shown. Score per package:
 * foreground ms + 0.5 × foreground-service ms (background-ish work costs
 * less than screen-on time). Share % = score / Σ(scores) over the apps
 * in the window.
 *
 * Pure arithmetic, unit-tested.
 */
object BatteryScoring {

    const val FOREGROUND_SERVICE_WEIGHT: Double = 0.5

    fun score(fgMs: Long, fgServiceMs: Long): Long =
        fgMs.coerceAtLeast(0L) +
            (fgServiceMs.coerceAtLeast(0L) * FOREGROUND_SERVICE_WEIGHT).toLong()

    /** Share % (0..100) per package; all 0 when the total score is 0. */
    fun shares(scores: Map<String, Long>): Map<String, Float> {
        val total = scores.values.sum()
        if (total <= 0L) return scores.mapValues { 0f }
        return scores.mapValues { (_, score) -> score.toFloat() / total.toFloat() * 100f }
    }

    /**
     * Daily share series per package. [dailyScores] is oldest → newest,
     * each entry a map of package → score for that day. Returns
     * package → list of daily shares in the same order (0 when that day's
     * total is 0). Packages missing on a day get 0 for that day.
     */
    fun dailyShares(dailyScores: List<Map<String, Long>>): Map<String, List<Float>> {
        val packages = dailyScores.flatMap { it.keys }.toSet()
        return packages.associateWith { pkg ->
            dailyScores.map { day ->
                val total = day.values.sum()
                if (total <= 0L) 0f
                else (day[pkg] ?: 0L).toFloat() / total.toFloat() * 100f
            }
        }
    }
}
