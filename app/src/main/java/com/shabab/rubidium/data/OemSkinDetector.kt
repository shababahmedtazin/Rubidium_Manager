package com.shabab.rubidium.data

import android.content.Context
import android.os.Build
import com.shabab.rubidium.BuildConfig
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

internal data class OemSkinRule(
    val id: String,
    val name: String,
    val brands: List<String>,
    val manufacturers: List<String>,
    val flavorPrefixes: List<String>,
    val fingerprintPrefixes: List<String>,
    val requiredProps: List<String>,
    val versionProps: List<String>,
    val format: String
)

internal data class DeviceBuildFacts(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val fingerprint: String,
    val display: String,
    val release: String
)

internal object OemSkinDetector {

    private val getpropCacheByVersion = ConcurrentHashMap<String, Map<String, String>>()
    private val assetSkinsCache = ConcurrentHashMap<String, List<OemSkinRule>>()
    private val assetNamesCache = ConcurrentHashMap<String, Map<String, String>>()

    fun appVersionCacheKey(): String = "${BuildConfig.VERSION_CODE}:${BuildConfig.VERSION_NAME}"

    fun readGetpropDumpCached(
        versionKey: String = appVersionCacheKey(),
        dumpLoader: () -> String = ::runSingleGetpropProcess
    ): Map<String, String> {
        return getpropCacheByVersion.getOrPut(versionKey) {
            parseGetpropDump(dumpLoader())
        }
    }

    internal fun clearCacheForTests() {
        getpropCacheByVersion.clear()
    }

