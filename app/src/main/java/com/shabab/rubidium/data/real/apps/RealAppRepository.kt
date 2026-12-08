package com.shabab.rubidium.data.real.apps

import android.app.AppOpsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.content.FileProvider
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.AppBackupRecord
import com.shabab.rubidium.data.model.AppComponentEntry
import com.shabab.rubidium.data.model.AppComponentsInfo
import com.shabab.rubidium.data.model.AppPermissionEntry
import com.shabab.rubidium.data.model.AppPermissionRisk
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppSigningInfo
import com.shabab.rubidium.data.model.AppUndoToken
import com.shabab.rubidium.data.model.ApkSharePreparation
import com.shabab.rubidium.data.model.AutoBackupSchedule
import com.shabab.rubidium.data.model.BackupDestination
import com.shabab.rubidium.data.model.BackupDestinationState
import com.shabab.rubidium.data.model.BackupProgressState
import com.shabab.rubidium.data.model.BackupUndoToken
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.real.apps.backup.BackupWorker
import com.shabab.rubidium.data.real.apps.backup.RealBackupRepository
import com.shabab.rubidium.data.real.usage.UsageEnricher
import com.shabab.rubidium.data.real.work.WorkScheduler
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * W7.1 — real apps list.
 *
 * Loads installed packages from PackageManager on IO, in chunks of 50,
 * emitting progressively (skeleton → rows). A package broadcast receiver
 * patches single packages on install / remove / replace / change while the
 * Apps tab is visible, so the list updates live without a full reload.
 *
 * Honesty rules:
 * - Without usage access, sizes are APK-only (data/cache are 0) and
 *   lastUsed is 0 — the UI says so instead of inventing numbers.
 * - Battery/data fields stay 0 until W7.3 fills them from UsageStats /
 *   NetworkStats; the battery SegBar is hidden until then.
 * - Signing / permissions / components / libraries are loaded on demand
 *   by getAppDetail (W7.2): the list load stays fast, and opening a
 *   detail screen patches the record in place.
 * - Uninstall, cache-clear and permission-toggle cannot be done by a
 *   normal app — those methods fail with a plain-language reason instead
 *   of pretending (W7.4 wires the system uninstall dialog; W11.3 owns
 *   grant/revoke via Shizuku).
 * - Backup/restore is real since W10.2 ([RealBackupRepository]:
 *   APK + splits to a SAF folder or plain path, Room index,
 *   manifest re-scan, restore pre-checks, auto-backup worker).
 */
