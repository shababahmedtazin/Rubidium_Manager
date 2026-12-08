package com.shabab.rubidium.data.real.powertools

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import com.shabab.rubidium.data.PropsSnapshotMeta
import com.shabab.rubidium.data.PropsSnapshotStore
import com.shabab.rubidium.data.real.apps.CertificateInfo
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * W7.6 — power tools repository: system properties, hidden codes,
 * certificates & network.
 *
 * Everything here reads real device data on IO and is cancellable
 * (leaving a screen cancels its scan). Nothing is invented: an empty
 * getprop dump is reported as Limited, an unreadable CA store yields
 * an empty list with a note, and the verdict only claims what the
 * inputs support.
 *
 * The getprop reader is a FRESH read on every scan — deliberately not
 * OemSkinDetector's version-keyed cache, which would hide live setting
 * changes and break the Compare acceptance check (toggle USB debugging
 * → `persist.sys.usb.config` changes). The exec + parse pattern is the
 * same as the DeviceIdentity reader.
 */
class PowerToolsRepository(private val context: Context) {

    private val snapshotStore = PropsSnapshotStore(context)
    private var hiddenCodesCache: List<HiddenCodeEntry>? = null

    // ---------- system properties ----------

    data class SystemPropsResult(
        val props: LinkedHashMap<String, String>,
        /** getprop returned nothing (denied / unavailable). */
        val limited: Boolean
    )

    suspend fun loadSystemProperties(): SystemPropsResult = withContext(Dispatchers.IO) {
        val raw = withTimeoutOrNull(GETPROP_TIMEOUT_MS) { runGetprop() } ?: ""
        val props = SystemProps.parseGetpropDump(raw)
        SystemPropsResult(props, props.isEmpty())
    }

    private fun runGetprop(): String = runCatching {
        val process = ProcessBuilder("getprop")
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        text
    }.getOrDefault("")

    // ---------- snapshots ----------

    suspend fun savePropsSnapshot(
        name: String,
        props: Map<String, String>
    ): PropsSnapshotMeta = withContext(Dispatchers.IO) {
        val dir = propsSnapDir().apply { mkdirs() }
        val id = System.currentTimeMillis().toString()
        val file = File(dir, "$id.json")
        val json = JSONObject(props as Map<*, *>).toString()
        file.writeText(json)
        val meta = PropsSnapshotMeta(
            id = id,
            name = name.trim().ifBlank { defaultSnapshotName(id.toLong()) },
            createdAtMillis = id.toLong(),
            propCount = props.size
        )
        snapshotStore.upsert(meta)
        meta
    }

    suspend fun listPropsSnapshots(): List<PropsSnapshotMeta> = withContext(Dispatchers.IO) {
        val dir = propsSnapDir()
        val metas = snapshotStore.loadIndex()
        // Prune index entries whose file is gone.
        val alive = metas.filter { File(dir, "${it.id}.json").exists() }
        if (alive.size != metas.size) snapshotStore.saveIndex(alive)
        alive
    }

