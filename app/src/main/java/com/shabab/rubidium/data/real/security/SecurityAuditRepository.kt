package com.shabab.rubidium.data.real.security

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityManager
import androidx.core.graphics.drawable.toBitmap
import com.shabab.rubidium.data.AccessSnapshotRecord
import com.shabab.rubidium.data.AccessSnapshotStore
import com.shabab.rubidium.data.SignatureSnapshotStore
import com.shabab.rubidium.data.computeAccessDiff
import com.shabab.rubidium.data.real.apps.InstallerMapper
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * W7.5 — the real security-audit repository behind the Special access
 * audit and Sideload audit screens. The logic used to live inside the
 * two screens; it is extracted here so the screens only render, the
 * scans are cancellable with progress, and the Home Suggestions (W9.5)
 * can read the same results.
 *
 * Everything runs on IO and is cancellable (leaving a screen cancels
 * its scan). Nothing is invented: a read that Android refuses is
 * reported as Limited, never guessed.
 */
class SecurityAuditRepository(context: Context) {

    private val appContext = context.applicationContext
    private val pm = appContext.packageManager
    private val signatureStore = SignatureSnapshotStore.get(appContext)
    private val accessStore = AccessSnapshotStore.get(appContext)

    private var knownAppsCache: Set<String>? = null
    private var installerTableCache: Map<String, String>? = null

    // -- Special access audit -------------------------------------------------

