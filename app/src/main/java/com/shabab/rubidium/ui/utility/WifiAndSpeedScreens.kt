package com.shabab.rubidium.ui.utility

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.shabab.rubidium.data.PingHostEntry
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.SpeedTestSnapshot
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.WifiAnalyzerSnapshot
import com.shabab.rubidium.data.WifiBandFilter
import com.shabab.rubidium.data.WifiChannelBar
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.domain.FormatUtils
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

class WifiAnalyzerViewModel(
    private val utilityRepository: UtilityRepository
) : ViewModel() {

    private val bandFilterFlow = MutableStateFlow(WifiBandFilter.ALL)
    private val scanNonceFlow = MutableStateFlow(0)
    private val permissionFlow = MutableStateFlow(false)

    val bandFilter: StateFlow<WifiBandFilter> = bandFilterFlow

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ResourceState<WifiAnalyzerSnapshot>> = combine(
        bandFilterFlow,
        scanNonceFlow,
        permissionFlow
    ) { band, nonce, granted ->
        Triple(band, nonce, granted)
    }.flatMapLatest { (band, nonce, granted) ->
        utilityRepository.observeWifiAnalyzer(
            bandFilter = band,
            scanNonce = nonce,
            hasNearbyPermission = granted
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ResourceState.Loading
    )

    fun setBandFilter(filter: WifiBandFilter) {
        bandFilterFlow.value = filter
    }

    fun setNearbyPermissionGranted(granted: Boolean) {
        permissionFlow.value = granted
    }

    fun triggerScan() {
        scanNonceFlow.value += 1
    }

    class Factory(
        private val utilityRepository: UtilityRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WifiAnalyzerViewModel(utilityRepository) as T
        }
    }
}

