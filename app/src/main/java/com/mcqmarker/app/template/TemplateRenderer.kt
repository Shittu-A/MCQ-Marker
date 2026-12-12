package com.mcqmarker.app.template

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.mcqmarker.app.model.SheetConfig
import com.mcqmarker.app.model.SheetLayout
import java.io.File

/**
 * Draws a [SheetConfig]'s [SheetLayout] onto paper. The exact same geometry is later sampled by
 * the OMR pipeline, so a printed sheet is guaranteed to register with the grader.
 */
object TemplateRenderer {

    /** How many copies of the sheet to tile onto one printed page. */
    enum class PerPage(val count: Int, val label: String) {
        ONE(1, "1 per page"),
        TWO(2, "2 per page"),
        FOUR(4, "4 per page");

        companion object {
            fun of(count: Int): PerPage = entries.firstOrNull { it.count == count } ?: ONE
        }
    }

    /** A preview/print bitmap [pxWidth] pixels wide (height follows the canonical aspect ratio). */
    fun renderBitmap(config: SheetConfig, pxWidth: Int = 1400): Bitmap {
        val scale = pxWidth / SheetLayout.WIDTH
        val pxHeight = (SheetLayout.HEIGHT * scale).toInt()
        val bmp = Bitmap.createBitmap(pxWidth, pxHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        draw(canvas, SheetLayout(config), scale)
        return bmp
    }

    /**
     * Writes an A4 PDF of the sheet to app cache and returns the file.
     *
     * [perPage] tiles 1, 2 or 4 identical sheets onto each printed page (a dashed cut guide is
     * drawn between them). 2-up uses a landscape page with the sheets side by side; 4-up uses a
     * portrait page in a 2x2 grid. Every tiled sheet keeps its own corner markers, so each cut-out
     * scans exactly like a full-page sheet.
     */
    fun renderPdf(context: Context, config: SheetConfig, perPage: Int = 1): File {
        val mode = PerPage.of(perPage)
        // A4 at 72dpi = 595 x 842 pt.
        val portraitW = 595; val portraitH = 842
        val doc = PdfDocument()

        val (pageW, pageH) = when (mode) {
            PerPage.TWO -> portraitH to portraitW   // landscape
            else -> portraitW to portraitH
        }
        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
        val page = doc.startPage(pageInfo)
        val layout = SheetLayout(config)

        val cells = tileRects(mode, pageW.toFloat(), pageH.toFloat())
        for (cell in cells) {
            val margin = 10f
            val innerW = cell.w - margin * 2
            val innerH = cell.h - margin * 2
            val s = minOf(innerW / SheetLayout.WIDTH, innerH / SheetLayout.HEIGHT)
            val offX = cell.x + margin + (innerW - SheetLayout.WIDTH * s) / 2f
            val offY = cell.y + margin + (innerH - SheetLayout.HEIGHT * s) / 2f
            page.canvas.save()
            page.canvas.translate(offX, offY)
            draw(page.canvas, layout, s)
            page.canvas.restore()
        }
        if (cells.size > 1) drawCutGuides(page.canvas, mode, pageW.toFloat(), pageH.toFloat())

        doc.finishPage(page)

        val safeTitle = config.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        val suffix = if (mode == PerPage.ONE) "" else "_${mode.count}up"
        val file = File(context.cacheDir, "sheet_${safeTitle}_${config.questionCount}q$suffix.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    private data class Cell(val x: Float, val y: Float, val w: Float, val h: Float)

    private fun tileRects(mode: PerPage, pageW: Float, pageH: Float): List<Cell> = when (mode) {
        PerPage.ONE -> listOf(Cell(0f, 0f, pageW, pageH))
        PerPage.TWO -> {
            val half = pageW / 2f
            listOf(Cell(0f, 0f, half, pageH), Cell(half, 0f, half, pageH))
        }
        PerPage.FOUR -> {
            val halfW = pageW / 2f; val halfH = pageH / 2f
            listOf(
                Cell(0f, 0f, halfW, halfH), Cell(halfW, 0f, halfW, halfH),
                Cell(0f, halfH, halfW, halfH), Cell(halfW, halfH, halfW, halfH)
            )
        }
    }

    private fun drawCutGuides(c: Canvas, mode: PerPage, pageW: Float, pageH: Float) {
        val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 90, 90)
            style = Paint.Style.STROKE
            strokeWidth = 1f
            pathEffect = DashPathEffect(floatArrayOf(6f, 5f), 0f)
        }
        when (mode) {
            PerPage.TWO -> c.drawLine(pageW / 2f, 0f, pageW / 2f, pageH, guide)
            PerPage.FOUR -> {
                c.drawLine(pageW / 2f, 0f, pageW / 2f, pageH, guide)
                c.drawLine(0f, pageH / 2f, pageW, pageH / 2f, guide)
            }
            PerPage.ONE -> Unit
        }
    }

    private fun draw(c: Canvas, layout: SheetLayout, s: Float) {
        val cfg = layout.config

        val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
        // Solid black and heavy so it survives toner-saving printers and photocopies (thin lines
        // came out grey and broken). Width is set per bubble by [bubbleStroke].
        val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 26f * s; textAlign = Paint.Align.CENTER; isFakeBoldText = true
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 15f * s; isFakeBoldText = true }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 15f * s; textAlign = Paint.Align.RIGHT; isFakeBoldText = true
        }
        // Guide letters MUST stay lighter than a pen mark or the reader would count them as fill —
        // so they're kept light grey but bolded, which makes them read clearly on paper without
        // crossing the reader's dark-mark cut.
        val optPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(200, 200, 200); textSize = 12f * s; textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(200, 200, 200); textSize = 11f * s; textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 12f * s; textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        // Corner markers (solid squares centred on marker points).
        val half = layout.markerSize / 2f
        for (m in layout.markerCenters) {
            c.drawRect((m.x - half) * s, (m.y - half) * s, (m.x + half) * s, (m.y + half) * s, marker)
        }

