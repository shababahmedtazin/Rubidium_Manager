package com.shabab.rubidium.ui.design.tokens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.DensityMode

@Immutable
data class RubidiumSpacingTokens(
    val none: Dp = 0.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val gap: Dp = 16.dp,
    val pagePadding: Dp = 24.dp,
    val cardPadding: Dp = 24.dp,
    val sectionGap: Dp = 40.dp,
    val dockHeight: Dp = 72.dp,
    val dockMargin: Dp = 16.dp,
    val dockContentClearance: Dp = 116.dp
)

fun spacingForDensity(mode: DensityMode): RubidiumSpacingTokens = when (mode) {
    DensityMode.COMPACT -> RubidiumSpacingTokens(
        xs = 4.dp,
        sm = 8.dp,
        md = 12.dp,
        gap = 12.dp,
        pagePadding = 16.dp,
        cardPadding = 16.dp,
        sectionGap = 32.dp,
        dockHeight = 72.dp,
        dockMargin = 16.dp,
        dockContentClearance = 116.dp
    )
    DensityMode.COMFORTABLE -> RubidiumSpacingTokens()
    DensityMode.SPACIOUS -> RubidiumSpacingTokens(
        xs = 4.dp,
        sm = 8.dp,
        md = 12.dp,
        gap = 20.dp,
        pagePadding = 24.dp,
        cardPadding = 24.dp,
        sectionGap = 40.dp,
        dockHeight = 72.dp,
        dockMargin = 16.dp,
        dockContentClearance = 120.dp
    )
}

@Immutable
data class RubidiumRadiiTokens(
    val scale: Float = 1.0f,
    val panel: Dp = (28f * scale).dp,
    val plateBottom: Dp = (40f * scale).dp,
    val thumbnail: Dp = (20f * scale).dp,
    val chip: Dp = (12f * scale).dp,
    val badge: Dp = (4f * scale).dp,
    val inner: Dp = (16f * scale).dp,
    val sheetTop: Dp = (32f * scale).dp,
    val dock: Dp = 999.dp,
    val pill: Dp = 999.dp
)

