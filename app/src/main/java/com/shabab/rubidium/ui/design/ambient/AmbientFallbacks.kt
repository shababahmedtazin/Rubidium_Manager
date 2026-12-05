package com.shabab.rubidium.ui.design.ambient

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
internal fun AmbientCanvasFallback(
    spec: AmbientSpec,
    budgetProvider: () -> LivingBudget,
    growInProvider: () -> Float,
    embersEnabled: Boolean = true,
    onDrawSample: (drawNs: Long, timeSec: Float, travelProgress: Float, budget: LivingBudget) -> Unit,
    modifier: Modifier = Modifier
) {
    when (spec) {
        AmbientSpec.None -> Unit
        is AmbientSpec.Hive -> HiveCanvasFallback(
            spec = spec,
            budgetProvider = budgetProvider,
            growInProvider = growInProvider,
            onDrawSample = onDrawSample,
            modifier = modifier
        )
        is AmbientSpec.AtomicRubidium -> AtomicRubidiumCanvasFallback(
            spec = spec,
            budgetProvider = budgetProvider,
            onDrawSample = onDrawSample,
            modifier = modifier
        )
        is AmbientSpec.RubidiumFlame -> RubidiumFlameCanvasFallback(
            spec = spec,
            budgetProvider = budgetProvider,
            embersEnabled = embersEnabled,
            onDrawSample = onDrawSample,
            modifier = modifier
        )
    }
}

private data class CachedHiveCell(
    val cx: Float,
    val cy: Float,
    val distFromOrigin: Float,
    val uvX: Float,
    val uvY: Float
)

