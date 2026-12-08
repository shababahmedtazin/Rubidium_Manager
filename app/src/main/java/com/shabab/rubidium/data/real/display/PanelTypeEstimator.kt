package com.shabab.rubidium.data.real.display

/**
 * W4.4 — pure panel-type estimator for the hardware-test panel check.
 *
 * The check asks two Yes/No questions:
 *  1. edge glow — a faint glow in the black areas, near the edges, around
 *     a white square on a pure-black screen (backlight bleed).
 *  2. brightness pulse — the brightness pulsing/dimming while the screen
 *     alternates black/white for 10 s (content-adaptive brightness).
 *
 * Truth table (spec W4.4):
 *  glow=yes & pulse=no  -> Likely LCD   (backlight bleed, steady brightness)
 *  glow=no  & pulse=yes -> Likely OLED  (no bleed, per-pixel brightness moves)
 *  anything else        -> Inconclusive (answers contradict, or one is missing)
 *
 * Always an estimate: no public Android API exposes the physical panel
 * chemistry. The result is stored in TestResult measuredValues["estimate"]
 * and read back by DisplayTelemetryReader for the Screen module panel row.
 */
enum class PanelTypeEstimate(val label: String) {
    LIKELY_LCD("Likely LCD"),
    LIKELY_OLED("Likely OLED"),
    INCONCLUSIVE("Inconclusive")
}

fun estimatePanelType(edgeGlow: Boolean?, brightnessPulse: Boolean?): PanelTypeEstimate =
    when {
        edgeGlow == true && brightnessPulse == false -> PanelTypeEstimate.LIKELY_LCD
        edgeGlow == false && brightnessPulse == true -> PanelTypeEstimate.LIKELY_OLED
        else -> PanelTypeEstimate.INCONCLUSIVE
    }
