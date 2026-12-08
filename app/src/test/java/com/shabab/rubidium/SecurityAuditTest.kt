package com.shabab.rubidium

import com.shabab.rubidium.data.AccessSnapshot
import com.shabab.rubidium.data.computeAccessDiff
import com.shabab.rubidium.data.real.security.AuditedInstalledApp
import com.shabab.rubidium.data.real.security.AuditRiskLevel
import com.shabab.rubidium.data.real.security.ElevatedAccessKind
import com.shabab.rubidium.data.real.security.InstallOriginCategory
import com.shabab.rubidium.data.real.security.InstallerClassification
import com.shabab.rubidium.data.real.security.SideloadCsv
import com.shabab.rubidium.data.real.security.SignatureLineage
import com.shabab.rubidium.data.real.security.classifyAccessRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityRiskTest {

    @Test
    fun systemAppIsAlwaysLow() {
        assertEquals(
            AuditRiskLevel.LOW,
            classifyAccessRisk(ElevatedAccessKind.ACCESSIBILITY, isSystem = true, canRetrieveWindowContent = true)
        )
        assertEquals(
            AuditRiskLevel.LOW,
            classifyAccessRisk(ElevatedAccessKind.DEVICE_ADMIN, isSystem = true)
        )
        assertEquals(
            AuditRiskLevel.LOW,
            classifyAccessRisk(ElevatedAccessKind.NOTIFICATION_LISTENER, isSystem = true, installerIsKnownStore = false)
        )
    }

    @Test
    fun accessibilityWithWindowContentIsHighWithoutIsMedium() {
        assertEquals(
            AuditRiskLevel.HIGH,
            classifyAccessRisk(ElevatedAccessKind.ACCESSIBILITY, isSystem = false, canRetrieveWindowContent = true)
        )
        assertEquals(
            AuditRiskLevel.MEDIUM,
            classifyAccessRisk(ElevatedAccessKind.ACCESSIBILITY, isSystem = false, canRetrieveWindowContent = false)
        )
    }

    @Test
    fun deviceAdminNonSystemIsHigh() {
        assertEquals(
            AuditRiskLevel.HIGH,
            classifyAccessRisk(ElevatedAccessKind.DEVICE_ADMIN, isSystem = false)
        )
    }

    @Test
    fun listenerFromUnknownStoreIsHighFromKnownStoreIsMedium() {
        assertEquals(
            AuditRiskLevel.HIGH,
            classifyAccessRisk(ElevatedAccessKind.NOTIFICATION_LISTENER, isSystem = false, installerIsKnownStore = false)
        )
        assertEquals(
            AuditRiskLevel.MEDIUM,
            classifyAccessRisk(ElevatedAccessKind.NOTIFICATION_LISTENER, isSystem = false, installerIsKnownStore = true)
        )
    }
}

class InstallerClassificationTest {

    private val altStores = setOf("com.sec.android.app.samsungapps", "org.fdroid.fdroid")

    @Test
    fun playStore() {
        assertEquals(
            InstallOriginCategory.PLAY_STORE,
            InstallerClassification.classifyInstaller("com.android.vending", false, altStores)
        )
    }

    @Test
    fun installedFromFile() {
        assertEquals(
            InstallOriginCategory.INSTALLED_FROM_FILE,
            InstallerClassification.classifyInstaller("com.android.packageinstaller", false, altStores)
        )
        assertEquals(
            InstallOriginCategory.INSTALLED_FROM_FILE,
            InstallerClassification.classifyInstaller("com.google.android.packageinstaller", false, altStores)
        )
    }

    @Test
    fun adbAndNullAreUnknown() {
        assertEquals(
            InstallOriginCategory.ADB_OR_UNKNOWN,
            InstallerClassification.classifyInstaller("com.android.shell", false, altStores)
        )
        assertEquals(
            InstallOriginCategory.ADB_OR_UNKNOWN,
            InstallerClassification.classifyInstaller(null, false, altStores)
        )
        assertEquals(
            InstallOriginCategory.ADB_OR_UNKNOWN,
            InstallerClassification.classifyInstaller("", false, altStores)
        )
    }

