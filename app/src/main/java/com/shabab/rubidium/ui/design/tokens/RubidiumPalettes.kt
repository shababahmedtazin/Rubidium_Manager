package com.shabab.rubidium.ui.design.tokens

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.shabab.rubidium.data.model.AmbientKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.data.model.ThemePolarity
import com.shabab.rubidium.data.model.ThemePressStyle
import com.shabab.rubidium.ui.design.ambient.AmbientSpec

private val FixedCleanHue = Color(0xFFC6F432)
private val FixedFilesHue = Color(0xFFFFC93C)
private val FixedAppsHue = Color(0xFF2E5CEE)
private val FixedHardwareHue = Color(0xFFFF6A3D)

private val ContrastCleanHue = Color(0xFF00FF85)
private val ContrastFilesHue = Color(0xFFFFE600)
private val ContrastAppsHue = Color(0xFF7EC2FF)
private val ContrastHardwareHue = Color(0xFFFF9654)
private val ContrastDarkWarn = Color(0xFFFF88B8)

private val MellowLightCleanHue = Color(0xFFD6E8B5)
private val MellowLightFilesHue = Color(0xFFF3E6B0)
private val MellowLightAppsHue = Color(0xFFC9DAF4)
private val MellowLightHardwareHue = Color(0xFFF4CDBD)

private val MellowDarkCleanHue = Color(0xFF3B4F24)
private val MellowDarkFilesHue = Color(0xFF54481F)
private val MellowDarkAppsHue = Color(0xFF284266)
private val MellowDarkHardwareHue = Color(0xFF5E3427)

private fun buildStandardVariant(
    isDark: Boolean,
    paper: Color,
    surface: Color,
    ink: Color,
    signal: Color,
    plate: Color,
    surfaceTonal: Color = if (isDark) lerp(surface, ink, 0.08f) else lerp(paper, ink, 0.09f),
    dock: Color = plate,
    dockSelected: Color = signal
): ThemePackVariant {
    val lightInk = if (isDark) ink else surface
    val darkInk = if (isDark) paper else ink

    val onPlate = pickBestContrastColor(plate, darkInk, lightInk)
    val plateMuted = mutedForeground(onPlate, plate, 0.65f, 4.5f)
    val onDock = pickBestContrastColor(dock, darkInk, lightInk)
    val onDockMuted = mutedForeground(onDock, dock, 0.65f, 4.5f)
    val onDockSelected = pickBestContrastColor(dockSelected, darkInk, lightInk)
    val statusBarIconsDark = onPlate.luminance() < 0.24f

    val warn = if (isDark) Color(0xFFFFC93C) else Color(0xFFB45309)
    val danger = if (isDark) Color(0xFFFF6A3D) else Color(0xFFC92A1D)

    return ThemePackVariant(
        isDark = isDark,
        paper = paper,
        surface = surface,
        surfaceTonal = surfaceTonal,
        ink = ink,
        signal = signal,
        cleanHue = FixedCleanHue,
        filesHue = FixedFilesHue,
        appsHue = FixedAppsHue,
        hardwareHue = FixedHardwareHue,
        warn = warn,
        danger = danger,
        plate = plate,
        onPlate = onPlate,
        plateMuted = plateMuted,
        dock = dock,
        onDock = onDock,
        onDockMuted = onDockMuted,
        dockSelected = dockSelected,
        onDockSelected = onDockSelected,
        statusBarIconsDark = statusBarIconsDark,
        controlOutline = null,
        ambient = AmbientSpec.None
    )
}

val PaperPack = ThemePack(
    id = ThemePackIds.PAPER,
    name = "Paper",
    defaultPolarity = ThemePolarity.LIGHT,
    light = buildStandardVariant(
        isDark = false,
        paper = Color(0xFFF2EFE7),
        surface = Color(0xFFFBF9F4),
        ink = Color(0xFF141311),
        signal = Color(0xFFFF4A1C),
        plate = Color(0xFF141311)
    ),
    dark = buildStandardVariant(
        isDark = true,
        paper = Color(0xFF141311),
        surface = Color(0xFF1E1C19),
        ink = Color(0xFFF2EFE7),
        signal = Color(0xFFFF5B2E),
        plate = Color(0xFF282521)
    )
)

