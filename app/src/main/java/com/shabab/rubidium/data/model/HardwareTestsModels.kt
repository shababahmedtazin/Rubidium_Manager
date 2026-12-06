package com.shabab.rubidium.data.model

import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.serialization.Serializable

enum class TestGroup(val title: String, val sortOrder: Int) {
    SCREEN("Screen", 0),
    SOUND_AND_FEEL("Sound and feel", 1),
    SENSORS("Sensors", 2),
    CONTROLS("Controls", 3),
    CONNECTIONS("Connections", 4),
    PERFORMANCE("Performance", 5)
}

@Serializable
enum class TestStatus(val label: String) {
    UNTESTED("Untested"),
    PASS("Pass"),
    FAIL("Fail"),
    SKIPPED("Skipped"),
    NOT_SUPPORTED("Not supported")
}

@Serializable
data class TestResult(
    val testId: String,
    val status: TestStatus,
    val timestamp: Long,
    val note: String? = null,
    val measuredValues: Map<String, String> = emptyMap()
)

@Serializable
data class DiagnosticRunRecord(
    val runId: String,
    val timestamp: Long,
    val passCount: Int,
    val failCount: Int,
    val skippedCount: Int,
    val notSupportedCount: Int,
    val totalCount: Int,
    val resultsSnapshot: Map<String, TestStatus> = emptyMap()
)

@Serializable
data class BenchmarkRunEntry(
    val testId: String,
    val timestamp: Long,
    val primaryScore: Float,
    val primaryLabel: String,
    val secondaryLabel: String? = null,
    val measuredValues: Map<String, String> = emptyMap()
)

data class HardwareTestDef(
    val id: String,
    val title: String,
    val shortDescription: String,
    val whatItChecks: String,
    val requirements: List<String>,
    val group: TestGroup,
    val shape: RubidiumShape,
    val isFullscreenImmersive: Boolean = false,
    val requiredPermission: String? = null
)

data class HardwareTestItemUiState(
    val def: HardwareTestDef,
    val latestResult: TestResult? = null,
    val isSupported: Boolean = true
) {
    val effectiveStatus: TestStatus
        get() = when {
            !isSupported -> TestStatus.NOT_SUPPORTED
            latestResult != null -> latestResult.status
            else -> TestStatus.UNTESTED
        }

    val lastRunTimestamp: Long?
        get() = latestResult?.timestamp
}

enum class DiagnosticPreset(val title: String, val subtitle: String) {
    QUICK_CHECK(
        title = "Quick check (~3 min)",
        subtitle = "13 essential checks: display, audio, haptics, sensors, camera, fingerprint & charger"
    ),
    FULL(
        title = "Full diagnostic",
        subtitle = "All supported hardware checks (excludes heavy Performance & Stress tests)"
    ),
    CUSTOM(
        title = "Custom selection",
        subtitle = "Choose specific supported checks to include in this run"
    )
}

