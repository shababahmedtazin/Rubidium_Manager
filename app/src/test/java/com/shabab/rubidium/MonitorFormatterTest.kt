package com.shabab.rubidium

import com.shabab.rubidium.data.model.BatteryStatsSnapshot
import com.shabab.rubidium.data.model.BatteryStatsWindow
import com.shabab.rubidium.data.model.BatteryWindowStats
import com.shabab.rubidium.data.real.BatteryReading
import com.shabab.rubidium.data.real.battery.monitor.MonitorFormatter
import com.shabab.rubidium.data.real.battery.monitor.MonitorIconMode
import com.shabab.rubidium.data.real.battery.monitor.MonitorLineKey
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefs
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W9.2 — MonitorFormatter + MonitorPrefs parsing unit tests.
 * Run on the PC via Gradle, or on this VM via
 * ~/workspace/rb-w9-check/w92/run-w92-tests.sh.
 */
class MonitorFormatterTest {

    private fun reading(
        level: Int = 82,
        charging: Boolean = false,
        currentUa: Int? = -420_000,
        tempC: Float? = 31.4f,
        voltageMv: Int = 3800
    ) = BatteryReading(
        levelPercent = level,
        isCharging = charging,
        status = 3,
        plugged = 0,
        tempC = tempC,
        voltageMv = voltageMv,
        technology = "Li-ion",
        health = 2,
        currentNowUa = currentUa,
        chargeCounterUah = null,
        designCapacityMah = null,
        fullCapacityMah = null,
        cycleCount = null
    )

    private fun window(
        activeDrain: Float = 6.2f,
        idleDrain: Float = 0.4f,
        screenOnMin: Int = 134,
        screenOffMin: Int = 400,
        awakeMin: Int = 48,
        deepSleepMin: Int = 352,
        agoLabel: String = "5h ago",
        fromPercent: Int = 22,
        toPercent: Int = 100
    ) = BatteryWindowStats(
        window = BatteryStatsWindow.SINCE_UNPLUGGED,
        activeDrainPerHour = activeDrain,
        idleDrainPerHour = idleDrain,
        screenOnMinutes = screenOnMin,
        screenOffMinutes = screenOffMin,
        awakeMinutes = awakeMin,
        deepSleepMinutes = deepSleepMin,
        heldAwakeMinutes = awakeMin,
        lastChargedAgoLabel = agoLabel,
        lastChargeFromPercent = fromPercent,
        lastChargeToPercent = toPercent,
        lastChargeSpeedWatts = 15f,
        overnightDrainPercent = 4f,
        overnightWindowHours = 7
    )

    private fun snapshot(
        unplugged: BatteryWindowStats? = window(),
        fullCharge: BatteryWindowStats? = null
    ): BatteryStatsSnapshot {
        val windows = linkedMapOf<BatteryStatsWindow, BatteryWindowStats>()
        unplugged?.let { windows[BatteryStatsWindow.SINCE_UNPLUGGED] = it }
        fullCharge?.let { windows[BatteryStatsWindow.SINCE_FULL_CHARGE] = it }
        return BatteryStatsSnapshot(
            currentLevelPercent = 82,
            isCharging = false,
            statusSummary = "Discharging",
            windows = windows,
            history24h = emptyList()
        )
    }

    private fun prefs(
        order: List<String> = MonitorLineKey.ALL,
        enabled: Set<String> = MonitorLineKey.ALL.toSet(),
        intervalSec: Int = 60,
        iconMode: MonitorIconMode = MonitorIconMode.LEVEL
    ) = MonitorPrefs(
        lineOrder = order,
        enabledLines = enabled,
        intervalSec = intervalSec,
        iconMode = iconMode,
        showOnLock = true,
        startOnBoot = false
    )

    private fun format(
        snap: BatteryStatsSnapshot? = snapshot(),
        read: BatteryReading = reading(),
        chargeMs: Long? = null,
        p: MonitorPrefs = prefs()
    ) = MonitorFormatter.format(snap, read, chargeMs, p)

    // ------------------------------------------------------------ collapsed

    @Test
    fun `collapsed line uses user order and the prompt example`() {
        val p = prefs(
            order = listOf(
                MonitorLineKey.ACTIVE_DRAIN,
                MonitorLineKey.IDLE_DRAIN,
                MonitorLineKey.SCREEN_ON
            ),
            enabled = setOf(
                MonitorLineKey.ACTIVE_DRAIN,
                MonitorLineKey.IDLE_DRAIN,
                MonitorLineKey.SCREEN_ON
            )
        )
        val model = format(p = p)
        assertEquals(
            "Active −6.2 %/h · Idle −0.4 %/h · Screen on 2h 14m",
            model.collapsedLine
        )
    }