    @Test
    fun otherStores() {
        assertEquals(
            InstallOriginCategory.OTHER_STORE,
            InstallerClassification.classifyInstaller("com.sec.android.app.samsungapps", false, altStores)
        )
        // An unknown installer is still "other store" (never guessed as ADB).
        assertEquals(
            InstallOriginCategory.OTHER_STORE,
            InstallerClassification.classifyInstaller("com.some.store", false, altStores)
        )
    }

    @Test
    fun pureSystemAppIsSystemEvenWithPlayInstaller() {
        assertEquals(
            InstallOriginCategory.SYSTEM,
            InstallerClassification.classifyInstaller("com.android.vending", true, altStores)
        )
    }

    @Test
    fun knownAppOutsideStore() {
        val known = setOf("com.whatsapp")
        assertTrue(
            InstallerClassification.isKnownAppOutsideStore(
                "com.whatsapp", InstallOriginCategory.ADB_OR_UNKNOWN, known
            )
        )
        assertTrue(
            InstallerClassification.isKnownAppOutsideStore(
                "com.whatsapp", InstallOriginCategory.INSTALLED_FROM_FILE, known
            )
        )
        assertFalse(
            InstallerClassification.isKnownAppOutsideStore(
                "com.whatsapp", InstallOriginCategory.PLAY_STORE, known
            )
        )
        assertFalse(
            InstallerClassification.isKnownAppOutsideStore(
                "com.other.app", InstallOriginCategory.ADB_OR_UNKNOWN, known
            )
        )
    }
}

class SignatureLineageTest {

    @Test
    fun baselineStillInHistoryIsRotation() {
        assertTrue(
            SignatureLineage.isCertificateRotation(
                "AA:BB:CC",
                listOf("11:22:33", "AA:BB:CC", "44:55:66")
            )
        )
    }

    @Test
    fun baselineMissingFromHistoryIsReSign() {
        assertFalse(
            SignatureLineage.isCertificateRotation(
                "AA:BB:CC",
                listOf("11:22:33", "44:55:66")
            )
        )
    }

    @Test
    fun emptyHistoryAndNullBaselineAreNotRotation() {
        assertFalse(SignatureLineage.isCertificateRotation("AA:BB:CC", emptyList()))
        assertFalse(SignatureLineage.isCertificateRotation(null, listOf("AA:BB:CC")))
        assertFalse(SignatureLineage.isCertificateRotation("", listOf("AA:BB:CC")))
    }

    @Test
    fun comparisonIsCaseInsensitive() {
        assertTrue(
            SignatureLineage.isCertificateRotation("aa:bb:cc", listOf("AA:BB:CC"))
        )
    }
}

class AccessSnapshotDiffTest {

    @Test
    fun firstScanStoresBaselineNothingIsNew() {
        val diff = computeAccessDiff(
            AccessSnapshot(),
            AccessSnapshot(
                accessibilityIds = listOf("a11y_com.example_svc"),
                listenerIds = listOf("notif_com.example"),
                adminIds = listOf("admin_com.example_cls")
            )
        )
        assertFalse(diff.hadPreviousSnapshot)
        assertTrue(diff.allNewIds.isEmpty())
    }

    @Test
    fun newGrantsAreFlaggedPerGroup() {
        val prev = AccessSnapshot(
            accessibilityIds = listOf("a11y_com.a_svc"),
            listenerIds = listOf("notif_com.a"),
            adminIds = emptyList(),
            lastScanAtMillis = 1000L
        )
        val cur = AccessSnapshot(
            accessibilityIds = listOf("a11y_com.a_svc", "a11y_com.b_svc"),
            listenerIds = listOf("notif_com.a", "notif_com.b"),
            adminIds = listOf("admin_com.c_cls"),
            lastScanAtMillis = 2000L
        )
        val diff = computeAccessDiff(prev, cur)
        assertTrue(diff.hadPreviousSnapshot)
        assertEquals(setOf("a11y_com.b_svc"), diff.newAccessibilityIds)
        assertEquals(setOf("notif_com.b"), diff.newListenerIds)
        assertEquals(setOf("admin_com.c_cls"), diff.newAdminIds)
        assertEquals(3, diff.allNewIds.size)
    }

