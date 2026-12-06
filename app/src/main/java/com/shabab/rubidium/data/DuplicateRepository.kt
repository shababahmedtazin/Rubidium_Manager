package com.shabab.rubidium.data

import com.shabab.rubidium.data.model.DuplicateSummary
import com.shabab.rubidium.data.real.files.DuplicateMath.DupGroupResult
import kotlinx.coroutines.flow.Flow

/**
 * W8.3 — the Duplicate Finder repository. The scan runs the three-stage
 * pipeline (size → partial hash → full hash + byte-verify) and emits live
 * progress; the last result is persisted as a [DuplicateSummary] in
 * DataStore for the Files home row and the Clean category (W8.4).
 */
interface DuplicateRepository {

    data class ScanState(
        val phase: Phase,
        val isScanning: Boolean,
        val filesScanned: Int,
        val totalFiles: Int,
        val currentDir: String,
        val groupsFound: Int,
        val wastedBytes: Long,
        val cacheHits: Int,
        /** True when the scan ran MediaStore-scoped (no all-files access). */
        val limited: Boolean,
        /** The confirmed groups — set only on [Phase.DONE]. */
        val groups: List<DupGroupResult>? = null
    ) {
        enum class Phase { WALKING, PARTIAL_HASH, FULL_HASH, DONE, CANCELLED }
    }

    /**
     * Runs a full duplicate scan. Cancelling the collecting coroutine stops
     * the scan (the walk yields per directory, hashing yields per chunk);
     * the flow then completes without a DONE state.
     */
    fun scan(): Flow<ScanState>

    /** The last finished scan's summary, null until the first scan. */
    fun observeSummary(): Flow<DuplicateSummary?>
}
