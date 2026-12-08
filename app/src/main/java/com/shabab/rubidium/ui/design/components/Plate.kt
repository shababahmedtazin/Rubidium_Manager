package com.shabab.rubidium.ui.design.components

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import com.shabab.rubidium.R
import com.shabab.rubidium.ui.design.Motion
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.AmbientSpec
import com.shabab.rubidium.ui.design.ambient.Breath
import com.shabab.rubidium.ui.design.ambient.LivingBudget
import com.shabab.rubidium.ui.design.ambient.LivingClock
import com.shabab.rubidium.ui.design.ambient.MetalRole
import com.shabab.rubidium.ui.design.ambient.atomicMetalShadow
import com.shabab.rubidium.ui.design.ambient.atomicMetalSurface
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

val LocalPlateColor = compositionLocalOf { Color.Unspecified }
val LocalContainerColor = compositionLocalOf { Color.Unspecified }
val LocalRubidiumBottomClearance = compositionLocalOf { 0.dp }

@Stable
class OverlayCapsuleState {
    var activeContent by mutableStateOf<(@Composable () -> Unit)?>(null)
    var heightDp by mutableStateOf(0.dp)
}

val LocalOverlayCapsuleState = compositionLocalOf<OverlayCapsuleState?> { null }

@Composable
fun ProvideStandaloneOverlayCapsuleHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (LocalOverlayCapsuleState.current != null) {
        content()
        return
    }
    val capsuleState = remember { OverlayCapsuleState() }
    val density = LocalDensity.current
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes

    CompositionLocalProvider(LocalOverlayCapsuleState provides capsuleState) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
            capsuleState.activeContent?.let { slot ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .zIndex(3f)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = spacing.pagePadding, vertical = spacing.gap),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = sizes.maxContentWidth)
                            .onSizeChanged { intSize ->
                                capsuleState.heightDp = with(density) { intSize.height.toDp() }
                            }
                    ) {
                        slot()
                    }
                }
            }
        }
    }
}

@Composable
fun OverlayActionCapsule(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val hostState = LocalOverlayCapsuleState.current
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val latestContent = rememberUpdatedState(content)
    val slot = remember {
        @Composable { latestContent.value.invoke() }
    }

    if (hostState != null) {
        SideEffect {
            val target = if (visible) slot else null
            if (hostState.activeContent !== target) {
                hostState.activeContent = target
                if (!visible) hostState.heightDp = 0.dp
            }
        }
        DisposableEffect(hostState) {
            onDispose {
                if (hostState.activeContent === slot) {
                    hostState.activeContent = null
                    hostState.heightDp = 0.dp
                }
            }
        }
    } else if (visible) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .zIndex(3f)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = spacing.pagePadding, vertical = spacing.gap),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(modifier = Modifier.widthIn(max = sizes.maxContentWidth)) {
                content()
            }
        }
    }
}

