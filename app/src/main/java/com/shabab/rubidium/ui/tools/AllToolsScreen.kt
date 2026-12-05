package com.shabab.rubidium.ui.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shabab.rubidium.domain.tools.ToolGroup
import com.shabab.rubidium.domain.tools.ToolRegistry
import com.shabab.rubidium.domain.tools.ToolRegistryStatusContext
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale

@Composable
fun AllToolsScreen(
    statusContext: ToolRegistryStatusContext,
    onBack: () -> Unit,
    onSelectTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var query by rememberSaveable { mutableStateOf("") }
    var selectedGroupId by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedGroup = remember(selectedGroupId) {
        ToolGroup.entries.firstOrNull { it.id == selectedGroupId }
    }

    val filteredTools = remember(query, selectedGroup) {
        ToolRegistry.search(query)
            .let { list ->
                if (selectedGroup != null) list.filter { it.group == selectedGroup } else list
            }
            .sortedBy { it.name.lowercase(Locale.US) }
    }

    InkLazyScaffold(
        title = "All tools",
        overline = "${filteredTools.size} of ${ToolRegistry.entries.size} A–Z",
        plateHue = colors.ink,
        collapseOnScroll = true,
        titleTestTag = "all_tools_plate_title",
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.surface,
                size = sizes.shapeTileSmall,
                contentDescription = "Back to Tools",
                testTag = "all_tools_back_btn",
                onClick = onBack
            )
        },
        plateContent = {
            val fieldShape = RoundedCornerShape(radii.pill)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(fieldShape)
                    .background(colors.surface, fieldShape)
                    .controlOutline(fieldShape)
                    .padding(horizontal = spacing.gap, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search all tools",
                    tint = colors.signal,
                    modifier = Modifier.size(sizes.iconSm)
                )
                Spacer(Modifier.width(spacing.sm))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search all tools A to Z",
                            style = typography.body,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = typography.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.signal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("all_tools_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    Spacer(Modifier.width(spacing.xs))
                    InkButton(
                        text = "Clear",
                        testTag = "all_tools_clear_btn",
                        variant = InkButtonVariant.ICON,
                        icon = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        hue = colors.well,
                        onClick = { query = "" },
                        modifier = Modifier.size(sizes.shapeTileSmall)
                    )
                }
            }
        },
        stickySubHeader = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Chip(
                    label = "All",
                    selected = selectedGroup == null,
                    selectedColor = colors.ink,
                    testTag = "all_tools_chip_all",
                    onClick = { selectedGroupId = null }
                )
                ToolGroup.entries.forEach { group ->
                    Chip(
                        label = group.label,
                        selected = selectedGroup == group,
                        selectedColor = colors.ink,
                        testTag = "all_tools_chip_${group.id}",
                        onClick = {
                            selectedGroupId = if (selectedGroup == group) null else group.id
                        }
                    )
                }
            }
        },
        verticalSpacing = spacing.sm,
        modifier = modifier
    ) {
        if (filteredTools.isEmpty()) {
            item(key = "all_tools_empty") {
                Panel(testTag = "all_tools_empty_state") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Text(
                            text = "No matching tools",
                            style = typography.panelTitle,
                            color = colors.ink
                        )
                        Text(
                            text = "Clear your search or switch group filters to see all ${ToolRegistry.entries.size} tools.",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.xs))
                        InkButton(
                            text = "Reset filters",
                            testTag = "all_tools_reset_btn",
                            variant = InkButtonVariant.INK,
                            onClick = {
                                query = ""
                                selectedGroupId = null
                            }
                        )
                    }
                }
            }
        } else {
            items(
                items = filteredTools,
                key = { it.id }
            ) { entry ->
                val statusLabel = ToolRegistry.statusFor(entry, statusContext)
                ListRow(
                    title = entry.name,
                    subtitle = "$statusLabel · ${entry.description}",
                    icon = entry.icon,
                    shape = entry.shape,
                    hue = entry.hue.resolveColor(),
                    testTag = "all_tools_row_${entry.id}",
                    onClick = { onSelectTool(entry.route) },
                    trailingContent = {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.well, CircleShape)
                                .padding(horizontal = spacing.sm, vertical = spacing.xs)
                        ) {
                            Text(
                                text = if (entry.isComingSoon) "Soon" else entry.group.label,
                                style = typography.label,
                                color = colors.muted,
                                maxLines = 1
                            )
                        }
                    }
                )
            }
        }
    }
}
