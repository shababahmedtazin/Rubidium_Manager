package com.shabab.rubidium.ui.utility

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.domain.tools.ToolEntry
import com.shabab.rubidium.domain.tools.ToolVisualKind
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.MorphLoader
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.Skeleton
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.ExportBar
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.toolSharedBounds
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun ToolMiniVisual(
    kind: ToolVisualKind,
    hue: Color,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val ink = LocalContentColor.current.takeIf { it != Color.Unspecified } ?: colors.ink
    val well = colors.well

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(sizes.microSparklineHeight)
    ) {
        val w = size.width
        val h = size.height
        val barCorner = radii.badge.toPx()
        val strokePx = sizes.gridLineStroke.toPx()
        val thinBarH = (h * 0.28f).coerceAtLeast(strokePx * 2f)

        when (kind) {
            ToolVisualKind.SEG_BAR -> {
                val segs = floatArrayOf(0.36f, 0.26f, 0.18f, 0.12f)
                var x = 0f
                val gap = sizes.segBarGap.toPx()
                val barY = (h - thinBarH) / 2f
                segs.forEachIndexed { idx, frac ->
                    val segW = (w - gap * 3f) * frac
                    val col = if (idx == 0) hue else if (idx == 1) ink else well
                    drawRoundRect(col, Offset(x, barY), Size(segW, thinBarH), CornerRadius(barCorner, barCorner))
                    x += segW + gap
                }
            }
            ToolVisualKind.WAVE_CHART, ToolVisualKind.POWER_TRACE -> {
                val ys = floatArrayOf(0.68f, 0.42f, 0.54f, 0.25f, 0.36f, 0.18f, 0.30f)
                val step = w / (ys.size - 1)
                for (i in 0 until ys.lastIndex) {
                    drawLine(
                        color = ink,
                        start = Offset(i * step, h * ys[i]),
                        end = Offset((i + 1) * step, h * ys[i + 1]),
                        strokeWidth = strokePx * 1.4f,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(color = hue, radius = strokePx * 2.2f, center = Offset(w - strokePx * 2f, h * ys.last()))
            }
            ToolVisualKind.GAUGE_BAR, ToolVisualKind.MAGNET_BAR -> {
                val y = (h - thinBarH) / 2f
                drawRoundRect(well, Offset(0f, y), Size(w, thinBarH), CornerRadius(barCorner, barCorner))
                drawRoundRect(hue, Offset(0f, y), Size(w * 0.68f, thinBarH), CornerRadius(barCorner, barCorner))
                drawCircle(ink, radius = thinBarH * 0.52f, center = Offset(w * 0.68f, h / 2f))
            }
            ToolVisualKind.STEP_LIST -> {
                val rowH = (h * 0.22f)
                for (i in 0 until 3) {
                    val y = h * (0.14f + i * 0.31f)
                    drawCircle(if (i < 2) hue else well, radius = rowH * 0.42f, center = Offset(rowH * 0.5f, y + rowH * 0.5f))
                    drawRoundRect(
                        color = if (i < 2) ink else well,
                        topLeft = Offset(rowH * 1.4f, y),
                        size = Size(w * (0.78f - i * 0.14f), rowH),
                        cornerRadius = CornerRadius(barCorner, barCorner)
                    )
                }
            }
            ToolVisualKind.STACKED_FOLDERS -> {
                drawRoundRect(well, Offset(w * 0.14f, h * 0.12f), Size(w * 0.72f, h * 0.68f), CornerRadius(barCorner, barCorner))
                drawRoundRect(hue, Offset(w * 0.06f, h * 0.28f), Size(w * 0.80f, h * 0.62f), CornerRadius(barCorner, barCorner))
                drawRoundRect(ink, Offset(w * 0.06f, h * 0.22f), Size(w * 0.34f, h * 0.18f), CornerRadius(barCorner, barCorner))
            }
            ToolVisualKind.APP_STACK, ToolVisualKind.SHAPE_ROW -> {
                val r = (h * 0.34f)
                val colorsList = listOf(hue, ink, well)
                colorsList.forEachIndexed { idx, col ->
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(idx * r * 1.45f, (h - r * 2f) / 2f),
                        size = Size(r * 2f, r * 2f),
                        cornerRadius = CornerRadius(r * 0.55f, r * 0.55f)
                    )
                }
            }
            ToolVisualKind.BATTERY_CELL -> {
                val cellW = w * 0.76f
                val cellH = h * 0.68f
                val y = (h - cellH) / 2f
                drawRoundRect(well, Offset(0f, y), Size(cellW, cellH), CornerRadius(barCorner * 2f, barCorner * 2f))
                drawRoundRect(hue, Offset(0f, y), Size(cellW * 0.78f, cellH), CornerRadius(barCorner * 2f, barCorner * 2f))
                drawRoundRect(ink, Offset(cellW + strokePx, h * 0.34f), Size(w * 0.06f, h * 0.32f), CornerRadius(barCorner, barCorner))
            }
            ToolVisualKind.GRID_BARS, ToolVisualKind.CHANNEL_BARS -> {
                val heights = floatArrayOf(0.45f, 0.82f, 0.32f, 0.92f, 0.56f, 0.40f)
                val gap = sizes.segBarGap.toPx() * 2f
                val barW = ((w - gap * (heights.size - 1)) / heights.size).coerceAtLeast(strokePx)
                heights.forEachIndexed { i, frac ->
                    val bh = h * frac
                    val col = if (i == 3) hue else ink
                    drawRoundRect(col, Offset(i * (barW + gap), h - bh), Size(barW, bh), CornerRadius(barCorner, barCorner))
                }
            }
            ToolVisualKind.DIAL_ARC -> {
                val r = (h * 0.44f)
                val cx = r + strokePx
                val cy = h / 2f
                drawCircle(well, radius = r, center = Offset(cx, cy), style = Stroke(width = strokePx * 1.5f))
                drawLine(hue, Offset(cx, cy), Offset(cx + r * 0.65f, cy - r * 0.55f), strokeWidth = strokePx * 1.8f, cap = StrokeCap.Round)
                drawRoundRect(ink, Offset(cx * 2.4f, h * 0.35f), Size(w - cx * 2.6f, h * 0.30f), CornerRadius(barCorner, barCorner))
            }
            ToolVisualKind.BUBBLE_LEVEL -> {
                val tubeH = h * 0.54f
                val y = (h - tubeH) / 2f
                drawRoundRect(well, Offset(0f, y), Size(w, tubeH), CornerRadius(tubeH / 2f, tubeH / 2f))
                drawCircle(hue, radius = tubeH * 0.38f, center = Offset(w * 0.52f, h / 2f))
                drawLine(ink, Offset(w * 0.42f, y), Offset(w * 0.42f, y + tubeH), strokeWidth = strokePx)
                drawLine(ink, Offset(w * 0.62f, y), Offset(w * 0.62f, y + tubeH), strokeWidth = strokePx)
            }
            ToolVisualKind.LUX_SCALE -> {
                val steps = 5
                val gap = sizes.segBarGap.toPx() * 1.5f
                val segW = (w - gap * (steps - 1)) / steps
                for (i in 0 until steps) {
                    val col = if (i <= 2) hue else well
                    drawRoundRect(col, Offset(i * (segW + gap), (h - thinBarH) / 2f), Size(segW, thinBarH), CornerRadius(barCorner, barCorner))
                }
            }
            ToolVisualKind.ALTITUDE_TREND -> {
                val ys = floatArrayOf(0.78f, 0.72f, 0.58f, 0.46f, 0.32f, 0.22f)
                val step = w / (ys.size - 1)
                for (i in 0 until ys.lastIndex) {
                    drawLine(hue, Offset(i * step, h * ys[i]), Offset((i + 1) * step, h * ys[i + 1]), strokeWidth = strokePx * 1.6f, cap = StrokeCap.Round)
                }
                drawCircle(ink, radius = strokePx * 2f, center = Offset(w - strokePx * 2f, h * ys.last()))
            }
            ToolVisualKind.PING_DOTS -> {
                val msWidths = floatArrayOf(0.32f, 0.52f, 0.24f)
                msWidths.forEachIndexed { idx, frac ->
                    val y = h * (0.20f + idx * 0.30f)
                    drawCircle(hue, radius = strokePx * 1.6f, center = Offset(strokePx * 2f, y))
                    drawRoundRect(ink, Offset(strokePx * 5f, y - strokePx), Size((w - strokePx * 6f) * frac, strokePx * 2f), CornerRadius(barCorner, barCorner))
                }
            }
            ToolVisualKind.CATALOG_MATCH -> {
                for (i in 0 until 3) {
                    val y = h * (0.16f + i * 0.30f)
                    drawRoundRect(if (i == 1) hue else ink, Offset(0f, y), Size(w * 0.42f, h * 0.18f), CornerRadius(barCorner, barCorner))
                    drawRoundRect(well, Offset(w * 0.48f, y), Size(w * 0.46f, h * 0.18f), CornerRadius(barCorner, barCorner))
                }
            }
            ToolVisualKind.REPORT_CARD -> {
                drawRoundRect(well, Offset(0f, h * 0.10f), Size(w * 0.64f, h * 0.80f), CornerRadius(barCorner, barCorner))
                drawRoundRect(hue, Offset(w * 0.72f, h * 0.16f), Size(w * 0.26f, h * 0.68f), CornerRadius(barCorner * 2f, barCorner * 2f))
                drawRoundRect(ink, Offset(w * 0.08f, h * 0.32f), Size(w * 0.44f, strokePx * 1.5f), CornerRadius(barCorner, barCorner))
                drawRoundRect(ink, Offset(w * 0.08f, h * 0.58f), Size(w * 0.32f, strokePx * 1.5f), CornerRadius(barCorner, barCorner))
            }
            ToolVisualKind.USAGE_SPLIT -> {
                val y = (h - thinBarH * 1.2f) / 2f
                val bh = thinBarH * 1.2f
                drawRoundRect(hue, Offset(0f, y), Size(w * 0.62f, bh), CornerRadius(barCorner, barCorner))
                drawRoundRect(ink, Offset(w * 0.66f, y), Size(w * 0.34f, bh), CornerRadius(barCorner, barCorner))
            }
            ToolVisualKind.STORAGE_MAP -> {
                drawRoundRect(hue, Offset(0f, h * 0.12f), Size(w * 0.52f, h * 0.76f), CornerRadius(barCorner, barCorner))
                drawRoundRect(ink, Offset(w * 0.56f, h * 0.12f), Size(w * 0.44f, h * 0.36f), CornerRadius(barCorner, barCorner))
                drawRoundRect(well, Offset(w * 0.56f, h * 0.54f), Size(w * 0.44f, h * 0.34f), CornerRadius(barCorner, barCorner))
            }
            ToolVisualKind.SYSTEM_DIAL -> {
                val r = h * 0.42f
                drawCircle(hue, radius = r, center = Offset(r + strokePx, h / 2f))
                drawCircle(ink, radius = r * 0.44f, center = Offset(r + strokePx, h / 2f))
                drawRoundRect(ink, Offset(r * 2.5f, h * 0.36f), Size(w - r * 2.7f, h * 0.28f), CornerRadius(barCorner, barCorner))
            }
        }
    }
}

