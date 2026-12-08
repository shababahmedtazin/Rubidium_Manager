package com.shabab.rubidium

import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.PowerLogUndo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Power UI slice — [PowerLogUndo] round-trips every undoable
 * command's argv and rejects everything that is not exactly one.
 */
class PowerLogUndoTest {

    @Test
    fun pmEnableRoundTrips() {
        assertEquals(
            AllowedCommand.PmEnable("com.example.app"),
            PowerLogUndo.parse("pm enable --user 0 com.example.app")
        )
    }

    @Test
    fun pmDisableUserRoundTrips() {
        assertEquals(
            AllowedCommand.PmDisableUser("com.example.app"),
            PowerLogUndo.parse("pm disable-user --user 0 com.example.app")
        )
    }

    @Test
    fun pmInstallExistingRoundTrips() {
        assertEquals(
            AllowedCommand.PmInstallExisting("com.example.app"),
            PowerLogUndo.parse("pm install-existing --user 0 com.example.app")
        )
    }

    @Test
    fun pmUninstallKeepDataRoundTrips() {
        assertEquals(
            AllowedCommand.PmUninstallKeepData("com.example.app"),
            PowerLogUndo.parse("pm uninstall -k --user 0 com.example.app")
        )
    }

    @Test
    fun pmGrantAndRevokeRoundTrip() {
        assertEquals(
            AllowedCommand.PmGrant("com.example.app", "android.permission.CAMERA"),
            PowerLogUndo.parse("pm grant --user 0 com.example.app android.permission.CAMERA")
        )
        assertEquals(
            AllowedCommand.PmRevoke("com.example.app", "android.permission.CAMERA"),
            PowerLogUndo.parse("pm revoke --user 0 com.example.app android.permission.CAMERA")
        )
    }

    @Test
    fun appOpsSetRoundTrips() {
        assertEquals(
            AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "ignore"),
            PowerLogUndo.parse("appops set --user 0 com.example.app CAMERA ignore")
        )
    }

    @Test
    fun wmDensityAndSizeRoundTrip() {
        assertEquals(AllowedCommand.WmDensity(null), PowerLogUndo.parse("wm density reset"))
        assertEquals(AllowedCommand.WmDensity(420), PowerLogUndo.parse("wm density 420"))
        assertEquals(AllowedCommand.WmSize(null), PowerLogUndo.parse("wm size reset"))
        assertEquals(AllowedCommand.WmSize("1080x2400"), PowerLogUndo.parse("wm size 1080x2400"))
    }

    @Test
    fun rejectsUnknownCommands() {
        assertNull(PowerLogUndo.parse("rm -rf /"))
        assertNull(PowerLogUndo.parse("logcat -c"))
        assertNull(PowerLogUndo.parse("pidof com.example.app"))
        assertNull(PowerLogUndo.parse("dumpsys battery"))
        assertNull(PowerLogUndo.parse("id"))
        assertNull(PowerLogUndo.parse("pm grant com.shabab.rubidium android.permission.WRITE_SECURE_SETTINGS"))
    }

    @Test
    fun rejectsWrongArityAndBadPackages() {
        assertNull(PowerLogUndo.parse("pm enable com.example.app"))
        assertNull(PowerLogUndo.parse("pm enable --user 0"))
        assertNull(PowerLogUndo.parse("pm enable --user 0 com.example.app extra"))
        assertNull(PowerLogUndo.parse("pm enable --user 0 not a package"))
        assertNull(PowerLogUndo.parse("pm enable --user 0 com.example.app; rm -rf /"))
        assertNull(PowerLogUndo.parse("appops set --user 0 com.example.app CAMERA bogus"))
        assertNull(PowerLogUndo.parse("appops set --user 0 com.example.app NOT_AN_OP allow"))
        assertNull(PowerLogUndo.parse("wm density 50"))
        assertNull(PowerLogUndo.parse("wm density abc"))
        assertNull(PowerLogUndo.parse("wm size 1080"))
    }

    @Test
    fun rejectsWhitespaceTricks() {
        assertNull(PowerLogUndo.parse("pm  enable --user 0 com.example.app"))
        assertNull(PowerLogUndo.parse("pm enable --user 0 com.example.app\n"))
        assertNull(PowerLogUndo.parse(""))
        assertNull(PowerLogUndo.parse("   "))
    }

    @Test
    fun everyUndoableCommandRoundTripsThroughItsOwnArgv() {
        // The parser must accept exactly what toArgv() produces for
        // every command that has an undo — if a new undoable command
        // is added, this test forces its argv shape to be handled.
        val commands: List<AllowedCommand> = listOf(
            AllowedCommand.PmDisableUser("com.example.app"),
            AllowedCommand.PmEnable("com.example.app"),
            AllowedCommand.PmUninstallKeepData("com.example.app"),
            AllowedCommand.PmInstallExisting("com.example.app"),
            AllowedCommand.PmGrant("com.example.app", "android.permission.CAMERA"),
            AllowedCommand.PmRevoke("com.example.app", "android.permission.CAMERA"),
            AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "deny"),
            AllowedCommand.WmDensity(null),
            AllowedCommand.WmDensity(420),
            AllowedCommand.WmSize(null),
            AllowedCommand.WmSize("1080x2400")
        )
        for (command in commands) {
            val undo = command.undoCommand()
            if (undo != null) {
                assertEquals(undo, PowerLogUndo.parse(undo.toArgv().joinToString(" ")))
            }
            // AppOpsSet has no static undo — its runtime undo text is
            // the same argv shape; parse it directly.
            if (command is AllowedCommand.AppOpsSet) {
                assertEquals(command, PowerLogUndo.parse(command.toArgv().joinToString(" ")))
            }
        }
    }
}