@Composable
fun WifiAnalyzerScreen(
    viewModel: WifiAnalyzerViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialPermissionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val neededPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
    }
    var hasPermission by remember(initialPermissionOverride) {
        mutableStateOf(
            initialPermissionOverride ?: (
                ContextCompat.checkSelfPermission(context, neededPermission) == PackageManager.PERMISSION_GRANTED
                )
        )
    }
    var deniedOnce by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (!granted) deniedOnce = true
    }

    viewModel.setNearbyPermissionGranted(hasPermission)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val bandFilter by viewModel.bandFilter.collectAsStateWithLifecycle()
    val accent = colors.appsHue

    UtilityToolScaffold(
        title = "Wi-Fi Analyzer",
        overline = "Utility · Channel & Signal",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "wifi_analyzer_title",
        backTestTag = "wifi_analyzer_back_btn",
        modifier = modifier.testTag("wifi_analyzer_screen")
    ) {
        when (val s = state) {
            is ResourceState.Loading -> {
                item(key = "wifi_loading") {
                    UtilityLoadingPanel(
                        label = "Scanning Wi-Fi telemetry…",
                        accentColor = accent,
                        testTag = "wifi_loading_panel"
                    )
                }
            }
            is ResourceState.Error -> {
                item(key = "wifi_error") {
                    UtilityErrorPanel(
                        title = "Wi-Fi telemetry failed",
                        message = s.message,
                        accentColor = accent,
                        onRetry = viewModel::triggerScan,
                        testTag = "wifi_error_panel"
                    )
                }
            }
            is ResourceState.Success -> {
                val snap = s.data
                when (snap.availability) {
                    is LabAvailability.Unsupported -> {
                        item(key = "wifi_unsupported") {
                            UtilityUnsupportedPanel(
                                sensorName = "Wi-Fi radio",
                                explanation = "Wi-Fi adapter unavailable or disabled in simulated availability.",
                                testTag = "wifi_unsupported_panel"
                            )
                        }
                    }
                    is LabAvailability.NeedsPermission -> {
                        item(key = "wifi_needs_perm") {
                            UtilityPermissionExplainerPanel(
                                title = "Nearby Wi-Fi access",
                                reason = snap.availability.reason,
                                deniedOnce = deniedOnce,
                                accentColor = accent,
                                onRequestPermission = { launcher.launch(neededPermission) },
                                onOpenSettings = { openUtilityAppSettings(context) },
                                testTag = "wifi_permission_panel"
                            )
                        }
                    }
                    else -> {
                        if (snap.availability is LabAvailability.Limited) {
                            item(key = "wifi_limited") {
                                AvailabilityBanner(
                                    availability = snap.availability,
                                    testTag = "wifi_limited_banner"
                                )
                            }
                        }

                        // Signal hero panel
                        item(key = "wifi_hero") {
                            Panel(
                                hue = accent,
                                testTag = "wifi_hero_panel"
                            ) {
                                val fg = LocalContentColor.current
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LabPill(
                                        text = snap.telemetry.activeBand,
                                        hue = colors.ink,
                                        testTag = "wifi_band_pill"
                                    )
                                    ShapeTile(
                                        icon = Icons.Rounded.Wifi,
                                        shape = RubidiumShape.FLOWER,
                                        hue = colors.ink,
                                        size = sizes.shapeTileSmall,
                                        contentDescription = "Wi-Fi signal"
                                    )
                                }
                                Spacer(Modifier.height(spacing.gap))
                                Numeral(
                                    text = "${snap.telemetry.rssiDbm}",
                                    unit = "dBm",
                                    size = NumeralSize.DISPLAY_72,
                                    color = fg,
                                    modifier = Modifier.testTag("wifi_rssi_numeral")
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = "${snap.telemetry.txLinkMbps} Mbps · Channel ${snap.telemetry.channel} · ${snap.telemetry.wifiGeneration}",
                                    style = typography.label,
                                    color = colors.mutedOn(accent, fg)
                                )
                                Spacer(Modifier.height(spacing.md))
                                SegBar(
                                    progress = ((snap.telemetry.rssiDbm + 100) / 60f).coerceIn(0.08f, 1f),
                                    hue = colors.ink,
                                    trackColor = colors.surface.copy(alpha = 0.45f)
                                )
                            }
                        }

                        // Best channel suggestion
                        item(key = "wifi_best_channel") {
                            Panel(testTag = "wifi_best_channel_panel") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Best channel suggestion",
                                            style = typography.label,
                                            color = colors.muted
                                        )
                                        Spacer(Modifier.height(spacing.xs))
                                        Text(
                                            text = snap.bestChannelLabel,
                                            style = typography.title,
                                            color = colors.ink,
                                            modifier = Modifier.testTag("wifi_best_channel_label")
                                        )
                                        Spacer(Modifier.height(spacing.xs))
                                        Text(
                                            text = snap.bestChannelReason,
                                            style = typography.label,
                                            color = colors.muted
                                        )
                                    }
                                    InkButton(
                                        text = "Rescan",
                                        testTag = "wifi_rescan_btn",
                                        variant = InkButtonVariant.INK,
                                        icon = Icons.Rounded.Refresh,
                                        compact = true,
                                        onClick = viewModel::triggerScan
                                    )
                                }
                            }
                        }

                        // Band filter + Channel congestion graph
                        item(key = "wifi_channel_graph") {
                            Panel(testTag = "wifi_channel_graph_panel") {
                                Segmented(
                                    options = WifiBandFilter.entries.map { it to it.label },
                                    selected = bandFilter,
                                    onSelect = viewModel::setBandFilter,
                                    testTagPrefix = "wifi_band"
                                )
                                Spacer(Modifier.height(spacing.md))
                                Text(
                                    text = "Channel congestion",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                Spacer(Modifier.height(spacing.sm))
                                WifiChannelGraph(
                                    bars = snap.channelBars,
                                    inkColor = colors.ink,
                                    wellColor = colors.well,
                                    bestColor = colors.cleanHue,
                                    accentColor = accent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(sizes.chartHeight)
                                        .testTag("wifi_channel_canvas")
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    snap.channelBars.forEach { bar ->
                                        Text(
                                            text = "Ch${bar.channel}",
                                            style = typography.label,
                                            color = if (bar.isRecommended) colors.signalText else colors.muted
                                        )
                                    }
                                }
                            }
                        }

                        // Nearby AP list
                        item(key = "wifi_nearby_header") {
                            SectionHeader(title = "Nearby access points (${snap.telemetry.nearbyNetworks.size})")
                        }

                        if (snap.telemetry.nearbyNetworks.isEmpty()) {
                            item(key = "wifi_nearby_empty") {
                                EmptyState(
                                    title = "No APs in ${bandFilter.label}",
                                    subtitle = "Switch back to All bands or rescan to inspect surrounding channels.",
                                    accentColor = accent,
                                    actionLabel = "Show all bands",
                                    actionTestTag = "wifi_show_all_btn",
                                    onAction = { viewModel.setBandFilter(WifiBandFilter.ALL) }
                                )
                            }
                        } else {
                            items(
                                count = snap.telemetry.nearbyNetworks.size,
                                key = { idx -> snap.telemetry.nearbyNetworks[idx].id }
                            ) { idx ->
                                val ap = snap.telemetry.nearbyNetworks[idx]
                                Panel(testTag = "wifi_ap_${idx}") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = ap.ssid,
                                                style = typography.panelTitle,
                                                color = colors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Ch ${ap.channel} (${ap.band}) · ${ap.frequencyMhz} MHz · ${ap.security}",
                                                style = typography.label,
                                                color = colors.muted
                                            )
                                        }
                                        LabPill(
                                            text = "${ap.rssiDbm} dBm",
                                            hue = if (ap.rssiDbm >= -60) colors.cleanHue else colors.well
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "wifi_export") {
                            val reportText = buildString {
                                appendLine("Rubidium · Wi-Fi Analyzer (Simulated Lab telemetry)")
                                appendLine("Signal: ${snap.telemetry.rssiDbm} dBm · ${snap.telemetry.activeBand} Ch ${snap.telemetry.channel}")
                                appendLine("Best channel: ${snap.bestChannelLabel}")
                            }
                            UtilityExportFooter(
                                toolTitle = "Wi-Fi Analyzer",
                                reportText = reportText,
                                onShowSnackbar = onShowSnackbar,
                                testTag = "wifi_export_bar"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WifiChannelGraph(
    bars: List<WifiChannelBar>,
    inkColor: Color,
    wellColor: Color,
    bestColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    Canvas(modifier = modifier) {
        if (bars.isEmpty()) return@Canvas
        val gap = spacing.sm.toPx()
        val barW = ((size.width - gap * (bars.size - 1)) / bars.size).coerceAtLeast(8f)
        val corner = radii.badge.toPx()
        bars.forEachIndexed { idx, bar ->
            val x = idx * (barW + gap)
            drawRoundRect(
                color = wellColor,
                topLeft = Offset(x, 0f),
                size = Size(barW, size.height),
                cornerRadius = CornerRadius(corner, corner)
            )
            val bh = (size.height * bar.congestionScore.coerceIn(0.10f, 1f)).coerceAtLeast(barW * 0.6f)
            val fill = when {
                bar.isRecommended -> bestColor
                bar.networkCount >= 2 -> accentColor
                else -> inkColor
            }
            drawRoundRect(
                color = fill,
                topLeft = Offset(x, size.height - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(corner, corner)
            )
        }
    }
}

class PingSpeedTestViewModel(
    private val utilityRepository: UtilityRepository,
    private val preferencesRepository: PreferencesRepository? = null
) : ViewModel() {

    val hosts: StateFlow<List<PingHostEntry>> = utilityRepository
        .observePingHosts()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val speedState: StateFlow<SpeedTestSnapshot> = utilityRepository
        .observeSpeedTest()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SpeedTestSnapshot()
        )

    val preferences: StateFlow<InstrumentPreferences> =
        (preferencesRepository?.preferences ?: flowOf(InstrumentPreferences()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = InstrumentPreferences()
            )

    private val pingErrorFlow = MutableStateFlow<String?>(null)
    val pingError: StateFlow<String?> = pingErrorFlow

    fun runPings() {
        viewModelScope.launch {
            pingErrorFlow.value = null
            val result = utilityRepository.runPingChecks()
            if (result.isFailure) {
                pingErrorFlow.value = result.exceptionOrNull()?.message ?: "All ping endpoints failed."
            }
        }
    }

    fun clearError() {
        pingErrorFlow.value = null
    }

    fun addHost(label: String, hostUrl: String) {
        viewModelScope.launch {
            utilityRepository.addPingHost(label, hostUrl)
        }
    }

    fun removeHost(id: String) {
        viewModelScope.launch {
            utilityRepository.removePingHost(id)
        }
    }

    fun restoreDefaultHosts() {
        viewModelScope.launch {
            utilityRepository.restoreDefaultPingHosts()
        }
    }

    fun startSpeedTest() {
        // One test at a time; the job handle is what Cancel cancels.
        speedJob?.cancel()
        speedJob = viewModelScope.launch {
            utilityRepository.startSpeedTest()
        }
    }

    /** Cancels a running speed test (the repo honours cancellation promptly). */
    fun cancelSpeedTest() {
        speedJob?.cancel()
        speedJob = null
    }

    /** Records that the one-time data disclosure was shown and accepted. */
    fun markSpeedTestDisclosureShown() {
        viewModelScope.launch {
            preferencesRepository?.setSpeedTestDisclosureShown(true)
        }
    }

    private var speedJob: Job? = null

    class Factory(
        private val utilityRepository: UtilityRepository,
        private val preferencesRepository: PreferencesRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PingSpeedTestViewModel(
                utilityRepository = utilityRepository,
                preferencesRepository = preferencesRepository
            ) as T
        }
    }
}

@Composable
fun PingSpeedTestScreen(
    viewModel: PingSpeedTestViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    speedUnsupportedOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    val hosts by viewModel.hosts.collectAsStateWithLifecycle()
    val speed by viewModel.speedState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val pingError by viewModel.pingError.collectAsStateWithLifecycle()

    var showAddHostSheet by rememberSaveable { mutableStateOf(false) }
    var hostLabelDraft by rememberSaveable { mutableStateOf("") }
    var hostUrlDraft by rememberSaveable { mutableStateOf("https://example.com") }

    // W6.6 — one-time data disclosure + mobile-data confirm before a test.
    var showDisclosure by rememberSaveable { mutableStateOf(false) }
    var showCellularConfirm by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val isSimulated = prefs.simulatedAvailability != SimulatedAvailability.AVAILABLE
    val providerName = if (prefs.speedTestProviderId == "cloudflare") "Cloudflare" else "M-Lab NDT7"

    fun isCellularNow(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    fun requestStartSpeedTest() {
        if (!prefs.speedTestDisclosureShown) {
            showDisclosure = true
            return
        }
        if (isCellularNow()) {
            showCellularConfirm = true
            return
        }
        viewModel.startSpeedTest()
    }

    val isUnsupported = speedUnsupportedOverride
        ?: (prefs.simulatedAvailability == SimulatedAvailability.UNSUPPORTED)
    val accent = colors.cleanHue

    val reportText = remember(hosts, speed) {
        buildString {
            appendLine("Rubidium · Ping & Speed Test")
            speed.downloadMbps?.let { dl ->
                appendLine("Download: ${FormatUtils.speedFromMbps(dl)}")
            }
            speed.uploadMbps?.let { ul ->
                appendLine("Upload: ${FormatUtils.speedFromMbps(ul)}")
            }
            hosts.forEach { h ->
                val stats = if (h.avgMs != null) {
                    "avg ${h.avgMs} ms · ${h.lossPct ?: 0}% loss"
                } else {
                    h.statusNote
                }
                appendLine("- ${h.label}: $stats")
            }
        }
    }

    UtilityToolScaffold(
        title = "Ping & Speed Test",
        overline = "Utility · TCP Ping & Speed",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "ping_speed_title",
        backTestTag = "ping_speed_back_btn",
        modifier = modifier.testTag("ping_speed_screen")
    ) {
        if (isUnsupported) {
            item(key = "ping_unsupported") {
                UtilityUnsupportedPanel(
                    sensorName = "Network stack",
                    explanation = "Connectivity diagnostics disabled under simulated availability.",
                    testTag = "ping_unsupported_panel"
                )
            }
        } else if (isLoadingOverride) {
            item(key = "ping_loading") {
                UtilityLoadingPanel(
                    label = "Preparing network probes…",
                    accentColor = accent,
                    testTag = "ping_loading_panel"
                )
            }
        } else {
            // Speed Test Hero Panel
            item(key = "speed_hero_panel") {
                Panel(
                    hue = accent,
                    testTag = "speed_hero_panel"
                ) {
                    val fg = LocalContentColor.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LabPill(
                            text = when {
                                isSimulated && speed.hasRun -> "Estimated · Simulated"
                                isSimulated -> "Simulated speed UI"
                                speed.hasRun -> providerName
                                else -> "Speed test · $providerName"
                            },
                            hue = colors.ink,
                            testTag = "speed_estimated_pill"
                        )
                        ShapeTile(
                            icon = Icons.Rounded.NetworkPing,
                            shape = RubidiumShape.BURST,
                            hue = colors.ink,
                            size = sizes.shapeTileSmall,
                            contentDescription = "Ping and speed"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Download",
                                style = typography.label,
                                color = colors.mutedOn(accent, fg)
                            )
                            Numeral(
                                text = speed.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                                unit = if (speed.downloadMbps != null) "Mbps" else null,
                                size = NumeralSize.TITLE_32,
                                color = fg,
                                modifier = Modifier.testTag("speed_download_numeral")
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Upload",
                                style = typography.label,
                                color = colors.mutedOn(accent, fg)
                            )
                            Numeral(
                                text = speed.uploadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                                unit = if (speed.uploadMbps != null) "Mbps" else null,
                                size = NumeralSize.TITLE_32,
                                color = fg,
                                modifier = Modifier.testTag("speed_upload_numeral")
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = speed.phaseLabel,
                        style = typography.label,
                        color = colors.mutedOn(accent, fg)
                    )
                    Spacer(Modifier.height(spacing.md))
                    if (speed.isRunning || speed.progress > 0f) {
                        SegBar(
                            progress = speed.progress,
                            hue = colors.ink,
                            trackColor = colors.surface.copy(alpha = 0.45f)
                        )
                        Spacer(Modifier.height(spacing.md))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = if (speed.isRunning) "Running…" else "Start",
                            testTag = "speed_start_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.PlayArrow,
                            enabled = !speed.isRunning,
                            onClick = { requestStartSpeedTest() },
                            modifier = Modifier.weight(1f)
                        )
                        if (speed.isRunning) {
                            InkButton(
                                text = "Cancel",
                                testTag = "speed_cancel_btn",
                                variant = InkButtonVariant.QUIET,
                                icon = Icons.Rounded.Close,
                                onClick = viewModel::cancelSpeedTest,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (speed.historyMbps.size >= 2) {
                item(key = "speed_trace_panel") {
                    Panel(testTag = "speed_trace_panel") {
                        Text(
                            text = "Throughput trace",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(spacing.md))
                        LineChart(
                            values = speed.historyMbps,
                            lineColor = colors.ink,
                            dotColor = accent,
                            modifier = Modifier.testTag("speed_trace_chart")
                        )
                    }
                }
            }

            if (pingError != null) {
                item(key = "ping_error_panel") {
                    UtilityErrorPanel(
                        title = "TCP ping failed",
                        message = pingError ?: "Check network access and retry.",
                        accentColor = accent,
                        onRetry = {
                            viewModel.clearError()
                            viewModel.runPings()
                        },
                        testTag = "ping_error_panel"
                    )
                }
            }

            // Ping host list header & Run button
            item(key = "ping_hosts_header") {
                SectionHeader(
                    title = "TCP ping hosts",
                    actionLabel = "Add host",
                    onActionClick = { showAddHostSheet = true },
                    actionColor = colors.signalText
                )
            }

            item(key = "ping_tcp_caption") {
                Text(
                    text = "TCP connect time (not ICMP) — 10 connects to :443 per host.",
                    style = typography.label,
                    color = colors.muted
                )
            }

            item(key = "ping_run_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    InkButton(
                        text = "Run ping",
                        testTag = "ping_run_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Refresh,
                        onClick = viewModel::runPings,
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Add host",
                        testTag = "ping_add_host_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Add,
                        onClick = { showAddHostSheet = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (hosts.isEmpty()) {
                item(key = "ping_hosts_empty") {
                    EmptyState(
                        title = "No ping hosts configured",
                        subtitle = "Add a custom HTTPS endpoint or restore the default connectivity checks.",
                        accentColor = accent,
                        actionLabel = "Restore defaults",
                        actionTestTag = "ping_restore_defaults_btn",
                        onAction = viewModel::restoreDefaultHosts
                    )
                }
            } else {
                items(
                    count = hosts.size,
                    key = { idx -> hosts[idx].id }
                ) { idx ->
                    val host = hosts[idx]
                    Panel(testTag = "ping_host_${host.id}") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                SignalDot(
                                    color = when (host.reachabilityOk) {
                                        true -> colors.cleanHue
                                        false -> colors.danger
                                        null -> colors.muted
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = host.label,
                                        style = typography.panelTitle,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = host.hostUrl,
                                        style = typography.label,
                                        color = colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = host.statusNote,
                                        style = typography.label,
                                        color = colors.ink
                                    )
                                    if (host.avgMs != null) {
                                        Text(
                                            text = "min ${host.minMs} · avg ${host.avgMs} · " +
                                                "max ${host.maxMs} ms · jitter " +
                                                "${host.jitterMs} ms · ${host.lossPct}% loss",
                                            style = typography.label,
                                            color = colors.muted
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                host.latencyMs?.let { ms ->
                                    Numeral(
                                        text = "$ms",
                                        unit = "ms",
                                        size = NumeralSize.VITAL_22,
                                        color = colors.ink
                                    )
                                }
                                InkButton(
                                    text = "Remove",
                                    testTag = "ping_remove_${host.id}",
                                    variant = InkButtonVariant.ICON,
                                    icon = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove ${host.label}",
                                    onClick = { viewModel.removeHost(host.id) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "ping_export") {
                UtilityExportFooter(
                    toolTitle = "Ping & Speed Test",
                    reportText = reportText,
                    onShowSnackbar = onShowSnackbar,
                    testTag = "ping_export_bar"
                )
            }
        }
    }

    if (showDisclosure) {
        Dialog(
            title = "Before your first speed test",
            message = "This sends test data to $providerName; your IP is visible to it. " +
                "M-Lab publishes anonymised measurement data.",
            confirmLabel = "I understand",
            onConfirm = {
                showDisclosure = false
                viewModel.markSpeedTestDisclosureShown()
                if (isCellularNow()) showCellularConfirm = true else viewModel.startSpeedTest()
            },
            onDismiss = { showDisclosure = false },
            confirmTestTag = "speed_disclosure_confirm_btn",
            dismissTestTag = "speed_disclosure_dismiss_btn"
        )
    }

    if (showCellularConfirm) {
        Dialog(
            title = "You're on mobile data",
            message = "This test can use a lot of mobile data — up to ~250 MB on a typical " +
                "fast connection, more on very fast networks. Continue?",
            confirmLabel = "Use mobile data",
            onConfirm = {
                showCellularConfirm = false
                viewModel.startSpeedTest()
            },
            onDismiss = { showCellularConfirm = false },
            confirmTestTag = "speed_cellular_confirm_btn",
            dismissTestTag = "speed_cellular_dismiss_btn"
        )
    }

    if (showAddHostSheet) {
        val fieldShape = RoundedCornerShape(radii.inner)
        Sheet(
            onDismiss = { showAddHostSheet = false },
            title = "Add ping host",
            subtitle = "TCP connect to port 443 (not ICMP)",
            accentColor = accent
        ) {
            Text(text = "Display label", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            BasicTextField(
                value = hostLabelDraft,
                onValueChange = { hostLabelDraft = it },
                singleLine = true,
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
                    .testTag("ping_host_label_input")
            )
            Spacer(Modifier.height(spacing.md))
            Text(text = "Endpoint URL", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            BasicTextField(
                value = hostUrlDraft,
                onValueChange = { hostUrlDraft = it },
                singleLine = true,
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
                    .testTag("ping_host_url_input")
            )
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Add to ping list",
                testTag = "ping_host_confirm_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                onClick = {
                    if (hostUrlDraft.isNotBlank()) {
                        viewModel.addHost(hostLabelDraft, hostUrlDraft)
                        hostLabelDraft = ""
                        showAddHostSheet = false
                        onShowSnackbar("Added ping host")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
