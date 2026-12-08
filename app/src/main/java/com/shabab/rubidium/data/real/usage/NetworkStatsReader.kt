package com.shabab.rubidium.data.real.usage

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log

/**
 * W7.3 — NetworkStatsManager reads.
 *
 * - Today: querySummary per network type, aggregated per package
 *   (shared UIDs split evenly).
 * - 30-day series: queryDetailsForUid per package, bucketed into local
 *   days.
 * - Mobile: the null-subscriber query is tried first (works on many
 *   phones for the default subscription). When it throws or comes back
 *   empty while a SIM is active, a real subscriber id is tried; reading
 *   that id needs READ_PHONE_STATE, which Rubidium does not hold, so a
 *   SecurityException there means mobile is Limited — the UI says so
 *   instead of showing zeros. With no SIM at all, mobile is simply empty,
 *   not Limited.
 *
 * Every query is guarded: RemoteException / SecurityException / empty
 * results degrade to empty data, never a crash.
 */
class NetworkStatsReader(context: Context, private val pm: PackageManager) {

    private val appContext = context.applicationContext
    private val networkStatsManager =
        appContext.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager

    data class TodayTotals(
        val wifiBytes: Map<String, Long>,
        val mobileBytes: Map<String, Long>,
        val mobileLimited: Boolean
    )

    enum class SubscriptionCheck { HAS_SIM, NO_SIM, UNKNOWN }

    /**
     * W9.4 — device totals (rx + tx) for a window. [mobileLimited] is
     * true when Android hides the mobile totals on this phone (the
     * null-subscriber query came back empty with a SIM active and the
     * real subscriber id is unreadable); [mobileBytes] is then 0 and
     * must never be shown as a real total.
     */
    data class DeviceTotals(
        val wifiBytes: Long,
        val mobileBytes: Long,
        val mobileLimited: Boolean
    )

    /** Per-package bytes (rx + tx) for today. */
    fun todayTotals(nowMs: Long = System.currentTimeMillis()): TodayTotals {
        val start = UsageWindows.todayStart(nowMs)
        val wifi = querySummary(ConnectivityManager.TYPE_WIFI, null, start, nowMs)
        val (mobile, limited) = queryMobileSummary(start, nowMs)
        return TodayTotals(wifi, mobile, limited)
    }

    /**
     * W9.4 — device totals for [startMs, endMs). Uses the framework's
     * own device roll-up, `querySummaryForDevice` (one [NetworkStats.Bucket]
     * per network type, verified against android-36 with javap), not a
     * manual sum of the per-UID buckets — the framework's total is
     * authoritative and the per-UID sum would have to guess about
     * tethering / removed-UID buckets. Null only when the Wi-Fi query
     * itself throws (usage access missing, service error): a failed
     * read is unknown, not zero.
     */
    fun deviceTotals(startMs: Long, endMs: Long): DeviceTotals? {
        val wifiBucket = queryDeviceBucket(ConnectivityManager.TYPE_WIFI, null, startMs, endMs)
            ?: return null
        val wifi = (wifiBucket.rxBytes + wifiBucket.txBytes).coerceAtLeast(0L)
        val (mobile, limited) = queryMobileDeviceTotal(startMs, endMs)
        return DeviceTotals(wifi, mobile, limited)
    }

    /** One device-roll-up bucket, or null when the query throws. */
    private fun queryDeviceBucket(
        type: Int,
        subscriberId: String?,
        start: Long,
        end: Long
    ): NetworkStats.Bucket? = runCatching {
        networkStatsManager.querySummaryForDevice(type, subscriberId, start, end)
    }.onFailure { Log.w(TAG, "querySummaryForDevice type=$type failed", it) }.getOrNull()

    /**
     * W9.4 — mobile device total with the W7.3 fallback, adapted to
     * the single-bucket API: a 0-byte bucket is ambiguous (genuinely
     * no use, or hidden), so with a SIM active the real subscriber id
     * is tried before the result is trusted; when that id is
     * unreadable the mobile side is Limited.
     */
    private fun queryMobileDeviceTotal(start: Long, end: Long): Pair<Long, Boolean> {
        val nullBucket = queryDeviceBucket(ConnectivityManager.TYPE_MOBILE, null, start, end)
        if (nullBucket != null) {
            val bytes = (nullBucket.rxBytes + nullBucket.txBytes).coerceAtLeast(0L)
            if (bytes > 0L) return bytes to false
            // 0 could mean genuinely no mobile use — only fall back
            // when a SIM is actually active.
            when (checkSubscriptions()) {
                SubscriptionCheck.NO_SIM -> return 0L to false
                SubscriptionCheck.UNKNOWN -> return 0L to true
                SubscriptionCheck.HAS_SIM -> { /* fall through to the real id */ }
            }
        }
        val subscriberId = realMobileSubscriberId()
            ?: return 0L to true
        val real = queryDeviceBucket(ConnectivityManager.TYPE_MOBILE, subscriberId, start, end)
            ?: return 0L to false
        return (real.rxBytes + real.txBytes).coerceAtLeast(0L) to false
    }

