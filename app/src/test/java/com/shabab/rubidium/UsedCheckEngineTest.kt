package com.shabab.rubidium

import com.shabab.rubidium.data.ChargerReadingRecord
import com.shabab.rubidium.data.ChargerVerdict
import com.shabab.rubidium.data.ImeiData
import com.shabab.rubidium.data.model.BatteryVerdictTier
import com.shabab.rubidium.data.model.ConditionGrade
import com.shabab.rubidium.data.model.ConditionQuestionsInput
import com.shabab.rubidium.data.model.ReferencePhoneSpec
import com.shabab.rubidium.data.model.ResaleCurrency
import com.shabab.rubidium.data.model.ScreenCondition
import com.shabab.rubidium.data.model.SpecCheckLed
import com.shabab.rubidium.data.model.UsedCheckCatalog
import com.shabab.rubidium.data.model.UsedCheckEngine
import com.shabab.rubidium.data.model.UsedCheckEngineInput
import com.shabab.rubidium.data.model.UsedCheckGrade
import com.shabab.rubidium.data.model.UsedCheckStatus
import com.shabab.rubidium.data.real.usedphone.ConditionMath
import com.shabab.rubidium.data.real.usedphone.DetectedSpecValues
import com.shabab.rubidium.data.real.usedphone.SpecCheckMath
import com.shabab.rubidium.data.real.usedphone.decodeChargerReadings
import com.shabab.rubidium.data.real.usedphone.encodeChargerReadings
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W10.4 — pure unit tests for the used-check engine, battery verdict
 * tiers, spec comparator, condition math, IMEI report mask and charger
 * JSON round-trip. No Android framework, no Robolectric: these run in
 * the kotlinc reflection runner (~/workspace/rb-w10-check/w104/) and
 * under Gradle on the PC.
 */
class UsedCheckEngineTest {

    private val testImei = "356938035643809"

    private fun allPassedInput(
        batteryHealthPercent: Int? = 92,
        batteryCycles: Int? = 180,
        boxImeiInput: String = testImei,
        savedImei1: String = testImei,
        statuses: Map<String, UsedCheckStatus>? = null,
        specMatched: Boolean = true,
        specDifferences: Int = 0
    ): UsedCheckEngineInput {
        val allIds = UsedCheckCatalog.buyingSteps.flatMap { it.items }.map { it.id }
        return UsedCheckEngineInput(
            statuses = statuses ?: allIds.associateWith { UsedCheckStatus.PASS },
            boxImeiInput = boxImeiInput,
            savedImei1 = savedImei1,
            savedImei2 = "",
            batteryHealthPercent = batteryHealthPercent,
            batteryCycles = batteryCycles,
            specMatched = specMatched,
            specDifferences = specDifferences
        )
    }

    private fun withStatus(
        input: UsedCheckEngineInput,
        id: String,
        status: UsedCheckStatus
    ): UsedCheckEngineInput = input.copy(statuses = input.statuses + (id to status))

    // ---------------------------------------------------------------
    // Grading — thresholds, deductions, caps.
    // ---------------------------------------------------------------

    @Test
    fun `all pass with healthy battery grades A with no deal-breakers`() {
        val report = UsedCheckEngine.evaluate(allPassedInput())
        assertEquals(UsedCheckGrade.A, report.grade)
        assertTrue(report.dealBreakers.isEmpty())
        assertEquals(UsedCheckCatalog.buyingSteps.flatMap { it.items }.size, report.passCount)
    }

    @Test
    fun `battery 82 percent alone still grades A at 92 points`() {
        // W10.4 behaviour change vs the old engine: Fair is −8, not a forced B.
        val report = UsedCheckEngine.evaluate(allPassedInput(batteryHealthPercent = 82))
        assertEquals(UsedCheckGrade.A, report.grade)
        assertTrue(report.negotiationPoints.any { it.contains("Battery at 82%") })
    }

