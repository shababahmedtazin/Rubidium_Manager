package com.shabab.rubidium.ui.lab

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.domain.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkLazyScaffold
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.Segmented
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.Sheet
import com.shabab.rubidium.ui.design.components.StateContainer
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.lab.labModuleVector
import com.shabab.rubidium.ui.design.modifiers.controlOutline
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import com.shabab.rubidium.ui.design.shapes.RubidiumShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportBuilderScreen(
    viewModel: ReportBuilderViewModel,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onOpenConditionReport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = RubidiumTheme.colors
    val radii = RubidiumTheme.radii
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    val loadedModules = (uiState.modulesState as? ResourceState.Success)?.data.orEmpty()
    val allSelected = loadedModules.isNotEmpty() && loadedModules.all { it.id in uiState.selectedIds }
    val hasSelection = uiState.selectedIds.isNotEmpty()

    BackHandler(enabled = uiState.showPreviewSheet) {
        viewModel.setShowPreview(false)
    }

    // W10.1 — the CreateDocument contract carries the selected
    // format's MIME type, so the launcher is re-created when the
    // format changes.
    val saveLauncherHolder = remember {
        mutableStateOf<androidx.activity.result.ActivityResultLauncher<String>?>(null)
    }
    key(uiState.format) {
        val launcher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(uiState.format.mimeType)
        ) { uri ->
            if (uri != null) viewModel.completeSave(uri, onShowSnackbar)
        }
        androidx.compose.runtime.SideEffect { saveLauncherHolder.value = launcher }
    }

    // A failed generation surfaces once, as a snackbar.
    val generationFailure = (uiState.generation as? ReportGeneration.Failed)?.message
    LaunchedEffect(generationFailure) {
        if (generationFailure != null) onShowSnackbar("Report failed: $generationFailure")
    }

    val copyReportAction: () -> Unit = {
        if (!hasSelection) {
            onShowSnackbar("Select at least one module first")
        } else {
            triggerHaptic(false)
            viewModel.copyReport { text, isSensitive ->
                copyLabTextToClipboard(
                    context = context,
                    label = "Rubidium ${uiState.format.label} Report",
                    value = text,
                    isSensitive = isSensitive
                )
                onShowSnackbar("${uiState.format.label} report copied (${uiState.selectedIds.size} modules)")
            }
        }
    }

    val shareReportAction: () -> Unit = {
        if (!hasSelection) {
            onShowSnackbar("Select at least one module first")
        } else {
            triggerHaptic(false)
            viewModel.shareReport { uri, mime ->
                val launched = runCatching {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_SUBJECT, "Rubidium Hardware Report (${uiState.format.label})")
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share hardware report"))
                    true
                }.getOrDefault(false)
                onShowSnackbar(
                    if (launched) "Sharing ${uiState.format.label} report"
                    else "Could not open the share sheet"
                )
            }
        }
    }

    val saveReportAction: () -> Unit = {
        if (!hasSelection) {
            onShowSnackbar("Select at least one module first")
        } else {
            triggerHaptic(false)
            viewModel.requestSave {
                saveLauncherHolder.value?.launch("rubidium-report.${uiState.format.extension}")
                    ?: onShowSnackbar("Save is not ready yet — try again")
            }
        }
    }

    InkLazyScaffold(
        title = "Report Builder",
        overline = if (loadedModules.isEmpty()) {
            "Custom export"
        } else {
            "${uiState.selectedIds.size} of ${loadedModules.size} modules selected"
        },
        plateHue = colors.hardwareHue,
        collapseOnScroll = false,
        titleTestTag = "report_builder_title",
        includeDockClearance = false,
        leadingAction = {
            ShapeTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Back",
                testTag = "report_builder_back_btn",
                onClick = onBack
            )
        },
        modifier = modifier
    ) {
        when (val state = uiState.modulesState) {
            is ResourceState.Loading, is ResourceState.Error -> {
                item(key = "report_state") {
                    StateContainer(
                        state = state,
                        onRetry = viewModel::retry,
                        accentColor = colors.hardwareHue
                    ) {}
                }
            }
            is ResourceState.Success -> {
                val modules = state.data
                if (modules.isEmpty()) {
                    item(key = "report_empty") {
                        EmptyState(
                            title = "No modules available",
                            subtitle = "Retry loading Hardware Lab telemetry before building a report.",
                            accentColor = colors.hardwareHue,
                            actionLabel = "Retry",
                            onAction = viewModel::retry
                        )
                    }
                } else {
                    item(key = "report_options_panel") {
                        Panel(testTag = "report_options_panel") {
                            Text(
                                text = "Format",
                                style = typography.label,
                                color = colors.muted
                            )
                            Spacer(Modifier.height(spacing.sm))
                            Segmented(
                                options = LabReportFormat.entries.map { it to it.label },
                                selected = uiState.format,
                                onSelect = viewModel::setFormat,
                                testTagPrefix = "report_format"
                            )

                            Spacer(Modifier.height(spacing.gap))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                                ) {
                                    Text(
                                        text = "Include sensitive data (IMEI, serial, MAC, SSID)",
                                        style = typography.panelTitle,
                                        color = colors.ink
                                    )
                                    Text(
                                        text = if (uiState.includeSensitive) {
                                            "Warning: report will contain unmasked identifiers."
                                        } else {
                                            "Default off — identifiers are excluded from the report."
                                        },
                                        style = typography.label,
                                        color = if (uiState.includeSensitive) colors.warn else colors.muted
                                    )
                                }
                                Spacer(Modifier.width(spacing.sm))
                                InkSwitch(
                                    checked = uiState.includeSensitive,
                                    onCheckedChange = viewModel::setIncludeSensitive,
                                    testTag = "report_sensitive_switch",
                                    onColor = colors.warn,
                                    contentDescription = "Include sensitive data"
                                )
                            }
                        }
                    }

                    item(key = "report_actions_panel") {
                        Panel(testTag = "report_actions_panel") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                InkButton(
                                    text = "Preview",
                                    testTag = "report_preview_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.Preview,
                                    enabled = hasSelection,
                                    onClick = { viewModel.generatePreview() }
                                )
                                InkButton(
                                    text = "Copy",
                                    testTag = "report_copy_btn",
                                    variant = InkButtonVariant.INK,
                                    icon = Icons.Rounded.ContentCopy,
                                    enabled = hasSelection,
                                    onClick = copyReportAction
                                )
                                InkButton(
                                    text = "Save",
                                    testTag = "report_save_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.BookmarkAdded,
                                    enabled = hasSelection,
                                    onClick = saveReportAction
                                )
                                InkButton(
                                    text = "Share",
                                    testTag = "report_share_btn",
                                    variant = InkButtonVariant.SIGNAL,
                                    hue = colors.hardwareHue,
                                    icon = Icons.Rounded.Share,
                                    enabled = hasSelection,
                                    onClick = shareReportAction
                                )
                                InkButton(
                                    text = "Condition report",
                                    testTag = "report_condition_report_btn",
                                    variant = InkButtonVariant.QUIET,
                                    icon = Icons.Rounded.FactCheck,
                                    onClick = {
                                        triggerHaptic(false)
                                        onOpenConditionReport()
                                    }
                                )
                            }
                        }
                    }

                    item(key = "report_modules_header") {
                        SectionHeader(
                            title = "Modules",
                            actionLabel = if (allSelected) "Clear all" else "Select all",
                            onActionClick = { viewModel.toggleSelectAll(modules.map { it.id }) },
                            actionColor = colors.hardwareHue
                        )
                    }

                    // W10.1 — generation progress for large reports, with Cancel.
                    if (uiState.generation is ReportGeneration.Working) {
                        item(key = "report_generating") {
                            Panel(testTag = "report_generating_panel") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Generating… " +
                                            "${((uiState.generation as ReportGeneration.Working).progress * 100).toInt()}%",
                                        style = typography.panelTitle,
                                        color = colors.ink
                                    )
                                    InkButton(
                                        text = "Cancel",
                                        testTag = "report_cancel_btn",
                                        variant = InkButtonVariant.QUIET,
                                        onClick = { viewModel.cancelGeneration() }
                                    )
                                }
                            }
                        }
                    }

                    items(
                        items = modules,
                        key = { mod -> "report_mod_${mod.id}" }
                    ) { mod ->
                        val checked = mod.id in uiState.selectedIds
                        ListRow(
                            title = mod.name,
                            subtitle = if (mod.containsSensitiveRows) {
                                "${mod.group.title} · Contains sensitive IDs"
                            } else {
                                mod.group.title
                            },
                            selected = checked,
                            testTag = "report_module_check_${mod.id}",
                            onClick = { viewModel.toggleModule(mod.id) },
                            leadingContent = {
                                ShapeTile(
                                    icon = labModuleVector(mod.icon),
                                    shape = mod.shape,
                                    hue = if (checked) colors.hardwareHue else colors.well,
                                    size = sizes.shapeTileSize,
                                    contentDescription = mod.name
                                )
                            },
                            trailingContent = {
                                val boxShape = RoundedCornerShape(radii.badge)
                                Box(
                                    modifier = Modifier
                                        .size(sizes.appCheckboxSize)
                                        .clip(boxShape)
                                        .background(
                                            if (checked) colors.hardwareHue else colors.well,
                                            boxShape
                                        )
                                        .controlOutline(boxShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (checked) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = colors.onHue(colors.hardwareHue),
                                            modifier = Modifier.size(sizes.iconSm)
                                        )
                                    }
                                }
                            }
                        )
                    }

                    // W10.1 — report history (Room report_history). Delete
                    // removes the row and its cached file.
                    if (uiState.history.isNotEmpty()) {
                        item(key = "report_history_header") {
                            SectionHeader(title = "History")
                        }
                        items(
                            items = uiState.history,
                            key = { entry -> "report_hist_${entry.id}" }
                        ) { entry ->
                            val dateLabel = remember(entry.ts) {
                                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                                    .format(Date(entry.ts))
                            }
                            ListRow(
                                title = "${entry.format.label} · ${entry.moduleIds.size} modules",
                                subtitle = "$dateLabel · ${Formatters.formatBytes(entry.sizeBytes)}" +
                                    if (entry.includedSensitive) " · Sensitive included" else "",
                                selected = false,
                                testTag = "report_history_${entry.id}",
                                onClick = {},
                                trailingContent = {
                                    InkButton(
                                        text = "Delete",
                                        testTag = "report_history_delete_${entry.id}",
                                        variant = InkButtonVariant.QUIET,
                                        onClick = { viewModel.deleteHistory(entry) }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.showPreviewSheet) {
        val preview = uiState.preview
        Sheet(
            onDismiss = { viewModel.setShowPreview(false) },
            title = "${uiState.format.label} Preview",
            subtitle = "${uiState.selectedIds.size} modules · ${
                if (uiState.includeSensitive) "Sensitive IDs included" else "Sensitive IDs excluded"
            }",
            accentColor = colors.hardwareHue
        ) {
            when (preview) {
                is ReportPreview.Text -> {
                    val previewLines = preview.content.lines()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(radii.inner))
                            .background(colors.well)
                            .padding(spacing.gap)
                            .testTag("report_preview_list"),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        items(
                            count = previewLines.size,
                            key = { idx -> "prev_line_$idx" }
                        ) { idx ->
                            Text(
                                text = previewLines[idx],
                                style = typography.label,
                                color = colors.ink,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
                is ReportPreview.Html -> {
                    HtmlPreview(
                        html = preview.content,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(radii.inner))
                            .background(colors.well)
                            .testTag("report_preview_webview")
                    )
                }
                is ReportPreview.Pdf -> {
                    PdfFirstPagePreview(
                        file = preview.file,
                        pageCount = preview.pageCount,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(radii.inner))
                            .background(colors.well)
                            .testTag("report_preview_pdf")
                    )
                }
                null -> {
                    Text(
                        text = "Generating preview…",
                        style = typography.label,
                        color = colors.muted
                    )
                }
            }
            Spacer(Modifier.height(spacing.gap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = "Copy",
                    testTag = "report_preview_copy_btn",
                    variant = InkButtonVariant.INK,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = {
                        viewModel.setShowPreview(false)
                        copyReportAction()
                    },
                    modifier = Modifier.weight(1f)
                )
                InkButton(
                    text = "Close",
                    testTag = "report_preview_close_btn",
                    variant = InkButtonVariant.QUIET,
                    onClick = { viewModel.setShowPreview(false) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * W10.1 — HTML preview: a WebView with JavaScript disabled, showing
 * the self-contained report file. No external requests can load
 * (the HTML has no external references by construction).
 */
@Composable
private fun HtmlPreview(html: String, modifier: Modifier = Modifier) {
    key(html) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = false
                    loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() },
            modifier = modifier
        )
    }
}

/**
 * W10.1 — PDF preview: the first page rendered as a bitmap
 * (PdfRenderer, 2× scale). The bitmap is recycled when replaced or
 * when the sheet leaves composition.
 */
@Composable
private fun PdfFirstPagePreview(file: java.io.File, pageCount: Int, modifier: Modifier = Modifier) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file) {
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount == 0) return@use null
                        renderer.openPage(0).use { page ->
                            val bmp = Bitmap.createBitmap(
                                page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888
                            )
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }.getOrNull()
        }
        val old = bitmap
        bitmap = rendered
        old?.recycle()
    }
    DisposableEffect(Unit) {
        onDispose { bitmap?.recycle() }
    }
    Column(modifier = modifier) {
        val shown = bitmap
        if (shown != null) {
            Image(
                bitmap = shown.asImageBitmap(),
                contentDescription = "First page of the PDF report ($pageCount pages)",
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                text = "Rendering first page… ($pageCount pages)",
                style = RubidiumTheme.typography.label,
                color = RubidiumTheme.colors.muted,
                modifier = Modifier.padding(RubidiumTheme.spacing.gap)
            )
        }
    }
}
