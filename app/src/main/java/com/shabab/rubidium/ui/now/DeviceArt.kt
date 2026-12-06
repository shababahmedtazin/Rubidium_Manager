package com.shabab.rubidium.ui.now

import android.content.Context
import android.hardware.camera2.CameraManager
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shabab.rubidium.data.real.deviceart.DeviceArtResolver
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DeviceArt(
    modelName: String,
    modifier: Modifier = Modifier,
    brandHint: String = "",
    marketingName: String = "",
    reloadKey: Int = 0,
    testTag: String = "device_art"
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // The panel is a fixed 220 dp tall; the width comes from the caller
    // (Home gives it 40% of the panel). Images are decoded at exactly
    // that size, off the main thread, via DeviceArtResolver — the old
    // code decoded the full-size asset with BitmapFactory inside
    // remember(), i.e. on the composition/main thread with no
    // downsampling. Until the load finishes (or when nothing is on
    // disk) the procedural art shows, so there is never a blank.
    BoxWithConstraints(
        modifier = modifier.height(220.dp),
        contentAlignment = Alignment.Center
    ) {
        val targetWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val targetHeightPx = with(density) { 220.dp.roundToPx() }.coerceAtLeast(1)
        val resolver = remember(context) { DeviceArtResolver(context.applicationContext) }
        val art by produceState<DeviceArtResolver.Result?>(
            initialValue = null,
            modelName, marketingName, targetWidthPx, targetHeightPx, reloadKey
        ) {
            value = resolver.load(
                displayModel = modelName,
                marketingName = marketingName,
                targetWidthPx = targetWidthPx,
                targetHeightPx = targetHeightPx
            )
        }
        var showBack by remember(modelName, reloadKey) { mutableStateOf(false) }
        val front = art?.front?.asImageBitmap()
        val back = art?.back?.asImageBitmap()
        val shown = if (showBack) back ?: front else front ?: back
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            if (shown != null) {
                Image(
                    bitmap = shown,
                    contentDescription = "$modelName illustration",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(testTag)
                )
            } else {
                ProceduralSplitPhoneArt(
                    modelName = modelName,
                    brandHint = brandHint,
                    testTag = testTag,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Front/Back toggle, only when both sides exist.
            if (front != null && back != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    InkButton(
                        text = "Front",
                        testTag = "${testTag}_front_btn",
                        onClick = { showBack = false },
                        variant = InkButtonVariant.TEXT,
                        compact = true
                    )
                    InkButton(
                        text = "Back",
                        testTag = "${testTag}_back_btn",
                        onClick = { showBack = true },
                        variant = InkButtonVariant.TEXT,
                        compact = true
                    )
                }
            }
        }
    }
}

