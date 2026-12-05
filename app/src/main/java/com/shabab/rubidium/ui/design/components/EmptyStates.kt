package com.shabab.rubidium.ui.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.ui.design.RubidiumTheme

enum class EmptyStateKind(
    val defaultTitle: String,
    val defaultGuidance: String,
    val defaultButtonLabel: String? = null
) {
    NO_FILES(
        defaultTitle = "No files",
        defaultGuidance = "This folder has no files or subfolders yet."
    ),
    NO_RESULTS(
        defaultTitle = "No results",
        defaultGuidance = "Try clearing your search or turning off filters.",
        defaultButtonLabel = "Reset filters"
    ),
    NEEDS_PERMISSION(
        defaultTitle = "Needs permission",
        defaultGuidance = "Allow access in system settings to continue.",
        defaultButtonLabel = "Grant permission"
    ),
    NOTHING_HERE_YET(
        defaultTitle = "Nothing here yet",
        defaultGuidance = "New entries will appear here once recorded."
    ),
    ALL_CLEAR(
        defaultTitle = "All clear",
        defaultGuidance = "No active suggestions or warnings right now."
    ),
    OFFLINE(
        defaultTitle = "Offline",
        defaultGuidance = "Connect to Wi-Fi or mobile data and retry.",
        defaultButtonLabel = "Retry"
    )
}

@Composable
fun EmptyState(
    kind: EmptyStateKind,
    modifier: Modifier = Modifier,
    title: String = kind.defaultTitle,
    guidance: String = kind.defaultGuidance,
    accentColor: Color = RubidiumTheme.colors.signal,
    buttonLabel: String? = null,
    buttonTestTag: String = "empty_state_action",
    onButtonClick: (() -> Unit)? = null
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
            Canvas(
                modifier = Modifier
                    .size(sizes.emptyArtSize)
                    .clearAndSetSemantics {}
            ) {
                when (kind) {
                    EmptyStateKind.NO_FILES -> drawNoFilesArt(
                        ink = colors.ink,
                        accent = accentColor,
                        cutout = colors.surface
                    )
                    EmptyStateKind.NO_RESULTS -> drawNoResultsArt(
                        ink = colors.ink,
                        accent = accentColor,
                        cutout = colors.surface
                    )
                    EmptyStateKind.NEEDS_PERMISSION -> drawNeedsPermissionArt(
                        ink = colors.ink,
                        accent = accentColor,
                        cutout = colors.surface
                    )
                    EmptyStateKind.NOTHING_HERE_YET -> drawNothingHereYetArt(
                        ink = colors.ink,
                        accent = accentColor,
                        cutout = colors.surface
                    )
                    EmptyStateKind.ALL_CLEAR -> drawAllClearArt(
                        ink = colors.ink,
                        accent = accentColor
                    )
                    EmptyStateKind.OFFLINE -> drawOfflineArt(
                        ink = colors.ink,
                        accent = accentColor,
                        cutout = colors.surface
                    )
                }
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
                text = guidance,
                style = typography.body,
                color = colors.muted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!buttonLabel.isNullOrBlank() && onButtonClick != null) {
                Spacer(Modifier.height(spacing.gap))
                InkButton(
                    text = buttonLabel,
                    testTag = buttonTestTag,
                    variant = InkButtonVariant.INK,
                    onClick = onButtonClick
                )
            }
        }
    }
}

private fun DrawScope.drawNoFilesArt(ink: Color, accent: Color, cutout: Color) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = size.minDimension * 0.40f

    // Folder top tab (rounded pill)
    drawRoundRect(
        color = ink,
        topLeft = Offset(cx - r * 0.90f, cy - r * 0.72f),
        size = Size(r * 0.74f, r * 0.42f),
        cornerRadius = CornerRadius(r * 0.18f, r * 0.18f)
    )
    // Folder back body
    drawRoundRect(
        color = ink,
        topLeft = Offset(cx - r * 0.90f, cy - r * 0.50f),
        size = Size(r * 1.68f, r * 1.12f),
        cornerRadius = CornerRadius(r * 0.26f, r * 0.26f)
    )
    // Overlapping flat accent front pocket
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - r * 0.66f, cy - r * 0.14f),
        size = Size(r * 1.56f, r * 0.86f),
        cornerRadius = CornerRadius(r * 0.26f, r * 0.26f)
    )
    // Empty slot pill & badge inside folder pocket
    drawRoundRect(
        color = cutout,
        topLeft = Offset(cx - r * 0.36f, cy + r * 0.16f),
        size = Size(r * 0.72f, r * 0.18f),
        cornerRadius = CornerRadius(r * 0.09f, r * 0.09f)
    )
    drawCircle(
        color = cutout,
        radius = r * 0.12f,
        center = Offset(cx + r * 0.56f, cy + r * 0.25f)
    )
}

