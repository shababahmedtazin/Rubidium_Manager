package com.shabab.rubidium.ui.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.modifiers.tactileInset
import com.shabab.rubidium.ui.design.modifiers.tactileRaised
import com.shabab.rubidium.ui.design.shapes.ExpressivePolygonShape
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlin.math.roundToInt

@Composable
fun InkSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    onColor: Color = RubidiumTheme.colors.signal,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes
    val spacing = RubidiumTheme.spacing
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()

    val trackWidth = sizes.switchWidth
    val trackHeight = sizes.switchHeight
    val thumbSize = sizes.switchThumbSize
    val travel = trackWidth - thumbSize - spacing.xs * 2

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val thumbOffset by animateDpAsState(
        targetValue = if (checked) travel else spacing.none,
        animationSpec = motion.expressiveSpring(),
        label = "ink_switch_offset"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) onColor else colors.well,
        animationSpec = motion.expressiveSpring(),
        label = "ink_switch_track"
    )

    Box(
        modifier = modifier
            .testTag(testTag)
            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
                this.contentDescription = contentDescription ?: "Toggle switch"
                if (!enabled) disabled()
            }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = { next ->
                    triggerHaptic(false)
                    onCheckedChange(next)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .alpha(if (enabled) 1f else 0.45f)
                .width(trackWidth)
                .height(trackHeight)
                .tactileInset(radius = radii.pill, wellColor = trackColor)
                .clip(RoundedCornerShape(radii.pill))
                .controlOutline(RoundedCornerShape(radii.pill))
                .padding(horizontal = spacing.xs),
            contentAlignment = Alignment.CenterStart
        ) {
            val useHex = effects.hexShapes
            val thumbClipShape = remember(useHex, isPressed) {
                if (useHex) {
                    ExpressivePolygonShape(
                        shape = RubidiumShape.PILL,
                        pressProgress = if (isPressed) 0.4f else 0f,
                        hexOverride = true
                    )
                } else {
                    CircleShape
                }
            }
            Box(
                modifier = Modifier
                    .graphicsLayer { translationX = thumbOffset.toPx() }
                    .size(thumbSize)
                    .tactileRaised(
                        radius = radii.pill,
                        fill = colors.surface,
                        pressed = isPressed,
                        hexShape = useHex
                    )
                    .clip(thumbClipShape)
                    .controlOutline(thumbClipShape)
            )
        }
    }
}

@Composable
fun InkSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onColor: Color = RubidiumTheme.colors.signal,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()
    val density = LocalDensity.current

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val rawNormalized = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val animatedNormalized by animateFloatAsState(
        targetValue = rawNormalized,
        animationSpec = motion.expressiveSpring(),
        label = "ink_slider_norm"
    )

    fun snapValue(fraction: Float): Float {
        val clamped = fraction.coerceIn(0f, 1f)
        val stepped = if (steps > 0) {
            (clamped * steps).roundToInt().toFloat() / steps.toFloat()
        } else {
            clamped
        }
        return valueRange.start + stepped * span
    }

    var lastDetent by remember(steps) { mutableIntStateOf(-1) }
    val percent = (rawNormalized * 100f).roundToInt()
    val clampedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val stepFraction = if (steps > 0) 1f / steps.toFloat() else 0.05f

    BoxWithConstraints(
        modifier = modifier
            .testTag(testTag)
            .fillMaxWidth()
            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
            .height(sizes.minTouchTarget)
            .minimumInteractiveComponentSize()
            .focusable(enabled = enabled)
            .onKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionDown -> {
                        val next = snapValue(rawNormalized - stepFraction)
                        if (next != value) {
                            triggerHaptic(false)
                            onValueChange(next)
                        }
                        true
                    }
                    Key.DirectionRight, Key.DirectionUp -> {
                        val next = snapValue(rawNormalized + stepFraction)
                        if (next != value) {
                            triggerHaptic(false)
                            onValueChange(next)
                        }
                        true
                    }
                    else -> false
                }
            }
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription ?: "Slider"
                this.stateDescription = "$percent%"
                this.progressBarRangeInfo = ProgressBarRangeInfo(
                    current = clampedValue,
                    range = valueRange,
                    steps = steps
                )
                if (!enabled) disabled()
                setProgress { targetValue ->
                    if (!enabled) return@setProgress false
                    val targetFraction = ((targetValue - valueRange.start) / span).coerceIn(0f, 1f)
                    val snapped = snapValue(targetFraction)
                    if (snapped != value) {
                        triggerHaptic(false)
                        onValueChange(snapped)
                    }
                    true
                }
            }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.CenterStart
    ) {
        val thumbPx = with(density) { sizes.sliderThumbSize.toPx() }
        val maxPx = with(density) { maxWidth.toPx() }
        val usablePx = (maxPx - thumbPx).coerceAtLeast(1f)

        val gestureMod = if (enabled) {
            Modifier
                .pointerInput(valueRange, steps, maxPx) {
                    detectTapGestures { offset ->
                        val frac = ((offset.x - thumbPx / 2f) / usablePx).coerceIn(0f, 1f)
                        triggerHaptic(false)
                        onValueChange(snapValue(frac))
                    }
                }
                .pointerInput(valueRange, steps, maxPx) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val frac = ((change.position.x - thumbPx / 2f) / usablePx).coerceIn(0f, 1f)
                        val snapped = snapValue(frac)
                        if (steps > 0) {
                            val detent = ((snapped - valueRange.start) / span * steps).roundToInt()
                            if (detent != lastDetent) {
                                lastDetent = detent
                                triggerHaptic(false)
                            }
                        }
                        onValueChange(snapped)
                    }
                }
        } else Modifier

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.minTouchTarget)
                .then(gestureMod),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sizes.sliderTrackHeight)
                    .tactileInset(radius = radii.pill, wellColor = colors.well)
                    .clip(RoundedCornerShape(radii.pill))
                    .controlOutline(RoundedCornerShape(radii.pill))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedNormalized.coerceAtLeast(0.02f))
                        .height(sizes.sliderTrackHeight)
                        .background(color = onColor, shape = RoundedCornerShape(radii.pill))
                )
            }

            val thumbOffsetX = animatedNormalized * usablePx
            val useHex = effects.hexShapes
            val sliderThumbShape = remember(useHex) {
                if (useHex) ExpressivePolygonShape(RubidiumShape.PILL, hexOverride = true) else CircleShape
            }
            Box(
                modifier = Modifier
                    .graphicsLayer { translationX = thumbOffsetX }
                    .size(sizes.sliderThumbSize)
                    .tactileRaised(radius = radii.pill, fill = colors.surface, hexShape = useHex)
                    .clip(sliderThumbShape)
                    .controlOutline(sliderThumbShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(sizes.signalDot)
                        .background(color = onColor, shape = sliderThumbShape)
                )
            }
        }
    }
}

