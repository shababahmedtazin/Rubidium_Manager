package com.shabab.rubidium.data.real.screenshots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * W8.5 — the screenshot perceptual hasher.
 *
 * Decodes an image to 32×32 with [ImageDecoder] (software allocator, so
 * the decode never touches the GPU and works for any format the system
 * decoder supports), turns it into a luminance grid
 * ([ScreenshotMath.luminanceFromArgb]), downscales to 9×8 and takes the
 * dHash ([ScreenshotMath.dHashFromGrid]). The same 32×32 decode also
 * yields the luminance mean/variance the junk rule needs — one decode
 * serves both signals.
 *
 * A decode that fails (corrupt file, unsupported format, a row the app
 * can no longer read) returns null: the shot simply gets no hash, no
 * group and no junk flag, instead of a fabricated value.
 *
 * [sha256] streams the bytes (8 KB buffer) for the exact-duplicate
 * verification step; the caller caps it at
 * [ScreenshotMath.SHA_VERIFY_MAX_BYTES].
 */
class ScreenshotHasher(context: Context) {

    private val appContext = context.applicationContext

    data class HashResult(
        val dhash: Long,
        val variance: Double,
        val mean: Double
    )

    /** Hashes the image at [uri]; null when it cannot be decoded. */
    suspend fun hash(uri: Uri): HashResult? = withContext(Dispatchers.IO) {
        runCatching {
            val source = ImageDecoder.createSource(appContext.contentResolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.setTargetSize(ScreenshotMath.HASH_DECODE_SIZE_PX, ScreenshotMath.HASH_DECODE_SIZE_PX)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val bitmap = decoded
                .takeIf { it.width == 32 && it.height == 32 }
                ?: Bitmap.createScaledBitmap(decoded, 32, 32, true).also {
                    if (it != decoded) decoded.recycle()
                }
            try {
                hashBitmap(bitmap)
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    /** The pure core: dHash + luminance stats of a 32×32 bitmap. */
    fun hashBitmap(bitmap: Bitmap): HashResult? {
        if (bitmap.width < 2 || bitmap.height < 2) return null
        val size = ScreenshotMath.HASH_DECODE_SIZE_PX
        val scaled = if (bitmap.width == size && bitmap.height == size) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, size, size, true)
        }
        try {
            val pixels = IntArray(size * size)
            scaled.getPixels(pixels, 0, size, 0, 0, size, size)
            val luminance = FloatArray(pixels.size) { ScreenshotMath.luminanceFromArgb(pixels[it]) }
            val (mean, variance) = ScreenshotMath.luminanceStats(luminance)
            val grid = ScreenshotMath.downscaleTo9x8(luminance)
            return HashResult(
                dhash = ScreenshotMath.dHashFromGrid(grid),
                variance = variance,
                mean = mean
            )
        } finally {
            if (scaled != bitmap) scaled.recycle()
        }
    }

    /** Streaming SHA-256 of the bytes at [uri]; null on any failure. */
    suspend fun sha256(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            } ?: return@runCatching null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
