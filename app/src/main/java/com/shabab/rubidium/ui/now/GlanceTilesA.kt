package com.shabab.rubidium.ui.now

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.model.BatteryTelemetry
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.StorageBreakdownCategory
import com.shabab.rubidium.data.model.StorageVolume
import com.shabab.rubidium.data.model.SystemSnapshot
import com.shabab.rubidium.domain.FormatUtils
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.files.FilesViewModel
import kotlin.math.roundToInt

private val BATTERY_WIDE_MIN_HEIGHT = 132.dp
private const val BATTERY_ATTENTION_BELOW_PCT = 20
private const val STORAGE_ATTENTION_ABOVE_PCT = 90f
private const val MEMORY_ATTENTION_ABOVE_PCT = 88f // W2.2: attention when Available < 12% of Total

data class BatteryGlanceUi(
    val levelPercent: Int = 82,
    val wattsRounded: Int = 18,
    val isCharging: Boolean = true,
    val timeEstimateLabel: String = "40 min to full"
) {
    val isAttention: Boolean
        get() = levelPercent < BATTERY_ATTENTION_BELOW_PCT

    val statusLine: String
        get() = "${FormatUtils.integer(wattsRounded)} W · $timeEstimateLabel"
}

data class StorageGlanceUi(
    val freeGbRounded: Int = 38,
    val usedPercent: Float = 85f,
    val usedBytes: Long = 218L * 1_000_000_000L,
    val freeBytes: Long = freeGbRounded.toLong() * 1_000_000_000L,
    val categoryFractions: List<Float> = listOf(0.28f, 0.24f, 0.19f, 0.14f)
) {
    val isAttention: Boolean
        get() = usedPercent > STORAGE_ATTENTION_ABOVE_PCT

    val freeHeadline: String
        get() = FormatUtils.bytes(freeBytes)

    val statusLine: String
        get() = "${FormatUtils.percent(usedPercent)} used · ${FormatUtils.bytes(usedBytes)}"
}

data class MemoryGlanceUi(
    val freeGb: Float = 3.1f,
    val usedGb: Float = 8.9f,
    val totalGb: Float = 12.0f,
    val usedPercent: Float = 74f,
    val freeBytes: Long = (freeGb * 1_000_000_000f).toLong(),
    val usedBytes: Long = (usedGb * 1_000_000_000f).toLong(),
    val totalBytes: Long = (totalGb * 1_000_000_000f).toLong()
) {
    val isAttention: Boolean
        get() = usedPercent > MEMORY_ATTENTION_ABOVE_PCT

    val freeText: String
        get() = FormatUtils.bytes(freeBytes)

    val statusLine: String
        get() = "${FormatUtils.bytes(usedBytes)} / ${FormatUtils.bytes(totalBytes)} used · ${FormatUtils.percent(usedPercent)}"
}

@Composable
fun BatteryGlanceTile(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    hardwareRepository: HardwareRepository = remember { FakeHardwareRepository() }
) {
    val batteryFlow = remember(hardwareRepository) {
        hardwareRepository.observeBatteryTelemetry()
    }
    val resource = batteryFlow.collectAsGlanceState(initialValue = ResourceState.Loading)
    val telemetry = (resource as? ResourceState.Success<BatteryTelemetry>)?.data

    val state = remember(telemetry) {
        if (telemetry == null) {
            BatteryGlanceUi()
        } else {
            BatteryGlanceUi(
                levelPercent = telemetry.levelPercent.roundToInt().coerceIn(0, 100),
                // W9.5 — no 1 W floor: the real repository already
                // reports 0 W while discharging, and the old
                // coerceAtLeast(1) invented "1 W" on a phone that was
                // not charging at all.
                wattsRounded = telemetry.chargeWatts.roundToInt().coerceAtLeast(0),
                isCharging = telemetry.isCharging,
                timeEstimateLabel = telemetry.timeEstimateLabel
            )
        }
    }

    BatteryGlanceTile(
        state = state,
        onNavigateTool = onNavigateTool,
        modifier = modifier
    )
}

