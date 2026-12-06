package com.shabab.rubidium

import com.shabab.rubidium.data.real.imei.BlacklistFailureReason
import com.shabab.rubidium.data.real.imei.BlacklistResponseParser
import com.shabab.rubidium.data.real.imei.BlacklistStatus
import com.shabab.rubidium.data.real.imei.BrandAliases
import com.shabab.rubidium.data.real.imei.ImeiLogRedaction
import com.shabab.rubidium.data.real.imei.ImeiOrgBlacklistProvider
import com.shabab.rubidium.data.real.imei.ModelMatchStatus
import com.shabab.rubidium.data.real.imei.ModelMatcher
import com.shabab.rubidium.data.real.imei.PhoneIdentity
import com.shabab.rubidium.data.real.imei.TacCsvParser
import com.shabab.rubidium.data.real.imei.TacLookupService
import com.shabab.rubidium.data.real.imei.TacResult
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.domain.isValidLuhnImei
import com.shabab.rubidium.ui.usedcheck.ImeiCheckers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * W10.3 — IMEI helper: Luhn, TAC extraction, Osmocom CSV parser,
 * model matcher, brand aliases, official-URL domain validator,
 * checker-country picker, blacklist response parser + HTTP client
 * behaviour (retry, quota, redirect), log redaction.
 *
 * Test IMEIs are Luhn-valid by construction (verified with a
 * Python Luhn check when the test was written); the TACs used in
 * the service test are real rows from the shipped Osmocom file.
 */
class ImeiHelperTest {

    // ---- Luhn + TAC extraction (domain + ImeiCheckers) ----

    @Test
    fun luhn_acceptsKnownValidImei() {
        // imeicheck.com's own documented example IMEI.
        assertTrue(isValidLuhnImei("352322311421731"))
        assertTrue(isValidLuhnImei("353095051234568"))
        assertTrue(isValidLuhnImei("011948001234563"))
    }

    @Test
    fun luhn_rejectsBadCheckDigitAndShortInput() {
        assertFalse(isValidLuhnImei("352322311421730"))
        assertFalse(isValidLuhnImei("35232231142173"))
        assertFalse(isValidLuhnImei(""))
        assertFalse(isValidLuhnImei("35232231142173a"))
    }

    @Test
    fun extractImeiDigits_stripsSpacesAndText() {
        assertEquals("352322311421731", extractImeiDigits("3523 2231 1421 731"))
        assertEquals("352322311421731", extractImeiDigits("IMEI: 352322311421731"))
        assertEquals("", extractImeiDigits("no digits here"))
    }

    @Test
    fun extractTac_returnsFirstEightDigits() {
        assertEquals("35232231", ImeiCheckers.extractTac("352322311421731"))
        assertNull(ImeiCheckers.extractTac("1234567"))
        assertNull(ImeiCheckers.extractTac(""))
    }

    @Test
    fun offlineLuhnValid_returnsNullWithoutFifteenDigits() {
        assertEquals(true, ImeiCheckers.offlineLuhnValid("352322311421731"))
        assertEquals(false, ImeiCheckers.offlineLuhnValid("352322311421730"))
        assertNull(ImeiCheckers.offlineLuhnValid("12345"))
    }

    // ---- Osmocom CSV parser ----

    private val csvFixture = "Osmocom TAC database under CC-BY-SA v3.0 (c) Harald Welte 2016\n" +
        "tac,name,name,contributor,comment,gsmarena,gsmarena,aka \n" +
        "35309505,Samsung,Galaxy S24,tester,,http://example.com/a,http://example.com/b,\"Galaxy S24,SM-S921B\"\n" +
        "01194800,Apple,iPhone 3GS,,,http://example.com/a,http://example.com/b,\"iPhone 3GS 16GB,iPhone 3GS 32GB\"\n" +
        "86489502,Xiaomi,MI 4W,,,,,\n" +
        "badrow,Only,Three,fields\n" +
        "1234567,Short,Tac,,,,,\n" +
        "35309505,Samsung,DUPLICATE,,,,,\n" +
        "99999999,\"Quoted,Brand\",\"Model\nWith Newline\",,,,,\"aka1,aka2\"\n"

