package com.shabab.rubidium.ui.design.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.AmbientKind
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.shapes.rubidiumHexMorphPath
import com.shabab.rubidium.ui.design.shapes.rubidiumMorphPath
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio
import kotlin.math.roundToInt

enum class NumeralSize {
    DISPLAY_72,
    TITLE_32,
    VITAL_22,
    PANEL_16
}

@Composable
fun SignalDot(
    color: Color = RubidiumTheme.colors.signal,
    modifier: Modifier = Modifier,
    size: Dp = RubidiumTheme.sizes.signalDot
) {
    val containerColor = LocalContainerColor.current.takeIf { it != Color.Unspecified }
        ?: LocalPlateColor.current
    val fgColor = LocalContentColor.current
    val minDotContrast = if (RubidiumTheme.colors.isHighContrast) 3.5f else 2.6f
    val effectiveColor = if (
        containerColor != Color.Unspecified &&
        wcagContrastRatio(color, containerColor) < minDotContrast
    ) {
        fgColor
    } else {
        color
    }
    Canvas(modifier = modifier.size(size)) {
        drawCircle(color = effectiveColor)
    }
}

@Composable
fun Numeral(
    value: Float,
    modifier: Modifier = Modifier,
    unit: String? = null,
    size: NumeralSize = NumeralSize.DISPLAY_72,
    color: Color = LocalContentColor.current,
    decimals: Int = 0
) {
    val motion = RubidiumTheme.motion
    val typography = RubidiumTheme.typography
    val spacing = RubidiumTheme.spacing

    val animated by animateFloatAsState(
        targetValue = value,
        animationSpec = motion.expressiveSpring(),
        label = "numeral_count_up"
    )
    val formatted = if (decimals <= 0) {
        animated.roundToInt().toString()
    } else {
        String.format("%.${decimals}f", animated)
    }
    val textStyle = when (size) {
        NumeralSize.DISPLAY_72 -> typography.display
        NumeralSize.TITLE_32 -> typography.title
        NumeralSize.VITAL_22 -> typography.numeralCompact
        NumeralSize.PANEL_16 -> typography.panelTitle
    }

    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Bottom
    ) {
        Text(
            text = formatted,
            style = textStyle,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
        if (!unit.isNullOrBlank()) {
            val unitAlpha = if (RubidiumTheme.colors.isHighContrast) 0.90f else 0.74f
            Spacer(Modifier.width(spacing.xs))
            val unitStyle = when (size) {
                NumeralSize.DISPLAY_72 -> typography.title
                NumeralSize.VITAL_22 -> typography.label
                else -> typography.body
            }
            Text(
                text = unit,
                style = unitStyle,
                color = color.copy(alpha = unitAlpha),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.padding(bottom = spacing.xs)
            )
        }
    }
}

@Composable
fun Numeral(
    text: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    size: NumeralSize = NumeralSize.DISPLAY_72,
    color: Color = LocalContentColor.current
) {
    val typography = RubidiumTheme.typography
    val spacing = RubidiumTheme.spacing
    val textStyle = when (size) {
        NumeralSize.DISPLAY_72 -> typography.display
        NumeralSize.TITLE_32 -> typography.title
        NumeralSize.VITAL_22 -> typography.numeralCompact
        NumeralSize.PANEL_16 -> typography.panelTitle
    }
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Bottom
    ) {
        Text(
            text = text,
            style = textStyle,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
        if (!unit.isNullOrBlank()) {
            val unitAlpha = if (RubidiumTheme.colors.isHighContrast) 0.90f else 0.74f
            Spacer(Modifier.width(spacing.xs))
            val unitStyle = when (size) {
                NumeralSize.DISPLAY_72 -> typography.title
                NumeralSize.VITAL_22 -> typography.label
                else -> typography.body
            }
            Text(
                text = unit,
                style = unitStyle,
                color = color.copy(alpha = unitAlpha),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.padding(bottom = spacing.xs)
            )
        }
    }
}

