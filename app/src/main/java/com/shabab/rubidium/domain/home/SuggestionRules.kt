package com.shabab.rubidium.domain.home

import java.util.Locale
import kotlin.math.roundToInt

enum class SuggestionKind {
    STORAGE_OVER_85,
    HOT_PHONE,
    IDLE_BATTERY_DRAIN,
    LAST_CHECKUP_OVERDUE,
    PATCH_OVER_90D,
    USB_DEBUGGING_ON,
    RECENT_SIDELOADED_APPS,
    NEW_SPECIAL_ACCESS,
    BATTERY_HEALTH_UNDER_80,
    CHARGING_DETECTED,
    LARGE_UNUSED_APPS,
    MISSING_PERMISSION
}

data class SuggestionItem(
    val id: String,
    val kind: SuggestionKind,
    val severity: Int,
    val recency: Int,
    val score: Int,
    val title: String,
    val reason: String,
    val continuationVerb: String,
    val targetRoute: String,
    val whyText: String
)

/**
 * W9.5 — every rule-driving field is nullable: null means "source
 * unavailable", and [SuggestionRules.evaluate] skips that rule instead of
 * firing on an invented number. The only exception is
 * [daysSinceLastCheckup]: null means "no checkup ever recorded", which
 * the overdue rule treats as overdue (reason "No checkup recorded yet")
 * rather than as unknown — a phone that was never checked is the most
 * overdue case, and the source (TestRepository) is available, it just
 * reports no run.
 */
data class SuggestionInputs(
    val storageUsedPercent: Float? = 87f,
    val storageFreeGb: Float? = 33.2f,
    val cpuTempC: Float? = 39f,
    val isHotPhone: Boolean? = false,
    val idleDrainPercentPerHour: Float? = 1.6f,
    val daysSinceLastCheckup: Int? = 18,
    val securityPatchAgeDays: Int? = 60,
    val usbDebuggingOn: Boolean? = false,
    val recentSideloadedAppsCount: Int? = 0,
    val newSpecialAccessServicesCount: Int? = 0,
    val batteryHealthPercent: Int? = 86,
    val isChargingDetected: Boolean? = true,
    val chargerWatts: Float? = 18.4f,
    val largeUnusedAppsCount: Int? = 3,
    val largeUnusedAppsGb: Float? = 4.2f,
    val missingPermissionsCount: Int? = 1,
    val nowMillis: Long = 1_760_000_000_000L,
    val signalTimestampsMs: Map<String, Long> = defaultFakeSignalTimestamps(nowMillis),
    val snoozedUntilByRuleId: Map<String, Long> = emptyMap()
) {
    companion object {
        fun fakeDefault(nowMillis: Long = System.currentTimeMillis()): SuggestionInputs =
            SuggestionInputs(
                nowMillis = nowMillis,
                signalTimestampsMs = defaultFakeSignalTimestamps(nowMillis)
            )

        fun allClear(nowMillis: Long = System.currentTimeMillis()): SuggestionInputs =
            SuggestionInputs(
                storageUsedPercent = 62f,
                storageFreeGb = 96f,
                cpuTempC = 35f,
                isHotPhone = false,
                idleDrainPercentPerHour = 0.9f,
                daysSinceLastCheckup = 3,
                securityPatchAgeDays = 20,
                usbDebuggingOn = false,
                recentSideloadedAppsCount = 0,
                newSpecialAccessServicesCount = 0,
                batteryHealthPercent = 94,
                isChargingDetected = false,
                chargerWatts = 0f,
                largeUnusedAppsCount = 0,
                largeUnusedAppsGb = 0f,
                missingPermissionsCount = 0,
                nowMillis = nowMillis,
                signalTimestampsMs = emptyMap()
            )

        /**
         * W9.5 — no source could be read (e.g. the provider was asked
         * while the app is in the background and holds no cache). Every
         * rule is skipped except the checkup rule: with no run ever
         * recorded the honest answer is "checkup due", not silence.
         */
        fun noData(nowMillis: Long = System.currentTimeMillis()): SuggestionInputs =
            SuggestionInputs(
                storageUsedPercent = null,
                storageFreeGb = null,
                cpuTempC = null,
                isHotPhone = null,
                idleDrainPercentPerHour = null,
                daysSinceLastCheckup = null,
                securityPatchAgeDays = null,
                usbDebuggingOn = null,
                recentSideloadedAppsCount = null,
                newSpecialAccessServicesCount = null,
                batteryHealthPercent = null,
                isChargingDetected = null,
                chargerWatts = null,
                largeUnusedAppsCount = null,
                largeUnusedAppsGb = null,
                missingPermissionsCount = null,
                nowMillis = nowMillis,
                signalTimestampsMs = emptyMap()
            )

        private fun defaultFakeSignalTimestamps(nowMillis: Long): Map<String, Long> = mapOf(
            "storage_over_85" to nowMillis - 45L * 60L * 1000L,
            "charging_detected" to nowMillis - 10L * 60L * 1000L,
            "last_checkup_overdue" to nowMillis - 18L * 60L * 60L * 1000L,
            "large_unused_apps" to nowMillis - 36L * 60L * 60L * 1000L,
            "missing_permission" to nowMillis - 48L * 60L * 60L * 1000L
        )
    }
}

