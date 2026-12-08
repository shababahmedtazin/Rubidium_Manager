package com.shabab.rubidium.ui.files

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.ConflictResolution
import com.shabab.rubidium.data.model.FileClipboard
import com.shabab.rubidium.data.model.FileNode
import com.shabab.rubidium.data.model.FileType
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.SegBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.modifiers.dockShadow
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlin.math.abs

@Composable
fun fileTypeAccent(type: FileType): Color {
    val colors = RubidiumTheme.colors
    return when (type) {
        FileType.FOLDER -> colors.filesHue
        FileType.IMAGE -> colors.appsHue
        FileType.VIDEO -> colors.hardwareHue
        FileType.AUDIO -> colors.cleanHue
        FileType.DOCUMENT -> colors.signal
        FileType.ARCHIVE -> colors.filesHue
        FileType.APK -> colors.appsHue
        FileType.OTHER -> colors.muted
    }
}

fun fileTypeShape(type: FileType): RubidiumShape = when (type) {
    FileType.FOLDER -> RubidiumShape.PENTAGON
    FileType.IMAGE -> RubidiumShape.SUNNY
    FileType.VIDEO -> RubidiumShape.BURST
    FileType.AUDIO -> RubidiumShape.FLOWER
    FileType.DOCUMENT -> RubidiumShape.GEM
    FileType.ARCHIVE -> RubidiumShape.COOKIE_9
    FileType.APK -> RubidiumShape.CLOVER_4
    FileType.OTHER -> RubidiumShape.PILL
}

fun fileTypeIcon(type: FileType): ImageVector = when (type) {
    FileType.FOLDER -> Icons.Rounded.Folder
    FileType.IMAGE -> Icons.Rounded.Image
    FileType.VIDEO -> Icons.Rounded.VideoFile
    FileType.AUDIO -> Icons.Rounded.AudioFile
    FileType.DOCUMENT -> Icons.Rounded.Description
    FileType.ARCHIVE -> Icons.Rounded.Archive
    FileType.APK -> Icons.Rounded.Android
    FileType.OTHER -> Icons.Rounded.InsertDriveFile
}

@Composable
fun ProceduralMediaThumb(
    seed: Int,
    type: FileType,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = RubidiumTheme.radii.inner
) {
    val colors = RubidiumTheme.colors
    val sizes = RubidiumTheme.sizes
    val paletteStops = remember(seed, colors) {
        val candidates = listOf(
            colors.filesHue,
            colors.appsHue,
            colors.cleanHue,
            colors.hardwareHue,
            colors.signal,
            colors.ink
        )
        val a = candidates[abs(seed) % candidates.size]
        val b = candidates[abs(seed / 7 + 2) % candidates.size].let {
            if (it == a) colors.surface else it
        }
        val c = candidates[abs(seed / 13 + 4) % candidates.size].let {
            if (it == a || it == b) colors.ink else it
        }
        Triple(a, b, c)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(paletteStops.first),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                color = paletteStops.second,
                topLeft = Offset(0f, size.height * 0.56f),
                size = Size(size.width, size.height * 0.44f)
            )
            drawCircle(
                color = paletteStops.third,
                radius = size.minDimension * 0.22f,
                center = Offset(size.width * 0.72f, size.height * 0.30f)
            )
            drawCircle(
                color = paletteStops.first,
                radius = size.minDimension * 0.10f,
                center = Offset(size.width * 0.28f, size.height * 0.34f)
            )
        }
        if (type == FileType.VIDEO) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = colors.onHue(paletteStops.first),
                modifier = Modifier.size(sizes.iconSm)
            )
        }
    }
}

@Composable
fun FileInsetIconOrThumb(
    node: FileNode,
    modifier: Modifier = Modifier,
    thumbSize: Dp = RubidiumTheme.sizes.fileThumbnailSize,
    cornerRadius: Dp = RubidiumTheme.radii.inner
) {
    val accent = fileTypeAccent(node.type)

    if (node.type == FileType.IMAGE || node.type == FileType.VIDEO) {
        ProceduralMediaThumb(
            seed = node.thumbnailSeed,
            type = node.type,
            cornerRadius = cornerRadius,
            modifier = modifier.size(thumbSize)
        )
    } else {
        ShapeTile(
            icon = fileTypeIcon(node.type),
            shape = fileTypeShape(node.type),
            hue = accent,
            size = thumbSize,
            contentDescription = node.type.label,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipboardTrayPill(
    clipboard: FileClipboard,
    onPasteHere: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue
    val trayShape = RoundedCornerShape(radii.panel)

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .dockShadow(radius = radii.panel, fill = colors.dock)
            .clip(trayShape)
            .background(colors.dock, trayShape)
            .padding(horizontal = spacing.gap, vertical = spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(vertical = spacing.xs)
        ) {
            SignalDot(color = accent)
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = "${clipboard.items.size} · ${clipboard.operation.label}",
                style = typography.body,
                color = colors.onDock,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.CenterVertically)
        ) {
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = "clipboard_cancel_btn",
                variant = InkButtonVariant.TEXT,
                hue = colors.onDock,
                compact = true,
                onClick = onCancel
            )
            InkButton(
                text = stringResource(R.string.browser_paste_here),
                testTag = "clipboard_paste_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = accent,
                compact = true,
                onClick = onPasteHere
            )
        }
    }
}

