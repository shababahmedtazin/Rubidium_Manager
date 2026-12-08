package com.shabab.rubidium.domain.home

/**
 * W9.5 — the raw values [RealSuggestionInputs] gathers, before any rule
 * sees them. Every field is nullable: null means "this source could not
 * be read", and [buildSuggestionInputs] passes the null through so the
 * pure [SuggestionRules] skips that rule instead of firing on an
 * invented number.
 *
 * Kept as a plain data class (no Android types) so the mapping is
 * unit-testable with fake values; the Android-bound gathering lives in
 * `RealSuggestionInputs` and stays thin.
 */
data class RawSuggestionSources(
    val storageUsedPercent: Float? = null,
    val storageFreeGb: Float? = null,
    val maxTempC: Float? = null,
    /** True when the W3.4 thermal severity is Moderate or Severe. */
    val thermalStatusHot: Boolean? = null,
    val idleDrainPercentPerHour: Float? = null,
    /** Latest Full/Quick checkup run, or null when none was ever recorded. */
    val lastCheckupAtMillis: Long? = null,
    val patchAgeDays: Int? = null,
    val usbDebuggingOn: Boolean? = null,
    /** Apps installed from outside Play in the last 7 days. */
    val sideloadedLast7d: Int? = null,
    /** New special-access grants since the last audit snapshot. */
    val newSpecialAccessCount: Int? = null,
    val batteryHealthPercent: Int? = null,
    val isCharging: Boolean? = null,
    val chargerWatts: Float? = null,
    /** User apps unused for 30 days (usage access required). */
    val unusedAppsCount: Int? = null,
    val unusedAppsGb: Float? = null,
    /** Missing permissions, counted only for features the user opened. */
    val missingPermissionsCount: Int? = null
)

private const val DAY_MS = 24L * 60L * 60L * 1000L

/**
 * Pure mapping from gathered sources to the inputs the rules evaluate.
 * `daysSinceLastCheckup` is derived from the run timestamp (whole days,
 * never negative); null stays null, which the rules read as "never
 * checked" and treat as overdue.
 *
 * Signal timestamps are "now" for every condition that is live right
 * now: the signal was just observed, so its recency bonus is the fresh
 * one (+24). That makes ordering purely severity-driven between live
 * suggestions — honest, since no older observation time exists for a
 * condition that is true at gather time. The one exception is the
 * checkup rule, whose signal is the last run itself (an overdue
 * checkup is old news, so it earns no recency bonus).
 */
fun buildSuggestionInputs(
    raw: RawSuggestionSources,
    nowMillis: Long,
    snoozedUntilByRuleId: Map<String, Long> = emptyMap()
): SuggestionInputs {
    val daysSinceCheckup = raw.lastCheckupAtMillis?.let { ts ->
        ((nowMillis - ts) / DAY_MS).toInt().coerceAtLeast(0)
    }
    val liveSignals = buildMap<String, Long> {
        if ((raw.storageUsedPercent ?: 0f) > 85f) put("storage_over_85", nowMillis)
        if (raw.thermalStatusHot == true || (raw.maxTempC ?: -1f) >= 48f) put("hot_phone", nowMillis)
        if ((raw.idleDrainPercentPerHour ?: 0f) >= 3.5f) put("idle_battery_drain", nowMillis)
        if (daysSinceCheckup == null || daysSinceCheckup > 14) {
            put("last_checkup_overdue", raw.lastCheckupAtMillis ?: nowMillis)
        }
        if ((raw.patchAgeDays ?: 0) > 90) put("patch_over_90d", nowMillis)
        if (raw.usbDebuggingOn == true) put("usb_debugging_on", nowMillis)
        if ((raw.sideloadedLast7d ?: 0) > 0) put("recent_sideloaded_apps", nowMillis)
        if ((raw.newSpecialAccessCount ?: 0) > 0) put("new_special_access", nowMillis)
        if ((raw.batteryHealthPercent ?: 100) < 80) put("battery_health_under_80", nowMillis)
        if (raw.isCharging == true) put("charging_detected", nowMillis)
        if ((raw.unusedAppsCount ?: 0) > 0) put("large_unused_apps", nowMillis)
        if ((raw.missingPermissionsCount ?: 0) > 0) put("missing_permission", nowMillis)
    }
    return SuggestionInputs(
        storageUsedPercent = raw.storageUsedPercent,
        storageFreeGb = raw.storageFreeGb,
        cpuTempC = raw.maxTempC,
        isHotPhone = raw.thermalStatusHot,
        idleDrainPercentPerHour = raw.idleDrainPercentPerHour,
        daysSinceLastCheckup = daysSinceCheckup,
        securityPatchAgeDays = raw.patchAgeDays,
        usbDebuggingOn = raw.usbDebuggingOn,
        recentSideloadedAppsCount = raw.sideloadedLast7d,
        newSpecialAccessServicesCount = raw.newSpecialAccessCount,
        batteryHealthPercent = raw.batteryHealthPercent,
        isChargingDetected = raw.isCharging,
        chargerWatts = raw.chargerWatts,
        largeUnusedAppsCount = raw.unusedAppsCount,
        largeUnusedAppsGb = raw.unusedAppsGb,
        missingPermissionsCount = raw.missingPermissionsCount,
        nowMillis = nowMillis,
        signalTimestampsMs = liveSignals,
        snoozedUntilByRuleId = snoozedUntilByRuleId
    )
}
