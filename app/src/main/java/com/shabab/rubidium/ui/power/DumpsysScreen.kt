package com.shabab.rubidium.ui.power

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.power.DUMPSYS_EXPORT_WARNING
import com.shabab.rubidium.data.power.ShizukuDetector
import com.shabab.rubidium.data.power.ShizukuStatus
import com.shabab.rubidium.domain.Formatters
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.tokens.RubidiumColorTokens
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.now.PowerModeSheet
import com.shabab.rubidium.ui.now.probePowerEnvironment
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W11.4 UI slice — Dumpsys viewer screen.
 *
 * Service list from `dumpsys -l` (searchable); opening a service
 * runs `dumpsys <service> [args]` with the 5 MB truncation cap and
 * shows the dump in a virtualized list with in-output search
 * (match count + jump-to-next/previous). The 10 shortcuts are
 * offered only when their service is actually listed on this
 * device; package/meminfo shortcuts ask for an app first.
 *
 * The batterystats shortcut has NO summary extractor yet (the
 * format has no stable section delimiter), so it shows the raw
 * dump under the truncation cap and says so — see the note panel.
 *
 * Content renders only while Shizuku is Ready; if Shizuku dies
 * mid-screen the locked panel comes back. The dump is loaded on
 * IO and only the finished line list reaches state — no
 * whole-output String work happens on the main thread.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DumpsysScreen(
    viewModel: DumpsysViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (String, String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val accent = colors.filesHue

    val detector = remember(appContext) { ShizukuDetector.get(appContext) }
    val status by detector.status.collectAsStateWithLifecycle()
    val ready = status is ShizukuStatus.Ready
    DisposableEffect(detector) {
        detector.start()
        onDispose { detector.stop() }
    }

    // Load the service list + raise the first-use warning once the
    // screen is usable (Ready). Nothing executes while locked.
    DisposableEffect(ready) {
        if (ready) {
            viewModel.loadServicesIfNeeded()
            viewModel.maybeShowWarning()
        }
        onDispose { }
    }

    var showSetupSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        when {
            uiState.showAppPicker -> viewModel.dismissAppPicker()
            uiState.selectedService != null -> viewModel.closeService()
            else -> onBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DumpsysEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    // Export (CreateDocument, W9.6 Battery-log pattern): the text
    // is built synchronously in the click handler, so the launcher
    // fires from the tap — never from a coroutine.
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    val exportScope = rememberCoroutineScope()
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val pending = pendingExport ?: return@rememberLauncherForActivityResult
        pendingExport = null
        if (uri == null) return@rememberLauncherForActivityResult
        exportScope.launch(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(pending.second.toByteArray())
                } ?: throw IOException("Could not open the picked file")
                withContext(Dispatchers.Main) {
                    onShowSnackbar("Exported ${pending.first}")
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    onShowSnackbar("Could not save the export")
                }
            }
        }
    }

    fun exportCurrent() {
        exportScope.launch {
            val text = viewModel.exportText() ?: return@launch
            val fileName = viewModel.exportFileName() ?: return@launch
            pendingExport = fileName to text
            exporter.launch(fileName)
        }
    }

    fun copyCurrent() {
        exportScope.launch {
            val text = viewModel.copyText()
            if (text != null) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                    as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Dumpsys output", text))
                onShowSnackbar("Copied")
            } else if (uiState.outputLines.isEmpty()) {
                onShowSnackbar("Nothing to copy yet")
            }
            // Too-large case: the ViewModel already sent the reason
            // ("Output is too large to copy — export it instead").
        }
    }

    val serviceOpen = ready && uiState.selectedService != null

    if (serviceOpen) {
        DumpsysOutputView(
            uiState = uiState,
            viewModel = viewModel,
            onBackToList = viewModel::closeService,
            onCopy = ::copyCurrent,
            onExport = ::exportCurrent,
            modifier = modifier
        )
    } else {
        InkLazyScaffold(
            title = "Dumpsys",
            overline = "System service dumps",
            plateHue = accent,
            titleTestTag = "dumpsys_title",
            includeDockClearance = false,
            leadingAction = {
                ShapeTile(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    shape = RubidiumShape.PILL,
                    hue = colors.plate,
                    size = RubidiumTheme.sizes.shapeTileSmall,
                    contentDescription = "Back",
                    testTag = "dumpsys_back_btn",
                    onClick = onBack
                )
            },
            modifier = modifier
        ) {
            if (!ready) {
                item(key = "dumpsys_locked") {
                    DumpsysLockedPanel(
                        status = status,
                        onSetupClick = { showSetupSheet = true }
                    )
                }
            } else {
                item(key = "dumpsys_shortcuts") {
                    Panel(testTag = "dumpsys_shortcuts_panel") {
                        SectionHeader(title = "Shortcuts")
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Popular dumps — only services on this device are shown.",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.sm))
                        if (uiState.servicesLoading) {
                            Text(
                                text = "Loading services…",
                                style = typography.body,
                                color = colors.muted
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs)
                            ) {
                                uiState.availableShortcuts.forEach { shortcut ->
                                    Chip(
                                        label = shortcut.label,
                                        selected = false,
                                        onClick = { viewModel.openShortcut(shortcut) },
                                        testTag = "dumpsys_shortcut_${shortcut.service}"
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "dumpsys_search") {
                    RubidiumSearchBar(
                        query = uiState.serviceQuery,
                        onQueryChange = viewModel::setServiceQuery,
                        placeholder = "Search services",
                        inputTestTag = "dumpsys_service_search"
                    )
                }

                if (uiState.error != null) {
                    item(key = "dumpsys_error") {
                        Panel(testTag = "dumpsys_error_panel") {
                            Text(
                                text = uiState.error ?: "",
                                style = typography.body,
                                color = colors.danger
                            )
                            Spacer(Modifier.height(spacing.sm))
                            InkButton(
                                text = "Retry",
                                testTag = "dumpsys_retry_btn",
                                variant = InkButtonVariant.QUIET,
                                onClick = viewModel::loadServicesIfNeeded,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                if (!uiState.servicesLoading && uiState.visibleServices.isEmpty() &&
                    uiState.error == null
                ) {
                    item(key = "dumpsys_empty") {
                        EmptyState(
                            kind = EmptyStateKind.NO_RESULTS,
                            title = "No services",
                            guidance = "No service matches, or the list is empty. " +
                                "Try clearing the search.",
                            buttonLabel = "Reload",
                            onButtonClick = viewModel::loadServicesIfNeeded
                        )
                    }
                }

                items(
                    items = uiState.visibleServices,
                    key = { it }
                ) { service ->
                    ListRow(
                        title = service,
                        icon = Icons.Rounded.Description,
                        onClick = { viewModel.openService(service) },
                        testTag = "dumpsys_service_$service",
                        hue = accent
                    )
                }
            }
        }
    }

    if (showSetupSheet) {
        PowerModeSheet(
            status = probePowerEnvironment(appContext, status),
            detector = detector,
            onDismiss = { showSetupSheet = false },
            onFeedback = onShowSnackbar
        )
    }

    if (uiState.showWarning) {
        Dialog(
            title = "Sensitive output",
            onDismiss = viewModel::acknowledgeWarning,
            confirmButton = {
                InkButton(
                    text = "I understand",
                    testTag = "dumpsys_warning_ok_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    onClick = viewModel::acknowledgeWarning
                )
            }
        ) {
            Text(
                text = "$DUMPSYS_EXPORT_WARNING Nothing is uploaded — " +
                    "exports stay on this phone unless you share them.",
                style = typography.body,
                color = colors.muted
            )
        }
    }

    if (uiState.showAppPicker) {
        AppPickerDialog(
            title = "Choose an app",
            subtitle = "The dump runs for this app.",
            apps = uiState.pickerVisibleApps,
            query = uiState.pickerQuery,
            loading = uiState.pickerLoading,
            onQueryChange = viewModel::setPickerQuery,
            onPick = viewModel::selectPackageForShortcut,
            onDismiss = viewModel::dismissAppPicker
        )
    }
}

/** The locked state: Shizuku is not Ready, so nothing executes. */
@Composable
private fun DumpsysLockedPanel(
    status: ShizukuStatus,
    onSetupClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "dumpsys_locked_panel") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            ShapeTile(
                icon = Icons.Rounded.Lock,
                shape = RubidiumShape.PENTAGON,
                hue = colors.filesHue,
                contentDescription = "Locked",
                size = RubidiumTheme.sizes.shapeTileSmall
            )
            Text(
                text = "Needs Shizuku",
                style = typography.panelTitle,
                color = colors.ink,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = status.label,
                style = typography.label,
                color = colors.muted
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "Dumpsys needs Shizuku to read system services. " +
                "Set up power mode first — nothing runs until then.",
            style = typography.body,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.gap))
        InkButton(
            text = "Set up power mode",
            testTag = "dumpsys_setup_btn",
            variant = InkButtonVariant.INK,
            onClick = onSetupClick,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * The open-dump view: its own LazyColumn (with its own list state)
 * so jump-to-next/previous can scroll to an exact line index.
 * The dump text is rendered line by line — never one giant Text.
 */
@Composable
private fun DumpsysOutputView(
    uiState: DumpsysUiState,
    viewModel: DumpsysViewModel,
    onBackToList: () -> Unit,
    onCopy: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    val listState = rememberLazyListState()
    val currentMatchLine = uiState.currentMatchLine

    // Jump the list to the current match whenever it changes.
    LaunchedEffect(currentMatchLine) {
        val target = currentMatchLine ?: return@LaunchedEffect
        runCatching { listState.scrollToItem(target) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.screenBackdrop)
            .padding(horizontal = spacing.pagePadding)
    ) {
        Spacer(Modifier.height(spacing.gap))

        Panel(testTag = "dumpsys_output_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                ShapeTile(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    shape = RubidiumShape.PILL,
                    hue = colors.plate,
                    size = RubidiumTheme.sizes.shapeTileSmall,
                    contentDescription = "All services",
                    testTag = "dumpsys_output_back_btn",
                    onClick = onBackToList
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "dumpsys ${uiState.selectedService ?: ""}" +
                            if (uiState.selectedArgs.isEmpty()) "" else
                                " ${uiState.selectedArgs.joinToString(" ")}",
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (uiState.outputLoading) {
                            "Loading…"
                        } else {
                            "${uiState.outputLines.size} lines"
                        },
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }

            if (uiState.batterystatsNote) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Battery-stats summary isn't extracted yet — " +
                        "showing the full dump (truncated at 5 MB).",
                    style = typography.label,
                    color = colors.warn
                )
            }
            if (uiState.outputTruncated) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Output truncated — showing the first 5 MB of " +
                        Formatters.formatBytes(uiState.outputBytes.toLong()) + ".",
                    style = typography.label,
                    color = colors.warn
                )
            }
            if (uiState.error != null) {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = uiState.error ?: "",
                    style = typography.body,
                    color = colors.danger
                )
            }

            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Copy",
                    icon = Icons.Rounded.ContentCopy,
                    testTag = "dumpsys_copy_btn",
                    variant = InkButtonVariant.QUIET,
                    enabled = uiState.outputLines.isNotEmpty(),
                    onClick = onCopy,
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Export",
                    icon = Icons.Rounded.Download,
                    testTag = "dumpsys_export_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = colors.filesHue,
                    enabled = uiState.outputLines.isNotEmpty(),
                    onClick = onExport,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            RubidiumSearchBar(
                query = uiState.searchQuery,
                onQueryChange = viewModel::setSearchQuery,
                placeholder = "Search in output",
                inputTestTag = "dumpsys_output_search",
                modifier = Modifier.weight(1f)
            )
            Text(
                text = when {
                    uiState.searchQuery.isBlank() -> ""
                    uiState.matchIndices.isEmpty() -> "No matches"
                    else -> "${uiState.currentMatchPosition + 1} of ${uiState.matchIndices.size}"
                },
                style = typography.label,
                color = colors.muted
            )
            InkButton(
                text = "Previous",
                icon = Icons.Rounded.KeyboardArrowUp,
                testTag = "dumpsys_match_prev_btn",
                variant = InkButtonVariant.ICON,
                enabled = uiState.matchIndices.isNotEmpty(),
                onClick = viewModel::jumpToPreviousMatch
            )
            InkButton(
                text = "Next",
                icon = Icons.Rounded.KeyboardArrowDown,
                testTag = "dumpsys_match_next_btn",
                variant = InkButtonVariant.ICON,
                enabled = uiState.matchIndices.isNotEmpty(),
                onClick = viewModel::jumpToNextMatch
            )
        }

        Spacer(Modifier.height(spacing.sm))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("dumpsys_output_list")
        ) {
            itemsIndexed(
                items = uiState.outputLines,
                key = { index, _ -> index }
            ) { index, line ->
                val isCurrentMatch = index == currentMatchLine
                val isMatch = index in uiState.matchIndices
                Text(
                    text = annotatedMatchLine(
                        line = line,
                        query = uiState.searchQuery,
                        isCurrent = isCurrentMatch,
                        colors = colors
                    ),
                    style = typography.body.copy(fontFamily = FontFamily.Monospace),
                    color = colors.ink,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RubidiumTheme.radii.inner))
                        .background(
                            when {
                                isCurrentMatch -> colors.signal.copy(alpha = 0.18f)
                                isMatch -> colors.well
                                else -> Color.Transparent
                            },
                            RoundedCornerShape(RubidiumTheme.radii.inner)
                        )
                        .padding(
                            horizontal = spacing.sm,
                            vertical = spacing.xs
                        )
                )
            }
        }
    }
}

/**
 * Highlights every occurrence of [query] in the line (case-insensitive).
 * The current match gets the signal background; other matches get the
 * well background. A blank query returns the line unchanged.
 */
private fun annotatedMatchLine(
    line: String,
    query: String,
    isCurrent: Boolean,
    colors: RubidiumColorTokens
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(line)
    val builder = AnnotatedString.Builder(line)
    val matchBackground = if (isCurrent) colors.signal else colors.well
    val matchColor = if (isCurrent) colors.onSignal else colors.ink
    var start = 0
    while (start <= line.length - query.length) {
        val idx = line.indexOf(query, start, ignoreCase = true)
        if (idx < 0) break
        builder.addStyle(
            SpanStyle(background = matchBackground, color = matchColor),
            idx, idx + query.length
        )
        start = idx + query.length
    }
    return builder.toAnnotatedString()
}
