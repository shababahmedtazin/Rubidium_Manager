package com.shabab.rubidium.ui.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.ThemePressStyle
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.MetalRole
import com.shabab.rubidium.ui.design.ambient.atomicMetalSurface
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.ExpressivePolygonShape
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.shapes.staticExpressiveShape
import com.shabab.rubidium.ui.design.tokens.pickBestContrastColor
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    hue: Color? = null,
    metalFinish: Boolean = false,
    radius: Dp = RubidiumTheme.radii.panel,
    contentPadding: Dp = RubidiumTheme.spacing.cardPadding,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    testTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val motion = RubidiumTheme.motion
    val isMetalPanel = metalFinish && RubidiumTheme.effects.hasMetalGradient
    val targetFill = when {
        isMetalPanel -> colors.plate
        hue != null -> hue
        else -> colors.surface
    }
    val fill by animateColorAsState(
        targetValue = targetFill,
        animationSpec = motion.expressiveSpring(),
        label = "panel_fill"
    )
    val contentColor = when {
        isMetalPanel -> colors.ink
        hue != null -> colors.onHue(targetFill)
        else -> colors.ink
    }
    val shape = RoundedCornerShape(radius)

    val clickMod = if (onClick != null) {
        Modifier.inkPressable(
            testTag = testTag ?: "ink_panel",
            onLongClick = onLongClick,
            onClick = onClick
        )
    } else if (testTag != null) {
        Modifier.testTag(testTag)
    } else {
        Modifier
    }

    val fillMod = if (isMetalPanel) {
        Modifier.atomicMetalSurface(role = MetalRole.HERO_PANEL, shape = shape, textSafe = true)
    } else {
        Modifier.background(fill, shape)
    }

    CompositionLocalProvider(
        LocalContentColor provides contentColor,
        LocalContainerColor provides targetFill
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(shape)
                .then(fillMod)
                .controlOutline(shape)
                .then(clickMod)
                .padding(contentPadding),
            content = content
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShapeTile(
    icon: ImageVector,
    shape: RubidiumShape,
    hue: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = RubidiumTheme.sizes.shapeTileSize,
    onClick: (() -> Unit)? = null,
    testTag: String? = null
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val containerColor = LocalContainerColor.current.takeIf { it != Color.Unspecified }
        ?: LocalPlateColor.current
    val minGraphicContrast = if (colors.isHighContrast) 4.5f else 3.0f
    val effectiveHue = if (
        containerColor != Color.Unspecified &&
        wcagContrastRatio(hue, containerColor) < minGraphicContrast
    ) {
        pickBestContrastColor(containerColor, colors.ink, colors.surface, minGraphicContrast)
    } else {
        hue
    }

    val useHex = effects.hexShapes
    val iconTint = colors.onHue(effectiveHue)

    val topHighlightModFor: (androidx.compose.ui.graphics.Shape) -> Modifier = { shapeObj ->
        if (effects.hasMetalGradient) {
            val edgeColor = Color.White.copy(alpha = if (colors.isDark) 0.22f else 0.55f)
            Modifier.drawWithCache {
                val outline = shapeObj.createOutline(this.size, layoutDirection, this)
                val outlinePath = Path().apply { addOutline(outline) }
                val strokePx = 1.dp.toPx().coerceAtLeast(1f)
                val edgeBrush = Brush.verticalGradient(
                    0f to edgeColor,
                    0.35f to Color.Transparent,
                    1f to Color.Transparent
                )
                onDrawWithContent {
                    drawContent()
                    drawPath(
                        path = outlinePath,
                        brush = edgeBrush,
                        style = Stroke(width = strokePx)
                    )
                }
            }
        } else {
            Modifier
        }
    }

    if (onClick != null) {
        val triggerHaptic = rememberInstrumentHaptic()
        val density = LocalDensity.current
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val pressProgress by animateFloatAsState(
            targetValue = if (isPressed) 1f else 0f,
            animationSpec = motion.expressiveSpring(),
            label = "shape_tile_morph"
        )
        val animatedHue by animateColorAsState(
            targetValue = effectiveHue,
            animationSpec = motion.expressiveSpring(),
            label = "shape_tile_hue"
        )
        val polygonShape = remember(shape, pressProgress, useHex) {
            if (pressProgress <= 0.001f) {
                staticExpressiveShape(shape, useHex)
            } else {
                ExpressivePolygonShape(
                    shape = shape,
                    pressProgress = pressProgress,
                    hexOverride = useHex
                )
            }
        }
        val isHardShift = effects.pressStyle == ThemePressStyle.HARD_SHIFT
        val shiftPx = with(density) { sizes.hardShiftOffset.toPx() }
        val topHighlightMod = topHighlightModFor(polygonShape)

        Box(
            modifier = modifier
                .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                .minimumInteractiveComponentSize()
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .semantics(mergeDescendants = true) {
                    if (!contentDescription.isNullOrBlank()) {
                        this.contentDescription = contentDescription
                    }
                    this.role = Role.Button
                }
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = false),
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = {
                        triggerHaptic(false)
                        onClick()
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        if (isHardShift && isPressed) {
                            translationX = shiftPx
                            translationY = shiftPx
                        }
                    }
                    .clip(polygonShape)
                    .background(animatedHue, polygonShape)
                    .then(topHighlightMod),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(sizes.iconSize)
                )
            }
        }
    } else {
        val polygonShape = staticExpressiveShape(shape, useHex)
        val topHighlightMod = topHighlightModFor(polygonShape)
        Box(
            modifier = modifier
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .size(size)
                .clip(polygonShape)
                .background(effectiveHue, polygonShape)
                .then(topHighlightMod),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(sizes.iconSize)
            )
        }
    }
}

