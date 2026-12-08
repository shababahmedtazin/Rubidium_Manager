package com.shabab.rubidium.ui.usedphone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.battery.monitor.MonitorPrefs
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.PlateAction
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.delay

@Composable
fun BatteryMonitorSettingsScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    batteryMonitorEnabled: Boolean = false,
    viewModel: BatteryMonitorSettingsViewModel
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val density = LocalDensity.current
    val haptic = rememberInstrumentHaptic()
    val accent = colors.hardwareHue

    var screenState by remember { mutableStateOf<ResourceState<Unit>>(ResourceState.Loading) }
    var loadAttempt by remember { mutableStateOf(0) }
    LaunchedEffect(loadAttempt) {
        screenState = ResourceState.Loading
        delay(160)
        screenState = ResourceState.Success(Unit)
    }

    // W9.2 — the settings are persisted MonitorPrefs (ViewModel); the
    // local config below is only the drag-in-progress scratch state,
    // initialised once from the stored prefs and persisted on every
    // settled change. The preview model is the exact MonitorFormatter
    // output the service posts.
    val prefs by viewModel.monitorPrefs.collectAsStateWithLifecycle()
    val previewModel by viewModel.previewModel.collectAsStateWithLifecycle()
    val needsPermission by viewModel.needsPermission.collectAsStateWithLifecycle()
    val notificationGranted by viewModel.notificationGranted.collectAsStateWithLifecycle()
    val batteryOptimizationIgnored by viewModel.batteryOptimizationIgnored.collectAsStateWithLifecycle()

    var config by remember { mutableStateOf<BatteryMonitorConfig?>(null) }
    LaunchedEffect(prefs) {
        if (config == null) config = prefs.toBatteryMonitorConfig()
    }
    val cfg = config ?: prefs.toBatteryMonitorConfig()

    // Returning from Settings (permission / battery optimization) must
    // refresh both statuses — the user may have granted while away.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionStatus()
                viewModel.refreshBatteryOptimizationStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var explainerAcknowledged by rememberSaveable { mutableStateOf(false) }
    var showExplainerSheet by rememberSaveable { mutableStateOf(false) }

    var draggingMetric by remember { mutableStateOf<BatteryMonitorMetric?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var rowHeights by remember { mutableStateOf<Map<BatteryMonitorMetric, Int>>(emptyMap()) }
    val defaultRowHeightPx = remember(density) { with(density) { 68.dp.toPx() } }

    val intervalOptions = remember { BatteryMonitorInterval.entries.map { it to it.label } }
    val iconOptions = remember { StatusBarIconChoice.entries.map { it to it.label } }

    BackHandler(enabled = showExplainerSheet) {
        showExplainerSheet = false
    }

    InkLazyScaffold(
        title = "Battery Monitor",
        overline = "Notification & shade layout",
        plateHue = accent,
        titleTestTag = "battery_monitor_settings_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "battery_monitor_back_btn",
                onClick = onBack
            )
        },
        plateActions = listOf(
            PlateAction(
                icon = Icons.Rounded.Info,
                contentDescription = "Notification permission explainer",
                testTag = "battery_monitor_explainer_btn",
                onClick = { showExplainerSheet = true }
            )
        ),
        modifier = modifier
    ) {
        if (screenState !is ResourceState.Success) {
            item(key = "battery_monitor_state") {
                StateContainer(
                    state = screenState,
                    onRetry = { loadAttempt += 1 },
                    accentColor = accent
                ) {}
            }
        } else {
            // Notification permission explainer shown first before configuring or enabling
            if (!explainerAcknowledged) {
                item(key = "notification_permission_explainer_first") {
                    NotificationExplainerCard(
                        permissionGranted = notificationGranted,
                        accent = accent,
                        onOpenNotificationSettings = {
                            explainerAcknowledged = true
                            openAppNotificationSettings(context, onShowSnackbar)
                        },
                        onContinuePreview = {
                            explainerAcknowledged = true
                            onShowSnackbar("Preview ready")
                        }
                    )
                }
            }

            // W9.2 — shown after the user tried to enable the monitor
            // without the notification permission: the switch stays off
            // until they allow it.
            if (needsPermission) {
                item(key = "monitor_needs_permission_banner") {
                    Panel(testTag = "monitor_needs_permission_banner") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Text(
                                text = "Notification permission is off",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "The monitor can't post its notification until you allow notifications. In-app battery stats still work.",
                                style = typography.label,
                                color = colors.muted
                            )
                            InkButton(
                                text = "Open notification settings",
                                testTag = "monitor_needs_permission_open_settings_btn",
                                variant = InkButtonVariant.SIGNAL,
                                hue = accent,
                                onClick = {
                                    viewModel.dismissNeedsPermission()
                                    openAppNotificationSettings(context, onShowSnackbar)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Master switch
            item(key = "monitor_master_switch_panel") {
                Panel(testTag = "monitor_master_panel") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = "Show battery monitor notification",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Text(
                                text = "Posts an ongoing notification and records battery samples for drain stats.",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        InkSwitch(
                            checked = batteryMonitorEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && !explainerAcknowledged) {
                                    showExplainerSheet = true
                                } else {
                                    // W9.2: the ViewModel gates on
                                    // POST_NOTIFICATIONS first — denied
                                    // keeps the switch off + shows the
                                    // banner above.
                                    viewModel.onMasterToggle(enabled)
                                }
                            },
                            onColor = accent,
                            testTag = "monitor_master_switch",
                            contentDescription = "Show battery monitor notification"
                        )
                    }
                }
            }

            // Live notification preview (collapsed 1-line + expanded rows)
            // — the exact MonitorFormatter output the service posts.
            item(key = "monitor_notification_preview") {
                NotificationPreview(
                    config = cfg.copy(showNotification = batteryMonitorEnabled),
                    model = previewModel,
                    accent = accent
                )
            }

            // Android 14+ swipe-away note
            item(key = "monitor_android14_note") {
                Panel(
                    hue = colors.well,
                    contentPadding = spacing.gap,
                    testTag = "monitor_android14_note_panel"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.Top
                    ) {
                        SignalDot(
                            color = accent,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            text = "On Android 14 and newer, users can swipe this notification away even when marked ongoing. Rubidium will avoid re-posting it unexpectedly until your next interval or app launch.",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                }
            }

            // Content Switches (10 metrics)
            item(key = "monitor_content_switches") {
                Panel(testTag = "monitor_content_switches_panel") {
                    SectionHeader(
                        title = "Notification content",
                        actionLabel = "${cfg.enabledMetrics.size} active",
                        actionColor = accent
                    )
                    Spacer(Modifier.height(spacing.md))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        BatteryMonitorMetric.entries.forEach { metric ->
                            val isChecked = metric in cfg.enabledMetrics
                            MonitorToggleRow(
                                title = metric.label,
                                subtitle = metric.sampleExpandedValue,
                                checked = isChecked,
                                accent = accent,
                                testTag = "monitor_switch_${metric.key}",
                                onCheckedChange = { next ->
                                    val updated = if (next) {
                                        cfg.enabledMetrics + metric
                                    } else {
                                        cfg.enabledMetrics - metric
                                    }
                                    config = cfg.copy(enabledMetrics = updated)
                                    viewModel.setEnabledMetrics(updated)
                                }
                            )
                        }
                    }
                }
            }

            if (cfg.enabledMetrics.isEmpty()) {
                item(key = "monitor_empty_metrics_notice") {
                    EmptyState(
                        title = "All content switches off",
                        subtitle = "Turn on at least one metric above to populate the compact line and expanded notification.",
                        accentColor = accent,
                        actionLabel = "Restore defaults",
                        onAction = {
                            val defaults = setOf(
                                BatteryMonitorMetric.ACTIVE_DRAIN,
                                BatteryMonitorMetric.IDLE_DRAIN,
                                BatteryMonitorMetric.SCREEN_ON
                            )
                            config = cfg.copy(enabledMetrics = defaults)
                            viewModel.setEnabledMetrics(defaults)
                        }
                    )
                }
            }

            // Drag-to-reorder header for compact line
            item(key = "monitor_compact_order_header") {
                SectionHeader(
                    title = "Compact line order",
                    actionLabel = "Drag handle to reorder",
                    actionColor = accent
                )
            }

            // Drag-to-reorder rows directly inside root LazyColumn (single scroll container)
            itemsIndexed(
                items = cfg.compactOrder,
                key = { _, metric -> "compact_${metric.key}" }
            ) { index, metric ->
                val isDragging = draggingMetric == metric
                val isShown = metric in cfg.enabledMetrics
                CompactOrderDragRow(
                    rank = index + 1,
                    metric = metric,
                    isShown = isShown,
                    isDragging = isDragging,
                    dragOffsetY = if (isDragging) dragOffsetY else 0f,
                    accent = accent,
                    onHeightMeasured = { h ->
                        rowHeights = rowHeights + (metric to h)
                    },
                    onDragStart = {
                        haptic(false)
                        draggingMetric = metric
                        dragOffsetY = 0f
                    },
                    onDragDelta = { deltaY ->
                        dragOffsetY += deltaY
                        var currentIdx = cfg.compactOrder.indexOf(metric)
                        if (currentIdx >= 0) {
                            var mutated = false
                            val updated = cfg.compactOrder.toMutableList()
                            while (dragOffsetY > 0f && currentIdx < updated.lastIndex) {
                                val nextKey = updated[currentIdx + 1]
                                val nextH = (rowHeights[nextKey]?.toFloat() ?: defaultRowHeightPx)
                                if (dragOffsetY > nextH * 0.55f) {
                                    val moved = updated.removeAt(currentIdx)
                                    updated.add(currentIdx + 1, moved)
                                    dragOffsetY -= nextH
                                    currentIdx++
                                    mutated = true
                                    haptic(false)
                                } else {
                                    break
                                }
                            }
                            while (dragOffsetY < 0f && currentIdx > 0) {
                                val prevKey = updated[currentIdx - 1]
                                val prevH = (rowHeights[prevKey]?.toFloat() ?: defaultRowHeightPx)
                                if (dragOffsetY < -prevH * 0.55f) {
                                    val moved = updated.removeAt(currentIdx)
                                    updated.add(currentIdx - 1, moved)
                                    dragOffsetY += prevH
                                    currentIdx--
                                    mutated = true
                                    haptic(false)
                                } else {
                                    break
                                }
                            }
                            if (mutated) {
                                // Drag steps stay local (no DataStore
                                // write per pixel); the order persists
                                // on drag finish below.
                                config = cfg.copy(compactOrder = updated)
                            }
                        }
                    },
                    onDragFinish = {
                        draggingMetric = null
                        dragOffsetY = 0f
                        config?.let { viewModel.setCompactOrder(it.compactOrder) }
                    }
                )
            }

            // Update interval & Status bar icon choice
            item(key = "monitor_interval_and_icon") {
                Panel(testTag = "monitor_interval_icon_panel") {
                    SectionHeader(
                        title = "Update interval",
                        actionLabel = cfg.updateInterval.label,
                        actionColor = accent
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Segmented(
                        options = intervalOptions,
                        selected = cfg.updateInterval,
                        onSelect = {
                            config = cfg.copy(updateInterval = it)
                            viewModel.setInterval(it)
                        },
                        testTagPrefix = "monitor_interval"
                    )

                    Spacer(Modifier.height(spacing.gap))

                    SectionHeader(
                        title = "Status bar icon",
                        actionLabel = cfg.statusBarIcon.previewBadge,
                        actionColor = accent
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Segmented(
                        options = iconOptions,
                        selected = cfg.statusBarIcon,
                        onSelect = {
                            config = cfg.copy(statusBarIcon = it)
                            viewModel.setStatusBarIcon(it)
                        },
                        testTagPrefix = "monitor_status_icon"
                    )
                }
            }

            // Behavior switches + Battery optimization settings button
            item(key = "monitor_behavior_and_system") {
                Panel(testTag = "monitor_behavior_panel") {
                    SectionHeader(
                        title = "Visibility & reliability",
                        actionColor = accent
                    )
                    Spacer(Modifier.height(spacing.md))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        MonitorToggleRow(
                            title = "Show on lock screen",
                            subtitle = "Display live battery status while the device is locked",
                            checked = cfg.showOnLockScreen,
                            accent = accent,
                            testTag = "monitor_switch_lock_screen",
                            onCheckedChange = {
                                config = cfg.copy(showOnLockScreen = it)
                                viewModel.setShowOnLock(it)
                            }
                        )
                        MonitorToggleRow(
                            title = "Start on boot",
                            subtitle = "Resume battery monitor automatically after restart",
                            checked = cfg.startOnBoot,
                            accent = accent,
                            testTag = "monitor_switch_start_boot",
                            onCheckedChange = {
                                config = cfg.copy(startOnBoot = it)
                                viewModel.setStartOnBoot(it)
                            }
                        )
                    }

                    Spacer(Modifier.height(spacing.gap))

                    InkButton(
                        text = "Battery optimization settings",
                        testTag = "monitor_battery_opt_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.BatterySaver,
                        onClick = { openBatteryOptimizationSettings(context, onShowSnackbar) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // W9.2 — live status: whether Android is ignoring
                    // battery optimizations for this app (no new
                    // permission; refreshed on resume).
                    batteryOptimizationIgnored?.let { ignored ->
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = if (ignored) {
                                "Battery optimization: Off — the monitor can run unrestricted"
                            } else {
                                "Battery optimization: On — Android may pause the monitor while idle"
                            },
                            style = typography.label,
                            color = colors.muted,
                            modifier = Modifier.testTag("monitor_battery_opt_status")
                        )
                    }
                }
            }
        }
    }

    if (showExplainerSheet) {
        Sheet(
            onDismiss = { showExplainerSheet = false },
            title = "Notification permission",
            subtitle = "Explainer before enabling live monitor",
            accentColor = accent
        ) {
            NotificationExplainerBody(
                permissionGranted = notificationGranted,
                accent = accent,
                onOpenNotificationSettings = {
                    // W9.2: the sheet explains; it never enables the
                    // monitor by itself (the master switch does that,
                    // gated on the permission). Opening Settings and
                    // returning re-checks the permission on resume.
                    explainerAcknowledged = true
                    showExplainerSheet = false
                    openAppNotificationSettings(context, onShowSnackbar)
                },
                onContinuePreview = {
                    explainerAcknowledged = true
                    showExplainerSheet = false
                    onShowSnackbar("Preview ready")
                }
            )
        }
    }
}

@Composable
private fun NotificationExplainerCard(
    permissionGranted: Boolean,
    accent: Color,
    onOpenNotificationSettings: () -> Unit,
    onContinuePreview: () -> Unit
) {
    Panel(testTag = "notification_permission_explainer_card") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacingTokenGap())
        ) {
            ShapeTile(
                icon = Icons.Rounded.NotificationsActive,
                shape = RubidiumShape.SUNNY,
                hue = accent,
                contentDescription = null
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notification permission",
                    style = RubidiumTheme.typography.panelTitle,
                    color = RubidiumTheme.colors.ink
                )
                Text(
                    text = if (permissionGranted) {
                        "Already allowed on this device"
                    } else {
                        "Required on Android 13+ before posting alerts"
                    },
                    style = RubidiumTheme.typography.label,
                    color = RubidiumTheme.colors.muted
                )
            }
        }
        Spacer(Modifier.height(RubidiumTheme.spacing.md))
        NotificationExplainerBody(
            permissionGranted = permissionGranted,
            accent = accent,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onContinuePreview = onContinuePreview
        )
    }
}

