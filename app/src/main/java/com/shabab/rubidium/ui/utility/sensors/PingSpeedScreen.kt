package com.shabab.rubidium.ui.utility.sensors

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.PingHostEntry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.utility.UtilityErrorPanel
import com.shabab.rubidium.ui.utility.UtilityExportFooter
import com.shabab.rubidium.ui.utility.UtilityLoadingPanel
import com.shabab.rubidium.ui.utility.UtilityToolScaffold
import com.shabab.rubidium.ui.utility.UtilityUnsupportedPanel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

private const val PING_TIMEOUT_MS = 3_000
private const val MAX_SPEED_TRACE_POINTS = 120

private fun defaultPingHosts(): List<PingHostEntry> = listOf(
    PingHostEntry(id = "host_cf", label = "Cloudflare DNS", hostUrl = "https://1.1.1.1"),
    PingHostEntry(id = "host_google_dns", label = "Google DNS", hostUrl = "https://dns.google"),
    PingHostEntry(id = "host_google", label = "Google Web", hostUrl = "https://www.google.com")
)

@Composable
fun PingSpeedScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    networkSupportedOverride: Boolean? = null,
    isLoadingOverride: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val triggerHaptic = rememberInstrumentHaptic()

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val accent = colors.hardwareHue

    val connectivityManager = remember(context) {
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }
    val isUnsupported = networkSupportedOverride == false || connectivityManager == null

    var isLoading by remember(isLoadingOverride) { mutableStateOf(isLoadingOverride) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val hosts = remember { mutableStateListOf<PingHostEntry>().apply { addAll(defaultPingHosts()) } }
    var isPinging by remember { mutableStateOf(false) }
    var pingJob by remember { mutableStateOf<Job?>(null) }

    var isSpeedRunning by remember { mutableStateOf(false) }
    var speedJob by remember { mutableStateOf<Job?>(null) }
    var speedPhase by remember { mutableStateOf("Ready · Simulated until backend") }
    var speedProgress by remember { mutableFloatStateOf(0f) }
    var downloadMbps by remember { mutableStateOf<Float?>(null) }
    var uploadMbps by remember { mutableStateOf<Float?>(null) }
    var speedPingMs by remember { mutableStateOf<Int?>(null) }
    var speedJitterMs by remember { mutableStateOf<Int?>(null) }
    val speedTrace = remember { mutableStateListOf<Float>() }

    var showAddHostSheet by remember { mutableStateOf(false) }
    var newHostLabel by rememberSaveable { mutableStateOf("") }
    var newHostUrl by rememberSaveable { mutableStateOf("https://") }

    fun cancelActiveJobs() {
        pingJob?.cancel()
        pingJob = null
        if (isPinging) {
            isPinging = false
            for (i in hosts.indices) {
                if (hosts[i].isChecking) {
                    hosts[i] = hosts[i].copy(isChecking = false, statusNote = "Cancelled")
                }
            }
        }
        speedJob?.cancel()
        speedJob = null
        if (isSpeedRunning) {
            isSpeedRunning = false
            speedPhase = "Paused · Tap Start"
        }
    }

    // Cancel running HTTP pings / simulated speed test in ON_STOP or disposal
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                cancelActiveJobs()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancelActiveJobs()
        }
    }

    fun startHttpPings() {
        if (hosts.isEmpty()) {
            onShowSnackbar("Add at least one host first")
            return
        }
        if (!hasActiveNetwork(connectivityManager)) {
            errorMessage = "No active network connection. Connect to Wi-Fi or mobile data and retry."
            return
        }
        errorMessage = null
        pingJob?.cancel()
        isPinging = true
        pingJob = scope.launch {
            try {
                for (index in hosts.indices) {
                    if (!isActive) break
                    val target = hosts[index]
                    hosts[index] = target.copy(isChecking = true, statusNote = "Pinging (3s timeout)…")
                    val result = executeHttpPing(target.hostUrl, PING_TIMEOUT_MS)
                    hosts[index] = target.copy(
                        latencyMs = result.latencyMs,
                        reachabilityOk = result.reachabilityOk,
                        statusNote = result.note,
                        isChecking = false
                    )
                }
            } catch (_: CancellationException) {
                for (i in hosts.indices) {
                    if (hosts[i].isChecking) {
                        hosts[i] = hosts[i].copy(isChecking = false, statusNote = "Cancelled")
                    }
                }
            } finally {
                isPinging = false
                pingJob = null
            }
        }
    }

    fun startFakeSpeedTest() {
        speedJob?.cancel()
        isSpeedRunning = true
        speedTrace.clear()
        speedProgress = 0f
        downloadMbps = 0f
        uploadMbps = 0f
        speedJob = scope.launch {
            try {
                speedPhase = "Estimated · Latency & jitter"
                delay(500L)
                speedPingMs = 19
                speedJitterMs = 4
                speedProgress = 0.2f

                val dlSteps = listOf(42.4f, 68.1f, 84.6f, 92.3f, 96.8f, 94.5f)
                speedPhase = "Estimated · Simulated download"
                for (step in dlSteps) {
                    if (!isActive) return@launch
                    delay(500L)
                    downloadMbps = step
                    if (speedTrace.size >= MAX_SPEED_TRACE_POINTS) speedTrace.removeAt(0)
                    speedTrace.add(step)
                    speedProgress = (speedProgress + 0.07f).coerceAtMost(0.62f)
                }

                val ulSteps = listOf(18.2f, 27.6f, 34.4f, 38.9f, 37.2f)
                speedPhase = "Estimated · Simulated upload"
                for (step in ulSteps) {
                    if (!isActive) return@launch
                    delay(500L)
                    uploadMbps = step
                    if (speedTrace.size >= MAX_SPEED_TRACE_POINTS) speedTrace.removeAt(0)
                    speedTrace.add(step)
                    speedProgress = (speedProgress + 0.07f).coerceAtMost(0.98f)
                }

                speedProgress = 1f
                speedPhase = "Complete · Fake results until backend phase"
            } finally {
                isSpeedRunning = false
                speedJob = null
            }
        }
    }

    UtilityToolScaffold(
        title = "Ping & speed",
        overline = "Hardware · Network",
        plateHue = accent,
        onBack = onBack,
        titleTestTag = "ping_speed_title",
        backTestTag = "ping_speed_back_btn",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Restore default hosts",
                testTag = "ping_restore_hosts_btn",
                onClick = {
                    triggerHaptic(false)
                    cancelActiveJobs()
                    hosts.clear()
                    hosts.addAll(defaultPingHosts())
                    errorMessage = null
                    isLoading = false
                    onShowSnackbar("Restored 3 default hosts")
                }
            )
        },
        modifier = modifier
    ) {
        when {
            isUnsupported -> {
                item(key = "ping_unsupported") {
                    UtilityUnsupportedPanel(
                        sensorName = "Network stack",
                        explanation = "ConnectivityManager is unavailable on this device.",
                        testTag = "ping_unsupported_panel"
                    )
                }
            }
            isLoading -> {
                item(key = "ping_loading") {
                    UtilityLoadingPanel(
                        label = "Preparing network probes…",
                        accentColor = accent,
                        testTag = "ping_loading_panel"
                    )
                }
            }
            errorMessage != null -> {
                item(key = "ping_error") {
                    UtilityErrorPanel(
                        title = "Network check unavailable",
                        message = errorMessage ?: "No active network",
                        accentColor = accent,
                        onRetry = {
                            triggerHaptic(false)
                            errorMessage = null
                            startHttpPings()
                        },
                        testTag = "ping_error_panel"
                    )
                }
            }
            else -> {
                // Download & Upload Numerals + Start button (fake results until backend phase)
                item(key = "speed_numerals") {
                    Panel(hue = accent, testTag = "speed_hero_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LabPill(
                                text = "Estimated · Simulated speed",
                                hue = colors.ink,
                                testTag = "speed_estimated_pill"
                            )
                            ShapeTile(
                                icon = Icons.Rounded.NetworkCheck,
                                shape = RubidiumShape.COOKIE_9,
                                hue = colors.ink,
                                size = sizes.shapeTileSmall,
                                contentDescription = "Speed test"
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Text(text = "Download", style = typography.label, color = colors.ink)
                                Numeral(
                                    text = downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                                    unit = "Mbps",
                                    size = NumeralSize.TITLE_32,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("speed_download_numeral")
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Text(text = "Upload", style = typography.label, color = colors.ink)
                                Numeral(
                                    text = uploadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                                    unit = "Mbps",
                                    size = NumeralSize.TITLE_32,
                                    color = colors.ink,
                                    modifier = Modifier.testTag("speed_upload_numeral")
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = buildString {
                                append(speedPhase)
                                speedPingMs?.let { append(" · ${it} ms ping") }
                                speedJitterMs?.let { append(" · ${it} ms jitter") }
                            },
                            style = typography.label,
                            color = colors.ink
                        )
                        if (isSpeedRunning || speedProgress > 0f) {
                            Spacer(Modifier.height(spacing.sm))
                            SegBar(
                                progress = speedProgress,
                                hue = colors.ink,
                                trackColor = colors.surface.copy(alpha = 0.45f)
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        InkButton(
                            text = if (isSpeedRunning) "Stop" else "Start",
                            testTag = "speed_start_btn",
                            variant = InkButtonVariant.INK,
                            icon = if (isSpeedRunning) Icons.Rounded.Close else Icons.Rounded.PlayArrow,
                            onClick = {
                                triggerHaptic(false)
                                if (isSpeedRunning) {
                                    speedJob?.cancel()
                                    isSpeedRunning = false
                                    speedPhase = "Stopped"
                                } else {
                                    startFakeSpeedTest()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (speedTrace.size >= 2) {
                    item(key = "speed_trace_chart") {
                        Panel(testTag = "speed_trace_panel") {
                            SectionHeader(
                                title = "Throughput trace",
                                actionLabel = "Estimated Mbps",
                                actionColor = accent
                            )
                            Spacer(Modifier.height(spacing.sm))
                            LineChart(
                                values = speedTrace.toList(),
                                lineColor = colors.ink,
                                dotColor = accent,
                                modifier = Modifier.testTag("speed_trace_chart")
                            )
                        }
                    }
                }

                // Real cancellable HTTP ping to configurable host list
                item(key = "http_ping_hosts") {
                    Panel(testTag = "ping_hosts_panel") {
                        SectionHeader(
                            title = "HTTP ping (${hosts.size} hosts · 3s timeout)",
                            actionLabel = "Add host",
                            onActionClick = {
                                triggerHaptic(false)
                                showAddHostSheet = true
                            },
                            actionColor = accent
                        )
                        Spacer(Modifier.height(spacing.sm))
                        if (hosts.isEmpty()) {
                            Text(
                                text = "Host list is empty. Add a custom HTTP/HTTPS host or tap Refresh in the header to restore the 3 defaults.",
                                style = typography.body,
                                color = colors.muted,
                                modifier = Modifier.testTag("ping_hosts_empty")
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                hosts.forEach { host ->
                                    val statusHue = when {
                                        host.isChecking -> accent
                                        host.reachabilityOk == true -> colors.cleanHue
                                        host.reachabilityOk == false -> colors.danger
                                        else -> colors.muted
                                    }
                                    ListRow(
                                        title = host.label,
                                        subtitle = "${host.hostUrl} · ${host.statusNote}",
                                        icon = Icons.Rounded.Public,
                                        shape = RubidiumShape.GEM,
                                        hue = statusHue,
                                        testTag = "ping_host_row_${host.id}",
                                        onClick = {
                                            triggerHaptic(false)
                                            onShowSnackbar("${host.label}: ${host.statusNote}")
                                        },
                                        trailingContent = {
                                            LabPill(
                                                text = host.latencyMs?.let { "$it ms" } ?: if (host.isChecking) "…" else "Idle",
                                                hue = statusHue
                                            )
                                            Spacer(Modifier.width(spacing.xs))
                                            InkButton(
                                                text = "Remove host",
                                                testTag = "ping_remove_${host.id}",
                                                variant = InkButtonVariant.ICON,
                                                icon = Icons.Rounded.DeleteOutline,
                                                enabled = !isPinging,
                                                contentDescription = "Remove ${host.label}",
                                                onClick = {
                                                    triggerHaptic(false)
                                                    hosts.removeAll { it.id == host.id }
                                                }
                                            )
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(spacing.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            InkButton(
                                text = if (isPinging) "Cancel ping" else "Run HTTP ping",
                                testTag = "ping_run_cancel_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = if (isPinging) colors.danger else accent,
                                icon = if (isPinging) Icons.Rounded.Close else Icons.Rounded.PlayArrow,
                                onClick = {
                                    triggerHaptic(false)
                                    if (isPinging) {
                                        pingJob?.cancel()
                                    } else {
                                        startHttpPings()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            InkButton(
                                text = "Add",
                                testTag = "ping_add_host_btn",
                                variant = InkButtonVariant.QUIET,
                                icon = Icons.Rounded.Add,
                                enabled = !isPinging,
                                onClick = {
                                    triggerHaptic(false)
                                    showAddHostSheet = true
                                }
                            )
                        }
                    }
                }

                item(key = "ping_export") {
                    val hostSummary = hosts.joinToString("\n") {
                        "${it.label} (${it.hostUrl}): ${it.latencyMs?.let { ms -> "$ms ms" } ?: it.statusNote}"
                    }
                    UtilityExportFooter(
                        toolTitle = "Ping & speed",
                        reportText = "Rubidium Ping & Speed\n" +
                            "Speed (Estimated/Simulated): Down ${downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"} Mbps · " +
                            "Up ${uploadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"} Mbps\n" +
                            hostSummary,
                        onShowSnackbar = onShowSnackbar,
                        testTag = "ping_export_bar"
                    )
                }
            }
        }
    }

    if (showAddHostSheet) {
        Sheet(
            onDismiss = { showAddHostSheet = false },
            title = "Add HTTP ping host",
            subtitle = "Uses a 3-second cancellable HTTP probe",
            accentColor = accent
        ) {
            val fieldShape = RoundedCornerShape(radii.inner)
            Text(text = "Label", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.buttonHeight)
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.sm),
                contentAlignment = Alignment.CenterStart
            ) {
                if (newHostLabel.isEmpty()) {
                    Text(text = "e.g., Quad9 DNS", style = typography.body, color = colors.muted)
                }
                BasicTextField(
                    value = newHostLabel,
                    onValueChange = { newHostLabel = it },
                    singleLine = true,
                    textStyle = typography.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ping_add_label_input")
                )
            }
            Spacer(Modifier.height(spacing.gap))
            Text(text = "URL (https:// or http://)", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.buttonHeight)
                    .clip(fieldShape)
                    .background(colors.well, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.sm),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = newHostUrl,
                    onValueChange = { newHostUrl = it },
                    singleLine = true,
                    textStyle = typography.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ping_add_url_input")
                )
            }
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = "Save host",
                testTag = "ping_add_confirm_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                enabled = newHostUrl.trim().length > 8,
                onClick = {
                    val cleanUrl = newHostUrl.trim().let { raw ->
                        if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
                    }
                    val label = newHostLabel.trim().ifEmpty {
                        runCatching { URL(cleanUrl).host }.getOrDefault(cleanUrl)
                    }
                    hosts.add(
                        PingHostEntry(
                            id = "host_${SystemClock.elapsedRealtime()}",
                            label = label,
                            hostUrl = cleanUrl
                        )
                    )
                    newHostLabel = ""
                    newHostUrl = "https://"
                    showAddHostSheet = false
                    onShowSnackbar("Added $label")
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private data class HttpPingOutcome(
    val latencyMs: Int?,
    val reachabilityOk: Boolean,
    val note: String
)

private suspend fun executeHttpPing(rawUrl: String, timeoutMs: Int): HttpPingOutcome =
    withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        val startNs = System.nanoTime()
        try {
            val url = URL(rawUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
            }
            val code = connection.responseCode
            val elapsedMs = (((System.nanoTime() - startNs) / 1_000_000.0).roundToInt()).coerceAtLeast(1)
            val ok = code in 200..399 || code == 405
            HttpPingOutcome(
                latencyMs = elapsedMs,
                reachabilityOk = ok,
                note = "HTTP $code · $elapsedMs ms"
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            HttpPingOutcome(
                latencyMs = null,
                reachabilityOk = false,
                note = e.javaClass.simpleName
            )
        } finally {
            connection?.disconnect()
        }
    }

private fun hasActiveNetwork(connectivityManager: ConnectivityManager?): Boolean {
    connectivityManager ?: return false
    val network = connectivityManager.activeNetwork ?: return false
    val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
