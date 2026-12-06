package com.shabab.rubidium.data.real.apps.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Log
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * W10.2 — one backup folder, SAF tree or plain path.
 *
 * Android gives Rubidium two ways to own a backup destination:
 * - a SAF tree Uri (picked with `OpenDocumentTree`, persisted with
 *   `takePersistableUriPermission`) — the normal path, works without
 *   any special access;
 * - a plain directory (only when all-files access is granted).
 *
 * Both speak the same [DestFolder] interface so the engine
 * ([RealBackupRepository]) has one copy path, one hash-verify path
 * and one delete path. No `androidx.documentfile` dependency exists
 * in the build, so the SAF side talks to [DocumentsContract]
 * directly (SDK only).
 *
 * SAF notes (verified against the framework docs, not assumed):
 * - a tree Uri doubles as the root document Uri: children are listed
 *   with `buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)`
 *   and created with `createDocument(resolver, treeUri, mime, name)`;
 * - directories use MIME `vnd.android.document/directory`;
 * - `moveDocument` (API 30+, minSdk here is 31) moves across parents
 *   inside one tree — it is what delete-to-trash uses;
 * - every query is closed in a `use` block and every failure returns
 *   null/false instead of throwing: a revoked tree permission must
 *   surface as "destination unavailable", never a crash.
 */
interface DestFolder {
    /** Room `folderUri`: SAF document Uri string, or plain absolute path. */
    val uriString: String
    val displayName: String
    fun childFolder(name: String): DestFolder?
    fun createChildFolder(name: String): DestFolder?
    fun childExists(name: String): Boolean
    fun listChildFolders(): List<DestFolder>
    fun createFile(name: String, mimeType: String): OutputStream?
    fun openFile(name: String): InputStream?
    fun fileSize(name: String): Long
    fun deleteFile(name: String): Boolean
    fun deleteRecursively(): Boolean
    fun readText(name: String): String?
    fun writeText(name: String, text: String): Boolean
    /** Last-modified millis of a child, or null when unknown. */
    fun childLastModified(name: String): Long?
}

/**
 * Narrow accessors the repository uses for free-space checks without
 * exposing the whole [DestFolder] implementations: a plain folder
 * reports its path; a SAF folder reports its tree Uri.
 */
interface PlainFolderAccess {
    val path: String
}

interface SafFolderAccess {
    val treeUri: Uri
}

/** Resolves the stored destination to a folder, or null when unset. */
fun resolveDestinationFolder(    context: Context,
    state: BackupDestinationStore.DestinationState,
    allFilesAccess: Boolean
): DestFolder? {
    val plain = state.plainPath
    if (plain != null && allFilesAccess) {
        val dir = File(plain)
        if (dir.isDirectory) return PlainFolder(dir)
        // The stored path is gone (folder deleted externally) — fall
        // through to the SAF tree if one is also stored.
    }
    val uriString = state.folderUri ?: return null
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    return SafFolder(context.applicationContext, uri)
}

private const val DIR_MIME = DocumentsContract.Document.MIME_TYPE_DIR
private const val TAG = "BackupFolders"

/** One row of a `buildChildDocumentsUri` query. */
private data class SafChild(
    val documentId: String,
    val displayName: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long
)

