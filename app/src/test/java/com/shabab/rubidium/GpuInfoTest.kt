package com.shabab.rubidium

import com.shabab.rubidium.data.real.gpu.GpuInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** W3.3 — pure GPU parsers. */
class GpuInfoTest {

    @Test
    fun `parse Adreno GL_VERSION`() {
        val parsed = GpuInfo.parseGlVersion(
            "OpenGL ES 3.2 V@0615.0 (GIT@4c8a91e, 2026-01-18)"
        )
        assertEquals("OpenGL ES 3.2", parsed.esVersion)
        assertEquals("V@0615.0 (GIT@4c8a91e, 2026-01-18)", parsed.driverBuildAndDate)
    }

    @Test
    fun `parse GL_VERSION without driver part`() {
        val parsed = GpuInfo.parseGlVersion("OpenGL ES 2.0")
        assertEquals("OpenGL ES 2.0", parsed.esVersion)
        assertEquals("—", parsed.driverBuildAndDate)
    }

    @Test
    fun `parse garbage GL_VERSION yields dashes`() {
        val parsed = GpuInfo.parseGlVersion("not a version string")
        assertEquals("—", parsed.esVersion)
        assertEquals("—", parsed.driverBuildAndDate)
        assertEquals("—", GpuInfo.parseGlVersion("").esVersion)
    }

    @Test
    fun `decode Vulkan version int`() {
        // (1<<22) | (3<<12) | 284 = Vulkan 1.3.284.
        val version = (1 shl 22) or (3 shl 12) or 284
        assertEquals("1.3.284", GpuInfo.decodeVulkanVersion(version))
        assertEquals("1.0.0", GpuInfo.decodeVulkanVersion(1 shl 22))
    }

    @Test
    fun `decode reqGlEsVersion hex`() {
        assertEquals("3.2", GpuInfo.decodeReqGlEsVersion(0x30002))
        assertEquals("3.0", GpuInfo.decodeReqGlEsVersion(0x30000))
        assertEquals("2.0", GpuInfo.decodeReqGlEsVersion(0x20000))
    }

    @Test
    fun `parse extensions sorted and de-duplicated`() {
        val parsed = GpuInfo.parseExtensions(
            "GL_EXT_b GL_OES_a GL_EXT_b  GL_KHR_c"
        )
        assertEquals(listOf("GL_EXT_b", "GL_KHR_c", "GL_OES_a"), parsed)
        assertEquals(emptyList<String>(), GpuInfo.parseExtensions(null))
        assertEquals(emptyList<String>(), GpuInfo.parseExtensions("   "))
    }
}
