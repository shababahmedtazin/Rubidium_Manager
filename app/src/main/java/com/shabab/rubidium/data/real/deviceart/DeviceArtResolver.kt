package com.shabab.rubidium.data.real.deviceart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * W10.5 — resolves which device art to show, and decodes it.
 *
 * Priority per side (front / back independently): the user's own photo
 * in `filesDir/device_art/` -> the bundled asset named by
 * `assets/devices.json` -> nothing (the caller shows procedural art).
 *
 * Rules the old `DeviceArt` loader broke and this one keeps:
 * - Decoding NEVER runs on the main thread: [load] is `suspend` and
 *   does all IO + decode on [Dispatchers.IO]; the UI awaits it in
 *   `produceState`.
 * - Images are downsampled to the panel size with
 *   `ImageDecoder.setTargetSize` ([DeviceArtMath.targetSize]), so a
 *   multi-megapixel press photo never lands in memory at full size.
 * - Decoded bitmaps are cached in an LRU (6 MB, software bitmaps so a
 *   cached bitmap can be drawn anywhere). A missing file is a miss,
 *   not a crash: every decode is `runCatching`.
 *
 * `ImageDecoder` needs API 28+; minSdk is 31, so no fallback path.
 */
class DeviceArtResolver(context: Context) {

    private val appContext = context.applicationContext
    private val catalog: List<DeviceArtEntry> by lazy { DeviceArtCatalog.load(appContext) }

    private val cache = object : LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
    }

    enum class Source { USER_PHOTO, BUNDLED, PROCEDURAL }

    data class Result(
        val front: Bitmap? = null,
        val back: Bitmap? = null,
        val source: Source = Source.PROCEDURAL,
        val entry: DeviceArtEntry? = null
    ) {
        fun hasAnyArt(): Boolean = front != null || back != null
    }

    /**
     * Resolves + decodes art for [displayModel] (e.g. "Nothing Phone
     * (4a) (A069)") at the panel size ([targetWidthPx] x
     * [targetHeightPx]). [buildModel] defaults to `Build.MODEL`.
     * Returns [Result] with `source = PROCEDURAL` and no bitmaps when
     * nothing is on disk — the caller draws the procedural art.
     */
    suspend fun load(
        displayModel: String,
        marketingName: String = "",
        buildModel: String = Build.MODEL.orEmpty(),
        targetWidthPx: Int,
        targetHeightPx: Int
    ): Result = withContext(Dispatchers.IO) {
        val candidates = DeviceArtCatalog.modelCandidates(displayModel, buildModel)
        val entry = DeviceArtCatalog.resolve(catalog, candidates, marketingName)
        val slug = DeviceArtCatalog.slugFor(displayModel.ifBlank { buildModel })
        val store = DeviceArtStore(appContext)

        var usedUserPhoto = false
        var usedBundled = false
        val front = loadSide(store, slug, entry, DeviceArtSide.FRONT, targetWidthPx, targetHeightPx)
            .also { if (it?.second == true) usedUserPhoto = true else if (it != null) usedBundled = true }
            ?.first
        val back = loadSide(store, slug, entry, DeviceArtSide.BACK, targetWidthPx, targetHeightPx)
            .also { if (it?.second == true) usedUserPhoto = true else if (it != null) usedBundled = true }
            ?.first
        val source = when {
            usedUserPhoto -> Source.USER_PHOTO
            usedBundled -> Source.BUNDLED
            else -> Source.PROCEDURAL
        }
        Result(front = front, back = back, source = source, entry = entry)
    }

    /**
     * Loads one side. Returns the bitmap plus `true` when it came from
     * a user photo (for the [Source] decision), or null when neither a
     * user photo nor a bundled asset decoded.
     */
    private fun loadSide(
        store: DeviceArtStore,
        slug: String,
        entry: DeviceArtEntry?,
        side: DeviceArtSide,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): Pair<Bitmap, Boolean>? {
        val userFile = store.userPhotoFile(slug, side)
        if (userFile.exists() && userFile.length() > 0L) {
            val key = "user:${userFile.name}:${userFile.lastModified()}:${userFile.length()}:$targetWidthPx x$targetHeightPx"
            val cached = cache.get(key)
            if (cached != null && !cached.isRecycled) return cached to true
            val decoded = decodeFile(userFile, targetWidthPx, targetHeightPx)
            if (decoded != null) {
                cache.put(key, decoded)
                return decoded to true
            }
            // A corrupt user file falls through to the bundled asset
            // below instead of failing the whole panel.
        }
        val assetPath = entry?.pathFor(side) ?: return null
        val key = "asset:$assetPath:$targetWidthPx x$targetHeightPx"
        val cached = cache.get(key)
        if (cached != null && !cached.isRecycled) return cached to false
        val decoded = decodeAsset(assetPath, targetWidthPx, targetHeightPx) ?: return null
        cache.put(key, decoded)
        return decoded to false
    }

    private fun decodeAsset(assetPath: String, targetWidthPx: Int, targetHeightPx: Int): Bitmap? {
        return runCatching {
            val source = ImageDecoder.createSource(appContext.assets, assetPath)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val (w, h) = DeviceArtMath.targetSize(info.size.width, info.size.height, targetWidthPx, targetHeightPx)
                decoder.setTargetSize(w, h)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    }

    private fun decodeFile(file: File, targetWidthPx: Int, targetHeightPx: Int): Bitmap? {
        return runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val (w, h) = DeviceArtMath.targetSize(info.size.width, info.size.height, targetWidthPx, targetHeightPx)
                decoder.setTargetSize(w, h)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    }
}
