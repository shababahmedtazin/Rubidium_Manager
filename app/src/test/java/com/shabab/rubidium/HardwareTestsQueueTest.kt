package com.shabab.rubidium

import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestItemUiState
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.TestGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Finishing pass — Diagnose tile queues: group queues and explicit test-id queues. */
class HardwareTestsQueueTest {

    private fun fullState(): HardwareTestSuiteState =
        HardwareTestSuiteState(
            items = HardwareTestCatalog.definitions.map { def ->
                HardwareTestItemUiState(def = def, latestResult = null, isSupported = true)
            }
        )

    private fun stateWithout(vararg unsupportedIds: String): HardwareTestSuiteState {
        val unsupported = unsupportedIds.toSet()
        return HardwareTestSuiteState(
            items = HardwareTestCatalog.definitions.map { def ->
                HardwareTestItemUiState(def = def, latestResult = null, isSupported = def.id !in unsupported)
            }
        )
    }

    @Test
    fun `screen group queue is the seven screen tests in catalog order`() {
        assertEquals(
            listOf(
                "lcd_color_dead_pixel", "multi_touch", "touch_drawing",
                "touch_pressure_size", "panel_type_check", "display_patterns", "burn_in_check"
            ),
            fullState().groupQueueIds(TestGroup.SCREEN)
        )
    }

    @Test
    fun `sound group queue is ten tests`() {
        assertEquals(10, fullState().groupQueueIds(TestGroup.SOUND_AND_FEEL).size)
    }

    @Test
    fun `connections group queue is ten tests`() {
        assertEquals(10, fullState().groupQueueIds(TestGroup.CONNECTIONS).size)
    }

    @Test
    fun `controls group queue is four tests`() {
        assertEquals(
            listOf("buttons", "fingerprint", "face_unlock", "programmable_keys"),
            fullState().groupQueueIds(TestGroup.CONTROLS)
        )
    }

    @Test
    fun `sensors group queue is nine tests`() {
        assertEquals(9, fullState().groupQueueIds(TestGroup.SENSORS).size)
    }

    @Test
    fun `group queue drops unsupported tests`() {
        assertEquals(
            listOf(
                "lcd_color_dead_pixel", "multi_touch", "touch_drawing",
                "panel_type_check", "display_patterns", "burn_in_check"
            ),
            stateWithout("touch_pressure_size").groupQueueIds(TestGroup.SCREEN)
        )
    }

    @Test
    fun `camera queue is preview plus flashlight`() {
        assertEquals(
            listOf("camera_preview", "flashlight"),
            fullState().testIdsQueue(HardwareTestCatalog.CAMERA_TEST_IDS)
        )
    }

    @Test
    fun `explicit queue drops unknown ids and unsupported tests, keeps order`() {
        assertEquals(
            listOf("camera_preview", "flashlight"),
            fullState().testIdsQueue(listOf("camera_preview", "bogus_id", "flashlight"))
        )
        assertEquals(
            listOf("camera_preview"),
            stateWithout("flashlight").testIdsQueue(listOf("camera_preview", "flashlight"))
        )
    }

    @Test
    fun `explicit queue of unknown ids only is empty`() {
        assertTrue(fullState().testIdsQueue(listOf("bogus_id", "also_bogus")).isEmpty())
    }

    @Test
    fun `camera queue ids are all in the catalog`() {
        HardwareTestCatalog.CAMERA_TEST_IDS.forEach { id ->
            assertTrue(HardwareTestCatalog.findById(id) != null)
        }
    }
}
