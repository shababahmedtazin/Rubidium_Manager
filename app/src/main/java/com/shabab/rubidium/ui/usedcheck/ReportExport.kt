package com.shabab.rubidium.ui.usedcheck

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.shabab.rubidium.BuildConfig
import com.shabab.rubidium.data.model.BuyerReportDocument
import com.shabab.rubidium.data.model.UsedCheckBatteryVerdict
import com.shabab.rubidium.data.real.report.PdfWriter
import com.shabab.rubidium.data.real.report.ReportHeader
import com.shabab.rubidium.data.real.report.ReportModel
import com.shabab.rubidium.data.real.report.ReportRow
import com.shabab.rubidium.data.real.report.ReportSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * W10.4 — exports and shares Used Phone Buyer's Reports as real
 * multi-page PDFs via the W10.1 [PdfWriter] (A4, measured layout,
 * "Rubidium · page n/N" footer). The old single-page canvas writer
 * (content silently dropped past the page bottom, no photos, no
 * disclaimer, no spec table) is deleted.
 *
 * - Device identity: IMEI masked `•••• •••• •••• 123` unless opted in.
 * - Checklist table: per-item PASS/FAIL/SKIP words (grayscale-safe).
 * - Battery verdict, spec check table, notes, verdict grade, date.
 * - Up to 6 photos, downscaled to ≤1000 px, JPEG 80, one per page.
 * - Disclaimer: "Estimates; not a guarantee".
 * - Share via FileProvider; Save to filesDir/reports.
 *
 * The IMAGE format keeps the designed-card PNG (the same split as
 * the Condition report: PDF = PdfWriter, image = the summary card
 * bitmap). Photo decoding runs on IO — the save/share entry points
 * are suspend.
 */
object ReportExport {

    private const val MAX_PHOTOS = 6
    private const val MAX_PHOTO_DIM_PX = 1000
    private const val MAX_EXPORT_AGE_MS = 24 * 60 * 60 * 1000L

    suspend fun saveBuyerReportPdf(
        context: Context,
        document: BuyerReportDocument,
        directory: File = File(context.filesDir, "reports")
    ): Result<File> = runCatching {
        if (!directory.exists()) directory.mkdirs()
        val safeDate = document.generatedDateLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(directory, "rubidium_buyer_report_$safeDate.pdf")
        writePdfFile(context, file, document)
        file
    }

