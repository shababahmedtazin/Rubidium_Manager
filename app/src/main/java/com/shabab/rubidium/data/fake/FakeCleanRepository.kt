package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.CleanRepository
import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.CleanCategory
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.model.CleanPreviewItem
import com.shabab.rubidium.data.model.CleanSummary
import com.shabab.rubidium.data.model.CleanUndoToken
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SmartCleanSuggestion
import com.shabab.rubidium.data.model.StorageInsightNode
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

class FakeCleanRepository : CleanRepository {

    private var currentCategories = buildSeedCategories()
    private val categoriesState = MutableStateFlow<ResourceState<List<CleanCategory>>>(
        ResourceState.Success(currentCategories)
    )
    private val suggestionsState = MutableStateFlow(buildSeedSuggestions())
    private val insightsState = MutableStateFlow(buildSeedInsights())
    private val autoCleanState = MutableStateFlow(AutoCleanConfig())

    private var storageUsedPct = 71
    private val undoSnapshots = mutableMapOf<String, Pair<List<CleanCategory>, Int>>()

    override fun observeCategories(): Flow<ResourceState<List<CleanCategory>>> =
        categoriesState.asStateFlow()

    override fun observeSuggestions(): Flow<List<SmartCleanSuggestion>> =
        suggestionsState.asStateFlow()

    override fun observeInsights(): Flow<List<StorageInsightNode>> =
        insightsState.asStateFlow()

    override fun observeAutoClean(): Flow<AutoCleanConfig> =
        autoCleanState.asStateFlow()

    override fun runScan(stepDelayMs: Long): Flow<CleanPhase> = flow {
        currentCategories = buildSeedCategories()
        categoriesState.value = ResourceState.Success(currentCategories)
        storageUsedPct = 71

        val enabledCats = currentCategories.filter { it.sizeBytes > 0L }
        var runningBytes = 0L
        val total = enabledCats.size.coerceAtLeast(1)
        enabledCats.forEachIndexed { index, cat ->
            runningBytes += cat.sizeBytes
            emit(
                CleanPhase.Scanning(
                    progress = (index + 1).toFloat() / total.toFloat(),
                    foundBytes = runningBytes,
                    currentCategory = cat.id.title
                )
            )
            if (stepDelayMs > 0L) delay(stepDelayMs)
        }
        emit(CleanPhase.Results)
    }

    override fun runClean(
        selectedIds: Set<CleanCategoryId>,
        stepDelayMs: Long
    ): Flow<CleanPhase> = flow {
        val snapshot = currentCategories.map { it.copy() }
        val beforePct = storageUsedPct
        val toClean = currentCategories.filter { it.id in selectedIds && it.sizeBytes > 0L }
        val totalToClean = toClean.size.coerceAtLeast(1)

        toClean.forEachIndexed { idx, cat ->
            emit(
                CleanPhase.Cleaning(
                    progress = (idx + 1).toFloat() / totalToClean.toFloat(),
                    currentCategory = cat.id.title
                )
            )
            if (stepDelayMs > 0L) delay(stepDelayMs)
        }

        val freedBytes = toClean.sumOf { it.sizeBytes }
        currentCategories = currentCategories.map { cat ->
            if (cat.id in selectedIds) {
                cat.copy(sizeBytes = 0L, itemCount = 0, previewItems = emptyList())
            } else {
                cat
            }
        }
        categoriesState.value = ResourceState.Success(currentCategories)

        // 256 GB phone storage -> compute realistic drop (~7% for 2.4 GB visual feedback: 71% -> 64%)
        val drop = ((freedBytes.toDouble() / (256.0 * 1024.0 * 1024.0 * 1024.0)) * 750.0)
            .roundToInt()
            .coerceIn(if (freedBytes > 0L) 1 else 0, 12)
        val afterPct = (beforePct - drop).coerceAtLeast(18)
        storageUsedPct = afterPct

        val tokenId = UUID.randomUUID().toString()
        undoSnapshots[tokenId] = snapshot to beforePct

        val nextSuggestion = suggestionsState.value.firstOrNull()
        emit(
            CleanPhase.Success(
                summary = CleanSummary(
                    freedBytes = freedBytes,
                    storageBeforePct = beforePct,
                    storageAfterPct = afterPct,
                    cleanedCategoryCount = toClean.size,
                    undoToken = CleanUndoToken(
                        tokenId = tokenId,
                        freedBytes = freedBytes,
                        cleanedCount = toClean.size
                    ),
                    nextSuggestion = nextSuggestion
                )
            )
        )
    }