        // Title.
        c.drawText(cfg.title, layout.titleAnchor.x * s, (layout.titleAnchor.y + 22f) * s, titlePaint)

        // Header write-in boxes: a bold label followed by a rule for the student to write on.
        // Handwriting is never machine-read; these exist so a scanned sheet can be identified
        // by eye from the annotated overlay.
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = (2f * s).coerceAtLeast(1f)
        }
        for (box in layout.headerBoxes) {
            val label = "${box.label}:"
            val baseline = (box.y + box.h - 10f) * s
            c.drawText(label, box.x * s, baseline, labelPaint)
            val labelW = labelPaint.measureText(label)
            val lineStart = box.x * s + labelW + 8f * s
            val lineEnd = (box.x + box.w) * s
            if (lineEnd > lineStart) {
                c.drawLine(lineStart, baseline + 3f * s, lineEnd, baseline + 3f * s, rulePaint)
            }
        }

        // Student ID block. Column count and symbols-per-column both vary (digits = 10 rows,
        // letters = 26), and the radius may have been shrunk to fit, so glyph size follows it.
        layout.idSectionLabelAnchor?.let { anchor ->
            c.drawText("Student ID (shade one per column):", anchor.x * s, (anchor.y + 14f) * s, labelPaint)
            val idText = Paint(digitPaint).apply {
                textSize = (layout.idBubbleRadius * 1.05f).coerceIn(6f, 11f) * s
            }
            for (col in layout.idColumns) {
                for (v in col.bubbles.indices) {
                    val b = col.bubbles[v]
                    c.drawCircle(b.cx * s, b.cy * s, b.r * s, circle.bubbleStroke(b.r, s))
                    c.drawText(
                        col.charset.symbolAt(v).toString(),
                        b.cx * s,
                        (b.cy + b.r * 0.36f) * s,
                        idText
                    )
                }
            }
        }

        // Answers label.
        c.drawText(
            "Answers (shade one per question):",
            layout.answerSectionLabelAnchor.x * s,
            (layout.answerSectionLabelAnchor.y + 14f) * s,
            labelPaint
        )

        // Question rows.
        for (row in layout.questionRows) {
            val n = row.index + 1
            c.drawText(
                "$n",
                (row.numberAnchor.x + 30f) * s,
                (row.numberAnchor.y + 5f) * s,
                numPaint
            )
            for (o in row.options.indices) {
                val b = row.options[o]
                c.drawCircle(b.cx * s, b.cy * s, b.r * s, circle.bubbleStroke(b.r, s))
                c.drawText(('A' + o).toString(), b.cx * s, (b.cy + 4f) * s, optPaint)
            }
        }

        // Footer hint — centred under the grid.
        c.drawText(
            "Fill bubbles completely with a dark pen. Do not cross out. Keep corners visible.",
            (SheetLayout.WIDTH / 2f) * s,
            (SheetLayout.HEIGHT - SheetLayout.MARKER_INSET + 26f) * s,
            hintPaint
        )
    }

    /**
     * Heavy outline (>= 1pt on paper, so tiny 4-up bubbles still print solid) but never thicker
     * than half the radius: the ink's inner edge then stays at 75% of the radius, clear of the
     * reader's 60% sample disk even after camera blur,
     * so a printed outline can never count as a mark.
     */
    private fun Paint.bubbleStroke(r: Float, s: Float): Paint = apply {
        strokeWidth = (3f * s).coerceAtLeast(1f).coerceAtMost(0.5f * r * s)
    }
}
