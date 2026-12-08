package com.shabab.rubidium

import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.model.HardwareTestDef
import com.shabab.rubidium.data.model.HardwareTestItemUiState
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.LabGroup
import com.shabab.rubidium.data.model.LabModuleIcon
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.LabSpecGroupData
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.real.report.HtmlWriter
import com.shabab.rubidium.data.real.report.JsonWriter
import com.shabab.rubidium.data.real.report.PdfLayout
import com.shabab.rubidium.data.real.report.PdfLine
import com.shabab.rubidium.data.real.report.PdfLineKind
import com.shabab.rubidium.data.real.report.REPORT_SCHEMA_VERSION
import com.shabab.rubidium.data.real.report.RealReportRepository
import com.shabab.rubidium.data.real.report.ReportHeader
import com.shabab.rubidium.data.real.report.ReportModel
import com.shabab.rubidium.data.real.report.ReportModelBuilder
import com.shabab.rubidium.data.real.report.ReportRow
import com.shabab.rubidium.data.real.report.ReportSection
import com.shabab.rubidium.data.real.report.TextWriter
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * W10.1 — Report builder: model filtering, the three text writers
 * (golden-fixture behaviour), HTML escaping, JSON schema, PDF
 * pagination math, and the share-cache helpers.
 *
 * The PDF *rendering* (PdfDocument / StaticLayout) cannot run on the
 * JVM — only the pure planner is tested here; the rendered PDF is a
 * PC/on-device check (docs/blockers.md, W10.1).
 */
class ReportBuilderTest {

    private val header = ReportHeader(
        appVersion = "1.0-test",
        generatedAt = "2026-12-06T05:00:00+06:00",
        deviceMarketingName = "Nothing Phone (4a)",
        model = "A069",
        androidRelease = "16",
        apiLevel = 36,
        securityPatch = "2026-10-05"
    )

    private fun specModule(
        id: String,
        name: String,
        rows: List<LabSpecEntry>,
        advanced: List<LabSpecEntry> = emptyList()
    ) = LabModuleSpec(
        id = id,
        name = name,
        group = LabGroup.CORE,
        shape = RubidiumShape.GEM,
        icon = LabModuleIcon.SOC,
        heroValue = "Test",
        heroSubtitle = "Test module",
        shortSummary = "Summary for $name",
        specGroups = listOf(LabSpecGroupData("g1", "General", rows = rows)),
        advancedSpecs = advanced
    )

    private fun fixtureSpecs() = listOf(
        specModule(
            "soc", "SoC & CPU",
            listOf(
                LabSpecEntry("chip", "Chipset", "Test SoC"),
                LabSpecEntry("imei", "IMEI", "490154203237518", isSensitive = true),
                LabSpecEntry("serial", "Serial", "R5CX1234ABCD", isSensitive = true),
                LabSpecEntry("ssid", "Wi-Fi SSID", "HomeNet", isSensitive = true),
                LabSpecEntry("mac", "MAC address", "AA:BB:CC:DD:EE:FF", isSensitive = true),
                LabSpecEntry("missing", "Missing sensor", "—", isUnsupportedRow = true),
                LabSpecEntry("script", "Script value", "<script>alert(1)</script>"),
                LabSpecEntry("limited", "Limited row", "42", isLimitedAffected = true)
            )
        ),
        specModule(
            "wifi", "Wi-Fi",
            listOf(LabSpecEntry("ip", "IP address", "192.168.1.5", isSensitive = true))
        )
    )

    private fun fixtureModel(includeSensitive: Boolean): ReportModel =
        ReportModelBuilder.fromModules(fixtureSpecs(), header, includeSensitive)

    // ---- Model builder: sensitive filtering --------------------------

    @Test
    fun `sensitive rows omitted entirely when switch is off`() {
        val model = fixtureModel(false)
        val text = TextWriter.write(model)
        assertFalse(text.contains("490154203237518"))
        assertFalse(text.contains("R5CX1234ABCD"))
        assertFalse(text.contains("HomeNet"))
        assertFalse(text.contains("AA:BB:CC:DD:EE:FF"))
        assertFalse(text.contains("192.168.1.5"))
        // Not masked either: the old "•••• [Excluded]" placeholder is gone.
        assertFalse(text.contains("••••"))
        assertFalse(text.contains("[Excluded]"))
        assertEquals(5, model.sensitiveExcludedCount)
        assertTrue(text.contains("Sensitive data excluded (5 row(s) omitted)"))
    }

