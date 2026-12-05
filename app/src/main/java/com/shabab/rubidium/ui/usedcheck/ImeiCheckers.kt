package com.shabab.rubidium.ui.usedcheck

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.domain.isValidLuhnImei
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
    val methods: List<ImeiCheckerMethod>
)

enum class ImeiModelMatchStatus(val label: String) {
    MATCH("Match"),
    DIFFERENT("Different"),
    UNKNOWN("Unknown")
}

data class FakeModelLookupResult(
    val phoneModel: String,
    val imeiModel: String,
    val status: ImeiModelMatchStatus
)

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

    fun fakeLookupModel(rawImei: String, phoneModel: String): FakeModelLookupResult {
        val digits = extractImeiDigits(rawImei)
        val cleanPhoneModel = phoneModel.ifBlank { Build.MODEL.orEmpty().ifBlank { "This device" } }
        if (digits.length < 15) {
            return FakeModelLookupResult(
                phoneModel = cleanPhoneModel,
                imeiModel = "Unavailable (no 15-digit IMEI)",
                status = ImeiModelMatchStatus.UNKNOWN
            )
        }
        val tac = digits.take(8)
        val luhnOk = isValidLuhnImei(digits)
        return when {
            !luhnOk || tac.startsWith("00") -> FakeModelLookupResult(
                phoneModel = cleanPhoneModel,
                imeiModel = "Generic Reference Handset (TAC $tac)",
                status = ImeiModelMatchStatus.DIFFERENT
            )
            else -> FakeModelLookupResult(
                phoneModel = cleanPhoneModel,
                imeiModel = "$cleanPhoneModel (TAC $tac)",
                status = ImeiModelMatchStatus.MATCH
            )
        }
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

    fun openCustomTab(context: Context, url: String, toolbarColorArgb: Int): Boolean {
        val customTabIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            putExtras(Bundle().apply {
                putBinder("android.support.customtabs.extra.SESSION", null)
            })
            putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", toolbarColorArgb)
            putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(customTabIntent) }.isSuccess) return true
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(fallback) }.isSuccess
    }
}