data class HardwareTestSuiteState(
    val items: List<HardwareTestItemUiState>,
    val history: List<DiagnosticRunRecord> = emptyList(),
    val benchmarkHistory: Map<String, List<BenchmarkRunEntry>> = emptyMap(),
    val availability: LabAvailability = LabAvailability.Available
) {
    val supportedItems: List<HardwareTestItemUiState> get() = items.filter { it.isSupported }
    val allDefinedCount: Int get() = items.size
    val totalCount: Int get() = supportedItems.size
    val testedCount: Int
        get() = supportedItems.count {
            it.effectiveStatus == TestStatus.PASS ||
                it.effectiveStatus == TestStatus.FAIL ||
                it.effectiveStatus == TestStatus.SKIPPED
        }
    val passCount: Int get() = supportedItems.count { it.effectiveStatus == TestStatus.PASS }
    val failCount: Int get() = supportedItems.count { it.effectiveStatus == TestStatus.FAIL }
    val skippedCount: Int get() = supportedItems.count { it.effectiveStatus == TestStatus.SKIPPED }
    val notSupportedCount: Int get() = items.count { it.effectiveStatus == TestStatus.NOT_SUPPORTED }
    val failedTestIds: List<String> get() = supportedItems.filter { it.effectiveStatus == TestStatus.FAIL }.map { it.def.id }
    val supportedQueueIds: List<String> get() = supportedItems.map { it.def.id }
    /** Supported sensor-group tests, catalog order — the "Test all sensors" chain. */
    val sensorQueueIds: List<String>
        get() = supportedItems
            .filter { it.def.group == TestGroup.SENSORS }
            .map { it.def.id }
    /**
     * Supported tests in one catalog [group], catalog order — the
     * queue a Diagnose "Test one part" tile starts.
     */
    fun groupQueueIds(group: TestGroup): List<String> =
        supportedItems.filter { it.def.group == group }.map { it.def.id }
    /**
     * Queue from an explicit list of test ids (e.g. the Cameras
     * tile: camera preview + flashlight, which no single catalog
     * group covers). Ids that are not in the catalog or not
     * supported on this device are dropped, order preserved.
     */
    fun testIdsQueue(testIds: List<String>): List<String> =
        testIds.filter { id ->
            HardwareTestCatalog.findById(id) != null &&
                supportedItems.any { it.def.id == id }
        }
    val fullDiagnosticQueueIds: List<String>
        get() = supportedItems
            .filter { it.def.group != TestGroup.PERFORMANCE }
            .map { it.def.id }
    val quickCheckQueueIds: List<String>
        get() {
            val supportedSet = supportedItems.map { it.def.id }.toHashSet()
            return HardwareTestCatalog.QUICK_CHECK_TEST_IDS.filter { it in supportedSet }
        }
    val groupedItems: Map<TestGroup, List<HardwareTestItemUiState>>
        get() = TestGroup.entries
            .sortedBy { it.sortOrder }
            .associateWith { grp -> items.filter { it.def.group == grp } }
            .filterValues { it.isNotEmpty() }
}

object HardwareTestCatalog {
    val QUICK_CHECK_TEST_IDS: List<String> = listOf(
        "lcd_color_dead_pixel",
        "multi_touch",
        "touch_drawing",
        "speaker",
        "microphone",
        "vibration",
        "flashlight",
        "accelerometer",
        "proximity",
        "buttons",
        "camera_preview",
        "fingerprint",
        "charger"
    )

