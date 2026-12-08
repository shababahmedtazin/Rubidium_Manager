package com.shabab.rubidium.ui.power

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.power.LOGCAT_EXPORT_WARNING
import com.shabab.rubidium.data.power.LogBuffer
import com.shabab.rubidium.data.power.LogLevel
import com.shabab.rubidium.data.power.LogLine
import com.shabab.rubidium.data.power.LogcatRepository
import com.shabab.rubidium.data.power.ShizukuDetector
import com.shabab.rubidium.data.power.ShizukuStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.Dialog
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.EmptyStateKind
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.RubidiumSearchBar
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import com.shabab.rubidium.ui.design.tokens.RubidiumColorTokens
import com.shabab.rubidium.ui.now.PowerModeSheet
import com.shabab.rubidium.ui.now.probePowerEnvironment
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W11.4 UI slice — Logcat viewer screen (static capture + refresh).
 *
 * NO live streaming: the AIDL stream method was not built in W11.4,
 * so this screen snapshots (`logcat -d`) on entry, on Refresh, and
 * every 3 s while auto-refresh is on. Content renders only while
 * Shizuku is Ready; if Shizuku dies mid-screen the locked panel
 * comes back and the auto-refresh loop stops (the screen tells the
 * ViewModel it is no longer visible on dispose).
 *
 * The first-use sensitive-output warning is a dialog shown once
 * per screen session (acknowledgement lives in the ViewModel's
 * memory only — no DataStore was invented for it).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogcatScreen(
    viewModel: LogcatViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onShowUndoSnackbar: (String, String, () -> Unit) -> Unit,
    onOpenDumpsys: () -> Unit = {},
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

    // Visibility drives the auto-refresh loop: entering Ready (or
    // the screen) starts it, leaving Ready (or the screen) stops it.
    DisposableEffect(ready) {
        if (ready) {
            viewModel.setScreenVisible(true)
            viewModel.refreshIfEmpty()
        }
        onDispose {
            if (ready) viewModel.setScreenVisible(false)
        }
    }

    var showSetupSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        when {
            uiState.showAppPicker -> viewModel.dismissAppPicker()
            uiState.showClearConfirm -> viewModel.dismissClearConfirm()
            uiState.selectedIndices.isNotEmpty() -> viewModel.clearSelection()
            else -> onBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LogcatEvent.ShowMessage -> onShowSnackbar(event.message)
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

    fun copySelected() {
        exportScope.launch {
            val text = viewModel.selectedText()
            if (text == null) {
                onShowSnackbar("Tap a line to select it first")
                return@launch
            }
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Logcat lines", text))
            onShowSnackbar("Copied ${uiState.selectedIndices.size} line(s)")
        }
    }

    fun launchExport() {
        if (!ready) return
        exportScope.launch {
            val text = viewModel.exportText()
            val fileName = viewModel.exportFileName()
            pendingExport = fileName to text
            exporter.launch(fileName)
        }
    }

    InkLazyScaffold(
        title = "Logcat",
        overline = "Static capture · snapshot + refresh",
        plateHue = accent,
        titleTestTag = "logcat_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = RubidiumTheme.sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "logcat_back_btn",
                onClick = onBack
            )
        },
        headerAction = {
            // Dumpsys has no Home/Tools tile of its own (the frontend
            // had only the 4 Power tiles); it is reached from here.
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                ShapeTile(
                    icon = Icons.Rounded.Description,
                    shape = RubidiumShape.SUNNY,
                    hue = colors.plate,
                    size = RubidiumTheme.sizes.shapeTileSmall,
                    contentDescription = "Open Dumpsys",
                    testTag = "logcat_dumpsys_btn",
                    onClick = onOpenDumpsys
                )
                ShapeTile(
                    icon = Icons.Rounded.Download,
                    shape = RubidiumShape.SUNNY,
                    hue = colors.plate,
                    size = RubidiumTheme.sizes.shapeTileSmall,
                    contentDescription = "Export logs",
                    testTag = "logcat_export_btn",
                    onClick = ::launchExport
                )
            }
        },
        modifier = modifier
    ) {
        if (!ready) {
            item(key = "logcat_locked") {
                LockedPowerPanel(
                    status = status,
                    onSetupClick = { showSetupSheet = true }
                )
            }
        } else {
            item(key = "logcat_controls") {
                LogcatControlsPanel(
                    uiState = uiState,
                    viewModel = viewModel,
                    onCopySelected = ::copySelected,
                    onExport = ::launchExport
                )
            }

            item(key = "logcat_status") {
                Text(
                    text = if (uiState.isLoading && uiState.lines.isEmpty()) {
                        "Reading logs…"
                    } else {
                        "Showing ${uiState.lines.size} of ${uiState.totalLines} lines" +
                            " · buffer ${uiState.buffer.label.lowercase()}"
                    },
                    style = typography.label,
                    color = colors.muted,
                    modifier = Modifier.testTag("logcat_status_text")
                )
            }

            if (uiState.error != null) {
                item(key = "logcat_error") {
                    Panel(testTag = "logcat_error_panel") {
                        Text(
                            text = uiState.error ?: "",
                            style = typography.body,
                            color = colors.danger
                        )
                        Spacer(Modifier.height(spacing.sm))
                        InkButton(
                            text = "Retry",
                            testTag = "logcat_retry_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = viewModel::refresh,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (!uiState.isLoading && uiState.lines.isEmpty() && uiState.error == null) {
                item(key = "logcat_empty") {
                    EmptyState(
                        kind = EmptyStateKind.NO_RESULTS,
                        title = "No log lines",
                        guidance = "The buffer is empty or every line is filtered out. " +
                            "Try Refresh, or clear a filter.",
                        buttonLabel = "Refresh",
                        onButtonClick = viewModel::refresh
                    )
                }
            }

            itemsIndexed(
                items = uiState.lines,
                key = { index, _ -> index }
            ) { index, line ->
                LogcatLineRow(
                    line = line,
                    selected = index in uiState.selectedIndices,
                    onClick = { viewModel.toggleSelected(index) }
                )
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
            title = "Logs may contain personal data",
            onDismiss = viewModel::acknowledgeWarning,
            confirmButton = {
                InkButton(
                    text = "I understand",
                    testTag = "logcat_warning_ok_btn",
                    variant = InkButtonVariant.SIGNAL,
                    hue = accent,
                    onClick = viewModel::acknowledgeWarning
                )
            }
        ) {
            Text(
                text = "$LOGCAT_EXPORT_WARNING Logcat output can include " +
                    "account names, locations and message contents. Nothing " +
                    "is uploaded — exports stay on this phone unless you share them.",
                style = typography.body,
                color = colors.muted
            )
        }
    }

    if (uiState.showClearConfirm) {
        Dialog(
            title = "Clear the log buffer?",
            message = "This empties the device log buffer (logcat -c). " +
                "Logs already captured here are cleared too, and the " +
                "cleared lines cannot be recovered.",
            confirmLabel = "Clear logs",
            accentColor = colors.danger,
            onConfirm = viewModel::confirmClear,
            onDismiss = viewModel::dismissClearConfirm
        )
    }

    if (uiState.showAppPicker) {
        AppPickerDialog(
            title = "Choose an app",
            subtitle = "Only this app's lines will be shown.",
            apps = uiState.pickerVisibleApps,
            query = uiState.pickerQuery,
            loading = uiState.pickerLoading,
            onQueryChange = viewModel::setPickerQuery,
            onPick = viewModel::selectPackage,
            onDismiss = viewModel::dismissAppPicker
        )
    }
}

/** The locked state: Shizuku is not Ready, so nothing executes. */
@Composable
private fun LockedPowerPanel(
    status: ShizukuStatus,
    onSetupClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "logcat_locked_panel") {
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
            text = "Logcat needs Shizuku to read the system log. " +
                "Set up power mode first — nothing runs until then.",
            style = typography.body,
            color = colors.muted
        )
        Spacer(Modifier.height(spacing.gap))
        InkButton(
            text = "Set up power mode",
            testTag = "logcat_setup_btn",
            variant = InkButtonVariant.INK,
            onClick = onSetupClick,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogcatControlsPanel(
    uiState: LogcatUiState,
    viewModel: LogcatViewModel,
    onCopySelected: () -> Unit,
    onExport: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Panel(testTag = "logcat_controls_panel") {
        SectionHeader(title = "Buffer")
        Spacer(Modifier.height(spacing.xs))
        Segmented(
            options = LogBuffer.entries.map { it to it.label },
            selected = uiState.buffer,
            onSelect = viewModel::setBuffer,
            testTagPrefix = "logcat_buffer"
        )

        Spacer(Modifier.height(spacing.gap))
        SectionHeader(title = "Minimum level")
        Spacer(Modifier.height(spacing.xs))
        Segmented(
            options = LogLevel.entries.map { it to it.letter.toString() },
            selected = uiState.minLevel,
            onSelect = viewModel::setMinLevel,
            testTagPrefix = "logcat_level"
        )

        Spacer(Modifier.height(spacing.gap))
        SectionHeader(title = "Quick filters")
        Spacer(Modifier.height(spacing.xs))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            LogcatPreset.entries.forEach { preset ->
                Chip(
                    label = preset.label,
                    selected = uiState.preset == preset,
                    onClick = { viewModel.applyPreset(preset) },
                    testTag = "logcat_preset_${preset.name.lowercase()}"
                )
            }
        }
        if (uiState.packageResolving) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Finding the app's process…",
                style = typography.label,
                color = colors.muted
            )
        }
        uiState.packageFilter?.let { app ->
            Spacer(Modifier.height(spacing.xs))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Text(
                    text = "${app.name} (${app.packageName})" +
                        if (uiState.packagePids.isEmpty()) " — not running" else "",
                    style = typography.label,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                InkButton(
                    text = "Clear",
                    testTag = "logcat_package_clear_btn",
                    variant = InkButtonVariant.TEXT,
                    compact = true,
                    onClick = viewModel::clearPreset
                )
            }
        }

        Spacer(Modifier.height(spacing.gap))
        RubidiumSearchBar(
            query = uiState.tagQuery,
            onQueryChange = viewModel::setTagQuery,
            placeholder = "Filter by tag",
            inputTestTag = "logcat_tag_search"
        )
        Spacer(Modifier.height(spacing.sm))
        RubidiumSearchBar(
            query = uiState.messageQuery,
            onQueryChange = viewModel::setMessageQuery,
            placeholder = "Filter by message",
            inputTestTag = "logcat_message_search"
        )
        Spacer(Modifier.height(spacing.sm))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(RubidiumTheme.radii.inner))
                .background(colors.well, RoundedCornerShape(RubidiumTheme.radii.inner))
                .padding(spacing.gap)
        ) {
            BasicTextField(
                value = uiState.regexQuery,
                onValueChange = viewModel::setRegexQuery,
                singleLine = true,
                textStyle = typography.body.copy(
                    color = colors.ink,
                    fontFamily = FontFamily.Monospace
                ),
                cursorBrush = SolidColor(colors.filesHue),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("logcat_regex_input"),
                decorationBox = { innerTextField ->
                    if (uiState.regexQuery.isEmpty()) {
                        Text(
                            text = "Message regex (optional)",
                            style = typography.body,
                            color = colors.muted
                        )
                    }
                    innerTextField()
                }
            )
        }
        uiState.regexError?.let { error ->
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = error,
                style = typography.label,
                color = colors.danger
            )
        }

        Spacer(Modifier.height(spacing.gap))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Auto-refresh (3 s)",
                style = typography.body,
                color = colors.ink
            )
            InkSwitch(
                checked = uiState.autoRefresh,
                onCheckedChange = viewModel::setAutoRefresh,
                testTag = "logcat_autorefresh_switch"
            )
        }
        if (uiState.autoRefresh) {
            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = if (uiState.paused) "Resume" else "Pause",
                testTag = "logcat_pause_btn",
                variant = InkButtonVariant.QUIET,
                onClick = { viewModel.setPaused(!uiState.paused) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(spacing.gap))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Refresh",
                icon = Icons.Rounded.Refresh,
                testTag = "logcat_refresh_btn",
                variant = InkButtonVariant.SIGNAL,
                hue = colors.filesHue,
                enabled = !uiState.isLoading,
                onClick = viewModel::refresh,
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Clear",
                icon = Icons.Rounded.DeleteSweep,
                testTag = "logcat_clear_btn",
                variant = InkButtonVariant.QUIET,
                hue = colors.danger,
                onClick = viewModel::requestClear,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            InkButton(
                text = "Copy selected",
                icon = Icons.Rounded.ContentCopy,
                testTag = "logcat_copy_btn",
                variant = InkButtonVariant.QUIET,
                enabled = uiState.selectedIndices.isNotEmpty(),
                onClick = onCopySelected,
                modifier = Modifier.weight(1f)
            )
            InkButton(
                text = "Export",
                icon = Icons.Rounded.Download,
                testTag = "logcat_export_btn2",
                variant = InkButtonVariant.QUIET,
                onClick = onExport,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun LogcatLineRow(
    line: LogLine,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RubidiumTheme.radii.inner))
            .background(
                if (selected) colors.well else Color.Transparent,
                RoundedCornerShape(RubidiumTheme.radii.inner)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        SignalDot(
            color = levelColor(line.level, colors),
            modifier = Modifier.padding(top = spacing.xs)
        )
        Text(
            text = LogcatRepository.formatLogLine(line),
            style = typography.body.copy(fontFamily = FontFamily.Monospace),
            color = colors.ink,
            modifier = Modifier
                .weight(1f)
                .testTag("logcat_line")
        )
    }
}

