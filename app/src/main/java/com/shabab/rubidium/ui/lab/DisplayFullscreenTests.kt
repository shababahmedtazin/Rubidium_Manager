package com.shabab.rubidium.ui.lab

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shabab.rubidium.data.model.DisplayTestPattern
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.tokens.DisplayTestColorTokens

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

@Composable
fun DisplayRefreshRateBarSurface(modifier: Modifier = Modifier) {
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion
    val sweepFrac = if (motion.isReducedMotion) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "refresh_bar")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "refresh_frac"
        )
        anim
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
                .graphicsLayer { translationX = (maxPx - barPx) * sweepFrac }
                .width(sizes.refreshTestBarWidth)
                .fillMaxHeight()
                .background(DisplayTestColorTokens.pureWhite)
        )
    }
}

