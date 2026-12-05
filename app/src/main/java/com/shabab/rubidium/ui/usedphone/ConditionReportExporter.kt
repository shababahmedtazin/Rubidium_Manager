package com.shabab.rubidium.ui.usedphone

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionReportSnapshot
import java.io.File
import java.io.FileOutputStream

object ConditionReportExporter {

    fun saveConditionReport(
        context: Context,
        snapshot: ConditionReportSnapshot,
        directory: File = File(context.filesDir, "reports")
    ): Result<File> = runCatching {
        if (!directory.exists()) directory.mkdirs()
        val ext = snapshot.exportFormat.extension
        val file = File(directory, "rubidium_condition_${snapshot.generatedDateLabel}.$ext")
        when (snapshot.exportFormat) {
            ConditionExportFormat.PDF -> writePdf(file, snapshot)
            ConditionExportFormat.IMAGE -> writePng(file, snapshot)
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

    fun shareConditionReport(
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
        appendLine("Battery: ${ov.batteryHealthPercent}% health · ${ov.batteryCycles} cycles")
        appendLine("Diagnostics: ${ov.testsPassedCount} passed, ${ov.testsFailedCount} failed / ${ov.testsTotalCount}")
        appendLine("Spec check: ${ov.specVerdictLabel}")
        snapshot.result.resaleEstimate?.let { est ->
            appendLine(
                "Resale estimate: ${est.currency.symbol}${est.minAmount} – ${est.currency.symbol}${est.maxAmount} (${est.currency.code}) · Estimate, not a quote"
            )
        }
    }.trimEnd()

    private fun writePdf(target: File, snapshot: ConditionReportSnapshot) {
        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            drawReportPage(page.canvas, 595f, 842f, snapshot)
            document.finishPage(page)
            FileOutputStream(target).use { out ->
                document.writeTo(out)
            }
        } catch (e: IllegalStateException) {
            if (e.message?.contains("closed", ignoreCase = true) == true) {
                writeFallbackPdf(target, snapshot)
            } else {
                throw e
            }
        } finally {
            runCatching { document.close() }
        }
    }

    private fun writeFallbackPdf(target: File, snapshot: ConditionReportSnapshot) {
        val lines = buildPlainTextSummary(snapshot).lines().take(24)
        val streamBody = buildString {
            appendLine("BT")
            appendLine("/F1 11 Tf")
            appendLine("40 790 Td")
            appendLine("16 TL")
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
            out.append(String.format(java.util.Locale.US, "%010d 00000 n \n", off))
        }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
        out.append("startxref\n$xrefPos\n%%EOF\n")
        target.writeBytes(out.toString().toByteArray(Charsets.US_ASCII))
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
        drawLineItem("Battery health", "${ov.batteryHealthPercent}% · ${ov.batteryCycles} cycles")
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

    fun saveBuyerReport(
        context: Context,
        document: com.shabab.rubidium.data.model.BuyerReportDocument,
        directory: File = File(context.filesDir, "reports")
    ): Result<File> = runCatching {
        if (!directory.exists()) directory.mkdirs()
        val ext = document.format.extension
        val file = File(directory, "rubidium_buyer_check_${document.generatedDateLabel}.$ext")
        when (document.format) {
            ConditionExportFormat.PDF -> writeBuyerPdf(file, document)
            ConditionExportFormat.IMAGE -> writeBuyerPng(file, document)
        }
        file
    }

    fun shareBuyerReport(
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

    fun buildBuyerPlainTextSummary(document: com.shabab.rubidium.data.model.BuyerReportDocument): String = buildString {
        val v = document.verdict
        appendLine("Rubidium Used Phone Buyer's Report · ${document.generatedDateLabel}")
        appendLine("Grade: ${v.grade.label} — ${v.grade.headline}")
        appendLine("Device: ${document.marketingName} (${document.modelCode})")
        appendLine("OS: ${document.osVersion} · ${document.memorySummary} / ${document.storageSummary}")
        if (document.includeImei) {
            appendLine("IMEI: ${document.rawImeiForOptIn.ifBlank { document.maskedImei }}")
        } else {
            appendLine("IMEI: ${document.maskedImei} (masked)")
        }
        appendLine("Battery verdict: ${v.batteryVerdict.healthPercent}% (${v.batteryVerdict.cycles} cycles) · ${v.batteryVerdict.tier.pillLabel}")
        appendLine("Spec check: ${v.specVerdictLabel}")
        appendLine("Checks: ${v.passCount} passed · ${v.failCount} failed · ${v.skipCount} skipped · ${v.untestedCount} pending")
        if (v.dealBreakers.isNotEmpty()) {
            appendLine("Deal-breakers:")
            v.dealBreakers.forEach { appendLine("  - $it") }
        }
        if (v.negotiationPoints.isNotEmpty()) {
            appendLine("Negotiation points:")
            v.negotiationPoints.forEach { appendLine("  - $it") }
        }
        document.stepSummaries.forEach { step ->
            appendLine("${step.stepTitle}: ${step.statusLabel} (${step.detail})")
        }
        if (document.notes.isNotBlank()) {
            appendLine("Notes: ${document.notes}")
        }
        if (document.attachedPhotoUris.isNotEmpty()) {
            appendLine("Attached photos: ${document.attachedPhotoUris.size} item(s)")
            document.attachedPhotoUris.forEach { uri ->
                appendLine("  * $uri")
            }
        }
    }.trimEnd()

    private fun writeBuyerPdf(target: File, document: com.shabab.rubidium.data.model.BuyerReportDocument) {
        val pdfDoc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = pdfDoc.startPage(pageInfo)
            drawBuyerReportPage(page.canvas, 595f, 842f, document)
            pdfDoc.finishPage(page)
            FileOutputStream(target).use { out ->
                pdfDoc.writeTo(out)
            }
        } catch (e: IllegalStateException) {
            if (e.message?.contains("closed", ignoreCase = true) == true) {
                writeBuyerFallbackPdf(target, document)
            } else {
                throw e
            }
        } finally {
            runCatching { pdfDoc.close() }
        }
    }

    private fun writeBuyerFallbackPdf(target: File, document: com.shabab.rubidium.data.model.BuyerReportDocument) {
        val lines = buildBuyerPlainTextSummary(document).lines().take(34)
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
            out.append(String.format(java.util.Locale.US, "%010d 00000 n \n", off))
        }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
        out.append("startxref\n$xrefPos\n%%EOF\n")
        target.writeBytes(out.toString().toByteArray(Charsets.US_ASCII))
    }

    private fun writeBuyerPng(target: File, document: com.shabab.rubidium.data.model.BuyerReportDocument) {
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

    private fun drawBuyerReportPage(
        canvas: Canvas,
        width: Float,
        height: Float,
        doc: com.shabab.rubidium.data.model.BuyerReportDocument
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
        line(
            "Battery verdict",
            "${doc.verdict.batteryVerdict.healthPercent}% (${doc.verdict.batteryVerdict.cycles} cycles) · ${doc.verdict.batteryVerdict.tier.pillLabel}"
        )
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
}
