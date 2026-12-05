package com.shabab.rubidium.ui.design.ambient

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import com.shabab.rubidium.data.model.AmbientKind

private const val HIVE_AGSL = """
uniform float2 uResolution;
uniform float2 uOriginPx;
uniform float uBreathWave;
uniform float uBreathLineMod;
uniform float uPulseRadiusPx;
uniform float uPulseSigmaPx;
uniform float uPulseExtraAlpha;
uniform float uOriginGlowAlpha;
uniform float uOriginGlowRadiusPx;
uniform float uGrowIn;
uniform float uCellPx;
uniform float uBaseLineAlpha;
uniform half4 uBaseColor;
uniform half4 uCombColor;
uniform half4 uGlowColor;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
    float distFromOrigin = length(fragCoord - uOriginPx);
    float maxScreenDist = length(max(uOriginPx, uResolution - uOriginPx));

    // Grow-in reveal from origin under the plate
    float growReveal = 1.0;
    if (uGrowIn < 0.999) {
        float revealRadius = maxScreenDist * clamp(uGrowIn, 0.0, 1.0);
        float feather = max(uCellPx * 1.8, 32.0);
        growReveal = 1.0 - smoothstep(revealRadius - feather, revealRadius + 4.0, distFromOrigin);
    }

    // Flat-top hex hairline lattice (1dp-scale crisp stroke)
    float r = max(uCellPx, 16.0);
    float2 s = float2(3.0 * r, 1.7320508 * r);
    float2 a = mod(fragCoord, s) - s * 0.5;
    float2 b = mod(fragCoord - s * 0.5, s) - s * 0.5;
    float2 local = dot(a, a) < dot(b, b) ? a : b;
    float2 q = abs(local);
    float hexDist = max(q.y, q.x * 0.8660254 + q.y * 0.5);
    float edgeRadius = r * 0.8660254;
    float lineStroke = 1.0 - smoothstep(0.0, 1.4, abs(hexDist - edgeRadius));

    // Feature 1: 6s Breath [-1, 1] -> line-alpha multiplier (1 + 0.10 * Breath scaled by LivingBudget)
    float breathMult = max(0.0, 1.0 + uBreathLineMod * clamp(uBreathWave, -1.0, 1.0));

    // Feature 2: One soft ring every 8s at 200dp/s, sigma 64dp, peak extra line alpha +0.12
    float ringDelta = distFromOrigin - uPulseRadiusPx;
    float sigma = max(uPulseSigmaPx, 1.0);
    float ringEnv = exp(-(ringDelta * ringDelta) / (2.0 * sigma * sigma));
    float startFade = smoothstep(0.0, sigma * 0.75, uPulseRadiusPx);
    float endFade = 1.0 - smoothstep(maxScreenDist, maxScreenDist + sigma * 2.5, uPulseRadiusPx);
    float pulseAlpha = uPulseExtraAlpha * ringEnv * startFade * endFade;

    // Vertical legibility mask: 1.0 down to 30% of screen height, fading to 0.25 at the bottom
    float vMask = uv.y <= 0.30 ? 1.0 : mix(1.0, 0.25, smoothstep(0.30, 1.0, uv.y));
    float rawLineAlpha = (uBaseLineAlpha * breathMult + pulseAlpha) * vMask;

    // Behind ListRow text (below 30% plate zone, full text column), line alpha must never exceed 0.12 at pulse peak
    float inListTextZone = smoothstep(0.24, 0.30, uv.y) * (1.0 - smoothstep(0.45, 0.49, abs(uv.x - 0.5)));
    float finalLineAlpha = mix(rawLineAlpha, min(rawLineAlpha, 0.12), inListTextZone) * growReveal;

    // Ambient glow behind the origin (radius <= 320dp, alpha 0.08 dark / 0.10 light, breathing with Breath)
    float glowNormDist = clamp(distFromOrigin / max(uOriginGlowRadiusPx, 1.0), 0.0, 1.0);
    float glowFalloff = pow(1.0 - glowNormDist, 2.0);
    float glowAlpha = uOriginGlowAlpha * breathMult * glowFalloff * vMask * growReveal;

    half3 col = uBaseColor.rgb;
    col = mix(col, uGlowColor.rgb, half(clamp(glowAlpha, 0.0, 0.35)));
    col = mix(col, uCombColor.rgb, half(clamp(lineStroke * finalLineAlpha, 0.0, 0.45)));
    return half4(col, 1.0);
}
"""

