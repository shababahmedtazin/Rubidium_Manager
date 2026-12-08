package com.shabab.rubidium.data.real.files

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.system.Os
import android.webkit.MimeTypeMap
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.StorageVolume
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.yield
import java.util.ArrayDeque

/**
 * W8.1 — builds the real [FileNode] index the Files UI consumes.
 *
 * Two modes, chosen by [scan]:
 * - **All-files access granted:** a filesystem walk of internal storage
 *   (+ the removable volume when mounted). Directories are real nodes, so
 *   the browser, breadcrumbs, categories, recents and duplicates all work
 *   from one list — exactly what the fake's tree pretended to be.
 * - **No all-files access:** MediaStore-scoped rows only (what the app
 *   can see with READ_MEDIA_*). Folder nodes are derived from
 *   RELATIVE_PATH; the result is marked Limited and the browser stays
 *   read-only (the UI already has that state).
 *
 * Never invents: a directory that cannot be listed is skipped silently
 * (its children are simply absent, not fabricated); sizes and mtimes
 * come from the filesystem; text content is read only for text files
 * (first 2 MB, prompt W8.2 §8).
 */
class FileIndexScanner(private val context: Context) {

    data class ScanOutcome(
        val nodes: List<FileNode>,
        val filesSeen: Int,
        val dirsSeen: Int,
        /** True when the index is MediaStore-scoped (no all-files access). */
        val limited: Boolean
    )

    /** Well-known folders the UI addresses by fixed id (see FilesViewModel). */
    companion object {
        fun wellKnownIdFor(absolutePath: String, internalRoot: String): String? {
            val rel = absolutePath.removePrefix(internalRoot).trimStart('/')
            return when (rel) {
                "" -> "root_internal"
                "Download" -> "dir_dl"
                "Documents" -> "dir_docs"
                "DCIM/Camera" -> "dir_cam"
                "DCIM/Screenshots" -> "dir_shots"
                "DCIM" -> "dir_dcim"
                "Pictures" -> "dir_pics"
                "Music" -> "dir_music"
                "Movies" -> "dir_movies"
                else -> null
            }
        }

        fun nodeIdFor(path: String, internalRoot: String, sdRoot: String?): String {
            wellKnownIdFor(path, internalRoot)?.let { return it }
            if (sdRoot != null && path == sdRoot) return "root_sd"
            return path
        }
    }

    private val appContext = context.applicationContext
    private val internalRoot: String =
        Environment.getExternalStorageDirectory().absolutePath

    suspend fun scan(allFilesGranted: Boolean, sdRoot: String?): ScanOutcome {
        return if (allFilesGranted) {
            scanWalk(sdRoot)
        } else {
            scanMediaStore(sdRoot)
        }
    }

    /**
     * Re-indexes one pasted/moved subtree (a file, or a folder with its
     * whole contents) so the repository can merge it into the list
     * without a full rebuild. Node ids are absolute paths (the pasted
     * root is never one of the hardcoded folders); the root's parentId
     * is the caller's [parentId].
     */
    suspend fun scanSubtree(root: File, parentId: String, volume: StorageVolume): List<FileNode> {
        val out = mutableListOf<FileNode>()
        if (root.isFile) {
            out += fileNode(root, parentId, volume)
            return out
        }
        if (!root.isDirectory) return out
        val rootId = root.absolutePath
        out += dirNode(root, parentId, volume, rootId)
        val queue = ArrayDeque<Pair<File, String>>()
        queue.add(root to rootId)
        val visitedCanonical = mutableSetOf<String>()
        while (queue.isNotEmpty()) {
            yield()
            val (dir, dirId) = queue.removeFirst()
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: continue
            if (!visitedCanonical.add(canonical)) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            val sorted = children.sortedWith(
                compareByDescending<File> { it.isDirectory }
                    .then(Comparator { a, b -> FileIndexMath.naturalCompare(a.name, b.name) })
            )
            for (child in sorted) {
                if (child.isDirectory) {
                    if (FileIndexMath.isSkippedDir(child.name)) continue
                    if (isSymlink(child)) continue
                    out += dirNode(child, dirId, volume, child.absolutePath)
                    queue.add(child to child.absolutePath)
                } else if (child.isFile) {
                    out += fileNode(child, dirId, volume)
                }
            }
        }
        return out
    }

    // ---------------------------------------------------------------- walk

