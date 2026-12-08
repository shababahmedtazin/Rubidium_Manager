package com.shabab.rubidium.ui.now

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.SecurityStatus
import com.shabab.rubidium.data.SecurityStatusRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.NetworkTransport
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.ThermalStatus
import com.shabab.rubidium.data.real.RealSecurityStatusRepository
import com.shabab.rubidium.data.real.connectivity.TelephonyTelemetryReader
import com.shabab.rubidium.data.real.connectivity.WifiTelemetryReader
import com.shabab.rubidium.domain.FormatUtils
import com.shabab.rubidium.domain.FormatUtils.withTabularFigures
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlin.math.roundToInt

private val SECURITY_WIDE_MIN_HEIGHT = 96.dp
private const val PATCH_ATTENTION_AGE_DAYS = 90L

data class HeatGlanceUi(
    val tempDisplayRounded: Int = 38,
    val tempText: String = FormatUtils.temperature(38f, decimals = 0),
    val unitSymbol: String = if (Formatters.useFahrenheit) "°F" else "°C",
    val moodLabel: String = "Warm",
    val thermalStatus: ThermalStatus = ThermalStatus.NONE,
    /** W3.4 — raw °C (display units may be °F); drives the attention rule. */
    val tempC: Float = 38f,
    val tempFraction: Float = 0.36f
) {
    /** W3.4 — attention when status ≥ Moderate OR temp > 40 °C. */
    val isAttention: Boolean
        get() = thermalStatus == ThermalStatus.MODERATE || thermalStatus == ThermalStatus.SEVERE ||
            tempC > 40f

    val statusLine: String
        get() = "$tempText · $moodLabel"
}

data class NetworkGlanceUi(
    val downMbps: Float = 12.4f,
    val upMbps: Float = 2.8f,
    val transport: NetworkTransport = NetworkTransport.WIFI,
    val signalBars: Int = 4,
    /** W6.3 — mobile operator ("Grameenphone"), null on Wi-Fi or when unreadable. */
    val operatorLabel: String? = null,
    val useMbps: Boolean = Formatters.useMbps
) {
    private val downPair: Pair<String, String>
        get() = FormatUtils.speedValueAndUnitFromMbps(downMbps, useMbps = useMbps)

    val downText: String
        get() = downPair.first

    val downUnit: String
        get() = downPair.second

    val statusLine: String
        get() = if (operatorLabel != null) {
            "${transport.label} · $operatorLabel · ↑ ${FormatUtils.speedFromMbps(upMbps, useMbps = useMbps)}"
        } else {
            "${transport.label} · ↑ ${FormatUtils.speedFromMbps(upMbps, useMbps = useMbps)}"
        }
}

data class SecurityGlanceUi(
    val patchAgeDays: Long = -1L,
    val patchAgeLabel: String = "Unknown",
    val bootloaderLocked: Boolean = true,
    val developerOptionsOn: Boolean = false,
    val usbDebuggingOn: Boolean = false
) {
    val isAttention: Boolean
        get() = patchAgeDays > PATCH_ATTENTION_AGE_DAYS || usbDebuggingOn

    val headlineNumeral: String
        get() = if (patchAgeDays >= 0L) {
            val months = (patchAgeDays / 30L).coerceAtLeast(1L)
            "${FormatUtils.integer(months.toInt())}mo"
        } else {
            "—"
        }

    val statusLine: String
        get() = if (usbDebuggingOn) {
            "Patch · $patchAgeLabel · USB debug on"
        } else {
            "Patch · $patchAgeLabel"
        }
}