    @Test
    fun `collapsed line respects a reordered list`() {
        val p = prefs(
            order = listOf(
                MonitorLineKey.SCREEN_ON,
                MonitorLineKey.ACTIVE_DRAIN,
                MonitorLineKey.IDLE_DRAIN
            ),
            enabled = setOf(
                MonitorLineKey.SCREEN_ON,
                MonitorLineKey.ACTIVE_DRAIN,
                MonitorLineKey.IDLE_DRAIN
            )
        )
        val model = format(p = p)
        assertEquals(
            "Screen on 2h 14m · Active −6.2 %/h · Idle −0.4 %/h",
            model.collapsedLine
        )
    }

    @Test
    fun `collapsed line trims to about 60 chars at a separator boundary`() {
        val model = format()
        assertTrue(model.collapsedLine.length <= MonitorFormatter.COLLAPSED_MAX_CHARS)
        // Every fragment is a whole "Label value" — no cut mid-fragment.
        assertFalse(model.collapsedLine.endsWith("·"))
        assertFalse(model.collapsedLine.endsWith(" "))
        // With all lines enabled the first ones win, in user order.
        assertTrue(model.collapsedLine.startsWith("Active −6.2 %/h"))
    }

    @Test
    fun `collapsed line falls back to Battery level when nothing has a value`() {
        val model = format(snap = null, read = reading(currentUa = null, tempC = null))
        assertEquals("Battery 82%", model.collapsedLine)
    }

    // ------------------------------------------------------------ missing data

    @Test
    fun `missing snapshot shows em-dashes never zeros`() {
        val model = format(snap = null, read = reading(currentUa = null, tempC = null))
        assertTrue(model.expandedLines.isNotEmpty())
        for (line in model.expandedLines) {
            assertEquals(MonitorFormatter.MISSING, line.expandedValue)
        }
        assertFalse(model.collapsedLine.contains("0.0"))
        assertFalse(model.collapsedLine.contains("0%"))
    }

    @Test
    fun `zero drain is missing not zero`() {
        val snap = snapshot(unplugged = window(activeDrain = 0f, idleDrain = 0f))
        val p = prefs(
            enabled = setOf(MonitorLineKey.ACTIVE_DRAIN, MonitorLineKey.IDLE_DRAIN)
        )
        val model = format(snap = snap, p = p)
        assertEquals(MonitorFormatter.MISSING, model.expandedLines[0].expandedValue)
        assertEquals(MonitorFormatter.MISSING, model.expandedLines[1].expandedValue)
        assertEquals("Battery 82%", model.collapsedLine)
    }

    @Test
    fun `missing current and temperature are em-dashes`() {
        val model = format(read = reading(currentUa = null, tempC = null))
        val byKey = model.expandedLines.associateBy { it.key }
        assertEquals(
            MonitorFormatter.MISSING,
            byKey.getValue(MonitorLineKey.CURRENT_AND_POWER).expandedValue
        )
        assertEquals(
            MonitorFormatter.MISSING,
            byKey.getValue(MonitorLineKey.TEMPERATURE).expandedValue
        )
    }

    // ------------------------------------------------------------ expanded rows

    @Test
    fun `expanded rows follow user order and only enabled lines`() {
        val p = prefs(
            order = listOf(
                MonitorLineKey.TEMPERATURE,
                MonitorLineKey.SCREEN_ON,
                MonitorLineKey.ACTIVE_DRAIN
            ),
            enabled = setOf(MonitorLineKey.TEMPERATURE, MonitorLineKey.SCREEN_ON)
        )
        val model = format(p = p)
        assertEquals(
            listOf(MonitorLineKey.TEMPERATURE, MonitorLineKey.SCREEN_ON),
            model.expandedLines.map { it.key }
        )
        assertEquals("Temperature", model.expandedLines[0].label)
        assertEquals("31.4 °C", model.expandedLines[0].expandedValue)
        assertEquals("2h 14m", model.expandedLines[1].expandedValue)
    }

    @Test
    fun `deep sleep row shows percent of screen off`() {
        val model = format()
        val row = model.expandedLines.first { it.key == MonitorLineKey.DEEP_SLEEP }
        assertEquals("5h 52m (88%)", row.expandedValue)
    }

    @Test
    fun `last charged row uses the session summary`() {
        val model = format()
        val row = model.expandedLines.first { it.key == MonitorLineKey.LAST_CHARGED }
        assertEquals("5h ago · 22% to 100%", row.expandedValue)
        assertEquals("Charged 5h ago", row.compactText)
    }

    @Test
    fun `last charged is missing without a session`() {
        val snap = snapshot(
            unplugged = window(agoLabel = "No charge recorded yet", fromPercent = 0)
        )
        val model = format(snap = snap)
        val row = model.expandedLines.first { it.key == MonitorLineKey.LAST_CHARGED }
        assertEquals(MonitorFormatter.MISSING, row.expandedValue)
    }

