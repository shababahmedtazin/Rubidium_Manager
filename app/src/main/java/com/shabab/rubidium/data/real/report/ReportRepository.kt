package com.shabab.rubidium.data.real.report

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.DeviceIdentityRepository
import com.shabab.rubidium.data.LabRepository
import com.shabab.rubidium.data.local.ReportHistoryEntity
import com.shabab.rubidium.data.local.RubidiumDatabase
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.LabReportFormat
import com.shabab.rubidium.data.model.ResourceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One row of the report history list (Room `report_history`). */
data class ReportHistoryEntry(
    val id: Long,
    val ts: Long,
    val format: LabReportFormat,
    val moduleIds: List<String>,
    val sizeBytes: Long,
    val includedSensitive: Boolean,
    val uri: String?,
    val fileName: String
)

/** A finished report file on disk (cache/reports/), ready to share or save. */
data class GeneratedReport(
    val file: File,
    val format: LabReportFormat,
    val sizeBytes: Long,
    /** PDF only; null for text formats. */
    val pageCount: Int?,
    val moduleIds: List<String>,
    val includedSensitive: Boolean
)

interface ReportRepository {
    /**
     * Builds the model for [moduleIds] (in the given order) on IO.
     * Each module reads its repository's latest cached snapshot via
     * `observeModule(id)`; a module with no data within 5 s becomes a
     * "Not collected" section instead of failing the whole report.
     * [onProgress] receives 0..1 as modules land. Cancellation (the
     * ViewModel's Cancel button) aborts between modules and inside
     * the PDF pass.
     */
    suspend fun buildModel(
        moduleIds: List<String>,
        includeSensitive: Boolean,
        onProgress: (Float) -> Unit = {}
    ): ReportModel

    /** Text rendering of a model (TEXT → text, JSON → JSON, HTML → HTML, PDF → the text rendering used for Copy). */
    fun renderText(model: ReportModel, format: LabReportFormat): String

    /** Writes the model to cache/reports/ and returns the file. Records nothing — call [recordHistory] for Share/Save. */
    suspend fun writeFile(model: ReportModel, format: LabReportFormat): GeneratedReport

    fun shareUri(file: File): Uri

    /** Copies a generated file to the user's chosen [uri] (CreateDocument). Returns bytes written. */
    suspend fun saveToUri(file: File, uri: Uri): Long

    fun observeHistory(): Flow<List<ReportHistoryEntry>>

    suspend fun recordHistory(report: GeneratedReport, model: ReportModel)

    /** Deletes the history row and its cached file (if it still exists). */
    suspend fun deleteHistory(entry: ReportHistoryEntry)
}

/**
 * W10.1 — real report generation, sharing and history.
 *
 * - Share files live in cacheDir/reports/ and are pruned after 24 h
 *   (same window as the buyer's-report exports).
 * - FileProvider is the existing `${applicationId}.fileprovider`
 *   (file_paths.xml gained the `cache-path reports/` entry).
 * - Large reports (all modules) run on IO with progress + cancel;
 *   the PDF pass closes each page immediately (see PdfWriter).
 */
