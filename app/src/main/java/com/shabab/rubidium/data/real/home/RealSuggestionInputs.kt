package com.shabab.rubidium.data.real.home

import android.content.Context
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.HomeUsageStore
import com.shabab.rubidium.data.PermissionManager
import com.shabab.rubidium.data.SecurityStatusRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.real.battery.engine.BatteryStatsEngine
import com.shabab.rubidium.data.real.battery.health.RealBatteryHealthRepository
import com.shabab.rubidium.data.real.readBatteryReading
import com.shabab.rubidium.data.real.watts
import com.shabab.rubidium.data.real.apps.AppFilters
import com.shabab.rubidium.data.real.security.SecurityAuditRepository
import com.shabab.rubidium.data.real.storage.StorageTelemetryReader
import com.shabab.rubidium.data.real.thermal.RealThermalRepository
import com.shabab.rubidium.domain.home.RawSuggestionSources
import com.shabab.rubidium.domain.home.SuggestionInputs
import com.shabab.rubidium.domain.home.SuggestionInputsProvider
import com.shabab.rubidium.domain.home.buildSuggestionInputs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * W9.5 — real suggestion inputs for the Home "Suggested now" carousel.
 *
 * There is no `FakeSuggestionInputs` class to replace (the prompt's
 * premise): the frontend drove the rules from
 * [SuggestionInputs.fakeDefault] with one real field (days since
 * checkup). This class is the real provider behind the new
 * [SuggestionInputsProvider] interface; the container picks it when
 * `useRealData` is on and the fake defaults otherwise.
 *
 * Every field comes from a real repository, and any source that fails
 * yields null so the pure rules skip that rule instead of firing on an
 * invented number:
 *
 * - storageUsedPercent / storageFreeGb ← W2.3 [StorageTelemetryReader]
 *   (StorageManager totals, StatFs fallback).
 * - maxTempC / thermalStatusHot ← W3.4 [RealThermalRepository]
 *   (hottest readable zone, Moderate/Severe = hot).
 * - idleDrainPctIn2h ← W9.1 [BatteryStatsEngine.idleDrainLastHours]
 *   (null below 2 h of screen-off data in the last 6 h).
 * - lastCheckupAt ← [TestRepository] (latest Full/Quick wizard run).
 * - patchAgeDays / usbDebugging ← W2.4 [SecurityStatusRepository].
 * - sideloadedLast7d / newSpecialAccess ← W7.5
 *   [SecurityAuditRepository.getHomeSuggestionInputs].
 * - batteryHealthPct ← W9.3 [RealBatteryHealthRepository] (null until
 *   enough valid charge sessions exist).
 * - isCharging / chargerWatts ← W1 sticky battery reading.
 * - unusedApps ← W7.3 [AppRepository] + [AppFilters.isUnused30d], but
 *   ONLY when usage access is granted: without it every app reports
 *   `lastUsedMillis == 0`, which the filter reads as "never used" and
 *   would flag the whole phone as dormant.
 * - missingPermissions ← [PermissionManager], counted only for the
 *   three kinds whose feature the user has actually opened (usage
 *   access: data-usage / battery-stats / battery-history /
 *   battery-health; notifications: battery-monitor-settings /
 *   battery-alarms; all-files: clean / duplicates / screenshots /
 *   backup), judged from [HomeUsageStore] 30-day open counts.
 *
 * Gathering is lazy with a 2-minute cache, runs on IO, and never
 * triggers while the app is in the background: [isForeground] is false
 * there, in which case the last cached inputs are returned (or
 * [SuggestionInputs.noData] when nothing was ever gathered). The
 * foreground guarantee itself lives at the call site — Home loads only
 * under `repeatOnLifecycle(STARTED)` — because this app has no
 * lifecycle-process dependency to ask directly; the supplier hook
 * exists so a foreground check can be plugged in without touching the
 * gather code.
 */