    @Test
    fun `battery 82 percent plus one skipped check grades B at 87 points`() {
        val base = allPassedInput(batteryHealthPercent = 82, batteryCycles = 430)
        val report = UsedCheckEngine.evaluate(withStatus(base, "charger", UsedCheckStatus.SKIPPED))
        assertEquals(UsedCheckGrade.B, report.grade)
        assertEquals(1, report.skipCount)
    }

    @Test
    fun `battery under 75 percent is a deal-breaker forcing Avoid`() {
        val report = UsedCheckEngine.evaluate(allPassedInput(batteryHealthPercent = 74))
        assertEquals(UsedCheckGrade.AVOID, report.grade)
        assertTrue(report.dealBreakers.any { it.contains("75%") })
    }

    @Test
    fun `battery health unknown caps the grade at C`() {
        val report = UsedCheckEngine.evaluate(allPassedInput(batteryHealthPercent = null))
        assertEquals(UsedCheckGrade.C, report.grade)
        assertTrue(report.dealBreakers.any { it.contains("charge test") })
        assertTrue(
            report.negotiationPoints.any { it.contains("not estimable") }
        )
    }

    @Test
    fun `IMEI mismatch forces Avoid`() {
        val report = UsedCheckEngine.evaluate(
            allPassedInput(boxImeiInput = "999999999999999")
        )
        assertEquals(UsedCheckGrade.AVOID, report.grade)
        assertTrue(report.dealBreakers.any { it.contains("IMEI mismatch") })
    }

    @Test
    fun `IMEI unchecked caps the grade at C`() {
        val allIds = UsedCheckCatalog.buyingSteps.flatMap { it.items }.map { it.id }
        val statuses = allIds
            .filterNot { it == "buy_imei_match" }
            .associateWith { UsedCheckStatus.PASS }
        val report = UsedCheckEngine.evaluate(
            allPassedInput(boxImeiInput = "", savedImei1 = "", statuses = statuses)
        )
        assertEquals(UsedCheckGrade.C, report.grade)
        assertTrue(report.dealBreakers.any { it.contains("not checked") })
    }

    @Test
    fun `failed biometrics touch burn-in wifi call and water signs force Avoid`() {
        val cases = listOf(
            "fingerprint" to "biometrics",
            "touch_drawing" to "touch",
            "burn_in_check" to "burn-in",
            "wifi_module" to "Wi-Fi",
            "call_function" to "Call",
            "buy_body_ports" to "Water-damage"
        )
        for ((id, _) in cases) {
            val report = UsedCheckEngine.evaluate(withStatus(allPassedInput(), id, UsedCheckStatus.FAIL))
            assertEquals("FAIL on $id must force Avoid", UsedCheckGrade.AVOID, report.grade)
        }
    }

    @Test
    fun `official blocked not-registered and blacklist chips force Avoid`() {
        val blocked = UsedCheckEngine.evaluate(
            allPassedInput().copy(imeiOfficialBlocked = true)
        )
        assertEquals(UsedCheckGrade.AVOID, blocked.grade)
        val notRegistered = UsedCheckEngine.evaluate(
            allPassedInput().copy(imeiOfficialNotRegistered = true)
        )
        assertEquals(UsedCheckGrade.AVOID, notRegistered.grade)
        val blacklisted = UsedCheckEngine.evaluate(
            allPassedInput().copy(imeiBlacklisted = true)
        )
        assertEquals(UsedCheckGrade.AVOID, blacklisted.grade)
    }