class RealReportRepository(
    context: Context,
    private val labRepository: LabRepository,
    private val identityRepository: DeviceIdentityRepository,
    private val database: RubidiumDatabase,
    /**
     * Supplies the live hardware-test suite state for the "tests"
     * module enrichment. A lambda (not a DataStoreTestRepository
     * reference) so this file stays free of the test-store type —
     * the container passes the cast.
     */
    private val testsSnapshot: (() -> HardwareTestSuiteState?)? = null
) : ReportRepository {

    private val appContext = context.applicationContext
    private val reportsDir: File get() = File(appContext.cacheDir, "reports")

    override suspend fun buildModel(
        moduleIds: List<String>,
        includeSensitive: Boolean,
        onProgress: (Float) -> Unit
    ): ReportModel = withContext(Dispatchers.IO) {
        val header = runCatching { identityRepository.refreshSnapshot() }
            .map { ReportHeader.fromIdentity(it, BuildConfig.VERSION_NAME) }
            .getOrElse { ReportHeader.fromBuild(BuildConfig.VERSION_NAME) }
        val suiteSnapshot = testsSnapshot?.invoke()
        val specs = moduleIds.mapIndexed { index, moduleId ->
            currentCoroutineContext().ensureActive()
            val spec = runCatching {
                withTimeoutOrNull(MODULE_TIMEOUT_MS) {
                    val state = labRepository.observeModule(moduleId).first {
                        it is ResourceState.Success
                    }
                    (state as? ResourceState.Success)?.data
                }
            }.getOrNull()
            onProgress((index + 1).toFloat() / moduleIds.size.coerceAtLeast(1))
            moduleId to spec
        }
        val modules = specs.mapNotNull { it.second }
        val collectedIds = modules.map { it.id }.toSet()
        val base = ReportModelBuilder.fromModules(
            modules = modules,
            header = header,
            includeSensitive = includeSensitive,
            testsSnapshot = suiteSnapshot
        )
        val missing = specs.filter { it.second == null }.map { it.first }
            .filterNot { it in collectedIds }
        if (missing.isEmpty()) {
            base
        } else {
            // Keep the section order identical to the requested order,
            // with "Not collected" sections in their requested place.
            val order = moduleIds.withIndex().associate { it.value to it.index }
            val extra = missing.map { ReportModelBuilder.notCollectedSection(it, it, "Hardware Lab") }
            base.copy(
                sections = (base.sections + extra)
                    .sortedBy { order[it.moduleId] ?: Int.MAX_VALUE }
            )
        }
    }

    override fun renderText(model: ReportModel, format: LabReportFormat): String = when (format) {
        LabReportFormat.TEXT -> TextWriter.write(model)
        LabReportFormat.JSON -> JsonWriter.write(model)
        LabReportFormat.HTML -> HtmlWriter.write(model)
        // Copy for PDF is the text rendering (there is no text in a
        // PDF to copy); Share/Save use the real PDF bytes.
        LabReportFormat.PDF -> TextWriter.write(model)
    }

    override suspend fun writeFile(model: ReportModel, format: LabReportFormat): GeneratedReport =
        withContext(Dispatchers.IO) {
            val dir = reportsDir
            if (!dir.exists()) dir.mkdirs()
            pruneStaleReports(dir, System.currentTimeMillis())
            val file = File(dir, fileNameFor(format, System.currentTimeMillis()))
            var pageCount: Int? = null
            if (format == LabReportFormat.PDF) {
                // Captured once: the onPage callback is a plain
                // lambda (not suspend), so it cannot call
                // currentCoroutineContext() itself.
                val jobContext = currentCoroutineContext()
                FileOutputStream(file).use { out ->
                    // onPage is not the last parameter (photos is), so
                    // the cancellation lambda cannot be a trailing
                    // lambda — pass it by name.
                    pageCount = PdfWriter.write(model, out, onPage = { jobContext.isActive })
                }
            } else {
                file.writeText(renderText(model, format), Charsets.UTF_8)
            }
            GeneratedReport(
                file = file,
                format = format,
                sizeBytes = file.length(),
                pageCount = pageCount,
                moduleIds = model.sections.map { it.moduleId },
                includedSensitive = model.includeSensitive
            )
        }

    override fun shareUri(file: File): Uri =
        FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)

    override suspend fun saveToUri(file: File, uri: Uri): Long = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        (resolver.openOutputStream(uri) ?: error("Could not open $uri for writing")).use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
        }
        file.length()
    }

    override fun observeHistory(): Flow<List<ReportHistoryEntry>> =
        database.reportHistoryDao().observeAll().map { rows ->
            rows.map { it.toEntry() }
        }

    override suspend fun recordHistory(report: GeneratedReport, model: ReportModel) {
        withContext(Dispatchers.IO) {
            database.reportHistoryDao().insert(
                ReportHistoryEntity(
                    ts = System.currentTimeMillis(),
                    format = report.format.name,
                    modules = report.moduleIds.joinToString(","),
                    sizeBytes = report.sizeBytes,
                    includedSensitive = report.includedSensitive,
                    uri = runCatching { shareUri(report.file).toString() }.getOrNull(),
                    fileName = report.file.name
                )
            )
        }
    }

    override suspend fun deleteHistory(entry: ReportHistoryEntry) {
        withContext(Dispatchers.IO) {
            database.reportHistoryDao().deleteById(entry.id)
            if (entry.fileName.isNotBlank()) {
                runCatching { File(reportsDir, sanitizeFileName(entry.fileName)).delete() }
            }
        }
    }

    private fun ReportHistoryEntity.toEntry(): ReportHistoryEntry {
        val format = runCatching { LabReportFormat.valueOf(format) }
            .getOrDefault(LabReportFormat.TEXT)
        return ReportHistoryEntry(
            id = id,
            ts = ts,
            format = format,
            moduleIds = modules.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            sizeBytes = sizeBytes,
            includedSensitive = includedSensitive,
            uri = uri,
            fileName = fileName
        )
    }

    companion object {
        /** Per-module snapshot wait (prompt: 5 s, then "Not collected"). */
        const val MODULE_TIMEOUT_MS = 5_000L

        /** Share-cache lifetime (prompt: cleaned after 24 h). */
        const val REPORT_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L

        fun fileNameFor(format: LabReportFormat, nowMs: Long): String {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(nowMs))
            return sanitizeFileName("rubidium-report-$stamp.${format.extension}")
        }

        /** Strips anything that is not safe in a file name. */
        fun sanitizeFileName(name: String): String =
            name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120).ifBlank { "rubidium-report" }

        /** Deletes cache files older than [REPORT_CACHE_MAX_AGE_MS]. Pure over a dir + clock, unit-tested. */
        fun pruneStaleReports(dir: File, nowMs: Long): Int {
            var deleted = 0
            dir.listFiles()?.forEach { file ->
                if (file.isFile && nowMs - file.lastModified() > REPORT_CACHE_MAX_AGE_MS) {
                    if (runCatching { file.delete() }.getOrDefault(false)) deleted++
                }
            }
            return deleted
        }
    }
}
