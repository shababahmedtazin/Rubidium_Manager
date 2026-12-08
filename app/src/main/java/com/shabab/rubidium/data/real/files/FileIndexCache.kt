package com.shabab.rubidium.data.real.files

import android.content.Context
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.StorageVolume
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * W8.1 — cold-start snapshot of the file index.
 *
 * The index is derived data (a rebuild always reproduces it), so it lives
 * in a plain JSON file under cacheDir, not in Room: written atomically
 * (temp + rename) after every rebuild, read on cold start so the Files
 * tab shows cached numbers instantly and refreshes in the background
 * (stale-while-revalidate). Text content is cached only when it fits
 * [FileIndexMath.MAX_CACHED_TEXT_BYTES]; larger texts re-read on the
 * background rebuild, and the viewer can always load them on demand.
 */
class FileIndexCache(context: Context) {

    private val cacheFile = File(context.cacheDir, "file_index_cache.json")
    private val tempFile = File(context.cacheDir, "file_index_cache.json.tmp")

    fun load(): List<FileNode>? = runCatching {
        if (!cacheFile.exists() || cacheFile.length() == 0L) return null
        val arr = JSONArray(cacheFile.readText())
        val out = ArrayList<FileNode>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val volume = runCatching { StorageVolume.valueOf(o.optString("volume", "INTERNAL")) }
                .getOrDefault(StorageVolume.INTERNAL)
            val type = runCatching { FileType.valueOf(o.optString("type", "OTHER")) }
                .getOrDefault(FileType.OTHER)
            out += FileNode(
                id = o.optString("id"),
                volume = volume,
                parentId = o.optString("parentId").takeIf { it.isNotEmpty() },
                name = o.optString("name"),
                path = o.optString("path"),
                type = type,
                sizeBytes = o.optLong("sizeBytes"),
                modifiedMillis = o.optLong("modifiedMillis"),
                permissions = o.optString("permissions", "-rw-r--r--"),
                mimeType = o.optString("mimeType", "application/octet-stream"),
                isTextReadable = o.optBoolean("isTextReadable"),
                textContent = o.optString("textContent").takeIf { it.isNotEmpty() },
                thumbnailSeed = o.optInt("thumbnailSeed"),
                duplicateGroupId = o.optString("duplicateGroupId").takeIf { it.isNotEmpty() },
                folderQualityRank = o.optInt("folderQualityRank"),
                ownerUid = if (o.has("ownerUid")) o.optInt("ownerUid") else null
            )
        }
        out
    }.getOrNull()

    fun save(nodes: List<FileNode>) {
        runCatching {
            val arr = JSONArray()
            for (n in nodes) {
                val o = JSONObject()
                o.put("id", n.id)
                o.put("volume", n.volume.name)
                o.put("parentId", n.parentId ?: "")
                o.put("name", n.name)
                o.put("path", n.path)
                o.put("type", n.type.name)
                o.put("sizeBytes", n.sizeBytes)
                o.put("modifiedMillis", n.modifiedMillis)
                o.put("permissions", n.permissions)
                o.put("mimeType", n.mimeType)
                o.put("isTextReadable", n.isTextReadable)
                val text = n.textContent
                if (text != null && text.toByteArray(Charsets.UTF_8).size <= FileIndexMath.MAX_CACHED_TEXT_BYTES) {
                    o.put("textContent", text)
                }
                o.put("thumbnailSeed", n.thumbnailSeed)
                o.put("duplicateGroupId", n.duplicateGroupId ?: "")
                o.put("folderQualityRank", n.folderQualityRank)
                if (n.ownerUid != null) o.put("ownerUid", n.ownerUid)
                arr.put(o)
            }
            tempFile.writeText(arr.toString())
            if (!tempFile.renameTo(cacheFile)) {
                tempFile.delete()
            }
        }
    }

    fun clear() {
        runCatching { cacheFile.delete() }
        runCatching { tempFile.delete() }
    }
}
