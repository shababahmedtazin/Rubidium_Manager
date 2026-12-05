package com.shabab.rubidium.ui.design.lab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.shabab.rubidium.data.model.AmbientKind
import com.shabab.rubidium.ui.design.RubidiumTheme

/**
 * Flat Ink & Signal area chart: solid tinted fill under a 3dp curve with a live signal dot.
 * Zero gradients, zero allocations inside Canvas draw.
 */
@Composable
fun AreaChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = RubidiumTheme.colors.ink,
    fillColor: Color = RubidiumTheme.colors.hardwareHue.copy(alpha = 0.22f),
    dotColor: Color = RubidiumTheme.colors.signal,
    height: Dp = RubidiumTheme.sizes.chartHeight,
    testTag: String = "lab_area_chart"
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val effects = RubidiumTheme.effects
    val strokeDp = sizes.chartLineStroke
    val liveDotDp = sizes.liveDotSize
    val isWarmDarkViz = effects.ambientKind == AmbientKind.HIVE ||
        effects.ambientKind == AmbientKind.RUBIDIUM_FLAME
    val resolvedLineColor = if (isWarmDarkViz && lineColor == colors.ink) colors.signal else lineColor
    val resolvedDotColor = if (isWarmDarkViz && lineColor == colors.ink && dotColor == colors.signal) {
        colors.ink
    } else {
        dotColor
    }

    val linePath = remember { Path() }
    val fillPath = remember { Path() }

    Box(
        modifier = modifier
            .testTag(testTag)
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(radii.inner))
            .background(colors.well)
            .padding(horizontal = spacing.md, vertical = spacing.sm)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (values.size < 2) return@Canvas
            var minVal = Float.POSITIVE_INFINITY
            var maxVal = Float.NEGATIVE_INFINITY
            for (i in values.indices) {
                val v = values[i]
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
            }
            if (!minVal.isFinite() || !maxVal.isFinite()) return@Canvas
            val range = (maxVal - minVal).coerceAtLeast(0.5f)
            val dotR = liveDotDp.toPx() / 2f
            val padY = spacing.sm.toPx() + dotR
            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
            val usableW = (size.width - dotR * 2f).coerceAtLeast(1f)
            val stepX = usableW / (values.size - 1).coerceAtLeast(1)
            val baselineY = size.height - spacing.xs.toPx()

            linePath.reset()
            fillPath.reset()

            var prevX = 0f
            var prevY = 0f
            var lastX = 0f
            var lastY = 0f

            for (i in values.indices) {
                val norm = ((values[i] - minVal) / range).coerceIn(0f, 1f)
                val x = dotR + i * stepX
                val y = padY + (1f - norm) * usableH
                if (i == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, baselineY)
                    fillPath.lineTo(x, y)
                } else {
                    val cx = (prevX + x) * 0.5f
                    linePath.cubicTo(cx, prevY, cx, y, x, y)
                    fillPath.cubicTo(cx, prevY, cx, y, x, y)
                }
                prevX = x
                prevY = y
                lastX = x
                lastY = y
            }

            fillPath.lineTo(lastX, baselineY)
            fillPath.close()

            drawPath(path = fillPath, color = fillColor)
            drawPath(
                path = linePath,
                color = resolvedLineColor,
                style = Stroke(width = strokeDp.toPx(), cap = StrokeCap.Round)
            )
            drawCircle(
                color = resolvedDotColor,
                radius = dotR,
                center = Offset(lastX, lastY)
            )
        }
    }
}