fun timeBasedGreeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Plate(
    title: String,
    modifier: Modifier = Modifier,
    overline: String? = null,
    hue: Color? = null,
    collapsed: Boolean = false,
    expandedTitleMaxLines: Int = 1,
    reservedTrailingSlotWidth: Dp = 0.dp,
    titleTestTag: String = "plate_title",
    onLongPressTitle: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    actions: List<PlateAction> = emptyList(),
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()

    val targetPlateColor = hue ?: colors.plate
    val colorSpec = remember(motion.colorCrossfadeMs) {
        if (motion.colorCrossfadeMs <= 0) snap<Color>() else tween<Color>(motion.colorCrossfadeMs)
    }
    val plateColor by animateColorAsState(
        targetValue = targetPlateColor,
        animationSpec = colorSpec,
        label = "plate_hue_morph"
    )
    val fg = if (hue != null) colors.onHue(targetPlateColor) else colors.onPlate
    val fgMuted = if (hue != null) {
        colors.mutedOn(
            background = targetPlateColor,
            foreground = fg,
            preferredAlpha = if (colors.isHighContrast) 0.88f else 0.74f
        )
    } else {
        colors.plateMuted
    }
    val fgColor = fg
    val statusBarDarkIcons = if (hue != null) {
        fgColor.luminance() < 0.24f
    } else {
        colors.statusBarIconsDark
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as? Activity)?.window
        SideEffect {
            window?.let {
                WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = statusBarDarkIcons
            }
        }
    }

    // Collapsed plate keeps the same colors and the 40dp rounded bottom
    val plateShape = RoundedCornerShape(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomStart = radii.plateBottom,
        bottomEnd = radii.plateBottom
    )

    val isMetalPlate = effects.hasMetalGradient && hue == null && colors.plate != colors.signal
    val ambient = RubidiumTheme.ambient
    val plateEffectsMod = when {
        effects.hasCombRim -> {
            val rimColor = colors.signal
            val rimBrush = remember(rimColor) {
                Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.22f to rimColor.copy(alpha = 0.45f),
                    0.5f to rimColor.copy(alpha = 0.60f),
                    0.78f to rimColor.copy(alpha = 0.45f),
                    1.0f to Color.Transparent
                )
            }
            Modifier.drawWithCache {
                val cellR = 28.dp.toPx()
                val gapPx = 3.dp.toPx()
                val sqrt3 = sqrt(3f)
                val pitchR = cellR + gapPx / sqrt3
                val colStep = 1.5f * pitchR
                val rowStep = sqrt3 * pitchR
                val cols = ceil(size.width / colStep).toInt() + 1
                val rows = ceil(size.height / rowStep).toInt() + 1

                val unitX = FloatArray(6) { k -> cos(k * PI.toFloat() / 3f) * cellR }
                val unitY = FloatArray(6) { k -> sin(k * PI.toFloat() / 3f) * cellR }
                val cellsPath = Path()
                for (c in 0..cols) {
                    val cx = c * colStep
                    val stagger = if ((c and 1) != 0) rowStep * 0.5f else 0f
                    for (r in 0..rows) {
                        val cy = r * rowStep + stagger
                        cellsPath.moveTo(cx + unitX[0], cy + unitY[0])
                        for (k in 1 until 6) {
                            cellsPath.lineTo(cx + unitX[k], cy + unitY[k])
                        }
                        cellsPath.close()
                    }
                }

                val rimPath = buildPlateBottomRimPath(size.width, size.height, radii.plateBottom.toPx(), 3.dp.toPx())
                val strokePx = 3.dp.toPx()
                onDrawBehind {
                    drawPath(path = cellsPath, color = lerp(plateColor, Color.White, 0.04f))
                    drawPath(
                        path = rimPath,
                        brush = rimBrush,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }
        }
        effects.hasFlameRim -> {
            val flameSpec = ambient as? AmbientSpec.RubidiumFlame
            val emberEdge = flameSpec?.heatBedColor ?: Color(0xFF5A0A26)
            val rubyStop = flameSpec?.flameDeep ?: colors.danger
            val flameCore = flameSpec?.flameMid ?: colors.signal
            val heatLineBrush = remember(emberEdge, rubyStop, flameCore) {
                Brush.horizontalGradient(
                    0.0f to emberEdge,
                    0.22f to rubyStop,
                    0.50f to flameCore,
                    0.78f to rubyStop,
                    1.0f to emberEdge
                )
            }
            val reducedMotion = motion.isReducedMotion
            Modifier.drawWithCache {
                val strokePx = 2.dp.toPx()
                val rimPath = buildPlateBottomRimPath(size.width, size.height, radii.plateBottom.toPx(), strokePx)
                onDrawBehind {
                    val isStatic = reducedMotion || LivingClock.isStaticFrame
                    val breath = if (isStatic) 0f else Breath(LivingBudget.FLAME_BREATH_CYCLE_SEC)
                    val alphaBreath = 1f + LivingBudget.FLAME_ALPHA_BREATH_MOD * breath
                    val lineAlpha = (LivingBudget.FLAME_PLATE_LINE_ALPHA * alphaBreath).coerceIn(0f, 0.50f)
                    drawPath(
                        path = rimPath,
                        brush = heatLineBrush,
                        alpha = lineAlpha,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }
        }
        isMetalPlate -> Modifier.atomicMetalSurface(
            role = MetalRole.PLATE,
            shape = plateShape,
            textSafe = true
        )
        else -> Modifier
    }

    val plateShadowMod = if (isMetalPlate) {
        Modifier.atomicMetalShadow(shape = plateShape)
    } else {
        Modifier
    }

    CompositionLocalProvider(
        LocalContentColor provides fgColor,
        LocalPlateColor provides targetPlateColor,
        LocalContainerColor provides targetPlateColor
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(plateShadowMod)
                .clip(plateShape)
                .then(
                    if (isMetalPlate) Modifier else Modifier.background(plateColor, plateShape)
                )
                .then(plateEffectsMod)
                .windowInsetsPadding(WindowInsets.statusBars)
                .heightIn(min = sizes.plateCollapsedHeight)
                .padding(
                    horizontal = spacing.pagePadding,
                    vertical = if (collapsed) spacing.gap else spacing.cardPadding
                )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(spacing.md))
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                            .testTag(titleTestTag)
                            .let { mod ->
                                if (onLongPressTitle != null) {
                                    mod.combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onLongClick = {
                                            triggerHaptic(true)
                                            onLongPressTitle()
                                        },
                                        onClick = {}
                                    )
                                } else mod
                            }
                    ) {
                        if (!collapsed && !overline.isNullOrBlank()) {
                            Text(
                                text = overline,
                                style = typography.label,
                                color = fgMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(spacing.xs))
                        }
                        AnimatedContent(
                            targetState = collapsed,
                            transitionSpec = {
                                fadeIn(Motion.fastTween(motion.isReducedMotion)) togetherWith
                                    fadeOut(Motion.fastTween(motion.isReducedMotion))
                            },
                            label = "plate_title_collapse"
                        ) { isCollapsed ->
                            Text(
                                text = title,
                                style = if (isCollapsed) typography.panelTitle else typography.title,
                                color = fgColor,
                                maxLines = if (isCollapsed) 1 else expandedTitleMaxLines,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!collapsed && reservedTrailingSlotWidth > 0.dp) {
                    Spacer(Modifier.width(spacing.sm))
                    Box(
                        modifier = Modifier
                            .width(reservedTrailingSlotWidth)
                            .testTag("plate_reserved_image_slot")
                    )
                }

                if (actions.isNotEmpty() || trailing != null) {
                    Row(
                        modifier = Modifier.testTag("plate_trailing_slot"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (actions.isNotEmpty()) {
                            PlateActions(actions = actions)
                        }
                        if (trailing != null) {
                            Box(
                                modifier = Modifier.sizeIn(
                                    minWidth = sizes.minTouchTarget,
                                    minHeight = sizes.minTouchTarget
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                trailing()
                            }
                        }
                    }
                }
            }

            if (!collapsed && content != null) {
                Spacer(Modifier.height(spacing.gap))
                content()
            }
        }
    }
}

@Composable
fun InkLazyScaffold(
    title: String,
    modifier: Modifier = Modifier,
    overline: String? = null,
    plateHue: Color? = null,
    collapseOnScroll: Boolean = true,
    expandedTitleMaxLines: Int = 1,
    reservedTrailingSlotWidth: Dp = 0.dp,
    titleTestTag: String = "plate_title",
    onLongPressTitle: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    headerAction: (@Composable () -> Unit)? = null,
    plateActions: List<PlateAction> = emptyList(),
    plateContent: (@Composable ColumnScope.() -> Unit)? = null,
    stickySubHeader: (@Composable () -> Unit)? = null,
    includeDockClearance: Boolean = true,
    horizontalPadding: Dp = RubidiumTheme.spacing.pagePadding,
    verticalSpacing: Dp = RubidiumTheme.spacing.gap,
    topContentGap: Dp = RubidiumTheme.spacing.gap,
    extraBottomClearance: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion
    val fontScale = LocalDensity.current.fontScale
    val collapsedState = remember(collapseOnScroll, listState) {
        derivedStateOf {
            collapseOnScroll && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24)
        }
    }

    val settingsLabel = stringResource(R.string.deck_action_settings)
    val resolvedPlateActions = remember(plateActions, headerAction == null, onOpenSettings, settingsLabel) {
        if (plateActions.isNotEmpty() && headerAction == null && onOpenSettings != null) {
            plateActions + PlateAction(
                icon = Icons.Rounded.Settings,
                contentDescription = settingsLabel,
                testTag = "top_bar_settings_button",
                onClick = onOpenSettings
            )
        } else {
            plateActions
        }
    }

    val trailingSlot: (@Composable () -> Unit)? = when {
        headerAction != null -> headerAction
        plateActions.isEmpty() && onOpenSettings != null -> {
            {
                ShapeTile(
                    icon = Icons.Rounded.Settings,
                    shape = RubidiumShape.GEM,
                    hue = colors.signal,
                    size = sizes.shapeTileSmall,
                    contentDescription = settingsLabel,
                    testTag = "top_bar_settings_button",
                    onClick = onOpenSettings
                )
            }
        }
        else -> null
    }

    val density = LocalDensity.current
    val hostBottom = LocalRubidiumBottomClearance.current
    val capsuleHeight = LocalOverlayCapsuleState.current?.heightDp ?: 0.dp
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockBase = if (includeDockClearance) {
        maxOf(hostBottom, spacing.dockHeight + spacing.gap)
    } else {
        maxOf(hostBottom, spacing.sectionGap)
    }
    val capsuleExtra = if (capsuleHeight > 0.dp) capsuleHeight + spacing.gap else 0.dp
    val targetBottomPad = dockBase + capsuleExtra + extraBottomClearance + navBottom
    // Fluidity (2026-12-07): this pad feeds contentPadding.bottom of
    // the LazyColumn, so the expressive spring re-measured the whole
    // list on every animation frame (tab switch, overlay capsule
    // appearing). A layout inset is not a visual element — snap to it.
    val effectiveBottomPad by animateDpAsState(
        targetValue = targetBottomPad,
        animationSpec = snap(),
        label = "lazy_bottom_pad"
    )
    var expandedPlateHeightPx by remember(
        title,
        overline,
        plateContent != null,
        stickySubHeader != null,
        onOpenSettings != null,
        headerAction != null,
        resolvedPlateActions.size,
        leadingAction != null,
        fontScale
    ) {
        mutableIntStateOf(0)
    }
    val topPadDp = with(density) { expandedPlateHeightPx.toDp() } + topContentGap

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.screenBackdrop),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = sizes.maxContentWidth)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = topPadDp,
                    bottom = effectiveBottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                content = content
            )

            ScaffoldPlateOverlay(
                isCollapsed = { collapsedState.value },
                title = title,
                overline = overline,
                plateHue = plateHue,
                expandedTitleMaxLines = expandedTitleMaxLines,
                reservedTrailingSlotWidth = reservedTrailingSlotWidth,
                titleTestTag = titleTestTag,
                onLongPressTitle = onLongPressTitle,
                leadingAction = leadingAction,
                trailingSlot = trailingSlot,
                resolvedPlateActions = resolvedPlateActions,
                plateContent = plateContent,
                stickySubHeader = stickySubHeader,
                horizontalPadding = horizontalPadding,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(1f)
                    .onSizeChanged { sz ->
                        if (!collapsedState.value || expandedPlateHeightPx == 0 || sz.height > expandedPlateHeightPx) {
                            expandedPlateHeightPx = sz.height
                        }
                    }
            )
        }
    }
}