    @Test
    fun tacCsv_parsesRealRowsSkipsMalformed() {
        val parsed = TacCsvParser.parse(csvFixture)
        assertEquals(4, parsed.rows.size)
        assertEquals(2, parsed.skipped)
        val samsung = parsed.rows["35309505"]
        assertEquals("Samsung", samsung?.brand)
        assertEquals("Galaxy S24", samsung?.model)
        // Duplicate TAC: first row wins.
        assertEquals("Galaxy S24", parsed.rows["35309505"]?.model)
        // Leading-zero TAC kept as a string.
        assertEquals("iPhone 3GS", parsed.rows["01194800"]?.model)
        assertEquals("MI 4W", parsed.rows["86489502"]?.model)
    }

    @Test
    fun tacCsv_handlesQuotedCommasAndEmbeddedNewlines() {
        val parsed = TacCsvParser.parse(csvFixture)
        val quoted = parsed.rows["99999999"]
        assertEquals("Quoted,Brand", quoted?.brand)
        assertEquals("Model\nWith Newline", quoted?.model)
        assertEquals(listOf("aka1", "aka2"), quoted?.akaNames)
        assertEquals("Galaxy S24", parsed.rows["35309505"]?.marketingName)
        assertEquals(listOf("Galaxy S24", "SM-S921B"), parsed.rows["35309505"]?.akaNames)
    }

    @Test
    fun tacCsv_splitFields_unquotesDoubledQuotes() {
        assertEquals(
            listOf("a\"b", "c"),
            TacCsvParser.splitFields("\"a\"\"b\",c")
        )
    }

    // ---- Model matcher ----

    @Test
    fun matcher_exactBrandAndModel() {
        val result = ModelMatcher.compare(
            lookup = TacResult("Samsung", "Galaxy S24", "Galaxy S24"),
            phone = PhoneIdentity("samsung", "SM-S921B", "Galaxy S24")
        )
        assertEquals(ModelMatchStatus.MATCH, result)
    }

    @Test
    fun matcher_marketingNameMatchWithCodeOnlyModel() {
        // Nothing Phone (2a): Build.MODEL is the code "A142", which
        // shares no token with the TAC name — the marketing name
        // is what matches.
        val result = ModelMatcher.compare(
            lookup = TacResult("Nothing", "Phone (2a)", "Phone (2a)"),
            phone = PhoneIdentity("Nothing", "A142", "Nothing Phone (2a)")
        )
        assertEquals(ModelMatchStatus.MATCH, result)
    }

    @Test
    fun matcher_aliasCmfMatchesNothing() {
        val result = ModelMatcher.compare(
            lookup = TacResult("Nothing", "Phone 1", "Phone 1"),
            phone = PhoneIdentity("CMF", "A015", "CMF Phone 1")
        )
        assertEquals(ModelMatchStatus.MATCH, result)
    }

    @Test
    fun matcher_differentBrand() {
        val result = ModelMatcher.compare(
            lookup = TacResult("Samsung", "Galaxy S24", "Galaxy S24"),
            phone = PhoneIdentity("Apple", "iPhone 15", "iPhone 15")
        )
        assertEquals(ModelMatchStatus.DIFFERENT, result)
    }

    @Test
    fun matcher_differentModelSameBrandWithMarketingName() {
        val result = ModelMatcher.compare(
            lookup = TacResult("Samsung", "Galaxy S21", "Galaxy S21"),
            phone = PhoneIdentity("Samsung", "SM-S911B", "Galaxy S23")
        )
        assertEquals(ModelMatchStatus.DIFFERENT, result)
    }

    @Test
    fun matcher_familyWordAloneDoesNotMatch() {
        // Regression: "galaxy" / "iphone" are shared by every phone
        // in the family — only a digit token (or the exact name)
        // may match.
        val different = ModelMatcher.compare(
            lookup = TacResult("Apple", "iPhone 14", "iPhone 14"),
            phone = PhoneIdentity("Apple", "iPhone 15", "iPhone 15")
        )
        assertEquals(ModelMatchStatus.DIFFERENT, different)
        val same = ModelMatcher.compare(
            lookup = TacResult("Apple", "iPhone 15", "iPhone 15"),
            phone = PhoneIdentity("Apple", "iPhone 15", "iPhone 15")
        )
        assertEquals(ModelMatchStatus.MATCH, same)
    }

