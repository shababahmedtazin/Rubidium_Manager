package com.shabab.rubidium.data.real.report

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

/**
 * W10.1 — PDF writer (A4 595×842 pt, margins 36, 11 pt body,
 * 14 pt section titles, page footer "Rubidium · page n/N").
 *
 * Two layers, deliberately separated:
 * - [PdfLayout] is pure: it turns a [ReportModel] into lines and
 *   pages using an estimated character width, and it is unit-tested
 *   (pagination, wrapping, label-column cap, footer reserve).
 * - [PdfWriter] measures every line for real with [StaticLayout]
 *   before drawing anything, so a page break is never decided on the
 *   estimate: pass 1 measures and paginates, pass 2 draws. The
 *   estimate is conservative (0.55 × size per char), so the real
 *   layout normally matches the planned one — but the footer page
 *   count always comes from the measured pass, never the estimate.
 *
 * Memory safety: each page is finished (and its layouts released)
 * immediately after drawing; the document is closed in `finally`.
 * Generation runs on IO with cancellation (see ReportRepository).
 */
enum class PdfLineKind {
    TITLE, META, SECTION, ROW, NOTE, DIVIDER, GAP
}

data class PdfLine(
    val kind: PdfLineKind,
    val text: String,
    val xPt: Float,
    val widthPt: Float,
    val textSizePt: Float,
    val lineHeightPt: Float,
    val bold: Boolean = false,
    /** Extra space after this line (section gaps). */
    val spaceAfterPt: Float = 0f,
    /**
     * ROW lines only: the label fragment drawn in the left column at
     * [xPt] (empty on continuation lines), and the x position of the
     * value column. One [PdfLine] is one visual row — label and value
     * share its height, so pagination never double-counts a row.
     */
    val labelText: String? = null,
    val valueXpt: Float = 0f
)

object PdfLayout {

    const val PAGE_WIDTH_PT = 595
    const val PAGE_HEIGHT_PT = 842
    const val MARGIN_PT = 36
    const val BODY_TEXT_PT = 11f
    const val SECTION_TITLE_PT = 14f
    const val HEADER_TITLE_PT = 18f
    const val BODY_LINE_HEIGHT_PT = 13.5f
    const val SECTION_LINE_HEIGHT_PT = 17f
    const val TITLE_LINE_HEIGHT_PT = 22f
    const val FOOTER_RESERVE_PT = 24f
    const val MAX_LABEL_WIDTH_PT = 180f
    const val LABEL_VALUE_GAP_PT = 8f

    /** Height a page can hold, footer space already reserved. */
    const val USABLE_HEIGHT_PT = PAGE_HEIGHT_PT - 2 * MARGIN_PT - FOOTER_RESERVE_PT

    val CONTENT_WIDTH_PT: Float get() = (PAGE_WIDTH_PT - 2 * MARGIN_PT).toFloat()

    /** Conservative average char width: 0.55 × text size. */
    fun estimatedCharWidthPt(textSizePt: Float): Float = textSizePt * 0.55f

    /** Greedy word wrap on the estimated width; long words are hard-split. */
    fun wrapText(text: String, widthPt: Float, textSizePt: Float): List<String> {
        val maxChars = (widthPt / estimatedCharWidthPt(textSizePt)).toInt().coerceAtLeast(1)
        if (text.length <= maxChars) return listOf(text)
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in text.split(' ')) {
            if (word.length > maxChars) {
                if (current.isNotEmpty()) {
                    lines += current.toString()
                    current = StringBuilder()
                }
                var rest = word
                while (rest.length > maxChars) {
                    lines += rest.substring(0, maxChars)
                    rest = rest.substring(maxChars)
                }
                current.append(rest)
            } else if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxChars) {
                current.append(' ').append(word)
            } else {
                lines += current.toString()
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines += current.toString()
        return lines.ifEmpty { listOf("") }
    }

    /** Label column width for one section, capped so values keep room. */
    fun labelWidthPt(rows: List<ReportRow>): Float {
        if (rows.isEmpty()) return 0f
        val maxChars = rows.maxOf { it.label.length }
        return (maxChars * estimatedCharWidthPt(BODY_TEXT_PT) + 12f)
            .coerceAtMost(MAX_LABEL_WIDTH_PT)
    }

