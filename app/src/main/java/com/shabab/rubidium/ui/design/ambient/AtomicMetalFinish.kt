package com.shabab.rubidium.ui.design.ambient

import android.content.Context
import android.graphics.Paint as FrameworkPaint
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.ui.design.RubidiumTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.EnumMap
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

enum class MetalRole {
    PLATE,
    DOCK,
    DOCK_PILL,
    BUTTON,
    ORB,
    COIN,
    HERO_PANEL,
    BACKGROUND
}

/**
 * Shared screen-space Atomic Rubidium lighting & tilt environment.
 * Values are written from AmbientHost / layout callbacks and read ONLY inside draw scope
 * so metal motion never triggers recomposition.
 */
@Stable
class AtomicMetalEnvironment {
    var tiltX: Float = 0f
        internal set
    var tiltY: Float = 0f
        internal set
    var hasGravitySensor: Boolean = false
        internal set
    var screenWidthPx: Float = 1080f
        internal set
    var screenHeightPx: Float = 2400f
        internal set
    var budgetMultiplier: Float = 1f
        internal set
    var isFrozenOrReducedMotion: Boolean = false
        internal set

    var visibleMetalPieces by mutableIntStateOf(0)
        internal set

    val hasVisibleMetal: Boolean
        get() = visibleMetalPieces > 0

    internal fun registerPiece(): () -> Unit {
        visibleMetalPieces++
        return {
            visibleMetalPieces = (visibleMetalPieces - 1).coerceAtLeast(0)
        }
    }
}

val LocalAtomicMetalEnvironment = compositionLocalOf<AtomicMetalEnvironment?> { null }

@Composable
fun rememberAtomicMetalEnvironment(): AtomicMetalEnvironment = remember {
    AtomicMetalEnvironment()
}

