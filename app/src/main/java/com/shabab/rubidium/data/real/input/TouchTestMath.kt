package com.shabab.rubidium.data.real.input

import kotlin.math.roundToInt

/**
 * W4.4 — pure math for the touch tests, kept out of the composables so
 * it is unit-testable.
 *
 * Touch drawing grid: cells are 48dp squares over the canvas; grid dims
 * come from the window size, edge cells count. Coverage is
 * marked/total. Unmarked cells are listed as "R{row}·C{col}" (0-based)
 * so the user can see exactly which corner was missed.
 *
 * Pressure bucketing: distinct pressure levels are quantized into 0.05
 * buckets (spec W4.4); >= 3 distinct buckets is a Pass.
 */
object TouchTestMath {

    /** Columns x rows of 48dp cells over a canvas of [widthPx] x [heightPx]. */
    fun gridDims(widthPx: Int, heightPx: Int, cellPx: Float): Pair<Int, Int> {
        val cols = (widthPx / cellPx).roundToInt().coerceAtLeast(6)
        val rows = (heightPx / cellPx).roundToInt().coerceAtLeast(10)
        return cols to rows
    }

    /** Coverage percent (0..100) for [marked] of [total] cells. */
    fun coveragePct(marked: Int, total: Int): Int =
        if (total <= 0) 0 else ((marked.toFloat() / total.toFloat()) * 100f).roundToInt().coerceIn(0, 100)

    /** Cell indices (0..total-1) that were never touched. */
    fun unmarkedCells(total: Int, touched: Set<Int>): List<Int> =
        (0 until total).filter { it !in touched }

    /** "R{row}·C{col}" label for a flat cell index in a [cols]-wide grid. */
    fun cellLabel(cellIndex: Int, cols: Int): String {
        val safeCols = cols.coerceAtLeast(1)
        return "R${cellIndex / safeCols}·C${cellIndex % safeCols}"
    }

    /** Quantize a raw pressure reading (0..1.5) into a 0.05 bucket. */
    fun quantizePressure(pressure: Float, step: Float = 0.05f): Float {
        val p = pressure.coerceIn(0f, 1.5f)
        return (p / step).roundToInt() * step
    }
}
