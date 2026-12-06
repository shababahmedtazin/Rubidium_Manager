package com.shabab.rubidium

import com.shabab.rubidium.data.real.usage.UsageWindows
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageWindowsTest {

    companion object {
        // Asia/Dhaka, 2026-12-05 16:30 +06 (a Saturday).
        val ZONE: ZoneId = ZoneId.of("Asia/Dhaka")
        const val NOW: Long = 1796466600000L
        const val DEC_5: Long = 1796407200000L
        const val DEC_4: Long = 1796320800000L
        const val DEC_3: Long = 1796234400000L
        const val DEC_6: Long = 1796493600000L
        const val DEC_4_10AM: Long = 1796356800000L
    }

    @Test
    fun todayStartIsLocalMidnight() {
        assertEquals(DEC_5, UsageWindows.todayStart(NOW, ZONE))
        assertEquals(DEC_5, UsageWindows.dayStart(NOW, ZONE))
        assertEquals(DEC_4, UsageWindows.dayStart(DEC_4_10AM, ZONE))
    }

    @Test
    fun dayWindowsOldestFirst() {
        val windows = UsageWindows.dayWindows(3, NOW, ZONE)
        assertEquals(3, windows.size)
        assertEquals(DEC_3 to DEC_4, windows[0])
        assertEquals(DEC_4 to DEC_5, windows[1])
        assertEquals(DEC_5 to DEC_6, windows[2])
    }

    @Test
    fun dayIndexFindsDay() {
        assertEquals(1, UsageWindows.dayIndex(DEC_4_10AM, 3, NOW, ZONE))
        assertEquals(2, UsageWindows.dayIndex(NOW, 3, NOW, ZONE))
        assertEquals(0, UsageWindows.dayIndex(DEC_3, 3, NOW, ZONE))
        assertEquals(-1, UsageWindows.dayIndex(DEC_3 - 1, 3, NOW, ZONE))
    }

    @Test
    fun dayLabelIsWeekdayShort() {
        assertEquals("Sat", UsageWindows.dayLabel(DEC_5, ZONE))
        assertEquals("Fri", UsageWindows.dayLabel(DEC_4, ZONE))
    }
}
