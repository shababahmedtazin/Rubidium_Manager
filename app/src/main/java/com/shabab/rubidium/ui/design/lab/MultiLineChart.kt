package com.shabab.rubidium.ui.design.lab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.SignalDot

@Immutable
data class LabChartSeries(
    val id: String,
    val label: String,
    val color: Color,
    val values: List<Float>,
    val latestLabel: String = ""
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiLineChart(
    series: List<LabChartSeries>,
    modifier: Modifier = Modifier,
    minValue: Float? = null,
    maxValue: Float? = null,
    height: Dp = 180.dp,
    rangeLabels: Pair<String, String>? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val activeSeries = remember(series) { series.filter { it.values.size >= 2 } }
    val computedMin = remember(activeSeries, minValue) {
        minValue ?: (activeSeries.minOfOrNull { s -> s.values.minOrNull() ?: 0f } ?: 0f)
    }
    val computedMax = remember(activeSeries, maxValue, computedMin) {
        val rawMax = maxValue ?: (activeSeries.maxOfOrNull { s -> s.values.maxOrNull() ?: 100f } ?: 100f)
        rawMax.coerceAtLeast(computedMin + 1f)
    }
    val chartPath = remember { Path() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = height)
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well)
                .padding(horizontal = spacing.md, vertical = spacing.sm)
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                if (activeSeries.isEmpty()) return@Canvas
                val range = (computedMax - computedMin).coerceAtLeast(1f)
                val dotR = sizes.liveDotSize.toPx() / 2f
                val padY = spacing.sm.toPx() + dotR
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                val usableW = (size.width - dotR * 2f).coerceAtLeast(1f)
                val strokePx = sizes.chartLineStroke.toPx()

                // Flat horizontal reference guide lines (start / mid / end)
                val gridColor = colors.muted.copy(alpha = 0.18f)
                val guideStroke = sizes.gridLineStroke.toPx() * 0.5f
                drawLine(
                    color = gridColor,
                    start = Offset(0f, padY),
                    end = Offset(size.width, padY),
                    strokeWidth = guideStroke
                )
                drawLine(
                    color = gridColor,
                    start = Offset(0f, padY + usableH * 0.5f),
                    end = Offset(size.width, padY + usableH * 0.5f),
                    strokeWidth = guideStroke
                )
                drawLine(
                    color = gridColor,
                    start = Offset(0f, padY + usableH),
                    end = Offset(size.width, padY + usableH),
                    strokeWidth = guideStroke
                )

                activeSeries.forEach { line ->
                    val vals = line.values
                    val stepX = usableW / (vals.size - 1).coerceAtLeast(1)
                    chartPath.reset()
                    var prevX = 0f
                    var prevY = 0f
                    vals.forEachIndexed { idx, v ->
                        val norm = ((v - computedMin) / range).coerceIn(0f, 1f)
                        val x = dotR + idx * stepX
                        val y = padY + (1f - norm) * usableH
                        if (idx == 0) {
                            chartPath.moveTo(x, y)
                        } else {
                            val cx = (prevX + x) / 2f
                            chartPath.cubicTo(cx, prevY, cx, y, x, y)
                        }
                        prevX = x
                        prevY = y
                    }
                    drawPath(
                        path = chartPath,
                        color = line.color,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                    drawCircle(
                        color = line.color,
                        radius = dotR,
                        center = Offset(prevX, prevY)
                    )
                }
            }

            if (rangeLabels != null) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = rangeLabels.second,
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1
                    )
                    Text(
                        text = rangeLabels.first,
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1
                    )
                }
            }
        }

        if (activeSeries.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                activeSeries.forEach { s ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        SignalDot(color = s.color)
                        val caption = if (s.latestLabel.isNotBlank()) "${s.label} (${s.latestLabel})" else s.label
                        Text(
                            text = caption,
                            style = typography.label,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
