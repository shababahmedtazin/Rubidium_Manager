package com.shabab.rubidium

import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.model.BackupDestination
import com.shabab.rubidium.data.model.BackupFrequency
import com.shabab.rubidium.data.model.ResourceState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeAppRepositoryTest {

    @Test
    fun `apps repo seeds 86 packages with signing components ABIs and supports launch uninstall undo cache and permissions`() = runBlocking {
        val repo = FakeAppRepository()
        val initialApps = (repo.observeApps().first() as ResourceState.Success).data
        assertEquals(86, initialApps.size)
        assertEquals(86, initialApps.map { it.packageName }.toSet().size)
        assertTrue(initialApps.all { it.signing.sha256Fingerprint.isNotEmpty() && it.signing.schemeFlags.isNotEmpty() })
        assertTrue(initialApps.all { it.components.activities.isNotEmpty() && it.nativeAbis.isNotEmpty() })
        val userApp = initialApps.first { !it.isSystem }
        val systemApp = initialApps.first { it.isSystem }

        // Launch updates lastUsedMillis
        val launchRes = repo.launchApp(userApp.packageName)
        assertTrue(launchRes.isSuccess)

        // System app cannot be uninstalled
        val sysUninstall = repo.uninstallApps(setOf(systemApp.packageName))
        assertTrue(sysUninstall.isFailure)

        // User app uninstall + undo
        val token = repo.uninstallApps(setOf(userApp.packageName)).getOrThrow()
        assertEquals(1, token.removedApps.size)
        val afterUninstall = (repo.observeApps().first() as ResourceState.Success).data
        assertEquals(85, afterUninstall.size)

        repo.undoUninstall(token).getOrThrow()
        val afterUndo = (repo.observeApps().first() as ResourceState.Success).data
        assertEquals(86, afterUndo.size)

        // Clear cache sets cacheSizeBytes to 0
        val appWithCache = afterUndo.first { it.cacheSizeBytes > 0L }
        val freed = repo.clearAppCache(appWithCache.packageName).getOrThrow()
        assertTrue(freed > 0L)
        val cleared = (repo.observeApps().first() as ResourceState.Success).data
            .first { it.packageName == appWithCache.packageName }
        assertEquals(0L, cleared.cacheSizeBytes)

        // Toggle permission flips boolean state
        val appWithPerm = cleared.takeIf { it.permissions.isNotEmpty() }
            ?: afterUndo.first { it.permissions.isNotEmpty() }
        val perm = appWithPerm.permissions.first()
        val toggledState = repo.togglePermission(appWithPerm.packageName, perm.id).getOrThrow()
        assertEquals(!perm.granted, toggledState)
    }

    @Test
    fun `usage access and backup flow plus delete undo and schedule mutate state`() = runBlocking {
        val repo = FakeAppRepository()
        assertTrue(repo.observeUsageAccessGranted().first())
        repo.setUsageAccessGranted(false)
        assertFalse(repo.observeUsageAccessGranted().first())
        repo.setUsageAccessGranted(true)
        assertTrue(repo.observeUsageAccessGranted().first())

        val initialApps = (repo.observeApps().first() as ResourceState.Success).data
        val selectedPkgs = initialApps.filter { !it.isSystem }.take(12).map { it.packageName }.toSet()
        assertEquals(12, selectedPkgs.size)

        val phases = repo.runBackup(
            packageNames = selectedPkgs,
            includeSplits = true,
            destination = BackupDestination.SD_CARD,
            stepDelayMs = 0L
        ).toList()
        assertTrue(phases.last().isDone)
        assertEquals(12, phases.last().total)

        val backupsAfterRun = (repo.observeBackups().first() as ResourceState.Success).data
        assertTrue(backupsAfterRun.size >= 12)
        val firstBackup = backupsAfterRun.first()
        assertEquals(BackupDestination.SD_CARD, firstBackup.destination)
        assertTrue(firstBackup.includesSplits)

        val restoreMsg = repo.restoreBackup(firstBackup.id).getOrThrow()
        assertTrue(restoreMsg.contains(firstBackup.appName))

        val undoToken = repo.deleteBackup(firstBackup.id).getOrThrow()
        val afterDelete = (repo.observeBackups().first() as ResourceState.Success).data
        assertEquals(backupsAfterRun.size - 1, afterDelete.size)

        repo.undoDeleteBackup(undoToken).getOrThrow()
        val afterRestore = (repo.observeBackups().first() as ResourceState.Success).data
        assertEquals(backupsAfterRun.size, afterRestore.size)

        repo.updateAutoBackupSchedule {
            it.copy(enabled = false, frequency = BackupFrequency.DAILY, destination = BackupDestination.CLOUD)
        }
        val sched = repo.observeAutoBackupSchedule().first()
        assertFalse(sched.enabled)
        assertEquals(BackupFrequency.DAILY, sched.frequency)
        assertEquals(BackupDestination.CLOUD, sched.destination)
    }
}
