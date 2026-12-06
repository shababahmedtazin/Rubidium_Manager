package com.shabab.rubidium

import com.shabab.rubidium.data.real.imei.CompositeTacProvider
import com.shabab.rubidium.data.real.imei.ModelMatcher
import com.shabab.rubidium.data.real.imei.ModelMatchStatus
import com.shabab.rubidium.data.real.imei.PhoneIdentity
import com.shabab.rubidium.data.real.imei.SupplementTacParser
import com.shabab.rubidium.data.real.imei.TacLookupProvider
import com.shabab.rubidium.data.real.imei.TacResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Finishing pass — verified TAC supplement (parser, composite, matcher). */
class SupplementTacTest {

    private val sampleJson = """
        {
          "version": 1,
          "entries": [
            {"tac": "35025530", "brand": "Nothing", "model": "Phone (4a)", "marketing_name": "Nothing Phone (4a)", "source": "grameenphone.com; mymobile.com.au"},
            {"tac": "35174083", "brand": "Nothing", "model": "CMF Phone 1", "marketing_name": "CMF Phone 1", "source": "grameenphone.com"},
            {"tac": "86271507", "brand": "realme", "model": "12", "source": "grameenphone.com"},
            {"tac": "123", "brand": "Nothing", "model": "Phone (4a)", "source": "grameenphone.com"},
            {"tac": "35025530", "brand": "Nothing", "model": "Phone (4a)", "source": "grameenphone.com"},
            {"tac": "86000001", "brand": "", "model": "V30", "source": "grameenphone.com"}
          ]
        }
    """.trimIndent()

    @Test
    fun `parser reads verified rows and defaults marketing name`() {
        val parsed = SupplementTacParser.parse(sampleJson)
        assertEquals(3, parsed.rows.size)
        assertEquals("Nothing Phone (4a)", parsed.rows["35025530"]?.marketingName)
        assertEquals("CMF Phone 1", parsed.rows["35174083"]?.marketingName)
        // No marketing_name in the row: defaults to "brand model".
        assertEquals("realme 12", parsed.rows["86271507"]?.marketingName)
        assertEquals("realme", parsed.rows["86271507"]?.brand)
    }

    @Test
    fun `parser skips malformed and duplicate rows and counts them`() {
        val parsed = SupplementTacParser.parse(sampleJson)
        // Short TAC, duplicate TAC, blank brand.
        assertEquals(3, parsed.skipped)
        assertNull(parsed.rows["123"])
        assertNull(parsed.rows["86000001"])
    }

    @Test
    fun `parser returns empty on malformed json or missing entries`() {
        assertTrue(SupplementTacParser.parse("not json").rows.isEmpty())
        assertTrue(SupplementTacParser.parse("{\"version\": 1}").rows.isEmpty())
    }

    private fun fakeProvider(rows: Map<String, TacResult>): TacLookupProvider =
        object : TacLookupProvider {
            override suspend fun lookup(tac: String): TacResult? = rows[tac]
        }

    @Test
    fun `composite tries supplement first then osmocom`() = runBlocking {
        val supplement = fakeProvider(mapOf("35025530" to TacResult("Nothing", "Phone (4a)", "Nothing Phone (4a)")))
        val osmocom = fakeProvider(mapOf("35309505" to TacResult("Samsung", "Galaxy S24", "Samsung Galaxy S24")))
        val composite = CompositeTacProvider(supplement, osmocom)
        assertEquals("Phone (4a)", composite.lookup("35025530")?.model)
        assertEquals("Galaxy S24", composite.lookup("35309505")?.model)
        assertNull(composite.lookup("00000000"))
    }

    @Test
    fun `composite supplement wins on overlap`() = runBlocking {
        val supplement = fakeProvider(mapOf("11111111" to TacResult("Nothing", "Phone (4a)", "Nothing Phone (4a)")))
        val osmocom = fakeProvider(mapOf("11111111" to TacResult("Something", "Other", "Something Other")))
        val composite = CompositeTacProvider(supplement, osmocom)
        assertEquals("Phone (4a)", composite.lookup("11111111")?.model)
    }

    @Test
    fun `supplement row matches the Nothing Phone 4a`() {
        val parsed = SupplementTacParser.parse(sampleJson)
        val row = parsed.rows["35025530"]!!
        val status = ModelMatcher.compare(row, PhoneIdentity("Nothing", "A069", "Nothing Phone (4a)"))
        assertEquals(ModelMatchStatus.MATCH, status)
    }

    @Test
    fun `supplement CMF row matches a CMF phone reporting Nothing as manufacturer`() {
        val parsed = SupplementTacParser.parse(sampleJson)
        val row = parsed.rows["35174083"]!!
        val status = ModelMatcher.compare(row, PhoneIdentity("Nothing", "A059", "CMF Phone 1"))
        assertEquals(ModelMatchStatus.MATCH, status)
    }

    @Test
    fun `supplement row against a different Nothing model is different`() {
        val parsed = SupplementTacParser.parse(sampleJson)
        val row = parsed.rows["35025530"]!!
        val status = ModelMatcher.compare(row, PhoneIdentity("Nothing", "A142", "Nothing Phone (2a)"))
        assertEquals(ModelMatchStatus.DIFFERENT, status)
    }
}
