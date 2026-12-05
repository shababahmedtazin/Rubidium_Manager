package com.shabab.rubidium.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.data.model.AmbientKind
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.PlateStyle
import com.shabab.rubidium.data.model.ThemePackIds
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.ambient.AmbientSpec
import com.shabab.rubidium.ui.design.ambient.drawMiniAmbientPreview
import com.shabab.rubidium.ui.design.components.Numeral
import com.shabab.rubidium.ui.design.components.NumeralSize
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.tokens.RubidiumColorTokens
import com.shabab.rubidium.ui.design.tokens.previewPaletteTokens
import com.shabab.rubidium.ui.design.tokens.resolveUseDarkForPack
import com.shabab.rubidium.ui.design.tokens.wcagContrastRatio

@Composable
fun PalettePickerGrid(
    selectedPackId: String,
    appearanceMode: AppearanceMode,
    onSelectPack: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "palette_card"
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val spacing = RubidiumTheme.spacing
    val normalizedSelected = ThemePackIds.normalize(selectedPackId)
    val packRows = remember { ThemePackIds.STANDARD.chunked(2) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        packRows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                rowItems.forEach { packId ->
                    val useDark = resolveUseDarkForPack(
                        packId = packId,
                        appearanceMode = appearanceMode,
                        systemDark = systemDark
                    )
                    val previewTokens = remember(packId, useDark) {
                        previewPaletteTokens(
                            packId = packId,
                            useDark = useDark,
                            context = context
                        )
                    }
                    PaletteSwatchPanel(
                        packId = packId,
                        preview = previewTokens,
                        selected = normalizedSelected == packId,
                        useDark = useDark,
                        testTag = "${testTagPrefix}_${packId}",
                        onClick = { onSelectPack(packId) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PaletteSwatchPanel(
    packId: String,
    preview: RubidiumColorTokens,
    selected: Boolean,
    useDark: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val displayName = ThemePackIds.displayName(packId)

    Panel(
        modifier = modifier,
        hue = if (selected) colors.ink else null,
        radius = radii.panel,
        contentPadding = spacing.gap,
        onClick = onClick,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.palettePreviewHeight * 0.68f)
                .clip(RoundedCornerShape(radii.chip)),
            horizontalArrangement = Arrangement.spacedBy(sizes.segBarGap)
        ) {
            Box(
                modifier = Modifier
                    .weight(0.46f)
                    .fillMaxHeight()
                    .background(preview.paper)
            )
            Box(
                modifier = Modifier
                    .weight(0.32f)
                    .fillMaxHeight()
                    .background(preview.ink)
            )
            Box(
                modifier = Modifier
                    .weight(0.22f)
                    .fillMaxHeight()
                    .background(preview.signal)
            )
        }

        Spacer(Modifier.height(spacing.md))

        val titleColor = if (selected) colors.onInk else colors.ink
        val subColor = if (selected) {
            colors.onInk.copy(alpha = if (colors.isHighContrast) 0.88f else 0.68f)
        } else {
            colors.muted
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = typography.panelTitle,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (useDark) "Dark" else "Light",
                    style = typography.label,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected $displayName",
                    tint = colors.onInk,
                    modifier = Modifier.size(sizes.iconSm)
                )
            } else {
                SignalDot(color = preview.signal)
            }
        }
    }
}

@Composable
fun SpecialsByDeveloperRow(
    selectedPackId: String,
    appearanceMode: AppearanceMode,
    plateStyle: PlateStyle,
    onSelectPack: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "special_pack"
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val spacing = RubidiumTheme.spacing
    val normalizedSelected = ThemePackIds.normalize(selectedPackId)

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        items(items = ThemePackIds.SPECIALS, key = { it }) { packId ->
            val useDark = resolveUseDarkForPack(
                packId = packId,
                appearanceMode = appearanceMode,
                systemDark = systemDark
            )
            val preview = remember(packId, useDark, plateStyle) {
                previewPaletteTokens(
                    packId = packId,
                    useDark = useDark,
                    context = context,
                    plateStyle = plateStyle
                )
            }
            SpecialPackPreviewCard(
                packId = packId,
                preview = preview,
                selected = normalizedSelected == packId,
                testTag = "${testTagPrefix}_$packId",
                onClick = { onSelectPack(packId) }
            )
        }
    }
}

