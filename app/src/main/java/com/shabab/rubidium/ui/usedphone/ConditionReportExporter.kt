package com.shabab.rubidium.ui.usedphone

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.FileProvider
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import com.shabab.rubidium.data.real.report.PdfWriter
import com.shabab.rubidium.data.real.report.ReportHeader
import com.shabab.rubidium.data.real.report.ReportModel
import com.shabab.rubidium.data.real.report.ReportRow
import com.shabab.rubidium.data.real.report.ReportSection
import com.shabab.rubidium.ui.usedcheck.ReportExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * W10.4 — Condition report PDF now goes through the W10.1
 * [PdfWriter] (multi-page, measured layout) instead of the old
 * single-page canvas writer; the designed summary card survives as
 * the IMAGE export (Bitmap render of [drawReportPage]) — exactly
 * what the W10.4 spec wants. The Buyer's report functions delegate
 * to [ReportExport] (one buyer implementation, no duplication).
 *
 * IMEI is excluded from the Condition report unless opted in; the
 * Buyer's report masks it (`•••• •••• •••• 123`) unless opted in.
 * Both PDFs carry the disclaimer "Estimates; not a guarantee".
 */
object ConditionReportExporter {

    suspend fun saveConditionReport(
        context: Context,
        snapshot: ConditionReportSnapshot,
        directory: File = File(context.filesDir, "reports")
    ): Result<File> = runCatching {
        if (!directory.exists()) directory.mkdirs()
        val ext = snapshot.exportFormat.extension
        val file = File(directory, "rubidium_condition_${snapshot.generatedDateLabel}.$ext")
        when (snapshot.exportFormat) {
            ConditionExportFormat.PDF -> withContext(Dispatchers.IO) {
                FileOutputStream(file).use { out ->
                    PdfWriter.write(buildConditionReportModel(snapshot), out)
                }
            }
            ConditionExportFormat.IMAGE -> withContext(Dispatchers.IO) {
                writePng(file, snapshot)
            }
        }
        file
    }

    private fun pruneOldExports(exportDir: File) {
        runCatching {
            val cutoffMs = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
            exportDir.listFiles { file ->
                file.isFile && file.lastModified() in 1L until cutoffMs
            }?.forEach { stale -> runCatching { stale.delete() } }
        }
    }

