package com.shabab.rubidium.data.real.deviceart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * W10.5 — the user's own device photos.
 *
 * Photos picked with the Photo Picker are COPIED into
 * `filesDir/device_art/<slug>_front.webp` / `<slug>_back.webp` —
 * never referenced by URI, so they survive the source app being
 * uninstalled and the picker permission expiring. Each copy is
 * downscaled to at most [DeviceArtMath.MAX_USER_PHOTO_LONG_EDGE_PX]
 * px on its longest side and stored as WebP (quality 85), so a 50 MP
 * camera shot becomes a ~1 MB file, not a 15 MB one.
 *
 * Writes are atomic: encode to `<name>.tmp`, then rename. A failed
 * save leaves the previous photo (or no photo) untouched, never a
 * half-written file the resolver would choke on.
 *
 * All functions are `suspend` on [Dispatchers.IO]. A photo that
 * cannot be decoded (corrupt file, unsupported format) returns false
 * and the caller shows its message; nothing throws.
 */
class DeviceArtStore(context: Context) {

    private val appContext = context.applicationContext

    private fun dir(): File = File(appContext.filesDir, "device_art").apply { mkdirs() }

    fun fileName(slug: String, side: DeviceArtSide): String =
        "${slug}_${side.name.lowercase()}.webp"

    fun userPhotoFile(slug: String, side: DeviceArtSide): File =
        File(dir(), fileName(slug, side))

    /** True when at least one user photo exists for this model. */
    suspend fun hasUserPhotos(model: String): Boolean = withContext(Dispatchers.IO) {
        val slug = DeviceArtCatalog.slugFor(model)
        DeviceArtSide.entries.any { userPhotoFile(slug, it).exists() }
    }

    /** True when a user photo exists for this exact side + model. */
    suspend fun hasUserPhoto(model: String, side: DeviceArtSide): Boolean = withContext(Dispatchers.IO) {
        userPhotoFile(DeviceArtCatalog.slugFor(model), side).exists()
    }

    /**
     * Copies the picked image ([uri]) into the store for [side] of
     * [model]. Returns true on success. On failure the previous file
     * (if any) is left untouched.
     */
    suspend fun saveUserPhoto(uri: Uri, side: DeviceArtSide, model: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val slug = DeviceArtCatalog.slugFor(model)
                val target = userPhotoFile(slug, side)
                val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@runCatching false
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val srcW = bounds.outWidth
                val srcH = bounds.outHeight
                if (srcW <= 0 || srcH <= 0) return@runCatching false
                val (fitW, fitH) = DeviceArtMath.fitWithin(srcW, srcH)
                val sample = DeviceArtMath.sampleSize(srcW, srcH, fitW, fitH)
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    ?: return@runCatching false
                val scaled = if (decoded.width != fitW || decoded.height != fitH) {
                    Bitmap.createScaledBitmap(decoded, fitW, fitH, true).also {
                        if (it !== decoded) decoded.recycle()
                    }
                } else decoded
                val tmp = File(dir(), "${target.name}.tmp")
                try {
                    FileOutputStream(tmp).use { out ->
                        if (!scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, out)) {
                            return@runCatching false
                        }
                        out.flush()
                    }
                    if (!tmp.renameTo(target)) return@runCatching false
                    true
                } finally {
                    if (tmp.exists()) tmp.delete()
                    if (scaled.isRecycled.not()) scaled.recycle()
                }
            }.getOrElse { false }
        }

    /** Deletes both user photos for [model]. Returns true if anything was removed. */
    suspend fun resetUserPhotos(model: String): Boolean = withContext(Dispatchers.IO) {
        val slug = DeviceArtCatalog.slugFor(model)
        var removed = false
        for (side in DeviceArtSide.entries) {
            if (userPhotoFile(slug, side).delete()) removed = true
        }
        removed
    }
}
