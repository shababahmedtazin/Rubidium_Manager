package com.shabab.rubidium.data.real.files

import android.content.Context
import com.shabab.rubidium.data.DuplicateRepository
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.local.FileHashEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.DuplicateSummary
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.real.files.DuplicateMath.DupCandidate
import com.shabab.rubidium.data.real.files.DuplicateMath.DupFile
import com.shabab.rubidium.data.real.files.DuplicateMath.DupGroupResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * W8.3 — the real Duplicate Finder (prompt §W8.3). Three stages, all over
 * real filesystem data — no invented sizes, counts or groups:
 *
 *  1. enumerate candidates (full walk with all-files access, MediaStore
 *     index without it) and group by exact size;
 *  2. partial hash = SHA-256(first 4 KB ++ last 4 KB ++ size), reusing the
 *     Room `file_hash` cache while (size, mtime) are unchanged;
 *  3. full SHA-256 streamed with a 1 MB buffer (max 3 concurrent), then a
 *     byte-compare of the first/last 64 KB against the group's first file
 *     — a hash collision or a file that changed mid-scan can never be
 *     reported as a duplicate.
 *
 * Hardlinks (same st_dev + st_ino) are dropped in stage 1: they are one
 * file on disk, not duplicates. Deleting duplicates is the ViewModel's job
 * (via FileRepository.deleteNodesToTrash); this repository only finds them.
 *
 * Lifecycle: the scan runs on Dispatchers.IO and is cancelled by cancelling
 * the collecting coroutine (the ViewModel's scan job). When memory runs low
 * the hashing pauses 500 ms per batch instead of pushing the device into
 * a kill; the walk itself is cheap (stat + list only) and is not paused.
 */
class RealDuplicateRepository(
    context: Context,
    private val database: RubidiumDatabase,
    private val permissionManager: PermissionManager,
    private val fileScanner: FileIndexScanner = FileIndexScanner(context),
    private val dupScanner: DuplicateScanner = DuplicateScanner(context),
    private val summaryStore: DuplicateSummaryStore = DuplicateSummaryStore(context)
) : DuplicateRepository {

    private val appContext = context.applicationContext

    override fun observeSummary(): Flow<DuplicateSummary?> = summaryStore.observe()

    override fun scan(): Flow<DuplicateRepository.ScanState> = flow {
        val allFiles = permissionManager.isSpecialAccessGranted(AppPermissionKind.ALL_FILES)
        val totals = StorageTotalsReader(appContext).readTotals()
        val sdRoot = totals.sdRootPath

        var cacheHits = 0
        var filesScanned = 0

        // -- Stage 0: enumerate -------------------------------------------
        val candidates: List<DupCandidate>
        if (allFiles) {
            val roots = listOfNotNull(
                File(dupScanner.internalRoot),
                sdRoot?.let { File(it) }
            )
            candidates = dupScanner.walkCandidates(roots) { n, dir ->
                filesScanned = n
                emit(
                    DuplicateRepository.ScanState(
                        phase = DuplicateRepository.ScanState.Phase.WALKING,
                        isScanning = true,
                        filesScanned = n,
                        totalFiles = n,
                        currentDir = dir,
                        groupsFound = 0,
                        wastedBytes = 0L,
                        cacheHits = cacheHits,
                        limited = false
                    )
                )
            }
        } else {
            // Limited mode: only media the MediaStore index can see
            // (prompt §W8.3). Paths come from the index; inodes are null
            // (the stage-1 stat runs per file and may fail on unreadable
            // media — null inodes are never dropped, see DuplicateMath).
            val nodes = fileScanner.scan(false, sdRoot).nodes
            candidates = nodes
                .filter { it.type != FileType.FOLDER && it.sizeBytes >= DuplicateMath.MIN_SIZE_BYTES }
                .map {
                    DupCandidate(
                        path = it.path,
                        sizeBytes = it.sizeBytes,
                        modifiedMillis = it.modifiedMillis
                    )
                }
            filesScanned = candidates.size
            emit(
                DuplicateRepository.ScanState(
                    phase = DuplicateRepository.ScanState.Phase.WALKING,
                    isScanning = true,
                    filesScanned = filesScanned,
                    totalFiles = filesScanned,
                    currentDir = "",
                    groupsFound = 0,
                    wastedBytes = 0L,
                    cacheHits = 0,
                    limited = true
                )
            )
        }
        val totalFiles = candidates.size

        // -- Stage 1: group by size, drop hardlinks ------------------------
        val sizeGroups = DuplicateMath.groupBySize(candidates)
            .mapValues { (_, files) -> DuplicateMath.dropSameInode(files) }
            .filterValues { it.size > 1 }
        if (sizeGroups.isEmpty()) {
            finish(emptyList(), totalFiles, cacheHits, !allFiles, emptyList(), candidates)
            return@flow
        }

        // -- Stage 2: partial hash (cache-aware, 3 concurrent) -------------
        val dao = database.fileHashDao()
        val partialGroups = mutableMapOf<String, MutableList<DupCandidate>>()
        val partialUpserts = mutableListOf<FileHashEntity>()
        var hashedSoFar = 0
        for ((size, files) in sizeGroups) {
            if (dupScanner.isLowMemory()) delay(500L)
            val semaphore = Semaphore(DuplicateMath.HASH_CONCURRENCY)
            val results = coroutineScope {
                files.map { candidate ->
                    async {
                        semaphore.withPermit {
                            val cached = runCatching { dao.getByPath(candidate.path) }.getOrNull()
                            val valid = cached != null && DuplicateMath.isCacheValid(
                                cached.sizeBytes, cached.modifiedMillis,
                                candidate.sizeBytes, candidate.modifiedMillis
                            )
                            if (valid && cached.partialHash != null) {
                                cacheHits++
                                candidate to cached.partialHash
                            } else {
                                val hash = dupScanner.partialHashFile(
                                    File(candidate.path), candidate.sizeBytes
                                )
                                if (hash != null) {
                                    partialUpserts += FileHashEntity(
                                        path = candidate.path,
                                        sizeBytes = candidate.sizeBytes,
                                        modifiedMillis = candidate.modifiedMillis,
                                        partialHash = hash,
                                        fullHash = cached?.fullHash?.takeIf { valid }
                                    )
                                }
                                candidate to hash
                            }
                        }
                    }
                }.map { it.await() }
            }
            for ((candidate, hash) in results) {
                if (hash == null) continue // unreadable file: excluded, never reported
                partialGroups.getOrPut("${candidate.sizeBytes}:$hash") { mutableListOf() } += candidate
            }
            hashedSoFar += files.size
            emit(
                DuplicateRepository.ScanState(
                    phase = DuplicateRepository.ScanState.Phase.PARTIAL_HASH,
                    isScanning = true,
                    filesScanned = hashedSoFar,
                    totalFiles = totalFiles,
                    currentDir = "",
                    groupsFound = 0,
                    wastedBytes = 0L,
                    cacheHits = cacheHits,
                    limited = !allFiles
                )
            )
        }
        val partialCandidates = partialGroups.values.filter { it.size > 1 }
        if (partialCandidates.isEmpty()) {
            finish(emptyList(), totalFiles, cacheHits, !allFiles, partialUpserts, candidates)
            return@flow
        }

        // -- Stage 3: full hash (cache-aware, 3 concurrent) + verify -------
        val fullUpserts = mutableListOf<FileHashEntity>()
        val confirmed = mutableListOf<DupGroupResult>()
        var fullHashedSoFar = 0
        for (group in partialCandidates) {
            if (dupScanner.isLowMemory()) delay(500L)
            val semaphore = Semaphore(DuplicateMath.HASH_CONCURRENCY)
            val hashed = coroutineScope {
                group.map { candidate ->
                    async {
                        semaphore.withPermit {
                            val cached = runCatching { dao.getByPath(candidate.path) }.getOrNull()
                            val valid = cached != null && DuplicateMath.isCacheValid(
                                cached.sizeBytes, cached.modifiedMillis,
                                candidate.sizeBytes, candidate.modifiedMillis
                            )
                            if (valid && cached.fullHash != null) {
                                cacheHits++
                                candidate to cached.fullHash
                            } else {
                                val hash = dupScanner.fullHashFile(File(candidate.path))
                                if (hash != null) {
                                    fullUpserts += FileHashEntity(
                                        path = candidate.path,
                                        sizeBytes = candidate.sizeBytes,
                                        modifiedMillis = candidate.modifiedMillis,
                                        partialHash = cached?.partialHash?.takeIf { valid },
                                        fullHash = hash
                                    )
                                }
                                candidate to hash
                            }
                        }
                    }
                }.map { it.await() }
            }
            val byFullHash = hashed
                .filter { it.second != null }
                .groupBy({ it.second!! }, { it.first })
                .filterValues { it.size > 1 }
            for ((hash, files) in byFullHash) {
                val first = File(files.first().path)
                val verified = files.filter {
                    it.path == first.absolutePath ||
                        dupScanner.verifyEqual(first, File(it.path), it.sizeBytes)
                }
                if (verified.size < 2) continue
                val size = verified.first().sizeBytes
                val rep = verified.first()
                confirmed += DupGroupResult(
                    hash = hash,
                    sizeBytes = size,
                    files = verified.map {
                        DupFile(
                            path = it.path,
                            sizeBytes = it.sizeBytes,
                            modifiedMillis = it.modifiedMillis,
                            folderScore = FileIndexMath.folderScore(
                                it.path.substringBeforeLast('/', "")
                            ),
                            dev = it.dev,
                            ino = it.ino
                        )
                    },
                    category = DuplicateMath.categoryFor(
                        FileIndexMath.classifyByExtension(File(rep.path).name)
                    )
                )
            }
            fullHashedSoFar += group.size
            emit(
                DuplicateRepository.ScanState(
                    phase = DuplicateRepository.ScanState.Phase.FULL_HASH,
                    isScanning = true,
                    filesScanned = fullHashedSoFar,
                    totalFiles = totalFiles,
                    currentDir = "",
                    groupsFound = confirmed.size,
                    wastedBytes = confirmed.sumOf { it.wastedBytes },
                    cacheHits = cacheHits,
                    limited = !allFiles
                )
            )
        }

        val sorted = confirmed.sortedByDescending { it.wastedBytes }
        finish(sorted, totalFiles, cacheHits, !allFiles, partialUpserts + fullUpserts, candidates)
    }.flowOn(Dispatchers.IO)

    /**
     * Terminal step: persist the hash rows (chunked — SQLite binds at most
     * 999 variables), drop rows for paths the scan no longer sees, save the
     * summary, then emit the DONE state carrying the groups.
     */
    private suspend fun FlowCollector<DuplicateRepository.ScanState>.finish(
        groups: List<DupGroupResult>,
        totalFiles: Int,
        cacheHits: Int,
        limited: Boolean,
        upserts: List<FileHashEntity>,
        candidates: List<DupCandidate>
    ) {
        val dao = database.fileHashDao()
        upserts.chunked(500).forEach { chunk ->
            runCatching { dao.upsertAll(chunk) }
        }
        runCatching {
            val seen = candidates.map { it.path }.toSet()
            val stale = dao.getAllPaths().filter { it !in seen }
            stale.chunked(500).forEach { chunk -> dao.deleteByPaths(chunk) }
        }
        summaryStore.save(
            DuplicateSummary(
                groups = groups.size,
                wastedBytes = groups.sumOf { it.wastedBytes },
                scannedAtMs = System.currentTimeMillis()
            )
        )
        emit(
            DuplicateRepository.ScanState(
                phase = DuplicateRepository.ScanState.Phase.DONE,
                isScanning = false,
                filesScanned = totalFiles,
                totalFiles = totalFiles,
                currentDir = "",
                groupsFound = groups.size,
                wastedBytes = groups.sumOf { it.wastedBytes },
                cacheHits = cacheHits,
                limited = limited,
                groups = groups
            )
        )
    }
}