@Composable
fun HeatGlanceTile(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    systemRepository: SystemRepository = remember { FakeSystemRepository() },
    // W10.6 — the Settings monitoring interval (was hardcoded 1 s).
    samplingRate: SamplingRate = SamplingRate.S_1
) {
    val isVisible = rememberGlanceVisible()
    val systemFlow = remember(systemRepository, isVisible, samplingRate) {
        systemRepository.observeSystem(samplingRate, isPaused = !isVisible)
    }
    val sysRes = systemFlow.collectAsGlanceState(initialValue = ResourceState.Loading)
    val snap = (sysRes as? ResourceState.Success<SystemSnapshot>)?.data

    val state = remember(snap, Formatters.useFahrenheit) {
        if (snap == null) {
            HeatGlanceUi(
                tempText = FormatUtils.temperature(38f, useFahrenheit = Formatters.useFahrenheit, decimals = 0),
                unitSymbol = if (Formatters.useFahrenheit) "°F" else "°C"
            )
        } else {
            val rawC = snap.cpuTempC
            val (formattedValue, unitLabel) = FormatUtils.temperatureValueAndUnit(
                celsius = rawC,
                useFahrenheit = Formatters.useFahrenheit,
                decimals = 0
            )
            val displayTemp = if (Formatters.useFahrenheit) {
                (rawC * 9f / 5f + 32f).roundToInt()
            } else {
                rawC.roundToInt()
            }
            // W3.4 — at status None the mood follows the temperature:
            // <35 °C Cool, 35–40 °C Warm, >40 °C Hot.
            val mood = when (snap.thermalStatus) {
                ThermalStatus.NONE -> when {
                    rawC < 35f -> "Cool"
                    rawC <= 40f -> "Warm"
                    else -> "Hot"
                }
                ThermalStatus.LIGHT -> "Warm"
                ThermalStatus.MODERATE -> "Moderate"
                ThermalStatus.SEVERE -> "Hot"
            }
            HeatGlanceUi(
                tempDisplayRounded = displayTemp,
                tempText = "$formattedValue$unitLabel",
                unitSymbol = unitLabel,
                moodLabel = mood,
                thermalStatus = snap.thermalStatus,
                tempC = rawC,
                tempFraction = ((rawC - 20f) / 55f).coerceIn(0.08f, 1f)
            )
        }
    }

    HeatGlanceTile(
        state = state,
        onNavigateTool = onNavigateTool,
        modifier = modifier
    )
}

@Composable
fun HeatGlanceTile(
    state: HeatGlanceUi,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val hue = colors.hardwareHue

    GlanceTileBase(
        title = "Heat",
        numeralText = state.tempText,
        numeralUnit = state.moodLabel,
        statusLine = state.statusLine,
        icon = Icons.Rounded.Thermostat,
        shape = RubidiumShape.SUNNY,
        hue = hue,
        isAttention = state.isAttention,
        quickActions = listOf(
            GlanceQuickAction(
                id = "thermal",
                label = "Thermal",
                subtitle = "Sensor thermistors & throttling",
                icon = Icons.Rounded.Thermostat,
                onClick = { onNavigateTool("thermal") }
            ),
            GlanceQuickAction(
                id = "stress_test",
                label = "Stress test",
                subtitle = "Sustained thermal load check",
                icon = Icons.Rounded.Speed,
                onClick = { onNavigateTool("tests") }
            )
        ),
        onClick = { onNavigateTool("thermal") },
        testTag = "glance_tile_heat",
        modifier = modifier
    ) { contentFg, accentHue, isAttention ->
        ThermometerMiniVisual(
            levelFraction = state.tempFraction,
            contentFg = contentFg,
            fillHue = if (isAttention) contentFg else accentHue
        )
    }
}

