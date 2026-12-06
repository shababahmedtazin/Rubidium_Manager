package com.shabab.rubidium.data.real.connectivity

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssCapabilities
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.shabab.rubidium.data.model.GnssConstellationKind
import com.shabab.rubidium.data.model.GnssConstellationStat
import com.shabab.rubidium.data.model.GnssSatelliteReading
import com.shabab.rubidium.data.model.GnssTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * W6.4 — real Location (GNSS) telemetry.
 *
 * Sources:
 * - [LocationManager.registerGnssStatusCallback] for the satellite
 *   list (svid, constellation, C/N0, elevation, azimuth, used-in-fix,
 *   carrier frequency) and TTFF via [GnssStatus.Callback.onFirstFix].
 * - [LocationManager.requestLocationUpdates] on GPS_PROVIDER (1 s,
 *   0 m) for the fix: accuracy, altitude, speed, bearing, vertical /
 *   speed accuracy, age, mock flag. Coordinates are formatted into
 *   the model's `coordinatesMaskedPreview` string — the UI's SpecRow
 *   masks it until the eye toggle reveals it, and it is excluded from
 *   reports (see the module's info text).
 * - [LocationManager.getGnssCapabilities] for the capability flags
 *   (read once, cached — they are static per device).
 *
 * Honesty rules, all deliberate:
 * - Satellites are deduplicated by (constellation, svid): the
 *   platform reports a dual-frequency satellite once per carrier, so
 *   counting raw entries would double-count it. The band label
 *   combines the carriers ("L1+L5"); C/N0 is the strongest carrier,
 *   used-in-fix is true if any carrier is used. Constellation counts
 *   use the deduplicated list.
 * - The dual-frequency Pill is set only when a live satellite
 *   actually carries an L5/E5a/B2a carrier — never from the chipset
 *   capability list alone.
 * - Fix state comes from [GnssMath.nextFixState] (OFF → SEARCHING →
 *   FIX while the fix is < 5 s old → LOST once > 10 s old, with
 *   5–10 s hysteresis). "3D Fix" only when the fix has an altitude.
 * - Capabilities render as "Name: Yes/No/Unknown". The int-valued
 *   [GnssCapabilities.hasAccumulatedDeltaRange] maps via the real
 *   constants (SUPPORTED=1, UNKNOWN=0, UNSUPPORTED=2 — verified
 *   against android-36; the prompt's "UNKNOWN=-1" is wrong). Every
 *   flag is read in runCatching; a flag that throws is omitted, never
 *   guessed.
 * - [Location.isMock] drives the Mock Pill. The location master
 *   switch off is Limited (the UI shows an EmptyState with a button
 *   to Location settings); no provider at all is Unsupported.
 * - Nothing here throws: every platform call is wrapped in runCatching
 *   and logged. Start/stop are idempotent; leaving the screen stops
 *   both the status callback and the location updates.
 */
class GnssTelemetryReader(context: Context) {

    private val appContext: Context = context.applicationContext

    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val lock = Any()
    private val callbackExecutor: Executor = Executors.newSingleThreadExecutor()

    // Live state from the callbacks (volatile: written on the callback
    // thread, read on the snapshot thread).
    @Volatile private var lastLocation: Location? = null
    @Volatile private var lastStatus: GnssStatus? = null
    @Volatile private var ttffMs: Long? = null
    @Volatile private var listening: Boolean = false

    private var currentFixState: GnssMath.FixState = GnssMath.FixState.OFF
    private var gnssCallback: GnssStatus.Callback? = null
    private var locationListener: LocationListener? = null

    // Capabilities are static per device; read once, lazily.
    private var cachedCapabilities: List<String>? = null

    private val _changes = MutableStateFlow(0L)
    /** Bumped on every status / location / first-fix event. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private fun bumpChanges() {
        _changes.value += 1
    }

    /** True when satellite data and coordinates are readable. */
    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(): Boolean =
        runCatching { locationManager?.isLocationEnabled == true }.getOrDefault(false)

    fun hasGpsProvider(): Boolean =
        runCatching { locationManager?.allProviders?.contains(LocationManager.GPS_PROVIDER) == true }
            .getOrDefault(false)

    /** True while Start/live is active (location updates requested). */
    fun isListening(): Boolean = listening

    /**
     * Start listening: register the GNSS status callback and request
     * GPS updates (1 s, 0 m). Idempotent; returns false when it could
     * not start (no permission, no provider, registration rejected).
     * Resets TTFF and the fix state for the new session.
     */
    fun start(): Boolean {
        synchronized(lock) {
            if (listening) return true
        }
        if (!hasLocationPermission()) return false
        val lm = locationManager ?: return false
        if (!hasGpsProvider()) return false

        val statusCallback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                lastStatus = status
                bumpChanges()
            }

            override fun onFirstFix(ttffMillis: Int) {
                ttffMs = ttffMillis.toLong()
                bumpChanges()
            }

            override fun onStarted() {
                bumpChanges()
            }

            override fun onStopped() {
                bumpChanges()
            }
        }
        val registered = runCatching {
            lm.registerGnssStatusCallback(callbackExecutor, statusCallback)
        }.getOrDefault(false)
        if (!registered) {
            Log.w(TAG, "registerGnssStatusCallback rejected")
            return false
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                lastLocation = location
                bumpChanges()
            }

            override fun onProviderEnabled(provider: String) {
                bumpChanges()
            }

            override fun onProviderDisabled(provider: String) {
                bumpChanges()
            }
        }
        val updatesOk = runCatching {
            lm.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper()
            )
            true
        }.getOrDefault(false)
        if (!updatesOk) {
            runCatching { lm.unregisterGnssStatusCallback(statusCallback) }
            Log.w(TAG, "requestLocationUpdates threw")
            return false
        }
        synchronized(lock) {
            gnssCallback = statusCallback
            locationListener = listener
            listening = true
            ttffMs = null
            currentFixState = GnssMath.FixState.SEARCHING
        }
        Log.d(TAG, "GNSS listening started")
        return true
    }

    /** Stop listening: remove updates and unregister the callback. Idempotent. */
    fun stop() {
        val (callback, listener) = synchronized(lock) {
            if (!listening) return
            listening = false
            currentFixState = GnssMath.FixState.OFF
            gnssCallback to locationListener
        }
        if (listener != null) {
            runCatching { locationManager?.removeUpdates(listener) }
                .onFailure { Log.w(TAG, "removeUpdates failed", it) }
        }
        if (callback != null) {
            runCatching { locationManager?.unregisterGnssStatusCallback(callback) }
                .onFailure { Log.w(TAG, "unregisterGnssStatusCallback failed", it) }
        }
        synchronized(lock) {
            gnssCallback = null
            locationListener = null
        }
        Log.d(TAG, "GNSS listening stopped")
    }

    /** The full telemetry snapshot for the Lab Location module. */
    fun readSnapshot(): GnssTelemetry {
        val permission = hasLocationPermission()
        val locationOn = isLocationEnabled()
        val hasGps = hasGpsProvider()
        val lm = locationManager

        val location = lastLocation
        val hasFix = location != null
        val ageMs = location?.let {
            (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000L
        }
        currentFixState = GnssMath.nextFixState(
            current = currentFixState,
            listening = listening,
            hasFix = hasFix,
            lastFixAgeMs = ageMs ?: Long.MAX_VALUE
        )
        val fixStateLabel = when (currentFixState) {
            GnssMath.FixState.OFF -> "Off"
            GnssMath.FixState.SEARCHING -> "Searching"
            GnssMath.FixState.FIX -> if (location?.hasAltitude() == true) "3D Fix" else "2D Fix"
            GnssMath.FixState.LOST -> "Fix lost"
        }

        val satellites = buildSatelliteList(lastStatus)
        val inUse = satellites.count { it.usedInFix }
        val constellationOrder = listOf(
            GnssConstellationKind.GPS,
            GnssConstellationKind.GLONASS,
            GnssConstellationKind.GALILEO,
            GnssConstellationKind.BEIDOU,
            GnssConstellationKind.QZSS,
            GnssConstellationKind.NAVIC,
            GnssConstellationKind.SBAS
        )
        val constellations = constellationOrder.mapNotNull { kind ->
            val ofKind = satellites.filter { it.constellation == kind }
            if (ofKind.isEmpty()) {
                null
            } else {
                GnssConstellationStat(
                    kind = kind,
                    inUse = ofKind.count { it.usedInFix },
                    inView = ofKind.size
                )
            }
        }
        val isDualFrequency = satellites.any { sat ->
            sat.bandLabel.split("+").any { GnssMath.isDualFrequencyBand(it) }
        }

        val enabledProviders = buildList {
            if (runCatching { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)) add("GPS")
            if (runCatching { lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true }.getOrDefault(false)) add("Network")
            if (runCatching { lm?.isProviderEnabled(LocationManager.FUSED_PROVIDER) == true }.getOrDefault(false)) add("Fused")
        }
        val providerStatus = when {
            !locationOn -> "Location off"
            enabledProviders.isEmpty() -> "No provider enabled"
            else -> "${enabledProviders.joinToString(" + ")} active"
        }

        val availability: LabAvailability = when {
            !hasGps -> LabAvailability.Unsupported
            !permission -> LabAvailability.NeedsPermission(
                permissionType = "Location (GPS / GNSS)",
                reason = "Satellite azimuth, elevation, and coordinates require fine location access.",
                worksWithoutIt = "GNSS chipset capability flags remain visible."
            )
            !locationOn -> LabAvailability.Limited(
                reason = "Location is off",
                explanation = "Turn on location to see live satellites and fix metrics. Capability flags below do not need it."
            )
            else -> LabAvailability.Available
        }

        return GnssTelemetry(
            availability = availability,
            hasLocationPermission = permission,
            fixState = fixStateLabel,
            satsInUse = inUse,
            satsInView = satellites.size,
            providerStatus = providerStatus,
            coordinatesMaskedPreview = formatCoordinates(location),
            accuracyMeters = if (location?.hasAccuracy() == true) location.accuracy else 0f,
            altitudeMeters = if (location?.hasAltitude() == true) location.altitude.toFloat() else 0f,
            speedMetersPerSec = if (location?.hasSpeed() == true) location.speed else 0f,
            mockLocationDetected = location?.isMock == true,
            capabilities = readCapabilities(),
            constellations = constellations,
            satellites = satellites,
            hasFix = hasFix,
            bearingDeg = if (location?.hasBearing() == true) location.bearing else null,
            verticalAccuracyMeters = if (location?.hasVerticalAccuracy() == true) {
                location.verticalAccuracyMeters
            } else {
                null
            },
            speedAccuracyMetersPerSec = if (location?.hasSpeedAccuracy() == true) {
                location.speedAccuracyMetersPerSecond
            } else {
                null
            },
            locationAgeMs = ageMs,
            ttffMs = ttffMs,
            isDualFrequency = isDualFrequency,
            isLocationEnabled = locationOn
        )
    }

    /**
     * One entry per unique (constellation, svid), sorted by constellation
     * then svid. A dual-frequency satellite arrives once per carrier;
     * its band label combines them ("L1+L5") and its C/N0 is the
     * strongest carrier. Entries with no readable C/N0 are dropped.
     */
    private fun buildSatelliteList(status: GnssStatus?): List<GnssSatelliteReading> {
        if (status == null || !hasLocationPermission()) return emptyList()
        val count = runCatching { status.satelliteCount }.getOrDefault(0)
        if (count <= 0) return emptyList()
        data class RawSat(
            val kind: GnssConstellationKind,
            val svid: Int,
            val azimuth: Float,
            val elevation: Float,
            val cn0: Float,
            val used: Boolean,
            val band: String
        )
        val raw = (0 until count.coerceAtMost(MAX_SATELLITES)).mapNotNull { index ->
            runCatching {
                val kind = GnssMath.constellationKind(status.getConstellationType(index))
                val band = if (status.hasCarrierFrequencyHz(index)) {
                    GnssMath.carrierBandLabel(kind, status.getCarrierFrequencyHz(index))
                } else {
                    "—"
                }
                RawSat(
                    kind = kind,
                    svid = status.getSvid(index),
                    azimuth = status.getAzimuthDegrees(index),
                    elevation = status.getElevationDegrees(index),
                    cn0 = status.getCn0DbHz(index),
                    used = status.usedInFix(index),
                    band = band
                )
            }.getOrNull()
        }.filter { it.cn0 > 0f }
        val constellationRank = mapOf(
            GnssConstellationKind.GPS to 0,
            GnssConstellationKind.GLONASS to 1,
            GnssConstellationKind.GALILEO to 2,
            GnssConstellationKind.BEIDOU to 3,
            GnssConstellationKind.QZSS to 4,
            GnssConstellationKind.NAVIC to 5,
            GnssConstellationKind.SBAS to 6
        )
        return raw.groupBy { it.kind to it.svid }
            .map { (_, entries) ->
                val strongest = entries.maxByOrNull { it.cn0 } ?: entries.first()
                val bands = entries.map { it.band }.filter { it != "—" }.distinct()
                GnssSatelliteReading(
                    prn = GnssMath.prnLabel(strongest.kind, strongest.svid),
                    constellation = strongest.kind,
                    azimuthDeg = strongest.azimuth,
                    elevationDeg = strongest.elevation,
                    cn0DbHz = strongest.cn0,
                    usedInFix = entries.any { it.used },
                    bandLabel = if (bands.isEmpty()) "—" else bands.joinToString("+")
                )
            }
            .sortedWith(
                compareBy<GnssSatelliteReading> { constellationRank[it.constellation] ?: 99 }
                    .thenBy { it.prn }
            )
    }

    /** "23.8103° N, 90.4125° E" — the UI masks this until the eye toggle. "—" with no fix. */
    private fun formatCoordinates(location: Location?): String {
        if (location == null) return "—"
        val lat = location.latitude
        val lon = location.longitude
        val latHemi = if (lat >= 0) "N" else "S"
        val lonHemi = if (lon >= 0) "E" else "W"
        return String.format(
            Locale.US, "%.4f° %s, %.4f° %s",
            kotlin.math.abs(lat), latHemi, kotlin.math.abs(lon), lonHemi
        )
    }

    /**
     * Capability flags as "Name: Yes/No/Unknown", cached after the
     * first read. A flag that throws (method absent on this API level)
     * is omitted. The int-valued accumulated-delta-range maps via the
     * real constants (SUPPORTED=1, UNKNOWN=0, UNSUPPORTED=2).
     */
    private fun readCapabilities(): List<String> {
        cachedCapabilities?.let { return it }
        val caps = locationManager?.gnssCapabilities ?: return emptyList()
        val out = mutableListOf<String>()
        fun boolFlag(label: String, read: () -> Boolean) {
            runCatching { read() }.onSuccess { out += "$label: ${if (it) "Yes" else "No"}" }
        }
        fun intFlag(label: String, read: () -> Int) {
            runCatching { read() }.onSuccess {
                val value = when (it) {
                    GnssCapabilities.CAPABILITY_SUPPORTED -> "Yes"
                    GnssCapabilities.CAPABILITY_UNSUPPORTED -> "No"
                    else -> "Unknown"
                }
                out += "$label: $value"
            }
        }
        boolFlag("Scheduling", caps::hasScheduling)
        boolFlag("MSB", caps::hasMsb)
        boolFlag("MSA", caps::hasMsa)
        boolFlag("Single-shot fix", caps::hasSingleShotFix)
        boolFlag("On-demand time", caps::hasOnDemandTime)
        boolFlag("Geofencing", caps::hasGeofencing)
        boolFlag("Measurements", caps::hasMeasurements)
        boolFlag("Navigation messages", caps::hasNavigationMessages)
        boolFlag("Antenna info", caps::hasAntennaInfo)
        boolFlag("Measurement corrections", caps::hasMeasurementCorrections)
        boolFlag("Corrections: excess path", caps::hasMeasurementCorrectionsExcessPathLength)
        boolFlag("Corrections: driving", caps::hasMeasurementCorrectionsForDriving)
        boolFlag("Corrections: LOS sats", caps::hasMeasurementCorrectionsLosSats)
        boolFlag("Corrections: reflecting plane", caps::hasMeasurementCorrectionsReflectingPlane)
        boolFlag("Correlation vectors", caps::hasMeasurementCorrelationVectors)
        boolFlag("Satellite blocklist", caps::hasSatelliteBlocklist)
        boolFlag("Low-power mode", caps::hasLowPowerMode)
        intFlag("Accumulated delta range", caps::hasAccumulatedDeltaRange)
        boolFlag("Power: total", caps::hasPowerTotal)
        boolFlag("Power: single-band acq.", caps::hasPowerSinglebandAcquisition)
        boolFlag("Power: single-band track.", caps::hasPowerSinglebandTracking)
        boolFlag("Power: multi-band acq.", caps::hasPowerMultibandAcquisition)
        boolFlag("Power: multi-band track.", caps::hasPowerMultibandTracking)
        boolFlag("Power: other modes", caps::hasPowerOtherModes)
        boolFlag("Satellite PVT", caps::hasSatellitePvt)
        val signalTypes = runCatching { caps.gnssSignalTypes }.getOrNull().orEmpty()
        if (signalTypes.isNotEmpty()) {
            out += "Signal types: ${signalTypes.size}"
        }
        cachedCapabilities = out
        return out
    }

    companion object {
        private const val TAG = "GnssTelemetryReader"
        private const val MAX_SATELLITES = 128
    }
}
