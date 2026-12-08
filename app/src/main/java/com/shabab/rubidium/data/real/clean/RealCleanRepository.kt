package com.shabab.rubidium.data.real.clean

import android.content.Context
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.CleanRepository
import com.shabab.rubidium.data.DuplicateRepository
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.CleanCategory
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.model.CleanPreviewItem
import com.shabab.rubidium.data.model.CleanSummary
import com.shabab.rubidium.data.model.CleanUndoToken
import com.shabab.rubidium.data.model.DuplicateSummary
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SmartCleanSuggestion
import com.shabab.rubidium.data.model.StorageInsightNode
import com.shabab.rubidium.data.real.apps.AppFilters
import com.shabab.rubidium.data.real.files.StorageTotalsReader
import com.shabab.rubidium.data.real.files.TrashRepository
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * W8.4 — the real Clean repository.
 *
 * Owns the whole clean lifecycle:
 * - [runScan]: the filesystem walk ([CleanScanner]) plus the link
 *   categories (duplicates from the W8.3 summary, unused apps from W7.3)
 *   and the app-cache split ([AppCacheReader]); composes the 9 categories,
 *   the insights treemap and the smart suggestions.
 * - [runClean]: moves the selected categories to trash ([CleanExecutor]),
 *   emits the claimed Success, then waits out the 10 s undo window,
 *   purges the low-risk trash rows and emits a second Success with the
 *   MEASURED freed bytes. Your-content items stay in the 30-day trash.
 * - [undoLastClean]: cancels the pending purge and restores the trash
 *   rows to their original paths.
 *
 * Honesty rules enforced here (not just in the UI):
 * - Link categories (Duplicates, Unused apps) are never cleaned, never
 *   counted in the cleanable total and never passed to the executor.
 * - The app-cache category only ever cleans Rubidium's own cache; other
 *   apps' cache is reported, never touched.
 * - The first Success reports the claimed moved bytes; the second reports
 *   the measured free-space delta, and says so ([CleanSummary.freedMeasured]).
 * - Without all-files access the file categories are marked Limited and
 *   the scan only sees what MediaStore shows.
 *
 * The pending purge survives a process death: it is recorded in
 * [CleanSettingsStore] and re-launched from [init]'s sweep. Undo
 * removes the record, so a restored clean is never purged later.
 *
 * `stepDelayMs` (both flows) is the fake's animation pacing and is
 * ignored here: the real scan/clean have natural pacing from the work.
 */
