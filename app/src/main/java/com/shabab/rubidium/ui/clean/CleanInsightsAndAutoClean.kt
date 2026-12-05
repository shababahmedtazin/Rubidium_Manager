package com.shabab.rubidium.ui.clean

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.AutoCleanConfig
import com.shabab.rubidium.data.model.AutoCleanFrequency
import com.shabab.rubidium.data.model.SmartCleanSuggestion
import com.shabab.rubidium.data.model.StorageInsightNode
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSlider
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.NeedsAccessRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SmartCleanSuggestionsSection(
    suggestions: List<SmartCleanSuggestion>,
    dismissedCount: Int,
    onDismissSuggestion: (String) -> Unit,
    onRestoreSuggestions: () -> Unit,
    onActionSuggestion: (SmartCleanSuggestion) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SectionHeader(
            title = "Smart suggestions",
            actionLabel = if (dismissedCount > 0) "Restore" else "Swipe to dismiss",
            onActionClick = if (dismissedCount > 0) onRestoreSuggestions else null,
            actionColor = colors.ink
        )

        if (suggestions.isEmpty()) {
            Panel(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "All smart suggestions cleared",
                        style = typography.body,
                        color = colors.muted
                    )
                    Chip(
                        label = "Restore",
                        selected = true,
                        testTag = "clean_suggestions_restore_pill",
                        onClick = onRestoreSuggestions
                    )
                }
            }
        } else {
            suggestions.forEachIndexed { idx, suggestion ->
                val hue = suggestionHue(idx)
                val icon = suggestionIcon(suggestion.id)
                val shape = RubidiumShape.entries[idx % RubidiumShape.entries.size]
                SwipeToDismissSuggestionRow(
                    suggestion = suggestion,
                    hue = hue,
                    shape = shape,
                    icon = icon,
                    onDismiss = { onDismissSuggestion(suggestion.id) },
                    onAction = { onActionSuggestion(suggestion) }
                )
            }
        }
    }
}

@Composable
private fun SwipeToDismissSuggestionRow(
    suggestion: SmartCleanSuggestion,
    hue: Color,
    shape: RubidiumShape,
    icon: ImageVector,
    onDismiss: () -> Unit,
    onAction: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val motion = RubidiumTheme.motion
    val triggerHaptic = rememberInstrumentHaptic()

    var dragOffsetX by remember(suggestion.id) { mutableFloatStateOf(0f) }
    val animatedOffsetX by animateFloatAsState(
        targetValue = dragOffsetX,
        animationSpec = motion.expressiveSpring(),
        label = "suggestion_drag_${suggestion.id}"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val threshold = constraints.maxWidth * 0.34f
        val fade = (1f - abs(animatedOffsetX) / (threshold * 1.4f)).coerceIn(0.25f, 1f)

        ListRow(
            title = suggestion.title,
            subtitle = "Estimated ${Formatters.formatBytes(suggestion.reclaimableBytes)} · ${suggestion.subtitle}",
            icon = icon,
            shape = shape,
            hue = hue,
            testTag = "clean_suggestion_${suggestion.id}",
            onClick = onAction,
            modifier = Modifier
                .graphicsLayer { translationX = animatedOffsetX }
                .alpha(fade)
                .pointerInput(suggestion.id, threshold) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (abs(dragOffsetX) >= threshold) {
                                triggerHaptic(false)
                                onDismiss()
                            } else {
                                dragOffsetX = 0f
                            }
                        },
                        onDragCancel = { dragOffsetX = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetX += dragAmount
                        }
                    )
                },
            trailingContent = {
                InkButton(
                    text = suggestion.actionLabel,
                    testTag = "clean_suggestion_act_${suggestion.id}",
                    variant = InkButtonVariant.TEXT,
                    hue = colors.ink,
                    compact = true,
                    onClick = onAction
                )
            }
        )
    }
}