@Composable
fun NetworkGlanceTile(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    systemRepository: SystemRepository = remember { FakeSystemRepository() },
    // W6.3 — optional shared readers (the container's). Null creates a
    // local reader from LocalContext, like SecurityGlanceTile does for
    // its repository: the tile's reads need no callbacks (cached
    // connection info / direct signalStrength getter), so a local
    // reader is safe here.
    wifiTelemetryReader: WifiTelemetryReader? = null,
    telephonyTelemetryReader: TelephonyTelemetryReader? = null,
    // W10.6 — the Settings monitoring interval (was hardcoded 1 s).
    samplingRate: SamplingRate = SamplingRate.S_1
) {
    val context = LocalContext.current
    val wifiReader = remember(wifiTelemetryReader, context) {
        wifiTelemetryReader ?: WifiTelemetryReader(context.applicationContext)
    }
    val telephonyReader = remember(telephonyTelemetryReader, context) {
        telephonyTelemetryReader ?: TelephonyTelemetryReader(context.applicationContext)
    }
    val isVisible = rememberGlanceVisible()
    val systemFlow = remember(systemRepository, isVisible, samplingRate) {
        systemRepository.observeSystem(samplingRate, isPaused = !isVisible)
    }
    val sysRes = systemFlow.collectAsGlanceState(initialValue = ResourceState.Loading)
    val snap = (sysRes as? ResourceState.Success<SystemSnapshot>)?.data

    val state = remember(snap, Formatters.useMbps) {
        if (snap == null) {
            NetworkGlanceUi(useMbps = Formatters.useMbps)
        } else {
            // W9.5 — no 0.1 Mbps floor: an idle connection reads 0,
            // not a phantom 0.1 Mbps.
            val downMbps = (snap.netDownKbps * 8f / 1000f).coerceAtLeast(0f)
            val upMbps = (snap.netUpKbps * 8f / 1000f).coerceAtLeast(0f)
            val isWifi = snap.netTransport == NetworkTransport.WIFI
            // W6.3 — real signal bars, not the old speed-derived guess:
            // Wi-Fi RSSI level from the Wi-Fi reader, mobile level from
            // the telephony reader. The speed thresholds below are only
            // the fallback when neither reader can tell us (no
            // permission / no SIM / fake mode).
            val realBars = if (isWifi) {
                wifiReader.readSignalBars()
            } else {
                telephonyReader.readMobileSignalLevel()
            }
            val bars = realBars ?: when {
                downMbps >= 10f -> 4
                downMbps >= 5f -> 3
                downMbps >= 1.5f -> 2
                else -> 1
            }
            val operator = if (isWifi) {
                null
            } else {
                telephonyReader.readOperatorText().takeIf { it.isNotBlank() && it != "—" }
            }
            NetworkGlanceUi(
                downMbps = downMbps,
                upMbps = upMbps,
                transport = snap.netTransport,
                signalBars = bars,
                operatorLabel = operator,
                useMbps = Formatters.useMbps
            )
        }
    }

    NetworkGlanceTile(
        state = state,
        onNavigateTool = onNavigateTool,
        modifier = modifier
    )
}

@Composable
fun NetworkGlanceTile(
    state: NetworkGlanceUi,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val hue = colors.appsHue
    val icon = if (state.transport == NetworkTransport.WIFI) {
        Icons.Rounded.Wifi
    } else {
        Icons.Rounded.SignalCellularAlt
    }
    val tapTarget = if (state.transport == NetworkTransport.WIFI) "wifi_analyzer" else "data-usage"

    GlanceTileBase(
        title = "Network",
        numeralText = state.downText,
        numeralUnit = state.downUnit,
        statusLine = state.statusLine,
        icon = icon,
        shape = RubidiumShape.FLOWER,
        hue = hue,
        isAttention = false,
        quickActions = listOf(
            GlanceQuickAction(
                id = "speed_test",
                label = "Speed test",
                subtitle = "HTTP ping & throughput",
                icon = Icons.Rounded.NetworkPing,
                onClick = { onNavigateTool("ping_speed_test") }
            ),
            GlanceQuickAction(
                id = "wifi_analyzer",
                label = "Wi-Fi analyzer",
                subtitle = "Channel crowding & best band",
                icon = Icons.Rounded.Wifi,
                onClick = { onNavigateTool("wifi_analyzer") }
            )
        ),
        onClick = { onNavigateTool(tapTarget) },
        testTag = "glance_tile_network",
        modifier = modifier
    ) { contentFg, accentHue, isAttention ->
        NetworkSignalMiniVisual(
            barsFilled = state.signalBars,
            downMbps = state.downMbps,
            upMbps = state.upMbps,
            useMbps = state.useMbps,
            contentFg = contentFg,
            barHue = if (isAttention) contentFg else accentHue,
            emptyColor = if (isAttention) contentFg.copy(alpha = 0.25f) else colors.well
        )
    }
}

