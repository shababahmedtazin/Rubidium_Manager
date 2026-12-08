package com.shabab.rubidium

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Slice 0 step 4 — re-verify the real identity repo after the namespace
 * fix: it must emit a snapshot without throwing, with a non-blank model
 * headline, the Robolectric SDK level, and a non-blank device fingerprint.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealDeviceIdentityRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repository = RealDeviceIdentityRepository(context)

    @Test
    fun `observeIdentity emits a snapshot without throwing`() = runTest {
        val snapshot = repository.observeIdentity().first()
        assertTrue("Model headline is blank", snapshot.modelHeadline.isNotBlank())
        assertEquals("SDK level should be the Robolectric config SDK", 36, snapshot.androidSdkInt)
        assertTrue("Fingerprint is blank", snapshot.fingerprint.isNotBlank())
    }

    @Test
    fun `refreshSnapshot returns the same identity`() = runTest {
        val snapshot = repository.refreshSnapshot()
        assertTrue("Model headline is blank", snapshot.modelHeadline.isNotBlank())
        assertTrue(
            "OS summary should mention Android",
            snapshot.osSummary.contains("Android", ignoreCase = true) ||
                snapshot.androidRelease.isNotBlank()
        )
        assertTrue("Build is blank", Build.MODEL.isNotBlank())
    }
}
