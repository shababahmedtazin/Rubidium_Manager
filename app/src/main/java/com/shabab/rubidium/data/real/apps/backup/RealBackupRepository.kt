package com.shabab.rubidium.data.real.apps.backup

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.util.Log
import androidx.core.content.FileProvider
import com.shabab.rubidium.data.local.BackupIndexEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.ApkSharePreparation
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupDestination
import com.shabab.rubidium.data.model.BackupDestinationState
import com.shabab.rubidium.data.model.BackupUndoToken
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.apps.ApkInstaller
import com.shabab.rubidium.data.real.apps.ApkShareName
import com.shabab.rubidium.data.real.apps.ApkSignatureSchemes
import com.shabab.rubidium.data.real.apps.CertificateInfo
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlin.math.abs

/**
 * W10.2 — real app backup & restore (APK only).
 *
 * Replaces the FakeAppRepository backup delegation in
 * [com.shabab.rubidium.data.real.apps.RealAppRepository]. Android
 * does not let one app read another app's data, so this backs up
 * APKs only — base.apk + split APKs from
 * `ApplicationInfo.sourceDir` / `splitSourceDirs`, which are
 * world-readable — plus a manifest.json with per-file SHA-256 hashes.
 * No app data, no OBB, no cloud upload (out of scope).
 *
 * Layout per app (spec §2):
 * `<dest>/<label>_<pkg>_<versionName>(<versionCode>)/` with
 * `base.apk`, `split_*.apk` (when "APK + splits"), `manifest.json`.
 * The manifest is written LAST, after every APK is copied and its
 * hash re-verified by reading the destination file back — so a
 * folder with a manifest is complete and a folder without one is a
 * partial/cancelled run that the next refresh deletes.
 *
 * Cancellation: the copy loop checks `ensureActive()` per chunk; a
 * cancelled run deletes the partial folder it was writing, so
 * acceptance check 2 ("cancel mid-way leaves no partial folder")
 * holds even when the worker is killed between apps (the next
 * refresh also sweeps manifest-less folders).
 *
 * Delete honours the UI's Undo contract: the folder is moved to
 * `<dest>/.rubidium-trash/` (SAF `moveDocument`, plain `renameTo`,
 * copy+delete fallback) and the Room row is removed; Undo moves it
 * back and re-inserts the row. Trash folders older than 30 days are
 * purged on the next refresh. If the process dies before Undo, the
 * folder stays in `.rubidium-trash` (recoverable by hand, never
 * silently re-listed — the rescan skips the trash dir).
 */