@Composable
private fun SpecialPackPreviewCard(
    packId: String,
    preview: RubidiumColorTokens,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    val cardShape = RoundedCornerShape(radii.panel)
    val miniSurfaceShape = RoundedCornerShape(radii.inner)
    val miniDockShape = RoundedCornerShape(radii.pill)
    val miniPlateShape = RoundedCornerShape(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomStart = radii.inner,
        bottomEnd = radii.inner
    )

    val isHive = preview.effects.ambientKind == AmbientKind.HIVE
    val subtitle = when (packId) {
        ThemePackIds.HIVE -> "Comb lines & glow"
        ThemePackIds.ATOMIC_RUBIDIUM -> if (preview.isDark) "Dark brushed steel" else "Polished silver metal"
        ThemePackIds.RUBIDIUM_FLAME -> "Flame field & embers"
        ThemePackIds.CONTRAST -> "7:1 outlined"
        ThemePackIds.MELLOW -> if (preview.isDark) "Calm tonal dark" else "Calm tonal light"
        else -> "Draft preview"
    }
    val metricValue = when (packId) {
        ThemePackIds.HIVE -> "94"
        ThemePackIds.ATOMIC_RUBIDIUM -> "86"
        ThemePackIds.RUBIDIUM_FLAME -> "62"
        ThemePackIds.CONTRAST -> "100"
        ThemePackIds.MELLOW -> "42"
        else -> "94"
    }
    val metricUnit = when (packId) {
        ThemePackIds.CONTRAST -> "V"
        ThemePackIds.MELLOW, ThemePackIds.RUBIDIUM_FLAME -> "°C"
        else -> "%"
    }

    val ambientBehindMod = if (preview.ambient !is AmbientSpec.None) {
        Modifier.drawBehind {
            drawMiniAmbientPreview(
                spec = preview.ambient,
                width = size.width,
                height = size.height
            )
        }
    } else {
        Modifier
    }

    val miniPlateRimMod = if (preview.effects.hasCombRim || preview.effects.hasFlameRim || preview.effects.hasBevelHairlines) {
        Modifier.drawWithCache {
            val cornerPx = radii.inner.toPx().coerceAtMost(size.height / 2f)
            val strokePx = 2.dp.toPx()
            val inset = strokePx / 2f
            val w = size.width
            val h = size.height
            val rimPath = Path().apply {
                moveTo(inset, h - cornerPx)
                arcTo(
                    rect = Rect(inset, h - cornerPx * 2f + inset, cornerPx * 2f - inset, h - inset),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo((w - cornerPx).coerceAtLeast(cornerPx), h - inset)
                arcTo(
                    rect = Rect(w - cornerPx * 2f + inset, h - cornerPx * 2f + inset, w - inset, h - inset),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
            }
            val rimColor = when {
                preview.effects.hasBevelHairlines -> (preview.ambient as? AmbientSpec.AtomicRubidium)?.bevelHighlight ?: Color.White
                else -> preview.signal
            }
            val rimBrush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.2f to rimColor.copy(alpha = 0.50f),
                0.5f to rimColor.copy(alpha = 0.72f),
                0.8f to rimColor.copy(alpha = 0.50f),
                1f to Color.Transparent
            )
            onDrawBehind {
                drawPath(path = rimPath, brush = rimBrush, style = Stroke(width = strokePx, cap = StrokeCap.Round))
            }
        }
    } else {
        Modifier
    }

    val outlineColor = preview.controlOutline
    val cardBorderMod = when {
        selected -> Modifier.border(
            width = sizes.specialPackStroke,
            color = colors.signal,
            shape = cardShape
        )
        outlineColor != null -> Modifier.border(
            width = 2.dp,
            color = outlineColor,
            shape = cardShape
        )
        else -> Modifier
    }

    Box(
        modifier = modifier
            .width(sizes.specialPackWidth)
            .heightIn(min = sizes.specialPackHeight)
            .clip(cardShape)
            .background(preview.paper, cardShape)
            .then(ambientBehindMod)
            .then(cardBorderMod)
            .inkPressable(testTag = testTag, onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Solid Mini Header Plate (or metal-finished plate preview)
            val miniPlateBgMod = if (preview.effects.hasMetalGradient && preview.plate != preview.signal) {
                val edgeHigh = Color.White.copy(alpha = if (preview.isDark) 0.22f else 0.70f)
                val edgeLow = Color(0xFF8E96A2).copy(alpha = 0.35f)
                Modifier.background(
                    Brush.verticalGradient(
                        0f to edgeHigh,
                        0.12f to preview.plate,
                        0.55f to preview.surfaceTonal,
                        0.88f to preview.dockSelected,
                        1f to edgeLow
                    )
                )
            } else {
                Modifier.background(preview.plate)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(miniPlateShape)
                    .then(miniPlateBgMod)
                    .then(miniPlateRimMod)
                    .padding(horizontal = spacing.gap, vertical = spacing.md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (preview.isDark) "Dark pack" else "Light pack",
                        style = typography.label,
                        color = preview.plateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(radii.chip))
                                .background(preview.onPlate)
                                .padding(spacing.xs),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected ${preview.packName}",
                                tint = preview.plate,
                                modifier = Modifier.size(sizes.iconSm * 0.8f)
                            )
                        }
                    } else {
                        val dotThreshold = if (preview.isHighContrast) 3.5f else 2.6f
                        val dotColor = if (wcagContrastRatio(preview.signal, preview.plate) >= dotThreshold) {
                            preview.signal
                        } else {
                            preview.onPlate
                        }
                        SignalDot(color = dotColor)
                    }
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = preview.packName,
                    style = typography.panelTitle,
                    color = preview.onPlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Mini Screen Body: Giant numeral + Solid mini surface panel + Solid mini dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Numeral(
                    text = metricValue,
                    unit = metricUnit,
                    size = NumeralSize.TITLE_32,
                    color = preview.ink
                )

                val miniPanelBorder = if (outlineColor != null) {
                    Modifier.border(width = 1.5.dp, color = outlineColor, shape = miniSurfaceShape)
                } else {
                    Modifier
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(miniSurfaceShape)
                        .background(preview.surface)
                        .then(miniPanelBorder)
                        .padding(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sizes.miniBarHeight)
                            .clip(RoundedCornerShape(radii.badge)),
                        horizontalArrangement = Arrangement.spacedBy(sizes.segBarGap)
                    ) {
                        Box(Modifier.weight(1f).fillMaxHeight().background(preview.cleanHue))
                        Box(Modifier.weight(1f).fillMaxHeight().background(preview.filesHue))
                        Box(Modifier.weight(1f).fillMaxHeight().background(preview.appsHue))
                        Box(Modifier.weight(1f).fillMaxHeight().background(preview.hardwareHue))
                    }
                    Text(
                        text = subtitle,
                        style = typography.label,
                        color = preview.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val miniDockBorder = if (outlineColor != null) {
                    Modifier.border(width = 1.5.dp, color = preview.onDock, shape = miniDockShape)
                } else {
                    Modifier
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(miniDockShape)
                        .background(preview.dock)
                        .then(miniDockBorder)
                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val miniDockGlowMod = if (isHive) {
                        val glowColor = preview.dockSelected.copy(alpha = 0.35f)
                        Modifier.drawWithCache {
                            val paint = Paint().asFrameworkPaint().apply {
                                isAntiAlias = true
                                color = glowColor.toArgb()
                                setShadowLayer(12.dp.toPx(), 0f, 0f, glowColor.toArgb())
                            }
                            val r = size.minDimension / 2f
                            onDrawBehind {
                                drawIntoCanvas { canvas ->
                                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
                                }
                            }
                        }
                    } else Modifier
                    Box(
                        modifier = Modifier
                            .then(miniDockGlowMod)
                            .clip(miniDockShape)
                            .background(preview.dockSelected)
                            .padding(horizontal = spacing.md, vertical = spacing.xs),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(sizes.signalDot * 1.5f)
                                .height(sizes.signalDot)
                                .clip(miniDockShape)
                                .background(preview.onDockSelected)
                        )
                    }
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(sizes.signalDot)
                                .clip(miniDockShape)
                                .background(preview.onDockMuted)
                        )
                    }
                }
            }
        }
    }
}
