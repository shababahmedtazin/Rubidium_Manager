package com.shabab.rubidium.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.pressFeedback
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun ToolTile(
    name: String,
    status: String,
    icon: ImageVector,
    shape: RubidiumShape,
    hue: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    testTag: String = "tool_tile_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val panelShape = RoundedCornerShape(radii.panel)

    val tileDescription = buildString {
        append(name)
        if (!badge.isNullOrBlank()) {
            append(", ")
            append(badge)
        }
        if (status.isNotBlank()) {
            append(", ")
            append(status)
        }
    }

    Panel(
        hue = null,
        contentPadding = spacing.gap,
        onClick = null,
        testTag = null,
        modifier = modifier
            .pressFeedback(interactionSource = interactionSource)
            .testTag(testTag)
            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                contentDescription = tileDescription
            }
            .clip(panelShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = "Open $name",
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ShapeTile(
                    icon = icon,
                    shape = shape,
                    hue = hue,
                    size = sizes.shapeTileSmall,
                    contentDescription = null
                )
                if (!badge.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.well, CircleShape)
                            .padding(horizontal = spacing.sm, vertical = spacing.xs)
                            .testTag("${testTag}_badge")
                    ) {
                        Text(
                            text = badge,
                            style = typography.label,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = name,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = status,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ToolTile(
    entry: ToolEntry,
    status: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = when {
        entry.isComingSoon -> "Soon"
        entry.isNew -> "New"
        else -> null
    },
    testTag: String = "tool_tile_${entry.id}"
) {
    ToolTile(
        name = entry.name,
        status = status,
        icon = entry.icon,
        shape = entry.shape,
        hue = entry.hue.resolveColor(),
        onClick = onClick,
        badge = badge,
        testTag = testTag,
        modifier = modifier.toolSharedBounds("tool_${entry.id}")
    )
}
