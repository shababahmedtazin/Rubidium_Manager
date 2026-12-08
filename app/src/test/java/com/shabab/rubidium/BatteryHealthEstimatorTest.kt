package com.shabab.rubidium

import com.shabab.rubidium.data.real.battery.health.BatteryHealthEstimator
import com.shabab.rubidium.data.real.battery.health.BatteryHealthSource
import com.shabab.rubidium.data.real.battery.health.BatteryHealthVerdict
import com.shabab.rubidium.data.real.battery.health.ChargeSessionInput
import com.shabab.rubidium.data.real.battery.health.DesignCapacityResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.3 — BatteryHealthEstimator + DesignCapacityResolver tests.
 * Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w93/run-w93-tests.sh.
 */
class BatteryHealthEstimatorTest {

    /** A valid session: 50% span, 2.5M µAh added → 5000 mAh implied. */
    private fun session(
        startFrac: Float = 0.20f,
        endFrac: Float = 0.70f,
        counterStart: Int? = 2_000_000,
        counterEnd: Int? = 4_500_000,
        currentsUa: List<Int> = listOf(1_500_000, 1_520_000, 1_480_000, 1_510_000),
        maxTempC: Float? = 35f,
        endTs: Long = 1_000L
    ) = ChargeSessionInput(
        startLevelFrac = startFrac,
        endLevelFrac = endFrac,
        chargeCounterStartUah = counterStart,
        chargeCounterEndUah = counterEnd,
        currentsUa = currentsUa,
        maxTempC = maxTempC,
        endTs = endTs
    )

    // -- session validity ---------------------------------------------------

    @Test
    fun `valid session implies 5000 mAh`() {
        val capacity = BatteryHealthEstimator.estimateSessionCapacity(session())
        assertEquals(5_000_000L, capacity?.capacityEstUah)
        assertEquals(5000, capacity?.capacityEstMah)
    }

