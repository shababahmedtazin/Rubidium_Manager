package com.shabab.rubidium.ui.design

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.ambient.AmbientSpec
import com.shabab.rubidium.ui.design.tokens.PaperPalette
import com.shabab.rubidium.ui.design.tokens.RubidiumColorTokens
import com.shabab.rubidium.ui.design.tokens.RubidiumMotionTokens
import com.shabab.rubidium.ui.design.tokens.RubidiumRadiiTokens
import com.shabab.rubidium.ui.design.tokens.RubidiumSizeTokens
import com.shabab.rubidium.ui.design.tokens.RubidiumSpacingTokens
import com.shabab.rubidium.ui.design.tokens.RubidiumTypographyTokens
import com.shabab.rubidium.ui.design.tokens.ThemeEffects
import com.shabab.rubidium.ui.design.tokens.resolveThemePackTokens
import com.shabab.rubidium.ui.design.tokens.spacingForDensity
import com.shabab.rubidium.ui.design.tokens.toMaterialTypography

private val LocalRubidiumColors = staticCompositionLocalOf { PaperPalette }
private val LocalRubidiumEffects = staticCompositionLocalOf { ThemeEffects() }
private val LocalRubidiumAmbientSpec = staticCompositionLocalOf<AmbientSpec> { AmbientSpec.None }
private val LocalRubidiumSpacing = staticCompositionLocalOf { RubidiumSpacingTokens() }
private val LocalRubidiumRadii = staticCompositionLocalOf { RubidiumRadiiTokens() }
private val LocalRubidiumSizes = staticCompositionLocalOf { RubidiumSizeTokens() }
private val LocalRubidiumTypography = staticCompositionLocalOf { RubidiumTypographyTokens() }
internal val LocalRubidiumMotion = staticCompositionLocalOf { RubidiumMotionTokens(isReducedMotion = false) }
private val LocalRubidiumDepthScale = staticCompositionLocalOf { 1.0f }
private val LocalRubidiumRadiusScale = staticCompositionLocalOf { 1.0f }
internal val LocalRubidiumHapticsEnabled = staticCompositionLocalOf { true }

object RubidiumTheme {
    val colors: RubidiumColorTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumColors.current

    val effects: ThemeEffects
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumEffects.current

    val ambient: AmbientSpec
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumAmbientSpec.current

    val spacing: RubidiumSpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumSpacing.current

    val radii: RubidiumRadiiTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumRadii.current

    val sizes: RubidiumSizeTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumSizes.current

    val typography: RubidiumTypographyTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumTypography.current

    val motion: RubidiumMotionTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumMotion.current

    val depthScale: Float
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumDepthScale.current

    val radiusScale: Float
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumRadiusScale.current

    val hapticsEnabled: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalRubidiumHapticsEnabled.current
}

@Composable
fun RubidiumTheme(
    packId: String = ThemePackIds.PAPER,
    appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    plateStyle: PlateStyle = PlateStyle.PACK_DEFAULT,
    densityMode: DensityMode = DensityMode.COMFORTABLE,
    depthScale: Float = 1.0f,
    radiusScale: Float = 1.0f,
    userReducedMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val systemReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val effectiveReducedMotion = userReducedMotion || systemReducedMotion
    val motionTokens = remember(effectiveReducedMotion) {
        RubidiumMotionTokens(isReducedMotion = effectiveReducedMotion)
    }

    val targetPalette = remember(packId, appearanceMode, plateStyle, systemDark) {
        resolveThemePackTokens(
            packId = packId,
            appearanceMode = appearanceMode,
            plateStyle = plateStyle,
            context = context,
            systemDark = systemDark
        )
    }

    val animatedPalette = animatePaletteTokens(
        target = targetPalette,
        durationMs = motionTokens.colorCrossfadeMs
    )

    val spacingTokens = remember(densityMode) { spacingForDensity(densityMode) }
    val radiiTokens = remember(radiusScale) { RubidiumRadiiTokens(scale = radiusScale) }
    val sizeTokens = remember { RubidiumSizeTokens() }
    val typographyTokens = remember { RubidiumTypographyTokens() }

    val m3Scheme = remember(animatedPalette) {
        if (animatedPalette.isDark) {
            darkColorScheme(
                primary = animatedPalette.signal,
                onPrimary = animatedPalette.onSignal,
                primaryContainer = animatedPalette.plate,
                onPrimaryContainer = animatedPalette.onPlate,
                secondary = animatedPalette.ink,
                onSecondary = animatedPalette.onInk,
                tertiary = animatedPalette.cleanHue,
                background = animatedPalette.paper,
                onBackground = animatedPalette.ink,
                surface = animatedPalette.surface,
                onSurface = animatedPalette.ink,
                surfaceVariant = animatedPalette.surfaceTonal,
                onSurfaceVariant = animatedPalette.muted,
                error = animatedPalette.danger
            )
        } else {
            lightColorScheme(
                primary = animatedPalette.signal,
                onPrimary = animatedPalette.onSignal,
                primaryContainer = animatedPalette.plate,
                onPrimaryContainer = animatedPalette.onPlate,
                secondary = animatedPalette.ink,
                onSecondary = animatedPalette.onInk,
                tertiary = animatedPalette.cleanHue,
                background = animatedPalette.paper,
                onBackground = animatedPalette.ink,
                surface = animatedPalette.surface,
                onSurface = animatedPalette.ink,
                surfaceVariant = animatedPalette.surfaceTonal,
                onSurfaceVariant = animatedPalette.muted,
                error = animatedPalette.danger
            )
        }
    }

    val m3Shapes = remember(radiiTokens) {
        Shapes(
            small = RoundedCornerShape(radiiTokens.chip),
            medium = RoundedCornerShape(radiiTokens.inner),
            large = RoundedCornerShape(radiiTokens.panel),
            extraLarge = RoundedCornerShape(radiiTokens.sheetTop)
        )
    }

    CompositionLocalProvider(
        LocalRubidiumColors provides animatedPalette,
        LocalRubidiumEffects provides targetPalette.effects,
        LocalRubidiumAmbientSpec provides targetPalette.ambient,
        LocalRubidiumSpacing provides spacingTokens,
        LocalRubidiumRadii provides radiiTokens,
        LocalRubidiumSizes provides sizeTokens,
        LocalRubidiumTypography provides typographyTokens,
        LocalRubidiumMotion provides motionTokens,
        LocalRubidiumDepthScale provides depthScale,
        LocalRubidiumRadiusScale provides radiusScale,
        LocalRubidiumHapticsEnabled provides hapticsEnabled
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = typographyTokens.toMaterialTypography(),
            shapes = m3Shapes,
            content = content
        )
    }
}

