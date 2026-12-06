package com.shabab.rubidium.data.real.usage

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.shabab.rubidium.data.model.AppRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * W7.3 — usage-data enrichment for AppRecords.
 *
 * One Mutex guards every heavy usage query so only one runs at a time
 * (prompt item 7); all work is on IO and cancellable via coroutine
 * cancellation. Nothing here invents numbers: every field comes from
 * UsageStatsManager / NetworkStatsManager / StorageStatsManager, and a
 * field the OS won't give stays 0 / empty.
 *
 * Battery is an estimate and is labelled as such wherever shown:
 * score = foreground ms + 0.5 × foreground-service ms, share % =
 * score / Σ(scores). Android exposes no per-app battery drain to apps.
 */
class UsageEnricher(context: Context, private val pm: PackageManager) {

    private val appContext = context.applicationContext
    private val usageReader = UsageStatsReader(appContext)
    private val networkReader = NetworkStatsReader(appContext, pm)
    private val storageReader = StorageStatsReader(appContext)
    private val mutex = Mutex()

    private val _mobileDataLimited = MutableStateFlow(false)
    val mobileDataLimited = _mobileDataLimited.asStateFlow()

    /**
     * Batch enrichment for the whole list: battery shares (today + 7d +
     * 30d), foreground/service ms, last-used, and today's Wi-Fi/mobile
     * totals. One queryUsageStats + one queryEvents + two querySummary
     * calls. Returns the input list unchanged when there are no usage
     * stats (access off or no data yet).
     */
    suspend fun enrichUsage(apps: List<AppRecord>): List<AppRecord> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val now = System.currentTimeMillis()
                val todayStart = UsageWindows.todayStart(now)
                val daily = usageReader.dailyStats(DAYS_30, now)
                if (daily.isEmpty()) {
                    Log.i(TAG, "No usage stats (access off or no data yet)")
                    return@withLock apps
                }
                val byPkg = daily.groupBy { it.packageName }
                val fgToday = usageReader.foregroundMsToday(now)
                val fgServiceToday = byPkg.mapValues { (_, days) ->
                    days.firstOrNull { it.dayStartMs == todayStart }?.fgServiceMs ?: 0L
                }
                val lastUsed = byPkg.mapValues { (_, days) ->
                    days.maxOfOrNull { it.lastUsedMs } ?: 0L
                }
                val scoresToday = apps.associate { app ->
                    app.packageName to BatteryScoring.score(
                        fgToday[app.packageName] ?: 0L,
                        fgServiceToday[app.packageName] ?: 0L
                    )
                }
                val sharesToday = BatteryScoring.shares(scoresToday)
                val dayWindows = UsageWindows.dayWindows(DAYS_30, now)
                val dailyScores = dayWindows.map { (start, _) ->
                    byPkg.mapValues { (_, days) ->
                        val d = days.firstOrNull { it.dayStartMs == start }
                        BatteryScoring.score(d?.fgMs ?: 0L, d?.fgServiceMs ?: 0L)
                    }
                }
                val dailyShares = BatteryScoring.dailyShares(dailyScores)
                val net = networkReader.todayTotals(now)
                _mobileDataLimited.value = net.mobileLimited
                val mb = 1024f * 1024f
                apps.map { app ->
                    val pkg = app.packageName
                    val fg = fgToday[pkg] ?: 0L
                    val svc = fgServiceToday[pkg] ?: 0L
                    val total = fg + svc
                    app.copy(
                        lastUsedMillis = lastUsed[pkg] ?: 0L,
                        batteryPercentToday = sharesToday[pkg] ?: 0f,
                        battery7d = dailyShares[pkg]?.takeLast(DAYS_7).orEmpty(),
                        battery30d = dailyShares[pkg].orEmpty(),
                        batteryForegroundFraction =
                            if (total > 0L) fg.toFloat() / total.toFloat() else 0f,
                        foregroundMsToday = fg,
                        foregroundServiceMsToday = svc,
                        wifiMbToday = (net.wifiBytes[pkg] ?: 0L).toFloat() / mb,
                        mobileMbToday = (net.mobileBytes[pkg] ?: 0L).toFloat() / mb
                    )
                }
            }
        }

    /** Storage sizes for one package (detail Storage tab / background loop). */
    suspend fun storageFor(packageName: String): StorageStatsReader.StorageSizes? =
        withContext(Dispatchers.IO) { mutex.withLock { storageReader.sizesFor(packageName) } }

    /**
     * 30-day daily MB series (Wi-Fi, Mobile) for one package. Mobile is
     * empty when mobile data is Limited on this phone.
     */
    suspend fun networkSeriesFor(packageName: String, uid: Int): Pair<List<Float>, List<Float>> =
        withContext(Dispatchers.IO) {
            mutex.withLock { networkReader.dailySeriesForPackage(packageName, uid) }
        }

    companion object {
        private const val TAG = "UsageEnricher"
        const val DAYS_30: Int = 30
        const val DAYS_7: Int = 7
    }
}