    @Test
    fun `span below 30 percent is invalid`() {
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(endFrac = 0.49f)))
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(startFrac = 0.50f, endFrac = 0.79f)))
    }

    @Test
    fun `span of exactly 30 percent is valid`() {
        // 30% span, 1.5M µAh added → 5000 mAh implied.
        val capacity = BatteryHealthEstimator.estimateSessionCapacity(
            session(startFrac = 0.20f, endFrac = 0.50f, counterEnd = 3_500_000)
        )
        assertEquals(5000, capacity?.capacityEstMah)
    }

    @Test
    fun `missing or non-advancing counter is invalid`() {
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(counterStart = null)))
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(counterEnd = null)))
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(counterEnd = 2_000_000)))
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(counterEnd = 1_500_000)))
    }

    @Test
    fun `unstable charging current is invalid`() {
        assertNull(
            BatteryHealthEstimator.estimateSessionCapacity(
                session(currentsUa = listOf(1_000_000, 2_000_000, 500_000, 1_800_000))
            )
        )
    }

    @Test
    fun `skewed current distribution is invalid`() {
        assertNull(
            BatteryHealthEstimator.estimateSessionCapacity(
                session(currentsUa = listOf(1_000_000, 1_000_000, 1_000_000, 1_000_000, 10_000_000))
            )
        )
    }

    @Test
    fun `fewer than two current samples is invalid`() {
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(currentsUa = listOf(1_500_000))))
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(currentsUa = emptyList())))
    }

    @Test
    fun `hot session is invalid`() {
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(maxTempC = 40f)))
        assertNull(BatteryHealthEstimator.estimateSessionCapacity(session(maxTempC = 45f)))
    }

    @Test
    fun `missing temperature passes the gate`() {
        assertEquals(5000, BatteryHealthEstimator.estimateSessionCapacity(session(maxTempC = null))?.capacityEstMah)
    }

    @Test
    fun `implausible capacity is rejected`() {
        // 50% span, 100M µAh added → 200,000 mAh: a broken gauge, not a battery.
        assertNull(
            BatteryHealthEstimator.estimateSessionCapacity(
                session(counterEnd = 102_000_000)
            )
        )
    }

    @Test
    fun `negative charging current magnitude still works`() {
        // Some gauges report charging current as negative.
        val capacity = BatteryHealthEstimator.estimateSessionCapacity(
            session(currentsUa = listOf(-1_500_000, -1_520_000, -1_480_000, -1_510_000))
        )
        assertEquals(5000, capacity?.capacityEstMah)
    }

    // -- health estimate ----------------------------------------------------

    private fun sessionWithCapacity(capacityMah: Int, endTs: Long): ChargeSessionInput {
        // 50% span: delta counter = capacityMah * 1000 * 0.5 µAh.
        val delta = capacityMah * 500
        return session(counterStart = 2_000_000, counterEnd = 2_000_000 + delta, endTs = endTs)
    }

    @Test
    fun `median of five valid sessions drives health percent`() {
        val sessions = listOf(4800, 4900, 5000, 5100, 5200).mapIndexed { i, mah ->
            sessionWithCapacity(mah, endTs = 1_000L + i)
        }
        val estimate = BatteryHealthEstimator.estimateHealth(null, sessions, 5000)
        assertEquals(BatteryHealthSource.ESTIMATED, estimate.source)
        assertEquals(5000, estimate.estimatedCapacityMah)
        assertEquals(100, estimate.healthPercent)
        assertEquals(BatteryHealthVerdict.GOOD, estimate.verdict)
        assertEquals(0, estimate.sessionsNeeded)
    }

    @Test
    fun `health percent is capacity over design`() {
        val sessions = listOf(4500, 4500).mapIndexed { i, mah ->
            sessionWithCapacity(mah, endTs = 1_000L + i)
        }
        val estimate = BatteryHealthEstimator.estimateHealth(null, sessions, 5000)
        assertEquals(90, estimate.healthPercent)
        assertEquals(BatteryHealthVerdict.GOOD, estimate.verdict)
    }

    @Test
    fun `median uses only the newest five sessions`() {
        // Oldest session implies 1000 mAh; the newest five imply 5000.
        val sessions = listOf(sessionWithCapacity(1000, endTs = 0L)) +
            List(5) { i -> sessionWithCapacity(5000, endTs = 1_000L + i) }
        val estimate = BatteryHealthEstimator.estimateHealth(null, sessions, 5000)
        assertEquals(5000, estimate.estimatedCapacityMah)
        assertEquals(5, estimate.validSessionCount)
    }

    @Test
    fun `fewer than two valid sessions needs more charges`() {
        val one = BatteryHealthEstimator.estimateHealth(
            null, listOf(sessionWithCapacity(5000, 1_000L)), 5000
        )
        assertEquals(BatteryHealthSource.NOT_ENOUGH_DATA, one.source)
        assertNull(one.healthPercent)
        assertEquals(1, one.sessionsNeeded)

        val none = BatteryHealthEstimator.estimateHealth(null, emptyList(), 5000)
        assertEquals(2, none.sessionsNeeded)
        assertEquals(0, none.validSessionCount)
    }

    @Test
    fun `unknown design capacity shows capacity without health percent`() {
        val sessions = listOf(4500, 4500).mapIndexed { i, mah ->
            sessionWithCapacity(mah, endTs = 1_000L + i)
        }
        val estimate = BatteryHealthEstimator.estimateHealth(null, sessions, null)
        assertEquals(BatteryHealthSource.ESTIMATED, estimate.source)
        assertEquals(4500, estimate.estimatedCapacityMah)
        assertNull(estimate.healthPercent)
        assertNull(estimate.verdict)
    }

    @Test
    fun `verdict bands follow the prompt`() {
        assertEquals(BatteryHealthVerdict.GOOD, BatteryHealthEstimator.verdictFor(100))
        assertEquals(BatteryHealthVerdict.GOOD, BatteryHealthEstimator.verdictFor(85))
        assertEquals(BatteryHealthVerdict.FAIR, BatteryHealthEstimator.verdictFor(84))
        assertEquals(BatteryHealthVerdict.FAIR, BatteryHealthEstimator.verdictFor(80))
        assertEquals(BatteryHealthVerdict.REPLACE_SOON, BatteryHealthEstimator.verdictFor(79))
        assertEquals(BatteryHealthVerdict.REPLACE_SOON, BatteryHealthEstimator.verdictFor(50))
    }

    @Test
    fun `os reported health wins over sessions`() {
        val sessions = listOf(4500, 4500).mapIndexed { i, mah ->
            sessionWithCapacity(mah, endTs = 1_000L + i)
        }
        val estimate = BatteryHealthEstimator.estimateHealth(88, sessions, 5000)
        assertEquals(BatteryHealthSource.REPORTED_BY_ANDROID, estimate.source)
        assertEquals(88, estimate.healthPercent)
        assertEquals(BatteryHealthVerdict.GOOD, estimate.verdict)
        assertNull(estimate.estimatedCapacityMah)
    }

    @Test
    fun `os reported health outside 1 to 100 is ignored`() {
        val sessions = listOf(4500, 4500).mapIndexed { i, mah ->
            sessionWithCapacity(mah, endTs = 1_000L + i)
        }
        assertEquals(
            BatteryHealthSource.ESTIMATED,
            BatteryHealthEstimator.estimateHealth(0, sessions, 5000).source
        )
        assertEquals(
            BatteryHealthSource.ESTIMATED,
            BatteryHealthEstimator.estimateHealth(101, sessions, 5000).source
        )
        assertEquals(
            90,
            BatteryHealthEstimator.estimateHealth(101, sessions, 5000).healthPercent
        )
    }

    @Test
    fun `median helper handles odd and even lists`() {
        assertEquals(5.0, BatteryHealthEstimator.median(listOf(1.0, 5.0, 9.0)), 0.0)
        assertEquals(5.0, BatteryHealthEstimator.median(listOf(1.0, 4.0, 6.0, 9.0)), 0.0)
    }

    // -- wear ---------------------------------------------------------------

    @Test
    fun `wear is the capacity deficit the session implies`() {
        val wear = BatteryHealthEstimator.wearForSession(sessionWithCapacity(4500, 1_000L), 5000)
        assertEquals(500, wear?.first)
        assertEquals(10.0f, wear?.second)
    }

    @Test
    fun `wear is null without a design capacity or a valid session`() {
        assertNull(BatteryHealthEstimator.wearForSession(sessionWithCapacity(4500, 1_000L), null))
        assertNull(BatteryHealthEstimator.wearForSession(session(endFrac = 0.25f), 5000))
    }

    // -- design capacity resolution -----------------------------------------

    @Test
    fun `spec capacity wins over the user value`() {
        assertEquals(5000, DesignCapacityResolver.resolve(5000, 4500))
        assertEquals(4500, DesignCapacityResolver.resolve(null, 4500))
        assertEquals(4500, DesignCapacityResolver.resolve(0, 4500))
        assertEquals(null, DesignCapacityResolver.resolve(null, null))
    }

    @Test
    fun `invalid user capacity is treated as unknown`() {
        assertEquals(null, DesignCapacityResolver.resolve(null, 100))
        assertEquals(null, DesignCapacityResolver.resolve(null, 40_000))
        assertEquals(null, DesignCapacityResolver.resolve(null, -5000))
        assertTrue(DesignCapacityResolver.isValidUserCapacity(500))
        assertTrue(DesignCapacityResolver.isValidUserCapacity(30_000))
        assertFalse(DesignCapacityResolver.isValidUserCapacity(499))
        assertFalse(DesignCapacityResolver.isValidUserCapacity(null))
    }

    @Test
    fun `spec json parse finds a model and ignores unknown keys`() {
        val json = """
            [
              {"modelCode": "Pixel 8", "ipRating": "IP68", "marketingName": "Google Pixel 8",
               "officialRamOptionsGb": [8], "officialStorageOptionsGb": [128, 256],
               "chipset": "Google Tensor G3", "displayResolution": "2400 × 1080",
               "refreshRatesHz": [60, 120], "batteryCapacityMah": 4575,
               "cameraCount": 3, "hasNfc": true, "has5g": true},
              {"modelCode": "SM-S928B", "ipRating": "IP68", "marketingName": "Samsung Galaxy S24 Ultra",
               "officialRamOptionsGb": [12], "officialStorageOptionsGb": [256, 512, 1024],
               "chipset": "Snapdragon 8 Gen 3", "displayResolution": "3120 × 1440",
               "refreshRatesHz": [1, 120], "batteryCapacityMah": 5000,
               "cameraCount": 5, "hasNfc": true, "has5g": true}
            ]
        """.trimIndent()
        assertEquals(4575, DesignCapacityResolver.parseSpecCapacity(json, "Pixel 8"))
        assertEquals(5000, DesignCapacityResolver.parseSpecCapacity(json, "SM-S928B"))
        assertEquals(null, DesignCapacityResolver.parseSpecCapacity(json, "Pixel 9"))
        assertEquals(null, DesignCapacityResolver.parseSpecCapacity("not json", "Pixel 8"))
        assertEquals(null, DesignCapacityResolver.parseSpecCapacity("[]", "Pixel 8"))
    }
}