@Composable
fun BatteryGlanceTile(
    state: BatteryGlanceUi,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val hue = colors.hardwareHue

    GlanceTileBase(
        title = "Battery",
        numeralText = FormatUtils.integer(state.levelPercent),
        numeralUnit = "%",
        statusLine = state.statusLine,
        icon = Icons.Rounded.BatteryChargingFull,
        shape = RubidiumShape.PILL,
        hue = hue,
        isAttention = state.isAttention,
        minHeight = BATTERY_WIDE_MIN_HEIGHT,
        quickActions = listOf(
            GlanceQuickAction(
                id = "battery_stats",
                label = "Battery statistics",
                subtitle = "Active & idle drain, deep sleep & curve",
                icon = Icons.Rounded.BatteryChargingFull,
                onClick = { onNavigateTool("battery-stats") }
            ),
            GlanceQuickAction(
                id = "charger_tester",
                label = "Charger tester",
                subtitle = "Live W / V / mA meter",
                icon = Icons.Rounded.ElectricalServices,
                onClick = { onNavigateTool("charger_tester") }
            ),
            GlanceQuickAction(
                id = "battery_log",
                label = "Battery log",
                subtitle = "Snapshots & 30-day trend",
                icon = Icons.Rounded.BatteryChargingFull,
                onClick = { onNavigateTool("battery_log") }
            )
        ),
        onClick = { onNavigateTool("battery") },
        testTag = "glance_tile_battery",
        modifier = modifier
    ) { contentFg, accentHue, isAttention ->
        BatteryMiniVisual(
            levelFraction = (state.levelPercent / 100f).coerceIn(0f, 1f),
            isCharging = state.isCharging,
            contentFg = contentFg,
            fillHue = if (isAttention) contentFg else accentHue
        )
    }
}

@Composable
fun StorageGlanceTile(
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier,
    fileRepository: FileRepository = remember { FakeFileRepository() },
    systemRepository: SystemRepository = remember { FakeSystemRepository() },
    // W10.6 — the Settings monitoring interval (was hardcoded 1 s).
    samplingRate: SamplingRate = SamplingRate.S_1
) {
    val isVisible = rememberGlanceVisible()
    val nodesFlow = remember(fileRepository) { fileRepository.observeNodes() }
    val systemFlow = remember(systemRepository, isVisible, samplingRate) {
        systemRepository.observeSystem(samplingRate, isPaused = !isVisible)
    }

    val nodesRes = nodesFlow.collectAsGlanceState(initialValue = ResourceState.Loading)
    val sysRes = systemFlow.collectAsGlanceState(initialValue = ResourceState.Loading)

    val nodes = (nodesRes as? ResourceState.Success<List<FileNode>>)?.data.orEmpty()
    val sysSnap = (sysRes as? ResourceState.Success<SystemSnapshot>)?.data

    val state = remember(nodes, sysSnap) {
        computeStorageGlanceUi(nodes = nodes, fallbackSystemPercent = sysSnap?.storagePercent)
    }

    StorageGlanceTile(
        state = state,
        onNavigateTool = onNavigateTool,
        modifier = modifier
    )
}

@Composable
fun StorageGlanceTile(
    state: StorageGlanceUi,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val hue = colors.filesHue
    val segmentColors = remember(colors, state.isAttention) {
        if (state.isAttention) {
            val fg = colors.onHue(hue)
            listOf(
                fg,
                fg.copy(alpha = 0.72f),
                fg.copy(alpha = 0.48f),
                fg.copy(alpha = 0.28f)
            )
        } else {
            listOf(colors.filesHue, colors.appsHue, colors.cleanHue, colors.ink)
        }
    }
    val segments = remember(state.categoryFractions, segmentColors) {
        state.categoryFractions.mapIndexed { idx, frac ->
            frac to segmentColors[idx % segmentColors.size]
        }
    }

    GlanceTileBase(
        title = "Storage",
        numeralText = state.freeHeadline,
        numeralUnit = "free",
        statusLine = state.statusLine,
        icon = Icons.Rounded.SdStorage,
        shape = RubidiumShape.COOKIE_9,
        hue = hue,
        isAttention = state.isAttention,
        quickActions = listOf(
            GlanceQuickAction(
                id = "free_up_space",
                label = "Free up space",
                subtitle = "Clean caches & residual files",
                icon = Icons.Rounded.CleaningServices,
                onClick = { onNavigateTool("clean") }
            ),
            GlanceQuickAction(
                id = "largest_files",
                label = "Largest files",
                subtitle = "Inspect heavy folders",
                icon = Icons.Rounded.FolderOpen,
                onClick = { onNavigateTool("files") }
            )
        ),
        onClick = { onNavigateTool("files") },
        testTag = "glance_tile_storage",
        modifier = modifier
    ) { contentFg, _, isAttention ->
        SegBar(
            segments = segments,
            trackColor = if (isAttention) contentFg.copy(alpha = 0.22f) else colors.well
        )
    }
}

