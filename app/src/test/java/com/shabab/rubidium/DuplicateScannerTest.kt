package com.shabab.rubidium

import com.shabab.rubidium.data.real.files.DuplicateMath
import com.shabab.rubidium.data.real.files.DuplicateScanner
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W8.3 — JVM tests for the duplicate scanner's IO: walk skip rules,
 * partial/full hashing, and the byte-compare verification. Runs against
 * real temp dirs (the scanner is context-free for these functions).
 */
class DuplicateScannerTest {

    private val scanner = DuplicateScanner()

    private fun writeFile(dir: File, name: String, bytes: ByteArray): File {
        val f = File(dir, name)
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
        return f
    }

    /** 20 KB of deterministic content: first 4 KB = 1, last 4 KB = 2, middle = 0. */
    private fun photoBytes(tailByte: Byte = 2): ByteArray {
        val b = ByteArray(20_000)
        for (i in 0 until 4096) b[i] = 1
        for (i in b.size - 4096 until b.size) b[i] = tailByte
        return b
    }

    @Test
    fun walkCandidates_findsSeededDuplicatesAndSkipsJunk() = runBlocking {
        val root = Files.createTempDirectory("rb-dup-walk").toFile()
        try {
            val a = File(root, "DCIM/Camera").apply { mkdirs() }
            val b = File(root, "Pictures").apply { mkdirs() }
            val photo = photoBytes()
            writeFile(a, "shot.jpg", photo)
            writeFile(a, "shot2.jpg", photo)
            writeFile(b, "shot.jpg", photo) // same content, same name, other folder
            writeFile(b, "shot.jpg.different", photoBytes(tailByte = 9)) // different tail
            writeFile(b, "same-name.jpg", photoBytes(tailByte = 9)) // same name as nothing; different content
            writeFile(a, "tiny.jpg", ByteArray(100)) // below 10 KB min
            writeFile(File(root, "Android/data"), "hidden.jpg", photo) // skipped dir
            writeFile(File(root, ".hidden"), "hidden2.jpg", photo) // dot-dir skipped
            writeFile(File(root, ".RubidiumTrash/20260101"), "trashed.jpg", photo) // trash skipped
            writeFile(File(root, "LOST.DIR"), "lost.jpg", photo) // skipped dir

            val found = scanner.walkCandidates(listOf(root))
            val names = found.map { it.path }.toSet()
            // 3 identical photos + 2 same-size different-tail files (they are
            // candidates; the hash stages decide they are a second group).
            assertEquals(5, found.size)
            assertTrue(names.contains(File(a, "shot.jpg").absolutePath))
            assertTrue(names.contains(File(a, "shot2.jpg").absolutePath))
            assertTrue(names.contains(File(b, "shot.jpg").absolutePath))
            assertFalse(names.any { "Android" in it || ".hidden" in it || "RubidiumTrash" in it || "LOST.DIR" in it })
            assertFalse(names.any { it.endsWith("tiny.jpg") })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun walkCandidates_skipsSymlinkedDirsAndFiles() = runBlocking {
        val root = Files.createTempDirectory("rb-dup-symlink").toFile()
        try {
            val real = File(root, "real").apply { mkdirs() }
            val photo = photoBytes()
            writeFile(real, "shot.jpg", photo)
            // Symlinked dir pointing back at the real dir: must not be walked
            // (would double-count and could loop).
            Files.createSymbolicLink(File(root, "linkdir").toPath(), real.toPath())
            // Symlinked file: skipped (deleting it frees nothing).
            Files.createSymbolicLink(File(root, "linkfile.jpg").toPath(), File(real, "shot.jpg").toPath())
            val found = scanner.walkCandidates(listOf(root))
            assertEquals(listOf(File(real, "shot.jpg").absolutePath), found.map { it.path })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun partialHash_sameContentSameHashDifferentTailDifferentHash() {
        val dir = Files.createTempDirectory("rb-dup-partial").toFile()
        try {
            val photo = photoBytes()
            val f1 = writeFile(dir, "a.jpg", photo)
            val f2 = writeFile(dir, "b.jpg", photo.copyOf())
            val f3 = writeFile(dir, "c.jpg", photoBytes(tailByte = 9))
            val h1 = scanner.partialHashFile(f1, f1.length())
            val h2 = scanner.partialHashFile(f2, f2.length())
            val h3 = scanner.partialHashFile(f3, f3.length())
            assertEquals(h1, h2)
            assertNotEquals(h1, h3)
            // Same head/tail but a different size must not collide.
            assertNotEquals(h1, DuplicateMath.partialHash(photo.copyOfRange(0, 4096), photo.copyOfRange(photo.size - 4096, photo.size), 20_001L))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun fullHash_matchesSha256OfContent() = runBlocking {
        val dir = Files.createTempDirectory("rb-dup-full").toFile()
        try {
            val f = writeFile(dir, "a.jpg", "abc".toByteArray())
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                scanner.fullHashFile(f)
            )
            assertEquals(null, scanner.fullHashFile(File(dir, "missing.jpg")))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun verifyEqual_trueOnlyForIdenticalContent() = runBlocking {
        val dir = Files.createTempDirectory("rb-dup-verify").toFile()
        try {
            val photo = photoBytes()
            val f1 = writeFile(dir, "a.jpg", photo)
            val f2 = writeFile(dir, "b.jpg", photo.copyOf())
            val f3 = writeFile(dir, "c.jpg", photoBytes(tailByte = 9)) // same size, different tail
            val f4 = writeFile(dir, "d.jpg", photo.copyOfRange(0, 19_999)) // different size
            assertTrue(scanner.verifyEqual(f1, f2, f1.length()))
            assertFalse(scanner.verifyEqual(f1, f3, f1.length()))
            assertFalse(scanner.verifyEqual(f1, f4, f1.length()))
            assertFalse(scanner.verifyEqual(f1, File(dir, "missing.jpg"), f1.length()))
        } finally {
            dir.deleteRecursively()
        }
    }
}