class RealSuggestionInputs(
    context: Context,
    private val storageReader: StorageTelemetryReader,
    private val thermalReader: RealThermalRepository,
    private val batteryEngine: BatteryStatsEngine,
    private val testRepository: TestRepository,
    private val securityStatusRepository: SecurityStatusRepository,
    private val securityAuditRepository: SecurityAuditRepository,
    private val batteryHealthRepository: RealBatteryHealthRepository,
    private val appRepository: AppRepository,
    private val permissionManager: PermissionManager,
    private val homeUsageStore: HomeUsageStore,
    private val isForeground: () -> Boolean = { true },
    private val clock: () -> Long = { System.currentTimeMillis() }
) : SuggestionInputsProvider {

    private val appContext = context.applicationContext
    private val cacheMutex = Mutex()

    @Volatile
    private var cachedInputs: SuggestionInputs? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    override suspend fun loadInputs(nowMillis: Long): SuggestionInputs {
        if (!isForeground()) {
            return cachedInputs ?: SuggestionInputs.noData(nowMillis)
        }
        return cacheMutex.withLock {
            val cached = cachedInputs
            if (cached != null && nowMillis - cachedAtMs < CACHE_MS) {
                cached
            } else {
                val fresh = withContext(Dispatchers.IO) { gather(nowMillis) }
                cachedInputs = fresh
                cachedAtMs = nowMillis
                fresh
            }
        }
    }

    private suspend fun gather(nowMillis: Long): SuggestionInputs {
        val storage = runCatching { storageReader.readSnapshot() }.getOrNull()
        val storageUsedPercent: Float? = storage?.let {
            if (it.internalTotalGb > 0f) {
                (it.internalUsedGb / it.internalTotalGb * 100f).coerceIn(0f, 100f)
            } else {
                null
            }
        }
        val storageFreeGb: Float? = storage?.let {
            if (it.internalTotalGb > 0f) {
                (it.internalTotalGb - it.internalUsedGb).coerceAtLeast(0f)
            } else {
                null
            }
        }

        val thermal = runCatching { thermalReader.readSnapshot() }.getOrNull()
        val maxTempC: Float? = thermal?.highestTempC?.takeIf { it > 0f }
        val thermalHot: Boolean? = thermal?.severity?.let {
            it == ThermalSeverityLevel.MODERATE || it == ThermalSeverityLevel.SEVERE
        }

        val idleDrain = runCatching { batteryEngine.idleDrainLastHours(nowMillis) }.getOrNull()

        val lastCheckupAt = withTimeoutOrNull(READ_TIMEOUT_MS) {
            runCatching {
                testRepository.observeSuiteState().first()
                    .history.firstOrNull()?.timestamp
            }.getOrNull()
        }

        val security = withTimeoutOrNull(READ_TIMEOUT_MS) {
            runCatching { securityStatusRepository.observeSecurityStatus().first() }.getOrNull()
        }
        val patchAgeDays = security?.patchAgeDays?.takeIf { it >= 0L }?.toInt()
        val usbDebugging = security?.usbDebuggingOn

        val securityHome = runCatching {
            securityAuditRepository.getHomeSuggestionInputs()
        }.getOrNull()
        val sideloaded = securityHome?.recentSideloads?.size
        val newAccess = securityHome?.newAccessGrants?.size

        val health = runCatching { batteryHealthRepository.healthSummary() }.getOrNull()
        val healthPercent = (health as? ResourceState.Success)?.data?.healthPercent

        val battery = runCatching { appContext.readBatteryReading() }.getOrNull()
        val isCharging = battery?.isCharging
        val chargerWatts = battery?.watts()

        val unused = readUnusedApps(nowMillis)

        val missingPermissions = countMissingPermissions()

        return buildSuggestionInputs(
            raw = RawSuggestionSources(
                storageUsedPercent = storageUsedPercent,
                storageFreeGb = storageFreeGb,
                maxTempC = maxTempC,
                thermalStatusHot = thermalHot,
                idleDrainPercentPerHour = idleDrain,
                lastCheckupAtMillis = lastCheckupAt,
                patchAgeDays = patchAgeDays,
                usbDebuggingOn = usbDebugging,
                sideloadedLast7d = sideloaded,
                newSpecialAccessCount = newAccess,
                batteryHealthPercent = healthPercent,
                isCharging = isCharging,
                chargerWatts = chargerWatts,
                unusedAppsCount = unused?.first,
                unusedAppsGb = unused?.second,
                missingPermissionsCount = missingPermissions
            ),
            nowMillis = nowMillis
        )
    }

    /**
     * Apps unused for 30 days (count + total GB), or null when the
     * number cannot be known: usage access missing (every app would
     * read as "never used"), the list not arriving in time, or an
     * error. Sizes are APK + data + cache as enriched so far (W7.3).
     */
    private suspend fun readUnusedApps(nowMillis: Long): Pair<Int, Float>? {
        if (!permissionManager.isSpecialAccessGranted(AppPermissionKind.USAGE_ACCESS)) {
            return null
        }
        val state = withTimeoutOrNull(APPS_TIMEOUT_MS) {
            runCatching {
                appRepository.observeApps().first { it !is ResourceState.Loading }
            }.getOrNull()
        } ?: return null
        val apps = (state as? ResourceState.Success)?.data ?: return null
        val unused = apps.filter {
            AppFilters.isUnused30d(it, nowMillis, appContext.packageName)
        }
        val gb = unused.sumOf { it.totalSizeBytes } / 1_000_000_000f
        return unused.size to gb
    }

    /**
     * Missing permissions among usage access / notifications /
     * all-files, counting a kind only when the user has opened at
     * least one feature that needs it (HomeUsageStore 30-day counts).
     * A feature the user never opened does not nag them.
     */
    private fun countMissingPermissions(): Int {
        val opened = homeUsageStore.usageSnapshot.value.records.keys
        var missing = 0
        if (!permissionManager.isSpecialAccessGranted(AppPermissionKind.USAGE_ACCESS) &&
            opened.intersect(USAGE_ACCESS_FEATURES).isNotEmpty()
        ) {
            missing++
        }
        if (!permissionManager.isSpecialAccessGranted(AppPermissionKind.NOTIFICATIONS) &&
            opened.intersect(NOTIFICATION_FEATURES).isNotEmpty()
        ) {
            missing++
        }
        if (!permissionManager.isSpecialAccessGranted(AppPermissionKind.ALL_FILES) &&
            opened.intersect(ALL_FILES_FEATURES).isNotEmpty()
        ) {
            missing++
        }
        return missing
    }

    companion object {
        const val CACHE_MS = 2L * 60L * 1000L
        private const val READ_TIMEOUT_MS = 10_000L
        private const val APPS_TIMEOUT_MS = 15_000L

        private val USAGE_ACCESS_FEATURES = setOf(
            "data-usage", "battery-stats", "battery-history", "battery-health"
        )
        private val NOTIFICATION_FEATURES = setOf(
            "battery-monitor-settings", "battery-alarms"
        )
        private val ALL_FILES_FEATURES = setOf(
            "clean", "duplicates", "screenshots", "backup"
        )
    }
}
