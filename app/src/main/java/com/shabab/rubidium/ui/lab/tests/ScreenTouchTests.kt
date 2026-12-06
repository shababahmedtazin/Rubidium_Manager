package com.shabab.rubidium.ui.lab.tests

import android.content.Context
import android.content.pm.PackageManager
import android.view.MotionEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clip
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.real.input.TouchTestMath
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

data class LiveTouchPointer(
    val id: Int,
    val x: Float,
    val y: Float,
    val pressure: Float,
    val size: Float
)

fun resolveTouchscreenCapability(context: Context): String {
    val pm = context.packageManager
    return when {
        pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND) ->
            "5+ fingers (Jazzhand)"
        pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT) ->
            "2+ distinct fingers"
        pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH) ->
            "2 fingers (Basic)"
        pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) ->
            "Single touch"
        else -> "Multi-touch reported"
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TestLiveScope.MultiTouchTest() {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val reportedCapability = remember(context) { resolveTouchscreenCapability(context) }
    val activePointers = remember { mutableStateListOf<LiveTouchPointer>() }
    var maxSimultaneousPoints by remember { mutableIntStateOf(0) }
    val textMeasurer = rememberTextMeasurer()

    val pointerPalette = listOf(
        colors.hardwareHue,
        colors.appsHue,
        colors.cleanHue,
        colors.filesHue,
        colors.signal
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("multi_touch_canvas")
            .pointerInteropFilter { event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        activePointers.clear()
                    }
                    else -> {
                        val upIndex = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) {
                            event.actionIndex
                        } else {
                            -1
                        }
                        val next = buildList {
                            for (i in 0 until event.pointerCount) {
                                if (i != upIndex) {
                                    add(
                                        LiveTouchPointer(
                                            id = event.getPointerId(i),
                                            x = event.getX(i),
                                            y = event.getY(i),
                                            pressure = event.getPressure(i),
                                            size = event.getSize(i)
                                        )
                                    )
                                }
                            }
                        }
                        activePointers.clear()
                        activePointers.addAll(next)
                        if (next.size > maxSimultaneousPoints) {
                            maxSimultaneousPoints = next.size
                        }
                        if (maxSimultaneousPoints >= 5) {
                            suggestPass(
                                note = "Detected $maxSimultaneousPoints simultaneous pointers",
                                measuredValues = mapOf(
                                    "maxPointers" to "$maxSimultaneousPoints",
                                    "reportedCapability" to reportedCapability
                                )
                            )
                        }
                    }
                }
                true
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseRadius = sizes.touchPointerCircleSize.toPx() / 2f
            val strokePx = sizes.gridLineStroke.toPx()

            activePointers.forEachIndexed { idx, ptr ->
                val hue = pointerPalette[idx % pointerPalette.size]
                val scaledRadius = baseRadius * (0.85f + ptr.size.coerceIn(0f, 1.5f) * 0.45f)
                val center = Offset(ptr.x, ptr.y)

                drawCircle(
                    color = hue.copy(alpha = 0.22f),
                    radius = scaledRadius * 1.35f,
                    center = center
                )
                drawCircle(
                    color = hue,
                    radius = scaledRadius,
                    center = center,
                    style = Stroke(width = strokePx)
                )
                drawCircle(
                    color = hue,
                    radius = sizes.signalDot.toPx(),
                    center = center
                )

                val readout = String.format(
                    Locale.US,
                    "ID %d · P %.2f · S %.2f",
                    ptr.id,
                    ptr.pressure,
                    ptr.size
                )
                val measured = textMeasurer.measure(
                    text = readout,
                    style = typography.label.copy(color = colors.ink)
                )
                val labelX = (ptr.x - measured.size.width / 2f)
                    .coerceIn(spacing.sm.toPx(), (size.width - measured.size.width - spacing.sm.toPx()).coerceAtLeast(0f))
                val labelY = (ptr.y - scaledRadius - measured.size.height - spacing.sm.toPx())
                    .coerceAtLeast(spacing.sm.toPx())
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(labelX, labelY)
                )
            }
        }

        // Top Readout HUD (positioned cleanly under status bar; canvas beneath still captures edges)
        AnimatedVisibility(
            visible = chromeVisible || activePointers.isEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(
                    top = if (chromeVisible) spacing.sectionGap * 2 + spacing.md else spacing.sm,
                    start = spacing.pagePadding,
                    end = spacing.pagePadding
                )
        ) {
            Panel(testTag = "multitouch_hud_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Active points",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = "${activePointers.size}",
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("multitouch_active_points")
                        )
                    }
                    Spacer(Modifier.width(spacing.sm))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Max simultaneous points",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = "$maxSimultaneousPoints",
                            size = NumeralSize.TITLE_32,
                            color = if (maxSimultaneousPoints >= 5) colors.cleanHue else colors.hardwareHue,
                            modifier = Modifier.testTag("multitouch_max_points")
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LabPill(
                        text = reportedCapability,
                        hue = colors.well,
                        testTag = "multitouch_reported_capability"
                    )
                    InkButton(
                        text = "Reset",
                        testTag = "multitouch_reset_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Refresh,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            activePointers.clear()
                            maxSimultaneousPoints = 0
                        }
                    )
                }
            }
        }
    }
}

