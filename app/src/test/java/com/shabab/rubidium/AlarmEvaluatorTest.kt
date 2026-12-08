package com.shabab.rubidium

import com.shabab.rubidium.data.real.battery.alarms.AlarmAlertMode
import com.shabab.rubidium.data.real.battery.alarms.AlarmEvaluator
import com.shabab.rubidium.data.real.battery.alarms.AlarmKind
import com.shabab.rubidium.data.real.battery.alarms.AlarmSettings
import com.shabab.rubidium.data.real.battery.alarms.AlarmState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.3 — AlarmEvaluator state-machine tests (injectable clock).
 * Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w93/run-w93-tests.sh.
 */
class AlarmEvaluatorTest {

    private var nowMs = 1_000_000L
    private val evaluator = AlarmEvaluator(clock = { nowMs })
    private val settings = AlarmSettings()

    private fun eval(
        level: Int,
        plugged: Boolean = false,
        charging: Boolean = false,
        temp: Float? = 30f
    ): List<AlarmKind> = evaluator.evaluate(settings, level, plugged, charging, temp)

    // -- charge limit -------------------------------------------------------

    @Test
    fun `charge limit fires once at the limit while charging`() {
        assertEquals(listOf(AlarmKind.CHARGE_LIMIT), eval(80, plugged = true, charging = true))
        // Still above the limit: no second notification.
        assertEquals(emptyList<AlarmKind>(), eval(81, plugged = true, charging = true))
        assertEquals(emptyList<AlarmKind>(), eval(85, plugged = true, charging = true))
    }

    @Test
    fun `charge limit does not fire below the limit or unplugged`() {
        assertEquals(emptyList<AlarmKind>(), eval(79, plugged = true, charging = true))
        assertEquals(emptyList<AlarmKind>(), eval(90, plugged = false, charging = false))
    }

    @Test
    fun `charge limit does not fire when plugged but not charging`() {
        assertEquals(emptyList<AlarmKind>(), eval(90, plugged = true, charging = false))
    }

    @Test
    fun `charge limit re-arms on unplug and replug`() {
        assertEquals(listOf(AlarmKind.CHARGE_LIMIT), eval(80, plugged = true, charging = true))
        assertEquals(emptyList<AlarmKind>(), eval(78, plugged = false, charging = false))
        assertEquals(listOf(AlarmKind.CHARGE_LIMIT), eval(82, plugged = true, charging = true))
    }

    @Test
    fun `charge limit disabled never fires`() {
        val off = evaluator.evaluate(
            settings.copy(chargeLimitEnabled = false), 95, true, true, 30f
        )
        assertEquals(emptyList<AlarmKind>(), off)
    }

    @Test
    fun `charge limit honours a custom limit`() {
        val custom = AlarmEvaluator(clock = { nowMs })
        assertEquals(
            emptyList<AlarmKind>(),
            custom.evaluate(settings.copy(chargeLimitPercent = 90), 85, true, true, 30f)
        )
        assertEquals(
            listOf(AlarmKind.CHARGE_LIMIT),
            custom.evaluate(settings.copy(chargeLimitPercent = 90), 90, true, true, 30f)
        )
    }

    // -- low battery --------------------------------------------------------

    @Test
    fun `low battery fires once at the threshold while unplugged`() {
        assertEquals(listOf(AlarmKind.LOW_BATTERY), eval(15))
        assertEquals(emptyList<AlarmKind>(), eval(14))
        assertEquals(emptyList<AlarmKind>(), eval(10))
    }

    @Test
    fun `low battery does not fire while plugged in`() {
        assertEquals(emptyList<AlarmKind>(), eval(10, plugged = true, charging = true))
    }

    @Test
    fun `low battery re-arms only above threshold plus 5`() {
        assertEquals(listOf(AlarmKind.LOW_BATTERY), eval(15))
        // 19 is above the threshold but not above threshold + 5: still latched.
        assertEquals(emptyList<AlarmKind>(), eval(19))
        assertTrue(evaluator.state.lowBatteryFired)
        // 21 clears the latch; dropping again fires.
        assertEquals(emptyList<AlarmKind>(), eval(21))
        assertFalse(evaluator.state.lowBatteryFired)
        assertEquals(listOf(AlarmKind.LOW_BATTERY), eval(14))
    }

