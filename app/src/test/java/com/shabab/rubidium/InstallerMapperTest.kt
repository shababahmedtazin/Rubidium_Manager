package com.shabab.rubidium

import com.shabab.rubidium.data.real.apps.InstallerMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallerMapperTest {

    @Test fun knownInstallersMap() {
        assertEquals("Google Play", InstallerMapper.mapInstaller("com.android.vending"))
        assertEquals("Galaxy Store", InstallerMapper.mapInstaller("com.sec.android.app.samsungapps"))
        assertEquals("GetApps", InstallerMapper.mapInstaller("com.xiaomi.mipicks"))
        assertEquals("Amazon Appstore", InstallerMapper.mapInstaller("com.amazon.venezia"))
        assertEquals("AppGallery", InstallerMapper.mapInstaller("com.huawei.appmarket"))
        assertEquals(
            "Installed from a file",
            InstallerMapper.mapInstaller("com.android.packageinstaller")
        )
        assertEquals(
            "Installed from a file",
            InstallerMapper.mapInstaller("com.google.android.packageinstaller")
        )
    }

    @Test fun unknownInstallerPassesThroughVerbatim() {
        assertEquals("org.fdroid.fdroid", InstallerMapper.mapInstaller("org.fdroid.fdroid"))
    }

    @Test fun nullInstallerIsUnknownAdb() {
        assertEquals("Unknown / ADB", InstallerMapper.mapInstaller(null))
    }

    @Test fun parseTableReadsFlatJson() {
        val table = InstallerMapper.parseTable(
            "{\"com.android.vending\":\"Google Play\",\"com.example.store\":\"Example Store\"}"
        )
        assertEquals("Google Play", table["com.android.vending"])
        assertEquals("Example Store", table["com.example.store"])
        assertEquals(2, table.size)
    }

    @Test fun parseTableRejectsBlankAndMalformed() {
        assertTrue(InstallerMapper.parseTable("").isEmpty())
        assertTrue(InstallerMapper.parseTable("   ").isEmpty())
        assertTrue(InstallerMapper.parseTable("{not json").isEmpty())
        assertTrue(InstallerMapper.parseTable("{\"a\":\"\"}").isEmpty())
    }

    @Test fun assetTableOverridesBuiltin() {
        val custom = mapOf("com.android.vending" to "Play Store (custom)")
        assertEquals(
            "Play Store (custom)",
            InstallerMapper.mapInstaller("com.android.vending", custom)
        )
    }
}