enum class TouchDrawMode(val label: String) {
    FREE_DRAW("Free draw"),
    DEAD_ZONE_GRID("Dead-zone grid")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.TouchDrawingTest() {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var mode by remember { mutableStateOf(TouchDrawMode.FREE_DRAW) }
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var touchedCells by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var totalCells by remember { mutableIntStateOf(1) }
    var canvasWidthPx by remember { mutableIntStateOf(1) }
    var canvasHeightPx by remember { mutableIntStateOf(1) }
    var gridCols by remember { mutableIntStateOf(6) }
    var gridRows by remember { mutableIntStateOf(10) }
    var isDrawing by remember { mutableStateOf(false) }

    // W4.4 — coverage/unmarked math is pure (TouchTestMath) so it is
    // unit-tested; the grid dims come from the window size.
    val coveragePct = TouchTestMath.coveragePct(touchedCells.size, totalCells)
    val unmarkedCells = remember(touchedCells, totalCells, gridCols) {
        TouchTestMath.unmarkedCells(totalCells, touchedCells)
    }

    val markSegmentCells: (Offset, Offset) -> Unit = { from, to ->
        val w = canvasWidthPx.coerceAtLeast(1).toFloat()
        val h = canvasHeightPx.coerceAtLeast(1).toFloat()
        val cols = gridCols.coerceAtLeast(1)
        val rows = gridRows.coerceAtLeast(1)
        val dist = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        val stepPx = (min(w / cols, h / rows) * 0.35f).coerceAtLeast(8f)
        val steps = (dist / stepPx).toInt().coerceIn(1, 32)
        val added = HashSet<Int>(touchedCells)

        for (s in 0..steps) {
            val t = s.toFloat() / steps.toFloat()
            val px = (from.x + (to.x - from.x) * t).coerceIn(0f, w - 1f)
            val py = (from.y + (to.y - from.y) * t).coerceIn(0f, h - 1f)
            val c = ((px / w) * cols).toInt().coerceIn(0, cols - 1)
            val r = ((py / h) * rows).toInt().coerceIn(0, rows - 1)
            added.add(r * cols + c)
        }
        touchedCells = added
        val pct = TouchTestMath.coveragePct(added.size, totalCells)
        if (pct >= 99) {
            suggestPass(
                note = "Reached $pct% touch drawing coverage",
                measuredValues = mapOf(
                    "coverage" to "$pct%",
                    "cellsTouched" to "${added.size}/$totalCells"
                )
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("touch_drawing_canvas")
    ) {
        val density = LocalDensity.current
        val cellPx = with(density) { sizes.touchDrawGridCellSize.toPx() }
        val wPx = with(density) { maxWidth.toPx() }.roundToInt().coerceAtLeast(1)
        val hPx = with(density) { maxHeight.toPx() }.roundToInt().coerceAtLeast(1)
        val (cols, rows) = TouchTestMath.gridDims(wPx, hPx, cellPx)

        canvasWidthPx = wPx
        canvasHeightPx = hPx
        gridCols = cols
        gridRows = rows
        totalCells = cols * rows

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(cols, rows, wPx, hPx) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null) {
                                isDrawing = true
                                val pos = active.position
                                val prev = activeStroke.lastOrNull() ?: pos
                                markSegmentCells(prev, pos)
                                activeStroke = activeStroke + pos
                            } else if (isDrawing) {
                                isDrawing = false
                                if (activeStroke.isNotEmpty()) {
                                    strokes = strokes + listOf(activeStroke)
                                    activeStroke = emptyList()
                                }
                            }
                        }
                    }
                }
        ) {
            val cellW = size.width / cols
            val cellH = size.height / rows
            val gridStroke = sizes.segBarGap.toPx()
            val touchedAlpha = if (mode == TouchDrawMode.DEAD_ZONE_GRID) 0.52f else 0.30f
            val gridLineAlpha = if (mode == TouchDrawMode.DEAD_ZONE_GRID) 0.35f else 0.16f

            touchedCells.forEach { cellIdx ->
                val r = cellIdx / cols
                val c = cellIdx % cols
                if (r in 0 until rows && c in 0 until cols) {
                    drawRect(
                        color = colors.cleanHue.copy(alpha = touchedAlpha),
                        topLeft = Offset(c * cellW, r * cellH),
                        size = Size(cellW, cellH)
                    )
                }
            }

            for (c in 1 until cols) {
                val x = c * cellW
                drawLine(colors.muted.copy(alpha = gridLineAlpha), Offset(x, 0f), Offset(x, size.height), gridStroke)
            }
            for (r in 1 until rows) {
                val y = r * cellH
                drawLine(colors.muted.copy(alpha = gridLineAlpha), Offset(0f, y), Offset(size.width, y), gridStroke)
            }

            // Target lines in Free draw mode: diagonals and a centered circle
            if (mode == TouchDrawMode.FREE_DRAW) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(18f, 14f), 0f)
                val targetStroke = sizes.gridLineStroke.toPx()
                val targetColor = colors.signal.copy(alpha = 0.65f)
                drawLine(
                    color = targetColor,
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                    strokeWidth = targetStroke,
                    pathEffect = dash
                )
                drawLine(
                    color = targetColor,
                    start = Offset(size.width, 0f),
                    end = Offset(0f, size.height),
                    strokeWidth = targetStroke,
                    pathEffect = dash
                )
                drawCircle(
                    color = targetColor,
                    radius = min(size.width, size.height) * 0.34f,
                    center = Offset(size.width / 2f, size.height / 2f),
                    style = Stroke(width = targetStroke, pathEffect = dash)
                )
            }

            val trailStroke = sizes.chartLineStroke.toPx()
            (strokes + listOf(activeStroke)).forEach { pts ->
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) {
                            lineTo(pts[i].x, pts[i].y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = colors.ink,
                        style = Stroke(
                            width = trailStroke,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                } else if (pts.size == 1) {
                    drawCircle(colors.ink, radius = trailStroke, center = pts.first())
                }
            }
        }

        // Floating HUD hides while actively drawing or when 2s auto-hide collapses chrome, leaving every edge & corner free
        AnimatedVisibility(
            visible = chromeVisible && !isDrawing,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(
                    top = spacing.sectionGap * 2 + spacing.md,
                    start = spacing.pagePadding,
                    end = spacing.pagePadding
                )
        ) {
            Panel(testTag = "touch_draw_hud_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Coverage",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = "$coveragePct%",
                            size = NumeralSize.TITLE_32,
                            color = if (coveragePct >= 99) colors.cleanHue else colors.ink,
                            modifier = Modifier.testTag("touch_draw_coverage")
                        )
                    }
                    InkButton(
                        text = "Reset",
                        testTag = "touch_draw_reset_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Refresh,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            strokes = emptyList()
                            activeStroke = emptyList()
                            touchedCells = emptySet()
                            notifyInteraction()
                        }
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = TouchDrawMode.entries.map { it to it.label },
                    selected = mode,
                    onSelect = {
                        mode = it
                        notifyInteraction()
                    },
                    testTagPrefix = "touch_draw_mode"
                )
                // W4.4 — list the cells still untouched so the user can see
                // exactly which corner was missed (first 12 + count).
                if (touchedCells.isNotEmpty() && coveragePct < 99 && unmarkedCells.isNotEmpty()) {
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Unmarked: ${unmarkedCells.take(12).joinToString(", ") { TouchTestMath.cellLabel(it, gridCols) }}" +
                            if (unmarkedCells.size > 12) " …+${unmarkedCells.size - 12} more" else "",
                        style = typography.label,
                        color = colors.muted,
                        modifier = Modifier.testTag("touch_draw_unmarked")
                    )
                }
            }
        }
    }
}

