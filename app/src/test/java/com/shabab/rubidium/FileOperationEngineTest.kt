package com.shabab.rubidium

import com.shabab.rubidium.data.model.OperationProgress
import com.shabab.rubidium.data.real.files.FileOperationEngine
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W8.2 — FileOperationEngine on the JVM: copy / move / compress / SHA-256.
 * Android-only parts (Os.stat, StatFs) are stubs on the JVM: sameVolume
 * fails closed (false) and freeSpaceOk fails closed (false) there, so
 * those paths are covered by the pure sameVolumeForDevices seam and by
 * on-device checks — not asserted here.
 */
class FileOperationEngineTest {

    private fun tempDir(): File = Files.createTempDirectory("rb-opstest").toFile()

    private fun write(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    @Test
    fun `sha256 matches the known vector for abc`() {
        val dir = tempDir()
        try {
            val file = File(dir, "abc.txt")
            write(file, "abc".toByteArray(Charsets.UTF_8))
            val engine = FileOperationEngine()
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                engine.sha256(file)
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `copyFile copies bytes and reports progress`() = runBlocking {
        val dir = tempDir()
        try {
            val source = File(dir, "source.bin")
            val payload = ByteArray(600 * 1024) { (it % 251).toByte() }
            write(source, payload)
            val dest = File(dir, "dest.bin")
            val events = mutableListOf<OperationProgress?>()
            val engine = FileOperationEngine { events += it }
            val result = engine.copyFile(source, dest)
            assertTrue(result.isSuccess)
            assertEquals(payload.size.toLong(), result.getOrNull())
            assertTrue(dest.readBytes().contentEquals(payload))
            assertEquals(payload.size.toLong(), dest.length())
            // Progress was published (chunked) and cleared at the end.
            assertTrue(events.any { it != null && it.bytesDone == payload.size.toLong() })
            assertEquals(null, events.last())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `copyFile fails for a missing source and leaves no partial file`() = runBlocking {
        val dir = tempDir()
        try {
            val engine = FileOperationEngine()
            val result = engine.copyFile(File(dir, "missing.bin"), File(dir, "dest.bin"))
            assertTrue(result.isFailure)
            assertFalse(File(dir, "dest.bin").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `copyDir copies a nested tree`() = runBlocking {
        val dir = tempDir()
        try {
            val source = File(dir, "tree")
            write(File(source, "a.txt"), "A".toByteArray())
            write(File(source, "sub/b.txt"), "BB".toByteArray())
            write(File(source, "sub/deep/c.txt"), "CCC".toByteArray())
            val dest = File(dir, "tree-copy")
            val engine = FileOperationEngine()
            val result = engine.copyDir(source, dest)
            assertTrue(result.isSuccess)
            assertEquals(6L, result.getOrNull())
            assertEquals("A", File(dest, "a.txt").readText())
            assertEquals("BB", File(dest, "sub/b.txt").readText())
            assertEquals("CCC", File(dest, "sub/deep/c.txt").readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `move copies then deletes the source`() = runBlocking {
        val dir = tempDir()
        try {
            val source = File(dir, "move-me.txt")
            write(source, "move me".toByteArray())
            val dest = File(dir, "moved.txt")
            val engine = FileOperationEngine()
            val result = engine.move(source, dest)
            assertTrue(result.isSuccess)
            assertEquals("move me", dest.readText())
            assertFalse(source.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `compressToZip produces a readable zip with the right entries`() = runBlocking {
        val dir = tempDir()
        try {
            val a = File(dir, "one.txt")
            val b = File(dir, "two.txt")
            write(a, "1".toByteArray())
            write(b, "22".toByteArray())
            val zip = File(dir, "archive.zip")
            val engine = FileOperationEngine()
            val result = engine.compressToZip(listOf(a, b), zip)
            assertTrue(result.isSuccess)
            assertTrue(zip.length() > 0)
            val entries = mutableMapOf<String, String>()
            ZipInputStream(zip.inputStream()).use { input ->
                var entry = input.nextEntry
                while (entry != null) {
                    entries[entry.name] = input.readBytes().toString(Charsets.UTF_8)
                    entry = input.nextEntry
                }
            }
            assertEquals("1", entries["one.txt"])
            assertEquals("22", entries["two.txt"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `sameVolumeForDevices is the pure st_dev comparison`() {
        val engine = FileOperationEngine()
        assertTrue(engine.sameVolumeForDevices(5L, 5L))
        assertFalse(engine.sameVolumeForDevices(5L, 6L))
        assertFalse(engine.sameVolumeForDevices(null, 5L))
        assertFalse(engine.sameVolumeForDevices(5L, null))
        assertFalse(engine.sameVolumeForDevices(null, null))
    }

    @Test
    fun `sameVolume fails closed on the JVM stub`() {
        val dir = tempDir()
        try {
            // Os.stat is an android.jar stub on the JVM: it throws, so
            // sameVolume must return false rather than crash.
            val engine = FileOperationEngine()
            assertFalse(engine.sameVolume(File(dir, "a"), File(dir, "b")))
        } finally {
            dir.deleteRecursively()
        }
    }
}
