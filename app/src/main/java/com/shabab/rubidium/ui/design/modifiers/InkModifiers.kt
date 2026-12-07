package com.shabab.rubidium.ui.design.modifiers

import android.graphics.Path as NativePath
import android.graphics.RectF
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.ThemePressStyle
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.AmbientSpec
import com.shabab.rubidium.ui.design.shapes.buildHexAndroidPath
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

@Composable
fun rememberInstrumentHaptic(): (Boolean) -> Unit {
    val haptic = LocalHapticFeedback.current
    val enabled = RubidiumTheme.hapticsEnabled
    return remember(haptic, enabled) {
        { isLongPress ->
            if (enabled) {
                haptic.performHapticFeedback(
                    if (isLongPress) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                )
            }
        }
    }
}

/**
 * Tactile seasoning layer per Ink & Signal law:
 * White@60% highlight + ink@18% tinted shadow, 8dp blur, flipping inset when pressed.
 * In HardShift packs (e.g., Voltage), draws crisp zero-blur flat fill without glow or blur.
 */
fun Modifier.tactileRaised(
    radius: Dp,
    fill: Color,
    pressed: Boolean = false,
    hexShape: Boolean = false
): Modifier = composed {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val effects = RubidiumTheme.effects
    val depthScale = RubidiumTheme.depthScale
    val isHardShift = effects.pressStyle == ThemePressStyle.HARD_SHIFT

    val highlightColor = Color.White.copy(alpha = (if (colors.isDark) 0.16f else 0.60f) * depthScale)
    val shadowColor = colors.ink.copy(alpha = (if (colors.isDark) 0.42f else 0.18f) * depthScale)
    val blurDp = sizes.tactileBlur
    val offsetDp = sizes.tactileOffset
    val hardOffsetDp = sizes.hardShiftOffset

    this.drawWithCache {
        val radiusPx = radius.toPx().coerceAtMost(size.minDimension / 2f)
        if (isHardShift) {
            val hardPx = hardOffsetDp.toPx()
            val hardShadow = if (wcagContrastRatio(colors.signal, fill) > 2.0f) colors.signal else colors.ink
            onDrawBehind {
                if (!pressed) {
                    drawRoundRect(
                        color = hardShadow,
                        topLeft = Offset(hardPx, hardPx),
                        size = size,
                        cornerRadius = CornerRadius(radiusPx, radiusPx)
                    )
                }
                drawRoundRect(
                    color = fill,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
        } else {
            val offsetPx = offsetDp.toPx()
            val blurPx = blurDp.toPx().coerceAtLeast(1f)
            val pad = blurPx * 2f + 8f

            val clipPath = if (hexShape) {
                buildHexAndroidPath(size.width, size.height)
            } else {
                NativePath().apply {
                    addRoundRect(RectF(0f, 0f, size.width, size.height), radiusPx, radiusPx, NativePath.Direction.CW)
                }
            }
            val framePath = NativePath().apply {
                fillType = NativePath.FillType.EVEN_ODD
                addRect(-pad, -pad, size.width + pad, size.height + pad, NativePath.Direction.CW)
                addPath(clipPath)
            }

            val hexFillPaint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = fill.toArgb()
            }
            val darkPaint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = fill.toArgb()
                if (depthScale > 0.05f) {
                    setShadowLayer(blurPx, offsetPx, offsetPx, shadowColor.toArgb())
                }
            }
            val lightPaint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = fill.toArgb()
                if (depthScale > 0.05f) {
                    setShadowLayer(blurPx, -offsetPx, -offsetPx, highlightColor.toArgb())
                }
            }

            onDrawBehind {
                if (pressed) {
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        if (hexShape) {
                            native.drawPath(clipPath, hexFillPaint)
                        } else {
                            drawRoundRect(
                                color = fill,
                                cornerRadius = CornerRadius(radiusPx, radiusPx)
                            )
                        }
                        native.save()
                        native.clipPath(clipPath)
                        native.drawPath(framePath, darkPaint)
                        native.drawPath(framePath, lightPaint)
                        native.restore()
                    }
                } else {
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        if (hexShape) {
                            native.drawPath(clipPath, darkPaint)
                            native.drawPath(clipPath, lightPaint)
                        } else {
                            native.drawRoundRect(0f, 0f, size.width, size.height, radiusPx, radiusPx, darkPaint)
                            native.drawRoundRect(0f, 0f, size.width, size.height, radiusPx, radiusPx, lightPaint)
                        }
                    }
                    if (!hexShape) {
                        drawRoundRect(
                            color = fill,
                            cornerRadius = CornerRadius(radiusPx, radiusPx)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tactile inset track ONLY for Switch and Slider tracks.
 */
fun Modifier.tactileInset(
    radius: Dp,
    wellColor: Color
): Modifier = composed {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val effects = RubidiumTheme.effects
    val depthScale = RubidiumTheme.depthScale
    val isHardShift = effects.pressStyle == ThemePressStyle.HARD_SHIFT

    val highlightColor = Color.White.copy(alpha = (if (colors.isDark) 0.12f else 0.60f) * depthScale)
    val shadowColor = colors.ink.copy(alpha = (if (colors.isDark) 0.45f else 0.18f) * depthScale)
    val blurDp = sizes.tactileBlur
    val offsetDp = sizes.tactileOffset

    this.drawWithCache {
        val radiusPx = radius.toPx().coerceAtMost(size.minDimension / 2f)
        if (isHardShift) {
            onDrawBehind {
                drawRoundRect(
                    color = wellColor,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
        } else {
            val offsetPx = offsetDp.toPx()
            val blurPx = blurDp.toPx().coerceAtLeast(1f)
            val pad = blurPx * 2f + 8f

            val clipPath = NativePath().apply {
                addRoundRect(RectF(0f, 0f, size.width, size.height), radiusPx, radiusPx, NativePath.Direction.CW)
            }
            val framePath = NativePath().apply {
                fillType = NativePath.FillType.EVEN_ODD
                addRect(-pad, -pad, size.width + pad, size.height + pad, NativePath.Direction.CW)
                addRoundRect(RectF(0f, 0f, size.width, size.height), radiusPx, radiusPx, NativePath.Direction.CCW)
            }

            val darkPaint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = wellColor.toArgb()
                if (depthScale > 0.05f) {
                    setShadowLayer(blurPx, offsetPx, offsetPx, shadowColor.toArgb())
                }
            }
            val lightPaint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = wellColor.toArgb()
                if (depthScale > 0.05f) {
                    setShadowLayer(blurPx, -offsetPx, -offsetPx, highlightColor.toArgb())
                }
            }

            onDrawBehind {
                drawRoundRect(
                    color = wellColor,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    native.save()
                    native.clipPath(clipPath)
                    native.drawPath(framePath, darkPaint)
                    native.drawPath(framePath, lightPaint)
                    native.restore()
                }
            }
        }
    }
}

/**
 * Soft tinted shadow reserved exclusively for Dock, SearchOrb, ActionCapsule, and Toast.
 * In HardShift packs (Voltage), draws a crisp 4dp hard offset block with zero blur.
 */
fun Modifier.dockShadow(
    radius: Dp,
    fill: Color
): Modifier = composed {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val effects = RubidiumTheme.effects
    val depthScale = RubidiumTheme.depthScale
    val isHardShift = effects.pressStyle == ThemePressStyle.HARD_SHIFT

    val shadowColor = colors.ink.copy(alpha = (if (colors.isDark) 0.36f else 0.18f) * depthScale)
    val blurDp = sizes.dockShadowBlur
    val offsetYDp = sizes.dockShadowOffsetY
    val hardOffsetDp = sizes.hardShiftOffset

    this.drawWithCache {
        val radiusPx = radius.toPx().coerceAtMost(size.minDimension / 2f)
        if (isHardShift) {
            val hardPx = hardOffsetDp.toPx()
            val hardShadow = if (wcagContrastRatio(colors.signal, fill) > 2.2f) colors.signal else colors.ink
            onDrawBehind {
                drawRoundRect(
                    color = hardShadow,
                    topLeft = Offset(hardPx, hardPx),
                    size = size,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
                drawRoundRect(
                    color = fill,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
        } else {
            val blurPx = blurDp.toPx().coerceAtLeast(1f)
            val offsetYPx = offsetYDp.toPx()

            val paint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = fill.toArgb()
                if (depthScale > 0.05f) {
                    setShadowLayer(blurPx, 0f, offsetYPx, shadowColor.toArgb())
                }
            }

            onDrawBehind {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(
                        0f, 0f, size.width, size.height, radiusPx, radiusPx, paint
                    )
                }
                drawRoundRect(
                    color = fill,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.inkPressable(
    testTag: String,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    interactionSource: MutableInteractionSource? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val resolvedSource = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by resolvedSource.collectIsPressedAsState()
    val isFocused by resolvedSource.collectIsFocusedAsState()
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()
    val density = LocalDensity.current

    val isHardShift = effects.pressStyle == ThemePressStyle.HARD_SHIFT
    val shiftPx = with(density) { sizes.hardShiftOffset.toPx() }
    val focusStrokePx = with(density) { sizes.focusRingStroke.toPx() }
    val focusRadiusPx = with(density) { radii.chip.toPx() }

    val scale by animateFloatAsState(
        targetValue = if (!isHardShift && isPressed && enabled) motion.pressScale else 1f,
        animationSpec = if (motion.isReducedMotion) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            motion.expressiveSpring()
        },
        label = "ink_press_scale"
    )

    val focusMod = if (isHardShift && isFocused) {
        Modifier.drawWithContent {
            drawContent()
            drawRoundRect(
                color = colors.signal,
                cornerRadius = CornerRadius(focusRadiusPx, focusRadiusPx),
                style = Stroke(width = focusStrokePx)
            )
        }
    } else {
        Modifier
    }

    // Fluidity (2026-12-07): a graphicsLayer forces a render layer
    // (extra draw pass + offscreen compositing while scrolling) on
    // every pressable even at rest, when scale is exactly 1f and
    // nothing is translated. Apply it only while the press animation
    // is actually running — finger down, or the spring still settling
    // back to 1f after release (so the snap-back still animates).
    val needsPressLayer = (isHardShift && isPressed && enabled) || scale != 1f
    val pressLayerMod = if (needsPressLayer) {
        Modifier.graphicsLayer {
            if (isHardShift && isPressed && enabled) {
                translationX = shiftPx
                translationY = shiftPx
            } else {
                scaleX = scale
                scaleY = scale
            }
        }
    } else {
        Modifier
    }

    this
        .testTag(testTag)
        .minimumInteractiveComponentSize()
        .then(pressLayerMod)
        .then(focusMod)
        .combinedClickable(
            interactionSource = resolvedSource,
            indication = ripple(),
            enabled = enabled,
            role = role,
            onLongClick = if (onLongClick != null) {
                {
                    triggerHaptic(true)
                    onLongClick()
                }
            } else null,
            onClick = {
                triggerHaptic(false)
                onClick()
            }
        )
}

/**
 * Draws a crisp 2dp control outline when the active ThemePack provides controlOutline (Contrast pack).
 */
fun Modifier.controlOutline(
    shape: Shape,
    width: Dp = 2.dp,
    colorOverride: Color? = null
): Modifier = composed {
    val outline = RubidiumTheme.colors.controlOutline ?: return@composed this
    val resolved = colorOverride ?: outline
    if (resolved.alpha <= 0.02f) return@composed this
    this.border(width = width, color = resolved, shape = shape)
}

/**
 * Draws a crisp machined metal bevel hairline when the active ThemePack enables hasBevelHairlines
 * (Atomic Rubidium pack). Zero impact on flat packs.
 */
fun Modifier.bevelHairline(
    shape: Shape
): Modifier = composed {
    val effects = RubidiumTheme.effects
    val ambient = RubidiumTheme.ambient
    if (!effects.hasBevelHairlines) return@composed this
    val spec = ambient as? AmbientSpec.AtomicRubidium ?: return@composed this
    this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val strokePx = 1.dp.toPx().coerceAtLeast(1f)
        val bevelBrush = Brush.verticalGradient(
            0f to spec.bevelHighlight.copy(alpha = 0.55f),
            0.3f to Color.Transparent,
            0.7f to Color.Transparent,
            1f to spec.bevelShadow.copy(alpha = 0.45f)
        )
        onDrawWithContent {
            drawContent()
            drawPath(
                path = path,
                brush = bevelBrush,
                style = Stroke(width = strokePx)
            )
        }
    }
}