@Composable
private fun animatePaletteTokens(
    target: RubidiumColorTokens,
    durationMs: Int
): RubidiumColorTokens {
    val spec = remember(durationMs) {
        if (durationMs <= 0) snap<Color>() else tween<Color>(durationMillis = durationMs)
    }
    val paper by animateColorAsState(target.paper, spec, label = "p_paper")
    val surface by animateColorAsState(target.surface, spec, label = "p_surface")
    val surfaceTonal by animateColorAsState(target.surfaceTonal, spec, label = "p_surface_tonal")
    val well by animateColorAsState(target.well, spec, label = "p_well")
    val ink by animateColorAsState(target.ink, spec, label = "p_ink")
    val onInk by animateColorAsState(target.onInk, spec, label = "p_on_ink")
    val muted by animateColorAsState(target.muted, spec, label = "p_muted")
    val signal by animateColorAsState(target.signal, spec, label = "p_signal")
    val onSignal by animateColorAsState(target.onSignal, spec, label = "p_on_signal")
    val signalText by animateColorAsState(target.signalText, spec, label = "p_signal_text")
    val outlineTarget = target.controlOutline ?: target.ink.copy(alpha = 0f)
    val animatedOutline by animateColorAsState(outlineTarget, spec, label = "p_control_outline")
    val plate by animateColorAsState(target.plate, spec, label = "p_plate")
    val onPlate by animateColorAsState(target.onPlate, spec, label = "p_on_plate")
    val plateMuted by animateColorAsState(target.plateMuted, spec, label = "p_plate_muted")
    val dock by animateColorAsState(target.dock, spec, label = "p_dock")
    val onDock by animateColorAsState(target.onDock, spec, label = "p_on_dock")
    val onDockMuted by animateColorAsState(target.onDockMuted, spec, label = "p_on_dock_muted")
    val dockSelected by animateColorAsState(target.dockSelected, spec, label = "p_dock_selected")
    val onDockSelected by animateColorAsState(target.onDockSelected, spec, label = "p_on_dock_selected")
    val cleanHue by animateColorAsState(target.cleanHue, spec, label = "p_clean")
    val filesHue by animateColorAsState(target.filesHue, spec, label = "p_files")
    val appsHue by animateColorAsState(target.appsHue, spec, label = "p_apps")
    val hardwareHue by animateColorAsState(target.hardwareHue, spec, label = "p_hardware")
    val warn by animateColorAsState(target.warn, spec, label = "p_warn")
    val danger by animateColorAsState(target.danger, spec, label = "p_danger")

    val resolvedOutline = if (target.controlOutline != null || animatedOutline.alpha > 0.02f) {
        animatedOutline
    } else {
        null
    }

    return remember(
        target.packId,
        target.packName,
        target.isDark,
        target.statusBarIconsDark,
        target.effects,
        target.ambient,
        target.isHighContrast,
        target.isTonalHues,
        paper,
        surface,
        surfaceTonal,
        well,
        ink,
        onInk,
        muted,
        signal,
        onSignal,
        signalText,
        resolvedOutline,
        plate,
        onPlate,
        plateMuted,
        dock,
        onDock,
        onDockMuted,
        dockSelected,
        onDockSelected,
        cleanHue,
        filesHue,
        appsHue,
        hardwareHue,
        warn,
        danger
    ) {
        RubidiumColorTokens(
            packId = target.packId,
            packName = target.packName,
            isDark = target.isDark,
            paper = paper,
            surface = surface,
            surfaceTonal = surfaceTonal,
            well = well,
            ink = ink,
            onInk = onInk,
            muted = muted,
            signal = signal,
            onSignal = onSignal,
            signalText = signalText,
            controlOutline = resolvedOutline,
            plate = plate,
            onPlate = onPlate,
            plateMuted = plateMuted,
            dock = dock,
            onDock = onDock,
            onDockMuted = onDockMuted,
            dockSelected = dockSelected,
            onDockSelected = onDockSelected,
            statusBarIconsDark = target.statusBarIconsDark,
            cleanHue = cleanHue,
            filesHue = filesHue,
            appsHue = appsHue,
            hardwareHue = hardwareHue,
            warn = warn,
            danger = danger,
            effects = target.effects,
            ambient = target.ambient,
            isHighContrast = target.isHighContrast,
            isTonalHues = target.isTonalHues
        )
    }
}
