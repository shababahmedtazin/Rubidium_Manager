package com.shabab.rubidium

import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.model.AutoCleanFrequency
import com.shabab.rubidium.data.model.CleanCategoryId
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeCleanRepositoryTest {

    @Test
    fun `scan finds ~2_4 GB across 9 categories and clean plus undo mutate storage state`() = runBlocking {
        val repo = FakeCleanRepository()
        val initialCats = (repo.observeCategories().first() as ResourceState.Success).data
        assertEquals(9, initialCats.size)

        val scanPhases = repo.runScan(stepDelayMs = 0L).toList()
        assertTrue(scanPhases.last() is CleanPhase.Results)
        val totalFound = initialCats.sumOf { it.sizeBytes }
        assertEquals("2.4 GB", Formatters.formatBytes(totalFound))

        // Clean all 9 categories
        val selectedIds = initialCats.map { it.id }.toSet()
        val cleanPhases = repo.runClean(selectedIds, stepDelayMs = 0L).toList()
        val success = cleanPhases.last() as CleanPhase.Success
        assertEquals(totalFound, success.summary.freedBytes)
        assertTrue(success.summary.storageAfterPct < success.summary.storageBeforePct)

        val afterClean = (repo.observeCategories().first() as ResourceState.Success).data
        assertEquals(0L, afterClean.sumOf { it.sizeBytes })

        // Undo restores all categories
        repo.undoLastClean(success.summary.undoToken).getOrThrow()
        val afterUndo = (repo.observeCategories().first() as ResourceState.Success).data
        assertEquals(totalFound, afterUndo.sumOf { it.sizeBytes })

        // Toggle single category + auto-clean config + suggestion dismiss/restore
        repo.setCategoryEnabled(CleanCategoryId.APP_CACHE, false)
        val toggled = (repo.observeCategories().first() as ResourceState.Success).data
        assertEquals(false, toggled.first { it.id == CleanCategoryId.APP_CACHE }.enabled)

        repo.updateAutoClean { it.copy(frequency = AutoCleanFrequency.DAILY, thresholdPercent = 80) }
        val autoClean = repo.observeAutoClean().first()
        assertEquals(AutoCleanFrequency.DAILY, autoClean.frequency)
        assertEquals(80, autoClean.thresholdPercent)

        val initialSuggestions = repo.observeSuggestions().first()
        assertEquals(3, initialSuggestions.size)
        repo.dismissSuggestion(initialSuggestions.first().id)
        assertEquals(2, repo.observeSuggestions().first().size)
        repo.restoreSuggestions()
        assertEquals(3, repo.observeSuggestions().first().size)
    }
}
