package com.shabab.rubidium

import com.shabab.rubidium.data.power.DebloatDb
import com.shabab.rubidium.data.power.DebloatEntry
import com.shabab.rubidium.data.power.DebloatGating
import com.shabab.rubidium.data.power.DebloatSafety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Power UI slice — Debloater DB loader, matching and safety gating.
 *
 * The loader never crashes on malformed input: bad rows are skipped
 * and counted, a malformed file yields an empty list. Gating is the
 * single place that decides removability, so these tests pin it:
 * unverified and Unsafe entries are never removable, Expert needs
 * the typed confirmation, and the W11 deny-list always wins.
 */
class DebloatDbTest {

    private val goodJson = """
        {
          "metadata": {"schemaVersion": 1},
          "entries": [
            {"package": "com.example.safe", "label": "Safe App",
             "description": "Harmless.", "safety": "Recommended",
             "source": "uad", "brand": ["example"], "verified": true},
            {"package": "com.example.risky", "label": "Risky App",
             "description": "Careful.", "safety": "Expert",
             "source": "uad", "verified": true},
            {"package": "com.example.seed", "label": "Seed App",
             "description": "Provisional.", "safety": "Advanced",
             "source": "seed", "verified": false}
          ]
        }
    """.trimIndent()

    @Test
    fun parsesGoodEntries() {
        val result = DebloatDb.parse(goodJson)
        assertEquals(3, result.entries.size)
        assertEquals(0, result.rejectedCount)
        assertNull(result.loadError)
        val safe = result.entries[0]
        assertEquals("com.example.safe", safe.packageName)
        assertEquals(DebloatSafety.RECOMMENDED, safe.safety)
        assertEquals(listOf("example"), safe.brands)
        assertTrue(safe.verified)
    }

    @Test
    fun rejectsMalformedRowsAndCountsThem() {
        val json = """
            {"entries": [
              {"package": "com.example.ok", "label": "Ok",
               "description": "Fine.", "safety": "Recommended",
               "source": "uad", "verified": true},
              {"package": "not a package", "label": "Bad shape",
               "description": "Bad.", "safety": "Recommended",
               "source": "uad", "verified": true},
              {"package": "com.example.nosafety", "label": "No safety",
               "description": "Bad.", "safety": "Maybe",
               "source": "uad", "verified": true},
              {"package": "com.example.nodesc", "label": "No description",
               "safety": "Recommended", "source": "uad", "verified": true},
              {"package": "com.example.nolabel",
               "description": "No label.", "safety": "Recommended",
               "source": "uad", "verified": true},
              {"package": "com.example.nosource", "label": "No source",
               "description": "Bad.", "safety": "Recommended",
               "source": "", "verified": true},
              {"package": "com.example.ok", "label": "Duplicate",
               "description": "Second row, same package.",
               "safety": "Advanced", "source": "uad", "verified": true},
              {"package": "com.example.empty", "label": "",
               "description": "Empty label.", "safety": "Recommended",
               "source": "uad", "verified": true},
              "not an object at all",
              {"package": "single", "label": "No dots",
               "description": "No dots in the name.", "safety": "Recommended",
               "source": "uad", "verified": true}
            ]}
        """.trimIndent()
        val result = DebloatDb.parse(json)
        assertEquals(1, result.entries.size)
        assertEquals("com.example.ok", result.entries[0].packageName)
        // 9 rejected: bad shape, unknown safety, missing description,
        // missing label, blank source, duplicate, empty label,
        // non-object row, dotless package.
        assertEquals(9, result.rejectedCount)
    }

    @Test
    fun safetyParsingIsCaseInsensitive() {
        assertEquals(DebloatSafety.RECOMMENDED, DebloatDb.parseSafety("recommended"))
        assertEquals(DebloatSafety.ADVANCED, DebloatDb.parseSafety("Advanced"))
        assertEquals(DebloatSafety.EXPERT, DebloatDb.parseSafety("EXPERT"))
        assertEquals(DebloatSafety.UNSAFE, DebloatDb.parseSafety(" unsafe "))
        assertNull(DebloatDb.parseSafety("maybe"))
        assertNull(DebloatDb.parseSafety(""))
    }

    @Test
    fun unverifiedDefaultsToFalseWhenAbsent() {
        val json = """
            {"entries": [
              {"package": "com.example.noflag", "label": "No flag",
               "description": "No verified field.",
               "safety": "Recommended", "source": "uad"}
            ]}
        """.trimIndent()
        val result = DebloatDb.parse(json)
        assertEquals(1, result.entries.size)
        // Safe default: nothing is removable unless explicitly verified.
        assertFalse(result.entries[0].verified)
    }

    @Test
    fun malformedFileYieldsEmptyListWithLoadError() {
        val result = DebloatDb.parse("{ this is not json")
        assertTrue(result.entries.isEmpty())
        assertEquals(0, result.rejectedCount)
        assertTrue(result.loadError != null)
    }

    @Test
    fun blankFileYieldsEmptyListWithoutError() {
        val result = DebloatDb.parse("   ")
        assertTrue(result.entries.isEmpty())
        assertNull(result.loadError)
    }

    @Test
    fun missingEntriesArrayYieldsEmptyList() {
        val result = DebloatDb.parse("""{"metadata": {"schemaVersion": 1}}""")
        assertTrue(result.entries.isEmpty())
        assertNull(result.loadError)
    }

