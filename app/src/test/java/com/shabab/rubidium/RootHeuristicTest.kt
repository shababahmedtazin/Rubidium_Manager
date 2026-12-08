package com.shabab.rubidium

import com.shabab.rubidium.data.real.system.RootHeuristic
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.5 — shared root heuristic: the strongest claim is "Possible",
 * never "Rooted". Runs on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w95/run-w95-tests.sh.
 */
class RootHeuristicTest {

    @Test
    fun `nothing found is not detected`() {
        val result = RootHeuristic.label(suFound = false, managerFound = false, testKeys = false)
        assertFalse(result.possible)
        assertEquals("Not detected", result.statusLabel)
        assertEquals("Not detected (heuristic)", result.confidenceLabel)
    }

    @Test
    fun `any single signal makes it possible`() {
        val bySu = RootHeuristic.label(suFound = true, managerFound = false, testKeys = false)
        val byManager = RootHeuristic.label(suFound = false, managerFound = true, testKeys = false)
        val byTestKeys = RootHeuristic.label(suFound = false, managerFound = false, testKeys = true)
        for (result in listOf(bySu, byManager, byTestKeys)) {
            assertTrue(result.possible)
            assertEquals("Possible", result.statusLabel)
            assertEquals("Possible (heuristic)", result.confidenceLabel)
        }
    }

    @Test
    fun `su binary in a path dir is found`() {
        val dir = Files.createTempDirectory("rb-root-test-").toFile()
        try {
            assertFalse(RootHeuristic.suFoundOnPath(listOf(dir.absolutePath)))
            File(dir, "su").createNewFile()
            assertTrue(RootHeuristic.suFoundOnPath(listOf(dir.absolutePath)))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `empty and missing path dirs are not found`() {
        val dir = Files.createTempDirectory("rb-root-test-").toFile()
        try {
            assertFalse(RootHeuristic.suFoundOnPath(listOf(dir.absolutePath, "/no/such/dir")))
            assertFalse(RootHeuristic.suFoundOnPath(emptyList()))
        } finally {
            dir.deleteRecursively()
        }
    }
}
