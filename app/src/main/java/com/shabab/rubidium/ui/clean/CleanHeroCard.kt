package com.shabab.rubidium.ui.clean

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.core.view.WindowCompat
import androidx.graphics.shapes.toPath
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.CleanPhase
import com.shabab.rubidium.data.model.CleanSummary
import com.shabab.rubidium.data.model.CleanUndoToken
import com.shabab.rubidium.data.model.SmartCleanSuggestion
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.MorphLoader
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.shapes.buildExpressiveComposePath
import com.shabab.rubidium.ui.design.shapes.rubidiumHexBadgeMorph
import com.shabab.rubidium.ui.design.shapes.rubidiumMorph
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun CleanPlateContent(
    phase: CleanPhase,
    selectedBytes: Long,
    onStartScan: () -> Unit,
    modifier: Modifier = Modifier,
    onCancelScan: () -> Unit = {},
    onCancelClean: () -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val fg = LocalContentColor.current
    val fgSubtle = colors.mutedOn(colors.cleanHue, fg)

    AnimatedContent(
        targetState = phase,
        transitionSpec = {
            (fadeIn(tween(motion.transitionDurationMs)) + scaleIn(
                initialScale = 0.96f,
                animationSpec = tween(motion.transitionDurationMs)
            )) togetherWith fadeOut(tween(motion.transitionDurationMs))
        },
        contentKey = { it::class },
        modifier = modifier.fillMaxWidth(),
        label = "clean_plate_phase"
    ) { activePhase ->
        when (activePhase) {
            is CleanPhase.Idle -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    Numeral(
                        text = "—",
                        size = NumeralSize.DISPLAY_72,
                        color = fg
                    )
                    Text(
                        text = "Audit caches, leftover APKs & duplicates",
                        style = typography.label,
                        color = fgSubtle
                    )
                    Spacer(Modifier.height(spacing.xs))
                    InkButton(
                        text = "Scan",
                        testTag = "clean_scan_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.CleaningServices,
                        onClick = onStartScan,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            is CleanPhase.Scanning -> {
                val animatedBytes by animateFloatAsState(
                    targetValue = activePhase.foundBytes.toFloat(),
                    animationSpec = motion.expressiveSpring(),
                    label = "clean_scan_bytes"
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    MorphLoader(
                        hue = fg,
                        size = sizes.scanLoaderSize
                    )
                    Numeral(
                        text = Formatters.formatBytes(animatedBytes.toLong()),
                        size = NumeralSize.DISPLAY_72,
                        color = fg
                    )
                    Text(
                        text = activePhase.currentCategory,
                        style = typography.label,
                        color = fgSubtle,
                        maxLines = 1
                    )
                    InkButton(
                        text = stringResource(R.string.action_cancel),
                        testTag = "clean_scan_cancel_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = fg,
                        compact = true,
                        onClick = onCancelScan
                    )
                }
            }
            is CleanPhase.Results -> {
                val animatedSelected by animateFloatAsState(
                    targetValue = selectedBytes.toFloat(),
                    animationSpec = motion.expressiveSpring(),
                    label = "clean_results_bytes"
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Numeral(
                        text = Formatters.formatBytes(animatedSelected.toLong()),
                        size = NumeralSize.DISPLAY_72,
                        color = fg
                    )
                    Text(
                        text = if (selectedBytes > 0L) "Estimated · ready to clean" else "nothing selected",
                        style = typography.label,
                        color = fgSubtle
                    )
                }
            }
            is CleanPhase.Cleaning -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    MorphLoader(
                        hue = fg,
                        size = sizes.scanLoaderSize
                    )
                    Text(
                        text = "Sweeping ${activePhase.currentCategory}…",
                        style = typography.panelTitle,
                        color = fg
                    )
                    SegBar(
                        progress = activePhase.progress,
                        hue = fg,
                        trackColor = fg.copy(alpha = 0.20f),
                        height = sizes.storageBarHeight
                    )
                    InkButton(
                        text = stringResource(R.string.action_cancel),
                        testTag = "clean_cleaning_cancel_btn",
                        variant = InkButtonVariant.QUIET,
                        hue = fg,
                        compact = true,
                        onClick = onCancelClean
                    )
                }
            }
            is CleanPhase.Success -> Unit
        }
    }
}