    @Test
    fun `body deductions follow the W10 4 table`() {
        // Bent frame −15 → 85 → B; cracked back −25 → 75 → B;
        // repair signs −10 → 90 → A.
        val frame = UsedCheckEngine.evaluate(
            withStatus(allPassedInput(), "buy_body_frame", UsedCheckStatus.FAIL)
        )
        assertEquals(UsedCheckGrade.B, frame.grade)
        val back = UsedCheckEngine.evaluate(
            withStatus(allPassedInput(), "buy_body_back", UsedCheckStatus.FAIL)
        )
        assertEquals(UsedCheckGrade.B, back.grade)
        val screws = UsedCheckEngine.evaluate(
            withStatus(allPassedInput(), "buy_body_screws", UsedCheckStatus.FAIL)
        )
        assertEquals(UsedCheckGrade.A, screws.grade)
    }

    @Test
    fun `spec differences deduct 25 once`() {
        val report = UsedCheckEngine.evaluate(
            allPassedInput(specMatched = true, specDifferences = 2)
        )
        assertEquals(UsedCheckGrade.B, report.grade)
        assertTrue(
            report.negotiationPoints.any { it.contains("2 hardware spec differences") }
        )
    }

    @Test
    fun `spec authenticity fail is not double-counted with the spec deduction`() {
        val base = allPassedInput(specMatched = true, specDifferences = 1)
        val report = UsedCheckEngine.evaluate(
            withStatus(base, "buy_spec_authenticity", UsedCheckStatus.FAIL)
        )
        // −25 once (75 → B), not −25 −15 (60 → C).
        assertEquals(UsedCheckGrade.B, report.grade)
    }

    @Test
    fun `five skipped checks grade B and three generic fails grade C`() {
        val skipped = listOf("charger", "speaker", "microphone", "vibration", "flashlight")
        var input = allPassedInput()
        for (id in skipped) input = withStatus(input, id, UsedCheckStatus.SKIPPED)
        assertEquals(UsedCheckGrade.B, UsedCheckEngine.evaluate(input).grade)

        var failed = allPassedInput()
        for (id in listOf("charger", "speaker", "microphone")) {
            failed = withStatus(failed, id, UsedCheckStatus.FAIL)
        }
        assertEquals(UsedCheckGrade.C, UsedCheckEngine.evaluate(failed).grade)
        failed = withStatus(failed, "vibration", UsedCheckStatus.FAIL)
        assertEquals(UsedCheckGrade.AVOID, UsedCheckEngine.evaluate(failed).grade)
    }

    @Test
    fun `untested checks deduct nothing`() {
        // W10.4 literal reading: the task deducts −5 for SKIPPED, and
        // UNTESTED is not skipped — a verdict with unrun checks must
        // still be capped by the IMEI/battery rules, not by points.
        val allIds = UsedCheckCatalog.buyingSteps.flatMap { it.items }.map { it.id }
        val statuses = allIds
            .filterNot { it == "charger" || it == "speaker" }
            .associateWith { UsedCheckStatus.PASS }
        val report = UsedCheckEngine.evaluate(allPassedInput(statuses = statuses))
        assertEquals(UsedCheckGrade.A, report.grade)
        assertEquals(2, report.untestedCount)
    }

    // ---------------------------------------------------------------
    // Battery verdict tiers + conditional replaced-battery note.
    // ---------------------------------------------------------------

    @Test
    fun `battery verdict tier edges`() {
        assertEquals(BatteryVerdictTier.GOOD, UsedCheckEngine.evaluateBatteryVerdict(85, 100).tier)
        assertEquals(BatteryVerdictTier.FAIR, UsedCheckEngine.evaluateBatteryVerdict(84, 100).tier)
        assertEquals(BatteryVerdictTier.FAIR, UsedCheckEngine.evaluateBatteryVerdict(80, 100).tier)
        assertEquals(
            BatteryVerdictTier.REPLACE_SOON,
            UsedCheckEngine.evaluateBatteryVerdict(79, 100).tier
        )
        assertEquals(
            BatteryVerdictTier.NEEDS_TEST,
            UsedCheckEngine.evaluateBatteryVerdict(null, null).tier
        )
    }

