package com.shabab.rubidium.data.power

import android.content.Context
import android.content.pm.PackageManager
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.local.PowerLogEntity
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.ResourceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Power UI slice — Freezer (W11.2 item 1).
 *
 * One row of the Freezer list: an installed app plus the frozen /
 * protected state the screen renders. Built by [FreezerRules] from
 * an [AppRecord], the frozen-state merge and the protected set, so
 * the list never carries two sources of truth for one fact.
 */
data class FreezerAppRow(
    val packageName: String,
    val name: String,
    val versionName: String,
    val isSystem: Boolean,
    val isFrozen: Boolean,
    val isProtected: Boolean
)

/** The Freezer list filter chips. */
enum class FreezerFilter(val label: String) {
    ALL("All"),
    USER("User"),
    SYSTEM("System"),
    FROZEN("Frozen apps")
}

/**
 * The outcome of one privileged Freezer action. [Err] carries the
 * real failure message (never a guessed one) and flags whether the
 * failure was a transport failure (Shizuku died / user service
 * unbound, [ShellResult] exitCode -1) — the batch runner stops on a
 * transport failure but continues past a per-app failure.
 */
sealed interface FreezerOutcome {
    data class Ok(val result: ShellResult) : FreezerOutcome
    data class Err(val message: String, val transportFailure: Boolean = false) : FreezerOutcome

    val isOk: Boolean get() = this is Ok
}

/** The outcome of the `pm list packages -d` read. */
sealed interface DisabledListRead {
    data class Ok(val packages: Set<String>) : DisabledListRead
    data class Err(val message: String, val transportFailure: Boolean = false) : DisabledListRead
}

/**
 * Pure Freezer rules — no Android calls, no I/O, unit-tested in
 * `FreezerRulesTest`.
 */
object FreezerRules {

    /**
     * The [PackageManager] enabled-setting value that means "disabled
     * by the user" (verified against android-36 with javap:
     * `COMPONENT_ENABLED_STATE_DISABLED_USER = 3`). Kept as a literal
     * so this object stays pure and runnable without android.jar;
     * [FreezerRepository.readEnabledSettings] passes the raw int
     * straight from `PackageManager.getApplicationEnabledSetting`.
     */
    const val DISABLED_USER_STATE: Int = 3

    /** `power_log.command` values the Freezer History list shows. */
    val FREEZER_COMMAND_NAMES: Set<String> = setOf("pm-disable-user", "pm-enable")

    /**
     * Parses `pm list packages -d --user 0` stdout: one
     * `package:<pkg>` line per disabled package. Malformed lines
     * (no `package:` prefix, a package name that fails the W11
     * package regex, an empty name) are ignored, never trusted.
     * Duplicates collapse into the set.
     */
    fun parsePmListDisabled(stdout: String): Set<String> {
        val found = mutableSetOf<String>()
        for (rawLine in stdout.lineSequence()) {
            val line = rawLine.trim()
            if (!line.startsWith("package:")) continue
            val pkg = line.removePrefix("package:").trim()
            if (pkg.isNotEmpty() && CommandValidator.PACKAGE_REGEX.matches(pkg)) {
                found += pkg
            }
        }
        return found
    }

    /**
     * Frozen-state rule (W11.2): an app is frozen when EITHER source
     * says so — its `PackageManager` enabled setting is
     * `COMPONENT_ENABLED_STATE_DISABLED_USER`, OR it appears in the
     * `pm list packages -d` output. The two sources disagree when a
     * freeze is mid-flight or when another tool changed the state
     * (e.g. `pm disable` without `--user` also lands the package in
     * the disabled list); treating either as frozen is the safe
     * direction — a frozen app is never shown as runnable.
     */
    fun isFrozen(enabledSetting: Int, inDisabledList: Boolean): Boolean =
        enabledSetting == DISABLED_USER_STATE || inDisabledList

    /**
     * Merges the two frozen sources for a whole list. Packages that
     * appear in [disabledPackages] but have no entry in
     * [enabledSettings] (e.g. the PackageManager read skipped them)
     * still come out frozen — the `pm` list is authoritative for
     * user 0 on its own.
     */
    fun mergeFrozenState(
        enabledSettings: Map<String, Int>,
        disabledPackages: Set<String>
    ): Map<String, Boolean> {
        val merged = mutableMapOf<String, Boolean>()
        for ((pkg, setting) in enabledSettings) {
            merged[pkg] = isFrozen(setting, pkg in disabledPackages)
        }
        for (pkg in disabledPackages) {
            if (pkg !in merged) merged[pkg] = true
        }
        return merged
    }