val GraphitePack = ThemePack(
    id = ThemePackIds.GRAPHITE,
    name = "Graphite",
    defaultPolarity = ThemePolarity.DARK,
    light = buildStandardVariant(
        isDark = false,
        paper = Color(0xFFEDEBE6),
        surface = Color(0xFFF9F7F3),
        ink = Color(0xFF171614),
        signal = Color(0xFFFF5B2E),
        plate = Color(0xFF171614)
    ),
    dark = buildStandardVariant(
        isDark = true,
        paper = Color(0xFF100F0E),
        surface = Color(0xFF1A1917),
        ink = Color(0xFFF1EEE6),
        signal = Color(0xFFFF5B2E),
        plate = Color(0xFF262421)
    )
)

val CloudPack = ThemePack(
    id = ThemePackIds.CLOUD,
    name = "Cloud",
    defaultPolarity = ThemePolarity.LIGHT,
    light = buildStandardVariant(
        isDark = false,
        paper = Color(0xFFECEFF4),
        surface = Color(0xFFF8FAFD),
        ink = Color(0xFF0E1320),
        signal = Color(0xFFFF3D6E),
        plate = Color(0xFF0E1320)
    ),
    dark = buildStandardVariant(
        isDark = true,
        paper = Color(0xFF0E1320),
        surface = Color(0xFF161D2E),
        ink = Color(0xFFECEFF4),
        signal = Color(0xFFFF4F7C),
        plate = Color(0xFF212B40)
    )
)

val MossPack = ThemePack(
    id = ThemePackIds.MOSS,
    name = "Moss",
    defaultPolarity = ThemePolarity.DARK,
    light = buildStandardVariant(
        isDark = false,
        paper = Color(0xFFE9F0E6),
        surface = Color(0xFFF5F9F3),
        ink = Color(0xFF111A14),
        signal = Color(0xFF0D7A56),
        plate = Color(0xFF111A14)
    ),
    dark = buildStandardVariant(
        isDark = true,
        paper = Color(0xFF0D1210),
        surface = Color(0xFF151C18),
        ink = Color(0xFFE9F0E6),
        signal = Color(0xFFC6F432),
        plate = Color(0xFF1E2822)
    )
)

val SandPack = ThemePack(
    id = ThemePackIds.SAND,
    name = "Sand",
    defaultPolarity = ThemePolarity.LIGHT,
    light = buildStandardVariant(
        isDark = false,
        paper = Color(0xFFEFE6D8),
        surface = Color(0xFFF9F3E9),
        ink = Color(0xFF231A10),
        signal = Color(0xFF0E7C66),
        plate = Color(0xFF231A10)
    ),
    dark = buildStandardVariant(
        isDark = true,
        paper = Color(0xFF18130D),
        surface = Color(0xFF231C14),
        ink = Color(0xFFEFE6D8),
        signal = Color(0xFF22B89A),
        plate = Color(0xFF2E251B)
    )
)

val HivePack = ThemePack(
    id = ThemePackIds.HIVE,
    name = "Hive",
    defaultPolarity = ThemePolarity.DARK,
    light = null,
    dark = ThemePackVariant(
        isDark = true,
        paper = Color(0xFF140C03),
        surface = Color(0xFF1F1408),
        surfaceTonal = Color(0xFF2B1B07),
        ink = Color(0xFFFFF1D6),
        signal = Color(0xFFFFB000),
        cleanHue = lerp(FixedCleanHue, Color(0xFFFFB000), 0.06f),
        filesHue = lerp(FixedFilesHue, Color(0xFFFFB000), 0.06f),
        appsHue = lerp(FixedAppsHue, Color(0xFFFFB000), 0.06f),
        hardwareHue = lerp(FixedHardwareHue, Color(0xFFFFB000), 0.06f),
        warn = Color(0xFFFFB000),
        danger = lerp(FixedHardwareHue, Color(0xFFFFB000), 0.06f),
        plate = Color(0xFF2B1B07),
        onPlate = Color(0xFFFFE9B8),
        plateMuted = mutedForeground(Color(0xFFFFE9B8), Color(0xFF2B1B07), 0.65f, 4.5f),
        dock = Color(0xFF2B1B07),
        onDock = Color(0xFFFFF1D6),
        onDockMuted = mutedForeground(Color(0xFFFFF1D6), Color(0xFF2B1B07), 0.65f, 4.5f),
        dockSelected = Color(0xFFFFB000),
        onDockSelected = Color(0xFF2A1700),
        statusBarIconsDark = false,
        controlOutline = null,
        onInkOverride = Color(0xFF2A1700),
        onSignalOverride = Color(0xFF2A1700),
        ambient = AmbientSpec.Hive(
            baseColor = Color(0xFF140C03),
            combLineColor = Color(0xFFFFB000),
            glowColor = Color(0xFFFFB000),
            isDark = true,
            baseLineAlpha = 0.07f,
            originGlowAlpha = 0.08f
        )
    ),
    effects = ThemeEffects(
        ambientKind = AmbientKind.HIVE,
        glow = 1f,
        hexShapes = true,
        pressStyle = ThemePressStyle.SPRING,
        hasCombRim = true
    ),
    isHighContrast = false,
    isTonalHues = false
)

