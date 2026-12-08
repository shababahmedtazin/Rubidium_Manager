package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.DuplicateRepository
import com.shabab.rubidium.data.model.DuplicateSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/**
 * W8.3 — preview-mode duplicate repository. The fake file index already
 * seeds duplicate groups on its nodes, so the fake scan just completes
 * quickly with no groups of its own; the ViewModel reads the groups from
 * the nodes, exactly as it does after a real scan stamps them.
 */
class FakeDuplicateRepository : DuplicateRepository {

    override fun scan(): Flow<DuplicateRepository.ScanState> = flow {
        emit(
            DuplicateRepository.ScanState(
                phase = DuplicateRepository.ScanState.Phase.WALKING,
                isScanning = true,
                filesScanned = 0,
                totalFiles = 0,
                currentDir = "",
                groupsFound = 0,
                wastedBytes = 0L,
                cacheHits = 0,
                limited = false
            )
        )
        delay(300L)
        emit(
            DuplicateRepository.ScanState(
                phase = DuplicateRepository.ScanState.Phase.DONE,
                isScanning = false,
                filesScanned = 0,
                totalFiles = 0,
                currentDir = "",
                groupsFound = 0,
                wastedBytes = 0L,
                cacheHits = 0,
                limited = false,
                groups = emptyList()
            )
        )
    }

    override fun observeSummary(): Flow<DuplicateSummary?> = flowOf(null)
}