@Composable
private fun HiveCanvasFallback(
    spec: AmbientSpec.Hive,
    budgetProvider: () -> LivingBudget,
    growInProvider: () -> Float,
    onDrawSample: (drawNs: Long, timeSec: Float, travelProgress: Float, budget: LivingBudget) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val sqrt3 = sqrt(3f)
                val widthPx = size.width.roundToInt().coerceAtLeast(1)
                val heightPx = size.height.roundToInt().coerceAtLeast(1)
                val cellRadius = 28.dp.toPx()
                val gapPx = 3.dp.toPx()
                val combStrokePx = 1.dp.toPx()
                val pitchR = cellRadius + gapPx / sqrt3
                val colStep = 1.5f * pitchR
                val rowStep = sqrt3 * pitchR

                val cols = (ceil(size.width / colStep).toInt() + 2).coerceAtLeast(2)
                val rows = (ceil(size.height / rowStep).toInt() + 2).coerceAtLeast(4)

                val unitX = FloatArray(6) { k -> cos(k * PI.toFloat() / 3f) * cellRadius }
                val unitY = FloatArray(6) { k -> sin(k * PI.toFloat() / 3f) * cellRadius }
                val unitHexPath = Path().apply {
                    moveTo(unitX[0], unitY[0])
                    for (k in 1 until 6) lineTo(unitX[k], unitY[k])
                    close()
                }
                val reusableHexPath = Path()

                val originX = size.width * 0.5f
                val originY = minOf(size.height * 0.18f, 148.dp.toPx())
                val maxScreenDist = hypot(
                    maxOf(originX, size.width - originX),
                    maxOf(originY, size.height - originY)
                )
                val originGlowRadius = minOf(
                    LivingBudget.HIVE_ORIGIN_GLOW_MAX_RADIUS_DP.dp.toPx(),
                    size.width * 0.95f
                )
                val sigmaPx = LivingBudget.HIVE_PULSE_SIGMA_DP.dp.toPx()
                val speedPxPerSec = LivingBudget.HIVE_PULSE_SPEED_DP_PER_SEC.dp.toPx()
                val ringStroke = Stroke(width = combStrokePx)

                val breathHeadroom = 1.25f
                // Cached hairline comb lattice bitmap baked with vertical legibility mask and breath headroom
                val combBitmap = ImageBitmap(
                    width = widthPx,
                    height = heightPx,
                    config = ImageBitmapConfig.Argb8888
                )
                val combCanvas = Canvas(combBitmap)
                val combPaint = Paint().apply {
                    style = PaintingStyle.Stroke
                    strokeWidth = combStrokePx
                    isAntiAlias = true
                }
                val cachedCells = ArrayList<CachedHiveCell>((cols + 2) * rows)

                for (col in -1..cols) {
                    val cx = col * colStep
                    val staggerY = if ((col and 1) != 0) rowStep * 0.5f else 0f
                    for (row in 0 until rows) {
                        val cy = row * rowStep + staggerY
                        val uvX = (cx / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val uvY = (cy / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val dist = hypot(cx - originX, cy - originY)
                        cachedCells.add(CachedHiveCell(cx, cy, dist, uvX, uvY))

                        val vMask = LivingBudget.hiveLegibilityVerticalMask(uvY)
                        val restAlpha = (spec.baseLineAlpha * breathHeadroom * vMask).coerceIn(0f, 1f)
                        combPaint.color = spec.combLineColor.copy(alpha = restAlpha)

                        reusableHexPath.reset()
                        reusableHexPath.moveTo(cx + unitX[0], cy + unitY[0])
                        for (k in 1 until 6) reusableHexPath.lineTo(cx + unitX[k], cy + unitY[k])
                        reusableHexPath.close()
                        combCanvas.drawPath(reusableHexPath, combPaint)
                    }
                }

                val originCenter = Offset(originX, originY)
                val cachedGlowBrush = Brush.radialGradient(
                    0f to spec.glowColor.copy(alpha = 1f),
                    0.5f to spec.glowColor.copy(alpha = 0.25f),
                    1f to Color.Transparent,
                    center = originCenter,
                    radius = originGlowRadius
                )
                val growClipPath = Path()
                val ringBandCutoff = sigmaPx * 2.4f + cellRadius

                onDrawBehind {
                    val t0 = System.nanoTime()
                    drawRect(color = spec.baseColor)

                    val t = LivingClock.timeSeconds
                    val budget = budgetProvider()
                    val growIn = growInProvider().coerceIn(0f, 1f)
                    val revealRadius = maxScreenDist * growIn
                    val revealLimit = if (growIn < 0.999f) revealRadius + cellRadius else Float.MAX_VALUE

                    // Feature 1: 6s Breath [-1, 1] -> line-alpha multiplier (1 + 0.10 * Breath)
                    val breathSample = Breath(LivingBudget.HIVE_BREATH_CYCLE_SEC)
                    val breathLineMod = budget.amplitude(LivingBudget.HIVE_BREATH_LINE_MOD)
                    val breathMult = (1f + breathLineMod * breathSample).coerceAtLeast(0f)

                    // Origin ambient glow (radius <= 320dp, alpha 0.08 dark / 0.10 light, breathing with Breath)
                    val glowAlpha = (spec.originGlowAlpha * breathMult * growIn).coerceIn(0f, 0.35f)
                    if (glowAlpha > 0.002f) {
                        drawCircle(
                            brush = cachedGlowBrush,
                            radius = originGlowRadius,
                            center = originCenter,
                            alpha = glowAlpha
                        )
                    }

                    // Base hairline comb bitmap scaled cleanly in [0, 1] via headroom factor
                    val bitmapAlpha = ((breathMult / breathHeadroom) * growIn).coerceIn(0f, 1f)
                    if (growIn < 0.999f) {
                        growClipPath.reset()
                        growClipPath.addOval(
                            Rect(
                                left = originX - revealRadius,
                                top = originY - revealRadius,
                                right = originX + revealRadius,
                                bottom = originY + revealRadius
                            )
                        )
                        clipPath(growClipPath) {
                            drawImage(
                                image = combBitmap,
                                dstOffset = IntOffset.Zero,
                                alpha = bitmapAlpha
                            )
                        }
                    } else {
                        drawImage(
                            image = combBitmap,
                            dstOffset = IntOffset.Zero,
                            alpha = bitmapAlpha
                        )
                    }

                    // Feature 2: One soft ring every 8s, 200dp/s, sigma 64dp, peak extra +0.12
                    val cycleT = ((t % LivingBudget.HIVE_PULSE_INTERVAL_SEC) + LivingBudget.HIVE_PULSE_INTERVAL_SEC) %
                        LivingBudget.HIVE_PULSE_INTERVAL_SEC
                    val ringRadiusPx = cycleT * speedPxPerSec
                    val pulseExtra = budget.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA)
                    val pulseVisible = pulseExtra > 0.002f && ringRadiusPx <= maxScreenDist + sigmaPx * 2.5f

                    if (pulseVisible) {
                        val startFade = (ringRadiusPx / (sigmaPx * 0.75f)).coerceIn(0f, 1f)
                        val endFade = 1f - ((ringRadiusPx - maxScreenDist) / (sigmaPx * 2.5f)).coerceIn(0f, 1f)
                        val ringGain = startFade * endFade * growIn
                        if (ringGain > 0.002f) {
                            for (i in 0 until cachedCells.size) {
                                val cell = cachedCells[i]
                                if (cell.distFromOrigin > revealLimit) continue
                                val delta = cell.distFromOrigin - ringRadiusPx
                                if (kotlin.math.abs(delta) > ringBandCutoff) continue

                                val env = exp(-(delta * delta) / (2f * sigmaPx * sigmaPx)) * ringGain
                                val totalTarget = LivingBudget.hiveLineAlpha(
                                    baseLineAlpha = spec.baseLineAlpha,
                                    breathSample = breathSample,
                                    ringEnvelope = env,
                                    uvX = cell.uvX,
                                    uvY = cell.uvY,
                                    budget = budget
                                )
                                val restShown = (spec.baseLineAlpha *
                                    LivingBudget.hiveLegibilityVerticalMask(cell.uvY) *
                                    breathMult).coerceAtLeast(0f)
                                val extraAlpha = (totalTarget - restShown).coerceIn(0f, 0.35f)
                                if (extraAlpha > 0.003f) {
                                    translate(left = cell.cx, top = cell.cy) {
                                        drawPath(
                                            path = unitHexPath,
                                            color = spec.combLineColor.copy(alpha = extraAlpha),
                                            style = ringStroke
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val travelProgress = if (pulseVisible) {
                        (ringRadiusPx / maxScreenDist.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    } else {
                        -1f
                    }
                    onDrawSample(System.nanoTime() - t0, t, travelProgress, budget)
                }
            }
    )
}

@Composable
private fun AtomicRubidiumCanvasFallback(
    spec: AmbientSpec.AtomicRubidium,
    budgetProvider: () -> LivingBudget,
    onDrawSample: (drawNs: Long, timeSec: Float, travelProgress: Float, budget: LivingBudget) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                // Flat satin: very soft vertical tone shift, NO stripes and NO grain
                val satinBrush = Brush.verticalGradient(
                    0f to spec.baseColor,
                    0.5f to spec.surfaceTonalColor.copy(alpha = 0.35f),
                    1f to spec.baseColor
                )
                val bandHalfWidth = size.width * (LivingBudget.ATOMIC_PASSING_LIGHT_WIDTH_FRAC * 0.5f)

                onDrawBehind {
                    val t0 = System.nanoTime()
                    drawRect(color = spec.baseColor)
                    drawRect(brush = satinBrush)

                    val t = LivingClock.timeSeconds
                    val budget = budgetProvider()
                    val breath = Breath.toUnitRange(Breath(LivingBudget.ATOMIC_CONTRAST_BREATH_SEC))
                    val driftAlpha = (budget.amplitude(LivingBudget.ATOMIC_SATIN_LUMA_AMP) * breath).coerceIn(0f, 0.06f)
                    if (driftAlpha > 0.001f) {
                        drawRect(color = spec.sheenColor.copy(alpha = driftAlpha))
                    }

                    // Moving feature 2: One passing light band every 12s, 28% diagonal band, +4% luma over 1.8s
                    val travelP = LivingBudget.atomicPassingLightProgress(t)
                    val travelAlpha = (budget.amplitude(LivingBudget.ATOMIC_PASSING_LIGHT_LUMA_PEAK)).coerceIn(0f, 0.09f)
                    if (travelP >= 0f && travelAlpha > 0.002f) {
                        val sweepX = (-0.18f + 1.36f * travelP) * size.width
                        drawRect(
                            brush = Brush.linearGradient(
                                0f to Color.Transparent,
                                0.5f to spec.sheenColor.copy(alpha = travelAlpha),
                                1f to Color.Transparent,
                                start = Offset(sweepX - bandHalfWidth, 0f),
                                end = Offset(sweepX + bandHalfWidth, size.height)
                            )
                        )
                    }

                    onDrawSample(System.nanoTime() - t0, t, travelP, budget)
                }
            }
    )
}

@Composable
private fun RubidiumFlameCanvasFallback(
    spec: AmbientSpec.RubidiumFlame,
    budgetProvider: () -> LivingBudget,
    embersEnabled: Boolean,
    onDrawSample: (drawNs: Long, timeSec: Float, travelProgress: Float, budget: LivingBudget) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val maxRegionPx = LivingBudget.FLAME_REGION_MAX_DP.dp.toPx()
                val regionHeightPx = LivingBudget.flameRegionHeightPx(size.height, maxRegionPx)
                val regionTopY = (size.height - regionHeightPx).coerceAtLeast(0f)

                val heatBedBrush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to spec.heatBedColor.copy(alpha = 1f),
                    startY = regionTopY,
                    endY = size.height
                )

                val rubyColor = spec.flameDeep
                val flameColor = spec.flameMid
                val violetColor = spec.flameViolet
                val emberColor = spec.emberColor

                onDrawBehind {
                    val t0 = System.nanoTime()
                    drawRect(color = spec.baseColor)

                    val budget = budgetProvider()
                    val isStatic = LivingClock.isStaticFrame || budget.cappedMultiplier <= 0.001f
                    val t = if (isStatic) 0f else LivingClock.timeSeconds
                    val breathSample = if (isStatic) 0f else Breath(LivingBudget.FLAME_BREATH_CYCLE_SEC)
                    val heightBreath = 1f + LivingBudget.FLAME_HEIGHT_BREATH_MOD * breathSample
                    val alphaBreath = 1f + LivingBudget.FLAME_ALPHA_BREATH_MOD * breathSample
                    val strengthMult = if (isStatic) 1.0f else budget.cappedMultiplier
                    val effectiveAlphaCap = spec.alphaCap * strengthMult
                    val gustP = if (isStatic) -1f else LivingBudget.flameGustProgress(t)

                    clipRect(
                        left = 0f,
                        top = regionTopY,
                        right = size.width,
                        bottom = size.height
                    ) {
                        // Heat bed under the tongues (alpha 0.14 at bottom fading to 0 at region top)
                        val bedMod = 0.85f + 0.15f * sin(t * 0.35f)
                        drawRect(
                            brush = heatBedBrush,
                            topLeft = Offset(0f, regionTopY),
                            size = Size(size.width, regionHeightPx),
                            alpha = (LivingBudget.FLAME_HEAT_BED_ALPHA * bedMod * alphaBreath).coerceIn(0f, 0.25f)
                        )

                        // 3 soft overlapping radial blobs: ruby, flame, red-violet
                        val gustX = if (gustP >= 0f) -0.18f + 1.36f * gustP else -10f
                        for (blobIdx in 0 until 3) {
                            val baseFracX = when (blobIdx) {
                                0 -> 0.22f
                                1 -> 0.52f
                                else -> 0.80f
                            }
                            val driftX = if (isStatic) 0f else sin(t * (0.24f + blobIdx * 0.07f) + blobIdx * 2.1f) * 0.07f
                            val cx = (baseFracX + driftX).coerceIn(0.08f, 0.92f) * size.width
                            val gustDelta = ((baseFracX + driftX) - gustX) / 0.16f
                            val gustScale = if (gustP >= 0f) 1f + LivingBudget.FLAME_GUST_HEIGHT_BOOST * exp(-gustDelta * gustDelta) else 1f
                            val baseR = regionHeightPx * (0.76f + blobIdx * 0.06f) * heightBreath * gustScale
                            val r = baseR.coerceAtMost(regionHeightPx * 0.92f).coerceAtLeast(16f)
                            val cy = size.height - regionHeightPx * (0.04f + 0.03f * blobIdx)
                            val blobColor = when (blobIdx) {
                                0 -> rubyColor
                                1 -> flameColor
                                else -> violetColor
                            }
                            val blobAlpha = (effectiveAlphaCap * alphaBreath * (if (blobIdx == 1) 0.58f else 0.50f))
                                .coerceIn(0f, 0.44f)
                            if (blobAlpha > 0.004f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0f to blobColor.copy(alpha = blobAlpha),
                                        0.38f to blobColor.copy(alpha = blobAlpha * 0.44f),
                                        0.72f to blobColor.copy(alpha = blobAlpha * 0.14f),
                                        1f to Color.Transparent,
                                        center = Offset(cx, cy),
                                        radius = r
                                    ),
                                    radius = r,
                                    center = Offset(cx, cy)
                                )
                            }
                        }
                    }

                    // At most 6 ember circles on API 31-32 fallback; none in Reduced or Off
                    drawFlameEmbers(
                        emberColor = emberColor,
                        timeSec = t,
                        maxCount = LivingBudget.FLAME_EMBER_FALLBACK_MAX_COUNT,
                        regionHeightPx = regionHeightPx,
                        strengthScale = strengthMult,
                        enabled = embersEnabled && !isStatic
                    )

                    onDrawSample(System.nanoTime() - t0, t, gustP, budget)
                }
            }
    )
}

