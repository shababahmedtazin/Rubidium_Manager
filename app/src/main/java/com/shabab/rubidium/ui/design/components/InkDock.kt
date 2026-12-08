package com.shabab.rubidium.ui.design.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.AmbientKind
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.data.model.ThemePressStyle
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.MetalRole
import com.shabab.rubidium.ui.design.ambient.atomicMetalShadow
import com.shabab.rubidium.ui.design.ambient.atomicMetalSurface
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.dockShadow
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.modifiers.tactileRaised
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

val LocalDockScrollToTopEvents = compositionLocalOf<SharedFlow<RubidiumSection>?> { null }

@Immutable
data class DockItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Dock(
    items: List<DockItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: ((String) -> Unit)? = null,
    onDoubleTapSelected: ((String) -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()
    val density = LocalDensity.current

    val dockShape = RoundedCornerShape(radii.dock)
    val indicatorShape = CircleShape
    val isMetal = effects.hasMetalGradient
    val dockOutlineColor = if (colors.controlOutline != null) colors.onDock else null
    val unselectedColor = if (colors.isHighContrast) colors.onDockMuted else colors.onDock.copy(alpha = 0.60f)

    val selectedIndex = remember(items, selectedId) {
        items.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    }

    var lastActiveTapId by remember { mutableStateOf<String?>(null) }
    var lastActiveTapAtMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(selectedId) {
        if (lastActiveTapId != selectedId) {
            lastActiveTapId = null
            lastActiveTapAtMs = 0L
        }
    }

    val leftSlotAnim = remember { Animatable(selectedIndex.toFloat()) }
    val rightSlotAnim = remember { Animatable((selectedIndex + 1).toFloat()) }
    LaunchedEffect(selectedIndex, motion.isReducedMotion) {
        val targetLeft = selectedIndex.toFloat()
        val targetRight = (selectedIndex + 1).toFloat()
        if (motion.isReducedMotion) {
            coroutineScope {
                launch {
                    leftSlotAnim.animateTo(
                        targetValue = targetLeft,
                        animationSpec = tween(durationMillis = 150)
                    )
                }
                launch {
                    rightSlotAnim.animateTo(
                        targetValue = targetRight,
                        animationSpec = tween(durationMillis = 150)
                    )
                }
            }
        } else {
            val currentCenter = (leftSlotAnim.value + rightSlotAnim.value) * 0.5f
            val targetCenter = selectedIndex + 0.5f
            val movingRight = targetCenter >= currentCenter
            val leadingSpec = spring<Float>(dampingRatio = 0.75f, stiffness = 700f)
            val trailingSpec = spring<Float>(dampingRatio = 0.85f, stiffness = 380f)
            coroutineScope {
                launch {
                    leftSlotAnim.animateTo(
                        targetValue = targetLeft,
                        animationSpec = if (movingRight) trailingSpec else leadingSpec
                    )
                }
                launch {
                    rightSlotAnim.animateTo(
                        targetValue = targetRight,
                        animationSpec = if (movingRight) leadingSpec else trailingSpec
                    )
                }
            }
        }
    }

    val honeycombGlow = effects.ambientKind == AmbientKind.HIVE && effects.glow > 0f
    val amberGlowMod = if (honeycombGlow) {
        val glowColor = colors.dockSelected.copy(alpha = 0.25f * effects.glow)
        Modifier.drawWithCache {
            val blurPx = 24.dp.toPx()
            val r = size.minDimension / 2f
            val glowPaint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = glowColor.toArgb()
                setShadowLayer(blurPx, 0f, 0f, glowColor.toArgb())
            }
            onDrawBehind {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, glowPaint)
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .height(72.dp)
            .then(
                if (isMetal) {
                    Modifier
                        .atomicMetalShadow(shape = dockShape)
                        .clip(dockShape)
                        .atomicMetalSurface(role = MetalRole.DOCK, shape = dockShape)
                } else {
                    Modifier
                        .dockShadow(radius = radii.dock, fill = colors.dock)
                        .clip(dockShape)
                        .background(colors.dock)
                }
            )
            .controlOutline(shape = dockShape, colorOverride = dockOutlineColor)
            .padding(horizontal = spacing.xs)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val slotCount = items.size.coerceAtLeast(1)
            val containerWidthPx = with(density) { maxWidth.toPx() }
            val containerHeightPx = with(density) { maxHeight.toPx() }
            val slotWidthPx = containerWidthPx / slotCount.toFloat()
            val insetPx = with(density) { 4.dp.toPx() }
            val restingCapsuleHeightDp = 56f
            val maxFlattenDp = 3f
            val minCapsuleWidthPx = (slotWidthPx - insetPx * 2f).coerceAtLeast(1f)

            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val rawLeft = leftSlotAnim.value * slotWidthPx + insetPx
                        val rawRight = rightSlotAnim.value * slotWidthPx - insetPx
                        val span = rawRight - rawLeft
                        val leftPx = if (span < minCapsuleWidthPx) {
                            ((rawLeft + rawRight) * 0.5f) - minCapsuleWidthPx * 0.5f
                        } else {
                            rawLeft
                        }
                        val extraSlots = if (motion.isReducedMotion) {
                            0f
                        } else {
                            ((rightSlotAnim.value - leftSlotAnim.value) - 1f).coerceAtLeast(0f)
                        }
                        val flattenDp = (extraSlots / 0.35f).coerceIn(0f, 1f) * maxFlattenDp
                        val capsuleHeightPx = with(density) { (restingCapsuleHeightDp - flattenDp).dp.toPx() }
                        translationX = leftPx
                        translationY = ((containerHeightPx - capsuleHeightPx) * 0.5f).coerceAtLeast(0f)
                    }
                    .layout { measurable, _ ->
                        val rawLeft = leftSlotAnim.value * slotWidthPx + insetPx
                        val rawRight = rightSlotAnim.value * slotWidthPx - insetPx
                        val wPx = (rawRight - rawLeft).coerceAtLeast(minCapsuleWidthPx).roundToInt().coerceAtLeast(1)
                        val extraSlots = if (motion.isReducedMotion) {
                            0f
                        } else {
                            ((rightSlotAnim.value - leftSlotAnim.value) - 1f).coerceAtLeast(0f)
                        }
                        val flattenDp = (extraSlots / 0.35f).coerceIn(0f, 1f) * maxFlattenDp
                        val hPx = with(density) { (restingCapsuleHeightDp - flattenDp).dp.toPx() }
                            .roundToInt()
                            .coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                        layout(wPx, hPx) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .then(amberGlowMod)
                    .clip(indicatorShape)
                    .then(
                        if (isMetal) {
                            Modifier
                                .background(colors.dockSelected, indicatorShape)
                                .atomicMetalSurface(
                                    role = MetalRole.DOCK_PILL,
                                    shape = indicatorShape,
                                    textSafe = true
                                )
                        } else {
                            Modifier.background(colors.dockSelected, indicatorShape)
                        }
                    )
                    .testTag("dock_selected_pill")
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .selectableGroup()
                    .semantics { isTraversalGroup = true },
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val isSelected = item.id == selectedId
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()

                    val pressScale by animateFloatAsState(
                        targetValue = if (isPressed && !motion.isReducedMotion) 0.97f else 1f,
                        animationSpec = if (motion.isReducedMotion) snap() else motion.expressiveSpring(),
                        label = "dock_press_${item.id}"
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (isSelected) colors.onDockSelected else unselectedColor,
                        animationSpec = if (motion.isReducedMotion) tween(150) else tween(120),
                        label = "dock_label_${item.id}"
                    )
                    val iconPopAnim = remember(item.id) { Animatable(1f) }
                    var wasSelected by remember(item.id) { mutableStateOf(isSelected) }
                    LaunchedEffect(isSelected, motion.isReducedMotion) {
                        if (!wasSelected && isSelected && !motion.isReducedMotion) {
                            iconPopAnim.animateTo(1.08f, animationSpec = tween(durationMillis = 70))
                            iconPopAnim.animateTo(1f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f))
                        } else if (!isSelected || motion.isReducedMotion) {
                            iconPopAnim.snapTo(1f)
                        }
                        wasSelected = isSelected
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
                            .minimumInteractiveComponentSize()
                            .clip(indicatorShape)
                            .testTag("dock_slot_${item.id}")
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = isSelected
                                stateDescription = if (isSelected) "Selected" else "Not selected"
                                contentDescription = "${item.label} tab"
                                traversalIndex = index.toFloat()
                            }
                            .combinedClickable(
                                interactionSource = interactionSource,
                                indication = ripple(color = colors.onDock),
                                role = Role.Tab,
                                onClickLabel = if (isSelected) "Refresh ${item.label}" else "Switch to ${item.label}",
                                onLongClickLabel = if (onLongPress != null) "Open ${item.label} quick actions" else null,
                                onLongClick = if (onLongPress != null) {
                                    {
                                        triggerHaptic(true)
                                        onLongPress(item.id)
                                    }
                                } else null,
                                onClick = {
                                    triggerHaptic(false)
                                    val nowMs = SystemClock.uptimeMillis()
                                    if (isSelected) {
                                        if (lastActiveTapId == item.id && (nowMs - lastActiveTapAtMs) <= 400L) {
                                            lastActiveTapId = null
                                            lastActiveTapAtMs = 0L
                                            onDoubleTapSelected?.invoke(item.id)
                                        } else {
                                            lastActiveTapId = item.id
                                            lastActiveTapAtMs = nowMs
                                        }
                                    } else {
                                        lastActiveTapId = null
                                        lastActiveTapAtMs = 0L
                                        onSelect(item.id)
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = pressScale
                                    scaleY = pressScale
                                }
                                .padding(horizontal = spacing.xs),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    val pop = iconPopAnim.value
                                    scaleX = pop
                                    scaleY = pop
                                },
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = isSelected,
                                    transitionSpec = {
                                        val duration = if (motion.isReducedMotion) 150 else 120
                                        val spec = tween<Float>(durationMillis = duration)
                                        fadeIn(animationSpec = spec) togetherWith fadeOut(animationSpec = spec)
                                    },
                                    label = "dock_icon_crossfade_${item.id}"
                                ) { targetSelected ->
                                    Icon(
                                        imageVector = if (targetSelected) item.selectedIcon else item.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp),
                                        tint = if (targetSelected) colors.onDockSelected else unselectedColor
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                style = typography.label.copy(fontSize = 12.sp, lineHeight = 14.sp),
                                color = labelColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchOrb(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "dock_search_orb",
    icon: ImageVector = Icons.Rounded.Search,
    contentDescription: String = "Search tools & actions"
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()
    val density = LocalDensity.current

    val isHardShift = effects.pressStyle == ThemePressStyle.HARD_SHIFT
    val shiftPx = with(density) { sizes.hardShiftOffset.toPx() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!isHardShift && isPressed) motion.pressScale else 1f,
        animationSpec = motion.expressiveSpring(),
        label = "search_orb_scale"
    )

    val orbOutlineColor = if (colors.controlOutline != null) colors.onDock else null
    val isMetal = effects.hasMetalGradient

    Box(
        modifier = modifier
            .size(sizes.searchOrbSize)
            .graphicsLayer {
                if (isHardShift && isPressed) {
                    translationX = shiftPx
                    translationY = shiftPx
                } else {
                    scaleX = scale
                    scaleY = scale
                }
            }
            .then(
                if (isMetal) {
                    Modifier
                        .atomicMetalShadow(shape = CircleShape)
                        .clip(CircleShape)
                        .atomicMetalSurface(role = MetalRole.ORB, shape = CircleShape)
                } else {
                    Modifier
                        .dockShadow(radius = radii.pill, fill = colors.dock)
                        .tactileRaised(
                            radius = radii.pill,
                            fill = colors.dock,
                            pressed = isPressed
                        )
                        .clip(CircleShape)
                }
            )
            .controlOutline(shape = CircleShape, colorOverride = orbOutlineColor)
            .testTag(testTag)
            .sizeIn(minWidth = sizes.minTouchTarget, minHeight = sizes.minTouchTarget)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false),
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = {
                    triggerHaptic(false)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onDock,
            modifier = Modifier.size(sizes.iconSize)
        )
    }
}

@Composable
fun FloatingDockBar(
    selectedSection: RubidiumSection,
    visible: Boolean,
    selectionCount: Int,
    onSelectSection: (RubidiumSection) -> Unit,
    onLongPressSection: (RubidiumSection) -> Unit,
    onSearchOrbClick: () -> Unit,
    onClearSelection: () -> Unit,
    onSelectionAction: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDoubleTapSection: ((RubidiumSection) -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val motion = RubidiumTheme.motion

    val isSelectionMode = selectionCount > 0
    val shouldShow = visible || isSelectionMode

    val dockItems = remember {
        listOf(
            DockItem(
                id = RubidiumSection.NOW.id,
                label = RubidiumSection.NOW.label,
                icon = Icons.Outlined.Home,
                selectedIcon = Icons.Rounded.Home
            ),
            DockItem(
                id = RubidiumSection.TOOLS.id,
                label = RubidiumSection.TOOLS.label,
                icon = Icons.Outlined.Build,
                selectedIcon = Icons.Rounded.Build
            ),
            DockItem(
                id = RubidiumSection.FILES.id,
                label = RubidiumSection.FILES.label,
                icon = Icons.Outlined.Folder,
                selectedIcon = Icons.Rounded.Folder
            ),
            DockItem(
                id = RubidiumSection.APPS.id,
                label = RubidiumSection.APPS.label,
                icon = Icons.Outlined.Apps,
                selectedIcon = Icons.Rounded.Apps
            )
        )
    }

    AnimatedVisibility(
        visible = shouldShow,
        enter = slideInVertically(
            animationSpec = tween(motion.transitionDurationMs, easing = motion.emphasizedEasing)
        ) { it } + fadeIn(tween(motion.transitionDurationMs)),
        exit = slideOutVertically(
            animationSpec = tween(motion.transitionDurationMs, easing = motion.emphasizedEasing)
        ) { it } + fadeOut(tween(motion.transitionDurationMs)),
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(spacing.dockMargin)
    ) {
        AnimatedContent(
            targetState = isSelectionMode,
            transitionSpec = {
                fadeIn(tween(motion.transitionDurationMs)) togetherWith
                    fadeOut(tween(motion.transitionDurationMs))
            },
            label = "dock_vs_action_capsule"
        ) { selecting ->
            if (selecting) {
                SelectionActionCapsule(
                    count = selectionCount,
                    onClear = onClearSelection,
                    onArchive = { onSelectionAction("Archived $selectionCount items") },
                    onDelete = { onSelectionAction("Moved $selectionCount items to trash") }
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { isTraversalGroup = true },
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Dock(
                        items = dockItems,
                        selectedId = selectedSection.id,
                        onSelect = { id ->
                            RubidiumSection.entries.firstOrNull { it.id == id }?.let(onSelectSection)
                        },
                        onLongPress = { id ->
                            RubidiumSection.entries.firstOrNull { it.id == id }?.let(onLongPressSection)
                        },
                        onDoubleTapSelected = if (onDoubleTapSection != null) {
                            { id ->
                                RubidiumSection.entries.firstOrNull { it.id == id }?.let(onDoubleTapSection)
                            }
                        } else null,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { traversalIndex = 0f }
                    )
                    SearchOrb(
                        onClick = onSearchOrbClick,
                        modifier = Modifier.semantics { traversalIndex = 1f }
                    )
                }
            }
        }
    }
}

@Composable
fun ActionCapsule(
    modifier: Modifier = Modifier,
    radius: Dp = RubidiumTheme.radii.dock,
    containerColor: Color = RubidiumTheme.colors.dock,
    contentPadding: Dp = RubidiumTheme.spacing.gap,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val shape = RoundedCornerShape(radius)
    val contentColor = if (containerColor == colors.dock) colors.onDock else colors.onColor(containerColor)

    val capsuleOutlineColor = if (colors.controlOutline != null) contentColor else null

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides contentColor,
        LocalContainerColor provides containerColor
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .dockShadow(radius = radius, fill = containerColor)
                .clip(shape)
                .background(containerColor, shape)
                .controlOutline(shape = shape, colorOverride = capsuleOutlineColor)
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
private fun SelectionActionCapsule(
    count: Int,
    onClear: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val capsuleAccent = if (wcagContrastRatio(colors.signal, colors.dock) >= 2.2f) {
        colors.signal
    } else {
        colors.dockSelected
    }
    val capsuleShape = RoundedCornerShape(radii.dock)
    val capsuleOutline = if (colors.controlOutline != null) colors.onDock else null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = spacing.dockHeight)
            .dockShadow(radius = radii.dock, fill = colors.dock)
            .clip(capsuleShape)
            .background(colors.dock)
            .controlOutline(shape = capsuleShape, colorOverride = capsuleOutline)
            .padding(horizontal = spacing.gap, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SignalDot(color = capsuleAccent)
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = stringResource(R.string.selection_capsule_label, count),
                style = typography.panelTitle,
                color = colors.onDock
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            InkButton(
                text = stringResource(R.string.selection_capsule_action),
                testTag = "selection_archive_chip",
                variant = InkButtonVariant.SIGNAL,
                hue = colors.dockSelected,
                onClick = onArchive
            )
            InkButton(
                text = stringResource(R.string.selection_capsule_clear),
                testTag = "selection_clear_btn",
                variant = InkButtonVariant.ICON,
                icon = Icons.Rounded.Close,
                hue = colors.surface,
                onClick = onClear
            )
            InkButton(
                text = "Delete",
                testTag = "selection_delete_btn",
                variant = InkButtonVariant.ICON,
                icon = Icons.Rounded.DeleteOutline,
                hue = colors.danger,
                onClick = onDelete
            )
        }
    }
}

@Composable
fun SectionActionsSheet(
    section: RubidiumSection,
    onActionSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val hue = colors.hueFor(section)
    val title = sectionLabel(section)
    val actions = sectionTopActions(section)

    Sheet(
        onDismiss = onDismiss,
        title = "$title Quick Actions",
        subtitle = "Shortcut commands for ${title.lowercase()}",
        accentColor = hue
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            actions.forEachIndexed { idx, (actionTitle, actionSub, icon) ->
                ListRow(
                    title = actionTitle,
                    subtitle = actionSub,
                    icon = icon,
                    shape = RubidiumShape.entries[idx % RubidiumShape.entries.size],
                    testTag = "dock_action_${section.id}_$idx",
                    hue = hue,
                    onClick = {
                        onActionSelected("$title: $actionTitle")
                        onDismiss()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchOrbPaletteSheet(
    onNavigateRoute: (String) -> Unit,
    onDismiss: () -> Unit,
    recentSearches: List<String> = listOf("Clean", "Duplicates", "Thermal"),
    recentToolIds: List<String> = emptyList(),
    onRecordRecent: (String) -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var query by rememberSaveable { mutableStateOf("") }

    val popularChips = remember {
        listOf("Free up space", "Charger", "Compass", "Battery", "Thermal")
    }

    val recentTools = remember(recentToolIds) {
        ToolRegistry.recents(recentToolIds)
    }

    val filtered = remember(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            ToolRegistry.entries.take(6)
        } else {
            ToolRegistry.search(trimmed)
        }
    }

    Sheet(
        onDismiss = onDismiss,
        title = "Command Palette",
        subtitle = "Tools, files, apps & actions",
        accentColor = colors.signal
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.buttonHeight)
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well, RoundedCornerShape(radii.inner))
                .controlOutline(RoundedCornerShape(radii.inner))
                .padding(horizontal = spacing.gap, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.signal,
                modifier = Modifier.size(sizes.iconSm)
            )
            Spacer(Modifier.width(spacing.sm))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.now_search_placeholder),
                        style = typography.body,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = typography.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.signal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("command_palette_input")
                )
            }
            if (query.isNotEmpty()) {
                Spacer(Modifier.width(spacing.xs))
                InkButton(
                    text = "Clear",
                    testTag = "command_palette_clear",
                    variant = InkButtonVariant.ICON,
                    icon = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    hue = colors.surface,
                    onClick = { query = "" },
                    modifier = Modifier.size(sizes.shapeTileSmall)
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        if (recentTools.isNotEmpty() && query.isBlank()) {
            Text(
                text = "Recently opened",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                recentTools.forEach { entry ->
                    Chip(
                        label = entry.name,
                        selected = false,
                        leadingDotColor = entry.hue.resolveColor(),
                        testTag = "palette_recent_tool_${entry.id}",
                        onClick = {
                            onRecordRecent(entry.name)
                            onDismiss()
                            onNavigateRoute(entry.route)
                        }
                    )
                }
            }
            Spacer(Modifier.height(spacing.gap))
        }

        if (recentSearches.isNotEmpty()) {
            Text(
                text = "Recent",
                style = typography.label,
                color = colors.muted
            )
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                recentSearches.forEach { term ->
                    Chip(
                        label = term,
                        selected = query.equals(term, ignoreCase = true),
                        testTag = "palette_recent_${term.lowercase().replace(" ", "_")}",
                        onClick = { query = if (query.equals(term, ignoreCase = true)) "" else term }
                    )
                }
            }
            Spacer(Modifier.height(spacing.gap))
        }

        Text(
            text = "Popular",
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            popularChips.forEach { term ->
                Chip(
                    label = term,
                    selected = query.equals(term, ignoreCase = true),
                    leadingDotColor = colors.signal,
                    testTag = "palette_popular_${term.lowercase().replace(" ", "_")}",
                    onClick = { query = if (query.equals(term, ignoreCase = true)) "" else term }
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            if (filtered.isEmpty()) {
                Panel(testTag = "palette_empty_state") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "No tools match \"$query\"",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = "Clear the filter or pick a popular command above.",
                                style = typography.label,
                                color = colors.muted
                            )
                        }
                        Spacer(Modifier.width(spacing.sm))
                        InkButton(
                            text = "Reset",
                            testTag = "palette_reset_btn",
                            variant = InkButtonVariant.INK,
                            onClick = { query = "" }
                        )
                    }
                }
            } else {
                filtered.take(6).forEach { entry ->
                    ListRow(
                        title = entry.name,
                        subtitle = entry.description,
                        icon = entry.icon,
                        shape = entry.shape,
                        hue = entry.hue.resolveColor(),
                        testTag = "search_orb_jump_${entry.route}",
                        onClick = {
                            onRecordRecent(entry.name)
                            onDismiss()
                            onNavigateRoute(entry.route)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun sectionLabel(section: RubidiumSection): String = section.label

private fun sectionTopActions(section: RubidiumSection): List<Triple<String, String, ImageVector>> =
    when (section) {
        RubidiumSection.NOW -> listOf(
            Triple("Run Smart Scan", "Scan cache, temp & residual junk", Icons.Rounded.AutoAwesome),
            Triple("Switch Palette", "Change Ink & Signal finish", Icons.Rounded.Palette),
            Triple("Open Design Lab", "Inspect all Ink & Signal components", Icons.Rounded.Build)
        )
        RubidiumSection.TOOLS -> listOf(
            Triple("Free Up Space", "Open Clean sweep engine", Icons.Rounded.CleaningServices),
            Triple("Check Thermal", "Inspect CPU & battery temps", Icons.Rounded.Thermostat),
            Triple("Open Design Lab", "Inspect all Ink & Signal tokens", Icons.Rounded.Palette)
        )
        RubidiumSection.FILES -> listOf(
            Triple("New Vault Folder", "Create directory at current path", Icons.Rounded.Folder),
            Triple("Jump to Downloads", "Inspect recent transfers & APKs", Icons.Rounded.Archive),
            Triple("Find Duplicates", "Audit identical files", Icons.Rounded.ContentCopy)
        )
        RubidiumSection.APPS -> listOf(
            Triple("Back Up Apps", "Export APK archives cleanly", Icons.Rounded.Backup),
            Triple("Usage Insights", "Inspect battery & data leaders", Icons.Rounded.Insights),
            Triple("Unused 30d Filter", "Locate idle packages", Icons.Rounded.Apps)
        )
    }
