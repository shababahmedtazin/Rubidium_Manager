package com.shabab.rubidium.ui.utility

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

private val Context.waterTestDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_water_test_baselines"
)

enum class WaterTestPhase {
    INTRO,
    BASELINE,
    PRESS_TRIAL,
    RESULT
}

data class TrialMeasurement(
    val trialNumber: Int,
    val baselineHpa: Float,
    val peakHpa: Float,
    val riseHpa: Float,
    val sampleCount: Int,
    /** Std dev of the (re-)baseline this trial was measured against. */
    val baselineStdDevHpa: Float = 0f
)

data class WaterTestResult(
    val baselineHpa: Float,
    val baselineStdDevHpa: Float,
    val trials: List<TrialMeasurement>,
    val averageRiseHpa: Float,
    val maxRiseHpa: Float,
    /** Median trial rise — the verdict is judged on this, not the average. */
    val medianRiseHpa: Float,
    val verdict: WaterTestVerdict,
    val ipRating: IpRatingOption,
    val measuredAtMillis: Long,
    val deviceModel: String
)

object WaterTestEngine {

    fun currentDeviceModelLabel(): String {
        val brand = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return listOf(brand, model)
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")
            .ifBlank { "Android device" }
    }

    fun computeMeanAndStd(samples: List<Float>): Pair<Float, Float> {
        if (samples.isEmpty()) return 0f to 0f
        val mean = samples.sum() / samples.size
        val variance = samples.fold(0.0) { acc, v ->
            val d = (v - mean).toDouble()
            acc + d * d
        } / samples.size.coerceAtLeast(1)
        return mean to sqrt(variance).toFloat()
    }

    /** Median (middle value; average of the two middles for even counts). */
    fun median(samples: List<Float>): Float {
        if (samples.isEmpty()) return 0f
        val sorted = samples.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2f
        }
    }

    /**
     * Trailing moving average (window [WaterTestConfig.MOVING_AVERAGE_WINDOW]):
     * each output point averages the current and previous window−1 samples,
     * so the output has the same length as the input. Smooths barometer
     * noise before the peak is read.
     */
    fun movingAverage(samples: List<Float>, window: Int = WaterTestConfig.MOVING_AVERAGE_WINDOW): List<Float> {
        if (samples.isEmpty() || window <= 1) return samples
        return samples.mapIndexed { idx, _ ->
            val from = (idx - window + 1).coerceAtLeast(0)
            samples.subList(from, idx + 1).average().toFloat()
        }
    }

    /**
     * W4.7 — trial rise is read from the 5-sample moving average, not the
     * raw max, so a single noisy sample cannot fake a seal.
     */
    fun buildTrialMeasurement(
        trialNumber: Int,
        baselineHpa: Float,
        samples: List<Float>,
        baselineStdDevHpa: Float = 0f
    ): TrialMeasurement {
        val smoothed = movingAverage(samples)
        val peak = smoothed.maxOrNull() ?: baselineHpa
        val rise = (peak - baselineHpa).coerceAtLeast(0f)
        return TrialMeasurement(
            trialNumber = trialNumber,
            baselineHpa = baselineHpa,
            peakHpa = peak,
            riseHpa = rise,
            sampleCount = samples.size,
            baselineStdDevHpa = baselineStdDevHpa
        )
    }

    fun evaluateResult(
        baselineHpa: Float,
        baselineStdDevHpa: Float,
        trials: List<TrialMeasurement>,
        ipRating: IpRatingOption,
        measuredAtMillis: Long = System.currentTimeMillis(),
        deviceModel: String = currentDeviceModelLabel()
    ): WaterTestResult {
        val avgRise = if (trials.isEmpty()) 0f else trials.map { it.riseHpa }.average().toFloat()
        val maxRise = trials.maxOfOrNull { it.riseHpa } ?: 0f
        val medianRise = median(trials.map { it.riseHpa })
        val verdict = evaluateVerdict(
            trials = trials,
            medianRiseHpa = medianRise,
            baselineStdDevHpa = baselineStdDevHpa
        )
        return WaterTestResult(
            baselineHpa = baselineHpa,
            baselineStdDevHpa = baselineStdDevHpa,
            trials = trials,
            averageRiseHpa = avgRise,
            maxRiseHpa = maxRise,
            medianRiseHpa = medianRise,
            verdict = verdict,
            ipRating = ipRating,
            measuredAtMillis = measuredAtMillis,
            deviceModel = deviceModel
        )
    }

    /**
     * W4.7 verdict, judged on the median trial rise:
     * - median ≥ MINIMUM_INTACT_RISE_HPA → SEAL_INTACT
     * - median < WEAK_RATIO × MINIMUM_INTACT_RISE_HPA → WEAK_RESPONSE
     * - anything between → INCONCLUSIVE ("press harder and retry")
     * Disqualifiers (checked first): too few trials/samples, no genuine
     * press at all, noisy baseline (initial or any trial re-baseline), or
     * inconsistent trials (max/min rise ratio > INCONSISTENT_RATIO).
     */
    fun evaluateVerdict(
        trials: List<TrialMeasurement>,
        medianRiseHpa: Float,
        baselineStdDevHpa: Float = 0f
    ): WaterTestVerdict {
        val enoughTrials = trials.size >= WaterTestConfig.REQUIRED_TRIALS_COUNT
        val sufficientSamples = trials.all { it.sampleCount >= WaterTestConfig.MIN_VALID_SAMPLES_PER_PHASE }
        val activePressCount = trials.count { it.riseHpa >= WaterTestConfig.MIN_PEAK_SPIKE_FOR_PRESS_HPA }

        if (!enoughTrials || !sufficientSamples) {
            return WaterTestVerdict.INCONCLUSIVE
        }
        if (activePressCount == 0) {
            return WaterTestVerdict.INCONCLUSIVE
        }
        if (baselineStdDevHpa > WaterTestConfig.NOISE_STD_MAX_HPA ||
            trials.any { it.baselineStdDevHpa > WaterTestConfig.NOISE_STD_MAX_HPA }
        ) {
            return WaterTestVerdict.INCONCLUSIVE
        }
        val minRise = trials.minOf { it.riseHpa }
        val maxRise = trials.maxOf { it.riseHpa }
        val inconsistent = minRise <= 0f || maxRise / minRise > WaterTestConfig.INCONSISTENT_RATIO
        if (inconsistent) {
            return WaterTestVerdict.INCONCLUSIVE
        }
        if (medianRiseHpa >= WaterTestConfig.MINIMUM_INTACT_RISE_HPA) {
            return WaterTestVerdict.SEAL_INTACT
        }
        if (medianRiseHpa < WaterTestConfig.WEAK_RATIO * WaterTestConfig.MINIMUM_INTACT_RISE_HPA) {
            return WaterTestVerdict.WEAK_RESPONSE
        }
        return WaterTestVerdict.INCONCLUSIVE
    }

    fun formatDateTime(millis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return fmt.format(Date(millis))
    }
}