    @Test
    fun matchInstalledIntersectsDbWithInstalled() {
        val result = DebloatDb.parse(goodJson)
        val matched = DebloatDb.matchInstalled(
            result.entries,
            setOf("com.example.safe", "com.example.other")
        )
        assertEquals(1, matched.size)
        assertEquals("com.example.safe", matched[0].packageName)
        assertTrue(DebloatDb.matchInstalled(result.entries, emptySet()).isEmpty())
        assertTrue(DebloatDb.matchInstalled(emptyList(), setOf("com.example.safe")).isEmpty())
    }

    @Test
    fun gatingRecommendedAndAdvancedAreRemovableWhenVerified() {
        val recommended = DebloatEntry(
            packageName = "com.example.safe", label = "Safe",
            description = "Harmless.", safety = DebloatSafety.RECOMMENDED,
            source = "uad", verified = true
        )
        val advanced = recommended.copy(
            packageName = "com.example.adv", safety = DebloatSafety.ADVANCED
        )
        assertTrue(DebloatGating.canRemove(recommended))
        assertTrue(DebloatGating.canRemove(advanced))
        assertNull(DebloatGating.blockReason(recommended))
        assertFalse(DebloatGating.needsTypedConfirmation(recommended))
        assertFalse(DebloatGating.needsTypedConfirmation(advanced))
    }

    @Test
    fun gatingExpertIsRemovableButNeedsTypedConfirmation() {
        val expert = DebloatEntry(
            packageName = "com.example.risky", label = "Risky",
            description = "Careful.", safety = DebloatSafety.EXPERT,
            source = "uad", verified = true
        )
        assertTrue(DebloatGating.canRemove(expert))
        assertTrue(DebloatGating.needsTypedConfirmation(expert))
        assertNull(DebloatGating.blockReason(expert))
    }

    @Test
    fun gatingUnsafeIsNeverRemovable() {
        val unsafe = DebloatEntry(
            packageName = "com.example.danger", label = "Danger",
            description = "Breaks the phone.", safety = DebloatSafety.UNSAFE,
            source = "uad", verified = true
        )
        assertFalse(DebloatGating.canRemove(unsafe))
        assertEquals(
            "Unsafe — removing this app can break the phone",
            DebloatGating.blockReason(unsafe)
        )
    }

    @Test
    fun gatingUnverifiedIsNeverRemovable() {
        val seed = DebloatEntry(
            packageName = "com.example.seed", label = "Seed",
            description = "Provisional.", safety = DebloatSafety.RECOMMENDED,
            source = "seed", verified = false
        )
        assertFalse(DebloatGating.canRemove(seed))
        assertTrue(
            DebloatGating.blockReason(seed)?.startsWith("Unverified") == true
        )
    }

    @Test
    fun gatingNullEntryIsNotRated() {
        assertFalse(DebloatGating.canRemove(null))
        assertEquals(
            "Not rated — no trusted source rates this app",
            DebloatGating.blockReason(null)
        )
    }

    @Test
    fun gatingDenyListAlwaysWins() {
        // Even a verified Recommended rating cannot remove a
        // deny-listed package (this app, System UI, Settings, ...).
        for (pkg in setOf(
            "com.shabab.rubidium",
            "com.android.systemui",
            "com.android.settings",
            "android",
            "com.android.phone",
            "com.google.android.gms"
        )) {
            val entry = DebloatEntry(
                packageName = pkg, label = "Protected",
                description = "Rated, but deny-listed.",
                safety = DebloatSafety.RECOMMENDED,
                source = "uad", verified = true
            )
            assertFalse(DebloatGating.canRemove(entry)) // deny-listed $pkg must not be removable
            assertTrue(
                DebloatGating.blockReason(entry)?.startsWith("Protected") == true
            )
        }
    }

    @Test
    fun gatingDynamicProtectedPackagesBlockRemoval() {
        val entry = DebloatEntry(
            packageName = "com.example.launcher", label = "Launcher",
            description = "The current home app.",
            safety = DebloatSafety.RECOMMENDED,
            source = "uad", verified = true
        )
        assertTrue(DebloatGating.canRemove(entry))
        assertFalse(
            DebloatGating.canRemove(entry, setOf("com.example.launcher"))
        )
        assertEquals(
            "Protected — this is your home app, dialer, SMS app or keyboard",
            DebloatGating.blockReason(entry, setOf("com.example.launcher"))
        )
    }

    @Test
    fun shippedAssetParsesWithZeroRejected() {
        // The seed asset in the repo must load cleanly: 5 entries,
        // all unverified (nothing removable until a verified list
        // lands), 0 malformed rows. The asset is not on the
        // unit-test classpath, so read it from the repo — trying the
        // working directories the VM runner and a Gradle run use.
        // If none of them exists (e.g. a different checkout layout),
        // the test is skipped rather than failed: the loader itself
        // is covered by the JSON-string tests above.
        val candidates = listOf(
            "src/main/assets/debloat_db.json",
            "app/src/main/assets/debloat_db.json",
            "rubidium-manager/app/src/main/assets/debloat_db.json",
            "/home/hatch/workspace/rubidium-manager/app/src/main/assets/debloat_db.json"
        )
        val file = candidates.map { java.io.File(it) }.firstOrNull { it.exists() }
        org.junit.Assume.assumeTrue("debloat_db.json not reachable from this working directory", file != null)
        val result = DebloatDb.parse(file!!.readText())
        assertEquals(5, result.entries.size)
        assertEquals(0, result.rejectedCount)
        assertNull(result.loadError)
        assertTrue(result.entries.all { !it.verified })
        assertTrue(result.entries.all { DebloatGating.canRemove(it) == false })
    }
}
