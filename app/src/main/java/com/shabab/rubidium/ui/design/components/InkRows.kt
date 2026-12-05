package com.shabab.rubidium.ui.design.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.pressFeedback
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

data class DefinitionItem(
    val label: String,
    val value: String,
    val testTag: String? = null,
    val onClick: (() -> Unit)? = null
)

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    actionColor: Color = RubidiumTheme.colors.ink
) {
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography
    val spacing = RubidiumTheme.spacing
    val showColorDot = actionColor != colors.ink && actionColor != colors.muted

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = typography.panelTitle,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null) {
            Spacer(Modifier.width(spacing.sm))
            if (onActionClick != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(RubidiumTheme.radii.chip))
                        .inkPressable(
                            testTag = "section_action_${title.lowercase().replace(" ", "_")}",
                            role = Role.Button,
                            onClick = onActionClick
                        )
                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    if (showColorDot) {
                        SignalDot(color = actionColor)
                    }
                    Text(
                        text = actionLabel,
                        style = typography.label,
                        color = colors.ink,
                        maxLines = 1
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    if (showColorDot) {
                        SignalDot(color = actionColor)
                    }
                    Text(
                        text = actionLabel,
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun DefinitionGrid(
    items: List<DefinitionItem>,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    onColor: Color = RubidiumTheme.colors.ink,
    mutedColor: Color = RubidiumTheme.colors.muted
) {
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val effectiveColumns = when {
            columns >= 3 && (maxWidth < 360.dp || fontScale >= 1.3f) -> 2
            columns >= 2 && maxWidth < 220.dp -> 1
            else -> columns.coerceAtLeast(1)
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            items.chunked(effectiveColumns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    rowItems.forEach { item ->
                        val cellMod = if (item.onClick != null) {
                            Modifier
                                .weight(1f)
                                .heightIn(min = sizes.minTouchTarget)
                                .clip(RoundedCornerShape(radii.chip))
                                .inkPressable(
                                    testTag = item.testTag ?: "def_${item.label.lowercase().replace(" ", "_")}",
                                    role = Role.Button,
                                    onClick = item.onClick
                                )
                                .padding(horizontal = spacing.xs, vertical = spacing.xs)
                        } else {
                            Modifier
                                .weight(1f)
                                .let { base ->
                                    if (item.testTag != null) base.padding(vertical = spacing.xs)
                                    else base
                                }
                        }
                        Column(
                            modifier = cellMod,
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = item.label,
                                style = typography.label,
                                color = mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.value,
                                style = typography.panelTitle,
                                color = onColor
                            )
                        }
                    }
                    repeat((effectiveColumns - rowItems.size).coerceAtLeast(0)) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    shape: RubidiumShape = RubidiumShape.GEM,
    hue: Color = RubidiumTheme.colors.signal,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    bottomContent: (@Composable () -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val interactionSource = remember { MutableInteractionSource() }

    val rowBg = if (selected) colors.surface else Color.Transparent
    val rowShape = RoundedCornerShape(radii.panel)
    val rowDescription = if (subtitle.isNullOrBlank()) title else "$title, $subtitle"

    Row(
        modifier = modifier
            .pressFeedback(interactionSource = interactionSource)
            .testTag(testTag)
            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
            .minimumInteractiveComponentSize()
            .fillMaxWidth()
            .heightIn(min = sizes.listRowMinHeight)
            .clip(rowShape)
            .background(rowBg, rowShape)
            .semantics {
                isTraversalGroup = true
                contentDescription = rowDescription
                if (selected) {
                    this.selected = true
                    stateDescription = "Selected"
                }
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = title,
                onLongClickLabel = if (onLongClick != null) "More actions for $title" else null,
                onLongClick = onLongClick?.let { longClick ->
                    {
                        triggerHaptic(true)
                        longClick()
                    }
                },
                onClick = onClick
            )
            .padding(horizontal = spacing.sm, vertical = spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingContent != null) {
            leadingContent()
            Spacer(Modifier.width(spacing.gap))
        } else if (icon != null) {
            ShapeTile(
                icon = icon,
                shape = shape,
                hue = hue,
                contentDescription = null
            )
            Spacer(Modifier.width(spacing.gap))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) { traversalIndex = 0f }
        ) {
            val containerBg = LocalContainerColor.current
            val effectiveBg = if (selected) {
                colors.surface
            } else if (containerBg != Color.Unspecified) {
                containerBg
            } else {
                colors.paper
            }
            val titleColor = if (!selected && containerBg != Color.Unspecified && containerBg != colors.surface && containerBg != colors.paper) {
                colors.onColor(containerBg)
            } else {
                colors.ink
            }
            val minTextContrast = if (colors.isHighContrast) 7.0f else 4.5f
            val subColor = if (selected) {
                if (wcagContrastRatio(hue, colors.surface) >= minTextContrast) hue else colors.ink
            } else if (containerBg != Color.Unspecified && containerBg != colors.surface && containerBg != colors.paper) {
                colors.mutedOn(
                    background = containerBg,
                    foreground = titleColor,
                    preferredAlpha = if (colors.isHighContrast) 0.88f else 0.68f
                )
            } else {
                colors.muted
            }
            Text(
                text = title,
                style = typography.panelTitle,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = typography.label,
                    color = subColor
                )
            }
            if (bottomContent != null) {
                Spacer(Modifier.width(spacing.xs))
                bottomContent()
            }
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(spacing.sm))
            Row(
                modifier = Modifier.semantics {
                    isTraversalGroup = true
                    traversalIndex = 1f
                },
                verticalAlignment = Alignment.CenterVertically,
                content = trailingContent
            )
        }
    }
}