@Composable
private fun ScaffoldPlateOverlay(
    isCollapsed: () -> Boolean,
    title: String,
    overline: String?,
    plateHue: Color?,
    expandedTitleMaxLines: Int,
    reservedTrailingSlotWidth: Dp,
    titleTestTag: String,
    onLongPressTitle: (() -> Unit)?,
    leadingAction: (@Composable () -> Unit)?,
    trailingSlot: (@Composable () -> Unit)?,
    resolvedPlateActions: List<PlateAction>,
    plateContent: (@Composable ColumnScope.() -> Unit)?,
    stickySubHeader: (@Composable () -> Unit)?,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val collapsed = isCollapsed()
    Column(modifier = modifier.fillMaxWidth()) {
        Plate(
            title = title,
            overline = overline ?: timeBasedGreeting(),
            hue = plateHue,
            collapsed = collapsed,
            expandedTitleMaxLines = expandedTitleMaxLines,
            reservedTrailingSlotWidth = reservedTrailingSlotWidth,
            titleTestTag = titleTestTag,
            onLongPressTitle = onLongPressTitle,
            leading = leadingAction,
            trailing = trailingSlot,
            actions = resolvedPlateActions,
            content = plateContent
        )
        if (stickySubHeader != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.paper)
                    .padding(horizontal = horizontalPadding, vertical = spacing.xs)
            ) {
                stickySubHeader()
            }
        }
    }
}