    /** The whole model as a flat line list (estimated wrapping). */
    fun lines(model: ReportModel): List<PdfLine> {
        val out = mutableListOf<PdfLine>()
        val contentWidth = CONTENT_WIDTH_PT
        val margin = MARGIN_PT.toFloat()
        val h = model.header
        out += PdfLine(
            PdfLineKind.TITLE, model.title,
            margin, contentWidth, HEADER_TITLE_PT, TITLE_LINE_HEIGHT_PT, bold = true
        )
        val meta = listOf(
            "Generated: ${h.generatedAt} · App ${h.appVersion}",
            "Device: ${h.deviceMarketingName} (${h.model}) · " +
                "Android ${h.androidRelease} (API ${h.apiLevel}) · Patch ${h.securityPatch}",
            "Modules: ${model.moduleCount}"
        )
        meta.forEachIndexed { i, text ->
            wrapText(text, contentWidth, BODY_TEXT_PT).forEach { line ->
                out += PdfLine(
                    PdfLineKind.META, line, margin, contentWidth,
                    BODY_TEXT_PT, BODY_LINE_HEIGHT_PT,
                    spaceAfterPt = if (i == meta.lastIndex) 8f else 0f
                )
            }
        }
        if (model.sections.isEmpty()) {
            out += PdfLine(
                PdfLineKind.NOTE, "No modules selected.", margin, contentWidth,
                BODY_TEXT_PT, BODY_LINE_HEIGHT_PT
            )
        }
        model.sections.forEachIndexed { sectionIndex, section ->
            if (sectionIndex > 0) {
                out += PdfLine(
                    PdfLineKind.DIVIDER, "", margin, contentWidth,
                    BODY_TEXT_PT, 6f, spaceAfterPt = 6f
                )
            }
            wrapText(section.title, contentWidth, SECTION_TITLE_PT).forEach { line ->
                out += PdfLine(
                    PdfLineKind.SECTION, line, margin, contentWidth,
                    SECTION_TITLE_PT, SECTION_LINE_HEIGHT_PT,
                    bold = true, spaceAfterPt = 2f
                )
            }
            if (section.summary.isNotBlank()) {
                wrapText(section.summary, contentWidth, BODY_TEXT_PT).forEach { line ->
                    out += PdfLine(
                        PdfLineKind.NOTE, line, margin, contentWidth,
                        BODY_TEXT_PT, BODY_LINE_HEIGHT_PT, spaceAfterPt = 2f
                    )
                }
            }
            if (section.rows.isEmpty()) {
                wrapText(section.emptyNote ?: "No rows in this module.", contentWidth, BODY_TEXT_PT)
                    .forEach { line ->
                        out += PdfLine(
                            PdfLineKind.NOTE, line, margin, contentWidth,
                            BODY_TEXT_PT, BODY_LINE_HEIGHT_PT
                        )
                    }
            } else {
                val labelWidth = labelWidthPt(section.rows)
                val valueX = margin + labelWidth + LABEL_VALUE_GAP_PT
                val valueWidth = contentWidth - labelWidth - LABEL_VALUE_GAP_PT
                section.rows.forEach { row ->
                    val valueLines = wrapText(
                        TextWriter.rowDisplayValue(row), valueWidth, BODY_TEXT_PT
                    )
                    val labelLines = wrapText(row.label, labelWidth, BODY_TEXT_PT)
                    val lineCount = maxOf(valueLines.size, labelLines.size)
                    for (i in 0 until lineCount) {
                        out += PdfLine(
                            PdfLineKind.ROW,
                            text = valueLines.getOrNull(i).orEmpty(),
                            xPt = margin,
                            widthPt = contentWidth,
                            textSizePt = BODY_TEXT_PT,
                            lineHeightPt = BODY_LINE_HEIGHT_PT,
                            labelText = labelLines.getOrNull(i).orEmpty(),
                            valueXpt = valueX
                        )
                    }
                }
            }
        }
        out += PdfLine(
            PdfLineKind.DIVIDER, "", margin, contentWidth,
            BODY_TEXT_PT, 6f, spaceAfterPt = 6f
        )
        wrapText(ReportWriters.footerLine(model), contentWidth, BODY_TEXT_PT).forEach { line ->
            out += PdfLine(
                PdfLineKind.NOTE, line, margin, contentWidth,
                BODY_TEXT_PT, BODY_LINE_HEIGHT_PT
            )
        }
        return out
    }

    /**
     * Greedy pagination over estimated line heights. One [PdfLine] is
     * one visual row, so a multi-line row may split across pages at a
     * visual-line boundary (continuation lines carry no label) — the
     * alternative, keeping whole rows together, wastes up to a page
     * on a single very long value. Pure, so unit tests can pin the
     * page math exactly.
     */
    fun plan(model: ReportModel): List<List<PdfLine>> {
        val all = lines(model)
        val heights = all.map { it.lineHeightPt + it.spaceAfterPt }
        return paginate(all, heights)
    }

