package com.shabab.rubidium.ui.now

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.domain.home.SuggestionItem
import com.shabab.rubidium.domain.home.SuggestionKind
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

private const val SWIPE_UP_SNOOZE_THRESHOLD_PX = -56f
private const val SWIPE_UP_MAX_PULL_PX = -140f

@Composable
fun SuggestionCard(
    item: SuggestionItem,
    isMostUrgent: Boolean,
    onOpenTool: (String) -> Unit,
    onDismissSnooze: (SuggestionItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val triggerHaptic = rememberInstrumentHaptic()

    var showWhySheet by rememberSaveable(item.id) { mutableStateOf(false) }
    var rawDragOffsetY by remember(item.id) { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = rawDragOffsetY,
        animationSpec = motion.expressiveSpring(),
        label = "suggestion_swipe_up_y"
    )

    val cardHue = if (isMostUrgent) colors.signal else null
    val icon = remember(item.kind) { iconForSuggestion(item.kind) }
    val shape = remember(item.kind) { shapeForSuggestion(item.kind) }

    Panel(
        hue = cardHue,
        onClick = { onOpenTool(item.targetRoute) },
        onLongClick = { showWhySheet = true },
        testTag = "suggestion_card_${item.id}",
        modifier = modifier
            .width(292.dp)
            .graphicsLayer {
                translationY = animatedOffsetY
                val pullFraction = (-animatedOffsetY / 140f).coerceIn(0f, 0.5f)
                alpha = 1f - pullFraction
            }
            .pointerInput(item.id) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (rawDragOffsetY <= SWIPE_UP_SNOOZE_THRESHOLD_PX) {
                            triggerHaptic(false)
                            rawDragOffsetY = 0f
                            onDismissSnooze(item)
                        } else {
                            rawDragOffsetY = 0f
                        }
                    },
                    onDragCancel = {
                        rawDragOffsetY = 0f
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (dragAmount < 0f || rawDragOffsetY < 0f) {
                            change.consume()
                            rawDragOffsetY = (rawDragOffsetY + dragAmount)
                                .coerceIn(SWIPE_UP_MAX_PULL_PX, 0f)
                        }
                    }
                )
            }
    ) {
        val fg = LocalContentColor.current
        val subFg = if (isMostUrgent) colors.mutedOn(colors.signal, fg) else colors.muted

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShapeTile(
                    icon = icon,
                    shape = shape,
                    hue = if (isMostUrgent) colors.ink else colors.signal,
                    size = sizes.shapeTileSmall,
                    contentDescription = item.title
                )
                LabPill(
                    text = if (isMostUrgent) "Most urgent" else "Suggested",
                    hue = if (isMostUrgent) colors.ink else colors.well,
                    testTag = "suggestion_pill_${item.id}"
                )
            }

            InkButton(
                text = "Dismiss",
                testTag = "suggestion_dismiss_${item.id}",
                variant = InkButtonVariant.ICON,
                icon = Icons.Rounded.Close,
                hue = if (isMostUrgent) colors.onSignal else colors.well,
                contentDescription = "Dismiss ${item.title} for 7 days",
                onClick = {
                    triggerHaptic(false)
                    onDismissSnooze(item)
                }
            )
        }

        Spacer(Modifier.height(spacing.md))

        Text(
            text = item.title,
            style = typography.panelTitle,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("suggestion_title_${item.id}")
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = item.reason,
            style = typography.label,
            color = subFg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("suggestion_reason_${item.id}")
        )

        Spacer(Modifier.height(spacing.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            InkButton(
                text = item.continuationVerb,
                testTag = "suggestion_action_${item.id}",
                variant = if (isMostUrgent) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                compact = true,
                onClick = { onOpenTool(item.targetRoute) }
            )
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = "Hold · Why",
                style = typography.label,
                color = subFg,
                maxLines = 1
            )
        }
    }

    if (showWhySheet) {
        Sheet(
            onDismiss = { showWhySheet = false },
            title = "Why am I seeing this?",
            subtitle = item.title,
            accentColor = colors.signal
        ) {
            Text(
                text = item.whyText,
                style = typography.body,
                color = colors.ink,
                modifier = Modifier.testTag("suggestion_why_body_${item.id}")
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "Trigger: ${item.reason}",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = item.continuationVerb,
                    testTag = "suggestion_why_open_${item.id}",
                    variant = InkButtonVariant.SIGNAL,
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        showWhySheet = false
                        onOpenTool(item.targetRoute)
                    },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Snooze 7d",
                    testTag = "suggestion_why_snooze_${item.id}",
                    variant = InkButtonVariant.QUIET,
                    onClick = {
                        showWhySheet = false
                        onDismissSnooze(item)
                    }
                )
            }
        }
    }
}

private fun iconForSuggestion(kind: SuggestionKind): ImageVector = when (kind) {
    SuggestionKind.STORAGE_OVER_85 -> Icons.Rounded.Storage
    SuggestionKind.HOT_PHONE -> Icons.Rounded.Thermostat
    SuggestionKind.IDLE_BATTERY_DRAIN -> Icons.Rounded.BatteryAlert
    SuggestionKind.LAST_CHECKUP_OVERDUE -> Icons.Rounded.FactCheck
    SuggestionKind.PATCH_OVER_90D -> Icons.Rounded.VerifiedUser
    SuggestionKind.USB_DEBUGGING_ON -> Icons.Rounded.DeveloperMode
    SuggestionKind.RECENT_SIDELOADED_APPS -> Icons.Rounded.Security
    SuggestionKind.NEW_SPECIAL_ACCESS -> Icons.Rounded.AdminPanelSettings
    SuggestionKind.BATTERY_HEALTH_UNDER_80 -> Icons.Rounded.BatteryAlert
    SuggestionKind.CHARGING_DETECTED -> Icons.Rounded.Bolt
    SuggestionKind.LARGE_UNUSED_APPS -> Icons.Rounded.CleaningServices
    SuggestionKind.MISSING_PERMISSION -> Icons.Rounded.LockOpen
}

private fun shapeForSuggestion(kind: SuggestionKind): RubidiumShape = when (kind) {
    SuggestionKind.STORAGE_OVER_85 -> RubidiumShape.COOKIE_9
    SuggestionKind.HOT_PHONE -> RubidiumShape.SUNNY
    SuggestionKind.IDLE_BATTERY_DRAIN -> RubidiumShape.PILL
    SuggestionKind.LAST_CHECKUP_OVERDUE -> RubidiumShape.BURST
    SuggestionKind.PATCH_OVER_90D -> RubidiumShape.GEM
    SuggestionKind.USB_DEBUGGING_ON -> RubidiumShape.PENTAGON
    SuggestionKind.RECENT_SIDELOADED_APPS -> RubidiumShape.FLOWER
    SuggestionKind.NEW_SPECIAL_ACCESS -> RubidiumShape.CLOVER_4
    SuggestionKind.BATTERY_HEALTH_UNDER_80 -> RubidiumShape.SOFT_BURST
    SuggestionKind.CHARGING_DETECTED -> RubidiumShape.BURST
    SuggestionKind.LARGE_UNUSED_APPS -> RubidiumShape.CLOVER_4
    SuggestionKind.MISSING_PERMISSION -> RubidiumShape.COOKIE_9
}
