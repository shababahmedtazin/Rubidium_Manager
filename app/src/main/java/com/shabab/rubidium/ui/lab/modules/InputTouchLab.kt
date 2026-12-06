package com.shabab.rubidium.ui.lab.modules

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.lab.LabPill
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

data class TouchPointerSnapshot(
    val id: Long,
    val displayNumber: Int,
    val x: Float,
    val y: Float,
    val pressure: Float,
    val sizeNorm: Float
)

data class TouchGestureEvent(
    val id: Long,
    val kind: String,
    val detail: String
)

@Composable
internal fun MultiTouchTrackerSurface(
    activePointers: List<TouchPointerSnapshot>,
    maxPointersReached: Int,
    onPointersUpdated: (List<TouchPointerSnapshot>) -> Unit,
    onGestureDetected: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    surfaceHeight: Dp? = null,
    testTag: String = "input_touch_canvas",
    /** W4.4 — per-event input-to-app delay sample in ms
     *  (SystemClock.uptimeMillis() − event uptime). The caller averages
     *  it; the surface never invents a latency number itself. */
    onLatencySample: (Float) -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val textMeasurer = rememberTextMeasurer()

    val pointerPalette = remember(colors) {
        listOf(
            colors.hardwareHue,
            colors.appsHue,
            colors.cleanHue,
            colors.filesHue,
            colors.ink
        )
    }

    val preMeasuredIds = remember(typography, colors) {
        (1..10).associateWith { idx ->
            val bg = pointerPalette[(idx - 1) % pointerPalette.size]
            textMeasurer.measure(
                text = "#$idx",
                style = typography.label.copy(color = colors.onColor(bg))
            )
        }
    }

    val boxMod = if (surfaceHeight != null) {
        modifier
            .fillMaxWidth()
            .height(surfaceHeight)
    } else {
        modifier.fillMaxSize()
    }

    Box(
        modifier = boxMod
            .testTag(testTag)
            .clip(RoundedCornerShape(radii.inner))
            .background(colors.well)
            .pointerInput(Unit) {
                var pressStartMs = 0L
                var pressStartPos = Offset.Zero
                var lastTwoFingerDist = 0f
                var lastTwoFingerAngle = 0f
                var loggedPinch = false
                var loggedRotate = false
                var loggedLongPress = false
                // W4.4 — double-tap + scroll complete the gesture log
                // (tap, double-tap, long-press, fling, scroll, pinch,
                // rotate). A GestureDetector was not used: this surface
                // needs raw multi-pointer tracking, which GestureDetector
                // does not provide.
                var lastTapMs = 0L
                var lastTapPos = Offset.Zero
                var loggedScroll = false

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        // W4.4 — input-to-app delay: dispatch time minus the
                        // event's own uptime, sampled once per event.
                        event.changes.firstOrNull()?.let { change ->
                            val delayMs = (SystemClock.uptimeMillis() - change.uptimeMillis)
                                .toFloat().coerceIn(0f, 500f)
                            onLatencySample(delayMs)
                        }
                        val pressed = event.changes.filter { it.pressed }
                        val snapshots = pressed.mapIndexed { idx, change ->
                            TouchPointerSnapshot(
                                id = change.id.value,
                                displayNumber = idx + 1,
                                x = change.position.x,
                                y = change.position.y,
                                pressure = change.pressure.coerceIn(0.1f, 1.0f),
                                sizeNorm = (0.35f + change.pressure * 0.45f).coerceIn(0.2f, 1.0f)
                            )
                        }
                        onPointersUpdated(snapshots)

                        val nowMs = System.currentTimeMillis()
                        when (event.type) {
                            PointerEventType.Press -> {
                                if (pressed.size == 1) {
                                    pressStartMs = nowMs
                                    pressStartPos = pressed.first().position
                                    loggedLongPress = false
                                    loggedScroll = false
                                } else if (pressed.size >= 2) {
                                    val p0 = pressed[0].position
                                    val p1 = pressed[1].position
                                    lastTwoFingerDist = hypot(p1.x - p0.x, p1.y - p0.y)
                                    lastTwoFingerAngle = atan2(p1.y - p0.y, p1.x - p0.x)
                                    loggedPinch = false
                                    loggedRotate = false
                                }
                            }
                            PointerEventType.Move -> {
                                if (pressed.size == 1 && !loggedLongPress) {
                                    val dist = hypot(
                                        pressed[0].position.x - pressStartPos.x,
                                        pressed[0].position.y - pressStartPos.y
                                    )
                                    if (nowMs - pressStartMs > 480L && dist < 24f) {
                                        loggedLongPress = true
                                        onGestureDetected("Long-press", "Held ${nowMs - pressStartMs} ms")
                                    } else if (!loggedScroll && dist > 24f) {
                                        // W4.4 — scroll: single-finger drag
                                        // past touch slop, logged once per press.
                                        loggedScroll = true
                                        onGestureDetected("Scroll", "${dist.toInt()} px drag")
                                    }
                                } else if (pressed.size >= 2) {
                                    val p0 = pressed[0].position
                                    val p1 = pressed[1].position
                                    val dist = hypot(p1.x - p0.x, p1.y - p0.y)
                                    val angle = atan2(p1.y - p0.y, p1.x - p0.x)
                                    if (!loggedPinch && lastTwoFingerDist > 1f && kotlin.math.abs(dist - lastTwoFingerDist) > 36f) {
                                        loggedPinch = true
                                        val scale = dist / lastTwoFingerDist
                                        onGestureDetected("Pinch", String.format(Locale.US, "Scale %.2fx", scale))
                                    }
                                    if (!loggedRotate && kotlin.math.abs(angle - lastTwoFingerAngle) > 0.28f) {
                                        loggedRotate = true
                                        val deg = Math.toDegrees((angle - lastTwoFingerAngle).toDouble())
                                        onGestureDetected("Rotate", String.format(Locale.US, "%.0f° delta", deg))
                                    }
                                }
                            }
                            PointerEventType.Release -> {
                                if (pressed.isEmpty() && event.changes.isNotEmpty()) {
                                    val endPos = event.changes.first().position
                                    val dist = hypot(endPos.x - pressStartPos.x, endPos.y - pressStartPos.y)
                                    val elapsed = (nowMs - pressStartMs).coerceAtLeast(1L)
                                    when {
                                        dist > 90f && elapsed < 360L -> onGestureDetected("Fling", "${dist.toInt()} px swipe")
                                        !loggedLongPress && dist < 28f -> {
                                            // W4.4 — double-tap: second tap
                                            // within 300 ms and 48 px of the last.
                                            val tapGap = nowMs - lastTapMs
                                            val tapDist = hypot(endPos.x - lastTapPos.x, endPos.y - lastTapPos.y)
                                            if (tapGap in 1L..300L && tapDist < 48f) {
                                                onGestureDetected("Double-tap", "at (${endPos.x.toInt()}, ${endPos.y.toInt()})")
                                                lastTapMs = 0L
                                            } else {
                                                onGestureDetected("Tap", "at (${endPos.x.toInt()}, ${endPos.y.toInt()})")
                                                lastTapMs = nowMs
                                                lastTapPos = endPos
                                            }
                                        }
                                    }
                                }
                            }
                            else -> Unit
                        }
                        event.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val gridStroke = sizes.gridLineStroke.toPx()
            val guideColor = colors.muted.copy(alpha = 0.14f)
            val cols = 4
            val rows = 4
            for (c in 1 until cols) {
                val x = size.width * (c.toFloat() / cols)
                drawLine(guideColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = gridStroke)
            }
            for (r in 1 until rows) {
                val y = size.height * (r.toFloat() / rows)
                drawLine(guideColor, Offset(0f, y), Offset(size.width, y), strokeWidth = gridStroke)
            }

            val baseRadius = sizes.multiTouchDotSize.toPx() * 0.52f
            for (i in activePointers.indices) {
                val ptr = activePointers[i]
                val dotColor = pointerPalette[(ptr.displayNumber - 1) % pointerPalette.size]
                val radius = baseRadius * (0.85f + ptr.pressure * 0.35f)
                val center = Offset(ptr.x, ptr.y)

                drawLine(
                    color = dotColor.copy(alpha = 0.35f),
                    start = Offset(0f, ptr.y),
                    end = Offset(size.width, ptr.y),
                    strokeWidth = gridStroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = dotColor.copy(alpha = 0.35f),
                    start = Offset(ptr.x, 0f),
                    end = Offset(ptr.x, size.height),
                    strokeWidth = gridStroke,
                    cap = StrokeCap.Round
                )
                drawCircle(color = dotColor, radius = radius, center = center)

                val measured = preMeasuredIds[ptr.displayNumber.coerceIn(1, 10)]
                if (measured != null) {
                    drawText(
                        textLayoutResult = measured,
                        topLeft = Offset(
                            center.x - measured.size.width * 0.5f,
                            center.y - measured.size.height * 0.5f
                        )
                    )
                }
            }
        }

        if (activePointers.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(spacing.gap),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = "Touch with multiple fingers",
                    style = typography.panelTitle,
                    color = colors.ink
                )
                Text(
                    text = "Max pointers reached: $maxPointersReached · Tap, hold, fling, pinch or rotate",
                    style = typography.label,
                    color = colors.muted
                )
            }
        }
    }
}