internal const val ATOMIC_RUBIDIUM_AGSL = """
uniform float2 uResolution;
uniform float uBreathWave;
uniform float uBreathAmp;
uniform float uTravelProgress;
uniform float uTravelAmp;
uniform float uIsDark;
uniform half4 uBaseColor;
uniform half4 uSurfaceTonal;
uniform half4 uSheenColor;

half3 pastelIridescenceSatin(float s, float isDark) {
    float4 phase = float4(0.0, 0.25, 0.50, 0.75);
    float4 w = 0.5 + 0.5 * cos(6.2831853 * (s + phase));
    w /= max(w.x + w.y + w.z + w.w, 0.001);
    if (isDark > 0.5) {
        return half3(0.435, 0.416, 0.522) * half(w.x) +
               half3(0.369, 0.478, 0.439) * half(w.y) +
               half3(0.541, 0.455, 0.408) * half(w.z) +
               half3(0.373, 0.451, 0.537) * half(w.w);
    } else {
        return half3(0.902, 0.875, 0.961) * half(w.x) +
               half3(0.835, 0.937, 0.898) * half(w.y) +
               half3(0.965, 0.894, 0.863) * half(w.z) +
               half3(0.867, 0.922, 0.969) * half(w.w);
    }
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
    // Soft vertical satin tone shift with cheap sine warp only (no stripes, no fringe, no grain)
    float sineWarp = 0.04 * sin(uv.x * 3.14159 + uv.y * 2.0 + uBreathWave * 0.6);
    float vShift = clamp(uv.y * 0.65 + 0.15 + sineWarp, 0.0, 1.0);
    half3 col = mix(uBaseColor.rgb, uSurfaceTonal.rgb, half(vShift * 0.28));

    // Moving feature 1: Slow +-2.5% luma drift scaled by LivingBudget
    float drift = clamp(uBreathWave, -1.0, 1.0) * uBreathAmp;
    col = mix(col, uSheenColor.rgb, half(clamp(0.5 * abs(drift) + 0.5 * max(drift, 0.0), 0.0, 0.08)));

    // Subtle 0.012 pastel iridescence on satin paper
    half3 irid = pastelIridescenceSatin(uv.y * 0.4 + uv.x * 0.2 + sineWarp, uIsDark);
    col = mix(col, irid, half(0.012));

    // Moving feature 2: Passing light catching the surface every 12s (28% diagonal band, +4% luma)
    if (uTravelProgress >= 0.0 && uTravelAmp > 0.001) {
        float diag = uv.x * 0.65 + uv.y * 0.35;
        float sweepCenter = mix(-0.18, 1.18, clamp(uTravelProgress, 0.0, 1.0));
        float dist = abs(diag - sweepCenter) / 0.14;
        float band = exp(-dist * dist * 2.2);
        col += uSheenColor.rgb * half(band * uTravelAmp * 0.85);
    }

    return half4(clamp(col, half3(0.0), half3(1.0)), 1.0);
}
"""

private const val RUBIDIUM_FLAME_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uRegionHeightPx;
uniform float uHeightBreath;
uniform float uAlphaBreath;
uniform float uAlphaCap;
uniform float uGustProgress;
uniform float uIsDark;
uniform half4 uBaseColor;
uniform half4 uHeatBedColor;
uniform half4 uFlame0;
uniform half4 uFlame1;
uniform half4 uFlame2;
uniform half4 uFlame3;
uniform half4 uFlame4;

