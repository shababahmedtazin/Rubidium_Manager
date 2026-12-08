package com.shabab.rubidium.data.power

/**
 * W11.1 — the allow-list of privileged commands.
 *
 * Safety rules (W11 header, repeated here because this file enforces
 * them): no free-form shell input from the user, ever. Every command
 * comes from this sealed class with validated arguments; the user
 * service executes them with `Runtime.exec` on an argument array —
 * there is no shell involved, so injection is structurally impossible,
 * and [CommandValidator] is defense-in-depth on top.
 *
 * Only the commands W11.2–W11.4 need are listed here. W11.3 added
 * `AppOpsQuery`; W11.4 adds `PidOf` and optional args on `Dumpsys`
 * (the prompt's shortcuts `activity processes` / `window displays`
 * / `package <pkg>`). Add new commands as new subclasses — never as
 * raw strings.
 */
sealed class AllowedCommand {
    /** Short stable name for the audit log (`power_log.command`). */
    abstract val commandName: String

    /** The exact argv passed to `Runtime.exec` (no shell, no joining). */
    abstract fun toArgv(): List<String>

    /**
     * The statically-known inverse command, or null when the undo
     * needs runtime state (e.g. AppOpsSet needs the previous mode,
     * which the caller captures before executing and stores in
     * `power_log.undoCommand` itself).
     */
    open fun undoCommand(): AllowedCommand? = null

    data class PmDisableUser(val pkg: String) : AllowedCommand() {
        override val commandName: String = "pm-disable-user"
        override fun toArgv(): List<String> =
            listOf("pm", "disable-user", "--user", "0", pkg)

        override fun undoCommand(): AllowedCommand = PmEnable(pkg)
    }

    data class PmEnable(val pkg: String) : AllowedCommand() {
        override val commandName: String = "pm-enable"
        override fun toArgv(): List<String> =
            listOf("pm", "enable", "--user", "0", pkg)

        override fun undoCommand(): AllowedCommand = PmDisableUser(pkg)
    }

    data object PmListDisabled : AllowedCommand() {
        override val commandName: String = "pm-list-disabled"
        override fun toArgv(): List<String> =
            listOf("pm", "list", "packages", "-d", "--user", "0")
    }

    data class PmUninstallKeepData(val pkg: String) : AllowedCommand() {
        override val commandName: String = "pm-uninstall-keep-data"
        override fun toArgv(): List<String> =
            listOf("pm", "uninstall", "-k", "--user", "0", pkg)

        override fun undoCommand(): AllowedCommand = PmInstallExisting(pkg)
    }

    data class PmInstallExisting(val pkg: String) : AllowedCommand() {
        override val commandName: String = "pm-install-existing"
        override fun toArgv(): List<String> =
            listOf("pm", "install-existing", "--user", "0", pkg)
    }

    data class PmGrant(val pkg: String, val perm: String) : AllowedCommand() {
        override val commandName: String = "pm-grant"
        override fun toArgv(): List<String> =
            listOf("pm", "grant", "--user", "0", pkg, perm)

        override fun undoCommand(): AllowedCommand = PmRevoke(pkg, perm)
    }

    data class PmRevoke(val pkg: String, val perm: String) : AllowedCommand() {
        override val commandName: String = "pm-revoke"
        override fun toArgv(): List<String> =
            listOf("pm", "revoke", "--user", "0", pkg, perm)

        override fun undoCommand(): AllowedCommand = PmGrant(pkg, perm)
    }

    data class AppOpsSet(val pkg: String, val op: String, val mode: String) :
        AllowedCommand() {
        override val commandName: String = "appops-set"
        override fun toArgv(): List<String> =
            listOf("appops", "set", "--user", "0", pkg, op, mode)
    }

    data class AppOpsGet(val pkg: String) : AllowedCommand() {
        override val commandName: String = "appops-get"
        override fun toArgv(): List<String> = listOf("appops", "get", pkg)
    }

    /**
     * W11.3 cross-app overview: `appops query-op <OP> <MODE>` prints
     * one package name per line for every package whose mode for the
     * op equals [mode] (AOSP `AppOpsService` shell `query-op` case),
     * or `No operations.` when none match. [mode] is required — the
     * AOSP default when it is omitted is MODE_IGNORED, which would
     * silently answer a different question than the caller asked
     * (the W11.3 overview queries `allow`). No `--user` flag: the
     * prompt's literal form, matching [AppOpsGet]. A query has no
     * undo ([undoCommand] stays null) and is never audit-logged as a
     * change (it changes nothing).
     */
    data class AppOpsQuery(val op: String, val mode: String) : AllowedCommand() {
        override val commandName: String = "appops-query"
        override fun toArgv(): List<String> = listOf("appops", "query-op", op, mode)
    }