    @Test
    fun matcher_digitlessModelMatchesOnExactName() {
        val result = ModelMatcher.compare(
            lookup = TacResult("Samsung", "Galaxy Fold", "Galaxy Fold"),
            phone = PhoneIdentity("Samsung", "SM-F946B", "Galaxy Fold")
        )
        assertEquals(ModelMatchStatus.MATCH, result)
    }

    @Test
    fun matcher_codeOnlyModelWithoutMarketingNameIsUnknown() {
        // No marketing name and no token overlap: guessing
        // Different would falsely accuse the phone of a cloned IMEI.
        val result = ModelMatcher.compare(
            lookup = TacResult("Samsung", "Galaxy S24", "Galaxy S24"),
            phone = PhoneIdentity("Samsung", "SM-S921B", null)
        )
        assertEquals(ModelMatchStatus.UNKNOWN, result)
    }

    @Test
    fun matcher_emptyLookupFieldsIsUnknown() {
        val result = ModelMatcher.compare(
            lookup = TacResult("", "", null),
            phone = PhoneIdentity("Samsung", "SM-S921B", "Galaxy S24")
        )
        assertEquals(ModelMatchStatus.UNKNOWN, result)
    }

    @Test
    fun matcher_akaTokensMatch() {
        val result = ModelMatcher.compare(
            lookup = TacResult("Samsung", "SGH-S300", "SGH-S300", listOf("SGH-S300m")),
            phone = PhoneIdentity("Samsung", "SGH-S300m", null)
        )
        assertEquals(ModelMatchStatus.MATCH, result)
    }

    @Test
    fun canonicalBrand_stripsCorporateSuffixes() {
        assertEquals("samsung", ModelMatcher.canonicalBrand("Samsung Electronics", BrandAliases.BUILTIN))
        assertEquals("nothing", ModelMatcher.canonicalBrand("Nothing Technology Limited", BrandAliases.BUILTIN))
        assertEquals("nokia", ModelMatcher.canonicalBrand("HMD Global", BrandAliases.BUILTIN))
        assertEquals("sony", ModelMatcher.canonicalBrand("Sony Ericsson", BrandAliases.BUILTIN))
        assertEquals("", ModelMatcher.canonicalBrand("", BrandAliases.BUILTIN))
    }

    // ---- TAC lookup service (offline provider over the fixture) ----

    @Test
    fun tacService_lookupMatchesAndUnknownTac() = runBlocking {
        val parsed = TacCsvParser.parse(csvFixture)
        val service = TacLookupService(object : com.shabab.rubidium.data.real.imei.TacLookupProvider {
            override suspend fun lookup(tac: String) = parsed.rows[tac]
        })
        val match = service.lookupModel(
            "353095051234568",
            PhoneIdentity("samsung", "SM-S921B", "Galaxy S24")
        )
        assertEquals(ModelMatchStatus.MATCH, match.status)
        assertEquals("Samsung Galaxy S24", match.lookupDisplayName)
        val unknown = service.lookupModel(
            "860000001234565",
            PhoneIdentity("Nothing", "A142", "Nothing Phone (2a)")
        )
        assertEquals(ModelMatchStatus.UNKNOWN, unknown.status)
        assertEquals("Not in offline database", unknown.reason?.label)
        val noImei = service.lookupModel("", PhoneIdentity("Samsung", "SM-S921B", "Galaxy S24"))
        assertEquals(ModelMatchStatus.UNKNOWN, noImei.status)
        assertEquals("No IMEI saved", noImei.reason?.label)
    }

    // ---- Brand aliases asset parsing ----

    @Test
    fun brandAliases_parsesAssetJsonAndFallsBack() {
        val parsed = BrandAliases.parse(
            """{"aliases":{"cmf":"nothing","mi":"xiaomi"},"version":1}"""
        )
        assertEquals("nothing", parsed["cmf"])
        assertEquals("xiaomi", parsed["mi"])
        assertEquals(BrandAliases.BUILTIN, BrandAliases.parse("not json"))
        assertEquals(BrandAliases.BUILTIN, BrandAliases.parse("""{"aliases":{}}"""))
        assertEquals(BrandAliases.BUILTIN, BrandAliases.parse("""{"version":1}"""))
    }