@Composable
fun SegBar(
    progress: Float,
    modifier: Modifier = Modifier,
    hue: Color = RubidiumTheme.colors.signal,
    height: Dp = RubidiumTheme.sizes.segBarHeight,
    trackColor: Color = RubidiumTheme.colors.well,
    /** W3.4 — optional threshold ticks (fractions 0..1), e.g. thermal headroom marks. */
    marks: List<Float> = emptyList()
) {
    val radii = RubidiumTheme.radii
    val motion = RubidiumTheme.motion
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = motion.expressiveSpring(),
        label = "seg_bar_progress"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(radii.badge))
            .background(trackColor)
    ) {
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress.coerceAtLeast(0.04f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(radii.badge))
                    .background(hue)
            )
        }
        // Threshold ticks: thin vertical marks over the track.
        val markColor = RubidiumTheme.colors.ink
        marks.filter { it in 0f..1f }.forEach { mark ->
            Box(
                modifier = Modifier
                    .offset(x = (maxWidth * mark) - 1.dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(markColor)
            )
        }
    }
}

@Composable
fun SegBar(
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
    height: Dp = RubidiumTheme.sizes.segBarHeight,
    trackColor: Color = RubidiumTheme.colors.well
) {
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(radii.badge))
            .background(trackColor)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(sizes.segBarGap)
        ) {
            segments.filter { it.first > 0.005f }.forEach { (fraction, segColor) ->
                Box(
                    modifier = Modifier
                        .weight(fraction.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(radii.badge))
                        .background(segColor)
                )
            }
            val totalUsed = segments.sumOf { it.first.toDouble() }.toFloat().coerceIn(0f, 1f)
            val remaining = (1f - totalUsed)
            if (remaining > 0.02f) {
                Spacer(Modifier.weight(remaining))
            }
        }
    }
}

@Composable
fun CoreBarColumn(
    progress: Float,
    modifier: Modifier = Modifier,
    hue: Color = RubidiumTheme.colors.ink,
    height: Dp = RubidiumTheme.sizes.coreColumnHeight,
    width: Dp = RubidiumTheme.sizes.miniBarHeight
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val motion = RubidiumTheme.motion
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = motion.expressiveSpring(),
        label = "core_bar_col"
    )

    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(radii.badge))
            .background(colors.well),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(animatedProgress.coerceAtLeast(0.08f))
                    .clip(RoundedCornerShape(radii.badge))
                    .background(hue)
            )
        }
    }
}

@Composable
fun LineChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = RubidiumTheme.colors.ink,
    dotColor: Color = RubidiumTheme.colors.signal,
    height: Dp = RubidiumTheme.sizes.chartHeight,
    compact: Boolean = false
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

    val containerMod = if (compact) {
        modifier.height(height)
    } else {
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(radii.inner))
            .background(colors.well)
            .padding(horizontal = spacing.md, vertical = spacing.sm)
    }

    Box(modifier = containerMod) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (values.size < 2) return@Canvas
            val min = (values.minOrNull() ?: 0f).coerceAtMost(0f)
            val max = (values.maxOrNull() ?: 100f).coerceAtLeast(min + 1f)
            val range = (max - min).coerceAtLeast(1f)
            val dotR = (liveDotDp.toPx() / 2f)
            val padY = if (compact) spacing.xs.toPx() + dotR * 0.5f else spacing.sm.toPx() + dotR
            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
            val usableW = (size.width - dotR * 2f).coerceAtLeast(1f)
            val stepX = usableW / (values.size - 1).coerceAtLeast(1)

            val pts = values.mapIndexed { idx, v ->
                val norm = ((v - min) / range).coerceIn(0f, 1f)
                Offset(dotR + idx * stepX, padY + (1f - norm) * usableH)
            }

            val linePath = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 0 until pts.lastIndex) {
                    val p0 = pts[i]
                    val p1 = pts[i + 1]
                    val cx = (p0.x + p1.x) / 2f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }

            drawPath(
                path = linePath,
                color = resolvedLineColor,
                style = Stroke(width = strokeDp.toPx(), cap = StrokeCap.Round)
            )

            val last = pts.last()
            drawCircle(
                color = resolvedDotColor,
                radius = dotR,
                center = last
            )
        }
    }
}