@Composable
fun ToolRegistryTile(
    entry: ToolEntry,
    status: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val resolvedHue = entry.hue.resolveColor()

    Panel(
        hue = null,
        testTag = testTag,
        onClick = onClick,
        contentPadding = spacing.gap,
        modifier = modifier.toolSharedBounds("tool_${entry.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShapeTile(
                    icon = entry.icon,
                    shape = entry.shape,
                    hue = resolvedHue,
                    size = sizes.shapeTileSmall,
                    contentDescription = entry.name
                )
                if (entry.isNew) {
                    LabPill(
                        text = "New",
                        hue = resolvedHue,
                        testTag = "${testTag}_new_pill"
                    )
                }
            }
            Spacer(Modifier.height(spacing.sm))
            ToolMiniVisual(
                kind = entry.visualKind,
                hue = resolvedHue
            )
            Spacer(Modifier.height(spacing.sm))
            Column {
                Text(
                    text = entry.name,
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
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
fun UtilityToolScaffold(
    title: String,
    overline: String,
    plateHue: Color,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    titleTestTag: String = "utility_plate_title",
    backTestTag: String = "utility_back_btn",
    headerAction: (@Composable () -> Unit)? = null,
    plateContent: (@Composable ColumnScope.() -> Unit)? = null,
    stickySubHeader: (@Composable () -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes

    InkLazyScaffold(
        title = title,
        overline = overline,
        plateHue = plateHue,
        collapseOnScroll = true,
        expandedTitleMaxLines = 2,
        titleTestTag = titleTestTag,
        includeDockClearance = false,
        listState = listState,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = stringResource(R.string.action_close),
                testTag = backTestTag,
                onClick = onBack
            )
        },
        headerAction = headerAction,
        plateContent = plateContent,
        stickySubHeader = stickySubHeader,
        modifier = modifier,
        content = content
    )
}

@Composable
fun UtilityLoadingPanel(
    label: String = "Sampling hardware…",
    accentColor: Color = RubidiumTheme.colors.signal,
    testTag: String = "utility_loading_panel"
) {
    val spacing = RubidiumTheme.spacing
    Panel(testTag = testTag) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            MorphLoader(hue = accentColor, label = label)
            Skeleton()
            Skeleton()
        }
    }
}

