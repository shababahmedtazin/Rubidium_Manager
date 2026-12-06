package com.shabab.rubidium.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.R
import com.shabab.rubidium.data.model.BrowserSortField
import com.shabab.rubidium.data.model.SortDirection
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.ActionCapsule
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.SignalDot
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserSelectionActionCapsule(
    selectedCount: Int,
    selectedSizeBytes: Long,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue

    ActionCapsule(
        modifier = modifier,
        radius = radii.panel,
        containerColor = colors.dock,
        contentPadding = spacing.gap
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    SignalDot(color = accent)
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "$selectedCount selected · ${Formatters.formatBytes(selectedSizeBytes)}",
                        style = typography.label,
                        color = colors.onDock,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Chip(
                        label = if (allSelected) "None" else "All",
                        selected = allSelected,
                        testTag = "browser_select_all_chip",
                        leadingDotColor = accent,
                        onClick = onSelectAll
                    )
                    InkButton(
                        text = "Clear",
                        testTag = "browser_clear_selection_btn",
                        variant = InkButtonVariant.ICON,
                        icon = Icons.Rounded.Close,
                        hue = colors.surface,
                        contentDescription = "Clear selection",
                        onClick = onClear
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                val btnMod = Modifier.widthIn(min = 54.dp)
                CapsuleActionButton(
                    label = stringResource(R.string.browser_cut),
                    icon = Icons.Rounded.ContentCut,
                    accent = accent,
                    testTag = "browser_action_cut",
                    onClick = onCut,
                    modifier = btnMod
                )
                CapsuleActionButton(
                    label = stringResource(R.string.browser_copy),
                    icon = Icons.Rounded.ContentCopy,
                    accent = accent,
                    testTag = "browser_action_copy",
                    onClick = onCopy,
                    modifier = btnMod
                )
                CapsuleActionButton(
                    label = stringResource(R.string.browser_delete),
                    icon = Icons.Rounded.DeleteOutline,
                    accent = colors.danger,
                    testTag = "browser_action_delete",
                    onClick = onDelete,
                    modifier = btnMod
                )
                CapsuleActionButton(
                    label = stringResource(R.string.browser_share),
                    icon = Icons.Rounded.Share,
                    accent = colors.appsHue,
                    testTag = "browser_action_share",
                    onClick = onShare,
                    modifier = btnMod
                )
                CapsuleActionButton(
                    label = stringResource(R.string.browser_more),
                    icon = Icons.Rounded.MoreHoriz,
                    accent = colors.ink,
                    testTag = "browser_action_more",
                    onClick = onMore,
                    modifier = btnMod
                )
            }
        }
    }
}

@Composable
private fun CapsuleActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val shape = RoundedCornerShape(radii.chip)

    Column(
        modifier = modifier
            .heightIn(min = sizes.minTouchTarget)
            .clip(shape)
            .background(colors.surface, shape)
            .inkPressable(testTag = testTag, role = Role.Button, onClick = onClick)
            .padding(vertical = spacing.sm, horizontal = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(sizes.iconSm)
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = label,
            style = typography.label,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BrowserSortSheet(
    currentField: BrowserSortField,
    currentDirection: SortDirection,
    onSelectSort: (BrowserSortField, SortDirection) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue

    Sheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.browser_sort_title),
        subtitle = "Order & direction",
        accentColor = accent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
            Text(
                text = "Sort field",
                style = typography.label,
                color = colors.muted
            )
            Segmented(
                options = BrowserSortField.entries.map { it to it.label },
                selected = currentField,
                testTagPrefix = "sort_field",
                onSelect = { onSelectSort(it, currentDirection) }
            )
            Text(
                text = "Direction",
                style = typography.label,
                color = colors.muted
            )
            Segmented(
                options = SortDirection.entries.map { it to it.label },
                selected = currentDirection,
                testTagPrefix = "sort_dir",
                onSelect = { onSelectSort(currentField, it) }
            )
            InkButton(
                text = stringResource(R.string.action_close),
                testTag = "sort_sheet_close",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun BrowserMoreActionsSheet(
    selectedCount: Int,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onCompress: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue
    val singleSelected = selectedCount == 1

    Sheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.browser_more_title),
        subtitle = "Batch operations",
        accentColor = accent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            if (singleSelected) {
                ListRow(
                    title = stringResource(R.string.browser_rename),
                    subtitle = "Change filename or folder name",
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    shape = RubidiumShape.GEM,
                    testTag = "more_rename_row",
                    hue = accent,
                    onClick = onRename
                )
                ListRow(
                    title = stringResource(R.string.browser_details),
                    subtitle = "Inspect path, size, MIME, and permissions",
                    icon = Icons.Rounded.Info,
                    shape = RubidiumShape.PENTAGON,
                    testTag = "more_details_row",
                    hue = colors.appsHue,
                    onClick = onDetails
                )
            } else {
                Text(
                    text = "Select a single item to Rename or view Details.",
                    style = typography.body,
                    color = colors.muted
                )
            }
            ListRow(
                title = stringResource(R.string.browser_compress),
                subtitle = "Create .zip archive from $selectedCount item(s)",
                icon = Icons.Rounded.Archive,
                shape = RubidiumShape.COOKIE_9,
                testTag = "more_compress_row",
                hue = colors.cleanHue,
                onClick = onCompress
            )
        }
    }
}
