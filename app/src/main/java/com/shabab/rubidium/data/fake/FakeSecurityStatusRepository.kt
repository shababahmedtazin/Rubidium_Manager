package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.SecurityStatus
import com.shabab.rubidium.data.SecurityStatusRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

/**
 * W2.4 — canned Security status, used by previews and by the
 * Simulate-availability dev setting. The patch date is always 45 days
 * before today so the age and the date agree.
 */
class FakeSecurityStatusRepository : SecurityStatusRepository {

    override fun observeSecurityStatus(): Flow<SecurityStatus> = flowOf(
        SecurityStatus(
            patchAgeDays = 45L,
            patchDate = LocalDate.now().minusDays(45).toString(),
            bootloaderLocked = true,
            developerOptionsOn = false,
            usbDebuggingOn = false
        )
    )
}
