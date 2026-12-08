package com.shabab.rubidium.ui.lab

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shabab.rubidium.data.model.DisplayTestPattern
import com.shabab.rubidium.data.real.display.DisplayMath
import com.shabab.rubidium.data.real.display.DisplayModeInfo
import com.shabab.rubidium.data.real.display.FrameStats
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.findActivity
import com.shabab.rubidium.ui.design.tokens.DisplayTestColorTokens
import kotlin.math.roundToInt

@Composable
fun DisplayFullscreenTestOverlay(
    pattern: DisplayTestPattern,
    onNextTest: () -> Unit,
    onExit: () -> Unit
) {
    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onExit)
        com.shabab.rubidium.ui.lab.tests.ImmersiveTestEffect(
            enabled = true,
            keepScreenOn = true
        )

        val colors = RubidiumTheme.colors
        val spacing = RubidiumTheme.spacing
        val radii = RubidiumTheme.radii
        val sizes = RubidiumTheme.sizes
        val typography = RubidiumTheme.typography
        val motion = RubidiumTheme.motion

        val isMultiTouch = pattern == DisplayTestPattern.MULTITOUCH

        // W4.3 — per-window brightness override for tests (panel/burn-in
        // checks want maximum brightness). Sets the Activity window's
        // screenBrightness while on and restores it on leave; no permission
        // needed. Note: the overlay is a Dialog window, so on-device
        // verification is needed that the Activity-window override reaches
        // the dialog surface (see docs/blockers.md).
        val overlayActivity = LocalContext.current.findActivity()
        var maxBrightness by rememberSaveable { mutableStateOf(false) }
        DisposableEffect(overlayActivity, maxBrightness) {
            val window = overlayActivity?.window
            if (window == null || !maxBrightness) {
                onDispose {}
            } else {
                val attrs = window.attributes
                val previousBrightness = attrs.screenBrightness
                attrs.screenBrightness = 1f
                window.attributes = attrs
                onDispose {
                    val a = window.attributes
                    a.screenBrightness = previousBrightness
                    window.attributes = a
                }
            }
        }

        val tapModifier = if (isMultiTouch) {
            Modifier
        } else {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onNextTest
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("display_fullscreen_test_${pattern.name.lowercase()}")
                .then(tapModifier)
        ) {
            when (pattern) {
                DisplayTestPattern.DEAD_PIXEL_RED -> {
                    Box(Modifier.fillMaxSize().background(DisplayTestColorTokens.pureRed))
                }
                DisplayTestPattern.DEAD_PIXEL_GREEN -> {
                    Box(Modifier.fillMaxSize().background(DisplayTestColorTokens.pureGreen))
                }
                DisplayTestPattern.DEAD_PIXEL_BLUE -> {
                    Box(Modifier.fillMaxSize().background(DisplayTestColorTokens.pureBlue))
                }
                DisplayTestPattern.DEAD_PIXEL_WHITE -> {
                    Box(Modifier.fillMaxSize().background(DisplayTestColorTokens.pureWhite))
                }
                DisplayTestPattern.DEAD_PIXEL_BLACK -> {
                    Box(Modifier.fillMaxSize().background(DisplayTestColorTokens.pureBlack))
                }
                DisplayTestPattern.BANDING -> {
                    DisplayBandingPatternSurface()
                }
                DisplayTestPattern.GRAYSCALE -> {
                    DisplayGrayscalePatternSurface()
                }
                DisplayTestPattern.COLOR_BARS -> {
                    DisplayColorBarsPatternSurface()
                }
                DisplayTestPattern.MULTITOUCH -> {
                    MultiTouchTestCanvas(
                        accentColor = colors.appsHue,
                        bgColor = colors.paper,
                        gridColor = colors.muted.copy(alpha = 0.25f)
                    )
                }
                DisplayTestPattern.REFRESH_RATE -> {
                    DisplayRefreshRateBarSurface()
                }
            }

            // Discreet floating HUD badge
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = spacing.pagePadding, vertical = spacing.md),
                horizontalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(radii.chip))
                        .background(colors.dock)
                        .padding(horizontal = spacing.gap, vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    Text(
                        text = pattern.title,
                        style = typography.panelTitle,
                        color = colors.onDock
                    )
                    Text(
                        text = if (isMultiTouch) "Touch grid to inspect" else "Tap = Next · Back = Exit",
                        style = typography.label,
                        color = colors.onDockMuted
                    )
                }
            }

            if (isMultiTouch) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(spacing.pagePadding),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    Chip(
                        label = "Exit",
                        selected = false,
                        onClick = onExit,
                        testTag = "multitouch_exit_pill",
                        leadingDotColor = colors.danger
                    )
                    Chip(
                        label = "Next test",
                        selected = true,
                        onClick = onNextTest,
                        testTag = "multitouch_next_pill",
                        leadingDotColor = colors.appsHue
                    )
                }
            } else {
                // Max-brightness toggle for this test only (restored on exit).
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(spacing.pagePadding),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Chip(
                        label = if (maxBrightness) "Max brightness · On" else "Max brightness",
                        selected = maxBrightness,
                        onClick = { maxBrightness = !maxBrightness },
                        testTag = "display_test_max_brightness_chip",
                        leadingDotColor = if (maxBrightness) colors.cleanHue else null
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiTouchTestCanvas(
    accentColor: Color,
    bgColor: Color,
    gridColor: Color
) {
    val sizes = RubidiumTheme.sizes
    val pointerPoints = remember { mutableStateListOf<Offset>() }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }.map { it.position }
                        if (pressed.isNotEmpty()) {
                            pointerPoints.clear()
                            pointerPoints.addAll(pressed)
                        }
                    }
                }
            }
    ) {
        val cols = 6
        val rows = 10
        val stroke = sizes.gridLineStroke.toPx()
        for (c in 1 until cols) {
            val x = size.width * (c / cols.toFloat())
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke)
        }
        for (r in 1 until rows) {
            val y = size.height * (r / rows.toFloat())
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
        }

        val dotRadius = sizes.multiTouchDotSize.toPx() / 2f
        pointerPoints.forEach { pt ->
            drawCircle(
                color = accentColor.copy(alpha = 0.25f),
                radius = dotRadius * 1.45f,
                center = pt
            )
            drawCircle(
                color = accentColor,
                radius = dotRadius,
                center = pt
            )
            drawLine(
                color = accentColor.copy(alpha = 0.55f),
                start = Offset(0f, pt.y),
                end = Offset(size.width, pt.y),
                strokeWidth = sizes.gridLineStroke.toPx()
            )
            drawLine(
                color = accentColor.copy(alpha = 0.55f),
                start = Offset(pt.x, 0f),
                end = Offset(pt.x, size.height),
                strokeWidth = sizes.gridLineStroke.toPx()
            )
        }
    }
}

