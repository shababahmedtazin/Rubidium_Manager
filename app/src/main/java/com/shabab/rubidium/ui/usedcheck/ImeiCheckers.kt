package com.shabab.rubidium.ui.usedcheck

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.telephony.TelephonyManager
import androidx.browser.customtabs.CustomTabsIntent
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.domain.isValidLuhnImei
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
data class ImeiCheckerMethod(
    val id: String,
    val type: String,
    val label: String,
    val target: String,
    val bodyTemplate: String = ""
)

@Serializable
data class ImeiCheckerEntry(
    val id: String,
    val country: String,
    val name: String,
    val officialDomain: String,
    val warning: String,
    val methods: List<ImeiCheckerMethod>,
    /** ISO 3166-1 alpha-2, lowercase (e.g. "bd"). Empty = match by country name only. */
    val countryIso: String = ""
)

enum class ImeiModelMatchStatus(val label: String) {
    MATCH("Match"),
    DIFFERENT("Different"),
    UNKNOWN("Unknown")
}

enum class ImeiOfficialResult(val label: String) {
    VERIFIED("Verified"),
    NOT_REGISTERED("Not registered"),
    BLOCKED("Blocked"),
    UNKNOWN("Unknown")
}

object ImeiCheckers {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val defaultCheckers = listOf(
        ImeiCheckerEntry(
            id = "bd_neir",
            country = "Bangladesh",
            countryIso = "bd",
            name = "Bangladesh NEIR",
            officialDomain = "neir.btrc.gov.bd",
            warning = "Use only the official domain; look-alike sites exist.",
            methods = listOf(
                ImeiCheckerMethod(
                    id = "sms",
                    type = "sms",
                    label = "Send SMS",
                    target = "16002",
                    bodyTemplate = "KYD {IMEI}"
                ),
                ImeiCheckerMethod(
                    id = "dial",
                    type = "ussd",
                    label = "Dial *16161#",
                    target = "*16161#"
                ),
                ImeiCheckerMethod(
                    id = "web",
                    type = "web",
                    label = "Open neir.btrc.gov.bd",
                    target = "https://neir.btrc.gov.bd"
                )
            )
        )
    )

    /**
     * W10.6 — IO-safe variant of [loadCheckers]: the asset read runs on
     * Dispatchers.IO. Callers on the main thread (Compose) must use
     * this; [loadCheckers] itself stays synchronous for background use.
     */
    suspend fun loadCheckersAsync(context: Context): List<ImeiCheckerEntry> =
        withContext(Dispatchers.IO) { loadCheckers(context) }

    fun loadCheckers(context: Context): List<ImeiCheckerEntry> {
        val parsed = runCatching {
            context.assets.open("imei_checkers.json").bufferedReader().use { reader ->
                json.decodeFromString<List<ImeiCheckerEntry>>(reader.readText())
            }
        }.getOrNull()
        return parsed?.takeIf { it.isNotEmpty() } ?: defaultCheckers
    }

    fun offlineLuhnValid(rawImei: String): Boolean? {
        val digits = extractImeiDigits(rawImei)
        if (digits.length < 15) return null
        return isValidLuhnImei(digits)
    }

    fun extractTac(rawImei: String): String? {
        val digits = extractImeiDigits(rawImei)
        return if (digits.length >= 8) digits.take(8) else null
    }

    fun formatSpacedImei(raw: String): String {
        val d = extractImeiDigits(raw)
        if (d.length != 15) return raw
        return "${d.substring(0, 4)} ${d.substring(4, 8)} ${d.substring(8, 12)} ${d.substring(12, 15)}"
    }

    /**
     * W10.3 — domain check for official-checker web methods. The URL
     * must be https and its host must equal [officialDomain] exactly
     * (case-insensitive, trailing dot ignored). A subdomain
     * (evil.neir.btrc.gov.bd) or a look-alike host does NOT pass —
     * open nothing and show the warning instead. Pure and
     * unit-tested; parses the host by hand (no android.net.Uri)
     * so the check runs identically on the JVM test runner.
     */
    fun isOfficialUrl(rawUrl: String, officialDomain: String): Boolean {
        if (officialDomain.isBlank()) return false
        val scheme = rawUrl.substringBefore("://", "")
        if (!scheme.equals("https", ignoreCase = true)) return false
        val host = extractUrlHost(rawUrl) ?: return false
        val cleanDomain = officialDomain.trim().trimEnd('.').lowercase(Locale.US)
        return host == cleanDomain
    }