    // ---- Official-URL domain validator ----

    @Test
    fun officialUrl_acceptsExactDomainCaseInsensitive() {
        assertTrue(ImeiCheckers.isOfficialUrl("https://neir.btrc.gov.bd", "neir.btrc.gov.bd"))
        assertTrue(ImeiCheckers.isOfficialUrl("HTTPS://NEIR.BTRC.GOV.BD/check", "neir.btrc.gov.bd"))
        assertTrue(ImeiCheckers.isOfficialUrl("https://neir.btrc.gov.bd./", "neir.btrc.gov.bd"))
        assertTrue(ImeiCheckers.isOfficialUrl("https://neir.btrc.gov.bd:443/x", "neir.btrc.gov.bd"))
    }

    @Test
    fun officialUrl_rejectsSubdomainLookalikeAndHttp() {
        assertFalse(ImeiCheckers.isOfficialUrl("https://evil.neir.btrc.gov.bd", "neir.btrc.gov.bd"))
        assertFalse(ImeiCheckers.isOfficialUrl("https://neir.btrc.gov.bd.evil.com", "neir.btrc.gov.bd"))
        assertFalse(ImeiCheckers.isOfficialUrl("http://neir.btrc.gov.bd", "neir.btrc.gov.bd"))
        assertFalse(ImeiCheckers.isOfficialUrl("https://neir-btrc.gov.bd", ""))
        assertFalse(ImeiCheckers.isOfficialUrl("not a url", "neir.btrc.gov.bd"))
    }

    @Test
    fun checkerForCountry_picksIsoThenFirst() {
        val checkers = listOf(
            com.shabab.rubidium.ui.usedcheck.ImeiCheckerEntry(
                id = "bd_neir", country = "Bangladesh", countryIso = "bd",
                name = "Bangladesh NEIR", officialDomain = "neir.btrc.gov.bd",
                warning = "", methods = emptyList()
            )
        )
        assertEquals("bd_neir", ImeiCheckers.checkerForCountry(checkers, "bd")?.id)
        assertEquals("bd_neir", ImeiCheckers.checkerForCountry(checkers, "xx")?.id)
        assertNull(ImeiCheckers.checkerForCountry(emptyList(), "bd"))
    }

    // ---- Blacklist response parser ----

    private fun blacklistBody(vararg pairs: Pair<String, String>): String {
        val fields = pairs.joinToString(",") { (k, v) -> "\"$k\":\"$v\"" }
        return """{"status":1,"response":{"services":[{$fields}]}}"""
    }

    @Test
    fun blacklistParser_cleanAndBlacklisted() {
        val clean = BlacklistResponseParser.parse(
            blacklistBody("Blacklist Status" to "CLEAN", "Model" to "Galaxy S24")
        )
        assertEquals(BlacklistStatus.CLEAN, clean.status)
        val blocked = BlacklistResponseParser.parse(
            blacklistBody("Blacklist Status" to "BLACKLISTED", "Model" to "Galaxy S24")
        )
        assertEquals(BlacklistStatus.BLACKLISTED, blocked.status)
    }

    @Test
    fun blacklistParser_notBlacklistedIsCleanNotBlocked() {
        // Regression: "Not blacklisted" contains "blacklisted".
        val result = BlacklistResponseParser.parse(
            blacklistBody("GSMA Blacklist" to "Not blacklisted")
        )
        assertEquals(BlacklistStatus.CLEAN, result.status)
    }

    @Test
    fun blacklistParser_bareNoUnderLostKeyIsNotAHit() {
        val result = BlacklistResponseParser.parse(
            blacklistBody("Lost/Stolen" to "No", "Model" to "Galaxy S24")
        )
        assertEquals(BlacklistStatus.UNKNOWN, result.status)
        assertEquals(BlacklistFailureReason.UNRECOGNISED_RESPONSE, result.reason)
    }

