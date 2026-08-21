package com.mcqmarker.app.export

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.mcqmarker.app.data.ResultEntity
import com.mcqmarker.app.data.TestEntity
import com.mcqmarker.app.data.csvToInts
import com.mcqmarker.app.model.Mark
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** CSV + PDF reporting for a test's graded results. All generated on-device. */
object Exporters {

    private val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    fun exportCsv(context: Context, test: TestEntity, results: List<ResultEntity>): File {
        val n = test.questionCount
        val sb = StringBuilder()
        sb.append("StudentID,Correct,Wrong,Blank,Multiple,Total,Percent")
        for (q in 1..n) sb.append(",Q$q")
        sb.append("\n")
        for (r in results) {
            val marks = csvToInts(r.answersCsv, n)
            sb.append(csv(r.studentId)).append(",")
                .append(r.correctCount).append(",")
                .append(r.wrongCount).append(",")
                .append(r.blankCount).append(",")
                .append(r.multipleCount).append(",")
                .append(r.scoredQuestions).append(",")
                .append(String.format(Locale.US, "%.1f", r.percent))
            for (q in 0 until n) sb.append(",").append(Mark.describe(marks[q]))
            sb.append("\n")
        }
        val file = File(context.cacheDir, "results_${safe(test.title)}_${stamp.format(Date())}.csv")
        file.writeText(sb.toString())
        return file
    }

    fun exportPdfReport(context: Context, test: TestEntity, results: List<ResultEntity>): File {
        val doc = PdfDocument()
        val pageW = 595; val pageH = 842; val margin = 40f
        val key = test.toAnswerKey()

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; isFakeBoldText = true }
        val h = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f; isFakeBoldText = true }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f }

        // Item analysis: per-question correct rate.
        val n = test.questionCount
        val correctPerQ = IntArray(n)
        for (r in results) {
            val marks = csvToInts(r.answersCsv, n)
            for (q in 0 until n) {
                val ca = key.answers.getOrElse(q) { -1 }
                if (ca >= 0 && marks[q] == ca) correctPerQ[q]++
            }
        }
        val avg = if (results.isEmpty()) 0.0 else results.map { it.percent }.average()

        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
        var c = page.canvas
        var y = margin + 10f
        var pageNo = 1

        c.drawText(test.title, margin, y, title); y += 26f
        c.drawText("Generated ${dateFmt.format(Date())}", margin, y, body); y += 16f
        c.drawText(
            "Questions: $n   Options: ${test.optionCount}   Students: ${results.size}   " +
                "Class average: ${String.format(Locale.US, "%.1f", avg)}%",
            margin, y, body
        ); y += 24f

        // Results table header.
        c.drawText("Student", margin, y, h)
        c.drawText("Score", margin + 220f, y, h)
        c.drawText("%", margin + 300f, y, h)
        c.drawText("Blank", margin + 360f, y, h)
        c.drawText("Multi", margin + 430f, y, h)
        y += 6f
        c.drawLine(margin, y, pageW - margin, y, body); y += 16f

        fun newPage() {
            doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            c = page.canvas
            y = margin + 10f
        }

        for (r in results) {
            if (y > pageH - margin - 40f) newPage()
            c.drawText(r.studentId.ifBlank { "(no id)" }, margin, y, body)
            c.drawText("${r.correctCount}/${r.scoredQuestions}", margin + 220f, y, body)
            c.drawText(String.format(Locale.US, "%.0f", r.percent), margin + 300f, y, body)
            c.drawText(r.blankCount.toString(), margin + 360f, y, body)
            c.drawText(r.multipleCount.toString(), margin + 430f, y, body)
            y += 16f
        }

        // Item analysis section.
        y += 20f
        if (y > pageH - margin - 60f) newPage()
        c.drawText("Item analysis (percent correct per question)", margin, y, h); y += 18f
        val total = results.size.coerceAtLeast(1)
        var col = 0
        val colW = (pageW - 2 * margin) / 5f
        var rowStartY = y
        for (q in 0 until n) {
            val pct = correctPerQ[q] * 100 / total
            val x = margin + col * colW
            c.drawText("Q${q + 1}: $pct%", x, rowStartY, body)
            col++
            if (col == 5) { col = 0; rowStartY += 16f; if (rowStartY > pageH - margin - 20f) { newPage(); rowStartY = y } }
        }

        doc.finishPage(page)
        val file = File(context.cacheDir, "report_${safe(test.title)}_${stamp.format(Date())}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    private fun csv(v: String): String =
        if (v.contains(',') || v.contains('"')) "\"" + v.replace("\"", "\"\"") + "\"" else v

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9_-]"), "_").take(30)
}
