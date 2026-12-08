package com.shabab.rubidium.data.real.screenshots

import com.shabab.rubidium.data.model.ScreenshotAlbum

/**
 * W8.5 — Screenshots: pure detection rules (dHash grouping, old/junk
 * classification, quality scoring, album parsing).
 *
 * Everything here is a pure function over numbers/strings so the rules
 * are unit-testable without a device. The repository ([RealScreenshotRepository])
 * queries MediaStore, hashes images ([ScreenshotHasher]) and applies these
 * rules; the Room cache ([ShotHashEntity]) stores the per-shot hash so a
 * re-scan only hashes new or changed shots.
 *
 * The rules (from the W8 prompt — the "How detected" sheet must match
 * these exactly):
 * - **Duplicates:** perceptual-hash Hamming distance 0 AND identical size
 *   AND identical dimensions; verified with SHA-256 of the bytes before
 *   the "Exact" label (the repository does the SHA step — this object is
 *   the pre-filter).
 * - **Similar:** Hamming distance 1–5 with the same dimensions.
 * - **Old:** captured (DATE_ADDED) more than 30 days ago.
 * - **Junk:** luminance variance < 25, or mean < 8 / > 247, or size < 8 KB
 *   (near-blank frames and solid-colour shots).
 * - **Best copy:** the highest quality score in a group is kept; the score
 *   is a heuristic over resolution, image detail and recency (see
 *   [qualityScore]) — the app cannot detect notification banners, so
 *   [ScreenshotItem.hasNotificationBanner] is always false for real items
 *   and plays no part in scoring.
 */
object ScreenshotMath {

    /** Old: captured more than this long ago. */
    const val OLD_MIN_AGE_MS: Long = 30L * 24L * 60L * 60L * 1000L

    /** Junk: luminance variance below this (a near-flat frame). */
    const val JUNK_MAX_VARIANCE: Double = 25.0

    /** Junk: luminance mean below this (near-black) … */
    const val JUNK_MIN_MEAN: Double = 8.0

    /** … or above this (near-white). */
    const val JUNK_MAX_MEAN: Double = 247.0

    /** Junk: smaller than this. */
    const val JUNK_MIN_SIZE_BYTES: Long = 8L * 1024L

    /** Similar: Hamming distance 1..[SIMILAR_MAX_HAMMING], same dimensions. */
    const val SIMILAR_MAX_HAMMING: Int = 5

    /** LSH: the 64-bit hash is split into this many chunks. */
    const val HASH_CHUNK_COUNT: Int = 6

    /** How many shots the hasher decodes at once (prompt §W8.5). */
    const val HASH_CONCURRENCY: Int = 3

    /** Only SHA-verify exact-duplicate candidates up to this size… */
    const val SHA_VERIFY_MAX_BYTES: Long = 64L * 1024L * 1024L

    /** …beyond it, hash + size + dimensions is the evidence (streaming a
     * 200 MB video's SHA-256 on every scan is not worth it). */
    val HASH_DECODE_SIZE_PX: Int = 32

    /** Hamming distance between two 64-bit perceptual hashes. */
    fun hammingDistance(a: Long, b: Long): Int = (a xor b).countOneBits()

    /** True when the capture is older than 30 days. */
    fun isOld(capturedMillis: Long, nowMs: Long): Boolean =
        nowMs - capturedMillis >= OLD_MIN_AGE_MS

    /**
     * True when a shot is junk: near-blank (low variance), near-black or
     * near-white (extreme mean), or tiny (a thumbnail-sized accidental shot).
     */
    fun isJunk(variance: Double, mean: Double, sizeBytes: Long): Boolean =
        variance < JUNK_MAX_VARIANCE || mean < JUNK_MIN_MEAN ||
            mean > JUNK_MAX_MEAN || sizeBytes < JUNK_MIN_SIZE_BYTES

    /** Duplicate pre-filter: Hamming 0 AND identical size AND identical dimensions. */
    fun isDuplicatePair(
        hashA: Long, hashB: Long,
        sizeA: Long, sizeB: Long,
        widthA: Int, heightA: Int,
        widthB: Int, heightB: Int
    ): Boolean =
        hashA == hashB && sizeA == sizeB && widthA == widthB && heightA == heightB

    /** Similar: Hamming 1–5 with the same dimensions. */
    fun isSimilarPair(
        hashA: Long, hashB: Long,
        widthA: Int, heightA: Int,
        widthB: Int, heightB: Int
    ): Boolean {
        val distance = hammingDistance(hashA, hashB)
        return distance in 1..SIMILAR_MAX_HAMMING && widthA == widthB && heightA == heightB
    }

    /**
     * LSH chunks: splits the 64-bit hash into 6 chunks (11/11/11/11/10/10
     * bits, most-significant first). Two shots are candidate pairs when
     * they share ANY chunk; the Hamming check then decides. A pair at
     * Hamming ≤ 5 differs in at most 5 bits, so it shares at least one
     * chunk (pigeonhole: 5 differing bits can spoil at most 5 chunks).
     */
    fun hashChunks(hash: Long): List<Long> {
        val sizes = intArrayOf(11, 11, 11, 11, 10, 10)
        val out = ArrayList<Long>(HASH_CHUNK_COUNT)
        var shift = 64
        for (size in sizes) {
            shift -= size
            val mask = if (size == 64) -1L else (1L shl size) - 1L
            out += (hash ushr shift) and mask
        }
        return out
    }