@Composable
fun DisplayBandingPatternSurface(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val bands = 64
        val rowTargets = listOf(
            DisplayTestColorTokens.pureWhite,
            DisplayTestColorTokens.pureRed,
            DisplayTestColorTokens.pureGreen,
            DisplayTestColorTokens.pureBlue
        )
        val rowH = size.height / rowTargets.size
        val bandW = size.width / bands
        rowTargets.forEachIndexed { rIdx, targetColor ->
            val y = rIdx * rowH
            for (b in 0 until bands) {
                val t = b / (bands - 1).toFloat()
                drawRect(
                    color = lerp(DisplayTestColorTokens.pureBlack, targetColor, t),
                    topLeft = Offset(b * bandW, y),
                    size = Size(bandW + 1f, rowH + 1f)
                )
            }
        }
    }
}

@Composable
fun DisplayGrayscalePatternSurface(modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxSize()) {
        val stepCount = 16
        for (i in 0 until stepCount) {
            val t = i / (stepCount - 1).toFloat()
            val stepColor = lerp(
                DisplayTestColorTokens.pureBlack,
                DisplayTestColorTokens.pureWhite,
                t
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(stepColor)
            )
        }
    }
}

@Composable
fun DisplayColorBarsPatternSurface(modifier: Modifier = Modifier) {
    val smpte = remember {
        listOf(
            DisplayTestColorTokens.pureWhite,
            DisplayTestColorTokens.smpteYellow,
            DisplayTestColorTokens.smpteCyan,
            DisplayTestColorTokens.pureGreen,
            DisplayTestColorTokens.smpteMagenta,
            DisplayTestColorTokens.pureRed,
            DisplayTestColorTokens.pureBlue,
            DisplayTestColorTokens.pureBlack
        )
    }
    Row(modifier = modifier.fillMaxSize()) {
        smpte.forEach { barColor ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(barColor)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisplayRefreshRateBarSurface(modifier: Modifier = Modifier) {
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val displayManager = remember(context) {
        context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    }
    val display = remember(context, displayManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display ?: displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        } else {
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        }
    }
    // Live current refresh rate: the system can switch it under us
    // (Smooth display toggle), so track it with a DisplayListener.
    var currentHz by remember { mutableFloatStateOf(display?.refreshRate ?: 60f) }
    DisposableEffect(displayManager, display) {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                currentHz = display?.refreshRate ?: currentHz
            }
        }
        displayManager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { displayManager?.unregisterDisplayListener(listener) }
    }

    val modes = remember(display) {
        val current = display?.mode
        val all = (display?.supportedModes ?: emptyArray()).map {
            DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
        }
        DisplayMath.dedupeSortModes(all).filter { mode ->
            current == null ||
                (mode.widthPx == current.physicalWidth && mode.heightPx == current.physicalHeight)
        }
    }
    val rateOptions = remember(modes) {
        modes.map { it.refreshHz.roundToInt() }.distinct().sortedDescending()
    }

    // Requested mode: 0 = system default. Picking one requests it for this
    // window only (preferredDisplayModeId) and restores on leave.
    var requestedModeId by remember { mutableIntStateOf(0) }
    var runId by remember { mutableIntStateOf(0) }
    DisposableEffect(activity, requestedModeId) {
        val window = activity?.window
        if (window == null || requestedModeId == 0) {
            onDispose {}
        } else {
            val attrs = window.attributes
            val previousModeId = attrs.preferredDisplayModeId
            attrs.preferredDisplayModeId = requestedModeId
            window.attributes = attrs
            onDispose {
                val a = window.attributes
                a.preferredDisplayModeId = previousModeId
                window.attributes = a
            }
        }
    }

    val expectedHz = if (requestedModeId != 0) {
        modes.firstOrNull { it.modeId == requestedModeId }?.refreshHz ?: currentHz
    } else {
        currentHz
    }
    // Read inside the frame callback via updated state so a system Hz
    // switch mid-measurement is judged against the fresh rate.
    val expectedHzState = rememberUpdatedState(expectedHz)

    var barFrac by remember { mutableFloatStateOf(0.5f) }
    var measuring by remember { mutableStateOf(true) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var stats by remember { mutableStateOf<FrameStats?>(null) }

    // Choreographer measurement: 3 s of frame intervals. The bar position
    // is driven by the same frame callbacks, so the motion you see is the
    // motion being measured.
    DisposableEffect(runId, requestedModeId) {
        barFrac = 0.5f
        measuring = true
        elapsedMs = 0L
        stats = null
        val choreographer = Choreographer.getInstance()
        val frameTimes = ArrayList<Long>()
        var startNs = -1L
        var lastNs = -1L
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (startNs < 0L) startNs = frameTimeNanos
                if (lastNs > 0L) frameTimes.add(frameTimeNanos - lastNs)
                lastNs = frameTimeNanos
                val elapsed = (frameTimeNanos - startNs) / 1_000_000L
                elapsedMs = elapsed
                if (!motion.isReducedMotion) {
                    val phase = (elapsed % 2400L) / 1200f
                    barFrac = if (phase <= 1f) phase else 2f - phase
                }
                if (elapsed >= 3_000L) {
                    stats = DisplayMath.frameIntervalStats(frameTimes.toList(), expectedHzState.value)
                    measuring = false
                } else {
                    choreographer.postFrameCallback(this)
                }
            }
        }
        choreographer.postFrameCallback(callback)
        onDispose { choreographer.removeFrameCallback(callback) }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(DisplayTestColorTokens.pureBlack)
    ) {
        val density = LocalDensity.current
        val maxPx = with(density) { maxWidth.toPx() }
        val barPx = with(density) { sizes.refreshTestBarWidth.toPx() }

        Box(
            modifier = Modifier
                .graphicsLayer { translationX = (maxPx - barPx) * barFrac }
                .width(sizes.refreshTestBarWidth)
                .fillMaxHeight()
                .background(DisplayTestColorTokens.pureWhite)
        )

        // Results panel: measured Hz, jank, verdict, per-mode buttons.
        // It swallows taps so the overlay's tap-to-advance does not fire.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = spacing.pagePadding, vertical = spacing.md)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Panel(testTag = "refresh_rate_result_panel") {
                if (measuring) {
                    Text(
                        text = "Measuring… ${(elapsedMs / 1_000f).format(1)} / 3.0 s",
                        style = typography.body,
                        color = colors.ink,
                        modifier = Modifier.testTag("refresh_rate_measuring_text")
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Expected ${expectedHz.roundToInt()} Hz · bar driven by Choreographer frames",
                        style = typography.label,
                        color = colors.muted
                    )
                } else {
                    val s = stats
                    if (s != null) {
                        val pass = DisplayMath.refreshRateWithinPercent(s.measuredHz, expectedHz)
                        Text(
                            text = "Measured ${s.measuredHz.format(1)} Hz " +
                                "(min ${s.minHz.format(1)} · max ${s.maxHz.format(1)})",
                            style = typography.panelTitle,
                            color = colors.ink,
                            modifier = Modifier.testTag("refresh_rate_measured_text")
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Jank ${s.jankFrames} / ${s.sampleCount} frames · " +
                                if (pass) {
                                    "Pass — within 5% of ${expectedHz.roundToInt()} Hz"
                                } else {
                                    "Off by more than 5% from ${expectedHz.roundToInt()} Hz"
                                },
                            style = typography.label,
                            color = if (pass) colors.cleanHue else colors.danger,
                            modifier = Modifier.testTag("refresh_rate_verdict_text")
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Chip(
                            label = "System",
                            selected = requestedModeId == 0,
                            onClick = {
                                requestedModeId = 0
                                runId += 1
                            },
                            testTag = "refresh_rate_mode_system"
                        )
                        modes.forEach { mode ->
                            Chip(
                                label = "${mode.refreshHz.roundToInt()} Hz",
                                selected = requestedModeId == mode.modeId,
                                onClick = {
                                    requestedModeId = mode.modeId
                                    runId += 1
                                },
                                testTag = "refresh_rate_mode_${mode.refreshHz.roundToInt()}"
                            )
                        }
                        Chip(
                            label = "Run again",
                            selected = false,
                            onClick = { runId += 1 },
                            testTag = "refresh_rate_rerun"
                        )
                    }
                    if (rateOptions.size > 1) {
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Mode buttons request that rate for this window only; leaving restores the system mode.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }
        }
    }
}

private fun Float.format(decimals: Int): String =
    "%.${decimals}f".format(java.util.Locale.US, this)

