package com.shabab.rubidium

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shabab.rubidium.data.capability.CapabilitiesReport
import com.shabab.rubidium.data.capability.CapabilityId
import com.shabab.rubidium.data.capability.CapabilityProbe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Slice 0 — the capability probe must never crash and must report one result
 * per capability, with a status the rest of the app understands.
 * Runs on the JVM under Robolectric (no device needed).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CapabilityProbeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val probe = CapabilityProbe(context)

    @Test
    fun `probeAll returns one result per capability and never throws`() = runBlocking {
        val results = probe.probeAll()
        assertEquals(CapabilityId.entries.size, results.size)
        assertEquals(
            CapabilityId.entries.map { it.name }.toSet(),
            results.map { it.id }.toSet()
        )
    }

    @Test
    fun `every probe result has a known status`() = runBlocking {
        val valid = setOf("Available", "NeedsPermission", "Limited", "Unsupported")
        probe.probeAll().forEach { result ->
            assertTrue("Unexpected status ${result.status} for ${result.id}", result.status in valid)
            assertTrue(result.detail.isNotBlank())
        }
    }

    @Test
    fun `report JSON round-trips`() = runBlocking {
        val report = probe.probeReport()
        val json = CapabilityProbe.reportToJson(report)
        val decoded: CapabilitiesReport = CapabilityProbe.jsonToReport(json)
        assertEquals(report.generatedBy, decoded.generatedBy)
        assertEquals(report.capabilities.size, decoded.capabilities.size)
        assertEquals(
            report.capabilities.map { it.id },
            decoded.capabilities.map { it.id }
        )
        assertEquals(
            report.capabilities.map { it.status },
            decoded.capabilities.map { it.status }
        )
    }

    @Test
    fun `unprobed template covers every capability as Unknown`() {
        val template = CapabilityProbe.unprobedReport()
        assertEquals(CapabilityId.entries.size, template.capabilities.size)
        assertTrue(template.capabilities.all { it.status == "Unknown" })
        assertEquals(null, template.generatedAtEpochMs)
    }

    @Test
    fun `probeOne never throws for any capability`() {
        CapabilityId.entries.forEach { id ->
            val result = probe.probeOne(id)
            assertEquals(id.name, result.id)
        }
    }
}
