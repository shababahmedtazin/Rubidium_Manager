package com.shabab.rubidium

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.model.AmbientKind
import com.shabab.rubidium.data.model.AppPermissionKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.DensityMode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import com.shabab.rubidium.data.model.NetworkSpeedUnit
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.SimulatedAvailability
import com.shabab.rubidium.data.model.TemperatureUnit
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.data.model.ThemePressStyle
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.ambient.AmbientMotionTier
import com.shabab.rubidium.ui.design.ambient.AmbientSpec
import com.shabab.rubidium.ui.design.ambient.Breath
import com.shabab.rubidium.ui.design.ambient.BudgetGuard
import com.shabab.rubidium.ui.design.ambient.FrameTimeP95Monitor
import com.shabab.rubidium.ui.design.ambient.LivingBudget
import com.shabab.rubidium.ui.design.ambient.estimateAmbientMeanLuminance
import com.shabab.rubidium.ui.design.ambient.resolveAmbientPolicy
import com.shabab.rubidium.ui.design.tokens.AtomicRubidiumPack
import com.shabab.rubidium.ui.design.tokens.CloudPack
import com.shabab.rubidium.ui.design.tokens.ContrastPack
import com.shabab.rubidium.ui.design.tokens.GraphitePack
import com.shabab.rubidium.ui.design.tokens.HivePack
import com.shabab.rubidium.ui.design.tokens.MellowPack
import com.shabab.rubidium.ui.design.tokens.MossPack
import com.shabab.rubidium.ui.design.tokens.PaperPack
import com.shabab.rubidium.ui.design.tokens.RubidiumFlamePack
import com.shabab.rubidium.ui.design.tokens.SandPack
import com.shabab.rubidium.ui.design.tokens.previewPaletteTokens
import com.shabab.rubidium.ui.design.tokens.previewThemePack
import com.shabab.rubidium.ui.design.tokens.resolveThemePackTokens
import com.shabab.rubidium.ui.design.tokens.spacingForDensity
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio
import com.shabab.rubidium.ui.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PreferencesAndDesignAuditTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setupMain() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun resetFormatterUnits() {
        Dispatchers.resetMain()
        Formatters.useFahrenheit = false
        Formatters.useMbps = false
    }

    @Test
    fun `all ThemePacks meet WCAG AA contrast across light dark and plate styles`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        ThemePackIds.ALL.forEach { packId ->
            listOf(false, true).forEach { dark ->
                PlateStyle.entries.forEach { style ->
                    val tokens = previewPaletteTokens(
                        packId = packId,
                        useDark = dark,
                        context = context,
                        plateStyle = style
                    )
                    val minRatio = if (tokens.isHighContrast) 7.0f else 4.5f
                    val inkOnPaper = wcagContrastRatio(tokens.ink, tokens.paper)
                    val inkOnSurface = wcagContrastRatio(tokens.ink, tokens.surface)
                    val inkOnTonal = wcagContrastRatio(tokens.ink, tokens.surfaceTonal)
                    val mutedOnSurface = wcagContrastRatio(tokens.muted, tokens.surface)
                    val signalTextOnPaper = wcagContrastRatio(tokens.signalText, tokens.paper)
                    val signalTextOnSurface = wcagContrastRatio(tokens.signalText, tokens.surface)
                    val onSignalRatio = wcagContrastRatio(tokens.onSignal, tokens.signal)
                    val onPlateRatio = wcagContrastRatio(tokens.onPlate, tokens.plate)
                    val plateMutedRatio = wcagContrastRatio(tokens.plateMuted, tokens.plate)
                    val onDockRatio = wcagContrastRatio(tokens.onDock, tokens.dock)
                    val onDockMutedRatio = wcagContrastRatio(tokens.onDockMuted, tokens.dock)
                    val onDockSelectedRatio = wcagContrastRatio(tokens.onDockSelected, tokens.dockSelected)

                    assertTrue("$packId dark=$dark style=$style ink/paper=$inkOnPaper", inkOnPaper >= minRatio)
                    assertTrue("$packId dark=$dark style=$style ink/surface=$inkOnSurface", inkOnSurface >= minRatio)
                    assertTrue("$packId dark=$dark style=$style ink/tonal=$inkOnTonal", inkOnTonal >= minRatio)
                    assertTrue("$packId dark=$dark style=$style muted/surface=$mutedOnSurface", mutedOnSurface >= minRatio)
                    assertTrue("$packId dark=$dark style=$style signalText/paper=$signalTextOnPaper", signalTextOnPaper >= minRatio)
                    assertTrue("$packId dark=$dark style=$style signalText/surface=$signalTextOnSurface", signalTextOnSurface >= minRatio)
                    assertTrue("$packId dark=$dark style=$style onSignal=$onSignalRatio", onSignalRatio >= minRatio)
                    assertTrue("$packId dark=$dark style=$style onPlate=$onPlateRatio", onPlateRatio >= minRatio)
                    assertTrue("$packId dark=$dark style=$style plateMuted=$plateMutedRatio", plateMutedRatio >= minRatio)
                    assertTrue("$packId dark=$dark style=$style onDock=$onDockRatio", onDockRatio >= minRatio)
                    assertTrue("$packId dark=$dark style=$style onDockMuted=$onDockMutedRatio", onDockMutedRatio >= minRatio)
                    assertTrue("$packId dark=$dark style=$style onDockSelected=$onDockSelectedRatio", onDockSelectedRatio >= minRatio)
                    assertEquals(
                        "$packId dark=$dark style=$style statusBarIconsDark",
                        tokens.onPlate.luminance() < 0.24f,
                        tokens.statusBarIconsDark
                    )

                    val toolHues = listOf(
                        "cleanHue" to tokens.cleanHue,
                        "filesHue" to tokens.filesHue,
                        "appsHue" to tokens.appsHue,
                        "hardwareHue" to tokens.hardwareHue,
                        "warn" to tokens.warn,
                        "danger" to tokens.danger
                    )
                    toolHues.forEach { (hueName, hueColor) ->
                        val fg = tokens.onHue(hueColor)
                        val ratio = wcagContrastRatio(fg, hueColor)
                        val subtleFg = tokens.mutedOn(hueColor, fg)
                        val subtleRatio = wcagContrastRatio(subtleFg, hueColor)
                        assertTrue("$packId dark=$dark $hueName onHue=$ratio", ratio >= minRatio)
                        assertTrue("$packId dark=$dark $hueName subtleOnHue=$subtleRatio", subtleRatio >= minRatio)
                    }
                }
            }
        }

        // Standard 6 packs + Mellow remain flat without ambient shaders/glow/control outlines
        (ThemePackIds.STANDARD + ThemePackIds.MELLOW).forEach { packId ->
            listOf(false, true).forEach { dark ->
                val t = previewPaletteTokens(packId = packId, useDark = dark, context = context)
                assertEquals("$packId effects.ambientKind", AmbientKind.NONE, t.effects.ambientKind)
                assertEquals("$packId ambient", AmbientSpec.None, t.ambient)
                assertEquals("$packId effects.glow", 0f, t.effects.glow, 0.001f)
                assertFalse("$packId effects.hexShapes", t.effects.hexShapes)
                assertNull("$packId controlOutline", t.controlOutline)
            }
        }

        assertEquals(Color(0xFFF2EFE7), PaperPack.light!!.paper)
        assertEquals(Color(0xFF141311), PaperPack.light!!.ink)
        assertEquals(Color(0xFFFF4A1C), PaperPack.light!!.signal)
        assertEquals(Color(0xFF100F0E), GraphitePack.dark!!.paper)
        assertEquals(Color(0xFF262421), GraphitePack.dark!!.plate)
        assertEquals(Color(0xFFECEFF4), CloudPack.light!!.paper)
        assertEquals(Color(0xFF0D1210), MossPack.dark!!.paper)
        assertEquals(Color(0xFFEFE6D8), SandPack.light!!.paper)
        assertEquals(Color(0xFF0E7C66), SandPack.light!!.signal)

        val graphiteDefault = resolveThemePackTokens(
            packId = ThemePackIds.GRAPHITE,
            appearanceMode = AppearanceMode.SYSTEM,
            context = context,
            systemDark = false
        )
        assertTrue(graphiteDefault.isDark)
        val paperLight = resolveThemePackTokens(
            packId = ThemePackIds.PAPER,
            appearanceMode = AppearanceMode.LIGHT,
            context = context,
            systemDark = true
        )
        assertFalse(paperLight.isDark)
    }

    @Test
    fun `Contrast pack enforces 7 to 1 AAA contrast, control outlines, and HardShift across light and dark`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        assertTrue(ContrastPack.supportsAppearanceToggle)

        listOf(AppearanceMode.LIGHT, AppearanceMode.DARK).forEach { mode ->
            val tokens = resolveThemePackTokens(
                packId = ThemePackIds.CONTRAST,
                appearanceMode = mode,
                plateStyle = PlateStyle.PACK_DEFAULT,
                context = context,
                systemDark = mode == AppearanceMode.DARK
            )
            assertEquals(mode == AppearanceMode.DARK, tokens.isDark)
            assertEquals(ThemePressStyle.HARD_SHIFT, tokens.effects.pressStyle)
            assertEquals(AmbientKind.NONE, tokens.effects.ambientKind)
            assertEquals(0f, tokens.effects.glow, 0.001f)
            assertNotNull(tokens.controlOutline)
            assertTrue(contrastRatio(tokens.ink, tokens.paper) >= 7.0f)
            assertTrue(contrastRatio(tokens.ink, tokens.surface) >= 7.0f)
            assertTrue(contrastRatio(tokens.ink, tokens.surfaceTonal) >= 7.0f)
            assertTrue(contrastRatio(tokens.muted, tokens.surface) >= 7.0f)
            assertTrue(contrastRatio(tokens.signalText, tokens.paper) >= 7.0f)
            assertTrue(contrastRatio(tokens.onPlate, tokens.plate) >= 7.0f)
            assertTrue(contrastRatio(tokens.plateMuted, tokens.plate) >= 7.0f)
            assertTrue(contrastRatio(tokens.onDock, tokens.dock) >= 7.0f)
            assertTrue(contrastRatio(tokens.onDockSelected, tokens.dockSelected) >= 7.0f)
        }

        val normalizedVoltage = resolveThemePackTokens(
            packId = "voltage",
            appearanceMode = AppearanceMode.DARK,
            context = context,
            systemDark = true
        )
        assertEquals(ThemePackIds.CONTRAST, normalizedVoltage.packId)
    }

    @Test
    fun `Hive stays single dark pack while Flame, Atomic Rubidium, and Mellow support appearance toggle and normalize legacy ids`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        assertFalse(HivePack.supportsAppearanceToggle)
        assertTrue(RubidiumFlamePack.supportsAppearanceToggle)
        assertTrue(AtomicRubidiumPack.supportsAppearanceToggle)
        assertTrue(MellowPack.supportsAppearanceToggle)

        val hiveFromLight = resolveThemePackTokens(
            packId = "honeycomb",
            appearanceMode = AppearanceMode.LIGHT,
            plateStyle = PlateStyle.PACK_DEFAULT,
            context = context,
            systemDark = false
        )
        assertEquals(ThemePackIds.HIVE, hiveFromLight.packId)
        assertTrue(hiveFromLight.isDark)
        assertEquals(AmbientKind.HIVE, hiveFromLight.effects.ambientKind)
        assertTrue(hiveFromLight.ambient is AmbientSpec.Hive)
        assertTrue(hiveFromLight.effects.hexShapes)
        assertTrue(hiveFromLight.effects.hasCombRim)
        assertEquals(Color.Transparent, hiveFromLight.screenBackdrop)
        assertEquals(Color(0xFF140C03), HivePack.dark!!.paper)
        assertEquals(Color(0xFFFFB000), HivePack.dark!!.signal)

        val flameDefaultSystem = resolveThemePackTokens(
            packId = ThemePackIds.RUBIDIUM_FLAME,
            appearanceMode = AppearanceMode.SYSTEM,
            plateStyle = PlateStyle.PACK_DEFAULT,
            context = context,
            systemDark = false
        )
        assertTrue(flameDefaultSystem.isDark)
        assertEquals(AmbientKind.RUBIDIUM_FLAME, flameDefaultSystem.effects.ambientKind)
        assertTrue(flameDefaultSystem.effects.hasFlameRim)

        val flameLightBlush = resolveThemePackTokens(
            packId = ThemePackIds.RUBIDIUM_FLAME,
            appearanceMode = AppearanceMode.LIGHT,
            plateStyle = PlateStyle.PACK_DEFAULT,
            context = context,
            systemDark = true
        )
        assertFalse(flameLightBlush.isDark)
        assertEquals(Color(0xFFFDF2F5), flameLightBlush.paper)
        assertEquals(Color(0xFFC0124F), flameLightBlush.signal)
        val darkFlameSpec = flameDefaultSystem.ambient as AmbientSpec.RubidiumFlame
        val lightFlameSpec = flameLightBlush.ambient as AmbientSpec.RubidiumFlame
        assertEquals(0.34f, darkFlameSpec.alphaCap, 0.001f)
        assertEquals(0.20f, lightFlameSpec.alphaCap, 0.001f)
        assertEquals(Color(0xFFD96BF0), darkFlameSpec.flameViolet)
        assertEquals(Color(0xFFF6D6FF), darkFlameSpec.flamePeak)
        assertEquals(Color(0xFFB04BD9), lightFlameSpec.flameViolet)
        assertEquals(Color(0xFFF6C2E8), lightFlameSpec.flamePeak)

        val atomicLight = resolveThemePackTokens(
            packId = ThemePackIds.ATOMIC_RUBIDIUM,
            appearanceMode = AppearanceMode.LIGHT,
            context = context,
            systemDark = false
        )
        val atomicDark = resolveThemePackTokens(
            packId = ThemePackIds.ATOMIC_RUBIDIUM,
            appearanceMode = AppearanceMode.DARK,
            context = context,
            systemDark = false
        )
        assertFalse(atomicLight.isDark)
        assertTrue(atomicDark.isDark)
        assertTrue(atomicLight.effects.hasBevelHairlines)
        assertTrue(atomicDark.effects.hasMetalGradient)
        assertTrue(atomicLight.ambient is AmbientSpec.AtomicRubidium)
        assertTrue(atomicDark.ambient is AmbientSpec.AtomicRubidium)
    }

    @Test
    fun `LivingBudget enforces breathing periods, luminance budgets, 2x hard cap, and monotonic bezier`() {
        assertTrue(LivingBudget.BREATH_CYCLE_SEC in 4.0f..6.0f)
        assertTrue(LivingBudget.METAL_DRIFT_CYCLE_SEC in 8.0f..14.0f)
        assertTrue(LivingBudget.TRAVELING_INTERVAL_SEC >= 9.0f)
        assertEquals(2, LivingBudget.MAX_MOVING_FEATURES)

        val subtleBase = LivingBudget.breathAmplitude(
            isFlame = false,
            strength = LivingStrength.SUBTLE,
            mode = LivingBackgroundMode.ON,
            tier = AmbientMotionTier.FULL
        )
        val vividBase = LivingBudget.breathAmplitude(
            isFlame = false,
            strength = LivingStrength.VIVID,
            mode = LivingBackgroundMode.ON,
            tier = AmbientMotionTier.FULL
        )
        val subtleFlame = LivingBudget.breathAmplitude(
            isFlame = true,
            strength = LivingStrength.SUBTLE,
            mode = LivingBackgroundMode.ON,
            tier = AmbientMotionTier.FULL
        )
        val vividFlame = LivingBudget.breathAmplitude(
            isFlame = true,
            strength = LivingStrength.VIVID,
            mode = LivingBackgroundMode.ON,
            tier = AmbientMotionTier.FULL
        )
        assertTrue(subtleBase <= 0.03f)
        assertTrue(vividBase <= 0.06f)
        assertTrue(subtleFlame <= 0.05f)
        assertTrue(vividFlame <= 0.10f)

        val offAmp = LivingBudget.breathAmplitude(
            isFlame = true,
            strength = LivingStrength.VIVID,
            mode = LivingBackgroundMode.OFF,
            tier = AmbientMotionTier.FULL
        )
        assertEquals(0f, offAmp, 0.0001f)

        // Verify LivingBudget data holder & hard 2x cap
        val overCapped = LivingBudget(strengthMultiplier = 5.0f)
        assertEquals(2.0f, overCapped.cappedMultiplier, 0.001f)
        assertEquals(0.06f, overCapped.amplitude(LivingBudget.Subtle.maxMeanLumaSwing), 0.0001f)
        assertEquals(1.5f, LivingBudget.Subtle.maxGpuMs, 0.001f)
        assertEquals(2, LivingBudget.Subtle.maxSimultaneousFeatures)

        // Ensure Breath(periodSec) ranges [-1, 1] and cubic-bezier(0.45, 0, 0.55, 1) is monotonic
        assertEquals(-1f, Breath.sampleAt(0f, 5f), 1e-4f)
        assertEquals(0f, Breath.sampleAt(1.25f, 5f), 1e-3f)
        assertEquals(1f, Breath.sampleAt(2.5f, 5f), 1e-4f)
        assertEquals(0f, Breath.sampleAt(3.75f, 5f), 1e-3f)

        var prev = 0f
        for (i in 0..20) {
            val v = Breath.cubicBezier045(i / 20f)
            assertTrue("cubicBezier045 must be monotonic", v >= prev - 1e-5f)
            prev = v
        }
        assertEquals(0f, Breath.cubicBezier045(0f), 1e-4f)
        assertEquals(1f, Breath.cubicBezier045(1f), 1e-4f)
    }

    @Test
    fun `BudgetGuard logs warnings on swing or feature violations and logs p95 frame cost only in debug`() {
        val logs = mutableListOf<Pair<Boolean, String>>()
        val debugGuard = BudgetGuard(isDebugBuild = true) { warn, _, msg ->
            logs.add(warn to msg)
        }
        val subtle = LivingBudget.Subtle

        // Sample once per second over a full 5s breath with an excessive swing (0.12 > 0.03) and 3 features (> 2)
        debugGuard.maybeSample(AmbientKind.HIVE, 0.0f, 5.0f, 0.05f, 1, subtle, false, 1.1f)
        debugGuard.maybeSample(AmbientKind.HIVE, 1.0f, 5.0f, 0.11f, 3, subtle, false, 1.1f)
        debugGuard.maybeSample(AmbientKind.HIVE, 2.0f, 5.0f, 0.17f, 2, subtle, false, 1.1f)
        debugGuard.maybeSample(AmbientKind.HIVE, 3.0f, 5.0f, 0.12f, 2, subtle, false, 1.1f)
        debugGuard.maybeSample(AmbientKind.HIVE, 4.0f, 5.0f, 0.06f, 2, subtle, false, 1.1f)
        debugGuard.maybeSample(AmbientKind.HIVE, 5.0f, 5.0f, 0.05f, 2, subtle, false, 1.1f)

        assertTrue(debugGuard.violationCount >= 2)
        assertTrue(logs.any { it.first && it.second.contains("simultaneous features") })
        assertTrue(logs.any { it.first && it.second.contains("luminance swing") })
        assertTrue(logs.any { it.second.contains("p95 frame cost") })

        // Release builds stay completely silent
        val releaseLogs = mutableListOf<String>()
        val releaseGuard = BudgetGuard(isDebugBuild = false) { _, _, msg -> releaseLogs.add(msg) }
        releaseGuard.maybeSample(AmbientKind.HIVE, 0f, 5f, 0.05f, 5, subtle, false, 9.0f)
        releaseGuard.maybeSample(AmbientKind.HIVE, 5f, 5f, 0.90f, 5, subtle, false, 9.0f)
        assertEquals(0, releaseGuard.violationCount)
        assertTrue(releaseLogs.isEmpty())
    }

    @Test
    fun `AmbientPolicy freezes on background, screen off, power save, or reduced motion and FrameTimeP95Monitor downgrades`() {
        val fullShader = resolveAmbientPolicy(
            mode = LivingBackgroundMode.ON,
            strength = LivingStrength.BALANCED,
            isResumed = true,
            isWindowFocused = true,
            isScreenOn = true,
            animatorScaleZero = false,
            reducedMotion = false,
            isPowerSaveMode = false,
            adaptiveDowngradeTier = AmbientMotionTier.FULL,
            usesShader = true
        )
        assertEquals(AmbientMotionTier.FULL, fullShader.tier)
        assertEquals(30f, fullShader.targetFps, 0.01f)
        assertEquals(1.5f, fullShader.strengthMultiplier, 0.01f)

        val fallbackReduced = resolveAmbientPolicy(
            mode = LivingBackgroundMode.REDUCED,
            strength = LivingStrength.VIVID,
            isResumed = true,
            isWindowFocused = true,
            isScreenOn = true,
            animatorScaleZero = false,
            reducedMotion = false,
            isPowerSaveMode = false,
            adaptiveDowngradeTier = AmbientMotionTier.FULL,
            usesShader = false
        )
        assertEquals(AmbientMotionTier.REDUCED, fallbackReduced.tier)
        assertEquals(15f, fallbackReduced.targetFps, 0.01f)
        assertEquals(1.0f, fallbackReduced.strengthMultiplier, 0.01f)

        val shaderReduced = resolveAmbientPolicy(
            mode = LivingBackgroundMode.REDUCED,
            strength = LivingStrength.SUBTLE,
            isResumed = true,
            isWindowFocused = true,
            isScreenOn = true,
            animatorScaleZero = false,
            reducedMotion = false,
            isPowerSaveMode = false,
            adaptiveDowngradeTier = AmbientMotionTier.FULL,
            usesShader = true
        )
        assertEquals(AmbientMotionTier.REDUCED, shaderReduced.tier)
        assertEquals(15f, shaderReduced.targetFps, 0.01f)

        val frozenCases = listOf(
            resolveAmbientPolicy(LivingBackgroundMode.OFF, LivingStrength.SUBTLE, true, true, true, false, false, false, AmbientMotionTier.FULL, true),
            resolveAmbientPolicy(LivingBackgroundMode.ON, LivingStrength.SUBTLE, false, true, true, false, false, false, AmbientMotionTier.FULL, true),
            resolveAmbientPolicy(LivingBackgroundMode.ON, LivingStrength.SUBTLE, true, false, true, false, false, false, AmbientMotionTier.FULL, true),
            resolveAmbientPolicy(LivingBackgroundMode.ON, LivingStrength.SUBTLE, true, true, false, false, false, false, AmbientMotionTier.FULL, true),
            resolveAmbientPolicy(LivingBackgroundMode.ON, LivingStrength.SUBTLE, true, true, true, true, false, false, AmbientMotionTier.FULL, true),
            resolveAmbientPolicy(LivingBackgroundMode.ON, LivingStrength.SUBTLE, true, true, true, false, true, false, AmbientMotionTier.FULL, true),
            resolveAmbientPolicy(LivingBackgroundMode.ON, LivingStrength.SUBTLE, true, true, true, false, false, true, AmbientMotionTier.FULL, true)
        )
        frozenCases.forEach { p ->
            assertEquals(AmbientMotionTier.FROZEN, p.tier)
            assertEquals(0f, p.targetFps, 0.01f)
            assertEquals(0f, p.strengthMultiplier, 0.01f)
        }

        // FrameTimeP95Monitor: sustained >12ms for 3s drops FULL -> REDUCED -> FROZEN
        val monitor = FrameTimeP95Monitor()
        assertEquals(AmbientMotionTier.FULL, monitor.currentTier)
        repeat(95) {
            monitor.recordFrame(drawTimeMs = 14f, frameDeltaMs = 40f)
        }
        assertEquals(AmbientMotionTier.REDUCED, monitor.currentTier)
        repeat(95) {
            monitor.recordFrame(drawTimeMs = 15f, frameDeltaMs = 40f)
        }
        assertEquals(AmbientMotionTier.FROZEN, monitor.currentTier)
    }

    @Test
    fun `Hive comb obeys 6s breath, 8s pulse, 320dp origin glow, legibility cap, BudgetGuard, and 4_5 to 1 text contrast`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val tokens = resolveThemePackTokens(
            packId = ThemePackIds.HIVE,
            appearanceMode = AppearanceMode.DARK,
            plateStyle = PlateStyle.PACK_DEFAULT,
            context = context,
            systemDark = true
        )
        val hiveSpec = tokens.ambient as AmbientSpec.Hive

        // Constants check: 6s breath, 8s pulse, 200dp/s, sigma 64dp, +0.12 extra, glow <= 320dp, 0.08 dark / 0.10 light
        assertEquals(6.0f, LivingBudget.HIVE_BREATH_CYCLE_SEC, 0.001f)
        assertEquals(8.0f, LivingBudget.HIVE_PULSE_INTERVAL_SEC, 0.001f)
        assertEquals(200.0f, LivingBudget.HIVE_PULSE_SPEED_DP_PER_SEC, 0.001f)
        assertEquals(64.0f, LivingBudget.HIVE_PULSE_SIGMA_DP, 0.001f)
        assertEquals(0.12f, LivingBudget.HIVE_PULSE_EXTRA_ALPHA, 0.001f)
        assertEquals(0.10f, LivingBudget.HIVE_BREATH_LINE_MOD, 0.001f)
        assertTrue(LivingBudget.HIVE_ORIGIN_GLOW_MAX_RADIUS_DP <= 320.0f)
        assertEquals(0.07f, hiveSpec.baseLineAlpha, 0.001f)
        assertEquals(0.08f, hiveSpec.originGlowAlpha, 0.001f)

        val lightHive = AmbientSpec.Hive(
            baseColor = Color(0xFFF6F1E6),
            combLineColor = Color(0xFF4F380E),
            glowColor = Color(0xFFFFB000),
            isDark = false
        )
        assertEquals(0.10f, lightHive.baseLineAlpha, 0.001f)
        assertEquals(0.10f, lightHive.originGlowAlpha, 0.001f)

        // Pulse ring radius sweeps at 200dp/s and resets every 8s
        assertEquals(0f, LivingBudget.hivePulseRadiusDp(0f), 0.01f)
        assertEquals(600f, LivingBudget.hivePulseRadiusDp(3f), 0.01f)
        assertEquals(200f, LivingBudget.hivePulseRadiusDp(9f), 0.01f)

        // Vertical legibility mask: 1.0 down to 30%, fading to 0.25 at bottom
        assertEquals(1.0f, LivingBudget.hiveLegibilityVerticalMask(0.0f), 0.001f)
        assertEquals(1.0f, LivingBudget.hiveLegibilityVerticalMask(0.30f), 0.001f)
        assertTrue(LivingBudget.hiveLegibilityVerticalMask(0.65f) in 0.45f..0.75f)
        assertEquals(0.25f, LivingBudget.hiveLegibilityVerticalMask(1.0f), 0.001f)

        // Top region uncapped at Subtle: dark 0.07 -> ~0.197, light 0.10 -> ~0.230
        val subtle = LivingBudget.Subtle
        val darkPeakTop = LivingBudget.hiveLineAlpha(0.07f, breathSample = 1f, ringEnvelope = 1f, uvX = 0.5f, uvY = 0.15f, budget = subtle)
        val lightPeakTop = LivingBudget.hiveLineAlpha(0.10f, breathSample = 1f, ringEnvelope = 1f, uvX = 0.5f, uvY = 0.15f, budget = subtle)
        assertTrue("Dark peak top=$darkPeakTop", darkPeakTop in 0.18f..0.21f)
        assertTrue("Light peak top=$lightPeakTop", lightPeakTop in 0.21f..0.24f)

        // Strength multipliers: Balanced 1.5x, Vivid 2.0x capped, Off 0x, Reduced 0.5x
        val balanced = LivingBudget.forPolicy(LivingStrength.BALANCED, LivingBackgroundMode.ON, AmbientMotionTier.FULL)
        val vivid = LivingBudget.forPolicy(LivingStrength.VIVID, LivingBackgroundMode.ON, AmbientMotionTier.FULL)
        val reduced = LivingBudget.forPolicy(LivingStrength.SUBTLE, LivingBackgroundMode.REDUCED, AmbientMotionTier.REDUCED)
        val off = LivingBudget.forPolicy(LivingStrength.VIVID, LivingBackgroundMode.OFF, AmbientMotionTier.FROZEN)
        assertEquals(0.18f, balanced.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA), 0.001f)
        assertEquals(0.24f, vivid.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA), 0.001f)
        assertEquals(0.06f, reduced.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA), 0.001f)
        assertEquals(0f, off.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA), 0.001f)

        // ListRow text zone: never exceeds 0.12 at pulse peak across Subtle, Balanced, and Vivid
        listOf(subtle, balanced, vivid).forEach { b ->
            listOf(0.06f, 0.25f, 0.50f, 0.75f, 0.94f).forEach { x ->
                listOf(0.32f, 0.45f, 0.65f, 0.90f).forEach { y ->
                    val darkAlpha = LivingBudget.hiveLineAlpha(0.07f, 1f, 1f, x, y, b)
                    val lightAlpha = LivingBudget.hiveLineAlpha(0.10f, 1f, 1f, x, y, b)
                    assertTrue("Dark ListRow line alpha exceeded 0.12 at ($x,$y): $darkAlpha", darkAlpha <= 0.1201f)
                    assertTrue("Light ListRow line alpha exceeded 0.12 at ($x,$y): $lightAlpha", lightAlpha <= 0.1201f)
                }
            }
        }

        // Verify BudgetGuard reports 0 violations across a full 12s cycle for Subtle, Balanced, and Vivid
        listOf(subtle, balanced, vivid).forEach { activeBudget ->
            val guard = BudgetGuard(isDebugBuild = true) { _, _, _ -> }
            for (sec in 0..12) {
                val t = sec.toFloat()
                val breathSample = Breath.sampleAt(t, LivingBudget.HIVE_BREATH_CYCLE_SEC)
                val ringDp = LivingBudget.hivePulseRadiusDp(t)
                val travelProgress = if (ringDp <= 1050f) (ringDp / 900f).coerceIn(0f, 1f) else -1f
                val meanLuma = estimateAmbientMeanLuminance(
                    spec = hiveSpec,
                    breathSample = breathSample,
                    travelProgress = travelProgress,
                    budget = activeBudget
                )
                val features = if (travelProgress >= 0f) 2 else 1
                guard.maybeSample(
                    kind = AmbientKind.HIVE,
                    clockSec = t,
                    breathPeriodSec = LivingBudget.HIVE_BREATH_CYCLE_SEC,
                    meanLuminance = meanLuma,
                    simultaneousFeatures = features,
                    budget = activeBudget,
                    isFlame = false,
                    p95FrameCostMs = 0.9f
                )
            }
            assertEquals("Expected 0 BudgetGuard violations for mult=${activeBudget.cappedMultiplier}", 0, guard.violationCount)
        }

        // Measure text contrast over the brightest ListRow pulse frame pixel (base + glow peak + max 0.12 line)
        val worstBgAfterGlow = blendOver(
            fg = hiveSpec.glowColor,
            fgAlpha = hiveSpec.originGlowAlpha * (1f + vivid.amplitude(LivingBudget.HIVE_BREATH_LINE_MOD)),
            bg = hiveSpec.baseColor
        )
        val brightestListRowBg = blendOver(
            fg = hiveSpec.combLineColor,
            fgAlpha = LivingBudget.HIVE_LIST_ROW_MAX_LINE_ALPHA,
            bg = worstBgAfterGlow
        )
        assertTrue("ink contrast over brightest pulse", contrastRatio(tokens.ink, brightestListRowBg) >= 4.5f)
        assertTrue("muted contrast over brightest pulse", contrastRatio(tokens.muted, brightestListRowBg) >= 4.5f)
        assertTrue("signalText contrast over brightest pulse", contrastRatio(tokens.signalText, brightestListRowBg) >= 4.5f)
    }

    @Test
    fun `Atomic Rubidium enforces env ramp stops, text-safe luminance clamps, 12s passing light, and BudgetGuard`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val lightTokens = resolveThemePackTokens(
            packId = ThemePackIds.ATOMIC_RUBIDIUM,
            appearanceMode = AppearanceMode.LIGHT,
            plateStyle = PlateStyle.PACK_DEFAULT,
            context = context,
            systemDark = false
        )
        val darkTokens = resolveThemePackTokens(
            packId = ThemePackIds.ATOMIC_RUBIDIUM,
            appearanceMode = AppearanceMode.DARK,
            plateStyle = PlateStyle.PACK_DEFAULT,
            context = context,
            systemDark = true
        )

        assertTrue(lightTokens.statusBarIconsDark)
        assertFalse(darkTokens.statusBarIconsDark)
        assertEquals(lightTokens.ink, lightTokens.onPlate)
        assertEquals(darkTokens.ink, darkTokens.onPlate)
        assertTrue(lightTokens.effects.hasMetalGradient)
        assertTrue(darkTokens.effects.hasMetalGradient)

        // Exact env(s) ramp stops in light mode (#F7F8FA -> #BFC5CD) and text-safe clamps across 0..1
        assertEquals(0xFFF7F8FA.toInt(), LivingBudget.atomicEnvRampArgb(0.00f, isDark = false))
        assertEquals(0xFFC9CED5.toInt(), LivingBudget.atomicEnvRampArgb(0.30f, isDark = false))
        assertEquals(0xFFBFC5CD.toInt(), LivingBudget.atomicEnvRampArgb(0.68f, isDark = false))
        assertEquals(0xFFF3F5F8.toInt(), LivingBudget.atomicEnvRampArgb(0.9999f, isDark = false))

        for (i in 0..40) {
            val s = i / 40f
            val clampedLight = Color(LivingBudget.atomicEnvRampArgb(s, isDark = false, textSafeClamp = true))
            val clampedDark = Color(LivingBudget.atomicEnvRampArgb(s, isDark = true, textSafeClamp = true))
            assertTrue(
                "Light metal background too dark at s=$s: ratio=${contrastRatio(lightTokens.ink, clampedLight)}",
                contrastRatio(lightTokens.ink, clampedLight) >= 4.5f
            )
            assertTrue(
                "Dark metal background too bright at s=$s: ratio=${contrastRatio(darkTokens.ink, clampedDark)}",
                contrastRatio(darkTokens.ink, clampedDark) >= 4.5f
            )
        }

        // 12s passing light window (1.8s eased active, rest outside)
        assertEquals(0.0f, LivingBudget.atomicPassingLightProgress(0.0f), 0.01f)
        assertTrue(LivingBudget.atomicPassingLightProgress(0.9f) in 0.40f..0.60f)
        assertEquals(-1f, LivingBudget.atomicPassingLightProgress(2.5f), 0.001f)
        assertEquals(-1f, LivingBudget.atomicPassingLightProgress(11.9f), 0.001f)
        assertTrue(LivingBudget.atomicPassingLightProgress(12.9f) in 0.40f..0.60f)

        // BudgetGuard across a full 15s cycle for both light and dark satin background (<= 2.5% swing <= 3% budget)
        val subtle = LivingBudget.Subtle
        val vivid = LivingBudget.forPolicy(LivingStrength.VIVID, LivingBackgroundMode.ON, AmbientMotionTier.FULL)
        listOf(lightTokens.ambient as AmbientSpec.AtomicRubidium, darkTokens.ambient as AmbientSpec.AtomicRubidium).forEach { spec ->
            listOf(subtle, vivid).forEach { budget ->
                val guard = BudgetGuard(isDebugBuild = true) { _, _, _ -> }
                for (sec in 0..15) {
                    val t = sec.toFloat()
                    val breath = Breath.sampleAt(t, LivingBudget.ATOMIC_CONTRAST_BREATH_SEC)
                    val travelP = LivingBudget.atomicPassingLightProgress(t)
                    val luma = estimateAmbientMeanLuminance(spec, breath, travelP, budget)
                    guard.maybeSample(
                        kind = AmbientKind.ATOMIC_RUBIDIUM,
                        clockSec = t,
                        breathPeriodSec = LivingBudget.ATOMIC_CONTRAST_BREATH_SEC,
                        meanLuminance = luma,
                        simultaneousFeatures = if (travelP >= 0f) 2 else 1,
                        budget = budget,
                        isFlame = false,
                        p95FrameCostMs = 0.85f
                    )
                }
                assertEquals(0, guard.violationCount)
            }
        }
    }

    @Test
    fun `Rubidium Flame enforces 28 percent or 240dp region, 5_5s breath, 9 to 14s gusts, ember bounds, BudgetGuard, and contrast`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val darkTokens = resolveThemePackTokens(
            packId = ThemePackIds.RUBIDIUM_FLAME,
            appearanceMode = AppearanceMode.DARK,
            context = context,
            systemDark = true
        )
        val lightTokens = resolveThemePackTokens(
            packId = ThemePackIds.RUBIDIUM_FLAME,
            appearanceMode = AppearanceMode.LIGHT,
            context = context,
            systemDark = false
        )
        val darkSpec = darkTokens.ambient as AmbientSpec.RubidiumFlame
        val lightSpec = lightTokens.ambient as AmbientSpec.RubidiumFlame

        // Region bounds: min(28% height, 240dp)
        assertEquals(168f, LivingBudget.flameRegionHeightPx(600f, 240f), 0.01f)
        assertEquals(240f, LivingBudget.flameRegionHeightPx(1200f, 240f), 0.01f)

        // Breathing & plate heat line constants
        assertEquals(5.5f, LivingBudget.FLAME_BREATH_CYCLE_SEC, 0.001f)
        assertEquals(0.06f, LivingBudget.FLAME_HEIGHT_BREATH_MOD, 0.001f)
        assertEquals(0.10f, LivingBudget.FLAME_ALPHA_BREATH_MOD, 0.001f)
        assertEquals(0.32f, LivingBudget.FLAME_PLATE_LINE_ALPHA, 0.001f)
        assertEquals(0.14f, LivingBudget.FLAME_HEAT_BED_ALPHA, 0.001f)

        // Verify 9..14s gust intervals and 2.4s active duration over 0..110s
        val activeWindows = mutableListOf<Pair<Float, Float>>()
        var inWindow = false
        var windowStart = 0f
        var prevGust = -1f
        for (step in 0..1100) {
            val t = step * 0.1f
            val g = LivingBudget.flameGustProgress(t)
            if (g >= 0f && !inWindow) {
                inWindow = true
                windowStart = t
                prevGust = g
            } else if (g >= 0f && inWindow) {
                assertTrue("Gust progress must increase monotonically", g >= prevGust - 1e-4f)
                prevGust = g
            } else if (g < 0f && inWindow) {
                inWindow = false
                val duration = (t - 0.1f) - windowStart
                assertTrue("Gust duration $duration expected ~2.4s", duration in 2.2f..2.6f)
                activeWindows.add(windowStart to (t - 0.1f))
            }
        }
        assertTrue(activeWindows.size >= 6)
        for (i in 1 until activeWindows.size) {
            val gap = activeWindows[i].first - activeWindows[i - 1].second
            assertTrue("Gust gap $gap must stay within 9..14s", gap in 9.0f..14.1f)
        }

        // Ember deterministic pool invariants over 25s
        for (step in 0..50) {
            val t = step * 0.5f
            var liveCount = 0
            val slotPeriod = LivingBudget.FLAME_EMBER_MAX_COUNT * LivingBudget.FLAME_EMBER_SPAWN_INTERVAL_SEC
            for (slot in 0 until LivingBudget.FLAME_EMBER_MAX_COUNT) {
                val elapsed = t - slot * LivingBudget.FLAME_EMBER_SPAWN_INTERVAL_SEC
                if (elapsed < 0f) continue
                val gen = (elapsed / slotPeriod).toInt()
                val age = elapsed - gen * slotPeriod
                val life = 4.0f + LivingBudget.flameEmberHash01(slot, gen, 1) * 2.0f
                if (age < life) {
                    liveCount++
                    assertTrue(life in 4.0f..6.0f)
                }
            }
            assertTrue("Live ember count $liveCount must not exceed 8", liveCount <= LivingBudget.FLAME_EMBER_MAX_COUNT)
        }

        // Body-text, muted, and signalText contrast >= 4.5:1 over scroll-column flame peak (both Subtle & Vivid)
        val subtle = LivingBudget.Subtle
        val vivid = LivingBudget.forPolicy(LivingStrength.VIVID, LivingBackgroundMode.ON, AmbientMotionTier.FULL)
        val scrollTextMask = 0.08f
        val darkBedAboveDock = blendOver(darkSpec.heatBedColor, 0.14f * 0.5f * 1.1f * scrollTextMask, darkSpec.baseColor)
        val darkAboveDockPeak = blendOver(
            fg = darkSpec.flameMid,
            fgAlpha = darkSpec.alphaCap * vivid.cappedMultiplier * 1.1f * scrollTextMask,
            bg = darkBedAboveDock
        )
        assertTrue(
            "Dark body ink contrast over flame above dock=${contrastRatio(darkTokens.ink, darkAboveDockPeak)}",
            contrastRatio(darkTokens.ink, darkAboveDockPeak) >= 4.5f
        )
        assertTrue(
            "Dark muted contrast over flame above dock=${contrastRatio(darkTokens.muted, darkAboveDockPeak)}",
            contrastRatio(darkTokens.muted, darkAboveDockPeak) >= 4.5f
        )
        assertTrue(
            "Dark signalText contrast over flame above dock=${contrastRatio(darkTokens.signalText, darkAboveDockPeak)}",
            contrastRatio(darkTokens.signalText, darkAboveDockPeak) >= 4.5f
        )

        val lightBedMax = blendOver(lightSpec.heatBedColor, 0.14f * 0.5f * 1.1f * scrollTextMask, lightSpec.baseColor)
        val lightPeak = blendOver(
            fg = lightSpec.emberColor,
            fgAlpha = lightSpec.alphaCap * vivid.cappedMultiplier * 1.1f * scrollTextMask,
            bg = lightBedMax
        )
        assertTrue(
            "Light body ink contrast over brightest blush flame=${contrastRatio(lightTokens.ink, lightPeak)}",
            contrastRatio(lightTokens.ink, lightPeak) >= 4.5f
        )
        assertTrue(
            "Light muted contrast over brightest blush flame=${contrastRatio(lightTokens.muted, lightPeak)}",
            contrastRatio(lightTokens.muted, lightPeak) >= 4.5f
        )
        assertTrue(
            "Light signalText contrast over brightest blush flame=${contrastRatio(lightTokens.signalText, lightPeak)}",
            contrastRatio(lightTokens.signalText, lightPeak) >= 4.5f
        )

        // BudgetGuard 0 violations across 15s for both dark and light Flame at Subtle and Vivid
        listOf(darkSpec, lightSpec).forEach { spec ->
            listOf(subtle, vivid).forEach { budget ->
                val guard = BudgetGuard(isDebugBuild = true) { _, _, _ -> }
                for (sec in 0..15) {
                    val t = sec.toFloat()
                    val breath = Breath.sampleAt(t, LivingBudget.FLAME_BREATH_CYCLE_SEC)
                    val gustP = LivingBudget.flameGustProgress(t)
                    val luma = estimateAmbientMeanLuminance(spec, breath, gustP, budget)
                    guard.maybeSample(
                        kind = AmbientKind.RUBIDIUM_FLAME,
                        clockSec = t,
                        breathPeriodSec = LivingBudget.FLAME_BREATH_CYCLE_SEC,
                        meanLuminance = luma,
                        simultaneousFeatures = if (gustP >= 0f) 2 else 1,
                        budget = budget,
                        isFlame = true,
                        p95FrameCostMs = 1.0f
                    )
                }
                assertEquals(0, guard.violationCount)
            }
        }
    }

    @Test
    fun `PlateStyle overrides plate and onPlate tokens cleanly`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val tonal = resolveThemePackTokens(
            packId = ThemePackIds.PAPER,
            appearanceMode = AppearanceMode.LIGHT,
            plateStyle = PlateStyle.TONAL,
            context = context,
            systemDark = false
        )
        assertEquals(tonal.surfaceTonal, tonal.plate)
        assertEquals(tonal.ink, tonal.onPlate)
        assertTrue(tonal.statusBarIconsDark)

        val accent = resolveThemePackTokens(
            packId = ThemePackIds.PAPER,
            appearanceMode = AppearanceMode.LIGHT,
            plateStyle = PlateStyle.ACCENT,
            context = context,
            systemDark = false
        )
        assertEquals(accent.signal, accent.plate)
        assertEquals(accent.onSignal, accent.onPlate)
    }

    @Test
    fun `formatters convert celsius to fahrenheit and MBps to Mbps accurately`() {
        Formatters.useFahrenheit = false
        assertEquals("40.0°C", Formatters.formatCelsius(40f))
        Formatters.useFahrenheit = true
        assertEquals("104.0°F", Formatters.formatCelsius(40f))

        Formatters.useMbps = false
        assertEquals("2.00 MB/s", Formatters.formatNetSpeedFull(2048))
        Formatters.useMbps = true
        assertEquals("16.38 Mbps", Formatters.formatNetSpeedFull(2048))
    }

    @Test
    fun `density tokens stay aligned on 4dp and 8dp grid`() {
        DensityMode.entries.forEach { mode ->
            val sp = spacingForDensity(mode)
            assertEquals(0, sp.gap.value.toInt() % 4)
            assertEquals(0, sp.pagePadding.value.toInt() % 4)
            assertEquals(0, sp.cardPadding.value.toInt() % 4)
            assertEquals(0, sp.sectionGap.value.toInt() % 8)
            assertTrue(sp.dockContentClearance > sp.dockHeight)
        }
    }

    @Test
    fun `settings view model updates all appearance, living background, monitoring, permission, and onboarding preferences`() = runTest {
        val fakeRepo = InMemoryPreferencesRepository()
        val vm = SettingsViewModel(fakeRepo)

        vm.setPack("voltage")
        vm.setPlateStyle(PlateStyle.TONAL)
        vm.setAppearanceMode(AppearanceMode.DARK)
        vm.setLivingBackground(LivingBackgroundMode.REDUCED)
        vm.setLivingStrength(LivingStrength.BALANCED)
        vm.setDensityMode(DensityMode.SPACIOUS)
        vm.setRadiusScale(1.15f)
        vm.setDepthScale(1.30f)
        vm.setMonitoringRate(SamplingRate.MS_500)
        vm.setTemperatureUnit(TemperatureUnit.FAHRENHEIT)
        vm.setNetworkSpeedUnit(NetworkSpeedUnit.MBPS)
        vm.togglePermission(AppPermissionKind.NOTIFICATIONS, currentlyGranted = false)
        vm.setOnboardingCompleted(true)

        kotlinx.coroutines.yield()

        val p = fakeRepo.current
        assertEquals(ThemePackIds.CONTRAST, p.packId)
        assertEquals(PlateStyle.TONAL, p.plateStyle)
        assertEquals(AppearanceMode.DARK, p.appearanceMode)
        assertEquals(LivingBackgroundMode.REDUCED, p.livingBackground)
        assertEquals(LivingStrength.BALANCED, p.livingStrength)
        assertEquals(DensityMode.SPACIOUS, p.densityMode)
        assertEquals(1.15f, p.radiusScale, 0.001f)
        assertEquals(1.30f, p.depthScale, 0.001f)
        assertEquals(SamplingRate.MS_500, p.monitoringRate)
        assertEquals(TemperatureUnit.FAHRENHEIT, p.temperatureUnit)
        assertEquals(NetworkSpeedUnit.MBPS, p.networkSpeedUnit)
        assertTrue(p.isPermissionGranted(AppPermissionKind.NOTIFICATIONS))
        assertTrue(p.onboardingCompleted)

        vm.confirmReset()
        kotlinx.coroutines.yield()
        assertEquals(ThemePackIds.PAPER, fakeRepo.current.packId)
        assertEquals(PlateStyle.PACK_DEFAULT, fakeRepo.current.plateStyle)
        assertEquals(LivingBackgroundMode.ON, fakeRepo.current.livingBackground)
        assertEquals(LivingStrength.SUBTLE, fakeRepo.current.livingStrength)
        assertTrue(fakeRepo.current.onboardingCompleted)
    }

    @Test
    fun `baseline static packs contain zero ambient paths, glow, metal, or comb effects and keep flat backdrops`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val staticPackIds = ThemePackIds.STANDARD + ThemePackIds.MELLOW + ThemePackIds.CONTRAST
        assertEquals(8, staticPackIds.size)

        staticPackIds.forEach { packId ->
            listOf(false, true).forEach { dark ->
                val tokens = previewPaletteTokens(packId = packId, useDark = dark, context = context)
                assertEquals("$packId screenBackdrop", tokens.paper, tokens.screenBackdrop)
                assertEquals("$packId effects.ambientKind", AmbientKind.NONE, tokens.effects.ambientKind)
                assertEquals("$packId ambient", AmbientSpec.None, tokens.ambient)
                assertEquals("$packId effects.glow", 0f, tokens.effects.glow, 0.0001f)
                assertFalse("$packId hexShapes", tokens.effects.hexShapes)
                assertFalse("$packId hasCombRim", tokens.effects.hasCombRim)
                assertFalse("$packId hasFlameRim", tokens.effects.hasFlameRim)
                assertFalse("$packId hasBevelHairlines", tokens.effects.hasBevelHairlines)
                assertFalse("$packId hasMetalGradient", tokens.effects.hasMetalGradient)
                if (packId == ThemePackIds.CONTRAST) {
                    assertNotNull("Contrast dark=$dark must provide controlOutline", tokens.controlOutline)
                } else {
                    assertNull("$packId dark=$dark must have null controlOutline", tokens.controlOutline)
                }
            }
        }
    }

    @Test
    fun `BudgetGuard passes full breath across all living theme variants at Subtle, Balanced, and Vivid without exceeding 2x`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val balanced = LivingBudget.forPolicy(LivingStrength.BALANCED, LivingBackgroundMode.ON, AmbientMotionTier.FULL)
        val vivid = LivingBudget.forPolicy(LivingStrength.VIVID, LivingBackgroundMode.ON, AmbientMotionTier.FULL)
        val reduced = LivingBudget.forPolicy(LivingStrength.SUBTLE, LivingBackgroundMode.REDUCED, AmbientMotionTier.REDUCED)
        val off = LivingBudget.forPolicy(LivingStrength.VIVID, LivingBackgroundMode.OFF, AmbientMotionTier.FROZEN)

        assertEquals(1.0f, LivingBudget.Subtle.cappedMultiplier, 0.001f)
        assertEquals(1.5f, balanced.cappedMultiplier, 0.001f)
        assertEquals(2.0f, vivid.cappedMultiplier, 0.001f)
        assertEquals(0.5f, reduced.cappedMultiplier, 0.001f)
        assertEquals(0.0f, off.cappedMultiplier, 0.001f)

        val livingSpecs = listOf(
            "Hive dark" to (previewPaletteTokens(ThemePackIds.HIVE, true, context).ambient to LivingBudget.HIVE_BREATH_CYCLE_SEC),
            "Hive light" to (AmbientSpec.Hive(
                baseColor = Color(0xFFF6F1E6),
                combLineColor = Color(0xFF4F380E),
                glowColor = Color(0xFFFFB000),
                isDark = false
            ) to LivingBudget.HIVE_BREATH_CYCLE_SEC),
            "Atomic light" to (previewPaletteTokens(ThemePackIds.ATOMIC_RUBIDIUM, false, context).ambient to LivingBudget.ATOMIC_CONTRAST_BREATH_SEC),
            "Atomic dark" to (previewPaletteTokens(ThemePackIds.ATOMIC_RUBIDIUM, true, context).ambient to LivingBudget.ATOMIC_CONTRAST_BREATH_SEC),
            "Flame dark" to (previewPaletteTokens(ThemePackIds.RUBIDIUM_FLAME, true, context).ambient to LivingBudget.FLAME_BREATH_CYCLE_SEC),
            "Flame light" to (previewPaletteTokens(ThemePackIds.RUBIDIUM_FLAME, false, context).ambient to LivingBudget.FLAME_BREATH_CYCLE_SEC)
        )

        livingSpecs.forEach { (label, pair) ->
            val (spec, periodSec) = pair
            val isFlame = spec is AmbientSpec.RubidiumFlame
            listOf(LivingBudget.Subtle, balanced, vivid, reduced, off).forEach { budget ->
                val guard = BudgetGuard(isDebugBuild = true) { warn, _, msg ->
                    if (warn) throw AssertionError("$label mult=${budget.cappedMultiplier}: $msg")
                }
                val totalSec = kotlin.math.ceil(periodSec).toInt() + 2
                for (sec in 0..totalSec) {
                    val t = sec.toFloat()
                    val breath = Breath.sampleAt(t, periodSec)
                    val travelP = when (spec) {
                        is AmbientSpec.Hive -> {
                            val r = LivingBudget.hivePulseRadiusDp(t)
                            if (r <= 1050f) (r / 900f).coerceIn(0f, 1f) else -1f
                        }
                        is AmbientSpec.AtomicRubidium -> LivingBudget.atomicPassingLightProgress(t)
                        is AmbientSpec.RubidiumFlame -> LivingBudget.flameGustProgress(t)
                        AmbientSpec.None -> -1f
                    }
                    val luma = estimateAmbientMeanLuminance(spec, breath, travelP, budget)
                    val features = when {
                        budget.cappedMultiplier <= 0f -> 0
                        travelP >= 0f -> 2
                        else -> 1
                    }
                    assertTrue("$label must never exceed 2 moving features", features <= LivingBudget.MAX_MOVING_FEATURES)
                    guard.maybeSample(
                        kind = spec.kind,
                        clockSec = t,
                        breathPeriodSec = periodSec,
                        meanLuminance = luma,
                        simultaneousFeatures = features,
                        budget = budget,
                        isFlame = isFlame,
                        p95FrameCostMs = 1.0f
                    )
                }
                assertEquals("$label mult=${budget.cappedMultiplier} violationCount", 0, guard.violationCount)
            }
        }
    }

    private fun contrastRatio(fg: Color, bg: Color): Float = wcagContrastRatio(fg, bg)

    private fun blendOver(fg: Color, fgAlpha: Float, bg: Color): Color {
        val a = fgAlpha.coerceIn(0f, 1f)
        return Color(
            red = fg.red * a + bg.red * (1f - a),
            green = fg.green * a + bg.green * (1f - a),
            blue = fg.blue * a + bg.blue * (1f - a),
            alpha = 1f
        )
    }

    private class InMemoryPreferencesRepository : PreferencesRepository {
        private val state = MutableStateFlow(InstrumentPreferences())
        val current: InstrumentPreferences get() = state.value
        override val preferences: Flow<InstrumentPreferences> = state

        override suspend fun setPack(packId: String) {
            state.value = state.value.copy(packId = ThemePackIds.normalize(packId))
        }

        override suspend fun setPlateStyle(plateStyle: PlateStyle) {
            state.value = state.value.copy(plateStyle = plateStyle)
        }

        override suspend fun setAppearanceMode(mode: AppearanceMode) {
            state.value = state.value.copy(appearanceMode = mode)
        }

        override suspend fun setLivingBackground(mode: LivingBackgroundMode) {
            state.value = state.value.copy(livingBackground = mode)
        }

        override suspend fun setLivingStrength(strength: LivingStrength) {
            state.value = state.value.copy(livingStrength = strength)
        }

        override suspend fun setDepthScale(scale: Float) {
            state.value = state.value.copy(depthScale = scale.coerceIn(0.4f, 1.6f))
        }

        override suspend fun setRadiusScale(scale: Float) {
            state.value = state.value.copy(radiusScale = scale.coerceIn(0.8f, 1.2f))
        }

        override suspend fun setReducedMotion(enabled: Boolean) {
            state.value = state.value.copy(reducedMotion = enabled)
        }

        override suspend fun setHapticsEnabled(enabled: Boolean) {
            state.value = state.value.copy(hapticsEnabled = enabled)
        }

        override suspend fun setDensityMode(mode: DensityMode) {
            state.value = state.value.copy(densityMode = mode)
        }

        override suspend fun setMonitoringRate(rate: SamplingRate) {
            state.value = state.value.copy(monitoringRate = rate)
        }

        override suspend fun setTemperatureUnit(unit: TemperatureUnit) {
            state.value = state.value.copy(temperatureUnit = unit)
        }

        override suspend fun setNetworkSpeedUnit(unit: NetworkSpeedUnit) {
            state.value = state.value.copy(networkSpeedUnit = unit)
        }

        override suspend fun setPermissionGranted(kind: AppPermissionKind, granted: Boolean) {
            state.value = when (kind) {
                AppPermissionKind.USAGE_ACCESS -> state.value.copy(permUsageAccess = granted)
                AppPermissionKind.ALL_FILES -> state.value.copy(permAllFiles = granted)
                AppPermissionKind.NOTIFICATIONS -> state.value.copy(permNotifications = granted)
                AppPermissionKind.WRITE_SETTINGS -> state.value.copy(permWriteSettings = granted)
            }
        }

        override suspend fun setOnboardingCompleted(completed: Boolean) {
            state.value = state.value.copy(onboardingCompleted = completed)
        }

        override suspend fun setUserName(name: String) {
            state.value = state.value.copy(userName = name)
        }

        override suspend fun setDeviceNameOverride(name: String) {
            state.value = state.value.copy(deviceNameOverride = name.trim())
        }

        override suspend fun setSystemUiOverride(name: String) {
            state.value = state.value.copy(systemUiOverride = name.trim())
        }

        override suspend fun setSimulatedAvailability(mode: SimulatedAvailability) {
            state.value = state.value.copy(simulatedAvailability = mode)
        }

        override suspend fun recordRecentTool(toolId: String) {
            val clean = toolId.trim()
            if (clean.isEmpty()) return
            state.value = state.value.copy(
                recentToolIds = (listOf(clean) + state.value.recentToolIds.filterNot { it == clean }).take(5)
            )
        }

        override suspend fun resetDefaults() {
            val keepOnboarding = state.value.onboardingCompleted
            val keepName = state.value.userName
            state.value = InstrumentPreferences(
                onboardingCompleted = keepOnboarding,
                userName = keepName
            )
        }
    }
}