    /**
     * Snapshot only (`logcat -d ...`) or clear (`logcat -c`).
     * Live streaming is NOT an exec: it needs its own AIDL stream
     * method in the user service, which W11.4 did NOT build (no
     * screen consumes it yet — see docs/blockers.md W11.4).
     * [args] must pass [CommandValidator] (buffer names, `-t N`,
     * `-v threadtime` only).
     */
    data class Logcat(val args: List<String>) : AllowedCommand() {
        override val commandName: String = "logcat"
        override fun toArgv(): List<String> = listOf("logcat") + args
    }

    data object DumpsysList : AllowedCommand() {
        override val commandName: String = "dumpsys-list"
        override fun toArgv(): List<String> = listOf("dumpsys", "-l")
    }

    /**
     * W11.4 — `dumpsys <service> [args]`. [service] must be a name
     * from the `dumpsys -l` list (never free text); [args] is empty
     * for most services and holds exactly one prompt-named subcommand
     * or package argument for the shortcuts in [DumpsysShortcuts]:
     * `activity processes`, `window displays`, `package <pkg>`,
     * `meminfo <pkg>`. [CommandValidator] only accepts args from
     * [CommandValidator.ALLOWED_DUMPSYS_ARGS] or valid package names.
     */
    data class Dumpsys(
        val service: String,
        val args: List<String> = emptyList()
    ) : AllowedCommand() {
        override val commandName: String = "dumpsys"
        override fun toArgv(): List<String> =
            listOf("dumpsys", service) + args
    }

    /**
     * W11.4 — `pidof <pkg>` prints the running pids of the package,
     * space-separated, one line (exit code 1 / empty output when the
     * package has no running process). This is how the Logcat viewer
     * maps a package to pids for its package filter — pids change on
     * every process restart, so the caller re-runs this whenever the
     * filter is (re-)applied. Read-only: it changes nothing, so the
     * validator checks format + installed only, NOT the deny-list —
     * the prompt's "Rubidium" crash chip needs `pidof` for Rubidium
     * itself, which is deny-listed for *changes*. No undo (nothing
     * to undo) and never audit-logged as a change.
     */
    data class PidOf(val pkg: String) : AllowedCommand() {
        override val commandName: String = "pidof"
        override fun toArgv(): List<String> = listOf("pidof", pkg)
    }

    /** `null` resets to the device default (`wm density reset`). */
    data class WmDensity(val value: Int?) : AllowedCommand() {
        override val commandName: String = "wm-density"
        override fun toArgv(): List<String> =
            if (value == null) listOf("wm", "density", "reset")
            else listOf("wm", "density", value.toString())
    }

    /** `null` resets to the device default (`wm size reset`). */
    data class WmSize(val value: String?) : AllowedCommand() {
        override val commandName: String = "wm-size"
        override fun toArgv(): List<String> =
            if (value == null) listOf("wm", "size", "reset")
            else listOf("wm", "size", value)
    }

    /**
     * First-time WRITE_SECURE_SETTINGS grant for Rubidium itself
     * (W11.3): `pm grant com.shabab.rubidium
     * android.permission.WRITE_SECURE_SETTINGS`. No `--user` flag —
     * the prompt's exact command.
     */
    data object GrantSelfWriteSecure : AllowedCommand() {
        override val commandName: String = "grant-self-write-secure"
        override fun toArgv(): List<String> = listOf(
            "pm", "grant", "com.shabab.rubidium",
            "android.permission.WRITE_SECURE_SETTINGS"
        )
    }

    /**
     * Debug-only (W11.1 acceptance check 3): runs `id` in the user
     * service and returns uid=2000 (shell) or 0 (root). Gated on
     * `BuildConfig.DEBUG` at the call site — never offered in release
     * builds.
     */
    data object Debug : AllowedCommand() {
        override val commandName: String = "debug-id"
        override fun toArgv(): List<String> = listOf("id")
    }
}

/**
 * Validates an [AllowedCommand] before it reaches the user service.
 * Returns the list of violations; empty means valid. Pure — the
 * [packageExists] lookup and the dynamic [protectedPackages] set are
 * injected so the rules are unit-testable without a PackageManager.
 *
 * @param packageExists true when the package is installed (checked
 *   against PackageManager by the caller).
 * @param protectedPackages packages that must never be touched, on top
 *   of the static deny-list: the current home app, default dialer,
 *   default SMS app and default keyboard, resolved by the caller.
 */
object CommandValidator {

    /** Package names must match this (W11 header rule, verbatim). */
    val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    /** Permission names use the same shape as package names. */
    private val PERMISSION_REGEX = PACKAGE_REGEX

