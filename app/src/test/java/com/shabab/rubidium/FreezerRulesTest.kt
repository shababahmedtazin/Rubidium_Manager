package com.shabab.rubidium

import com.shabab.rubidium.data.power.CommandValidator
import com.shabab.rubidium.data.power.FreezerAppRow
import com.shabab.rubidium.data.power.FreezerFilter
import com.shabab.rubidium.data.power.FreezerRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Power UI slice — pure Freezer rules: `pm list -d` parse, frozen merge, protection, filter. */
class FreezerRulesTest {

    private fun row(
        pkg: String,
        name: String = "App",
        isSystem: Boolean = false,
        isFrozen: Boolean = false,
        isProtected: Boolean = false
    ) = FreezerAppRow(
        packageName = pkg,
        name = name,
        versionName = "1.0",
        isSystem = isSystem,
        isFrozen = isFrozen,
        isProtected = isProtected
    )

    // -- parsePmListDisabled ----------------------------------------------

    @Test
    fun parsePmListDisabled_normalOutput() {
        val stdout = "package:com.example.one\npackage:com.example.two\n"
        assertEquals(
            setOf("com.example.one", "com.example.two"),
            FreezerRules.parsePmListDisabled(stdout)
        )
    }

    @Test
    fun parsePmListDisabled_emptyOutput() {
        assertEquals(emptySet<String>(), FreezerRules.parsePmListDisabled(""))
        assertEquals(emptySet<String>(), FreezerRules.parsePmListDisabled("\n\n"))
    }

    @Test
    fun parsePmListDisabled_ignoresMalformedLines() {
        val stdout = """
            package:com.example.good
            not a package line
            package:
            package:bad name with spaces
            package:com.example.also_good
            package:9starts-with-digit
            some:other:line
        """.trimIndent()
        assertEquals(
            setOf("com.example.good", "com.example.also_good"),
            FreezerRules.parsePmListDisabled(stdout)
        )
    }

    @Test
    fun parsePmListDisabled_trimsWhitespaceAndCr() {
        val stdout = "  package:com.example.one  \r\npackage:com.example.two\r\n"
        assertEquals(
            setOf("com.example.one", "com.example.two"),
            FreezerRules.parsePmListDisabled(stdout)
        )
    }

    @Test
    fun parsePmListDisabled_deduplicates() {
        val stdout = "package:com.example.one\npackage:com.example.one\n"
        assertEquals(setOf("com.example.one"), FreezerRules.parsePmListDisabled(stdout))
    }

    // -- frozen-state merge -------------------------------------------------

    @Test
    fun isFrozen_disabledUserSettingAloneFreezes() {
        assertTrue(
            FreezerRules.isFrozen(FreezerRules.DISABLED_USER_STATE, inDisabledList = false)
        )
    }

    @Test
    fun isFrozen_disabledListAloneFreezes() {
        assertTrue(FreezerRules.isFrozen(0, inDisabledList = true))
    }

    @Test
    fun isFrozen_neitherSourceMeansNotFrozen() {
        assertFalse(FreezerRules.isFrozen(0, inDisabledList = false))
        assertFalse(FreezerRules.isFrozen(1, inDisabledList = false))
    }

    @Test
    fun isFrozen_plainDisabledSettingIsNotUserFrozen() {
        // COMPONENT_ENABLED_STATE_DISABLED (2) is not what
        // `pm disable-user` produces; the rule names DISABLED_USER
        // (3) only. A package disabled that way still shows up via
        // the `pm list -d` side of the merge.
        assertFalse(FreezerRules.isFrozen(2, inDisabledList = false))
        assertTrue(FreezerRules.isFrozen(2, inDisabledList = true))
    }

    @Test
    fun mergeFrozenState_eitherSourceFreezes() {
        val merged = FreezerRules.mergeFrozenState(
            enabledSettings = mapOf(
                "com.example.a" to FreezerRules.DISABLED_USER_STATE,
                "com.example.b" to 0,
                "com.example.c" to 1
            ),
            disabledPackages = setOf("com.example.b", "com.example.d")
        )
        assertEquals(
            mapOf(
                "com.example.a" to true,
                "com.example.b" to true,
                "com.example.c" to false,
                "com.example.d" to true
            ),
            merged
        )
    }

