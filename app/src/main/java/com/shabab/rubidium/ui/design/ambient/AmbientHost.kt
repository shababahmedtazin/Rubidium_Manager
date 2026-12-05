package com.shabab.rubidium.ui.design.ambient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.LivingBackgroundMode
import com.shabab.rubidium.data.model.LivingStrength
import kotlin.math.hypot

@Composable
fun AmbientHost(
    spec: AmbientSpec,
    livingBackgroundMode: LivingBackgroundMode,
    livingStrength: LivingStrength = LivingStrength.SUBTLE,
    reducedMotion: Boolean = false,
    metalEnvironment: AtomicMetalEnvironment? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val hasLivingLayer = spec !is AmbientSpec.None

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner, hasLivingLayer) {
        if (!hasLivingLayer) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, _ ->
                isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    var animatorScaleZero by remember(hasLivingLayer) {
        mutableStateOf(if (hasLivingLayer) readAnimatorScaleZero(context) else false)
    }
    DisposableEffect(context, hasLivingLayer) {
        if (!hasLivingLayer) {
            onDispose { }
        } else {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    animatorScaleZero = readAnimatorScaleZero(context)
                }
            }
            runCatching {
                context.contentResolver.registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                    false,
                    observer
                )
            }
            onDispose {
                runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }

    val powerManager = remember(context, hasLivingLayer) {
        if (hasLivingLayer) context.getSystemService(Context.POWER_SERVICE) as? PowerManager else null
    }
    var isPowerSaveMode by remember(powerManager, hasLivingLayer) {
        mutableStateOf(powerManager?.isPowerSaveMode == true)
    }
    var isScreenOn by remember(powerManager, hasLivingLayer) {
        mutableStateOf(powerManager?.isInteractive != false)
    }
    DisposableEffect(context, powerManager, hasLivingLayer) {
        if (!hasLivingLayer) {
            onDispose { }
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    when (intent?.action) {
                        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                            isPowerSaveMode = powerManager?.isPowerSaveMode == true
                        }
                        Intent.ACTION_SCREEN_OFF -> isScreenOn = false
                        Intent.ACTION_SCREEN_ON -> isScreenOn = true
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            runCatching {
                context.registerReceiver(receiver, filter)
            }
            onDispose {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    val usesShader = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val p95Monitor = remember(spec.kind, livingBackgroundMode) { FrameTimeP95Monitor() }
    val budgetGuard = remember(spec.kind) { BudgetGuard() }
    var adaptiveTier by remember(spec.kind, livingBackgroundMode) {
        mutableStateOf(AmbientMotionTier.FULL)
    }

    val isClockSuppressed = LivingClock.isSuppressed
    val policy = resolveAmbientPolicy(
        mode = if (hasLivingLayer) livingBackgroundMode else LivingBackgroundMode.OFF,
        strength = livingStrength,
        isResumed = isResumed && !isClockSuppressed,
        isWindowFocused = windowFocused,
        isScreenOn = isScreenOn,
        animatorScaleZero = animatorScaleZero,
        reducedMotion = reducedMotion,
        isPowerSaveMode = isPowerSaveMode,
        adaptiveDowngradeTier = adaptiveTier,
        usesShader = usesShader
    )

    // One shared LivingClock instance inside AmbientHost; read inside draw scope only.
    if (hasLivingLayer) {
        LivingClock.Drive(policy)
    }

    // Live 400ms crossfade on Living background / Effect strength changes (read in draw scope).
    val targetBudget = LivingBudget.forPolicy(livingStrength, livingBackgroundMode, policy.tier)
    val animatedMultiplierState = animateFloatAsState(
        targetValue = targetBudget.cappedMultiplier,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 400),
        label = "ambient_strength_crossfade"
    )
    val budgetProvider: () -> LivingBudget = remember(
        animatedMultiplierState,
        metalEnvironment,
        reducedMotion,
        policy.tier
    ) {
        {
            val mult = animatedMultiplierState.value
            metalEnvironment?.budgetMultiplier = mult
            metalEnvironment?.isFrozenOrReducedMotion =
                reducedMotion || policy.tier == AmbientMotionTier.FROZEN
            LivingBudget(strengthMultiplier = mult)
        }
    }

    // Keep AtomicMetalEnvironment flags synced without triggering recomposition on draw ticks
    val metalSensorActive = spec is AmbientSpec.AtomicRubidium &&
        (metalEnvironment?.hasVisibleMetal != false) &&
        policy.tier != AmbientMotionTier.FROZEN &&
        !reducedMotion

    if (metalEnvironment != null && (spec is AmbientSpec.AtomicRubidium || hasLivingLayer)) {
        metalEnvironment.isFrozenOrReducedMotion =
            reducedMotion || policy.tier == AmbientMotionTier.FROZEN
        metalEnvironment.budgetMultiplier = animatedMultiplierState.value
        AtomicTiltSensorEffect(
            context = context,
            environment = metalEnvironment,
            active = metalSensorActive
        )
    }

    // Crossfade the living layer in over 600ms on theme switch.
    Crossfade(
        targetState = spec,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 600),
        modifier = modifier,
        label = "ambient_theme_crossfade"
    ) { activeSpec ->
        if (activeSpec is AmbientSpec.None) return@Crossfade

        val isFlame = activeSpec is AmbientSpec.RubidiumFlame
        val breathPeriod = when (activeSpec) {
            is AmbientSpec.Hive -> LivingBudget.HIVE_BREATH_CYCLE_SEC
            is AmbientSpec.AtomicRubidium -> LivingBudget.ATOMIC_CONTRAST_BREATH_SEC
            is AmbientSpec.RubidiumFlame -> LivingBudget.FLAME_BREATH_CYCLE_SEC
            else -> LivingBudget.BREATH_CYCLE_SEC
        }
        val flameEmbersEnabled = livingBackgroundMode == LivingBackgroundMode.ON &&
            policy.tier == AmbientMotionTier.FULL &&
            !reducedMotion

        // Hive grow-in from origin under the plate (static 1f when reduced motion or Living background Off)
        val allowGrowIn = activeSpec is AmbientSpec.Hive &&
            !reducedMotion &&
            livingBackgroundMode != LivingBackgroundMode.OFF
        val growInAnim = remember(activeSpec.kind, allowGrowIn) {
            Animatable(if (allowGrowIn) 0f else 1f)
        }
        LaunchedEffect(activeSpec.kind, allowGrowIn) {
            if (allowGrowIn) {
                growInAnim.snapTo(0f)
                growInAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
                )
            } else {
                growInAnim.snapTo(1f)
            }
        }

        val recordDrawSample: (Long, Float, Float, LivingBudget) -> Unit =
            remember(p95Monitor, budgetGuard, activeSpec) {
                { drawNs, clockSec, travelProgress, activeBudget ->
                    val drawMs = drawNs / 1_000_000f
                    val nextTier = p95Monitor.recordFrame(drawMs, LivingClock.lastFrameDeltaMs)
                    if (nextTier != adaptiveTier) {
                        adaptiveTier = nextTier
                    }
                    val breathSample = Breath.sampleAt(clockSec, breathPeriod)
                    val meanLuma = estimateAmbientMeanLuminance(
                        spec = activeSpec,
                        breathSample = breathSample,
                        travelProgress = travelProgress,
                        budget = activeBudget
                    )
                    val featureCount = when {
                        activeBudget.cappedMultiplier <= 0f -> 0
                        travelProgress >= 0f -> 2
                        else -> 1
                    }
                    budgetGuard.maybeSample(
                        kind = activeSpec.kind,
                        clockSec = clockSec,
                        breathPeriodSec = breathPeriod,
                        meanLuminance = meanLuma,
                        simultaneousFeatures = featureCount,
                        budget = activeBudget,
                        isFlame = isFlame,
                        p95FrameCostMs = p95Monitor.currentP95Ms()
                    )
                }
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val density = LocalDensity.current
            val cellRadiusPx = with(density) { 28.dp.toPx() }
            val hivePulseSigmaPx = with(density) { LivingBudget.HIVE_PULSE_SIGMA_DP.dp.toPx() }
            val hiveOriginGlowMaxRadiusPx = with(density) { LivingBudget.HIVE_ORIGIN_GLOW_MAX_RADIUS_DP.dp.toPx() }
            val hiveSpeedPxPerSec = with(density) { LivingBudget.HIVE_PULSE_SPEED_DP_PER_SEC.dp.toPx() }
            val hiveMaxOriginYPx = with(density) { 148.dp.toPx() }
            val flameMaxRegionPx = with(density) { LivingBudget.FLAME_REGION_MAX_DP.dp.toPx() }
            val brush = remember(activeSpec.kind) { AmbientRuntimeBrush(activeSpec.kind) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val t0 = System.nanoTime()
                        metalEnvironment?.screenWidthPx = size.width
                        metalEnvironment?.screenHeightPx = size.height
                        val t = LivingClock.timeSeconds
                        val activeBudget = budgetProvider()
                        val isStatic = LivingClock.isStaticFrame || activeBudget.cappedMultiplier <= 0.001f
                        val breathMinusOneToOne = if (isStatic && isFlame) 0f else Breath(breathPeriod)
                        val hiveOriginYPx = minOf(size.height * 0.18f, hiveMaxOriginYPx)
                        val hiveMaxDistPx = hypot(
                            size.width * 0.5f,
                            maxOf(hiveOriginYPx, size.height - hiveOriginYPx)
                        )
                        val hivePulseActive = activeSpec is AmbientSpec.Hive &&
                            activeBudget.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA) > 0.002f
                        val hivePulseRadiusPx = if (hivePulseActive) {
                            val cycleT = ((t % LivingBudget.HIVE_PULSE_INTERVAL_SEC) + LivingBudget.HIVE_PULSE_INTERVAL_SEC) %
                                LivingBudget.HIVE_PULSE_INTERVAL_SEC
                            cycleT * hiveSpeedPxPerSec
                        } else {
                            -1000f
                        }
                        val travelP = when (activeSpec) {
                            is AmbientSpec.Hive -> {
                                if (hivePulseActive && hivePulseRadiusPx <= hiveMaxDistPx + hivePulseSigmaPx * 2.5f) {
                                    (hivePulseRadiusPx / hiveMaxDistPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                } else {
                                    -1f
                                }
                            }
                            is AmbientSpec.AtomicRubidium -> LivingBudget.atomicPassingLightProgress(t)
                            is AmbientSpec.RubidiumFlame -> if (isStatic) -1f else LivingBudget.flameGustProgress(t)
                            else -> LivingBudget.travelingEventProgress(t)
                        }
                        val flameRegionPx = LivingBudget.flameRegionHeightPx(size.height, flameMaxRegionPx)
                        val flameMult = if (isStatic) 1.0f else activeBudget.cappedMultiplier
                        val flameTime = if (isStatic) 3.2f else t
                        val flameHeightBreath = if (isStatic) 1f else 1f + LivingBudget.FLAME_HEIGHT_BREATH_MOD * breathMinusOneToOne
                        val flameAlphaBreath = if (isStatic) 1f else 1f + LivingBudget.FLAME_ALPHA_BREATH_MOD * breathMinusOneToOne
                        val flameAlphaCap = if (activeSpec is AmbientSpec.RubidiumFlame) {
                            activeSpec.alphaCap * flameMult
                        } else {
                            LivingBudget.FLAME_DARK_ALPHA_CAP
                        }
                        brush.updateUniforms(
                            spec = activeSpec,
                            widthPx = size.width,
                            heightPx = size.height,
                            breathMinusOneToOne = breathMinusOneToOne,
                            travelProgress = travelP,
                            budget = activeBudget,
                            cellRadiusPx = cellRadiusPx,
                            hiveOriginYPx = hiveOriginYPx,
                            hivePulseRadiusPx = hivePulseRadiusPx,
                            hivePulseSigmaPx = hivePulseSigmaPx,
                            hiveOriginGlowMaxRadiusPx = hiveOriginGlowMaxRadiusPx,
                            hiveGrowIn = growInAnim.value,
                            flameTimeSec = flameTime,
                            flameRegionHeightPx = flameRegionPx,
                            flameHeightBreath = flameHeightBreath,
                            flameAlphaBreath = flameAlphaBreath,
                            flameAlphaCap = flameAlphaCap
                        )
                        drawRect(brush = brush)
                        if (activeSpec is AmbientSpec.RubidiumFlame) {
                            drawFlameEmbers(
                                emberColor = activeSpec.emberColor,
                                timeSec = t,
                                maxCount = LivingBudget.FLAME_EMBER_MAX_COUNT,
                                regionHeightPx = flameRegionPx,
                                strengthScale = flameMult,
                                enabled = flameEmbersEnabled && !isStatic
                            )
                        }
                        recordDrawSample(System.nanoTime() - t0, t, travelP, activeBudget)
                    }
            )
        } else {
            AmbientCanvasFallback(
                spec = activeSpec,
                budgetProvider = budgetProvider,
                growInProvider = { growInAnim.value },
                embersEnabled = flameEmbersEnabled,
                onDrawSample = recordDrawSample,
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        metalEnvironment?.screenWidthPx = size.width
                        metalEnvironment?.screenHeightPx = size.height
                    }
            )
        }
    }
}