val AtomicRubidiumPack = ThemePack(
    id = ThemePackIds.ATOMIC_RUBIDIUM,
    name = "Atomic Rubidium",
    defaultPolarity = ThemePolarity.FOLLOW_SYSTEM,
    light = ThemePackVariant(
        isDark = false,
        paper = Color(0xFFE7EAEE),
        surface = Color(0xFFF4F6F9),
        surfaceTonal = Color(0xFFDDE1E6),
        ink = Color(0xFF151922),
        signal = Color(0xFFD93025),
        cleanHue = FixedCleanHue,
        filesHue = FixedFilesHue,
        appsHue = FixedAppsHue,
        hardwareHue = FixedHardwareHue,
        warn = Color(0xFF9C4D00),
        danger = Color(0xFFB32018),
        plate = Color(0xFFDDE1E6),
        onPlate = Color(0xFF151922),
        plateMuted = mutedForeground(Color(0xFF151922), Color(0xFFBFC5CD), 0.72f, 4.5f),
        dock = Color(0xFFDDE1E6),
        onDock = Color(0xFF151922),
        onDockMuted = mutedForeground(Color(0xFF151922), Color(0xFFBFC5CD), 0.68f, 4.5f),
        dockSelected = Color(0xFFBFC5CD),
        onDockSelected = Color(0xFF151922),
        statusBarIconsDark = true,
        controlOutline = null,
        ambient = AmbientSpec.AtomicRubidium(
            baseColor = Color(0xFFE7EAEE),
            surfaceTonalColor = Color(0xFFDDE1E6),
            sheenColor = Color(0xFFF7F8FA),
            grainColor = Color(0xFF8E96A2),
            bevelHighlight = Color(0xFFFFFFFF),
            bevelShadow = Color(0xFF8E96A2),
            isDark = false
        )
    ),
    dark = ThemePackVariant(
        isDark = true,
        paper = Color(0xFF0E1116),
        surface = Color(0xFF171C23),
        surfaceTonal = Color(0xFF21252C),
        ink = Color(0xFFEDF1F7),
        signal = Color(0xFFFF5238),
        cleanHue = FixedCleanHue,
        filesHue = FixedFilesHue,
        appsHue = FixedAppsHue,
        hardwareHue = FixedHardwareHue,
        warn = Color(0xFFFFC93C),
        danger = Color(0xFFFF6A3D),
        plate = Color(0xFF21252C),
        onPlate = Color(0xFFEDF1F7),
        plateMuted = mutedForeground(Color(0xFFEDF1F7), Color(0xFF424852), 0.72f, 4.5f),
        dock = Color(0xFF21252C),
        onDock = Color(0xFFEDF1F7),
        onDockMuted = mutedForeground(Color(0xFFEDF1F7), Color(0xFF424852), 0.68f, 4.5f),
        dockSelected = Color(0xFF14171B),
        onDockSelected = Color(0xFFEDF1F7),
        statusBarIconsDark = false,
        controlOutline = null,
        onSignalOverride = Color(0xFF140D0B),
        ambient = AmbientSpec.AtomicRubidium(
            baseColor = Color(0xFF0E1116),
            surfaceTonalColor = Color(0xFF1B212A),
            sheenColor = Color(0xFF4B525D),
            grainColor = Color(0xFF8E96A2),
            bevelHighlight = Color(0xFFFFFFFF),
            bevelShadow = Color(0xFF8E96A2),
            isDark = true
        )
    ),
    effects = ThemeEffects(
        ambientKind = AmbientKind.ATOMIC_RUBIDIUM,
        glow = 0f,
        hexShapes = false,
        pressStyle = ThemePressStyle.SPRING,
        hasBevelHairlines = true,
        hasMetalGradient = true
    ),
    isHighContrast = false,
    isTonalHues = false
)

