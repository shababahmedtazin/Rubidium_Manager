package com.shabab.rubidium.data.power

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.view.WindowManager
import com.shabab.rubidium.data.AppRepository
import java.lang.reflect.Method
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * W11.3 Power UI slice — Permission manager repository.
 *
 * Owns everything the Permission manager screen reads and changes:
 * per-app runtime permissions (PackageManager + the runtime
 * fixed-flag check), per-app AppOps (`appops get` / `appops set`),
 * the cross-app `appops query-op` overview, and the secure-settings
 * toggles (animation scales, show touches, stay awake, pointer
 * location, density / size) written through `Settings.*` directly
 * in-app once WRITE_SECURE_SETTINGS is granted.
 *
 * Two verified platform facts shape this file:
 *
 * 1. `getPermissionFlags` is NOT a public API. It is absent from the
 *    android-36 stubs (verified with javap: `PackageManager` in the
 *    stubs has no `getPermissionFlags`, and
 *    `android.permission.PermissionManager` is not in the stubs at
 *    all) — it lives on the hidden `@SystemApi`
 *    `android.permission.PermissionManager#getPermissionFlags(pkg,
 *    perm, user)` (AOSP source, `@RequiresPermission` any of
 *    GRANT/REVOKE/GET_RUNTIME_PERMISSIONS, all signature-level, so a
 *    third-party app cannot hold them) and, historically, on the
 *    hidden `PackageManager#getPermissionFlags(perm, pkg, user)`.
 *    The task's "PackageManager.getPermissionFlags" therefore cannot
 *    be called directly: this repository tries it reflectively
 *    ([PermissionFlagsAccessor]) and, when reflection is blocked or
 *    throws (the expected outcome for Rubidium — SecurityException),
 *    falls back to parsing `dumpsys package <pkg>` (shell uid via
 *    [PrivilegedShell], no signature permission needed), which prints
 *    the same flags (`flags=[ USER_SET|SYSTEM_FIXED ]`) for every
 *    runtime permission. When neither source works the row records
 *    [PermissionFlagsSource.UNKNOWN] and the UI says so instead of
 *    guessing — a failed `pm grant` then still surfaces the system's
 *    real error.
 *
 * 2. The `FLAG_PERMISSION_*` bit values are hidden too, so the
 *    repository resolves them reflectively from the framework class
 *    at runtime ([PermissionFlagBits.resolve]); the literals in
 *    [PermissionFlagBits] are only fallbacks. SYSTEM_FIXED = 1 << 4
 *    and GRANTED_BY_DEFAULT = 1 << 5 are verified verbatim from an
 *    AOSP `PackageManager.java` diff (commit 9c165d7); POLICY_FIXED
 *    = 1 << 2 follows from the `@IntDef PermissionFlags` declaration
 *    order (USER_SET, USER_FIXED, POLICY_FIXED, REVOKE_ON_UPGRADE,
 *    SYSTEM_FIXED, …) and the internal `PermissionFlags.kt`
 *    ordering; HARD_RESTRICTED = 1 << 10 / HARD_DENIED = 1 << 11
 *    are the chronological positions (Android P restricted
 *    permissions) and are NOT independently verified from source —
 *    on-device reflection is authoritative for them.
 *
 * Audit logging: every `PrivilegedShell.exec` auto-logs one
 * `power_log` row (W11.1), so pm / appops / wm changes are logged
 * without a second call here — and for AppOpsSet the row's
 * `undoCommand` is null by design ([AllowedCommand.AppOpsSet] has
 * no static undo; the previous mode lives only in the ViewModel's
 * in-memory Undo, so History Restore cannot restore AppOps rows —
 * see the slice report). Pure `Settings.*` writes have NO exec and
 * NO [AllowedCommand] that represents them, so they are NOT written
 * to `power_log`: inventing a command for the row would corrupt the
 * audit log with a command that never ran. The honest fix is a
 * shared-file change — a `logCustom(commandName, args, result,
 * undoText)` overload on [PowerLogRepository] — noted in the slice
 * report, not done here.
 *
 * The manifest must declare WRITE_SECURE_SETTINGS or the
 * first-time grant fails with `SecurityException: Package
 * com.shabab.rubidium has not requested permission
 * android.permission.WRITE_SECURE_SETTINGS` (AOSP
 * `BasePermission.enforceDeclaredUsedAndRuntimeOrDevelopment`,
 * seen in a real stack trace). That declaration is a shared-file
 * change (AndroidManifest.xml) — noted in the slice report.
 */