    suspend fun runSpecialAccessAudit(
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> }
    ): SpecialAccessAuditSnapshot = withContext(Dispatchers.IO) {
        val a11yItems = loadAccessibilityServices()
        val listenerItems = loadNotificationListeners()
        val (adminItems, adminsLimited) = loadDeviceAdmins()
        val defaultApps = loadDefaultApps()
        val gates = loadAppOpsGates(onProgress)

        // Change detection: diff the enabled-grant ids against the snapshot.
        val currentRecord = AccessSnapshotRecord(
            accessibilityIds = a11yItems.map { it.id },
            listenerIds = listenerItems.map { it.id },
            adminIds = adminItems.map { it.id }
        )
        val previousRecord = accessStore.readSnapshot()
        val diff = computeAccessDiff(previousRecord.toSnapshot(), currentRecord.toSnapshot())
        val newPackages = (a11yItems + listenerItems + adminItems)
            .filter { it.id in diff.allNewIds }
            .map { it.packageName }
            .distinct()
        accessStore.compareAndSave(
            currentRecord,
            newPackages = newPackages
        )

        fun markNew(items: List<SpecialAccessAppItem>, newIds: Set<String>) =
            items.map { if (it.id in newIds) it.copy(isNew = true) else it }

        SpecialAccessAuditSnapshot(
            accessibilityServices = markNew(a11yItems, diff.newAccessibilityIds),
            notificationListeners = markNew(listenerItems, diff.newListenerIds),
            deviceAdmins = markNew(adminItems, diff.newAdminIds),
            defaultApps = defaultApps,
            gates = gates,
            isFirstScan = !diff.hadPreviousSnapshot,
            adminsLimited = adminsLimited
        )
    }

    private fun loadAccessibilityServices(): List<SpecialAccessAppItem> {
        val am = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        return am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .orEmpty()
            .mapNotNull { info ->
                val svcInfo = info.resolveInfo?.serviceInfo
                val pkg = svcInfo?.packageName
                    ?: info.id?.substringBefore('/')?.takeIf { it.isNotBlank() }
                if (pkg.isNullOrBlank()) return@mapNotNull null
                val resolved = resolveAppLabelAndIcon(pkg)
                val svcLabel = runCatching { info.resolveInfo?.loadLabel(pm)?.toString() }
                    .getOrNull()?.takeIf { it.isNotBlank() }
                val capabilities = capabilityNames(info.capabilities)
                val canRetrieve = (info.capabilities and
                    AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT) != 0
                val isSystem = isSystemPackage(pkg)
                val knownStore = installerIsKnownStore(pkg)
                SpecialAccessAppItem(
                    id = "a11y_${pkg}_${svcInfo?.name ?: "svc"}",
                    appName = resolved.first,
                    packageName = pkg,
                    detail = buildString {
                        append(svcLabel?.let { "$it · $pkg" } ?: pkg)
                        if (capabilities.isNotEmpty()) {
                            append(" — ")
                            append(capabilities.joinToString(", "))
                        }
                    },
                    risk = classifyAccessRisk(
                        ElevatedAccessKind.ACCESSIBILITY,
                        isSystem = isSystem,
                        canRetrieveWindowContent = canRetrieve,
                        installerIsKnownStore = knownStore
                    ),
                    appIcon = resolved.second,
                    settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                    fallbackIntent = Intent(Settings.ACTION_SETTINGS),
                    isSystem = isSystem,
                    capabilities = capabilities
                )
            }
            .distinctBy { it.id }
    }

    private fun capabilityNames(flags: Int): List<String> {
        val names = mutableListOf<String>()
        if (flags and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT != 0) {
            names += "Read screen content"
        }
        if (flags and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0) {
            names += "Perform gestures"
        }
        if (flags and AccessibilityServiceInfo.CAPABILITY_CAN_CONTROL_MAGNIFICATION != 0) {
            names += "Control magnification"
        }
        if (flags and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS != 0) {
            names += "Filter key events"
        }
        if (flags and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_TOUCH_EXPLORATION != 0) {
            names += "Touch exploration"
        }
        return names
    }

    private fun loadNotificationListeners(): List<SpecialAccessAppItem> {
        val rawListeners = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        return rawListeners.split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { flattened ->
                val comp = ComponentName.unflattenFromString(flattened)
                val pkg = comp?.packageName
                    ?: flattened.substringBefore('/').takeIf { it.isNotBlank() }
                if (pkg.isNullOrBlank()) return@mapNotNull null
                val resolved = resolveAppLabelAndIcon(pkg)
                val isSystem = isSystemPackage(pkg)
                SpecialAccessAppItem(
                    id = "notif_$pkg",
                    appName = resolved.first,
                    packageName = pkg,
                    detail = comp?.shortClassName?.let { "$pkg ($it)" } ?: pkg,
                    risk = classifyAccessRisk(
                        ElevatedAccessKind.NOTIFICATION_LISTENER,
                        isSystem = isSystem,
                        installerIsKnownStore = installerIsKnownStore(pkg)
                    ),
                    appIcon = resolved.second,
                    settingsIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                    fallbackIntent = Intent(Settings.ACTION_SETTINGS),
                    isSystem = isSystem
                )
            }
            .distinctBy { it.packageName }
    }

    private fun loadDeviceAdmins(): Pair<List<SpecialAccessAppItem>, Boolean> {
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminIntent = Intent().setComponent(
            ComponentName(
                "com.android.settings",
                "com.android.settings.Settings\$DeviceAdminSettingsActivity"
            )
        )
        val admins = try {
            dpm?.activeAdmins.orEmpty()
        } catch (e: SecurityException) {
            return emptyList<SpecialAccessAppItem>() to true
        }
        val items = admins.map { comp ->
            val pkg = comp.packageName
            val resolved = resolveAppLabelAndIcon(pkg)
            val isSystem = isSystemPackage(pkg)
            SpecialAccessAppItem(
                id = "admin_${pkg}_${comp.shortClassName}",
                appName = resolved.first,
                packageName = pkg,
                detail = "Device admin · ${comp.shortClassName}",
                risk = classifyAccessRisk(
                    ElevatedAccessKind.DEVICE_ADMIN,
                    isSystem = isSystem
                ),
                appIcon = resolved.second,
                settingsIntent = adminIntent,
                fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS),
                isSystem = isSystem
            )
        }.distinctBy { it.id }
        return items to false
    }

    private fun loadDefaultApps(): List<SpecialAccessAppItem> {
        val defaultSettingsIntent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        val fallback = Intent(Settings.ACTION_SETTINGS)

        val homePkg = runCatching {
            resolveDefaultPackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }.getOrNull()
        val browserPkg = runCatching {
            resolveDefaultPackage(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            )
        }.getOrNull()
        val smsPkg = runCatching { Telephony.Sms.getDefaultSmsPackage(appContext) }.getOrNull()
        val dialerPkg = runCatching {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage ?: resolveDefaultPackage(
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:0"))
            )
        }.getOrNull()
        val keyboardPkg = runCatching {
            Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )?.let { ComponentName.unflattenFromString(it)?.packageName }
        }.getOrNull()
        val assistantPkg = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "assistant")
                ?.let { ComponentName.unflattenFromString(it)?.packageName }
        }.getOrNull()

        val roles = listOf(
            Triple("home", "Home app", homePkg to AuditRiskLevel.LOW),
            Triple("browser", "Browser app", browserPkg to AuditRiskLevel.MEDIUM),
            Triple("sms", "SMS app", smsPkg to AuditRiskLevel.MEDIUM),
            Triple("dialer", "Phone / dialer app", dialerPkg to AuditRiskLevel.LOW),
            Triple("keyboard", "Keyboard app", keyboardPkg to AuditRiskLevel.MEDIUM),
            Triple("assistant", "Assistant app", assistantPkg to AuditRiskLevel.MEDIUM)
        )

        return roles.mapNotNull { (roleKey, roleTitle, pkgAndRisk) ->
            val (pkg, risk) = pkgAndRisk
            val cleanPkg = pkg?.takeIf { it.isNotBlank() && it != "android" }
            val resolved = if (cleanPkg != null) {
                resolveAppLabelAndIcon(cleanPkg)
            } else {
                "Not set (system chooser)" to null
            }
            SpecialAccessAppItem(
                id = "default_$roleKey",
                appName = "$roleTitle: ${resolved.first}",
                packageName = cleanPkg ?: "none",
                detail = cleanPkg ?: "No single default selected",
                risk = risk,
                appIcon = resolved.second,
                settingsIntent = defaultSettingsIntent,
                fallbackIntent = fallback,
                isSystem = cleanPkg?.let { isSystemPackage(it) } ?: true
            )
        }
    }

    private fun resolveDefaultPackage(intent: Intent): String? {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return info?.activityInfo?.packageName
    }

    /**
     * W7.5 — per-app AppOps check for the three special-permission gates.
     * One Binder call per app per op; progress is reported per app so the
     * screen can show "Scanning 42 of 86". A SecurityException (Android
     * refusing the check for other apps) marks all three gates Limited
     * instead of guessing.
     */
    private suspend fun loadAppOpsGates(
        onProgress: (scanned: Int, total: Int) -> Unit
    ): List<SpecialAccessGateItem> {
        val gateDefs = listOf(
            Triple(
                "overlay",
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                "Display over other apps" to
                    "Lets apps draw floating windows over other apps. Malicious overlays can mimic login prompts or intercept taps."
            ),
            Triple(
                "unknown_sources",
                // W7.5 — there is no public OPSTR_REQUEST_INSTALL_PACKAGES
                // constant (verified with javap against android-36); the op
                // string is "android:request_install_packages".
                "android:request_install_packages",
                "Install unknown apps" to
                    "Lets an app download and install APKs outside Google Play. Allow only temporarily for trusted browsers or file managers."
            ),
            Triple(
                "usage_access",
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                "Usage access" to
                    "Lets apps inspect which apps you open, screen time patterns, and background usage metrics."
            )
        )
        val gateIntents = mapOf(
            "overlay" to (Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) to
                Intent(Settings.ACTION_APPLICATION_SETTINGS)),
            "unknown_sources" to (Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES) to
                Intent(Settings.ACTION_SECURITY_SETTINGS)),
            "usage_access" to (Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS) to
                Intent(Settings.ACTION_SECURITY_SETTINGS))
        )
        val gateRisks = mapOf(
            "overlay" to AuditRiskLevel.MEDIUM,
            "unknown_sources" to AuditRiskLevel.HIGH,
            "usage_access" to AuditRiskLevel.MEDIUM
        )

        val userApps = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrNull().orEmpty()
            .mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                if (isSystem) null else pkgInfo.packageName to appInfo.uid
            }

        val granted = mutableMapOf<String, MutableList<String>>()
        gateDefs.forEach { (id, _, _) -> granted[id] = mutableListOf() }
        var limited = false
        val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        if (appOps == null) {
            limited = true
        } else {
            try {
                userApps.forEachIndexed { index, (pkg, uid) ->
                    coroutineContext.ensureActive()
                    val label = resolveAppLabel(pkg)
                    gateDefs.forEach { (id, op, _) ->
                        val mode = runCatching {
                            appOps.unsafeCheckOpNoThrow(op, uid, pkg)
                        }.getOrNull()
                        if (mode == AppOpsManager.MODE_ALLOWED) {
                            granted.getValue(id) += label
                        }
                    }
                    onProgress(index + 1, userApps.size)
                }
            } catch (e: SecurityException) {
                limited = true
            }
        }

        return gateDefs.map { (id, _, titleAndExplanation) ->
            val (title, explanation) = titleAndExplanation
            val (settingsIntent, fallbackIntent) = gateIntents.getValue(id)
            SpecialAccessGateItem(
                id = id,
                title = title,
                explanation = explanation,
                risk = gateRisks.getValue(id),
                settingsIntent = settingsIntent,
                fallbackIntent = fallbackIntent,
                grantedPackages = granted.getValue(id).distinct().sorted(),
                limited = limited
            )
        }
    }

    // -- Sideload audit ---------------------------------------------------------

    suspend fun runSideloadAudit(
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> }
    ): SideloadAuditResult = withContext(Dispatchers.IO) {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_SIGNING_CERTIFICATES)
        }

        val knownApps = loadKnownApps()
        val installerTable = loadInstallerTable()
        val knownAltStores = installerTable.keys
            .filter { it != InstallerClassification.PLAY_STORE_PACKAGE }
            .filter { it !in InstallerClassification.PACKAGE_INSTALLER_PACKAGES }
            .toSet()

        val previousRecord = signatureStore.readSnapshot()
        val rawEntries = mutableListOf<AuditedInstalledApp>()
        val hashesByPackage = LinkedHashMap<String, String>()

        packages.forEachIndexed { index, pkgInfo ->
            coroutineContext.ensureActive()
            val appInfo = pkgInfo.applicationInfo
            if (appInfo != null) {
                val isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSystem =
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val isPureSystem = isSystem && !isUpdatedSystem

                val sha256 = extractPrimaryCertSha256(pkgInfo)
                val historySha256s = extractHistorySha256s(pkgInfo)
                hashesByPackage[pkgInfo.packageName] = sha256
                val previousHash = previousRecord.hashesByPackage[pkgInfo.packageName]
                val changedSinceLast = previousHash != null &&
                    !previousHash.equals(sha256, ignoreCase = true)
                // W7.5 — a changed cert still in the history is a rotation,
                // not a re-sign (see SignatureLineage).
                val isRotation = changedSinceLast &&
                    SignatureLineage.isCertificateRotation(previousHash, historySha256s)

                if (!(isPureSystem && !isDebuggable && !changedSinceLast)) {
                    val installerPkg = runCatching {
                        val info = pm.getInstallSourceInfo(pkgInfo.packageName)
                        info.installingPackageName ?: info.initiatingPackageName
                    }.getOrNull()
                    val origin = InstallerClassification.classifyInstaller(
                        installerPkg,
                        isSystemApp = isPureSystem,
                        knownAltStores = knownAltStores
                    )
                    val appLabel = runCatching {
                        pm.getApplicationLabel(appInfo).toString()
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkgInfo.packageName
                    val appIcon = runCatching {
                        pm.getApplicationIcon(appInfo).toBitmap(width = 72, height = 72)
                    }.getOrNull()

                    rawEntries += AuditedInstalledApp(
                        packageName = pkgInfo.packageName,
                        appName = appLabel,
                        origin = origin,
                        installerPackage = installerPkg,
                        installerLabel = InstallerMapper.mapInstaller(installerPkg, installerTable),
                        isDebuggable = isDebuggable,
                        signatureSha256 = sha256,
                        signatureChangedSinceLastScan = changedSinceLast,
                        appIcon = appIcon,
                        versionName = pkgInfo.versionName ?: "—",
                        isSystem = isPureSystem,
                        signatureChangedIsRotation = isRotation,
                        knownAppOutsideStore = InstallerClassification.isKnownAppOutsideStore(
                            pkgInfo.packageName,
                            origin,
                            knownApps
                        )
                    )
                }
            }
            onProgress(index + 1, packages.size)
        }

        val diffResult = signatureStore.compareAndSave(hashesByPackage)
        val sorted = rawEntries.sortedWith(
            compareByDescending<AuditedInstalledApp> { it.hasModHint }
                .thenByDescending { it.signatureChangedSinceLastScan }
                .thenByDescending { it.isDebuggable }
                .thenBy { it.appName.lowercase(Locale.US) }
        )

        SideloadAuditResult(
            apps = sorted,
            changedPackages = diffResult.changedPackages,
            hadPreviousSnapshot = diffResult.hadPreviousSnapshot,
            previousScanAtMillis = diffResult.previousScanAtMillis,
            scanTimestampMs = System.currentTimeMillis()
        )
    }

    /** First signer (or the history's first entry for single-signer apps). */
    fun extractPrimaryCertSha256(pkgInfo: PackageInfo): String {
        val signingInfo = pkgInfo.signingInfo ?: return "Unavailable"
        val signatures = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }
        val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return "Unavailable"
        return sha256Hex(certBytes)
    }

    /** All certificates in the signing history (the key-rotation lineage). */
    fun extractHistorySha256s(pkgInfo: PackageInfo): List<String> {
        val signingInfo = pkgInfo.signingInfo ?: return emptyList()
        val history = signingInfo.signingCertificateHistory ?: return emptyList()
        return history.mapNotNull { sig ->
            runCatching { sha256Hex(sig.toByteArray()) }.getOrNull()
        }.distinct()
    }

    private fun sha256Hex(certBytes: ByteArray): String {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.joinToString(":") { byte -> String.format(Locale.US, "%02X", byte) }
        }.getOrDefault("Unavailable")
    }

    // -- Home Suggestions (W9.5) ------------------------------------------------

    suspend fun getHomeSuggestionInputs(): SecurityHomeInputs = withContext(Dispatchers.IO) {
        val newGrants = runCatching { accessStore.readSnapshot().lastNewPackages }
            .getOrNull().orEmpty()

        val sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        val recentSideloads = runCatching {
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
            packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                if (isSystem) return@mapNotNull null
                if (pkgInfo.firstInstallTime < sevenDaysAgo) return@mapNotNull null
                val installerPkg = runCatching {
                    pm.getInstallSourceInfo(pkgInfo.packageName).installingPackageName
                }.getOrNull()
                if (installerPkg == InstallerClassification.PLAY_STORE_PACKAGE) {
                    null
                } else {
                    pkgInfo.packageName
                }
            }
        }.getOrNull().orEmpty()

        SecurityHomeInputs(
            newAccessGrants = newGrants,
            recentSideloads = recentSideloads
        )
    }

    // -- CSV + asset loaders -----------------------------------------------------

    fun buildSideloadCsv(apps: List<AuditedInstalledApp>): String =
        SideloadCsv.buildCsv(apps)

    suspend fun loadKnownApps(): Set<String> {
        knownAppsCache?.let { return it }
        val parsed = runCatching {
            val text = appContext.assets.open("known_apps.json")
                .bufferedReader().use { it.readText() }
            val obj = JSONObject(text)
            val arr = obj.optJSONArray("apps") ?: return@runCatching emptySet<String>()
            val out = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val pkg = entry.optString("package", "")
                // The certificate field is intentionally left empty in the
                // asset — no certs are baked in, so that check is skipped.
                if (pkg.isNotBlank()) out += pkg
            }
            out
        }.getOrNull().orEmpty()
        knownAppsCache = parsed
        return parsed
    }

    fun loadInstallerTable(): Map<String, String> {
        installerTableCache?.let { return it }
        val parsed = runCatching {
            val text = appContext.assets.open("installers.json")
                .bufferedReader().use { it.readText() }
            InstallerMapper.parseTable(text)
        }.getOrNull().orEmpty()
        val table = if (parsed.isEmpty()) InstallerMapper.BUILTIN_TABLE else parsed
        installerTableCache = table
        return table
    }

    // -- Shared helpers ---------------------------------------------------------

    private fun resolveAppLabel(packageName: String): String {
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()
        return appInfo?.let {
            runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
        }?.takeIf { it.isNotBlank() } ?: packageName
    }

    private fun resolveAppLabelAndIcon(packageName: String): Pair<String, Bitmap?> {
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()

        val label = appInfo?.let {
            runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
        }?.takeIf { it.isNotBlank() } ?: packageName

        val iconBitmap = runCatching {
            val drawable = if (appInfo != null) {
                pm.getApplicationIcon(appInfo)
            } else {
                pm.getApplicationIcon(packageName)
            }
            drawable.toBitmap(width = 72, height = 72)
        }.getOrNull()

        return label to iconBitmap
    }

    private fun isSystemPackage(packageName: String): Boolean {
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull() ?: return false
        return (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
    }

    private fun installerIsKnownStore(packageName: String): Boolean {
        val installerPkg = runCatching {
            pm.getInstallSourceInfo(packageName).installingPackageName
        }.getOrNull() ?: return false
        if (installerPkg == InstallerClassification.PLAY_STORE_PACKAGE) return true
        return installerPkg in loadInstallerTable().keys
    }
}