val RubidiumFlamePack = ThemePack(
    id = ThemePackIds.RUBIDIUM_FLAME,
    name = "Rubidium Flame",
    defaultPolarity = ThemePolarity.DARK,
    light = ThemePackVariant(
        isDark = false,
        paper = Color(0xFFFDF2F5),
        surface = Color(0xFFFFFAFB),
        surfaceTonal = Color(0xFFF5DDE5),
        ink = Color(0xFF1D0D14),
        signal = Color(0xFFC0124F),
        cleanHue = FixedCleanHue,
        filesHue = FixedFilesHue,
        appsHue = FixedAppsHue,
        hardwareHue = Color(0xFFE0527F),
        warn = Color(0xFF9C4D00),
        danger = Color(0xFFC0124F),
        plate = Color(0xFF2A0C18),
        onPlate = Color(0xFFFFEFF4),
        plateMuted = mutedForeground(Color(0xFFFFEFF4), Color(0xFF2A0C18), 0.72f, 4.5f),
        dock = Color(0xFF2A0C18),
        onDock = Color(0xFFFFEFF4),
        onDockMuted = mutedForeground(Color(0xFFFFEFF4), Color(0xFF2A0C18), 0.68f, 4.5f),
        dockSelected = Color(0xFFC0124F),
        onDockSelected = Color(0xFFFFFAFB),
        statusBarIconsDark = false,
        controlOutline = null,
        onSignalOverride = Color(0xFFFFFAFB),
        ambient = AmbientSpec.RubidiumFlame(
            baseColor = Color(0xFFFDF2F5),
            heatBedColor = Color(0xFF5A0A26),
            flameDeep = Color(0xFFE8A0B5),
            flameMid = Color(0xFFE0527F),
            flameViolet = Color(0xFFB04BD9),
            flamePeak = Color(0xFFF6C2E8),
            emberColor = Color(0xFFC0124F),
            isDark = false,
            alphaCap = 0.20f
        )
    ),
    dark = ThemePackVariant(
        isDark = true,
        paper = Color(0xFF120B09),
        surface = Color(0xFF1D110D),
        surfaceTonal = Color(0xFF2A1812),
        ink = Color(0xFFFFEFE5),
        signal = Color(0xFFFF4D87),
        cleanHue = lerp(FixedCleanHue, Color(0xFFFF6A3D), 0.08f),
        filesHue = lerp(FixedFilesHue, Color(0xFFFF6A3D), 0.08f),
        appsHue = FixedAppsHue,
        hardwareHue = Color(0xFFFF4D87),
        warn = Color(0xFFFFB347),
        danger = Color(0xFFB3123F),
        plate = Color(0xFF2A1812),
        onPlate = Color(0xFFFFE7D8),
        plateMuted = mutedForeground(Color(0xFFFFE7D8), Color(0xFF2A1812), 0.72f, 4.5f),
        dock = Color(0xFF2A1812),
        onDock = Color(0xFFFFEFE5),
        onDockMuted = mutedForeground(Color(0xFFFFEFE5), Color(0xFF2A1812), 0.68f, 4.5f),
        dockSelected = Color(0xFFFF4D87),
        onDockSelected = Color(0xFF120B09),
        statusBarIconsDark = false,
        controlOutline = null,
        onSignalOverride = Color(0xFF120B09),
        ambient = AmbientSpec.RubidiumFlame(
            baseColor = Color(0xFF120B09),
            heatBedColor = Color(0xFF5A0A26),
            flameDeep = Color(0xFFB3123F),
            flameMid = Color(0xFFFF4D87),
            flameViolet = Color(0xFFD96BF0),
            flamePeak = Color(0xFFF6D6FF),
            emberColor = Color(0xFFFF4D87),
            isDark = true,
            alphaCap = 0.34f
        )
    ),
    effects = ThemeEffects(
        ambientKind = AmbientKind.RUBIDIUM_FLAME,
        glow = 0.75f,
        hexShapes = false,
        pressStyle = ThemePressStyle.SPRING,
        hasFlameRim = true
    ),
    isHighContrast = false,
    isTonalHues = false
)

