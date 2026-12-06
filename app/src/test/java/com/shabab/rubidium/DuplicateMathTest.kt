package com.shabab.rubidium

import com.shabab.rubidium.data.model.DuplicateFilter
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.model.SmartSelectRule
import com.shabab.rubidium.data.real.files.DuplicateMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W8.3 — unit tests for the pure duplicate-finder math. Grouping stages run
 * against in-memory fixtures (no filesystem); hashing uses fixed byte arrays.
 */
class DuplicateMathTest {

    private fun cand(path: String, size: Long, mtime: Long = 1000L, dev: Long? = 1L, ino: Long? = null) =
        DuplicateMath.DupCandidate(path, size, mtime, dev, ino)

    @Test
    fun groupBySize_keepsOnlyMultiFileGroupsAboveMinSize() {
        val input = listOf(
            cand("/a/photo1.jpg", 20_000L, ino = 1L),
            cand("/b/photo1.jpg", 20_000L, ino = 2L),
            cand("/c/photo1.jpg", 20_000L, ino = 3L),
            cand("/d/other.jpg", 30_000L, ino = 4L),
            cand("/e/tiny.jpg", 5_000L, ino = 5L), // below 10 KB min
            cand("/f/tiny2.jpg", 5_000L, ino = 6L)
        )
        val groups = DuplicateMath.groupBySize(input)
        assertEquals(1, groups.size)
        assertEquals(3, groups[20_000L]?.size)
    }

    @Test
    fun groupBySize_sameNameDifferentContent_isNotGroupedByName() {
        // Same name, different sizes → different groups; the prompt's
        // acceptance case: same-name different-content is NOT a duplicate.
        val input = listOf(
            cand("/a/shot.jpg", 20_000L),
            cand("/b/shot.jpg", 21_000L)
        )
        assertTrue(DuplicateMath.groupBySize(input).isEmpty())
    }

    @Test
    fun dropSameInode_keepsFirstOfEachHardlinkAndAllUnknownInodes() {
        val input = listOf(
            cand("/a/x.jpg", 20_000L, dev = 1L, ino = 7L),
            cand("/b/x.jpg", 20_000L, dev = 1L, ino = 7L), // same inode: hardlink
            cand("/c/x.jpg", 20_000L, dev = 1L, ino = 8L),
            cand("/d/x.jpg", 20_000L, dev = null, ino = null), // stat failed: kept
            cand("/e/x.jpg", 20_000L, dev = null, ino = null)
        )
        val out = DuplicateMath.dropSameInode(input)
        assertEquals(listOf("/a/x.jpg", "/c/x.jpg", "/d/x.jpg", "/e/x.jpg"), out.map { it.path })
    }

    @Test
    fun partialHash_isDeterministicAndSensitiveToTailAndSize() {
        val head = ByteArray(4096) { 1 }
        val tailA = ByteArray(4096) { 2 }
        val tailB = ByteArray(4096) { 3 }
        val h1 = DuplicateMath.partialHash(head, tailA, 20_000L)
        val h2 = DuplicateMath.partialHash(head, tailA, 20_000L)
        assertEquals(h1, h2)
        assertNotEquals(h1, DuplicateMath.partialHash(head, tailB, 20_000L))
        assertNotEquals(h1, DuplicateMath.partialHash(head, tailA, 20_001L))
        assertEquals(64, h1.length) // hex SHA-256
    }

    @Test
    fun sha256Hex_matchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            DuplicateMath.sha256Hex("abc".toByteArray())
        )
    }

    @Test
    fun isCacheValid_onlyWhenSizeAndMtimeMatch() {
        assertTrue(DuplicateMath.isCacheValid(100L, 500L, 100L, 500L))
        assertFalse(DuplicateMath.isCacheValid(100L, 500L, 101L, 500L))
        assertFalse(DuplicateMath.isCacheValid(100L, 500L, 100L, 501L))
    }

    @Test
    fun smartSelectKeeper_rules() {
        val files = listOf(
            DuplicateMath.SelectCandidate("old-dcim", folderScore = 4, modifiedMillis = 100L),
            DuplicateMath.SelectCandidate("new-dcim", folderScore = 4, modifiedMillis = 300L),
            DuplicateMath.SelectCandidate("new-dl", folderScore = 1, modifiedMillis = 400L)
        )
        assertEquals("old-dcim", DuplicateMath.smartSelectKeeper(files, SmartSelectRule.KEEP_OLDEST)?.id)
        assertEquals("new-dl", DuplicateMath.smartSelectKeeper(files, SmartSelectRule.KEEP_NEWEST)?.id)
        // Best folder: DCIM (4) wins; tie between the two DCIM copies breaks to the oldest.
        assertEquals("old-dcim", DuplicateMath.smartSelectKeeper(files, SmartSelectRule.KEEP_BEST_FOLDER)?.id)
        assertEquals(null, DuplicateMath.smartSelectKeeper(emptyList(), SmartSelectRule.KEEP_OLDEST))
    }

    @Test
    fun toggleSelection_neverLetsAGroupBeFullyMarked() {
        val group = setOf("a", "b", "c")
        // Marking the first two is fine.
        val after1 = DuplicateMath.toggleSelection(emptySet(), group, "a")
        assertTrue(after1 is DuplicateMath.ToggleResult.Allowed)
        val marked1 = (after1 as DuplicateMath.ToggleResult.Allowed).marked
        val after2 = DuplicateMath.toggleSelection(marked1, group, "b")
        val marked2 = (after2 as DuplicateMath.ToggleResult.Allowed).marked
        // Marking the last unmarked file is refused.
        assertTrue(DuplicateMath.toggleSelection(marked2, group, "c") is DuplicateMath.ToggleResult.BlockedWouldDeleteAll)
        // Unmarking is always allowed.
        val unmarked = DuplicateMath.toggleSelection(marked2, group, "a")
        assertEquals(setOf("b"), (unmarked as DuplicateMath.ToggleResult.Allowed).marked)
    }

    @Test
    fun wastedBytes_isSizeTimesCopiesMinusOne() {
        val group = DuplicateMath.DupGroupResult(
            hash = "h",
            sizeBytes = 100L,
            files = listOf(
                DuplicateMath.DupFile("/a", 100L, 1L, 1),
                DuplicateMath.DupFile("/b", 100L, 2L, 1),
                DuplicateMath.DupFile("/c", 100L, 3L, 1)
            ),
            category = DuplicateFilter.IMAGES
        )
        assertEquals(200L, group.wastedBytes)
    }

    @Test
    fun categoryFor_mirrorsComputeDuplicateGroups() {
        assertEquals(DuplicateFilter.IMAGES, DuplicateMath.categoryFor(FileType.IMAGE))
        assertEquals(DuplicateFilter.VIDEOS, DuplicateMath.categoryFor(FileType.VIDEO))
        assertEquals(DuplicateFilter.DOCS, DuplicateMath.categoryFor(FileType.DOCUMENT))
        assertEquals(DuplicateFilter.DOCS, DuplicateMath.categoryFor(FileType.APK))
    }
}