@Composable
fun SecurityGlanceTile(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    securityRepository: SecurityStatusRepository? = null
) {
    val context = LocalContext.current
    val resolvedRepo = remember(securityRepository, context) {
        securityRepository ?: RealSecurityStatusRepository(context.applicationContext)
    }
    val statusFlow = remember(resolvedRepo) { resolvedRepo.observeSecurityStatus() }
    val status = statusFlow.collectAsGlanceState(
        initialValue = SecurityStatus(
            patchAgeDays = -1L,
            patchDate = "—",
            bootloaderLocked = null,
            developerOptionsOn = false,
            usbDebuggingOn = false
        )
    )

    val state = remember(status) {
        SecurityGlanceUi(
            patchAgeDays = status.patchAgeDays,
            patchAgeLabel = formatPatchAgeLabel(status.patchAgeDays),
            bootloaderLocked = status.bootloaderLocked ?: true,
            developerOptionsOn = status.developerOptionsOn,
            usbDebuggingOn = status.usbDebuggingOn
        )
    }

    SecurityGlanceTile(
        state = state,
        onNavigateTool = onNavigateTool,
        modifier = modifier
    )
}

@Composable
fun SecurityGlanceTile(
    state: SecurityGlanceUi,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val hue = if (state.isAttention) colors.warn else colors.cleanHue

    GlanceTileBase(
        title = "Security",
        numeralText = state.headlineNumeral,
        numeralUnit = "patch",
        statusLine = state.statusLine,
        icon = Icons.Rounded.VerifiedUser,
        shape = RubidiumShape.GEM,
        hue = hue,
        isAttention = state.isAttention,
        minHeight = SECURITY_WIDE_MIN_HEIGHT,
        quickActions = listOf(
            GlanceQuickAction(
                id = "developer_status",
                label = "Developer status",
                subtitle = "Patch, bootloader & debug flags",
                icon = Icons.Rounded.DeveloperMode,
                onClick = { onNavigateTool("device_info") }
            ),
            GlanceQuickAction(
                id = "special_access_audit",
                label = "Special access audit",
                subtitle = "Review sensitive app permissions",
                icon = Icons.Rounded.AdminPanelSettings,
                onClick = { onNavigateTool("special_access_audit") }
            )
        ),
        onClick = { onNavigateTool("device_info") },
        testTag = "glance_tile_security",
        modifier = modifier
    ) { contentFg, _, isAttention ->
        SecurityStatusDotsRow(
            patchHealthy = state.patchAgeDays <= PATCH_ATTENTION_AGE_DAYS,
            bootloaderLocked = state.bootloaderLocked,
            devOrAdbActive = state.developerOptionsOn || state.usbDebuggingOn,
            contentFg = contentFg,
            isAttention = isAttention
        )
    }
}