@Composable
internal fun FullscreenTouchLabDialog(
    activePointers: List<TouchPointerSnapshot>,
    maxPointersReached: Int,
    gestureLog: List<TouchGestureEvent>,
    onPointersUpdated: (List<TouchPointerSnapshot>) -> Unit,
    onGestureDetected: (String, String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    onLatencySample: (Float) -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(spacing.gap)
                .testTag("input_fullscreen_touch_lab"),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Touch lab",
                        style = typography.title,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Active: ${activePointers.size} · Max reached: $maxPointersReached",
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    InkButton(
                        text = "Reset",
                        testTag = "touch_lab_fs_reset_btn",
                        variant = InkButtonVariant.QUIET,
                        icon = Icons.Rounded.Refresh,
                        compact = true,
                        onClick = onReset
                    )
                    InkButton(
                        text = "Close",
                        testTag = "touch_lab_fs_close_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.Close,
                        compact = true,
                        onClick = onDismiss
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                MultiTouchTrackerSurface(
                    activePointers = activePointers,
                    maxPointersReached = maxPointersReached,
                    onPointersUpdated = onPointersUpdated,
                    onGestureDetected = onGestureDetected,
                    testTag = "input_touch_fs_canvas",
                    onLatencySample = onLatencySample
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val latest = gestureLog.firstOrNull()
                Text(
                    text = if (latest != null) "Last gesture: ${latest.kind} · ${latest.detail}" else "Waiting for touch gestures",
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                LabPill(
                    text = "Max $maxPointersReached pts",
                    hue = colors.hardwareHue
                )
            }
        }
    }
}