    @Test
    fun `current and power shows signed current and positive watts`() {
        val model = format()
        val row = model.expandedLines.first { it.key == MonitorLineKey.CURRENT_AND_POWER }
        assertEquals("−420 mA · 1.6 W", row.expandedValue)
    }

    @Test
    fun `current without voltage shows current only`() {
        val model = format(read = reading(voltageMv = -1))
        val row = model.expandedLines.first { it.key == MonitorLineKey.CURRENT_AND_POWER }
        assertEquals("−420 mA", row.expandedValue)
    }

    // ------------------------------------------------------------ time to full

    @Test
    fun `time to full uses computeChargeTimeRemaining while charging`() {
        val model = format(
            read = reading(charging = true),
            chargeMs = 48L * 60_000L
        )
        val row = model.expandedLines.first { it.key == MonitorLineKey.TIME_TO_FULL }
        assertEquals("48m remaining", row.expandedValue)
        assertEquals("Full in 48m", row.compactText)
    }

    @Test
    fun `time to full is missing when not charging`() {
        val model = format(read = reading(charging = false), chargeMs = 48L * 60_000L)
        val row = model.expandedLines.first { it.key == MonitorLineKey.TIME_TO_FULL }
        assertEquals(MonitorFormatter.MISSING, row.expandedValue)
    }

    @Test
    fun `time to full is missing when the platform cannot estimate`() {
        val model = format(read = reading(charging = true), chargeMs = -1L)
        val row = model.expandedLines.first { it.key == MonitorLineKey.TIME_TO_FULL }
        assertEquals(MonitorFormatter.MISSING, row.expandedValue)
        val nullModel = format(read = reading(charging = true), chargeMs = null)
        val nullRow =
            nullModel.expandedLines.first { it.key == MonitorLineKey.TIME_TO_FULL }
        assertEquals(MonitorFormatter.MISSING, nullRow.expandedValue)
    }

    // ------------------------------------------------------------ window choice

    @Test
    fun `since-unplugged window wins over since-full-charge`() {
        val full = window(activeDrain = 1.1f).copy(window = BatteryStatsWindow.SINCE_FULL_CHARGE)
        val model = format(snap = snapshot(fullCharge = full))
        val row = model.expandedLines.first { it.key == MonitorLineKey.ACTIVE_DRAIN }
        assertEquals("−6.2 %/h", row.expandedValue)
    }

    @Test
    fun `since-full-charge is used when unplugged is absent`() {
        val full = window(activeDrain = 1.1f).copy(window = BatteryStatsWindow.SINCE_FULL_CHARGE)
        val model = format(snap = snapshot(unplugged = null, fullCharge = full))
        val row = model.expandedLines.first { it.key == MonitorLineKey.ACTIVE_DRAIN }
        assertEquals("−1.1 %/h", row.expandedValue)
    }

    // ------------------------------------------------------------ icon text

    @Test
    fun `icon text level`() {
        assertEquals("82", MonitorFormatter.iconTextFor(MonitorIconMode.LEVEL, reading()))
        assertEquals(
            MonitorFormatter.MISSING,
            MonitorFormatter.iconTextFor(MonitorIconMode.LEVEL, reading(level = -1))
        )
    }

    @Test
    fun `icon text current`() {
        assertEquals(
            "−640",
            MonitorFormatter.iconTextFor(
                MonitorIconMode.CURRENT, reading(currentUa = -640_000)
            )
        )
        assertEquals(
            MonitorFormatter.MISSING,
            MonitorFormatter.iconTextFor(MonitorIconMode.CURRENT, reading(currentUa = null))
        )
    }

    @Test
    fun `icon text temperature`() {
        assertEquals(
            "38°",
            MonitorFormatter.iconTextFor(
                MonitorIconMode.TEMPERATURE, reading(tempC = 38.4f)
            )
        )
        assertEquals(
            MonitorFormatter.MISSING,
            MonitorFormatter.iconTextFor(MonitorIconMode.TEMPERATURE, reading(tempC = null))
        )
    }

    @Test
    fun `icon text power`() {
        // >= 10 W: no decimal; < 10 W: one decimal; discharging: magnitude.
        assertEquals(
            "18W",
            MonitorFormatter.iconTextFor(
                MonitorIconMode.POWER, reading(currentUa = -4_800_000, voltageMv = 3800)
            )
        )
        assertEquals(
            "1.6W",
            MonitorFormatter.iconTextFor(MonitorIconMode.POWER, reading())
        )
        assertEquals(
            MonitorFormatter.MISSING,
            MonitorFormatter.iconTextFor(MonitorIconMode.POWER, reading(currentUa = null))
        )
    }