    suspend fun shareConditionReport(
        context: Context,
        snapshot: ConditionReportSnapshot
    ): Result<File> = runCatching {
        val exportDir = File(context.cacheDir, "exports")
        pruneOldExports(exportDir)
        val file = saveConditionReport(context, snapshot, exportDir).getOrThrow()
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = snapshot.exportFormat.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Rubidium Condition Report (${snapshot.result.grade.label})")
            putExtra(
                Intent.EXTRA_TEXT,
                buildPlainTextSummary(snapshot)
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share condition report").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
        file
    }

    fun shareBatteryLogCsv(
        context: Context,
        csvContent: String
    ): Result<File> = runCatching {
        val exportDir = File(context.cacheDir, "exports")
        pruneOldExports(exportDir)
        if (!exportDir.exists()) exportDir.mkdirs()
        val file = File(exportDir, "rubidium_battery_log.csv")
        file.writeText(csvContent)
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Rubidium Battery Log CSV")
            putExtra(Intent.EXTRA_TEXT, csvContent)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Export Battery Log CSV").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
        file
    }

    fun buildPlainTextSummary(snapshot: ConditionReportSnapshot): String = buildString {
        val ov = snapshot.overview
        appendLine("Rubidium Condition Report · ${snapshot.generatedDateLabel}")
        appendLine("Grade: ${snapshot.result.grade.label} (${snapshot.result.score}/100)")
        appendLine("Device: ${ov.marketingName} (${ov.modelCode})")
        appendLine("OS: ${ov.osVersion}")
        appendLine("Memory & Storage: ${ov.ramSummary} / ${ov.storageSummary}")
        if (snapshot.includeImei) {
            appendLine("IMEI: ${ov.rawImeiForOptIn}")
        } else {
            appendLine("IMEI: Excluded by default")
        }
        appendLine("Battery: ${batteryText(snapshot)}")
        appendLine("Diagnostics: ${ov.testsPassedCount} passed, ${ov.testsFailedCount} failed / ${ov.testsTotalCount}")
        appendLine("Spec check: ${ov.specVerdictLabel}")
        snapshot.result.resaleEstimate?.let { est ->
            appendLine(
                "Resale estimate: ${est.currency.symbol}${est.minAmount} – ${est.currency.symbol}${est.maxAmount} (${est.currency.code}) · Estimate, not a quote"
            )
        }
        appendLine("Estimates; not a guarantee.")
    }.trimEnd()

    /** Null-safe battery line for the text summary and the PDF rows. */
    fun batteryText(snapshot: ConditionReportSnapshot): String {
        val ov = snapshot.overview
        return if (ov.batteryHealthPercent != null) {
            "${ov.batteryHealthPercent}% health · ${ov.batteryCycles?.let { "$it cycles" } ?: "cycles unknown"}"
        } else {
            "health unknown — needs a charge test"
        }
    }

    /** The condition report as a W10.1 ReportModel — pure, no I/O. */
    fun buildConditionReportModel(snapshot: ConditionReportSnapshot): ReportModel {
        val ov = snapshot.overview
        val header = ReportHeader(
            appVersion = BuildConfig.VERSION_NAME,
            generatedAt = snapshot.generatedDateLabel,
            deviceMarketingName = ov.marketingName,
            model = ov.modelCode,
            androidRelease = ov.osVersion,
            apiLevel = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "Unknown" }
        )
        val estimateText = snapshot.result.resaleEstimate?.let { est ->
            "${est.currency.symbol}${est.minAmount} – ${est.currency.symbol}${est.maxAmount} " +
                "(${est.currency.code}) · ${est.ageYearsLabel} · Estimate, not a quote"
        } ?: "No estimate — no original price entered"
        val sections = listOf(
            ReportSection(
                moduleId = "verdict",
                title = "Condition grade",
                group = "Verdict",
                summary = snapshot.result.grade.summary,
                rows = listOf(
                    ReportRow("Grade", "${snapshot.result.grade.label} — ${snapshot.result.grade.summary}"),
                    ReportRow("Score", "${snapshot.result.score}/100"),
                    ReportRow("Resale estimate", estimateText)
                )
            ),
            ReportSection(
                moduleId = "device",
                title = "Device",
                group = "Device",
                summary = "${ov.marketingName} (${ov.modelCode})",
                rows = listOf(
                    ReportRow("Operating system", ov.osVersion),
                    ReportRow("Memory / Storage", "${ov.ramSummary} · ${ov.storageSummary}"),
                    ReportRow(
                        "IMEI",
                        if (snapshot.includeImei) ov.rawImeiForOptIn else "Excluded (privacy default)"
                    ),
                    ReportRow("Battery health", batteryText(snapshot)),
                    ReportRow(
                        "Diagnostics",
                        "${ov.testsPassedCount} passed, ${ov.testsFailedCount} failed / ${ov.testsTotalCount}"
                    ),
                    ReportRow("Spec check", ov.specVerdictLabel)
                )
            ),
            ReportSection(
                moduleId = "answers",
                title = "Condition answers",
                group = "Answers",
                summary = "",
                rows = listOf(
                    ReportRow("Screen / Body", "${snapshot.questions.screen.label} / ${snapshot.questions.body.label}"),
                    ReportRow(
                        "Back glass / Buttons",
                        "${snapshot.questions.backGlass.label} / " +
                            if (snapshot.questions.buttonsAllWorking) "All working" else "Issues reported"
                    ),
                    ReportRow(
                        "Accessories",
                        listOfNotNull(
                            if (snapshot.questions.hasBox) "Box" else null,
                            if (snapshot.questions.hasCharger) "Charger" else null
                        ).ifEmpty { listOf("None") }.joinToString(", ")
                    ),
                    ReportRow("Warranty left", "${snapshot.questions.warrantyMonthsLeft} months")
                )
            ),
            ReportSection(
                moduleId = "factors",
                title = "Grade factors",
                group = "Factors",
                summary = "",
                rows = snapshot.result.loweringReasons.mapIndexed { idx, reason ->
                    ReportRow("Factor ${idx + 1}", reason)
                },
                emptyNote = "No lowering factors."
            ),
            ReportSection(
                moduleId = "disclaimer",
                title = "Disclaimer",
                group = "Disclaimer",
                summary = "",
                rows = listOf(
                    ReportRow(
                        "Disclaimer",
                        "Estimates; not a guarantee. Battery health, condition grades " +
                            "and resale ranges are estimates based on on-device checks — " +
                            "not a quote and not a guarantee of the phone's condition or history."
                    )
                )
            )
        )
        return ReportModel(
            header = header,
            sections = sections,
            includeSensitive = snapshot.includeImei,
            sensitiveExcludedCount = 0,
            title = "Rubidium Condition Report"
        )
    }

    private fun writePng(target: File, snapshot: ConditionReportSnapshot) {
        val width = 1080
        val height = 1520
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.save()
        canvas.scale(width / 595f, height / 842f)
        drawReportPage(canvas, 595f, 842f, snapshot)
        canvas.restore()
        FileOutputStream(target).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        bitmap.recycle()
    }