float hash21(float2 p) {
    p = fract(p * float2(127.1, 311.7));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float valueNoise1(float x) {
    float i = floor(x);
    float f = fract(x);
    float u = f * f * (3.0 - 2.0 * f);
    return mix(hash11(i), hash11(i + 1.0), u);
}

float valueNoise2(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// 3 octaves with constant loop bounds for AGSL
float fbm3(float2 p) {
    float v = 0.0;
    float amp = 0.5;
    float2 shift = float2(19.7, 31.3);
    for (int i = 0; i < 3; i++) {
        v += amp * valueNoise2(p);
        p = p * 2.03 + shift;
        amp *= 0.5;
    }
    return v;
}

half4 main(float2 fragCoord) {
    float localPx = uResolution.y - fragCoord.y;
    if (localPx < 0.0 || localPx > uRegionHeightPx) {
        return half4(uBaseColor.rgb, 1.0);
    }

    float yNorm = clamp(localPx / max(uRegionHeightPx, 1.0), 0.0, 1.0);
    float xNorm = fragCoord.x / max(uResolution.x, 1.0);

    // Scrollable center text-column legibility mask above dock skirt (bottom & side edges stay full strength)
    float inScrollTextCol = smoothstep(0.28, 0.38, yNorm) * (1.0 - smoothstep(0.42, 0.48, abs(xNorm - 0.5)));
    float textMask = mix(1.0, 0.08, inScrollTextCol);

    // Heat bed under the tongues: #5A0A26 at alpha 0.14 at bottom fading to 0 at region top, +-20% horizontal noise
    float bedMod = 0.80 + 0.40 * valueNoise1(xNorm * 3.2 + 0.07 * uTime);
    float bedAlpha = 0.14 * pow(max(0.0, 1.0 - yNorm), 1.4) * bedMod * uAlphaBreath * textMask;
    half3 col = mix(uBaseColor.rgb, uHeatBedColor.rgb, half(clamp(bedAlpha, 0.0, 0.25)));

    // 1. Rising coordinate & 2. Domain-warped 3-octave fBm
    float aspect = uResolution.x / max(uRegionHeightPx, 1.0);
    float2 p = float2(xNorm * aspect * 1.15, yNorm * 1.55);
    float2 q = float2(
        fbm3(p + float2(0.0, -0.20 * uTime)),
        fbm3(p + float2(5.2, 1.3 - 0.28 * uTime))
    );
    float n = fbm3(p + 1.4 * q + float2(0.0, -0.30 * uTime));

    // 3. Vertical fade mask carving variable tongue heights + single +12% traveling gust
    float tNoise = valueNoise1(xNorm * 2.2 + 0.25 * uTime);
    float gustBoost = 0.0;
    if (uGustProgress >= 0.0) {
        float gustCenter = mix(-0.18, 1.18, clamp(uGustProgress, 0.0, 1.0));
        float gd = (xNorm - gustCenter) / 0.16;
        gustBoost = 0.12 * exp(-gd * gd);
    }
    float Hx = clamp((0.55 + 0.45 * tNoise) * uHeightBreath * (1.0 + gustBoost), 0.08, 1.0);
    float yRatio = clamp(yNorm / Hx, 0.0, 1.0);
    float m = pow(max(0.0, 1.0 - yRatio), 1.8);

    // 4. Heat -> reddish-violet color ramp + 1/255 anti-banding dither
    float heat = clamp(m * (0.35 + 0.90 * n) - 0.12, 0.0, 1.0);
    float alpha = smoothstep(0.08, 0.50, heat) * uAlphaCap * uAlphaBreath * textMask;

    float s1 = uIsDark > 0.5 ? 0.30 : 0.35;
    float s2 = uIsDark > 0.5 ? 0.55 : 0.60;
    float s3 = uIsDark > 0.5 ? 0.75 : 0.80;

    half3 flameCol = uFlame0.rgb;
    flameCol = mix(flameCol, uFlame1.rgb, half(smoothstep(0.10, s1, heat)));
    flameCol = mix(flameCol, uFlame2.rgb, half(smoothstep(s1, s2, heat)));
    flameCol = mix(flameCol, uFlame3.rgb, half(smoothstep(s2, s3, heat)));
    flameCol = mix(flameCol, uFlame4.rgb, half(smoothstep(s3, 0.92, heat)));

    col = mix(col, flameCol, half(clamp(alpha, 0.0, 0.85)));
    float dither = ((hash21(fragCoord) - 0.5) / 255.0) * smoothstep(0.0, 0.04, alpha + bedAlpha);
    return half4(clamp(col + half3(dither), half3(0.0), half3(1.0)), 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class AmbientRuntimeBrush(
    private val kind: AmbientKind
) : ShaderBrush() {

    private val shader: RuntimeShader = when (kind) {
        AmbientKind.HIVE -> RuntimeShader(HIVE_AGSL)
        AmbientKind.ATOMIC_RUBIDIUM -> AtomicMetalShaderRegistry.shaderFor(MetalRole.BACKGROUND)
        AmbientKind.RUBIDIUM_FLAME -> RuntimeShader(RUBIDIUM_FLAME_AGSL)
        AmbientKind.NONE -> RuntimeShader(HIVE_AGSL)
    }

    fun updateUniforms(
        spec: AmbientSpec,
        widthPx: Float,
        heightPx: Float,
        breathMinusOneToOne: Float,
        travelProgress: Float,
        budget: LivingBudget,
        cellRadiusPx: Float,
        hiveOriginYPx: Float,
        hivePulseRadiusPx: Float,
        hivePulseSigmaPx: Float,
        hiveOriginGlowMaxRadiusPx: Float,
        hiveGrowIn: Float,
        flameTimeSec: Float = 0f,
        flameRegionHeightPx: Float = 1f,
        flameHeightBreath: Float = 1f,
        flameAlphaBreath: Float = 1f,
        flameAlphaCap: Float = 0.34f
    ) {
        shader.setFloatUniform("uResolution", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
        if (spec !is AmbientSpec.RubidiumFlame) {
            shader.setFloatUniform("uBreathWave", breathMinusOneToOne.coerceIn(-1f, 1f))
        }

        when (spec) {
            is AmbientSpec.Hive -> {
                shader.setFloatUniform("uOriginPx", widthPx * 0.5f, hiveOriginYPx)
                shader.setFloatUniform("uBreathLineMod", budget.amplitude(LivingBudget.HIVE_BREATH_LINE_MOD))
                shader.setFloatUniform("uPulseRadiusPx", hivePulseRadiusPx)
                shader.setFloatUniform("uPulseSigmaPx", hivePulseSigmaPx)
                shader.setFloatUniform("uPulseExtraAlpha", budget.amplitude(LivingBudget.HIVE_PULSE_EXTRA_ALPHA))
                shader.setFloatUniform("uOriginGlowAlpha", spec.originGlowAlpha)
                shader.setFloatUniform(
                    "uOriginGlowRadiusPx",
                    hiveOriginGlowMaxRadiusPx.coerceAtMost(widthPx.coerceAtLeast(1f) * 0.95f)
                )
                shader.setFloatUniform("uGrowIn", hiveGrowIn.coerceIn(0f, 1f))
                shader.setFloatUniform("uCellPx", cellRadiusPx)
                shader.setFloatUniform("uBaseLineAlpha", spec.baseLineAlpha)
                setColorUniform("uBaseColor", spec.baseColor)
                setColorUniform("uCombColor", spec.combLineColor)
                setColorUniform("uGlowColor", spec.glowColor)
            }
            is AmbientSpec.AtomicRubidium -> {
                shader.setFloatUniform("uBreathAmp", budget.amplitude(LivingBudget.ATOMIC_SATIN_LUMA_AMP))
                shader.setFloatUniform("uTravelProgress", travelProgress)
                shader.setFloatUniform("uTravelAmp", budget.amplitude(LivingBudget.ATOMIC_PASSING_LIGHT_LUMA_PEAK))
                shader.setFloatUniform("uIsDark", if (spec.isDark) 1f else 0f)
                setColorUniform("uBaseColor", spec.baseColor)
                setColorUniform("uSurfaceTonal", spec.surfaceTonalColor)
                setColorUniform("uSheenColor", spec.sheenColor)
            }
            is AmbientSpec.RubidiumFlame -> {
                shader.setFloatUniform("uTime", flameTimeSec)
                shader.setFloatUniform("uRegionHeightPx", flameRegionHeightPx.coerceAtLeast(1f))
                shader.setFloatUniform("uHeightBreath", flameHeightBreath)
                shader.setFloatUniform("uAlphaBreath", flameAlphaBreath)
                shader.setFloatUniform("uAlphaCap", flameAlphaCap)
                shader.setFloatUniform("uGustProgress", travelProgress)
                shader.setFloatUniform("uIsDark", if (spec.isDark) 1f else 0f)
                setColorUniform("uBaseColor", spec.baseColor)
                setColorUniform("uHeatBedColor", spec.heatBedColor)
                if (spec.isDark) {
                    setColorUniform("uFlame0", Color(0xFF5A0A26))
                    setColorUniform("uFlame1", spec.flameDeep)
                    setColorUniform("uFlame2", spec.flameMid)
                    setColorUniform("uFlame3", spec.flameViolet)
                    setColorUniform("uFlame4", spec.flamePeak)
                } else {
                    setColorUniform("uFlame0", spec.flameDeep)
                    setColorUniform("uFlame1", spec.flameMid)
                    setColorUniform("uFlame2", spec.emberColor)
                    setColorUniform("uFlame3", spec.flameViolet)
                    setColorUniform("uFlame4", spec.flamePeak)
                }
            }
            AmbientSpec.None -> Unit
        }
    }

    private fun setColorUniform(name: String, color: Color) {
        shader.setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
    }

    override fun createShader(size: Size): Shader = shader
}