    /** 30-day daily MB series (Wi-Fi, Mobile) for one package. */
    fun dailySeriesForPackage(
        packageName: String,
        uid: Int,
        days: Int = 30,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<List<Float>, List<Float>> {
        val split = packagesForUid(uid).size.coerceAtLeast(1)
        val start = UsageWindows.dayWindows(days, nowMs).first().first
        val wifiBuckets = queryDetails(ConnectivityManager.TYPE_WIFI, null, start, nowMs, uid)
        val wifi = NetworkAggregation.dailyMbSeries(wifiBuckets, days, nowMs, split)
        val mobileBuckets = queryMobileDetails(start, nowMs, uid)
        val mobile = NetworkAggregation.dailyMbSeries(mobileBuckets, days, nowMs, split)
        return wifi to mobile
    }

    fun packagesForUid(uid: Int): List<String> =
        runCatching { pm.getPackagesForUid(uid)?.toList().orEmpty() }.getOrDefault(emptyList())

    private fun querySummary(
        type: Int,
        subscriberId: String?,
        start: Long,
        end: Long
    ): Map<String, Long> {
        val buckets = querySummaryBuckets(type, subscriberId, start, end).orEmpty()
        return NetworkAggregation.aggregateByPackage(buckets, ::packagesForUid)
    }

    /**
     * Raw summary buckets, or null when the query throws. (The
     * per-package [querySummary] maps a failure to empty; device
     * totals need to tell failure apart from a genuine zero.)
     */
    private fun querySummaryBuckets(
        type: Int,
        subscriberId: String?,
        start: Long,
        end: Long
    ): List<NetworkBucket>? = runCatching {
        networkStatsManager.querySummary(type, subscriberId, start, end).use { readBuckets(it) }
    }.onFailure { Log.w(TAG, "querySummary type=$type failed", it) }.getOrNull()

    private fun queryMobileSummary(start: Long, end: Long): Pair<Map<String, Long>, Boolean> {
        val (buckets, limited) = queryMobileBuckets(start, end)
        return NetworkAggregation.aggregateByPackage(buckets, ::packagesForUid) to limited
    }

    /**
     * W7.3 mobile fallback at bucket level for the per-package
     * [queryMobileSummary]: try the null-subscriber query first; when
     * it comes back empty while a SIM is active, retry with the real
     * subscriber id; when that id is unreadable the mobile side is
     * Limited. (The W9.4 device totals use the single-bucket
     * [queryMobileDeviceTotal] instead.)
     */
    private fun queryMobileBuckets(start: Long, end: Long): Pair<List<NetworkBucket>, Boolean> {
        val nullResult = querySummaryBuckets(ConnectivityManager.TYPE_MOBILE, null, start, end)
        if (nullResult != null) {
            if (nullResult.isNotEmpty()) {
                return nullResult to false
            }
            // Empty could mean genuinely no mobile use — only fall back
            // when a SIM is actually active.
            when (checkSubscriptions()) {
                SubscriptionCheck.NO_SIM -> return emptyList<NetworkBucket>() to false
                SubscriptionCheck.UNKNOWN -> return emptyList<NetworkBucket>() to true
                SubscriptionCheck.HAS_SIM -> { /* fall through to the real id */ }
            }
        }
        val subscriberId = realMobileSubscriberId()
            ?: return emptyList<NetworkBucket>() to true
        val real = querySummaryBuckets(ConnectivityManager.TYPE_MOBILE, subscriberId, start, end)
            .orEmpty()
        return real to false
    }

    private fun queryDetails(
        type: Int,
        subscriberId: String?,
        start: Long,
        end: Long,
        uid: Int
    ): List<NetworkBucket> = runCatching {
        networkStatsManager.queryDetailsForUid(type, subscriberId, start, end, uid)
            .use { readBuckets(it) }
    }.onFailure { Log.w(TAG, "queryDetailsForUid type=$type uid=$uid failed", it) }
        .getOrDefault(emptyList())

    private fun queryMobileDetails(start: Long, end: Long, uid: Int): List<NetworkBucket> {
        val nullResult = runCatching {
            networkStatsManager.queryDetailsForUid(
                ConnectivityManager.TYPE_MOBILE, null, start, end, uid
            ).use { readBuckets(it) }
        }
        if (nullResult.isSuccess && nullResult.getOrDefault(emptyList()).isNotEmpty()) {
            return nullResult.getOrDefault(emptyList())
        }
        if (checkSubscriptions() != SubscriptionCheck.HAS_SIM) return emptyList()
        val subscriberId = realMobileSubscriberId() ?: return emptyList()
        return runCatching {
            networkStatsManager.queryDetailsForUid(
                ConnectivityManager.TYPE_MOBILE, subscriberId, start, end, uid
            ).use { readBuckets(it) }
        }.getOrDefault(emptyList())
    }

    private fun checkSubscriptions(): SubscriptionCheck = runCatching {
        val sm = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
        val list = sm.activeSubscriptionInfoList
        if (list.isNullOrEmpty()) SubscriptionCheck.NO_SIM else SubscriptionCheck.HAS_SIM
    }.onFailure { Log.w(TAG, "subscription list unreadable", it) }
        .getOrDefault(SubscriptionCheck.UNKNOWN)

    /** Real subscriber id for the first active subscription; null when it cannot be read. */
    private fun realMobileSubscriberId(): String? = runCatching {
        val sm = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
        val sub = sm.activeSubscriptionInfoList?.firstOrNull() ?: return null
        val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        tm.createForSubscriptionId(sub.subscriptionId).subscriberId
    }.onFailure { Log.w(TAG, "subscriber id unreadable", it) }.getOrNull()

    private fun readBuckets(stats: NetworkStats): List<NetworkBucket> {
        val out = mutableListOf<NetworkBucket>()
        val bucket = NetworkStats.Bucket()
        while (stats.hasNextBucket()) {
            stats.getNextBucket(bucket)
            out += NetworkBucket(bucket.uid, bucket.rxBytes, bucket.txBytes, bucket.startTimeStamp)
        }
        return out
    }

    companion object {
        private const val TAG = "NetworkStatsReader"
    }
}