@Composable
fun MonogramShapeTile(
    monogram: String,
    shape: RubidiumShape,
    hue: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = RubidiumTheme.sizes.shapeTileSize,
    testTag: String? = null
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    val effects = RubidiumTheme.effects
    val containerColor = LocalContainerColor.current.takeIf { it != Color.Unspecified }
        ?: LocalPlateColor.current

    val minGraphicContrast = if (colors.isHighContrast) 4.5f else 3.0f
    val effectiveHue = if (
        containerColor != Color.Unspecified &&
        wcagContrastRatio(hue, containerColor) < minGraphicContrast
    ) {
        pickBestContrastColor(containerColor, colors.ink, colors.surface, minGraphicContrast)
    } else {
        hue
    }

    val useHex = effects.hexShapes
    val polygonShape = staticExpressiveShape(shape, useHex)
    val textTint = colors.onHue(effectiveHue)

    Box(
        modifier = modifier
            .size(size)
            .clip(polygonShape)
            .background(effectiveHue, polygonShape)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = monogram,
            style = typography.body,
            fontWeight = FontWeight.ExtraBold,
            color = textTint,
            maxLines = 1
        )
    }
}

/**
 * Circular "37 Rb" atomic element coin badge.
 * Uses brushed metal finish when [effects.hasMetalGradient] is active, and flat hue tile elsewhere.
 */
@Composable
fun RubidiumCoinTile(
    modifier: Modifier = Modifier,
    size: Dp = RubidiumTheme.sizes.shapeTileSize,
    testTag: String = "rubidium_coin_tile"
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    val isMetal = RubidiumTheme.effects.hasMetalGradient
    val bgColor = if (isMetal) colors.plate else colors.hardwareHue
    val fgColor = if (isMetal) colors.ink else colors.onHue(colors.hardwareHue)
    val subColor = colors.mutedOn(bgColor, fgColor)

    val fillMod = if (isMetal) {
        Modifier.atomicMetalSurface(role = MetalRole.COIN, shape = CircleShape, textSafe = true)
    } else {
        Modifier.background(bgColor, CircleShape)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(fillMod)
            .controlOutline(shape = CircleShape, colorOverride = colors.controlOutline)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "37",
                style = typography.label,
                color = subColor,
                maxLines = 1
            )
            Text(
                text = "Rb",
                style = typography.panelTitle,
                color = fgColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun StatTile(
    value: String,
    label: String,
    hue: Color = RubidiumTheme.colors.signal,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    sparkline: List<Float>? = null,
    heroValue: Boolean = false,
    panelFill: Color? = null,
    onClick: (() -> Unit)? = null,
    testTag: String? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(
        modifier = modifier,
        hue = panelFill,
        radius = RubidiumTheme.radii.panel,
        contentPadding = spacing.gap,
        onClick = onClick,
        testTag = testTag
    ) {
        val fg = LocalContentColor.current
        Text(
            text = label,
            style = typography.label,
            color = colors.mutedOn(
                background = panelFill ?: colors.surface,
                foreground = fg,
                preferredAlpha = if (colors.isHighContrast) 0.88f else 0.65f
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = value,
            style = if (heroValue) typography.display else typography.title,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (progress != null) {
            Spacer(Modifier.height(spacing.sm))
            SegBar(
                progress = progress,
                hue = hue,
                height = sizes.miniBarHeight
            )
        }
        if (!sparkline.isNullOrEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            LineChart(
                values = sparkline,
                lineColor = fg,
                dotColor = hue,
                height = sizes.miniChartHeight,
                compact = true
            )
        }
    }
}

@Composable
fun ToolTile(
    name: String,
    stat: String,
    icon: ImageVector,
    hue: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    shape: RubidiumShape = RubidiumShape.COOKIE_9
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(
        modifier = modifier,
        hue = null,
        contentPadding = spacing.gap,
        onClick = onClick,
        testTag = testTag
    ) {
        ShapeTile(
            icon = icon,
            shape = shape,
            hue = hue,
            contentDescription = name
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = name,
            style = typography.panelTitle,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = stat,
            style = typography.label,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
