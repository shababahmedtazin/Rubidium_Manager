package com.shabab.rubidium

import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenshotAlbum
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeScreenshotRepositoryTest {

    @Test
    fun `screenshots support duplicate piles, album move, delete and undo`() = runBlocking {
        val repo = FakeScreenshotRepository()
        val initial = (repo.observeScreenshots().first() as ResourceState.Success).data
        assertTrue(initial.size >= 20)
        assertTrue(initial.any { it.duplicateGroupId != null })
        assertTrue(initial.any { it.similarGroupId != null })
        assertTrue(initial.any { it.isOld })
        assertTrue(initial.any { it.isJunk })

        // Move a subset to Banking
        val targetIds = setOf("ss_04", "ss_08")
        val moved = repo.moveToAlbum(targetIds, ScreenshotAlbum.BANKING).getOrThrow()
        assertEquals(2, moved)
        val afterMove = (repo.observeScreenshots().first() as ResourceState.Success).data
        assertEquals(ScreenshotAlbum.BANKING, afterMove.first { it.id == "ss_08" }.album)

        // Delete and undo
        val token = repo.deleteScreenshots(setOf("ss_11", "ss_12")).getOrThrow()
        assertEquals(2, token.removedItems.size)
        val afterDelete = (repo.observeScreenshots().first() as ResourceState.Success).data
        assertEquals(initial.size - 2, afterDelete.size)

        repo.undoDelete(token).getOrThrow()
        val afterUndo = (repo.observeScreenshots().first() as ResourceState.Success).data
        assertEquals(initial.size, afterUndo.size)
    }
}