@Composable
private fun spacingTokenGap() = RubidiumTheme.spacing.md

@Composable
private fun NotificationExplainerBody(
    permissionGranted: Boolean,
    accent: Color,
    onOpenNotificationSettings: () -> Unit,
    onContinuePreview: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Text(
            text = "Rubidium uses a single notification slot to display live drain rates, screen-on time, and status bar metrics on-device.",
            style = typography.body,
            color = colors.ink
        )
        Text(
            text = "• Works without it: in-app stats and this live preview still work anytime.\n• Never sent off-device: no ads, tracking, or background uploads.",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Continue preview",
                testTag = "explainer_continue_preview_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onContinuePreview,
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = if (permissionGranted) "App settings" else "Allow in Settings",
                testTag = "explainer_open_settings_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                onClick = onOpenNotificationSettings,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MonitorToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = typography.panelTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = typography.label,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        InkSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            onColor = accent,
            testTag = testTag,
            contentDescription = title
        )
    }
}

@Composable
private fun CompactOrderDragRow(
    rank: Int,
    metric: BatteryMonitorMetric,
    isShown: Boolean,
    isDragging: Boolean,
    dragOffsetY: Float,
    accent: Color,
    onHeightMeasured: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragFinish: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(
        modifier = Modifier
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer { translationY = dragOffsetY }
            .onSizeChanged { onHeightMeasured(it.height) },
        hue = if (isDragging) colors.surfaceTonal else null,
        contentPadding = spacing.md,
        testTag = "compact_order_row_${metric.key}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(sizes.minTouchTarget)
                    .semantics { contentDescription = "Drag to reorder ${metric.label}" }
                    .testTag("compact_order_drag_${metric.key}")
                    .pointerInput(metric) {
                        detectVerticalDragGestures(
                            onDragStart = { onDragStart() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount)
                            },
                            onDragEnd = { onDragFinish() },
                            onDragCancel = { onDragFinish() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = null,
                    tint = if (isDragging) accent else colors.muted
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$rank. ${metric.label}",
                    style = typography.panelTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metric.sampleCompactValue,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            LabPill(
                text = if (isShown) "Shown" else "Hidden",
                hue = if (isShown) accent else colors.well
            )
        }
    }
}

/**
 * W9.2 — stored [MonitorPrefs] → the screen's [BatteryMonitorConfig].
 * Unknown keys are dropped; any known metric missing from the stored
 * order is appended, so the drag list is always complete.
 */
private fun MonitorPrefs.toBatteryMonitorConfig(): BatteryMonitorConfig {
    val ordered = lineOrder.mapNotNull { key ->
        BatteryMonitorMetric.entries.find { it.key == key }
    }
    val fullOrder = ordered + (BatteryMonitorMetric.entries - ordered.toSet())
    val enabled = enabledLines.mapNotNull { key ->
        BatteryMonitorMetric.entries.find { it.key == key }
    }.toSet()
    return BatteryMonitorConfig(
        showNotification = true,
        enabledMetrics = enabled,
        compactOrder = fullOrder,
        updateInterval = when (intervalSec) {
            30 -> BatteryMonitorInterval.SEC_30
            300 -> BatteryMonitorInterval.MIN_5
            else -> BatteryMonitorInterval.MIN_1
        },
        statusBarIcon = runCatching { StatusBarIconChoice.valueOf(iconMode.name) }
            .getOrDefault(StatusBarIconChoice.LEVEL),
        showOnLockScreen = showOnLock,
        startOnBoot = startOnBoot
    )
}

private fun openAppNotificationSettings(
    context: Context,
    onShowSnackbar: (String) -> Unit
) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.recoverCatching {
        context.startActivity(fallback)
    }.onFailure {
        onShowSnackbar("Notification settings unavailable on this device")
    }
}

private fun openBatteryOptimizationSettings(
    context: Context,
    onShowSnackbar: (String) -> Unit
) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.recoverCatching {
        context.startActivity(fallback)
    }.onFailure {
        onShowSnackbar("Battery optimization settings unavailable on this device")
    }
}
