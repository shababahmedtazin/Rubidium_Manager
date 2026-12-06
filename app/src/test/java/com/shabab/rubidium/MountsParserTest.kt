package com.shabab.rubidium

import com.shabab.rubidium.data.real.storage.MountsParser
import com.shabab.rubidium.data.real.storage.StorageTelemetryReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W2.3 — the mounts/partitions parsers must turn real /proc text into
 * the exact rows the module shows. Fixtures follow the real kernel
 * formats. Runs on the JVM, no device needed.
 */
class MountsParserTest {

    private val mountsFixture = """
        /dev/block/dm-52 /data f2fs rw,seclabel,nosuid,nodev,noatime,discard,inline_xattr,inline_data 0 0
        /dev/block/dm-0 /system erofs ro,seclabel,nodev,noatime 0 0
        /dev/block/dm-2 /vendor erofs ro,seclabel,nodev,noatime 0 0
        /data/media /storage/emulated/0 fuse rw,nosuid,nodev,noexec,noatime,user_id=0,group_id=0 0 0
        tmpfs /mnt tmpfs rw,seclabel,nosuid,nodev,noexec,relatime,size=3867640k,mode=755 0 0
        proc /proc proc rw,nosuid,nodev,noexec,relatime 0 0
        sysfs /sys sysfs rw,seclabel,nosuid,nodev,noexec,relatime 0 0
        /dev/block/sda6 /mnt/vendor/persist ext4 rw,seclabel,nosuid,nodev,noatime,data=ordered 0 0
        /dev/block/vold/public:179,1 /storage/38F2-1A09 ext4 rw,dirsync,nosuid,nodev,noexec,noatime 0 0
        overlay /system/etc/hosts overlay ro,lowerdir=/system,upperdir=/metadata 0 0
    """.trimIndent()

    @Test
    fun `mounts parse device point fs and options`() {
        val mounts = MountsParser.parseMounts(mountsFixture)
        assertEquals(10, mounts.size)
        val data = mounts[0]
        assertEquals("/dev/block/dm-52", data.device)
        assertEquals("/data", data.mountPoint)
        assertEquals("f2fs", data.fsType)
        assertTrue("rw" in data.options)
        assertTrue("nosuid" in data.options)
        val system = mounts[1]
        assertEquals("erofs", system.fsType)
        assertTrue("ro" in system.options)
        assertFalse("rw" in system.options)
    }

    @Test
    fun `mounts unescape octal spaces in paths`() {
        val mounts = MountsParser.parseMounts(
            "/dev/block/sda /mnt/My\\040Drive vfat rw,dirsync 0 0\n"
        )
        assertEquals(1, mounts.size)
        assertEquals("/mnt/My Drive", mounts[0].mountPoint)
        assertEquals("/mnt/My Drive", MountsParser.unescapeMountField("/mnt/My\\040Drive"))
        assertEquals("a\tb", MountsParser.unescapeMountField("a\\011b"))
        assertEquals("plain", MountsParser.unescapeMountField("plain"))
    }

    @Test
    fun `mounts skip malformed lines`() {
        val mounts = MountsParser.parseMounts("just two words\n\n/dev/x /y ext4 rw 0 0\n")
        assertEquals(1, mounts.size)
        assertEquals("/y", mounts[0].mountPoint)
    }

    @Test
    fun `pseudo set covers proc sysfs tmpfs and friends`() {
        val mounts = MountsParser.parseMounts(mountsFixture)
        val byPoint = mounts.associateBy { it.mountPoint }
        assertTrue(MountsParser.isPseudoMount(byPoint.getValue("/proc")))
        assertTrue(MountsParser.isPseudoMount(byPoint.getValue("/sys")))
        assertTrue(MountsParser.isPseudoMount(byPoint.getValue("/mnt")))
        assertTrue(MountsParser.isPseudoMount(byPoint.getValue("/system/etc/hosts")))
        assertFalse(MountsParser.isPseudoMount(byPoint.getValue("/data")))
        assertFalse(MountsParser.isPseudoMount(byPoint.getValue("/system")))
        assertFalse(MountsParser.isPseudoMount(byPoint.getValue("/storage/emulated/0")))
        assertFalse(MountsParser.isPseudoMount(byPoint.getValue("/mnt/vendor/persist")))
    }

    @Test
    fun `fs chips are built from actual mounts`() {
        val mounts = MountsParser.parseMounts(mountsFixture)
        assertEquals(
            listOf("All", "erofs", "ext4", "f2fs", "fuse", "overlay", "proc", "sysfs", "tmpfs"),
            MountsParser.buildFsChips(mounts)
        )
        assertEquals(listOf("All"), MountsParser.buildFsChips(emptyList()))
    }

    @Test
    fun `partitions parse blocks to bytes`() {
        val text = """
            major minor  #blocks  name

               259        0  244113408 sda
               259        1     262144 sda1
               259        2  243744768 sda2
               253        0    6291456 dm-0
               253        1    1258291 dm-1
                 8        0  123456789 sdb
        """.trimIndent()
        val parts = MountsParser.parsePartitions(text)
        assertEquals(6, parts.size)
        assertEquals("sda", parts[0].name)
        assertEquals(244_113_408L * 1024L, parts[0].sizeBytes)
        assertEquals("dm-0", parts[3].name)
        assertEquals(6_291_456L * 1024L, parts[3].sizeBytes)
    }

    @Test
    fun `partitions skip header and malformed lines`() {
        val parts = MountsParser.parsePartitions("major minor  #blocks  name\n\nnot a partition\n  1  2  notanumber sdx\n")
        assertTrue(parts.isEmpty())
    }

    @Test
    fun `byte formatting uses decimal units`() {
        assertEquals("232.0 GB", StorageTelemetryReader.formatBytes(232_000_000_000L))
        assertEquals("96.0 MB", StorageTelemetryReader.formatBytes(96_000_000L))
        assertEquals("16.0 MB", StorageTelemetryReader.formatBytes(16_000_000L))
        assertEquals("512 KB", StorageTelemetryReader.formatBytes(512_000L))
        assertEquals("0 B", StorageTelemetryReader.formatBytes(0L))
    }
}
