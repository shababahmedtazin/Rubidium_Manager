package com.shabab.rubidium.data.real.thermal

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.local.ThermalEventEntity
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.model.ThermalTelemetry
import com.shabab.rubidium.data.model.ThermalThrottleEvent
import com.shabab.rubidium.data.model.ThermalZoneGroup
import com.shabab.rubidium.data.model.ThermalZoneReading
import com.shabab.rubidium.data.real.readBatteryReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * W3.4 — real thermal telemetry for the Hardware Lab Thermal module.
 *
 * Sources:
 * - [PowerManager.currentThermalStatus] + [PowerManager.addThermalStatusListener]
 *   (registered only while the module is collected; see
 *   [RealLabRepository.observeThermalTelemetry]). Every status change is
 *   recorded in the Room `thermal_events` table, so the event log spans
 *   the app lifetime even though the listener does not run while the
 *   screen is away.
 * - [PowerManager.getThermalHeadroom] (10 s forecast), read at most once
 *   per 2 s; NaN means the device does not support it (meter hidden).
 *   On API 35+, [PowerManager.getThermalHeadroomThresholds] gives the
 *   Light/Moderate/Severe marks for the meter.
 * - Sticky battery intent for the guaranteed "Battery" zone (always
 *   Available; the same source the Battery module uses, so the two
 *   agree within 1 °C).
 * - `/sys/class/thermal/thermal_zone*` type + temp. When the directory
 *   is unreadable (Android 11+ SELinux on many devices) the zone list
 *   is just Battery and the module is Limited.
 *
 * Honesty rules: no invented zones, no 0 °C / −273 °C placeholders —
 * unreadable zones are skipped, not zeroed. The battery zone is the
 * sticky-intent temperature, not a sysfs guess.
 */