class WaterTestBaselineStore(
    context: Context? = null
) {
    private val appContext = context?.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val BASELINES_JSON = stringPreferencesKey("saved_water_test_baselines_json")
    }

    val baselinesFlow: Flow<List<SavedWaterTestBaseline>>
        get() = appContext?.waterTestDataStore?.data
            ?.catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            ?.map { prefs -> decodeList(prefs[Keys.BASELINES_JSON]) }
            ?: kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun saveBaseline(
        name: String,
        result: WaterTestResult
    ): SavedWaterTestBaseline {
        val cleanName = name.trim().ifBlank { WaterTestConfig.DEFAULT_BASELINE_PRESET_NAME }
        val record = SavedWaterTestBaseline(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            savedAtMillis = result.measuredAtMillis,
            deviceModel = result.deviceModel,
            ipRatingLabel = result.ipRating.label,
            baselineHpa = result.baselineHpa,
            averageRiseHpa = result.averageRiseHpa,
            trialRisesHpa = result.trials.map { it.riseHpa },
            verdictLabel = result.verdict.label
        )
        if (appContext != null) {
            appContext.waterTestDataStore.edit { prefs ->
                val current = decodeList(prefs[Keys.BASELINES_JSON])
                val updated = (listOf(record) + current).take(20)
                prefs[Keys.BASELINES_JSON] = json.encodeToString(updated)
            }
        }
        return record
    }

    suspend fun deleteBaseline(id: String) {
        if (appContext == null) return
        appContext.waterTestDataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.BASELINES_JSON])
            prefs[Keys.BASELINES_JSON] = json.encodeToString(current.filterNot { it.id == id })
        }
    }

    private fun decodeList(raw: String?): List<SavedWaterTestBaseline> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SavedWaterTestBaseline>>(raw) }
            .getOrDefault(emptyList())
    }
}

object WaterTestExporter {

    fun buildWarrantyText(
        result: WaterTestResult,
        comparedBaseline: SavedWaterTestBaseline?
    ): String = buildString {
        appendLine("Rubidium Barometric Water-Seal Check (Warranty Evidence)")
        appendLine("Disclaimer: Estimate, not a certification. Never submerge your phone to check.")
        appendLine("Date: ${WaterTestEngine.formatDateTime(result.measuredAtMillis)}")
        appendLine("Device: ${result.deviceModel}")
        appendLine("Reported IP Rating: ${result.ipRating.label}")
        appendLine("Verdict: ${result.verdict.label}")
        appendLine(String.format(Locale.US, "Average rise: +%.3f hPa", result.averageRiseHpa))
        appendLine(String.format(Locale.US, "Median rise: +%.3f hPa (verdict judged on median)", result.medianRiseHpa))
        appendLine(String.format(Locale.US, "Baseline pressure: %.2f hPa (std %.3f hPa)", result.baselineHpa, result.baselineStdDevHpa))
        result.trials.forEach { t ->
            appendLine(
                String.format(
                    Locale.US,
                    "Trial %d: peak %.2f hPa (+%.3f hPa, %d samples)",
                    t.trialNumber,
                    t.peakHpa,
                    t.riseHpa,
                    t.sampleCount
                )
            )
        }
        if (comparedBaseline != null) {
            val diff = result.averageRiseHpa - comparedBaseline.averageRiseHpa
            appendLine(
                String.format(
                    Locale.US,
                    "Comparison vs \"%s\" (%s): %+.3f hPa (baseline was +%.3f hPa)",
                    comparedBaseline.name,
                    WaterTestEngine.formatDateTime(comparedBaseline.savedAtMillis),
                    diff,
                    comparedBaseline.averageRiseHpa
                )
            )
        }
    }

