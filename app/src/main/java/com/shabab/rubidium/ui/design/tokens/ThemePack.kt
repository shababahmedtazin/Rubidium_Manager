package com.shabab.rubidium.ui.design.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.shabab.rubidium.data.model.AmbientKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.RubidiumSection
import com.shabab.rubidium.data.model.ThemePolarity
import com.shabab.rubidium.data.model.ThemePressStyle
import com.shabab.rubidium.ui.design.ambient.AmbientSpec
import kotlin.math.max
import kotlin.math.min

@Immutable
data class ThemeEffects(
    val ambientKind: AmbientKind = AmbientKind.NONE,
    val glow: Float = 0f,
    val hexShapes: Boolean = false,
    val pressStyle: ThemePressStyle = ThemePressStyle.SPRING,
    val hasBevelHairlines: Boolean = false,
    val hasMetalGradient: Boolean = false,
    val hasFlameRim: Boolean = false,
    val hasCombRim: Boolean = false
)

@Immutable
data class ThemePackVariant(
    val isDark: Boolean,
    val paper: Color,
    val surface: Color,
    val surfaceTonal: Color,
    val ink: Color,
    val signal: Color,
    val cleanHue: Color,
    val filesHue: Color,
    val appsHue: Color,
    val hardwareHue: Color,
    val warn: Color,
    val danger: Color,
    val plate: Color,
    val onPlate: Color,
    val plateMuted: Color,
    val dock: Color,
    val onDock: Color,
    val onDockMuted: Color,
    val dockSelected: Color,
    val onDockSelected: Color,
    val statusBarIconsDark: Boolean,
    val controlOutline: Color? = null,
    val onInkOverride: Color? = null,
    val onSignalOverride: Color? = null,
    val signalTextOverride: Color? = null,
    val ambient: AmbientSpec = AmbientSpec.None
)

@Immutable
data class ThemePack(
    val id: String,
    val name: String,
    val defaultPolarity: ThemePolarity,
    val light: ThemePackVariant? = null,
    val dark: ThemePackVariant? = null,
    val effects: ThemeEffects = ThemeEffects(),
    val isHighContrast: Boolean = false,
    val isTonalHues: Boolean = false
) {
    init {
        require(light != null || dark != null) { "ThemePack $id must define at least one variant" }
    }

    val supportsAppearanceToggle: Boolean
        get() = light != null && dark != null

    fun selectVariant(
        appearanceMode: AppearanceMode,
        systemDark: Boolean
    ): ThemePackVariant {
        if (light != null && dark == null) return light
        if (dark != null && light == null) return dark
        val l = light!!
        val d = dark!!
        return when (appearanceMode) {
            AppearanceMode.LIGHT -> l
            AppearanceMode.DARK -> d
            AppearanceMode.SYSTEM -> when (defaultPolarity) {
                ThemePolarity.LIGHT -> l
                ThemePolarity.DARK -> d
                ThemePolarity.FOLLOW_SYSTEM -> if (systemDark) d else l
            }
        }
    }
}

@Immutable
data class RubidiumColorTokens(
    val packId: String,
    val packName: String,
    val isDark: Boolean,
    val paper: Color,
    val surface: Color,
    val surfaceTonal: Color,
    val well: Color,
    val ink: Color,
    val onInk: Color,
    val muted: Color,
    val signal: Color,
    val onSignal: Color,
    val signalText: Color,
    val controlOutline: Color?,
    val plate: Color,
    val onPlate: Color,
    val plateMuted: Color,
    val dock: Color,
    val onDock: Color,
    val onDockMuted: Color,
    val dockSelected: Color,
    val onDockSelected: Color,
    val statusBarIconsDark: Boolean,
    val cleanHue: Color,
    val filesHue: Color,
    val appsHue: Color,
    val hardwareHue: Color,
    val warn: Color,
    val danger: Color,
    val effects: ThemeEffects = ThemeEffects(),
    val ambient: AmbientSpec = AmbientSpec.None,
    val isHighContrast: Boolean = false,
    val isTonalHues: Boolean = false
) {
    val screenBackdrop: Color
        get() = if (ambient !is AmbientSpec.None) Color.Transparent else paper

    fun onColor(container: Color): Color {
        val lightText = if (isDark) ink else surface
        val darkText = if (isDark) paper else ink
        val minRatio = if (isHighContrast) 7.0f else 4.5f
        return pickBestContrastColor(container, darkText, lightText, minRatio)
    }

    fun onHue(hue: Color): Color {
        if (!isTonalHues && !isHighContrast && isSameColor(hue, appsHue)) {
            return Color(0xFFF8FAFD)
        }
        val darkCandidate = when {
            isTonalHues && !isDark -> ink
            isTonalHues && isDark -> paper
            isHighContrast -> Color(0xFF09090B)
            else -> Color(0xFF141311)
        }
        val lightCandidate = when {
            isTonalHues && isDark -> ink
            isTonalHues && !isDark -> surface
            isHighContrast -> Color(0xFFFAFAF5)
            else -> Color(0xFFF8FAFD)
        }
        val minRatio = if (isHighContrast) 7.0f else 4.5f
        return pickBestContrastColor(hue, darkCandidate, lightCandidate, minRatio)
    }

    fun mutedOn(
        background: Color,
        foreground: Color = onColor(background),
        preferredAlpha: Float = if (isHighContrast) 0.90f else 0.74f
    ): Color {
        val minRatio = if (isHighContrast) 7.0f else 4.5f
        return mutedForeground(foreground, background, preferredAlpha, minRatio)
    }

    fun hueFor(section: RubidiumSection): Color = when (section) {
        RubidiumSection.NOW -> signal
        RubidiumSection.TOOLS -> hardwareHue
        RubidiumSection.FILES -> filesHue
        RubidiumSection.APPS -> appsHue
    }
}