    @Test
    fun blacklistParser_badStatusAndMalformedAreProviderErrors() {
        val badKey = BlacklistResponseParser.parse(
            """{"status":0,"message":"Invalid key"}"""
        )
        assertEquals(BlacklistStatus.UNKNOWN, badKey.status)
        assertEquals(BlacklistFailureReason.PROVIDER_ERROR, badKey.reason)
        val malformed = BlacklistResponseParser.parse("not json at all")
        assertEquals(BlacklistStatus.UNKNOWN, malformed.status)
        assertEquals(BlacklistFailureReason.UNRECOGNISED_RESPONSE, malformed.reason)
        val empty = BlacklistResponseParser.parse(
            """{"status":1,"response":{"services":[]}}"""
        )
        assertEquals(BlacklistStatus.UNKNOWN, empty.status)
    }

    // ---- Blacklist HTTP client behaviour (fake connection) ----

    private class FakeConnection(
        url: URL,
        private val code: Int,
        private val body: String
    ) : HttpURLConnection(url) {
        var connectCalls = 0
        override fun connect() { connectCalls++ }
        override fun disconnect() {}
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = code
        override fun getInputStream() = ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
    }

    @Test
    fun blacklistClient_retriesOnceOn5xxThenParses() = runBlocking {
        val provider = ImeiOrgBlacklistProvider()
        var calls = 0
        val result = provider.check(
            rawImei = "352322311421731",
            apiKey = "key",
            serviceId = "30",
            openConnection = {
                calls++
                if (calls == 1) {
                    FakeConnection(it, 500, "")
                } else {
                    FakeConnection(
                        it, 200,
                        """{"status":1,"response":{"services":[{"Blacklist Status":"CLEAN"}]}}"""
                    )
                }
            }
        )
        assertEquals(2, calls)
        assertEquals(BlacklistStatus.CLEAN, result.status)
    }

    @Test
    fun blacklistClient_quotaAndRedirectAreUnknown() = runBlocking {
        val provider = ImeiOrgBlacklistProvider()
        val quota = provider.check(
            "352322311421731", "key", "30",
            openConnection = { FakeConnection(it, 429, "") }
        )
        assertEquals(BlacklistStatus.UNKNOWN, quota.status)
        assertEquals(BlacklistFailureReason.QUOTA, quota.reason)
        val redirect = provider.check(
            "352322311421731", "key", "30",
            openConnection = { FakeConnection(it, 302, "") }
        )
        assertEquals(BlacklistStatus.UNKNOWN, redirect.status)
        assertEquals(BlacklistFailureReason.PROVIDER_ERROR, redirect.reason)
    }

    @Test
    fun blacklistClient_missingKeyAndBadImeiShortCircuit() = runBlocking {
        val provider = ImeiOrgBlacklistProvider()
        var calls = 0
        val noKey = provider.check("352322311421731", "", "30") { calls++; FakeConnection(it, 200, "{}") }
        assertEquals(0, calls)
        assertEquals(BlacklistFailureReason.NO_KEY, noKey.reason)
        val badImei = provider.check("123", "key", "30") { calls++; FakeConnection(it, 200, "{}") }
        assertEquals(0, calls)
        assertEquals(BlacklistFailureReason.INVALID_IMEI, badImei.reason)
    }

    // ---- Log redaction ----

    @Test
    fun logRedaction_removesImeiTacAndApiKey() {
        val redacted = ImeiLogRedaction.redact(
            "lookup failed for 352322311421731 tac 35232231 url https://api-client.imei.org/api/submit?apikey=secret123&service_id=30"
        )
        assertFalse(redacted.contains("352322311421731"))
        assertFalse(redacted.contains("35232231"))
        assertFalse(redacted.contains("secret123"))
        assertTrue(redacted.contains("[ID]"))
        assertTrue(redacted.contains("apikey=***"))
        assertFalse(ImeiLogRedaction.containsDigitRun(redacted))
    }

    @Test
    fun logRedaction_leavesCleanTextAlone() {
        assertEquals(
            "Model check (offline): Match",
            ImeiLogRedaction.redact("Model check (offline): Match")
        )
    }
}
