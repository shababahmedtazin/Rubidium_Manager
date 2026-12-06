package com.shabab.rubidium.ui.utility

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Refresh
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
import com.shabab.rubidium.data.real.powertools.HiddenCodeEntry
import com.shabab.rubidium.data.real.powertools.HiddenCodeKind
import com.shabab.rubidium.data.real.powertools.HiddenCodeRisk
import com.shabab.rubidium.data.real.powertools.HiddenCodes
import com.shabab.rubidium.data.real.powertools.PowerToolsRepository
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.EmptyState
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.ListRow
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * W7.6 — Hidden codes launcher.
 *
 * ONLY safe, widely-known entries from `assets/hidden_codes.json`.
 * NEVER a code that wipes, formats, resets the phone, or changes
 * IMEI/modem. Dialer entries open the dialer prefilled (the user
 * presses call — no CALL_PHONE); activity entries launch a system
 * screen, and rows whose component does not resolve on this phone
 * show "Not available on this phone" and cannot be tapped.
 */
@Composable
fun HiddenCodesScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val repository = remember(appContext) { PowerToolsRepository(appContext) }
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    var refreshTick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var entries by remember { mutableStateOf<List<HiddenCodeEntry>>(emptyList()) }
    var availability by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var showOnlyMine by remember { mutableStateOf(false) }

    val manufacturer = remember { Build.MANUFACTURER.orEmpty() }
    val brand = remember { Build.BRAND.orEmpty() }

    LaunchedEffect(refreshTick, appContext) {
        loading = true
        val loaded = withContext(Dispatchers.IO) {
            runCatching { repository.loadHiddenCodes() }.getOrDefault(emptyList())
        }
        entries = loaded
        availability = withContext(Dispatchers.IO) {
            loaded.associate { entry ->
                entry.code to runCatching {
                    repository.isHiddenCodeAvailable(entry)
                }.getOrDefault(false)
            }
        }
        loading = false
    }

    val visible = remember(entries, showOnlyMine, manufacturer, brand) {
        if (!showOnlyMine) entries
        else entries.filter { HiddenCodes.isForManufacturer(it, manufacturer, brand) }
    }

    UtilityToolScaffold(
        title = "Hidden codes",
        overline = "Dialer codes & system test screens — safe entries only",
        plateHue = colors.hardwareHue,
        onBack = onBack,
        titleTestTag = "hidden_codes_title",
        backTestTag = "hidden_codes_back",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Refresh availability",
                testTag = "hidden_codes_refresh_btn",
                onClick = { refreshTick++ }
            )
        },
        modifier = modifier
    ) {
        if (loading) {
            item(key = "codes_loading") {
                UtilityLoadingPanel(
                    label = "Loading hidden codes…",
                    accentColor = colors.hardwareHue,
                    testTag = "hidden_codes_loading"
                )
            }
            return@UtilityToolScaffold
        }

        item(key = "codes_filter") {
            Panel(testTag = "hidden_codes_filter") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Show only my manufacturer",
                            style = typography.label,
                            color = colors.ink
                        )
                        Text(
                            text = "Your phone: $manufacturer",
                            style = typography.caption,
                            color = colors.muted
                        )
                    }
                    InkSwitch(
                        checked = showOnlyMine,
                        onCheckedChange = { showOnlyMine = it },
                        testTag = "hidden_codes_filter_switch"
                    )
                }
            }
        }

        item(key = "codes_warning") {
            Panel(testTag = "hidden_codes_warning") {
                Text(
                    text = "These codes open your dialer or a system screen — " +
                        "nothing here wipes, formats or resets the phone. " +
                        "Some codes do nothing on this phone; those rows are greyed out.",
                    style = typography.body,
                    color = colors.muted
                )
            }
        }

        items(
            items = visible,
            key = { it.code }
        ) { entry ->
            val available = availability[entry.code] == true
            Panel(testTag = "hidden_code_${entry.code}") {
                ListRow(
                    icon = if (entry.kind == HiddenCodeKind.DIALER) {
                        Icons.Rounded.Dialpad
                    } else {
                        Icons.AutoMirrored.Rounded.OpenInNew
                    },
                    title = entry.title,
                    subtitle = buildString {
                        append(entry.code)
                        if (entry.description.isNotBlank()) append(" — ${entry.description}")
                        if (!entry.isGeneric) {
                            append(" · ${entry.manufacturers.joinToString(", ")} only")
                        }
                    },
                    testTag = "hidden_code_row_${entry.code}",
                    onClick = {
                        if (!available) {
                            onShowSnackbar("Not available on this phone")
                            return@ListRow
                        }
                        val intent = repository.buildHiddenCodeIntent(entry)
                        if (intent == null) {
                            onShowSnackbar("Not available on this phone")
                        } else {
                            runCatching {
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }.onFailure { err ->
                                when (err) {
                                    is ActivityNotFoundException, is SecurityException ->
                                        onShowSnackbar("Not available on this phone")
                                    else -> onShowSnackbar("Could not open: ${err.message}")
                                }
                            }
                        }
                    },
                    trailingContent = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!available) {
                                LabPill(
                                    text = "Not available",
                                    hue = colors.muted,
                                    testTag = "hidden_code_unavailable_${entry.code}"
                                )
                            }
                            LabPill(
                                text = entry.risk.label,
                                hue = when (entry.risk) {
                                    HiddenCodeRisk.LOW -> colors.appsHue
                                    HiddenCodeRisk.MEDIUM -> colors.warn
                                    HiddenCodeRisk.HIGH -> colors.danger
                                },
                                testTag = "hidden_code_risk_${entry.code}"
                            )
                        }
                    }
                )
            }
        }

        if (visible.isEmpty()) {
            item(key = "codes_empty") {
                EmptyState(
                    title = "No codes for this manufacturer",
                    subtitle = "Turn the filter off to see the generic entries.",
                    accentColor = colors.cleanHue,
                    modifier = Modifier.testTag("hidden_codes_empty")
                )
            }
        }
    }
}
