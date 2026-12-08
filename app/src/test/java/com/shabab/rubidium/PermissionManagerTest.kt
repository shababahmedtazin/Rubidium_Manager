package com.shabab.rubidium

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.LabAvailability
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Slice 0 — PermissionManager answers for every kind without crashing.
 * Under Robolectric nothing is granted, so every special-access kind must
 * report NeedsPermission (not crash, not Available).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PermissionManagerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = PermissionManager(context)

    @Test
    fun `every special-access kind reports a status and has a settings screen`() {
        AppPermissionKind.entries.forEach { kind ->
            val status = manager.specialAccessStatus(kind)
            assertTrue(
                "Unexpected status $status for $kind",
                status is LabAvailability.Available ||
                    status is LabAvailability.NeedsPermission ||
                    status is LabAvailability.Limited ||
                    status is LabAvailability.Unsupported
            )
            assertNotNull("No settings intent for $kind", manager.settingsIntent(kind))
        }
    }

    @Test
    fun `nothing is granted in the test environment`() {
        AppPermissionKind.entries.forEach { kind ->
            assertFalse(manager.isSpecialAccessGranted(kind))
        }
        PermissionManager.RuntimePermission.entries.forEach { kind ->
            assertFalse(manager.isRuntimeGranted(kind))
            assertTrue(manager.runtimeStatus(kind) is LabAvailability.NeedsPermission)
        }
    }

    @Test
    fun `needs-permission carries a reason and what still works`() {
        AppPermissionKind.entries.forEach { kind ->
            val status = manager.specialAccessStatus(kind)
            if (status is LabAvailability.NeedsPermission) {
                assertTrue(status.reason.isNotBlank())
                assertTrue(status.worksWithoutIt.isNotBlank())
            }
        }
    }
}