@Composable
fun UtilityUnsupportedPanel(
    sensorName: String,
    explanation: String,
    testTag: String = "utility_unsupported_panel"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        AvailabilityBanner(
            availability = LabAvailability.Unsupported,
            testTag = "${testTag}_banner"
        )
        Panel(testTag = testTag) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                ShapeTile(
                    icon = Icons.Rounded.WarningAmber,
                    shape = RubidiumShape.PENTAGON,
                    hue = colors.ink,
                    size = sizes.shapeTileSmall,
                    contentDescription = sensorName
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$sensorName unavailable",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = explanation,
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
        }
    }
}

@Composable
fun UtilityErrorPanel(
    title: String,
    message: String,
    accentColor: Color,
    onRetry: () -> Unit,
    testTag: String = "utility_error_panel"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = testTag) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShapeTile(
                icon = Icons.Rounded.WarningAmber,
                shape = RubidiumShape.BURST,
                hue = colors.danger,
                contentDescription = title
            )
            Spacer(Modifier.height(spacing.md))
            Text(
                text = title,
                style = typography.panelTitle,
                color = colors.ink
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = message,
                style = typography.body,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.gap))
            InkButton(
                text = stringResource(R.string.action_retry),
                testTag = "${testTag}_retry_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accentColor,
                icon = Icons.Rounded.Refresh,
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun UtilityPermissionExplainerPanel(
    title: String,
    reason: String,
    deniedOnce: Boolean,
    accentColor: Color,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    testTag: String = "utility_permission_panel"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(testTag = testTag) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            ShapeTile(
                icon = Icons.Rounded.LockOpen,
                shape = RubidiumShape.COOKIE_9,
                hue = accentColor,
                size = sizes.shapeTileSmall,
                contentDescription = title
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    SignalDot(color = colors.warn)
                    Text(
                        text = if (deniedOnce) "Needs access · $title" else title,
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = reason,
                    style = typography.body,
                    color = colors.muted
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = if (deniedOnce) "Grant access" else "Continue & allow",
            testTag = "${testTag}_grant_btn",
            variant = InkButtonVariant.SIGNAL,
            hue = accentColor,
            onClick = onRequestPermission,
            modifier = Modifier.fillMaxWidth()
        )
        if (deniedOnce) {
            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = "Open app settings",
                testTag = "${testTag}_settings_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun UtilityExportFooter(
    toolTitle: String,
    reportText: String,
    onShowSnackbar: (String) -> Unit,
    testTag: String = "utility_export_bar"
) {
    val context = LocalContext.current
    ExportBar(
        testTag = testTag,
        onCopySection = {
            copyLabTextToClipboard(
                context = context,
                label = toolTitle,
                value = reportText,
                isSensitive = false
            )
            onShowSnackbar("Copied $toolTitle reading")
        },
        onShare = {
            copyLabTextToClipboard(
                context = context,
                label = toolTitle,
                value = reportText,
                isSensitive = false
            )
            val launched = runCatching {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Rubidium · $toolTitle")
                    putExtra(Intent.EXTRA_TEXT, reportText)
                }
                context.startActivity(Intent.createChooser(intent, "Share $toolTitle"))
                true
            }.getOrDefault(false)
            onShowSnackbar(if (launched) "Sharing $toolTitle" else "Copied $toolTitle reading")
        }
    )
}

internal fun openUtilityAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

@Composable
fun rememberUtilityLifecycleSensor(
    sensorTypes: List<Int>,
    samplingPeriodUs: Int = SensorManager.SENSOR_DELAY_UI,
    enabled: Boolean = true,
    onAccuracyChanged: (Sensor?, Int) -> Unit = { _, _ -> },
    onSensorEvent: (SensorEvent) -> Unit
): Sensor? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestEventCallback by rememberUpdatedState(onSensorEvent)
    val latestAccuracyCallback by rememberUpdatedState(onAccuracyChanged)

    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    val resolvedSensors = remember(sensorManager, sensorTypes) {
        sensorTypes.mapNotNull { type -> sensorManager?.getDefaultSensor(type) }
    }
    val primarySensor = resolvedSensors.firstOrNull()

    DisposableEffect(sensorManager, resolvedSensors, lifecycleOwner, samplingPeriodUs, enabled) {
        if (sensorManager == null || resolvedSensors.isEmpty() || !enabled) {
            return@DisposableEffect onDispose {}
        }
        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event != null) latestEventCallback(event)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                latestAccuracyCallback(sensor, accuracy)
            }
        }

        fun registerIfNeeded() {
            if (!registered) {
                resolvedSensors.forEach { s ->
                    sensorManager.registerListener(listener, s, samplingPeriodUs)
                }
                registered = true
            }
        }

        fun unregisterIfNeeded() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            registerIfNeeded()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> registerIfNeeded()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregisterIfNeeded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterIfNeeded()
        }
    }

    return primarySensor
}