internal fun estimateAmbientMeanLuminance(
    spec: AmbientSpec,
    breathSample: Float,
    travelProgress: Float,
    budget: LivingBudget
): Float {
    val breath01 = Breath.toUnitRange(breathSample)
    return when (spec) {
        AmbientSpec.None -> 0f
        is AmbientSpec.Hive -> {
            val breathLineMod = budget.amplitude(LivingBudget.HIVE_BREATH_LINE_MOD)
            val breathMult = (1f + breathLineMod * breathSample.coerceIn(-1f, 1f)).coerceAtLeast(0f)
            val baseLuma = spec.baseColor.luminance()
            val glowCoverage = 0.012f
            val latticeCoverage = 0.024f
            val glowLuma = (spec.glowColor.luminance() - baseLuma) *
                (spec.originGlowAlpha * breathMult * glowCoverage)
            val ringMeanEnv = if (travelProgress >= 0f) 0.22f else 0f
            val pulseExtra = budget.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA) * ringMeanEnv
            val combLuma = (spec.combLineColor.luminance() - baseLuma) *
                (spec.baseLineAlpha * breathMult + pulseExtra) * latticeCoverage
            (baseLuma + glowLuma + combLuma).coerceIn(0f, 1f)
        }
        is AmbientSpec.AtomicRubidium -> {
            (spec.baseColor.luminance() + budget.amplitude(LivingBudget.ATOMIC_SATIN_LUMA_AMP) * breath01)
                .coerceIn(0f, 1f)
        }
        is AmbientSpec.RubidiumFlame -> {
            val baseLuma = spec.baseColor.luminance()
            val midLuma = spec.flameMid.luminance()
            val regionDelta = (midLuma - baseLuma) * spec.alphaCap * 0.16f * budget.cappedMultiplier * breath01
            (baseLuma + regionDelta).coerceIn(0f, 1f)
        }
    }
}

private fun readAnimatorScaleZero(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) == 0f
}.getOrDefault(false)
