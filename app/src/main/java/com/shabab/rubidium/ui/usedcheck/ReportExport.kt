package com.shabab.rubidium.ui.usedcheck

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.shabab.rubidium.data.model.BuyerReportDocument
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Exports and shares Used Phone Buyer's Reports as framework-generated PDFs via PdfDocument.
 * IMEI remains masked unless the user explicitly opted in on [BuyerReportDocument.includeImei].
 */
object ReportExport {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MAX_EXPORT_AGE_MS = 24 * 60 * 60 * 1000L

    fun saveBuyerReportPdf(
        context: Context,
        document: BuyerReportDocument,
        directory: File = File(context.filesDir, "reports")
    ): Result<File> = runCatching {
        if (!directory.exists()) directory.mkdirs()
        val safeDate = document.generatedDateLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(directory, "rubidium_buyer_report_$safeDate.pdf")
        writePdfFile(file, document)
        file
    }

    fun shareBuyerReportPdf(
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
        appendLine(
            "Battery verdict: ${verdict.batteryVerdict.healthPercent}% " +
                "(${verdict.batteryVerdict.cycles} cycles) · ${verdict.batteryVerdict.tier.pillLabel}"
        )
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
    }.trimEnd()

    private fun writePdfFile(target: File, document: BuyerReportDocument) {
        val pdf = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = pdf.startPage(pageInfo)
            drawPage(page.canvas, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), document)
            pdf.finishPage(page)
            FileOutputStream(target).use { out ->
                pdf.writeTo(out)
            }
        } catch (e: IllegalStateException) {
            if (e.message?.contains("closed", ignoreCase = true) == true) {
                writePlainTextFallbackPdf(target, document)
            } else {
                throw e
            }
        } finally {
            runCatching { pdf.close() }
        }
    }

    private fun drawPage(
        canvas: Canvas,
        width: Float,
        height: Float,
        doc: BuyerReportDocument
    ) {
        val paperPaint = Paint().apply { color = Color.rgb(246, 244, 239) }
        val butterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 201, 60) }
        val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(253, 252, 249) }
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(24, 23, 21) }
        val dangerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(209, 43, 43)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(104, 100, 94)
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 21f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val gradePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 23, 21)
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        canvas.drawRect(0f, 0f, width, height, paperPaint)
        canvas.drawRoundRect(24f, 20f, width - 24f, 120f, 22f, 22f, butterPaint)
        canvas.drawCircle(46f, 42f, 5f, inkPaint)
        canvas.drawText("RUBIDIUM BUYER'S REPORT", 58f, 46f, mutedPaint)
        canvas.drawText(doc.marketingName.take(40), 40f, 78f, titlePaint)
        canvas.drawText("Date: ${doc.generatedDateLabel} · ${doc.modelCode}", 40f, 102f, bodyPaint)

        canvas.drawRoundRect(24f, 134f, width - 24f, 214f, 18f, 18f, surfacePaint)
        canvas.drawText(doc.verdict.grade.label, 42f, 188f, gradePaint)
        canvas.drawText(doc.verdict.grade.headline.take(54), 172f, 166f, boldPaint)
        canvas.drawText(
            "${doc.verdict.passCount} pass · ${doc.verdict.failCount} fail · " +
                "${doc.verdict.skipCount} skipped · ${doc.verdict.untestedCount} pending",
            172f,
            188f,
            mutedPaint
        )

        var y = 238f
        fun kv(label: String, value: String) {
            canvas.drawText(label, 34f, y, mutedPaint)
            canvas.drawText(value.take(58), 176f, y, bodyPaint)
            y += 18f
        }

        kv("Device identity", "${doc.marketingName} (${doc.modelCode})")
        kv("OS / Hardware", "${doc.osVersion} · ${doc.memorySummary} / ${doc.storageSummary}")
        kv(
            "IMEI",
            if (doc.includeImei) {
                doc.rawImeiForOptIn.ifBlank { doc.maskedImei }
            } else {
                "${doc.maskedImei} (masked)"
            }
        )
        kv(
            "Battery verdict",
            "${doc.verdict.batteryVerdict.healthPercent}% (${doc.verdict.batteryVerdict.cycles} cycles) · " +
                doc.verdict.batteryVerdict.tier.pillLabel
        )
        kv("Spec check", doc.verdict.specVerdictLabel)
        kv("Inspection date", doc.generatedDateLabel)

        if (doc.verdict.dealBreakers.isNotEmpty()) {
            y += 8f
            canvas.drawText("Deal-breakers", 34f, y, dangerPaint)
            y += 16f
            doc.verdict.dealBreakers.take(5).forEach { line ->
                if (y < height - 60f) {
                    canvas.drawText("• ${line.take(74)}", 42f, y, dangerPaint)
                    y += 15f
                }
            }
        }

        if (doc.verdict.negotiationPoints.isNotEmpty()) {
            y += 8f
            canvas.drawText("Negotiation points", 34f, y, boldPaint)
            y += 16f
            doc.verdict.negotiationPoints.take(5).forEach { line ->
                if (y < height - 60f) {
                    canvas.drawText("• ${line.take(74)}", 42f, y, mutedPaint)
                    y += 15f
                }
            }
        }

        y += 8f
        canvas.drawText("Step results", 34f, y, boldPaint)
        y += 16f
        doc.stepSummaries.forEach { step ->
            if (y < height - 56f) {
                canvas.drawText("${step.stepTitle}: ${step.statusLabel} (${step.detail})", 42f, y, mutedPaint)
                y += 15f
            }
        }

        if (doc.notes.isNotBlank() && y < height - 24f) {
            y += 8f
            canvas.drawText("Inspector notes: ${doc.notes.take(82)}", 34f, y, bodyPaint)
        }
    }

    private fun writePlainTextFallbackPdf(target: File, document: BuyerReportDocument) {
        val lines = buildPlainTextSummary(document).lines().take(36)
        val streamBody = buildString {
            appendLine("BT")
            appendLine("/F1 10 Tf")
            appendLine("36 800 Td")
            appendLine("14 TL")
            lines.forEachIndexed { idx, line ->
                val escaped = line
                    .replace("\\", "\\\\")
                    .replace("(", "\\(")
                    .replace(")", "\\)")
                    .replace(Regex("[^\\x20-\\x7E]"), " ")
                if (idx == 0) appendLine("($escaped) Tj")
                else appendLine("T* ($escaped) Tj")
            }
            appendLine("ET")
        }
        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
            "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
            "5 0 obj\n<< /Length ${streamBody.toByteArray(Charsets.US_ASCII).size} >>\nstream\n$streamBody\nendstream\nendobj\n"
        )
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = mutableListOf<Int>()
        objects.forEach { obj ->
            offsets += out.length
            out.append(obj)
        }
        val xrefPos = out.length
        out.append("xref\n0 ${objects.size + 1}\n")
        out.append("0000000000 65535 f \n")
        offsets.forEach { off ->
            out.append(String.format(Locale.US, "%010d 00000 n \n", off))
        }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
        out.append("startxref\n$xrefPos\n%%EOF\n")
        target.writeBytes(out.toString().toByteArray(Charsets.US_ASCII))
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
