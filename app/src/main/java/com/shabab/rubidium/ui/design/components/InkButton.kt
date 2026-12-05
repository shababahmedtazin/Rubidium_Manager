package com.shabab.rubidium.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.MetalRole
import com.shabab.rubidium.ui.design.ambient.atomicMetalSurface
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.pressFeedback
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

enum class InkButtonVariant {
    INK,
    SIGNAL,
    QUIET,
    TEXT,
    ICON
}

@Composable
fun InkButton(
    text: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: InkButtonVariant = InkButtonVariant.INK,
    icon: ImageVector? = null,
    hue: Color? = null,
    enabled: Boolean = true,
    contentDescription: String? = null,
    compact: Boolean = false
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val containerBg = LocalContainerColor.current.takeIf { it != Color.Unspecified }
        ?: LocalPlateColor.current.takeIf { it != Color.Unspecified }
        ?: colors.paper
    val minTextContrast = if (colors.isHighContrast) 7.0f else 4.5f

    val shape = RoundedCornerShape(radii.pill)

    val isMetalButton = RubidiumTheme.effects.hasMetalGradient &&
        variant == InkButtonVariant.INK &&
        hue == null &&
        enabled

    val bgColor = when (variant) {
        InkButtonVariant.INK -> hue ?: colors.ink
        InkButtonVariant.SIGNAL -> hue ?: colors.signal
        InkButtonVariant.QUIET -> colors.surface
        InkButtonVariant.TEXT -> Color.Transparent
        InkButtonVariant.ICON -> hue ?: colors.surface
    }.let { if (enabled || variant == InkButtonVariant.TEXT) it else it.copy(alpha = 0.45f) }

    val fgColor = when {
        !enabled -> colors.muted
        isMetalButton -> colors.ink
        variant == InkButtonVariant.INK -> if (hue != null) colors.onHue(hue) else colors.onInk
        variant == InkButtonVariant.SIGNAL -> if (hue != null) colors.onHue(hue) else colors.onSignal
        variant == InkButtonVariant.ICON -> if (hue != null) colors.onHue(hue) else colors.ink
        variant == InkButtonVariant.QUIET -> {
            if (hue != null && wcagContrastRatio(hue, colors.surface) >= minTextContrast) {
                hue
            } else {
                colors.ink
            }
        }
        variant == InkButtonVariant.TEXT -> {
            val fallbackFg = if (containerBg == colors.paper || containerBg == colors.surface) {
                colors.ink
            } else {
                colors.onColor(containerBg)
            }
            if (hue != null && wcagContrastRatio(hue, containerBg) >= minTextContrast) {
                hue
            } else {
                fallbackFg
            }
        }
        else -> colors.ink
    }

    val outlineMod = if (variant == InkButtonVariant.TEXT) {
        Modifier
    } else {
        val outlineColor = if (wcagContrastRatio(colors.ink, bgColor) >= 2.2f) colors.ink else fgColor
        Modifier.controlOutline(shape = shape, colorOverride = outlineColor)
    }

    val buttonFillMod = if (isMetalButton) {
        Modifier.atomicMetalSurface(role = MetalRole.BUTTON, shape = shape, textSafe = true)
    } else {
        Modifier.background(bgColor, shape)
    }

    val interactionSource = remember { MutableInteractionSource() }

    if (variant == InkButtonVariant.ICON) {
        Box(
            modifier = modifier
                .pressFeedback(enabled = enabled, interactionSource = interactionSource)
                .testTag(testTag)
                .minimumInteractiveComponentSize()
                .size(sizes.buttonHeight)
                .clip(shape)
                .background(bgColor, shape)
                .then(outlineMod)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription ?: text,
                    modifier = Modifier.size(sizes.iconSize),
                    tint = fgColor
                )
            }
        }
    } else {
        Row(
            modifier = modifier
                .pressFeedback(enabled = enabled, interactionSource = interactionSource)
                .testTag(testTag)
                .minimumInteractiveComponentSize()
                .heightIn(min = sizes.buttonHeight)
                .clip(shape)
                .then(buttonFillMod)
                .then(outlineMod)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(
                    horizontal = when {
                        compact -> spacing.sm
                        variant == InkButtonVariant.TEXT -> spacing.gap
                        else -> spacing.cardPadding
                    },
                    vertical = if (compact) spacing.sm else spacing.md
                ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(sizes.iconSm),
                    tint = fgColor
                )
                Spacer(Modifier.width(if (compact) spacing.xs else spacing.sm))
            }
            Text(
                text = text,
                style = typography.panelTitle,
                color = fgColor,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
fun SoftButton(
    text: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: InkButtonVariant = InkButtonVariant.INK,
    icon: ImageVector? = null,
    hue: Color? = null,
    enabled: Boolean = true,
    contentDescription: String? = null,
    compact: Boolean = false
) = InkButton(
    text = text,
    testTag = testTag,
    onClick = onClick,
    modifier = modifier,
    variant = variant,
    icon = icon,
    hue = hue,
    enabled = enabled,
    contentDescription = contentDescription,
    compact = compact
)
