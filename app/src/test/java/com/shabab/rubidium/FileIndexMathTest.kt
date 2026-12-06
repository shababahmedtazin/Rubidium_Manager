package com.shabab.rubidium

import com.shabab.rubidium.data.model.FileCategory
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.data.real.files.FileIndexMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W8.1 — file-index math: classify, folder score, natural sort, conflicts, perms, trash. */
class FileIndexMathTest {

    @Test
    fun `extensionOf lowercases and handles edge cases`() {
        assertEquals("jpg", FileIndexMath.extensionOf("photo.JPG"))
        assertEquals("gz", FileIndexMath.extensionOf("archive.tar.gz"))
        assertEquals("", FileIndexMath.extensionOf("noext"))
        assertEquals("", FileIndexMath.extensionOf(".hidden"))
        assertEquals("", FileIndexMath.extensionOf("file."))
    }

    @Test
    fun `classifyByExtension covers every type`() {
        assertEquals(FileType.IMAGE, FileIndexMath.classifyByExtension("a.PNG"))
        assertEquals(FileType.VIDEO, FileIndexMath.classifyByExtension("a.mkv"))
        assertEquals(FileType.AUDIO, FileIndexMath.classifyByExtension("a.flac"))
        assertEquals(FileType.APK, FileIndexMath.classifyByExtension("a.apk"))
        assertEquals(FileType.ARCHIVE, FileIndexMath.classifyByExtension("a.7z"))
        assertEquals(FileType.DOCUMENT, FileIndexMath.classifyByExtension("a.pdf"))
        assertEquals(FileType.OTHER, FileIndexMath.classifyByExtension("a.xyz"))
        assertEquals(FileType.OTHER, FileIndexMath.classifyByExtension("noext"))
    }

    @Test
    fun `classifyByMime trusts mime first, falls back to extension`() {
        assertEquals(FileType.IMAGE, FileIndexMath.classifyByMime("image/jpeg", "a.bin"))
        assertEquals(FileType.DOCUMENT, FileIndexMath.classifyByMime("application/pdf", "a.bin"))
        assertEquals(FileType.APK, FileIndexMath.classifyByMime("application/vnd.android.package-archive", "a.bin"))
        assertEquals(FileType.ARCHIVE, FileIndexMath.classifyByMime("application/zip", "a.bin"))
        assertEquals(FileType.VIDEO, FileIndexMath.classifyByMime(null, "a.mp4"))
        assertEquals(FileType.OTHER, FileIndexMath.classifyByMime("application/octet-stream", "a.xyz"))
    }

    @Test
    fun `categoryFor maps types and nulls the rest`() {
        assertEquals(FileCategory.IMAGES, FileIndexMath.categoryFor(FileType.IMAGE))
        assertEquals(FileCategory.VIDEOS, FileIndexMath.categoryFor(FileType.VIDEO))
        assertEquals(FileCategory.AUDIO, FileIndexMath.categoryFor(FileType.AUDIO))
        assertEquals(FileCategory.DOCUMENTS, FileIndexMath.categoryFor(FileType.DOCUMENT))
        assertEquals(FileCategory.ARCHIVES, FileIndexMath.categoryFor(FileType.ARCHIVE))
        assertEquals(FileCategory.APKS, FileIndexMath.categoryFor(FileType.APK))
        assertNull(FileIndexMath.categoryFor(FileType.FOLDER))
        assertNull(FileIndexMath.categoryFor(FileType.OTHER))
    }

    @Test
    fun `isTextFile only for the viewer extensions`() {
        assertTrue(FileIndexMath.isTextFile("notes.txt"))
        assertTrue(FileIndexMath.isTextFile("Main.kt"))
        assertTrue(FileIndexMath.isTextFile("data.json"))
        assertFalse(FileIndexMath.isTextFile("photo.jpg"))
        assertFalse(FileIndexMath.isTextFile("doc.pdf"))
    }