    /** Hard deny-list (W11 header rule): never touch these, ever. */
    val STATIC_DENY_LIST: Set<String> = setOf(
        "com.shabab.rubidium", // this app
        "com.android.systemui", // System UI
        "com.android.settings", // Settings
        "android", // framework pseudo-package
        "com.android.phone", // telephony
        "com.android.server.telecom", // telecom service
        "com.google.android.gms", // Play services
        "com.google.android.gsf" // Google Services Framework
    )

    /** AppOps operations the Permission manager may change (W11.3). */
    val ALLOWED_APP_OPS: Set<String> = setOf(
        "SYSTEM_ALERT_WINDOW",
        "WRITE_SETTINGS",
        "GET_USAGE_STATS",
        "REQUEST_INSTALL_PACKAGES",
        "RUN_IN_BACKGROUND",
        "RUN_ANY_IN_BACKGROUND",
        "CAMERA",
        "RECORD_AUDIO",
        "COARSE_LOCATION",
        "FINE_LOCATION",
        "READ_CLIPBOARD"
    )

    /** Modes `appops set` accepts from us (W11.3). */
    val ALLOWED_APP_OP_MODES: Set<String> =
        setOf("allow", "ignore", "deny", "foreground")

    /** Logcat buffers selectable in the viewer (W11.4). */
    val ALLOWED_LOGCAT_BUFFERS: Set<String> =
        setOf("main", "system", "crash", "events", "radio")

    /** Subcommands `dumpsys <service>` accepts from us (W11.4). */
    val ALLOWED_DUMPSYS_ARGS: Set<String> = setOf("processes", "displays")

