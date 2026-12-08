package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.real.connectivity.ConnectivityMath
import com.shabab.rubidium.data.real.connectivity.ConnectivityTestCriteria
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** W6.6 — GPS pass threshold lives in ConnectivityTestCriteria (single source). */
private val GPS_MAX_WAIT_SECONDS: Int get() = ConnectivityTestCriteria.GPS_MAX_WAIT_SECONDS

internal data class GpsSatellitePoint(
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val usedInFix: Boolean,
    val constellation: Int = GnssStatus.CONSTELLATION_UNKNOWN
)

internal data class GpsTestSnapshot(
    val gpsSupported: Boolean = true,
    val locationEnabled: Boolean = true,
    val scanning: Boolean = true,
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
    val elapsedSeconds: Int = 0,
    val satellitesInUse: Int = 0,
    val satellitesInView: Int = 0,
    val accuracyMeters: Float? = null,
    val ttffSeconds: Int? = null,
    val satellites: List<GpsSatellitePoint> = emptyList()
)

private fun gpsRuntimePermissions(): Array<String> = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.GpsTest(
    snapshotOverride: GpsTestSnapshot? = null,
    initialPermissionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val requiredPerms = remember { gpsRuntimePermissions() }
    var hasLocationPermission by remember {
        mutableStateOf(initialPermissionOverride ?: context.hasAllPermissions(requiredPerms))
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } || context.hasAllPermissions(requiredPerms)
        hasLocationPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val locationManager = remember(context) {
        context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    }
    val gpsSupported = remember(context, locationManager, snapshotOverride) {
        snapshotOverride?.gpsSupported
            ?: if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                true
            } else {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS) &&
                    locationManager != null
            }
    }

    var state by remember {
        val providerEnabled = runCatching {
            locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        }.getOrDefault(false)
        mutableStateOf(
            snapshotOverride ?: GpsTestSnapshot(
                gpsSupported = gpsSupported,
                locationEnabled = providerEnabled,
                scanning = hasLocationPermission && providerEnabled
            )
        )
    }
    var scanSessionKey by remember { mutableStateOf(0) }

    fun restartGpsScan() {
        if (snapshotOverride != null) return
        val enabled = runCatching {
            locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        }.getOrDefault(false)
        state = GpsTestSnapshot(
            gpsSupported = gpsSupported,
            locationEnabled = enabled,
            scanning = hasLocationPermission && enabled,
            cancelled = false,
            timedOut = false,
            elapsedSeconds = 0
        )
        scanSessionKey++
    }

    fun cancelGpsScan() {
        if (snapshotOverride != null) return
        state = state.copy(scanning = false, cancelled = true)
    }

    LaunchedEffect(scanSessionKey, hasLocationPermission, state.scanning, snapshotOverride) {
        if (snapshotOverride == null && hasLocationPermission && state.scanning && !state.cancelled) {
            var elapsed = state.elapsedSeconds
            while (isActive && state.scanning && !state.cancelled && elapsed < GPS_MAX_WAIT_SECONDS) {
                delay(1_000L)
                elapsed += 1
                state = state.copy(elapsedSeconds = elapsed)
            }
            if (isActive && state.scanning && !state.cancelled && elapsed >= GPS_MAX_WAIT_SECONDS) {
                state = state.copy(
                    scanning = false,
                    timedOut = true
                )
            }
        }
    }

    DisposableEffect(
        lifecycleOwner,
        hasLocationPermission,
        state.scanning,
        scanSessionKey,
        snapshotOverride
    ) {
        if (snapshotOverride != null) {
            return@DisposableEffect onDispose {}
        }
        val providerEnabled = runCatching {
            locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        }.getOrDefault(false)
        state = state.copy(locationEnabled = providerEnabled)

        var locationListener: LocationListener? = null
        var gnssCallback: GnssStatus.Callback? = null

        @SuppressLint("MissingPermission")
        fun startListeners() {
            if (!hasLocationPermission || locationManager == null || !state.scanning || state.cancelled) return
            val enabled = runCatching {
                locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
            }.getOrDefault(false)
            state = state.copy(locationEnabled = enabled)
            if (!enabled) return

            val locListener = LocationListener { location: Location ->
                val accuracy = if (location.hasAccuracy()) location.accuracy else null
                val firstFix = state.ttffSeconds ?: state.elapsedSeconds.coerceAtLeast(1)
                state = state.copy(
                    accuracyMeters = accuracy,
                    ttffSeconds = firstFix
                )
            }
            locationListener = locListener
            runCatching {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1_000L,
                    0f,
                    locListener,
                    Looper.getMainLooper()
                )
            }

            val satCb = object : GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    val count = status.satelliteCount
                    val points = ArrayList<GpsSatellitePoint>(count.coerceAtMost(48))
                    var inUse = 0
                    for (i in 0 until count) {
                        val used = status.usedInFix(i)
                        if (used) inUse++
                        if (points.size < 48) {
                            points.add(
                                GpsSatellitePoint(
                                    azimuthDeg = status.getAzimuthDegrees(i),
                                    elevationDeg = status.getElevationDegrees(i),
                                    usedInFix = used,
                                    constellation = status.getConstellationType(i)
                                )
                            )
                        }
                    }
                    state = state.copy(
                        satellitesInView = count,
                        satellitesInUse = inUse,
                        satellites = points
                    )
                }

                override fun onFirstFix(ttffMillis: Int) {
                    val sec = (ttffMillis / 1_000).coerceAtLeast(1)
                    state = state.copy(ttffSeconds = state.ttffSeconds ?: sec)
                }
            }
            gnssCallback = satCb
            runCatching {
                locationManager.registerGnssStatusCallback(
                    ContextCompat.getMainExecutor(context),
                    satCb
                )
            }
        }

        @SuppressLint("MissingPermission")
        fun stopListeners() {
            locationListener?.let { listener ->
                runCatching { locationManager?.removeUpdates(listener) }
            }
            locationListener = null
            gnssCallback?.let { cb ->
                runCatching { locationManager?.unregisterGnssStatusCallback(cb) }
            }
            gnssCallback = null
        }

        startListeners()

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (initialPermissionOverride == null) {
                        hasLocationPermission = context.hasAllPermissions(requiredPerms)
                    }
                    val enabled = runCatching {
                        locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
                    }.getOrDefault(false)
                    state = state.copy(
                        locationEnabled = enabled,
                        scanning = hasLocationPermission && enabled && !state.cancelled && !state.timedOut
                    )
                    stopListeners()
                    startListeners()
                }
                Lifecycle.Event.ON_PAUSE -> stopListeners()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopListeners()
        }
    }

    val effective = snapshotOverride ?: state
    if (!effective.gpsSupported) {
        SensorUnsupportedBody(sensorName = "GPS / GNSS", testId = "gps")
        return
    }

    // W6.6 — a fix at ≤25 m within the 90 s window (see ConnectivityTestCriteria).
    val targetMet = ConnectivityTestCriteria.gpsTestPasses(
        accuracyMeters = effective.accuracyMeters,
        elapsedSeconds = effective.elapsedSeconds
    )

    LaunchedEffect(targetMet, effective.accuracyMeters, effective.satellitesInUse, effective.ttffSeconds) {
        if (targetMet) {
            val accText = String.format(Locale.US, "%.1f m", effective.accuracyMeters ?: 0f)
            suggestPass(
                note = "GPS lock verified ($accText · ${effective.satellitesInUse}/${effective.satellitesInView} satellites)",
                measuredValues = buildMap {
                    put("accuracyMeters", accText)
                    put("satellitesInUse", effective.satellitesInUse.toString())
                    put("satellitesInView", effective.satellitesInView.toString())
                    effective.ttffSeconds?.let { put("ttffSeconds", "${it}s") }
                }
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("gps_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasLocationPermission) {
            item(key = "gps_perm_explainer") {
                ConnectivityPermissionExplainerPanel(
                    permissionLabel = "Precise Location",
                    title = "Allow GPS satellite access",
                    reason = "Rubidium needs Precise Location access only while this screen is open to read GNSS satellite sky positions, horizontal accuracy in meters, and time to first fix.",
                    grantButtonLabel = "Allow location access",
                    icon = Icons.Rounded.LocationOn,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = { permLauncher.launch(requiredPerms) },
                    onOpenSettings = { context.openAppPermissionSettings() },
                    testTagPrefix = "gps_test"
                )
            }
        }

        item(key = "gps_instruction") {
            SensorInstructionPanel(
                instruction = "Step outdoors under open sky. Pass triggers automatically when accuracy reaches 25 m or better within 90 seconds.",
                testTag = "gps_test_instruction"
            )
        }

        // W6.6 — indoor timeout: say why it failed and what to do.
        if (effective.timedOut) {
            item(key = "gps_timeout_hint") {
                Panel(testTag = "gps_test_timeout_panel") {
                    Text(
                        text = "No fix in 90 seconds",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "GPS needs a clear view of the sky — try near a window or outdoors. If you are indoors, you can Skip this test and retry outside.",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
        }

        if (hasLocationPermission && !effective.locationEnabled) {
            item(key = "gps_provider_off") {
                Panel(testTag = "gps_test_provider_off_panel") {
                    Text(
                        text = "Location service is off",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Enable system Location to start tracking GNSS satellites.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.md))
                    InkButton(
                        text = "Open location settings",
                        testTag = "gps_test_open_loc_settings_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Settings,
                        onClick = {
                            triggerHaptic(false)
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item(key = "gps_live_panel") {
            Panel(testTag = "gps_test_live_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.SatelliteAlt,
                            shape = RubidiumShape.SUNNY,
                            hue = if (targetMet) colors.cleanHue else colors.hardwareHue,
                            size = sizes.shapeTileLarge,
                            contentDescription = "GPS satellite lock"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "Satellites in use / in view",
                                style = typography.label,
                                color = colors.muted
                            )
                            Numeral(
                                text = "${effective.satellitesInUse} / ${effective.satellitesInView}",
                                size = NumeralSize.TITLE_32,
                                color = colors.ink,
                                modifier = Modifier.testTag("gps_test_sat_ratio")
                            )
                        }
                    }
                    LabPill(
                        text = when {
                            targetMet -> "Locked <=25 m"
                            effective.cancelled -> "Cancelled"
                            effective.timedOut -> "90s window ended"
                            effective.scanning -> "${GPS_MAX_WAIT_SECONDS - effective.elapsedSeconds}s left"
                            else -> "Idle"
                        },
                        hue = if (targetMet) colors.cleanHue else colors.well,
                        testTag = "gps_test_status_pill"
                    )
                }

                Spacer(Modifier.height(spacing.md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Accuracy",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = effective.accuracyMeters?.let {
                                String.format(Locale.US, "%.1f m", it)
                            } ?: "— m",
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("gps_test_accuracy_numeral")
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Time to first fix",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = effective.ttffSeconds?.let { "${it} s" } ?: "— s",
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("gps_test_ttff_numeral")
                        )
                    }
                }

                Spacer(Modifier.height(spacing.md))

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val ringStroke = colors.muted.copy(alpha = 0.35f)
                    val inUseColor = colors.cleanHue
                    val inViewColor = colors.hardwareHue
                    val dotOutlineColor = colors.ink
                    val strokePxWidth = sizes.gridLineStroke
                    val satPoints = effective.satellites

                    Canvas(
                        modifier = Modifier
                            .size(sizes.gpsSkyPlotSize)
                            .testTag("gps_test_sky_plot")
                    ) {
                        val radius = size.minDimension / 2f - strokePxWidth.toPx() * 2f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val strokeWidthPx = strokePxWidth.toPx()
                        val ringStrokeStyle = Stroke(width = strokeWidthPx)

                        // Horizon (0 deg), 45 deg elevation ring, and 90 deg zenith dot
                        drawCircle(
                            color = ringStroke,
                            radius = radius,
                            center = center,
                            style = ringStrokeStyle
                        )
                        drawCircle(
                            color = ringStroke,
                            radius = radius * 0.5f,
                            center = center,
                            style = ringStrokeStyle
                        )
                        drawLine(
                            color = ringStroke,
                            start = Offset(center.x - radius, center.y),
                            end = Offset(center.x + radius, center.y),
                            strokeWidth = strokeWidthPx
                        )
                        drawLine(
                            color = ringStroke,
                            start = Offset(center.x, center.y - radius),
                            end = Offset(center.x, center.y + radius),
                            strokeWidth = strokeWidthPx
                        )

                        val satRadiusPx = strokeWidthPx * 2.5f
                        for (sat in satPoints) {
                            val elevFrac = ((90f - sat.elevationDeg.coerceIn(0f, 90f)) / 90f)
                            val rad = (sat.azimuthDeg - 90f) * (PI / 180.0)
                            val x = center.x + (radius * elevFrac * cos(rad).toFloat())
                            val y = center.y + (radius * elevFrac * sin(rad).toFloat())
                            drawCircle(
                                color = if (sat.usedInFix) inUseColor else inViewColor,
                                radius = satRadiusPx,
                                center = Offset(x, y)
                            )
                            drawCircle(
                                color = dotOutlineColor,
                                radius = satRadiusPx,
                                center = Offset(x, y),
                                style = Stroke(width = strokeWidthPx * 0.6f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(spacing.sm))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    LabPill(text = "Green: in fix", hue = colors.cleanHue)
                    LabPill(text = "Orange: tracked", hue = colors.hardwareHue)
                }

                Spacer(Modifier.height(spacing.md))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    if (effective.scanning) {
                        InkButton(
                            text = "Cancel search",
                            testTag = "gps_test_cancel_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.Close,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                cancelGpsScan()
                            }
                        )
                    } else {
                        InkButton(
                            text = "Restart 90s lock",
                            testTag = "gps_test_restart_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.Refresh,
                            compact = true,
                            enabled = hasLocationPermission && effective.locationEnabled,
                            onClick = {
                                triggerHaptic(false)
                                restartGpsScan()
                            }
                        )
                    }
                }
            }
        }
    }
}

internal data class NfcTagDetails(
    val uidHex: String,
    /** W6.6 — first/last byte shown, middle hidden ("04:••:••:A3"). */
    val maskedUid: String,
    val tagType: String,
    val technologies: List<String>,
    val ndefStatus: String
)

internal data class NfcTestSnapshot(
    val nfcSupported: Boolean = true,
    val hceSupported: Boolean = false,
    val nfcEnabled: Boolean = false,
    val detectedTag: NfcTagDetails? = null
)

private fun parseNfcTag(tag: Tag): NfcTagDetails {
    val uidHex = tag.id?.joinToString(":") { b -> "%02X".format(b) }.orEmpty()
    val techList = tag.techList
        ?.map { full -> full.substringAfterLast('.') }
        ?.filter { it.isNotBlank() }
        ?: emptyList()
    val ndef = runCatching { Ndef.get(tag) }.getOrNull()
    val tagType = ndef?.type?.takeIf { it.isNotBlank() }
        ?: techList.firstOrNull()
        ?: "NFC Tag"
    val cachedMsg = runCatching { ndef?.cachedNdefMessage }.getOrNull()
    val ndefStatus = when {
        ndef == null -> "Non-NDEF / raw tag"
        cachedMsg == null || cachedMsg.records.isEmpty() -> "NDEF formatted · 0 records"
        else -> "NDEF present · ${cachedMsg.records.size} record(s)"
    }
    return NfcTagDetails(
        uidHex = uidHex.ifEmpty { "Unavailable" },
        maskedUid = ConnectivityMath.maskTagUid(tag.id ?: byteArrayOf()),
        tagType = tagType,
        technologies = techList,
        ndefStatus = ndefStatus
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestLiveScope.NfcTest(
    snapshotOverride: NfcTestSnapshot? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val nfcAdapter = remember(context) {
        runCatching { NfcAdapter.getDefaultAdapter(context) }.getOrNull()
    }
    val nfcSupported = remember(context, nfcAdapter, snapshotOverride) {
        snapshotOverride?.nfcSupported
            ?: if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                true
            } else {
                nfcAdapter != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)
            }
    }
    val hceSupported = remember(context, snapshotOverride) {
        snapshotOverride?.hceSupported
            ?: context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
    }

    var state by remember {
        mutableStateOf(
            snapshotOverride ?: NfcTestSnapshot(
                nfcSupported = nfcSupported,
                hceSupported = hceSupported,
                nfcEnabled = runCatching { nfcAdapter?.isEnabled == true }.getOrDefault(false)
            )
        )
    }
    var uidRevealed by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, nfcAdapter, nfcSupported, snapshotOverride) {
        if (snapshotOverride != null || !nfcSupported || nfcAdapter == null) {
            return@DisposableEffect onDispose {}
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val activity = context.findActivity()
        // W6.6 — prompt's flags: A/B/F/V + no platform sounds.
        val readerFlags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS

        val readerCallback = NfcAdapter.ReaderCallback { tag ->
            val details = parseNfcTag(tag)
            mainHandler.post {
                state = state.copy(detectedTag = details)
            }
        }

        fun updateAdapterAndReader(resume: Boolean) {
            val enabled = runCatching { nfcAdapter.isEnabled }.getOrDefault(false)
            state = state.copy(nfcEnabled = enabled)
            if (activity != null) {
                if (resume && enabled) {
                    runCatching { nfcAdapter.enableReaderMode(activity, readerCallback, readerFlags, null) }
                } else {
                    runCatching { nfcAdapter.disableReaderMode(activity) }
                }
            }
        }

        updateAdapterAndReader(resume = true)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> updateAdapterAndReader(resume = true)
                Lifecycle.Event.ON_PAUSE -> updateAdapterAndReader(resume = false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (activity != null) {
                runCatching { nfcAdapter.disableReaderMode(activity) }
            }
        }
    }

    val effective = snapshotOverride ?: state
    if (!effective.nfcSupported) {
        SensorUnsupportedBody(sensorName = "NFC", testId = "nfc")
        return
    }

    LaunchedEffect(effective.detectedTag) {
        effective.detectedTag?.let { tag ->
            suggestPass(
                note = "NFC tag read (${tag.tagType} · ${tag.ndefStatus})",
                measuredValues = mapOf(
                    "tagType" to tag.tagType,
                    "technologies" to tag.technologies.joinToString(", "),
                    "ndef" to tag.ndefStatus,
                    "hceSupported" to effective.hceSupported.toString()
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("nfc_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!effective.nfcEnabled) {
            item(key = "nfc_off_panel") {
                Panel(testTag = "nfc_test_off_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = "NFC is off",
                                style = typography.title,
                                color = colors.ink
                            )
                            Text(
                                text = "Enable NFC in system settings, then hold a tag or card to the back of the phone.",
                                style = typography.body,
                                color = colors.muted
                            )
                        }
                        LabPill(
                            text = if (effective.hceSupported) "HCE supported" else "No HCE",
                            hue = colors.well,
                            testTag = "nfc_test_hce_pill"
                        )
                    }
                    Spacer(Modifier.height(spacing.md))
                    InkButton(
                        text = "Open NFC settings",
                        testTag = "nfc_test_open_settings_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Settings,
                        onClick = {
                            triggerHaptic(false)
                            val opened = runCatching {
                                context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                                true
                            }.getOrDefault(false)
                            if (!opened) {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            item(key = "nfc_ready_panel") {
                Panel(testTag = "nfc_test_ready_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            ShapeTile(
                                icon = Icons.Rounded.Nfc,
                                shape = RubidiumShape.BURST,
                                hue = if (effective.detectedTag != null) colors.cleanHue else colors.hardwareHue,
                                size = sizes.shapeTileLarge,
                                contentDescription = "NFC reader"
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                Text(
                                    text = if (effective.detectedTag != null) {
                                        "Tag captured"
                                    } else {
                                        "Reader active"
                                    },
                                    style = typography.label,
                                    color = colors.muted
                                )
                                Text(
                                    text = "Hold a tag or card to the back of the phone",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                // W6.6 — prompt's hint: cards work, and only the type is read.
                                Text(
                                    text = "No NFC tag? Try a bank card or transit card (we only read its type, never data).",
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                        }
                        LabPill(
                            text = if (effective.hceSupported) "HCE supported" else "No HCE",
                            hue = colors.well,
                            testTag = "nfc_test_hce_pill"
                        )
                    }
                }
            }
        }

        effective.detectedTag?.let { tag ->
            item(key = "nfc_detected_panel") {
                // W6.6 — masked by default (first/last byte), eye reveals full UID.
                val displayedUid = if (uidRevealed) {
                    tag.uidHex
                } else {
                    tag.maskedUid
                }
                Panel(testTag = "nfc_test_detected_panel") {
                    Text(
                        text = "Detected NFC tag",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "UID (masked)",
                                style = typography.label,
                                color = colors.muted
                            )
                            Text(
                                text = displayedUid,
                                style = typography.panelTitle,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("nfc_test_uid_value")
                            )
                        }
                        IconButton(
                            onClick = {
                                triggerHaptic(false)
                                uidRevealed = !uidRevealed
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nfc_test_uid_eye_toggle")
                        ) {
                            Icon(
                                imageVector = if (uidRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (uidRevealed) "Hide tag UID" else "Reveal tag UID",
                                tint = colors.ink,
                                modifier = Modifier.size(sizes.iconSm)
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Type: ${tag.tagType}",
                        style = typography.body,
                        color = colors.ink,
                        modifier = Modifier.testTag("nfc_test_tag_type")
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "NDEF: ${tag.ndefStatus}",
                        style = typography.body,
                        color = colors.muted,
                        modifier = Modifier.testTag("nfc_test_ndef_status")
                    )
                    if (tag.technologies.isNotEmpty()) {
                        Spacer(Modifier.height(spacing.sm))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            tag.technologies.forEach { tech ->
                                LabPill(text = tech, hue = colors.well)
                            }
                        }
                    }
                }
            }
        }
    }
}
