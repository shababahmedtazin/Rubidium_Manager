package com.shabab.rubidium

import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupFrequency
import com.shabab.rubidium.data.real.apps.ApkShareName
import com.shabab.rubidium.data.real.apps.backup.BackupManifest
import com.shabab.rubidium.data.real.apps.backup.BackupMath
import com.shabab.rubidium.data.real.work.WorkSchedulePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/**
 * W10.2 — backup math: hashes, name sanitizing, manifest
 * serialization, restore pre-check decision table, auto-backup
 * change detection, pruning policy, dedupe, success copy, record ids,
 * auto-backup schedule policy.
 *
 * The filesystem / PackageManager half (copy + verify, SAF folders,
 * Room index, rescan, staging + install) cannot run on the JVM — it
 * is a PC/on-device check (docs/blockers.md, W10.2).
 */
class BackupMathTest {

    private fun manifest(
        signerSha256: String = "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899",
        versionCode: Int = 677803900,
        abiList: List<String> = emptyList()
    ) = BackupManifest(
        packageName = "com.android.chrome",
        label = "Chrome",
        versionName = "131.0.6778.39",
        versionCode = versionCode,
        minSdk = 31,
        targetSdk = 35,
        signerSha256 = signerSha256,
        sizeBytes = 123_456_789L,
        createdAtMs = 1_766_000_000_000L,
        splitNames = listOf("split_config.arm64_v8a.apk"),
        installerAtBackup = "com.android.vending",
        abiList = abiList,
        hashes = mapOf(
            "base.apk" to "aa".repeat(32),
            "split_config.arm64_v8a.apk" to "bb".repeat(32)
        )
    )

    private fun installed(versionCode: Int, signerSha256: String) =
        BackupMath.InstalledAppInfo(versionCode, signerSha256)

    // -- Hashes ---------------------------------------------------------------