internal fun DrawScope.drawFlameEmbers(
    emberColor: Color,
    timeSec: Float,
    maxCount: Int,
    regionHeightPx: Float,
    strengthScale: Float,
    enabled: Boolean
) {
    if (!enabled || maxCount <= 0 || strengthScale <= 0.001f) return
    val slotPeriod = maxCount * LivingBudget.FLAME_EMBER_SPAWN_INTERVAL_SEC
    val dpPx = 1.dp.toPx()
    val radiusPx = 1.dp.toPx() // 2dp diameter
    val maxHeightFrac = LivingBudget.FLAME_EMBER_MAX_HEIGHT_FRAC
    val maxAlpha = (0.42f * strengthScale).coerceIn(0f, LivingBudget.FLAME_EMBER_MAX_ALPHA)
    val safeHeight = size.height.coerceAtLeast(1f)

    for (slot in 0 until maxCount) {
        val elapsedSinceFirst = timeSec - slot * LivingBudget.FLAME_EMBER_SPAWN_INTERVAL_SEC
        if (elapsedSinceFirst < 0f) continue
        val gen = (elapsedSinceFirst / slotPeriod).toInt()
        val ageSec = elapsedSinceFirst - gen * slotPeriod
        val lifeSec = 4.0f + LivingBudget.flameEmberHash01(slot, gen, 1) * 2.0f
        if (ageSec >= lifeSec) continue

        val spawnXFrac = 0.06f + LivingBudget.flameEmberHash01(slot, gen, 2) * 0.88f
        val spawnYOffsetFrac = 0.04f + LivingBudget.flameEmberHash01(slot, gen, 3) * 0.36f
        val riseDpPerSec = 28.0f + LivingBudget.flameEmberHash01(slot, gen, 4) * 20.0f
        val swayAmpDp = 4.0f + LivingBudget.flameEmberHash01(slot, gen, 5) * 6.0f
        val swayFreq = 1.4f + LivingBudget.flameEmberHash01(slot, gen, 6) * 1.2f
        val swayPhase = LivingBudget.flameEmberHash01(slot, gen, 7) * (2f * PI.toFloat())

        val y = safeHeight - spawnYOffsetFrac * regionHeightPx - riseDpPerSec * dpPx * ageSec
        val heightFromBottomFrac = (safeHeight - y) / safeHeight
        if (heightFromBottomFrac < 0f || heightFromBottomFrac >= maxHeightFrac) continue

        val fadeIn = (ageSec / 0.45f).coerceIn(0f, 1f)
        val lifeFade = (1f - ageSec / lifeSec).coerceIn(0f, 1f)
        val ht = ((heightFromBottomFrac - 0.28f) / (maxHeightFrac - 0.28f)).coerceIn(0f, 1f)
        val heightFade = 1f - ht * ht * (3f - 2f * ht)
        val alpha = (fadeIn * lifeFade * heightFade * maxAlpha).coerceIn(0f, LivingBudget.FLAME_EMBER_MAX_ALPHA)
        if (alpha <= 0.01f) continue

        val x = (spawnXFrac * size.width + sin(ageSec * swayFreq + swayPhase) * swayAmpDp * dpPx)
            .coerceIn(radiusPx, (size.width - radiusPx).coerceAtLeast(radiusPx))

        drawCircle(
            color = emberColor.copy(alpha = alpha),
            radius = radiusPx,
            center = Offset(x, y)
        )
    }
}