data class TouchPressureReading(
    val pressure: Float,
    val contactSize: Float
)

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.TouchPressureSizeTest(
    samplesOverride: List<TouchPressureReading> = emptyList()
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var livePressure by remember { mutableFloatStateOf(0f) }
    var liveSize by remember { mutableFloatStateOf(0f) }
    var maxPressure by remember { mutableFloatStateOf(0f) }
    var maxSize by remember { mutableFloatStateOf(0f) }
    var isTouching by remember { mutableStateOf(false) }
    var touchOffset by remember { mutableStateOf<Offset?>(null) }
    val distinctPressureLevels = remember { mutableStateListOf<Float>() }

    val recordSample: (Float, Float) -> Unit = { rawPressure, rawSize ->
        val p = rawPressure.coerceIn(0f, 1.5f)
        val s = rawSize.coerceIn(0f, 1.5f)
        livePressure = p
        liveSize = s
        if (p > maxPressure) maxPressure = p
        if (s > maxSize) maxSize = s
        // W4.4 — distinct levels are 0.05 buckets (TouchTestMath), so two
        // readings 0.04 apart no longer count as two levels.
        if (p > 0.005f) {
            val bucket = TouchTestMath.quantizePressure(p)
            if (distinctPressureLevels.none { it == bucket }) {
                distinctPressureLevels.add(bucket)
                triggerHaptic(false)
            }
        }
    }

    LaunchedEffect(samplesOverride) {
        if (samplesOverride.isNotEmpty()) {
            samplesOverride.forEach { sample ->
                recordSample(sample.pressure, sample.contactSize)
            }
        }
    }

    LaunchedEffect(distinctPressureLevels.size) {
        if (distinctPressureLevels.size >= 3) {
            triggerHaptic(true)
            suggestPass(
                note = String.format(
                    Locale.US,
                    "Detected %d distinct pressure levels (peak %.2f, size %.2f)",
                    distinctPressureLevels.size,
                    maxPressure,
                    maxSize
                ),
                measuredValues = mapOf(
                    "distinctLevels" to "${distinctPressureLevels.size}",
                    "maxPressure" to String.format(Locale.US, "%.2f", maxPressure),
                    "maxSize" to String.format(Locale.US, "%.2f", maxSize)
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("touch_pressure_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        item(key = "touch_pressure_hud") {
            Panel(testTag = "touch_pressure_hud_panel") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Pressure",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = String.format(Locale.US, "%.2f", livePressure),
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("touch_pressure_val")
                        )
                        SegBar(
                            progress = livePressure.coerceIn(0f, 1f),
                            hue = if (distinctPressureLevels.size >= 3) colors.cleanHue else colors.hardwareHue,
                            height = sizes.miniBarHeight
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Contact size",
                            style = typography.label,
                            color = colors.muted
                        )
                        Numeral(
                            text = String.format(Locale.US, "%.2f", liveSize),
                            size = NumeralSize.TITLE_32,
                            color = colors.ink,
                            modifier = Modifier.testTag("touch_size_val")
                        )
                        SegBar(
                            progress = liveSize.coerceIn(0f, 1f),
                            hue = colors.appsHue,
                            height = sizes.miniBarHeight
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Distinct pressure levels: ${distinctPressureLevels.size} / 3",
                        style = typography.panelTitle,
                        color = colors.ink,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("touch_pressure_distinct_count")
                    )
                    Spacer(Modifier.width(spacing.sm))
                    InkButton(
                        text = "Reset",
                        testTag = "touch_pressure_reset_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Refresh,
                        compact = true,
                        onClick = {
                            triggerHaptic(false)
                            livePressure = 0f
                            liveSize = 0f
                            maxPressure = 0f
                            maxSize = 0f
                            touchOffset = null
                            isTouching = false
                            distinctPressureLevels.clear()
                        }
                    )
                }
                if (distinctPressureLevels.isNotEmpty()) {
                    Spacer(Modifier.height(spacing.xs))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        distinctPressureLevels.take(8).forEachIndexed { idx, level ->
                            LabPill(
                                text = String.format(Locale.US, "%.2f", level),
                                hue = if (distinctPressureLevels.size >= 3) colors.cleanHue else colors.well,
                                testTag = "touch_pressure_level_pill_$idx"
                            )
                        }
                    }
                }
            }
        }

        item(key = "touch_pressure_pad_item") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sizes.sensorVisualSize)
                    .clip(RoundedCornerShape(radii.panel))
                    .background(colors.surface)
                    .border(sizes.gridLineStroke, colors.well, RoundedCornerShape(radii.panel))
                    .pointerInteropFilter { event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_UP,
                            MotionEvent.ACTION_CANCEL -> {
                                isTouching = false
                                touchOffset = null
                            }
                            else -> {
                                isTouching = true
                                touchOffset = Offset(event.x, event.y)
                                recordSample(event.getPressure(0), event.getSize(0))
                            }
                        }
                        true
                    }
                    .testTag("touch_pressure_pad"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val ptr = touchOffset
                    if (ptr != null) {
                        val baseR = sizes.touchPointerCircleSize.toPx() * 0.5f
                        val radius = baseR * (0.7f + liveSize.coerceIn(0f, 1.5f) * 1.1f)
                        val activeHue = if (distinctPressureLevels.size >= 3) colors.cleanHue else colors.hardwareHue
                        drawCircle(
                            color = activeHue.copy(alpha = (0.18f + livePressure * 0.4f).coerceIn(0.15f, 0.7f)),
                            radius = radius,
                            center = ptr
                        )
                        drawCircle(
                            color = activeHue,
                            radius = radius,
                            center = ptr,
                            style = Stroke(width = sizes.chartLineStroke.toPx())
                        )
                    }
                }
                if (!isTouching) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        modifier = Modifier.padding(horizontal = spacing.gap)
                    ) {
                        SignalDot(color = colors.hardwareHue)
                        Text(
                            text = "Press lightly, firmly, and hard inside this pad",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                }
            }
        }

        item(key = "touch_pressure_not_sensitive_item") {
            InkButton(
                text = "Not pressure sensitive (normal)",
                testTag = "touch_pressure_not_sensitive_btn",
                variant = InkButtonVariant.QUIET,
                onClick = {
                    triggerHaptic(false)
                    completeTest(
                        status = TestStatus.NOT_SUPPORTED,
                        note = "Digitizer reports fixed pressure (normal)",
                        measuredValues = mapOf(
                            "distinctLevels" to "${distinctPressureLevels.size}",
                            "maxPressure" to String.format(Locale.US, "%.2f", maxPressure)
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