    /** Service names `dumpsys` accepts (W11.1); also the rule
     * [DumpsysParser] applies to `dumpsys -l` output, so a name
     * the list parser keeps always passes the validator. */
    val DUMPSYS_SERVICE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_.-]+$")
    private val WM_SIZE_REGEX = Regex("^\\d+x\\d+$")

    /** Characters that must never appear inside a single argv element. */
    private val FORBIDDEN_IN_TOKEN = setOf(
        ' ', '\t', '\n', '\r', ';', '&', '|', '$', '`', '\'', '"',
        '<', '>', '(', ')', '{', '}', '*', '?', '~', '#', '\\'
    )

    fun validate(
        command: AllowedCommand,
        packageExists: (String) -> Boolean = { true },
        protectedPackages: Set<String> = emptySet()
    ): List<String> {
        val errors = mutableListOf<String>()
        when (command) {
            is AllowedCommand.PmDisableUser -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
            }
            is AllowedCommand.PmEnable -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
            }
            is AllowedCommand.PmListDisabled -> Unit
            is AllowedCommand.PmUninstallKeepData -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
            }
            is AllowedCommand.PmInstallExisting -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
            }
            is AllowedCommand.PmGrant -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
                checkPermissionName(command.perm, errors)
            }
            is AllowedCommand.PmRevoke -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
                checkPermissionName(command.perm, errors)
            }
            is AllowedCommand.AppOpsSet -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
                if (command.op !in ALLOWED_APP_OPS) {
                    errors += "op ${command.op} is not in the AppOps allow-list"
                }
                if (command.mode !in ALLOWED_APP_OP_MODES) {
                    errors += "mode ${command.mode} is not an allowed AppOps mode"
                }
            }
            is AllowedCommand.AppOpsGet -> {
                checkPackage(command.pkg, packageExists, protectedPackages, errors)
            }
            is AllowedCommand.AppOpsQuery -> {
                // No package: query-op lists packages itself. Only the
                // op and the mode are validated, against the same
                // allow-lists as AppOpsSet.
                if (command.op !in ALLOWED_APP_OPS) {
                    errors += "op ${command.op} is not in the AppOps allow-list"
                }
                if (command.mode !in ALLOWED_APP_OP_MODES) {
                    errors += "mode ${command.mode} is not an allowed AppOps mode"
                }
            }
            is AllowedCommand.Logcat -> validateLogcatArgs(command.args, errors)
            is AllowedCommand.DumpsysList -> Unit
            is AllowedCommand.Dumpsys -> {
                val service = command.service
                if (!DUMPSYS_SERVICE_REGEX.matches(service) || ".." in service) {
                    errors += "dumpsys service name is invalid: $service"
                }
                for (arg in command.args) {
                    // Only the prompt's shortcuts produce args: a
                    // subcommand (activity processes, window displays)
                    // or a package argument — and a package argument
                    // only makes sense for `package` / `meminfo`, so
                    // it is existence-checked like any other package.
                    // Anything else — including a second service name
                    // smuggled in as an arg — is rejected.
                    when {
                        arg in ALLOWED_DUMPSYS_ARGS -> Unit
                        service in setOf("package", "meminfo") &&
                            PACKAGE_REGEX.matches(arg) -> {
                            if (!packageExists(arg)) {
                                errors += "dumpsys package argument is not installed: $arg"
                            }
                        }
                        else -> errors += "dumpsys argument is not allow-listed: $arg"
                    }
                }
            }
            is AllowedCommand.PidOf -> {
                // Read-only (see PidOf): format + installed only.
                // Deliberately NO deny-list / protected-packages check
                // — mapping Rubidium's own pid is a named W11.4
                // feature (the "Rubidium" crash chip).
                checkPackageReadOnly(command.pkg, packageExists, errors)
            }
            is AllowedCommand.WmDensity -> {
                val value = command.value
                if (value != null && (value < 120 || value > 1000)) {
                    errors += "density $value is outside 120..1000 dpi"
                }
            }
            is AllowedCommand.WmSize -> {
                val value = command.value
                if (value != null) {
                    if (!WM_SIZE_REGEX.matches(value)) {
                        errors += "size must be WIDTHxHEIGHT, got: $value"
                    } else {
                        val (w, h) = value.split("x").map { it.toInt() }
                        if (w < 100 || w > 10000 || h < 100 || h > 10000) {
                            errors += "size $value is outside 100..10000 px"
                        }
                    }
                }
            }
            is AllowedCommand.GrantSelfWriteSecure -> Unit
            is AllowedCommand.Debug -> Unit
        }
        // Defense-in-depth: no argv element may carry shell syntax,
        // even though no shell is ever involved.
        command.toArgv().forEach { token ->
            if (token.isEmpty() || token.any { it in FORBIDDEN_IN_TOKEN }) {
                errors += "argv token is rejected (empty or shell syntax): $token"
            }
        }
        return errors
    }

    /** Throws [IllegalArgumentException] when [validate] finds anything. */
    fun requireValid(
        command: AllowedCommand,
        packageExists: (String) -> Boolean = { true },
        protectedPackages: Set<String> = emptySet()
    ) {
        val errors = validate(command, packageExists, protectedPackages)
        require(errors.isEmpty()) {
            "AllowedCommand rejected: ${errors.joinToString("; ")}"
        }
    }

    private fun checkPackage(
        pkg: String,
        packageExists: (String) -> Boolean,
        protectedPackages: Set<String>,
        errors: MutableList<String>
    ) {
        if (!PACKAGE_REGEX.matches(pkg)) {
            errors += "package name is invalid: $pkg"
            return
        }
        if (pkg in STATIC_DENY_LIST) {
            errors += "package is deny-listed (protected): $pkg"
        }
        if (pkg in protectedPackages) {
            errors += "package is protected (home/dialer/SMS/keyboard): $pkg"
        }
        if (!packageExists(pkg)) {
            errors += "package is not installed: $pkg"
        }
    }

    /**
     * Read-only package check: format + installed, no deny-list.
     * Only for commands that cannot change anything ([PidOf]).
     * Anything that writes ([Pm*], [AppOpsSet]) must use
     * [checkPackage] instead.
     */
    private fun checkPackageReadOnly(
        pkg: String,
        packageExists: (String) -> Boolean,
        errors: MutableList<String>
    ) {
        if (!PACKAGE_REGEX.matches(pkg)) {
            errors += "package name is invalid: $pkg"
            return
        }
        if (!packageExists(pkg)) {
            errors += "package is not installed: $pkg"
        }
    }

    private fun checkPermissionName(perm: String, errors: MutableList<String>) {
        if (!PERMISSION_REGEX.matches(perm)) {
            errors += "permission name is invalid: $perm"
        }
    }

    private fun validateLogcatArgs(args: List<String>, errors: MutableList<String>) {
        if (args.isEmpty()) {
            errors += "logcat needs arguments (-d snapshot or -c clear)"
            return
        }
        if ("-d" !in args && "-c" !in args) {
            errors += "logcat via exec is snapshot (-d) or clear (-c) only; live streaming uses the W11.4 stream method"
        }
        var i = 0
        while (i < args.size) {
            when (val arg = args[i]) {
                "-d", "-c" -> Unit
                "-t" -> {
                    val n = args.getOrNull(i + 1)
                    if (n == null || !n.all { it.isDigit() } || n.toIntOrNull() !in 1..10000) {
                        errors += "-t needs a line count 1..10000 after it"
                    }
                    i++
                }
                "-v" -> {
                    if (args.getOrNull(i + 1) != "threadtime") {
                        errors += "-v only supports threadtime"
                    }
                    i++
                }
                "-b" -> {
                    val buffer = args.getOrNull(i + 1)
                    if (buffer !in ALLOWED_LOGCAT_BUFFERS) {
                        errors += "-b needs a buffer name: $ALLOWED_LOGCAT_BUFFERS"
                    }
                    i++
                }
                else -> errors += "logcat argument is not allow-listed: $arg"
            }
            i++
        }
    }
}