    /**
     * Protection rule: a package is protected when it is in the
     * static deny-list ([CommandValidator.STATIC_DENY_LIST] — this
     * app, System UI, Settings, telephony, Play services, …) OR in
     * the live [dynamicProtected] set (the current home app, default
     * dialer, default SMS app, default keyboard, resolved by
     * [resolveProtectedPackages]). Either set alone is enough.
     */
    fun isProtected(
        pkg: String,
        staticDenyList: Set<String>,
        dynamicProtected: Set<String>
    ): Boolean = pkg in staticDenyList || pkg in dynamicProtected

    /** Builds sorted rows (name, then package) from the raw inputs. */
    fun buildRows(
        apps: List<AppRecord>,
        frozenState: Map<String, Boolean>,
        protectedPackages: Set<String>
    ): List<FreezerAppRow> = apps.map { app ->
        FreezerAppRow(
            packageName = app.packageName,
            name = app.name,
            versionName = app.versionName,
            isSystem = app.isSystem,
            isFrozen = frozenState[app.packageName] == true,
            isProtected = isProtected(
                app.packageName,
                CommandValidator.STATIC_DENY_LIST,
                protectedPackages
            )
        )
    }.sortedWith(
        compareBy(String.CASE_INSENSITIVE_ORDER, FreezerAppRow::name)
            .thenBy(FreezerAppRow::packageName)
    )

    /**
     * List filter: [query] matches the app name or the package name
     * (case-insensitive, trimmed; blank means no text filter).
     * [FreezerFilter.FROZEN] keeps only frozen rows; USER / SYSTEM
     * keep their half; ALL keeps everything.
     */
    fun applyFilter(
        rows: List<FreezerAppRow>,
        query: String,
        filter: FreezerFilter
    ): List<FreezerAppRow> {
        val needle = query.trim().lowercase()
        return rows.filter { row ->
            val matchesFilter = when (filter) {
                FreezerFilter.ALL -> true
                FreezerFilter.USER -> !row.isSystem
                FreezerFilter.SYSTEM -> row.isSystem
                FreezerFilter.FROZEN -> row.isFrozen
            }
            val matchesQuery = needle.isEmpty() ||
                row.name.lowercase().contains(needle) ||
                row.packageName.lowercase().contains(needle)
            matchesFilter && matchesQuery
        }
    }
}

/**
 * Power UI slice — Freezer data (W11.2 item 1).
 *
 * Owns everything the Freezer screen needs that is not the app list
 * itself: the frozen-state cross-check (`PackageManager` +
 * `PmListDisabled`), the protected set, freeze/unfreeze through
 * [PrivilegedShell], and the Freezer slice of the audit log. The app
 * list comes from [AppRepository.observeApps] — the Real repo already
 * refreshes on `ACTION_PACKAGE_CHANGED`, so no receiver is registered
 * here.
 *
 * Every privileged exec goes through [PrivilegedShell.exec], which
 * validates the command (deny-list + live protected packages) and
 * writes the audit log either way. Results are never assumed: a
 * non-zero exit code is an [FreezerOutcome.Err] carrying the real
 * shell message.
 */