@Composable
fun MemoryGlanceTile(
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

    val state = remember(snap) {
        if (snap == null) {
            MemoryGlanceUi()
        } else {
            val totalGb = (snap.ramTotalMb / 1000f).coerceAtLeast(1f)
            val freeGb = (snap.ramFreeMb / 1000f).coerceAtLeast(0f)
            val usedGb = (snap.ramUsedMb / 1000f).coerceAtLeast(0f)
            MemoryGlanceUi(
                freeGb = freeGb,
                usedGb = usedGb,
                totalGb = totalGb,
                usedPercent = snap.ramPercent,
                freeBytes = snap.ramFreeMb.toLong().coerceAtLeast(0L) * 1_000_000L,
                usedBytes = snap.ramUsedMb.toLong().coerceAtLeast(0L) * 1_000_000L,
                totalBytes = snap.ramTotalMb.toLong().coerceAtLeast(1L) * 1_000_000L
            )
        }
    }

    MemoryGlanceTile(
        state = state,
        onNavigateTool = onNavigateTool,
        modifier = modifier
    )
}

@Composable
fun MemoryGlanceTile(
    state: MemoryGlanceUi,
    onNavigateTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val hue = colors.appsHue

    GlanceTileBase(
        title = "Memory",
        numeralText = state.freeText,
        numeralUnit = "free",
        statusLine = state.statusLine,
        icon = Icons.Rounded.Memory,
        shape = RubidiumShape.CLOVER_4,
        hue = hue,
        isAttention = state.isAttention,
        quickActions = listOf(
            GlanceQuickAction(
                id = "memory_module",
                label = "Memory module",
                subtitle = "RAM pressure, cache & swap",
                icon = Icons.Rounded.Memory,
                onClick = { onNavigateTool("ram") }
            ),
            GlanceQuickAction(
                id = "processes",
                label = "Processes",
                subtitle = "Active apps & services",
                icon = Icons.Rounded.DeveloperBoard,
                onClick = { onNavigateTool("processes") }
            )
        ),
        onClick = { onNavigateTool("ram") },
        testTag = "glance_tile_memory",
        modifier = modifier
    ) { contentFg, accentHue, isAttention ->
        RamBlocksMiniVisual(
            usedFraction = (state.usedPercent / 100f).coerceIn(0f, 1f),
            fillColor = if (isAttention) contentFg else accentHue,
            emptyColor = if (isAttention) contentFg.copy(alpha = 0.25f) else colors.well
        )
    }
}

@Composable
private fun BatteryMiniVisual(
    levelFraction: Float,
    isCharging: Boolean,
    contentFg: Color,
    fillHue: Color
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
    ) {
        val strokePx = sizes.gridLineStroke.toPx()
        val nubW = 4.dp.toPx()
        val nubGap = 3.dp.toPx()
        val bodyW = (size.width - nubW - nubGap).coerceAtLeast(16f)
        val bodyH = size.height
        val corner = radii.chip.toPx().coerceAtMost(bodyH / 2f)
        val innerPad = 2.dp.toPx()

        // Flat battery shell well + crisp outline
        drawRoundRect(
            color = colors.well.copy(alpha = 0.7f),
            topLeft = Offset.Zero,
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = contentFg.copy(alpha = 0.45f),
            topLeft = Offset.Zero,
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = strokePx)
        )

        // Positive terminal nub
        val nubH = bodyH * 0.48f
        drawRoundRect(
            color = contentFg.copy(alpha = 0.7f),
            topLeft = Offset(bodyW + nubGap, (bodyH - nubH) / 2f),
            size = Size(nubW, nubH),
            cornerRadius = CornerRadius(nubW / 2f, nubW / 2f)
        )

        // Flat solid level fill
        val fillMaxW = (bodyW - innerPad * 2f).coerceAtLeast(1f)
        val fillW = (fillMaxW * levelFraction).coerceAtLeast(if (levelFraction > 0f) corner else 0f)
        if (fillW > 0f) {
            drawRoundRect(
                color = fillHue,
                topLeft = Offset(innerPad, innerPad),
                size = Size(fillW, (bodyH - innerPad * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((corner - innerPad).coerceAtLeast(2f))
            )
        }

        // Flat bolt vector centered in battery cell
        if (isCharging) {
            val cx = bodyW * 0.5f
            val cy = bodyH * 0.5f
            val bw = bodyH * 0.42f
            val bh = bodyH * 0.72f
            val boltPath = Path().apply {
                moveTo(cx + bw * 0.14f, cy - bh * 0.5f)
                lineTo(cx - bw * 0.52f, cy + bh * 0.06f)
                lineTo(cx - bw * 0.04f, cy + bh * 0.06f)
                lineTo(cx - bw * 0.16f, cy + bh * 0.5f)
                lineTo(cx + bw * 0.52f, cy - bh * 0.06f)
                lineTo(cx + bw * 0.04f, cy - bh * 0.06f)
                close()
            }
            drawPath(path = boltPath, color = contentFg)
        }
    }
}

