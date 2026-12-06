package com.shabab.rubidium.ui.lab.tests

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.DisplayTestPattern
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.data.real.display.PanelTypeEstimate
import com.shabab.rubidium.data.real.display.estimatePanelType
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.DisplayTestColorTokens
import com.shabab.rubidium.ui.lab.DisplayBandingPatternSurface
import com.shabab.rubidium.ui.lab.DisplayColorBarsPatternSurface
import com.shabab.rubidium.ui.lab.DisplayGrayscalePatternSurface
import com.shabab.rubidium.ui.lab.DisplayRefreshRateBarSurface
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class LcdSolidField(
    val name: String,
    val color: Color
)

private val lcdSolidFields = listOf(
    LcdSolidField("White", DisplayTestColorTokens.pureWhite),
    LcdSolidField("Black", DisplayTestColorTokens.pureBlack),
    LcdSolidField("Red", DisplayTestColorTokens.pureRed),
    LcdSolidField("Green", DisplayTestColorTokens.pureGreen),
    LcdSolidField("Blue", DisplayTestColorTokens.pureBlue),
    LcdSolidField("Cyan", DisplayTestColorTokens.smpteCyan),
    LcdSolidField("Magenta", DisplayTestColorTokens.smpteMagenta),
    LcdSolidField("Yellow", DisplayTestColorTokens.smpteYellow),
    LcdSolidField("50% gray", DisplayTestColorTokens.neutralGray50)
)

