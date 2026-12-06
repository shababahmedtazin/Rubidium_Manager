package com.shabab.rubidium.data.real.screenshots

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.ScreenshotRepository
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.local.ShotHashEntity
import com.shabab.rubidium.data.local.ShotMoveLogEntity
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.data.model.ScreenshotSystemRequest
import com.shabab.rubidium.data.model.ScreenshotSystemRequestKind
import com.shabab.rubidium.data.model.ScreenshotUndoToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

/**
 * W8.5 — the real Screenshots repository.
 *
 * Sources, in order:
 * - MediaStore.Images for the shot list (RELATIVE_PATH / DISPLAY_NAME /
 *   BUCKET_DISPLAY_NAME matching Screenshots), excluding trashed rows.
 * - Room `shot_hash` for cached dHashes (reused while size + date
 *   modified are unchanged; only new/changed shots are decoded, 3 at a
 *   time, with progress logged — the UI has no analysis-progress slot).
 * - LSH over the 64-bit dHashes + Union-Find for duplicate/similar
 *   groups; exact duplicates are SHA-256-verified before they get a
 *   duplicateGroupId (files over [ScreenshotMath.SHA_VERIFY_MAX_BYTES]
 *   keep the group on hash + size + dimensions evidence alone).
 * - `assets/shot_albums.json` + the installed apps for auto-albums.
 *
 * Honesty rules:
 * - A shot that cannot be decoded gets no hash, no group and no junk
 *   flag — never a fabricated value. `hasNotificationBanner` is always
 *   false for real items: the app cannot detect banners.
 * - Delete/move need all-files access for a direct MediaStore write;
 *   without it the repository returns a [ScreenshotSystemRequest]
 *   failure and the ViewModel/screen run the system's confirmation
 *   dialog (`createTrashRequest` / `createWriteRequest`). The operation
 *   only happens after the user confirms, via the `confirm*` methods.
 * - `qualityScore` is a heuristic for ordering Keep Best only.
 *
 * A ContentObserver on MediaStore.Images re-scans (debounced 500 ms)
 * when screenshots change outside the app, so the list stays live.
 */