    private suspend fun scanWalk(sdRoot: String?): ScanOutcome {
        val nodes = mutableListOf<FileNode>()
        var filesSeen = 0
        var dirsSeen = 0
        var emitted = 0

        val roots = listOfNotNull(
            File(internalRoot) to StorageVolume.INTERNAL,
            sdRoot?.let { File(it) to StorageVolume.SD_CARD }
        )
        for ((root, volume) in roots) {
            if (!root.isDirectory || !root.canRead()) continue
            val visitedCanonical = mutableSetOf<String>()
            val queue = ArrayDeque<Triple<File, String?, StorageVolume>>()
            val rootId = nodeIdFor(root.absolutePath, internalRoot, sdRoot)
            nodes += dirNode(root, null, volume, rootId)
            dirsSeen++
            queue.add(Triple(root, rootId, volume))
            while (queue.isNotEmpty()) {
                yield()
                val (dir, parentId, vol) = queue.removeFirst()
                val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: continue
                if (!visitedCanonical.add(canonical)) continue
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                // Directories first (stable order), natural-sorted within each group.
                val sorted = children.sortedWith(
                    compareByDescending<File> { it.isDirectory }
                        .then(Comparator { a, b -> FileIndexMath.naturalCompare(a.name, b.name) })
                )
                for (child in sorted) {
                    if (child.isDirectory) {
                        if (FileIndexMath.isSkippedDir(child.name)) continue
                        if (isSymlink(child)) continue
                        val childId = nodeIdFor(child.absolutePath, internalRoot, sdRoot)
                        nodes += dirNode(child, parentId, vol, childId)
                        dirsSeen++
                        queue.add(Triple(child, childId, vol))
                    } else if (child.isFile) {
                        nodes += fileNode(child, parentId, vol)
                        filesSeen++
                    }
                    if (++emitted % 2000 == 0) yield()
                }
            }
        }
        return ScanOutcome(nodes, filesSeen, dirsSeen, limited = false)
    }

    private fun isSymlink(file: File): Boolean = runCatching {
        file.canonicalPath != file.absolutePath
    }.getOrDefault(false)

    private fun dirNode(dir: File, parentId: String?, volume: StorageVolume, id: String): FileNode {
        val stat = runCatching { Os.stat(dir.absolutePath) }.getOrNull()
        val mode = stat?.st_mode
        return FileNode(
            id = id,
            volume = volume,
            parentId = parentId,
            name = dir.name.ifEmpty { volume.label },
            path = dir.absolutePath,
            type = FileType.FOLDER,
            sizeBytes = 0L,
            modifiedMillis = dir.lastModified(),
            permissions = FileIndexMath.formatPermissions(mode) ?: "drwxr-xr-x",
            mimeType = "inode/directory",
            folderQualityRank = FileIndexMath.folderScore(dir.absolutePath),
            ownerUid = stat?.st_uid
        )
    }

    private fun fileNode(file: File, parentId: String?, volume: StorageVolume): FileNode {
        val name = file.name
        val ext = FileIndexMath.extensionOf(name)
        val type = FileIndexMath.classifyByExtension(name)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: mimeFallback(type)
        val stat = runCatching { Os.stat(file.absolutePath) }.getOrNull()
        val mode = stat?.st_mode
        val isText = FileIndexMath.isTextFile(name)
        val text = if (isText) readTextHead(file) else null
        return FileNode(
            id = file.absolutePath,
            volume = volume,
            parentId = parentId,
            name = name,
            path = file.absolutePath,
            type = type,
            sizeBytes = file.length(),
            modifiedMillis = file.lastModified(),
            permissions = FileIndexMath.formatPermissions(mode) ?: "-rw-r--r--",
            mimeType = mime,
            isTextReadable = isText,
            textContent = text,
            thumbnailSeed = file.absolutePath.hashCode(),
            folderQualityRank = FileIndexMath.folderScore(
                file.parent ?: internalRoot
            ),
            ownerUid = stat?.st_uid
        )
    }

    private fun mimeFallback(type: FileType): String = when (type) {
        FileType.IMAGE -> "image/*"
        FileType.VIDEO -> "video/*"
        FileType.AUDIO -> "audio/*"
        FileType.DOCUMENT -> "application/octet-stream"
        FileType.ARCHIVE -> "application/octet-stream"
        FileType.APK -> "application/vnd.android.package-archive"
        else -> "application/octet-stream"
    }

    /** First [FileIndexMath.MAX_TEXT_BYTES] of a text file, lossy UTF-8. */
    private fun readTextHead(file: File): String? = runCatching {
        if (file.length() <= 0L) return ""
        FileInputStream(file).use { input ->
            val cap = FileIndexMath.MAX_TEXT_BYTES.toInt()
            val buf = ByteArray(minOf(file.length(), cap.toLong()).toInt())
            var read = 0
            while (read < buf.size) {
                val n = input.read(buf, read, buf.size - read)
                if (n <= 0) break
                read += n
            }
            String(buf, 0, read, StandardCharsets.UTF_8)
        }
    }.getOrNull()

    /** Reads the first [FileIndexMath.MAX_TEXT_BYTES] of any path (viewer on-demand). */
    fun readTextContent(path: String): String? {
        val file = File(path)
        if (!file.isFile || !file.canRead()) return null
        return readTextHead(file)
    }

    // ------------------------------------------------------- MediaStore mode