    suspend fun shareBuyerReportPdf(
        context: Context,
        document: BuyerReportDocument
    ): Result<File> = runCatching {
        val exportDir = File(context.cacheDir, "exports")
        pruneStaleExports(exportDir)
        val file = saveBuyerReportPdf(context, document, exportDir).getOrThrow()
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_SUBJECT,
                "Rubidium Buyer's Report · Grade ${document.verdict.grade.label}"
            )
            putExtra(Intent.EXTRA_TEXT, buildPlainTextSummary(document))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share buyer's report").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        file
    }

    fun buildPlainTextSummary(document: BuyerReportDocument): String = buildString {
        val verdict = document.verdict
        appendLine("Rubidium Buyer's Report · ${document.generatedDateLabel}")
        appendLine("Grade: ${verdict.grade.label} — ${verdict.grade.headline}")
        appendLine("Device: ${document.marketingName} (${document.modelCode})")
        appendLine("OS: ${document.osVersion} · ${document.memorySummary} / ${document.storageSummary}")
        val imeiLine = if (document.includeImei) {
            document.rawImeiForOptIn.ifBlank { document.maskedImei }
        } else {
            "${document.maskedImei} (masked)"
        }
        appendLine("IMEI: $imeiLine")
        appendLine("Battery verdict: ${batteryLine(verdict.batteryVerdict)}")
        appendLine("Spec check: ${verdict.specVerdictLabel}")
        appendLine(
            "Results: ${verdict.passCount} pass · ${verdict.failCount} fail · " +
                "${verdict.skipCount} skipped · ${verdict.untestedCount} pending"
        )
        if (verdict.dealBreakers.isNotEmpty()) {
            appendLine("Deal-breakers:")
            verdict.dealBreakers.forEach { appendLine("  - $it") }
        }
        if (verdict.negotiationPoints.isNotEmpty()) {
            appendLine("Negotiation points:")
            verdict.negotiationPoints.forEach { appendLine("  - $it") }
        }
        document.stepSummaries.forEach { step ->
            appendLine("${step.stepTitle}: ${step.statusLabel} (${step.detail})")
        }
        if (document.notes.isNotBlank()) {
            appendLine("Notes: ${document.notes}")
        }
        appendLine("Estimates; not a guarantee.")
    }.trimEnd()

    /** Null-safe battery line, shared by the text summary and the PDF rows. */
    fun batteryLine(batteryVerdict: UsedCheckBatteryVerdict): String {
        val health = batteryVerdict.healthPercent?.let { "$it%" } ?: "Not estimable"
        val cycles = batteryVerdict.cycles?.let { "$it cycles" } ?: "cycles unknown"
        return "$health ($cycles) · ${batteryVerdict.tier.pillLabel}"
    }

    /** The buyer report as a W10.1 ReportModel — pure, no I/O. */
    fun buildReportModel(document: BuyerReportDocument): ReportModel {
        val verdict = document.verdict
        val header = ReportHeader(
            appVersion = BuildConfig.VERSION_NAME,
            generatedAt = document.generatedDateLabel,
            deviceMarketingName = document.marketingName,
            model = document.modelCode,
            androidRelease = document.osVersion,
            apiLevel = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "Unknown" }
        )
        val imeiValue = if (document.includeImei) {
            document.rawImeiForOptIn.ifBlank { document.maskedImei }
        } else {
            "${document.maskedImei} (masked)"
        }
        val sections = listOf(
            ReportSection(
                moduleId = "verdict",
                title = "Verdict",
                group = "Buyer verdict",
                summary = verdict.grade.headline,
                rows = listOf(
                    ReportRow("Grade", "${verdict.grade.label} — ${verdict.grade.headline}"),
                    ReportRow(
                        "Results",
                        "${verdict.passCount} pass · ${verdict.failCount} fail · " +
                            "${verdict.skipCount} skipped · ${verdict.untestedCount} pending"
                    ),
                    ReportRow(
                        "Deal-breakers",
                        verdict.dealBreakers.ifEmpty { listOf("None") }.joinToString("; ")
                    ),
                    ReportRow(
                        "Negotiation points",
                        verdict.negotiationPoints.ifEmpty { listOf("None") }.joinToString("; ")
                    )
                )
            ),
            ReportSection(
                moduleId = "device",
                title = "Device identity",
                group = "Device",
                summary = "${document.marketingName} (${document.modelCode})",
                rows = listOf(
                    ReportRow("Device", "${document.marketingName} (${document.modelCode})"),
                    ReportRow("OS / Hardware", "${document.osVersion} · ${document.memorySummary} / ${document.storageSummary}"),
                    ReportRow("IMEI", imeiValue),
                    ReportRow("Inspection date", document.generatedDateLabel)
                )
            ),
            ReportSection(
                moduleId = "battery",
                title = "Battery verdict",
                group = "Battery",
                summary = verdict.batteryVerdict.tier.guidance,
                rows = buildList {
                    add(ReportRow("Battery", batteryLine(verdict.batteryVerdict)))
                    if (verdict.batteryVerdict.ageReplacementNote.isNotBlank()) {
                        add(ReportRow("Note", verdict.batteryVerdict.ageReplacementNote))
                    }
                }
            ),
            ReportSection(
                moduleId = "checklist",
                title = "Checklist results",
                group = "Checklist",
                summary = "${verdict.passCount} pass · ${verdict.failCount} fail · " +
                    "${verdict.skipCount} skipped · ${verdict.untestedCount} pending",
                rows = document.checklistLines.map { line ->
                    ReportRow(
                        label = line.stepTitle,
                        value = line.statusLabel +
                            line.detail.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                    )
                },
                emptyNote = "No checklist items recorded."
            ),
            ReportSection(
                moduleId = "spec",
                title = "Spec check",
                group = "Spec check",
                summary = verdict.specVerdictLabel,
                rows = document.specRows.map { row ->
                    ReportRow(
                        label = row.label,
                        value = "${row.detectedValue} (official: ${row.officialValue}) — ${row.led.label}"
                    )
                },
                emptyNote = "No reference spec matched — no spec rows to show."
            ),
            ReportSection(
                moduleId = "notes",
                title = "Notes",
                group = "Notes",
                summary = "",
                rows = listOf(
                    ReportRow(
                        "Inspector notes",
                        document.notes.ifBlank { "None" }
                    )
                )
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
                            "and spec matches are estimates based on on-device checks — " +
                            "not a guarantee of the phone's condition or history."
                    )
                )
            )
        )
        return ReportModel(
            header = header,
            sections = sections,
            includeSensitive = document.includeImei,
            sensitiveExcludedCount = 0,
            title = "Rubidium Buyer's Report"
        )
    }

    private suspend fun writePdfFile(context: Context, target: File, document: BuyerReportDocument) {
        val model = buildReportModel(document)
        val photos = withContext(Dispatchers.IO) {
            decodeReportPhotos(context, document.attachedPhotoUris)
        }
        try {
            withContext(Dispatchers.IO) {
                FileOutputStream(target).use { out ->
                    PdfWriter.write(model, out, photos = photos)
                }
            }
        } finally {
            photos.forEach { it.recycle() }
        }
    }

    /**
     * Up to [MAX_PHOTOS] photos, downscaled to ≤1000 px on the longest
     * side, JPEG 80 round-trip. A photo that cannot be decoded (the
     * picker URI expired) is skipped, never fatal.
     */
    private fun decodeReportPhotos(context: Context, uris: List<String>): List<Bitmap> =
        uris.take(MAX_PHOTOS).mapNotNull { uriString ->
            runCatching {
                val uri = Uri.parse(uriString)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                if (maxDim <= 0) return@mapNotNull null
                val sample = (maxDim / MAX_PHOTO_DIM_PX).coerceAtLeast(1)
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: return@mapNotNull null
                val scale = minOf(1f, MAX_PHOTO_DIM_PX.toFloat() / maxOf(raw.width, raw.height))
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true
                    )
                } else {
                    raw
                }
                if (scaled !== raw) raw.recycle()
                val bytes = ByteArrayOutputStream().also {
                    scaled.compress(Bitmap.CompressFormat.JPEG, 80, it)
                }.toByteArray()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }

    private fun writeBuyerPng(target: File, document: BuyerReportDocument) {
        val width = 1080
        val height = 1520
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.save()
        canvas.scale(width / 595f, height / 842f)
        drawBuyerReportPage(canvas, 595f, 842f, document)
        canvas.restore()
        FileOutputStream(target).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        bitmap.recycle()
    }

    /** The buyer IMAGE format: the designed summary card, not the PDF. */
    fun writeBuyerImage(target: File, document: BuyerReportDocument) {
        writeBuyerPng(target, document)
    }

    private fun drawBuyerReportPage(
        canvas: Canvas,
        width: Float,
        height: Float,
        doc: BuyerReportDocument
    ) {
        val paperPaint = Paint().apply { color = Color.rgb(246, 244, 239) }
        val butterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 201, 60) }
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(24, 23, 21) }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(253, 252, 249) }
        val dangerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(209, 43, 43)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(104, 100, 94)
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val gradePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 48f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        canvas.drawRect(0f, 0f, width, height, paperPaint)
        canvas.drawRoundRect(24f, 20f, width - 24f, 122f, 24f, 24f, butterPaint)
        canvas.drawCircle(48f, 44f, 5f, inkPaint)
        canvas.drawText("RUBIDIUM USED PHONE BUYER'S REPORT", 62f, 48f, mutedPaint)
        canvas.drawText(doc.marketingName, 40f, 82f, titlePaint)
        canvas.drawText("Date: ${doc.generatedDateLabel} · ${doc.modelCode}", 40f, 104f, bodyPaint)

        canvas.drawRoundRect(24f, 138f, width - 24f, 224f, 18f, 18f, cardPaint)
        canvas.drawText(doc.verdict.grade.label, 42f, 196f, gradePaint)
        canvas.drawText(doc.verdict.grade.headline, 168f, 174f, bodyPaint)
        canvas.drawText(
            "${doc.verdict.passCount} pass · ${doc.verdict.failCount} fail · ${doc.verdict.skipCount} skip",
            168f,
            196f,
            mutedPaint
        )

        var y = 248f
        fun line(label: String, value: String) {
            canvas.drawText(label, 36f, y, mutedPaint)
            canvas.drawText(value, 190f, y, bodyPaint)
            y += 20f
        }
        line("OS / Hardware", "${doc.osVersion} · ${doc.memorySummary} / ${doc.storageSummary}")
        line("IMEI", if (doc.includeImei) doc.rawImeiForOptIn.ifBlank { doc.maskedImei } else "${doc.maskedImei} (masked)")
        line("Battery verdict", batteryLine(doc.verdict.batteryVerdict))
        line("Spec check", doc.verdict.specVerdictLabel)
        line("Photos attached", "${doc.attachedPhotoUris.size}")

        if (doc.verdict.dealBreakers.isNotEmpty()) {
            y += 8f
            canvas.drawText("Deal-breakers:", 36f, y, dangerPaint)
            y += 18f
            doc.verdict.dealBreakers.take(4).forEach { db ->
                canvas.drawText("• $db", 44f, y, dangerPaint)
                y += 16f
            }
        }
        if (doc.verdict.negotiationPoints.isNotEmpty()) {
            y += 8f
            canvas.drawText("Negotiation points:", 36f, y, bodyPaint)
            y += 18f
            doc.verdict.negotiationPoints.take(4).forEach { np ->
                canvas.drawText("• $np", 44f, y, mutedPaint)
                y += 16f
            }
        }
        y += 8f
        canvas.drawText("Step results:", 36f, y, bodyPaint)
        y += 18f
        doc.stepSummaries.forEach { step ->
            if (y < height - 56f) {
                canvas.drawText("${step.stepTitle}: ${step.statusLabel} (${step.detail})", 44f, y, mutedPaint)
                y += 16f
            }
        }
        if (doc.notes.isNotBlank() && y < height - 24f) {
            y += 6f
            canvas.drawText("Notes: ${doc.notes.take(86)}", 36f, y, bodyPaint)
        }
    }

    private fun pruneStaleExports(dir: File) {
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            if (now - file.lastModified() > MAX_EXPORT_AGE_MS) {
                runCatching { file.delete() }
            }
        }
    }
}