object DisplayTestColorTokens {
    val pureRed = Color(0xFFFF0000)
    val pureGreen = Color(0xFF00FF00)
    val pureBlue = Color(0xFF0000FF)
    val pureWhite = Color(0xFFFFFFFF)
    val pureBlack = Color(0xFF000000)
    val smpteYellow = Color(0xFFFFFF00)
    val smpteCyan = Color(0xFF00FFFF)
    val smpteMagenta = Color(0xFFFF00FF)
    val neutralGray50 = Color(0xFF808080)
}

fun compositeOver(fg: Color, bg: Color): Color {
    val a = fg.alpha.coerceIn(0f, 1f)
    if (a >= 0.999f) return fg
    return Color(
        red = fg.red * a + bg.red * (1f - a),
        green = fg.green * a + bg.green * (1f - a),
        blue = fg.blue * a + bg.blue * (1f - a),
        alpha = 1f
    )
}

fun wcagContrastRatio(fg: Color, bg: Color): Float {
    val resolvedFg = compositeOver(fg, bg)
    val l1 = resolvedFg.luminance() + 0.05f
    val l2 = bg.luminance() + 0.05f
    return max(l1, l2) / min(l1, l2)
}

fun pickBestContrastColor(
    background: Color,
    darkCandidate: Color,
    lightCandidate: Color,
    minRatio: Float = 4.5f
): Color {
    val darkRatio = wcagContrastRatio(darkCandidate, background)
    val lightRatio = wcagContrastRatio(lightCandidate, background)
    val bestRatio = max(darkRatio, lightRatio)
    val best = if (darkRatio >= lightRatio) darkCandidate else lightCandidate
    if (bestRatio >= minRatio) return best
    val nearDark = Color(0xFF08080A)
    val nearLight = Color(0xFFFAF9F6)
    val nearDarkRatio = wcagContrastRatio(nearDark, background)
    val nearLightRatio = wcagContrastRatio(nearLight, background)
    val fallback = if (nearDarkRatio >= nearLightRatio) nearDark else nearLight
    return if (max(nearDarkRatio, nearLightRatio) > bestRatio) fallback else best
}

fun mutedForeground(
    foreground: Color,
    background: Color,
    preferredAlpha: Float = 0.68f,
    minRatio: Float = 4.5f
): Color {
    var alpha = preferredAlpha.coerceIn(0.1f, 1.0f)
    while (alpha < 0.999f && wcagContrastRatio(foreground.copy(alpha = alpha), background) < minRatio) {
        alpha = (alpha + 0.04f).coerceAtMost(1.0f)
    }
    return foreground.copy(alpha = alpha)
}

fun ensureTextSafeSignal(
    signal: Color,
    paper: Color,
    surface: Color,
    ink: Color,
    minRatio: Float = 4.5f
): Color {
    if (wcagContrastRatio(signal, paper) >= minRatio && wcagContrastRatio(signal, surface) >= minRatio) {
        return signal
    }
    for (step in 1..20) {
        val candidate = lerp(signal, ink, step * 0.05f)
        if (wcagContrastRatio(candidate, paper) >= minRatio && wcagContrastRatio(candidate, surface) >= minRatio) {
            return candidate
        }
    }
    return ink
}

private fun isSameColor(a: Color, b: Color): Boolean {
    return kotlin.math.abs(a.red - b.red) < 0.02f &&
        kotlin.math.abs(a.green - b.green) < 0.02f &&
        kotlin.math.abs(a.blue - b.blue) < 0.02f
}
