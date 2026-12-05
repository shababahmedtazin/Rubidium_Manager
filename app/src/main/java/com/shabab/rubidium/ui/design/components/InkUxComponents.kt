package com.shabab.rubidium.ui.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@Composable
fun RubidiumSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    inputTestTag: String,
    modifier: Modifier = Modifier,
    clearTestTag: String = "${inputTestTag}_clear",
    accentColor: Color = RubidiumTheme.colors.signal,
    containerColor: Color = RubidiumTheme.colors.well,
    recents: List<String> = emptyList(),
    suggestions: List<String> = emptyList(),
    onSubmitSearch: ((String) -> Unit)? = null
) {
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }

    val fieldShape = RoundedCornerShape(radii.inner)
    val mergedSuggestions = remember(recents, suggestions, query) {
        val recentSet = recents.map { it to true }
        val sugSet = suggestions.filter { s -> recents.none { it.equals(s, ignoreCase = true) } }
            .map { it to false }
        val all = recentSet + sugSet
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            all
        } else {
            all.filter { (label, _) ->
                label.contains(trimmed, ignoreCase = true) && !label.equals(trimmed, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.buttonHeight)
                .clip(fieldShape)
                .background(containerColor, fieldShape)
                .controlOutline(fieldShape)
                .padding(horizontal = spacing.gap, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = placeholder,
                tint = accentColor,
                modifier = Modifier.size(sizes.iconSm)
            )
            Spacer(Modifier.width(spacing.sm))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = typography.body,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = typography.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(accentColor),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            onSubmitSearch?.invoke(query)
                            focusManager.clearFocus()
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag(inputTestTag)
                )
            }
            if (query.isNotEmpty()) {
                InkButton(
                    text = "Clear search",
                    testTag = clearTestTag,
                    variant = InkButtonVariant.ICON,
                    icon = Icons.Rounded.Close,
                    hue = containerColor,
                    contentDescription = "Clear search",
                    onClick = { onQueryChange("") }
                )
            }
        }

        AnimatedVisibility(visible = isFocused && mergedSuggestions.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${inputTestTag}_suggestions"),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(
                    items = mergedSuggestions,
                    key = { (label, isRecent) -> "${isRecent}_$label" }
                ) { (label, isRecent) ->
                    Chip(
                        label = if (isRecent) "↻ $label" else label,
                        selected = false,
                        leadingDotColor = if (isRecent) accentColor else null,
                        testTag = "${inputTestTag}_chip_${label.lowercase().replace(" ", "_")}",
                        onClick = {
                            onQueryChange(label)
                            onSubmitSearch?.invoke(label)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun NeedsAccessRow(
    permissionTitle: String,
    reason: String,
    worksWithoutIt: String,
    onGrant: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.LockOpen,
    shape: RubidiumShape = RubidiumShape.COOKIE_9,
    accentColor: Color = RubidiumTheme.colors.signal,
    grantLabel: String = "Grant",
    testTag: String = "needs_access_row",
    grantTestTag: String = "needs_access_grant_btn"
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(
        hue = colors.surfaceTonal,
        modifier = modifier,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            ShapeTile(
                icon = icon,
                shape = shape,
                hue = accentColor,
                size = sizes.shapeTileSize,
                contentDescription = permissionTitle
            )
            Spacer(Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    SignalDot(color = colors.warn)
                    Text(
                        text = "Needs access · $permissionTitle",
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = reason,
                    style = typography.body,
                    color = colors.ink
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Without it: $worksWithoutIt",
                    style = typography.label,
                    color = colors.muted
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        InkButton(
            text = grantLabel,
            testTag = grantTestTag,
            variant = InkButtonVariant.INK,
            hue = accentColor,
            onClick = onGrant,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
