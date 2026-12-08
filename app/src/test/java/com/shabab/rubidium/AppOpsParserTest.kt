package com.shabab.rubidium

import com.shabab.rubidium.data.power.AppOpsMode
import com.shabab.rubidium.data.power.AppOpsParser
import com.shabab.rubidium.data.power.AppOpsRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.3 — AppOps shell output parsers (formats from AOSP AppOpsService). */
class AppOpsParserTest {

    @Test
    fun parseGetRealisticOutput() {
        val output = """
            Uid mode: CAMERA: allow; time=+1h2m3s ago; duration=+5s ago
            RECORD_AUDIO: ignore; time=+2d3h ago; rejectTime=+1h ago
            COARSE_LOCATION: foreground (running)
            FINE_LOCATION: deny; duration=+0ms ago
        """.trimIndent()
        val rows = AppOpsParser.parseAppOpsGet(output)
        assertEquals(4, rows.size)
        // Only the first line carries the "Uid mode: " prefix.
        assertEquals(AppOpsRow("CAMERA", AppOpsMode.ALLOW, true), rows[0])
        assertEquals(AppOpsRow("RECORD_AUDIO", AppOpsMode.IGNORE, false), rows[1])
        assertEquals(AppOpsRow("COARSE_LOCATION", AppOpsMode.FOREGROUND, false), rows[2])
        // "deny" is the printed name of MODE_ERRORED.
        assertEquals(AppOpsRow("FINE_LOCATION", AppOpsMode.DENY, false), rows[3])
    }

    @Test
    fun parseGetDefaultModeReported() {
        // An op never touched reports "default" — a real mode, not an error.
        val rows = AppOpsParser.parseAppOpsGet("WRITE_SETTINGS: default")
        assertEquals(listOf(AppOpsRow("WRITE_SETTINGS", AppOpsMode.DEFAULT, false)), rows)
    }

    @Test
    fun parseGetNoOperations() {
        assertTrue(AppOpsParser.parseAppOpsGet("No operations.\n").isEmpty())
        assertTrue(AppOpsParser.parseAppOpsGet("").isEmpty())
        // A single-op query with no recorded ops also prints the default.
        val out = "No operations.\nDefault mode: allow\n"
        assertTrue(AppOpsParser.parseAppOpsGet(out).isEmpty())
    }

    @Test
    fun parseGetSkipsUnknownLines() {
        val output = """
            Some OEM header line
            CAMERA: allow
            garbage: not-a-mode
            camera: allow
            READ_CLIPBOARD: errored
            GET_USAGE_STATS: allow; time=+3s ago; extra=1
        """.trimIndent()
        // Lowercase op, unknown mode, "errored" (never printed by
        // modeToName — it prints "deny") are all skipped, not crashed on.
        val rows = AppOpsParser.parseAppOpsGet(output)
        assertEquals(
            listOf(
                AppOpsRow("CAMERA", AppOpsMode.ALLOW, false),
                AppOpsRow("GET_USAGE_STATS", AppOpsMode.ALLOW, false)
            ),
            rows
        )
    }

    @Test
    fun parseGetKeepsDuplicateOpsAcrossScopes() {
        // Same op as uid-mode and package-mode: both rows are real,
        // the uid one overrides. Dropping either would hide that.
        val output = """
            Uid mode: CAMERA: ignore
            CAMERA: allow
        """.trimIndent()
        val rows = AppOpsParser.parseAppOpsGet(output)
        assertEquals(2, rows.size)
        assertEquals(AppOpsRow("CAMERA", AppOpsMode.IGNORE, true), rows[0])
        assertEquals(AppOpsRow("CAMERA", AppOpsMode.ALLOW, false), rows[1])
    }

    @Test
    fun parseGetUidScopeLimitationPinned() {
        // AOSP prints "Uid mode: " once per uid block: a 2-op uid
        // block marks only its first row uid-scope. The values are
        // right; the scope tag of the 2nd row is the known limit
        // (see AppOpsRow docs) — pinned so a future "fix" cannot
        // silently change it without noticing.
        val output = """
            Uid mode: CAMERA: ignore
            RECORD_AUDIO: ignore
        """.trimIndent()
        val rows = AppOpsParser.parseAppOpsGet(output)
        assertEquals(AppOpsRow("CAMERA", AppOpsMode.IGNORE, true), rows[0])
        assertEquals(AppOpsRow("RECORD_AUDIO", AppOpsMode.IGNORE, false), rows[1])
    }

    @Test
    fun parseQueryOpListsPackages() {
        val output = """
            com.example.app
            com.example.other
            com.example.app
        """.trimIndent()
        assertEquals(
            listOf("com.example.app", "com.example.other"),
            AppOpsParser.parseAppOpsQueryOp(output)
        )
    }

    @Test
    fun parseQueryOpSkipsGarbage() {
        val output = """
            No operations.
            com.example.app

            not a package
            1com.bad
            com.example.other
        """.trimIndent()
        assertEquals(
            listOf("com.example.app", "com.example.other"),
            AppOpsParser.parseAppOpsQueryOp(output)
        )
    }

    @Test
    fun modeNamesAreAospModeNames() {
        assertEquals(AppOpsMode.ALLOW, AppOpsMode.fromName("allow"))
        assertEquals(AppOpsMode.IGNORE, AppOpsMode.fromName("ignore"))
        assertEquals(AppOpsMode.DENY, AppOpsMode.fromName("deny"))
        assertEquals(AppOpsMode.DEFAULT, AppOpsMode.fromName("default"))
        assertEquals(AppOpsMode.FOREGROUND, AppOpsMode.fromName("foreground"))
        // "errored" is the constant name, never the printed name.
        assertEquals(null, AppOpsMode.fromName("errored"))
        assertEquals(null, AppOpsMode.fromName("ALLOW"))
        assertEquals(null, AppOpsMode.fromName(""))
    }
}