class FreezerRepository(
    context: Context,
    private val privilegedShell: PrivilegedShell,
    private val powerLogRepository: PowerLogRepository,
    private val appRepository: AppRepository
) {
    private val appContext = context.applicationContext

    fun observeApps(): Flow<ResourceState<List<AppRecord>>> =
        appRepository.observeApps()

    /**
     * Freezer History: `power_log` rows for freeze/unfreeze only.
     * Reads (`pm-list-disabled`, which [PrivilegedShell.exec] also
     * audit-logs) never appear here — the filter is on
     * `command`, not on the args text.
     */
    fun observeHistory(): Flow<List<PowerLogEntity>> =
        powerLogRepository.history().map { rows ->
            rows.filter { it.command in FreezerRules.FREEZER_COMMAND_NAMES }
        }

    /** Live protected set: static deny-list + current home/dialer/SMS/keyboard. */
    fun protectedPackages(): Set<String> =
        CommandValidator.STATIC_DENY_LIST + resolveProtectedPackages(appContext)

    fun isProtected(pkg: String): Boolean =
        FreezerRules.isProtected(
            pkg,
            CommandValidator.STATIC_DENY_LIST,
            resolveProtectedPackages(appContext)
        )

    /**
     * Reads `pm list packages -d --user 0` through the privileged
     * shell and parses it. A transport failure (Shizuku not Ready /
     * user service gone) is reported as such so the caller can keep
     * the previous set instead of showing a spurious error.
     */
    suspend fun refreshDisabledPackages(): DisabledListRead {
        val result = runCatching {
            privilegedShell.exec(AllowedCommand.PmListDisabled)
        }.getOrElse { error ->
            return DisabledListRead.Err(
                message = error.message ?: "Could not read the disabled list",
                transportFailure = false
            )
        }
        if (!result.isSuccess) {
            return DisabledListRead.Err(
                message = realMessage(result),
                transportFailure = result.exitCode == -1
            )
        }
        return DisabledListRead.Ok(FreezerRules.parsePmListDisabled(result.stdout))
    }

    /**
     * The `PackageManager` enabled setting per package, read on IO.
     * A package that cannot be read (removed between the list load
     * and this read) is skipped — the next list refresh drops the
     * row anyway; a missing entry never counts as frozen.
     */
    suspend fun readEnabledSettings(packageNames: List<String>): Map<String, Int> =
        withContext(Dispatchers.IO) {
            val settings = mutableMapOf<String, Int>()
            val pm = appContext.packageManager
            for (pkg in packageNames) {
                runCatching { pm.getApplicationEnabledSetting(pkg) }
                    .onSuccess { settings[pkg] = it }
            }
            settings
        }

    /** Freeze with pre-flight: protected packages are refused here, before any exec. */
    suspend fun freeze(pkg: String): FreezerOutcome {
        if (isProtected(pkg)) {
            return FreezerOutcome.Err("$pkg is protected and cannot be frozen")
        }
        return execCommand(AllowedCommand.PmDisableUser(pkg))
    }

    /** Unfreeze with the same pre-flight (a protected package cannot have been frozen). */
    suspend fun unfreeze(pkg: String): FreezerOutcome {
        if (isProtected(pkg)) {
            return FreezerOutcome.Err("$pkg is protected and cannot be changed")
        }
        return execCommand(AllowedCommand.PmEnable(pkg))
    }

    /**
     * Runs one already-built command (single actions go through
     * [freeze]/[unfreeze]; undo and History Restore use this
     * directly). Validation failures from [PrivilegedShell.exec]
     * (bad package, deny-listed, protected) surface as [Err] with
     * the validator's message — nothing is thrown to the caller.
     */
    suspend fun execCommand(command: AllowedCommand): FreezerOutcome {
        val result = runCatching { privilegedShell.exec(command) }
            .getOrElse { error ->
                return FreezerOutcome.Err(
                    message = error.message ?: "Command failed",
                    transportFailure = false
                )
            }
        return if (result.isSuccess) {
            FreezerOutcome.Ok(result)
        } else {
            FreezerOutcome.Err(
                message = realMessage(result),
                transportFailure = result.exitCode == -1
            )
        }
    }

    /**
     * History Restore: parses the row's stored undo argv back into
     * a command and runs it. Returns null when the row has no stored
     * undo or the stored string does not parse — the UI then shows
     * no Restore button for that row, and an unparsed string is
     * never executed.
     */
    suspend fun restore(row: PowerLogEntity): FreezerOutcome? {
        val undoText = row.undoCommand ?: return null
        val command = PowerLogUndo.parse(undoText) ?: return null
        return execCommand(command)
    }

    /**
     * The real failure message: the first non-blank stderr line
     * (what `pm` actually printed), falling back to the one-line
     * audit summary (`exit=N: …`) so the message is never empty.
     */
    private fun realMessage(result: ShellResult): String {
        val firstError = result.stderr.lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.take(300)
        return firstError?.takeIf { it.isNotEmpty() } ?: result.summary()
    }
}