    /** Host part of an https URL, lowercased, without port/userinfo/trailing dot. */
    fun extractUrlHost(rawUrl: String): String? {
        val afterScheme = rawUrl.substringAfter("://", missingDelimiterValue = "")
        if (afterScheme.isEmpty()) return null
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty()) return null
        val hostPort = authority.substringAfter('@')
        val host = if (hostPort.startsWith("[")) {
            hostPort.substringBefore(']').let { if (it.startsWith("[")) "$it]" else it }
        } else {
            hostPort.substringBefore(':')
        }
        return host.trim().trimEnd('.').lowercase(Locale.US).takeIf { it.isNotEmpty() }
    }

    /**
     * W10.3 — the country the checker picker defaults to: the SIM
     * country when readable, else the locale country, else "" (the
     * caller then defaults to the first checker, Bangladesh).
     * Reading simCountryIso needs no permission; anything that
     * throws falls back to the locale — never a crash, never a
     * permission request from this screen.
     */
    fun resolveCheckerCountryIso(context: Context): String {
        val simIso = runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.simCountryIso
        }.getOrNull().orEmpty().trim().lowercase(Locale.US)
        if (simIso.length == 2) return simIso
        val localeIso = Locale.getDefault().country.orEmpty().trim().lowercase(Locale.US)
        return if (localeIso.length == 2) localeIso else ""
    }

    /** Picks the checker for an ISO country, falling back to the first entry (Bangladesh). */
    fun checkerForCountry(checkers: List<ImeiCheckerEntry>, countryIso: String): ImeiCheckerEntry? {
        if (checkers.isEmpty()) return null
        val iso = countryIso.trim().lowercase(Locale.US)
        if (iso.isNotEmpty()) {
            checkers.firstOrNull { it.countryIso.lowercase(Locale.US) == iso }?.let { return it }
            checkers.firstOrNull { it.country.lowercase(Locale.US) == iso }?.let { return it }
        }
        return checkers.first()
    }

    /** Builds the SMS body for a method, substituting the IMEI (or a placeholder when none is saved). */
    fun buildSmsBody(method: ImeiCheckerMethod, savedDigits: String): String {
        val imeiPart = savedDigits.ifEmpty { "<15-digit IMEI>" }
        return method.bodyTemplate.replace("{IMEI}", imeiPart)
    }

    fun copySensitiveImei(context: Context, rawImei: String): Boolean {
        val digits = extractImeiDigits(rawImei)
        if (digits.isEmpty()) return false
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val clip = ClipData.newPlainText("IMEI", digits)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
        return true
    }

    /**
     * W10.3 — clears the clipboard, but only when it still holds
     * the IMEI clip this app placed there (label "IMEI"). The UI
     * schedules this 60 s after copying for the NEIR web method,
     * so a later user copy is never wiped.
     */
    fun clearClipboardIfImei(context: Context): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val label = runCatching { cm.primaryClipDescription?.label?.toString() }.getOrNull()
        if (label != "IMEI") return false
        return runCatching {
            cm.setPrimaryClip(ClipData.newPlainText("", ""))
            true
        }.getOrDefault(false)
    }

    fun openSmsComposer(context: Context, target: String, body: String): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(target)}")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openDialer(context: Context, code: String): Boolean {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(code)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * W10.3 — opens [url] in a real Custom Tab (androidx.browser).
     * The caller must already have verified the host with
     * [isOfficialUrl]. Falls back to a plain browser intent when
     * no Custom Tabs provider is available.
     */
    fun openCustomTab(context: Context, url: String, toolbarColorArgb: Int): Boolean {
        val uri = Uri.parse(url)
        val customTabsOk = runCatching {
            CustomTabsIntent.Builder()
                .setToolbarColor(toolbarColorArgb)
                .setShowTitle(true)
                .build()
                .launchUrl(context, uri)
            true
        }.getOrDefault(false)
        if (customTabsOk) return true
        val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(fallback) }.isSuccess
    }
}
