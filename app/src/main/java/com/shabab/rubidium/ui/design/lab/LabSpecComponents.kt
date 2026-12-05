package com.shabab.rubidium.ui.design.lab

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.LineChart
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun SpecRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    testTag: String = "spec_row_${label.lowercase().replace(" ", "_")}",
    availability: LabAvailability = LabAvailability.Available,
    isLimitedAffected: Boolean = false,
    alwaysMarkLimited: Boolean = false,
    isUnsupportedRow: Boolean = false,
    isSensitive: Boolean = false,
    infoExplanation: String? = null,
    onInfoClick: (() -> Unit)? = null,
    onCopyFeedback: ((String) -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var revealed by rememberSaveable(label, isSensitive) { mutableStateOf(false) }

    val isUnsupported = availability is LabAvailability.Unsupported || isUnsupportedRow
    val isLimitedMasked = !isUnsupported && availability is LabAvailability.Limited && isLimitedAffected
    val showLimitedBadge = isLimitedMasked || (!isUnsupported && alwaysMarkLimited)

    val displayValue = when {
        isUnsupported -> "Not on this device"
        isLimitedMasked -> "—"
        isSensitive && !revealed -> maskLabSensitiveValue(value)
        else -> value.ifBlank { "—" }
    }
    val valueToCopy = when {
        isUnsupported -> "Not on this device"
        isLimitedMasked -> "Limited on this device"
        else -> value.ifBlank { "—" }
    }

    val performCopy: () -> Unit = {
        triggerHaptic(false)
        copyLabTextToClipboard(
            context = context,
            label = label,
            value = valueToCopy,
            isSensitive = isSensitive
        )
        val toastMsg = if (isSensitive) "$label copied" else "Copied $label"
        onCopyFeedback?.invoke(toastMsg)
        Unit
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = sizes.minTouchTarget)
            .clip(RoundedCornerShape(radii.chip))
            .inkPressable(
                testTag = testTag,
                onClick = {
                    if (onClick != null) {
                        triggerHaptic(false)
                        onClick()
                    } else {
                        performCopy()
                    }
                },
                onLongClick = performCopy
            )
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Text(
                    text = displayValue,
                    style = typography.body,
                    color = if (isUnsupported || isLimitedMasked) colors.muted else colors.ink,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (showLimitedBadge) {
                    LabLimitedBadge(
                        testTag = "${testTag}_limited_badge",
                        onClick = { onInfoClick?.invoke() ?: performCopy() }
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isSensitive && !isUnsupported && !isLimitedMasked) {
                IconButton(
                    onClick = {
                        triggerHaptic(false)
                        revealed = !revealed
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("${testTag}_eye_toggle")
                ) {
                    Icon(
                        imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (revealed) "Hide $label" else "Reveal $label",
                        tint = colors.ink,
                        modifier = Modifier.size(sizes.iconSm)
                    )
                }
            }
            if (infoExplanation != null && onInfoClick != null) {
                IconButton(
                    onClick = {
                        triggerHaptic(false)
                        onInfoClick()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("${testTag}_info_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Info about $label",
                        tint = colors.muted,
                        modifier = Modifier.size(sizes.iconSm)
                    )
                }
            }
        }
    }
}

@Composable
fun LabPill(
    text: String,
    hue: Color,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val pillShape = RoundedCornerShape(radii.pill)
    val fg = colors.onHue(hue)

    Row(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics(mergeDescendants = true) {}
            .clip(pillShape)
            .background(hue, pillShape)
            .padding(horizontal = spacing.md, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Text(
            text = text,
            style = typography.label,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun LabLimitedBadge(
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val shape = RoundedCornerShape(radii.pill)

    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.well, shape)
            .inkPressable(
                testTag = testTag,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        SignalDot(color = colors.warn)
        Text(
            text = "Limited",
            style = typography.label,
            color = colors.ink,
            maxLines = 1
        )
    }
}

@Composable
fun SpecGroup(
    title: String,
    modifier: Modifier = Modifier,
    infoTitle: String? = null,
    infoBody: String? = null,
    onOpenInfo: ((String, String) -> Unit)? = null,
    testTag: String = "spec_group_${title.lowercase().replace(" ", "_")}",
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
            if (!infoBody.isNullOrBlank() && onOpenInfo != null) {
                IconButton(
                    onClick = {
                        triggerHaptic(false)
                        onOpenInfo(infoTitle ?: title, infoBody)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("${testTag}_info_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Explain $title",
                        tint = colors.muted,
                        modifier = Modifier.size(sizes.iconSm)
                    )
                }
            }
        }
        Panel(contentPadding = spacing.gap) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                content = content
            )
        }
    }
}

@Composable
fun ExpandRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    initialExpanded: Boolean = false,
    testTag: String = "expand_row_${title.lowercase().replace(" ", "_")}",
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    var expanded by rememberSaveable(testTag) { mutableStateOf(initialExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.expressiveSpring(),
        label = "expand_chevron"
    )

    Panel(
        modifier = modifier,
        contentPadding = spacing.gap,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.minTouchTarget)
                .clip(RoundedCornerShape(RubidiumTheme.radii.chip))
                .inkPressable(
                    testTag = "${testTag}_toggle",
                    role = Role.Button,
                    onClick = { expanded = !expanded }
                )
                .padding(horizontal = spacing.xs, vertical = spacing.xs),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                Text(
                    text = title,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(spacing.sm))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = colors.ink,
                modifier = Modifier
                    .size(sizes.iconSize)
                    .rotate(chevronRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                content = content
            )
        }
    }
}