    @Test
    fun `folderScore rewards camera, penalises download and copies`() {
        assertEquals(4, FileIndexMath.folderScore("/storage/emulated/0/DCIM/Camera"))
        assertEquals(4, FileIndexMath.folderScore("/storage/emulated/0/DCIM"))
        assertEquals(3, FileIndexMath.folderScore("/storage/emulated/0/Pictures"))
        assertEquals(3, FileIndexMath.folderScore("/storage/emulated/0/Documents"))
        assertEquals(1, FileIndexMath.folderScore("/storage/emulated/0/MyStuff"))
        assertEquals(-1, FileIndexMath.folderScore("/storage/emulated/0/Download"))
        assertEquals(-1, FileIndexMath.folderScore("/storage/emulated/0/Android/media/com.whatsapp.WhatsApp"))
        assertEquals(-1, FileIndexMath.folderScore("/storage/emulated/0/Telegram"))
        assertEquals(-1, FileIndexMath.folderScore("/storage/emulated/0/Photos Copy"))
        assertEquals(-1, FileIndexMath.folderScore("/storage/emulated/0/photo (1)"))
    }

    @Test
    fun `isSkippedDir skips system and hidden dirs only`() {
        assertTrue(FileIndexMath.isSkippedDir("Android"))
        assertTrue(FileIndexMath.isSkippedDir("LOST.DIR"))
        assertTrue(FileIndexMath.isSkippedDir(".RubidiumTrash"))
        assertTrue(FileIndexMath.isSkippedDir(".thumbnails"))
        assertTrue(FileIndexMath.isSkippedDir(".hidden"))
        assertFalse(FileIndexMath.isSkippedDir("Download"))
        assertFalse(FileIndexMath.isSkippedDir("DCIM"))
        assertFalse(FileIndexMath.isSkippedDir("WhatsApp"))
    }

    @Test
    fun `naturalCompare sorts numbers by value`() {
        assertTrue(FileIndexMath.naturalCompare("file2", "file10") < 0)
        assertTrue(FileIndexMath.naturalCompare("file10", "file2") > 0)
        assertEquals(0, FileIndexMath.naturalCompare("file10", "file10"))
        assertTrue(FileIndexMath.naturalCompare("IMG_9", "IMG_10") < 0)
        assertTrue(FileIndexMath.naturalCompare("a1", "a2") < 0)
        assertTrue(FileIndexMath.naturalCompare("a", "B") < 0)
        assertTrue(FileIndexMath.naturalCompare("2", "10") < 0)
    }

    @Test
    fun `conflictName appends counters, case-insensitive`() {
        val existing = setOf("photo.jpg", "photo (1).jpg")
        assertEquals("photo.jpg", FileIndexMath.conflictName("photo.jpg", emptySet()))
        assertEquals("photo (2).jpg", FileIndexMath.conflictName("photo.jpg", existing))
        assertEquals("PHOTO (1).JPG", FileIndexMath.conflictName("PHOTO.JPG", setOf("photo.jpg")))
        assertEquals("README (1)", FileIndexMath.conflictName("README", setOf("readme")))
        assertEquals("a (3).zip", FileIndexMath.conflictName("a.zip", setOf("a.zip", "a (1).zip", "a (2).zip")))
    }

    @Test
    fun `formatPermissions renders st_mode bits, null stays null`() {
        assertNull(FileIndexMath.formatPermissions(null))
        assertEquals("drwxr-xr-x", FileIndexMath.formatPermissions(0x41ED))
        assertEquals("-rw-r--r--", FileIndexMath.formatPermissions(0x81A4))
        assertEquals("lrwxrwxrwx", FileIndexMath.formatPermissions(0xA1FF))
        assertEquals("----------", FileIndexMath.formatPermissions(0x8000))
    }

    @Test
    fun `trashPath and expiry follow the 30-day rule`() {
        assertEquals(
            "/storage/emulated/0/.RubidiumTrash/20261206/ab12cd34_photo.jpg",
            FileIndexMath.trashPath("/storage/emulated/0", "photo.jpg", "20261206", "ab12cd34")
        )
        val now = 1_700_000_000_000L
        val day = 86_400_000L
        assertFalse(FileIndexMath.isTrashExpired(now - 29 * day, now))
        assertFalse(FileIndexMath.isTrashExpired(now - 30 * day, now))
        assertTrue(FileIndexMath.isTrashExpired(now - 31 * day, now))
    }
}
