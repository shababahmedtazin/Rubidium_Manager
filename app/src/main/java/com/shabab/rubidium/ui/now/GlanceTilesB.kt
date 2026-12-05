package com.shabab.rubidium.ui.now

import android.content.Context
import android.provider.Settings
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.NetworkTransport
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.data.model.ThermalStatus
import com.shabab.rubidium.domain.FormatUtils
import com.shabab.rubidium.domain.FormatUtils.withTabularFigures
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

private val SECURITY_WIDE_MIN_HEIGHT = 96.dp
private const val PATCH_ATTENTION_AGE_DAYS = 90L

data class HeatGlanceUi(
    val tempDisplayRounded: Int = 38,
    val tempText: String = FormatUtils.temperature(38f, decimals = 0),
    val unitSymbol: String = if (Formatters.useFahrenheit) "°F" else "°C",
    val moodLabel: String = "Cool",
    val thermalStatus: ThermalStatus = ThermalStatus.NONE,
    val tempFraction: Float = 0.36f
) {
    val isAttention: Boolean
        get() = thermalStatus == ThermalStatus.MODERATE || thermalStatus == ThermalStatus.SEVERE

    val statusLine: String
        get() = "$tempText · $moodLabel"
}

data class NetworkGlanceUi(
    val downMbps: Float = 12.4f,
    val upMbps: Float = 2.8f,
    val transport: NetworkTransport = NetworkTransport.WIFI,
    val signalBars: Int = 4,
    val useMbps: Boolean = Formatters.useMbps
) {
    private val downPair: Pair<String, String>
        get() = FormatUtils.speedValueAndUnitFromMbps(downMbps, useMbps = useMbps)

    val downText: String
        get() = downPair.first

    val downUnit: String
        get() = downPair.second

    val statusLine: String
        get() = "${transport.label} · ↑ ${FormatUtils.speedFromMbps(upMbps, useMbps = useMbps)}"
}

data class SecurityGlanceUi(
    val patchAgeDays: Long = 60L,
    val patchAgeLabel: String = FormatUtils.relativeTimeFromDays(60L),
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
    systemRepository: SystemRepository = remember { FakeSystemRepository() }
) {
    val isVisible = rememberGlanceVisible()
    val systemFlow = remember(systemRepository, isVisible) {
        systemRepository.observeSystem(SamplingRate.S_1, isPaused = !isVisible)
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
            val mood = when (snap.thermalStatus) {
                ThermalStatus.NONE -> "Cool"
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
    systemRepository: SystemRepository = remember { FakeSystemRepository() }
) {
    val isVisible = rememberGlanceVisible()
    val systemFlow = remember(systemRepository, isVisible) {
        systemRepository.observeSystem(SamplingRate.S_1, isPaused = !isVisible)
    }
    val sysRes = systemFlow.collectAsGlanceState(initialValue = ResourceState.Loading)
    val snap = (sysRes as? ResourceState.Success<SystemSnapshot>)?.data

    val state = remember(snap, Formatters.useMbps) {
        if (snap == null) {
            NetworkGlanceUi(useMbps = Formatters.useMbps)
        } else {
            val downMbps = (snap.netDownKbps * 8f / 1000f).coerceAtLeast(0.1f)
            val upMbps = (snap.netUpKbps * 8f / 1000f).coerceAtLeast(0.1f)
            val bars = when {
                downMbps >= 10f -> 4
                downMbps >= 5f -> 3
                downMbps >= 1.5f -> 2
                else -> 1
            }
            NetworkGlanceUi(
                downMbps = downMbps,
                upMbps = upMbps,
                transport = snap.netTransport,
                signalBars = bars,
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
    deviceIdentityRepository: DeviceIdentityRepository? = null
) {
    val context = LocalContext.current
    val resolvedRepo = remember(deviceIdentityRepository, context) {
        deviceIdentityRepository ?: RealDeviceIdentityRepository(context.applicationContext)
    }
    val identityFlow = remember(resolvedRepo) { resolvedRepo.observeIdentity() }
    val identity = identityFlow.collectAsGlanceState(initialValue = DeviceIdentitySnapshot(
        modelHeadline = "",
        socSummary = "",
        osSummary = "",
        socSpecs = emptyList(),
        memorySpecs = emptyList(),
        batterySpecs = emptyList(),
        systemSpecs = emptyList(),
        protectedIdentifiers = emptyList()
    ))

    val isVisible = rememberGlanceVisible()
    var devAndAdb by remember { mutableStateOf(readDeveloperAndAdbFlags(context)) }
    LaunchedEffect(isVisible, context) {
        if (!isVisible) return@LaunchedEffect
        while (isActive) {
            devAndAdb = readDeveloperAndAdbFlags(context)
            delay(1_000L)
        }
    }

    val state = remember(identity.securityPatch, identity.bootloader, devAndAdb) {
        val patchAgeDays = computePatchAgeDays(identity.securityPatch)
        val patchAgeLabel = formatPatchAgeLabel(patchAgeDays)
        val blRaw = identity.bootloader.lowercase(Locale.US)
        val blLocked = !blRaw.contains("unlock") && !blRaw.contains("orange")
        SecurityGlanceUi(
            patchAgeDays = patchAgeDays,
            patchAgeLabel = patchAgeLabel,
            bootloaderLocked = blLocked,
            developerOptionsOn = devAndAdb.first,
            usbDebuggingOn = devAndAdb.second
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

private fun readDeveloperAndAdbFlags(context: Context): Pair<Boolean, Boolean> {
    val devEnabled = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0
    }.getOrDefault(false)
    val adbEnabled = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) != 0
    }.getOrDefault(false)
    return devEnabled to adbEnabled
}

private fun computePatchAgeDays(patchStr: String): Long {
    val clean = patchStr.trim()
    if (clean.isEmpty() || clean.equals("Unavailable", ignoreCase = true)) {
        return 60L
    }
    val parsed = runCatching { LocalDate.parse(clean) }.getOrNull() ?: return 60L
    return ChronoUnit.DAYS.between(parsed, LocalDate.now()).coerceAtLeast(0L)
}

private fun formatPatchAgeLabel(ageDays: Long): String {
    if (ageDays < 0L) return "Unknown"
    return FormatUtils.relativeTimeFromDays(ageDays)
}