fun DrawScope.drawMiniAmbientPreview(
    spec: AmbientSpec,
    width: Float,
    height: Float
) {
    when (spec) {
        AmbientSpec.None -> Unit
        is AmbientSpec.Hive -> {
            drawRect(color = spec.baseColor, size = Size(width, height))
            val cellRadiusPx = 12.dp.toPx()
            val gapPx = 2.dp.toPx()
            val sqrt3 = sqrt(3f)
            val pitchR = cellRadiusPx + gapPx / sqrt3
            val colStep = 1.5f * pitchR
            val rowStep = sqrt3 * pitchR
            val cols = ceil(width / colStep).toInt() + 1
            val rows = ceil(height / rowStep).toInt() + 1
            val unitX = FloatArray(6) { k -> cos(k * PI.toFloat() / 3f) * cellRadiusPx }
            val unitY = FloatArray(6) { k -> sin(k * PI.toFloat() / 3f) * cellRadiusPx }
            val hexPath = Path()
            val stroke = Stroke(width = 1.dp.toPx())
            val lineColor = spec.combLineColor.copy(alpha = 0.24f)
            for (col in 0..cols) {
                val cx = col * colStep
                val stagger = if ((col and 1) != 0) rowStep * 0.5f else 0f
                for (row in 0..rows) {
                    val cy = row * rowStep + stagger
                    hexPath.reset()
                    hexPath.moveTo(cx + unitX[0], cy + unitY[0])
                    for (k in 1 until 6) hexPath.lineTo(cx + unitX[k], cy + unitY[k])
                    hexPath.close()
                    drawPath(path = hexPath, color = lineColor, style = stroke)
                }
            }
            val topRadius = maxOf(width * 0.72f, 80f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.glowColor.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(width * 0.5f, height * 0.16f),
                    radius = topRadius
                ),
                radius = topRadius,
                center = Offset(width * 0.5f, height * 0.16f)
            )
        }
        is AmbientSpec.AtomicRubidium -> {
            // Flat satin background with soft vertical tone shift + subtle diagonal highlight (no stripes/grain)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(spec.baseColor, spec.surfaceTonalColor, spec.baseColor)
                ),
                size = Size(width, height)
            )
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, spec.sheenColor.copy(alpha = 0.08f), Color.Transparent),
                    start = Offset(0f, 0f),
                    end = Offset(width, height)
                ),
                size = Size(width, height)
            )
        }
        is AmbientSpec.RubidiumFlame -> {
            drawRect(color = spec.baseColor, size = Size(width, height))
            val regionTop = height * (1f - LivingBudget.FLAME_REGION_HEIGHT_FRAC)
            clipRect(left = 0f, top = regionTop, right = width, bottom = height) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to spec.heatBedColor.copy(alpha = 0.24f),
                        startY = regionTop,
                        endY = height
                    ),
                    topLeft = Offset(0f, regionTop),
                    size = Size(width, height - regionTop)
                )
                val r = (height - regionTop) * 0.95f
                val blobs = arrayOf(
                    Triple(width * 0.24f, spec.flameDeep, 0.42f),
                    Triple(width * 0.52f, spec.flameMid, 0.48f),
                    Triple(width * 0.78f, spec.flameViolet, 0.40f)
                )
                blobs.forEach { (cx, col, a) ->
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to col.copy(alpha = a),
                            1f to Color.Transparent,
                            center = Offset(cx, height * 0.96f),
                            radius = r
                        ),
                        radius = r,
                        center = Offset(cx, height * 0.96f)
                    )
                }
            }
            val emberSpots = arrayOf(
                Offset(width * 0.20f, height * 0.76f),
                Offset(width * 0.56f, height * 0.72f),
                Offset(width * 0.80f, height * 0.79f)
            )
            emberSpots.forEach { pos ->
                drawCircle(
                    color = spec.emberColor.copy(alpha = 0.52f),
                    radius = 1.dp.toPx(),
                    center = pos
                )
            }
        }
    }
}
