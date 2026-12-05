package com.shabab.rubidium.ui.design.ambient

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.shabab.rubidium.data.model.AmbientKind

@Immutable
sealed interface AmbientSpec {
    val kind: AmbientKind

    @Immutable
    data object None : AmbientSpec {
        override val kind: AmbientKind = AmbientKind.NONE
    }

    @Immutable
    data class Hive(
        val baseColor: Color,
        val combLineColor: Color,
        val glowColor: Color,
        val isDark: Boolean = true,
        val baseLineAlpha: Float = if (isDark) 0.07f else 0.10f,
        val originGlowAlpha: Float = if (isDark) 0.08f else 0.10f
    ) : AmbientSpec {
        override val kind: AmbientKind = AmbientKind.HIVE
    }

    @Immutable
    data class AtomicRubidium(
        val baseColor: Color,
        val surfaceTonalColor: Color,
        val sheenColor: Color,
        val grainColor: Color,
        val bevelHighlight: Color,
        val bevelShadow: Color,
        val isDark: Boolean = false
    ) : AmbientSpec {
        override val kind: AmbientKind = AmbientKind.ATOMIC_RUBIDIUM
    }

    @Immutable
    data class RubidiumFlame(
        val baseColor: Color,
        val heatBedColor: Color,
        val flameDeep: Color,
        val flameMid: Color,
        val flameViolet: Color,
        val flamePeak: Color,
        val emberColor: Color,
        val isDark: Boolean = true,
        val alphaCap: Float = if (isDark) 0.34f else 0.20f
    ) : AmbientSpec {
        override val kind: AmbientKind = AmbientKind.RUBIDIUM_FLAME
    }
}