@Composable
fun TestLiveScope.LcdColorDeadPixelTest() {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    // W4.4 — colour fields are judged at maximum brightness, restored
    // on exit (window attribute, no permission needed).
    MaxBrightnessEffect(enabled = true)

    var colorIndex by remember { mutableIntStateOf(0) }
    var visitedCount by remember { mutableIntStateOf(1) }
    var indicatorVisible by remember { mutableStateOf(true) }
    var indicatorPulse by remember { mutableIntStateOf(0) }
    var loupePosition by remember { mutableStateOf<Offset?>(null) }

    val activeField = lcdSolidFields[colorIndex]

    LaunchedEffect(colorIndex, indicatorPulse) {
        indicatorVisible = true
        delay(2_000L)
        indicatorVisible = false
    }

    val advanceColor: (Int) -> Unit = { delta ->
        triggerHaptic(false)
        val next = colorIndex + delta
        if (next >= lcdSolidFields.size) {
            colorIndex = 0
            suggestPass(
                note = "Inspected all ${lcdSolidFields.size} solid fields",
                measuredValues = mapOf("fieldsInspected" to "${lcdSolidFields.size}/${lcdSolidFields.size}")
            )
            revealControls(keepVisible = true)
        } else {
            colorIndex = if (next < 0) lcdSolidFields.lastIndex else next
            visitedCount = maxOf(visitedCount, colorIndex + 1)
            if (visitedCount >= lcdSolidFields.size) {
                suggestPass(
                    note = "Inspected all ${lcdSolidFields.size} solid fields",
                    measuredValues = mapOf("fieldsInspected" to "${lcdSolidFields.size}/${lcdSolidFields.size}")
                )
            }
        }
        indicatorPulse += 1
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(activeField.color)
            .testTag("lcd_dead_pixel_surface")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    var lastPos = startPos
                    var totalDragX = 0f
                    var dragging = false

                    val releasedEarly: Boolean = (withTimeoutOrNull<Boolean>(viewConfiguration.longPressTimeoutMillis) {
                        var upSeen = false
                        while (!upSeen) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                upSeen = true
                            } else {
                                totalDragX += change.position.x - lastPos.x
                                lastPos = change.position
                                if (!dragging && hypot(
                                        (lastPos.x - startPos.x).toDouble(),
                                        (lastPos.y - startPos.y).toDouble()
                                    ) > viewConfiguration.touchSlop
                                ) {
                                    dragging = true
                                }
                                change.consume()
                            }
                        }
                        upSeen
                    } == true)

                    if (releasedEarly) {
                        if (!dragging) {
                            advanceColor(1)
                        } else if (abs(totalDragX) > 48f) {
                            advanceColor(if (totalDragX < 0f) 1 else -1)
                        }
                    } else if (!dragging) {
                        triggerHaptic(true)
                        loupePosition = lastPos
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                break
                            }
                            loupePosition = change.position
                            change.consume()
                        }
                        loupePosition = null
                    } else {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                break
                            }
                            totalDragX += change.position.x - lastPos.x
                            lastPos = change.position
                            change.consume()
                        }
                        if (abs(totalDragX) > 48f) {
                            advanceColor(if (totalDragX < 0f) 1 else -1)
                        }
                    }
                }
            }
    ) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val loupePx = with(density) { sizes.magnifierLoupeSize.toPx() }
        val loupeOffsetPx = with(density) { sizes.magnifierLoupeOffset.toPx() }

        // Tiny step indicator that fades after 2s
        AnimatedVisibility(
            visible = indicatorVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = spacing.sectionGap + spacing.gap)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(radii.pill))
                    .background(colors.dock)
                    .padding(horizontal = spacing.gap, vertical = spacing.xs)
                    .testTag("lcd_step_indicator"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(color = activeField.color)
                Text(
                    text = "${colorIndex + 1} / ${lcdSolidFields.size} · ${activeField.name}",
                    style = typography.label,
                    color = colors.onDock
                )
            }
        }

        // 8x fingertip loupe on long-press
        loupePosition?.let { pos ->
            val half = loupePx / 2f
            val centerX = pos.x.coerceIn(half, (maxW - half).coerceAtLeast(half))
            val preferredY = pos.y - loupeOffsetPx
            val centerY = (if (preferredY - half < 0f) pos.y + loupeOffsetPx else preferredY)
                .coerceIn(half, (maxH - half).coerceAtLeast(half))
            val ringBorderColor = if (activeField.color.luminance() > 0.45f) {
                DisplayTestColorTokens.pureBlack
            } else {
                DisplayTestColorTokens.pureWhite
            }

            Box(
                modifier = Modifier
                    .padding(
                        start = with(density) { (centerX - half).coerceAtLeast(0f).toDp() },
                        top = with(density) { (centerY - half).coerceAtLeast(0f).toDp() }
                    )
                    .size(sizes.magnifierLoupeSize)
                    .clip(CircleShape)
                    .background(DisplayTestColorTokens.pureBlack)
                    .border(sizes.gridLineStroke, ringBorderColor, CircleShape)
                    .testTag("lcd_magnifier_loupe")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // 8x zoomed subpixel cell grid simulating LCD/OLED RGB stripes
                    val cellSize = size.minDimension / 8f
                    val cols = 8
                    val rows = 8
                    val rCol = Color(activeField.color.red, 0f, 0f, 1f)
                    val gCol = Color(0f, activeField.color.green, 0f, 1f)
                    val bCol = Color(0f, 0f, activeField.color.blue, 1f)
                    val subW = cellSize / 3f

                    for (r in 0 until rows) {
                        val top = r * cellSize
                        for (c in 0 until cols) {
                            val left = c * cellSize
                            drawRect(rCol, Offset(left, top), Size(subW, cellSize - 1f))
                            drawRect(gCol, Offset(left + subW, top), Size(subW, cellSize - 1f))
                            drawRect(bCol, Offset(left + subW * 2f, top), Size(subW, cellSize - 1f))
                        }
                    }

                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val strokePx = sizes.gridLineStroke.toPx()
                    drawLine(ringBorderColor, Offset(cx - cellSize, cy), Offset(cx + cellSize, cy), strokePx)
                    drawLine(ringBorderColor, Offset(cx, cy - cellSize), Offset(cx, cy + cellSize), strokePx)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = spacing.xs)
                        .clip(RoundedCornerShape(radii.pill))
                        .background(colors.dock)
                        .padding(horizontal = spacing.sm, vertical = sizes.segBarGap)
                ) {
                    Text(
                        text = "8x · ${pos.x.roundToInt()},${pos.y.roundToInt()}",
                        style = typography.label,
                        color = colors.onDock
                    )
                }
            }
        }
    }
}

