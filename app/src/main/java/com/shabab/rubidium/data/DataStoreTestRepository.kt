package com.shabab.rubidium.data

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.LocationManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.fake.FakeLabCatalog
import com.shabab.rubidium.data.model.BenchmarkRunEntry
import com.shabab.rubidium.data.model.DiagnosticRunRecord
import com.shabab.rubidium.data.model.HardwareTestCatalog
import com.shabab.rubidium.data.model.HardwareTestItemUiState
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.data.model.TestGroup
import com.shabab.rubidium.data.model.TestResult
import com.shabab.rubidium.data.model.TestStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.testSuiteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_hardware_tests"
)

@Serializable
private data class PersistedTestSuitePayload(
    val results: Map<String, TestResult> = emptyMap(),
    val history: List<DiagnosticRunRecord> = emptyList(),
    val benchmarkHistory: Map<String, List<BenchmarkRunEntry>> = emptyMap()
)

class DataStoreTestRepository(
    context: Context? = null,
    private val preferencesRepository: PreferencesRepository? = null,
    private val unsupportedTestIdsOverride: Set<String> = emptySet(),
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) : TestRepository {

    private object Keys {
        val PAYLOAD_JSON = stringPreferencesKey("hardware_test_suite_payload_v1")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val appContext = context?.applicationContext
    private val fallbackPayload = MutableStateFlow(PersistedTestSuitePayload())
    private val latestSnapshot = MutableStateFlow<HardwareTestSuiteState?>(null)

    private val simulatedAvailabilityFlow =
        preferencesRepository?.preferences?.map { it.simulatedAvailability }
            ?: flowOf(InstrumentPreferences().simulatedAvailability)

    private val persistedPayloadFlow: Flow<PersistedTestSuitePayload> =
        if (appContext == null) {
            fallbackPayload
        } else {
            appContext.testSuiteDataStore.data
                .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
                .map { prefs ->
                    val raw = prefs[Keys.PAYLOAD_JSON].orEmpty()
                    decodePayload(raw)
                }
        }

    override fun observeSuiteState(): Flow<HardwareTestSuiteState> {
        return combine(
            persistedPayloadFlow,
            simulatedAvailabilityFlow
        ) { payload, sim ->
            val avail = FakeLabCatalog.resolveAvailability("tests", sim)
            val items = HardwareTestCatalog.definitions.map { def ->
                val supported = isTestSupported(def.id)
                HardwareTestItemUiState(
                    def = def,
                    latestResult = payload.results[def.id],
                    isSupported = supported
                )
            }
            HardwareTestSuiteState(
                items = items,
                history = payload.history.take(5),
                benchmarkHistory = payload.benchmarkHistory,
                availability = avail
            ).also { latestSnapshot.value = it }
        }
    }

    fun currentSuiteSnapshot(): HardwareTestSuiteState {
        return latestSnapshot.value ?: run {
            val payload = fallbackPayload.value
            val items = HardwareTestCatalog.definitions.map { def ->
                HardwareTestItemUiState(
                    def = def,
                    latestResult = payload.results[def.id],
                    isSupported = isTestSupported(def.id)
                )
            }
            HardwareTestSuiteState(
                items = items,
                history = payload.history.take(5),
                benchmarkHistory = payload.benchmarkHistory
            )
        }
    }

    override fun isTestSupported(testId: String): Boolean {
        if (testId in unsupportedTestIdsOverride) return false
        val ctx = appContext ?: return true
        // In Robolectric JVM tests, shadow SensorManager/PackageManager lack physical hardware by default.
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            return true
        }
        val pm = ctx.packageManager
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        return when (testId) {
            "flashlight" -> pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
            "microphone",
            "headset_microphone",
            "secondary_mics",
            "acoustic_loopback" -> pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
            "camera_preview" -> pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
            "fingerprint" -> pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ||
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    pm.hasSystemFeature(PackageManager.FEATURE_FACE) ||
                        pm.hasSystemFeature(PackageManager.FEATURE_IRIS)
                } else {
                    false
                }
            "face_unlock" -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                pm.hasSystemFeature(PackageManager.FEATURE_FACE)
            "vibration" -> {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                vibrator?.hasVibrator() ?: true
            }
            "accelerometer" -> sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
            "gyroscope" -> sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
            "magnetometer" -> sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null
            "proximity" -> sm?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
            "light" -> sm?.getDefaultSensor(Sensor.TYPE_LIGHT) != null
            "barometer" -> sm?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
            "step_counter" -> sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null ||
                sm?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null
            "ambient_temperature" -> sm?.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE) != null
            "relative_humidity" -> sm?.getDefaultSensor(Sensor.TYPE_RELATIVE_HUMIDITY) != null
            "wifi_module" -> pm.hasSystemFeature(PackageManager.FEATURE_WIFI)
            "bluetooth_module" -> (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null ||
                pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
            "gps" -> pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS) ||
                (ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)
                    ?.allProviders?.contains(LocationManager.GPS_PROVIDER) == true
            "cellular_sim", "call_function" -> pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
            "nfc" -> pm.hasSystemFeature(PackageManager.FEATURE_NFC) ||
                NfcAdapter.getDefaultAdapter(ctx) != null
            else -> true
        }
    }

    override suspend fun saveResult(result: TestResult) {
        updatePayload { current ->
            val nextResults = current.results.toMutableMap()
            nextResults[result.testId] = result
            val nextBenchHistory = current.benchmarkHistory.toMutableMap()
            extractBenchmarkEntry(result)?.let { entry ->
                val prev = nextBenchHistory[result.testId].orEmpty()
                nextBenchHistory[result.testId] = (listOf(entry) + prev).take(10)
            }
            current.copy(
                results = nextResults,
                benchmarkHistory = nextBenchHistory
            )
        }
    }

    override suspend fun recordCompletedWizardRun(results: List<TestResult>) {
        val now = clockMillis()
        updatePayload { current ->
            val nextResults = current.results.toMutableMap()
            results.forEach { res ->
                nextResults[res.testId] = res
            }
            val effectiveItems = HardwareTestCatalog.definitions.map { def ->
                val supported = isTestSupported(def.id)
                val status = when {
                    !supported -> TestStatus.NOT_SUPPORTED
                    nextResults[def.id] != null -> nextResults[def.id]!!.status
                    else -> TestStatus.UNTESTED
                }
                def.id to status
            }
            val run = DiagnosticRunRecord(
                runId = "run_$now",
                timestamp = now,
                passCount = effectiveItems.count { it.second == TestStatus.PASS },
                failCount = effectiveItems.count { it.second == TestStatus.FAIL },
                skippedCount = effectiveItems.count { it.second == TestStatus.SKIPPED },
                notSupportedCount = effectiveItems.count { it.second == TestStatus.NOT_SUPPORTED },
                totalCount = effectiveItems.count { it.second != TestStatus.NOT_SUPPORTED },
                resultsSnapshot = effectiveItems.toMap()
            )
            val nextHistory = (listOf(run) + current.history).take(5)
            current.copy(
                results = nextResults,
                history = nextHistory
            )
        }
    }

    override suspend fun resetAllResults() {
        // W10.6 — "Reset test results" clears everything the suite
        // shows: latest results, the diagnostic-run history and the
        // benchmark history (the Hub LEDs derive from the results, so
        // they clear with them). Previously the run history survived.
        updatePayload { current ->
            current.copy(
                results = emptyMap(),
                history = emptyList(),
                benchmarkHistory = emptyMap()
            )
        }
    }

    override fun buildDiagnosticReport(state: HardwareTestSuiteState): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("RUBIDIUM HARDWARE TESTS REPORT")
        sb.appendLine("${state.passCount} passed · ${state.failCount} failed · ${state.skippedCount} skipped · ${state.testedCount} of ${state.totalCount} tested")
        if (state.notSupportedCount > 0) {
            sb.appendLine("Not supported on device: ${state.notSupportedCount}")
        }
        sb.appendLine("========================================")
        state.groupedItems.forEach { (group, groupItems) ->
            sb.appendLine()
            sb.appendLine("[${group.title}]")
            groupItems.forEach { item ->
                val tsLabel = item.lastRunTimestamp?.let { " · ${dateFmt.format(Date(it))}" }.orEmpty()
                val metricsLabel = item.latestResult?.measuredValues
                    ?.takeIf { it.isNotEmpty() }
                    ?.entries
                    ?.joinToString(", ") { "${it.key}: ${it.value}" }
                    ?.let { " · $it" }
                    .orEmpty()
                val noteLabel = item.latestResult?.note?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                sb.appendLine("  - ${item.def.title}: ${item.effectiveStatus.label}$metricsLabel$tsLabel$noteLabel")
            }
        }
        val perfItems = state.items.filter { it.def.group == TestGroup.PERFORMANCE }
        val hasPerfMetrics = perfItems.any { it.latestResult != null } || state.benchmarkHistory.isNotEmpty()
        if (hasPerfMetrics) {
            sb.appendLine()
            sb.appendLine("[Performance benchmarks (relative to this app only)]")
            sb.appendLine("  Note: Scores and timings are relative to this app only.")
            perfItems.forEach { item ->
                val mv = item.latestResult?.measuredValues.orEmpty()
                val metricsStr = if (mv.isNotEmpty()) {
                    mv.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                } else {
                    item.effectiveStatus.label
                }
                sb.appendLine("  - ${item.def.title}: $metricsStr")
                val runs = state.benchmarkHistory[item.def.id].orEmpty()
                runs.take(3).forEach { run ->
                    val sec = run.secondaryLabel?.let { " · $it" }.orEmpty()
                    sb.appendLine("      * ${run.primaryLabel}$sec (${dateFmt.format(Date(run.timestamp))})")
                }
            }
        }
        return sb.toString().trim()
    }

    private fun extractBenchmarkEntry(result: TestResult): BenchmarkRunEntry? {
        val def = HardwareTestCatalog.findById(result.testId) ?: return null
        if (def.group != TestGroup.PERFORMANCE || result.status != TestStatus.PASS) return null
        val mv = result.measuredValues
        if (mv.isEmpty()) return null
        val scoreNum = when (result.testId) {
            "cpu_benchmark" -> mv["score"] ?: mv["multiScore"] ?: mv["singleScore"]
            "ram_test" -> mv["copyMBs"] ?: mv["readMBs"] ?: mv["writeMBs"]
            "storage_speed_test" -> mv["seqWriteMBs"] ?: mv["seqReadMBs"]
            "stress_test" -> mv["throttlingPct"] ?: mv["avgOps"]
            else -> null
        }?.replace(Regex("[^0-9.]"), "")?.toFloatOrNull() ?: return null

        val primaryLbl = when (result.testId) {
            "cpu_benchmark" -> "${scoreNum.toInt()} pts (${mv["mode"] ?: "CPU"})"
            "ram_test" -> "${mv["copyMBs"] ?: scoreNum.toInt()} MB/s"
            "storage_speed_test" -> "${mv["seqWriteMBs"] ?: scoreNum.toInt()} MB/s write"
            "stress_test" -> "${mv["throttlingPct"] ?: scoreNum}% throttle"
            else -> scoreNum.toString()
        }
        val secondaryLbl = when (result.testId) {
            "cpu_benchmark" -> mv["sustainedPct"]?.let { "Sustained $it" }
            "ram_test" -> mv["latencyNs"]?.let { "Latency $it · 0 mismatches" }
            "storage_speed_test" -> mv["randReadIops"]?.let { "Read ${mv["seqReadMBs"] ?: "—"} · $it IOPS" }
            "stress_test" -> mv["peakTempC"]?.let { "Peak $it" }
            else -> null
        }
        return BenchmarkRunEntry(
            testId = result.testId,
            timestamp = result.timestamp,
            primaryScore = scoreNum,
            primaryLabel = primaryLbl,
            secondaryLabel = secondaryLbl,
            measuredValues = mv
        )
    }

    private suspend fun updatePayload(transform: (PersistedTestSuitePayload) -> PersistedTestSuitePayload) {
        val ctx = appContext
        if (ctx == null) {
            val next = transform(fallbackPayload.value)
            fallbackPayload.value = next
            refreshSnapshot(next)
            return
        }
        ctx.testSuiteDataStore.edit { prefs ->
            val current = decodePayload(prefs[Keys.PAYLOAD_JSON].orEmpty())
            val updated = transform(current)
            prefs[Keys.PAYLOAD_JSON] = json.encodeToString(updated)
            refreshSnapshot(updated)
        }
    }

    private fun refreshSnapshot(payload: PersistedTestSuitePayload) {
        val prevAvail = latestSnapshot.value?.availability ?: com.shabab.rubidium.data.model.LabAvailability.Available
        val items = HardwareTestCatalog.definitions.map { def ->
            HardwareTestItemUiState(
                def = def,
                latestResult = payload.results[def.id],
                isSupported = isTestSupported(def.id)
            )
        }
        latestSnapshot.value = HardwareTestSuiteState(
            items = items,
            history = payload.history.take(5),
            benchmarkHistory = payload.benchmarkHistory,
            availability = prevAvail
        )
    }

    private fun decodePayload(raw: String): PersistedTestSuitePayload {
        if (raw.isBlank()) return PersistedTestSuitePayload()
        return runCatching {
            json.decodeFromString<PersistedTestSuitePayload>(raw)
        }.getOrDefault(PersistedTestSuitePayload())
    }
}
