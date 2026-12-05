package com.shabab.rubidium.ui.now

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.LocalContainerColor
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.ExpressivePolygonShape
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.flow.Flow

data class GlanceQuickAction(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val icon: ImageVector = Icons.AutoMirrored.Rounded.ArrowForward,
    val onClick: () -> Unit
)

@Composable
fun rememberGlanceVisible(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isVisible by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isVisible = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    return isVisible
}

@Composable
fun <T> Flow<T>.collectAsGlanceState(initialValue: T): T {
    val state by collectAsStateWithLifecycle(
        initialValue = initialValue,
        minActiveState = Lifecycle.State.STARTED
    )
    return state
}

@Composable
fun GlanceTileBase(
    title: String,
    numeralText: String,
    statusLine: String,
    icon: ImageVector,
    shape: RubidiumShape,
    hue: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    numeralUnit: String? = null,
    isAttention: Boolean = false,
    minHeight: Dp? = null,
    quickActions: List<GlanceQuickAction> = emptyList(),
    miniVisual: @Composable (contentFg: Color, accentHue: Color, isAttention: Boolean) -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()

    val cappedActions = remember(quickActions) { quickActions.take(3) }
    var showActionsSheet by rememberSaveable { mutableStateOf(false) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = motion.expressiveSpring(),
        label = "glance_tile_press_morph"
    )
    val morphedCorner by animateDpAsState(
        targetValue = if (isPressed) radii.inner else radii.panel,
        animationSpec = motion.expressiveSpring(),
        label = "glance_tile_corner"
    )

    val targetFill = if (isAttention) hue else colors.surface
    val animatedFill by animateColorAsState(
        targetValue = targetFill,
        animationSpec = motion.expressiveSpring(),
        label = "glance_tile_fill"
    )
    val contentFg = if (isAttention) colors.onHue(hue) else colors.ink
    val statusFg = if (isAttention) colors.mutedOn(hue, contentFg) else colors.muted
    val tileShapeHue = if (isAttention) colors.ink else hue
    val containerShape = RoundedCornerShape(morphedCorner)

    val shapeTileVisual = remember(shape, pressProgress, effects.hexShapes) {
        ExpressivePolygonShape(
            shape = shape,
            pressProgress = pressProgress,
            hexOverride = effects.hexShapes
        )
    }

    val heightMod = if (minHeight != null) Modifier.heightIn(min = minHeight) else Modifier

    CompositionLocalProvider(
        LocalContentColor provides contentFg,
        LocalContainerColor provides targetFill
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(heightMod)
                .clip(containerShape)
                .background(animatedFill, containerShape)
                .controlOutline(containerShape)
                .inkPressable(
                    testTag = testTag,
                    interactionSource = interactionSource,
                    onLongClick = if (cappedActions.isNotEmpty()) {
                        { showActionsSheet = true }
                    } else null,
                    onClick = onClick
                )
                .padding(spacing.cardPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top strip: ShapeTile (with press morph) + label + optional attention indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val tileScale = 1f - pressProgress * 0.06f
                                scaleX = tileScale
                                scaleY = tileScale
                            }
                            .clip(shapeTileVisual)
                    ) {
                        ShapeTile(
                            icon = icon,
                            shape = shape,
                            hue = tileShapeHue,
                            size = sizes.shapeTileSmall,
                            contentDescription = title
                        )
                    }
                    Text(
                        text = title,
                        style = typography.label,
                        color = statusFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isAttention) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("${testTag}_attention_badge")
                    ) {
                        SignalDot(color = contentFg)
                        Text(
                            text = "Attention",
                            style = typography.label,
                            color = contentFg,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(spacing.sm))

            // Headline Numeral + status line
            Column(modifier = Modifier.fillMaxWidth()) {
                Numeral(
                    text = numeralText,
                    unit = numeralUnit,
                    size = NumeralSize.TITLE_32,
                    color = contentFg,
                    modifier = Modifier.testTag("${testTag}_numeral")
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = statusLine,
                    style = typography.label,
                    color = statusFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("${testTag}_status")
                )
            }

            Spacer(Modifier.height(spacing.sm))

            // Flat mini-visual slot
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTag}_visual")
            ) {
                miniVisual(contentFg, hue, isAttention)
            }
        }
    }

    if (showActionsSheet && cappedActions.isNotEmpty()) {
        Sheet(
            onDismiss = { showActionsSheet = false },
            title = "$title actions",
            subtitle = statusLine,
            accentColor = hue
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                cappedActions.forEach { action ->
                    ListRow(
                        title = action.label,
                        subtitle = action.subtitle,
                        icon = action.icon,
                        shape = shape,
                        hue = hue,
                        testTag = "${testTag}_quick_${action.id}",
                        onClick = {
                            triggerHaptic(false)
                            showActionsSheet = false
                            action.onClick()
                        }
                    )
                }
            }
        }
    }
}
