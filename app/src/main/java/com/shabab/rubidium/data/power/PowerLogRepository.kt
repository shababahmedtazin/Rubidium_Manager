package com.shabab.rubidium.data.power

import com.shabab.rubidium.data.local.PowerLogEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import kotlinx.coroutines.flow.Flow

/**
 * W11.1 — audit log for every privileged change (W11 header rule).
 * Every [PrivilegedShell.exec] writes one row, success or failure.
 * The viewer is NOT built here (data only — W11.2 shows the History
 * list from this table).
 *
 * `undoCommand` stores the inverse command's argv joined with spaces
 * (e.g. `pm enable --user 0 com.example.app`), or null when the undo
 * needs runtime state — for AppOpsSet the caller stores the previous
 * mode's full command instead.
 */
class PowerLogRepository(private val database: RubidiumDatabase) {

    suspend fun log(
        command: AllowedCommand,
        result: ShellResult,
        undoCommand: AllowedCommand? = null,
        undoCommandText: String? = null
    ) {
        val undoText = undoCommandText
            ?: undoCommand?.toArgv()?.joinToString(" ")
        database.powerLogDao().insert(
            PowerLogEntity(
                ts = System.currentTimeMillis(),
                command = command.commandName,
                args = command.toArgv().joinToString(" "),
                result = result.summary(),
                undoCommand = undoText
            )
        )
        runCatching { database.powerLogDao().prune() }
    }

    /**
     * Power UI slice — audit log for a change that has no
     * [AllowedCommand]: a Settings.* write from the Toggles tab
     * (animation scale, show touches, stay-awake, pointer location).
     * There is no exec and no shell result, so the caller passes the
     * plain strings. `undoText` is a human-readable restore note
     * (e.g. `settings.put Global window_animation_scale 1.0`) — it is
     * NOT parseable by [PowerLogUndo] and History Restore never
     * offers it; the Toggles tab's own "Reset to default" is the
     * undo path. Never pass a real AllowedCommand's argv here with a
     * fake command name: that would corrupt the audit log.
     */
    suspend fun logCustom(
        commandName: String,
        args: String,
        result: String,
        undoText: String? = null
    ) {
        database.powerLogDao().insert(
            PowerLogEntity(
                ts = System.currentTimeMillis(),
                command = commandName,
                args = args,
                result = result,
                undoCommand = undoText
            )
        )
        runCatching { database.powerLogDao().prune() }
    }

    fun history(): Flow<List<PowerLogEntity>> = database.powerLogDao().observeAll()

    suspend fun latest(limit: Int): List<PowerLogEntity> =
        database.powerLogDao().latest(limit)

    suspend fun clear() = database.powerLogDao().clearAll()
}