@Composable
fun BarChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    barColor: Color = RubidiumTheme.colors.ink,
    height: Dp = RubidiumTheme.sizes.chartHeight,
    maxValue: Float? = null,
    columnColors: List<Color>? = null,
    bottomLabels: List<String>? = null,
    secondaryLabels: List<String>? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val effects = RubidiumTheme.effects
    val resolvedBarColor = if (
        (effects.ambientKind == AmbientKind.HIVE || effects.ambientKind == AmbientKind.RUBIDIUM_FLAME) &&
        barColor == colors.ink
    ) {
        colors.signal
    } else {
        barColor
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well)
                .padding(horizontal = spacing.gap, vertical = spacing.md)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (values.isEmpty()) return@Canvas
                val max = (maxValue ?: (values.maxOrNull() ?: 100f)).coerceAtLeast(1f)
                val gapPx = spacing.sm.toPx()
                val count = values.size
                val barW = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(spacing.xs.toPx())

                values.forEachIndexed { i, v ->
                    val frac = (v / max).coerceIn(0.08f, 1f)
                    val barH = (size.height * frac).coerceAtLeast(barW)
                    val x = i * (barW + gapPx)
                    val y = size.height - barH
                    val colColor = columnColors?.getOrNull(i) ?: resolvedBarColor
                    val barCorner = radii.badge.toPx()

                    drawRoundRect(
                        color = colors.surface,
                        topLeft = Offset(x, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(barCorner, barCorner)
                    )
                    drawRoundRect(
                        color = colColor,
                        topLeft = Offset(x, y),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barCorner, barCorner)
                    )
                }
            }
        }

        if (!bottomLabels.isNullOrEmpty() || !secondaryLabels.isNullOrEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            val count = values.size.coerceAtLeast(1)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.gap),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                for (i in 0 until count) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        secondaryLabels?.getOrNull(i)?.let { sec ->
                            Text(
                                text = sec,
                                style = typography.label,
                                color = colors.ink,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                        bottomLabels?.getOrNull(i)?.let { lbl ->
                            Text(
                                text = lbl,
                                style = typography.label,
                                color = colors.muted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MorphLoader(
    modifier: Modifier = Modifier,
    hue: Color = RubidiumTheme.colors.signal,
    size: Dp = RubidiumTheme.sizes.scanLoaderSize,
    label: String? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects

    val sequence = listOf(
        RubidiumShape.COOKIE_9,
        RubidiumShape.CLOVER_4,
        RubidiumShape.SOFT_BURST,
        RubidiumShape.SUNNY
    )

    val phase = if (motion.isReducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "morph_loader")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = sequence.size.toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "morph_phase"
        )
        animated
    }

    val idx = phase.toInt().coerceIn(0, sequence.lastIndex)
    val nextIdx = (idx + 1) % sequence.size
    val localProgress = (phase - idx).coerceIn(0f, 1f)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val path = if (effects.hexShapes) {
                rubidiumHexMorphPath(
                    stepIndex = idx,
                    progress = localProgress,
                    width = this.size.width,
                    height = this.size.height
                )
            } else {
                rubidiumMorphPath(
                    from = sequence[idx],
                    to = sequence[nextIdx],
                    progress = localProgress,
                    width = this.size.width,
                    height = this.size.height
                )
            }
            drawPath(path = path, color = hue)
        }
        if (!label.isNullOrBlank()) {
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = label,
                style = typography.label,
                color = colors.muted
            )
        }
    }
}

@Composable
fun Skeleton(
    modifier: Modifier = Modifier,
    height: Dp = RubidiumTheme.sizes.skeletonHeight,
    radius: Dp = RubidiumTheme.radii.chip
) {
    val colors = RubidiumTheme.colors
    val motion = RubidiumTheme.motion
    val alpha = if (motion.isReducedMotion) {
        0.65f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton_pulse")
        val animated by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.90f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        )
        animated
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .alpha(alpha)
            .clip(RoundedCornerShape(radius))
            .background(colors.well)
    )
}