    suspend fun loadPropsSnapshot(id: String): Map<String, String>? =
        withContext(Dispatchers.IO) {
            val file = File(propsSnapDir(), "$id.json")
            if (!file.exists()) return@withContext null
            runCatching {
                val obj = JSONObject(file.readText())
                val map = linkedMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    map[key] = obj.optString(key, "")
                }
                map
            }.getOrNull()
        }

    suspend fun deletePropsSnapshot(id: String) = withContext(Dispatchers.IO) {
        File(propsSnapDir(), "$id.json").delete()
        snapshotStore.remove(id)
    }

    suspend fun renamePropsSnapshot(id: String, newName: String) {
        snapshotStore.rename(id, newName.trim().ifBlank { defaultSnapshotName(id.toLongOrNull() ?: 0L) })
    }

    fun defaultSnapshotName(createdAtMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return "Snapshot ${fmt.format(Date(createdAtMillis))}"
    }

    private fun propsSnapDir(): File = File(context.filesDir, "propsnaps")

    // ---------- hidden codes ----------

    suspend fun loadHiddenCodes(): List<HiddenCodeEntry> = withContext(Dispatchers.IO) {
        hiddenCodesCache ?: runCatching {
            val text = context.assets.open("hidden_codes.json")
                .bufferedReader().use { it.readText() }
            HiddenCodes.parseHiddenCodes(text).entries
        }.getOrDefault(emptyList()).also { hiddenCodesCache = it }
    }

    /** Availability on THIS phone: dialer entries need a dialer app; activity entries need the component to resolve. */
    fun isHiddenCodeAvailable(entry: HiddenCodeEntry): Boolean {
        val pm = context.packageManager
        return when (entry.kind) {
            HiddenCodeKind.DIALER -> {
                val dialIntent = Intent(
                    Intent.ACTION_DIAL,
                    android.net.Uri.parse("tel:" + android.net.Uri.encode(entry.code))
                )
                pm.resolveActivity(dialIntent, PackageManager.MATCH_DEFAULT_ONLY) != null
            }
            HiddenCodeKind.ACTIVITY -> {
                val component = entry.component ?: return false
                val (pkg, cls) = HiddenCodes.parseComponent(component) ?: return false
                runCatching {
                    pm.resolveActivity(
                        Intent().setClassName(pkg, cls),
                        PackageManager.MATCH_DEFAULT_ONLY
                    ) != null
                }.getOrDefault(false)
            }
        }
    }

    fun buildHiddenCodeIntent(entry: HiddenCodeEntry): Intent? {
        return when (entry.kind) {
            HiddenCodeKind.DIALER -> Intent(
                Intent.ACTION_DIAL,
                android.net.Uri.parse("tel:" + android.net.Uri.encode(entry.code))
            )
            HiddenCodeKind.ACTIVITY -> {
                val component = entry.component ?: return null
                val (pkg, cls) = HiddenCodes.parseComponent(component) ?: return null
                Intent().setClassName(pkg, cls)
            }
        }
    }

    // ---------- certificates & network ----------

    data class UserCaInfo(
        val alias: String,
        val subject: String,
        val issuer: String,
        val validFrom: String,
        val validTo: String,
        val sha256Fingerprint: String,
        val expired: Boolean
    )

    data class CertificatesNetworkResult(
        val userCAs: List<UserCaInfo>,
        val systemCaCount: Int,
        val caStoreReadable: Boolean,
        val privateDnsMode: String,
        val privateDnsSpecifier: String?,
        val privateDnsActive: Boolean,
        val privateDnsServerName: String?,
        val vpnActive: Boolean,
        val proxyHost: String?,
        val proxyPort: Int?,
        val proxyPacUrl: String?,
        val systemProxyHost: String?
    ) {
        val verdict: NetworkVerdict
            get() = computeNetworkVerdict(
                userCaCount = userCAs.size,
                proxySet = proxyHost != null || proxyPacUrl != null || systemProxyHost != null,
                vpnActive = vpnActive
            )
    }

    @SuppressLint("PrivateDns", "MissingPermission")
    suspend fun loadCertificatesAndNetwork(): CertificatesNetworkResult =
        withContext(Dispatchers.IO) {
            // --- CAs (AndroidCAStore) ---
            var userCAs = emptyList<UserCaInfo>()
            var systemCaCount = 0
            var readable = false
            runCatching {
                val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
                val aliases = ks.aliases().toList()
                val users = mutableListOf<UserCaInfo>()
                var system = 0
                for (alias in aliases) {
                    val cert = ks.getCertificate(alias) as? X509Certificate ?: continue
                    if (alias.startsWith("user:")) {
                        val details = CertificateInfo.details(cert)
                        users += UserCaInfo(
                            alias = alias.removePrefix("user:"),
                            subject = details.subject,
                            issuer = details.issuer,
                            validFrom = details.validFrom,
                            validTo = details.validTo,
                            sha256Fingerprint = details.sha256Fingerprint,
                            expired = cert.notAfter.before(Date())
                        )
                    } else {
                        system++
                    }
                }
                userCAs = users.sortedBy { it.subject }
                systemCaCount = system
                readable = true
            }

            // --- Private DNS ---
            val dnsMode = runCatching {
                Settings.Global.getString(context.contentResolver, "private_dns_mode")
            }.getOrNull().orEmpty().ifBlank { "off" }
            val dnsSpecifier = runCatching {
                Settings.Global.getString(context.contentResolver, "private_dns_specifier")
            }.getOrNull()?.takeIf { it.isNotBlank() }
            var dnsActive = false
            var dnsServer: String? = null
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching {
                val linkProps = cm?.getLinkProperties(cm.activeNetwork)
                dnsActive = linkProps?.isPrivateDnsActive == true
                dnsServer = linkProps?.privateDnsServerName
            }

            // --- VPN: any network with the VPN transport ---
            val vpnActive = runCatching {
                cm?.allNetworks?.any { network ->
                    cm.getNetworkCapabilities(network)
                        ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                } == true
            }.getOrDefault(false)

            // --- HTTP proxy ---
            val defaultProxy = runCatching { cm?.defaultProxy }.getOrNull()
            val proxyHost = defaultProxy?.host?.takeIf { it.isNotBlank() }
            val proxyPort = defaultProxy?.port?.takeIf { it > 0 }
            val proxyPac = defaultProxy?.pacFileUrl?.toString()?.takeIf { it.isNotBlank() }
            val systemProxyHost = System.getProperty("http.proxyHost")?.takeIf { it.isNotBlank() }

            CertificatesNetworkResult(
                userCAs = userCAs,
                systemCaCount = systemCaCount,
                caStoreReadable = readable,
                privateDnsMode = dnsMode,
                privateDnsSpecifier = dnsSpecifier,
                privateDnsActive = dnsActive,
                privateDnsServerName = dnsServer,
                vpnActive = vpnActive,
                proxyHost = proxyHost,
                proxyPort = proxyPort,
                proxyPacUrl = proxyPac,
                systemProxyHost = systemProxyHost
            )
        }

    companion object {
        const val GETPROP_TIMEOUT_MS = 3_000L
    }
}