@Composable
fun LiveStat(
    label: String,
    valueText: String,
    history: List<Float>,
    modifier: Modifier = Modifier,
    unit: String = "",
    accentColor: Color = RubidiumTheme.colors.hardwareHue,
    availability: LabAvailability = LabAvailability.Available,
    isLimitedAffected: Boolean = false,
    alwaysMarkLimited: Boolean = false,
    onOpenLimitedInfo: (() -> Unit)? = null,
    testTag: String = "live_stat_${label.lowercase().replace(" ", "_")}"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val isUnsupported = availability is LabAvailability.Unsupported
    val isLimitedMasked = !isUnsupported && availability is LabAvailability.Limited && isLimitedAffected
    val showLimitedBadge = isLimitedMasked || (!isUnsupported && alwaysMarkLimited)

    Panel(
        modifier = modifier,
        contentPadding = spacing.gap,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (showLimitedBadge && !isLimitedMasked) {
                Spacer(Modifier.width(spacing.xs))
                LabLimitedBadge(
                    testTag = "${testTag}_limited",
                    onClick = { onOpenLimitedInfo?.invoke() }
                )
            }
        }
        Spacer(Modifier.height(spacing.xs))
        when {
            isUnsupported -> {
                Text(
                    text = "Not on this device",
                    style = typography.body,
                    color = colors.muted
                )
            }
            isLimitedMasked -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    Numeral(
                        text = "—",
                        size = NumeralSize.TITLE_32,
                        color = colors.muted
                    )
                    LabLimitedBadge(
                        testTag = "${testTag}_limited",
                        onClick = { onOpenLimitedInfo?.invoke() }
                    )
                }
            }
            else -> {
                Numeral(
                    text = valueText,
                    unit = unit.takeIf { it.isNotBlank() },
                    size = NumeralSize.TITLE_32,
                    color = colors.ink
                )
                if (history.size >= 2) {
                    Spacer(Modifier.height(spacing.sm))
                    LineChart(
                        values = history,
                        lineColor = colors.ink,
                        dotColor = accentColor,
                        height = sizes.miniChartHeight,
                        compact = true
                    )
                }
            }
        }
    }
}

