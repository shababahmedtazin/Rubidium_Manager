package com.shabab.rubidium.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.shabab.rubidium.data.model.AppComponentEntry
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.lab.ChipFlow
import com.shabab.rubidium.ui.design.lab.ExpandRow
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.lab.SpecGroup
import com.shabab.rubidium.ui.design.lab.SpecRow
import com.shabab.rubidium.ui.design.lab.copyLabTextToClipboard
import com.shabab.rubidium.ui.design.modifiers.inkPressable
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppSigningSection(
    app: AppRecord,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val context = LocalContext.current
    val triggerHaptic = rememberInstrumentHaptic()
    val signing = app.signing
    val allSchemes = listOf("v1", "v2", "v3", "v4")

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "app_signing_schemes_panel") {
            SectionHeader(title = "Signature Schemes")
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                allSchemes.forEach { scheme ->
                    val supported = signing.schemeFlags.any { it.startsWith(scheme) }
                    LabPill(
                        text = if (supported) "$scheme Active" else "$scheme Off",
                        hue = if (supported) colors.appsHue else colors.well,
                        testTag = "signing_scheme_$scheme"
                    )
                }
            }
        }

        SpecGroup(
            title = "Signing Certificate",
            testTag = "app_signing_cert_group"
        ) {
            SpecRow("Algorithm", signing.algorithm, testTag = "signing_algorithm", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow("Subject", signing.subject, testTag = "signing_subject", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow("Issuer", signing.issuer, testTag = "signing_issuer", onCopyFeedback = onShowToast)
            AppSectionDivider()
            SpecRow("Validity", "${signing.validFrom} -> ${signing.validTo}", testTag = "signing_validity", onCopyFeedback = onShowToast)
        }

        Panel(testTag = "app_signing_fingerprints_panel") {
            SectionHeader(title = "Certificate Fingerprints")
            Spacer(Modifier.height(spacing.md))

            Text("SHA-256", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = signing.sha256Fingerprint,
                style = typography.body,
                color = colors.ink,
                modifier = Modifier.testTag("signing_sha256_value")
            )
            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = "Copy SHA-256",
                testTag = "signing_copy_sha256_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.ContentCopy,
                hue = colors.appsHue,
                compact = true,
                onClick = {
                    triggerHaptic(false)
                    copyLabTextToClipboard(context, "${app.name} SHA-256", signing.sha256Fingerprint)
                    onShowToast("Copied SHA-256 fingerprint")
                }
            )

            Spacer(Modifier.height(spacing.gap))
            AppSectionDivider()
            Spacer(Modifier.height(spacing.gap))

            Text("SHA-1", style = typography.label, color = colors.muted)
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = signing.sha1Fingerprint,
                style = typography.body,
                color = colors.ink,
                modifier = Modifier.testTag("signing_sha1_value")
            )
            Spacer(Modifier.height(spacing.sm))
            InkButton(
                text = "Copy SHA-1",
                testTag = "signing_copy_sha1_btn",
                variant = InkButtonVariant.QUIET,
                icon = Icons.Rounded.ContentCopy,
                hue = colors.appsHue,
                compact = true,
                onClick = {
                    triggerHaptic(false)
                    copyLabTextToClipboard(context, "${app.name} SHA-1", signing.sha1Fingerprint)
                    onShowToast("Copied SHA-1 fingerprint")
                }
            )
        }
    }
}

@Composable
internal fun AppComponentsSection(
    app: AppRecord,
    onShowToast: (String) -> Unit
) {
    val spacing = RubidiumTheme.spacing
    val comps = app.components

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        ComponentGroupExpandRow(
            title = "Activities",
            entries = comps.activities,
            initialExpanded = true,
            testTag = "comp_group_activities",
            onShowToast = onShowToast
        )
        ComponentGroupExpandRow(
            title = "Services",
            entries = comps.services,
            initialExpanded = false,
            testTag = "comp_group_services",
            onShowToast = onShowToast
        )
        ComponentGroupExpandRow(
            title = "Broadcast Receivers",
            entries = comps.receivers,
            initialExpanded = false,
            testTag = "comp_group_receivers",
            onShowToast = onShowToast
        )
        ComponentGroupExpandRow(
            title = "Content Providers",
            entries = comps.providers,
            initialExpanded = false,
            testTag = "comp_group_providers",
            onShowToast = onShowToast
        )
    }
}

@Composable
private fun ComponentGroupExpandRow(
    title: String,
    entries: List<AppComponentEntry>,
    initialExpanded: Boolean,
    testTag: String,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography
    val context = LocalContext.current
    val exportedCount = entries.count { it.exported }

    ExpandRow(
        title = title,
        subtitle = "${entries.size} total · $exportedCount exported",
        initialExpanded = initialExpanded,
        testTag = testTag
    ) {
        entries.forEachIndexed { idx, entry ->
            if (idx > 0) AppSectionDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .inkPressable(
                        testTag = "comp_row_${entry.name.substringAfterLast('.')}",
                        onClick = {
                            copyLabTextToClipboard(context, title, entry.name)
                            onShowToast("Copied ${entry.name.substringAfterLast('.')}")
                        }
                    )
                    .padding(horizontal = spacing.sm, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name.substringAfterLast('.'),
                        style = typography.panelTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entry.name,
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(spacing.sm))
                LabPill(
                    text = if (entry.exported) "Exported" else "Internal",
                    hue = if (entry.exported) colors.warn else colors.well
                )
            }
        }
    }
}

@Composable
internal fun AppLibrariesSection(
    app: AppRecord,
    onShowToast: (String) -> Unit
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
        Panel(testTag = "app_native_abis_panel") {
            SectionHeader(
                title = "Native ABIs",
                actionLabel = "${app.nativeAbis.size} supported",
                actionColor = colors.appsHue
            )
            Spacer(Modifier.height(spacing.sm))
            ChipFlow(
                labels = app.nativeAbis,
                accentColor = colors.appsHue,
                testTagPrefix = "app_abi",
                onChipClick = { abi -> onShowToast("${app.name} supports $abi") }
            )
        }

        SpecGroup(
            title = "Bundled Native Libraries (.so)",
            testTag = "app_native_libs_group"
        ) {
            app.nativeLibraries.forEachIndexed { idx, lib ->
                if (idx > 0) AppSectionDivider()
                SpecRow(
                    label = "Shared object #${idx + 1}",
                    value = lib,
                    testTag = "app_lib_$idx",
                    onCopyFeedback = onShowToast
                )
            }
        }
    }
}