class RealCleanRepository(
    context: Context,
    private val database: RubidiumDatabase,
    private val permissionManager: PermissionManager,
    private val duplicateRepository: DuplicateRepository,
    private val appRepository: AppRepository,
    private val scanner: CleanScanner = CleanScanner(context, permissionManager),
    private val appCacheReader: AppCacheReader = AppCacheReader(context, appRepository),
    private val trashRepository: TrashRepository = TrashRepository(context, database),
    private val totalsReader: StorageTotalsReader = StorageTotalsReader(context),
    private val settingsStore: CleanSettingsStore = CleanSettingsStore(context),
    private val executor: CleanExecutor = CleanExecutor(trashRepository)
) : CleanRepository {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The undo window: low-risk trash rows are purged this long after the clean. */
    private val undoWindowMs: Long = 10_000L

    private val categoriesState =
        MutableStateFlow<ResourceState<List<CleanCategory>>>(ResourceState.Loading)
    private val insightsState = MutableStateFlow<List<StorageInsightNode>>(emptyList())
    private val suggestionsState = MutableStateFlow<List<SmartCleanSuggestion>>(emptyList())
    private val autoCleanState = MutableStateFlow(AutoCleanConfig())

    private var lastScan: CleanScanner.ScanResult? = null
    private var lastAppCache: AppCacheReader.Result? = null
    private var lastDuplicates: DuplicateSummary? = null
    private var lastUnusedApps: List<AppRecord> = emptyList()
    private var lastCategories: List<CleanCategory> = emptyList()
    private var dismissedSuggestions: Map<String, Long> = emptyMap()
    private var disabledCategories: Set<CleanCategoryId> = emptySet()

    private data class UndoRecord(
        val token: CleanUndoToken,
        val trashIds: List<String>,
        val preCleanCategories: List<CleanCategory>
    )

    private val undoRecords = mutableMapOf<String, UndoRecord>()
    private val undoneTokenIds = mutableSetOf<String>()
    private val pendingPurgeJobs = mutableMapOf<String, Job>()
    private val measuredFreed = mutableMapOf<String, Pair<Long, Boolean>>()

    init {
        scope.launch {
            settingsStore.observeAutoClean().collect { autoCleanState.value = it }
        }
        scope.launch {
            settingsStore.observeDismissedSuggestions().collect { dismissed ->
                dismissedSuggestions = dismissed
                recomputeSuggestions()
            }
        }
        scope.launch {
            settingsStore.observeDisabledCategories().collect { disabled ->
                disabledCategories = disabled
                applyEnabledToCategories()
            }
        }
        scope.launch { sweepPendingPurges() }
    }

    // ---------------------------------------------------------- observations

    override fun observeCategories(): Flow<ResourceState<List<CleanCategory>>> =
        categoriesState.asStateFlow()

    override fun observeInsights(): Flow<List<StorageInsightNode>> = insightsState.asStateFlow()

    override fun observeSuggestions(): Flow<List<SmartCleanSuggestion>> =
        suggestionsState.asStateFlow()

    override fun observeAutoClean(): Flow<AutoCleanConfig> = autoCleanState.asStateFlow()

    override suspend fun refresh(simulateError: Boolean) {
        if (lastCategories.isEmpty()) {
            // Nothing to re-emit yet — run a real scan instead.
            runScan().collect {}
            return
        }
        categoriesState.value = ResourceState.Loading
        delay(220L)
        if (simulateError) {
            categoriesState.value =
                ResourceState.Error("Unable to index storage volumes. Tap retry.")
        } else {
            categoriesState.value = ResourceState.Success(lastCategories)
        }
    }

    // ---------------------------------------------------------- scan

    override fun runScan(stepDelayMs: Long): Flow<CleanPhase> = flow {
        emit(CleanPhase.Scanning(0f, 0L, "Starting"))
        categoriesState.value = ResourceState.Loading
        try {
            val totals = runCatching { totalsReader.readTotals() }.getOrNull()
            val totalBytes = totals?.totalBytes ?: 0L
            val duplicates = runCatching { duplicateRepository.observeSummary().first() }.getOrNull()
            val unusedApps = readUnusedApps()
            val usageGranted =
                permissionManager.isSpecialAccessGranted(AppPermissionKind.USAGE_ACCESS)
            val appCache = appCacheReader.read(usageGranted)

            val scan = scanner.scan { phase -> emit(phase) }

            lastScan = scan
            lastAppCache = appCache
            lastDuplicates = duplicates
            lastUnusedApps = unusedApps
            val categories = composeCategories(scan, duplicates, unusedApps, appCache)
            lastCategories = categories
            categoriesState.value = ResourceState.Success(categories)
            insightsState.value = buildInsights(scan, categories, unusedApps, totalBytes)
            recomputeSuggestions()
            emit(CleanPhase.Results)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            categoriesState.value = ResourceState.Error(e.message ?: "Scan failed")
            emit(CleanPhase.Idle)
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun readUnusedApps(): List<AppRecord> {
        val state = withTimeoutOrNull(15_000L) {
            runCatching { appRepository.observeApps().first { it !is ResourceState.Loading } }
                .getOrNull()
        } ?: return emptyList()
        val apps = (state as? ResourceState.Success)?.data ?: return emptyList()
        val now = System.currentTimeMillis()
        return apps.filter { AppFilters.isUnused30d(it, now, appContext.packageName) }
    }

    private fun composeCategories(
        scan: CleanScanner.ScanResult,
        duplicates: DuplicateSummary?,
        unusedApps: List<AppRecord>,
        appCache: AppCacheReader.Result
    ): List<CleanCategory> {
        val byId = scan.categories.associateBy { it.id }.toMutableMap()

        // App cache: only Rubidium's own cache is cleanable; the rest is guidance.
        val ownCachePreview = appCache.ownCacheItems.take(CleanMath.PREVIEW_MAX_ITEMS)
            .mapIndexed { index, item ->
                CleanPreviewItem(
                    id = "appcache_$index",
                    name = item.path.substringAfterLast('/'),
                    path = item.path,
                    sizeBytes = item.sizeBytes
                )
            }
        // Shown as the whole row subtitle, so it stays short; the full
        // guidance lives on the smart suggestion.
        val appCacheSubtitle = when {
            !appCache.usageAccessGranted ->
                "Only Rubidium's own cache is cleared here."
            appCache.crossAppCacheBytes > 0L ->
                "${formatBytes(appCache.crossAppCacheBytes)} across ${appCache.appsWithCache} apps — only Rubidium's own ${formatBytes(appCache.ownCacheBytes)} cleared here."
            else -> "No other app cache found."
        }
        byId[CleanCategoryId.APP_CACHE] = CleanCategory(
            id = CleanCategoryId.APP_CACHE,
            sizeBytes = appCache.ownCacheBytes,
            itemCount = appCache.ownCacheItems.size,
            enabled = CleanCategoryId.APP_CACHE !in disabledCategories,
            previewItems = ownCachePreview,
            subtitleOverride = appCacheSubtitle
        )

        // Duplicates: a link to the Finder, fed by the W8.3 summary.
        byId[CleanCategoryId.DUPLICATE_FILES] = CleanCategory(
            id = CleanCategoryId.DUPLICATE_FILES,
            sizeBytes = duplicates?.wastedBytes ?: 0L,
            itemCount = duplicates?.groups ?: 0,
            enabled = true,
            previewItems = emptyList(),
            subtitleOverride = if (duplicates == null) {
                "No duplicate scan yet — open the Finder to scan"
            } else {
                null
            }
        )

        // Unused apps: a link to the Apps list; size = what uninstalling would free.
        val unusedBytes = unusedApps.sumOf { it.totalSizeBytes }
        byId[CleanCategoryId.UNUSED_APPS] = CleanCategory(
            id = CleanCategoryId.UNUSED_APPS,
            sizeBytes = unusedBytes,
            itemCount = unusedApps.size,
            enabled = true,
            previewItems = unusedApps.sortedByDescending { it.totalSizeBytes }
                .take(5).mapIndexed { index, app ->
                    CleanPreviewItem(
                        id = "unused_$index",
                        name = app.name,
                        path = app.packageName,
                        sizeBytes = app.totalSizeBytes
                    )
                }
        )

        // Limited mode: say so on every file category the walk could not cover.
        val fileIds = listOf(
            CleanCategoryId.JUNK_FILES, CleanCategoryId.TEMP_LOGS,
            CleanCategoryId.EMPTY_FOLDERS, CleanCategoryId.RESIDUAL_APKS,
            CleanCategoryId.LARGE_OLD_FILES, CleanCategoryId.DOWNLOAD_LEFTOVERS
        )
        for (id in fileIds) {
            val cat = byId[id] ?: continue
            byId[id] = cat.copy(
                enabled = id !in disabledCategories,
                subtitleOverride = if (scan.limited) {
                    "Limited — grant all-files access for a full scan"
                } else {
                    cat.subtitleOverride
                }
            )
        }

        // Emit in the enum's (and the fake's) order.
        return CleanCategoryId.entries.mapNotNull { byId[it] }
    }

    private fun buildInsights(
        scan: CleanScanner.ScanResult,
        categories: List<CleanCategory>,
        unusedApps: List<AppRecord>,
        totalBytes: Long
    ): List<StorageInsightNode> {
        val nodes = mutableListOf<StorageInsightNode>()
        val scannedTotal = scan.totalScannedBytes.coerceAtLeast(1L)
        fun share(bytes: Long): Int = ((bytes * 100L) / scannedTotal).toInt().coerceIn(0, 100)

        // By top-level folder (the treemap), top 10 + Other.
        val folders = scan.folderBytes.entries.sortedByDescending { it.value }
        val topFolders = folders.take(10)
        for ((name, bytes) in topFolders) {
            val breakdown = scan.subfolderBytes.entries
                .filter { it.key.startsWith("$name/") }
                .sortedByDescending { it.value }.take(5)
                .map { it.key.substringAfter('/') to it.value }
            nodes += StorageInsightNode(
                id = "folder:$name",
                label = name,
                sizeBytes = bytes,
                sharePercent = share(bytes),
                targetToolId = "files",
                breakdown = breakdown
            )
        }
        val otherBytes = folders.drop(10).sumOf { it.value }
        if (otherBytes > 0L) {
            nodes += StorageInsightNode(
                id = "folder:other",
                label = "Other folders",
                sizeBytes = otherBytes,
                sharePercent = share(otherBytes),
                targetToolId = "files",
                breakdown = emptyList()
            )
        }

        // By category.
        for (cat in categories) {
            if (cat.sizeBytes <= 0L) continue
            nodes += StorageInsightNode(
                id = "cat:${cat.id.name}",
                label = cat.id.title,
                sizeBytes = cat.sizeBytes,
                sharePercent = share(cat.sizeBytes),
                targetToolId = "clean",
                breakdown = emptyList()
            )
        }

        // By app: unused apps (what uninstalling would free).
        if (unusedApps.isNotEmpty()) {
            val unusedBytes = unusedApps.sumOf { it.totalSizeBytes }
            nodes += StorageInsightNode(
                id = "apps_unused",
                label = "Unused apps",
                sizeBytes = unusedBytes,
                sharePercent = share(unusedBytes),
                targetToolId = "apps",
                breakdown = unusedApps.sortedByDescending { it.totalSizeBytes }.take(5)
                    .map { it.name to it.totalSizeBytes }
            )
        }
        return nodes
    }

    private fun recomputeSuggestions() {
        val scan = lastScan ?: return
        val appCache = lastAppCache
        val duplicates = lastDuplicates
        val unusedApps = lastUnusedApps
        val now = System.currentTimeMillis()
        val out = mutableListOf<SmartCleanSuggestion>()

        if (appCache != null && appCache.usageAccessGranted && appCache.crossAppCacheBytes > 0L) {
            out += SmartCleanSuggestion(
                id = "sug_app_cache",
                title = "Clear app caches",
                subtitle = "${formatBytes(appCache.crossAppCacheBytes)} cached across ${appCache.appsWithCache} apps — clear per-app in App info",
                reclaimableBytes = appCache.crossAppCacheBytes,
                actionLabel = "Review apps",
                targetToolId = "apps"
            )
        }
        if (duplicates != null && duplicates.wastedBytes > 0L) {
            out += SmartCleanSuggestion(
                id = "sug_duplicates",
                title = "Duplicates found",
                subtitle = "${formatBytes(duplicates.wastedBytes)} wasted across ${duplicates.groups} groups",
                reclaimableBytes = duplicates.wastedBytes,
                actionLabel = "Open Finder",
                targetToolId = "duplicates"
            )
        }
        if (unusedApps.isNotEmpty()) {
            val bytes = unusedApps.sumOf { it.totalSizeBytes }
            out += SmartCleanSuggestion(
                id = "sug_unused_apps",
                title = "Unused apps",
                subtitle = "${unusedApps.size} apps not used in 30 days — ${formatBytes(bytes)}",
                reclaimableBytes = bytes,
                actionLabel = "Review apps",
                targetToolId = "apps"
            )
        }
        val downloadCat = scan.categories.find { it.id == CleanCategoryId.DOWNLOAD_LEFTOVERS }
        if (downloadCat != null && downloadCat.sizeBytes > 0L) {
            out += SmartCleanSuggestion(
                id = "sug_old_downloads",
                title = "Old downloads",
                subtitle = "${formatBytes(downloadCat.sizeBytes)} in files older than 30 days",
                reclaimableBytes = downloadCat.sizeBytes,
                actionLabel = "Review in Files",
                targetToolId = "files"
            )
        }
        val largeCat = scan.categories.find { it.id == CleanCategoryId.LARGE_OLD_FILES }
        if (largeCat != null && largeCat.sizeBytes > 0L) {
            out += SmartCleanSuggestion(
                id = "sug_large_old",
                title = "Large old files",
                subtitle = "${formatBytes(largeCat.sizeBytes)} in files over 100 MB untouched for 180 days",
                reclaimableBytes = largeCat.sizeBytes,
                actionLabel = "Review in Files",
                targetToolId = "files"
            )
        }

        val visible = out
            .filter { sug ->
                val dismissedAt = dismissedSuggestions[sug.id] ?: return@filter true
                CleanMath.isDismissExpired(dismissedAt, now)
            }
            .sortedByDescending { it.reclaimableBytes }
        suggestionsState.value = visible
    }

    // ---------------------------------------------------------- clean

    override fun runClean(
        selectedIds: Set<CleanCategoryId>,
        stepDelayMs: Long
    ): Flow<CleanPhase> = flow {
        val scan = lastScan
        if (scan == null) {
            emit(CleanPhase.Idle)
            return@flow
        }
        val cleanable = selectedIds.filter { !it.isLinkOnly }.toSet()
        if (cleanable.isEmpty()) {
            emit(CleanPhase.Results)
            return@flow
        }
        val totalsBefore = runCatching { totalsReader.readTotals() }.getOrNull()
        val totalBytes = (totalsBefore?.totalBytes ?: 0L).coerceAtLeast(1L)
        val beforePct = totalsBefore?.let {
            ((it.totalBytes - it.freeBytes) * 100L / totalBytes).toInt().coerceIn(0, 100)
        } ?: 0

        val itemsByCategory = cleanable.associateWith { id ->
            if (id == CleanCategoryId.APP_CACHE) {
                lastAppCache?.ownCacheItems.orEmpty()
            } else {
                scan.fullItems[id].orEmpty()
            }
        }

        val outcome = executor.moveToTrash(cleanable, itemsByCategory) { phase -> emit(phase) }

        val tokenId = UUID.randomUUID().toString()
        val token = CleanUndoToken(
            tokenId = tokenId,
            freedBytes = outcome.claimedLowRiskBytes,
            cleanedCount = outcome.movedCount
        )
        val staleSuggestionIds = cleanable.flatMap { id ->
            when (id) {
                CleanCategoryId.DOWNLOAD_LEFTOVERS -> listOf("sug_old_downloads")
                CleanCategoryId.LARGE_OLD_FILES -> listOf("sug_large_old")
                CleanCategoryId.APP_CACHE -> listOf("sug_app_cache")
                else -> emptyList()
            }
        }.toSet()
        val nextSuggestion = suggestionsState.value.firstOrNull { it.id !in staleSuggestionIds }
        val claimedSummary = CleanSummary(
            freedBytes = outcome.claimedLowRiskBytes,
            storageBeforePct = beforePct,
            storageAfterPct = (beforePct - pctOf(outcome.claimedLowRiskBytes, totalBytes)).coerceAtLeast(0),
            cleanedCategoryCount = outcome.cleanedCategoryIds.size,
            undoToken = token,
            nextSuggestion = nextSuggestion,
            trashHeldBytes = outcome.trashHeldBytes,
            freedMeasured = false
        )

        undoRecords[tokenId] = UndoRecord(
            token = token,
            trashIds = outcome.movedIds,
            preCleanCategories = lastCategories
        )
        val purgeEntry = CleanSettingsStore.PendingPurge(
            tokenId = tokenId,
            lowRiskTrashIds = outcome.lowRiskIds,
            claimedBytes = outcome.claimedLowRiskBytes,
            purgeAtMs = System.currentTimeMillis() + undoWindowMs
        )
        runCatching { settingsStore.savePendingPurge(purgeEntry) }
        val purgeJob = launchPurgeJob(purgeEntry)

        // Zero the cleaned categories in the UI state.
        val updatedCategories = lastCategories.map { cat ->
            if (cat.id in outcome.cleanedCategoryIds) {
                cat.copy(sizeBytes = 0L, itemCount = 0, previewItems = emptyList(), subtitleOverride = null)
            } else {
                cat
            }
        }
        lastCategories = updatedCategories
        categoriesState.value = ResourceState.Success(updatedCategories)

        emit(CleanPhase.Success(claimedSummary))

        // Wait out the undo window, then report the measured figure. If
        // the user starts a new scan meanwhile this join is cancelled, but
        // the purge job (repo scope) keeps running and still frees the space.
        purgeJob.join()
        if (tokenId in undoneTokenIds) return@flow
        val (measuredBytes, isMeasured) = measuredFreed[tokenId]
            ?: (outcome.claimedLowRiskBytes to false)
        if (isMeasured) {
            val measuredSummary = claimedSummary.copy(
                freedBytes = measuredBytes,
                storageAfterPct = (beforePct - pctOf(measuredBytes, totalBytes)).coerceAtLeast(0),
                freedMeasured = true
            )
            emit(CleanPhase.Success(measuredSummary))
        }
    }.flowOn(Dispatchers.IO)

    private fun launchPurgeJob(entry: CleanSettingsStore.PendingPurge): Job {
        val existing = pendingPurgeJobs[entry.tokenId]
        if (existing?.isActive == true) return existing
        val job = scope.launch {
            val waitMs = entry.purgeAtMs - System.currentTimeMillis()
            if (waitMs > 0) delay(waitMs)
            if (entry.tokenId in undoneTokenIds) return@launch
            val freeBefore = runCatching { totalsReader.readTotals().freeBytes }.getOrDefault(0L)
            runCatching { trashRepository.deleteForever(entry.lowRiskTrashIds) }
            val freeAfter = runCatching { totalsReader.readTotals().freeBytes }.getOrDefault(0L)
            measuredFreed[entry.tokenId] =
                CleanMath.measuredFreed(entry.claimedBytes, freeAfter - freeBefore)
            runCatching { settingsStore.removePendingPurge(entry.tokenId) }
        }
        pendingPurgeJobs[entry.tokenId] = job
        return job
    }

    private suspend fun sweepPendingPurges() {
        val pending = runCatching { settingsStore.observePendingPurges().first() }.getOrNull()
            ?: return
        for (entry in pending) launchPurgeJob(entry)
    }

    override suspend fun undoLastClean(token: CleanUndoToken): Result<Unit> = runCatching {
        val record = undoRecords[token.tokenId]
            ?: throw IllegalStateException("Nothing to undo for this clean")
        undoneTokenIds += token.tokenId
        pendingPurgeJobs[token.tokenId]?.cancel()
        runCatching { settingsStore.removePendingPurge(token.tokenId) }
        val restored = trashRepository.restore(record.trashIds)
        if (restored.isEmpty()) {
            throw IllegalStateException("Nothing left to restore — the trash was already purged")
        }
        lastCategories = record.preCleanCategories
        categoriesState.value = ResourceState.Success(record.preCleanCategories)
        undoRecords.remove(token.tokenId)
    }

    /**
     * W8.4 — permanently empties the Rubidium trash (the success screen's
     * "Empty trash now"). Returns the bytes that were held in trash (and
     * are now actually freed). The pending low-risk purge for an open
     * undo window is left alone — its rows are already gone, so its
     * delete is a harmless no-op, and the undo itself will fail honestly
     * because there is nothing left to restore.
     */
    override suspend fun emptyTrashNow(): Result<Long> = runCatching {
        val held = trashRepository.trashSizeBytes()
        trashRepository.emptyTrash()
        held
    }

    // ---------------------------------------------------------- settings

    override suspend fun dismissSuggestion(id: String) {
        settingsStore.dismissSuggestion(id)
    }

    override suspend fun restoreSuggestions() {
        settingsStore.restoreSuggestions()
    }

    override suspend fun setCategoryEnabled(id: CleanCategoryId, enabled: Boolean) {
        settingsStore.setCategoryEnabled(id, enabled)
        applyEnabledToCategories()
    }

    override suspend fun applySuggestion(id: String): Result<String> {
        // Every real suggestion is navigational (targetToolId set); the
        // ViewModel navigates before ever calling this. A null-target
        // suggestion cannot be applied from here.
        return Result.failure(
            IllegalStateException("This suggestion opens a tool — use its action instead")
        )
    }

    override suspend fun updateAutoClean(transform: (AutoCleanConfig) -> AutoCleanConfig) {
        val current = settingsStore.observeAutoClean().first()
        settingsStore.updateAutoClean(transform(current))
    }

    private fun applyEnabledToCategories() {
        if (lastCategories.isEmpty()) return
        val updated = lastCategories.map { cat ->
            // Link categories are always enabled in the model (their switch
            // is not shown); keep them enabled regardless of the stored set.
            if (cat.id.isLinkOnly) cat.copy(enabled = true)
            else cat.copy(enabled = cat.id !in disabledCategories)
        }
        lastCategories = updated
        categoriesState.value = ResourceState.Success(updated)
    }

    private fun pctOf(bytes: Long, totalBytes: Long): Int =
        if (totalBytes <= 0L) 0 else ((bytes * 100L) / totalBytes).toInt().coerceIn(0, 100)

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        return if (unit == 0) "${bytes} B" else "%.1f %s".format(value, units[unit])
    }
}