    /**
     * The Cameras tile runs these two tests as one queue: the camera
     * preview test (lens switching + focus) and the flashlight test.
     * camera_preview is catalog-grouped under CONNECTIONS and
     * flashlight under SOUND_AND_FEEL, so no single TestGroup covers
     * the tile — the queue is the grouping.
     */
    val CAMERA_TEST_IDS: List<String> = listOf("camera_preview", "flashlight")
    val definitions: List<HardwareTestDef> = listOf(
        // Screen (7)
        HardwareTestDef(
            id = "lcd_color_dead_pixel",
            title = "LCD color and dead pixel",
            shortDescription = "9 solid color fields with 8x pixel loupe",
            whatItChecks = "Checks display uniformity and subpixel illumination across full-screen White, Black, Red, Green, Blue, Cyan, Magenta, Yellow, and 50% gray fields.",
            requirements = listOf(
                "Set brightness to max and look for dots that stay a different color.",
                "Tap or swipe to advance colors; long-press for an 8x pixel loupe."
            ),
            group = TestGroup.SCREEN,
            shape = RubidiumShape.GEM,
            isFullscreenImmersive = true
        ),
        HardwareTestDef(
            id = "multi_touch",
            title = "Multi-touch",
            shortDescription = "Simultaneous finger tracking & pointer IDs",
            whatItChecks = "Checks simultaneous multi-finger tracking with pointer ID, pressure, and contact size readouts.",
            requirements = listOf("Full-screen touch canvas", "Place up to 5 or more fingers at once"),
            group = TestGroup.SCREEN,
            shape = RubidiumShape.SOFT_BURST,
            isFullscreenImmersive = true
        ),
        HardwareTestDef(
            id = "touch_drawing",
            title = "Touch drawing",
            shortDescription = "Edge-to-edge digitizer grid & target trace",
            whatItChecks = "Checks continuous touch tracking and dead zones across every edge, corner, diagonal, and center arc.",
            requirements = listOf("Full-screen touch canvas", "Swipe across edges and corners to reach 99%"),
            group = TestGroup.SCREEN,
            shape = RubidiumShape.COOKIE_9,
            isFullscreenImmersive = true
        ),
        HardwareTestDef(
            id = "touch_pressure_size",
            title = "Touch pressure and size",
            shortDescription = "Live contact pressure levels, area size & bar",
            whatItChecks = "Measures live touch pressure values and contact area size to check whether the digitizer reports multi-level force sensitivity.",
            requirements = listOf(
                "Press lightly, firmly, and hard on the test pad to reach 3 distinct levels",
                "Most capacitive touchscreens report fixed pressure (tap Not pressure sensitive)"
            ),
            group = TestGroup.SCREEN,
            shape = RubidiumShape.CLOVER_4,
            isFullscreenImmersive = false
        ),
        HardwareTestDef(
            id = "panel_type_check",
            title = "Panel type check",
            shortDescription = "Estimated OLED vs LCD backlight & ABL check",
            whatItChecks = "Checks black-level edge glow and white/black brightness pulsing to estimate LCD vs OLED panel behavior.",
            requirements = listOf("Dimmed room recommended", "Estimate only — based on visual inspection"),
            group = TestGroup.SCREEN,
            shape = RubidiumShape.PENTAGON,
            isFullscreenImmersive = true
        ),
        HardwareTestDef(
            id = "display_patterns",
            title = "Display patterns",
            shortDescription = "Banding gradients, grayscale steps, color bars & 120 Hz bar",
            whatItChecks = "Checks gradient banding, 16-step grayscale, SMPTE color bars, and high-refresh moving bar clarity.",
            requirements = listOf("Full-screen immersive view", "Pass, Fail, or Skip each pattern"),
            group = TestGroup.SCREEN,
            shape = RubidiumShape.SUNNY,
            isFullscreenImmersive = true
        ),
        HardwareTestDef(
            id = "burn_in_check",
            title = "Burn-in / image retention",
            shortDescription = "20s full-white soak then 50% gray ghost check",
            whatItChecks = "Displays full-brightness white for 20 seconds followed by 50% neutral gray so OLED burn-in or LCD image retention ghosting stands out.",
            requirements = listOf(
                "Wait through the 20-second full white screen",
                "Inspect the 50% gray field closely for faint ghost images"
            ),
            group = TestGroup.SCREEN,
            shape = RubidiumShape.FLOWER,
            isFullscreenImmersive = true
        ),

        // Sound and feel (4)
        HardwareTestDef(
            id = "speaker",
            title = "Speaker",
            shortDescription = "Stereo, left, right & earpiece tone sweep",
            whatItChecks = "Checks loudspeaker channels (Stereo, Left, Right) and earpiece routing using 1 kHz tone, 100 Hz–10 kHz sweep, and pink noise.",
            requirements = listOf(
                "Starts at 20% volume and ramps smoothly over 1 second",
                "Auto-stops on pause, Back, or incoming calls"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.SUNNY
        ),
        HardwareTestDef(
            id = "microphone",
            title = "Microphone",
            shortDescription = "Live dB meter, waveform strip & 5s record/playback",
            whatItChecks = "Checks microphone capture with live RMS dB metering, peak hold, Hold-and-speak mode, and 5-second recording playback.",
            requirements = listOf(
                "Microphone permission (explained inside the test before prompting)",
                "Audio stays in temporary memory only and clears on exit"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.CLOVER_4,
            requiredPermission = "RECORD_AUDIO"
        ),
        HardwareTestDef(
            id = "vibration",
            title = "Vibration",
            shortDescription = "Short tick, long buzz, double pulse & ramp haptics",
            whatItChecks = "Checks actuator response across tick, buzz, double pulse, and amplitude ramp patterns with adjustable strength.",
            requirements = listOf("Vibration motor hardware", "VIBRATE permission"),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.PILL
        ),
        HardwareTestDef(
            id = "flashlight",
            title = "Flashlight",
            shortDescription = "Rear torch toggle, brightness slider & 60s auto-off",
            whatItChecks = "Checks rear LED flash ignition, multi-level torch brightness (where supported), and 60-second safety auto-off.",
            requirements = listOf(
                "No camera permission required",
                "Auto-off after 60 seconds and on exit"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.BURST
        ),
        HardwareTestDef(
            id = "headset_jack",
            title = "Headset & jack detection",
            shortDescription = "Wired, USB & Bluetooth headset connect/unplug",
            whatItChecks = "Monitors live AudioManager device callbacks as wired headphones/headsets, USB DACs, or Bluetooth headsets connect and disconnect.",
            requirements = listOf(
                "Wired 3.5 mm / USB-C headset or Bluetooth headset",
                "Tap 'My phone has no 3.5 mm jack' if no analog port is present"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.CLOVER_4
        ),
        HardwareTestDef(
            id = "headset_audio",
            title = "Headset audio",
            shortDescription = "Stereo/L/R tone, sweep & pink noise to headset",
            whatItChecks = "Routes Stereo, Left, and Right 1 kHz tone, sweep, and pink noise to your selected connected headset at a safe 20% initial gain.",
            requirements = listOf(
                "Connected wired, USB, or Bluetooth headset output",
                "Starts at 20% volume with 1s ramp; stops on Pause or Back"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.FLOWER
        ),
        HardwareTestDef(
            id = "headset_microphone",
            title = "Headset microphone",
            shortDescription = "Headset mic dB meter, peak hold & 5s playback",
            whatItChecks = "Captures audio specifically from a connected headset microphone with live RMS dB meter, peak hold, and 5-second playback.",
            requirements = listOf(
                "Connected wired, USB, or Bluetooth headset with mic",
                "Microphone permission (explained first)"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.GEM,
            requiredPermission = "RECORD_AUDIO"
        ),
        HardwareTestDef(
            id = "secondary_mics",
            title = "Secondary microphones",
            shortDescription = "Top, bottom & rear mics tap meter per channel",
            whatItChecks = "Lists every reported built-in microphone location and directionality, testing each with matched audio source and preferred mic direction.",
            requirements = listOf(
                "Tap gently near each microphone when testing",
                "Microphone permission (explained first)"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.PENTAGON,
            requiredPermission = "RECORD_AUDIO"
        ),
        HardwareTestDef(
            id = "acoustic_loopback",
            title = "Speaker + mic check",
            shortDescription = "A simple acoustic loopback check (300 Hz–12 kHz)",
            whatItChecks = "A simple acoustic loopback check: plays a safe 300 Hz–12 kHz sweep while recording to plot an FFT frequency response and spot weak bands.",
            requirements = listOf(
                "Run in a quiet room at arm's length",
                "Microphone permission (explained first); starts at 20% volume"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.SOFT_BURST,
            requiredPermission = "RECORD_AUDIO"
        ),
        HardwareTestDef(
            id = "ringer_switch",
            title = "Silent / ringer switch",
            shortDescription = "Live Normal / Vibrate / Silent ringer mode monitor",
            whatItChecks = "Watches Android ringer mode changes across Normal, Vibrate, and Silent states with live status LEDs.",
            requirements = listOf(
                "Switch between modes at least twice using your ringer switch or volume panel",
                "Tap 'My phone has no switch' if no physical ringer switch exists"
            ),
            group = TestGroup.SOUND_AND_FEEL,
            shape = RubidiumShape.PILL
        ),

        // Sensors (7)
        HardwareTestDef(
            id = "accelerometer",
            title = "Accelerometer",
            shortDescription = "3-axis gravity vector & flat bubble level",
            whatItChecks = "Checks 3-axis acceleration in m/s² as you place the device flat (+9.8 Z), face down (-9.8 Z), and tilted on its left side (±9.8 X).",
            requirements = listOf("Hardware accelerometer", "No special permissions"),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.COOKIE_9
        ),
        HardwareTestDef(
            id = "gyroscope",
            title = "Gyroscope",
            shortDescription = "Rotating cube, 3-axis integration & drift check",
            whatItChecks = "Checks angular rotation of ≥ 60° on pitch, roll, and yaw axes plus stationary zero-rate drift under 0.05 rad/s.",
            requirements = listOf("Hardware gyroscope", "No special permissions"),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.FLOWER
        ),
        HardwareTestDef(
            id = "magnetometer",
            title = "Magnetometer",
            shortDescription = "Flat compass dial, figure-8 calibration & field strength",
            whatItChecks = "Checks geomagnetic field strength (25–65 µT) and smooth compass heading changes after drawing a figure 8.",
            requirements = listOf("Hardware magnetometer", "Draw a figure 8 away from magnets"),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.GEM
        ),
        HardwareTestDef(
            id = "proximity",
            title = "Proximity",
            shortDescription = "Top-bezel Near/Far optical LED & raw cm readout",
            whatItChecks = "Checks both near and far proximity values when covering and uncovering the top of the screen.",
            requirements = listOf("Proximity sensor hardware", "No special permissions"),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.PILL
        ),
        HardwareTestDef(
            id = "light",
            title = "Light",
            shortDescription = "Lux meter dark drop & 5× bright response",
            whatItChecks = "Checks ambient lux dropping near zero when covered and rising at least 5× toward a light source.",
            requirements = listOf("Ambient light sensor", "No special permissions"),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.SUNNY
        ),
        HardwareTestDef(
            id = "barometer",
            title = "Barometer",
            shortDescription = "Atmospheric pressure hPa stability & estimated altitude",
            whatItChecks = "Checks atmospheric pressure between 300 and 1100 hPa staying steady within ±1 hPa over 5 seconds alongside estimated altitude.",
            requirements = listOf("Hardware barometer sensor", "No special permissions"),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.PENTAGON
        ),
        HardwareTestDef(
            id = "step_counter",
            title = "Step counter",
            shortDescription = "Walk 10 steps pedometer check & activity explainer",
            whatItChecks = "Checks hardware step counter/detector events while walking 10 steps after explaining Physical Activity access.",
            requirements = listOf("Activity recognition permission (explained first)", "Hardware step detector"),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.CLOVER_4,
            requiredPermission = "ACTIVITY_RECOGNITION"
        ),
        HardwareTestDef(
            id = "ambient_temperature",
            title = "Ambient temperature",
            shortDescription = "Ambient °C readout & warming change check",
            whatItChecks = "Checks ambient temperature plausibility (-40 to 85 °C) and detects live change when warmed or breathed on.",
            requirements = listOf(
                "Warm or breathe gently near the sensor",
                "Most phones lack an ambient temperature sensor (marked Not supported)"
            ),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.BURST
        ),
        HardwareTestDef(
            id = "relative_humidity",
            title = "Relative humidity",
            shortDescription = "Relative humidity % & breath-response check",
            whatItChecks = "Checks relative humidity plausibility (0 to 100%) and detects live change when breathed on.",
            requirements = listOf(
                "Breathe gently near the phone for a few seconds",
                "Most phones lack a humidity sensor (marked Not supported)"
            ),
            group = TestGroup.SENSORS,
            shape = RubidiumShape.FLOWER
        ),

        // Controls (4)
        HardwareTestDef(
            id = "buttons",
            title = "Buttons",
            shortDescription = "Volume Up/Down, media keys & power screen cycle",
            whatItChecks = "Checks Volume Up, Volume Down, media keys, and physical Power button screen-off and screen-on events.",
            requirements = listOf(
                "Press physical volume or media keys",
                "Press Power once to turn screen off, then press again to turn screen on"
            ),
            group = TestGroup.CONTROLS,
            shape = RubidiumShape.PENTAGON
        ),
        HardwareTestDef(
            id = "fingerprint",
            title = "Fingerprint",
            shortDescription = "Biometric sensor & BiometricPrompt verification",
            whatItChecks = "Checks enrolled biometric hardware availability and authenticates cleanly via Android BiometricPrompt.",
            requirements = listOf("Biometric sensor hardware", "USE_BIOMETRIC permission"),
            group = TestGroup.CONTROLS,
            shape = RubidiumShape.FLOWER,
            requiredPermission = "USE_BIOMETRIC"
        ),
        HardwareTestDef(
            id = "face_unlock",
            title = "Face unlock",
            shortDescription = "Face/fingerprint/iris flags & BiometricPrompt",
            whatItChecks = "Inspects face, fingerprint, and iris hardware flags and launches Android's BiometricPrompt to verify unlock authentication.",
            requirements = listOf(
                "Face unlock hardware with enrolled biometrics",
                "Android automatically chooses the active biometric modality"
            ),
            group = TestGroup.CONTROLS,
            shape = RubidiumShape.COOKIE_9,
            requiredPermission = "USE_BIOMETRIC"
        ),
        HardwareTestDef(
            id = "programmable_keys",
            title = "Programmable keys",
            shortDescription = "Extra buttons, Assistant & slider key/scan codes",
            whatItChecks = "Captures any unhandled physical key press (Assistant, Camera, Action, or Alert slider) and shows its key code name and scan code.",
            requirements = listOf(
                "Press any extra programmable button on your device",
                "Volume, Power, and navigation keys are filtered out"
            ),
            group = TestGroup.CONTROLS,
            shape = RubidiumShape.GEM
        ),

        // Connections (10)
        HardwareTestDef(
            id = "charger",
            title = "Charger",
            shortDescription = "AC/USB-PD charging status, voltage & current",
            whatItChecks = "Checks charger plug detection, battery voltage, current flow, and thermal safety readout.",
            requirements = listOf("Charger or USB power cable", "No special permissions"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.GEM
        ),
        HardwareTestDef(
            id = "usb",
            title = "USB",
            shortDescription = "USB-C host/device attachment & OTG state",
            whatItChecks = "Checks USB controller state, cable orientation, data role attachment, and OTG accessory detection.",
            requirements = listOf("USB-C cable or OTG adapter", "No special permissions"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.PILL
        ),
        HardwareTestDef(
            id = "camera_preview",
            title = "Camera preview",
            shortDescription = "Live viewfinder framing & rear/front switch",
            whatItChecks = "Checks camera sensor initialization, focus lock, and lens switching across rear and front cameras.",
            requirements = listOf("Camera permission (explained first)", "Rear or front camera"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.SOFT_BURST,
            requiredPermission = "CAMERA"
        ),
        HardwareTestDef(
            id = "wifi_module",
            title = "Wi-Fi module",
            shortDescription = "Adapter state, scan count, signal & HTTP check",
            whatItChecks = "Checks Wi-Fi radio state, nearby access point scan count, active connection dBm signal, and HTTP internet latency.",
            requirements = listOf("Wi-Fi hardware adapter", "Nearby Wi-Fi / location permission for scan list (explained first)"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.COOKIE_9,
            requiredPermission = "NEARBY_WIFI_DEVICES"
        ),
        HardwareTestDef(
            id = "bluetooth_module",
            title = "Bluetooth module",
            shortDescription = "Adapter state, 10s scan & paired devices",
            whatItChecks = "Checks Bluetooth adapter availability, radio power state, 10-second nearby device discovery, and paired/connected count.",
            requirements = listOf("Bluetooth hardware adapter", "Nearby devices permission (explained first)"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.FLOWER,
            requiredPermission = "BLUETOOTH_SCAN"
        ),
        HardwareTestDef(
            id = "gps",
            title = "GPS",
            shortDescription = "Satellites in use/view, accuracy m, TTFF & sky plot",
            whatItChecks = "Checks GNSS satellite lock, meters horizontal accuracy within 90s, time to first fix, and a flat sky plot.",
            requirements = listOf("Go outdoors or near an unobstructed sky view", "Location permission (explained first)"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.SUNNY,
            requiredPermission = "ACCESS_FINE_LOCATION"
        ),
        HardwareTestDef(
            id = "cellular_sim",
            title = "Cellular / SIM",
            shortDescription = "Per-slot SIM state, carrier, dBm & cellular data check",
            whatItChecks = "Checks per-slot SIM readiness, operator, 5G/LTE radio type, dBm signal, registration state, and cellular-only HTTP reachability.",
            requirements = listOf("Telephony hardware & active SIM card", "Phone state permission (explained first)"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.PENTAGON,
            requiredPermission = "READ_PHONE_STATE"
        ),
        HardwareTestDef(
            id = "call_function",
            title = "Call function",
            shortDescription = "Guided dialer launch & two-way call clarity",
            whatItChecks = "Opens the system dialer pre-filled with a user-entered test number so you can verify two-way voice audio.",
            requirements = listOf("Never test with emergency numbers; carrier charges may apply", "Telephony calling capability"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.CLOVER_4
        ),
        HardwareTestDef(
            id = "nfc",
            title = "NFC",
            shortDescription = "NFC radio state, tag/NDEF reader & HCE support",
            whatItChecks = "Checks NFC controller presence, HCE support, and tag type, technologies, NDEF data, and masked UID on tap.",
            requirements = listOf("NFC controller hardware", "Hold an NFC tag or card against the back of the phone"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.BURST,
            requiredPermission = "NFC"
        ),
        HardwareTestDef(
            id = "wireless_charging",
            title = "Wireless charging",
            shortDescription = "Inductive wireless pad source & live current mA",
            whatItChecks = "Checks wireless charger power detection via Android battery broadcasts alongside live charging current in mA.",
            requirements = listOf("Qi / wireless charging pad", "Tap Not supported inside the test if your phone lacks wireless charging"),
            group = TestGroup.CONNECTIONS,
            shape = RubidiumShape.SOFT_BURST
        ),

        // Performance (4)
        HardwareTestDef(
            id = "cpu_benchmark",
            title = "CPU benchmark",
            shortDescription = "Single/Multi-core kernels, speed chart & sustained %",
            whatItChecks = "Runs prime sieve, matrix multiply, SHA-256 hashing, Mandelbrot, and integer sorting for 10–15 seconds per mode with live temperature and sustained performance comparison.",
            requirements = listOf(
                "Scores are relative to this app only",
                "Auto-stops at thermal SEVERE, on low memory, or on Back/Cancel"
            ),
            group = TestGroup.PERFORMANCE,
            shape = RubidiumShape.BURST
        ),
        HardwareTestDef(
            id = "ram_test",
            title = "RAM test",
            shortDescription = "Seq R/W/copy MB/s, latency & 0x55/0xAA pattern verify",
            whatItChecks = "Measures sequential read, write, and copy bandwidth in MB/s, random access latency, and checks alternating 0x55/0xAA bit patterns across up to 25% of available RAM.",
            requirements = listOf(
                "Aborts cleanly on low-memory warnings or thermal SEVERE",
                "Timings and throughput are relative to this app only"
            ),
            group = TestGroup.PERFORMANCE,
            shape = RubidiumShape.GEM
        ),
        HardwareTestDef(
            id = "storage_speed_test",
            title = "Storage speed test",
            shortDescription = "64/256/512 MB seq R/W & 4 KB random IOPS",
            whatItChecks = "Verifies free space in app storage, benchmarks sequential write/read MB/s and 4 KB random read/write IOPS, and deletes temporary files afterwards.",
            requirements = listOf(
                "Checks free storage space before creating the temp file",
                "OS page caching can inflate read numbers; relative to this app only"
            ),
            group = TestGroup.PERFORMANCE,
            shape = RubidiumShape.PENTAGON
        ),
        HardwareTestDef(
            id = "stress_test",
            title = "Stress test",
            shortDescription = "5-minute all-core load with temp & clock chart",
            whatItChecks = "Sustains heavy multi-core compute load for 5 minutes with live temperature and CPU clock charts, reporting thermal throttling % at completion.",
            requirements = listOf(
                "Requires confirmation before starting; battery warning under 20%",
                "Stops automatically at thermal SEVERE, low memory, or Cancel/Back"
            ),
            group = TestGroup.PERFORMANCE,
            shape = RubidiumShape.SOFT_BURST
        )
    )

    fun findById(testId: String): HardwareTestDef? = definitions.firstOrNull { it.id == testId }
}