/** Where a permission row's fixed-flag verdict came from. */
enum class PermissionFlagsSource {
    /** Reflective `getPermissionFlags` returned real flag ints. */
    REFLECTION,

    /** Parsed from `dumpsys package <pkg>` flag names. */
    DUMPSYS,

    /** Neither source worked — the row is governed by the static
     * [PermissionEligibility] only, and the UI says so. */
    UNKNOWN
}

/**
 * The runtime grant flags that can make even a statically
 * [PermissionEligibility.Eligible] permission unchangeable for one
 * app. `source` records which reader produced them.
 */
data class PermissionFixedFlags(
    val systemFixed: Boolean = false,
    val policyFixed: Boolean = false,
    val hardRestricted: Boolean = false,
    val hardDenied: Boolean = false,
    val source: PermissionFlagsSource = PermissionFlagsSource.UNKNOWN
) {
    val anyFixed: Boolean
        get() = systemFixed || policyFixed || hardRestricted || hardDenied
}

/**
 * The `FLAG_PERMISSION_*` bit positions. [resolve] reads the real
 * values from the framework class on this device; [FALLBACK] is
 * used only when reflection is blocked (see the file KDoc for
 * which values are source-verified and which are not).
 */
data class PermissionFlagBits(
    val systemFixed: Int,
    val policyFixed: Int,
    val hardRestricted: Int,
    val hardDenied: Int
) {
    companion object {
        /** Fallback literals (see the file KDoc for provenance). */
        val FALLBACK = PermissionFlagBits(
            systemFixed = 1 shl 4,
            policyFixed = 1 shl 2,
            hardRestricted = 1 shl 10,
            hardDenied = 1 shl 11
        )

        /**
         * Resolves the bits from the framework class, falling back
         * per-bit to [FALLBACK]. [fieldLookup] is injectable so unit
         * tests can pin the resolution without Android.
         */
        fun resolve(
            fieldLookup: (String) -> Int? = { name ->
                runCatching {
                    PackageManager::class.java.getField(name).getInt(null)
                }.getOrNull()
            }
        ): PermissionFlagBits = PermissionFlagBits(
            systemFixed = fieldLookup("FLAG_PERMISSION_SYSTEM_FIXED")
                ?: FALLBACK.systemFixed,
            policyFixed = fieldLookup("FLAG_PERMISSION_POLICY_FIXED")
                ?: FALLBACK.policyFixed,
            hardRestricted = fieldLookup("FLAG_PERMISSION_HARD_RESTRICTED")
                ?: FALLBACK.hardRestricted,
            hardDenied = fieldLookup("FLAG_PERMISSION_HARD_DENIED")
                ?: FALLBACK.hardDenied
        )
    }
}

/** Interprets a reflective `getPermissionFlags` int with [bits]. */
fun fixedFlagsFromInt(flags: Int, bits: PermissionFlagBits): PermissionFixedFlags =
    PermissionFixedFlags(
        systemFixed = flags and bits.systemFixed != 0,
        policyFixed = flags and bits.policyFixed != 0,
        hardRestricted = flags and bits.hardRestricted != 0,
        hardDenied = flags and bits.hardDenied != 0,
        source = PermissionFlagsSource.REFLECTION
    )

/**
 * Interprets a `dumpsys package` flag-name set (`flags=[
 * USER_SET|SYSTEM_FIXED ]`). Unknown names are ignored; a name set
 * that carries none of the four blocking flags is "not fixed".
 * HARD_DENIED is treated like HARD_RESTRICTED for grantability:
 * the platform refuses to grant a hard-denied permission.
 */
fun fixedFlagsFromNames(names: Set<String>): PermissionFixedFlags =
    PermissionFixedFlags(
        systemFixed = "SYSTEM_FIXED" in names,
        policyFixed = "POLICY_FIXED" in names,
        hardRestricted = "HARD_RESTRICTED" in names,
        hardDenied = "HARD_DENIED" in names,
        source = PermissionFlagsSource.DUMPSYS
    )