@Composable
private fun ThermometerMiniVisual(
    levelFraction: Float,
    contentFg: Color,
    fillHue: Color
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
    ) {
        val strokePx = sizes.gridLineStroke.toPx()
        val bulbRadius = (size.height * 0.44f).coerceAtLeast(6f)
        val bulbCenter = Offset(bulbRadius + strokePx, size.height / 2f)
        val tubeH = (size.height * 0.46f).coerceAtLeast(6f)
        val tubeTop = (size.height - tubeH) / 2f
        val tubeLeft = bulbCenter.x + bulbRadius * 0.45f
        val tubeW = (size.width - tubeLeft - strokePx).coerceAtLeast(16f)
        val corner = tubeH / 2f

        // Background tube well & crisp outline
        drawRoundRect(
            color = colors.well.copy(alpha = 0.7f),
            topLeft = Offset(tubeLeft, tubeTop),
            size = Size(tubeW, tubeH),
            cornerRadius = CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = contentFg.copy(alpha = 0.45f),
            topLeft = Offset(tubeLeft, tubeTop),
            size = Size(tubeW, tubeH),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = strokePx)
        )

        // Flat fill column
        val fillPad = 2.dp.toPx()
        val usableW = (tubeW - fillPad * 2f).coerceAtLeast(1f)
        val fillW = (usableW * levelFraction).coerceAtLeast(corner)
        drawRoundRect(
            color = fillHue,
            topLeft = Offset(tubeLeft + fillPad, tubeTop + fillPad),
            size = Size(fillW, (tubeH - fillPad * 2f).coerceAtLeast(2f)),
            cornerRadius = CornerRadius((corner - fillPad).coerceAtLeast(2f))
        )

        // Flat bulb
        drawCircle(
            color = fillHue,
            radius = bulbRadius,
            center = bulbCenter
        )
        drawCircle(
            color = contentFg.copy(alpha = 0.45f),
            radius = bulbRadius,
            center = bulbCenter,
            style = Stroke(width = strokePx)
        )
    }
}

@Composable
private fun NetworkSignalMiniVisual(
    barsFilled: Int,
    downMbps: Float,
    upMbps: Float,
    useMbps: Boolean,
    contentFg: Color,
    barHue: Color,
    emptyColor: Color
) {
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Canvas(
            modifier = Modifier
                .width(34.dp)
                .height(20.dp)
        ) {
            val totalBars = 4
            val gapPx = 3.dp.toPx()
            val barW = ((size.width - gapPx * (totalBars - 1)) / totalBars).coerceAtLeast(3f)
            val corner = radii.badge.toPx().coerceAtMost(barW / 2f)
            val fracs = floatArrayOf(0.32f, 0.54f, 0.76f, 1.0f)

            for (i in 0 until totalBars) {
                val barH = size.height * fracs[i]
                val x = i * (barW + gapPx)
                val y = size.height - barH
                drawRoundRect(
                    color = if (i < barsFilled) barHue else emptyColor,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(corner, corner)
                )
            }
        }

        Spacer(Modifier.width(spacing.sm))

        val downPair = FormatUtils.speedValueAndUnitFromMbps(downMbps, useMbps = useMbps)
        val upFormatted = FormatUtils.speedFromMbps(upMbps, useMbps = useMbps)
        Text(
            text = "↓ ${downPair.first} · ↑ $upFormatted",
            style = typography.label.withTabularFigures(),
            color = contentFg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SecurityStatusDotsRow(
    patchHealthy: Boolean,
    bootloaderLocked: Boolean,
    devOrAdbActive: Boolean,
    contentFg: Color,
    isAttention: Boolean
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val goodDot = if (isAttention) contentFg else colors.cleanHue
    val warnDot = if (isAttention) contentFg else colors.warn
    val badDot = if (isAttention) contentFg else colors.danger

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("glance_security_dots"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SecurityDotItem(
            label = "Patch",
            dotColor = if (patchHealthy) goodDot else badDot,
            textColor = contentFg,
            typography = typography.label,
            spacing = spacing.xs
        )
        SecurityDotItem(
            label = "Bootloader",
            dotColor = if (bootloaderLocked) goodDot else badDot,
            textColor = contentFg,
            typography = typography.label,
            spacing = spacing.xs
        )
        SecurityDotItem(
            label = "Dev opts",
            dotColor = if (devOrAdbActive) warnDot else goodDot,
            textColor = contentFg,
            typography = typography.label,
            spacing = spacing.xs
        )
    }
}

@Composable
private fun SecurityDotItem(
    label: String,
    dotColor: Color,
    textColor: Color,
    typography: androidx.compose.ui.text.TextStyle,
    spacing: androidx.compose.ui.unit.Dp
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SignalDot(color = dotColor)
        Text(
            text = label,
            style = typography,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatPatchAgeLabel(ageDays: Long): String {
    if (ageDays < 0L) return "Unknown"
    return FormatUtils.relativeTimeFromDays(ageDays)
}