@Composable
private fun ProceduralSplitPhoneArt(
    modelName: String,
    brandHint: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val typography = RubidiumTheme.typography

    val cameraCount = remember(context) { detectCameraCount(context) }
    val currentTimeText = remember {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }
    val monogram = remember(brandHint, modelName) {
        deriveBrandMonogram(brandHint.ifBlank { modelName })
    }

    val screenDark = colors.ink
    val onScreen = colors.onInk
    val backTint = lerp(colors.surface, colors.signal, 0.18f)
    val islandBg = colors.ink
    val wallpaperA = colors.signal
    val wallpaperB = colors.appsHue
    val wallpaperC = colors.cleanHue
    val frameStroke = colors.ink

    BoxWithConstraints(
        modifier = modifier
            .height(220.dp)
            .semantics { contentDescription = "$modelName front and back illustration" }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        val phoneWidth = minOf(maxWidth, 114.dp)
        val horizontalPad = ((maxWidth - phoneWidth) / 2f).coerceAtLeast(0.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .height(220.dp)
                    .fillMaxWidth()
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalPad)
                ) {
                    val w = size.width
                    val h = size.height
                    val corner = 20.dp.toPx()
                    val strokePx = 2.dp.toPx()

                    val phoneRect = RoundRect(
                        rect = Rect(strokePx / 2f, strokePx / 2f, w - strokePx / 2f, h - strokePx / 2f),
                        cornerRadius = CornerRadius(corner, corner)
                    )
                    val phonePath = Path().apply { addRoundRect(phoneRect) }

                    val topSplitX = w * 0.62f
                    val botSplitX = w * 0.36f

                    val frontClip = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(topSplitX, 0f)
                        lineTo(botSplitX, h)
                        lineTo(0f, h)
                        close()
                    }
                    val backClip = Path().apply {
                        moveTo(topSplitX, 0f)
                        lineTo(w, 0f)
                        lineTo(w, h)
                        lineTo(botSplitX, h)
                        close()
                    }

                    clipPath(phonePath) {
                        // Left half: FRONT (dark screen + simple flat wallpaper shapes + punch-hole)
                        clipPath(frontClip) {
                            drawRect(color = screenDark, size = size)
                            // Flat geometric wallpaper shapes
                            drawCircle(
                                color = wallpaperB.copy(alpha = 0.85f),
                                radius = w * 0.34f,
                                center = Offset(w * 0.24f, h * 0.44f)
                            )
                            drawRoundRect(
                                color = wallpaperA,
                                topLeft = Offset(w * 0.08f, h * 0.54f),
                                size = Size(w * 0.42f, h * 0.28f),
                                cornerRadius = CornerRadius(corner * 0.9f, corner * 0.9f)
                            )
                            drawCircle(
                                color = wallpaperC,
                                radius = w * 0.14f,
                                center = Offset(w * 0.30f, h * 0.78f)
                            )
                            // Top punch-hole camera
                            drawCircle(
                                color = onScreen.copy(alpha = 0.25f),
                                radius = 3.5.dp.toPx(),
                                center = Offset(w * 0.50f, 12.dp.toPx())
                            )
                        }

                        // Right half: BACK (theme-tinted body + camera island with real count)
                        clipPath(backClip) {
                            drawRect(color = backTint, size = size)

                            val islandW = (w * 0.34f).coerceAtLeast(24.dp.toPx())
                            val islandPad = 10.dp.toPx()
                            val lensSpacing = 12.dp.toPx()
                            val shownLenses = cameraCount.coerceIn(1, 5)
                            val cols = if (shownLenses >= 4) 2 else 1
                            val rows = (shownLenses + cols - 1) / cols
                            val islandH = (rows * lensSpacing + 14.dp.toPx()).coerceAtLeast(28.dp.toPx())
                            val islandLeft = w - islandW - islandPad
                            val islandTop = 14.dp.toPx()

                            drawRoundRect(
                                color = islandBg,
                                topLeft = Offset(islandLeft, islandTop),
                                size = Size(islandW, islandH),
                                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                            )

                            val lensR = 3.6.dp.toPx()
                            for (i in 0 until shownLenses) {
                                val rIdx = i / cols
                                val cIdx = i % cols
                                val cx = islandLeft + islandW * (if (cols == 1) 0.5f else (0.34f + cIdx * 0.32f))
                                val cy = islandTop + 10.dp.toPx() + rIdx * lensSpacing
                                drawCircle(
                                    color = colors.surface,
                                    radius = lensR,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.4.dp.toPx())
                                )
                                drawCircle(
                                    color = wallpaperB,
                                    radius = lensR * 0.45f,
                                    center = Offset(cx, cy)
                                )
                            }
                        }

                        // Diagonal divider seam
                        drawLine(
                            color = colors.surface,
                            start = Offset(topSplitX, 0f),
                            end = Offset(botSplitX, h),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round
                        )
                    }

                    // Outer phone chassis outline
                    drawPath(
                        path = phonePath,
                        color = frameStroke,
                        style = Stroke(width = strokePx)
                    )
                }

                // Front current time (left side)
                Text(
                    text = currentTimeText,
                    style = typography.panelTitle.copy(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold),
                    color = onScreen,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 18.dp, top = 26.dp)
                )

                // Back brand monogram (right side)
                Text(
                    text = monogram,
                    style = typography.label.copy(fontWeight = FontWeight.Bold),
                    color = colors.ink.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 18.dp, bottom = 36.dp)
                )
            }
        }
    }
}

private fun detectCameraCount(context: Context): Int =
    runCatching {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        manager?.cameraIdList?.size?.takeIf { it > 0 } ?: 3
    }.getOrDefault(3)

private fun deriveBrandMonogram(source: String): String {
    val clean = Build.BRAND.orEmpty().ifBlank { source }.trim()
    if (clean.isEmpty()) return "RB"
    val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
    return if (words.size >= 2) {
        "${words[0].first().uppercaseChar()}${words[1].first().uppercaseChar()}"
    } else {
        clean.take(2).uppercase(Locale.US)
    }
}