private class SafFolder(
    private val context: Context,
    /** The tree Uri (also the root document Uri). */
    override val treeUri: Uri,
    /** This folder's document Uri (== treeUri for the root). */
    private val docUri: Uri,
    override val displayName: String
) : DestFolder, SafFolderAccess {

    constructor(context: Context, treeUri: Uri) : this(
        context,
        treeUri,
        treeUri,
        DocumentsContract.getTreeDocumentId(treeUri)
            .substringAfterLast(':', treeUri.toString())
    )

    private val resolver: ContentResolver get() = context.contentResolver

    override val uriString: String get() = docUri.toString()

    private fun childrenUri(): Uri {
        val docId = DocumentsContract.getDocumentId(docUri)
        return DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
    }

    private fun listChildren(): List<SafChild> {
        val out = mutableListOf<SafChild>()
        val uri = runCatching { childrenUri() }.getOrNull() ?: return out
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        runCatching {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx =
                    cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx =
                    cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx =
                    cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    if (id.isNullOrBlank() || name.isNullOrBlank()) continue
                    out += SafChild(
                        documentId = id,
                        displayName = name,
                        mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else "",
                        size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L,
                        lastModified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    )
                }
            }
        }.onFailure { Log.w(TAG, "SAF list children failed for $docUri", it) }
        return out
    }

    private fun childDocUri(child: SafChild): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, child.documentId)

    override fun childFolder(name: String): DestFolder? {
        val child = listChildren().firstOrNull {
            it.displayName == name && it.mimeType == DIR_MIME
        } ?: return null
        return SafFolder(context, treeUri, childDocUri(child), child.displayName)
    }

    override fun createChildFolder(name: String): DestFolder? {
        val created = runCatching {
            DocumentsContract.createDocument(resolver, docUri, DIR_MIME, name)
        }.getOrNull() ?: return null
        return SafFolder(context, treeUri, created, name)
    }

    override fun childExists(name: String): Boolean =
        listChildren().any { it.displayName == name }

    override fun listChildFolders(): List<DestFolder> =
        listChildren().filter { it.mimeType == DIR_MIME }
            .map { SafFolder(context, treeUri, childDocUri(it), it.displayName) }

    override fun createFile(name: String, mimeType: String): OutputStream? {
        val created = runCatching {
            DocumentsContract.createDocument(resolver, docUri, mimeType, name)
        }.getOrNull() ?: return null
        return runCatching { resolver.openOutputStream(created, "w") }.getOrNull()
    }

    override fun openFile(name: String): InputStream? {
        val child = listChildren().firstOrNull {
            it.displayName == name && it.mimeType != DIR_MIME
        } ?: return null
        return runCatching { resolver.openInputStream(childDocUri(child)) }.getOrNull()
    }

    override fun fileSize(name: String): Long =
        listChildren().firstOrNull {
            it.displayName == name && it.mimeType != DIR_MIME
        }?.size ?: -1L

    override fun deleteFile(name: String): Boolean {
        val child = listChildren().firstOrNull { it.displayName == name } ?: return false
        return deleteDoc(childDocUri(child))
    }

    override fun deleteRecursively(): Boolean {
        var ok = true
        for (child in listChildren()) {
            val childUri = childDocUri(child)
            val childOk = if (child.mimeType == DIR_MIME) {
                SafFolder(context, treeUri, childUri, child.displayName).deleteRecursively()
            } else {
                deleteDoc(childUri)
            }
            if (!childOk) ok = false
        }
        return deleteDoc(docUri) && ok
    }

    override fun readText(name: String): String? =
        openFile(name)?.bufferedReader()?.use { it.readText() }

    override fun writeText(name: String, text: String): Boolean {
        // A stale manifest from a previous partial run must not survive:
        // delete first, then create fresh.
        deleteFile(name)
        return runCatching {
            createFile(name, "application/json")?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            } != null
        }.getOrDefault(false)
    }

    override fun childLastModified(name: String): Long? =
        listChildren().firstOrNull { it.displayName == name }
            ?.lastModified?.takeIf { it > 0L }

    private fun deleteDoc(uri: Uri): Boolean =
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            .getOrDefault(false)
}

/** Moves a folder between two parents inside one SAF tree (API 30+). */
fun moveSafFolder(
    context: Context,
    treeUri: Uri,
    sourceDocUri: Uri,
    sourceParentDocUri: Uri,
    targetParentDocUri: Uri
): Uri? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    return runCatching {
        DocumentsContract.moveDocument(
            context.contentResolver,
            sourceDocUri,
            sourceParentDocUri,
            targetParentDocUri
        )
    }.onFailure { Log.w(TAG, "SAF moveDocument failed", it) }.getOrNull()
}

private class PlainFolder(private val dir: File) : DestFolder, PlainFolderAccess {
    override val path: String get() = dir.absolutePath
    override val uriString: String get() = dir.absolutePath
    override val displayName: String get() = dir.name

    override fun childFolder(name: String): DestFolder? {
        val child = File(dir, name)
        return if (child.isDirectory) PlainFolder(child) else null
    }

    override fun createChildFolder(name: String): DestFolder? {
        val child = File(dir, name)
        return if (child.mkdirs() || child.isDirectory) PlainFolder(child) else null
    }

    override fun childExists(name: String): Boolean = File(dir, name).exists()

    override fun listChildFolders(): List<DestFolder> =
        dir.listFiles()?.filter { it.isDirectory }?.map { PlainFolder(it) }.orEmpty()

    override fun createFile(name: String, mimeType: String): OutputStream? =
        runCatching { File(dir, name).outputStream() }.getOrNull()

    override fun openFile(name: String): InputStream? {
        val file = File(dir, name)
        return if (file.isFile) runCatching { file.inputStream() }.getOrNull() else null
    }

    override fun fileSize(name: String): Long {
        val file = File(dir, name)
        return if (file.isFile) file.length() else -1L
    }

    override fun deleteFile(name: String): Boolean =
        runCatching { File(dir, name).delete() }.getOrDefault(false)

    override fun deleteRecursively(): Boolean =
        runCatching { dir.deleteRecursively() }.getOrDefault(false)

    override fun readText(name: String): String? {
        val file = File(dir, name)
        return if (file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null
    }

    override fun writeText(name: String, text: String): Boolean =
        runCatching { File(dir, name).writeText(text, Charsets.UTF_8); true }
            .getOrDefault(false)

    override fun childLastModified(name: String): Long? {
        val file = File(dir, name)
        return if (file.exists()) file.lastModified().takeIf { it > 0L } else null
    }
}
