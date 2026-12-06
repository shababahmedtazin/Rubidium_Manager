package com.shabab.rubidium

import com.shabab.rubidium.data.real.apps.ApkShareName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkShareNameTest {

    @Test
    fun plainLabelAndVersionPassThrough() {
        assertEquals("Firefox_124.0.apk", ApkShareName.shareFileName("Firefox", "124.0"))
    }

    @Test
    fun spacesAndSpecialCharsBecomeUnderscores() {
        assertEquals("My_App_1.0_beta.apk", ApkShareName.shareFileName("My App!", "1.0 beta"))
        assertEquals("Signal_Play_7.0.1.apk", ApkShareName.shareFileName("Signal (Play)", "7.0.1"))
    }

    @Test
    fun runsOfUnderscoresCollapseAndEdgesTrim() {
        assertEquals("App_1.apk", ApkShareName.shareFileName("...App...", "1"))
        assertEquals("a_b_1.apk", ApkShareName.shareFileName("a   b", "1"))
    }

    @Test
    fun emptySegmentsFallBackToApp() {
        assertEquals("app_app.apk", ApkShareName.shareFileName("", ""))
        assertEquals("app_1.apk", ApkShareName.shareFileName("!!!", "1"))
    }

    @Test
    fun longSegmentsAreCapped() {
        val long = "a".repeat(100)
        val name = ApkShareName.shareFileName(long, "1")
        assertTrue(name.length <= 64 + 1 + 2 + 4) // label cap + "_" + "1" + ".apk"
        assertTrue(name.endsWith("_1.apk"))
    }

    @Test
    fun digitsDotsAndDashesKept() {
        assertEquals("com.example.app_2.0-rc1.apk", ApkShareName.shareFileName("com.example.app", "2.0-rc1"))
    }
}