    /** Luminance of one ARGB pixel (the prompt's 0.299R + 0.587G + 0.114B). */
    fun luminanceFromArgb(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b)
    }

    /** (mean, variance) of a luminance array. */
    fun luminanceStats(luminance: FloatArray): Pair<Double, Double> {
        if (luminance.isEmpty()) return 0.0 to 0.0
        var sum = 0.0
        for (v in luminance) sum += v
        val mean = sum / luminance.size
        var sq = 0.0
        for (v in luminance) {
            val d = v - mean
            sq += d * d
        }
        return mean to sq / luminance.size
    }

    /**
     * Downscales a 32×32 luminance grid to the 9×8 grid the dHash works
     * on, by block-averaging. Input must be 1024 values (row-major).
     */
    fun downscaleTo9x8(luminance32: FloatArray): FloatArray {
        require(luminance32.size == 32 * 32) { "expected a 32x32 grid" }
        val out = FloatArray(9 * 8)
        for (cy in 0 until 8) {
            val y0 = cy * 32 / 8
            val y1 = (cy + 1) * 32 / 8
            for (cx in 0 until 9) {
                val x0 = cx * 32 / 9
                val x1 = (cx + 1) * 32 / 9
                var sum = 0f
                var count = 0
                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        sum += luminance32[y * 32 + x]
                        count++
                    }
                }
                out[cy * 9 + cx] = if (count == 0) 0f else sum / count
            }
        }
        return out
    }

    /**
     * The dHash of a 9×8 luminance grid (72 values, row-major): bit i is 1
     * when the left pixel of the pair is brighter than the right one.
     * Bit 0 is the top-left pair; bit 63 the bottom-right pair.
     */
    fun dHashFromGrid(grid9x8: FloatArray): Long {
        require(grid9x8.size == 9 * 8) { "expected a 9x8 grid" }
        var hash = 0L
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val left = grid9x8[row * 9 + col]
                val right = grid9x8[row * 9 + col + 1]
                hash = (hash shl 1) or (if (left > right) 1L else 0L)
            }
        }
        return hash
    }

    /**
     * Quality score 0..100 — a heuristic for ordering "Keep Best" only,
     * not a claim about the image. Resolution (45) + detail/variance (35)
     * + recency (20). Junk shots are capped at 30 so a crisp blank frame
     * never outranks a real capture.
     */
    fun qualityScore(
        widthPx: Int,
        heightPx: Int,
        variance: Double,
        ageDays: Long,
        isJunk: Boolean
    ): Int {
        val megapixels = widthPx.toDouble() * heightPx.toDouble() / 1_000_000.0
        val resolutionPart = 45.0 * minOf(megapixels, 4.0) / 4.0
        val detailPart = 35.0 * minOf(variance, 2500.0) / 2500.0
        val recencyPart = 20.0 * (1.0 - minOf(ageDays, 365L).toDouble() / 365.0)
        val score = (resolutionPart + detailPart + recencyPart).toInt().coerceIn(0, 100)
        return if (isJunk) minOf(score, 30) else score
    }

    /**
     * Parses the app name out of `Screenshot_YYYYMMDD-HHMMSS_<AppName>.*`
     * (e.g. `Screenshot_20240101-120000_WhatsApp.png` → `WhatsApp`).
     * Returns null for any other naming (plain `Screenshot_…png`,
     * `Screenshot (12).png`, …).
     */
    fun parseAlbumAppName(displayName: String): String? {
        val withoutExt = displayName.substringBeforeLast('.', displayName)
        val match = Regex("""^Screenshot_\d{8}-\d{6}_(.+)$""").matchEntire(withoutExt)
        return match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * Album classification. Order matters:
     * 1. The matched installed package is in the known banking/chat lists.
     * 2. The parsed app name contains a known chat/banking name.
     * 3. The matched package's category (SOCIAL → Social, GAME → Games).
     * 4. Everything else → Other.
     *
     * [matchedCategory] is the `ApplicationInfo.category` int
     * (CATEGORY_GAME = 0, CATEGORY_SOCIAL = 4 — verified against
     * android-36; passed as an int so this stays unit-testable without
     * android.content.pm).
     */
    fun classifyAlbum(
        parsedAppName: String?,
        matchedPackageName: String?,
        matchedCategory: Int?,
        knownChatPackages: Set<String>,
        knownBankPackages: Set<String>,
        knownChatNames: Set<String>,
        knownBankNames: Set<String>
    ): ScreenshotAlbum {
        val pkg = matchedPackageName?.lowercase()
        if (pkg != null && pkg in knownBankPackages) return ScreenshotAlbum.BANKING
        if (pkg != null && pkg in knownChatPackages) return ScreenshotAlbum.CHAT
        val name = parsedAppName?.lowercase().orEmpty()
        if (name.isNotEmpty()) {
            if (knownBankNames.any { it in name }) return ScreenshotAlbum.BANKING
            if (knownChatNames.any { it in name }) return ScreenshotAlbum.CHAT
        }
        return when (matchedCategory) {
            4 -> ScreenshotAlbum.SOCIAL // ApplicationInfo.CATEGORY_SOCIAL
            0 -> ScreenshotAlbum.GAMES // ApplicationInfo.CATEGORY_GAME
            else -> ScreenshotAlbum.OTHER
        }
    }
}
