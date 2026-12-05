package com.shabab.rubidium.ui.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

@Immutable
data class PlateAction(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
    val label: String = contentDescription,
    val testTag: String? = null,
    val enabled: Boolean = true
)

@Composable
fun PlateActions(
    actions: List<PlateAction>,
    modifier: Modifier = Modifier,
    maxVisibleActions: Int = 2,
    overflowContentDescription: String = "More actions",
    overflowTestTag: String = "plate_actions_overflow"
) {
    if (actions.isEmpty()) return

    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()
    val rawFg = LocalContentColor.current
    val fgColor = if (rawFg != Color.Unspecified) rawFg else colors.onPlate
    val minTouch = maxOf(48.dp, sizes.minTouchTarget)

    val safeMax = maxVisibleActions.coerceIn(0, 2)
    val visibleActions = actions.take(safeMax)
    val overflowActions = actions.drop(safeMax)
    var overflowExpanded by remember(actions) { mutableStateOf(false) }

    Row(
        modifier = modifier.testTag("plate_actions_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        visibleActions.forEach { action ->
            IconButton(
                onClick = {
                    triggerHaptic(false)
                    action.onClick()
                },
                enabled = action.enabled,
                modifier = Modifier
                    .sizeIn(minWidth = minTouch, minHeight = minTouch)
                    .minimumInteractiveComponentSize()
                    .then(
                        if (action.testTag != null) Modifier.testTag(action.testTag)
                        else Modifier
                    ),
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = fgColor,
                    disabledContentColor = fgColor.copy(alpha = 0.38f)
                )
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.contentDescription,
                    modifier = Modifier.size(sizes.iconSize)
                )
            }
        }

        if (overflowActions.isNotEmpty()) {
            Box(contentAlignment = Alignment.Center) {
                IconButton(
                    onClick = {
                        triggerHaptic(false)
                        overflowExpanded = true
                    },
                    modifier = Modifier
                        .sizeIn(minWidth = minTouch, minHeight = minTouch)
                        .minimumInteractiveComponentSize()
                        .testTag(overflowTestTag),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = fgColor
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = overflowContentDescription,
                        modifier = Modifier.size(sizes.iconSize)
                    )
                }

                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false },
                    containerColor = colors.surface
                ) {
                    overflowActions.forEach { extra ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = extra.label,
                                    style = typography.body,
                                    color = if (extra.enabled) colors.ink else colors.muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = extra.icon,
                                    contentDescription = null,
                                    tint = if (extra.enabled) colors.ink else colors.muted,
                                    modifier = Modifier.size(sizes.iconSm)
                                )
                            },
                            enabled = extra.enabled,
                            onClick = {
                                overflowExpanded = false
                                triggerHaptic(false)
                                extra.onClick()
                            },
                            modifier = Modifier
                                .heightIn(min = minTouch)
                                .then(
                                    if (extra.testTag != null) Modifier.testTag(extra.testTag)
                                    else Modifier
                                )
                        )
                    }
                }
            }
        }
    }
}
