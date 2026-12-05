package com.shabab.rubidium.data.di

import android.content.Context
import com.shabab.rubidium.data.AppRepository
import com.shabab.rubidium.data.CleanRepository
import com.shabab.rubidium.data.DataStorePreferencesRepository
import com.shabab.rubidium.data.DataStoreTestRepository
import com.shabab.rubidium.data.DataStoreUsedCheckRepository
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.FileRepository
import com.shabab.rubidium.data.HardwareRepository
import com.shabab.rubidium.data.ImeiStore
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.PreferencesRepository
import com.shabab.rubidium.data.RealDeviceIdentityRepository
import com.shabab.rubidium.data.ScreenshotRepository
import com.shabab.rubidium.data.SystemRepository
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.UsedCheckRepository
import com.shabab.rubidium.data.UsedPhoneRepository
import com.shabab.rubidium.data.UtilityRepository
import com.shabab.rubidium.data.fake.FakeAppRepository
import com.shabab.rubidium.data.fake.FakeCleanRepository
import com.shabab.rubidium.data.fake.FakeFileRepository
import com.shabab.rubidium.data.fake.FakeHardwareRepository
import com.shabab.rubidium.data.fake.FakeLabRepository
import com.shabab.rubidium.data.fake.FakeScreenshotRepository
import com.shabab.rubidium.data.fake.FakeSystemRepository
import com.shabab.rubidium.data.fake.FakeUsedPhoneRepository
import com.shabab.rubidium.data.fake.FakeUtilityRepository

class RubidiumContainer(context: Context) {
    private val appContext = context.applicationContext
    val preferencesRepository: PreferencesRepository = DataStorePreferencesRepository(appContext)
    val testRepository: TestRepository = DataStoreTestRepository(
        context = appContext,
        preferencesRepository = preferencesRepository
    )
    val usedCheckRepository: UsedCheckRepository = DataStoreUsedCheckRepository(appContext)
    val systemRepository: SystemRepository = FakeSystemRepository()
    val fileRepository: FileRepository = FakeFileRepository()
    val cleanRepository: CleanRepository = FakeCleanRepository()
    val screenshotRepository: ScreenshotRepository = FakeScreenshotRepository()
    val appRepository: AppRepository = FakeAppRepository()
    val hardwareRepository: HardwareRepository = FakeHardwareRepository()
    val labRepository: LabRepository = FakeLabRepository(
        context = appContext,
        preferencesRepository = preferencesRepository,
        testRepository = testRepository
    )
    val imeiStore: ImeiStore = ImeiStore(appContext)
    val deviceIdentityRepository: DeviceIdentityRepository = RealDeviceIdentityRepository(
        context = appContext,
        imeiStore = imeiStore
    )
    val usedPhoneRepository: UsedPhoneRepository = FakeUsedPhoneRepository(
        context = appContext,
        deviceIdentityRepository = deviceIdentityRepository,
        hardwareRepository = hardwareRepository,
        appRepository = appRepository,
        testRepository = testRepository
    )
    val utilityRepository: UtilityRepository = FakeUtilityRepository(
        preferencesRepository = preferencesRepository
    )
}