    @Test
    fun `replaced-battery note is conditional`() {
        assertTrue(UsedCheckEngine.evaluateBatteryVerdict(99, 410).ageReplacementNote.isNotBlank())
        assertTrue(UsedCheckEngine.evaluateBatteryVerdict(98, 301).ageReplacementNote.isNotBlank())
        assertTrue(
            UsedCheckEngine.evaluateBatteryVerdict(99, null, 3f).ageReplacementNote.isNotBlank()
        )
        assertTrue(UsedCheckEngine.evaluateBatteryVerdict(99, 100).ageReplacementNote.isBlank())
        assertTrue(UsedCheckEngine.evaluateBatteryVerdict(99, null, 1f).ageReplacementNote.isBlank())
        assertTrue(UsedCheckEngine.evaluateBatteryVerdict(97, 500).ageReplacementNote.isBlank())
        assertTrue(UsedCheckEngine.evaluateBatteryVerdict(74, 720).ageReplacementNote.isBlank())
        assertTrue(UsedCheckEngine.evaluateBatteryVerdict(null, null).ageReplacementNote.isBlank())
    }

    // ---------------------------------------------------------------
    // IMEI report mask.
    // ---------------------------------------------------------------

    @Test
    fun `IMEI short mask shows last three digits spaced`() {
        assertEquals("•••• •••• •••• 809", ImeiData.maskImeiShort(testImei))
        assertEquals("Not saved", ImeiData.maskImeiShort(""))
    }

    // ---------------------------------------------------------------
    // Spec comparator.
    // ---------------------------------------------------------------

    private fun pixel8Spec() = ReferencePhoneSpec(
        modelCode = "Pixel 8",
        marketingName = "Pixel 8",
        officialRamOptionsGb = listOf(8),
        officialStorageOptionsGb = listOf(128, 256),
        chipset = "Tensor G3",
        displayResolution = "1080 × 2400",
        refreshRatesHz = listOf(60, 120),
        batteryCapacityMah = 4575,
        cameraCount = 3,
        hasNfc = true,
        has5g = true,
        verified = true,
        verifiedSource = "GSMArena",
        releaseYear = 2023,
        ipRating = "IP68"
    )

    private fun pixel8Detected() = DetectedSpecValues(
        usableRamGb = 7.4f,
        variantRamGb = 8,
        usableStorageGb = 232f,
        variantStorageGb = 256,
        chipset = "Tensor G3",
        displayWidthPx = 1080,
        displayHeightPx = 2400,
        maxRefreshHz = 120,
        batteryCapacityMah = 4575,
        cameraCount = 3,
        hasNfc = true,
        has5g = true
    )

    @Test
    fun `matching Pixel 8 detected values give all Match LEDs`() {
        val rows = SpecCheckMath.evaluateSpecRows(pixel8Detected(), pixel8Spec())
        assertEquals(8, rows.size)
        assertTrue(rows.all { it.led == SpecCheckLed.MATCH })
    }

    @Test
    fun `low usable RAM and wrong chipset give Different LEDs`() {
        val detected = pixel8Detected().copy(usableRamGb = 5.0f, chipset = "Snapdragon 8 Gen 3")
        val rows = SpecCheckMath.evaluateSpecRows(detected, pixel8Spec())
        assertEquals(SpecCheckLed.DIFFERENT, rows.first { it.field.name == "RAM" }.led)
        assertEquals(SpecCheckLed.DIFFERENT, rows.first { it.field.name == "CHIPSET" }.led)
    }

    @Test
    fun `unreadable values give Unknown LEDs`() {
        val detected = pixel8Detected().copy(cameraCount = null, hasNfc = null, batteryCapacityMah = null)
        val rows = SpecCheckMath.evaluateSpecRows(detected, pixel8Spec())
        assertEquals(SpecCheckLed.UNKNOWN, rows.first { it.field.name == "CAMERAS" }.led)
        assertEquals(SpecCheckLed.UNKNOWN, rows.first { it.field.name == "NFC" }.led)
        assertEquals(SpecCheckLed.UNKNOWN, rows.first { it.field.name == "BATTERY_CAPACITY" }.led)
    }

