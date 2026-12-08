package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.model.InputDeviceEntry
import com.shabab.rubidium.data.model.InputModuleTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSensorEntry
import com.shabab.rubidium.data.model.LabSensorGroup
import com.shabab.rubidium.data.model.LabSensorVisualKind
import com.shabab.rubidium.data.model.LabTestOutcome
import com.shabab.rubidium.data.model.SensorsModuleTelemetry
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal object FakeLabSensorsInputTestsCatalog {

    fun buildSensors(
        tick: Long,
        availability: LabAvailability,
        hasActivityPermission: Boolean,
        testResults: Map<String, LabTestOutcome>,
        resetBaselineTick: Map<String, Long>
    ): SensorsModuleTelemetry {
        fun effTick(id: String): Long = (tick - (resetBaselineTick[id] ?: 0L)).coerceAtLeast(1L)

        fun waveHistory(id: String, base: Float, amp: Float, freq: Float = 0.45f, points: Int = 20): List<Float> {
            val tNow = effTick(id)
            return (0 until points).map { idx ->
                val sampleTick = (tNow - (points - 1 - idx)).coerceAtLeast(0L)
                base + sin(sampleTick * freq).toFloat() * amp
            }
        }

        fun resolveSensorAvail(
            sensorAvail: LabAvailability = LabAvailability.Available,
            requiresActivity: Boolean = false
        ): LabAvailability = when (availability) {
            LabAvailability.Unsupported -> LabAvailability.Unsupported
            is LabAvailability.Limited -> if (sensorAvail is LabAvailability.Unsupported) LabAvailability.Unsupported else availability
            is LabAvailability.NeedsPermission -> availability
            LabAvailability.Available -> {
                if (requiresActivity && !hasActivityPermission) {
                    LabAvailability.NeedsPermission(
                        permissionType = "Activity recognition",
                        reason = "Android requires Activity recognition permission to read hardware step counter and step detector events.",
                        worksWithoutIt = "Sensor hardware specs, FIFO depth, and all motion/position/environment sensors continue working."
                    )
                } else {
                    sensorAvail
                }
            }
        }

        val accT = effTick("accelerometer")
        val accX = sin(accT * 0.42f).toFloat() * 1.15f
        val accY = cos(accT * 0.36f).toFloat() * 0.85f
        val accZ = 9.78f + sin(accT * 0.25f).toFloat() * 0.14f

        val gyrT = effTick("gyroscope")
        val gyrX = sin(gyrT * 0.52f).toFloat() * 0.08f
        val gyrY = cos(gyrT * 0.47f).toFloat() * 0.06f
        val gyrZ = sin(gyrT * 0.31f + 0.8f).toFloat() * 0.05f

        val linT = effTick("linear_accel")
        val linX = sin(linT * 0.65f).toFloat() * 0.28f
        val linY = cos(linT * 0.58f).toFloat() * 0.22f
        val linZ = sin(linT * 0.41f).toFloat() * 0.16f

        val gravT = effTick("gravity")
        val gravX = sin(gravT * 0.22f).toFloat() * 0.42f
        val gravY = cos(gravT * 0.19f).toFloat() * 0.36f
        val gravZ = 9.79f - kotlin.math.abs(gravX) * 0.05f

        val rotT = effTick("rotation_vector")
        val rotX = 14f + sin(rotT * 0.32f).toFloat() * 6f
        val rotY = -4f + cos(rotT * 0.29f).toFloat() * 5f
        val rotZ = (148f + sin(rotT * 0.21f).toFloat() * 18f)

        val stepT = effTick("step_counter")
        val steps = if (hasActivityPermission) 6_412f + (stepT % 45L) * 2f else 0f

        val smdT = effTick("significant_motion")
        val smdEvents = (2 + (smdT / 15L) % 4L).toFloat()

        val magT = effTick("magnetometer")
        val magX = 24.8f + sin(magT * 0.34f).toFloat() * 4.2f
        val magY = -18.6f + cos(magT * 0.28f).toFloat() * 3.8f
        val magZ = 41.2f + sin(magT * 0.21f).toFloat() * 1.6f

        val oriT = effTick("orientation")
        val oriAz = (212f + sin(oriT * 0.26f).toFloat() * 16f)
        val oriPitch = -11f + cos(oriT * 0.31f).toFloat() * 4f
        val oriRoll = 2.4f + sin(oriT * 0.35f).toFloat() * 3f

        val proxT = effTick("proximity")
        val proxNear = (proxT % 9L) in 6L..7L
        val proxCm = if (proxNear) 0.0f else 5.0f

        val luxT = effTick("ambient_light")
        val luxVal = (420f + sin(luxT * 0.38f).toFloat() * 165f).coerceAtLeast(18f)

        val baroT = effTick("barometer")
        val baroHpa = 1013.4f + sin(baroT * 0.16f).toFloat() * 2.1f

        val tempT = effTick("ambient_temp")
        val tempC = 24.8f + sin(tempT * 0.22f).toFloat() * 0.6f

        val grvT = effTick("game_rotation")
        val grvX = 8f + sin(grvT * 0.35f).toFloat() * 4f
        val grvY = -3f + cos(grvT * 0.33f).toFloat() * 3f
        val grvZ = 92f + sin(grvT * 0.24f).toFloat() * 12f

        val liftT = effTick("pickup_gesture")
        val liftCount = (1 + (liftT / 20L) % 3L).toFloat()

        val list = listOf(
            // MOTION (7)
            LabSensorEntry(
                id = "accelerometer",
                name = "Accelerometer",
                group = LabSensorGroup.MOTION,
                shape = RubidiumShape.COOKIE_9,
                visualKind = LabSensorVisualKind.BUBBLE_LEVEL,
                unit = "m/s²",
                hasThreeAxes = true,
                x = accX,
                y = accY,
                z = accZ,
                liveSummary = String.format(Locale.US, "X %.2f · Y %.2f · Z %.2f m/s²", accX, accY, accZ),
                history = waveHistory("accelerometer", 9.81f, 0.32f, 0.48f),
                vendor = "Bosch Sensortec (BMI323)",
                sensorTypeString = "android.sensor.accelerometer (1)",
                powerMa = "0.13 mA",
                resolution = "0.00239 m/s²",
                maxRange = "156.91 m/s² (±16g)",
                minDelayUs = "2500 µs (400 Hz)",
                fifoSize = "3000 events (max)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["accelerometer"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "3-axis gravity magnitude 9.81 m/s² within ±0.3 tolerance"
            ),
            LabSensorEntry(
                id = "gyroscope",
                name = "Gyroscope",
                group = LabSensorGroup.MOTION,
                shape = RubidiumShape.BURST,
                visualKind = LabSensorVisualKind.SCALAR_WAVE,
                unit = "rad/s",
                hasThreeAxes = true,
                x = gyrX,
                y = gyrY,
                z = gyrZ,
                liveSummary = String.format(Locale.US, "X %.3f · Y %.3f · Z %.3f rad/s", gyrX, gyrY, gyrZ),
                history = waveHistory("gyroscope", 0.06f, 0.04f, 0.56f),
                vendor = "Bosch Sensortec (BMI323)",
                sensorTypeString = "android.sensor.gyroscope (4)",
                powerMa = "0.55 mA",
                resolution = "0.00106 rad/s",
                maxRange = "34.91 rad/s (±2000 dps)",
                minDelayUs = "2500 µs (400 Hz)",
                fifoSize = "3000 events (max)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["gyroscope"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Zero-rate drift < 0.02 rad/s across all axes"
            ),
            LabSensorEntry(
                id = "linear_accel",
                name = "Linear acceleration",
                group = LabSensorGroup.MOTION,
                shape = RubidiumShape.SOFT_BURST,
                visualKind = LabSensorVisualKind.BUBBLE_LEVEL,
                unit = "m/s²",
                hasThreeAxes = true,
                x = linX,
                y = linY,
                z = linZ,
                liveSummary = String.format(Locale.US, "X %.2f · Y %.2f · Z %.2f m/s²", linX, linY, linZ),
                history = waveHistory("linear_accel", 0.24f, 0.18f, 0.62f),
                vendor = "Qualcomm SEE SensorHub",
                sensorTypeString = "android.sensor.linear_acceleration (10)",
                powerMa = "0.68 mA",
                resolution = "0.00239 m/s²",
                maxRange = "156.91 m/s²",
                minDelayUs = "5000 µs (200 Hz)",
                fifoSize = "1200 events (max)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["linear_accel"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Gravity-compensated residual noise within nominal band"
            ),
            LabSensorEntry(
                id = "gravity",
                name = "Gravity",
                group = LabSensorGroup.MOTION,
                shape = RubidiumShape.PENTAGON,
                visualKind = LabSensorVisualKind.BUBBLE_LEVEL,
                unit = "m/s²",
                hasThreeAxes = true,
                x = gravX,
                y = gravY,
                z = gravZ,
                liveSummary = String.format(Locale.US, "X %.2f · Y %.2f · Z %.2f m/s²", gravX, gravY, gravZ),
                history = waveHistory("gravity", 9.80f, 0.06f, 0.24f),
                vendor = "Qualcomm SEE SensorHub",
                sensorTypeString = "android.sensor.gravity (9)",
                powerMa = "0.68 mA",
                resolution = "0.00239 m/s²",
                maxRange = "19.61 m/s²",
                minDelayUs = "5000 µs (200 Hz)",
                fifoSize = "1200 events (max)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["gravity"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Gravity fusion vector locked to 9.80 m/s²"
            ),
            LabSensorEntry(
                id = "rotation_vector",
                name = "Rotation vector",
                group = LabSensorGroup.MOTION,
                shape = RubidiumShape.CLOVER_4,
                visualKind = LabSensorVisualKind.COMPASS,
                unit = "°",
                hasThreeAxes = true,
                x = rotX,
                y = rotY,
                z = rotZ,
                liveSummary = String.format(Locale.US, "Pitch %.0f° · Roll %.0f° · Yaw %.0f°", rotX, rotY, rotZ),
                history = waveHistory("rotation_vector", 148f, 14f, 0.28f),
                vendor = "Qualcomm SEE 9-Axis Fusion",
                sensorTypeString = "android.sensor.rotation_vector (11)",
                powerMa = "0.92 mA",
                resolution = "0.001 rad",
                maxRange = "1.000 unit quaternion",
                minDelayUs = "5000 µs (200 Hz)",
                fifoSize = "1000 events (max)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["rotation_vector"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "9-axis quaternion norm verified (1.000)"
            ),
            LabSensorEntry(
                id = "step_counter",
                name = "Step counter & detector",
                group = LabSensorGroup.MOTION,
                shape = RubidiumShape.PILL,
                visualKind = LabSensorVisualKind.SCALAR_WAVE,
                unit = "steps",
                hasThreeAxes = false,
                x = steps,
                y = 0f,
                z = 0f,
                liveSummary = if (hasActivityPermission) {
                    String.format(Locale.US, "%,d steps since boot", steps.roundToInt())
                } else {
                    "Needs Activity recognition permission"
                },
                history = if (hasActivityPermission) waveHistory("step_counter", 6400f, 35f, 0.22f) else listOf(0f, 0f, 0f, 0f, 0f),
                vendor = "Qualcomm SEE Low-Power Pedometer",
                sensorTypeString = "android.sensor.step_counter (19) + step_detector (18)",
                powerMa = "0.04 mA",
                resolution = "1 step",
                maxRange = "2,147,483,647 steps",
                minDelayUs = "0 µs (on-change)",
                fifoSize = "4096 events (batching)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(requiresActivity = true),
                requiresActivityPermission = true,
                testOutcome = testResults["step_counter"] ?: LabTestOutcome.PENDING,
                testSummaryNote = if (hasActivityPermission) "Pedometer batch FIFO reporting cleanly" else "Requires Activity recognition permission"
            ),
            LabSensorEntry(
                id = "significant_motion",
                name = "Significant motion",
                group = LabSensorGroup.MOTION,
                shape = RubidiumShape.GEM,
                visualKind = LabSensorVisualKind.SCALAR_WAVE,
                unit = "triggers",
                hasThreeAxes = false,
                x = smdEvents,
                y = 0f,
                z = 0f,
                liveSummary = "${smdEvents.roundToInt()} wake triggers · One-shot",
                history = waveHistory("significant_motion", 2f, 1.2f, 0.3f),
                vendor = "Qualcomm SEE Wake SMD",
                sensorTypeString = "android.sensor.significant_motion (17)",
                powerMa = "0.05 mA",
                resolution = "1 trigger",
                maxRange = "1.0 (one-shot)",
                minDelayUs = "-1 µs (one-shot)",
                fifoSize = "0 events (immediate wake)",
                isWakeUp = true,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["significant_motion"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Hardware wake interrupt armed and responding"
            ),

            // POSITION (3)
            LabSensorEntry(
                id = "magnetometer",
                name = "Magnetometer",
                group = LabSensorGroup.POSITION,
                shape = RubidiumShape.SUNNY,
                visualKind = LabSensorVisualKind.COMPASS,
                unit = "µT",
                hasThreeAxes = true,
                x = magX,
                y = magY,
                z = magZ,
                liveSummary = String.format(Locale.US, "X %.1f · Y %.1f · Z %.1f µT", magX, magY, magZ),
                history = waveHistory("magnetometer", 49.6f, 2.4f, 0.33f),
                vendor = "AKM (AK09918C)",
                sensorTypeString = "android.sensor.magnetic_field (2)",
                powerMa = "0.28 mA",
                resolution = "0.15 µT",
                maxRange = "4912.0 µT",
                minDelayUs = "10000 µs (100 Hz)",
                fifoSize = "600 events (max)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["magnetometer"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Earth geomagnetic field magnitude 49.8 µT (calibrated)"
            ),
            LabSensorEntry(
                id = "orientation",
                name = "Orientation",
                group = LabSensorGroup.POSITION,
                shape = RubidiumShape.FLOWER,
                visualKind = LabSensorVisualKind.COMPASS,
                unit = "°",
                hasThreeAxes = true,
                x = oriAz,
                y = oriPitch,
                z = oriRoll,
                liveSummary = String.format(Locale.US, "Azimuth %.0f° · Pitch %.0f° · Roll %.0f°", oriAz, oriPitch, oriRoll),
                history = waveHistory("orientation", 212f, 14f, 0.26f),
                vendor = "Android Fusion Orientation",
                sensorTypeString = "android.sensor.orientation (3)",
                powerMa = "0.95 mA",
                resolution = "0.1°",
                maxRange = "360.0°",
                minDelayUs = "5000 µs (200 Hz)",
                fifoSize = "600 events (max)",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["orientation"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Heading and tilt angles tracking smoothly"
            ),
            LabSensorEntry(
                id = "proximity",
                name = "Proximity",
                group = LabSensorGroup.POSITION,
                shape = RubidiumShape.COOKIE_9,
                visualKind = LabSensorVisualKind.PROXIMITY_DOT,
                unit = "cm",
                hasThreeAxes = false,
                x = proxCm,
                y = 0f,
                z = 0f,
                liveSummary = if (proxNear) "Near · 0.0 cm" else "Far · 5.0 cm",
                history = (0 until 16).map { i -> if (((proxT - (15 - i)) % 9L) in 6L..7L) 0f else 5f },
                vendor = "ams OSRAM (TMD3725)",
                sensorTypeString = "android.sensor.proximity (8)",
                powerMa = "0.45 mA",
                resolution = "5.0 cm (binary)",
                maxRange = "5.0 cm",
                minDelayUs = "0 µs (on-change)",
                fifoSize = "0 events (wake-up)",
                isWakeUp = true,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["proximity"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "IR proximity transceiver toggled Near/Far cleanly"
            ),

            // ENVIRONMENT (4)
            LabSensorEntry(
                id = "ambient_light",
                name = "Ambient light",
                group = LabSensorGroup.ENVIRONMENT,
                shape = RubidiumShape.SUNNY,
                visualKind = LabSensorVisualKind.LUX_METER,
                unit = "lx",
                hasThreeAxes = false,
                x = luxVal,
                y = 0f,
                z = 0f,
                liveSummary = String.format(Locale.US, "%.0f lx · Indoor daylight", luxVal),
                history = waveHistory("ambient_light", 420f, 140f, 0.38f),
                vendor = "ams OSRAM (TMD3725 ALS)",
                sensorTypeString = "android.sensor.light (5)",
                powerMa = "0.18 mA",
                resolution = "1.0 lx",
                maxRange = "65,535 lx",
                minDelayUs = "0 µs (on-change)",
                fifoSize = "256 events",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["ambient_light"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Photodiode linear response across 20–65,000 lx"
            ),
            LabSensorEntry(
                id = "barometer",
                name = "Barometer",
                group = LabSensorGroup.ENVIRONMENT,
                shape = RubidiumShape.GEM,
                visualKind = LabSensorVisualKind.BAROMETER_DIAL,
                unit = "hPa",
                hasThreeAxes = false,
                x = baroHpa,
                y = 0f,
                z = 0f,
                liveSummary = String.format(Locale.US, "%.1f hPa · Sea-level ref", baroHpa),
                history = waveHistory("barometer", 1013.4f, 1.8f, 0.18f),
                vendor = "Bosch Sensortec (BMP581)",
                sensorTypeString = "android.sensor.pressure (6)",
                powerMa = "0.09 mA",
                resolution = "0.01 hPa",
                maxRange = "1250.0 hPa",
                minDelayUs = "20000 µs (50 Hz)",
                fifoSize = "512 events",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["barometer"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Pressure reading 1013.4 hPa within standard atmosphere range"
            ),
            LabSensorEntry(
                id = "ambient_temp",
                name = "Temperature",
                group = LabSensorGroup.ENVIRONMENT,
                shape = RubidiumShape.PILL,
                visualKind = LabSensorVisualKind.SCALAR_WAVE,
                unit = "°C",
                hasThreeAxes = false,
                x = tempC,
                y = 0f,
                z = 0f,
                liveSummary = String.format(Locale.US, "%.1f °C · Estimated (Limited)", tempC),
                history = waveHistory("ambient_temp", 24.8f, 0.6f, 0.22f),
                vendor = "Thermal HAL Estimate",
                sensorTypeString = "android.sensor.ambient_temperature (13)",
                powerMa = "0.02 mA",
                resolution = "0.1 °C",
                maxRange = "85.0 °C",
                minDelayUs = "1000000 µs (1 Hz)",
                fifoSize = "0 events",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(
                    sensorAvail = LabAvailability.Limited(
                        reason = "Dedicated ambient air thermometer absent; derived from chassis thermistor.",
                        explanation = "Most smartphones omit an exposed ambient air thermistor. Values are estimated from chassis thermal zones."
                    )
                ),
                testOutcome = testResults["ambient_temp"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Limited: estimated from internal thermistor"
            ),
            LabSensorEntry(
                id = "humidity",
                name = "Humidity",
                group = LabSensorGroup.ENVIRONMENT,
                shape = RubidiumShape.CLOVER_4,
                visualKind = LabSensorVisualKind.SCALAR_WAVE,
                unit = "%RH",
                hasThreeAxes = false,
                x = 0f,
                y = 0f,
                z = 0f,
                liveSummary = "Not on this device",
                history = listOf(0f, 0f, 0f, 0f),
                vendor = "Not present",
                sensorTypeString = "android.sensor.relative_humidity (12)",
                powerMa = "—",
                resolution = "—",
                maxRange = "—",
                minDelayUs = "—",
                fifoSize = "—",
                isWakeUp = false,
                isDynamic = false,
                availability = LabAvailability.Unsupported,
                testOutcome = LabTestOutcome.SKIPPED,
                testSummaryNote = "No relative humidity sensor hardware present"
            ),

            // OTHER (2)
            LabSensorEntry(
                id = "game_rotation",
                name = "Game rotation vector",
                group = LabSensorGroup.OTHER,
                shape = RubidiumShape.SOFT_BURST,
                visualKind = LabSensorVisualKind.COMPASS,
                unit = "°",
                hasThreeAxes = true,
                x = grvX,
                y = grvY,
                z = grvZ,
                liveSummary = String.format(Locale.US, "X %.0f° · Y %.0f° · Z %.0f°", grvX, grvY, grvZ),
                history = waveHistory("game_rotation", 92f, 11f, 0.34f),
                vendor = "Qualcomm SEE 6-Axis GameRV",
                sensorTypeString = "android.sensor.game_rotation_vector (15)",
                powerMa = "0.68 mA",
                resolution = "0.001 rad",
                maxRange = "1.000 unit quaternion",
                minDelayUs = "2500 µs (400 Hz)",
                fifoSize = "1200 events",
                isWakeUp = false,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["game_rotation"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Magnetometer-free 6-axis tracking active"
            ),
            LabSensorEntry(
                id = "pickup_gesture",
                name = "Pick-up gesture",
                group = LabSensorGroup.OTHER,
                shape = RubidiumShape.PENTAGON,
                visualKind = LabSensorVisualKind.SCALAR_WAVE,
                unit = "events",
                hasThreeAxes = false,
                x = liftCount,
                y = 0f,
                z = 0f,
                liveSummary = "${liftCount.roundToInt()} lift wakes · Wake-up",
                history = waveHistory("pickup_gesture", 1.5f, 0.8f, 0.25f),
                vendor = "Qualcomm SEE Lift-to-Wake",
                sensorTypeString = "android.sensor.pick_up_gesture (25)",
                powerMa = "0.06 mA",
                resolution = "1 event",
                maxRange = "1.0 (one-shot)",
                minDelayUs = "-1 µs (one-shot)",
                fifoSize = "0 events",
                isWakeUp = true,
                isDynamic = false,
                availability = resolveSensorAvail(),
                testOutcome = testResults["pickup_gesture"] ?: LabTestOutcome.PENDING,
                testSummaryNote = "Wake-up trigger verified on SensorHub"
            )
        )

        val activeCount = list.count { it.availability !is LabAvailability.Unsupported }
        return SensorsModuleTelemetry(
            availability = availability,
            hasActivityPermission = hasActivityPermission,
            activeCount = activeCount,
            totalCount = list.size,
            sensors = list
        )
    }

    fun buildInput(availability: LabAvailability): InputModuleTelemetry {
        val devices = listOf(
            InputDeviceEntry(
                id = "dev_touchscreen",
                inputId = 2,
                name = "Goodix GT9916S Touch Digitizer",
                vendorIdHex = "0x27C6",
                productIdHex = "0x011A",
                sources = listOf("touchscreen"),
                isExternal = false,
                statusLabel = "Built-in · 240 Hz scan · 10-point",
                touchDimensions = "2392 × 1080 px (Raw 10800 × 23920)",
                descriptorHash = "8f3c91a4e07b2d1c"
            ),
            InputDeviceEntry(
                id = "dev_gpio_keys",
                inputId = 1,
                name = "qpnp_pon & gpio-keys",
                vendorIdHex = "0x0001",
                productIdHex = "0x0001",
                sources = listOf("keyboard"),
                isExternal = false,
                statusLabel = "Built-in · Volume Up, Volume Down",
                touchDimensions = null,
                descriptorHash = "4a19e7c20851bf03"
            ),
            InputDeviceEntry(
                id = "dev_bt_kbd",
                inputId = 7,
                name = "Keychron K3 Pro BLE",
                vendorIdHex = "0x3434",
                productIdHex = "0x0231",
                sources = listOf("keyboard"),
                isExternal = true,
                statusLabel = "External · Bluetooth HID connected",
                touchDimensions = null,
                descriptorHash = "c50d449182fe6b70"
            ),
            InputDeviceEntry(
                id = "dev_bt_mouse",
                inputId = 8,
                name = "Logitech MX Anywhere 3S",
                vendorIdHex = "0x046D",
                productIdHex = "0xB037",
                sources = listOf("mouse"),
                isExternal = true,
                statusLabel = "External · 1000 DPI pointer",
                touchDimensions = null,
                descriptorHash = "91be2207a3d4558e"
            ),
            InputDeviceEntry(
                id = "dev_gamepad",
                inputId = 9,
                name = "DualSense Wireless Controller",
                vendorIdHex = "0x054C",
                productIdHex = "0x0CE6",
                sources = listOf("gamepad"),
                isExternal = true,
                statusLabel = "External · Standby (Paired)",
                touchDimensions = null,
                descriptorHash = "e714f6093b82ca41"
            ),
            InputDeviceEntry(
                id = "dev_stylus",
                inputId = 10,
                name = "USI 2.0 Capacitive Stylus",
                vendorIdHex = "0x18D1",
                productIdHex = "0x5061",
                sources = listOf("stylus", "touchscreen"),
                isExternal = true,
                statusLabel = "External · 4096 pressure levels",
                touchDimensions = null,
                descriptorHash = "3b80d174f96a0e29"
            )
        )

        return InputModuleTelemetry(
            availability = availability,
            maxSupportedPointers = 10,
            touchLatencyValue = "~14.2 ms (Estimated)",
            touchLatencyInfoTitle = "Input-to-app delay (estimate)",
            touchLatencyInfoBody = "Simulated average of SystemClock.uptimeMillis() − MotionEvent.eventTime. It measures dispatch delay inside the app, not touch-to-photon latency — the digitizer and display pipeline cannot be measured without external hardware.",
            devices = devices,
            externalPeripheralSummary = "4 external profiles detected (2 active over Bluetooth HID)",
            externalPeripheralCount = devices.count { it.isExternal },
            hapticsActuator = "0809 X-axis Linear Resonant Actuator (175 Hz)",
            hapticsAmplitudeControl = "Supported (256 discrete levels)",
            hapticsPrimitives = listOf("Click", "Tick", "Low tick", "Thud", "Spin", "Quick rise", "Slow rise"),
            hapticsEnvelopeSupport = "PWLE v2 frequency + amplitude envelopes"
        )
    }
}