@Composable
fun StorageInsightsTreemapSection(
    insights: List<StorageInsightNode>,
    onTapNode: (StorageInsightNode) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes

    // Max 4 family hues + muted neutral tiles per Ink & Signal Design Law
    val tileFills = remember(colors) {
        listOf(
            colors.filesHue,
            colors.appsHue,
            colors.hardwareHue,
            colors.cleanHue,
            colors.plate,
            colors.well
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(
            title = "Storage insights",
            actionLabel = "Estimated · Tap to inspect",
            actionColor = colors.ink
        )

        if (insights.isNotEmpty()) {
            val topGroup = insights.take(2)
            val bottomGroup = insights.drop(2)
            val topTotal = topGroup.sumOf { it.sizeBytes }.coerceAtLeast(1L)
            val bottomTotal = bottomGroup.sumOf { it.sizeBytes }.coerceAtLeast(1L)
            val topWeight = (topTotal.toFloat() / (topTotal + bottomTotal).toFloat()).coerceIn(0.45f, 0.7f)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sizes.treemapHeight)
                    .clip(RoundedCornerShape(RubidiumTheme.radii.panel)),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .heightIn(min = sizes.treemapHeight * topWeight),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    topGroup.forEachIndexed { idx, node ->
                        val w = (node.sizeBytes.toFloat() / topTotal.toFloat()).coerceAtLeast(0.25f)
                        TreemapTile(
                            node = node,
                            fill = tileFills[idx % tileFills.size],
                            onClick = { onTapNode(node) },
                            modifier = Modifier
                                .weight(w)
                                .fillMaxHeight()
                        )
                    }
                }

                if (bottomGroup.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .heightIn(min = sizes.treemapHeight * (1f - topWeight)),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        val leftBottom = bottomGroup.take(2)
                        val rightBottom = bottomGroup.drop(2)
                        val leftSum = leftBottom.sumOf { it.sizeBytes }.coerceAtLeast(1L)
                        val rightSum = rightBottom.sumOf { it.sizeBytes }.coerceAtLeast(1L)

                        Column(
                            modifier = Modifier
                                .weight((leftSum.toFloat() / bottomTotal.toFloat()).coerceIn(0.4f, 0.65f))
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            leftBottom.forEachIndexed { idx, node ->
                                TreemapTile(
                                    node = node,
                                    fill = tileFills[(idx + 2) % tileFills.size],
                                    onClick = { onTapNode(node) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(node.sizeBytes.toFloat().coerceAtLeast(1f))
                                )
                            }
                        }

                        if (rightBottom.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .weight((rightSum.toFloat() / bottomTotal.toFloat()).coerceIn(0.35f, 0.6f))
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                rightBottom.forEachIndexed { idx, node ->
                                    TreemapTile(
                                        node = node,
                                        fill = tileFills[(idx + 4) % tileFills.size],
                                        onClick = { onTapNode(node) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(node.sizeBytes.toFloat().coerceAtLeast(1f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TreemapTile(
    node: StorageInsightNode,
    fill: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val fg = when (fill) {
        colors.well -> colors.ink
        colors.plate -> colors.onPlate
        else -> colors.onHue(fill)
    }
    val fgSubtle = when (fill) {
        colors.well -> colors.muted
        else -> colors.mutedOn(fill, fg)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(radii.inner))
            .background(fill, RoundedCornerShape(radii.inner))
            .inkPressable(
                testTag = "treemap_tile_${node.id}",
                onClick = onClick
            )
            .padding(spacing.md),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = node.label,
            style = typography.label,
            color = fgSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${Formatters.formatBytes(node.sizeBytes)} · ${node.sharePercent}%",
            style = typography.panelTitle,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun InsightDrillDownSheet(
    node: StorageInsightNode,
    onNavigateTool: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.cleanHue

    Sheet(
        onDismiss = onDismiss,
        title = node.label,
        subtitle = "${Formatters.formatBytes(node.sizeBytes)} · ${node.sharePercent}% of used storage",
        accentColor = accent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            node.breakdown.forEach { (partName, partBytes) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = partName,
                        style = typography.body,
                        color = colors.ink
                    )
                    Text(
                        text = Formatters.formatBytes(partBytes),
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
            }
            Spacer(Modifier.height(spacing.xs))
            InkButton(
                text = "Inspect in ${node.targetToolId.replaceFirstChar { it.uppercase() }}",
                testTag = "insight_drill_open_btn",
                variant = InkButtonVariant.INK,
                icon = Icons.Rounded.PieChart,
                onClick = { onNavigateTool(node.targetToolId) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun AutoCleanConfigCard(
    config: AutoCleanConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectFrequency: (AutoCleanFrequency) -> Unit,
    onThresholdChanged: (Int) -> Unit,
    hasNotificationsPermission: Boolean = true,
    onRequestNotificationsPermission: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.cleanHue

    val freqOptions = remember {
        AutoCleanFrequency.entries.map { it to it.label }
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        SectionHeader(title = "Auto-clean")

        if (!hasNotificationsPermission && onRequestNotificationsPermission != null) {
            NeedsAccessRow(
                permissionTitle = "Notifications",
                reason = "Needed to notify you when scheduled cleanup finishes or storage passes your threshold.",
                worksWithoutIt = "Manual scans and cleanup work normally inside Clean.",
                icon = Icons.Rounded.NotificationsActive,
                shape = RubidiumShape.COOKIE_9,
                accentColor = accent,
                grantLabel = "Grant",
                testTag = "clean_notifications_needs_access",
                grantTestTag = "clean_notifications_grant_btn",
                onGrant = onRequestNotificationsPermission
            )
        }

        Panel(testTag = "clean_auto_card") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scheduled sweep",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = if (config.enabled) {
                            "${config.frequency.label} above ${config.thresholdPercent}% storage"
                        } else {
                            "Paused"
                        },
                        style = typography.label,
                        color = colors.muted
                    )
                }
                InkSwitch(
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                    testTag = "auto_clean_switch",
                    onColor = accent,
                    contentDescription = "Toggle auto-clean"
                )
            }

            Spacer(Modifier.height(spacing.gap))

            Segmented(
                options = freqOptions,
                selected = config.frequency,
                onSelect = onSelectFrequency,
                testTagPrefix = "auto_clean_freq"
            )

            Spacer(Modifier.height(spacing.gap))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Low-storage threshold",
                    style = typography.label,
                    color = colors.muted
                )
                Text(
                    text = "${config.thresholdPercent}%",
                    style = typography.panelTitle,
                    color = colors.ink
                )
            }
            Spacer(Modifier.height(spacing.xs))
            InkSlider(
                value = config.thresholdPercent.toFloat(),
                onValueChange = { onThresholdChanged(it.roundToInt()) },
                testTag = "auto_clean_threshold_slider",
                valueRange = 65f..95f,
                steps = 6,
                onColor = accent,
                enabled = config.enabled
            )
        }
    }
}

@Composable
private fun suggestionHue(index: Int): Color {
    val colors = RubidiumTheme.colors
    return when (index % 3) {
        0 -> colors.filesHue
        1 -> colors.appsHue
        else -> colors.cleanHue
    }
}

private fun suggestionIcon(id: String): ImageVector = when (id) {
    "sug_old_videos" -> Icons.Rounded.CloudUpload
    "sug_unused_apps" -> Icons.Rounded.Apps
    else -> Icons.Rounded.ChatBubble
}