class RealBackupRepository(
    context: Context,
    private val database: RubidiumDatabase,
    private val apkInstaller: ApkInstaller = ApkInstaller(context.applicationContext)
) {
    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val store = BackupDestinationStore(appContext)
    private val permissionManager =
        com.shabab.rubidium.data.PermissionManager(appContext)

    private val refreshMutex = Mutex()
    private val backupsState =
        MutableStateFlow<ResourceState<List<AppBackupRecord>>>(ResourceState.Loading)

    /** In-memory delete-undo tokens (same shape as the Fake's map). */
    private data class TrashEntry(val trashFolderUri: String, val entity: BackupIndexEntity)
    private val trashTokens = mutableMapOf<String, TrashEntry>()

    // -- App info -------------------------------------------------------------

    /**
     * Everything a backup needs about one installed app, read fresh
     * from PackageManager (never from a cached list record — the
     * source paths and the signer must be current at backup time).
     */
    data class BackupAppInfo(
        val packageName: String,
        val label: String,
        val versionName: String,
        val versionCode: Int,
        val lastUpdateTimeMs: Long,
        val minSdk: Int,
        val targetSdk: Int,
        val sourceDir: String,
        val splitSourceDirs: List<String>,
        val installerPackage: String,
        /** Plain lower-case hex SHA-256 of the first signer cert ("" = unknown). */
        val signerSha256: String,
        val abiList: List<String>
    ) {
        val sourcePaths: List<String>
            get() = listOf(sourceDir) + splitSourceDirs
    }

    fun loadBackupAppInfo(packageName: String): BackupAppInfo? {
        val info = getPackageInfoDetail(packageName) ?: return null
        val appInfo = info.applicationInfo ?: return null
        return toBackupAppInfo(info, appInfo)
    }

    fun listUserBackupApps(): List<BackupAppInfo> {
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())
        return packages.mapNotNull { info ->
            val appInfo = info.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            if (isSystem) return@mapNotNull null
            // Detail flags (signer + ABIs) need a second load per app;
            // listUserBackupApps is called by the auto-backup worker,
            // not by the UI list, so the cost is acceptable there.
            runCatching { toBackupAppInfo(getPackageInfoDetail(info.packageName) ?: info, appInfo) }
                .getOrNull()
        }
    }

    private fun getPackageInfoDetail(packageName: String): PackageInfo? = runCatching {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            0
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
    }.getOrNull()

    private fun toBackupAppInfo(info: PackageInfo, appInfo: ApplicationInfo): BackupAppInfo {
        val label = runCatching { appInfo.loadLabel(pm).toString() }
            .getOrDefault(info.packageName)
        val installer = runCatching {
            pm.getInstallSourceInfo(info.packageName).installingPackageName
        }.getOrNull().orEmpty()
        val signer = runCatching {
            val der = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return@runCatching ""
            val cert = CertificateInfo.parseX509Certificate(der) ?: return@runCatching ""
            CertificateInfo.details(cert).sha256Fingerprint
                .filter { it.isLetterOrDigit() }.lowercase()
        }.getOrDefault("")
        val paths = listOfNotNull(appInfo.sourceDir) + (appInfo.splitSourceDirs?.toList().orEmpty())
        val abis = runCatching {
            ApkSignatureSchemes.scanNativeLibraries(paths).abis
        }.getOrDefault(emptyList())
        return BackupAppInfo(
            packageName = info.packageName,
            label = label,
            versionName = info.versionName ?: "—",
            versionCode = info.longVersionCode.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            lastUpdateTimeMs = info.lastUpdateTime,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            sourceDir = appInfo.sourceDir ?: "",
            splitSourceDirs = appInfo.splitSourceDirs?.toList().orEmpty(),
            installerPackage = installer,
            signerSha256 = signer,
            abiList = abis
        )
    }

    // -- Destination ----------------------------------------------------------

    fun observeDestination(): Flow<BackupDestinationState> =
        store.observeDestination().map { dest ->
            BackupDestinationState(
                folderUri = dest.folderUri,
                folderName = dest.folderName,
                plainPath = dest.plainPath,
                includeSplits = dest.includeSplits
            )
        }

    suspend fun setBackupFolder(folderUri: String, folderName: String): Result<String> =
        runCatching {
            store.saveFolder(folderUri, folderName)
            validateDestination().getOrThrow()
        }

    /** Writable check (spec §1): create + delete a temp file in the folder. */
    suspend fun validateDestination(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val state = store.readDestinationOnce()
            val folder = resolveDestinationFolder(
                appContext,
                state,
                permissionManager.isSpecialAccessGranted(
                    com.shabab.rubidium.data.model.AppPermissionKind.ALL_FILES
                )
            ) ?: throw IllegalStateException("Choose a backup folder first")
            val probeName = ".rubidium-write-test"
            folder.deleteFile(probeName)
            val created = folder.createFile(probeName, "application/octet-stream")
                ?: throw IllegalStateException(
                    "Could not write to ${state.folderName ?: state.plainPath ?: "the backup folder"}"
                )
            created.close()
            if (!folder.deleteFile(probeName)) {
                Log.w(TAG, "Write-test file could not be deleted in backup folder")
            }
            state.folderName ?: state.plainPath?.substringAfterLast('/') ?: "Backup folder"
        }
    }

    private suspend fun resolveTargetSuspend(): DestFolder? {
        val state = store.readDestinationOnce()
        return resolveDestinationFolder(
            appContext,
            state,
            permissionManager.isSpecialAccessGranted(
                com.shabab.rubidium.data.model.AppPermissionKind.ALL_FILES
            )
        )
    }

    /** Free bytes on the destination volume, or null when unresolvable. */
    private fun freeBytesFor(folder: DestFolder): Long? = runCatching {
        when (folder) {
            is PlainFolderAccess -> StatFs(folder.path).availableBytes
            is SafFolderAccess -> {
                // SAF: resolve the tree's storage volume (API 30+) and
                // stat its directory. Any step may fail — null means
                // "unknown", and the copy proceeds (it still fails
                // honestly if the disk fills).
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
                val manager =
                    appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager
                val volume = manager.getStorageVolume(folder.treeUri) ?: return null
                @Suppress("DEPRECATION")
                val dir = volume.directory ?: return null
                StatFs(dir.path).availableBytes
            }
            else -> null
        }
    }.getOrNull()

    // -- Backup execution (spec §2–§3) ---------------------------------------

    data class BackupProgress(
        val currentAppName: String,
        val completed: Int,
        val total: Int,
        val bytesCopied: Long,
        val bytesTotal: Long
    )

    data class BackupRunResult(
        val succeeded: Int,
        /** "Label — reason" per failed app. */
        val failed: List<String>
    )

    /**
     * Backs up [apps] in order. Per app: free-space precheck, unique
     * folder, copy base (+ splits) with size + SHA-256 verification
     * (destination re-read), manifest last, Room insert. A failed app
     * never aborts the run — it is recorded in [BackupRunResult.failed]
     * and the next app starts. Cancellation deletes the partial folder
     * of the app in progress and rethrows.
     */
    suspend fun backupApps(
        apps: List<BackupAppInfo>,
        includeSplits: Boolean,
        onProgress: suspend (BackupProgress) -> Unit = {}
    ): BackupRunResult = withContext(Dispatchers.IO) {
        val root = resolveTargetSuspend()
            ?: return@withContext BackupRunResult(
                0,
                apps.map { "${it.label} — no backup folder chosen" }
            )
        var succeeded = 0
        val failed = mutableListOf<String>()
        var bytesCopiedTotal = 0L
        val bytesTotal = apps.sumOf { app ->
            app.sourcePaths
                .filterIndexed { idx, _ -> idx == 0 || includeSplits }
                .sumOf { runCatching { File(it).length() }.getOrDefault(0L) }
        }
        for ((index, app) in apps.withIndex()) {
            try {
                ensureActive()
                val copied = backupOneApp(root, app, includeSplits)
                if (copied >= 0L) {
                    bytesCopiedTotal += copied
                    succeeded++
                } else {
                    failed += "${app.label} — copy failed"
                }
                onProgress(
                    BackupProgress(
                        currentAppName = app.label,
                        completed = index + 1,
                        total = apps.size,
                        bytesCopied = bytesCopiedTotal,
                        bytesTotal = bytesTotal
                    )
                )
            } catch (e: CancellationException) {
                // The partial folder of the app in progress is deleted
                // by backupOneApp's own finally; rethrow so the worker
                // / flow reports the cancellation instead of a result.
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Backup failed for ${app.packageName}", e)
                failed += "${app.label} — ${e.message ?: "backup failed"}"
                onProgress(
                    BackupProgress(
                        currentAppName = app.label,
                        completed = index + 1,
                        total = apps.size,
                        bytesCopied = bytesCopiedTotal,
                        bytesTotal = bytesTotal
                    )
                )
            }
        }
        refreshBackups()
        BackupRunResult(succeeded, failed)
    }

    /**
     * One app. Returns the copied APK bytes, or -1 on failure (the
     * partial folder is deleted in that case). Throws
     * CancellationException unchanged (partial folder deleted too).
     */
    private suspend fun backupOneApp(
        root: DestFolder,
        app: BackupAppInfo,
        includeSplits: Boolean
    ): Long {
        val sources = mutableListOf<Pair<String, File>>()
        val baseFile = File(app.sourceDir)
        if (!baseFile.isFile || !baseFile.canRead()) {
            throw IllegalStateException("Base APK is not readable")
        }
        sources += "base.apk" to baseFile
        if (includeSplits) {
            for (splitPath in app.splitSourceDirs) {
                val splitFile = File(splitPath)
                if (splitFile.isFile && splitFile.canRead()) {
                    sources += splitFile.name to splitFile
                } else {
                    Log.w(TAG, "Skipping unreadable split $splitPath for ${app.packageName}")
                }
            }
        }
        val requiredBytes = sources.sumOf { (_, file) -> file.length() }
        val freeBytes = freeBytesFor(root)
        if (!BackupMath.hasEnoughFreeSpace(freeBytes, requiredBytes)) {
            throw IllegalStateException(
                "Not enough free space in the backup folder " +
                    "(needs ${requiredBytes / (1024 * 1024)} MB)"
            )
        }
        val baseName = BackupMath.backupFolderName(
            app.label, app.packageName, app.versionName, app.versionCode
        )
        val folderName = BackupMath.uniqueFolderName(baseName) { root.childExists(it) }
        val folder = root.createChildFolder(folderName)
            ?: throw IllegalStateException("Could not create backup folder $folderName")
        try {
            val hashes = mutableMapOf<String, String>()
            var copiedBytes = 0L
            for ((destName, source) in sources) {
                // Plain suspend fun (no CoroutineScope receiver), so
                // the bare ensureActive() that works inside withContext
                // does not resolve here — read the context explicitly.
                currentCoroutineContext().ensureActive()
                val hash = copyAndVerify(folder, destName, source)
                    ?: throw IllegalStateException("Verification failed for $destName")
                hashes[destName] = hash
                copiedBytes += source.length()
            }
            val splitNames = sources.drop(1).map { it.first }
            val manifest = BackupManifest(
                packageName = app.packageName,
                label = app.label,
                versionName = app.versionName,
                versionCode = app.versionCode,
                minSdk = app.minSdk,
                targetSdk = app.targetSdk,
                signerSha256 = app.signerSha256,
                sizeBytes = copiedBytes,
                createdAtMs = System.currentTimeMillis(),
                splitNames = splitNames,
                installerAtBackup = app.installerPackage,
                abiList = app.abiList,
                hashes = hashes
            )
            if (!folder.writeText(MANIFEST_NAME, manifest.toJson())) {
                throw IllegalStateException("Could not write manifest.json")
            }
            // Same version re-backed-up: drop the old folder + row so
            // one package+version never owns two folders.
            val dao = database.backupIndexDao()
            val previous = dao.forPackage(app.packageName)
                .filter { it.versionCode == app.versionCode && it.folderUri != folder.uriString }
            for (old in previous) {
                deleteFolderByUri(old.folderUri)
                dao.deleteById(old.id)
            }
            dao.deleteByPackageAndVersion(app.packageName, app.versionCode)
            dao.insert(
                BackupIndexEntity(
                    pkg = app.packageName,
                    label = app.label,
                    versionName = app.versionName,
                    versionCode = app.versionCode,
                    sizeBytes = copiedBytes,
                    createdAt = manifest.createdAtMs,
                    folderUri = folder.uriString,
                    folderName = folderName,
                    hasSplits = splitNames.isNotEmpty()
                )
            )
            return copiedBytes
        } catch (e: CancellationException) {
            runCatching { folder.deleteRecursively() }
            throw e
        } catch (e: Exception) {
            runCatching { folder.deleteRecursively() }
            throw e
        }
    }

    /**
     * Copies one APK and verifies it: size match + SHA-256 of the
     * destination file (re-read) equals the SHA-256 of the source
     * bytes (digested during the copy). Returns the hash, or null on
     * any mismatch / IO failure (the caller deletes the folder).
     */
    private fun copyAndVerify(folder: DestFolder, destName: String, source: File): String? {
        val sourceDigest = java.security.MessageDigest.getInstance("SHA-256")
        val out = folder.createFile(destName, APK_MIME) ?: return null
        try {
            FileInputStream(source).use { input ->
                out.use { output ->
                    val buffer = ByteArray(BackupMath.COPY_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        sourceDigest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Copy failed for $destName", e)
            folder.deleteFile(destName)
            return null
        }
        val sourceHash = sourceDigest.digest().joinToString("") { "%02x".format(it) }
        val destSize = folder.fileSize(destName)
        if (destSize != source.length()) {
            Log.w(TAG, "Size mismatch for $destName: dest $destSize vs source ${source.length()}")
            folder.deleteFile(destName)
            return null
        }
        val destHash = folder.openFile(destName)?.use { BackupMath.sha256Hex(it) }
        if (destHash == null || destHash != sourceHash) {
            Log.w(TAG, "Hash mismatch for $destName")
            folder.deleteFile(destName)
            return null
        }
        return sourceHash
    }

    // -- Index + rescan (spec §4) ---------------------------------------------

    fun observeBackups(): Flow<ResourceState<List<AppBackupRecord>>> =
        backupsState.asStateFlow().onStart { refreshBackups() }

    suspend fun rescanBackups() {
        refreshBackups()
    }

    /**
     * Merges the Room index with a re-scan of the destination folder
     * (manifest.json per child folder). Dedupe is by
     * package+versionCode ([BackupMath.dedupeBackups]); scanned rows
     * only fill gaps Room does not have (they are upserted, so a later
     * auto-backup change check sees them). Manifest-less child folders
     * are partial/cancelled runs and are deleted. Room rows whose
     * folder is confirmed gone (and lives under the current
     * destination) are dropped. Trash older than 30 days is purged.
     */
    suspend fun refreshBackups() {
        refreshMutex.withLock {
            val dao = database.backupIndexDao()
            val roomRows = runCatching { dao.all() }.getOrDefault(emptyList())
            val root = runCatching { resolveTargetSuspend() }.getOrNull()
            val scanned = mutableListOf<BackupMath.BackupIndexRow>()
            if (root != null) {
                purgeOldTrash(root)
                for (child in runCatching { root.listChildFolders() }.getOrDefault(emptyList())) {
                    if (child.displayName == TRASH_DIR_NAME) continue
                    val manifestJson = runCatching { child.readText(MANIFEST_NAME) }.getOrNull()
                    val manifest = manifestJson?.let { BackupManifest.parse(it) }
                    if (manifest == null) {
                        // Partial / cancelled run (manifest is written
                        // last) — remove it so it never shows up.
                        runCatching { child.deleteRecursively() }
                        continue
                    }
                    scanned += BackupMath.BackupIndexRow(
                        id = BackupMath.backupRecordId(manifest.packageName, manifest.versionCode),
                        packageName = manifest.packageName,
                        label = manifest.label,
                        versionName = manifest.versionName,
                        versionCode = manifest.versionCode,
                        sizeBytes = manifest.sizeBytes,
                        createdAtMs = manifest.createdAtMs,
                        folderUri = child.uriString,
                        folderName = child.displayName,
                        hasSplits = manifest.hasSplits,
                        folderExists = true
                    )
                }
                // Upsert scanned rows Room does not know yet.
                val knownKeys = roomRows.map { "${it.pkg}|${it.versionCode}" }.toSet()
                for (row in scanned) {
                    if ("${row.packageName}|${row.versionCode}" !in knownKeys) {
                        runCatching {
                            dao.insert(
                                BackupIndexEntity(
                                    pkg = row.packageName,
                                    label = row.label,
                                    versionName = row.versionName,
                                    versionCode = row.versionCode,
                                    sizeBytes = row.sizeBytes,
                                    createdAt = row.createdAtMs,
                                    folderUri = row.folderUri,
                                    folderName = row.folderName,
                                    hasSplits = row.hasSplits
                                )
                            )
                        }
                    }
                }
            }
            val merged = BackupMath.dedupeBackups(
                roomRows.map { entity ->
                    BackupMath.BackupIndexRow(
                        id = BackupMath.backupRecordId(entity.pkg, entity.versionCode),
                        packageName = entity.pkg,
                        label = entity.label,
                        versionName = entity.versionName,
                        versionCode = entity.versionCode,
                        sizeBytes = entity.sizeBytes,
                        createdAtMs = entity.createdAt,
                        folderUri = entity.folderUri,
                        folderName = entity.folderName,
                        hasSplits = entity.hasSplits,
                        folderExists = folderExists(entity.folderUri, root)
                    )
                } + scanned
            )
            // Drop Room rows whose folder is confirmed gone under the
            // current destination (never when there is no destination
            // to check against — that would delete valid rows).
            if (root != null) {
                for (entity in roomRows) {
                    val underCurrent = isUnderDestination(entity.folderUri, root)
                    if (underCurrent && !folderExists(entity.folderUri, root)) {
                        runCatching { dao.deleteById(entity.id) }
                    }
                }
            }
            val visible = merged.filter { it.folderExists || root == null }
            backupsState.value = ResourceState.Success(visible.map { it.toRecord() })
        }
    }

    private fun BackupMath.BackupIndexRow.toRecord(): AppBackupRecord =
        AppBackupRecord(
            id = id,
            appName = label,
            packageName = packageName,
            versionName = versionName,
            sizeBytes = sizeBytes,
            backedUpMillis = createdAtMs,
            includesSplits = hasSplits,
            destination = BackupDestination.INTERNAL,
            hueIndex = abs(packageName.hashCode()) % 6,
            versionCode = versionCode,
            folderUri = folderUri,
            folderName = folderName
        )

    /** True when the folder still exists; unknown (no destination) counts as true. */
    private fun folderExists(folderUri: String, root: DestFolder?): Boolean {
        if (root == null) return true
        return when {
            folderUri.startsWith("content://") -> {
                val uri = runCatching { Uri.parse(folderUri) }.getOrNull() ?: return false
                runCatching {
                    appContext.contentResolver.query(
                        uri,
                        arrayOf(
                            android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID
                        ),
                        null, null, null
                    )?.use { it.moveToFirst() } ?: false
                }.getOrDefault(false)
            }
            else -> File(folderUri).isDirectory
        }
    }

    /** True when the row's folder lives directly under the current destination root. */
    private fun isUnderDestination(folderUri: String, root: DestFolder): Boolean {
        val rootUri = root.uriString
        return when {
            folderUri.startsWith("content://") && rootUri.startsWith("content://") ->
                folderUri.startsWith(rootUri.removeSuffix("/"))
            else -> File(folderUri).parent == File(rootUri).absolutePath ||
                folderUri.startsWith(rootUri.removeSuffix("/") + "/")
        }
    }

    /** Deletes a backup folder by its stored Uri/path (plain or SAF). */
    private fun deleteFolderByUri(folderUri: String) {
        if (folderUri.startsWith("content://")) {
            val uri = runCatching { Uri.parse(folderUri) }.getOrNull() ?: return
            runCatching {
                android.provider.DocumentsContract.deleteDocument(
                    appContext.contentResolver, uri
                )
            }
        } else {
            runCatching { File(folderUri).deleteRecursively() }
        }
    }

    private fun purgeOldTrash(root: DestFolder) {
        val trash = runCatching { root.childFolder(TRASH_DIR_NAME) }.getOrNull() ?: return
        val cutoff = System.currentTimeMillis() - TRASH_MAX_AGE_MS
        for (child in runCatching { trash.listChildFolders() }.getOrDefault(emptyList())) {
            val modified = trash.childLastModified(child.displayName) ?: continue
            if (modified < cutoff) {
                runCatching { child.deleteRecursively() }
            }
        }
    }

    // -- Restore (spec §5) ----------------------------------------------------

    /**
     * Restores one backup: manifest → pre-checks (unknown sources,
     * signer, downgrade, ABI) → stage to cache with SHA-256 integrity
     * verification → [ApkInstaller.installSplits]. The install itself
     * is the system's: success here means the session was committed
     * and the system confirm UI will appear — the message says so
     * instead of claiming the app is already installed.
     */
    suspend fun restoreBackup(backupId: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (pkg, versionCode) = BackupMath.parseBackupId(backupId)
                    ?: throw IllegalArgumentException("Backup not found")
                val dao = database.backupIndexDao()
                val entity = dao.forPackage(pkg)
                    .firstOrNull { it.versionCode == versionCode }
                    ?: throw IllegalStateException("Backup not found")
                val manifest = readManifest(entity.folderUri)
                    ?: throw IllegalStateException(
                        "Backup manifest is missing or unreadable — " +
                            "the backup is incomplete."
                    )
                val installed = installedInfo(pkg)
                val decision = BackupMath.decideRestorePrecheck(
                    manifest = manifest,
                    installed = installed,
                    canRequestInstalls = pm.canRequestPackageInstalls(),
                    deviceAbis = Build.SUPPORTED_ABIS.toList()
                )
                when (decision) {
                    is BackupMath.RestoreDecision.Blocked ->
                        throw IllegalStateException(decision.reason)
                    BackupMath.RestoreDecision.Ready -> Unit
                }
                val staged = stageForInstall(entity, manifest)
                val committed = apkInstaller.installSplits(staged)
                // Staged copies are disposable either way: the session
                // already holds its own copies.
                runCatching { File(appContext.cacheDir, RESTORE_STAGE_DIR).deleteRecursively() }
                if (!committed) {
                    throw IllegalStateException("Could not start the install session")
                }
                "Install started for ${manifest.label} — confirm in the system installer"
            }
        }

    private fun installedInfo(packageName: String): BackupMath.InstalledAppInfo? {
        val info = getPackageInfoDetail(packageName) ?: return null
        val signer = runCatching {
            val der = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return null
            val cert = CertificateInfo.parseX509Certificate(der) ?: return null
            CertificateInfo.details(cert).sha256Fingerprint
        }.getOrNull().orEmpty()
        return BackupMath.InstalledAppInfo(
            versionCode = info.longVersionCode.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            signerSha256 = signer
        )
    }

    private fun readManifest(folderUri: String): BackupManifest? {
        return if (folderUri.startsWith("content://")) {
            val treeUri = runCatching { Uri.parse(storeFolderTreeUri(folderUri) ?: return null) }
                .getOrNull() ?: return null
            val manifestUri = safFindChild(treeUri, folderUri, MANIFEST_NAME) ?: return null
            val json = runCatching {
                appContext.contentResolver.openInputStream(manifestUri)
                    ?.bufferedReader()?.use { it.readText() }
            }.getOrNull() ?: return null
            BackupManifest.parse(json)
        } else {
            val file = File(folderUri, MANIFEST_NAME)
            if (!file.isFile) null
            else runCatching { BackupManifest.parse(file.readText(Charsets.UTF_8)) }.getOrNull()
        }
    }

    /**
     * The SAF tree Uri a stored folder Uri belongs to. A stored folder
     * Uri is a tree-document Uri
     * (`content://<authority>/tree/<treeId>/document/<docId>`), so the
     * tree is `content://<authority>/tree/<treeId>` — path segment 1.
     */
    private fun storeFolderTreeUri(folderUri: String): String? {
        val uri = runCatching { Uri.parse(folderUri) }.getOrNull() ?: return null
        val treeId = uri.pathSegments.getOrNull(1) ?: return null
        return "content://${uri.authority}/tree/$treeId"
    }

    /** Finds one child document of a SAF folder by display name. */
    private fun safFindChild(treeUri: Uri, folderUri: String, name: String): Uri? {
        val folderDocId = runCatching {
            android.provider.DocumentsContract.getDocumentId(Uri.parse(folderUri))
        }.getOrNull() ?: return null
        val childrenUri = runCatching {
            android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri, folderDocId
            )
        }.getOrNull() ?: return null
        var result: Uri? = null
        runCatching {
            appContext.contentResolver.query(
                childrenUri,
                arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null, null, null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID
                )
                val nameIdx = cursor.getColumnIndex(
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME
                )
                while (cursor.moveToNext()) {
                    if (nameIdx < 0 || cursor.getString(nameIdx) != name) continue
                    val childId = if (idIdx >= 0) cursor.getString(idIdx) else null
                        ?: continue
                    result = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        treeUri, childId
                    )
                    break
                }
            }
        }
        return result
    }

    /**
     * Copies base.apk + splits to cacheDir/restore/ and verifies each
     * staged file's SHA-256 against the manifest. Any missing file or
     * mismatch refuses the restore (spec §5 integrity).
     */
    private fun stageForInstall(
        entity: BackupIndexEntity,
        manifest: BackupManifest
    ): List<File> {
        val stageDir = File(appContext.cacheDir, RESTORE_STAGE_DIR).apply {
            deleteRecursively()
            mkdirs()
        }
        val names = listOf("base.apk") + manifest.splitNames
        val staged = mutableListOf<File>()
        for (name in names) {
            val expectedHash = manifest.hashes[name]
                ?: throw IllegalStateException(
                    "Backup is incomplete — $name has no recorded hash."
                )
            val dest = File(stageDir, name)
            val input: InputStream = openBackupFile(entity.folderUri, name)
                ?: throw IllegalStateException("Backup is incomplete — $name is missing.")
            input.use { src ->
                dest.outputStream().use { out ->
                    val buffer = ByteArray(BackupMath.COPY_BUFFER_BYTES)
                    while (true) {
                        val read = src.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                }
            }
            val actualHash = FileInputStream(dest).use { BackupMath.sha256Hex(it) }
            if (actualHash != expectedHash) {
                dest.delete()
                throw IllegalStateException(BackupMath.INTEGRITY_MISMATCH_REASON)
            }
            staged += dest
        }
        return staged
    }

    /** Opens one file inside a backup folder (SAF document or plain file). */
    private fun openBackupFile(folderUri: String, name: String): InputStream? {
        return if (folderUri.startsWith("content://")) {
            val treeUri = runCatching { Uri.parse(storeFolderTreeUri(folderUri) ?: return null) }
                .getOrNull() ?: return null
            val childUri = safFindChild(treeUri, folderUri, name) ?: return null
            runCatching { appContext.contentResolver.openInputStream(childUri) }.getOrNull()
        } else {
            val file = File(folderUri, name)
            if (file.isFile) runCatching { file.inputStream() }.getOrNull() else null
        }
    }

    // -- Delete / undo / share (spec §5) --------------------------------------

    suspend fun deleteBackup(backupId: String): Result<BackupUndoToken> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (pkg, versionCode) = BackupMath.parseBackupId(backupId)
                    ?: throw IllegalArgumentException("Backup not found")
                val dao = database.backupIndexDao()
                val entity = dao.forPackage(pkg)
                    .firstOrNull { it.versionCode == versionCode }
                    ?: throw IllegalStateException("Backup not found")
                val record = entity.toRecord()
                val trashUri = moveFolderToTrash(entity)
                    ?: throw IllegalStateException("Could not move the backup to trash")
                dao.deleteById(entity.id)
                val tokenId = java.util.UUID.randomUUID().toString()
                trashTokens[tokenId] = TrashEntry(trashUri, entity)
                refreshBackups()
                BackupUndoToken(tokenId, listOf(record))
            }
        }

    suspend fun undoDeleteBackup(token: BackupUndoToken): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val entry = trashTokens.remove(token.id)
                    ?: throw IllegalStateException("Undo expired")
                val root = resolveTargetSuspend()
                    ?: throw IllegalStateException("Choose a backup folder first")
                val restored = moveFolderFromTrash(root, entry)
                    ?: throw IllegalStateException("Could not restore the backup from trash")
                database.backupIndexDao().insert(
                    entry.entity.copy(folderUri = restored, folderName = entry.entity.folderName)
                )
                refreshBackups()
            }
        }

    /** Moves the backup folder into `<dest>/.rubidium-trash/`. Returns the trash folder Uri. */
    private suspend fun moveFolderToTrash(entity: BackupIndexEntity): String? {
        val root = resolveTargetSuspend() ?: return null
        val trash = root.childFolder(TRASH_DIR_NAME)
            ?: root.createChildFolder(TRASH_DIR_NAME)
            ?: return null
        val trashChildName = "${entity.folderName}__${System.currentTimeMillis()}"
        return if (entity.folderUri.startsWith("content://")) {
            val treeUriString = store.readDestinationOnce().folderUri ?: return null
            val treeUri = Uri.parse(treeUriString)
            val moved = moveSafFolder(
                appContext,
                treeUri,
                Uri.parse(entity.folderUri),
                Uri.parse(root.uriString),
                Uri.parse(trash.uriString)
            ) ?: return null
            // Rename inside trash so the name carries the token time.
            runCatching {
                android.provider.DocumentsContract.renameDocument(
                    appContext.contentResolver, moved, trashChildName
                )?.toString()
            }.getOrNull() ?: moved.toString()
        } else {
            val source = File(entity.folderUri)
            val dest = File(trash.uriString, trashChildName)
            if (source.renameTo(dest)) {
                dest.absolutePath
            } else {
                // Cross-volume fallback: copy + delete.
                runCatching {
                    source.copyRecursively(dest, overwrite = true)
                    source.deleteRecursively()
                    dest.absolutePath
                }.getOrNull()
            }
        }
    }

    /** Moves a trashed folder back to the destination root. Returns the restored folder Uri. */
    private fun moveFolderFromTrash(root: DestFolder, entry: TrashEntry): String? {
        val trashUri = entry.trashFolderUri
        return if (trashUri.startsWith("content://")) {
            val treeUriString = runCatching {
                // The trash folder Uri is a document Uri in the same
                // tree; derive the tree like storeFolderTreeUri does.
                storeFolderTreeUri(trashUri)
            }.getOrNull() ?: return null
            val treeUri = Uri.parse(treeUriString)
            val trash = root.childFolder(TRASH_DIR_NAME) ?: return null
            val moved = moveSafFolder(
                appContext,
                treeUri,
                Uri.parse(trashUri),
                Uri.parse(trash.uriString),
                Uri.parse(root.uriString)
            ) ?: return null
            // The trash name carries a __<ms> suffix; rename back to
            // the original folder name (collision → suffix, like a
            // fresh backup).
            val baseName = entry.entity.folderName
            val unique = BackupMath.uniqueFolderName(baseName) { root.childExists(it) }
            runCatching {
                android.provider.DocumentsContract.renameDocument(
                    appContext.contentResolver, moved, unique
                )?.toString()
            }.getOrNull() ?: moved.toString()
        } else {
            val source = File(trashUri)
            val dest = File(root.uriString, entry.entity.folderName)
            val target = if (dest.exists()) {
                File(root.uriString, BackupMath.uniqueFolderName(entry.entity.folderName) {
                    File(root.uriString, it).exists()
                })
            } else {
                dest
            }
            if (source.renameTo(target)) {
                target.absolutePath
            } else {
                runCatching {
                    source.copyRecursively(target, overwrite = true)
                    source.deleteRecursively()
                    target.absolutePath
                }.getOrNull()
            }
        }
    }

    private fun BackupIndexEntity.toRecord(): AppBackupRecord =
        AppBackupRecord(
            id = BackupMath.backupRecordId(pkg, versionCode),
            appName = label,
            packageName = pkg,
            versionName = versionName,
            sizeBytes = sizeBytes,
            backedUpMillis = createdAt,
            includesSplits = hasSplits,
            destination = BackupDestination.INTERNAL,
            hueIndex = abs(pkg.hashCode()) % 6,
            versionCode = versionCode,
            folderUri = folderUri,
            folderName = folderName
        )

    /**
     * Shares the backup's base.apk via FileProvider (spec §5). Splits
     * are NOT shared — a lone split cannot install, so the caller
     * tells the user to restore instead. The staged copy lives in
     * cacheDir/share (same FileProvider path W7.4 uses) and is pruned
     * by the existing 1 h share-cache sweep.
     */
    suspend fun prepareBackupShare(backupId: String): Result<ApkSharePreparation> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (pkg, versionCode) = BackupMath.parseBackupId(backupId)
                    ?: throw IllegalArgumentException("Backup not found")
                val dao = database.backupIndexDao()
                val entity = dao.forPackage(pkg)
                    .firstOrNull { it.versionCode == versionCode }
                    ?: throw IllegalStateException("Backup not found")
                val manifest = readManifest(entity.folderUri)
                    ?: throw IllegalStateException("Backup manifest is missing or unreadable.")
                if (!manifest.hashes.containsKey("base.apk")) {
                    throw IllegalStateException("This backup has no recorded base.apk.")
                }
                val input = openBackupFile(entity.folderUri, "base.apk")
                    ?: throw IllegalStateException("base.apk is missing from this backup")
                val shareDir = File(appContext.cacheDir, SHARE_CACHE_DIR).apply { mkdirs() }
                val fileName = ApkShareName.shareFileName(entity.label, entity.versionName)
                val dest = uniqueShareFile(shareDir, fileName)
                input.use { src ->
                    dest.outputStream().use { out ->
                        val buffer = ByteArray(BackupMath.COPY_BUFFER_BYTES)
                        while (true) {
                            val read = src.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                }
                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    dest
                )
                ApkSharePreparation(listOf(uri), listOf(dest.name))
            }
        }

    private fun uniqueShareFile(shareDir: File, fileName: String): File {
        val base = fileName.removeSuffix(".apk")
        var candidate = File(shareDir, fileName)
        var n = 2
        while (candidate.exists()) {
            candidate = File(shareDir, "${base}_$n.apk")
            n++
        }
        return candidate
    }

    // -- Schedule (spec §6) ---------------------------------------------------

    fun observeSchedule(): Flow<AutoBackupSchedule> = store.observeSchedule()

    suspend fun updateSchedule(transform: (AutoBackupSchedule) -> AutoBackupSchedule) {
        store.updateSchedule(transform)
    }

    suspend fun readScheduleOnce(): AutoBackupSchedule = store.readScheduleOnce()

    /**
     * One auto-backup run (called by [AutoBackupWorker]): backs up
     * only apps whose versionCode/lastUpdateTime changed since the
     * last backup, then prunes every package to the newest
     * [AutoBackupSchedule.keepLastVersions] versions. Returns how many
     * apps were backed up (verified only — the notification uses this
     * number, never the attempted count).
     */
    suspend fun runAutoBackup(): Int {
        val schedule = store.readScheduleOnce()
        if (!schedule.enabled) {
            Log.i(TAG, "Auto-backup skipped: disabled")
            return 0
        }
        val dest = store.readDestinationOnce()
        if (!dest.hasDestination) {
            Log.i(TAG, "Auto-backup skipped: no backup folder chosen")
            return 0
        }
        val candidates = if (schedule.scopeAll) {
            listUserBackupApps()
        } else {
            schedule.selectedPackages.mapNotNull { loadBackupAppInfo(it) }
        }
        val dao = database.backupIndexDao()
        val toBackUp = candidates.filter { app ->
            val last = runCatching { dao.latestForPackage(app.packageName) }.getOrNull()
            BackupMath.needsAutoBackup(
                lastBackupVersionCode = last?.versionCode,
                lastBackedUpMs = last?.createdAt,
                lastUpdateTimeMs = app.lastUpdateTimeMs,
                currentVersionCode = app.versionCode
            )
        }
        var backedUp = 0
        if (toBackUp.isNotEmpty()) {
            val result = backupApps(toBackUp, dest.includeSplits)
            backedUp = result.succeeded
        }
        pruneAllPackages(schedule.keepLastVersions)
        refreshBackups()
        Log.i(TAG, "Auto-backup done: $backedUp apps backed up")
        return backedUp
    }

    private suspend fun pruneAllPackages(keepLastN: Int) {
        val dao = database.backupIndexDao()
        val all = runCatching { dao.all() }.getOrDefault(emptyList())
        val byPkg = all.groupBy { it.pkg }
        for ((_, rows) in byPkg) {
            val newestFirst = rows.sortedByDescending { it.createdAt }
            val toPrune = BackupMath.pruneKeepNewest(
                newestFirst.map {
                    BackupMath.BackupIndexRow(
                        id = BackupMath.backupRecordId(it.pkg, it.versionCode),
                        packageName = it.pkg,
                        label = it.label,
                        versionName = it.versionName,
                        versionCode = it.versionCode,
                        sizeBytes = it.sizeBytes,
                        createdAtMs = it.createdAt,
                        folderUri = it.folderUri,
                        folderName = it.folderName,
                        hasSplits = it.hasSplits,
                        folderExists = true
                    )
                },
                keepLastN
            )
            for (row in toPrune) {
                deleteFolderByUri(row.folderUri)
                runCatching {
                    dao.deleteByPackageAndVersion(row.packageName, row.versionCode)
                }
            }
        }
    }

    // -- Helpers ---------------------------------------------------------------

    companion object {
        private const val TAG = "RealBackupRepository"
        const val MANIFEST_NAME = "manifest.json"
        const val APK_MIME = "application/vnd.android.package-archive"
        const val TRASH_DIR_NAME = ".rubidium-trash"
        const val RESTORE_STAGE_DIR = "restore"
        const val SHARE_CACHE_DIR = "share"

        /** Trash grace: 30 days (same window as the file trash, W8.2). */
        const val TRASH_MAX_AGE_MS: Long = 30L * 86_400_000L

        /** Delete the restore staging area (cacheDir/restore). */
        fun cleanupRestoreStaging(cacheDir: File) {
            runCatching { File(cacheDir, RESTORE_STAGE_DIR).deleteRecursively() }
        }
    }
}