    @Test
    fun sha256KnownVector() {
        // SHA-256("abc") — FIPS 180-4.
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            BackupMath.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun sha256StreamMatchesBytes() {
        val bytes = "hello backup".toByteArray(Charsets.UTF_8)
        assertEquals(
            BackupMath.sha256Hex(bytes),
            BackupMath.sha256Hex(ByteArrayInputStream(bytes))
        )
    }

    // -- Names ----------------------------------------------------------------

    @Test
    fun sanitizeReplacesUnsafeChars() {
        assertEquals("Chrome_123_beta", BackupMath.sanitize("Chrome 123/beta"))
        assertEquals("app", BackupMath.sanitize(""))
        assertEquals("app", BackupMath.sanitize("!!!"))
        assertEquals("a_b...1", BackupMath.sanitize("a   b...1"))
    }

    @Test
    fun sanitizeMatchesApkShareName() {
        val inputs = listOf(
            "Firefox", "My App!", "Signal (Play)", "...App...", "a   b",
            "", "!!!", "Chrome 123/beta", "a".repeat(100)
        )
        for (input in inputs) {
            assertEquals(
                "sanitize($input)",
                ApkShareName.sanitize(input),
                BackupMath.sanitize(input)
            )
        }
    }

    @Test
    fun backupFolderNameLayout() {
        assertEquals(
            "Chrome_com.android.chrome_131.0.6778.39(677803900)",
            BackupMath.backupFolderName(
                "Chrome", "com.android.chrome", "131.0.6778.39", 677803900
            )
        )
        assertEquals(
            "My_App_com.example.app_1.0_beta(42)",
            BackupMath.backupFolderName("My App!", "com.example.app", "1.0/beta", 42)
        )
    }

    @Test
    fun uniqueFolderNameSuffixesOnCollision() {
        assertEquals("base", BackupMath.uniqueFolderName("base") { false })
        assertEquals("base_2", BackupMath.uniqueFolderName("base") { it == "base" })
        val taken = setOf("base", "base_2", "base_3")
        assertEquals("base_4", BackupMath.uniqueFolderName("base") { it in taken })
    }

    // -- Success copy ---------------------------------------------------------

    @Test
    fun successCopyCountsVerifiedOnly() {
        assertEquals("0 apps safe", BackupMath.successCopyText(0))
        assertEquals("1 app safe", BackupMath.successCopyText(1))
        assertEquals("12 apps safe", BackupMath.successCopyText(12))
    }

    @Test
    fun autoBackupSummaryText() {
        assertEquals("1 app backed up", BackupMath.autoBackupSummaryText(1))
        assertEquals("3 apps backed up", BackupMath.autoBackupSummaryText(3))
    }

    @Test
    fun freeSpacePrecheck() {
        assertTrue(BackupMath.hasEnoughFreeSpace(null, 1_000_000L))
        assertTrue(BackupMath.hasEnoughFreeSpace(1_000_000L, 1_000_000L))
        assertTrue(BackupMath.hasEnoughFreeSpace(2_000_000L, 1_000_000L))
        assertFalse(BackupMath.hasEnoughFreeSpace(999_999L, 1_000_000L))
    }

    // -- Manifest -------------------------------------------------------------

    @Test
    fun manifestRoundTrip() {
        val original = manifest()
        val parsed = BackupManifest.parse(original.toJson())
        assertEquals(original, parsed)
    }

    @Test
    fun manifestParseRejectsGarbage() {
        assertNull(BackupManifest.parse(""))
        assertNull(BackupManifest.parse("not json"))
        assertNull(BackupManifest.parse("""{"label":"No package"}"""))
    }

    @Test
    fun manifestParseToleratesUnknownKeysAndMissingOptionals() {
        val json = """{
            "package": "com.example.app", "label": "Example",
            "versionName": "2.0", "versionCode": 7,
            "futureField": {"nested": true}, "hashes": {"base.apk": "cc"}
        }"""
        val parsed = BackupManifest.parse(json)
        assertTrue(parsed != null)
        assertEquals("com.example.app", parsed?.packageName)
        assertEquals(7, parsed?.versionCode)
        assertEquals("", parsed?.signerSha256)
        assertEquals(emptyList<String>(), parsed?.splitNames)
        assertEquals(emptyList<String>(), parsed?.abiList)
        assertEquals(mapOf("base.apk" to "cc"), parsed?.hashes)
    }

    @Test
    fun manifestAppVersionMirrorsVersionName() {
        assertEquals("131.0.6778.39", manifest().appVersion)
        assertTrue(manifest().hasSplits)
        assertFalse(manifest().copy(splitNames = emptyList()).hasSplits)
    }

    // -- Restore pre-checks ---------------------------------------------------

    @Test
    fun restoreReadyForFreshInstall() {
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(),
            installed = null,
            canRequestInstalls = true,
            deviceAbis = listOf("arm64-v8a", "armeabi-v7a")
        )
        assertEquals(BackupMath.RestoreDecision.Ready, decision)
    }