    @Test
    fun `sensitive rows present when switch is on`() {
        val model = fixtureModel(true)
        val text = TextWriter.write(model)
        assertTrue(text.contains("490154203237518"))
        assertTrue(text.contains("192.168.1.5"))
        assertEquals(0, model.sensitiveExcludedCount)
        assertTrue(text.contains("Sensitive data included"))
    }

    @Test
    fun `unsupported rows read Not on this device`() {
        val model = fixtureModel(false)
        val text = TextWriter.write(model)
        assertTrue(text.contains("Missing sensor"))
        assertTrue(text.contains("Not on this device"))
        assertFalse(text.contains("Missing sensor: —"))
    }

    @Test
    fun `limited rows carry the Limited marker`() {
        val model = fixtureModel(false)
        assertTrue(TextWriter.write(model).contains("42 (Limited)"))
    }

    @Test
    fun `all-sensitive module gets an empty note, not an empty section`() {
        val model = fixtureModel(false)
        val wifi = model.sections.first { it.moduleId == "wifi" }
        assertTrue(wifi.rows.isEmpty())
        assertEquals(
            "All rows in this module are sensitive and were excluded.",
            wifi.emptyNote
        )
        assertTrue(TextWriter.write(model).contains("All rows in this module are sensitive"))
    }

    @Test
    fun `not-collected section carries the 5s note`() {
        val section = ReportModelBuilder.notCollectedSection("gnss", "gnss", "Hardware Lab")
        assertTrue(section.rows.isEmpty())
        assertTrue(section.emptyNote!!.contains("5 s"))
        val model = ReportModel(header, listOf(section), false, 0)
        assertTrue(TextWriter.write(model).contains("Not collected"))
    }

    @Test
    fun `header from identity snapshot uses real fields`() {
        val snapshot = DeviceIdentitySnapshot(
            modelHeadline = "Nothing Phone (4a)",
            socSummary = "",
            osSummary = "",
            socSpecs = emptyList(),
            memorySpecs = emptyList(),
            batterySpecs = emptyList(),
            systemSpecs = emptyList(),
            protectedIdentifiers = emptyList(),
            marketingName = "Nothing Phone (4a)",
            modelCode = "A069",
            androidRelease = "16",
            androidSdkInt = 36,
            securityPatch = "2026-10-05"
        )
        val built = ReportHeader.fromIdentity(snapshot, "1.0-test", "2026-12-06T05:00:00+06:00")
        assertEquals("Nothing Phone (4a)", built.deviceMarketingName)
        assertEquals("A069", built.model)
        assertEquals(36, built.apiLevel)
        assertEquals("2026-10-05", built.securityPatch)
        assertEquals("2026-12-06T05:00:00+06:00", built.generatedAt)
    }

    // ---- Text writer --------------------------------------------------

    @Test
    fun `text writer aligns labels and divides sections`() {
        val model = fixtureModel(false)
        val text = TextWriter.write(model)
        // Every "label: value" colon in the SoC section sits at the
        // same column (labels padded to the longest label, "Missing sensor").
        val socLines = text.substringAfter("## SoC & CPU").substringBefore("## Wi-Fi")
            .lines().filter { it.contains(": ") && !it.startsWith("Summary") }
        val colonCols = socLines.map { it.indexOf(": ") }.toSet()
        assertEquals(1, colonCols.size)
        assertTrue(text.contains("=".repeat(40)))
        assertTrue(text.contains("-".repeat(40)))
        assertTrue(text.contains("## SoC & CPU (Core)"))
        assertTrue(text.contains("Summary: Summary for SoC & CPU"))
    }

    @Test
    fun `text writer header carries device and generation time`() {
        val text = TextWriter.write(fixtureModel(false))
        assertTrue(text.contains("Nothing Phone (4a) (A069)"))
        assertTrue(text.contains("Android 16 (API 36)"))
        assertTrue(text.contains("2026-12-06T05:00:00+06:00"))
    }

    // ---- JSON writer ---------------------------------------------------

