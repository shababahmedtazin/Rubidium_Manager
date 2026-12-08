package com.shabab.rubidium

import com.shabab.rubidium.data.model.AppPermissionRisk
import com.shabab.rubidium.data.real.apps.PermissionClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionClassifierTest {

    @Test
    fun dangerousIsHigh() {
        val entry = PermissionClassifier.classify(
            "android.permission.CAMERA",
            PermissionClassifier.PROTECTION_DANGEROUS,
            "android.permission-group.CAMERA",
            granted = true
        )
        assertEquals(AppPermissionRisk.HIGH, entry.risk)
        assertEquals("android.permission.CAMERA", entry.id)
        assertEquals("Camera", entry.group)
        assertEquals(true, entry.granted)
    }

    @Test
    fun signatureIsMedium() {
        val entry = PermissionClassifier.classify(
            "android.permission.BIND_ACCESSIBILITY_SERVICE",
            PermissionClassifier.PROTECTION_SIGNATURE,
            null,
            granted = false
        )
        assertEquals(AppPermissionRisk.MEDIUM, entry.risk)
        assertEquals("Other", entry.group)
    }

    @Test
    fun normalIsLow() {
        val entry = PermissionClassifier.classify(
            "android.permission.INTERNET",
            PermissionClassifier.PROTECTION_NORMAL,
            "android.permission-group.NETWORK",
            granted = true
        )
        assertEquals(AppPermissionRisk.LOW, entry.risk)
        assertEquals("Network", entry.group)
    }

    @Test
    fun protectionFlagsDoNotChangeBase() {
        // DANGEROUS (1) with the privileged flag bit set (0x10) still masks to 1.
        val entry = PermissionClassifier.classify(
            "android.permission.CAMERA",
            PermissionClassifier.PROTECTION_DANGEROUS or 0x10,
            null,
            granted = true
        )
        assertEquals(AppPermissionRisk.HIGH, entry.risk)
    }

    @Test
    fun groupPrettified() {
        assertEquals(
            "Calendar",
            PermissionClassifier.prettifyGroup("android.permission-group.CALENDAR")
        )
        assertEquals("My group", PermissionClassifier.prettifyGroup("com.example.MY_GROUP"))
        assertEquals("Other", PermissionClassifier.prettifyGroup(null))
        assertEquals("Other", PermissionClassifier.prettifyGroup(""))
    }
}
