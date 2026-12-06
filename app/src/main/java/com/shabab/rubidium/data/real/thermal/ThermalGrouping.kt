package com.shabab.rubidium.data.real.thermal

import com.shabab.rubidium.data.model.ThermalSeverityLevel
import com.shabab.rubidium.data.model.ThermalZoneGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * W3.4 — pure thermal logic: sysfs temperature normalisation, the
 * zone grouping table, the PowerManager status mapping, headroom
 * forecasting and relative event timestamps. No Android imports, so
 * these run in plain JVM unit tests.
 */
object ThermalGrouping {

    /**
     * Normalise a raw thermal-zone temp reading. Kernels report
     * milli-°C (e.g. 42300) or plain °C (e.g. 42); values with
     * |v| > 1000 are milli-°C. Returns null for impossible readings
     * (≤ −100 °C or ≥ 200 °C) — never a −273 or a 0.
     */
    fun normalizeTemp(raw: Long): Float? {
        val celsius = if (raw > 1000 || raw < -1000) raw / 1000f else raw.toFloat()
        if (celsius <= -100f || celsius >= 200f) return null
        return celsius
    }

    /**
     * Group a raw zone type string (e.g. "tsens_tz_sensor0",
     * "battery", "kgsl-3d0"). Order matters: the first matching
     * pattern wins.
     */
    fun classifyZone(rawName: String): ThermalZoneGroup {
        val name = rawName.lowercase(Locale.US)
        return when {
            Regex("cpu|cpuss|cpu-\\d|big|little|mid|tsens_tz_sensor").containsMatchIn(name) ->
                ThermalZoneGroup.CPU_SUBSYSTEM
            Regex("gpu|gpuss|kgsl").containsMatchIn(name) ->
                ThermalZoneGroup.GPU
            Regex("battery|bat|fg|gauge").containsMatchIn(name) ->
                ThermalZoneGroup.BATTERY
            Regex("charger|chg|usb|pm.*smb|smb").containsMatchIn(name) ->
                ThermalZoneGroup.USB_PORT
            Regex("skin|shell|front|back|frame|quiet|xo.therm|case").containsMatchIn(name) ->
                ThermalZoneGroup.DEVICE_SHELL
            Regex("modem|mdm|qmi|pa|rf|sdr|transceiver").containsMatchIn(name) ->
                ThermalZoneGroup.MODEM_SUBSYSTEM
            Regex("cdsp|nsp|npu|dsp|aoss|adsp").containsMatchIn(name) ->
                ThermalZoneGroup.DSP_NPU
            Regex("camera|cam|flash").containsMatchIn(name) ->
                ThermalZoneGroup.CAMERA
            Regex("ddr|mem|dram|flash/ufs").containsMatchIn(name) ->
                ThermalZoneGroup.DDR_MEMORY
            Regex("pm\\d+|pmic|pmk|pmr").containsMatchIn(name) ->
                ThermalZoneGroup.PMICS
            else -> ThermalZoneGroup.OTHER
        }
    }

    /**
     * Map a PowerManager thermal status int (0 None, 1 Light,
     * 2 Moderate, 3 Severe, 4 Critical, 5 Emergency, 6 Shutdown) to
     * the UI's four levels. 4–6 all show as Severe; [exactStatusName]
     * keeps the exact name for the event list. Unknown values map to
     * None — the status API only defines 0–6.
     */
    fun mapThermalStatus(status: Int): ThermalSeverityLevel = when (status) {
        0 -> ThermalSeverityLevel.NONE
        1 -> ThermalSeverityLevel.LIGHT
        2 -> ThermalSeverityLevel.MODERATE
        3, 4, 5, 6 -> ThermalSeverityLevel.SEVERE
        else -> ThermalSeverityLevel.NONE
    }

    /** Exact status name for 4–6 (Critical/Emergency/Shutdown), else null. */
    fun exactStatusName(status: Int): String? = when (status) {
        4 -> "Critical"
        5 -> "Emergency"
        6 -> "Shutdown"
        else -> null
    }

    /** Forecast line for the headroom meter, from the raw fraction. */
    fun headroomForecast(
        fraction: Float,
        severity: ThermalSeverityLevel,
        hottestTempC: Float
    ): String = when (severity) {
        ThermalSeverityLevel.NONE ->
            "Nominal · ${((1f - fraction) * 100f).roundToInt()}% margin"
        ThermalSeverityLevel.LIGHT ->
            "Warm · Light clock taper near ${hottestTempC.roundToInt()}°C"
        ThermalSeverityLevel.MODERATE ->
            "Active mitigation · Reduced boost window"
        ThermalSeverityLevel.SEVERE ->
            "Heavy throttling active"
    }

    /**
     * Relative timestamp for throttling events, in the fake's style:
     * "just now", "5m ago", "2h 10m ago", "Yesterday · 21:42",
     * "Mar 4 · 21:42".
     */
    fun formatRelativeTime(epochMs: Long, nowMs: Long): String {
        val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        if (minutes < 1) return "just now"
        if (minutes < 60) return "${minutes}m ago"
        val hours = minutes / 60
        val remMinutes = minutes % 60
        if (hours < 24) {
            return if (remMinutes == 0L) "${hours}h ago" else "${hours}h ${remMinutes}m ago"
        }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val time = timeFmt.format(Date(epochMs))
        val days = hours / 24
        if (days == 1L) return "Yesterday · $time"
        val dateFmt = SimpleDateFormat("MMM d", Locale.US)
        return "${dateFmt.format(Date(epochMs))} · $time"
    }
}
