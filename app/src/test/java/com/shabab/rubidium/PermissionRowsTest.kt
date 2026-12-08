package com.shabab.rubidium

import android.Manifest
import com.shabab.rubidium.data.PermissionGrantAction
import com.shabab.rubidium.data.buildPermissionRows
import com.shabab.rubidium.data.model.AppPermissionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W10.6 — the Permissions-center rows are built from live status, not
 * from stored flags. Pure test: the lambdas stand in for
 * PermissionManager, so no Robolectric is needed.
 */
class PermissionRowsTest {

    private fun rows(
        special: Set<AppPermissionKind> = emptySet(),
        runtime: Set<String> = emptySet(),
        install: Boolean = false
    ) = buildPermissionRows(
        specialGranted = { it in special },
        runtimeGranted = { it in runtime },
        canInstallUnknownApps = install
    )

    @Test
    fun `twelve rows in order specials then runtime then install`() {
        val all = rows(
            special = AppPermissionKind.entries.toSet(),
            runtime = setOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.NEARBY_WIFI_DEVICES,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.ACTIVITY_RECOGNITION
            ),
            install = true
        )
        assertEquals(12, all.size)
        assertEquals("Usage access", all[0].title)
        assertEquals("All-files access", all[1].title)
        assertEquals("Notifications", all[2].title)
        assertEquals("Write settings", all[3].title)
        assertEquals("Location", all[4].title)
        assertEquals("Nearby devices", all[5].title)
        assertEquals("Bluetooth", all[6].title)
        assertEquals("Phone state", all[7].title)
        assertEquals("Camera", all[8].title)
        assertEquals("Microphone", all[9].title)
        assertEquals("Activity recognition", all[10].title)
        assertEquals("Install unknown apps", all[11].title)
        assertTrue(all.all { it.granted })
    }

    @Test
    fun `nothing granted reports every row revoked with the right grant action`() {
        val all = rows()
        assertTrue(all.none { it.granted })
        // Special access can only be granted in system Settings.
        assertTrue(all[0].grantAction is PermissionGrantAction.SpecialSettings)
        assertEquals("Open settings", all[0].grantLabel)
        assertEquals("Open settings", all[3].grantLabel)
        // Runtime permissions are requested in-app.
        val camera = all.first { it.id == "runtime_camera" }
        assertEquals(
            PermissionGrantAction.RuntimeRequest(listOf(Manifest.permission.CAMERA)),
            camera.grantAction
        )
        assertEquals("Grant", camera.grantLabel)
        // Install unknown apps opens system Settings.
        assertTrue(all[11].grantAction is PermissionGrantAction.ManageUnknownAppSources)
        assertEquals("Open settings", all[11].grantLabel)
    }

    @Test
    fun `location granted by coarse alone and bluetooth needs both`() {
        val coarseOnly = rows(runtime = setOf(Manifest.permission.ACCESS_COARSE_LOCATION))
        assertTrue(coarseOnly.first { it.id == "runtime_location" }.granted)
        val scanOnly = rows(runtime = setOf(Manifest.permission.BLUETOOTH_SCAN))
        assertFalse(scanOnly.first { it.id == "runtime_bluetooth" }.granted)
        val both = rows(
            runtime = setOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        )
        assertTrue(both.first { it.id == "runtime_bluetooth" }.granted)
    }

    @Test
    fun `special rows keep their kind in the grant action`() {
        val all = rows()
        val usage = all.first { it.id == "special_usage_access" }
        assertEquals(
            PermissionGrantAction.SpecialSettings(AppPermissionKind.USAGE_ACCESS),
            usage.grantAction
        )
        val files = all.first { it.id == "special_all_files" }
        assertEquals(
            PermissionGrantAction.SpecialSettings(AppPermissionKind.ALL_FILES),
            files.grantAction
        )
    }
}