/** The final per-row verdict: changeable, or disabled with a reason. */
sealed class PermissionGrantState {
    data object Changeable : PermissionGrantState()
    data class Disabled(val reason: String) : PermissionGrantState()
}

/**
 * Combines the static half ([PermissionEligibility.classify]) with
 * the runtime half ([PermissionFixedFlags]). A statically disabled
 * permission keeps its static reason; a statically eligible one is
 * disabled by the first blocking runtime flag, in system → policy
 * → hard-restricted → hard-denied order (deterministic reason).
 */
fun resolvePermissionGrantState(
    eligibility: PermissionEligibility,
    fixed: PermissionFixedFlags
): PermissionGrantState {
    if (eligibility is PermissionEligibility.Disabled) {
        return PermissionGrantState.Disabled(eligibility.reason)
    }
    return when {
        fixed.systemFixed -> PermissionGrantState.Disabled(
            "Fixed by the system — pm grant/revoke cannot change it"
        )
        fixed.policyFixed -> PermissionGrantState.Disabled(
            "Fixed by device policy — pm grant/revoke cannot change it"
        )
        fixed.hardRestricted -> PermissionGrantState.Disabled(
            "Hard-restricted — the platform only grants it to allow-listed apps"
        )
        fixed.hardDenied -> PermissionGrantState.Disabled(
            "Hard-denied by the platform — it cannot be granted"
        )
        else -> PermissionGrantState.Changeable
    }
}

/** One row of the Permissions tab. */
data class PermissionRow(
    val name: String,
    val granted: Boolean,
    val state: PermissionGrantState,
    val flagsSource: PermissionFlagsSource
)

/**
 * Pure parser for the `runtime permissions:` section of
 * `dumpsys package <pkg>`:
 * ```
 *     runtime permissions:
 *       android.permission.CAMERA: granted=true, flags=[ USER_SET|SYSTEM_FIXED ]
 *       android.permission.POST_NOTIFICATIONS: granted=false, flags=[ USER_SET ]
 * ```
 * Returns permission name → flag-name set. The section ends at the
 * first non-blank line that is not a permission row (the next
 * section header, e.g. `install permissions:`). Lines without a
 * `flags=[ ... ]` part yield an empty set. Tolerant by design:
 * anything that does not match is skipped, never crashed on — the
 * format varies by OEM and Android version.
 */
object DumpsysPackageFlagsParser {

    private val ROW_REGEX =
        Regex("^\\s*([A-Za-z][A-Za-z0-9_.]*):\\s+granted=(true|false)(?:,\\s*flags=\\[(.*?)\\])?\\s*$")
    private const val SECTION_HEADER = "runtime permissions:"

    fun parseRuntimePermissionFlags(output: String): Map<String, Set<String>> {
        val result = LinkedHashMap<String, Set<String>>()
        var inSection = false
        for (rawLine in output.lineSequence()) {
            val line = rawLine.trimEnd()
            if (!inSection) {
                if (line.trim() == SECTION_HEADER) inSection = true
                continue
            }
            if (line.isBlank()) continue
            val match = ROW_REGEX.find(line) ?: break
            val flagsText = match.groupValues[3]
            val names = flagsText.split("|")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            result[match.groupValues[1]] = names
        }
        return result
    }
}

/**
 * Reflective access to the hidden `getPermissionFlags`. Tries, in
 * order: the `android.permission.PermissionManager` system service
 * (`getPermissionFlags(pkg, perm, user)`) and
 * `PackageManager#getPermissionFlags(perm, pkg, user)` — note the
 * reversed argument order. A SecurityException on the first call
 * (the expected outcome: Rubidium cannot hold
 * GET_RUNTIME_PERMISSIONS) marks the accessor dead for the session
 * so the caller falls through to the dumpsys reader instead of
 * paying one throwing call per permission.
 */