private enum class PanelCheckStep {
    DIM_INSTRUCTIONS,
    STEP1_BLACK_SQUARE,
    STEP2_ALT_FLASH,
    RESULT
}

@Composable
fun TestLiveScope.PanelTypeCheckTest() {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var step by remember { mutableStateOf(PanelCheckStep.DIM_INSTRUCTIONS) }
    var sawEdgeGlow by remember { mutableStateOf<Boolean?>(null) }
    var sawBrightnessPulse by remember { mutableStateOf<Boolean?>(null) }
    var flashSecond by remember { mutableIntStateOf(0) }
    var flashIsWhite by remember { mutableStateOf(true) }
    var flashFinished by remember { mutableStateOf(false) }

    LaunchedEffect(step) {
        if (step == PanelCheckStep.STEP2_ALT_FLASH) {
            flashSecond = 0
            flashFinished = false
            for (sec in 1..10) {
                flashIsWhite = sec % 2 == 1
                flashSecond = sec
                delay(1_000L)
            }
            flashFinished = true
        }
    }

    when (step) {
        PanelCheckStep.DIM_INSTRUCTIONS -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.paper)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = spacing.pagePadding, vertical = spacing.sectionGap),
                verticalArrangement = Arrangement.Center
            ) {
                Panel(testTag = "panel_check_dim_instructions") {
                    Text(
                        text = "Step 1 of 2 · Dim the room",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Dim your room lights before checking black levels",
                        style = typography.title,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Next we will show a pure black screen with a small white square. In a dark room, LCD panels emit a faint gray edge glow while OLED panels stay completely dark.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.gap))
                    InkButton(
                        text = "Show black screen",
                        testTag = "panel_check_begin_step1_btn",
                        variant = InkButtonVariant.INK,
                        onClick = {
                            triggerHaptic(false)
                            hideControls()
                            step = PanelCheckStep.STEP1_BLACK_SQUARE
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        PanelCheckStep.STEP1_BLACK_SQUARE -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DisplayTestColorTokens.pureBlack)
                    .testTag("panel_check_step1_surface")
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(sizes.panelCheckSquareSize)
                        .background(DisplayTestColorTokens.pureWhite)
                        .testTag("panel_check_white_square")
                )

                Panel(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = spacing.pagePadding, vertical = spacing.sectionGap)
                ) {
                    Text(
                        text = "Step 1 of 2",
                        style = typography.label,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Do you see a faint glow in the black areas, especially near the edges?",
                        style = typography.panelTitle,
                        color = colors.ink,
                        modifier = Modifier.testTag("panel_check_q1_text")
                    )
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "Yes",
                            testTag = "panel_check_q1_yes_btn",
                            variant = InkButtonVariant.QUIET,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                sawEdgeGlow = true
                                step = PanelCheckStep.STEP2_ALT_FLASH
                            },
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "No",
                            testTag = "panel_check_q1_no_btn",
                            variant = InkButtonVariant.INK,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                sawEdgeGlow = false
                                step = PanelCheckStep.STEP2_ALT_FLASH
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        PanelCheckStep.STEP2_ALT_FLASH -> {
            val flashBg = if (flashIsWhite) {
                DisplayTestColorTokens.pureWhite
            } else {
                DisplayTestColorTokens.pureBlack
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(flashBg)
                    .testTag("panel_check_step2_surface")
            ) {
                Panel(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = spacing.pagePadding, vertical = spacing.sectionGap)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Step 2 of 2 · ${flashSecond} / 10 s",
                            style = typography.label,
                            color = colors.muted,
                            modifier = Modifier.testTag("panel_check_step2_timer")
                        )
                        LabPill(
                            text = if (flashFinished) "Cycle complete" else "Alternating",
                            hue = colors.well
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    SegBar(
                        progress = (flashSecond / 10f).coerceIn(0f, 1f),
                        hue = colors.hardwareHue
                    )
                    Spacer(Modifier.height(spacing.md))
                    Text(
                        text = "Did the brightness pulse or dim?",
                        style = typography.panelTitle,
                        color = colors.ink,
                        modifier = Modifier.testTag("panel_check_q2_text")
                    )
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "Yes",
                            testTag = "panel_check_q2_yes_btn",
                            variant = InkButtonVariant.QUIET,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                sawBrightnessPulse = true
                                // W4.4 — both answers feed the estimator; a
                                // pulse alone no longer forces "Likely OLED".
                                val estimate = estimatePanelType(sawEdgeGlow, true)
                                suggestPass(
                                    note = "${estimate.label} (estimated)",
                                    measuredValues = mapOf(
                                        "estimate" to estimate.label,
                                        "edgeGlow" to (sawEdgeGlow == true).toString(),
                                        "brightnessPulse" to "true"
                                    )
                                )
                                step = PanelCheckStep.RESULT
                            },
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "No",
                            testTag = "panel_check_q2_no_btn",
                            variant = InkButtonVariant.INK,
                            compact = true,
                            onClick = {
                                triggerHaptic(false)
                                sawBrightnessPulse = false
                                val estimate = estimatePanelType(sawEdgeGlow, false)
                                suggestPass(
                                    note = "${estimate.label} (estimated)",
                                    measuredValues = mapOf(
                                        "estimate" to estimate.label,
                                        "edgeGlow" to (sawEdgeGlow == true).toString(),
                                        "brightnessPulse" to "false"
                                    )
                                )
                                step = PanelCheckStep.RESULT
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        PanelCheckStep.RESULT -> {
            // W4.4 — the result comes from the two-answer estimator, so
            // contradictory answers show Inconclusive instead of silently
            // picking a panel type.
            val estimate = estimatePanelType(sawEdgeGlow, sawBrightnessPulse)
            val resultLabel = estimate.label
            val resultHue = when (estimate) {
                PanelTypeEstimate.LIKELY_LCD -> colors.filesHue
                PanelTypeEstimate.LIKELY_OLED -> colors.cleanHue
                PanelTypeEstimate.INCONCLUSIVE -> colors.muted
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.paper)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = spacing.pagePadding, vertical = spacing.sectionGap),
                verticalArrangement = Arrangement.Center
            ) {
                Panel(testTag = "panel_check_result_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Panel check result",
                            style = typography.title,
                            color = colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(spacing.sm))
                        LabPill(
                            text = resultLabel,
                            hue = resultHue,
                            testTag = "panel_check_result_pill"
                        )
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Estimate based on visual observation — Android APIs do not expose physical panel chemistry directly.",
                        style = typography.body,
                        color = colors.muted,
                        modifier = Modifier.testTag("panel_check_estimate_note")
                    )
                    if (sawBrightnessPulse == true) {
                        Spacer(Modifier.height(spacing.sm))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            modifier = Modifier.testTag("panel_check_pulse_note")
                        ) {
                            SignalDot(color = colors.hardwareHue)
                            Text(
                                text = "Brightness adjusts with content",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.gap))
                    InkButton(
                        text = "Run check again",
                        testTag = "panel_check_rerun_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Refresh,
                        onClick = {
                            triggerHaptic(false)
                            sawEdgeGlow = null
                            sawBrightnessPulse = null
                            step = PanelCheckStep.DIM_INSTRUCTIONS
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private val displayPatternChecks = listOf(
    DisplayTestPattern.BANDING,
    DisplayTestPattern.GRAYSCALE,
    DisplayTestPattern.COLOR_BARS,
    DisplayTestPattern.REFRESH_RATE
)

@Composable
fun TestLiveScope.DisplayPatternsTest() {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var activePattern by remember { mutableStateOf<DisplayTestPattern?>(null) }
    val patternStatuses = remember {
        mutableStateMapOf<DisplayTestPattern, TestStatus>().apply {
            displayPatternChecks.forEach { put(it, TestStatus.UNTESTED) }
        }
    }

    val recordPatternStatus: (DisplayTestPattern, TestStatus) -> Unit = { pattern, status ->
        triggerHaptic(false)
        patternStatuses[pattern] = status
        val doneCount = displayPatternChecks.count { patternStatuses[it] != TestStatus.UNTESTED }
        if (doneCount == displayPatternChecks.size) {
            val allPass = displayPatternChecks.all { patternStatuses[it] == TestStatus.PASS }
            val summaryNote = displayPatternChecks.joinToString(", ") {
                "${it.title}: ${(patternStatuses[it] ?: TestStatus.UNTESTED).label}"
            }
            if (allPass) {
                suggestPass(
                    note = summaryNote,
                    measuredValues = displayPatternChecks.associate { it.name to "Pass" }
                )
            } else {
                revealControls(keepVisible = true)
            }
        } else {
            revealControls(keepVisible = false)
        }
        activePattern = null
    }

    val currentPattern = activePattern
    if (currentPattern != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("display_pattern_fullscreen_${currentPattern.name.lowercase()}")
        ) {
            when (currentPattern) {
                DisplayTestPattern.BANDING -> DisplayBandingPatternSurface()
                DisplayTestPattern.GRAYSCALE -> DisplayGrayscalePatternSurface()
                DisplayTestPattern.COLOR_BARS -> DisplayColorBarsPatternSurface()
                DisplayTestPattern.REFRESH_RATE -> DisplayRefreshRateBarSurface()
                else -> DisplayBandingPatternSurface()
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = spacing.gap, vertical = spacing.sm)
            ) {
                InkButton(
                    text = currentPattern.title,
                    testTag = "display_pattern_back_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    compact = true,
                    onClick = {
                        triggerHaptic(false)
                        activePattern = null
                        revealControls(keepVisible = false)
                    }
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(colors.surface)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = spacing.pagePadding, vertical = spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Fail",
                    testTag = "display_pattern_fail_btn",
                    variant = InkButtonVariant.QUIET,
                    hue = colors.danger,
                    compact = true,
                    onClick = { recordPatternStatus(currentPattern, TestStatus.FAIL) },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Skip",
                    testTag = "display_pattern_skip_btn",
                    variant = InkButtonVariant.TEXT,
                    compact = true,
                    onClick = { recordPatternStatus(currentPattern, TestStatus.SKIPPED) },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Pass",
                    testTag = "display_pattern_pass_btn",
                    variant = InkButtonVariant.INK,
                    compact = true,
                    onClick = { recordPatternStatus(currentPattern, TestStatus.PASS) },
                    modifier = Modifier.weight(1.2f)
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("display_patterns_menu"),
            contentPadding = PaddingValues(
                start = spacing.pagePadding,
                end = spacing.pagePadding,
                top = spacing.sectionGap + spacing.sectionGap,
                bottom = spacing.sectionGap + spacing.sectionGap
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            item(key = "patterns_header") {
                val passCount = displayPatternChecks.count { patternStatuses[it] == TestStatus.PASS }
                SectionHeader(
                    title = "Screen test patterns",
                    actionLabel = "$passCount/${displayPatternChecks.size} pass"
                )
            }

            items(
                items = displayPatternChecks,
                key = { it.name }
            ) { pattern ->
                val status = patternStatuses[pattern] ?: TestStatus.UNTESTED
                ListRow(
                    title = pattern.title,
                    subtitle = pattern.subtitle,
                    testTag = "display_pattern_item_${pattern.name.lowercase()}",
                    leadingContent = {
                        ShapeTile(
                            icon = patternIcon(pattern),
                            shape = patternShape(pattern),
                            hue = colors.hardwareHue,
                            size = sizes.shapeTileSmall,
                            contentDescription = pattern.title
                        )
                    },
                    trailingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            LabPill(text = status.label, hue = colors.well)
                            TestStatusLed(status = status)
                        }
                    },
                    onClick = {
                        triggerHaptic(false)
                        hideControls()
                        activePattern = pattern
                    }
                )
            }
        }
    }
}

private fun patternIcon(pattern: DisplayTestPattern) = when (pattern) {
    DisplayTestPattern.BANDING -> Icons.Rounded.Gradient
    DisplayTestPattern.GRAYSCALE -> Icons.Rounded.Contrast
    DisplayTestPattern.COLOR_BARS -> Icons.Rounded.Palette
    DisplayTestPattern.REFRESH_RATE -> Icons.Rounded.Speed
    else -> Icons.Rounded.GridView
}

private fun patternShape(pattern: DisplayTestPattern) = when (pattern) {
    DisplayTestPattern.BANDING -> RubidiumShape.GEM
    DisplayTestPattern.GRAYSCALE -> RubidiumShape.PENTAGON
    DisplayTestPattern.COLOR_BARS -> RubidiumShape.COOKIE_9
    DisplayTestPattern.REFRESH_RATE -> RubidiumShape.SUNNY
    else -> RubidiumShape.FLOWER
}

private enum class BurnInPhase {
    WHITE_SOAK,
    GRAY_INSPECT
}

@Composable
fun TestLiveScope.BurnInCheckTest(
    whiteDurationSeconds: Int = 20
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var phase by remember { mutableStateOf(BurnInPhase.WHITE_SOAK) }
    var remainingSeconds by remember(whiteDurationSeconds) { mutableIntStateOf(whiteDurationSeconds.coerceAtLeast(1)) }
    var runGeneration by remember { mutableIntStateOf(0) }

    // W4.4 — burn-in is judged at maximum brightness, restored on exit
    // (window attribute, no permission needed).
    MaxBrightnessEffect(enabled = true)

    LaunchedEffect(runGeneration, whiteDurationSeconds) {
        phase = BurnInPhase.WHITE_SOAK
        val totalSecs = whiteDurationSeconds.coerceAtLeast(1)
        remainingSeconds = totalSecs
        for (sec in totalSecs downTo 1) {
            remainingSeconds = sec
            delay(1_000L)
        }
        remainingSeconds = 0
        phase = BurnInPhase.GRAY_INSPECT
        triggerHaptic(true)
        revealControls(keepVisible = true)
    }

    val bgColor = if (phase == BurnInPhase.WHITE_SOAK) {
        DisplayTestColorTokens.pureWhite
    } else {
        DisplayTestColorTokens.neutralGray50
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (chromeVisible) {
                        hideControls()
                    } else {
                        revealControls(keepVisible = phase == BurnInPhase.GRAY_INSPECT)
                    }
                }
                .testTag(
                    if (phase == BurnInPhase.WHITE_SOAK) {
                        "burn_in_white_surface"
                    } else {
                        "burn_in_gray_surface"
                    }
                )
        )
        AnimatedVisibility(
            visible = phase == BurnInPhase.WHITE_SOAK && chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = spacing.sectionGap + spacing.gap)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(radii.pill))
                    .background(colors.dock)
                    .padding(horizontal = spacing.gap, vertical = spacing.xs)
                    .testTag("burn_in_soak_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                SignalDot(color = colors.hardwareHue)
                Text(
                    text = "Full white · ${remainingSeconds}s before 50% gray",
                    style = typography.label,
                    color = colors.onDock
                )
            }
        }

        AnimatedVisibility(
            visible = phase == BurnInPhase.GRAY_INSPECT && chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = spacing.pagePadding)
        ) {
            Panel(testTag = "burn_in_gray_prompt") {
                Text(
                    text = "50% neutral gray",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Look closely for faint ghost images, status-bar outlines, or uneven shading. Tap the screen to hide overlays, then record Pass or Fail.",
                    style = typography.body,
                    color = colors.muted
                )
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "Run 20s white again",
                    testTag = "burn_in_rerun_btn",
                    variant = InkButtonVariant.QUIET,
                    icon = Icons.Rounded.Refresh,
                    compact = true,
                    onClick = {
                        triggerHaptic(false)
                        hideControls()
                        runGeneration += 1
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
