package com.shabab.rubidium.data.model

enum class CleanCategoryId(
    val title: String,
    val subtitle: String,
    val isDuplicateLink: Boolean = false
) {
    JUNK_FILES("Junk files", "Stale crash dumps & orphaned shards"),
    APP_CACHE("App cache", "Reclaimable shader & media caches"),
    TEMP_LOGS("Temp & logs", "Diagnostic logs & rotated traces"),
    EMPTY_FOLDERS("Empty folders", "Zero-byte directory stubs"),
    RESIDUAL_APKS("Residual APKs", "Already-installed package installers"),
    LARGE_OLD_FILES("Large old files", "Downloads untouched for 90+ days"),
    DUPLICATE_FILES("Duplicate files", "Tap to open Duplicate Finder", isDuplicateLink = true),
    UNUSED_APPS("Unused apps", "Cached artifacts from idle apps"),
    DOWNLOAD_LEFTOVERS("Download leftovers", "Partial .tmp & paused transfers")
}

data class CleanPreviewItem(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long
)

data class CleanCategory(
    val id: CleanCategoryId,
    val sizeBytes: Long,
    val itemCount: Int,
    val enabled: Boolean,
    val previewItems: List<CleanPreviewItem>
)

data class SmartCleanSuggestion(
    val id: String,
    val title: String,
    val subtitle: String,
    val reclaimableBytes: Long,
    val actionLabel: String,
    val targetToolId: String? = null
)

data class StorageInsightNode(
    val id: String,
    val label: String,
    val sizeBytes: Long,
    val sharePercent: Int,
    val targetToolId: String,
    val breakdown: List<Pair<String, Long>>
)

enum class AutoCleanFrequency(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

data class AutoCleanConfig(
    val enabled: Boolean = true,
    val frequency: AutoCleanFrequency = AutoCleanFrequency.WEEKLY,
    val thresholdPercent: Int = 85
)

data class CleanUndoToken(
    val tokenId: String,
    val freedBytes: Long,
    val cleanedCount: Int
)

data class CleanSummary(
    val freedBytes: Long,
    val storageBeforePct: Int,
    val storageAfterPct: Int,
    val cleanedCategoryCount: Int,
    val undoToken: CleanUndoToken,
    val nextSuggestion: SmartCleanSuggestion?
)

sealed interface CleanPhase {
    data object Idle : CleanPhase
    data class Scanning(
        val progress: Float,
        val foundBytes: Long,
        val currentCategory: String
    ) : CleanPhase

    data object Results : CleanPhase
    data class Cleaning(
        val progress: Float,
        val currentCategory: String
    ) : CleanPhase

    data class Success(val summary: CleanSummary) : CleanPhase
}