private class PermissionFlagsAccessor(
    private val target: Any,
    private val method: Method,
    /** True when [method] takes (package, permission, user). */
    private val packageFirst: Boolean
) {
    @Volatile
    var dead: Boolean = false
        private set

    fun getFlags(pkg: String, perm: String): Int? {
        if (dead) return null
        return try {
            val user: UserHandle = Process.myUserHandle()
            val args = if (packageFirst) {
                arrayOf<Any>(pkg, perm, user)
            } else {
                arrayOf<Any>(perm, pkg, user)
            }
            method.invoke(target, *args) as? Int
        } catch (e: Exception) {
            // InvocationTargetException wraps the service's
            // SecurityException; either way this reader is unusable.
            val cause = (e as? java.lang.reflect.InvocationTargetException)?.cause ?: e
            if (cause is SecurityException) dead = true
            null
        }
    }
}

/** One cross-app overview entry: op → packages holding `allow`. */
data class CrossAppOverview(
    val results: Map<String, List<String>>,
    /** op → failure message, for ops whose query failed. */
    val errors: Map<String, String>
)

/** What the Toggles tab reads, in one snapshot. */
data class TogglesRead(
    val snapshot: SecureSettingsSnapshot,
    val currentDensityDpi: Int,
    val currentSizePx: Pair<Int, Int>,
    val writeSecureGranted: Boolean,
    val canWriteSystem: Boolean
)

/** The outcome of "Reset all changes made by Rubidium". */
data class ResetAllResult(
    val attempted: Int,
    val succeeded: Int,
    val failures: List<String>,
    val unknownKeys: List<String>
)

