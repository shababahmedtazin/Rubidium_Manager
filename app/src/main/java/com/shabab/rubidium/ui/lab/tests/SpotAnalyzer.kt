package com.shabab.rubidium.ui.lab.tests

/**
 * W5.2 — white-wall spot test analyser. Pure Kotlin, unit-tested.
 *
 * Fed with the Y plane of a YUV_420_888 frame (from ImageAnalysis),
 * it divides the frame into a 16×12 grid, computes the mean luma per
 * block and the median M across blocks, and flags a block as a *spot*
 * when |mean − M| > 12% of M for at least [consecutiveFramesRequired]
 * consecutive frames. A spot is a darker (dust) or brighter (haze)
 * patch that survives frame-to-frame noise.
 *
 * Exposure guard: the median must be 90–220 or the caller prompts
 * "Point at a plain white wall in even light" instead of counting.
 */
class SpotAnalyzer(
    val cols: Int = 16,
    val rows: Int = 12,
    val spotThresholdFraction: Float = 0.12f,
    val consecutiveFramesRequired: Int = 3,
    val exposureMin: Float = 90f,
    val exposureMax: Float = 220f
) {
    private val blockCount = cols * rows
    private val consecutiveHits = IntArray(blockCount)

    /** Reset all per-block counters (e.g. when the test restarts). */
    fun reset() {
        consecutiveHits.fill(0)
    }

    /**
     * Analyse one Y-plane frame.
     *
     * @param yPlane the Y plane bytes (unsigned 0–255 per byte).
     * @param width frame width in pixels.
     * @param height frame height in pixels.
     * @param rowStride bytes per row in [yPlane] (may exceed [width]).
     */
    fun analyze(yPlane: ByteArray, width: Int, height: Int, rowStride: Int): SpotFrameResult {
        if (width <= 0 || height <= 0 || rowStride < width || yPlane.size < rowStride * height) {
            return SpotFrameResult(medianLuma = 0f, exposureOk = false, spotCount = 0)
        }
        val sums = DoubleArray(blockCount)
        val counts = IntArray(blockCount)
        // Sample the Y plane on a stride so a 50 MP sensor stays near
        // ~1M sampled pixels: the analysis runs at most twice a second
        // on a background thread, and block means are unaffected by
        // uniform sub-sampling.
        val step = maxOf(
            1,
            kotlin.math.sqrt(width.toDouble() * height / 1_000_000.0).toInt()
        )
        for (y in 0 until height step step) {
            val rowBase = y * rowStride
            val blockRow = (y * rows / height).coerceIn(0, rows - 1)
            for (x in 0 until width step step) {
                val blockCol = (x * cols / width).coerceIn(0, cols - 1)
                val idx = blockRow * cols + blockCol
                sums[idx] += (yPlane[rowBase + x].toInt() and 0xFF).toDouble()
                counts[idx] += 1
            }
        }
        val means = FloatArray(blockCount) { idx ->
            if (counts[idx] > 0) (sums[idx] / counts[idx]).toFloat() else 0f
        }
        val sorted = means.sorted()
        // True median: the middle value for an odd block count, the
        // average of the two middle values for an even count.
        val median = if (blockCount % 2 == 1) {
            sorted[blockCount / 2]
        } else {
            (sorted[blockCount / 2 - 1] + sorted[blockCount / 2]) / 2f
        }
        val exposureOk = median in exposureMin..exposureMax

        var spotCount = 0
        val threshold = median * spotThresholdFraction
        for (idx in 0 until blockCount) {
            val isSpotNow = exposureOk && kotlin.math.abs(means[idx] - median) > threshold
            if (isSpotNow) {
                consecutiveHits[idx] += 1
            } else {
                consecutiveHits[idx] = 0
            }
            if (consecutiveHits[idx] >= consecutiveFramesRequired) spotCount += 1
        }
        return SpotFrameResult(medianLuma = median, exposureOk = exposureOk, spotCount = spotCount)
    }
}

data class SpotFrameResult(
    val medianLuma: Float,
    val exposureOk: Boolean,
    val spotCount: Int
)