val ContrastPack = ThemePack(
    id = ThemePackIds.CONTRAST,
    name = "Contrast",
    defaultPolarity = ThemePolarity.DARK,
    light = ThemePackVariant(
        isDark = false,
        paper = Color(0xFFF6F4EC),
        surface = Color(0xFFFDFCF8),
        surfaceTonal = Color(0xFFE6E2D5),
        ink = Color(0xFF09090B),
        signal = Color(0xFF9E1C00),
        cleanHue = ContrastCleanHue,
        filesHue = ContrastFilesHue,
        appsHue = ContrastAppsHue,
        hardwareHue = ContrastHardwareHue,
        warn = Color(0xFF6B3E00),
        danger = Color(0xFF990024),
        plate = Color(0xFF09090B),
        onPlate = Color(0xFFFFE600),
        plateMuted = Color(0xFFFAFAF5).copy(alpha = 0.92f),
        dock = Color(0xFF09090B),
        onDock = Color(0xFFFAFAF5),
        onDockMuted = Color(0xFFFAFAF5).copy(alpha = 0.88f),
        dockSelected = Color(0xFFFFE600),
        onDockSelected = Color(0xFF09090B),
        statusBarIconsDark = false,
        controlOutline = Color(0xFF09090B),
        onInkOverride = Color(0xFFFAFAF5),
        onSignalOverride = Color(0xFFFAFAF5),
        ambient = AmbientSpec.None
    ),
    dark = ThemePackVariant(
        isDark = true,
        paper = Color(0xFF09090B),
        surface = Color(0xFF16161A),
        surfaceTonal = Color(0xFF222228),
        ink = Color(0xFFFAFAF5),
        signal = Color(0xFFFFE600),
        cleanHue = ContrastCleanHue,
        filesHue = ContrastFilesHue,
        appsHue = ContrastAppsHue,
        hardwareHue = ContrastHardwareHue,
        warn = ContrastDarkWarn,
        danger = ContrastDarkWarn,
        plate = Color(0xFFFFE600),
        onPlate = Color(0xFF09090B),
        plateMuted = Color(0xFF09090B).copy(alpha = 0.92f),
        dock = Color(0xFFFAFAF5),
        onDock = Color(0xFF09090B),
        onDockMuted = Color(0xFF09090B),
        dockSelected = Color(0xFF09090B),
        onDockSelected = Color(0xFFFFE600),
        statusBarIconsDark = true,
        controlOutline = Color(0xFFFAFAF5),
        onInkOverride = Color(0xFF09090B),
        onSignalOverride = Color(0xFF09090B),
        ambient = AmbientSpec.None
    ),
    effects = ThemeEffects(
        ambientKind = AmbientKind.NONE,
        glow = 0f,
        hexShapes = false,
        pressStyle = ThemePressStyle.HARD_SHIFT
    ),
    isHighContrast = true,
    isTonalHues = false
)

