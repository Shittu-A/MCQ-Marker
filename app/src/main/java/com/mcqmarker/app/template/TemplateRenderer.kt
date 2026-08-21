package com.mcqmarker.app.template

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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

    /** Writes an A4 single-page PDF of the sheet to app cache and returns the file. */
    fun renderPdf(context: Context, config: SheetConfig): File {
        // A4 at 72dpi = 595 x 842 pt. Canonical is 1000 x 1414 (same aspect), so scale by width.
        val pageW = 595
        val pageH = 842
        val scale = pageW / SheetLayout.WIDTH
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
        val page = doc.startPage(pageInfo)
        draw(page.canvas, SheetLayout(config), scale)
        doc.finishPage(page)

        val safeTitle = config.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        val file = File(context.cacheDir, "sheet_${safeTitle}_${config.questionCount}q.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    private fun draw(c: Canvas, layout: SheetLayout, s: Float) {
        val cfg = layout.config

        val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
        val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(60, 60, 60); style = Paint.Style.STROKE; strokeWidth = 1.4f * s
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 26f * s; textAlign = Paint.Align.CENTER; isFakeBoldText = true
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 15f * s; isFakeBoldText = true }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 15f * s; textAlign = Paint.Align.RIGHT
        }
        // Guide letters are printed very light so the OMR reader's dark-mark cut ignores them.
        val optPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(205, 205, 205); textSize = 12f * s; textAlign = Paint.Align.CENTER
        }
        val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(205, 205, 205); textSize = 11f * s; textAlign = Paint.Align.CENTER
        }
        val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 120, 120); textSize = 12f * s }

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
            color = Color.rgb(90, 90, 90); style = Paint.Style.STROKE; strokeWidth = 1.2f * s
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
                    c.drawCircle(b.cx * s, b.cy * s, b.r * s, circle)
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
                c.drawCircle(b.cx * s, b.cy * s, b.r * s, circle)
                c.drawText(('A' + o).toString(), b.cx * s, (b.cy + 4f) * s, optPaint)
            }
        }

        // Footer hint.
        c.drawText(
            "Fill bubbles completely with a dark pen. Do not cross out. Keep corners visible.",
            (SheetLayout.MARKER_INSET) * s,
            (SheetLayout.HEIGHT - SheetLayout.MARKER_INSET + 26f) * s,
            hintPaint
        )
    }
}