@Composable
internal fun AtomicTiltSensorEffect(
    context: Context,
    environment: AtomicMetalEnvironment,
    active: Boolean
) {
    DisposableEffect(context, environment, active) {
        if (!active) {
            environment.tiltX = 0f
            environment.tiltY = 0f
            onDispose { }
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            environment.hasGravitySensor = sensor != null

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val nx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
                    val ny = ((event.values[1] - 4.5f) / 9.81f).coerceIn(-1f, 1f)
                    // Low-pass filter alpha = 0.1
                    environment.tiltX += (nx - environment.tiltX) * 0.1f
                    environment.tiltY += (ny - environment.tiltY) * 0.1f
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            if (sensorManager != null && sensor != null) {
                sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose {
                if (sensorManager != null && sensor != null) {
                    sensorManager.unregisterListener(listener)
                }
            }
        }
    }
}

/**
 * Shared screen-space opaque metal shader for API 33+.
 * One RuntimeShader instance per MetalRole is cached in [AtomicMetalShaderRegistry].
 */
internal const val ATOMIC_METAL_AGSL = """
uniform float2 uElemTopLeft;
uniform float2 uElemSize;
uniform float2 uScreenSize;
uniform float uTime;
uniform float uBreathWave;
uniform float uTilt;
uniform float uIsDark;
uniform float uTextSafe;
uniform float uBudgetMult;
uniform float uPassingProgress;
uniform float uHasFringe;
uniform float uHasSpecular;
uniform float uHasGrain;
uniform float uIsInsetPill;
uniform float uEdgePx;
uniform float uFalloffPx;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// 2-octave low-frequency domain-flow noise
float domainFlowH(float2 screenUv, float time) {
    float2 p = screenUv * float2(2.4, 3.2);
    float2 flow = float2(sin(time * 0.17), cos(time * 0.13)) * 0.35;
    float o1 = valueNoise(p + flow);
    float o2 = valueNoise(p * 2.07 - flow * 0.8 + float2(o1 * 0.35, -o1 * 0.25));
    return (o1 * 0.65 + o2 * 0.35) * 2.0 - 1.0;
}

half3 evalEnvRamp(float sVal, float isDark) {
    float s = fract(sVal);
    half3 c0; half3 c1; half3 c2; half3 c3;
    half3 c4; half3 c5; half3 c6; half3 c7;
    if (isDark > 0.5) {
        c0 = half3(0.294, 0.322, 0.365); // #4B525D
        c1 = half3(0.227, 0.251, 0.286); // #3A4049
        c2 = half3(0.129, 0.145, 0.173); // #21252C
        c3 = half3(0.294, 0.322, 0.365); // #4B525D
        c4 = half3(0.200, 0.224, 0.259); // #333942
        c5 = half3(0.078, 0.090, 0.106); // #14171B
        c6 = half3(0.259, 0.282, 0.322); // #424852
        c7 = half3(0.278, 0.306, 0.349); // #474E59
    } else {
        c0 = half3(0.969, 0.973, 0.980); // #F7F8FA
        c1 = half3(0.890, 0.906, 0.922); // #E3E7EB
        c2 = half3(0.788, 0.808, 0.835); // #C9CED5
        c3 = half3(0.969, 0.973, 0.980); // #F7F8FA
        c4 = half3(0.867, 0.882, 0.902); // #DDE1E6
        c5 = half3(0.749, 0.773, 0.804); // #BFC5CD
        c6 = half3(0.922, 0.933, 0.949); // #EBEEF2
        c7 = half3(0.953, 0.961, 0.973); // #F3F5F8
    }
    half3 res = c0;
    if (s < 0.18) {
        res = mix(c0, c1, half(smoothstep(0.00, 0.18, s)));
    } else if (s < 0.30) {
        res = mix(c1, c2, half(smoothstep(0.18, 0.30, s)));
    } else if (s < 0.36) {
        res = mix(c2, c3, half(smoothstep(0.30, 0.36, s)));
    } else if (s < 0.50) {
        res = mix(c3, c4, half(smoothstep(0.36, 0.50, s)));
    } else if (s < 0.68) {
        res = mix(c4, c5, half(smoothstep(0.50, 0.68, s)));
    } else if (s < 0.74) {
        res = mix(c5, c6, half(smoothstep(0.68, 0.74, s)));
    } else {
        res = mix(c6, c7, half(smoothstep(0.74, 1.00, s)));
    }
    return res;
}

half3 pastelIridescence(float h, float isDark) {
    float4 phase = float4(0.0, 0.25, 0.50, 0.75);
    float4 w = 0.5 + 0.5 * cos(6.2831853 * (h + phase));
    w /= max(w.x + w.y + w.z + w.w, 0.001);
    if (isDark > 0.5) {
        half3 i0 = half3(0.435, 0.416, 0.522); // #6F6A85
        half3 i1 = half3(0.369, 0.478, 0.439); // #5E7A70
        half3 i2 = half3(0.541, 0.455, 0.408); // #8A7468
        half3 i3 = half3(0.373, 0.451, 0.537); // #5F7389
        return i0 * half(w.x) + i1 * half(w.y) + i2 * half(w.z) + i3 * half(w.w);
    } else {
        half3 i0 = half3(0.902, 0.875, 0.961); // #E6DFF5
        half3 i1 = half3(0.835, 0.937, 0.898); // #D5EFE5
        half3 i2 = half3(0.965, 0.894, 0.863); // #F6E4DC
        half3 i3 = half3(0.867, 0.922, 0.969); // #DDEBF7
        return i0 * half(w.x) + i1 * half(w.y) + i2 * half(w.z) + i3 * half(w.w);
    }
}

half4 main(float2 fragCoord) {
    float2 elemSize = max(uElemSize, float2(1.0, 1.0));
    float2 screenSize = max(uScreenSize, float2(1.0, 1.0));
    float2 screenPos = uElemTopLeft + fragCoord;
    float2 screenUv = screenPos / screenSize;
    float2 localUv = clamp(fragCoord / elemSize, 0.0, 1.0);

    // 1. Shared screen-space coordinate s + domain flow h + curvature bulge along short axis
    float h = domainFlowH(screenUv, uTime);
    float shortCoord = (elemSize.x < elemSize.y) ? localUv.x : localUv.y;
    float bulge = 0.04 * (1.0 - pow(2.0 * shortCoord - 1.0, 2.0));
    float s = 0.55 * screenUv.y + 0.18 * screenUv.x + 0.012 * uTime + 0.05 * h + uTilt + bulge;

    // 2. Env ramp + prismatic fringe (R: s-0.004, B: s+0.004) on Plate/Dock/Buttons only
    half3 baseCol = evalEnvRamp(s, uIsDark);
    if (uHasFringe > 0.5) {
        half3 rSample = evalEnvRamp(s - 0.004, uIsDark);
        half3 bSample = evalEnvRamp(s + 0.004, uIsDark);
        half maxChroma = half(4.0 / 255.0);
        baseCol.r = clamp(rSample.r, baseCol.g - maxChroma, baseCol.g + maxChroma);
        baseCol.b = clamp(bSample.b, baseCol.g - maxChroma, baseCol.g + maxChroma);
    }

    // Contrast breath c(t) = 1 + 0.03 * Breath(8s) * budgetMult
    float cBreath = 1.0 + 0.03 * clamp(uBudgetMult, 0.0, 2.0) * clamp(uBreathWave, -1.0, 1.0);
    half3 midPivot = (uIsDark > 0.5) ? half3(0.21, 0.23, 0.26) : half3(0.87, 0.89, 0.91);
    baseCol = midPivot + (baseCol - midPivot) * half(cBreath);

    // 3. Pastel iridescence
    half3 irid = pastelIridescence(h * 0.5 + 0.5 + s * 0.25, uIsDark);
    float iridAmt = (uIsDark > 0.5) ? 0.04 : 0.03;
    baseCol = mix(baseCol, irid, half(iridAmt));

    // Inset steel tinting on selected dock pill
    if (uIsInsetPill > 0.5) {
        half3 insetTint = (uIsDark > 0.5) ? half3(0.078, 0.090, 0.106) : half3(0.749, 0.773, 0.804);
        baseCol = mix(baseCol, insetTint, half(0.45));
    }

    // Passing light event (every 12s, 28% diagonal band, +4% luma over 1.8s)
    if (uPassingProgress >= 0.0) {
        float diag = screenUv.x * 0.65 + screenUv.y * 0.35;
        float sweepCenter = mix(-0.18, 1.18, clamp(uPassingProgress, 0.0, 1.0));
        float dist = abs(diag - sweepCenter) / 0.14;
        float band = exp(-dist * dist * 2.2);
        baseCol += half3(0.04 * band * clamp(uBudgetMult, 0.0, 2.0));
    }

    // 4. Anisotropic 6:1 tight ~7%-height specular streak with 2dp soft falloff (Plate/Dock/Orb/Buttons only)
    if (uHasSpecular > 0.5) {
        float targetY = clamp(0.48 + uTilt * 2.4, 0.16, 0.84);
        float streakHalfH = max(elemSize.y * 0.035, uFalloffPx);
        float dy = abs(fragCoord.y - elemSize.y * targetY);
        float dx = abs(localUv.x - clamp(0.5 + uTilt * 1.4, 0.2, 0.8)) / 6.0;
        float falloff = smoothstep(streakHalfH + uFalloffPx, max(0.0, streakHalfH - uFalloffPx * 0.5), dy);
        float xWeight = exp(-dx * dx * 18.0);
        float specPeak = (uIsDark > 0.5) ? 0.05 : 0.08;
        baseCol += half3(specPeak * clamp(uBudgetMult, 0.0, 2.0) * falloff * xWeight);
    }

    // 5. Stretched brushed micro-grain (x=0.8, y=240, 1.5% amplitude) on chrome pieces only
    if (uHasGrain > 0.5) {
        float gNoise = valueNoise(float2(screenPos.x * 0.8, screenPos.y * 240.0));
        float gSigned = (gNoise - 0.5) * 0.03; // +-1.5%
        baseCol += half3(gSigned);
    }

    // Text-safe clamp before 1dp edge strokes: never < L80 (#BFC5CD) light, never > L32 (#424852) dark
    if (uTextSafe > 0.5) {
        if (uIsDark > 0.5) {
            baseCol = min(baseCol, half3(0.259, 0.282, 0.322));
        } else {
            baseCol = max(baseCol, half3(0.749, 0.773, 0.804));
        }
    }

    // 6. Crisp 1dp top/bottom opaque bevel edges
    if (uIsInsetPill > 0.5) {
        if (fragCoord.y < uEdgePx) {
            half3 topDark = (uIsDark > 0.5) ? half3(0.04, 0.05, 0.06) : half3(0.557, 0.588, 0.635);
            baseCol = mix(baseCol, topDark, half(0.45));
        } else if (fragCoord.y > elemSize.y - uEdgePx) {
            half whiteAmt = (uIsDark > 0.5) ? half(0.18) : half(0.55);
            baseCol = mix(baseCol, half3(1.0), whiteAmt);
        }
    } else {
        if (fragCoord.y < uEdgePx) {
            half topAlpha = (uIsDark > 0.5) ? half(0.22) : half(0.70);
            baseCol = mix(baseCol, half3(1.0), topAlpha);
        } else if (fragCoord.y > elemSize.y - uEdgePx) {
            half3 botTint = half3(0.557, 0.588, 0.635); // #8E96A2
            baseCol = mix(baseCol, botTint, half(0.35));
        }
    }

    return half4(clamp(baseCol, half3(0.0), half3(1.0)), 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object AtomicMetalShaderRegistry {
    private val shaders = EnumMap<MetalRole, RuntimeShader>(MetalRole::class.java)

    fun shaderFor(role: MetalRole): RuntimeShader {
        return synchronized(shaders) {
            shaders.getOrPut(role) {
                if (role == MetalRole.BACKGROUND) {
                    RuntimeShader(ATOMIC_RUBIDIUM_AGSL)
                } else {
                    RuntimeShader(ATOMIC_METAL_AGSL)
                }
            }
        }
    }
}

/**
 * API 31–32 off-thread pre-rendered strip cache.
 * Renders the vertical env(s) strip once on Dispatchers.Default for PLATE / DOCK / BUTTON (+ DOCK_PILL)
 * and reuses the ImageBitmap across draws without allocations.
 */
internal object AtomicMetalBitmapCache {
    data class StripKey(
        val isDark: Boolean,
        val textSafe: Boolean,
        val isInsetPill: Boolean
    )

    private const val STRIP_W = 4
    private const val STRIP_H = 512

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = mutableStateMapOf<StripKey, ImageBitmap>()
    private val inFlight = mutableSetOf<StripKey>()

    fun getOrSchedule(key: StripKey): ImageBitmap? {
        cache[key]?.let { return it }
        val shouldLaunch = synchronized(inFlight) { inFlight.add(key) }
        if (shouldLaunch) {
            scope.launch {
                val bitmap = buildStripBitmap(key)
                withContext(Dispatchers.Main) {
                    cache[key] = bitmap
                    synchronized(inFlight) { inFlight.remove(key) }
                }
            }
        }
        return null
    }

    private fun buildStripBitmap(key: StripKey): ImageBitmap {
        val pixels = IntArray(STRIP_W * STRIP_H)
        for (y in 0 until STRIP_H) {
            val s = y.toFloat() / (STRIP_H - 1).toFloat()
            var argb = LivingBudget.atomicEnvRampArgb(
                s = s,
                isDark = key.isDark,
                textSafeClamp = key.textSafe
            )
            if (key.isInsetPill) {
                val insetColor = if (key.isDark) 0xFF14171B.toInt() else 0xFFBFC5CD.toInt()
                argb = blendArgb(argb, insetColor, 0.42f)
            }
            val rowOffset = y * STRIP_W
            for (x in 0 until STRIP_W) {
                pixels[rowOffset + x] = argb
            }
        }
        val image = ImageBitmap(
            width = STRIP_W,
            height = STRIP_H,
            config = ImageBitmapConfig.Argb8888
        )
        image.asAndroidBitmap().setPixels(pixels, 0, STRIP_W, 0, 0, STRIP_W, STRIP_H)
        return image
    }

    private fun blendArgb(bg: Int, fg: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        val r = (((bg ushr 16) and 0xFF) * (1f - a) + ((fg ushr 16) and 0xFF) * a).roundToInt().coerceIn(0, 255)
        val g = (((bg ushr 8) and 0xFF) * (1f - a) + ((fg ushr 8) and 0xFF) * a).roundToInt().coerceIn(0, 255)
        val b = ((bg and 0xFF) * (1f - a) + (fg and 0xFF) * a).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/**
 * Draws the cool #5B6573 shadow (22% alpha, 16dp blur, y=6dp) reserved for the Atomic Rubidium
 * Header Plate and Dock/SearchOrb.
 */
fun Modifier.atomicMetalShadow(
    shape: Shape,
    blur: Dp = 16.dp,
    offsetY: Dp = 6.dp
): Modifier = this.drawWithCache {
    val blurPx = blur.toPx().coerceAtLeast(1f)
    val offsetYPx = offsetY.toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    val shadowPath = Path().apply { addOutline(outline) }
    val shadowArgb = Color(0xFF5B6573).copy(alpha = 0.22f).toArgb()
    val paint = Paint().asFrameworkPaint().apply {
        isAntiAlias = true
        color = shadowArgb
        setShadowLayer(blurPx, 0f, offsetYPx, shadowArgb)
    }
    onDrawBehind {
        drawIntoCanvas { canvas ->
            when (outline) {
                is Outline.Rectangle -> canvas.nativeCanvas.drawRect(
                    0f, 0f, size.width, size.height, paint
                )
                is Outline.Rounded -> canvas.nativeCanvas.drawPath(
                    shadowPath.asAndroidPathCompat(outline),
                    paint
                )
                is Outline.Generic -> drawPath(shadowPath, color = Color(0xFF5B6573).copy(alpha = 0.14f))
            }
        }
    }
}

private fun Path.asAndroidPathCompat(outline: Outline.Rounded): android.graphics.Path {
    val rr = outline.roundRect
    return android.graphics.Path().apply {
        val radii = floatArrayOf(
            rr.topLeftCornerRadius.x, rr.topLeftCornerRadius.y,
            rr.topRightCornerRadius.x, rr.topRightCornerRadius.y,
            rr.bottomRightCornerRadius.x, rr.bottomRightCornerRadius.y,
            rr.bottomLeftCornerRadius.x, rr.bottomLeftCornerRadius.y
        )
        addRoundRect(
            android.graphics.RectF(rr.left, rr.top, rr.right, rr.bottom),
            radii,
            android.graphics.Path.Direction.CW
        )
    }
}

/**
 * Applies the opaque Atomic Rubidium brushed metal finish ONLY to authorized chrome roles.
 * Tracks visibility so tilt sensors run ONLY when at least one metal piece is mounted,
 * and reads clock/sensor values strictly inside the draw pass.
 */
fun Modifier.atomicMetalSurface(
    role: MetalRole,
    shape: Shape,
    textSafe: Boolean = true,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled || !RubidiumTheme.effects.hasMetalGradient) return@composed this

    val colors = RubidiumTheme.colors
    val metalEnv = LocalAtomicMetalEnvironment.current
    val isDark = colors.isDark
    val fallbackFill = if (role == MetalRole.DOCK_PILL) colors.dockSelected else colors.plate
    val density = LocalDensity.current
    val edgePx = with(density) { 1.dp.toPx().coerceAtLeast(1f) }
    val falloffPx = with(density) { 2.dp.toPx().coerceAtLeast(1f) }

    if (metalEnv != null) {
        DisposableEffect(metalEnv, role) {
            val unregister = metalEnv.registerPiece()
            onDispose { unregister() }
        }
    }

    var topLeftWindow by remember { mutableStateOf(Offset.Zero) }
    val topHighlightColor = if (role == MetalRole.DOCK_PILL) {
        if (isDark) Color(0xFF0A0C0E).copy(alpha = 0.55f) else Color(0xFF8E96A2).copy(alpha = 0.45f)
    } else {
        Color.White.copy(alpha = if (isDark) 0.22f else 0.70f)
    }
    val bottomRimColor = if (role == MetalRole.DOCK_PILL) {
        Color.White.copy(alpha = if (isDark) 0.18f else 0.55f)
    } else {
        Color(0xFF8E96A2).copy(alpha = 0.35f)
    }

    val positionedMod = this.onGloballyPositioned { coords ->
        topLeftWindow = coords.positionInWindow()
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val hasFringe = role == MetalRole.PLATE || role == MetalRole.DOCK ||
            role == MetalRole.DOCK_PILL || role == MetalRole.BUTTON
        val hasSpecular = role == MetalRole.PLATE || role == MetalRole.DOCK ||
            role == MetalRole.BUTTON || role == MetalRole.ORB
        val hasGrain = role != MetalRole.BACKGROUND
        val isInsetPill = role == MetalRole.DOCK_PILL

        positionedMod.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val clipShapePath = Path().apply { addOutline(outline) }
            val runtimeShader = AtomicMetalShaderRegistry.shaderFor(role)
            val frameworkPaint = FrameworkPaint().apply {
                isAntiAlias = true
            }
            val topBevelBrush = Brush.verticalGradient(
                0f to topHighlightColor,
                0.28f to Color.Transparent,
                0.72f to Color.Transparent,
                1f to bottomRimColor
            )
            val rimStroke = Stroke(width = edgePx)

            onDrawBehind {
                val env = metalEnv
                val timeSec = if (env?.isFrozenOrReducedMotion == true) 0f else LivingClock.timeSeconds
                val budgetMult = env?.budgetMultiplier ?: 1f
                val breathSample = if (env?.isFrozenOrReducedMotion == true) {
                    0f
                } else {
                    Breath(LivingBudget.ATOMIC_CONTRAST_BREATH_SEC)
                }
                val passingProgress = if (env?.isFrozenOrReducedMotion == true || budgetMult <= 0.001f) {
                    -1f
                } else {
                    LivingBudget.atomicPassingLightProgress(timeSec)
                }
                val tiltVal = when {
                    env == null || env.isFrozenOrReducedMotion -> 0f
                    env.hasGravitySensor -> env.tiltX * 0.04f + env.tiltY * 0.025f
                    else -> 0.025f * sin(2f * PI.toFloat() * (timeSec / LivingBudget.ATOMIC_NO_SENSOR_DRIFT_SEC))
                }
                val screenW = (env?.screenWidthPx ?: size.width).coerceAtLeast(1f)
                val screenH = (env?.screenHeightPx ?: size.height).coerceAtLeast(1f)

                runtimeShader.setFloatUniform("uElemTopLeft", topLeftWindow.x, topLeftWindow.y)
                runtimeShader.setFloatUniform("uElemSize", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                runtimeShader.setFloatUniform("uScreenSize", screenW, screenH)
                runtimeShader.setFloatUniform("uTime", timeSec)
                runtimeShader.setFloatUniform("uBreathWave", breathSample)
                runtimeShader.setFloatUniform("uTilt", tiltVal)
                runtimeShader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
                runtimeShader.setFloatUniform("uTextSafe", if (textSafe) 1f else 0f)
                runtimeShader.setFloatUniform("uBudgetMult", budgetMult)
                runtimeShader.setFloatUniform("uPassingProgress", passingProgress)
                runtimeShader.setFloatUniform("uHasFringe", if (hasFringe) 1f else 0f)
                runtimeShader.setFloatUniform("uHasSpecular", if (hasSpecular) 1f else 0f)
                runtimeShader.setFloatUniform("uHasGrain", if (hasGrain) 1f else 0f)
                runtimeShader.setFloatUniform("uIsInsetPill", if (isInsetPill) 1f else 0f)
                runtimeShader.setFloatUniform("uEdgePx", edgePx)
                runtimeShader.setFloatUniform("uFalloffPx", falloffPx)
                frameworkPaint.shader = runtimeShader

                clipPath(clipShapePath) {
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, frameworkPaint)
                    }
                    drawPath(path = clipShapePath, brush = topBevelBrush, style = rimStroke)
                }
            }
        }
    } else {
        // API 31-32 fallback: pre-rendered off-thread strip, 20s pan (+-6% height), passing-light linear gradient,
        // 1dp bevel strokes, ZERO fringe and ZERO grain.
        val stripKey = remember(isDark, textSafe, role) {
            AtomicMetalBitmapCache.StripKey(
                isDark = isDark,
                textSafe = textSafe,
                isInsetPill = role == MetalRole.DOCK_PILL
            )
        }

        positionedMod.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val clipShapePath = Path().apply { addOutline(outline) }
            val topBevelBrush = Brush.verticalGradient(
                0f to topHighlightColor,
                0.28f to Color.Transparent,
                0.72f to Color.Transparent,
                1f to bottomRimColor
            )
            val rimStroke = Stroke(width = edgePx)

            onDrawBehind {
                val strip = AtomicMetalBitmapCache.getOrSchedule(stripKey)
                val env = metalEnv
                val frozen = env?.isFrozenOrReducedMotion == true
                val timeSec = if (frozen) 0f else LivingClock.timeSeconds
                val budgetMult = env?.budgetMultiplier ?: 1f

                clipPath(clipShapePath) {
                    if (strip == null) {
                        drawRect(color = fallbackFill)
                    } else {
                        val pan = if (frozen || budgetMult <= 0.001f) {
                            0f
                        } else {
                            LivingBudget.ATOMIC_FALLBACK_PAN_FRAC *
                                sin(2f * PI.toFloat() * (timeSec / LivingBudget.ATOMIC_FALLBACK_PAN_SEC))
                        }
                        val srcHeight = (strip.height * 0.72f).roundToInt().coerceIn(8, strip.height)
                        val maxSrcY = (strip.height - srcHeight).coerceAtLeast(0)
                        val srcTop = ((0.5f + pan) * maxSrcY).roundToInt().coerceIn(0, maxSrcY)
                        drawImage(
                            image = strip,
                            srcOffset = IntOffset(0, srcTop),
                            srcSize = IntSize(strip.width, srcHeight),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(
                                size.width.roundToInt().coerceAtLeast(1),
                                size.height.roundToInt().coerceAtLeast(1)
                            )
                        )
                    }

                    val passingP = if (frozen || budgetMult <= 0.001f) {
                        -1f
                    } else {
                        LivingBudget.atomicPassingLightProgress(timeSec)
                    }
                    if (passingP >= 0f) {
                        val centerX = (-0.2f + 1.4f * passingP) * size.width
                        val halfBand = size.width * (LivingBudget.ATOMIC_PASSING_LIGHT_WIDTH_FRAC * 0.5f)
                        val peakAlpha = (LivingBudget.ATOMIC_PASSING_LIGHT_LUMA_PEAK * budgetMult).coerceIn(0f, 0.14f)
                        drawRect(
                            brush = Brush.linearGradient(
                                0f to Color.Transparent,
                                0.5f to Color.White.copy(alpha = peakAlpha),
                                1f to Color.Transparent,
                                start = Offset(centerX - halfBand, 0f),
                                end = Offset(centerX + halfBand, size.height)
                            )
                        )
                    }

                    drawPath(path = clipShapePath, brush = topBevelBrush, style = rimStroke)
                }
            }
        }
    }
}
