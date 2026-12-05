package com.shabab.rubidium.ui.screenshots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.shabab.rubidium.data.model.ScreenshotAlbum
import com.shabab.rubidium.data.model.ScreenshotItem
import com.shabab.rubidium.ui.design.RubidiumTheme
import kotlin.math.abs

@Composable
fun albumAccentColor(album: ScreenshotAlbum): Color {
    val colors = RubidiumTheme.colors
    return when (album) {
        ScreenshotAlbum.CHAT -> colors.cleanHue
        ScreenshotAlbum.SOCIAL -> colors.appsHue
        ScreenshotAlbum.GAMES -> colors.hardwareHue
        ScreenshotAlbum.BANKING -> colors.filesHue
        ScreenshotAlbum.OTHER -> colors.signal
    }
}

@Composable
fun ScreenshotFakeUiArt(
    item: ScreenshotItem,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = RubidiumTheme.radii.inner
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val albumHue = albumAccentColor(item.album)

    val secondaryHue = remember(item.visualSeed, colors) {
        val pool = listOf(
            colors.signal,
            colors.cleanHue,
            colors.filesHue,
            colors.appsHue,
            colors.hardwareHue
        )
        pool[abs(item.visualSeed + 3) % pool.size]
    }
    val cardFill = colors.surface
    val backingFill = colors.well
    val subtleBar = colors.muted.copy(alpha = 0.28f)
    val bannerColor = colors.warn

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(backingFill)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = spacing.md.toPx().coerceAtMost(w * 0.08f)
            val corner = cornerRadius.toPx() * 0.55f

            drawRect(color = backingFill)

            // Fake status/app bar
            drawRoundRect(
                color = cardFill,
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2f, h * 0.11f),
                cornerRadius = CornerRadius(corner, corner)
            )
            drawCircle(
                color = albumHue,
                radius = (h * 0.028f).coerceAtLeast(4f),
                center = Offset(pad + h * 0.055f, pad + h * 0.055f)
            )

            val contentTop = pad + h * 0.15f
            val contentW = w - pad * 2f

            when (item.album) {
                ScreenshotAlbum.CHAT -> {
                    val bubbleH = h * 0.11f
                    drawRoundRect(
                        color = cardFill,
                        topLeft = Offset(pad, contentTop),
                        size = Size(contentW * 0.72f, bubbleH),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    drawRoundRect(
                        color = albumHue,
                        topLeft = Offset(w - pad - contentW * 0.68f, contentTop + bubbleH + pad * 0.7f),
                        size = Size(contentW * 0.68f, bubbleH * 0.9f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    drawRoundRect(
                        color = cardFill,
                        topLeft = Offset(pad, contentTop + bubbleH * 2.25f + pad),
                        size = Size(contentW * 0.80f, bubbleH * 1.15f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    drawRoundRect(
                        color = cardFill,
                        topLeft = Offset(pad, h - pad - h * 0.10f),
                        size = Size(contentW, h * 0.10f),
                        cornerRadius = CornerRadius(h * 0.05f, h * 0.05f)
                    )
                }
                ScreenshotAlbum.SOCIAL -> {
                    val avR = h * 0.045f
                    drawCircle(
                        color = albumHue,
                        radius = avR,
                        center = Offset(pad + avR, contentTop + avR)
                    )
                    drawRoundRect(
                        color = subtleBar,
                        topLeft = Offset(pad + avR * 2.5f, contentTop + avR * 0.45f),
                        size = Size(contentW * 0.55f, avR * 0.9f),
                        cornerRadius = CornerRadius(avR, avR)
                    )
                    val mediaTop = contentTop + avR * 2.6f
                    drawRoundRect(
                        color = albumHue,
                        topLeft = Offset(pad, mediaTop),
                        size = Size(contentW, h * 0.40f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    drawCircle(
                        color = secondaryHue,
                        radius = w * 0.14f,
                        center = Offset(w * 0.65f, mediaTop + h * 0.18f)
                    )
                    drawRoundRect(
                        color = cardFill,
                        topLeft = Offset(pad, mediaTop + h * 0.43f),
                        size = Size(contentW * 0.65f, h * 0.07f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                }
                ScreenshotAlbum.GAMES -> {
                    drawRoundRect(
                        color = cardFill,
                        topLeft = Offset(pad, contentTop),
                        size = Size(contentW, h * 0.44f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    drawRoundRect(
                        color = colors.cleanHue,
                        topLeft = Offset(pad + pad, contentTop + pad),
                        size = Size(contentW * 0.55f, h * 0.045f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    val joyY = h - pad - h * 0.13f
                    drawCircle(
                        color = cardFill,
                        radius = h * 0.085f,
                        center = Offset(pad + h * 0.10f, joyY)
                    )
                    drawCircle(
                        color = secondaryHue,
                        radius = h * 0.06f,
                        center = Offset(w - pad - h * 0.08f, joyY)
                    )
                }
                ScreenshotAlbum.BANKING -> {
                    drawRoundRect(
                        color = albumHue,
                        topLeft = Offset(pad, contentTop),
                        size = Size(contentW, h * 0.24f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    drawRoundRect(
                        color = cardFill,
                        topLeft = Offset(pad + pad, contentTop + h * 0.06f),
                        size = Size(contentW * 0.48f, h * 0.06f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    for (r in 0..2) {
                        val ry = contentTop + h * 0.29f + r * (h * 0.12f)
                        if (ry + h * 0.09f < h - pad) {
                            drawRoundRect(
                                color = cardFill,
                                topLeft = Offset(pad, ry),
                                size = Size(contentW, h * 0.095f),
                                cornerRadius = CornerRadius(corner, corner)
                            )
                        }
                    }
                }
                ScreenshotAlbum.OTHER -> {
                    val cardCount = if (item.isJunk) 2 else 3
                    for (r in 0 until cardCount) {
                        val ry = contentTop + r * (h * 0.18f)
                        drawRoundRect(
                            color = cardFill,
                            topLeft = Offset(pad, ry),
                            size = Size(contentW, h * 0.14f),
                            cornerRadius = CornerRadius(corner, corner)
                        )
                        drawRoundRect(
                            color = subtleBar,
                            topLeft = Offset(pad + pad, ry + h * 0.045f),
                            size = Size(contentW * 0.52f, h * 0.045f),
                            cornerRadius = CornerRadius(corner, corner)
                        )
                    }
                }
            }

            if (item.hasNotificationBanner) {
                drawRoundRect(
                    color = bannerColor,
                    topLeft = Offset(pad * 1.4f, pad * 0.9f),
                    size = Size(w - pad * 2.8f, h * 0.10f),
                    cornerRadius = CornerRadius(h * 0.05f, h * 0.05f)
                )
            }
        }
    }
}
