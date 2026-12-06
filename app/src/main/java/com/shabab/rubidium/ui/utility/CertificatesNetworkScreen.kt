package com.shabab.rubidium.ui.utility

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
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
import com.shabab.rubidium.data.real.powertools.NetworkVerdictKind
import com.shabab.rubidium.data.real.powertools.PowerToolsRepository
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.lab.InfoSheet
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * W7.6 — Certificates & network.
 *
 * User-installed CAs (AndroidCAStore, `user:` aliases) with a red
 * warning, system CA count, Private DNS state, VPN state, HTTP proxy
 * state, and a verdict card. The verdict only claims what the inputs
 * support: "Looks normal" needs no user CA and no proxy; a VPN is
 * always listed as unknown because Android does not expose which app
 * owns it.
 */
@Composable
fun CertificatesNetworkScreen(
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
    var result by remember {
        mutableStateOf<PowerToolsRepository.CertificatesNetworkResult?>(null)
    }
    var loadFailed by remember { mutableStateOf(false) }
    var infoSheet by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(refreshTick, appContext) {
        loading = true
        loadFailed = false
        val loaded = withContext(Dispatchers.IO) {
            runCatching { repository.loadCertificatesAndNetwork() }.getOrNull()
        }
        result = loaded
        loadFailed = loaded == null
        loading = false
    }

    UtilityToolScaffold(
        title = "Certificates & network",
        overline = "User CAs, private DNS, VPN & proxy — with a verdict",
        plateHue = colors.hardwareHue,
        onBack = onBack,
        titleTestTag = "certs_network_title",
        backTestTag = "certs_network_back",
        headerAction = {
            ShapeTile(
                icon = Icons.Rounded.Refresh,
                shape = RubidiumShape.PILL,
                hue = colors.plate,
                size = sizes.shapeTileSmall,
                contentDescription = "Refresh certificates & network",
                testTag = "certs_network_refresh_btn",
                onClick = { refreshTick++ }
            )
        },
        modifier = modifier
    ) {
        if (loading) {
            item(key = "certs_loading") {
                UtilityLoadingPanel(
                    label = "Reading certificates & network…",
                    accentColor = colors.hardwareHue,
                    testTag = "certs_network_loading"
                )
            }
            return@UtilityToolScaffold
        }

        if (loadFailed || result == null) {
            item(key = "certs_error") {
                Panel(testTag = "certs_network_error") {
                    Text(
                        text = "Could not read the certificate store or network state. " +
                            "Try again — nothing here was changed.",
                        style = typography.body,
                        color = colors.ink
                    )
                }
            }
            return@UtilityToolScaffold
        }

        val data = result ?: return@UtilityToolScaffold

        // --- verdict card ---
        item(key = "certs_verdict") {
            val isNormal = data.verdict.kind == NetworkVerdictKind.NORMAL
            Panel(testTag = "certs_network_verdict") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    ShapeTile(
                        icon = if (isNormal) Icons.Rounded.Security else Icons.Rounded.WarningAmber,
                        shape = RubidiumShape.BURST,
                        hue = if (isNormal) colors.appsHue else colors.danger,
                        contentDescription = "Verdict",
                        size = sizes.shapeTileSmall
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = data.verdict.kind.label,
                            style = typography.title,
                            color = colors.ink
                        )
                        data.verdict.reasons.forEach { reason ->
                            Text(
                                text = "• $reason",
                                style = typography.body,
                                color = colors.muted
                            )
                        }
                    }
                }
            }
        }

        // --- user CAs ---
        item(key = "certs_user_header") {
            Panel(testTag = "certs_network_user_ca_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "User-installed certificates (${data.userCAs.size})",
                        style = typography.title,
                        color = colors.ink
                    )
                    ShapeTile(
                        icon = Icons.Rounded.Info,
                        shape = RubidiumShape.PILL,
                        hue = colors.plate,
                        size = sizes.shapeTileSmall,
                        contentDescription = "About user certificates",
                        testTag = "certs_user_ca_info_btn",
                        onClick = {
                            infoSheet = "User-installed certificates" to
                                "A certificate you installed yourself (for example, " +
                                "for a work proxy or an inspection tool) can read " +
                                "your HTTPS traffic. Only keep ones you installed " +
                                "on purpose and still trust. Remove them from " +
                                "Settings → Security → Encryption & credentials → " +
                                "Trusted credentials → User."
                        }
                    )
                }
                if (!data.caStoreReadable) {
                    Text(
                        text = "The certificate store could not be read on this phone — " +
                            "the list below may be incomplete.",
                        style = typography.body,
                        color = colors.warn
                    )
                }
                if (data.userCAs.isEmpty()) {
                    Text(
                        text = "No user certificates installed.",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
        }

        data.userCAs.forEach { ca ->
            item(key = "user_ca_${ca.alias}") {
                Panel(testTag = "user_ca_${ca.alias}") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Text(
                                text = ca.subject,
                                style = typography.label,
                                color = colors.ink,
                                modifier = Modifier.weight(1f)
                            )
                            if (ca.expired) {
                                LabPill(
                                    text = "Expired",
                                    hue = colors.danger,
                                    testTag = "user_ca_expired_${ca.alias}"
                                )
                            }
                        }
                        Text(
                            text = "Issuer: ${ca.issuer}",
                            style = typography.body,
                            color = colors.muted
                        )
                        Text(
                            text = "Valid: ${ca.validFrom} → ${ca.validTo}",
                            style = typography.body,
                            color = colors.muted
                        )
                        Text(
                            text = "SHA-256: ${ca.sha256Fingerprint}",
                            style = typography.body,
                            color = colors.muted
                        )
                        Text(
                            text = "Can read your HTTPS traffic if you installed it " +
                                "for inspection.",
                            style = typography.body,
                            color = colors.danger
                        )
                    }
                }
            }
        }

        item(key = "certs_system_count") {
            Panel(testTag = "certs_network_system_ca") {
                Text(
                    text = "System certificates: ${data.systemCaCount} pre-installed " +
                        "(these ship with Android and are normal).",
                    style = typography.body,
                    color = colors.muted
                )
            }
        }

        // --- private DNS ---
        item(key = "certs_private_dns") {
            Panel(testTag = "certs_network_private_dns") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Private DNS",
                            style = typography.title,
                            color = colors.ink
                        )
                        val modeText = when (data.privateDnsMode) {
                            "hostname" -> "On — ${data.privateDnsSpecifier ?: "custom host"}"
                            "opportunistic" -> "Automatic"
                            else -> "Off"
                        }
                        Text(
                            text = "Mode: $modeText",
                            style = typography.body,
                            color = colors.muted
                        )
                        if (data.privateDnsActive) {
                            Text(
                                text = "Active now" +
                                    (data.privateDnsServerName?.let { " — server $it" } ?: ""),
                                style = typography.body,
                                color = colors.muted
                            )
                        }
                    }
                    ShapeTile(
                        icon = Icons.Rounded.Info,
                        shape = RubidiumShape.PILL,
                        hue = colors.plate,
                        size = sizes.shapeTileSmall,
                        contentDescription = "About private DNS",
                        testTag = "certs_private_dns_info_btn",
                        onClick = {
                            infoSheet = "Private DNS" to
                                "Private DNS (DNS-over-TLS) encrypts your DNS " +
                                "lookups so your network cannot see which sites " +
                                "you ask for. \"Off\" means plain DNS; \"Automatic\" " +
                                "uses it when the network offers it; a hostname " +
                                "forces a specific provider. Change it in " +
                                "Settings → Network → Private DNS."
                        }
                    )
                }
            }
        }

        // --- VPN ---
        item(key = "certs_vpn") {
            Panel(testTag = "certs_network_vpn") {
                Text(
                    text = "VPN",
                    style = typography.title,
                    color = colors.ink
                )
                Text(
                    text = if (data.vpnActive) {
                        "VPN active — Android doesn't say which app runs it, " +
                            "so it is listed as unknown in the verdict."
                    } else {
                        "No VPN active."
                    },
                    style = typography.body,
                    color = colors.muted
                )
            }
        }

        // --- proxy ---
        item(key = "certs_proxy") {
            Panel(testTag = "certs_network_proxy") {
                Text(
                    text = "HTTP proxy",
                    style = typography.title,
                    color = colors.ink
                )
                when {
                    data.proxyHost != null -> Text(
                        text = "Proxy: ${data.proxyHost}:${data.proxyPort ?: "—"}",
                        style = typography.body,
                        color = colors.muted
                    )
                    data.proxyPacUrl != null -> Text(
                        text = "Proxy via PAC file: ${data.proxyPacUrl}",
                        style = typography.body,
                        color = colors.muted
                    )
                    data.systemProxyHost != null -> Text(
                        text = "System proxy host: ${data.systemProxyHost}",
                        style = typography.body,
                        color = colors.muted
                    )
                    else -> Text(
                        text = "No HTTP proxy set.",
                        style = typography.body,
                        color = colors.muted
                    )
                }
            }
        }
    }

    infoSheet?.let { (title, explanation) ->
        InfoSheet(
            title = title,
            explanation = explanation,
            onDismiss = { infoSheet = null }
        )
    }
}