    @Test
    fun `usable RAM and storage tolerance bands`() {
        assertTrue(SpecCheckMath.matchesUsableRam(7.4f, listOf(8)))
        assertTrue(SpecCheckMath.matchesUsableRam(12.5f, listOf(12)))
        assertTrue(!SpecCheckMath.matchesUsableRam(5.0f, listOf(8)))
        assertTrue(!SpecCheckMath.matchesUsableRam(13.5f, listOf(12)))
        assertTrue(SpecCheckMath.matchesUsableStorage(232f, listOf(128, 256)))
        assertTrue(!SpecCheckMath.matchesUsableStorage(180f, listOf(256)))
    }

    @Test
    fun `chipset match is token-substring and resolution pair is unordered`() {
        assertTrue(SpecCheckMath.chipsetMatches("SM8650-AB Snapdragon 8 Gen 3", "Snapdragon 8 Gen 3"))
        assertTrue(SpecCheckMath.chipsetMatches("Tensor G3", "tensor g3"))
        assertTrue(!SpecCheckMath.chipsetMatches("Tensor G3", "Snapdragon 8 Gen 3"))
        assertEquals(1080 to 2400, SpecCheckMath.resolutionPair("1080 × 2400"))
        assertEquals(1080 to 2400, SpecCheckMath.resolutionPair("2400 × 1080"))
        assertTrue(SpecCheckMath.batteryMatches(5000, 5080))
        assertTrue(!SpecCheckMath.batteryMatches(4000, 5080))
    }

    // ---------------------------------------------------------------
    // Condition math.
    // ---------------------------------------------------------------

    @Test
    fun `condition score like-new with healthy battery is 100 and A plus`() {
        val (score, reasons) = ConditionMath.score(
            questions = ConditionQuestionsInput(),
            batteryHealthPercent = 92,
            failedTestCount = 0,
            specDifferences = 0,
            hasReferenceSpec = true
        )
        assertEquals(100, score)
        assertTrue(reasons.isEmpty())
        assertEquals(ConditionGrade.A_PLUS, ConditionMath.gradeForScore(score))
    }

    @Test
    fun `condition score deductions and unknown battery`() {
        val cracked = ConditionQuestionsInput(screen = ScreenCondition.CRACKED)
        val (score, _) = ConditionMath.score(
            questions = cracked,
            batteryHealthPercent = 80,
            failedTestCount = 0,
            specDifferences = 0,
            hasReferenceSpec = true
        )
        // Cracked screen −28, battery 80% −4 (clamped minimum) = 68 → B.
        assertEquals(68, score)
        assertEquals(ConditionGrade.B, ConditionMath.gradeForScore(score))

        val (unknownScore, _) = ConditionMath.score(
            questions = cracked,
            batteryHealthPercent = null,
            failedTestCount = 0,
            specDifferences = 0,
            hasReferenceSpec = true
        )
        assertEquals(72, unknownScore)
    }

    @Test
    fun `condition grade thresholds`() {
        assertEquals(ConditionGrade.A_PLUS, ConditionMath.gradeForScore(92))
        assertEquals(ConditionGrade.A, ConditionMath.gradeForScore(91))
        assertEquals(ConditionGrade.A, ConditionMath.gradeForScore(80))
        assertEquals(ConditionGrade.B, ConditionMath.gradeForScore(79))
        assertEquals(ConditionGrade.B, ConditionMath.gradeForScore(62))
        assertEquals(ConditionGrade.C, ConditionMath.gradeForScore(61))
        assertEquals(ConditionGrade.C, ConditionMath.gradeForScore(0))
    }