    fun shareAsText(
        context: Context,
        result: WaterTestResult,
        comparedBaseline: SavedWaterTestBaseline?
    ): String {
        val report = buildWarrantyText(result, comparedBaseline)
        val launched = runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Water-Seal Check · ${result.deviceModel}")
                putExtra(Intent.EXTRA_TEXT, report)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(intent, "Share warranty evidence").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false)

        if (!launched) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Water-Seal Check", report))
            return "Copied warranty summary to clipboard"
        }
        return "Sharing warranty summary"
    }

    fun shareAsImage(
        context: Context,
        result: WaterTestResult,
        comparedBaseline: SavedWaterTestBaseline?
    ): String {
        val textReport = buildWarrantyText(result, comparedBaseline)
        val uri = renderEvidenceCardUri(context, result, comparedBaseline)
            ?: return shareAsText(context, result, comparedBaseline)

        val launched = runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Water-Seal Evidence · ${result.deviceModel}")
                putExtra(Intent.EXTRA_TEXT, textReport)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(intent, "Share warranty card").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false)

        return if (launched) "Sharing warranty card image" else shareAsText(context, result, comparedBaseline)
    }

    private fun renderEvidenceCardUri(
        context: Context,
        result: WaterTestResult,
        comparedBaseline: SavedWaterTestBaseline?
    ): Uri? = runCatching {
        val width = 1080
        val height = if (comparedBaseline != null) 1080 else 960
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Neutral editorial card palette
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF7F5F0.toInt() }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD9D4CA.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F6FEB.toInt() }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF171717.toInt()
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF171717.toInt()
            textSize = 84f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2E2E2E.toInt()
            textSize = 32f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF66635C.toInt()
            textSize = 26f
        }

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val cardRect = RectF(48f, 48f, width - 48f, height - 48f)
        canvas.drawRoundRect(cardRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(cardRect, 36f, 36f, borderPaint)

        // Header bar
        canvas.drawRoundRect(RectF(88f, 92f, 128f, 132f), 10f, 10f, accentPaint)
        canvas.drawText("RUBIDIUM · WATER-SEAL EVIDENCE", 148f, 122f, mutedPaint)
        canvas.drawText("Barometric Seal Check", 88f, 194f, titlePaint)
        canvas.drawText(
            "Estimate, not a certification. Never submerge your phone to check.",
            88f,
            238f,
            mutedPaint
        )

        // Hero reading
        canvas.drawText(
            String.format(Locale.US, "+%.3f hPa", result.averageRiseHpa),
            88f,
            346f,
            heroPaint
        )
        canvas.drawText("Verdict: ${result.verdict.label}", 88f, 404f, bodyPaint)

        // Metadata
        var y = 480f
        val lineStep = 50f
        canvas.drawText("Date: ${WaterTestEngine.formatDateTime(result.measuredAtMillis)}", 88f, y, bodyPaint)
        y += lineStep
        canvas.drawText("Device: ${result.deviceModel} · IP: ${result.ipRating.label}", 88f, y, bodyPaint)
        y += lineStep
        canvas.drawText(
            String.format(Locale.US, "Baseline: %.2f hPa (std %.3f hPa)", result.baselineHpa, result.baselineStdDevHpa),
            88f,
            y,
            bodyPaint
        )
        y += lineStep + 12f
        result.trials.forEach { t ->
            canvas.drawText(
                String.format(
                    Locale.US,
                    "Trial %d: peak %.2f hPa · rise +%.3f hPa (%d samples)",
                    t.trialNumber,
                    t.peakHpa,
                    t.riseHpa,
                    t.sampleCount
                ),
                88f,
                y,
                mutedPaint
            )
            y += 42f
        }
        if (comparedBaseline != null) {
            val diff = result.averageRiseHpa - comparedBaseline.averageRiseHpa
            y += 16f
            canvas.drawText(
                String.format(
                    Locale.US,
                    "Compared vs \"%s\": %+.3f hPa (was +%.3f hPa)",
                    comparedBaseline.name,
                    diff,
                    comparedBaseline.averageRiseHpa
                ),
                88f,
                y,
                bodyPaint
            )
        }

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "rubidium_water_test_evidence.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()
}