    @Test
    fun `json writer validates and has stable keys`() {
        val json = JsonWriter.write(fixtureModel(false))
        val parsed = JSONObject(json)
        assertEquals(REPORT_SCHEMA_VERSION, parsed.getInt("schemaVersion"))
        assertEquals("Rubidium", parsed.getString("generator"))
        assertEquals("2026-12-06T05:00:00+06:00", parsed.getString("generatedAt"))
        assertEquals(false, parsed.getBoolean("includeSensitive"))
        assertEquals(5, parsed.getInt("sensitiveExcludedCount"))
        val device = parsed.getJSONObject("device")
        assertEquals("Nothing Phone (4a)", device.getString("marketingName"))
        assertEquals(36, device.getInt("apiLevel"))
        val modules = parsed.getJSONArray("modules")
        assertEquals(2, modules.length())
        val soc = modules.getJSONObject(0)
        assertEquals("soc", soc.getString("id"))
        assertEquals("SoC & CPU", soc.getString("name"))
        val rows = soc.getJSONArray("rows")
        // 8 rows minus 4 sensitive = 4 rows (chipset, missing, script, limited).
        assertEquals(4, rows.length())
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            assertTrue(row.has("label"))
            assertTrue(row.has("value"))
            assertTrue(row.has("sensitive"))
            assertTrue(row.has("availability"))
        }
        assertTrue(parsed.getString("footer").contains("Sensitive data excluded"))
    }

    @Test
    fun `json writer includes sensitive rows when switch is on`() {
        val parsed = JSONObject(JsonWriter.write(fixtureModel(true)))
        val soc = parsed.getJSONArray("modules").getJSONObject(0)
        assertEquals(8, soc.getJSONArray("rows").length())
        val imei = (0 until 8).map { soc.getJSONArray("rows").getJSONObject(it) }
            .first { it.getString("label") == "IMEI" }
        assertEquals("490154203237518", imei.getString("value"))
        assertTrue(imei.getBoolean("sensitive"))
    }

    // ---- HTML writer ---------------------------------------------------

    @Test
    fun `html writer escapes script values and makes no external requests`() {
        val html = HtmlWriter.write(fixtureModel(false))
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assertFalse(html.contains("<link"))
        assertFalse(html.contains("src="))
        assertFalse(html.contains("http://"))
        assertFalse(html.contains("https://"))
        assertTrue(html.contains("prefers-color-scheme: dark"))
        assertTrue(html.contains("Sensitive data excluded"))
        assertFalse(html.contains("490154203237518"))
    }

    @Test
    fun `html writer escapes quotes and ampersands`() {
        assertEquals("&quot;a&quot; &amp; &#39;b&#39;", HtmlWriter.esc("\"a\" & 'b'"))
        val model = ReportModel(
            header, listOf(
                ReportSection(
                    "m", "M & M", "Core", "",
                    listOf(ReportRow("A\"B", "x&y"))
                )
            ), false, 0
        )
        val html = HtmlWriter.write(model)
        assertTrue(html.contains("M &amp; M"))
        assertTrue(html.contains("A&quot;B"))
        assertTrue(html.contains("x&amp;y"))
    }

    // ---- Tests-module enrichment ---------------------------------------

    @Test
    fun `tests module is enriched from the real suite state`() {
        val def = HardwareTestDef(
            id = "speaker", title = "Speaker", shortDescription = "",
            whatItChecks = "", requirements = emptyList(),
            group = TestGroup.SOUND_AND_FEEL, shape = RubidiumShape.GEM
        )
        val suite = HardwareTestSuiteState(
            items = listOf(
                HardwareTestItemUiState(
                    def = def,
                    latestResult = TestResult(
                        testId = "speaker", status = TestStatus.PASS,
                        timestamp = 1L,
                        measuredValues = mapOf("peak" to "-20 dBFS")
                    )
                )
            )
        )
        val module = specModule("tests", "Hardware tests", emptyList())
        val enriched = ReportModelBuilder.enrichTestsModule(module, suite)
        assertEquals("1 / 1", enriched.heroValue)
        assertTrue(enriched.shortSummary.contains("1 passed"))
        val row = enriched.specGroups.flatMap { it.rows }.first()
        assertEquals("Speaker", row.label)
        assertTrue(row.value.contains("Pass"))
        assertTrue(row.value.contains("-20 dBFS"))
    }

    // ---- PDF layout (pure planner) -------------------------------------

    @Test
    fun `pdf plan fits a small report on one page`() {
        val pages = PdfLayout.plan(fixtureModel(false))
        assertEquals(1, pages.size)
        val lines = pages.first()
        assertTrue(lines.any { it.kind == PdfLineKind.TITLE })
        assertTrue(lines.any { it.kind == PdfLineKind.SECTION })
        assertTrue(lines.any { it.kind == PdfLineKind.ROW })
        assertEquals(
            "Rubidium · page 1/1",
            PdfLayout.footerText(0, pages.size)
        )
    }

    @Test
    fun `pdf plan paginates a large report and respects usable height`() {
        val manyRows = (1..200).map { i ->
            ReportRow("Row $i", "Value $i")
        }
        val model = ReportModel(
            header,
            listOf(ReportSection("big", "Big module", "Core", "", manyRows)),
            false, 0
        )
        val pages = PdfLayout.plan(model)
        assertTrue(pages.size > 1)
        // Every page's estimated height fits the usable height.
        pages.forEach { page ->
            val total = page.sumOf { (it.lineHeightPt + it.spaceAfterPt).toDouble() }
            assertTrue(total <= PdfLayout.USABLE_HEIGHT_PT + 0.01)
        }
        // No row is lost across the split.
        assertEquals(200, pages.sumOf { p -> p.count { it.kind == PdfLineKind.ROW } })
        assertEquals(
            "Rubidium · page ${pages.size}/${pages.size}",
            PdfLayout.footerText(pages.size - 1, pages.size)
        )
    }

    @Test
    fun `pdf plan wraps a long value onto several visual lines`() {
        val longValue = "word ".repeat(60).trim()
        val model = ReportModel(
            header,
            listOf(
                ReportSection(
                    "m", "M", "Core", "",
                    listOf(ReportRow("Label", longValue))
                )
            ),
            false, 0
        )
        val rows = PdfLayout.plan(model).first().filter { it.kind == PdfLineKind.ROW }
        assertTrue(rows.size > 1)
        // Only the first visual line carries the label.
        assertEquals("Label", rows.first().labelText)
        assertTrue(rows.drop(1).all { it.labelText.isNullOrEmpty() })
        assertEquals(longValue, rows.joinToString(" ") { it.text }.trim().replace("  ", " "))
    }

    @Test
    fun `pdf label column is capped so values keep room`() {
        val veryLongLabel = "L".repeat(80)
        val width = PdfLayout.labelWidthPt(listOf(ReportRow(veryLongLabel, "v")))
        assertTrue(width <= PdfLayout.MAX_LABEL_WIDTH_PT)
        val shortWidth = PdfLayout.labelWidthPt(listOf(ReportRow("AB", "v")))
        assertTrue(shortWidth < width)
    }

    @Test
    fun `pdf paginate never drops lines and never exceeds usable height`() {
        val lines = (1..120).map {
            PdfLine(PdfLineKind.META, "line $it", 36f, 523f, 11f, 13.5f)
        }
        val heights = lines.map { it.lineHeightPt }
        val pages = PdfLayout.paginate(lines, heights)
        assertEquals(120, pages.sumOf { it.size })
        // 120 × 13.5 = 1620 pt over 746 pt/page → 3 pages.
        assertEquals(3, pages.size)
        pages.forEach { page ->
            val total = page.sumOf { it.lineHeightPt.toDouble() }
            assertTrue(total <= PdfLayout.USABLE_HEIGHT_PT + 0.01)
        }
    }

    @Test
    fun `pdf plan of an empty model still yields one page`() {
        val pages = PdfLayout.plan(ReportModel(header, emptyList(), false, 0))
        assertEquals(1, pages.size)
        assertTrue(pages.first().any { it.text.contains("No modules selected") })
    }

    // ---- Share-cache helpers -------------------------------------------

    @Test
    fun `prune deletes only files older than 24h`() {
        val dir = File.createTempFile("rb-reports", "").let {
            it.delete()
            it.mkdir()
            it
        }
        try {
            val old = File(dir, "old.pdf").apply {
                writeText("old")
                setLastModified(System.currentTimeMillis() - 25 * 60 * 60 * 1000L)
            }
            val fresh = File(dir, "fresh.pdf").apply { writeText("fresh") }
            val deleted = RealReportRepository.pruneStaleReports(dir, System.currentTimeMillis())
            assertEquals(1, deleted)
            assertFalse(old.exists())
            assertTrue(fresh.exists())
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }

    @Test
    fun `file names are stamped and sanitized`() {
        val name = RealReportRepository.fileNameFor(
            com.shabab.rubidium.data.model.LabReportFormat.PDF, 1_766_000_000_000L
        )
        assertTrue(name.startsWith("rubidium-report-"))
        assertTrue(name.endsWith(".pdf"))
        assertEquals("a_b_c.txt", RealReportRepository.sanitizeFileName("a/b:c.txt"))
    }
}
