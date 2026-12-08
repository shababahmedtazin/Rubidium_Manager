package com.shabab.rubidium.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Plate
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class TextViewerScale(val label: String) {
    COMPACT("12 sp"),
    STANDARD("16 sp"),
    LARGE("32 sp")
}

@Composable
fun TextFileViewerOverlay(
    node: FileNode,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue

    var textScale by remember { mutableStateOf(TextViewerScale.STANDARD) }
    var wrapLines by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("text_viewer_overlay")
    ) {
        Plate(
            title = node.name,
            overline = "${node.mimeType} · ${Formatters.formatBytes(node.sizeBytes)}",
            hue = accent,
            leading = {
                ShapeTile(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    shape = RubidiumShape.PILL,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Close text viewer",
                    testTag = "text_viewer_back",
                    onClick = onClose
                )
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = spacing.pagePadding, vertical = spacing.gap),
            verticalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            Panel {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    Text(
                        text = "Text Size · ${textScale.label}",
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Text(
                            text = "Wrap lines",
                            style = typography.label,
                            color = if (wrapLines) colors.signalText else colors.muted,
                            maxLines = 1
                        )
                        Spacer(Modifier.width(spacing.sm))
                        InkSwitch(
                            checked = wrapLines,
                            testTag = "text_viewer_wrap_toggle",
                            onColor = colors.signal,
                            contentDescription = "Toggle line wrap",
                            onCheckedChange = { wrapLines = it }
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
                Segmented(
                    options = TextViewerScale.entries.map { it to it.label },
                    selected = textScale,
                    onSelect = { textScale = it },
                    testTagPrefix = "text_viewer_size"
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.panel))
                    .background(colors.surface, RoundedCornerShape(radii.panel))
                    .padding(spacing.gap)
            ) {
                val hScroll = rememberScrollState()
                val lines = remember(node.textContent) {
                    (node.textContent ?: "").lines()
                }
                val lineNumStyle = when (textScale) {
                    TextViewerScale.COMPACT -> typography.label
                    TextViewerScale.STANDARD -> typography.panelTitle
                    TextViewerScale.LARGE -> typography.title
                }
                val lineTextStyle = when (textScale) {
                    TextViewerScale.COMPACT -> typography.label
                    TextViewerScale.STANDARD -> typography.body
                    TextViewerScale.LARGE -> typography.title
                }
                val listMod = if (wrapLines) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxHeight()
                        .horizontalScroll(hScroll)
                        .widthIn(min = maxWidth)
                }
                LazyColumn(
                    modifier = listMod,
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    itemsIndexed(
                        items = lines,
                        key = { idx, _ -> idx }
                    ) { idx, line ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = String.format(java.util.Locale.US, "%02d ", idx + 1),
                                style = lineNumStyle,
                                color = colors.muted
                            )
                            Text(
                                text = line.ifEmpty { " " },
                                style = lineTextStyle,
                                color = colors.ink,
                                softWrap = wrapLines
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageFileViewerOverlay(
    images: List<FileNode>,
    initialIndex: Int,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val radii = RubidiumTheme.radii
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val accent = colors.appsHue

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { images.size.coerceAtLeast(1) }
    )
    val currentImage = images.getOrNull(pagerState.currentPage) ?: images.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("image_viewer_overlay"),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Plate(
            title = currentImage?.name ?: "",
            overline = "${pagerState.currentPage + 1} / ${images.size} · Pinch to zoom",
            hue = accent,
            leading = {
                ShapeTile(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    shape = RubidiumShape.PILL,
                    hue = colors.plate,
                    size = sizes.shapeTileSmall,
                    contentDescription = "Close image viewer",
                    testTag = "image_viewer_back",
                    onClick = onClose
                )
            }
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = spacing.pagePadding, vertical = spacing.gap)
        ) { page ->
            val img = images[page]
            var scale by remember(img.id) { mutableFloatStateOf(1f) }
            var pan by remember(img.id) { mutableStateOf(Offset.Zero) }
            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                scale = newScale
                pan = if (newScale > 1.02f) pan + panChange else Offset.Zero
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(img.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    pan = Offset.Zero
                                } else {
                                    scale = 2.4f
                                }
                            }
                        )
                    }
                    .transformable(state = transformState, canPan = { scale > 1.02f }),
                contentAlignment = Alignment.Center
            ) {
                val density = LocalDensity.current
                val targetHeight = minOf(sizes.viewerImageHeight, maxHeight)
                val targetWidthPx = with(density) { maxWidth.roundToPx() }
                val targetHeightPx = with(density) { targetHeight.roundToPx() }
                DecodedImage(
                    node = img,
                    maxWidthPx = targetWidthPx,
                    maxHeightPx = targetHeightPx,
                    cornerRadius = radii.panel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(targetHeight)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = pan.x
                            translationY = pan.y
                        }
                )
            }
        }

        if (currentImage != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = spacing.pagePadding, vertical = spacing.gap)
                    .clip(RoundedCornerShape(radii.panel))
                    .background(colors.surface, RoundedCornerShape(radii.panel))
                    .padding(spacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = currentImage.path,
                    style = typography.label,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = Formatters.formatBytes(currentImage.sizeBytes),
                    style = typography.panelTitle,
                    color = colors.ink
                )
            }
        }
    }
}

/**
 * W8.2 — decodes the real image from disk with ImageDecoder,
 * downsampled to the displayed size (never larger than the screen, so
 * a 100 MP photo does not blow the memory budget). EXIF orientation is
 * applied by the decoder. A file that cannot be decoded (corrupt or
 * an unsupported format) falls back to the procedural seed art so the
 * page never goes blank; the footer still shows its path and size.
 */
@Composable
private fun DecodedImage(
    node: FileNode,
    maxWidthPx: Int,
    maxHeightPx: Int,
    cornerRadius: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(node.path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(node.path, maxWidthPx, maxHeightPx) {
        bitmap = withContext(Dispatchers.IO) {
            decodeImageDownsampled(node.path, maxWidthPx, maxHeightPx)
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        androidx.compose.foundation.Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = node.name,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = modifier.clip(RoundedCornerShape(cornerRadius))
        )
    } else {
        ProceduralMediaThumb(
            seed = node.thumbnailSeed,
            type = node.type,
            cornerRadius = cornerRadius,
            modifier = modifier
        )
    }
}

private fun decodeImageDownsampled(path: String, maxWidthPx: Int, maxHeightPx: Int): android.graphics.Bitmap? =
    runCatching {
        val source = android.graphics.ImageDecoder.createSource(java.io.File(path))
        android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // Fit inside the displayed box, never upscale past the source.
            val targetWidth = minOf(info.size.width, maxWidthPx.coerceAtLeast(1))
            val targetHeight = minOf(info.size.height, maxHeightPx.coerceAtLeast(1))
            decoder.setTargetSize(targetWidth, targetHeight)
        }
    }.getOrNull()
