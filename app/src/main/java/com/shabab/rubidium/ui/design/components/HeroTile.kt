package com.shabab.rubidium.ui.design.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.pressFeedback

@Immutable
data class HeroTileAction(
    val label: String,
    val testTag: String,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val enabled: Boolean = true
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroTile(
    title: String,
    status: String,
    hue: Color,
    modifier: Modifier = Modifier,
    overline: String? = null,
    onClick: (() -> Unit)? = null,
    testTag: String = "hero_tile",
    miniVisual: (@Composable () -> Unit)? = null,
    primaryAction: HeroTileAction? = null,
    secondaryAction: HeroTileAction? = null
) {
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val panelShape = RoundedCornerShape(radii.panel)

    val heroDescription = buildString {
        if (!overline.isNullOrBlank()) {
            append(overline)
            append(", ")
        }
        append(title)
        if (status.isNotBlank()) {
            append(", ")
            append(status)
        }
    }

    val interactiveModifier = if (onClick != null) {
        modifier
            .pressFeedback(enabled = true, interactionSource = interactionSource)
            .testTag(testTag)
            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
            .minimumInteractiveComponentSize()
            .semantics {
                isTraversalGroup = true
                contentDescription = heroDescription
            }
            .clip(panelShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = "Open $title",
                onClick = onClick
            )
    } else {
        modifier
            .pressFeedback(enabled = false, interactionSource = interactionSource)
            .testTag(testTag)
            .semantics { isTraversalGroup = true }
    }

    Panel(
        hue = hue,
        contentPadding = spacing.cardPadding,
        onClick = null,
        testTag = null,
        modifier = interactiveModifier
    ) {
        val onHue = LocalContentColor.current

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { traversalIndex = 0f }
        ) {
            if (!overline.isNullOrBlank()) {
                Text(
                    text = overline,
                    style = typography.label,
                    color = onHue.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(spacing.xs))
            }

            Text(
                text = title,
                style = typography.title,
                color = onHue,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(spacing.xs))

            Text(
                text = status,
                style = typography.body,
                color = onHue.copy(alpha = 0.88f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (miniVisual != null) {
            Spacer(Modifier.height(spacing.gap))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { traversalIndex = 1f }
            ) {
                miniVisual()
            }
        }

        if (primaryAction != null || secondaryAction != null) {
            Spacer(Modifier.height(spacing.gap))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        isTraversalGroup = true
                        traversalIndex = 2f
                    },
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                primaryAction?.let { action ->
                    InkButton(
                        text = action.label,
                        testTag = action.testTag,
                        variant = InkButtonVariant.INK,
                        icon = action.icon,
                        enabled = action.enabled,
                        onClick = action.onClick,
                        modifier = Modifier.semantics { traversalIndex = 0f }
                    )
                }
                secondaryAction?.let { action ->
                    InkButton(
                        text = action.label,
                        testTag = action.testTag,
                        variant = InkButtonVariant.QUIET,
                        icon = action.icon,
                        enabled = action.enabled,
                        onClick = action.onClick,
                        modifier = Modifier.semantics { traversalIndex = 1f }
                    )
                }
            }
        }
    }
}