object SuggestionRules {

    const val MAX_RETURNED_SUGGESTIONS = 3
    private const val HOUR_MS = 60L * 60L * 1000L

    fun evaluate(inputs: SuggestionInputs): List<SuggestionItem> {
        val candidates = buildList {
            val storagePct = inputs.storageUsedPercent
            if (storagePct != null && storagePct > 85f) {
                addRule(
                    inputs = inputs,
                    id = "storage_over_85",
                    kind = SuggestionKind.STORAGE_OVER_85,
                    severity = if (storagePct >= 92f) 92 else 78,
                    title = "Storage over 85%",
                    reason = String.format(
                        Locale.US,
                        "%d%% used · %.1f GB free",
                        storagePct.roundToInt(),
                        (inputs.storageFreeGb ?: 0f).coerceAtLeast(0f)
                    ),
                    continuationVerb = "Clean",
                    targetRoute = "clean",
                    whyText = "Keeping at least 15% storage free prevents slowdowns during app updates, photo bursts, and OS caching."
                )
            }

            val cpuTemp = inputs.cpuTempC
            if (inputs.isHotPhone == true || (cpuTemp ?: -1f) >= 48f) {
                addRule(
                    inputs = inputs,
                    id = "hot_phone",
                    kind = SuggestionKind.HOT_PHONE,
                    severity = 88,
                    title = "Phone running hot",
                    reason = if (cpuTemp != null) {
                        "${cpuTemp.roundToInt()}°C · thermal throttling active"
                    } else {
                        "Thermal throttling active"
                    },
                    continuationVerb = "Cool down",
                    targetRoute = "thermal",
                    whyText = "High junction temperatures force CPU clock limits and accelerate long-term battery degradation."
                )
            }

            val idleDrain = inputs.idleDrainPercentPerHour
            if (idleDrain != null && idleDrain >= 3.5f) {
                addRule(
                    inputs = inputs,
                    id = "idle_battery_drain",
                    kind = SuggestionKind.IDLE_BATTERY_DRAIN,
                    severity = 76,
                    title = "High idle battery drain",
                    reason = String.format(
                        Locale.US,
                        "%.1f%%/hr screen-off loss",
                        idleDrain
                    ),
                    continuationVerb = "Inspect",
                    targetRoute = "battery_log",
                    whyText = "Screen-off drain above 3.5%/hr usually points to wakelocks, weak cellular signal, or rogue sync jobs."
                )
            }

            // W9.5 — null = no checkup ever recorded: overdue, not unknown.
            val daysSinceCheckup = inputs.daysSinceLastCheckup
            if (daysSinceCheckup == null || daysSinceCheckup > 14) {
                addRule(
                    inputs = inputs,
                    id = "last_checkup_overdue",
                    kind = SuggestionKind.LAST_CHECKUP_OVERDUE,
                    severity = 54,
                    title = "Hardware checkup due",
                    reason = if (daysSinceCheckup != null) {
                        "Last checkup $daysSinceCheckup days ago"
                    } else {
                        "No checkup recorded yet"
                    },
                    continuationVerb = "Run check",
                    targetRoute = "tests",
                    whyText = "A quick check every 14 days catches microphone clogging, speaker buzz, and touch dead zones early."
                )
            }

            val patchAge = inputs.securityPatchAgeDays
            if (patchAge != null && patchAge > 90) {
                addRule(
                    inputs = inputs,
                    id = "patch_over_90d",
                    kind = SuggestionKind.PATCH_OVER_90D,
                    severity = 84,
                    title = "Security patch outdated",
                    reason = "Patch is $patchAge days old",
                    continuationVerb = "Verify",
                    targetRoute = "device_info",
                    whyText = "Android security patches older than 90 days may lack recent kernel, Wi-Fi, and media codec mitigations."
                )
            }

            if (inputs.usbDebuggingOn == true) {
                addRule(
                    inputs = inputs,
                    id = "usb_debugging_on",
                    kind = SuggestionKind.USB_DEBUGGING_ON,
                    severity = 82,
                    title = "USB debugging enabled",
                    reason = "ADB shell access active while unlocked",
                    continuationVerb = "Audit",
                    targetRoute = "device_info",
                    whyText = "Leaving USB debugging enabled lets authorized computers inspect logs and push packages over ADB."
                )
            }

            val sideloaded = inputs.recentSideloadedAppsCount
            if (sideloaded != null && sideloaded > 0) {
                addRule(
                    inputs = inputs,
                    id = "recent_sideloaded_apps",
                    kind = SuggestionKind.RECENT_SIDELOADED_APPS,
                    severity = 74,
                    title = "Recent sideloaded apps",
                    reason = "$sideloaded installed outside Play Store",
                    continuationVerb = "Review",
                    targetRoute = "sideload_audit",
                    whyText = "Manually installed APKs do not auto-update through Play Store and warrant periodic permission checks."
                )
            }

            val newAccess = inputs.newSpecialAccessServicesCount
            if (newAccess != null && newAccess > 0) {
                addRule(
                    inputs = inputs,
                    id = "new_special_access",
                    kind = SuggestionKind.NEW_SPECIAL_ACCESS,
                    severity = 80,
                    title = "New special-access service",
                    reason = "$newAccess elevated access grant found",
                    continuationVerb = "Audit",
                    targetRoute = "special_access_audit",
                    whyText = "Accessibility, overlay, and notification listener services can read screen content across other apps."
                )
            }

            val healthPct = inputs.batteryHealthPercent
            if (healthPct != null && healthPct < 80) {
                addRule(
                    inputs = inputs,
                    id = "battery_health_under_80",
                    kind = SuggestionKind.BATTERY_HEALTH_UNDER_80,
                    severity = 86,
                    title = "Battery health under 80%",
                    reason = "Estimated $healthPct% full-charge capacity",
                    continuationVerb = "Check",
                    targetRoute = "battery_log",
                    whyText = "Cells below 80% health lose voltage stability under peak CPU/camera bursts and drain noticeably faster."
                )
            }

            if (inputs.isChargingDetected == true) {
                addRule(
                    inputs = inputs,
                    id = "charging_detected",
                    kind = SuggestionKind.CHARGING_DETECTED,
                    severity = 58,
                    title = "Charging detected",
                    reason = String.format(
                        Locale.US,
                        "Live %.1f W input · test brick & cable",
                        (inputs.chargerWatts ?: 0f).coerceAtLeast(0f)
                    ),
                    continuationVerb = "Measure",
                    targetRoute = "charger_tester",
                    whyText = "Testing while plugged in verifies true watt delivery and reveals worn cables or slow adapters."
                )
            }

            val unusedCount = inputs.largeUnusedAppsCount
            if (unusedCount != null && unusedCount > 0) {
                addRule(
                    inputs = inputs,
                    id = "large_unused_apps",
                    kind = SuggestionKind.LARGE_UNUSED_APPS,
                    severity = 48,
                    title = "Large unused apps",
                    reason = String.format(
                        Locale.US,
                        "%d dormant apps using %.1f GB",
                        unusedCount,
                        (inputs.largeUnusedAppsGb ?: 0f).coerceAtLeast(0f)
                    ),
                    continuationVerb = "Reclaim",
                    targetRoute = "apps",
                    whyText = "Large apps unopened for 30+ days can be archived or removed to free space without losing media files."
                )
            }

            val missingPerms = inputs.missingPermissionsCount
            if (missingPerms != null && missingPerms > 0) {
                addRule(
                    inputs = inputs,
                    id = "missing_permission",
                    kind = SuggestionKind.MISSING_PERMISSION,
                    severity = 42,
                    title = "Missing permission",
                    reason = "$missingPerms diagnostic access toggle off",
                    continuationVerb = "Grant",
                    targetRoute = "settings",
                    whyText = "Granting optional usage or notification access lets Rubidium show live app drain and alerts."
                )
            }
        }

        return candidates
            .filter { item ->
                val snoozedUntil = inputs.snoozedUntilByRuleId[item.id] ?: 0L
                snoozedUntil <= inputs.nowMillis
            }
            .sortedWith(
                compareByDescending<SuggestionItem> { it.score }
                    .thenByDescending { it.severity }
                    .thenBy { it.id }
            )
            .take(MAX_RETURNED_SUGGESTIONS)
    }

    private fun MutableList<SuggestionItem>.addRule(
        inputs: SuggestionInputs,
        id: String,
        kind: SuggestionKind,
        severity: Int,
        title: String,
        reason: String,
        continuationVerb: String,
        targetRoute: String,
        whyText: String
    ) {
        val recency = computeRecencyBonus(inputs.signalTimestampsMs[id], inputs.nowMillis)
        add(
            SuggestionItem(
                id = id,
                kind = kind,
                severity = severity,
                recency = recency,
                score = severity + recency,
                title = title,
                reason = reason,
                continuationVerb = continuationVerb,
                targetRoute = targetRoute,
                whyText = whyText
            )
        )
    }

    private fun computeRecencyBonus(signalTimestampMs: Long?, nowMillis: Long): Int {
        signalTimestampMs ?: return 0
        val ageMs = (nowMillis - signalTimestampMs).coerceAtLeast(0L)
        return when {
            ageMs <= HOUR_MS -> 24
            ageMs <= 6L * HOUR_MS -> 18
            ageMs <= 24L * HOUR_MS -> 12
            ageMs <= 72L * HOUR_MS -> 6
            else -> 0
        }
    }
}