    @Test
    fun restoreBlockedWithoutUnknownSourcesPermission() {
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(),
            installed = null,
            canRequestInstalls = false,
            deviceAbis = listOf("arm64-v8a")
        )
        assertTrue(decision is BackupMath.RestoreDecision.Blocked)
        assertEquals(
            BackupMath.RestoreBlockKind.UNKNOWN_SOURCES,
            (decision as BackupMath.RestoreDecision.Blocked).kind
        )
        assertTrue(decision.reason.contains("Install unknown apps"))
    }

    @Test
    fun restoreSignerMismatchBlocked() {
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(),
            installed = installed(
                677803900,
                "FF:EE:DD:CC:BB:AA:99:88:77:66:55:44:33:22:11:00:FF:EE:DD:CC:BB:AA:99:88:77:66:55:44:33:22:11:00"
            ),
            canRequestInstalls = true,
            deviceAbis = listOf("arm64-v8a")
        )
        assertTrue(decision is BackupMath.RestoreDecision.Blocked)
        assertEquals(
            BackupMath.RestoreBlockKind.SIGNER_MISMATCH,
            (decision as BackupMath.RestoreDecision.Blocked).kind
        )
        assertTrue(decision.reason.contains("Uninstall the current version first"))
    }

    @Test
    fun restoreSameSignerInBothSpellingsIsReady() {
        // Manifest stores plain lower-case hex; PackageManager reads
        // come back colon-separated upper-case (CertificateInfo).
        val plain = "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899"
        val colonUpper = plain.chunked(2).joinToString(":").uppercase()
        assertTrue(BackupMath.signersEqual(plain, colonUpper))
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(signerSha256 = plain),
            installed = installed(677803900, colonUpper),
            canRequestInstalls = true,
            deviceAbis = listOf("arm64-v8a")
        )
        assertEquals(BackupMath.RestoreDecision.Ready, decision)
    }

    @Test
    fun restoreDowngradeBlockedEvenWithSameSigner() {
        val signer = manifest().signerSha256
        val colonUpper = signer.chunked(2).joinToString(":").uppercase()
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(versionCode = 100),
            installed = installed(200, colonUpper),
            canRequestInstalls = true,
            deviceAbis = listOf("arm64-v8a")
        )
        assertTrue(decision is BackupMath.RestoreDecision.Blocked)
        assertEquals(
            BackupMath.RestoreBlockKind.DOWNGRADE,
            (decision as BackupMath.RestoreDecision.Blocked).kind
        )
        assertTrue(decision.reason.contains("Android blocks downgrades"))
    }

    @Test
    fun restoreUpgradeIsReady() {
        val signer = manifest().signerSha256
        val colonUpper = signer.chunked(2).joinToString(":").uppercase()
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(versionCode = 300),
            installed = installed(200, colonUpper),
            canRequestInstalls = true,
            deviceAbis = listOf("arm64-v8a")
        )
        assertEquals(BackupMath.RestoreDecision.Ready, decision)
    }

    @Test
    fun restoreAbiMismatchBlockedButEmptyAbiListIsCompatible() {
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(abiList = listOf("x86_64")),
            installed = null,
            canRequestInstalls = true,
            deviceAbis = listOf("arm64-v8a", "armeabi-v7a")
        )
        assertTrue(decision is BackupMath.RestoreDecision.Blocked)
        assertEquals(
            BackupMath.RestoreBlockKind.ABI_INCOMPATIBLE,
            (decision as BackupMath.RestoreDecision.Blocked).kind
        )
        // No native code at all: compatible with every device.
        assertEquals(
            BackupMath.RestoreDecision.Ready,
            BackupMath.decideRestorePrecheck(
                manifest = manifest(abiList = emptyList()),
                installed = null,
                canRequestInstalls = true,
                deviceAbis = listOf("arm64-v8a")
            )
        )
        // One overlapping ABI is enough.
        assertEquals(
            BackupMath.RestoreDecision.Ready,
            BackupMath.decideRestorePrecheck(
                manifest = manifest(abiList = listOf("x86_64", "arm64-v8a")),
                installed = null,
                canRequestInstalls = true,
                deviceAbis = listOf("arm64-v8a")
            )
        )
    }

    @Test
    fun restoreDowngradeBeatsAbiMismatch() {
        val signer = manifest().signerSha256
        val colonUpper = signer.chunked(2).joinToString(":").uppercase()
        val decision = BackupMath.decideRestorePrecheck(
            manifest = manifest(versionCode = 100, abiList = listOf("x86_64")),
            installed = installed(200, colonUpper),
            canRequestInstalls = true,
            deviceAbis = listOf("arm64-v8a")
        )
        assertEquals(
            BackupMath.RestoreBlockKind.DOWNGRADE,
            (decision as BackupMath.RestoreDecision.Blocked).kind
        )
    }

    @Test
    fun signersEqualRequiresBothSidesNonBlank() {
        assertFalse(BackupMath.signersEqual("", "aabb"))
        assertFalse(BackupMath.signersEqual("aabb", ""))
        assertFalse(BackupMath.signersEqual("aabb", "ccdd"))
    }

    // -- Auto-backup change detection + pruning -------------------------------

    @Test
    fun needsAutoBackupRules() {
        assertTrue(BackupMath.needsAutoBackup(null, null, 1000L, 5))
        assertTrue(BackupMath.needsAutoBackup(4, 1000L, 1000L, 5))
        assertTrue(BackupMath.needsAutoBackup(5, 1000L, 2000L, 5))
        assertFalse(BackupMath.needsAutoBackup(5, 2000L, 1000L, 5))
        assertFalse(BackupMath.needsAutoBackup(5, 2000L, 2000L, 5))
    }

    @Test
    fun pruneKeepNewestDropsOldestFirst() {
        fun row(version: Int) = BackupMath.BackupIndexRow(
            id = "bk_com.example_$version",
            packageName = "com.example",
            label = "Example",
            versionName = "1.$version",
            versionCode = version,
            sizeBytes = 1000L,
            createdAtMs = version.toLong(),
            folderUri = "/backups/v$version",
            folderName = "v$version",
            hasSplits = false,
            folderExists = true
        )
        val newestFirst = listOf(5, 4, 3, 2, 1).map { row(it) }
        val pruned = BackupMath.pruneKeepNewest(newestFirst, 3)
        assertEquals(listOf(2, 1), pruned.map { it.versionCode })
        assertEquals(emptyList<BackupMath.BackupIndexRow>(), BackupMath.pruneKeepNewest(newestFirst, 5))
        assertEquals(emptyList<BackupMath.BackupIndexRow>(), BackupMath.pruneKeepNewest(newestFirst, 9))
        // keepLastN coerces to >= 1: keeping zero would delete the only backup.
        assertEquals(listOf(4, 3, 2, 1), BackupMath.pruneKeepNewest(newestFirst, 0).map { it.versionCode })
    }

    @Test
    fun dedupeBackupsPrefersExistingFolder() {
        fun row(version: Int, exists: Boolean, createdAt: Long) =
            BackupMath.BackupIndexRow(
                id = "bk_com.example_$version",
                packageName = "com.example",
                label = "Example",
                versionName = "1.$version",
                versionCode = version,
                sizeBytes = 1000L,
                createdAtMs = createdAt,
                folderUri = if (exists) "/backups/v$version" else "/gone/v$version",
                folderName = "v$version",
                hasSplits = false,
                folderExists = exists
            )
        val merged = BackupMath.dedupeBackups(
            listOf(row(7, false, 7000L), row(7, true, 7000L), row(6, true, 6000L))
        )
        assertEquals(2, merged.size)
        assertEquals(7, merged[0].versionCode)
        assertTrue(merged[0].folderExists)
        assertEquals(6, merged[1].versionCode)
    }

    // -- Record ids -----------------------------------------------------------

    @Test
    fun backupRecordIdRoundTrip() {
        val id = BackupMath.backupRecordId("com.android.chrome", 677803900)
        assertEquals("bk_com.android.chrome_677803900", id)
        assertEquals(
            "com.android.chrome" to 677803900,
            BackupMath.parseBackupId(id)
        )
        assertNull(BackupMath.parseBackupId("foo"))
        assertNull(BackupMath.parseBackupId("bk_"))
        assertNull(BackupMath.parseBackupId("bk_com.example_abc"))
        assertNull(BackupMath.parseBackupId("bk__5"))
    }

    // -- Schedule policy ------------------------------------------------------

    @Test
    fun autoBackupDecisionTable() {
        val disabled = AutoBackupSchedule(enabled = false)
        assertEquals(
            WorkSchedulePolicy.AutoBackupDecision.Cancel,
            WorkSchedulePolicy.autoBackupDecision(disabled)
        )
        val daily = AutoBackupSchedule(enabled = true, frequency = BackupFrequency.DAILY)
        assertEquals(
            WorkSchedulePolicy.AutoBackupDecision.Schedule(1L, false, false),
            WorkSchedulePolicy.autoBackupDecision(daily)
        )
        val weeklyWifiCharging = AutoBackupSchedule(
            enabled = true,
            frequency = BackupFrequency.WEEKLY,
            requireWifi = true,
            requireCharging = true
        )
        assertEquals(
            WorkSchedulePolicy.AutoBackupDecision.Schedule(7L, true, true),
            WorkSchedulePolicy.autoBackupDecision(weeklyWifiCharging)
        )
        val monthly = AutoBackupSchedule(enabled = true, frequency = BackupFrequency.MONTHLY)
        assertEquals(
            WorkSchedulePolicy.AutoBackupDecision.Schedule(30L, false, false),
            WorkSchedulePolicy.autoBackupDecision(monthly)
        )
        assertEquals(1L, WorkSchedulePolicy.autoBackupPeriodDays(BackupFrequency.DAILY))
        assertEquals(7L, WorkSchedulePolicy.autoBackupPeriodDays(BackupFrequency.WEEKLY))
        assertEquals(30L, WorkSchedulePolicy.autoBackupPeriodDays(BackupFrequency.MONTHLY))
    }
}