    fun parseGetpropDump(rawDump: String): Map<String, String> {
        if (rawDump.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        val lineRegex = Regex("""^\[([^\]]+)]\s*:\s*\[(.*)]\s*$""")
        rawDump.lineSequence().forEach { line ->
            val match = lineRegex.matchEntire(line.trim()) ?: return@forEach
            val key = match.groupValues[1].trim()
            val value = match.groupValues[2].trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun runSingleGetpropProcess(): String = runCatching {
        val process = ProcessBuilder("getprop")
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.destroy()
        text
    }.getOrDefault("")

    fun loadDeviceNames(context: Context): Map<String, String> {
        val versionKey = appVersionCacheKey()
        return assetNamesCache.getOrPut(versionKey) {
            val raw = runCatching {
                context.assets.open("device_names.json").bufferedReader().use { it.readText() }
            }.getOrDefault("{}")
            parseDeviceNamesJson(raw)
        }
    }

    fun parseDeviceNamesJson(rawJson: String): Map<String, String> = runCatching {
        val json = JSONObject(rawJson)
        val map = linkedMapOf<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.optString(key).trim()
            if (key.isNotBlank() && value.isNotBlank()) {
                map[key] = value
            }
        }
        map
    }.getOrDefault(emptyMap())

    fun loadOemSkinRules(context: Context): List<OemSkinRule> {
        val versionKey = appVersionCacheKey()
        return assetSkinsCache.getOrPut(versionKey) {
            val raw = runCatching {
                context.assets.open("oem_skins.json").bufferedReader().use { it.readText() }
            }.getOrDefault("{}")
            parseOemSkinsJson(raw)
        }
    }

    fun parseOemSkinsJson(rawJson: String): List<OemSkinRule> = runCatching {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("skins") ?: return emptyList()
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                fun optStringList(field: String): List<String> {
                    val jArr = obj.optJSONArray(field) ?: return emptyList()
                    return buildList(jArr.length()) {
                        for (j in 0 until jArr.length()) {
                            jArr.optString(j).trim().takeIf { it.isNotEmpty() }?.let(::add)
                        }
                    }
                }
                add(
                    OemSkinRule(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        brands = optStringList("brands"),
                        manufacturers = optStringList("manufacturers"),
                        flavorPrefixes = optStringList("flavorPrefixes"),
                        fingerprintPrefixes = optStringList("fingerprintPrefixes"),
                        requiredProps = optStringList("requiredProps"),
                        versionProps = optStringList("versionProps"),
                        format = obj.optString("format", "raw")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun resolveMarketingName(
        model: String,
        manufacturer: String,
        props: Map<String, String>,
        deviceNames: Map<String, String>
    ): String {
        val cleanModel = model.trim()
        if (cleanModel.isNotEmpty()) {
            deviceNames[cleanModel]?.takeIf { it.isNotBlank() }?.let { return it }
            deviceNames.entries.firstOrNull { it.key.equals(cleanModel, ignoreCase = true) }
                ?.value?.takeIf { it.isNotBlank() }?.let { return it }
        }

        val propCandidates = listOf(
            "ro.product.marketname",
            "ro.vendor.oplus.market.name",
            "ro.config.marketing_name"
        )
        for (key in propCandidates) {
            val v = props[key]?.trim().orEmpty()
            if (v.isNotEmpty()) return v
        }

        val cleanMfg = manufacturer.trim()
        return when {
            cleanMfg.isNotEmpty() && cleanModel.isNotEmpty() -> {
                if (cleanModel.startsWith(cleanMfg, ignoreCase = true)) {
                    cleanModel
                } else {
                    "$cleanMfg $cleanModel"
                }
            }
            cleanModel.isNotEmpty() -> cleanModel
            cleanMfg.isNotEmpty() -> cleanMfg
            else -> "Android Device"
        }
    }

    fun detectSystemUi(
        facts: DeviceBuildFacts,
        props: Map<String, String>,
        rules: List<OemSkinRule>
    ): String {
        val brand = facts.brand.trim().lowercase()
        val manufacturer = facts.manufacturer.trim().lowercase()
        val flavor = props["ro.build.flavor"].orEmpty().trim()
        val fingerprint = facts.fingerprint.trim()

        for (rule in rules) {
            if (!matchesRule(rule, brand, manufacturer, flavor, fingerprint, props)) continue
            return formatMatchedSkin(rule, facts, props)
        }

        val fallbackMfg = facts.manufacturer.trim().ifBlank {
            facts.brand.trim().ifBlank { "Android" }
        }
        val displayTag = facts.display.trim()
        return if (displayTag.isNotEmpty()) {
            "$fallbackMfg UI"
        } else {
            "$fallbackMfg UI"
        }
    }

    private fun matchesRule(
        rule: OemSkinRule,
        brandLower: String,
        manufacturerLower: String,
        flavor: String,
        fingerprint: String,
        props: Map<String, String>
    ): Boolean {
        val hasDirectSignalCheck = rule.flavorPrefixes.isNotEmpty() || rule.fingerprintPrefixes.isNotEmpty()
        val flavorHit = rule.flavorPrefixes.any { flavor.startsWith(it, ignoreCase = true) }
        val fpHit = rule.fingerprintPrefixes.any { fingerprint.startsWith(it, ignoreCase = false) }
        val brandHit = rule.brands.isNotEmpty() && rule.brands.any { it.equals(brandLower, ignoreCase = true) }
        val mfgHit = rule.manufacturers.isNotEmpty() &&
            rule.manufacturers.any { it.equals(manufacturerLower, ignoreCase = true) }

        if (rule.requiredProps.isEmpty()) {
            return brandHit || mfgHit || (hasDirectSignalCheck && (flavorHit || fpHit))
        }

        val propsHit = rule.requiredProps.all { !props[it].isNullOrBlank() }
        if (!propsHit) return false

        val hasIdentityConstraint = rule.brands.isNotEmpty() || rule.manufacturers.isNotEmpty()
        if (!hasIdentityConstraint) return true
        return brandHit || mfgHit
    }

    private fun formatMatchedSkin(
        rule: OemSkinRule,
        facts: DeviceBuildFacts,
        props: Map<String, String>
    ): String {
        val rawVersion = rule.versionProps.firstNotNullOfOrNull { key ->
            props[key]?.trim()?.takeIf { it.isNotEmpty() }
        }.orEmpty()

        return when (rule.format) {
            "pixel" -> {
                if (facts.release.isNotBlank()) "${rule.name} (Android ${facts.release})" else rule.name
            }
            "aosp" -> {
                if (facts.release.isNotBlank()) "${rule.name} ${facts.release}" else rule.name
            }
            "oneui_int" -> {
                val parsed = parseOneUiVersion(rawVersion)
                if (parsed.isNotBlank()) "One UI $parsed" else "One UI"
            }
            "hyperos" -> {
                val cleaned = rawVersion.removePrefix("OS").removePrefix("os").trim()
                if (cleaned.isNotBlank()) "HyperOS $cleaned" else "HyperOS"
            }
            "strip_emotionui" -> {
                val cleaned = rawVersion.removePrefix("EmotionUI_").trim()
                if (cleaned.isNotBlank()) "EMUI $cleaned" else "EMUI"
            }
            "vivo_os" -> {
                val osName = props["ro.vivo.os.name"].orEmpty().trim()
                val baseName = when {
                    osName.equals("OriginOS", ignoreCase = true) -> "OriginOS"
                    osName.equals("Funtouch", ignoreCase = true) ||
                        osName.equals("Funtouch OS", ignoreCase = true) -> "Funtouch OS"
                    osName.isNotEmpty() -> osName
                    else -> rule.name
                }
                if (rawVersion.isNotBlank()) "$baseName $rawVersion" else baseName
            }
            "motorola" -> {
                val sdk = Build.VERSION.SDK_INT
                if (sdk >= 34) "Hello UI" else "MyUX"
            }
            "nothing_os" -> {
                if (rawVersion.isNotBlank()) "Nothing OS $rawVersion" else "Nothing OS"
            }
            else -> {
                if (rawVersion.isNotBlank()) "${rule.name} $rawVersion" else rule.name
            }
        }
    }

    fun parseOneUiVersion(raw: String): String {
        val code = raw.trim().toIntOrNull() ?: return raw.trim()
        if (code < 10000) return raw.trim()
        val major = code / 10000
        val minor = (code % 10000) / 100
        val patch = code % 100
        return if (patch > 0) "$major.$minor.$patch" else "$major.$minor"
    }

    fun filterBrandProps(
        props: Map<String, String>,
        brand: String,
        manufacturer: String
    ): List<Pair<String, String>> {
        val needles = listOf(brand.trim(), manufacturer.trim())
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase() }
        if (needles.isEmpty()) return emptyList()
        return props.entries
            .filter { (k, v) ->
                needles.any { needle ->
                    k.contains(needle, ignoreCase = true) || v.contains(needle, ignoreCase = true)
                }
            }
            .sortedBy { it.key }
            .map { it.key to it.value }
    }
}
