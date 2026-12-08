package com.shabab.rubidium.data.real.clean

import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.real.files.TrashRepository
import java.io.File
import kotlinx.coroutines.yield

/**
 * W8.4 — moves the selected Clean categories to the Rubidium trash.
 *
 * Two classes, two fates (prompt §1):
 * - LOW-RISK (Junk, Temp & logs, Empty folders, Rubidium's own app cache):
 *   moved to trash, then permanently purged 10 s later by the repository
 *   unless the user undoes. The purge is the moment space is actually
 *   freed — moving to trash is a rename and frees nothing.
 * - YOUR-CONTENT (Residual APKs, Large old files, Download leftovers):
 *   moved to the 30-day trash and left there. The success screen reports
 *   them as "In trash: X — frees space when emptied".
 * - LINK categories (Duplicates, Unused apps) are never passed here; the
 *   repository filters them out defensively and this executor refuses them
 *   too.
 *
 * Moves are one path at a time (not the batch call): a file that vanished
 * between the scan and the clean (deleted by another app, or moved as
 * part of a parent directory's rename) is skipped as "already gone",
 * never reported as a failure. Empty folders are moved parents-first
 * (shallowest first) so one rename carries the whole empty subtree and
 * the children are then skipped as already gone.
 *
 * The claimed freed bytes come from the trash rows ([TrashItemEntity.sizeBytes],
 * measured by the trash repository at move time), never from the scan's
 * estimates — a file that changed size between scan and clean is counted
 * at its moved size.
 */
class CleanExecutor(
    private val trashRepository: TrashRepository
) {

    data class Outcome(
        /** Every trash row id that was created (low-risk + content). */
        val movedIds: List<String>,
        /** Trash row ids of low-risk items (the 10 s purge targets). */
        val lowRiskIds: List<String>,
        /** Trash row ids of your-content items (stay in trash 30 days). */
        val contentIds: List<String>,
        /** Actual moved bytes of low-risk items (the claimed freed figure). */
        val claimedLowRiskBytes: Long,
        /** Actual moved bytes of your-content items (held in trash). */
        val trashHeldBytes: Long,
        val movedCount: Int,
        /** Paths that could not be moved (rename failed, not merely gone). */
        val failedPaths: List<String>,
        val cleanedCategoryIds: Set<CleanCategoryId>
    )

    suspend fun moveToTrash(
        selectedIds: Set<CleanCategoryId>,
        itemsByCategory: Map<CleanCategoryId, List<CleanItem>>,
        onPhase: suspend (CleanPhase.Cleaning) -> Unit
    ): Outcome {
        val cleanable = selectedIds.filter { !it.isLinkOnly }
        val movedIds = mutableListOf<String>()
        val lowRiskIds = mutableListOf<String>()
        val contentIds = mutableListOf<String>()
        var claimedLowRiskBytes = 0L
        var trashHeldBytes = 0L
        var movedCount = 0
        val failedPaths = mutableListOf<String>()
        val cleaned = mutableSetOf<CleanCategoryId>()

        for ((index, id) in cleanable.withIndex()) {
            val items = itemsByCategory[id].orEmpty()
            onPhase(
                CleanPhase.Cleaning(
                    progress = if (cleanable.isEmpty()) 1f else index.toFloat() / cleanable.size,
                    currentCategory = id.title
                )
            )
            // Empty folders: shallowest first, so one rename carries the
            // whole subtree; files: sorted for a deterministic order.
            val ordered = if (id == CleanCategoryId.EMPTY_FOLDERS) {
                items.sortedBy { CleanMath.segmentsOf(it.path).size }
            } else {
                items.sortedBy { it.path }
            }
            for (item in ordered) {
                yield()
                val source = File(item.path)
                if (!source.exists()) continue // already gone — not a failure
                val move = runCatching {
                    trashRepository.moveToTrash(listOf(item.path))
                }.getOrNull()
                val entity = move?.moved?.firstOrNull()
                if (entity == null) {
                    failedPaths += item.path
                    continue
                }
                movedIds += entity.id
                movedCount++
                if (id in CleanMath.LOW_RISK_CATEGORY_IDS) {
                    lowRiskIds += entity.id
                    claimedLowRiskBytes += entity.sizeBytes
                } else {
                    contentIds += entity.id
                    trashHeldBytes += entity.sizeBytes
                }
            }
            cleaned += id
        }
        onPhase(CleanPhase.Cleaning(progress = 1f, currentCategory = "Finishing"))

        return Outcome(
            movedIds = movedIds,
            lowRiskIds = lowRiskIds,
            contentIds = contentIds,
            claimedLowRiskBytes = claimedLowRiskBytes,
            trashHeldBytes = trashHeldBytes,
            movedCount = movedCount,
            failedPaths = failedPaths,
            cleanedCategoryIds = cleaned
        )
    }
}