    @Test
    fun mergeFrozenState_emptyInputs() {
        assertEquals(
            emptyMap<String, Boolean>(),
            FreezerRules.mergeFrozenState(emptyMap(), emptySet())
        )
    }

    // -- protection ---------------------------------------------------------

    @Test
    fun isProtected_staticDenyList() {
        assertTrue(
            FreezerRules.isProtected(
                "com.android.systemui",
                CommandValidator.STATIC_DENY_LIST,
                emptySet()
            )
        )
        assertTrue(
            FreezerRules.isProtected(
                "com.shabab.rubidium",
                CommandValidator.STATIC_DENY_LIST,
                emptySet()
            )
        )
    }

    @Test
    fun isProtected_dynamicSet() {
        assertTrue(
            FreezerRules.isProtected(
                "com.example.launcher",
                CommandValidator.STATIC_DENY_LIST,
                setOf("com.example.launcher", "com.example.dialer")
            )
        )
        assertTrue(
            FreezerRules.isProtected(
                "com.example.keyboard",
                emptySet(),
                setOf("com.example.keyboard")
            )
        )
    }

    @Test
    fun isProtected_neitherSetMeansNotProtected() {
        assertFalse(
            FreezerRules.isProtected(
                "com.example.app",
                CommandValidator.STATIC_DENY_LIST,
                setOf("com.example.launcher")
            )
        )
        assertFalse(
            FreezerRules.isProtected("com.example.app", emptySet(), emptySet())
        )
    }

    // -- filter ---------------------------------------------------------------

    @Test
    fun applyFilter_queryMatchesNameCaseInsensitive() {
        val rows = listOf(row("com.example.one", "Telegram"), row("com.example.two", "Signal"))
        assertEquals(
            listOf(rows[0]),
            FreezerRules.applyFilter(rows, "tele", FreezerFilter.ALL)
        )
        assertEquals(
            listOf(rows[1]),
            FreezerRules.applyFilter(rows, "SIGNAL", FreezerFilter.ALL)
        )
    }

    @Test
    fun applyFilter_queryMatchesPackage() {
        val rows = listOf(row("org.telegram.messenger", "Telegram"), row("com.example.two", "Signal"))
        assertEquals(
            listOf(rows[0]),
            FreezerRules.applyFilter(rows, "telegram.messenger", FreezerFilter.ALL)
        )
    }

    @Test
    fun applyFilter_blankQueryReturnsAll() {
        val rows = listOf(row("com.example.one"), row("com.example.two"))
        assertEquals(rows, FreezerRules.applyFilter(rows, "   ", FreezerFilter.ALL))
    }

    @Test
    fun applyFilter_userSystemChips() {
        val rows = listOf(
            row("com.example.user", isSystem = false),
            row("com.example.sys", isSystem = true)
        )
        assertEquals(
            listOf(rows[0]),
            FreezerRules.applyFilter(rows, "", FreezerFilter.USER)
        )
        assertEquals(
            listOf(rows[1]),
            FreezerRules.applyFilter(rows, "", FreezerFilter.SYSTEM)
        )
    }

    @Test
    fun applyFilter_frozenChip() {
        val rows = listOf(
            row("com.example.a", isFrozen = true),
            row("com.example.b", isFrozen = false),
            row("com.example.c", isFrozen = true)
        )
        assertEquals(
            listOf(rows[0], rows[2]),
            FreezerRules.applyFilter(rows, "", FreezerFilter.FROZEN)
        )
    }

    @Test
    fun applyFilter_queryAndFilterCombine() {
        val rows = listOf(
            row("com.example.a", "Telegram", isFrozen = true),
            row("com.example.b", "Telegram X", isFrozen = false),
            row("com.example.c", "Signal", isFrozen = true)
        )
        assertEquals(
            listOf(rows[0]),
            FreezerRules.applyFilter(rows, "tele", FreezerFilter.FROZEN)
        )
    }

    @Test
    fun applyFilter_noMatchIsEmpty() {
        val rows = listOf(row("com.example.one", "Telegram"))
        assertEquals(
            emptyList<FreezerAppRow>(),
            FreezerRules.applyFilter(rows, "zzz", FreezerFilter.ALL)
        )
    }
}