@Composable
fun InkGridScaffold(
    title: String,
    columns: GridCells,
    modifier: Modifier = Modifier,
    overline: String? = null,
    plateHue: Color? = null,
    collapseOnScroll: Boolean = true,
    titleTestTag: String = "plate_title",
    onLongPressTitle: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    headerAction: (@Composable () -> Unit)? = null,
    plateActions: List<PlateAction> = emptyList(),
    plateContent: (@Composable ColumnScope.() -> Unit)? = null,
    stickySubHeader: (@Composable () -> Unit)? = null,
    includeDockClearance: Boolean = true,
    horizontalPadding: Dp = RubidiumTheme.spacing.pagePadding,
    verticalSpacing: Dp = RubidiumTheme.spacing.gap,
    horizontalSpacing: Dp = RubidiumTheme.spacing.gap,
    topContentGap: Dp = RubidiumTheme.spacing.gap,
    extraBottomClearance: Dp = 0.dp,
    gridState: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val motion = RubidiumTheme.motion
    val fontScale = LocalDensity.current.fontScale
    val collapsedState = remember(collapseOnScroll, gridState) {
        derivedStateOf {
            collapseOnScroll && (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 24)
        }
    }

    val settingsLabel = stringResource(R.string.deck_action_settings)
    val resolvedPlateActions = remember(plateActions, headerAction == null, onOpenSettings, settingsLabel) {
        if (plateActions.isNotEmpty() && headerAction == null && onOpenSettings != null) {
            plateActions + PlateAction(
                icon = Icons.Rounded.Settings,
                contentDescription = settingsLabel,
                testTag = "top_bar_settings_button",
                onClick = onOpenSettings
            )
        } else {
            plateActions
        }
    }

    val trailingSlot: (@Composable () -> Unit)? = when {
        headerAction != null -> headerAction
        plateActions.isEmpty() && onOpenSettings != null -> {
            {
                ShapeTile(
                    icon = Icons.Rounded.Settings,
                    shape = RubidiumShape.GEM,
                    hue = colors.signal,
                    size = sizes.shapeTileSmall,
                    contentDescription = settingsLabel,
                    testTag = "top_bar_settings_button",
                    onClick = onOpenSettings
                )
            }
        }
        else -> null
    }

    val density = LocalDensity.current
    val hostBottom = LocalRubidiumBottomClearance.current
    val capsuleHeight = LocalOverlayCapsuleState.current?.heightDp ?: 0.dp
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockBase = if (includeDockClearance) {
        maxOf(hostBottom, spacing.dockHeight + spacing.gap)
    } else {
        maxOf(hostBottom, spacing.sectionGap)
    }
    val capsuleExtra = if (capsuleHeight > 0.dp) capsuleHeight + spacing.gap else 0.dp
    val targetBottomPad = dockBase + capsuleExtra + extraBottomClearance + navBottom
    // Fluidity (2026-12-07): same as lazy_bottom_pad above — the pad
    // feeds contentPadding.bottom of the LazyVerticalGrid, so a spring
    // re-measured the whole grid per frame. Snap to it.
    val effectiveBottomPad by animateDpAsState(
        targetValue = targetBottomPad,
        animationSpec = snap(),
        label = "grid_bottom_pad"
    )
    var expandedPlateHeightPx by remember(
        title,
        overline,
        plateContent != null,
        stickySubHeader != null,
        onOpenSettings != null,
        headerAction != null,
        resolvedPlateActions.size,
        leadingAction != null,
        fontScale
    ) {
        mutableIntStateOf(0)
    }
    val topPadDp = with(density) { expandedPlateHeightPx.toDp() } + topContentGap

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.screenBackdrop),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = sizes.maxContentWidth)
        ) {
            LazyVerticalGrid(
                state = gridState,
                columns = columns,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = topPadDp,
                    bottom = effectiveBottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
                content = content
            )

            ScaffoldPlateOverlay(
                isCollapsed = { collapsedState.value },
                title = title,
                overline = overline,
                plateHue = plateHue,
                expandedTitleMaxLines = 1,
                reservedTrailingSlotWidth = 0.dp,
                titleTestTag = titleTestTag,
                onLongPressTitle = onLongPressTitle,
                leadingAction = leadingAction,
                trailingSlot = trailingSlot,
                resolvedPlateActions = resolvedPlateActions,
                plateContent = plateContent,
                stickySubHeader = stickySubHeader,
                horizontalPadding = horizontalPadding,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(1f)
                    .onSizeChanged { sz ->
                        if (!collapsedState.value || expandedPlateHeightPx == 0 || sz.height > expandedPlateHeightPx) {
                            expandedPlateHeightPx = sz.height
                        }
                    }
            )
        }
    }
}