@Composable
private fun RamBlocksMiniVisual(
    usedFraction: Float,
    fillColor: Color,
    emptyColor: Color
) {
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
    ) {
        val cols = 8
        val rows = 2
        val totalBlocks = cols * rows
        val filledBlocks = (usedFraction * totalBlocks).roundToInt().coerceIn(0, totalBlocks)
        val gapX = spacing.xs.toPx()
        val gapY = spacing.xs.toPx() * 0.75f
        val blockW = ((size.width - gapX * (cols - 1)) / cols).coerceAtLeast(4f)
        val blockH = ((size.height - gapY * (rows - 1)) / rows).coerceAtLeast(4f)
        val corner = radii.badge.toPx().coerceAtMost(minOf(blockW, blockH) / 2f)

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val index = r * cols + c
                val blockColor = if (index < filledBlocks) fillColor else emptyColor
                drawRoundRect(
                    color = blockColor,
                    topLeft = Offset(c * (blockW + gapX), r * (blockH + gapY)),
                    size = Size(blockW, blockH),
                    cornerRadius = CornerRadius(corner, corner)
                )
            }
        }
    }
}

private fun computeStorageGlanceUi(
    nodes: List<FileNode>,
    fallbackSystemPercent: Float?
): StorageGlanceUi {
    val capacityBytes = StorageVolume.INTERNAL.capacityBytes
    val gb = 1_000_000_000f
    return if (nodes.isNotEmpty()) {
        val (usedBytes, breakdown) = FilesViewModel.storageBreakdown(nodes, StorageVolume.INTERNAL)
        val clampedUsed = usedBytes.coerceIn(0L, capacityBytes)
        val freeBytes = (capacityBytes - clampedUsed).coerceAtLeast(0L)
        val freeGb = (freeBytes / gb).roundToInt().coerceAtLeast(0)
        val usedPct = ((clampedUsed.toFloat() / capacityBytes.toFloat()) * 100f).coerceIn(0f, 100f)
        val totalCapFloat = capacityBytes.toFloat().coerceAtLeast(1f)
        val fracs = listOf(
            StorageBreakdownCategory.APPS,
            StorageBreakdownCategory.VIDEO,
            StorageBreakdownCategory.IMAGES,
            StorageBreakdownCategory.OTHER
        ).map { cat ->
            ((breakdown[cat] ?: 0L).toFloat() / totalCapFloat).coerceIn(0.04f, 0.45f)
        }
        StorageGlanceUi(
            freeGbRounded = freeGb,
            usedPercent = usedPct,
            usedBytes = clampedUsed,
            freeBytes = freeBytes,
            categoryFractions = fracs
        )
    } else {
        val usedPct = (fallbackSystemPercent ?: 85f).coerceIn(0f, 100f)
        val usedBytes = (capacityBytes * (usedPct / 100f)).toLong()
        val freeBytes = (capacityBytes - usedBytes).coerceAtLeast(0L)
        StorageGlanceUi(
            freeGbRounded = (freeBytes / gb).roundToInt().coerceAtLeast(0),
            usedPercent = usedPct,
            usedBytes = usedBytes,
            freeBytes = freeBytes
        )
    }
}