    /**
     * The shared greedy paginator. [heights] parallels [lines]; a
     * page holds lines while their summed height fits in
     * [USABLE_HEIGHT_PT]. Used by [plan] with estimated heights and
     * by [PdfWriter] with measured ones.
     */
    fun paginate(lines: List<PdfLine>, heights: List<Float>): List<List<PdfLine>> {
        require(lines.size == heights.size) { "lines/heights size mismatch" }
        val pages = mutableListOf<MutableList<PdfLine>>()
        var current = mutableListOf<PdfLine>()
        var used = 0f
        fun flush() {
            if (current.isNotEmpty()) {
                pages += current
                current = mutableListOf()
                used = 0f
            }
        }
        lines.forEachIndexed { index, line ->
            val h = heights[index]
            if (h > USABLE_HEIGHT_PT) {
                // One line taller than a page (should not happen for
                // wrapped text): it gets a page of its own rather than
                // vanishing.
                flush()
                pages += mutableListOf(line)
            } else if (used + h > USABLE_HEIGHT_PT && current.isNotEmpty()) {
                flush()
                current += line
                used = h
            } else {
                current += line
                used += h
            }
        }
        flush()
        return pages.ifEmpty { listOf(emptyList()) }
    }

    /** "Rubidium · page n/N" footer text for page [pageIndex] (0-based). */
    fun footerText(pageIndex: Int, totalPages: Int): String =
        "Rubidium · page ${pageIndex + 1}/$totalPages"
}

object PdfWriter {

    private const val INK = 0xFF181715.toInt()
    private const val MUTED = 0xFF68645E.toInt()

