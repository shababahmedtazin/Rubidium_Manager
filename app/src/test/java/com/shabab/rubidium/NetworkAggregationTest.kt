package com.shabab.rubidium

import com.shabab.rubidium.data.real.usage.NetworkAggregation
import com.shabab.rubidium.data.real.usage.NetworkBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkAggregationTest {

    companion object {
        const val MB: Long = 1024L * 1024L
        // 2026-12-05 16:30 Asia/Dhaka; day windows tested in UsageWindowsTest.
        const val NOW: Long = 1796466600000L
        const val DEC_5: Long = 1796407200000L
        const val DEC_4: Long = 1796320800000L
    }

    private val packagesForUid: (Int) -> List<String> = { uid ->
        when (uid) {
            1000 -> listOf("com.a", "com.b")
            1001 -> listOf("com.c")
            else -> emptyList()
        }
    }

    @Test
    fun sharedUidSplitsEvenlyWithRemainderToFirst() {
        val out = NetworkAggregation.aggregateByPackage(
            listOf(
                NetworkBucket(1000, 600L, 400L, DEC_5),
                NetworkBucket(1001, 100L, 0L, DEC_5)
            ),
            packagesForUid
        )
        assertEquals(500L, out["com.a"])
        assertEquals(500L, out["com.b"])
        assertEquals(100L, out["com.c"])
    }

    @Test
    fun remainderGoesToFirstPackage() {
        val out = NetworkAggregation.aggregateByPackage(
            listOf(NetworkBucket(1000, 101L, 0L, DEC_5)),
            packagesForUid
        )
        assertEquals(51L, out["com.a"])
        assertEquals(50L, out["com.b"])
    }

    @Test
    fun specialUidsAndUnknownUidsSkipped() {
        val out = NetworkAggregation.aggregateByPackage(
            listOf(
                NetworkBucket(NetworkAggregation.UID_REMOVED, 999L, 999L, DEC_5),
                NetworkBucket(NetworkAggregation.UID_TETHERING, 999L, 999L, DEC_5),
                NetworkBucket(9999, 999L, 999L, DEC_5)
            ),
            packagesForUid
        )
        assertTrue(out.isEmpty())
    }

    @Test
    fun dailySeriesLandsInRightDays() {
        val series = NetworkAggregation.dailyMbSeries(
            buckets = listOf(
                NetworkBucket(1001, MB, 0L, DEC_4 + 3_600_000L),
                NetworkBucket(1001, 2 * MB, 0L, DEC_5 + 3_600_000L),
                NetworkBucket(1001, 5 * MB, 0L, DEC_5 - 1L) // belongs to Dec 4
            ),
            days = 2,
            nowMs = NOW,
            zone = java.time.ZoneId.of("Asia/Dhaka")
        )
        assertEquals(listOf(6f, 2f), series)
    }

    @Test
    fun dailySeriesIgnoresOutOfRangeAndSplitsSharedUid() {
        val series = NetworkAggregation.dailyMbSeries(
            buckets = listOf(
                NetworkBucket(1000, 4 * MB, 0L, DEC_5 + 1_000L),
                NetworkBucket(1000, 9 * MB, 0L, DEC_4 - 86_400_000L) // out of range
            ),
            days = 1,
            nowMs = NOW,
            splitAcross = 2,
            zone = java.time.ZoneId.of("Asia/Dhaka")
        )
        assertEquals(listOf(2f), series)
    }
}