private fun DrawScope.drawNoResultsArt(ink: Color, accent: Color, cutout: Color) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = size.minDimension * 0.40f

    // Rounded background query card
    drawRoundRect(
        color = ink,
        topLeft = Offset(cx - r * 0.88f, cy - r * 0.76f),
        size = Size(r * 1.24f, r * 1.38f),
        cornerRadius = CornerRadius(r * 0.26f, r * 0.26f)
    )
    // Placeholder text pills inside query card
    drawRoundRect(
        color = cutout,
        topLeft = Offset(cx - r * 0.62f, cy - r * 0.44f),
        size = Size(r * 0.70f, r * 0.16f),
        cornerRadius = CornerRadius(r * 0.08f, r * 0.08f)
    )
    drawRoundRect(
        color = cutout,
        topLeft = Offset(cx - r * 0.62f, cy - r * 0.12f),
        size = Size(r * 0.44f, r * 0.16f),
        cornerRadius = CornerRadius(r * 0.08f, r * 0.08f)
    )

    // Accent magnifying glass handle + lens
    val lensCenter = Offset(cx + r * 0.24f, cy + r * 0.08f)
    val lensRadius = r * 0.48f
    rotate(degrees = 42f, pivot = lensCenter) {
        drawRoundRect(
            color = accent,
            topLeft = Offset(lensCenter.x + lensRadius * 0.76f, lensCenter.y - r * 0.13f),
            size = Size(r * 0.62f, r * 0.26f),
            cornerRadius = CornerRadius(r * 0.13f, r * 0.13f)
        )
    }
    drawCircle(
        color = accent,
        radius = lensRadius,
        center = lensCenter
    )
    drawCircle(
        color = cutout,
        radius = lensRadius * 0.56f,
        center = lensCenter
    )
    drawCircle(
        color = ink,
        radius = r * 0.11f,
        center = lensCenter
    )
}

private fun DrawScope.drawNeedsPermissionArt(ink: Color, accent: Color, cutout: Color) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = size.minDimension * 0.40f

    // Rounded badge backdrop
    drawRoundRect(
        color = ink,
        topLeft = Offset(cx - r * 0.84f, cy - r * 0.76f),
        size = Size(r * 1.48f, r * 1.48f),
        cornerRadius = CornerRadius(r * 0.40f, r * 0.40f)
    )

    // Rounded padlock shackle (U-arc)
    val shackleStroke = r * 0.22f
    drawArc(
        color = accent,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(cx - r * 0.22f, cy - r * 0.56f),
        size = Size(r * 0.76f, r * 0.72f),
        style = Stroke(width = shackleStroke, cap = StrokeCap.Round)
    )

    // Rounded lock body
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - r * 0.40f, cy - r * 0.10f),
        size = Size(r * 1.12f, r * 0.92f),
        cornerRadius = CornerRadius(r * 0.28f, r * 0.28f)
    )
    // Keyhole cutout
    drawCircle(
        color = cutout,
        radius = r * 0.15f,
        center = Offset(cx + r * 0.16f, cy + r * 0.28f)
    )
    drawRoundRect(
        color = cutout,
        topLeft = Offset(cx + r * 0.08f, cy + r * 0.34f),
        size = Size(r * 0.16f, r * 0.28f),
        cornerRadius = CornerRadius(r * 0.08f, r * 0.08f)
    )
}