    @Test
    fun removedGrantsAreNotNew() {
        val prev = AccessSnapshot(
            accessibilityIds = listOf("a11y_com.a_svc", "a11y_com.gone_svc"),
            lastScanAtMillis = 1000L
        )
        val cur = AccessSnapshot(accessibilityIds = listOf("a11y_com.a_svc"), lastScanAtMillis = 2000L)
        val diff = computeAccessDiff(prev, cur)
        assertTrue(diff.allNewIds.isEmpty())
    }
}

class SideloadCsvTest {

    private fun app(
        pkg: String = "com.example",
        label: String = "Example",
        version: String = "1.0",
        installer: String = "Play Store",
        origin: InstallOriginCategory = InstallOriginCategory.PLAY_STORE,
        debuggable: Boolean = false,
        sha: String = "AA:BB",
        changed: Boolean = false,
        rotation: Boolean = false,
        knownOutside: Boolean = false
    ) = AuditedInstalledApp(
        packageName = pkg,
        appName = label,
        origin = origin,
        installerPackage = null,
        installerLabel = installer,
        isDebuggable = debuggable,
        signatureSha256 = sha,
        signatureChangedSinceLastScan = changed,
        appIcon = null,
        versionName = version,
        signatureChangedIsRotation = rotation,
        knownAppOutsideStore = knownOutside
    )

    @Test
    fun headerAndCleanRow() {
        val csv = SideloadCsv.buildCsv(listOf(app()))
        val lines = csv.trimEnd().split("\n")
        assertEquals(2, lines.size)
        assertEquals("package,label,version,installer,debuggable,sha256,hint", lines[0])
        assertEquals("com.example,Example,1.0,Play Store,false,AA:BB,", lines[1])
    }

    @Test
    fun hintColumnListsReasons() {
        val csv = SideloadCsv.buildCsv(
            listOf(
                app(
                    pkg = "com.mod",
                    origin = InstallOriginCategory.INSTALLED_FROM_FILE,
                    installer = "Installed from file",
                    debuggable = true,
                    changed = true
                )
            )
        )
        val row = csv.trimEnd().split("\n")[1]
        assertTrue(row.contains("Installed from file; Debuggable; Signature changed"))
    }

    @Test
    fun rotationIsNotAModHint() {
        val rotated = app(changed = true, rotation = true)
        assertFalse(rotated.hasModHint)
        assertTrue(SideloadCsv.modHintReasons(rotated).any { it.startsWith("Certificate rotated") })
    }

    @Test
    fun escapingQuotesCommasAndNewlines() {
        assertEquals("\"a,b\"", SideloadCsv.csvEscape("a,b"))
        assertEquals("\"a\"\"b\"", SideloadCsv.csvEscape("a\"b"))
        assertEquals("\"a\nb\"", SideloadCsv.csvEscape("a\nb"))
        assertEquals("plain", SideloadCsv.csvEscape("plain"))
        val csv = SideloadCsv.buildCsv(listOf(app(label = "My, \"App\"")))
        assertTrue(csv.contains("\"My, \"\"App\"\"\""))
    }

    @Test
    fun hasModHintCoversAllCases() {
        assertTrue(app(origin = InstallOriginCategory.ADB_OR_UNKNOWN).hasModHint)
        assertTrue(app(origin = InstallOriginCategory.INSTALLED_FROM_FILE).hasModHint)
        assertTrue(app(debuggable = true).hasModHint)
        assertTrue(app(changed = true).hasModHint)
        assertTrue(app(knownOutside = true).hasModHint)
        assertFalse(app().hasModHint)
    }
}