@Composable
fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    leadingDotColor: Color? = null,
    selectedColor: Color = RubidiumTheme.colors.ink
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion

    val bg by animateColorAsState(
        targetValue = if (selected) selectedColor else colors.surface,
        animationSpec = motion.expressiveSpring(),
        label = "chip_bg"
    )
    val fg = if (selected) {
        when (selectedColor) {
            colors.ink -> colors.onInk
            colors.signal -> colors.onSignal
            else -> colors.onHue(selectedColor)
        }
    } else {
        colors.ink
    }
    val shape = RoundedCornerShape(radii.chip)

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bg, shape)
            .controlOutline(shape)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                stateDescription = if (selected) "Selected" else "Not selected"
            }
            .inkPressable(
                testTag = testTag,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = spacing.gap, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (leadingDotColor != null) {
            SignalDot(color = if (selected) colors.signal else leadingDotColor)
            Spacer(Modifier.width(spacing.sm))
        }
        Text(
            text = label,
            style = typography.label,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val outerShape = RoundedCornerShape(radii.chip)
    val innerShape = RoundedCornerShape(radii.chip)
    val scrollMod = if (options.size > 3) Modifier.horizontalScroll(rememberScrollState()) else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.48f)
            .clip(outerShape)
            .background(colors.well, outerShape)
            .controlOutline(outerShape)
            .then(scrollMod)
            .selectableGroup()
            .semantics { isTraversalGroup = true }
            .padding(spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, (item, label) ->
            val isSelected = item == selected
            val itemModifier = if (options.size <= 3) Modifier.weight(1f) else Modifier
            val segBg = if (isSelected) colors.ink else Color.Transparent
            val segFg = if (isSelected) colors.onInk else colors.muted

            Box(
                modifier = itemModifier
                    .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                    .heightIn(min = sizes.minTouchTarget)
                    .minimumInteractiveComponentSize()
                    .clip(innerShape)
                    .background(segBg, innerShape)
                    .testTag("${testTagPrefix}_${label.lowercase()}")
                    .semantics(mergeDescendants = true) {
                        role = Role.Tab
                        this.selected = isSelected
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                        traversalIndex = index.toFloat()
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        enabled = enabled,
                        role = Role.Tab,
                        onClickLabel = "Select $label",
                        onClick = {
                            triggerHaptic(false)
                            onSelect(item)
                        }
                    )
                    .padding(horizontal = spacing.gap, vertical = spacing.sm),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = typography.label,
                    color = segFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