@Composable
fun CleanCelebrationFullScreen(
    summary: CleanSummary,
    onUndo: (CleanUndoToken) -> Unit,
    onShare: (Long) -> Unit,
    onDone: () -> Unit,
    onActionSuggestion: (SmartCleanSuggestion) -> Unit,
    onEmptyTrash: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDone)

    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion
    val effects = RubidiumTheme.effects
    val triggerHaptic = rememberInstrumentHaptic()

    val accent = colors.cleanHue
    val fg = colors.onHue(accent)
    val fgSubtle = colors.mutedOn(accent, fg)
    val celebrationDarkStatusIcons = fg.luminance() < 0.24f
    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as? Activity)?.window
        SideEffect {
            window?.let {
                WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = celebrationDarkStatusIcons
            }
        }
        DisposableEffect(window, colors.statusBarIconsDark) {
            onDispose {
                window?.let {
                    WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = colors.statusBarIconsDark
                }
            }
        }
    }

    val burstProgress = remember(summary.undoToken.tokenId) { Animatable(0f) }
    val countProgress = remember(summary.undoToken.tokenId) { Animatable(0f) }
    val morphProgress = remember(summary.undoToken.tokenId) { Animatable(0f) }

    LaunchedEffect(summary.undoToken.tokenId) {
        triggerHaptic(true)
        if (motion.isReducedMotion) {
            burstProgress.snapTo(1f)
            countProgress.snapTo(1f)
            morphProgress.snapTo(1f)
        } else {
            launchPeakCelebration(
                burstProgress = burstProgress,
                countProgress = countProgress,
                morphProgress = morphProgress
            )
        }
    }

    val shownBytes = (summary.freedBytes * countProgress.value).toLong()
    val familyHues = remember(colors) {
        listOf(
            colors.ink,
            colors.signal,
            colors.filesHue,
            colors.appsHue,
            colors.hardwareHue
        )
    }
    val burstShapes = remember {
        listOf(
            RubidiumShape.COOKIE_9,
            RubidiumShape.CLOVER_4,
            RubidiumShape.SUNNY,
            RubidiumShape.FLOWER,
            RubidiumShape.BURST,
            RubidiumShape.GEM,
            RubidiumShape.PENTAGON,
            RubidiumShape.SOFT_BURST,
            RubidiumShape.COOKIE_9,
            RubidiumShape.CLOVER_4,
            RubidiumShape.SUNNY,
            RubidiumShape.GEM
        )
    }

    CompositionLocalProvider(LocalContentColor provides fg) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(accent)
                .testTag("clean_celebration_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = sizes.maxContentWidth),
                contentPadding = PaddingValues(
                    start = spacing.pagePadding,
                    end = spacing.pagePadding,
                    top = statusTop + spacing.cardPadding,
                    bottom = navBottom + spacing.cardPadding
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
            ) {
                item(key = "celebration_peak") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(spacing.gap))

                    // Peak stage: loader morphs into check + 12 expressive shapes burst once
                    Box(
                        modifier = Modifier
                            .size(sizes.cleanOrbShrunkSize)
                            .drawWithCache {
                                val shapeSizePx = sizes.particleSize.toPx()
                                val cachedPaths = burstShapes.map { shape ->
                                    buildExpressiveComposePath(
                                        shape = shape,
                                        pressProgress = 0f,
                                        width = shapeSizePx,
                                        height = shapeSizePx,
                                        hexOverride = effects.hexShapes
                                    )
                                }
                                val maxR = sizes.particleBurstRadius.toPx()
                                val halfShape = shapeSizePx / 2f

                                onDrawBehind {
                                    val t = burstProgress.value
                                    if (!motion.isReducedMotion && t in 0.001f..0.995f) {
                                        val alpha = (1f - t).coerceIn(0f, 1f)
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        for (i in 0 until cachedPaths.size) {
                                            val angle = (i.toFloat() / cachedPaths.size.toFloat()) * (2f * PI.toFloat())
                                            val radiusMult = if (i % 2 == 0) 1f else 0.74f
                                            val dist = maxR * (0.20f + 0.80f * t) * radiusMult
                                            val px = cx + cos(angle) * dist - halfShape
                                            val py = cy + sin(angle) * dist - halfShape
                                            val hue = familyHues[i % familyHues.size].copy(alpha = alpha)
                                            rotate(
                                                degrees = (i * 30f) + t * 110f,
                                                pivot = androidx.compose.ui.geometry.Offset(px + halfShape, py + halfShape)
                                            ) {
                                                translate(left = px, top = py) {
                                                    drawPath(path = cachedPaths[i], color = hue)
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val badgeSize = sizes.cleanCelebrationBadgeSize
                        val m = morphProgress.value.coerceIn(0f, 1f)
                        val badgeMorph = remember(effects.hexShapes) {
                            if (effects.hexShapes) {
                                rubidiumHexBadgeMorph()
                            } else {
                                rubidiumMorph(RubidiumShape.SOFT_BURST, RubidiumShape.COOKIE_9)
                            }
                        }
                        val reusableAndroidPath = remember { android.graphics.Path() }
                        val reusableMatrix = remember { android.graphics.Matrix() }
                        Canvas(modifier = Modifier.size(badgeSize)) {
                            reusableAndroidPath.reset()
                            badgeMorph.toPath(progress = m, path = reusableAndroidPath)
                            reusableMatrix.reset()
                            reusableMatrix.setScale(this.size.width, this.size.height)
                            reusableAndroidPath.transform(reusableMatrix)
                            drawPath(
                                path = reusableAndroidPath.asComposePath(),
                                color = fg
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Cleaned",
                            tint = accent,
                            modifier = Modifier
                                .size(sizes.cleanSuccessCheckSize)
                                .graphicsLayer {
                                    val s = (0.3f + 0.7f * m).coerceIn(0.3f, 1.05f)
                                    scaleX = s
                                    scaleY = s
                                    alpha = m
                                }
                        )
                    }

                    Spacer(Modifier.height(spacing.gap))
                    Text(
                        text = "${Formatters.formatBytes(shownBytes)} freed" +
                            if (summary.freedMeasured) " (measured)" else "",
                        style = typography.display,
                        color = fg,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        // W8.4 — the old line claimed everything went to the
                        // 30-day trash. Low-risk files are permanently
                        // deleted 10 s after the clean (undo until then);
                        // only APKs and old files stay in trash.
                        text = when {
                            summary.freedMeasured && summary.trashHeldBytes > 0L ->
                                "Measured freed space. APKs and old files stay in trash for 30 days."
                            summary.freedMeasured ->
                                "Measured freed space — low-risk files permanently deleted."
                            summary.trashHeldBytes > 0L ->
                                "Low-risk files will be permanently deleted in 10 seconds — undo is available until then. APKs and old files stay in trash for 30 days."
                            else ->
                                "Low-risk files will be permanently deleted in 10 seconds — undo is available until then."
                        },
                        style = typography.body,
                        color = fgSubtle,
                        textAlign = TextAlign.Center
                    )
                }
                }

                item(key = "celebration_summary") {
                // End summary block
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    Panel(testTag = "clean_summary_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Storage before",
                                style = typography.label,
                                color = colors.muted
                            )
                            Text(
                                text = "${summary.storageBeforePct}%",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                        }
                        Spacer(Modifier.height(spacing.xs))
                        SegBar(
                            progress = summary.storageBeforePct / 100f,
                            hue = colors.hardwareHue
                        )
                        Spacer(Modifier.height(spacing.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Storage after",
                                style = typography.label,
                                color = colors.muted
                            )
                            Text(
                                text = "${summary.storageAfterPct}%",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                        }
                        Spacer(Modifier.height(spacing.xs))
                        SegBar(
                            progress = summary.storageAfterPct / 100f,
                            hue = accent
                        )
                        Spacer(Modifier.height(spacing.md))
                        if (summary.trashHeldBytes > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "In trash · 30 days",
                                    style = typography.label,
                                    color = colors.muted,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = Formatters.formatBytes(summary.trashHeldBytes),
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                            }
                            Spacer(Modifier.height(spacing.sm))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                InkButton(
                                    text = "Empty trash now",
                                    testTag = "clean_success_empty_trash_btn",
                                    variant = InkButtonVariant.TEXT,
                                    hue = colors.signal,
                                    compact = true,
                                    onClick = onEmptyTrash
                                )
                                InkButton(
                                    text = "Undo",
                                    testTag = "clean_success_undo_btn",
                                    variant = InkButtonVariant.TEXT,
                                    hue = colors.signal,
                                    compact = true,
                                    onClick = { onUndo(summary.undoToken) }
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Nothing held in trash",
                                    style = typography.label,
                                    color = colors.muted,
                                    modifier = Modifier.weight(1f)
                                )
                                InkButton(
                                    text = "Undo",
                                    testTag = "clean_success_undo_btn",
                                    variant = InkButtonVariant.TEXT,
                                    hue = colors.signal,
                                    compact = true,
                                    onClick = { onUndo(summary.undoToken) }
                                )
                            }
                        }
                    }

                    summary.nextSuggestion?.let { next ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(radii.panel))
                                .background(colors.surface, RoundedCornerShape(radii.panel))
                        ) {
                            ListRow(
                                title = "Next · ${next.title}",
                                subtitle = "Est. ${Formatters.formatBytes(next.reclaimableBytes)}",
                                icon = Icons.Rounded.AutoAwesome,
                                shape = RubidiumShape.SUNNY,
                                hue = colors.appsHue,
                                testTag = "clean_success_next_suggestion",
                                onClick = { onActionSuggestion(next) },
                                trailingContent = {
                                    InkButton(
                                        text = next.actionLabel,
                                        testTag = "clean_success_next_btn",
                                        variant = InkButtonVariant.TEXT,
                                        hue = colors.signal,
                                        compact = true,
                                        onClick = { onActionSuggestion(next) }
                                    )
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(spacing.xs))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = "Share",
                            testTag = "clean_success_share_btn",
                            variant = InkButtonVariant.QUIET,
                            icon = Icons.Rounded.Share,
                            onClick = { onShare(summary.freedBytes) },
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "Done",
                            testTag = "clean_success_done_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.Check,
                            onClick = onDone,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                }
            }
        }
    }
}

private suspend fun launchPeakCelebration(
    burstProgress: Animatable<Float, *>,
    countProgress: Animatable<Float, *>,
    morphProgress: Animatable<Float, *>
) {
    coroutineScope {
        launch {
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = 0.65f,
                    stiffness = 380f
                )
            )
        }
        launch {
            countProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 760)
            )
        }
        launch {
            burstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1100)
            )
        }
    }
}
