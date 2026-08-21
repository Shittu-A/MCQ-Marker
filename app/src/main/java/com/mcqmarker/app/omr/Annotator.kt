package com.mcqmarker.app.omr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.mcqmarker.app.model.AnswerKey
import com.mcqmarker.app.model.Mark
import com.mcqmarker.app.model.SheetConfig
import com.mcqmarker.app.model.SheetLayout

/** Draws a review overlay onto a warped (canonical-size) sheet bitmap. */
object Annotator {

    fun annotate(
        warped: Bitmap,
        config: SheetConfig,
        answers: List<Int>,
        key: AnswerKey?
    ): Bitmap {
        val layout = SheetLayout(config)
        // Warped bitmap is in canonical pixels already; overlay uses the same coordinates.
        val sx = warped.width / SheetLayout.WIDTH
        val sy = warped.height / SheetLayout.HEIGHT

        val out = warped.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)

        val green = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 170, 0); style = Paint.Style.STROKE; strokeWidth = 3.5f * sx
        }
        val red = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 30, 30); style = Paint.Style.STROKE; strokeWidth = 3.5f * sx
        }
        val amber = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 150, 0); style = Paint.Style.STROKE; strokeWidth = 3.5f * sx
        }

        for (row in layout.questionRows) {
            val marked = answers.getOrElse(row.index) { Mark.BLANK }
            val correct = key?.answers?.getOrElse(row.index) { Mark.BLANK } ?: Mark.BLANK
            val hasKey = key != null && correct >= 0

            // Ring the marked bubble.
            if (marked >= 0 && marked < row.options.size) {
                val b = row.options[marked]
                val paint = when {
                    !hasKey -> amber
                    marked == correct -> green
                    else -> red
                }
                c.drawCircle(b.cx * sx, b.cy * sy, b.r * 1.15f * sx, paint)
            } else if (marked == Mark.MULTIPLE) {
                // Flag every strongly-marked option in amber (ambiguous).
                for (b in row.options) c.drawCircle(b.cx * sx, b.cy * sy, b.r * 1.15f * sx, amber)
            }

            // When keyed and the student was not correct, show where the right answer was.
            if (hasKey && marked != correct && correct < row.options.size) {
                val b = row.options[correct]
                c.drawCircle(b.cx * sx, b.cy * sy, b.r * 0.7f * sx, green)
            }
        }
        return out
    }
}