private fun DrawScope.drawNothingHereYetArt(ink: Color, accent: Color, cutout: Color) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = size.minDimension * 0.40f

    // Tilted empty card behind
    rotate(degrees = -10f, pivot = Offset(cx, cy)) {
        drawRoundRect(
            color = ink,
            topLeft = Offset(cx - r * 0.84f, cy - r * 0.60f),
            size = Size(r * 1.44f, r * 1.04f),
            cornerRadius = CornerRadius(r * 0.28f, r * 0.28f)
        )
    }

    // Upright foreground tray in accent
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - r * 0.60f, cy - r * 0.26f),
        size = Size(r * 1.48f, r * 0.96f),
        cornerRadius = CornerRadius(r * 0.28f, r * 0.28f)
    )

    // Three rounded dots waiting for data
    val dotY = cy + r * 0.22f
    val dotOffsets = listOf(-0.22f, 0.14f, 0.50f)
    dotOffsets.forEach { dx ->
        drawCircle(
            color = cutout,
            radius = r * 0.11f,
            center = Offset(cx + r * dx, dotY)
        )
    }
}

private fun DrawScope.drawAllClearArt(ink: Color, accent: Color) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = size.minDimension * 0.40f

    // Rotated rounded squircle base in ink
    rotate(degrees = 15f, pivot = Offset(cx, cy)) {
        drawRoundRect(
            color = ink,
            topLeft = Offset(cx - r * 0.82f, cy - r * 0.82f),
            size = Size(r * 1.64f, r * 1.64f),
            cornerRadius = CornerRadius(r * 0.48f, r * 0.48f)
        )
    }

    // Center accent circle
    drawCircle(
        color = accent,
        radius = r * 0.68f,
        center = Offset(cx, cy)
    )

    // Bold rounded checkmark in ink
    val checkPath = Path().apply {
        moveTo(cx - r * 0.30f, cy + r * 0.02f)
        lineTo(cx - r * 0.08f, cy + r * 0.24f)
        lineTo(cx + r * 0.32f, cy - r * 0.22f)
    }
    drawPath(
        path = checkPath,
        color = ink,
        style = Stroke(
            width = r * 0.18f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )

    // Decorative accent pill sparkle
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx + r * 0.62f, cy - r * 0.88f),
        size = Size(r * 0.28f, r * 0.28f),
        cornerRadius = CornerRadius(r * 0.14f, r * 0.14f)
    )
}

private fun DrawScope.drawOfflineArt(ink: Color, accent: Color, cutout: Color) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = size.minDimension * 0.40f

    // Rounded outer signal arcs in ink
    val arcCenter = Offset(cx, cy + r * 0.48f)
    val outerRect = Rect(
        left = arcCenter.x - r * 0.92f,
        top = arcCenter.y - r * 0.92f,
        right = arcCenter.x + r * 0.92f,
        bottom = arcCenter.y + r * 0.92f
    )
    drawArc(
        color = ink,
        startAngle = 225f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = outerRect.topLeft,
        size = outerRect.size,
        style = Stroke(width = r * 0.20f, cap = StrokeCap.Round)
    )

    val midRect = Rect(
        left = arcCenter.x - r * 0.56f,
        top = arcCenter.y - r * 0.56f,
        right = arcCenter.x + r * 0.56f,
        bottom = arcCenter.y + r * 0.56f
    )
    drawArc(
        color = accent,
        startAngle = 225f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = midRect.topLeft,
        size = midRect.size,
        style = Stroke(width = r * 0.20f, cap = StrokeCap.Round)
    )

    // Disconnected anchor dot
    drawCircle(
        color = accent,
        radius = r * 0.16f,
        center = Offset(cx, arcCenter.y - r * 0.08f)
    )

    // Crisp diagonal slash pill with surface halo
    rotate(degrees = -38f, pivot = Offset(cx, cy + r * 0.02f)) {
        drawRoundRect(
            color = cutout,
            topLeft = Offset(cx - r * 0.98f, cy - r * 0.14f),
            size = Size(r * 1.96f, r * 0.32f),
            cornerRadius = CornerRadius(r * 0.16f, r * 0.16f)
        )
        drawRoundRect(
            color = ink,
            topLeft = Offset(cx - r * 0.90f, cy - r * 0.08f),
            size = Size(r * 1.80f, r * 0.20f),
            cornerRadius = CornerRadius(r * 0.10f, r * 0.10f)
        )
    }
}
