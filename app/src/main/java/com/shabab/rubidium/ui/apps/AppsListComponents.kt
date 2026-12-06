package com.shabab.rubidium.ui.apps

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppSortField
import com.shabab.rubidium.data.model.SortDirection
import com.shabab.rubidium.data.real.apps.AppFilters
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppsSortSheet(
    sortField: AppSortField,
    sortDirection: SortDirection,
    accentColor: Color,
    onSelectSort: (AppSortField, SortDirection) -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = RubidiumTheme.spacing

    Sheet(
        onDismiss = onDismiss,
        title = "Sort Apps",
        subtitle = "Order installed and system packages",
        accentColor = accentColor
    ) {
        val dirOptions = remember {
            SortDirection.entries.map { it to it.label }
        }
        Segmented(
            options = dirOptions,
            selected = sortDirection,
            onSelect = { dir -> onSelectSort(sortField, dir) },
            testTagPrefix = "apps_sort_dir"
        )
        Spacer(Modifier.height(spacing.gap))
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            AppSortField.entries.forEach { field ->
                val isSelected = field == sortField
                ListRow(
                    title = field.label,
                    subtitle = if (isSelected) "Active sort field" else null,
                    selected = isSelected,
                    hue = accentColor,
                    onClick = { onSelectSort(field, sortDirection) },
                    testTag = "apps_sort_${field.name.lowercase()}",
                    trailingContent = if (isSelected) {
                        { SignalDot(color = accentColor) }
                    } else null
                )
            }
        }
    }
}

/**
 * W7.1 — real app icon, loaded lazily per visible row. The bitmap is
 * fetched on IO once per package and falls back to the placeholder
 * squircle when there is no icon (or the load fails).
 */
@Composable
internal fun AppRealIcon(
    app: AppRecord,
    loadIcon: suspend (String) -> Bitmap?,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(app.packageName) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(app.packageName) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { loadIcon(app.packageName) }.getOrNull()
        }
    }
    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = null,
            modifier = modifier
                .size(RubidiumTheme.sizes.fileThumbnailSize)
                .clip(RoundedCornerShape(RubidiumTheme.radii.inner))
        )
    } else {
        AppSquircleIcon(
            name = app.name,
            hueIndex = app.hueIndex,
            modifier = modifier
        )
    }
}

@Composable
internal fun AppSwipeableRow(
    app: AppRecord,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSwipeLaunch: () -> Unit,
    onSwipeUninstall: () -> Unit,
    /** W7.1 — when null the row keeps the placeholder squircle icon. */
    loadIcon: (suspend (String) -> Bitmap?)? = null,
    /** W7.1 — without usage access sizes are APK-only; the row says so. */
    showApkOnlyLabel: Boolean = false
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val triggerHaptic = rememberInstrumentHaptic()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val thresholdPx = with(density) { sizes.swipeActionThreshold.toPx() }
    val offsetX = remember(app.packageName) { Animatable(0f) }

    val dragState = rememberDraggableState { delta ->
        if (!selectionMode) {
            scope.launch {
                val target = (offsetX.value + delta).coerceIn(-thresholdPx * 1.4f, thresholdPx * 1.4f)
                offsetX.snapTo(target)
            }
        }
    }

    val rowShape = RoundedCornerShape(radii.panel)
    val rowBg = if (selected) colors.surface else colors.paper

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
    ) {
        if (offsetX.value != 0f) {
            val isLaunch = offsetX.value > 0f
            val bgColor = if (isLaunch) colors.signal else colors.hardwareHue
            val fgColor = if (isLaunch) colors.onSignal else colors.onHue(bgColor)

            Row(
                modifier = Modifier
                    .matchParentSize()
                    .background(bgColor, rowShape)
                    .padding(horizontal = spacing.cardPadding),
                horizontalArrangement = if (isLaunch) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLaunch) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = "Launch",
                        tint = fgColor,
                        modifier = Modifier.size(sizes.iconSize)
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "Launch",
                        style = typography.panelTitle,
                        color = fgColor
                    )
                } else {
                    Text(
                        text = stringResource(R.string.apps_uninstall),
                        style = typography.panelTitle,
                        color = fgColor
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.apps_uninstall),
                        tint = fgColor,
                        modifier = Modifier.size(sizes.iconSize)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.listRowMinHeight)
                .graphicsLayer { translationX = offsetX.value }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = !selectionMode,
                    onDragStopped = {
                        val current = offsetX.value
                        when {
                            current >= thresholdPx -> {
                                triggerHaptic(false)
                                onSwipeLaunch()
                            }
                            current <= -thresholdPx -> {
                                triggerHaptic(true)
                                onSwipeUninstall()
                            }
                        }
                        offsetX.animateTo(0f, motion.expressiveSpring())
                    }
                )
                .appSharedContainer("app_card_${app.packageName}")
                .clip(rowShape)
                .background(rowBg, rowShape)
                .inkPressable(
                    testTag = "app_row_${app.packageName}",
                    onLongClick = onLongClick,
                    onClick = onClick
                )
                .padding(horizontal = spacing.sm, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (loadIcon != null) {
                AppRealIcon(
                    app = app,
                    loadIcon = loadIcon,
                    modifier = Modifier.appSharedElement("app_icon_${app.packageName}")
                )
            } else {
                AppSquircleIcon(
                    name = app.name,
                    hueIndex = app.hueIndex,
                    modifier = Modifier.appSharedElement("app_icon_${app.packageName}")
                )
            }
            Spacer(Modifier.width(spacing.gap))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = app.name,
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Spacer(Modifier.width(spacing.sm))
                        val minIconContrast = if (colors.isHighContrast) 4.5f else 3.0f
                        val checkTint = if (wcagContrastRatio(colors.appsHue, rowBg) >= minIconContrast) {
                            colors.appsHue
                        } else {
                            colors.ink
                        }
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = checkTint,
                            modifier = Modifier.size(sizes.iconSm)
                        )
                    } else {
                        Spacer(Modifier.width(spacing.sm))
                        // W7.1 — without usage access only the APK size is
                        // known; the row labels it instead of implying a
                        // full app size.
                        val sizeText = if (showApkOnlyLabel &&
                            app.dataSizeBytes == 0L && app.cacheSizeBytes == 0L
                        ) {
                            "APK ${Formatters.formatBytes(app.apkSizeBytes)}"
                        } else {
                            Formatters.formatBytes(app.totalSizeBytes)
                        }
                        Text(
                            text = sizeText,
                            style = typography.label,
                            color = colors.ink,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = app.packageName,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(spacing.xs))
                // W7.1 — last-used text only when UsageStats really reported
                // one (null = no record, never invented).
                val lastUsedText = AppFilters.relativeLastUsedText(
                    app.lastUsedMillis,
                    System.currentTimeMillis()
                )
                Text(
                    text = "v${app.versionName} · SDK ${app.targetSdk}" +
                        (if (app.isSystem) " · System" else "") +
                        (if (app.isDebuggable) " · Debug" else "") +
                        (if (lastUsedText != null) " · $lastUsedText" else ""),
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // W7.3 — thin two-tone battery SegBar (foreground vs
                // background-service portion), only when UsageStats really
                // reported usage today.
                if (app.foregroundMsToday > 0L || app.foregroundServiceMsToday > 0L) {
                    Spacer(Modifier.height(spacing.xs))
                    SegBar(
                        segments = listOf(
                            app.batteryForegroundFraction to colors.appsHue,
                            (1f - app.batteryForegroundFraction) to colors.hardwareHue
                        ),
                        height = sizes.miniBarHeight
                    )
                }
            }
        }
    }
}