private fun levelColor(level: LogLevel, colors: RubidiumColorTokens): Color =
    when (level) {
        LogLevel.VERBOSE -> colors.muted
        LogLevel.DEBUG -> colors.signal
        LogLevel.INFO -> colors.cleanHue
        LogLevel.WARN -> colors.warn
        LogLevel.ERROR, LogLevel.FATAL -> colors.danger
    }

/**
 * Shared app picker (Logcat package filter; Dumpsys package/meminfo
 * shortcuts): a dialog with a search field and a virtualized list.
 * The caller owns loading ([loading]) and selection ([onPick]).
 */
@Composable
internal fun AppPickerDialog(
    title: String,
    subtitle: String,
    apps: List<com.shabab.rubidium.data.model.AppRecord>,
    query: String,
    loading: Boolean,
    onQueryChange: (String) -> Unit,
    onPick: (com.shabab.rubidium.data.model.AppRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Dialog(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        confirmButton = {
            InkButton(
                text = "Cancel",
                testTag = "app_picker_cancel_btn",
                variant = InkButtonVariant.QUIET,
                onClick = onDismiss
            )
        }
    ) {
        RubidiumSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = "Search apps",
            inputTestTag = "app_picker_search"
        )
        Spacer(Modifier.height(spacing.sm))
        if (loading) {
            Text(
                text = "Loading apps…",
                style = typography.body,
                color = colors.muted
            )
        } else if (apps.isEmpty()) {
            Text(
                text = "No apps match.",
                style = typography.body,
                color = colors.muted
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                items(apps, key = { it.packageName }) { app ->
                    ListRow(
                        title = app.name,
                        subtitle = app.packageName,
                        onClick = { onPick(app) },
                        testTag = "app_picker_row_${app.packageName}",
                        hue = colors.filesHue
                    )
                }
            }
        }
    }
}