    private suspend fun scanMediaStore(sdRoot: String?): ScanOutcome {
        val nodes = mutableListOf<FileNode>()
        val seenIds = mutableSetOf<String>()
        val dirIds = mutableMapOf<String, String>()
        var filesSeen = 0

        // Well-known folder shells, so quick access still navigates.
        val rootId = "root_internal"
        nodes += FileNode(
            id = rootId, volume = StorageVolume.INTERNAL, parentId = null,
            name = "Internal", path = internalRoot, type = FileType.FOLDER,
            sizeBytes = 0L, modifiedMillis = 0L,
            permissions = "drwxr-xr-x", mimeType = "inode/directory"
        )
        if (sdRoot != null) {
            nodes += FileNode(
                id = "root_sd", volume = StorageVolume.SD_CARD, parentId = null,
                name = "SD Card", path = sdRoot, type = FileType.FOLDER,
                sizeBytes = 0L, modifiedMillis = 0L,
                permissions = "drwxr-xr-x", mimeType = "inode/directory"
            )
        }
        fun dirIdFor(relativePath: String): String {
            val rel = relativePath.trimEnd('/')
            val fixed = when (rel) {
                "Download" -> "dir_dl"
                "Documents" -> "dir_docs"
                "DCIM/Camera" -> "dir_cam"
                "DCIM/Screenshots" -> "dir_shots"
                "DCIM" -> "dir_dcim"
                "Pictures" -> "dir_pics"
                "Music" -> "dir_music"
                "Movies" -> "dir_movies"
                else -> null
            }
            if (fixed != null) {
                if (dirIds.putIfAbsent(rel, fixed) == null) {
                    nodes += FileNode(
                        id = fixed, volume = StorageVolume.INTERNAL, parentId = rootId,
                        name = rel.substringAfterLast('/'), path = "$internalRoot/$rel",
                        type = FileType.FOLDER, sizeBytes = 0L, modifiedMillis = 0L,
                        permissions = "drwxr-xr-x", mimeType = "inode/directory",
                        folderQualityRank = FileIndexMath.folderScore("$internalRoot/$rel")
                    )
                }
                return fixed
            }
            return dirIds.getOrPut(rel) {
                val id = "mediadir_${rel.hashCode().toString(16)}"
                val parentRel = rel.substringBeforeLast('/', "")
                val parentId = if (parentRel.isEmpty()) rootId else dirIdFor(parentRel)
                nodes += FileNode(
                    id = id, volume = StorageVolume.INTERNAL, parentId = parentId,
                    name = rel.substringAfterLast('/'), path = "$internalRoot/$rel",
                    type = FileType.FOLDER, sizeBytes = 0L, modifiedMillis = 0L,
                    permissions = "drwxr-xr-x", mimeType = "inode/directory",
                    folderQualityRank = FileIndexMath.folderScore("$internalRoot/$rel")
                )
                id
            }
        }

        val resolver = appContext.contentResolver
        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Files.getContentUri("external")
        )
        for (collection in collections) {
            yield()
            val args = Bundle().apply {
                putInt(
                    MediaStore.QUERY_ARG_MATCH_TRASHED,
                    MediaStore.MATCH_EXCLUDE
                )
                putStringArray(
                    ContentResolver.QUERY_ARG_SORT_COLUMNS,
                    arrayOf(MediaStore.MediaColumns.DATE_MODIFIED)
                )
                putInt(
                    ContentResolver.QUERY_ARG_SORT_DIRECTION,
                    ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                )
            }
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.RELATIVE_PATH
            )
            val cursor = runCatching { resolver.query(collection, projection, args, null) }
                .getOrNull() ?: continue
            cursor.use {
                val idIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val mimeIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val dateIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val relIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                var row = 0
                while (it.moveToNext()) {
                    val id = it.getLong(idIdx)
                    val name = it.getString(nameIdx) ?: continue
                    val size = it.getLong(sizeIdx)
                    val mime = it.getString(mimeIdx)
                    val dateMod = it.getLong(dateIdx) * 1000L
                    val relPath = it.getString(relIdx).orEmpty()
                    val uri: Uri = ContentUris.withAppendedId(collection, id)
                    val type = FileIndexMath.classifyByMime(mime, name)
                    // Files collection repeats media rows; dedupe by content URI.
                    val nodeId = uri.toString()
                    if (!seenIds.add(nodeId)) continue
                    val parentId = if (relPath.isBlank()) rootId else dirIdFor(relPath)
                    val displayPath = "$internalRoot/$relPath$name"
                    nodes += FileNode(
                        id = nodeId,
                        volume = StorageVolume.INTERNAL,
                        parentId = parentId,
                        name = name,
                        path = displayPath,
                        type = type,
                        sizeBytes = size.coerceAtLeast(0L),
                        modifiedMillis = dateMod,
                        permissions = "-rw-r--r--",
                        mimeType = mime ?: mimeFallback(type),
                        isTextReadable = FileIndexMath.isTextFile(name),
                        thumbnailSeed = nodeId.hashCode(),
                        folderQualityRank = FileIndexMath.folderScore(displayPath)
                    )
                    filesSeen++
                    if (++row % 2000 == 0) yield()
                }
            }
        }
        return ScanOutcome(nodes, filesSeen, dirsSeen = dirIds.size + 1, limited = true)
    }
}
