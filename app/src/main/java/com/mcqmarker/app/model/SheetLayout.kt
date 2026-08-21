package com.mcqmarker.app.model

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A point in canonical sheet space (see [SheetLayout]). */
data class PointF2(val x: Float, val y: Float)

/** A single bubble: centre + radius, all in canonical space. */
data class Bubble(val cx: Float, val cy: Float, val r: Float)

/** One question row: its printed number position and the option bubbles left-to-right. */
data class QuestionRow(val index: Int, val numberAnchor: PointF2, val options: List<Bubble>)

/**
 * One student-id column. [bubbles] has one entry per symbol in [charset] (10 for digits, 26 for
 * letters), top to bottom.
 */
data class IdColumn(
    val digitIndex: Int,
    val charset: IdCharset,
    val headerAnchor: PointF2,
    val bubbles: List<Bubble>
)

/** A handwritten write-in box printed in the header (label + a rule to write on). */
data class HeaderBox(val label: String, val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * Deterministic geometry for a sheet, computed once from a [SheetConfig].
 *
 * Everything lives in a fixed "canonical" coordinate frame ([WIDTH] x [HEIGHT]). The template
 * renderer scales this frame onto paper; the OMR pipeline perspective-warps a photographed sheet
 * so that the four detected corner markers land exactly on [markerCenters], after which every
 * [Bubble] centre indexes directly into the warped image. That shared frame is what guarantees
 * print and scan agree.
 *
 * The layout is elastic: letter id columns need 26 bubbles where digits need 10, so the id block
 * is given a bounded share of the page and its bubbles shrink to fit. When shrinking pushes bubbles
 * below what the reader can measure reliably, that is reported in [warnings] / [blocking] rather
 * than silently producing an unscannable sheet.
 */
class SheetLayout(val config: SheetConfig) {

    val questionRows: List<QuestionRow>
    val idColumns: List<IdColumn>
    val headerBoxes: List<HeaderBox>

    /** Non-fatal quality concerns (sheet still prints and scans, but accuracy may suffer). */
    val warnings: List<String>
    /** Fatal layout problems — the sheet should not be printed in this state. */
    val blocking: List<String>

    val isPrintable: Boolean get() = blocking.isEmpty()

    // Anchors for printed labels (top-left origin).
    val titleAnchor = PointF2(WIDTH / 2f, MARKER_INSET + 6f)
    val idSectionLabelAnchor: PointF2?
    val answerSectionLabelAnchor: PointF2

    /** Radius actually used for id bubbles after shrink-to-fit (canonical units). */
    val idBubbleRadius: Float

    init {
        val warn = ArrayList<String>()
        val block = ArrayList<String>()

        val contentLeft = MARKER_INSET + CONTENT_PAD
        val contentRight = WIDTH - MARKER_INSET - CONTENT_PAD
        val availW = contentRight - contentLeft
        val contentBottom = HEIGHT - MARKER_INSET - CONTENT_PAD

        var cursorY = MARKER_INSET + TITLE_BAND

        // ---- Header write-in boxes ----
        // First field spans the full width (usually "Name"); the rest pair up two per row.
        val boxes = ArrayList<HeaderBox>(config.headerFields.size)
        if (config.headerFields.isNotEmpty()) {
            val fields = config.headerFields
            boxes.add(HeaderBox(fields[0], contentLeft, cursorY, availW, HEADER_ROW_H))
            cursorY += HEADER_ROW_H
            var i = 1
            while (i < fields.size) {
                val pairGap = 24f
                val halfW = (availW - pairGap) / 2f
                boxes.add(HeaderBox(fields[i], contentLeft, cursorY, halfW, HEADER_ROW_H))
                if (i + 1 < fields.size) {
                    boxes.add(
                        HeaderBox(fields[i + 1], contentLeft + halfW + pairGap, cursorY, halfW, HEADER_ROW_H)
                    )
                }
                cursorY += HEADER_ROW_H
                i += 2
            }
            cursorY += HEADER_GAP
        }
        headerBoxes = boxes

        // ---- Student ID block ----
        val heightLeftForIdAndAnswers = contentBottom - cursorY
        if (config.idSpec.isNotEmpty()) {
            idSectionLabelAnchor = PointF2(contentLeft, cursorY)
            cursorY += LABEL_BAND

            val n = config.idSpec.size
            val maxSymbols = config.idSpec.maxOf { it.size }

            // The id block may claim at most ID_MAX_FRACTION of what's left, so the answer grid
            // always survives. Within that budget bubbles shrink as far as they must.
            val idBudget = (heightLeftForIdAndAnswers - LABEL_BAND - SECTION_GAP) * ID_MAX_FRACTION
            val gapY = min(ID_PREF_GAP, idBudget / maxSymbols)
            val idR = (gapY * 0.36f).coerceIn(ID_MIN_R, ID_PREF_R)
            idBubbleRadius = idR

            val colGap = 16f
            val digitColW = min(64f, (availW - colGap * (n - 1)) / n)
            if (digitColW < idR * 2f + 4f) {
                block.add("Too many ID columns to fit across the page — reduce to fewer columns.")
            }

            val cols = ArrayList<IdColumn>(n)
            for (d in 0 until n) {
                val charset = config.idSpec[d]
                val colX = contentLeft + d * (digitColW + colGap) + digitColW / 2f
                val header = PointF2(colX, cursorY)
                val bubbles = ArrayList<Bubble>(charset.size)
                for (v in 0 until charset.size) {
                    val by = cursorY + LABEL_BAND + v * gapY + idR
                    bubbles.add(Bubble(colX, by, idR))
                }
                cols.add(IdColumn(d, charset, header, bubbles))
            }
            idColumns = cols
            cursorY += LABEL_BAND + maxSymbols * gapY + SECTION_GAP

            if (idR < ID_WARN_R) {
                warn.add(
                    "ID bubbles are small (letters need 26 rows per column). Print at full A4 size " +
                        "and photograph in bright, even light."
                )
            }
            if (idR <= ID_MIN_R + 0.01f) {
                block.add(
                    "The ID block cannot shrink far enough to fit. Use fewer ID columns, or use " +
                        "digits instead of letters."
                )
            }
        } else {
            idColumns = emptyList()
            idSectionLabelAnchor = null
            idBubbleRadius = 0f
        }

        // ---- Answers block ----
        answerSectionLabelAnchor = PointF2(contentLeft, cursorY)
        cursorY += LABEL_BAND

        val questionsTop = cursorY
        val availH = contentBottom - questionsTop

        if (availH < MIN_ROW_H * 2) {
            block.add("No room left for the answer grid — shorten the header or the ID block.")
        }

        val maxRowsPerCol = max(1, floor(availH / MIN_ROW_H).toInt())
        var columns = ceil(config.questionCount / maxRowsPerCol.toFloat()).toInt()
        if (columns > MAX_COLUMNS) {
            block.add(
                "${config.questionCount} questions don't fit alongside this header/ID block. " +
                    "Reduce questions, ID columns, or header fields."
            )
        }
        columns = columns.coerceIn(1, MAX_COLUMNS)
        val rowsPerCol = ceil(config.questionCount / columns.toFloat()).toInt()

        val rowH = min(MAX_ROW_H, availH / rowsPerCol)
        val colGap = 24f
        val colWidth = (availW - colGap * (columns - 1)) / columns

        // Within a column: [number][option bubbles ...]
        val numberW = min(52f, colWidth * 0.18f)
        val bubbleAreaW = colWidth - numberW
        val spacingX = bubbleAreaW / config.optionCount
        val bubbleR = max(MIN_ANSWER_R, min(rowH, spacingX) * 0.34f)

        if (bubbleR < ANSWER_WARN_R) {
            warn.add("Answer bubbles are small at this question count — print at full A4 size.")
        }

        val rows = ArrayList<QuestionRow>(config.questionCount)
        for (q in 0 until config.questionCount) {
            val col = q / rowsPerCol
            val rowInCol = q % rowsPerCol
            val colX = contentLeft + col * (colWidth + colGap)
            val rowCenterY = questionsTop + rowInCol * rowH + rowH / 2f
            val numberAnchor = PointF2(colX, rowCenterY)
            val options = ArrayList<Bubble>(config.optionCount)
            val firstBubbleX = colX + numberW + spacingX / 2f
            for (o in 0 until config.optionCount) {
                val bx = firstBubbleX + o * spacingX
                options.add(Bubble(bx, rowCenterY, bubbleR))
            }
            rows.add(QuestionRow(q, numberAnchor, options))
        }
        questionRows = rows

        warnings = warn
        blocking = block
    }

    /** Four corner marker centres, order: top-left, top-right, bottom-right, bottom-left. */
    val markerCenters: List<PointF2> = listOf(
        PointF2(MARKER_INSET, MARKER_INSET),
        PointF2(WIDTH - MARKER_INSET, MARKER_INSET),
        PointF2(WIDTH - MARKER_INSET, HEIGHT - MARKER_INSET),
        PointF2(MARKER_INSET, HEIGHT - MARKER_INSET)
    )

    val markerSize: Float get() = MARKER_SIZE

    companion object {
        // Canonical page (A4-ish 1:1.414). All geometry is expressed in these units.
        const val WIDTH = 1000f
        const val HEIGHT = 1414f

        const val MARKER_INSET = 74f   // distance of a marker centre from each edge
        const val MARKER_SIZE = 46f    // side length of the solid square marker
        const val CONTENT_PAD = 26f

        private const val TITLE_BAND = 60f
        private const val LABEL_BAND = 26f
        private const val SECTION_GAP = 26f
        private const val HEADER_ROW_H = 40f
        private const val HEADER_GAP = 14f
        private const val MIN_ROW_H = 34f
        private const val MAX_ROW_H = 50f
        private const val MAX_COLUMNS = 5

        // Id block elasticity. Letters (26 rows) force the shrink; these bound how far it may go.
        private const val ID_MAX_FRACTION = 0.52f
        private const val ID_PREF_GAP = 30f
        private const val ID_PREF_R = 11f
        private const val ID_WARN_R = 7.5f
        private const val ID_MIN_R = 5.5f

        private const val MIN_ANSWER_R = 7f
        private const val ANSWER_WARN_R = 8f
    }
}