    // ------------------------------------------------------------ durations

    @Test
    fun `duration formatting`() {
        assertEquals("2h 14m", MonitorFormatter.formatDurationMinutes(134))
        assertEquals("45m", MonitorFormatter.formatDurationMinutes(45))
        assertEquals("0m", MonitorFormatter.formatDurationMinutes(0))
        assertEquals("1h 5m", MonitorFormatter.formatDurationMillis(65L * 60_000L))
    }

    // ------------------------------------------------------------ update policy

    @Test
    fun `screen on updates every interval`() {
        // First update (no previous one) always goes out.
        assertTrue(
            MonitorFormatter.shouldUpdateNow(
                screenOn = true, nowMs = 10_000L, lastUpdateMs = 0L,
                intervalSec = 30, isBatteryEvent = false
            )
        )
        assertFalse(
            MonitorFormatter.shouldUpdateNow(
                screenOn = true, nowMs = 129_999L, lastUpdateMs = 100_000L,
                intervalSec = 30, isBatteryEvent = false
            )
        )
        assertTrue(
            MonitorFormatter.shouldUpdateNow(
                screenOn = true, nowMs = 130_000L, lastUpdateMs = 100_000L,
                intervalSec = 30, isBatteryEvent = false
            )
        )
        // A longer interval waits longer.
        assertFalse(
            MonitorFormatter.shouldUpdateNow(
                screenOn = true, nowMs = 160_000L, lastUpdateMs = 100_000L,
                intervalSec = 300, isBatteryEvent = false
            )
        )
    }

    @Test
    fun `screen off updates only on battery events at most every 5 min`() {
        // Non-event tick, even long after the last update: no.
        assertFalse(
            MonitorFormatter.shouldUpdateNow(
                screenOn = false, nowMs = 700_000L, lastUpdateMs = 100_000L,
                intervalSec = 30, isBatteryEvent = false
            )
        )
        // Battery event before 5 min: no.
        assertFalse(
            MonitorFormatter.shouldUpdateNow(
                screenOn = false, nowMs = 399_999L, lastUpdateMs = 100_000L,
                intervalSec = 30, isBatteryEvent = true
            )
        )
        // Battery event at 5 min: yes.
        assertTrue(
            MonitorFormatter.shouldUpdateNow(
                screenOn = false, nowMs = 400_000L, lastUpdateMs = 100_000L,
                intervalSec = 30, isBatteryEvent = true
            )
        )
    }

    @Test
    fun `clock moving backwards never stalls updates`() {
        assertTrue(
            MonitorFormatter.shouldUpdateNow(
                screenOn = true, nowMs = 1_000L, lastUpdateMs = 60_000L,
                intervalSec = 300, isBatteryEvent = false
            )
        )
    }

    // ------------------------------------------------------------ boot decision

    @Test
    fun `boot decision needs monitor on and start on boot`() {
        assertTrue(MonitorFormatter.shouldStartOnBoot(true, true))
        assertFalse(MonitorFormatter.shouldStartOnBoot(true, false))
        assertFalse(MonitorFormatter.shouldStartOnBoot(false, true))
        assertFalse(MonitorFormatter.shouldStartOnBoot(false, false))
    }

    // ------------------------------------------------------------ prefs parsing

    @Test
    fun `parseLineOrder defaults appends missing and drops unknown`() {
        assertEquals(MonitorLineKey.ALL, MonitorPrefsStore.parseLineOrder(null))
        assertEquals(
            listOf(MonitorLineKey.SCREEN_ON, MonitorLineKey.ACTIVE_DRAIN) +
                (MonitorLineKey.ALL - setOf(
                    MonitorLineKey.SCREEN_ON, MonitorLineKey.ACTIVE_DRAIN
                )),
            MonitorPrefsStore.parseLineOrder("screen_on,active_drain")
        )
        // Unknown keys dropped, duplicates deduped, missing keys appended.
        val parsed = MonitorPrefsStore.parseLineOrder("bogus,screen_on,screen_on")
        assertEquals(MonitorLineKey.SCREEN_ON, parsed[0])
        assertEquals(MonitorLineKey.ALL.size, parsed.size)
        assertEquals(MonitorLineKey.ALL.toSet(), parsed.toSet())
    }

    @Test
    fun `parseEnabledLines defaults only when never set`() {
        assertEquals(
            MonitorLineKey.DEFAULT_ENABLED,
            MonitorPrefsStore.parseEnabledLines(null)
        )
        // Present-but-empty is the user's all-off choice, not the default.
        assertEquals(emptySet<String>(), MonitorPrefsStore.parseEnabledLines(""))
        assertEquals(
            setOf(MonitorLineKey.SCREEN_ON),
            MonitorPrefsStore.parseEnabledLines("screen_on,bogus")
        )
    }
}