@Composable
fun FileDetailsSheet(
    node: FileNode,
    onDismiss: () -> Unit,
    /** W8.2 — recursive folder stats from the index (count + total size). */
    folderStats: Pair<Int, Long>? = null
) {
    val spacing = RubidiumTheme.spacing
    val accent = fileTypeAccent(node.type)

    Sheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.browser_details_title),
        subtitle = node.name,
        accentColor = accent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            DetailMetaRow(label = "Name", value = node.name)
            DetailMetaRow(label = "Path", value = node.path)
            DetailMetaRow(
                label = "Size",
                value = if (node.type == FileType.FOLDER) {
                    // W8.2 — recursive size from the index (the walk
                    // already counted every file below this folder).
                    val (count, bytes) = folderStats ?: (0 to 0L)
                    "$count items · ${Formatters.formatBytes(bytes)} (${bytes} B)"
                } else {
                    "${Formatters.formatBytes(node.sizeBytes)} (${node.sizeBytes} B)"
                }
            )
            DetailMetaRow(label = "Modified", value = Formatters.formatDateTime(node.modifiedMillis))
            DetailMetaRow(label = "Type", value = "${node.type.label} · ${node.mimeType}")
            DetailMetaRow(label = "Permissions", value = node.permissions, accentValue = accent)
            // W8.2 — owner uid from Os.stat st_uid; "—" when the stat
            // failed (limited-mode nodes) or the uid is unknown.
            DetailMetaRow(
                label = "Owner",
                value = node.ownerUid?.let { "uid $it" } ?: "—"
            )
            Spacer(Modifier.height(spacing.xs))
            InkButton(
                text = stringResource(R.string.action_close),
                testTag = "details_close_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DetailMetaRow(
    label: String,
    value: String,
    accentValue: Color? = null
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs)
    ) {
        Text(
            text = label,
            style = typography.label,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = value,
            style = typography.panelTitle,
            color = accentValue ?: colors.ink
        )
    }
}

@Composable
fun FileNamePromptDialog(
    title: String,
    subtitle: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    var text by remember(initialValue) { mutableStateOf(initialValue) }

    Dialog(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = confirmLabel,
                testTag = "prompt_confirm_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = colors.filesHue,
                enabled = text.isNotBlank(),
                onClick = { onConfirm(text) }
            )
        },
        dismissButton = {
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = "prompt_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(radii.inner))
                .background(colors.well, RoundedCornerShape(radii.inner))
                .padding(spacing.gap)
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.filesHue),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun PasteProgressSheet(
    progress: PasteProgressState,
    onCancel: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue
    val frac = if (progress.totalFiles > 0) {
        progress.completedFiles.toFloat() / progress.totalFiles.toFloat()
    } else 0f

    Sheet(
        onDismiss = onCancel,
        title = "${progress.operation.label} Files",
        subtitle = "${progress.completedFiles} of ${progress.totalFiles} completed",
        accentColor = accent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = null,
                    tint = accent
                )
                Spacer(Modifier.width(spacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = progress.currentFileName,
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (progress.phaseLabel.isNotBlank()) {
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = progress.phaseLabel,
                            style = typography.label,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            SegBar(progress = frac, hue = accent)
            // W8.2 — byte progress of the file currently copying.
            if (progress.byteTotal > 0L) {
                val byteFrac = (progress.byteDone.toFloat() / progress.byteTotal.toFloat())
                    .coerceIn(0f, 1f)
                SegBar(progress = byteFrac, hue = accent)
                Text(
                    text = "${Formatters.formatBytes(progress.byteDone)} of " +
                        "${Formatters.formatBytes(progress.byteTotal)}",
                    style = typography.label,
                    color = colors.muted
                )
            }
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = "paste_progress_cancel_btn",
                variant = InkButtonVariant.QUIET,
                hue = colors.danger,
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun PasteConflictDialog(
    item: FileNode,
    onResolve: (ConflictResolution, Boolean) -> Unit,
    onCancelPaste: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    var applyToAll by remember { mutableStateOf(false) }

    Dialog(
        title = "Item already exists",
        onDismiss = onCancelPaste,
        confirmButton = {},
        dismissButton = {
            InkButton(
                text = stringResource(R.string.action_cancel),
                testTag = "conflict_cancel_paste_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onCancelPaste
            )
        }
    ) {
        Text(
            text = "\"${item.name}\" already exists in this folder. Choose how to proceed:",
            style = typography.body,
            color = colors.muted
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Apply to all conflicts",
                style = typography.label,
                color = colors.ink
            )
            InkSwitch(
                checked = applyToAll,
                testTag = "conflict_apply_all_toggle",
                onColor = colors.filesHue,
                onCheckedChange = { applyToAll = it }
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            InkButton(
                text = ConflictResolution.REPLACE.label,
                testTag = "conflict_replace_btn",
                variant = InkButtonVariant.QUIET,
                hue = colors.danger,
                onClick = { onResolve(ConflictResolution.REPLACE, applyToAll) },
                modifier = Modifier.fillMaxWidth()
            )
            InkButton(
                text = ConflictResolution.KEEP_BOTH.label,
                testTag = "conflict_keep_both_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = colors.filesHue,
                onClick = { onResolve(ConflictResolution.KEEP_BOTH, applyToAll) },
                modifier = Modifier.fillMaxWidth()
            )
            InkButton(
                text = ConflictResolution.SKIP.label,
                testTag = "conflict_skip_btn",
                variant = InkButtonVariant.QUIET,
                onClick = { onResolve(ConflictResolution.SKIP, applyToAll) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