@Composable
fun AvailabilityBanner(
    availability: LabAvailability,
    modifier: Modifier = Modifier,
    onGrantPermission: (() -> Unit)? = null,
    onOpenInfo: ((String, String) -> Unit)? = null,
    testTag: String = "availability_banner"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    when (availability) {
        LabAvailability.Available -> Unit
        is LabAvailability.NeedsPermission -> {
            Panel(
                hue = colors.surfaceTonal,
                modifier = modifier,
                testTag = "${testTag}_needs_permission"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.LockOpen,
                        shape = RubidiumShape.COOKIE_9,
                        hue = colors.hardwareHue,
                        size = sizes.shapeTileSmall,
                        contentDescription = availability.permissionType
                    )
                    Spacer(Modifier.width(spacing.md))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            SignalDot(color = colors.warn)
                            Text(
                                text = "Needs ${availability.permissionType}",
                                style = typography.panelTitle,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = availability.reason,
                            style = typography.body,
                            color = colors.ink
                        )
                        Text(
                            text = "Without it: ${availability.worksWithoutIt}",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
                Spacer(Modifier.height(spacing.md))
                InkButton(
                    text = "Grant",
                    testTag = "${testTag}_grant_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    onClick = { onGrantPermission?.invoke() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        is LabAvailability.Limited -> {
            Panel(
                hue = colors.surfaceTonal,
                modifier = modifier,
                testTag = "${testTag}_limited"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SignalDot(color = colors.warn)
                        Spacer(Modifier.width(spacing.sm))
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(
                                text = "Limited on this device",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = availability.reason,
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                    }
                    if (onOpenInfo != null) {
                        Spacer(Modifier.width(spacing.sm))
                        InkButton(
                            text = "Info",
                            testTag = "${testTag}_limited_info_btn",
                            variant = InkButtonVariant.TEXT,
                            hue = colors.signalText,
                            onClick = {
                                onOpenInfo("Limited on this device", availability.explanation)
                            }
                        )
                    }
                }
            }
        }
        LabAvailability.Unsupported -> {
            Panel(
                hue = colors.well,
                modifier = modifier,
                testTag = "${testTag}_unsupported"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapeTile(
                        icon = Icons.Rounded.WarningAmber,
                        shape = RubidiumShape.PENTAGON,
                        hue = colors.ink,
                        size = sizes.shapeTileSmall,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(spacing.md))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Not on this device",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "This hardware block is not exposed by the active platform profile.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(
    labels: List<String>,
    modifier: Modifier = Modifier,
    selectedLabel: String? = null,
    accentColor: Color = RubidiumTheme.colors.hardwareHue,
    testTagPrefix: String = "chip_flow",
    onChipClick: (String) -> Unit = {}
) {
    val spacing = RubidiumTheme.spacing
    if (labels.isEmpty()) return

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTagPrefix),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        labels.forEach { label ->
            val selected = selectedLabel != null && label.equals(selectedLabel, ignoreCase = true)
            Chip(
                label = label,
                selected = selected,
                selectedColor = accentColor,
                testTag = "${testTagPrefix}_${label.lowercase().replace(" ", "_")}",
                onClick = { onChipClick(label) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportBar(
    onCopySection: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenReportBuilder: (() -> Unit)? = null,
    testTag: String = "lab_export_bar"
) {
    val spacing = RubidiumTheme.spacing

    Panel(
        modifier = modifier,
        testTag = testTag
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Copy section",
                testTag = "${testTag}_copy_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.ContentCopy,
                onClick = onCopySection
            )
            InkButton(
                text = "Share",
                testTag = "${testTag}_share_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.Share,
                onClick = onShare
            )
            if (onOpenReportBuilder != null) {
                InkButton(
                    text = "Report Builder",
                    testTag = "${testTag}_report_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.Description,
                    onClick = onOpenReportBuilder
                )
            }
        }
    }
}

@Composable
fun InfoSheet(
    title: String,
    explanation: String,
    onDismiss: () -> Unit,
    subtitle: String = "Plain-English note"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    BackHandler(onBack = onDismiss)

    Sheet(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        accentColor = colors.hardwareHue
    ) {
        Text(
            text = explanation,
            style = typography.body,
            color = colors.ink
        )
        Spacer(Modifier.height(spacing.gap))
        InkButton(
            text = "Got it",
            testTag = "info_sheet_close_btn",
            variant = InkButtonVariant.INK,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
