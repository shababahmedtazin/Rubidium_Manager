package com.shabab.rubidium.ui.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.dockShadow
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(
    onDismiss: () -> Unit,
    title: String,
    subtitle: String? = null,
    accentColor: Color = RubidiumTheme.colors.signal,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = radii.sheetTop, topEnd = radii.sheetTop),
        containerColor = colors.surface,
        contentColor = colors.ink,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = spacing.md, bottom = spacing.sm)
                    .size(width = sizes.sheetDragWidth, height = sizes.sheetDragHeight)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(colors.muted.copy(alpha = 0.40f))
            )
        }
    ) {
        CompositionLocalProvider(LocalContainerColor provides colors.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.pagePadding)
                    .padding(bottom = spacing.sectionGap)
            ) {
                SectionHeader(title = title, actionColor = accentColor)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = subtitle,
                        style = typography.label,
                        color = colors.muted
                    )
                }
                Spacer(Modifier.height(spacing.gap))
                content()
            }
        }
    }
}

@Composable
fun Dialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    accentColor: Color = RubidiumTheme.colors.signal,
    confirmTestTag: String = "dialog_confirm",
    dismissTestTag: String = "dialog_dismiss"
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(radii.panel),
        containerColor = colors.surface,
        title = {
            Text(
                text = title,
                style = typography.title,
                color = colors.ink
            )
        },
        text = {
            Text(
                text = message,
                style = typography.body,
                color = colors.muted
            )
        },
        confirmButton = {
            InkButton(
                text = confirmLabel,
                testTag = confirmTestTag,
                variant = InkButtonVariant.SIGNAL,
                hue = accentColor,
                onClick = onConfirm
            )
        },
        dismissButton = {
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = dismissTestTag,
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss
            )
        }
    )
}

@Composable
fun Dialog(
    title: String,
    onDismiss: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(radii.panel),
        containerColor = colors.surface,
        title = {
            Column {
                Text(
                    text = title,
                    style = typography.title,
                    color = colors.ink
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = subtitle,
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
        },
        text = {
            CompositionLocalProvider(LocalContainerColor provides colors.surface) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                    content = content
                )
            }
        },
        confirmButton = {
            CompositionLocalProvider(LocalContainerColor provides colors.surface) {
                confirmButton()
            }
        },
        dismissButton = dismissButton?.let { btn ->
            {
                CompositionLocalProvider(LocalContainerColor provides colors.surface) {
                    btn()
                }
            }
        }
    )
}

@Composable
fun Toast(
    data: SnackbarData,
    modifier: Modifier = Modifier,
    accentColor: Color = RubidiumTheme.colors.signal
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val effectiveAccent = if (wcagContrastRatio(accentColor, colors.dock) >= 2.5f) {
        accentColor
    } else {
        colors.dockSelected
    }

    val toastShape = RoundedCornerShape(radii.pill)
    val toastOutlineColor = if (colors.controlOutline != null) colors.onDock else null

    CompositionLocalProvider(LocalContainerColor provides colors.dock) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.dockMargin, vertical = spacing.sm)
                .dockShadow(radius = radii.pill, fill = colors.dock)
                .clip(toastShape)
                .background(colors.dock)
                .controlOutline(shape = toastShape, colorOverride = toastOutlineColor)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    isTraversalGroup = true
                    contentDescription = data.visuals.message
                }
                .padding(horizontal = spacing.gap, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) { traversalIndex = 0f },
                verticalAlignment = Alignment.CenterVertically
            ) {
                SignalDot(color = effectiveAccent)
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = data.visuals.message,
                    style = typography.body,
                    color = colors.onDock
                )
            }
            data.visuals.actionLabel?.let { action ->
                Spacer(Modifier.width(spacing.sm))
                InkButton(
                    text = action,
                    testTag = "snackbar_action",
                    variant = InkButtonVariant.SIGNAL,
                    hue = effectiveAccent,
                    onClick = { data.performAction() },
                    modifier = Modifier.semantics { traversalIndex = 1f }
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accentColor: Color = RubidiumTheme.colors.signal,
    actionLabel: String? = null,
    actionTestTag: String = "empty_state_action",
    onAction: (() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Flat two-color geometric illustration (ink + signal/hue)
            Canvas(modifier = Modifier.size(sizes.emptyArtSize)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = size.minDimension * 0.42f

                drawRoundRect(
                    color = colors.ink,
                    topLeft = Offset(cx - r * 0.78f, cy - r * 0.56f),
                    size = Size(r * 1.10f, r * 0.86f),
                    cornerRadius = CornerRadius(r * 0.24f, r * 0.24f)
                )
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(cx - r * 0.16f, cy - r * 0.14f),
                    size = Size(r * 0.96f, r * 0.72f),
                    cornerRadius = CornerRadius(r * 0.24f, r * 0.24f)
                )
                drawCircle(
                    color = colors.surface,
                    radius = r * 0.16f,
                    center = Offset(cx + r * 0.32f, cy + r * 0.22f)
                )
            }
            Spacer(Modifier.height(spacing.gap))
            Text(
                text = title,
                style = typography.title,
                color = colors.ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = subtitle,
                style = typography.body,
                color = colors.muted,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(spacing.gap))
                InkButton(
                    text = actionLabel,
                    testTag = actionTestTag,
                    variant = InkButtonVariant.INK,
                    onClick = onAction
                )
            }
        }
    }
}

@Composable
fun <T> StateContainer(
    state: ResourceState<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = RubidiumTheme.colors.signal,
    isEmpty: (T) -> Boolean = { false },
    emptyContent: @Composable () -> Unit = {},
    content: @Composable (T) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Box(modifier = modifier.fillMaxWidth()) {
        when (state) {
            is ResourceState.Loading -> {
                Panel {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.gap)
                    ) {
                        MorphLoader(
                            hue = accentColor,
                            label = stringResource(R.string.state_loading)
                        )
                        Skeleton()
                        Skeleton()
                    }
                }
            }
            is ResourceState.Error -> {
                Panel {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.WarningAmber,
                            shape = RubidiumShape.BURST,
                            hue = colors.danger,
                            contentDescription = null
                        )
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = stringResource(R.string.state_error_title),
                            style = typography.title,
                            color = colors.ink,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = state.message.ifBlank { stringResource(R.string.state_error_subtitle) },
                            style = typography.body,
                            color = colors.muted,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(spacing.gap))
                        InkButton(
                            text = stringResource(R.string.action_retry),
                            testTag = "state_retry_button",
                            variant = InkButtonVariant.SIGNAL,
                            icon = Icons.Rounded.Refresh,
                            hue = colors.danger,
                            onClick = onRetry
                        )
                    }
                }
            }
            is ResourceState.Success -> {
                if (isEmpty(state.data)) {
                    emptyContent()
                } else {
                    content(state.data)
                }
            }
        }
    }
}