class RealAppRepository(
    context: Context,
    private val fake: FakeAppRepository = FakeAppRepository(),
    database: RubidiumDatabase? = null
) : AppRepository {

    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * W10.2 — the real backup engine. Null only when the repository
     * was built without a database (unit-test construction); the
     * container always passes it, and the backup methods fall back to
     * the Fake when it is null instead of crashing.
     */
    private val backupRepository: RealBackupRepository? =
        database?.let { RealBackupRepository(appContext, it) }

    private val appsState =
        MutableStateFlow<ResourceState<List<AppRecord>>>(ResourceState.Loading)
    private val usageAccessState = MutableStateFlow(false)

    private var appsCache: List<AppRecord> = emptyList()
    private var loadJob: Job? = null

    /** W7.2 — packages whose detail record is already loaded. */
    private val detailLoadedPackages = mutableSetOf<String>()

    /** W7.3 — usage-data enrichment (UsageStats / NetworkStats / StorageStats). */
    private val usageEnricher = UsageEnricher(appContext, pm)
    private var enrichJob: Job? = null
    private var lastUsageEnrichMs: Long = 0L
    /** W7.3 — packages the background loop already enriched (storage + series + permissions). */
    private val detailEnrichedPackages = mutableSetOf<String>()

    private val iconCache = AppIconCache<Bitmap>(sizeOf = { it.byteCount.toLong() })

    private val installerTable: Map<String, String> by lazy {
        val asset = runCatching {
            appContext.assets.open("installers.json").bufferedReader().use { it.readText() }
        }.getOrNull()
        val parsed = asset?.let { InstallerMapper.parseTable(it) }.orEmpty()
        InstallerMapper.BUILTIN_TABLE + parsed
    }

    // -- Live package updates -------------------------------------------------

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val pkg = intent.data?.schemeSpecificPart ?: return
            when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REPLACED,
                Intent.ACTION_PACKAGE_CHANGED -> repoScope.launch { refreshPackage(pkg) }
                Intent.ACTION_PACKAGE_REMOVED -> {
                    if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                    removePackage(pkg)
                }
            }
        }
    }

    private var receiverRefCount = 0

    @Synchronized
    private fun acquirePackageReceiver() {
        if (receiverRefCount++ > 0) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(packageReceiver, filter)
            }
        }.onFailure { Log.w(TAG, "Package receiver register failed", it) }
    }

    @Synchronized
    private fun releasePackageReceiver() {
        if (--receiverRefCount > 0) return
        receiverRefCount = 0
        runCatching { appContext.unregisterReceiver(packageReceiver) }
    }

    // -- List loading ----------------------------------------------------------

    override fun observeApps(): Flow<ResourceState<List<AppRecord>>> =
        appsState
            .onStart {
                ensureLoaded()
                acquirePackageReceiver()
                refreshUsageAccess()
                // W7.4 — drop share-cache APKs older than 1 h (once per process).
                maybeCleanShareCache()
                // W7.3 — the list may already be cached (e.g. usage access
                // was just granted); re-run enrichment without a full reload.
                if (appsCache.isNotEmpty()) {
                    repoScope.launch {
                        maybeEnrichUsage()
                        launchDetailEnrichment()
                    }
                }
            }
            .onCompletion { releasePackageReceiver() }

    override fun observeUsageAccessGranted(): Flow<Boolean> = usageAccessState.asStateFlow()

    private fun ensureLoaded() {
        if (appsCache.isNotEmpty() || loadJob?.isActive == true) return
        loadJob = repoScope.launch { loadAll() }
    }

    private suspend fun loadAll() {
        val startMs = SystemClock.elapsedRealtime()
        appsState.value = ResourceState.Loading
        val packages = withContext(Dispatchers.IO) { loadInstalledPackages() }
        appsCache = emptyList()
        for (chunk in AppFilters.chunked(packages, CHUNK_SIZE)) {
            val mapped = withContext(Dispatchers.IO) {
                chunk.mapNotNull { pkg -> runCatching { toAppRecord(pkg) }.getOrNull() }
            }
            appsCache = appsCache + mapped
            appsState.value = ResourceState.Success(appsCache.toList())
        }
        Log.i(
            TAG,
            "Loaded ${appsCache.size}/${packages.size} apps in " +
                "${SystemClock.elapsedRealtime() - startMs} ms"
        )
        // W7.3 — batch usage enrichment (fast, one query per source), then
        // the chunked per-package loop (storage + series + permissions).
        maybeEnrichUsage()
        launchDetailEnrichment()
    }

    private fun loadInstalledPackages(): List<PackageInfo> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
    }.getOrDefault(emptyList())

    private fun getPackageInfoCompat(packageName: String): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
    }.getOrNull()

    private suspend fun refreshPackage(packageName: String) {
        // W7.2 — a package whose detail was already loaded keeps it after a
        // replace; otherwise the cheap list record is enough.
        val withDetail = packageName in detailLoadedPackages
        val info = withContext(Dispatchers.IO) {
            if (withDetail) getPackageInfoDetail(packageName) else getPackageInfoCompat(packageName)
        }
        if (info == null) {
            removePackage(packageName)
            return
        }
        val record = withContext(Dispatchers.IO) {
            runCatching { toAppRecord(info, withDetail) }.getOrNull()
        } ?: return
        patchCache(record)
    }

    private fun removePackage(packageName: String) {
        if (appsCache.none { it.packageName == packageName }) return
        iconCache.remove(packageName)
        detailLoadedPackages.remove(packageName)
        detailEnrichedPackages.remove(packageName)
        appsCache = appsCache.filterNot { it.packageName == packageName }
        appsState.value = ResourceState.Success(appsCache.toList())
    }

    // -- Usage enrichment (W7.3) ------------------------------------------------

    /**
     * Batch usage enrichment (battery shares, last-used, today's data).
     * Runs after the list loads and whenever the Apps tab is (re)opened
     * with usage access on; guarded by a 2-minute cache so reopening the
     * tab does not re-query the OS every time.
     */
    private suspend fun maybeEnrichUsage() {
        refreshUsageAccess()
        if (!usageAccessState.value) return
        val now = System.currentTimeMillis()
        if (now - lastUsageEnrichMs < USAGE_CACHE_MS) return
        val enriched = runCatching { usageEnricher.enrichUsage(appsCache) }.getOrNull()
            ?: return
        lastUsageEnrichMs = now
        appsCache = enriched
        appsState.value = ResourceState.Success(appsCache.toList())
    }

    /**
     * Chunked per-package loop (storage sizes + 30-day network series +
     * permissions). Skips packages already enriched; cancellable per
     * chunk; cancelled on refresh. Patches the list progressively so the
     * leaderboards, Analyzer and detail tabs fill in over a few seconds
     * instead of blocking first rows.
     */
    private fun launchDetailEnrichment() {
        enrichJob?.cancel()
        enrichJob = repoScope.launch {
            try {
                for (chunk in AppFilters.chunked(appsCache, CHUNK_SIZE)) {
                    ensureActive()
                    val pending = chunk.filterNot { it.packageName in detailEnrichedPackages }
                    if (pending.isEmpty()) continue
                    val enriched = withContext(Dispatchers.IO) {
                        pending.mapNotNull { record ->
                            runCatching { enrichPackageDetails(record) }.getOrNull()
                        }
                    }
                    for (record in enriched) {
                        detailEnrichedPackages += record.packageName
                        patchCache(record)
                    }
                }
                Log.i(TAG, "Detail enrichment done (${detailEnrichedPackages.size} apps)")
            } catch (e: CancellationException) {
                Log.i(TAG, "Detail enrichment cancelled")
                throw e
            }
        }
    }

    /**
     * One package's storage + network series + permissions. Storage and
     * series come from the usage enricher; permissions from a
     * GET_PERMISSIONS-only PackageInfo load (cheap — no zip scan, no
     * certificate parsing, unlike the full detail load).
     */
    private suspend fun enrichPackageDetails(record: AppRecord): AppRecord {
        val storage = usageEnricher.storageFor(record.packageName)
        val uid = runCatching { pm.getApplicationInfo(record.packageName, 0).uid }
            .getOrDefault(0)
        val (wifi30, mobile30) = if (uid != 0) {
            usageEnricher.networkSeriesFor(record.packageName, uid)
        } else {
            emptyList<Float>() to emptyList<Float>()
        }
        val perms = loadPermissionsForPackage(record.packageName)
        return record.copy(
            dataSizeBytes = storage?.dataBytes ?: record.dataSizeBytes,
            cacheSizeBytes = storage?.cacheBytes ?: record.cacheSizeBytes,
            wifi30dMb = wifi30.ifEmpty { record.wifi30dMb },
            mobile30dMb = mobile30.ifEmpty { record.mobile30dMb },
            permissions = perms.ifEmpty { record.permissions }
        )
    }

    private fun loadPermissionsForPackage(packageName: String): List<AppPermissionEntry> {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            }
        }.getOrNull() ?: return emptyList()
        return loadPermissions(info)
    }

    override fun observeMobileDataLimited(): Flow<Boolean> = usageEnricher.mobileDataLimited

    /** Replace one record in the cache and re-emit the list. */
    private fun patchCache(record: AppRecord) {
        val existing = appsCache.indexOfFirst { it.packageName == record.packageName }
        appsCache = if (existing >= 0) {
            appsCache.toMutableList().also { it[existing] = record }
        } else {
            appsCache + record
        }
        appsState.value = ResourceState.Success(appsCache.toList())
    }

    // -- Detail load (W7.2) -----------------------------------------------------

    /**
     * Full detail record for one package. Loads PackageInfo with the detail
     * flags (permissions, components, signing certificates), fills the
     * signing / permissions / components / native-library fields, and
     * patches the list state so the detail screen (which reads the list)
     * updates. Usage/storage fields come from the cached list record so a
     * W7.3 enrichment is never lost.
     */
    override fun getAppDetail(packageName: String): Flow<ResourceState<AppRecord>> = flow {
        emit(ResourceState.Loading)
        val base = appsCache.firstOrNull { it.packageName == packageName }
        val info = withContext(Dispatchers.IO) { getPackageInfoDetail(packageName) }
        if (info == null) {
            emit(ResourceState.Error("Package not found or removed"))
            return@flow
        }
        val detail = withContext(Dispatchers.IO) {
            runCatching { toAppRecord(info, withDetail = true) }.getOrNull()
        }
        if (detail == null) {
            emit(ResourceState.Error("Could not read package details"))
            return@flow
        }
        // W7.3 — the Storage/Data tabs need this package's storage sizes +
        // 30-day series now, not when the background loop reaches it.
        val withUsage = withContext(Dispatchers.IO) {
            runCatching { enrichPackageDetails(detail) }.getOrDefault(detail)
        }
        val merged = base?.let { mergeUsageFields(withUsage, it) } ?: withUsage
        detailLoadedPackages += packageName
        detailEnrichedPackages += packageName
        patchCache(merged)
        emit(ResourceState.Success(merged))
    }

    private fun getPackageInfoDetail(packageName: String): PackageInfo? = runCatching {
        val flags = DETAIL_FLAGS_INT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                0
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
    }.getOrNull()

    /**
     * Keep the W7.3 batch usage fields from the list record on a detail
     * load (the detail load does not recompute them). Storage sizes and
     * network series prefer the detail's fresh per-package read and fall
     * back to the list record when that read came back empty.
     */
    private fun mergeUsageFields(detail: AppRecord, base: AppRecord): AppRecord = detail.copy(
        lastUsedMillis = base.lastUsedMillis,
        dataSizeBytes = if (detail.dataSizeBytes > 0L) detail.dataSizeBytes else base.dataSizeBytes,
        cacheSizeBytes = if (detail.cacheSizeBytes > 0L) detail.cacheSizeBytes else base.cacheSizeBytes,
        batteryPercentToday = base.batteryPercentToday,
        battery7d = base.battery7d,
        battery30d = base.battery30d,
        batteryForegroundFraction = base.batteryForegroundFraction,
        foregroundMsToday = base.foregroundMsToday,
        foregroundServiceMsToday = base.foregroundServiceMsToday,
        wifiMbToday = base.wifiMbToday,
        mobileMbToday = base.mobileMbToday,
        wifi30dMb = if (detail.wifi30dMb.isNotEmpty()) detail.wifi30dMb else base.wifi30dMb,
        mobile30dMb = if (detail.mobile30dMb.isNotEmpty()) detail.mobile30dMb else base.mobile30dMb,
        dailyDataRank = base.dailyDataRank
    )

    /**
     * Real permissions: requested names + granted flags from PackageInfo,
     * risk/group from the OS protection level via PermissionClassifier.
     * A permission Android no longer knows about falls back to LOW / Other
     * instead of vanishing from the list.
     */
    private fun loadPermissions(pkgInfo: PackageInfo): List<AppPermissionEntry> {
        val names = pkgInfo.requestedPermissions ?: return emptyList()
        val flags = pkgInfo.requestedPermissionsFlags ?: IntArray(names.size)
        return names.mapIndexed { idx, name ->
            val granted = idx < flags.size &&
                (flags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            val info = runCatching {
                @Suppress("DEPRECATION")
                pm.getPermissionInfo(name, 0)
            }.getOrNull()
            if (info == null) {
                AppPermissionEntry(
                    id = name,
                    group = "Other",
                    name = name,
                    risk = AppPermissionRisk.LOW,
                    granted = granted
                )
            } else {
                PermissionClassifier.classify(name, info.protectionLevel, info.group, granted)
            }
        }.sortedWith(compareBy({ it.group }, { it.name }))
    }

    /** Real components from PackageInfo. minSdk is 31, so `exported` is the
     * explicit manifest value (Android 12+ requires it on components with
     * intent filters). */
    private fun loadComponents(pkgInfo: PackageInfo): AppComponentsInfo = AppComponentsInfo(
        activities = pkgInfo.activities
            ?.map { AppComponentEntry(it.name, it.exported) }.orEmpty(),
        services = pkgInfo.services
            ?.map { AppComponentEntry(it.name, it.exported) }.orEmpty(),
        receivers = pkgInfo.receivers
            ?.map { AppComponentEntry(it.name, it.exported) }.orEmpty(),
        providers = pkgInfo.providers
            ?.map { AppComponentEntry(it.name, it.exported) }.orEmpty()
    )

    /**
     * Real signing info: the first APK-contents signer certificate
     * (SigningInfo, API 28+; legacy signatures array below that) plus the
     * scheme flags parsed from the APK itself. When the certificate cannot
     * be parsed the schemes still report — an APK can be signed without a
     * certificate Android can decode here.
     */
    private fun loadSigning(pkgInfo: PackageInfo): AppSigningInfo {
        val apkPath = pkgInfo.applicationInfo?.sourceDir ?: ""
        val schemes = ApkSignatureSchemes.schemeFlags(
            ApkSignatureSchemes.detectSchemes(apkPath)
        )
        val certBytes = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            }
        }.getOrNull()
        val cert = certBytes?.let { CertificateInfo.parseX509Certificate(it) }
            ?: return AppSigningInfo(schemes, "", "", "", "", "", "", "")
        val d = CertificateInfo.details(cert)
        return AppSigningInfo(
            schemes,
            d.algorithm,
            d.subject,
            d.issuer,
            d.validFrom,
            d.validTo,
            d.sha256Fingerprint,
            d.sha1Fingerprint
        )
    }

    /** Real native ABIs + bundled .so files, scanned from base + split APKs. */
    private fun loadNativeLibraries(pkgInfo: PackageInfo): Pair<List<String>, List<String>> {
        val appInfo = pkgInfo.applicationInfo ?: return emptyList<String>() to emptyList<String>()
        val paths = listOfNotNull(appInfo.sourceDir) + (appInfo.splitSourceDirs?.toList().orEmpty())
        val scan = ApkSignatureSchemes.scanNativeLibraries(paths)
        return scan.abis to scan.libraries
    }

    private fun toAppRecord(pkgInfo: PackageInfo, withDetail: Boolean = false): AppRecord {
        val appInfo: ApplicationInfo = pkgInfo.applicationInfo ?: return dummyRecord(pkgInfo)
        val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkgInfo.packageName)
        val installer = runCatching {
            pm.getInstallSourceInfo(pkgInfo.packageName).installingPackageName
        }.getOrNull()
        val now = System.currentTimeMillis()
        val latest = maxOf(pkgInfo.firstInstallTime, pkgInfo.lastUpdateTime)
        // W7.2 — the detail load fills these; the list load leaves them
        // empty so opening Apps stays fast.
        val permissions = if (withDetail) loadPermissions(pkgInfo) else emptyList()
        val signing = if (withDetail) {
            loadSigning(pkgInfo)
        } else {
            AppSigningInfo(emptyList(), "", "", "", "", "", "", "")
        }
        val components = if (withDetail) {
            loadComponents(pkgInfo)
        } else {
            AppComponentsInfo(emptyList(), emptyList(), emptyList(), emptyList())
        }
        val (nativeAbis, nativeLibraries) = if (withDetail) {
            loadNativeLibraries(pkgInfo)
        } else {
            emptyList<String>() to emptyList<String>()
        }
        return AppRecord(
            packageName = pkgInfo.packageName,
            name = label,
            versionName = pkgInfo.versionName ?: "—",
            versionCode = pkgInfo.longVersionCode.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0,
            isRecentlyUpdated = latest > 0L && now - latest <= AppFilters.RECENT_WINDOW_MS,
            installedMillis = pkgInfo.firstInstallTime,
            updatedMillis = pkgInfo.lastUpdateTime,
            lastUsedMillis = 0L, // W7.3 — UsageStats
            apkSizeBytes = apkSizeBytes(pkgInfo),
            dataSizeBytes = 0L, // W7.3 — StorageStatsManager
            cacheSizeBytes = 0L, // W7.3 — StorageStatsManager
            batteryPercentToday = 0f, // W7.3 — UsageStats estimate
            battery7d = emptyList(),
            batteryForegroundFraction = 0f,
            wifiMbToday = 0f, // W7.3 — NetworkStatsManager
            mobileMbToday = 0f, // W7.3
            wifi30dMb = emptyList(),
            mobile30dMb = emptyList(),
            dailyDataRank = 0,
            permissions = permissions,
            hueIndex = abs(pkgInfo.packageName.hashCode()) % 6,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            installerSource = InstallerMapper.mapInstaller(installer, installerTable),
            apkPath = appInfo.sourceDir ?: "",
            isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            signing = signing,
            components = components,
            nativeAbis = nativeAbis,
            nativeLibraries = nativeLibraries,
            splitCount = appInfo.splitSourceDirs?.size ?: 0
        )
    }

    /** Last-resort record when an app has no ApplicationInfo (never expected). */
    private fun dummyRecord(pkgInfo: PackageInfo): AppRecord = AppRecord(
        packageName = pkgInfo.packageName,
        name = pkgInfo.packageName,
        versionName = pkgInfo.versionName ?: "—",
        versionCode = pkgInfo.longVersionCode.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        isSystem = false,
        isRecentlyUpdated = false,
        installedMillis = pkgInfo.firstInstallTime,
        updatedMillis = pkgInfo.lastUpdateTime,
        lastUsedMillis = 0L,
        apkSizeBytes = 0L,
        dataSizeBytes = 0L,
        cacheSizeBytes = 0L,
        batteryPercentToday = 0f,
        battery7d = emptyList(),
        batteryForegroundFraction = 0f,
        wifiMbToday = 0f,
        mobileMbToday = 0f,
        wifi30dMb = emptyList(),
        mobile30dMb = emptyList(),
        dailyDataRank = 0,
        permissions = emptyList(),
        hueIndex = 0,
        minSdk = 0,
        targetSdk = 0,
        installerSource = InstallerMapper.UNKNOWN_INSTALLER_LABEL,
        apkPath = "",
        isDebuggable = false,
        signing = AppSigningInfo(emptyList(), "", "", "", "", "", "", ""),
        components = AppComponentsInfo(emptyList(), emptyList(), emptyList(), emptyList()),
        nativeAbis = emptyList(),
        nativeLibraries = emptyList()
    )

    private fun apkSizeBytes(pkgInfo: PackageInfo): Long {
        val appInfo = pkgInfo.applicationInfo ?: return 0L
        var total = 0L
        val dirs = listOfNotNull(appInfo.sourceDir) + (appInfo.splitSourceDirs?.toList().orEmpty())
        for (dir in dirs) {
            total += runCatching { File(dir).length() }.getOrDefault(0L)
        }
        return total
    }

    // -- Usage access ----------------------------------------------------------

    private fun refreshUsageAccess() {
        val mode = runCatching {
            val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                appContext.packageName
            )
        }.getOrNull()
        usageAccessState.value = mode == AppOpsManager.MODE_ALLOWED
    }

    override suspend fun setUsageAccessGranted(granted: Boolean) {
        // Source of truth is AppOps, not the caller's claim: re-check.
        refreshUsageAccess()
    }

    // -- Icons (lazy, per visible row) -----------------------------------------

    override suspend fun getAppIcon(packageName: String): Bitmap? = withContext(Dispatchers.IO) {
        iconCache.get(packageName)?.let { return@withContext it }
        val bitmap = runCatching {
            val drawable = pm.getApplicationIcon(packageName)
            val raw = (drawable as? BitmapDrawable)?.bitmap
                ?: Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888).also { bmp ->
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, ICON_PX, ICON_PX)
                    drawable.draw(canvas)
                }
            if (raw.width == ICON_PX && raw.height == ICON_PX) raw
            else Bitmap.createScaledBitmap(raw, ICON_PX, ICON_PX, true)
        }.getOrNull() ?: return@withContext null
        iconCache.put(packageName, bitmap)
        bitmap
    }

    // -- Actions ----------------------------------------------------------------

    override suspend fun launchApp(packageName: String): Result<String> {
        if (packageName == appContext.packageName) {
            return Result.failure(IllegalStateException("Rubidium can't launch itself"))
        }
        val app = appsCache.firstOrNull { it.packageName == packageName }
        val intent = runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return Result.failure(IllegalStateException("This app has no launcher screen"))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(intent)
            "Launched ${app?.name ?: packageName}"
        }
    }

    override fun usesSystemUninstallDialog(): Boolean = true

    override fun canLaunch(packageName: String): Boolean {
        if (packageName == appContext.packageName) return false
        return runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull() != null
    }

    /**
     * W7.4 — the system dialog (ACTION_DELETE + EXTRA_RETURN_RESULT,
     * driven from the UI) is the uninstall path for real apps; the
     * package receiver removes the row when Android confirms. This
     * stays as the contract fallback and fails honestly instead of
     * removing a row while the app is still installed.
     */
    override suspend fun uninstallApps(packageNames: Set<String>): Result<AppUndoToken> {
        if (packageNames.isEmpty()) {
            return Result.failure(IllegalArgumentException("No apps selected"))
        }
        val targets = appsCache.filter { it.packageName in packageNames }
        val userTargets = targets.filterNot { it.isSystem }
        if (userTargets.isEmpty()) {
            return Result.failure(
                IllegalStateException("System apps are protected and cannot be uninstalled")
            )
        }
        return Result.failure(
            UnsupportedOperationException("Uninstall uses the system dialog — not wired yet")
        )
    }

    /**
     * W7.4 — copy each base APK to cacheDir/share/<label>_<version>.apk
     * and expose it via FileProvider (${applicationId}.fileprovider).
     * Split apps share only the base APK; the UI warns about that first.
     * Progress is reported only for files over 50 MB.
     */
    override suspend fun prepareApkShare(
        packageNames: Set<String>,
        onProgress: (label: String, fraction: Float) -> Unit
    ): Result<ApkSharePreparation> = withContext(Dispatchers.IO) {
        runCatching {
            if (packageNames.isEmpty()) {
                throw IllegalArgumentException("No apps selected")
            }
            val shareDir = File(appContext.cacheDir, SHARE_CACHE_DIR).apply { mkdirs() }
            val uris = mutableListOf<Uri>()
            val names = mutableListOf<String>()
            for (pkg in packageNames) {
                val app = appsCache.firstOrNull { it.packageName == pkg }
                    ?: throw IllegalStateException("App not found: $pkg")
                val source = File(app.apkPath)
                if (!source.isFile || !source.canRead()) {
                    throw IllegalStateException("${app.name} APK is not readable")
                }
                val fileName = ApkShareName.shareFileName(app.name, app.versionName)
                val dest = uniqueShareFile(shareDir, fileName, source.length())
                copyApkWithProgress(source, dest) { fraction ->
                    if (source.length() > SHARE_PROGRESS_THRESHOLD_BYTES) {
                        onProgress(app.name, fraction)
                    }
                }
                uris += FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    dest
                )
                names += dest.name
            }
            ApkSharePreparation(uris, names)
        }
    }

    /** Same label+version twice (rare) gets a _2, _3 suffix instead of overwriting. */
    private fun uniqueShareFile(shareDir: File, fileName: String, sourceLength: Long): File {
        val base = fileName.removeSuffix(".apk")
        var candidate = File(shareDir, fileName)
        var n = 2
        while (candidate.exists() && candidate.length() != sourceLength) {
            candidate = File(shareDir, "${base}_$n.apk")
            n++
        }
        return candidate
    }

    private fun copyApkWithProgress(
        source: File,
        dest: File,
        onProgress: (fraction: Float) -> Unit
    ) {
        val total = source.length().coerceAtLeast(1L)
        var copied = 0L
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        FileInputStream(source).use { input ->
            FileOutputStream(dest).use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                }
                output.fd.sync()
            }
        }
    }

    /** W7.4 — once per process, delete share-cache APKs older than 1 h. */
    private var shareCacheCleaned = false

    private fun maybeCleanShareCache() {
        if (shareCacheCleaned) return
        shareCacheCleaned = true
        runCatching {
            val shareDir = File(appContext.cacheDir, SHARE_CACHE_DIR)
            if (!shareDir.isDirectory) return
            val cutoff = System.currentTimeMillis() - SHARE_CACHE_MAX_AGE_MS
            shareDir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }.onFailure { Log.w(TAG, "Share cache cleanup failed", it) }
    }

    override suspend fun undoUninstall(token: AppUndoToken): Result<Unit> =
        Result.failure(
            IllegalStateException("An uninstalled app can't be restored from here")
        )

    override suspend fun clearAppCache(packageName: String): Result<Long> =
        Result.failure(
            IllegalStateException(
                "Android won't let apps clear another app's cache — open App info to clear it there"
            )
        )

    override suspend fun togglePermission(packageName: String, permissionId: String): Result<Boolean> =
        Result.failure(
            IllegalStateException(
                "Android doesn't let apps change another app's permissions"
            )
        )

    // -- Backup / restore: real since W10.2 ------------------------------------

    override fun observeBackups(): Flow<ResourceState<List<AppBackupRecord>>> =
        backupRepository?.observeBackups() ?: fake.observeBackups()

    override fun observeAutoBackupSchedule(): Flow<AutoBackupSchedule> =
        backupRepository?.observeSchedule() ?: fake.observeAutoBackupSchedule()

    override fun observeBackupDestination(): Flow<BackupDestinationState> =
        backupRepository?.observeDestination()
            ?: kotlinx.coroutines.flow.flowOf(BackupDestinationState())

    override suspend fun setBackupFolder(folderUri: String, folderName: String): Result<String> =
        backupRepository?.setBackupFolder(folderUri, folderName)
            ?: Result.failure(
                UnsupportedOperationException("Backup folder is not available here")
            )

    override suspend fun validateBackupDestination(): Result<String> =
        backupRepository?.validateDestination()
            ?: Result.failure(
                UnsupportedOperationException("Backup folder is not available here")
            )

    override suspend fun rescanBackups() {
        backupRepository?.rescanBackups()
    }

    override suspend fun prepareBackupShare(backupId: String): Result<ApkSharePreparation> =
        backupRepository?.prepareBackupShare(backupId)
            ?: Result.failure(
                UnsupportedOperationException("Backup sharing is not available here")
            )

    /**
     * W10.2 — manual backup runs in the foreground [BackupWorker]
     * (dataSync); this flow observes its WorkInfo and maps it to
     * [BackupProgressState]. Cancelling the collection (the UI's
     * Cancel button) cancels the WorkManager work, and the engine
     * deletes the partial folder of the app in progress. The final
     * emission's [BackupProgressState.succeeded] counts verified apps
     * only — that is the number the "N apps safe" copy shows.
     */
    override fun runBackup(
        packageNames: Set<String>,
        includeSplits: Boolean,
        destination: BackupDestination,
        stepDelayMs: Long
    ): Flow<BackupProgressState> {
        val repo = backupRepository ?: return fake.runBackup(
            packageNames, includeSplits, destination, stepDelayMs
        )
        return flow {
            val workManager = WorkManager.getInstance(appContext)
            val request = OneTimeWorkRequestBuilder<BackupWorker>()
                .setInputData(
                    workDataOf(
                        BackupWorker.KEY_PACKAGES to packageNames.toTypedArray(),
                        BackupWorker.KEY_INCLUDE_SPLITS to includeSplits
                    )
                )
                .build()
            val workId = request.id
            workManager.enqueue(request)
            var finished = false
            try {
                emitAll(
                    workManager.getWorkInfoByIdFlow(workId).transformWhile { info ->
                        // Null until WorkManager has the request in its
                        // DB: emit nothing and keep waiting for the
                        // first real WorkInfo instead of crashing.
                        if (info != null) {
                            emit(progressFromWorkInfo(info, packageNames.size))
                            finished = info.state.isFinished
                        }
                        !finished
                    }
                )
            } finally {
                if (!finished) {
                    runCatching { workManager.cancelWorkById(workId) }
                }
            }
        }
    }

    private fun progressFromWorkInfo(info: WorkInfo, total: Int): BackupProgressState {
        val progress = info.progress
        return when (info.state) {
            WorkInfo.State.SUCCEEDED -> BackupProgressState(
                currentAppName = "",
                completed = total,
                total = total,
                isDone = true,
                succeeded = info.outputData.getInt(BackupWorker.KEY_SUCCEEDED, 0),
                failed = info.outputData.getStringArray(BackupWorker.KEY_FAILED)
                    .orEmpty().toList()
            )
            WorkInfo.State.FAILED -> BackupProgressState(
                currentAppName = "",
                completed = total,
                total = total,
                isDone = true,
                succeeded = 0,
                failed = listOf("Backup could not start — no selected app could be read")
            )
            WorkInfo.State.CANCELLED -> BackupProgressState(
                currentAppName = "",
                completed = progress.getInt(BackupWorker.KEY_COMPLETED, 0),
                total = total,
                isDone = true,
                succeeded = info.outputData.getInt(BackupWorker.KEY_SUCCEEDED, 0),
                failed = info.outputData.getStringArray(BackupWorker.KEY_FAILED)
                    .orEmpty().toList()
            )
            else -> BackupProgressState(
                currentAppName = progress.getString(BackupWorker.KEY_CURRENT_APP).orEmpty(),
                completed = progress.getInt(BackupWorker.KEY_COMPLETED, 0),
                total = progress.getInt(BackupWorker.KEY_TOTAL, total),
                isDone = false
            )
        }
    }

    override suspend fun restoreBackup(backupId: String): Result<String> =
        backupRepository?.restoreBackup(backupId) ?: fake.restoreBackup(backupId)

    override suspend fun deleteBackup(backupId: String): Result<BackupUndoToken> =
        backupRepository?.deleteBackup(backupId) ?: fake.deleteBackup(backupId)

    override suspend fun undoDeleteBackup(token: BackupUndoToken): Result<Unit> =
        backupRepository?.undoDeleteBackup(token) ?: fake.undoDeleteBackup(token)

    override suspend fun updateAutoBackupSchedule(
        transform: (AutoBackupSchedule) -> AutoBackupSchedule
    ) {
        val repo = backupRepository
        if (repo == null) {
            fake.updateAutoBackupSchedule(transform)
            return
        }
        repo.updateSchedule(transform)
        // Re-assert the periodic work from the new settings (same
        // pattern as WorkScheduler.ensureAutoClean).
        repoScope.launch { WorkScheduler.ensureAutoBackup(appContext) }
    }

    // -- Refresh -----------------------------------------------------------------

    override suspend fun refresh(simulateError: Boolean) {
        loadJob?.cancel()
        enrichJob?.cancel()
        lastUsageEnrichMs = 0L
        detailEnrichedPackages.clear()
        if (simulateError) {
            appsState.value = ResourceState.Error("Package manager index timed out. Tap retry.")
            return
        }
        refreshUsageAccess()
        loadJob = repoScope.launch { loadAll() }
        loadJob?.join()
    }

    companion object {
        private const val TAG = "RealAppRepository"

        // W7.4 — APK share cache (cacheDir/share). Progress is shown only
        // for files over 50 MB; cached copies older than 1 h are deleted.
        private const val SHARE_CACHE_DIR = "share"
        private const val SHARE_PROGRESS_THRESHOLD_BYTES = 50L * 1024L * 1024L
        private const val SHARE_CACHE_MAX_AGE_MS = 3_600_000L
        private const val COPY_BUFFER_BYTES = 256 * 1024

        /** W7.1 — progressive load chunk size. */
        const val CHUNK_SIZE: Int = 50

        /** W7.1 — lazy row icons are 96 px bitmaps. */
        const val ICON_PX: Int = 96

        /**
         * W7.2 — PackageInfo flags for a detail load. GET_SIGNING_CERTIFICATES
         * is OR-ed in separately (API 28+ only).
         */
        val DETAIL_FLAGS_INT: Int =
            PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                PackageManager.GET_META_DATA

        /** W7.3 — usage-enrichment cache: re-query at most every 2 minutes. */
        const val USAGE_CACHE_MS: Long = 120_000L
    }
}