val MellowPack = ThemePack(
    id = ThemePackIds.MELLOW,
    name = "Mellow",
    defaultPolarity = ThemePolarity.FOLLOW_SYSTEM,
    light = ThemePackVariant(
        isDark = false,
        paper = Color(0xFFF2F5F3),
        surface = Color(0xFFFAFCFB),
        surfaceTonal = Color(0xFFE2EBE7),
        ink = Color(0xFF1A2321),
        signal = Color(0xFF3F7F74),
        cleanHue = MellowLightCleanHue,
        filesHue = MellowLightFilesHue,
        appsHue = MellowLightAppsHue,
        hardwareHue = MellowLightHardwareHue,
        warn = Color(0xFF966418),
        danger = Color(0xFFB33B2E),
        plate = Color(0xFFD4E4DE),
        onPlate = Color(0xFF1A2321),
        plateMuted = mutedForeground(Color(0xFF1A2321), Color(0xFFD4E4DE), 0.65f, 4.5f),
        dock = Color(0xFFE2EBE7),
        onDock = Color(0xFF1A2321),
        onDockMuted = mutedForeground(Color(0xFF1A2321), Color(0xFFE2EBE7), 0.65f, 4.5f),
        dockSelected = Color(0xFF3F7F74),
        onDockSelected = Color(0xFFFAFCFB),
        statusBarIconsDark = true,
        controlOutline = null,
        ambient = AmbientSpec.None
    ),
    dark = ThemePackVariant(
        isDark = true,
        paper = Color(0xFF101614),
        surface = Color(0xFF181F1D),
        surfaceTonal = Color(0xFF26332F),
        ink = Color(0xFFE1EAE6),
        signal = Color(0xFF7FC4B8),
        cleanHue = MellowDarkCleanHue,
        filesHue = MellowDarkFilesHue,
        appsHue = MellowDarkAppsHue,
        hardwareHue = MellowDarkHardwareHue,
        warn = Color(0xFFE0B866),
        danger = Color(0xFFE58A7E),
        plate = Color(0xFF26332F),
        onPlate = Color(0xFFE1EAE6),
        plateMuted = mutedForeground(Color(0xFFE1EAE6), Color(0xFF26332F), 0.65f, 4.5f),
        dock = Color(0xFF26332F),
        onDock = Color(0xFFE1EAE6),
        onDockMuted = mutedForeground(Color(0xFFE1EAE6), Color(0xFF26332F), 0.65f, 4.5f),
        dockSelected = Color(0xFF7FC4B8),
        onDockSelected = Color(0xFF101614),
        statusBarIconsDark = false,
        controlOutline = null,
        ambient = AmbientSpec.None
    ),
    effects = ThemeEffects(
        ambientKind = AmbientKind.NONE,
        glow = 0f,
        hexShapes = false,
        pressStyle = ThemePressStyle.SPRING
    ),
    isHighContrast = false,
    isTonalHues = true
)

val PaperPalette: RubidiumColorTokens = PaperPack.toColorTokens(
    appearanceMode = AppearanceMode.LIGHT,
    systemDark = false,
    plateStyle = PlateStyle.PACK_DEFAULT
)

fun resolveUseDarkForPack(
    packId: String,
    appearanceMode: AppearanceMode,
    systemDark: Boolean
): Boolean = when (ThemePackIds.normalize(packId)) {
    ThemePackIds.HIVE -> true
    ThemePackIds.PAPER, ThemePackIds.CLOUD, ThemePackIds.SAND -> when (appearanceMode) {
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.SYSTEM -> false
    }
    ThemePackIds.GRAPHITE, ThemePackIds.MOSS, ThemePackIds.CONTRAST, ThemePackIds.RUBIDIUM_FLAME -> when (appearanceMode) {
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.SYSTEM -> true
    }
    ThemePackIds.DYNAMIC, ThemePackIds.MELLOW, ThemePackIds.ATOMIC_RUBIDIUM -> when (appearanceMode) {
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.SYSTEM -> systemDark
    }
    else -> false
}

fun previewThemePack(
    packId: String,
    context: Context
): ThemePack = when (ThemePackIds.normalize(packId)) {
    ThemePackIds.PAPER -> PaperPack
    ThemePackIds.GRAPHITE -> GraphitePack
    ThemePackIds.CLOUD -> CloudPack
    ThemePackIds.MOSS -> MossPack
    ThemePackIds.SAND -> SandPack
    ThemePackIds.DYNAMIC -> buildDynamicPack(context = context)
    ThemePackIds.HIVE -> HivePack
    ThemePackIds.ATOMIC_RUBIDIUM -> AtomicRubidiumPack
    ThemePackIds.RUBIDIUM_FLAME -> RubidiumFlamePack
    ThemePackIds.CONTRAST -> ContrastPack
    ThemePackIds.MELLOW -> MellowPack
    else -> PaperPack
}

