package com.shabab.rubidium.data.power

/**
 * Power UI slice — parses a `power_log.undoCommand` argv string back
 * into the [AllowedCommand] it describes, so the Freezer/Debloater
 * History lists can offer Restore.
 *
 * The log stores the inverse command's argv joined with spaces (see
 * [PowerLogRepository.log]). This parser is strict: it only accepts
 * the exact argv shapes [AllowedCommand.toArgv] produces for the
 * undoable commands, validates package/permission/op/mode tokens
 * with the same rules as [CommandValidator], and returns null for
 * anything else — an unrecognized string is never executed, and the
 * UI then shows no Restore button for that row.
 *
 * Undo shapes handled (from `undoCommand()` + the AppOpsSet
 * runtime-state undo text the caller stores):
 * - `pm enable --user 0 <pkg>` → [AllowedCommand.PmEnable]
 * - `pm disable-user --user 0 <pkg>` → [AllowedCommand.PmDisableUser]
 * - `pm install-existing --user 0 <pkg>` → [AllowedCommand.PmInstallExisting]
 * - `pm uninstall -k --user 0 <pkg>` → [AllowedCommand.PmUninstallKeepData]
 * - `pm grant --user 0 <pkg> <perm>` → [AllowedCommand.PmGrant]
 * - `pm revoke --user 0 <pkg> <perm>` → [AllowedCommand.PmRevoke]
 * - `appops set --user 0 <pkg> <op> <mode>` → [AllowedCommand.AppOpsSet]
 * - `wm density reset` / `wm density <n>` → [AllowedCommand.WmDensity]
 * - `wm size reset` / `wm size <WxH>` → [AllowedCommand.WmSize]
 *
 * Deliberately NOT parsed (no undo exists for them): `logcat -c`,
 * `pidof`, `dumpsys`, `id`, and the `GrantSelfWriteSecure` grant
 * itself (restoring it would revoke a permission Rubidium needs).
 */
object PowerLogUndo {

    fun parse(argv: String): AllowedCommand? {
        // The log joins argv with single spaces; a stored string with
        // anything else in it (tabs, newlines) is not ours — reject.
        if (argv.isBlank() || argv.any { it == '\t' || it == '\n' || it == '\r' }) {
            return null
        }
        val tokens = argv.split(" ")
        if (tokens.any { it.isEmpty() }) return null
        return when (tokens.firstOrNull()) {
            "pm" -> parsePm(tokens)
            "appops" -> parseAppOps(tokens)
            "wm" -> parseWm(tokens)
            else -> null
        }
    }

    private fun parsePm(tokens: List<String>): AllowedCommand? {
        // All undoable pm forms carry "--user 0" after the verb,
        // except the uninstall form which has "-k" first.
        return when (tokens.getOrNull(1)) {
            "enable" -> {
                if (tokens.size != 5 || tokens[2] != "--user" || tokens[3] != "0") return null
                val pkg = tokens[4]
                if (!CommandValidator.PACKAGE_REGEX.matches(pkg)) return null
                AllowedCommand.PmEnable(pkg)
            }
            "disable-user" -> {
                if (tokens.size != 5 || tokens[2] != "--user" || tokens[3] != "0") return null
                val pkg = tokens[4]
                if (!CommandValidator.PACKAGE_REGEX.matches(pkg)) return null
                AllowedCommand.PmDisableUser(pkg)
            }
            "install-existing" -> {
                if (tokens.size != 5 || tokens[2] != "--user" || tokens[3] != "0") return null
                val pkg = tokens[4]
                if (!CommandValidator.PACKAGE_REGEX.matches(pkg)) return null
                AllowedCommand.PmInstallExisting(pkg)
            }
            "uninstall" -> {
                if (tokens.size != 6 || tokens[2] != "-k" || tokens[3] != "--user" || tokens[4] != "0") {
                    return null
                }
                val pkg = tokens[5]
                if (!CommandValidator.PACKAGE_REGEX.matches(pkg)) return null
                AllowedCommand.PmUninstallKeepData(pkg)
            }
            "grant", "revoke" -> {
                if (tokens.size != 6 || tokens[2] != "--user" || tokens[3] != "0") return null
                val pkg = tokens[4]
                val perm = tokens[5]
                if (!CommandValidator.PACKAGE_REGEX.matches(pkg)) return null
                if (!CommandValidator.PACKAGE_REGEX.matches(perm)) return null
                if (tokens[1] == "grant") AllowedCommand.PmGrant(pkg, perm)
                else AllowedCommand.PmRevoke(pkg, perm)
            }
            else -> null
        }
    }

    private fun parseAppOps(tokens: List<String>): AllowedCommand? {
        // `appops set --user 0 <pkg> <op> <mode>` — the only appops
        // form ever stored as an undo (the previous mode, captured
        // by the Permission manager before changing it).
        if (tokens.size != 7 || tokens[1] != "set" || tokens[2] != "--user" || tokens[3] != "0") {
            return null
        }
        val pkg = tokens[4]
        val op = tokens[5]
        val mode = tokens[6]
        if (!CommandValidator.PACKAGE_REGEX.matches(pkg)) return null
        if (op !in CommandValidator.ALLOWED_APP_OPS) return null
        if (mode !in CommandValidator.ALLOWED_APP_OP_MODES) return null
        return AllowedCommand.AppOpsSet(pkg, op, mode)
    }

    private fun parseWm(tokens: List<String>): AllowedCommand? {
        return when (tokens.getOrNull(1)) {
            "density" -> {
                if (tokens.size == 3 && tokens[2] == "reset") {
                    AllowedCommand.WmDensity(null)
                } else if (tokens.size == 3) {
                    val value = tokens[2].toIntOrNull() ?: return null
                    if (value < 120 || value > 1000) return null
                    AllowedCommand.WmDensity(value)
                } else {
                    null
                }
            }
            "size" -> {
                if (tokens.size == 3 && tokens[2] == "reset") {
                    AllowedCommand.WmSize(null)
                } else if (tokens.size == 3) {
                    val value = tokens[2]
                    if (!Regex("^\\d+x\\d+$").matches(value)) return null
                    val (w, h) = value.split("x").map { it.toInt() }
                    if (w < 100 || w > 10000 || h < 100 || h > 10000) return null
                    AllowedCommand.WmSize(value)
                } else {
                    null
                }
            }
            else -> null
        }
    }
}