@Immutable
data class RubidiumSizeTokens(
    val minTouchTarget: Dp = 48.dp,
    val buttonHeight: Dp = 56.dp,
    val plateCollapsedHeight: Dp = 72.dp,
    val searchOrbSize: Dp = 64.dp,
    val dockIndicatorWidth: Dp = 64.dp,
    val dockIndicatorHeight: Dp = 32.dp,
    val dockIndicatorRadius: Dp = 16.dp,
    val listRowMinHeight: Dp = 72.dp,
    val shapeTileSize: Dp = 52.dp,
    val shapeTileSmall: Dp = 40.dp,
    val shapeTileLarge: Dp = 64.dp,
    val switchWidth: Dp = 60.dp,
    val switchHeight: Dp = 36.dp,
    val switchThumbSize: Dp = 28.dp,
    val sliderTrackHeight: Dp = 16.dp,
    val sliderThumbSize: Dp = 28.dp,
    val iconSize: Dp = 24.dp,
    val iconSm: Dp = 20.dp,
    val signalDot: Dp = 8.dp,
    val liveDotSize: Dp = 10.dp,
    val segBarHeight: Dp = 14.dp,
    val storageBarHeight: Dp = 16.dp,
    val miniBarHeight: Dp = 12.dp,
    val segBarGap: Dp = 2.dp,
    val chartHeight: Dp = 120.dp,
    val miniChartHeight: Dp = 56.dp,
    val microSparklineHeight: Dp = 36.dp,
    val microSparklineWidth: Dp = 64.dp,
    val chartLineStroke: Dp = 3.dp,
    val gridLineStroke: Dp = 2.dp,
    val tactileBlur: Dp = 8.dp,
    val tactileOffset: Dp = 3.dp,
    val dockShadowBlur: Dp = 16.dp,
    val dockShadowOffsetY: Dp = 8.dp,
    val scanLoaderSize: Dp = 80.dp,
    val emptyArtSize: Dp = 136.dp,
    val onboardingArtSize: Dp = 216.dp,
    val palettePreviewHeight: Dp = 72.dp,
    val paletteSwatchSize: Dp = 16.dp,
    val onboardingActiveDotWidth: Dp = 24.dp,
    val maxContentWidth: Dp = 680.dp,
    val compactBreakpoint: Dp = 600.dp,
    val sheetDragWidth: Dp = 40.dp,
    val sheetDragHeight: Dp = 4.dp,
    val suggestionCardWidth: Dp = 288.dp,
    val fileThumbnailSize: Dp = 48.dp,
    val recentFileThumbSize: Dp = 88.dp,
    val recentFileCardWidth: Dp = 104.dp,
    val categoryTileMinHeight: Dp = 96.dp,
    val gridPreviewHeight: Dp = 92.dp,
    val dupThumbSize: Dp = 84.dp,
    val dupTileWidth: Dp = 140.dp,
    val viewerImageHeight: Dp = 340.dp,
    val coreColumnHeight: Dp = 76.dp,
    val skeletonHeight: Dp = 20.dp,
    val cleanOrbSize: Dp = 184.dp,
    val cleanOrbShrunkSize: Dp = 96.dp,
    val cleanSuccessIconSize: Dp = 56.dp,
    val cleanSuccessCheckSize: Dp = 32.dp,
    val cleanCelebrationBadgeSize: Dp = 76.dp,
    val treemapHeight: Dp = 232.dp,
    val treemapTileMinHeight: Dp = 76.dp,
    val screenshotDividerWidth: Dp = 4.dp,
    val screenshotDividerHandleSize: Dp = 36.dp,
    val screenshotStackPeek: Dp = 8.dp,
    val screenshotViewerHeight: Dp = 420.dp,
    val screenshotMinThumbHeight: Dp = 128.dp,
    val screenshotMidThumbHeight: Dp = 160.dp,
    val screenshotTallThumbHeight: Dp = 196.dp,
    val particleSize: Dp = 12.dp,
    val particleBurstRadius: Dp = 132.dp,
    val appDetailIconSize: Dp = 72.dp,
    val appDetailIconRadius: Dp = 22.dp,
    val swipeActionThreshold: Dp = 84.dp,
    val riskDotSize: Dp = 10.dp,
    val usageRankBadgeSize: Dp = 28.dp,
    val appCheckboxSize: Dp = 26.dp,
    val socIllustrationHeight: Dp = 156.dp,
    val batteryArtWidth: Dp = 128.dp,
    val batteryArtHeight: Dp = 196.dp,
    val batteryCapWidth: Dp = 44.dp,
    val batteryCapHeight: Dp = 12.dp,
    val sensorVisualSize: Dp = 160.dp,
    val sensorProximityDotSize: Dp = 64.dp,
    val calibrationPreviewHeight: Dp = 136.dp,
    val refreshTestBarWidth: Dp = 28.dp,
    val multiTouchDotSize: Dp = 56.dp,
    val carouselCardWidth: Dp = 240.dp,
    val carouselCardHeight: Dp = 280.dp,
    val bentoIllustrationSize: Dp = 76.dp,
    val appStackItemSize: Dp = 44.dp,
    val specialPackWidth: Dp = 200.dp,
    val specialPackHeight: Dp = 260.dp,
    val specialPackStroke: Dp = 3.dp,
    val hardShiftOffset: Dp = 4.dp,
    val focusRingStroke: Dp = 3.dp,
    val plateReservedSlotWidth: Dp = 96.dp,
    val vitalSkeletonHeight: Dp = 26.dp,
    val subtitleSkeletonHeight: Dp = 14.dp,
    val subtitleSkeletonWidth: Dp = 216.dp,
    val vitalTileMinHeight: Dp = 76.dp,
    val magnifierLoupeSize: Dp = 152.dp,
    val magnifierLoupeOffset: Dp = 104.dp,
    val touchDrawGridCellSize: Dp = 48.dp,
    val touchPointerCircleSize: Dp = 72.dp,
    val panelCheckSquareSize: Dp = 56.dp,
    val speakerArtHeight: Dp = 148.dp,
    val micWaveformHeight: Dp = 96.dp,
    val torchArtSize: Dp = 112.dp,
    val phoneOutlineWidth: Dp = 148.dp,
    val phoneOutlineHeight: Dp = 248.dp,
    val cameraPreviewHeight: Dp = 280.dp,
    val cameraFocusRingSize: Dp = 64.dp,
    val cameraCapturedHeight: Dp = 220.dp,
    val gpsSkyPlotSize: Dp = 200.dp,
    val loopbackChartHeight: Dp = 156.dp
)

@Immutable
data class RubidiumMotionTokens(
    val isReducedMotion: Boolean,
    val pressScale: Float = if (isReducedMotion) 1f else 0.96f,
    val transitionDurationMs: Int = if (isReducedMotion) 0 else 280,
    val colorCrossfadeMs: Int = if (isReducedMotion) 0 else 450,
    val emphasizedEasing: CubicBezierEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
) {
    fun <T> expressiveSpring() = if (isReducedMotion) {
        spring<T>(stiffness = Spring.StiffnessHigh)
    } else {
        spring<T>(dampingRatio = 0.7f, stiffness = 400f)
    }
}
