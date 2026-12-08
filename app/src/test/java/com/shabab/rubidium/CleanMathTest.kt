package com.shabab.rubidium

import com.shabab.rubidium.data.real.clean.CleanMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W8.4 — unit tests for the pure Clean classification rules.
 * No Android APIs: runs on the JVM via kotlinc.
 */
class CleanMathTest {

    private val now = 1_700_000_000_000L // fixed "now" for deterministic ages
    private val day = 24L * 60L * 60L * 1000L

    @Test fun junkInThumbnailsDir() {
        assertTrue(CleanMath.isJunkFile("IMG_001.jpg", ".thumbnails/IMG_001.jpg", now - 2 * day, now))
        // DCIM content is protected even inside a dot-dir: never junk.
        assertFalse(CleanMath.isJunkFile("x.dat", "DCIM/.thumbnails/x.dat", now - 2 * day, now))
    }

    @Test fun junkInCacheDirAndLostDir() {
        assertTrue(CleanMath.isJunkFile("a.bin", ".cache/a.bin", now - day, now))
        assertTrue(CleanMath.isJunkFile("123", "LOST.DIR/123", now - day, now))
        assertTrue(CleanMath.isJunkFile("f", "Android/media/com.example/cache/f", now - day, now))
    }

    @Test fun junkThumbNames() {
        assertTrue(CleanMath.isJunkFile("IMG_001.jpg.thumb", "Download/IMG_001.jpg.thumb", now - day, now))
        assertTrue(CleanMath.isJunkFile(".thumbdata3--1967290299_0", "Download/.thumbdata3", now - day, now))
        assertTrue(CleanMath.isJunkFile("photo.thumbdata", "Download/photo.thumbdata", now - day, now))
    }

    @Test fun junkTrashedNeedsThirtyDays() {
        assertTrue(CleanMath.isJunkFile(".trashed-1712345678", ".trashed-1712345678", now - 31 * day, now))
        assertFalse(CleanMath.isJunkFile(".trashed-1712345678", ".trashed-1712345678", now - 10 * day, now))
    }

    @Test fun junkNeverTouchesDcimOrPictures() {
        assertFalse(CleanMath.isJunkFile("a.tmp", "DCIM/a.tmp", now - 40 * day, now))
        assertFalse(CleanMath.isJunkFile("a.jpg", "Pictures/.thumbnails/a.jpg", now - 40 * day, now))
        assertFalse(CleanMath.isJunkFile("a.log", "Pictures/a.log", now - 40 * day, now))
    }

    @Test fun tempAndLogs() {
        assertTrue(CleanMath.isTempOrLog("crash.tmp", "Download/crash.tmp", now - 2 * day, now))
        assertTrue(CleanMath.isTempOrLog("app.log", "Documents/app.log", now - 2 * day, now))
        assertTrue(CleanMath.isTempOrLog("old.bak", "Download/old.bak", now - 2 * day, now))
        assertTrue(CleanMath.isTempOrLog("x.crash", "x.crash", now - 2 * day, now))
        assertFalse(CleanMath.isTempOrLog("fresh.tmp", "Download/fresh.tmp", now - 60 * 60 * 1000L, now))
        assertFalse(CleanMath.isTempOrLog("photo.jpg", "Download/photo.jpg", now - 2 * day, now))
        assertFalse(CleanMath.isTempOrLog("a.tmp", "DCIM/a.tmp", now - 2 * day, now))
    }

    @Test fun residualApk() {
        assertTrue(CleanMath.isResidualApk("game.apk"))
        assertTrue(CleanMath.isResidualApk("GAME.APK"))
        assertFalse(CleanMath.isResidualApk("game.zip"))
    }

    @Test fun largeOldFiles() {
        val big = 150L * 1024L * 1024L
        assertTrue(CleanMath.isLargeOldFile(big, now - 200 * day, now))
        assertFalse(CleanMath.isLargeOldFile(big, now - 100 * day, now))
        assertFalse(CleanMath.isLargeOldFile(50L * 1024L * 1024L, now - 200 * day, now))
        assertTrue(CleanMath.isLargeOldFile(100L * 1024L * 1024L, now - 181 * day, now))
    }

    @Test fun downloadLeftovers() {
        assertTrue(CleanMath.isDownloadLeftover("Download/old.zip", now - 40 * day, now))
        assertFalse(CleanMath.isDownloadLeftover("Download/fresh.zip", now - 10 * day, now))
        assertFalse(CleanMath.isDownloadLeftover("Download/app.apk", now - 40 * day, now))
        assertFalse(CleanMath.isDownloadLeftover("Documents/old.zip", now - 40 * day, now))
    }

