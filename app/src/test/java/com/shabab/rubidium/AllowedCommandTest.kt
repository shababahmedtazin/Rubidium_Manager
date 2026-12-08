package com.shabab.rubidium

import com.shabab.rubidium.data.power.AllowedCommand
import com.shabab.rubidium.data.power.CommandValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W11.1 — allow-list: argv shapes, validators, injection rejection, undo. */
class AllowedCommandTest {

    private val installed = setOf("com.example.app", "com.example.other")
    private val packageExists: (String) -> Boolean = { it in installed }
    private val protected = setOf("com.example.launcher", "com.example.dialer")

    private fun valid(command: AllowedCommand): Boolean =
        CommandValidator.validate(command, packageExists, protected).isEmpty()

    private fun errors(command: AllowedCommand): List<String> =
        CommandValidator.validate(command, packageExists, protected)

    @Test
    fun argvShapes() {
        assertEquals(
            listOf("pm", "disable-user", "--user", "0", "com.example.app"),
            AllowedCommand.PmDisableUser("com.example.app").toArgv()
        )
        assertEquals(
            listOf("pm", "enable", "--user", "0", "com.example.app"),
            AllowedCommand.PmEnable("com.example.app").toArgv()
        )
        assertEquals(
            listOf("pm", "list", "packages", "-d", "--user", "0"),
            AllowedCommand.PmListDisabled.toArgv()
        )
        assertEquals(
            listOf("pm", "uninstall", "-k", "--user", "0", "com.example.app"),
            AllowedCommand.PmUninstallKeepData("com.example.app").toArgv()
        )
        assertEquals(
            listOf("pm", "install-existing", "--user", "0", "com.example.app"),
            AllowedCommand.PmInstallExisting("com.example.app").toArgv()
        )
        assertEquals(
            listOf("pm", "grant", "--user", "0", "com.example.app", "android.permission.CAMERA"),
            AllowedCommand.PmGrant("com.example.app", "android.permission.CAMERA").toArgv()
        )
        assertEquals(
            listOf("appops", "set", "--user", "0", "com.example.app", "CAMERA", "ignore"),
            AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "ignore").toArgv()
        )
        assertEquals(
            listOf("appops", "get", "com.example.app"),
            AllowedCommand.AppOpsGet("com.example.app").toArgv()
        )
        assertEquals(
            listOf("appops", "query-op", "SYSTEM_ALERT_WINDOW", "allow"),
            AllowedCommand.AppOpsQuery("SYSTEM_ALERT_WINDOW", "allow").toArgv()
        )
        assertEquals(
            listOf("logcat", "-d", "-t", "200", "-v", "threadtime"),
            AllowedCommand.Logcat(listOf("-d", "-t", "200", "-v", "threadtime")).toArgv()
        )
        assertEquals(listOf("dumpsys", "-l"), AllowedCommand.DumpsysList.toArgv())
        assertEquals(listOf("dumpsys", "meminfo"), AllowedCommand.Dumpsys("meminfo").toArgv())
        assertEquals(
            listOf("dumpsys", "activity", "processes"),
            AllowedCommand.Dumpsys("activity", listOf("processes")).toArgv()
        )
        assertEquals(
            listOf("dumpsys", "package", "com.example.app"),
            AllowedCommand.Dumpsys("package", listOf("com.example.app")).toArgv()
        )
        assertEquals(listOf("pidof", "com.example.app"), AllowedCommand.PidOf("com.example.app").toArgv())
        assertEquals(listOf("wm", "density", "420"), AllowedCommand.WmDensity(420).toArgv())
        assertEquals(listOf("wm", "density", "reset"), AllowedCommand.WmDensity(null).toArgv())
        assertEquals(listOf("wm", "size", "1080x2400"), AllowedCommand.WmSize("1080x2400").toArgv())
        assertEquals(listOf("wm", "size", "reset"), AllowedCommand.WmSize(null).toArgv())
        assertEquals(
            listOf("pm", "grant", "com.shabab.rubidium", "android.permission.WRITE_SECURE_SETTINGS"),
            AllowedCommand.GrantSelfWriteSecure.toArgv()
        )
        assertEquals(listOf("id"), AllowedCommand.Debug.toArgv())
    }

    @Test
    fun validCommandsPass() {
        assertTrue(valid(AllowedCommand.PmDisableUser("com.example.app")))
        assertTrue(valid(AllowedCommand.PmListDisabled))
        assertTrue(valid(AllowedCommand.PmGrant("com.example.app", "android.permission.CAMERA")))
        assertTrue(valid(AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "ignore")))
        assertTrue(valid(AllowedCommand.AppOpsQuery("SYSTEM_ALERT_WINDOW", "allow")))
        assertTrue(valid(AllowedCommand.AppOpsQuery("GET_USAGE_STATS", "allow")))
        assertTrue(valid(AllowedCommand.Logcat(listOf("-d", "-t", "200"))))
        assertTrue(valid(AllowedCommand.Logcat(listOf("-c"))))
        assertTrue(valid(AllowedCommand.Dumpsys("batterystats")))
        assertTrue(valid(AllowedCommand.WmDensity(420)))
        assertTrue(valid(AllowedCommand.WmDensity(null)))
        assertTrue(valid(AllowedCommand.GrantSelfWriteSecure))
        assertTrue(valid(AllowedCommand.Debug))
    }

    @Test
    fun invalidPackageNamesRejected() {
        assertFalse(valid(AllowedCommand.PmDisableUser("com..app")))
        assertFalse(valid(AllowedCommand.PmDisableUser("1com.app")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.app; rm -rf /")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.app && id")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.app`id`")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.app\$HOME")))
    }

    @Test
    fun denyListedPackagesRejected() {
        assertFalse(valid(AllowedCommand.PmDisableUser("com.shabab.rubidium")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.android.systemui")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.android.settings")))
        assertFalse(valid(AllowedCommand.PmDisableUser("android")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.android.phone")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.google.android.gms")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.google.android.gsf")))
        assertFalse(valid(AllowedCommand.PmUninstallKeepData("com.android.systemui")))
    }

    @Test
    fun protectedDynamicPackagesRejected() {
        assertFalse(valid(AllowedCommand.PmDisableUser("com.example.launcher")))
        assertFalse(valid(AllowedCommand.PmDisableUser("com.example.dialer")))
    }

    @Test
    fun uninstalledPackageRejected() {
        val errs = errors(AllowedCommand.PmDisableUser("com.example.ghost"))
        assertTrue(errs.any { it.contains("not installed") })
    }

    @Test
    fun invalidPermissionNamesRejected() {
        assertFalse(valid(AllowedCommand.PmGrant("com.example.app", "CAMERA")))
        assertFalse(valid(AllowedCommand.PmGrant("com.example.app", "android.permission.CAMERA;id")))
    }

    @Test
    fun appOpsAllowListEnforced() {
        assertFalse(valid(AllowedCommand.AppOpsSet("com.example.app", "READ_SMS", "allow")))
        assertFalse(valid(AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "block")))
        assertFalse(valid(AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "default")))
        assertTrue(valid(AllowedCommand.AppOpsSet("com.example.app", "READ_CLIPBOARD", "foreground")))
    }

    @Test
    fun appOpsQueryValidated() {
        // Op and mode use the same allow-lists as AppOpsSet.
        assertFalse(valid(AllowedCommand.AppOpsQuery("READ_SMS", "allow")))
        assertFalse(valid(AllowedCommand.AppOpsQuery("CAMERA", "block")))
        // "default" is a real appops mode but not one we ever set or
        // query for: the overview asks for "allow" explicitly.
        assertFalse(valid(AllowedCommand.AppOpsQuery("CAMERA", "default")))
        assertFalse(valid(AllowedCommand.AppOpsQuery("CAMERA", "errored")))
        // A query has no undo and needs no package.
        assertEquals(null, AllowedCommand.AppOpsQuery("CAMERA", "allow").undoCommand())
    }

    @Test
    fun logcatArgsValidated() {
        // No -d/-c: live streaming is not an exec.
        assertFalse(valid(AllowedCommand.Logcat(listOf("-v", "threadtime"))))
        assertFalse(valid(AllowedCommand.Logcat(emptyList())))
        // -t needs a count in range.
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "-t"))))
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "-t", "0"))))
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "-t", "99999"))))
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "-t", "abc"))))
        // -v only supports threadtime; -b only known buffers.
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "-v", "brief"))))
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "-b", "kernel"))))
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "-b"))))
        // Free text is never allow-listed.
        assertFalse(valid(AllowedCommand.Logcat(listOf("-d", "AndroidRuntime"))))
        assertTrue(valid(AllowedCommand.Logcat(listOf("-d", "-b", "crash", "-t", "50"))))
    }

    @Test
    fun dumpsysNamesValidated() {
        assertFalse(valid(AllowedCommand.Dumpsys("../etc/passwd")))
        assertFalse(valid(AllowedCommand.Dumpsys("mem info")))
        assertFalse(valid(AllowedCommand.Dumpsys("a/b")))
        assertTrue(valid(AllowedCommand.Dumpsys("package")))
    }

    @Test
    fun dumpsysArgsValidated() {
        // The prompt's shortcuts only.
        assertTrue(valid(AllowedCommand.Dumpsys("activity", listOf("processes"))))
        assertTrue(valid(AllowedCommand.Dumpsys("window", listOf("displays"))))
        assertTrue(valid(AllowedCommand.Dumpsys("package", listOf("com.example.app"))))
        assertTrue(valid(AllowedCommand.Dumpsys("meminfo", listOf("com.example.app"))))
        // Unknown subcommand, a service name smuggled in as an arg,
        // and injection are all rejected.
        assertFalse(valid(AllowedCommand.Dumpsys("activity", listOf("activities"))))
        assertFalse(valid(AllowedCommand.Dumpsys("activity", listOf("activity"))))
        assertFalse(valid(AllowedCommand.Dumpsys("activity", listOf("processes;id"))))
        assertFalse(valid(AllowedCommand.Dumpsys("package", listOf("com..app"))))
        assertFalse(valid(AllowedCommand.Dumpsys("package", listOf("com.example.ghost"))))
        // A package argument only belongs to package / meminfo.
        assertFalse(valid(AllowedCommand.Dumpsys("battery", listOf("com.example.app"))))
        assertFalse(valid(AllowedCommand.Dumpsys("activity", listOf("com.example.app"))))
    }

    @Test
    fun pidOfValidated() {
        assertTrue(valid(AllowedCommand.PidOf("com.example.app")))
        assertFalse(valid(AllowedCommand.PidOf("com..app")))
        assertFalse(valid(AllowedCommand.PidOf("com.example.ghost")))
        assertFalse(valid(AllowedCommand.PidOf("com.example.app;id")))
        // Read-only exemption (W11.4): the deny-list and the dynamic
        // protected set do NOT block pidof — mapping Rubidium's own
        // pid is a named feature (the "Rubidium" crash chip), and
        // pidof cannot change anything. Proven with a packageExists
        // that reports the deny-listed package as installed.
        val alwaysInstalled: (String) -> Boolean = { true }
        assertTrue(
            CommandValidator.validate(
                AllowedCommand.PidOf("com.shabab.rubidium"),
                alwaysInstalled, protected
            ).isEmpty()
        )
        assertTrue(
            CommandValidator.validate(
                AllowedCommand.PidOf("com.example.launcher"),
                alwaysInstalled, protected
            ).isEmpty()
        )
        // ...while the same packages stay blocked for writes.
        assertFalse(valid(AllowedCommand.PmDisableUser("com.shabab.rubidium")))
        // A pidof query has no undo and changes nothing.
        assertEquals(null, AllowedCommand.PidOf("com.example.app").undoCommand())
    }

    @Test
    fun wmBoundsValidated() {
        assertFalse(valid(AllowedCommand.WmDensity(50)))
        assertFalse(valid(AllowedCommand.WmDensity(5000)))
        assertTrue(valid(AllowedCommand.WmDensity(120)))
        assertTrue(valid(AllowedCommand.WmDensity(1000)))
        assertFalse(valid(AllowedCommand.WmSize("abc")))
        assertFalse(valid(AllowedCommand.WmSize("1080*2400")))
        assertFalse(valid(AllowedCommand.WmSize("10x10")))
    }

    @Test
    fun undoMapping() {
        assertEquals(
            AllowedCommand.PmEnable("com.example.app"),
            AllowedCommand.PmDisableUser("com.example.app").undoCommand()
        )
        assertEquals(
            AllowedCommand.PmDisableUser("com.example.app"),
            AllowedCommand.PmEnable("com.example.app").undoCommand()
        )
        assertEquals(
            AllowedCommand.PmInstallExisting("com.example.app"),
            AllowedCommand.PmUninstallKeepData("com.example.app").undoCommand()
        )
        assertEquals(
            AllowedCommand.PmRevoke("com.example.app", "android.permission.CAMERA"),
            AllowedCommand.PmGrant("com.example.app", "android.permission.CAMERA").undoCommand()
        )
        // AppOpsSet undo needs the previous mode (runtime state): null here.
        assertEquals(
            null,
            AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "ignore").undoCommand()
        )
        assertEquals(null, AllowedCommand.PmListDisabled.undoCommand())
    }

    @Test
    fun requireValidThrowsWithReason() {
        try {
            CommandValidator.requireValid(
                AllowedCommand.PmDisableUser("com.android.systemui"),
                packageExists, protected
            )
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("deny-listed"))
        }
    }

    @Test
    fun exhaustivenessEverySubclassHasArgv() {
        // Pin the allow-list: every command below must produce argv.
        // When W11.3/W11.4 add subclasses, add their argv cases here.
        val all: List<AllowedCommand> = listOf(
            AllowedCommand.PmDisableUser("com.example.app"),
            AllowedCommand.PmEnable("com.example.app"),
            AllowedCommand.PmListDisabled,
            AllowedCommand.PmUninstallKeepData("com.example.app"),
            AllowedCommand.PmInstallExisting("com.example.app"),
            AllowedCommand.PmGrant("com.example.app", "android.permission.CAMERA"),
            AllowedCommand.PmRevoke("com.example.app", "android.permission.CAMERA"),
            AllowedCommand.AppOpsSet("com.example.app", "CAMERA", "allow"),
            AllowedCommand.AppOpsGet("com.example.app"),
            AllowedCommand.AppOpsQuery("SYSTEM_ALERT_WINDOW", "allow"),
            AllowedCommand.Logcat(listOf("-d")),
            AllowedCommand.DumpsysList,
            AllowedCommand.Dumpsys("meminfo"),
            AllowedCommand.Dumpsys("activity", listOf("processes")),
            AllowedCommand.PidOf("com.example.app"),
            AllowedCommand.WmDensity(420),
            AllowedCommand.WmSize("1080x2400"),
            AllowedCommand.GrantSelfWriteSecure,
            AllowedCommand.Debug
        )
        assertEquals(19, all.size)
        for (command in all) {
            assertTrue(command.toArgv().isNotEmpty())
            assertTrue(command.commandName.isNotBlank())
        }
    }
}