    private fun drawReportPage(
        canvas: Canvas,
        width: Float,
        height: Float,
        snapshot: ConditionReportSnapshot
    ) {
        val paperPaint = Paint().apply { color = Color.rgb(246, 244, 239) }
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(24, 23, 21) }
        val signalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 106, 61) }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(253, 252, 249) }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(104, 100, 94)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(246, 244, 239)
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val gradePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 54f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        canvas.drawRect(0f, 0f, width, height, paperPaint)
        canvas.drawRoundRect(24f, 24f, width - 24f, 128f, 24f, 24f, inkPaint)
        canvas.drawCircle(52f, 52f, 6f, signalPaint)
        canvas.drawText("RUBIDIUM CONDITION REPORT", 68f, 56f, mutedPaint.apply { color = Color.rgb(212, 208, 200) })
        canvas.drawText(snapshot.overview.marketingName, 44f, 92f, titlePaint)
        canvas.drawText("Date: ${snapshot.generatedDateLabel} · ${snapshot.overview.modelCode}", 44f, 114f, mutedPaint)

        // Reset muted color for paper
        mutedPaint.color = Color.rgb(104, 100, 94)

        // Grade panel
        canvas.drawRoundRect(24f, 148f, width - 24f, 260f, 20f, 20f, cardPaint)
        canvas.drawText(snapshot.result.grade.label, 44f, 218f, gradePaint)
        canvas.drawText("Score ${snapshot.result.score}/100", 148f, 190f, bodyPaint)
        canvas.drawText(snapshot.result.grade.summary, 148f, 212f, mutedPaint)
        snapshot.result.resaleEstimate?.let { est ->
            canvas.drawText(
                "Resale range: ${est.currency.symbol}${est.minAmount} - ${est.currency.symbol}${est.maxAmount} (${est.currency.code}) · Estimate, not a quote",
                44f,
                244f,
                bodyPaint
            )
        }

        var y = 296f
        fun drawLineItem(label: String, value: String) {
            canvas.drawText(label, 36f, y, mutedPaint)
            canvas.drawText(value, 200f, y, bodyPaint)
            y += 26f
        }

        val ov = snapshot.overview
        drawLineItem("Operating system", ov.osVersion)
        drawLineItem("Memory / Storage", "${ov.ramSummary} · ${ov.storageSummary}")
        drawLineItem("IMEI", if (snapshot.includeImei) ov.rawImeiForOptIn else "Excluded (privacy default)")
        drawLineItem("Battery health", batteryText(snapshot))
        drawLineItem("Diagnostics", "${ov.testsPassedCount} passed, ${ov.testsFailedCount} failed / ${ov.testsTotalCount}")
        drawLineItem("Spec check", ov.specVerdictLabel)
        drawLineItem("Screen / Body", "${snapshot.questions.screen.label} / ${snapshot.questions.body.label}")
        drawLineItem("Back glass / Buttons", "${snapshot.questions.backGlass.label} / ${if (snapshot.questions.buttonsAllWorking) "All working" else "Issues reported"}")
        drawLineItem(
            "Accessories",
            listOfNotNull(
                if (snapshot.questions.hasBox) "Box" else null,
                if (snapshot.questions.hasCharger) "Charger" else null
            ).ifEmpty { listOf("None") }.joinToString(", ")
        )
        drawLineItem("Warranty left", "${snapshot.questions.warrantyMonthsLeft} months")

        if (snapshot.result.loweringReasons.isNotEmpty()) {
            y += 12f
            canvas.drawText("Grade factors", 36f, y, bodyPaint)
            y += 22f
            snapshot.result.loweringReasons.take(6).forEach { reason ->
                canvas.drawText("• $reason", 44f, y, mutedPaint)
                y += 20f
            }
        }
    }

    // ---- Buyer's report: delegates to the single implementation in ReportExport ----

    suspend fun saveBuyerReport(
        context: Context,
        document: com.shabab.rubidium.data.model.BuyerReportDocument,
        directory: File = File(context.filesDir, "reports")
    ): Result<File> = runCatching {
        if (!directory.exists()) directory.mkdirs()
        when (document.format) {
            ConditionExportFormat.PDF ->
                ReportExport.saveBuyerReportPdf(context, document, directory).getOrThrow()
            ConditionExportFormat.IMAGE -> {
                val file = File(directory, "rubidium_buyer_check_${document.generatedDateLabel}.png")
                withContext(Dispatchers.IO) {
                    ReportExport.writeBuyerImage(file, document)
                }
                file
            }
        }
    }

    suspend fun shareBuyerReport(
        context: Context,
        document: com.shabab.rubidium.data.model.BuyerReportDocument
    ): Result<File> = runCatching {
        val exportDir = File(context.cacheDir, "exports")
        pruneOldExports(exportDir)
        val file = saveBuyerReport(context, document, exportDir).getOrThrow()
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = document.format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_SUBJECT,
                "Rubidium Buyer's Report · Grade ${document.verdict.grade.label}"
            )
            putExtra(Intent.EXTRA_TEXT, buildBuyerPlainTextSummary(document))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share buyer's report").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
        file
    }

    fun buildBuyerPlainTextSummary(document: com.shabab.rubidium.data.model.BuyerReportDocument): String =
        ReportExport.buildPlainTextSummary(document)
}