fun resolveThemePackTokens(
    packId: String,
    appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    plateStyle: PlateStyle = PlateStyle.PACK_DEFAULT,
    context: Context,
    systemDark: Boolean
): RubidiumColorTokens = previewThemePack(
    packId = packId,
    context = context
).toColorTokens(
    appearanceMode = appearanceMode,
    systemDark = systemDark,
    plateStyle = plateStyle
)

fun previewPaletteTokens(
    packId: String,
    useDark: Boolean,
    context: Context,
    plateStyle: PlateStyle = PlateStyle.PACK_DEFAULT
): RubidiumColorTokens = previewThemePack(
    packId = packId,
    context = context
).toColorTokens(
    appearanceMode = if (useDark) AppearanceMode.DARK else AppearanceMode.LIGHT,
    systemDark = useDark,
    plateStyle = plateStyle
)

fun ThemePack.toColorTokens(
    appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    systemDark: Boolean = false,
    plateStyle: PlateStyle = PlateStyle.PACK_DEFAULT
): RubidiumColorTokens {
    val variant = selectVariant(appearanceMode, systemDark)
    val isDark = variant.isDark
    val paper = variant.paper
    val surface = variant.surface
    val surfaceTonal = variant.surfaceTonal
    val ink = variant.ink
    val signal = variant.signal

    val well = if (isHighContrast) {
        if (isDark) Color(0xFF000000) else Color(0xFFDAD5C5)
    } else if (isDark) {
        lerp(paper, Color(0xFF080706), 0.42f)
    } else {
        lerp(paper, ink, 0.08f)
    }
    val minRatio = if (isHighContrast) 7.0f else 4.5f
    var mutedAlpha = when {
        isHighContrast -> 0.88f
        variant.ambient is AmbientSpec.RubidiumFlame -> 0.76f
        variant.ambient is AmbientSpec.Hive -> 0.72f
        variant.ambient is AmbientSpec.AtomicRubidium -> 0.64f
        else -> 0.60f
    }
    while (
        mutedAlpha < 0.999f && (
            wcagContrastRatio(ink.copy(alpha = mutedAlpha), surface) < minRatio ||
                wcagContrastRatio(ink.copy(alpha = mutedAlpha), paper) < minRatio
            )
    ) {
        mutedAlpha = (mutedAlpha + 0.04f).coerceAtMost(1.0f)
    }
    val muted = ink.copy(alpha = mutedAlpha)
    val lightInk = if (isDark) ink else surface
    val darkInk = if (isDark) paper else ink
    val onInk = variant.onInkOverride ?: pickBestContrastColor(ink, darkInk, lightInk, minRatio)
    val onSignal = variant.onSignalOverride ?: pickBestContrastColor(signal, darkInk, lightInk, minRatio)
    val signalText = variant.signalTextOverride ?: ensureTextSafeSignal(
        signal = signal,
        paper = paper,
        surface = surface,
        ink = ink,
        minRatio = minRatio
    )

    val effectivePlate: Color
    val effectiveOnPlate: Color
    val effectivePlateMuted: Color
    val effectiveStatusBarIconsDark: Boolean

    when (plateStyle) {
        PlateStyle.PACK_DEFAULT -> {
            effectivePlate = variant.plate
            effectiveOnPlate = variant.onPlate
            effectivePlateMuted = variant.plateMuted
            effectiveStatusBarIconsDark = variant.statusBarIconsDark
        }
        PlateStyle.TONAL -> {
            effectivePlate = surfaceTonal
            effectiveOnPlate = pickBestContrastColor(surfaceTonal, darkInk, lightInk, minRatio)
            effectivePlateMuted = mutedForeground(
                effectiveOnPlate,
                surfaceTonal,
                if (isHighContrast) 0.88f else 0.68f,
                minRatio
            )
            effectiveStatusBarIconsDark = effectiveOnPlate.luminance() < 0.24f
        }
        PlateStyle.ACCENT -> {
            effectivePlate = signal
            effectiveOnPlate = onSignal
            effectivePlateMuted = mutedForeground(
                onSignal,
                signal,
                if (isHighContrast) 0.88f else 0.68f,
                minRatio
            )
            effectiveStatusBarIconsDark = onSignal.luminance() < 0.24f
        }
    }

    return RubidiumColorTokens(
        packId = id,
        packName = name,
        isDark = isDark,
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
        controlOutline = variant.controlOutline,
        plate = effectivePlate,
        onPlate = effectiveOnPlate,
        plateMuted = effectivePlateMuted,
        dock = variant.dock,
        onDock = variant.onDock,
        onDockMuted = variant.onDockMuted,
        dockSelected = variant.dockSelected,
        onDockSelected = variant.onDockSelected,
        statusBarIconsDark = effectiveStatusBarIconsDark,
        cleanHue = variant.cleanHue,
        filesHue = variant.filesHue,
        appsHue = variant.appsHue,
        hardwareHue = variant.hardwareHue,
        warn = variant.warn,
        danger = variant.danger,
        effects = effects,
        ambient = variant.ambient,
        isHighContrast = isHighContrast,
        isTonalHues = isTonalHues
    )
}