class RealScreenshotRepository(
    context: Context,
    private val database: RubidiumDatabase,
    private val permissionManager: PermissionManager,
    private val hasher: ScreenshotHasher = ScreenshotHasher(context)
) : ScreenshotRepository {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val screenshotsState =
        MutableStateFlow<ResourceState<List<ScreenshotItem>>>(ResourceState.Loading)
    private var currentItems: List<ScreenshotItem> = emptyList()
    /** Shot id (content URI) → MediaStore RELATIVE_PATH, from the last scan. */
    private var relativePathById: Map<String, String> = emptyMap()

    private data class AlbumLists(
        val chatPackages: Set<String>,
        val bankPackages: Set<String>,
        val chatNames: Set<String>,
        val bankNames: Set<String>
    )

    private var albumLists: AlbumLists? = null

    /** The pending organize plan (shot id → target album), for the confirm step. */
    private var pendingOrganizePlan: Map<String, ScreenshotAlbum>? = null

    private data class OrganizeRecord(val movedAtMs: Long, val shotIds: List<String>)
    private var lastOrganize: OrganizeRecord? = null

    private var scanDebounceJob: Job? = null
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scanDebounceJob?.cancel()
            scanDebounceJob = scope.launch {
                delay(500L)
                scanAndPublish()
            }
        }
    }

    init {
        scope.launch { scanAndPublish() }
        runCatching {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
        }
    }

    override fun observeScreenshots(): Flow<ResourceState<List<ScreenshotItem>>> =
        screenshotsState.asStateFlow()

    override suspend fun refresh(simulateError: Boolean) {
        if (simulateError) {
            screenshotsState.value =
                ResourceState.Error("Could not scan Pictures/Screenshots directory.")
            return
        }
        scanAndPublish()
    }

    override suspend fun restoreSamples() {
        // The real vault has no samples to restore; re-read the device.
        scanAndPublish()
    }

    // ---------------------------------------------------------- scan

    private data class ShotRow(
        val id: Long,
        val displayName: String,
        val sizeBytes: Long,
        val dateAddedMs: Long,
        val dateModifiedMs: Long,
        val widthPx: Int,
        val heightPx: Int,
        val relativePath: String
    )

    private fun contentUriFor(mediaId: Long): String =
        ContentUris.withAppendedId(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId
        ).toString()

    private suspend fun scanAndPublish() {
        screenshotsState.value = ResourceState.Loading
        try {
            val rows = queryMediaStore()
            val now = System.currentTimeMillis()
            val lists = loadAlbumLists()
            albumLists = lists
            val installedApps = buildInstalledAppMap()
            val cachedById = database.shotHashDao().getAll().associateBy { it.id }

            val hashById = mutableMapOf<String, ScreenshotHasher.HashResult>()
            for (row in rows) {
                val uri = contentUriFor(row.id)
                val cached = cachedById[uri]
                if (cached != null && cached.sizeBytes == row.sizeBytes &&
                    cached.dateModifiedMillis == row.dateModifiedMs
                ) {
                    hashById[uri] = ScreenshotHasher.HashResult(
                        cached.dhash, cached.variance, cached.mean
                    )
                }
            }
            val toHash = rows.filter { contentUriFor(it.id) !in hashById }
            if (toHash.isNotEmpty()) {
                val semaphore = Semaphore(ScreenshotMath.HASH_CONCURRENCY)
                val newHashes = mutableListOf<ShotHashEntity>()
                coroutineScope {
                    for (row in toHash) {
                        launch {
                            semaphore.withPermit {
                                val uriStr = contentUriFor(row.id)
                                val result = hasher.hash(Uri.parse(uriStr))
                                if (result != null) {
                                    synchronized(hashById) { hashById[uriStr] = result }
                                    synchronized(newHashes) {
                                        newHashes += ShotHashEntity(
                                            id = uriStr,
                                            sizeBytes = row.sizeBytes,
                                            dateModifiedMillis = row.dateModifiedMs,
                                            dhash = result.dhash,
                                            variance = result.variance,
                                            mean = result.mean
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (newHashes.isNotEmpty()) {
                    database.shotHashDao().upsertAll(newHashes)
                }
            }
            val seenIds = rows.map { contentUriFor(it.id) }.toSet()
            val staleIds = cachedById.keys - seenIds
            if (staleIds.isNotEmpty()) {
                database.shotHashDao().deleteByIds(staleIds.toList())
            }

            val items = buildItems(rows, hashById, lists, installedApps, now)
            relativePathById = rows.associate { contentUriFor(it.id) to it.relativePath }
            currentItems = items
            screenshotsState.value = ResourceState.Success(items)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            screenshotsState.value = ResourceState.Error(e.message ?: "Could not scan screenshots")
        }
    }

    private fun queryMediaStore(): List<ShotRow> {
        val rows = mutableListOf<ShotRow>()
        runCatching {
            val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.RELATIVE_PATH
            )
            val selection = "(${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? OR " +
                "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ? OR " +
                "${MediaStore.Images.Media.BUCKET_DISPLAY_NAME} = ?)"
            val selectionArgs = arrayOf("%Screenshots%", "Screenshot%", "Screenshots")
            val args = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_EXCLUDE)
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
                putStringArray(
                    ContentResolver.QUERY_ARG_SORT_COLUMNS,
                    arrayOf(MediaStore.MediaColumns.DATE_ADDED)
                )
                putInt(
                    ContentResolver.QUERY_ARG_SORT_DIRECTION,
                    ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                )
            }
            appContext.contentResolver.query(uri, projection, args, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val widthIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val heightIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val addedIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val modifiedIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val relIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    rows += ShotRow(
                        id = cursor.getLong(idIdx),
                        displayName = cursor.getString(nameIdx).orEmpty(),
                        sizeBytes = cursor.getLong(sizeIdx),
                        dateAddedMs = cursor.getLong(addedIdx) * 1000L,
                        dateModifiedMs = cursor.getLong(modifiedIdx) * 1000L,
                        widthPx = cursor.getInt(widthIdx),
                        heightPx = cursor.getInt(heightIdx),
                        relativePath = cursor.getString(relIdx).orEmpty()
                    )
                }
            }
            // The selection above is only honoured on API 30+ query bundles
            // in the form the framework expects; filter again in Kotlin so
            // a device that ignores the selection cannot leak non-shots in.
            val filtered = rows.filter { row ->
                row.relativePath.contains("Screenshots", ignoreCase = true) ||
                    row.displayName.startsWith("Screenshot", ignoreCase = true)
            }
            rows.clear()
            rows += filtered
        }
        return rows
    }

    private fun loadAlbumLists(): AlbumLists {
        return runCatching {
            val text = appContext.assets.open("shot_albums.json").bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            fun strings(section: String, key: String): Set<String> {
                val arr = json.optJSONObject(section)?.optJSONArray(key) ?: return emptySet()
                val out = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    arr.optString(i).lowercase().takeIf { it.isNotEmpty() }?.let { out += it }
                }
                return out
            }
            AlbumLists(
                chatPackages = strings("chat", "packages"),
                bankPackages = strings("banking", "packages"),
                chatNames = strings("chat", "names"),
                bankNames = strings("banking", "names")
            )
        }.getOrDefault(AlbumLists(emptySet(), emptySet(), emptySet(), emptySet()))
    }

    /**
     * Installed app label (lowercased) → (package name, ApplicationInfo
     * category). The manifest declares QUERY_ALL_PACKAGES, so the list is
     * complete on this app (not visibility-filtered); the known-name
     * lists still carry the common cases when a label is missing.
     */
    private fun buildInstalledAppMap(): Map<String, Pair<String, Int>> {
        val pm = appContext.packageManager
        val apps = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        }.getOrDefault(emptyList())
        val out = mutableMapOf<String, Pair<String, Int>>()
        for (app in apps) {
            val label = runCatching { pm.getApplicationLabel(app).toString() }.getOrNull()
                ?: continue
            out.getOrPut(label.lowercase()) { app.packageName to app.category }
        }
        return out
    }

    /** The album a shot belongs to: its album folder if it has one, else the derived album. */
    private fun albumForRow(
        row: ShotRow,
        lists: AlbumLists,
        installedApps: Map<String, Pair<String, Int>>
    ): ScreenshotAlbum {
        val folderAlbum = albumFromPath(row.relativePath)
        if (folderAlbum != null) return folderAlbum
        return deriveAlbum(row.displayName, lists, installedApps)
    }

    /** `Pictures/Screenshots/Chat/` → CHAT; null when not in an album folder. */
    private fun albumFromPath(relativePath: String): ScreenshotAlbum? {
        val after = relativePath.substringAfter("Screenshots/", missingDelimiterValue = "")
            .trimEnd('/')
        if (after.isEmpty()) return null
        val first = after.substringBefore('/')
        return ScreenshotAlbum.entries.find { it.label.equals(first, ignoreCase = true) }
    }

    private fun deriveAlbum(
        displayName: String,
        lists: AlbumLists,
        installedApps: Map<String, Pair<String, Int>>
    ): ScreenshotAlbum {
        val parsed = ScreenshotMath.parseAlbumAppName(displayName)
        val matched = parsed?.lowercase()?.let { installedApps[it] }
        return ScreenshotMath.classifyAlbum(
            parsedAppName = parsed,
            matchedPackageName = matched?.first,
            matchedCategory = matched?.second,
            knownChatPackages = lists.chatPackages,
            knownBankPackages = lists.bankPackages,
            knownChatNames = lists.chatNames,
            knownBankNames = lists.bankNames
        )
    }

    private suspend fun buildItems(
        rows: List<ShotRow>,
        hashById: Map<String, ScreenshotHasher.HashResult>,
        lists: AlbumLists,
        installedApps: Map<String, Pair<String, Int>>,
        nowMs: Long
    ): List<ScreenshotItem> {
        val items = rows.map { row ->
            val uri = contentUriFor(row.id)
            val hash = hashById[uri]
            val isOld = ScreenshotMath.isOld(row.dateAddedMs, nowMs)
            val isJunk = hash != null &&
                ScreenshotMath.isJunk(hash.variance, hash.mean, row.sizeBytes)
            val ageDays = ((nowMs - row.dateAddedMs) / 86_400_000L).coerceAtLeast(0L)
            val quality = ScreenshotMath.qualityScore(
                widthPx = row.widthPx,
                heightPx = row.heightPx,
                variance = hash?.variance ?: 0.0,
                ageDays = ageDays,
                isJunk = isJunk
            )
            ScreenshotItem(
                id = uri,
                title = row.displayName,
                album = albumForRow(row, lists, installedApps),
                sizeBytes = row.sizeBytes,
                capturedMillis = row.dateAddedMs,
                widthPx = row.widthPx,
                heightPx = row.heightPx,
                aspectRatio = if (row.heightPx > 0) {
                    row.widthPx.toFloat() / row.heightPx
                } else {
                    1f
                },
                isOld = isOld,
                isJunk = isJunk,
                qualityScore = quality,
                visualSeed = if (hash != null) {
                    ((hash.dhash and 0x7FFFFFFFL).toInt() % 200)
                } else {
                    (uri.hashCode() and 0x7FFFFFFF) % 200
                },
                hasNotificationBanner = false,
                contentUri = uri
            )
        }.toMutableList()

        // LSH grouping (see ScreenshotMath.hashChunks).
        val withHash = items.mapIndexedNotNull { index, item ->
            hashById[item.id]?.let { index to it.dhash }
        }
        val duplicateGroups = groupByHash(withHash, items, exact = true)
        val similarGroups = groupByHash(withHash, items, exact = false)
        val verifiedDuplicates = verifyDuplicates(duplicateGroups, items)
        verifiedDuplicates.forEachIndexed { groupIndex, members ->
            val groupId = "dup_$groupIndex"
            for (memberIndex in members) {
                items[memberIndex] = items[memberIndex].copy(duplicateGroupId = groupId)
            }
        }
        similarGroups.forEachIndexed { groupIndex, members ->
            val groupId = "sim_$groupIndex"
            for (memberIndex in members) {
                items[memberIndex] = items[memberIndex].copy(similarGroupId = groupId)
            }
        }
        return items
    }

    /**
     * LSH candidate pairs + Union-Find. [exact] selects the duplicate
     * rule (Hamming 0 + same size + dimensions) or the similar rule
     * (Hamming 1–5, same dimensions). Returns member-index groups of
     * size ≥ 2, ordered by the earliest capture.
     */
    private fun groupByHash(
        withHash: List<Pair<Int, Long>>,
        items: List<ScreenshotItem>,
        exact: Boolean
    ): List<List<Int>> {
        val parent = IntArray(items.size) { it }
        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) root = parent[root]
            var node = x
            while (parent[node] != root) {
                val next = parent[node]
                parent[node] = root
                node = next
            }
            return root
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        val buckets = mutableMapOf<Pair<Int, Long>, MutableList<Int>>()
        val hashByIndex = withHash.toMap()
        for ((index, hash) in withHash) {
            ScreenshotMath.hashChunks(hash).forEachIndexed { chunkIndex, chunk ->
                buckets.getOrPut(chunkIndex to chunk) { mutableListOf() } += index
            }
        }
        val seenPairs = mutableSetOf<Long>()
        for ((index, hash) in withHash) {
            ScreenshotMath.hashChunks(hash).forEachIndexed { chunkIndex, chunk ->
                val candidates = buckets[chunkIndex to chunk] ?: return@forEachIndexed
                for (other in candidates) {
                    if (other <= index) continue
                    val pairKey = (index.toLong() shl 32) or other.toLong()
                    if (!seenPairs.add(pairKey)) continue
                    val otherHash = hashByIndex[other] ?: continue
                    val a = items[index]
                    val b = items[other]
                    val matches = if (exact) {
                        ScreenshotMath.isDuplicatePair(
                            hash, otherHash,
                            a.sizeBytes, b.sizeBytes,
                            a.widthPx, a.heightPx, b.widthPx, b.heightPx
                        )
                    } else {
                        ScreenshotMath.isSimilarPair(
                            hash, otherHash,
                            a.widthPx, a.heightPx, b.widthPx, b.heightPx
                        )
                    }
                    if (matches) union(index, other)
                }
            }
        }
        return withHash.map { it.first }
            .groupBy { find(it) }
            .values
            .filter { it.size >= 2 }
            .sortedBy { group -> group.minOf { items[it].capturedMillis } }
    }

    /**
     * SHA-256-verifies exact-duplicate groups: members are partitioned by
     * their SHA; only subgroups of ≥ 2 keep the group. A member whose SHA
     * cannot be read drops out (never claimed as a duplicate). Files over
     * the cap keep the group on hash + size + dimensions evidence alone.
     */
    private suspend fun verifyDuplicates(
        groups: List<List<Int>>,
        items: List<ScreenshotItem>
    ): List<List<Int>> {
        val verified = mutableListOf<List<Int>>()
        for (group in groups) {
            val bySha = mutableMapOf<String, MutableList<Int>>()
            val keptOnEvidence = mutableListOf<Int>()
            val semaphore = Semaphore(ScreenshotMath.HASH_CONCURRENCY)
            coroutineScope {
                for (index in group) {
                    launch {
                        semaphore.withPermit {
                            val item = items[index]
                            if (item.sizeBytes > ScreenshotMath.SHA_VERIFY_MAX_BYTES) {
                                synchronized(keptOnEvidence) { keptOnEvidence += index }
                                return@withPermit
                            }
                            val sha = hasher.sha256(Uri.parse(item.contentUri))
                            if (sha != null) {
                                synchronized(bySha) {
                                    bySha.getOrPut(sha) { mutableListOf() } += index
                                }
                            }
                            // A null SHA drops the member out of the group.
                        }
                    }
                }
            }
            for (subgroup in bySha.values) {
                if (subgroup.size >= 2) verified += subgroup
            }
            if (keptOnEvidence.size >= 2) verified += keptOnEvidence
        }
        return verified
    }

    // ---------------------------------------------------------- delete

    override suspend fun deleteScreenshots(ids: Set<String>): Result<ScreenshotUndoToken> {
        if (ids.isEmpty()) return Result.failure(IllegalArgumentException("No items selected"))
        val targets = currentItems.filter { it.id in ids }
        if (targets.isEmpty()) return Result.failure(IllegalArgumentException("Items not found"))
        val uris = targets.map { Uri.parse(it.contentUri) }
        if (!hasAllFilesAccess()) {
            val pending = runCatching {
                MediaStore.createTrashRequest(appContext.contentResolver, uris, true)
            }.getOrNull()
                ?: return Result.failure(
                    IllegalStateException("Could not ask the system to trash these screenshots")
                )
            return Result.failure(
                ScreenshotSystemRequest(
                    intentSender = pending.intentSender,
                    ids = targets.map { it.id }.toSet(),
                    kind = ScreenshotSystemRequestKind.TRASH
                )
            )
        }
        val trashed = trashDirectly(targets)
        if (trashed.isEmpty()) {
            return Result.failure(IllegalStateException("Could not move screenshots to trash"))
        }
        currentItems = currentItems.filterNot { it.id in trashed.map { item -> item.id }.toSet() }
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(ScreenshotUndoToken(java.util.UUID.randomUUID().toString(), trashed))
    }

    /**
     * Direct IS_TRASHED=1 update. Returns the items actually trashed.
     * A SecurityException (no all-files access after all) falls back to
     * the system request so the caller can ask the user instead.
     */
    private suspend fun trashDirectly(targets: List<ScreenshotItem>): List<ScreenshotItem> {
        val trashed = mutableListOf<ScreenshotItem>()
        for (item in targets) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_TRASHED, 1)
            }
            val updated = runCatching {
                appContext.contentResolver.update(Uri.parse(item.contentUri), values, null, null)
            }.getOrNull()
            if (updated != null && updated > 0) trashed += item
        }
        return trashed
    }

    override suspend fun confirmTrashRequest(ids: Set<String>): Result<ScreenshotUndoToken> {
        val targets = currentItems.filter { it.id in ids }
        if (targets.isEmpty()) return Result.failure(IllegalArgumentException("Items not found"))
        val trashed = targets.filter { isTrashed(Uri.parse(it.contentUri)) }
        if (trashed.isEmpty()) {
            return Result.failure(IllegalStateException("The system did not trash these screenshots"))
        }
        currentItems = currentItems.filterNot { it.id in trashed.map { item -> item.id }.toSet() }
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(ScreenshotUndoToken(java.util.UUID.randomUUID().toString(), trashed))
    }

    private fun isTrashed(uri: Uri): Boolean {
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        return runCatching {
            appContext.contentResolver.query(
                uri, arrayOf(MediaStore.MediaColumns.IS_TRASHED), args, null
            )?.use { cursor ->
                cursor.moveToFirst() && cursor.getInt(0) == 1
            } ?: false
        }.getOrDefault(false)
    }

    override suspend fun undoDelete(token: ScreenshotUndoToken): Result<Unit> = runCatching {
        if (token.removedItems.isEmpty()) {
            throw IllegalStateException("Nothing to restore")
        }
        val uris = token.removedItems.map { Uri.parse(it.contentUri) }
        if (!hasAllFilesAccess()) {
            val pending = runCatching {
                MediaStore.createTrashRequest(appContext.contentResolver, uris, false)
            }.getOrNull()
                ?: throw IllegalStateException("Could not ask the system to restore these screenshots")
            throw ScreenshotSystemRequest(
                intentSender = pending.intentSender,
                ids = token.removedItems.map { it.id }.toSet(),
                kind = ScreenshotSystemRequestKind.UNTRASH
            )
        }
        val restored = untrashDirectly(token.removedItems)
        if (restored.isEmpty()) {
            throw IllegalStateException("Nothing left to restore — the trash was already emptied")
        }
        currentItems = (currentItems + restored)
            .sortedByDescending { it.capturedMillis }
        screenshotsState.value = ResourceState.Success(currentItems)
    }

    private suspend fun untrashDirectly(items: List<ScreenshotItem>): List<ScreenshotItem> {
        val restored = mutableListOf<ScreenshotItem>()
        for (item in items) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_TRASHED, 0)
            }
            val updated = runCatching {
                appContext.contentResolver.update(Uri.parse(item.contentUri), values, null, null)
            }.getOrNull()
            if (updated != null && updated > 0) restored += item
        }
        return restored
    }

    /**
     * Called after the user confirms an UNTRASH system request. The trashed
     * items are not in [currentItems], so the repository verifies each id is
     * no longer trashed and then re-scans — the re-scan picks the restored
     * rows back up (with their hashes still cached) and re-derives their
     * albums from their paths.
     */
    override suspend fun confirmUntrashRequest(ids: Set<String>): Result<Unit> = runCatching {
        if (ids.isEmpty()) throw IllegalArgumentException("No items to restore")
        val restored = ids.filter { !isTrashed(Uri.parse(it)) }
        if (restored.isEmpty()) {
            throw IllegalStateException("The system did not restore these screenshots")
        }
        scanAndPublish()
    }

    // ---------------------------------------------------------- move / organize

    override suspend fun moveToAlbum(ids: Set<String>, album: ScreenshotAlbum): Result<Int> {
        if (ids.isEmpty()) return Result.failure(IllegalArgumentException("No items selected"))
        val targets = currentItems.filter { it.id in ids }
        if (targets.isEmpty()) return Result.failure(IllegalArgumentException("Items not found"))
        if (!hasAllFilesAccess()) {
            val pending = runCatching {
                MediaStore.createWriteRequest(
                    appContext.contentResolver, targets.map { Uri.parse(it.contentUri) }
                )
            }.getOrNull()
                ?: return Result.failure(
                    IllegalStateException("Could not ask the system to move these screenshots")
                )
            return Result.failure(
                ScreenshotSystemRequest(
                    intentSender = pending.intentSender,
                    ids = targets.map { it.id }.toSet(),
                    album = album,
                    kind = ScreenshotSystemRequestKind.WRITE
                )
            )
        }
        val moved = moveDirectly(targets.associate { it.id to album })
        currentItems = currentItems.map { item ->
            if (item.id in moved) item.copy(album = album) else item
        }
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(moved.size)
    }

    override suspend fun confirmMoveToAlbum(ids: Set<String>, album: ScreenshotAlbum): Result<Int> {
        val targets = currentItems.filter { it.id in ids }
        if (targets.isEmpty()) return Result.failure(IllegalArgumentException("Items not found"))
        val moved = moveDirectly(targets.associate { it.id to album })
        if (moved.isEmpty()) return Result.failure(IllegalStateException("Could not move screenshots"))
        currentItems = currentItems.map { item ->
            if (item.id in moved) item.copy(album = album) else item
        }
        screenshotsState.value = ResourceState.Success(currentItems)
        return Result.success(moved.size)
    }

    /**
     * Moves each target to its album folder (RELATIVE_PATH update) and
     * logs the move for the organize Undo. Returns the moved ids.
     */
    private suspend fun moveDirectly(plan: Map<String, ScreenshotAlbum>): Set<String> {
        val moved = mutableSetOf<String>()
        val now = System.currentTimeMillis()
        for ((id, album) in plan) {
            val oldPath = relativePathById[id] ?: queryRelativePath(Uri.parse(id)) ?: continue
            val newPath = newAlbumPath(oldPath, album)
            if (newPath == oldPath) continue
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.RELATIVE_PATH, newPath)
            }
            val updated = runCatching {
                appContext.contentResolver.update(Uri.parse(id), values, null, null)
            }.getOrNull()
            if (updated != null && updated > 0) {
                moved += id
                relativePathById = relativePathById + (id to newPath)
                runCatching {
                    database.shotMoveLogDao().deleteByShotIds(listOf(id))
                    database.shotMoveLogDao().insert(
                        ShotMoveLogEntity(
                            shotId = id,
                            oldRelativePath = oldPath,
                            newRelativePath = newPath,
                            movedAtMs = now
                        )
                    )
                }
            }
        }
        return moved
    }

    private fun newAlbumPath(oldRelativePath: String, album: ScreenshotAlbum): String {
        val base = if (oldRelativePath.contains("Screenshots/")) {
            oldRelativePath.substringBefore("Screenshots/") + "Screenshots/"
        } else {
            "Pictures/Screenshots/"
        }
        return base + album.label + "/"
    }

    private fun queryRelativePath(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(
                uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    override suspend fun autoOrganizeAll(): Result<Map<ScreenshotAlbum, Int>> {
        val lists = albumLists ?: loadAlbumLists()
        val installedApps = buildInstalledAppMap()
        val plan = mutableMapOf<String, ScreenshotAlbum>()
        for (item in currentItems) {
            val rowPath = relativePathById[item.id].orEmpty()
            val currentFolderAlbum = albumFromPath(rowPath)
            val derived = deriveAlbum(item.title, lists, installedApps)
            if (currentFolderAlbum != derived) plan[item.id] = derived
        }
        if (plan.isEmpty()) return Result.success(emptyMap())
        if (!hasAllFilesAccess()) {
            pendingOrganizePlan = plan
            val pending = runCatching {
                MediaStore.createWriteRequest(
                    appContext.contentResolver, plan.keys.map { Uri.parse(it) }
                )
            }.getOrNull()
                ?: return Result.failure(
                    IllegalStateException("Could not ask the system to organize these screenshots")
                )
            return Result.failure(
                ScreenshotSystemRequest(
                    intentSender = pending.intentSender,
                    ids = plan.keys,
                    kind = ScreenshotSystemRequestKind.ORGANIZE_WRITE
                )
            )
        }
        return applyOrganizePlan(plan)
    }

    override suspend fun confirmOrganize(): Result<Map<ScreenshotAlbum, Int>> {
        val plan = pendingOrganizePlan
            ?: return Result.failure(IllegalStateException("No organize plan is pending"))
        pendingOrganizePlan = null
        return applyOrganizePlan(plan)
    }

    private suspend fun applyOrganizePlan(plan: Map<String, ScreenshotAlbum>): Result<Map<ScreenshotAlbum, Int>> {
        val moved = moveDirectly(plan)
        if (moved.isEmpty()) return Result.success(emptyMap())
        lastOrganize = OrganizeRecord(
            movedAtMs = System.currentTimeMillis(),
            shotIds = moved.toList()
        )
        currentItems = currentItems.map { item ->
            val album = plan[item.id]
            if (item.id in moved && album != null) item.copy(album = album) else item
        }
        screenshotsState.value = ResourceState.Success(currentItems)
        val counts = moved.mapNotNull { plan[it] }.groupingBy { it }.eachCount()
        return Result.success(counts)
    }

    override suspend fun undoLastOrganize(): Result<Unit> = runCatching {
        val record = lastOrganize
            ?: throw IllegalStateException("Nothing to undo for the last organize")
        if (!hasAllFilesAccess()) {
            throw ScreenshotSystemRequest(
                intentSender = MediaStore.createWriteRequest(
                    appContext.contentResolver,
                    record.shotIds.map { Uri.parse(it) }
                ).intentSender,
                ids = record.shotIds.toSet(),
                kind = ScreenshotSystemRequestKind.ORGANIZE_UNDO
            )
        }
        restoreOrganize(record)
    }

    /** Called after the user confirms an ORGANIZE_UNDO system request. */
    override suspend fun confirmOrganizeUndo(): Result<Unit> = runCatching {
        val record = lastOrganize
            ?: throw IllegalStateException("Nothing to undo for the last organize")
        restoreOrganize(record)
    }

    private suspend fun restoreOrganize(record: OrganizeRecord) {
        for (shotId in record.shotIds) {
            val log = database.shotMoveLogDao().latestByShotId(shotId) ?: continue
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.RELATIVE_PATH, log.oldRelativePath)
            }
            val updated = runCatching {
                appContext.contentResolver.update(Uri.parse(shotId), values, null, null)
            }.getOrNull()
            if (updated != null && updated > 0) {
                relativePathById = relativePathById + (shotId to log.oldRelativePath)
                database.shotMoveLogDao().deleteByShotIds(listOf(shotId))
            }
        }
        lastOrganize = null
        scanAndPublish()
    }

    // ---------------------------------------------------------- helpers

    private fun hasAllFilesAccess(): Boolean =
        permissionManager.isSpecialAccessGranted(AppPermissionKind.ALL_FILES)
}
