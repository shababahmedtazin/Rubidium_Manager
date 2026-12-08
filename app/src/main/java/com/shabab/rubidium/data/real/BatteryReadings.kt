package com.shabab.rubidium.data.real

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import java.io.File

/**
 * Slice 0 — shared real battery reads.
 *
 * Every real battery consumer (stats repo, system repo, hardware repo, the
 * monitor service) reads through these helpers so the numbers agree:
 * - the sticky `ACTION_BATTERY_CHANGED` intent (no permission needed),
 * - `BatteryManager` properties (current, charge counter),
 * - power-supply sysfs nodes (fuel-gauge capacity / cycle count), which are
 *   world-readable on most devices but not guaranteed — every sysfs read
 *   returns null when the node is missing or unreadable, never throws.
 */

/** -1 / null means "not readable on this device" — never a made-up number. */
data class BatteryReading(
    val levelPercent: Int,
    val isCharging: Boolean,
    val status: Int,
    val plugged: Int,
    val tempC: Float?,
    val voltageMv: Int,
    val technology: String,
    val health: Int,
    /** Instantaneous current in µA (negative = discharging), null when unknown. */
    val currentNowUa: Int?,
    /** Remaining charge in µAh, null when unknown. */
    val chargeCounterUah: Int?,
    /** Design capacity in mAh from sysfs, null when unreadable. */
    val designCapacityMah: Int?,
    /** Full-charge capacity in mAh from sysfs, null when unreadable. */
    val fullCapacityMah: Int?,
    /** Cycle count from sysfs, null when unreadable. */
    val cycleCount: Int?
)

/** The last sticky battery intent, or null if the system has none (tests). */
fun Context.readStickyBatteryIntent(): Intent? = runCatching {
    registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
}.getOrNull()

fun Context.readBatteryReading(): BatteryReading {
    val intent = readStickyBatteryIntent()
    val batteryManager = getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        ?: BatteryManager.BATTERY_STATUS_UNKNOWN
    val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
    val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
    val technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Li-ion" }
    val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        ?: BatteryManager.BATTERY_HEALTH_UNKNOWN

    val currentNowUa = runCatching {
        batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            .takeIf { it != Int.MIN_VALUE }
    }.getOrNull()
    val chargeCounterUah = runCatching {
        batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            .takeIf { it != Int.MIN_VALUE }
    }.getOrNull()

    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        plugged == BatteryManager.BATTERY_PLUGGED_AC ||
        plugged == BatteryManager.BATTERY_PLUGGED_USB ||
        plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS

    return BatteryReading(
        levelPercent = if (level >= 0) (level * 100f / scale).toInt().coerceIn(0, 100) else -1,
        isCharging = isCharging,
        status = status,
        plugged = plugged,
        tempC = if (tempTenths >= 0) tempTenths / 10f else null,
        voltageMv = voltageMv,
        technology = technology,
        health = health,
        currentNowUa = currentNowUa,
        chargeCounterUah = chargeCounterUah,
        designCapacityMah = readSysfsInt("/sys/class/power_supply/battery/charge_full_design")?.let { it / 1000 },
        fullCapacityMah = readSysfsInt("/sys/class/power_supply/battery/charge_full")?.let { it / 1000 },
        cycleCount = readSysfsInt("/sys/class/power_supply/battery/cycle_count")
    )
}

/** Battery health as a percentage from the fuel gauge, or null when unreadable. */
fun BatteryReading.healthPercent(): Int? {
    val full = fullCapacityMah
    val design = designCapacityMah
    return if (full != null && design != null && design > 0) {
        (full * 100f / design).toInt().coerceIn(0, 100)
    } else {
        null
    }
}

fun BatteryReading.healthLabel(): String = when (health) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
    BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
    BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
    else -> "Unknown"
}

/** Charge/discharge power in watts, or null when current or voltage is unknown. */
fun BatteryReading.watts(): Float? {
    val currentUa = currentNowUa ?: return null
    if (voltageMv <= 0) return null
    return (voltageMv / 1000f) * (currentUa / 1_000_000f)
}

/**
 * W9.2 — milliseconds until full from
 * `BatteryManager.computeChargeTimeRemaining()` (API 28), or null when
 * unknown, unavailable, or below API 28. The formatter renders "—"
 * for null. Shared by the monitor service and the settings preview.
 */
fun Context.readChargeTimeRemainingMs(): Long? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    val batteryManager = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    return runCatching { batteryManager.computeChargeTimeRemaining() }
        .getOrNull()
        ?.takeIf { it >= 0L }
}

/*
 * W9.3 — OS-reported battery state of health: NOT available to a normal
 * app. `BatteryManager.BATTERY_PROPERTY_STATE_OF_HEALTH` (API 34) is a
 * `@SystemApi` constant — it is stripped from the public android.jar
 * (so code referencing it would not even compile) and the framework
 * service gates it behind the signature-only BATTERY_STATS permission,
 * which a Play-store app cannot hold. There is therefore no OS-reported
 * path: health always comes from the session estimator, and
 * `BatteryHealthSnapshot.reportedByAndroid` stays false unless a future
 * privileged/system build supplies a value another way. Do not re-add
 * a direct `getIntProperty` call for it.
 *
 * Cycle count (`EXTRA_CYCLE_COUNT`, also API 34) IS public API and is
 * read by [readCycleCount] below.
 */

/**
 * W9.3 — charge cycle count from the sticky battery intent
 * (`EXTRA_CYCLE_COUNT`, API 34), or null when the API is unavailable
 * or the phone does not report it. Cycles are never estimated: no
 * value means "—" on the Health screen.
 */
fun Context.readCycleCount(): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
    return readStickyBatteryIntent()
        ?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
        ?.takeIf { it >= 0 }
}

fun readSysfsLong(path: String): Long? = runCatching {
    val file = File(path)
    if (!file.canRead()) return null
    file.bufferedReader().useLines { lines ->
        lines.firstOrNull()?.trim()?.toLongOrNull()
    }
}.getOrNull()

fun readSysfsInt(path: String): Int? = readSysfsLong(path)?.let { value ->
    if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
}

fun readSysfsFloat(path: String): Float? = runCatching {
    val file = File(path)
    if (!file.canRead()) return null
    file.bufferedReader().useLines { lines ->
        lines.firstOrNull()?.trim()?.toFloatOrNull()
    }
}.getOrNull()