    override suspend fun setCategoryEnabled(id: CleanCategoryId, enabled: Boolean) {
        currentCategories = currentCategories.map { cat ->
            if (cat.id == id) cat.copy(enabled = enabled) else cat
        }
        categoriesState.value = ResourceState.Success(currentCategories)
    }

    override suspend fun undoLastClean(token: CleanUndoToken): Result<Unit> {
        val saved = undoSnapshots.remove(token.tokenId)
            ?: return Result.failure(IllegalStateException("Clean undo session expired"))
        currentCategories = saved.first
        storageUsedPct = saved.second
        categoriesState.value = ResourceState.Success(currentCategories)
        return Result.success(Unit)
    }

    override suspend fun dismissSuggestion(id: String) {
        suggestionsState.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun restoreSuggestions() {
        suggestionsState.value = buildSeedSuggestions()
    }

    override suspend fun applySuggestion(id: String): Result<String> {
        val target = suggestionsState.value.firstOrNull { it.id == id }
            ?: return Result.failure(IllegalArgumentException("Suggestion not found"))
        suggestionsState.update { list -> list.filterNot { it.id == id } }
        return Result.success("${target.title} queued")
    }

    override suspend fun updateAutoClean(transform: (AutoCleanConfig) -> AutoCleanConfig) {
        autoCleanState.update(transform)
    }

    override suspend fun refresh(simulateError: Boolean) {
        categoriesState.value = ResourceState.Loading
        delay(220L)
        if (simulateError) {
            categoriesState.value = ResourceState.Error("Unable to index storage volumes. Tap retry.")
        } else {
            categoriesState.value = ResourceState.Success(currentCategories)
        }
    }

    private fun buildSeedCategories(): List<CleanCategory> {
        val mb = 1024L * 1024L
        return listOf(
            CleanCategory(
                id = CleanCategoryId.JUNK_FILES,
                sizeBytes = 584L * mb,
                itemCount = 142,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("j1", "crash_dump_2025_03.dmp", "/data/tombstones/crash_03.dmp", 214L * mb),
                    CleanPreviewItem("j2", "anr_trace_bundle.gz", "/data/anr/anr_trace_bundle.gz", 198L * mb),
                    CleanPreviewItem("j3", "orphan_dex_shard.odex", "/data/dalvik-cache/orphan.odex", 172L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.APP_CACHE,
                sizeBytes = 692L * mb,
                itemCount = 38,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("c1", "Chrome WebView cache", "/Android/data/com.android.chrome/cache", 268L * mb),
                    CleanPreviewItem("c2", "Maps vector tiles", "/Android/data/com.google.maps/cache", 236L * mb),
                    CleanPreviewItem("c3", "Spotify audio buffer", "/Android/data/com.spotify.music/cache", 188L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.TEMP_LOGS,
                sizeBytes = 204L * mb,
                itemCount = 67,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("t1", "logcat_rot_04.txt", "/cache/logs/logcat_rot_04.txt", 92L * mb),
                    CleanPreviewItem("t2", "vulkan_pipeline.tmp", "/cache/shaders/vulkan_pipeline.tmp", 64L * mb),
                    CleanPreviewItem("t3", "modem_diag_dump.bin", "/cache/logs/modem_diag_dump.bin", 48L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.EMPTY_FOLDERS,
                sizeBytes = 4L * mb,
                itemCount = 29,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("e1", "DCIM/.thumbnails_old", "/storage/emulated/0/DCIM/.thumbnails_old", 2L * mb),
                    CleanPreviewItem("e2", "Android/obb/uninstalled.app", "/Android/obb/uninstalled.app", 1L * mb),
                    CleanPreviewItem("e3", "Download/extracted_tmp", "/Download/extracted_tmp", 1L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.RESIDUAL_APKS,
                sizeBytes = 286L * mb,
                itemCount = 6,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("a1", "rubidium_v2.4.1_release.apk", "/Download/rubidium_v2.4.1_release.apk", 112L * mb),
                    CleanPreviewItem("a2", "obsidian_1.7.7.apk", "/Download/obsidian_1.7.7.apk", 96L * mb),
                    CleanPreviewItem("a3", "retroarch_nightly.apk", "/Download/retroarch_nightly.apk", 78L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.LARGE_OLD_FILES,
                sizeBytes = 342L * mb,
                itemCount = 5,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("l1", "lineage_ota_archive.zip", "/Download/lineage_ota_archive.zip", 184L * mb),
                    CleanPreviewItem("l2", "workshop_4k_cut.mp4", "/Movies/Exports/workshop_4k_cut.mp4", 158L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.DUPLICATE_FILES,
                sizeBytes = 185L * mb,
                itemCount = 11,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("d1", "sunset_panorama_copy.dng", "/Download/sunset_panorama_copy.dng", 82L * mb),
                    CleanPreviewItem("d2", "q4_deck_final_v2.pdf", "/Documents/q4_deck_final_v2.pdf", 64L * mb),
                    CleanPreviewItem("d3", "camera_clip_dup.mp4", "/WhatsApp/Media/camera_clip_dup.mp4", 39L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.UNUSED_APPS,
                sizeBytes = 108L * mb,
                itemCount = 4,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("u1", "Flight Radar Offline Pack", "/Android/data/com.flight.pack/cache", 58L * mb),
                    CleanPreviewItem("u2", "Photo Lab Filters Pack", "/Android/data/com.photolab/cache", 50L * mb)
                )
            ),
            CleanCategory(
                id = CleanCategoryId.DOWNLOAD_LEFTOVERS,
                sizeBytes = 52L * mb,
                itemCount = 9,
                enabled = true,
                previewItems = listOf(
                    CleanPreviewItem("dl1", "ubuntu-arm64.iso.crdownload", "/Download/ubuntu-arm64.iso.crdownload", 34L * mb),
                    CleanPreviewItem("dl2", "podcast_ep94.tmp", "/Download/podcast_ep94.tmp", 18L * mb)
                )
            )
        )
    }

    private fun buildSeedSuggestions(): List<SmartCleanSuggestion> {
        val mb = 1024L * 1024L
        return listOf(
            SmartCleanSuggestion(
                id = "sug_old_videos",
                title = "Move old videos to SD/cloud",
                subtitle = "14 clips older than 120 days sit on internal flash",
                reclaimableBytes = 1640L * mb,
                actionLabel = "Review",
                targetToolId = "files"
            ),
            SmartCleanSuggestion(
                id = "sug_unused_apps",
                title = "Uninstall unused apps",
                subtitle = "4 apps haven't been opened in 90+ days",
                reclaimableBytes = 920L * mb,
                actionLabel = "Inspect",
                targetToolId = "apps"
            ),
            SmartCleanSuggestion(
                id = "sug_chat_media",
                title = "Clear chat media",
                subtitle = "Forwarded GIFs, voice notes & group thumbnails",
                reclaimableBytes = 640L * mb,
                actionLabel = "Sweep",
                targetToolId = null
            )
        )
    }

    private fun buildSeedInsights(): List<StorageInsightNode> {
        val gb = 1024L * 1024L * 1024L
        val mb = 1024L * 1024L
        return listOf(
            StorageInsightNode(
                id = "ins_media",
                label = "Media & Video",
                sizeBytes = 68L * gb,
                sharePercent = 37,
                targetToolId = "files",
                breakdown = listOf(
                    "4K Camera Clips" to 38L * gb,
                    "Screenshots & Edits" to 16L * gb,
                    "Offline Playlists" to 14L * gb
                )
            ),
            StorageInsightNode(
                id = "ins_apps",
                label = "Apps & Data",
                sizeBytes = 52L * gb,
                sharePercent = 28,
                targetToolId = "apps",
                breakdown = listOf(
                    "Games & Assets" to 26L * gb,
                    "Social & Messaging" to 17L * gb,
                    "Productivity" to 9L * gb
                )
            ),
            StorageInsightNode(
                id = "ins_chat",
                label = "Chat Media",
                sizeBytes = 24L * gb,
                sharePercent = 13,
                targetToolId = "screenshots",
                breakdown = listOf(
                    "Forwarded Videos" to 14L * gb,
                    "Chat Screenshots" to 6L * gb,
                    "Voice Notes" to 4L * gb
                )
            ),
            StorageInsightNode(
                id = "ins_downloads",
                label = "Downloads",
                sizeBytes = 18L * gb,
                sharePercent = 10,
                targetToolId = "files",
                breakdown = listOf(
                    "Archives & ISOs" to 11L * gb,
                    "Residual APKs" to 4L * gb,
                    "Documents & PDFs" to 3L * gb
                )
            ),
            StorageInsightNode(
                id = "ins_cache",
                label = "Reclaimable Cache",
                sizeBytes = 12L * gb,
                sharePercent = 7,
                targetToolId = "clean",
                breakdown = listOf(
                    "Browser & Maps Cache" to (692L * mb + 4L * gb),
                    "Junk & Logs" to 3L * gb,
                    "Duplicates" to 4L * gb
                )
            ),
            StorageInsightNode(
                id = "ins_docs",
                label = "Docs & Vault",
                sizeBytes = 9L * gb,
                sharePercent = 5,
                targetToolId = "files",
                breakdown = listOf(
                    "Encrypted Backups" to 5L * gb,
                    "Tax & Legal PDFs" to 4L * gb
                )
            )
        )
    }
}
