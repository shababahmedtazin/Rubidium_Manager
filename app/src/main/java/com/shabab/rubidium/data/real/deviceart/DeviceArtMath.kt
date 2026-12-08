package com.shabab.rubidium.data.real.deviceart

import kotlin.math.max
import kotlin.math.min

/**
 * W10.5 — pure size math for device art. No Android types, so the
 * unit tests pin the numbers exactly.
 *
 * Two different fits exist and they must not be confused:
 * - [fitWithin]: user photos are stored at most [maxLongEdge] px on
 *   their longest side (1200 px for filesDir copies).
 * - [targetSize]: a bundled/user image is decoded to fit INSIDE the
 *   panel box (targetW x targetH px) without upscaling — this is what
 *   `ImageDecoder.setTargetSize` receives, so a 4000 px press photo
 *   never lands in memory at full size.
 */
object DeviceArtMath {

    /** Longest side allowed for a stored user photo. */
    const val MAX_USER_PHOTO_LONG_EDGE_PX = 1200

    /**
     * Scales (srcW, srcH) to fit within [maxLongEdge] on the longest
     * side, preserving aspect ratio. Never upscales. Returns (1, 1)
     * for degenerate input instead of dividing by zero.
     */
    fun fitWithin(srcW: Int, srcH: Int, maxLongEdge: Int = MAX_USER_PHOTO_LONG_EDGE_PX): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0 || maxLongEdge <= 0) return 1 to 1
        val longest = max(srcW, srcH)
        if (longest <= maxLongEdge) return srcW to srcH
        val scale = maxLongEdge.toDouble() / longest.toDouble()
        val w = max(1, (srcW * scale).toInt())
        val h = max(1, (srcH * scale).toInt())
        return w to h
    }

    /**
     * Decode target that fits (srcW, srcH) inside (targetW, targetH)
     * preserving aspect ratio. Never upscales; a source already
     * smaller than the box decodes at native size. Returns (1, 1)
     * for degenerate input.
     */
    fun targetSize(srcW: Int, srcH: Int, targetW: Int, targetH: Int): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return 1 to 1
        if (srcW <= targetW && srcH <= targetH) return srcW to srcH
        val scale = min(targetW.toDouble() / srcW.toDouble(), targetH.toDouble() / srcH.toDouble())
        return max(1, (srcW * scale).toInt()) to max(1, (srcH * scale).toInt())
    }

    /**
     * Power-of-two `inSampleSize` for `BitmapFactory.Options` so the
     * decoded bitmap is still at least (reqW, reqH) — the caller then
     * scales exactly with [fitWithin]. 1 when no downsampling is needed.
     */
    fun sampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        if (srcW <= 0 || srcH <= 0 || reqW <= 0 || reqH <= 0) return 1
        var size = 1
        while ((srcW / (size * 2)) >= reqW && (srcH / (size * 2)) >= reqH) size *= 2
        return size
    }
}
