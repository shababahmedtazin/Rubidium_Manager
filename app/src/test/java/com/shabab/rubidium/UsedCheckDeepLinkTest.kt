package com.shabab.rubidium

import com.shabab.rubidium.data.model.UsedCheckCatalog
import com.shabab.rubidium.data.model.UsedCheckMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finishing pass — the used-check tile deep links must resolve to
 * real wizard steps: "imei_locks" and "battery" are the step ids
 * the tiles navigate to, and the verdict is the buying wizard's
 * VERDICT phase. If a step id is ever renamed, this test fails
 * instead of a tile silently landing on the start screen.
 */
class UsedCheckDeepLinkTest {

    @Test
    fun `imei tile step exists in the buying wizard`() {
        val steps = UsedCheckCatalog.stepsFor(UsedCheckMode.BUYING)
        assertTrue(steps.any { it.id == "imei_locks" })
    }

    @Test
    fun `battery tile step exists in the buying wizard`() {
        val steps = UsedCheckCatalog.stepsFor(UsedCheckMode.BUYING)
        assertTrue(steps.any { it.id == "battery" })
    }

    @Test
    fun `buying wizard has nine steps`() {
        assertEquals(9, UsedCheckCatalog.stepsFor(UsedCheckMode.BUYING).size)
    }
}