@Composable
fun InkScaffold(
    title: String,
    modifier: Modifier = Modifier,
    overline: String? = null,
    plateHue: Color? = null,
    collapseOnScroll: Boolean = true,
    titleTestTag: String = "plate_title",
    onLongPressTitle: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    headerAction: (@Composable () -> Unit)? = null,
    plateActions: List<PlateAction> = emptyList(),
    plateContent: (@Composable ColumnScope.() -> Unit)? = null,
    includeDockClearance: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val spacing = RubidiumTheme.spacing
    InkLazyScaffold(
        title = title,
        modifier = modifier,
        overline = overline,
        plateHue = plateHue,
        collapseOnScroll = collapseOnScroll,
        titleTestTag = titleTestTag,
        onLongPressTitle = onLongPressTitle,
        onOpenSettings = onOpenSettings,
        leadingAction = leadingAction,
        headerAction = headerAction,
        plateActions = plateActions,
        plateContent = plateContent,
        includeDockClearance = includeDockClearance
    ) {
        item(key = "ink_scaffold_content") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.gap),
                content = content
            )
        }
    }
}

private fun buildPlateBottomRimPath(
    width: Float,
    height: Float,
    bottomRadiusPx: Float,
    strokePx: Float
): Path {
    val cornerPx = bottomRadiusPx.coerceAtMost(height / 2f)
    val inset = strokePx / 2f
    return Path().apply {
        moveTo(inset, height - cornerPx)
        arcTo(
            rect = Rect(inset, height - cornerPx * 2f + inset, cornerPx * 2f - inset, height - inset),
            startAngleDegrees = 180f,
            sweepAngleDegrees = -90f,
            forceMoveTo = false
        )
        lineTo((width - cornerPx).coerceAtLeast(cornerPx), height - inset)
        arcTo(
            rect = Rect(width - cornerPx * 2f + inset, height - cornerPx * 2f + inset, width - inset, height - inset),
            startAngleDegrees = 90f,
            sweepAngleDegrees = -90f,
            forceMoveTo = false
        )
    }
}

