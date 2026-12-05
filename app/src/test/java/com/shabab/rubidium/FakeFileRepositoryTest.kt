package com.shabab.rubidium

import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.StorageVolume
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeFileRepositoryTest {

    @Test
    fun `initial tree contains roughly 80 nodes and mutations update state`() = runBlocking {
        val repo = FakeFileRepository()
        val initial = (repo.observeNodes().first() as ResourceState.Success).data
        assertTrue("Expected ~80 nodes, got ${initial.size}", initial.size in 70..100)

        // Create folder
        val newFolder = repo.createFolder("root_internal", "TestDest").getOrThrow()
        assertEquals("/storage/emulated/0/TestDest", newFolder.path)

        // Copy a file into TestDest
        val sampleFile = initial.first { it.id == "doc_01" }
        repo.pasteSingleItem(sampleFile, newFolder.id, StorageVolume.INTERNAL, ClipboardOp.COPY, null).getOrThrow()

        // Copy again with KEEP_BOTH conflict resolution
        repo.pasteSingleItem(sampleFile, newFolder.id, StorageVolume.INTERNAL, ClipboardOp.COPY, ConflictResolution.KEEP_BOTH).getOrThrow()

        val afterCopy = (repo.observeNodes().first() as ResourceState.Success).data
        val copiedChildren = afterCopy.filter { it.parentId == newFolder.id }
        assertEquals(2, copiedChildren.size)

        // Rename first copied item
        val firstCopy = copiedChildren.first()
        repo.renameNode(firstCopy.id, "renamed_spec.md").getOrThrow()
        val afterRename = (repo.observeNodes().first() as ResourceState.Success).data
        assertEquals("renamed_spec.md", afterRename.first { it.id == firstCopy.id }.name)

        // Cut original file into TestDest
        repo.pasteSingleItem(sampleFile, newFolder.id, StorageVolume.INTERNAL, ClipboardOp.CUT, null).getOrThrow()
        val afterCut = (repo.observeNodes().first() as ResourceState.Success).data
        assertEquals(newFolder.id, afterCut.first { it.id == sampleFile.id }.parentId)

        // Delete folder and undo
        val token = repo.deleteNodesToTrash(listOf(newFolder.id)).getOrThrow()
        assertNotNull(token)
        val afterDelete = (repo.observeNodes().first() as ResourceState.Success).data
        assertTrue(afterDelete.none { it.id == newFolder.id || it.id == sampleFile.id })

        repo.undoDelete(token).getOrThrow()
        val afterUndo = (repo.observeNodes().first() as ResourceState.Success).data
        assertTrue(afterUndo.any { it.id == newFolder.id })
        assertTrue(afterUndo.any { it.id == sampleFile.id })
    }
}