class RealThermalRepository(
    context: Context,
    private val database: RubidiumDatabase = RubidiumDatabase.get(context.applicationContext),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {

    private val appContext = context.applicationContext
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    /** Current raw PowerManager status; updated by the listener. */
    private val statusFlow = MutableStateFlow(readCurrentStatus())
    private val listenerLock = Any()
    private var listenerRegistered = false
    private var lastStatus = readCurrentStatus()
    private var lastPeakTempC = 0f

    private var lastHeadroom: Float? = null
    private var lastHeadroomAtMs = 0L
    private var cachedThresholds: List<Float>? = null

    private val zoneHistories = mutableMapOf<String, ArrayDeque<Float>>()

    private val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
        onStatusChanged(status)
    }

    /** Register the PowerManager listener (only while the module is visible). */
    fun registerListener() {
        synchronized(listenerLock) {
            if (listenerRegistered) return
            // Catch changes that happened while the screen was away.
            val current = readCurrentStatus()
            if (current != lastStatus) onStatusChanged(current)
            powerManager.addThermalStatusListener(appContext.mainExecutor, thermalListener)
            listenerRegistered = true
            Log.d(TAG, "thermal listener registered")
        }
    }

    /** Unregister the PowerManager listener (leaving the screen). */
    fun unregisterListener() {
        synchronized(listenerLock) {
            if (!listenerRegistered) return
            powerManager.removeThermalStatusListener(thermalListener)
            listenerRegistered = false
            Log.d(TAG, "thermal listener unregistered")
        }
    }

    suspend fun readSnapshot(): ThermalTelemetry {
        val batteryTemp = appContext.readBatteryReading().tempC
        val zones = readZones(batteryTemp)
        val readable = zones.filter { !it.isUnreadable }
        val hottest = readable.maxByOrNull { it.tempC }
        val highestTempC = hottest?.tempC ?: batteryTemp ?: 0f
        val status = statusFlow.value
        val severity = ThermalGrouping.mapThermalStatus(status)
        val headroom = readHeadroom()
        val thresholds = readHeadroomThresholds()
        val events = loadEvents()
        val zonesUnreadable = readable.none { it.rawName != "battery" }
        val availability = if (zonesUnreadable) {
            LabAvailability.Limited(
                "Android restricts thermal zone files; showing status, " +
                    "headroom and battery temperature only."
            )
        } else {
            LabAvailability.Available
        }
        return ThermalTelemetry(
            availability = availability,
            highestTempC = highestTempC,
            batteryTempC = batteryTemp ?: highestTempC,
            severity = severity,
            headroomFraction = headroom ?: -1f,
            headroomForecast = if (headroom != null) {
                ThermalGrouping.headroomForecast(headroom, severity, highestTempC)
            } else {
                "Headroom not supported on this phone"
            },
            headroomThresholds = thresholds,
            zonesUnreadable = zonesUnreadable,
            zones = zones,
            throttlingEvents = events,
            hottestZoneName = hottest?.name ?: "",
            hottestZoneRawName = hottest?.rawName ?: ""
        )
    }

    private fun onStatusChanged(status: Int) {
        val prev = lastStatus
        if (status == prev) return
        lastStatus = status
        statusFlow.value = status
        val mapped = ThermalGrouping.mapThermalStatus(status)
        val exactName = ThermalGrouping.exactStatusName(status)
        scope.launch {
            recordEvent(prev, status, mapped, exactName)
        }
    }

    private suspend fun recordEvent(
        prevStatus: Int,
        status: Int,
        mapped: ThermalSeverityLevel,
        exactName: String?
    ) {
        val batteryTemp = appContext.readBatteryReading().tempC
        val zones = readZones(batteryTemp)
        val hottest = zones.filter { !it.isUnreadable }.maxByOrNull { it.tempC }
        val peak = hottest?.tempC ?: batteryTemp ?: 0f
        val delta = if (lastPeakTempC > 0f) peak - lastPeakTempC else 0f
        lastPeakTempC = peak
        val dao = database.thermalEventDao()
        dao.insert(
            ThermalEventEntity(
                timestampEpochMs = System.currentTimeMillis(),
                fromSeverity = ThermalGrouping.mapThermalStatus(prevStatus).name,
                toSeverity = mapped.name,
                exactStatusName = exactName,
                zoneName = hottest?.name ?: "Battery",
                peakTempC = peak,
                deltaC = delta
            )
        )
        dao.pruneKeepLatest(MAX_EVENTS)
    }

    private suspend fun loadEvents(): List<ThermalThrottleEvent> {
        val now = System.currentTimeMillis()
        return runCatching { database.thermalEventDao().recent(MAX_EVENTS) }
            .getOrNull()
            ?.map { entity ->
                ThermalThrottleEvent(
                    id = "evt_${entity.id}",
                    timestamp = ThermalGrouping.formatRelativeTime(entity.timestampEpochMs, now),
                    severity = runCatching {
                        ThermalSeverityLevel.valueOf(entity.toSeverity)
                    }.getOrDefault(ThermalSeverityLevel.NONE),
                    zoneName = entity.zoneName,
                    peakTempC = entity.peakTempC,
                    deltaC = entity.deltaC,
                    fromSeverity = runCatching {
                        ThermalSeverityLevel.valueOf(entity.fromSeverity)
                    }.getOrNull(),
                    exactStatusName = entity.exactStatusName
                )
            } ?: emptyList()
    }

    /**
     * Headroom at most once per 2 s (the API only tracks slow-moving
     * sensors and throttles faster polling). Null when the device does
     * not support it (NaN).
     */
    private fun readHeadroom(): Float? {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHeadroomAtMs < HEADROOM_MIN_INTERVAL_MS) return lastHeadroom
        lastHeadroomAtMs = now
        lastHeadroom = runCatching { powerManager.getThermalHeadroom(10) }
            .getOrNull()
            ?.takeUnless { it.isNaN() }
        return lastHeadroom
    }

    /** API 35+ thresholds for the meter marks; cached, empty when unavailable. */
    private fun readHeadroomThresholds(): List<Float> {
        cachedThresholds?.let { return it }
        val thresholds = if (Build.VERSION.SDK_INT >= 35) {
            // W9.5 — getThermalHeadroomThresholds() returns
            // Map<Int, Float>, not a list: the values are the
            // thresholds. The old `.map { it.headroom }` never
            // compiled (Map.Entry has no `headroom`); latent since
            // W3.4 because Gradle never ran on this VM.
            runCatching { powerManager.thermalHeadroomThresholds }
                .getOrNull()
                ?.map { it.value }
                ?.filter { !it.isNaN() }
                ?.sorted()
                ?: emptyList()
        } else {
            emptyList()
        }
        cachedThresholds = thresholds
        return thresholds
    }

    private fun readZones(batteryTemp: Float?): List<ThermalZoneReading> {
        val zones = mutableListOf<ThermalZoneReading>()
        zones += ThermalZoneReading(
            id = "tz_bat",
            name = "Battery",
            group = ThermalZoneGroup.BATTERY,
            tempC = batteryTemp ?: 0f,
            limitC = FIXED_SCALE_TOP_C,
            history60s = historyFor("tz_bat", batteryTemp),
            rawName = "battery",
            isUnreadable = batteryTemp == null
        )
        val zoneDirs = File(THERMAL_CLASS_DIR).listFiles { file ->
            file.name.startsWith("thermal_zone")
        }?.sortedBy { it.name } ?: emptyList()
        val sysfsZones = mutableListOf<ThermalZoneReading>()
        for (zoneDir in zoneDirs) {
            val type = readTextFile(File(zoneDir, "type"))?.trim().orEmpty()
            if (type.isEmpty()) continue
            // The sticky-intent Battery zone already covers this sensor.
            if (type.equals("battery", ignoreCase = true)) continue
            val rawTemp = readTextFile(File(zoneDir, "temp"))?.trim()?.toLongOrNull() ?: continue
            val tempC = ThermalGrouping.normalizeTemp(rawTemp) ?: continue
            val limitC = readTripPointLimit(zoneDir) ?: FIXED_SCALE_TOP_C
            val group = ThermalGrouping.classifyZone(type)
            val id = "tz_" + type.lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifEmpty { zoneDir.name }
            sysfsZones += ThermalZoneReading(
                id = id,
                name = "", // Assigned below (group label + index within group).
                group = group,
                tempC = tempC,
                limitC = limitC,
                history60s = historyFor(id, tempC),
                rawName = type
            )
        }
        // Friendly names: group label alone when it is the only zone in
        // its group, otherwise "Group 1", "Group 2", ...
        val byGroup = sysfsZones.groupBy { it.group }
        for (zone in sysfsZones) {
            val siblings = byGroup[zone.group].orEmpty()
            val name = if (siblings.size == 1) {
                zone.group.label
            } else {
                "${zone.group.label} ${siblings.indexOf(zone) + 1}"
            }
            zones += zone.copy(name = name)
        }
        return zones
    }

    /** First trip point, normalised like temp; null when unreadable. */
    private fun readTripPointLimit(zoneDir: File): Float? {
        val raw = readTextFile(File(zoneDir, "trip_point_0_temp"))?.trim()?.toLongOrNull()
            ?: return null
        return ThermalGrouping.normalizeTemp(raw)
    }

    private fun historyFor(id: String, tempC: Float?): List<Float> {
        val history = zoneHistories.getOrPut(id) { ArrayDeque() }
        if (tempC != null) {
            history.addLast(tempC)
            while (history.size > HISTORY_SAMPLES) history.removeFirst()
        }
        return history.toList()
    }

    private fun readCurrentStatus(): Int =
        runCatching { powerManager.currentThermalStatus }.getOrDefault(0)

    private fun readTextFile(file: File): String? {
        return try {
            if (!file.canRead()) return null
            file.bufferedReader().useLines { it.firstOrNull() }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TAG = "RealThermalRepository"
        private const val THERMAL_CLASS_DIR = "/sys/class/thermal"
        private const val FIXED_SCALE_TOP_C = 85f
        private const val HISTORY_SAMPLES = 60
        private const val MAX_EVENTS = 50
        private const val HEADROOM_MIN_INTERVAL_MS = 2_000L
    }
}