    @Test
    fun `condition age from purchase date release year or nothing`() {
        val today = LocalDate.of(2026, 6, 1)
        val fromPurchase = ConditionMath.ageYears("2025-03-15", null, today)
        assertTrue(fromPurchase != null && fromPurchase in 1.2f..1.3f)
        assertEquals(3.0f, ConditionMath.ageYears("", 2023, today))
        assertNull(ConditionMath.ageYears("", null, today))
        assertEquals(0f, ConditionMath.ageYears("2027-01-01", null, today))
        assertEquals(2.0f, ConditionMath.ageYears("not-a-date", 2024, today))
    }

    @Test
    fun `condition age factor floors at a quarter`() {
        assertEquals(1.0f, ConditionMath.ageFactor(0f), 0.001f)
        assertEquals(0.78f, ConditionMath.ageFactor(1f), 0.001f)
        assertEquals(0.25f, ConditionMath.ageFactor(4f), 0.001f)
        assertEquals(0.25f, ConditionMath.ageFactor(10f), 0.001f)
    }

    @Test
    fun `condition estimate is the W10 4 formula with a plus-minus 8 percent range`() {
        val exact = ConditionMath.estimate("10000", 0f, ConditionGrade.A_PLUS, ResaleCurrency.USD)
        assertEquals(9200, exact?.minAmount)
        assertEquals(10800, exact?.maxAmount)
        assertEquals(ResaleCurrency.USD, exact?.currency)

        val oneYearA = ConditionMath.estimate("40000", 1f, ConditionGrade.A, ResaleCurrency.BDT)
        // Center = 40000 × 0.78 × 0.92 = 28,704; ±8% → ≈26,410 / ≈31,000.
        assertTrue(oneYearA != null && oneYearA.minAmount in 26405..26415)
        assertTrue(oneYearA != null && oneYearA.maxAmount in 30995..31005)
        assertEquals(ResaleCurrency.BDT, oneYearA?.currency)

        assertNull(ConditionMath.estimate("", 1f, ConditionGrade.A, ResaleCurrency.USD))
        assertNull(ConditionMath.estimate("40000", null, ConditionGrade.A, ResaleCurrency.USD))
        assertNull(ConditionMath.estimate("abc", 1f, ConditionGrade.A, ResaleCurrency.USD))
        assertNull(ConditionMath.estimate("0", 1f, ConditionGrade.A, ResaleCurrency.USD))
    }

    // ---------------------------------------------------------------
    // Charger readings JSON round-trip.
    // ---------------------------------------------------------------

    @Test
    fun `charger readings survive a JSON round-trip and bad JSON decodes empty`() {
        val records = listOf(
            ChargerReadingRecord(
                id = "chg_1", name = "Anker 65W", peakWatts = 45f, avgWatts = 30f,
                voltageV = 9f, currentMa = 5000, chargerType = "AC",
                verdict = ChargerVerdict.FAST, timestampMillis = 1000L
            ),
            ChargerReadingRecord(
                id = "chg_2", name = "Old 5W", peakWatts = 4.5f, avgWatts = 4f,
                voltageV = 5f, currentMa = 900, chargerType = "USB",
                verdict = ChargerVerdict.SLOW, timestampMillis = 2000L
            )
        )
        assertEquals(records, decodeChargerReadings(encodeChargerReadings(records)))
        assertEquals(emptyList<ChargerReadingRecord>(), decodeChargerReadings("not json"))
        assertEquals(emptyList<ChargerReadingRecord>(), decodeChargerReadings(""))
        // Unknown verdict falls back to the watts rule instead of failing.
        val unknownVerdict = decodeChargerReadings(
            """[{"id":"chg_9","name":"X","peakWatts":25.0,"avgWatts":20.0,"voltageV":9.0,"currentMa":2800,"chargerType":"AC","verdict":"TURBO","timestampMillis":3000}]"""
        )
        assertEquals(1, unknownVerdict.size)
        assertEquals(ChargerVerdict.FAST, unknownVerdict.first().verdict)
    }
}
