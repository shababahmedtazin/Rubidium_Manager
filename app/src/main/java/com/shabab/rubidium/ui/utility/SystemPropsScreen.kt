package com.shabab.rubidium.ui.utility

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.PropsSnapshotMeta
import com.shabab.rubidium.data.real.powertools.PowerToolsRepository
import com.shabab.rubidium.data.real.powertools.PropChangeKind
import com.shabab.rubidium.data.real.powertools.PropsDiff
import com.shabab.rubidium.data.real.powertools.SystemProps
import com.shabab.rubidium.data.real.powertools.diffProps
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W7.6 — System properties viewer.
 *
 * Reads the live `getprop` dump (fresh on every scan — never the
 * version-keyed cache, so a setting change shows up in Compare),
 * searches it, copies rows, and snapshots/diffs it. Sensitive values
 * (serial, IMEI, MAC, …) are hidden behind a switch that defaults
 * to off.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SystemPropsScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val repository = remember(appContext) { PowerToolsRepository(appContext) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var refreshTick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var props by remember { mutableStateOf<LinkedHashMap<String, String>>(linkedMapOf()) }
    var limited by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var showSensitive by remember { mutableStateOf(false) }
    var snapshots by remember { mutableStateOf<List<PropsSnapshotMeta>>(emptyList()) }
    var saveDialogOpen by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    var comparePickerOpen by remember { mutableStateOf(false) }
    var compareSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var diff by remember { mutableStateOf<PropsDiff?>(null) }
    var diffTitle by remember { mutableStateOf("") }

    // Search is debounced 200 ms so typing does not re-filter a
    // ~400-row list on every keystroke.
    LaunchedEffect(searchQuery) {
        delay(200)
        debouncedQuery = searchQuery
    }

    LaunchedEffect(refreshTick, appContext) {
        loading = true
        diff = null
        val result = withContext(Dispatchers.IO) {
            runCatching { repository.loadSystemProperties() }.getOrNull()
        }
        if (result != null) {
            props = result.props
            limited = result.limited
        } else {
            limited = true
        }
        snapshots = withContext(Dispatchers.IO) {
            runCatching { repository.listPropsSnapshots() }.getOrDefault(emptyList())
        }
        loading = false
    }

    val filtered = remember(props, debouncedQuery) {
        SystemProps.searchProps(props, debouncedQuery)
    }

    UtilityToolScaffold(
        title = "System properties",
        overline = "Live getprop dump — search, copy, snapshot & compare",
        plateHue = colors.hardwareHue,
        onBack = onBack,
        titleTestTag = "system_props_title",
        backTestTag = "system_props_back",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Rescan properties",
                testTag = "system_props_refresh_btn",
                onClick = { refreshTick++ }
            )
        },
        modifier = modifier
    ) {
        if (loading) {
            item(key = "props_loading") {
                UtilityLoadingPanel(
                    label = "Reading system properties…",
                    accentColor = colors.hardwareHue,
                    testTag = "system_props_loading"
                )
            }
            return@UtilityToolScaffold
        }

        if (limited) {
            item(key = "props_limited") {
                Panel(testTag = "system_props_limited") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        ShapeTile(
                            icon = Icons.Rounded.WarningAmber,
                            shape = RubidiumShape.BURST,
                            hue = colors.danger,
                            contentDescription = "Limited",
                            size = sizes.shapeTileSmall
                        )
                        Text(
                            text = "Limited — getprop returned nothing on this phone. " +
                                "The property list may be restricted here.",
                            style = typography.body,
                            color = colors.ink
                        )
                    }
                }
            }
        }

        item(key = "props_search") {
            RubidiumSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search key or value…",
                inputTestTag = "system_props_search"
            )
        }

        item(key = "props_controls") {
            Panel(testTag = "system_props_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${props.size} properties",
                            style = typography.label,
                            color = colors.muted
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = "Show sensitive",
                                style = typography.label,
                                color = colors.ink
                            )
                            InkSwitch(
                                checked = showSensitive,
                                onCheckedChange = { showSensitive = it },
                                testTag = "system_props_show_sensitive"
                            )
                        }
                    }
                    Text(
                        text = "Serial, IMEI, MAC and similar values are hidden " +
                            "until you switch this on.",
                        style = typography.caption,
                        color = colors.muted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        InkButton(
                            text = "Save snapshot",
                            testTag = "system_props_save_btn",
                            icon = Icons.Rounded.Save,
                            variant = InkButtonVariant.SIGNAL,
                            hue = colors.hardwareHue,
                            onClick = {
                                saveName = repository.defaultSnapshotName(System.currentTimeMillis())
                                saveDialogOpen = true
                            }
                        )
                        InkButton(
                            text = "Compare",
                            testTag = "system_props_compare_btn",
                            icon = Icons.Rounded.CompareArrows,
                            variant = InkButtonVariant.QUIET,
                            enabled = snapshots.isNotEmpty(),
                            onClick = {
                                compareSelection = emptySet()
                                comparePickerOpen = true
                            }
                        )
                    }
                    if (snapshots.isNotEmpty()) {
                        Text(
                            text = "${snapshots.size} saved snapshot(s) — " +
                                "pick one to compare against the live values, " +
                                "or two to compare them with each other.",
                            style = typography.caption,
                            color = colors.muted
                        )
                    }
                }
            }
        }

        diff?.let { currentDiff ->
            item(key = "props_diff") {
                Panel(testTag = "system_props_diff") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = diffTitle,
                                style = typography.title,
                                color = colors.ink
                            )
                            InkButton(
                                text = "Share",
                                testTag = "system_props_share_diff",
                                icon = Icons.Rounded.Share,
                                variant = InkButtonVariant.QUIET,
                                compact = true,
                                onClick = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, diffTitle)
                                        putExtra(Intent.EXTRA_TEXT, currentDiff.asText())
                                    }
                                    context.startActivity(
                                        Intent.createChooser(send, "Share property diff")
                                    )
                                }
                            )
                        }
                        if (currentDiff.isEmpty) {
                            Text(
                                text = "No differences.",
                                style = typography.body,
                                color = colors.muted
                            )
                        } else {
                            Text(
                                text = "${currentDiff.added.size} added · " +
                                    "${currentDiff.removed.size} removed · " +
                                    "${currentDiff.changed.size} changed",
                                style = typography.label,
                                color = colors.muted
                            )
                            DiffSection(
                                label = "Changed",
                                changes = currentDiff.changed,
                                showSensitive = showSensitive
                            )
                            DiffSection(
                                label = "Added",
                                changes = currentDiff.added,
                                showSensitive = showSensitive
                            )
                            DiffSection(
                                label = "Removed",
                                changes = currentDiff.removed,
                                showSensitive = showSensitive
                            )
                        }
                    }
                }
            }
        }

        items(
            items = filtered,
            key = { (key, _) -> key }
        ) { (key, value) ->
            val displayValue = SystemProps.displayValue(key, value, showSensitive)
            Panel(testTag = "system_prop_$key") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                copyLabTextToClipboard(context, "$key=$value")
                                onShowSnackbar("Copied $key")
                            },
                            onLongClick = {
                                copyLabTextToClipboard(context, value)
                                onShowSnackbar("Copied value")
                            }
                        )
                        .padding(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xxs)
                ) {
                    Text(
                        text = key,
                        style = typography.label,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = displayValue,
                        style = typography.body,
                        color = colors.muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (filtered.isEmpty() && debouncedQuery.isNotBlank()) {
            item(key = "props_no_match") {
                EmptyState(
                    title = "No properties match \"$debouncedQuery\"",
                    subtitle = "Try a shorter key fragment, e.g. ro.product or usb.",
                    accentColor = colors.cleanHue,
                    modifier = Modifier.testTag("system_props_no_match")
                )
            }
        }
    }

    if (saveDialogOpen) {
        Dialog(
            title = "Save snapshot",
            onDismiss = { saveDialogOpen = false },
            confirmButton = {
                InkButton(
                    text = "Save",
                    testTag = "system_props_save_confirm",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    onClick = {
                        val name = saveName
                        saveDialogOpen = false
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) {
                                runCatching { repository.savePropsSnapshot(name, props) }.getOrNull()
                            }
                            if (saved != null) {
                                snapshots = withContext(Dispatchers.IO) {
                                    runCatching { repository.listPropsSnapshots() }.getOrDefault(emptyList())
                                }
                                onShowSnackbar("Snapshot saved: ${saved.name}")
                            } else {
                                onShowSnackbar("Could not save the snapshot")
                            }
                        }
                    }
                )
            },
            dismissButton = {
                InkButton(
                    text = "Cancel",
                    testTag = "system_props_save_cancel",
                    variant = InkButtonVariant.QUIET,
                    onClick = { saveDialogOpen = false }
                )
            }
        ) {
            OutlinedTextField(
                value = saveName,
                onValueChange = { saveName = it },
                label = { Text("Snapshot name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "Saves all ${props.size} properties to this phone. " +
                    "You can rename it later from the snapshot list.",
                style = typography.caption,
                color = colors.muted
            )
        }
    }

    if (comparePickerOpen) {
        Dialog(
            title = "Compare snapshots",
            subtitle = "Pick one (against live values) or two (against each other)",
            onDismiss = { comparePickerOpen = false },
            confirmButton = {
                InkButton(
                    text = "Compare",
                    testTag = "system_props_compare_confirm",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.hardwareHue,
                    enabled = compareSelection.isNotEmpty(),
                    onClick = {
                        comparePickerOpen = false
                        val selection = compareSelection.toList()
                        scope.launch {
                            val loaded = withContext(Dispatchers.IO) {
                                selection.map { id ->
                                    id to runCatching { repository.loadPropsSnapshot(id) }.getOrNull()
                                }
                            }
                            val metas = withContext(Dispatchers.IO) {
                                runCatching { repository.listPropsSnapshots() }.getOrDefault(emptyList())
                            }
                            when {
                                selection.size == 1 -> {
                                    val (id, snapshot) = loaded.first()
                                    val name = metas.firstOrNull { it.id == id }?.name ?: "Snapshot"
                                    if (snapshot != null) {
                                        diffTitle = "Live vs $name"
                                        diff = diffProps(snapshot, props)
                                    } else {
                                        onShowSnackbar("That snapshot could not be read")
                                    }
                                }
                                selection.size == 2 -> {
                                    val (firstId, first) = loaded[0]
                                    val (secondId, second) = loaded[1]
                                    val firstName = metas.firstOrNull { it.id == firstId }?.name ?: "Snapshot 1"
                                    val secondName = metas.firstOrNull { it.id == secondId }?.name ?: "Snapshot 2"
                                    if (first != null && second != null) {
                                        diffTitle = "$firstName → $secondName"
                                        diff = diffProps(first, second)
                                    } else {
                                        onShowSnackbar("One of those snapshots could not be read")
                                    }
                                }
                            }
                        }
                    }
                )
            },
            dismissButton = {
                InkButton(
                    text = "Cancel",
                    testTag = "system_props_compare_cancel",
                    variant = InkButtonVariant.QUIET,
                    onClick = { comparePickerOpen = false }
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                snapshots.forEach { snap ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    compareSelection = if (snap.id in compareSelection) {
                                        compareSelection - snap.id
                                    } else if (compareSelection.size < 2) {
                                        compareSelection + snap.id
                                    } else {
                                        compareSelection
                                    }
                                }
                            )
                            .padding(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Text(
                            text = if (snap.id in compareSelection) "✓" else "○",
                            style = typography.title,
                            color = if (snap.id in compareSelection) colors.signal else colors.muted
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = snap.name,
                                style = typography.label,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${snap.propCount} properties",
                                style = typography.caption,
                                color = colors.muted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffSection(
    label: String,
    changes: List<com.shabab.rubidium.data.real.powertools.PropChange>,
    showSensitive: Boolean
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    if (changes.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Text(
            text = "$label (${changes.size})",
            style = typography.label,
            color = colors.ink
        )
        changes.take(50).forEach { change ->
            Column {
                Text(
                    text = change.key,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val detail = when (change.kind) {
                    PropChangeKind.ADDED -> "= ${SystemProps.displayValue(change.key, change.newValue.orEmpty(), showSensitive)}"
                    PropChangeKind.REMOVED -> "was ${SystemProps.displayValue(change.key, change.oldValue.orEmpty(), showSensitive)}"
                    PropChangeKind.CHANGED -> "${SystemProps.displayValue(change.key, change.oldValue.orEmpty(), showSensitive)} → ${SystemProps.displayValue(change.key, change.newValue.orEmpty(), showSensitive)}"
                }
                Text(
                    text = detail,
                    style = typography.body,
                    color = colors.muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (changes.size > 50) {
            Text(
                text = "…and ${changes.size - 50} more (share the diff for the full list)",
                style = typography.caption,
                color = colors.muted
            )
        }
    }
}