    @Test fun emptyFolderExclusions() {
        // Standard top-level dirs are never deleted themselves.
        assertTrue(CleanMath.isEmptyFolderExcluded("Download", now - 90 * day, now, false))
        assertTrue(CleanMath.isEmptyFolderExcluded("DCIM", now - 90 * day, now, false))
        // …but their (empty) sub-folders are fair game.
        assertFalse(CleanMath.isEmptyFolderExcluded("DCIM/.thumbnails_old", now - 90 * day, now, false))
        // Recently modified folders are skipped.
        assertTrue(CleanMath.isEmptyFolderExcluded("Download/stale", now - 60 * 60 * 1000L, now, false))
        // A folder holding only .nomedia is skipped.
        assertTrue(CleanMath.isEmptyFolderExcluded("Download/keep", now - 90 * day, now, true))
        // A plain old empty folder is a candidate.
        assertFalse(CleanMath.isEmptyFolderExcluded("Download/stale", now - 90 * day, now, false))
    }

    @Test fun measuredFreedRule() {
        // Measured delta close to the claim: show the claimed figure.
        assertEquals(1_000L to false, CleanMath.measuredFreed(1_000L, 900L))
        // Measured delta below half the claim: show the measured figure.
        assertEquals(400L to true, CleanMath.measuredFreed(1_000L, 400L))
        assertEquals(499L to true, CleanMath.measuredFreed(1_000L, 499L))
        // Exactly half is not "less than half": the claimed figure stands.
        assertEquals(1_000L to false, CleanMath.measuredFreed(1_000L, 500L))
        // Free space shrank mid-purge: clamp at zero, still "measured".
        assertEquals(0L to true, CleanMath.measuredFreed(1_000L, -50L))
    }

    @Test fun suggestionDismissExpiry() {
        assertFalse(CleanMath.isDismissExpired(now - 6 * day, now))
        assertTrue(CleanMath.isDismissExpired(now - 7 * day, now))
        assertTrue(CleanMath.isDismissExpired(now - 30 * day, now))
    }

    @Test fun topItemsKeepsLargest() {
        val top = CleanMath.TopItems(3)
        top.add("small", 10L)
        top.add("big", 100L)
        top.add("mid", 50L)
        top.add("huge", 200L)
        top.add("tiny", 1L)
        assertEquals(listOf("huge" to 200L, "big" to 100L, "mid" to 50L), top.top())
    }

    @Test fun emptyFolderEvaluation() {
        val dirs = listOf(
            // Download/stale/a is empty and old; Download/stale holds only it.
            CleanMath.DirInfo("Download", now - 90 * day, 3, false, listOf("Download/stale", "Download/keep", "Download/fresh")),
            CleanMath.DirInfo("Download/stale", now - 90 * day, 0, false, listOf("Download/stale/a")),
            CleanMath.DirInfo("Download/stale/a", now - 90 * day, 0, false, emptyList()),
            // Only a .nomedia marker: excluded, and it protects its parent.
            CleanMath.DirInfo("Download/keep", now - 90 * day, 1, true, emptyList()),
            // Recently modified: excluded.
            CleanMath.DirInfo("Download/fresh", now - 60 * 60 * 1000L, 0, false, emptyList()),
            // A directory with a real file is not empty.
            CleanMath.DirInfo("Documents", now - 90 * day, 1, false, emptyList()),
            // The root itself is never a candidate.
            CleanMath.DirInfo("", now - 90 * day, 0, false, listOf("Download", "Documents"))
        )
        assertEquals(
            listOf("Download/stale/a", "Download/stale"),
            CleanMath.evaluateEmptyFolders(dirs, now)
        )
    }

    @Test fun emptyFolderEvaluationParentOfNoMediaOnlyIsProtected() {
        val dirs = listOf(
            CleanMath.DirInfo("Music", now - 90 * day, 0, false, listOf("Music/album")),
            CleanMath.DirInfo("Music/album", now - 90 * day, 1, true, emptyList())
        )
        // The .nomedia-only album is excluded, and deleting its parent would
        // delete the marker, so the parent is excluded too.
        assertEquals(emptyList<String>(), CleanMath.evaluateEmptyFolders(dirs, now))
    }

    @Test fun segmentsAndTopDir() {
        assertEquals(listOf("DCIM", "Camera", "IMG.jpg"), CleanMath.segmentsOf("DCIM/Camera/IMG.jpg"))
        assertTrue(CleanMath.isInTopDir("Download/x.zip", "Download"))
        assertFalse(CleanMath.isInTopDir("Documents/x.zip", "Download"))
        assertTrue(CleanMath.isProtectedMedia("DCIM/IMG.jpg"))
        assertTrue(CleanMath.isProtectedMedia("Pictures/shot.png"))
        assertFalse(CleanMath.isProtectedMedia("Download/IMG.jpg"))
    }
}