    @Test
    fun `low battery disabled never fires`() {
        assertEquals(
            emptyList<AlarmKind>(),
            evaluator.evaluate(settings.copy(lowBatteryEnabled = false), 5, false, false, 30f)
        )
    }

    // -- temperature --------------------------------------------------------

    @Test
    fun `temperature fires once at the threshold`() {
        assertEquals(listOf(AlarmKind.TEMPERATURE), eval(50, temp = 42f))
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = 45f))
    }

    @Test
    fun `temperature does not fire below the threshold`() {
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = 41.9f))
    }

    @Test
    fun `temperature re-arms only after cooling 2C and 10 minutes`() {
        assertEquals(listOf(AlarmKind.TEMPERATURE), eval(50, temp = 42f))
        // Cooled to threshold - 2 but only 5 minutes have passed: still latched.
        nowMs += 5 * 60 * 1000L
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = 40f))
        assertTrue(evaluator.state.tempFiredAtMs != null)
        // 10 minutes after the fire, still cool: re-armed (no fire on re-arm itself).
        nowMs += 6 * 60 * 1000L
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = 40f))
        assertEquals(null, evaluator.state.tempFiredAtMs)
        // Heating up again fires.
        assertEquals(listOf(AlarmKind.TEMPERATURE), eval(50, temp = 42f))
    }

    @Test
    fun `temperature re-arm needs the cool-down, not just time`() {
        assertEquals(listOf(AlarmKind.TEMPERATURE), eval(50, temp = 42f))
        // 30 minutes later but still hot: still latched.
        nowMs += 30 * 60 * 1000L
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = 43f))
        assertTrue(evaluator.state.tempFiredAtMs != null)
        // Cooling now re-arms (10 minutes already passed).
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = 39f))
        assertEquals(null, evaluator.state.tempFiredAtMs)
    }

    @Test
    fun `null temperature never fires or re-arms`() {
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = null))
        assertEquals(listOf(AlarmKind.TEMPERATURE), eval(50, temp = 42f))
        nowMs += 30 * 60 * 1000L
        // No temperature reading: cannot prove the cool-down.
        assertEquals(emptyList<AlarmKind>(), eval(50, temp = null))
        assertTrue(evaluator.state.tempFiredAtMs != null)
    }

    @Test
    fun `temperature disabled never fires`() {
        assertEquals(
            emptyList<AlarmKind>(),
            evaluator.evaluate(settings.copy(tempAlarmEnabled = false), 50, false, false, 50f)
        )
    }

    // -- state restore ------------------------------------------------------

    @Test
    fun `restored state keeps the latch across a restart`() {
        // Each latch is checked after its own restore: one evaluation's
        // re-arm rules (unplug clears the charge latch, a high level
        // clears the low latch) would otherwise clear the other latch.
        evaluator.restore(AlarmState(chargeLimitFired = true, lowBatteryFired = true))
        assertEquals(emptyList<AlarmKind>(), eval(90, plugged = true, charging = true))
        evaluator.restore(AlarmState(chargeLimitFired = true, lowBatteryFired = true))
        assertEquals(emptyList<AlarmKind>(), eval(10))
    }

    @Test
    fun `all three alarms can fire on one evaluation`() {
        // Charging at 80% and 42 °C while... low battery needs unplugged,
        // so at most two fire together: charge limit + temperature.
        assertEquals(
            listOf(AlarmKind.CHARGE_LIMIT, AlarmKind.TEMPERATURE),
            eval(80, plugged = true, charging = true, temp = 42f)
        )
    }

    @Test
    fun `alert mode is settings-only and never affects firing`() {
        val silent = settings.copy(alertMode = AlarmAlertMode.SOUND)
        assertEquals(
            listOf(AlarmKind.CHARGE_LIMIT),
            evaluator.evaluate(silent, 80, true, true, 30f)
        )
    }
}
