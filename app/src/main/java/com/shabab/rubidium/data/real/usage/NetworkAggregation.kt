package com.shabab.rubidium.data.real.usage

import java.time.ZoneId

/**
 * W7.3 — NetworkStats bucket aggregation.
 *
 * Pure: the caller reads NetworkStats.Bucket rows into [NetworkBucket];
 * the maths (uid → package split, day bucketing) is unit-tested here.
 *
 * - Summary: buckets are summed per package. A shared UID's bytes are
 *   split evenly across its packages (remainder goes to the first package
 *   so totals stay exact). UID_REMOVED (-4) and UID_TETHERING (-5) are
 *   not apps and are skipped.
 * - Daily series: each bucket lands in the day window its start time
 *   falls in (local midnight alignment); bytes → MB.
 */
data class NetworkBucket(
    val uid: Int,
    val rxBytes: Long,
    val txBytes: Long,
    val startTimeMs: Long
)

object NetworkAggregation {

    const val UID_REMOVED: Int = -4
    const val UID_TETHERING: Int = -5

    private const val BYTES_PER_MB: Float = 1024f * 1024f

    /** Total bytes (rx + tx) per package from summary buckets. */
    fun aggregateByPackage(
        buckets: List<NetworkBucket>,
        packagesForUid: (Int) -> List<String>
    ): Map<String, Long> {
        val totals = mutableMapOf<String, Long>()
        for (bucket in buckets) {
            if (bucket.uid == UID_REMOVED || bucket.uid == UID_TETHERING) continue
            val packages = packagesForUid(bucket.uid)
            if (packages.isEmpty()) continue
            val total = (bucket.rxBytes + bucket.txBytes).coerceAtLeast(0L)
            val share = total / packages.size
            val remainder = total % packages.size
            packages.forEachIndexed { idx, pkg ->
                val add = share + if (idx == 0) remainder else 0L
                totals[pkg] = (totals[pkg] ?: 0L) + add
            }
        }
        return totals
    }

    /**
     * Daily MB series (oldest → newest) for one package from its detail
     * buckets. [splitAcross] divides shared-UID bytes across the UID's
     * packages. Buckets outside the [days] windows are ignored.
     */
    fun dailyMbSeries(
        buckets: List<NetworkBucket>,
        days: Int,
        nowMs: Long,
        splitAcross: Int = 1,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Float> {
        val windows = UsageWindows.dayWindows(days, nowMs, zone)
        val perDay = LongArray(days)
        val split = splitAcross.coerceAtLeast(1)
        for (bucket in buckets) {
            val idx = windows.indexOfFirst { (start, end) ->
                bucket.startTimeMs in start until end
            }
            if (idx < 0) continue
            perDay[idx] += (bucket.rxBytes + bucket.txBytes).coerceAtLeast(0L) / split
        }
        return perDay.map { it.toFloat() / BYTES_PER_MB }
    }
}