    /**
     * Writes the model as a real PDF. Returns the page count.
     * Pass 1 measures every line with [StaticLayout] and paginates on
     * the measured heights; pass 2 draws. Pages are finished
     * immediately after drawing; the document is closed in `finally`.
     * Callers run this on IO; cancellation between pages is honoured
     * via [onPage] returning false to abort (the repository passes a
     * check tied to the generation Job).
     *
     * W10.4 — [photos] appends one page per photo after the text
     * pages (the Buyer's report's inspection photos, already
     * downscaled by the caller). The footer page count includes the
     * photo pages, so "page n/N" stays correct.
     */
    fun write(
        model: ReportModel,
        out: OutputStream,
        onPage: (() -> Boolean)? = null,
        photos: List<Bitmap> = emptyList()
    ): Int {
        val lines = PdfLayout.lines(model)
        val heights = lines.map { measureHeight(it) }
        val pages = PdfLayout.paginate(lines, heights)
        val totalPages = pages.size + photos.size
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { pageIndex, pageLines ->
                if (onPage?.invoke() == false) {
                    throw InterruptedException("PDF generation cancelled")
                }
                val pageInfo = PdfDocument.PageInfo.Builder(
                    PdfLayout.PAGE_WIDTH_PT, PdfLayout.PAGE_HEIGHT_PT, pageIndex + 1
                ).create()
                val page = pdf.startPage(pageInfo)
                try {
                    drawPage(page.canvas, pageLines, pageIndex, totalPages)
                } finally {
                    // Memory-safe: the page is closed the moment it is
                    // drawn, never held while the next one renders.
                    pdf.finishPage(page)
                }
            }
            photos.forEachIndexed { photoIndex, bitmap ->
                if (onPage?.invoke() == false) {
                    throw InterruptedException("PDF generation cancelled")
                }
                val pageIndex = pages.size + photoIndex
                val pageInfo = PdfDocument.PageInfo.Builder(
                    PdfLayout.PAGE_WIDTH_PT, PdfLayout.PAGE_HEIGHT_PT, pageIndex + 1
                ).create()
                val page = pdf.startPage(pageInfo)
                try {
                    drawPhotoPage(page.canvas, bitmap, photoIndex, photos.size, pageIndex, totalPages)
                } finally {
                    pdf.finishPage(page)
                }
            }
            pdf.writeTo(out)
            return totalPages
        } finally {
            runCatching { pdf.close() }
        }
    }

    /**
     * One photo page: a "Photo n/N" caption, then the bitmap scaled
     * to fit the content area (never upscaled) and centred.
     */
    private fun drawPhotoPage(
        canvas: Canvas,
        bitmap: Bitmap,
        photoIndex: Int,
        photoCount: Int,
        pageIndex: Int,
        totalPages: Int
    ) {
        val margin = PdfLayout.MARGIN_PT.toFloat()
        val contentWidth = PdfLayout.CONTENT_WIDTH_PT
        val usableHeight = PdfLayout.USABLE_HEIGHT_PT
        val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(
            "Photo ${photoIndex + 1} of $photoCount",
            margin,
            margin + 11f,
            captionPaint
        )
        val top = margin + 24f
        val availableHeight = usableHeight - 24f
        val scale = minOf(
            contentWidth / bitmap.width.toFloat(),
            availableHeight / bitmap.height.toFloat(),
            1f
        )
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val left = margin + (contentWidth - w) / 2f
        val destTop = top + (availableHeight - h) / 2f
        canvas.drawBitmap(bitmap, null, RectF(left, destTop, left + w, destTop + h), null)
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(
            PdfLayout.footerText(pageIndex, totalPages),
            margin,
            (PdfLayout.PAGE_HEIGHT_PT - PdfLayout.MARGIN_PT / 2).toFloat(),
            footerPaint
        )
    }

    private fun measureHeight(line: PdfLine): Float {
        if (line.kind == PdfLineKind.DIVIDER) return line.lineHeightPt + line.spaceAfterPt
        if (line.kind == PdfLineKind.ROW) {
            // Label and value share one visual row: the row is as tall
            // as the taller side.
            val labelWidth = (line.valueXpt - line.xPt - PdfLayout.LABEL_VALUE_GAP_PT).coerceAtLeast(1f)
            val valueWidth = (line.xPt + line.widthPt - line.valueXpt).coerceAtLeast(1f)
            val labelHeight = line.labelText
                ?.takeIf { it.isNotEmpty() }
                ?.let { measureSingleLine(it, line, labelWidth, bold = true) } ?: 0f
            val valueHeight = line.text
                .takeIf { it.isNotEmpty() }
                ?.let { measureSingleLine(it, line, valueWidth) } ?: 0f
            return maxOf(labelHeight, valueHeight, line.lineHeightPt) + line.spaceAfterPt
        }
        return measureSingleLine(line.text, line, line.widthPt) + line.spaceAfterPt
    }

    private fun measureSingleLine(
        text: String,
        line: PdfLine,
        widthPt: Float,
        bold: Boolean = line.bold
    ): Float {
        val paint = paintFor(line, bold)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPt.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .build()
        return layout.height.toFloat()
    }

    private fun drawPage(canvas: Canvas, lines: List<PdfLine>, pageIndex: Int, totalPages: Int) {
        var y = PdfLayout.MARGIN_PT.toFloat()
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        lines.forEach { line ->
            when (line.kind) {
                PdfLineKind.DIVIDER -> {
                    val rulePaint = Paint().apply { color = MUTED; strokeWidth = 0.5f }
                    canvas.drawLine(
                        line.xPt, y + 3f,
                        line.xPt + line.widthPt, y + 3f, rulePaint
                    )
                    y += line.lineHeightPt + line.spaceAfterPt
                }
                PdfLineKind.ROW -> {
                    val labelWidth = (line.valueXpt - line.xPt - PdfLayout.LABEL_VALUE_GAP_PT).coerceAtLeast(1f)
                    val valueWidth = (line.xPt + line.widthPt - line.valueXpt).coerceAtLeast(1f)
                    val labelText = line.labelText.orEmpty()
                    val labelHeight = if (labelText.isNotEmpty()) {
                        drawSingleLine(canvas, labelText, line, labelWidth, line.xPt, y, bold = true)
                    } else 0f
                    val valueHeight = if (line.text.isNotEmpty()) {
                        drawSingleLine(canvas, line.text, line, valueWidth, line.valueXpt, y)
                    } else 0f
                    y += maxOf(labelHeight, valueHeight, line.lineHeightPt) + line.spaceAfterPt
                }
                else -> {
                    val height = drawSingleLine(canvas, line.text, line, line.widthPt, line.xPt, y)
                    y += height + line.spaceAfterPt
                }
            }
        }
        canvas.drawText(
            PdfLayout.footerText(pageIndex, totalPages),
            PdfLayout.MARGIN_PT.toFloat(),
            (PdfLayout.PAGE_HEIGHT_PT - PdfLayout.MARGIN_PT / 2).toFloat(),
            footerPaint
        )
    }

    private fun drawSingleLine(
        canvas: Canvas,
        text: String,
        line: PdfLine,
        widthPt: Float,
        xPt: Float,
        yPt: Float,
        bold: Boolean = line.bold
    ): Float {
        val paint = paintFor(line, bold)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPt.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(xPt, yPt)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }

    private fun paintFor(line: PdfLine, bold: Boolean = line.bold): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (line.kind == PdfLineKind.META || line.kind == PdfLineKind.NOTE) MUTED else INK
        textSize = line.textSizePt
        typeface = Typeface.create(
            Typeface.SANS_SERIF,
            if (bold) Typeface.BOLD else Typeface.NORMAL
        )
    }
}
