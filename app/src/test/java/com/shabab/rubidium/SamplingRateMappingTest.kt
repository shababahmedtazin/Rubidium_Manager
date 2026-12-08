package com.shabab.rubidium

import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.data.model.SamplingRate
import com.shabab.rubidium.data.model.samplingRateToLab
import org.junit.Assert.assertEquals
import org.junit.Test

/** W10.6 — the Settings monitoring interval maps to the Lab rate by millis. */
class SamplingRateMappingTest {

    @Test
    fun `every settings interval maps to the same lab interval`() {
        assertEquals(LabSamplingRate.S_0_5, samplingRateToLab(SamplingRate.MS_500))
        assertEquals(LabSamplingRate.S_1, samplingRateToLab(SamplingRate.S_1))
        assertEquals(LabSamplingRate.S_2, samplingRateToLab(SamplingRate.S_2))
        assertEquals(LabSamplingRate.S_5, samplingRateToLab(SamplingRate.S_5))
    }
}
