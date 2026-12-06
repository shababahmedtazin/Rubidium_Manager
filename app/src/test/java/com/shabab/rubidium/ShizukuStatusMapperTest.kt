package com.shabab.rubidium

import com.shabab.rubidium.data.power.ShizukuStatus
import com.shabab.rubidium.data.power.mapShizukuStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.1 — pure status mapper: every state + labels + defensive edges. */
class ShizukuStatusMapperTest {

    @Test
    fun notInstalledWhenAppMissing() {
        val status = mapShizukuStatus(
            installed = false, binderAlive = false,
            isPreV11 = false, permissionGranted = false, uid = -1
        )
        assertEquals(ShizukuStatus.NotInstalled, status)
        assertEquals("Not installed", status.label)
        assertFalse(status.isReady)
    }

    @Test
    fun installedNotRunningWhenBinderDead() {
        val status = mapShizukuStatus(
            installed = true, binderAlive = false,
            isPreV11 = false, permissionGranted = false, uid = -1
        )
        assertEquals(ShizukuStatus.InstalledNotRunning, status)
        assertEquals("Not running", status.label)
        assertFalse(status.isReady)
    }

    @Test
    fun unsupportedWhenPreV11() {
        val status = mapShizukuStatus(
            installed = true, binderAlive = true,
            isPreV11 = true, permissionGranted = true, uid = 2000
        )
        assertEquals(ShizukuStatus.Unsupported, status)
        assertEquals("Unsupported", status.label)
        assertFalse(status.isReady)
    }

    @Test
    fun runningNoPermissionWhenNotGranted() {
        val status = mapShizukuStatus(
            installed = true, binderAlive = true,
            isPreV11 = false, permissionGranted = false, uid = -1
        )
        assertEquals(ShizukuStatus.RunningNoPermission, status)
        assertEquals("Running", status.label)
        assertFalse(status.isReady)
    }

    @Test
    fun readyShellForUid2000() {
        val status = mapShizukuStatus(
            installed = true, binderAlive = true,
            isPreV11 = false, permissionGranted = true, uid = 2000
        )
        assertEquals(ShizukuStatus.Ready(2000), status)
        assertEquals("Ready (shell)", status.label)
        assertTrue(status.isReady)
    }

    @Test
    fun readyRootForUid0() {
        val status = mapShizukuStatus(
            installed = true, binderAlive = true,
            isPreV11 = false, permissionGranted = true, uid = 0
        )
        assertEquals(ShizukuStatus.Ready(0), status)
        assertEquals("Ready (root)", status.label)
        assertTrue(status.isReady)
    }

    @Test
    fun negativeUidNeverReportsReady() {
        // Shizuku returns -1 when the uid is unknown (pre-v11 without
        // permission); a granted status with uid -1 must not claim Ready.
        val status = mapShizukuStatus(
            installed = true, binderAlive = true,
            isPreV11 = false, permissionGranted = true, uid = -1
        )
        assertEquals(ShizukuStatus.RunningNoPermission, status)
        assertFalse(status.isReady)
    }

    @Test
    fun unknownUidLabelCarriesTheUid() {
        val status = mapShizukuStatus(
            installed = true, binderAlive = true,
            isPreV11 = false, permissionGranted = true, uid = 1000
        )
        assertEquals("Ready (uid 1000)", status.label)
        assertTrue(status.isReady)
    }
}