private fun buildDynamicPack(context: Context): ThemePack {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return ThemePack(
            id = ThemePackIds.DYNAMIC,
            name = "Dynamic",
            defaultPolarity = ThemePolarity.FOLLOW_SYSTEM,
            light = PaperPack.light,
            dark = GraphitePack.dark,
            effects = ThemeEffects()
        )
    }
    return ThemePack(
        id = ThemePackIds.DYNAMIC,
        name = "Dynamic",
        defaultPolarity = ThemePolarity.FOLLOW_SYSTEM,
        light = buildDynamicVariant(useDark = false, context = context),
        dark = buildDynamicVariant(useDark = true, context = context),
        effects = ThemeEffects()
    )
}

private fun buildDynamicVariant(
    useDark: Boolean,
    context: Context
): ThemePackVariant {
    val scheme = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val paper = scheme.background
    val surface = scheme.surfaceContainerLow
    val surfaceTonal = scheme.surfaceContainerHigh
    val ink = scheme.onBackground
    val nearDark = Color(0xFF08080A)
    val nearLight = Color(0xFFFAF9F6)

    val rawPlate = scheme.primaryContainer
    val bestRawOnPlate = listOf(scheme.onPrimaryContainer, ink, paper, surface, nearDark, nearLight)
        .maxBy { wcagContrastRatio(it, rawPlate) }
    val plate = if (wcagContrastRatio(bestRawOnPlate, rawPlate) >= 4.5f) {
        rawPlate
    } else {
        val targetLight = rawPlate.luminance() > 0.18f
        lerp(rawPlate, if (targetLight) nearLight else nearDark, 0.22f)
    }

    val rawSignal = scheme.primary
    val bestRawOnSignal = listOf(scheme.onPrimary, ink, paper, surface, nearDark, nearLight)
        .maxBy { wcagContrastRatio(it, rawSignal) }
    val signal = if (wcagContrastRatio(bestRawOnSignal, rawSignal) >= 4.5f) {
        rawSignal
    } else {
        val targetLight = rawSignal.luminance() > 0.18f
        lerp(rawSignal, if (targetLight) nearLight else nearDark, 0.22f)
    }

    val dock = scheme.surfaceContainerHigh
    val baseVariant = buildStandardVariant(
        isDark = useDark,
        paper = paper,
        surface = surface,
        surfaceTonal = surfaceTonal,
        ink = ink,
        signal = signal,
        plate = plate,
        dock = dock,
        dockSelected = signal
    )

    val onPlate = listOf(scheme.onPrimaryContainer, ink, paper, surface, nearDark, nearLight)
        .maxBy { wcagContrastRatio(it, plate) }
    val onSignal = listOf(scheme.onPrimary, ink, paper, surface, nearDark, nearLight)
        .maxBy { wcagContrastRatio(it, signal) }
    val onDock = listOf(scheme.onSurface, ink, paper, surface, nearDark, nearLight)
        .maxBy { wcagContrastRatio(it, dock) }

    return baseVariant.copy(
        onPlate = onPlate,
        plateMuted = mutedForeground(onPlate, plate, 0.68f, 4.5f),
        onDock = onDock,
        onDockMuted = mutedForeground(onDock, dock, 0.68f, 4.5f),
        onDockSelected = onSignal,
        statusBarIconsDark = onPlate.luminance() < 0.24f
    )
}
