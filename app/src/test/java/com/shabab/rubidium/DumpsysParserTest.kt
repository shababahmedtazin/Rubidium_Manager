package com.shabab.rubidium

import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.CommandValidator
import com.shabab.rubidium.data.power.DUMPSYS_EXPORT_WARNING
import com.shabab.rubidium.data.power.DumpsysParser
import com.shabab.rubidium.data.power.DumpsysShortcuts
import com.shabab.rubidium.data.power.DumpsysTruncation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.4 — `dumpsys -l` parser, shortcuts, 5 MB truncation. */
class DumpsysParserTest {

    private val installed = setOf("com.example.app")
    private val packageExists: (String) -> Boolean = { it in installed }

    @Test
    fun parseRealisticServiceList() {
        val output = """
            Currently running services:
              DockObserver
              SurfaceFlinger
              accessibility
              account
              activity
              battery
              meminfo
              wifi
        """.trimIndent()
        val services = DumpsysParser.parseServiceList(output)
        assertEquals(
            listOf(
                "DockObserver", "SurfaceFlinger", "accessibility",
                "account", "activity", "battery", "meminfo", "wifi"
            ),
            services
        )
    }

    @Test
    fun parseSkipsJunkAndDedupes() {
        val output = """
            Some preamble that is not the header
              battery
            Currently running services:
              battery
              battery
              android.security.keystore
              not a service
              a/b
              ..
              meminfo
        """.trimIndent()
        assertEquals(
            listOf("battery", "android.security.keystore", "meminfo"),
            DumpsysParser.parseServiceList(output)
        )
    }

    @Test
    fun parseWithoutHeaderIsEmpty() {
        assertTrue(DumpsysParser.parseServiceList("").isEmpty())
        assertTrue(
            DumpsysParser.parseServiceList("Can't find service: battery").isEmpty()
        )
        assertTrue(DumpsysParser.parseServiceList("  battery\n  wifi").isEmpty())
    }

    @Test
    fun everyParsedNamePassesTheValidator() {
        // The list parser and the command validator must agree:
        // a name from `dumpsys -l` is always a valid Dumpsys arg.
        val output = """
            Currently running services:
              DockObserver
              android.security.keystore
              thermalservice
              wifi
        """.trimIndent()
        for (service in DumpsysParser.parseServiceList(output)) {
            assertTrue(
                CommandValidator.validate(AllowedCommand.Dumpsys(service)).isEmpty()
            )
        }
    }

    @Test
    fun shortcutsCoverThePromptList() {
        val byLabel = DumpsysShortcuts.ALL.associateBy { it.label }
        assertEquals(10, DumpsysShortcuts.ALL.size)
        assertEquals("battery", byLabel.getValue("Battery").service)
        assertEquals("batterystats", byLabel.getValue("Battery stats").service)
        assertTrue(byLabel.getValue("Battery stats").summaryOnly)
        assertEquals("meminfo", byLabel.getValue("Memory").service)
        assertEquals("activity", byLabel.getValue("Activity processes").service)
        assertEquals(
            listOf("processes"),
            byLabel.getValue("Activity processes").args
        )
        assertEquals("package", byLabel.getValue("Package").service)
        assertTrue(byLabel.getValue("Package").requiresPackage)
        assertEquals("window", byLabel.getValue("Window displays").service)
        assertEquals(listOf("displays"), byLabel.getValue("Window displays").args)
        assertEquals("wifi", byLabel.getValue("Wi-Fi").service)
        assertEquals("connectivity", byLabel.getValue("Connectivity").service)
        assertEquals("thermalservice", byLabel.getValue("Thermal").service)
        assertEquals("sensorservice", byLabel.getValue("Sensors").service)
    }

    @Test
    fun shortcutsBuildValidCommands() {
        for (shortcut in DumpsysShortcuts.ALL) {
            if (shortcut.requiresPackage) continue
            val command = shortcut.toCommand(packageExists = packageExists)
            assertTrue(command != null)
            assertEquals(
                listOf("dumpsys", shortcut.service) + shortcut.args,
                command!!.toArgv()
            )
        }
        // The package shortcut needs a picked app.
        val packageShortcut =
            DumpsysShortcuts.ALL.first { it.label == "Package" }
        assertNull(packageShortcut.toCommand(packageExists = packageExists))
        assertNull(packageShortcut.toCommand(packageName = "  ", packageExists = packageExists))
        assertNull(
            packageShortcut.toCommand(
                packageName = "com.example.ghost",
                packageExists = packageExists
            )
        )
        assertEquals(
            listOf("dumpsys", "package", "com.example.app"),
            packageShortcut.toCommand(
                packageName = "com.example.app",
                packageExists = packageExists
            )!!.toArgv()
        )
    }

    @Test
    fun truncateLeavesSmallOutputAlone() {
        val output = "line one\nline two"
        val result = DumpsysTruncation.truncate(output)
        assertFalse(result.truncated)
        assertEquals(output, result.text)
        assertEquals(output.toByteArray(Charsets.UTF_8).size, result.originalBytes)
    }

    @Test
    fun truncateCapsAtBudgetWithNotice() {
        // 200-byte budget, lines of ~50 bytes: keeps whole lines
        // only, then the notice — never more than the budget.
        val output = (1..20).joinToString("\n") { "line $it " + "x".repeat(40) }
        val result = DumpsysTruncation.truncate(output, maxBytes = 200)
        assertTrue(result.truncated)
        assertTrue(result.text.contains("Output truncated"))
        assertTrue(result.text.contains("200 bytes"))
        assertTrue(result.text.toByteArray(Charsets.UTF_8).size <= 200)
        // Every kept line is whole; the notice is the tail.
        assertTrue(result.text.startsWith("line 1 "))
        assertTrue(result.originalBytes > 200)
    }

    @Test
    fun truncateCutsSingleHugeLine() {
        val output = "x".repeat(1000)
        val result = DumpsysTruncation.truncate(output, maxBytes = 200)
        assertTrue(result.truncated)
        assertTrue(result.text.contains("Output truncated"))
        assertTrue(result.text.toByteArray(Charsets.UTF_8).size <= 200)
    }

    @Test
    fun truncateCountsUtf8BytesNotChars() {
        // 100 two-byte chars = 200 bytes, over a 150-byte budget.
        val output = "é".repeat(100)
        val result = DumpsysTruncation.truncate(output, maxBytes = 150)
        assertTrue(result.truncated)
        assertTrue(result.text.toByteArray(Charsets.UTF_8).size <= 150)
    }

    @Test
    fun truncateEmptyAndExactFit() {
        assertFalse(DumpsysTruncation.truncate("").truncated)
        val exact = "x".repeat(200)
        val result = DumpsysTruncation.truncate(exact, maxBytes = 200)
        assertFalse(result.truncated)
        assertEquals(exact, result.text)
    }

    @Test
    fun defaultCapIsFiveMegabytes() {
        assertEquals(5 * 1024 * 1024, DumpsysTruncation.MAX_BYTES)
    }

    @Test
    fun exportWarningCarriesPromptPhrase() {
        assertTrue(
            DUMPSYS_EXPORT_WARNING.contains(
                "dumpsys can include account names and device identifiers"
            )
        )
    }
}