class PermissionManagerRepository(
    context: Context,
    private val shell: PrivilegedShell,
    private val powerLog: PowerLogRepository,
    private val appRepository: AppRepository
) {

    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager

    /** Lazily resolved flag bits (reflection first, literals fallback). */
    private val flagBits: PermissionFlagBits by lazy { PermissionFlagBits.resolve() }

    /** Lazily built reflective accessor, null when neither hidden method exists. */
    private val flagsAccessor: PermissionFlagsAccessor? by lazy { buildFlagsAccessor() }

    fun observeApps() = appRepository.observeApps()

    // ---- Permissions tab ----

    /**
     * Loads one app's requested permissions with grant state
     * (PackageInfo requestedPermissionsFlags), static eligibility
     * ([PermissionEligibility.classify] on the live protection
     * level) and the runtime fixed-flag check. A permission Android
     * no longer knows about is Disabled with a reason, never
     * dropped and never offered as changeable.
     */
    suspend fun loadPermissions(pkg: String): Result<List<PermissionRow>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val info = getPackageInfoWithPermissions(pkg)
                val names = info.requestedPermissions ?: return@withContext Result.success(emptyList())
                val grantedFlags = info.requestedPermissionsFlags ?: IntArray(names.size)
                val fixedByPerm = resolveFixedFlags(pkg, names.toList())
                names.mapIndexed { idx, name ->
                    val granted = idx < grantedFlags.size &&
                        (grantedFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                    val protectionLevel = runCatching {
                        @Suppress("DEPRECATION")
                        pm.getPermissionInfo(name, 0).protectionLevel
                    }.getOrNull()
                    val eligibility = if (protectionLevel == null) {
                        PermissionEligibility.Disabled(
                            "This permission is not known on this device — " +
                                "its protection level could not be read"
                        )
                    } else {
                        PermissionEligibility.classify(protectionLevel)
                    }
                    val fixed = fixedByPerm[name]
                        ?: PermissionFixedFlags(source = PermissionFlagsSource.UNKNOWN)
                    PermissionRow(
                        name = name,
                        granted = granted,
                        state = resolvePermissionGrantState(eligibility, fixed),
                        flagsSource = fixed.source
                    )
                }
            }
        }

    /** Runs `pm grant` / `pm revoke` through the shell. Auto-logged by [PrivilegedShell.exec]. */
    suspend fun setPermission(pkg: String, perm: String, grant: Boolean): Result<ShellResult> =
        withContext(Dispatchers.IO) {
            execChecked(
                if (grant) AllowedCommand.PmGrant(pkg, perm)
                else AllowedCommand.PmRevoke(pkg, perm)
            )
        }

    // ---- AppOps tab ----

    /** Runs `appops get <pkg>` and parses the rows (empty when the app has no recorded ops). */
    suspend fun loadAppOps(pkg: String): Result<List<AppOpsRow>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val result = execChecked(AllowedCommand.AppOpsGet(pkg)).getOrThrow()
                AppOpsParser.parseAppOpsGet(result.stdout)
            }
        }

    /**
     * Runs `appops set` for an allow-listed op/mode only. The
     * caller captures the previous mode BEFORE calling this and
     * keeps it in memory for Undo: [AllowedCommand.AppOpsSet] has
     * no static undo, so the exec's `power_log` row carries no
     * undoCommand and History Restore cannot restore AppOps rows.
     * No second log row is written here — exec already logged one.
     */
    suspend fun setAppOps(pkg: String, op: String, mode: String): Result<ShellResult> =
        withContext(Dispatchers.IO) {
            if (op !in CommandValidator.ALLOWED_APP_OPS) {
                return@withContext Result.failure(
                    IllegalArgumentException("op $op is not in the AppOps allow-list")
                )
            }
            if (mode !in CommandValidator.ALLOWED_APP_OP_MODES) {
                return@withContext Result.failure(
                    IllegalArgumentException("mode $mode is not an allowed AppOps mode")
                )
            }
            execChecked(AllowedCommand.AppOpsSet(pkg, op, mode))
        }

    /**
     * Cross-app overview: for each of the four prompt-named ops,
     * `appops query-op <OP> allow` → the packages holding `allow`.
     * One failing query does not fail the whole overview — its op
     * reports empty with the error recorded in [CrossAppOverview.errors].
     */
    suspend fun loadCrossAppOverview(): Result<CrossAppOverview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val ops = listOf(
                    "SYSTEM_ALERT_WINDOW",
                    "WRITE_SETTINGS",
                    "GET_USAGE_STATS",
                    "REQUEST_INSTALL_PACKAGES"
                )
                val results = LinkedHashMap<String, List<String>>()
                val errors = LinkedHashMap<String, String>()
                for (op in ops) {
                    val result = execChecked(AllowedCommand.AppOpsQuery(op, "allow"))
                    result
                        .onSuccess { results[op] = AppOpsParser.parseAppOpsQueryOp(it.stdout) }
                        .onFailure { errors[op] = it.message ?: "query failed" }
                }
                CrossAppOverview(results = results, errors = errors)
            }
        }

    // ---- Toggles tab: WRITE_SECURE_SETTINGS grant ----

    fun hasWriteSecureSettings(): Boolean =
        appContext.checkSelfPermission(
            android.Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

    fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(appContext)

    /**
     * First-time grant for Rubidium itself. Fails honestly when the
     * manifest does not declare WRITE_SECURE_SETTINGS (see the file
     * KDoc) — the shell's stderr carries the exact
     * SecurityException. Auto-logged by [PrivilegedShell.exec].
     */
    suspend fun grantSelfWriteSecure(): Result<ShellResult> =
        withContext(Dispatchers.IO) {
            execChecked(AllowedCommand.GrantSelfWriteSecure)
        }

    // ---- Toggles tab: live reads ----

    /**
     * Reads the live toggle values. Animation scales / stay-awake /
     * show-touches / pointer-location use the throwing getters, so
     * an unreadable value is null (the planner skips it, never
     * guesses). Density/size have no query command
     * (`WmDensity(null)` is a reset, not a read), so the current
     * effective values come from the public display APIs and their
     * override state is [DensityState.Unknown] / [SizeState.Unknown]
     * — reset-all appends the unconditional `wm` resets for them
     * (safe no-ops at default) instead of relying on the planner.
     */
    fun readToggles(): TogglesRead {
        val cr = appContext.contentResolver
        fun readScale(key: String): Float? = runCatching {
            Settings.Global.getFloat(cr, key)
        }.getOrNull()
        fun readInt(table: SettingsTable, key: String): Int? = runCatching {
            when (table) {
                SettingsTable.GLOBAL -> Settings.Global.getInt(cr, key)
                SettingsTable.SYSTEM -> Settings.System.getInt(cr, key)
                SettingsTable.SECURE -> Settings.Secure.getInt(cr, key)
            }
        }.getOrNull()
        val densityDpi = runCatching {
            android.content.res.Resources.getSystem().displayMetrics.densityDpi
        }.getOrDefault(0)
        val sizePx = runCatching {
            val wm = appContext.getSystemService(WindowManager::class.java)
            val bounds = wm?.currentWindowMetrics?.bounds
            if (bounds != null) bounds.width() to bounds.height()
            else {
                val dm = android.content.res.Resources.getSystem().displayMetrics
                dm.widthPixels to dm.heightPixels
            }
        }.getOrDefault(0 to 0)
        val snapshot = SecureSettingsSnapshot(
            windowAnimationScale = readScale(SecureSettingsPlanner.KEY_WINDOW_ANIMATION_SCALE),
            transitionAnimationScale = readScale(SecureSettingsPlanner.KEY_TRANSITION_ANIMATION_SCALE),
            animatorDurationScale = readScale(SecureSettingsPlanner.KEY_ANIMATOR_DURATION_SCALE),
            showTouches = readInt(SettingsTable.SYSTEM, SecureSettingsPlanner.KEY_SHOW_TOUCHES)
                ?.let { it != 0 },
            pointerLocation = readInt(SettingsTable.SYSTEM, SecureSettingsPlanner.KEY_POINTER_LOCATION)
                ?.let { it != 0 },
            stayAwake = readInt(SettingsTable.GLOBAL, SecureSettingsPlanner.KEY_STAY_ON_WHILE_PLUGGED_IN),
            density = DensityState.Unknown,
            size = SizeState.Unknown
        )
        return TogglesRead(
            snapshot = snapshot,
            currentDensityDpi = densityDpi,
            currentSizePx = sizePx,
            writeSecureGranted = hasWriteSecureSettings(),
            canWriteSystem = canWriteSystemSettings()
        )
    }

    // ---- Toggles tab: Settings writes ----
    //
    // NOTE (audit logging): these writes go through Settings.* in
    // this process — there is no exec and no AllowedCommand for them.
    // [writeSetting] logs every successful write via
    // PowerLogRepository.logCustom with the previous value as the
    // restore note (Power UI slice). The note is not parseable by
    // PowerLogUndo, so History Restore never offers it; the Toggles
    // tab's own "Reset to default" is the undo path.

    /**
     * Writes one [SecureSettingWrite] (animation scale, show
     * touches, pointer location, stay-awake). Validates animation
     * scales against [SecureSettingsPlanner.isValidAnimationScale]
     * and stay-awake against [SecureSettingsPlanner.isValidStayAwake]
     * before touching Settings. A SecurityException (permission not
     * actually held) is returned as a failure with the real message.
     */
    suspend fun writeSetting(write: SecureSettingWrite): Result<Unit> =
        withContext(Dispatchers.IO) {
            val previousValue = readSettingString(write)
            val result = runCatching {
                val cr = appContext.contentResolver
                when (write.table) {
                    SettingsTable.GLOBAL -> when (write.key) {
                        SecureSettingsPlanner.KEY_WINDOW_ANIMATION_SCALE,
                        SecureSettingsPlanner.KEY_TRANSITION_ANIMATION_SCALE,
                        SecureSettingsPlanner.KEY_ANIMATOR_DURATION_SCALE -> {
                            val value = write.value.toFloatOrNull()
                                ?: throw IllegalArgumentException(
                                    "animation scale is not a number: ${write.value}"
                                )
                            require(SecureSettingsPlanner.isValidAnimationScale(value)) {
                                "animation scale $value is not one of " +
                                    SecureSettingsPlanner.ALLOWED_ANIMATION_SCALES
                            }
                            val written = Settings.Global.putFloat(cr, write.key, value)
                            require(written) {
                                "Settings refused the write for ${write.key}"
                            }
                        }
                        SecureSettingsPlanner.KEY_STAY_ON_WHILE_PLUGGED_IN -> {
                            val value = write.value.toIntOrNull()
                                ?: throw IllegalArgumentException(
                                    "stay-awake value is not a number: ${write.value}"
                                )
                            require(SecureSettingsPlanner.isValidStayAwake(value)) {
                                "stay-awake value $value is outside 0..7"
                            }
                            val written = Settings.Global.putInt(cr, write.key, value)
                            require(written) {
                                "Settings refused the write for ${write.key}"
                            }
                        }
                        else -> throw IllegalArgumentException(
                            "no Global write known for key ${write.key}"
                        )
                    }
                    SettingsTable.SYSTEM -> {
                        val value = write.value.toIntOrNull()
                            ?: throw IllegalArgumentException(
                                "System setting value is not a number: ${write.value}"
                            )
                        val written = Settings.System.putInt(cr, write.key, value)
                        require(written) {
                            "Settings refused the write for ${write.key}"
                        }
                    }
                    SettingsTable.SECURE -> throw IllegalArgumentException(
                        "no Secure write known for key ${write.key}"
                    )
                }
                Unit
            }
            if (result.isSuccess) {
                // Audit log (Power UI slice): Settings writes have no
                // AllowedCommand, so they go through logCustom with the
                // previous value as the restore note. A logging failure
                // never fails the write itself, and the note is NOT
                // parseable by PowerLogUndo — History Restore never
                // offers it; the Toggles tab's own "Reset to default"
                // is the undo path.
                runCatching {
                    val table = write.table.name.lowercase()
                    powerLog.logCustom(
                        commandName = "settings-write",
                        args = "$table ${write.key} ${write.value}",
                        result = "exit=0",
                        undoText = "settings.put $table ${write.key} " +
                            (previousValue ?: "<was unset>")
                    )
                }
            }
            result
        }

    /**
     * Reads the current value of a setting as a string, or null when
     * unset or unreadable. Never throws — used only to capture the
     * restore note for the audit log before a write.
     */
    private fun readSettingString(write: SecureSettingWrite): String? {
        val cr = appContext.contentResolver
        return runCatching {
            when (write.table) {
                SettingsTable.GLOBAL -> Settings.Global.getString(cr, write.key)
                SettingsTable.SYSTEM -> Settings.System.getString(cr, write.key)
                SettingsTable.SECURE -> Settings.Secure.getString(cr, write.key)
            }
        }.getOrNull()
    }

    // ---- Toggles tab: density / size ----

    /** Plans a density change and applies it when the planner allows it. */
    suspend fun applyDensity(requestedDpi: Int, currentDpi: Int): Result<DensityChangePlan.Allowed> =
        withContext(Dispatchers.IO) {
            when (val plan = DisplayChangePlanner.planDensityChange(currentDpi, requestedDpi)) {
                is DensityChangePlan.Rejected -> Result.failure(
                    IllegalArgumentException(plan.reason)
                )
                is DensityChangePlan.Allowed -> {
                    execChecked(plan.apply).map { plan }
                }
            }
        }

    /** Plans a size change and applies it when the planner allows it. */
    suspend fun applySize(
        requestedWidth: Int,
        requestedHeight: Int,
        currentWidth: Int,
        currentHeight: Int
    ): Result<SizeChangePlan.Allowed> = withContext(Dispatchers.IO) {
        when (
            val plan = DisplayChangePlanner.planSizeChange(
                currentWidth, currentHeight, requestedWidth, requestedHeight
            )
        ) {
            is SizeChangePlan.Rejected -> Result.failure(
                IllegalArgumentException(plan.reason)
            )
            is SizeChangePlan.Allowed -> {
                execChecked(plan.apply).map { plan }
            }
        }
    }

    /** Runs any display command (used for the 15 s auto-revert). */
    suspend fun execDisplayCommand(command: AllowedCommand): Result<ShellResult> =
        withContext(Dispatchers.IO) { execChecked(command) }

    suspend fun resetDensity(): Result<ShellResult> =
        withContext(Dispatchers.IO) { execChecked(AllowedCommand.WmDensity(null)) }

    suspend fun resetSize(): Result<ShellResult> =
        withContext(Dispatchers.IO) { execChecked(AllowedCommand.WmSize(null)) }

    /**
     * "Reset all changes made by Rubidium": the planner's actions
     * in fixed order, then — because density/size read back as
     * Unknown (no query command) and the planner therefore skips
     * them — unconditional `wm density reset` + `wm size reset`,
     * which are safe no-ops when already at default. One failing
     * action does not stop the rest; failures are listed in the
     * result instead of thrown.
     */
    suspend fun resetAll(snapshot: SecureSettingsSnapshot): Result<ResetAllResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val plan = SecureSettingsPlanner.planResetAll(snapshot)
                var succeeded = 0
                var attempted = 0
                val failures = mutableListOf<String>()
                for (action in plan.actions) {
                    attempted++
                    val outcome: Result<*> = when (action) {
                        is ResetAction.WriteSetting -> writeSetting(action.write)
                        is ResetAction.RunCommand -> execChecked(action.command)
                    }
                    outcome
                        .onSuccess { succeeded++ }
                        .onFailure { failures += it.message ?: "reset step failed" }
                }
                // Density/size: planner skipped them as Unknown —
                // the resets are no-ops at default, so run them anyway.
                attempted += 2
                resetDensity()
                    .onSuccess { succeeded++ }
                    .onFailure { failures += "density reset: ${it.message}" }
                resetSize()
                    .onSuccess { succeeded++ }
                    .onFailure { failures += "size reset: ${it.message}" }
                ResetAllResult(
                    attempted = attempted,
                    succeeded = succeeded,
                    failures = failures,
                    unknownKeys = plan.unknownKeys
                )
            }
        }

    // ---- internals ----

    private fun getPackageInfoWithPermissions(pkg: String): PackageInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                pkg,
                PackageManager.PackageInfoFlags.of(
                    PackageManager.GET_PERMISSIONS.toLong()
                )
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
        }
    }

    /**
     * Runtime fixed flags for one app: reflective
     * `getPermissionFlags` first (exact ints), `dumpsys package`
     * second (flag names), empty map when neither works — the
     * caller then records UNKNOWN per row.
     */
    private suspend fun resolveFixedFlags(
        pkg: String,
        names: List<String>
    ): Map<String, PermissionFixedFlags> {
        val accessor = flagsAccessor
        if (accessor != null && !accessor.dead) {
            val resolved = LinkedHashMap<String, PermissionFixedFlags>()
            for (name in names) {
                val flags = accessor.getFlags(pkg, name) ?: continue
                resolved[name] = fixedFlagsFromInt(flags, flagBits)
            }
            if (resolved.isNotEmpty()) return resolved
            // Otherwise the reflective reader produced nothing
            // (method returned null, or every call failed without
            // tripping the dead flag) — dumpsys is the safer reader.
        }
        val dump = runCatching {
            shell.exec(AllowedCommand.Dumpsys("package", listOf(pkg)))
        }.getOrNull()
        if (dump != null && dump.isSuccess) {
            val parsed = DumpsysPackageFlagsParser.parseRuntimePermissionFlags(dump.stdout)
            if (parsed.isNotEmpty()) {
                return parsed.mapValues { (_, flagNames) -> fixedFlagsFromNames(flagNames) }
            }
        }
        return emptyMap()
    }

    private fun buildFlagsAccessor(): PermissionFlagsAccessor? {
        // 1. android.permission.PermissionManager system service.
        // The service name is the literal "permission": the
        // Context.PERMISSION_SERVICE constant is @hide (absent from
        // the android-36 public stubs — this kotlinc check caught
        // it), and the value is AOSP's service name.
        runCatching {
            val service = appContext.getSystemService("permission") ?: return@runCatching
            val method = service.javaClass.getMethod(
                "getPermissionFlags",
                String::class.java,
                String::class.java,
                UserHandle::class.java
            )
            return PermissionFlagsAccessor(service, method, packageFirst = true)
        }
        // 2. PackageManager#getPermissionFlags(perm, pkg, user).
        runCatching {
            val method = pm.javaClass.getMethod(
                "getPermissionFlags",
                String::class.java,
                String::class.java,
                UserHandle::class.java
            )
            return PermissionFlagsAccessor(pm, method, packageFirst = false)
        }
        return null
    }

    /**
     * Runs one command and maps a non-zero exit to a failure whose
     * message is the shell's own summary (exit code + first stderr
     * line) — the UI shows the real reason, never a generic one.
     */
    private suspend fun execChecked(command: AllowedCommand): Result<ShellResult> {
        return runCatching { shell.exec(command) }.mapCatching { result ->
            if (result.isSuccess) result
            else throw IllegalStateException(result.summary())
        }
    }
}
