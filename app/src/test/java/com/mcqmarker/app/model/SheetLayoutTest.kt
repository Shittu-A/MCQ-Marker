package com.mcqmarker.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SheetLayout is pure geometry, so it can be exercised on the JVM. These tests guard the elastic
 * id block: letters need 26 rows per column against 10 for digits, and the layout is allowed to
 * shrink bubbles to cope — but never so far that bubbles overlap, leave the page, or collide with
 * the answer grid without saying so.
 */
class SheetLayoutTest {

    private val contentTop = SheetLayout.MARKER_INSET + SheetLayout.CONTENT_PAD
    private val contentBottom = SheetLayout.HEIGHT - SheetLayout.MARKER_INSET - SheetLayout.CONTENT_PAD
    private val contentLeft = SheetLayout.MARKER_INSET + SheetLayout.CONTENT_PAD
    private val contentRight = SheetLayout.WIDTH - SheetLayout.MARKER_INSET - SheetLayout.CONTENT_PAD

    private fun assertInsidePage(b: Bubble, what: String) {
        assertTrue("$what left edge off page: ${b.cx - b.r}", b.cx - b.r >= contentLeft - 2f)
        assertTrue("$what right edge off page: ${b.cx + b.r}", b.cx + b.r <= contentRight + 2f)
        assertTrue("$what top edge off page: ${b.cy - b.r}", b.cy - b.r >= contentTop - 2f)
        assertTrue("$what bottom edge off page: ${b.cy + b.r}", b.cy + b.r <= contentBottom + 2f)
    }

    /** Every printable configuration must keep all bubbles on the page and non-overlapping. */
    @Test
    fun printableLayoutsKeepBubblesOnPageAndApart() {
        val questionCounts = listOf(1, 10, 40, 60, 100)
        val optionCounts = listOf(2, 3, 4, 5)
        val idSpecs = listOf(
            emptyList(),
            SheetConfig.numericId(4),
            SheetConfig.numericId(8),
            listOf(IdCharset.LETTERS),
            listOf(IdCharset.LETTERS, IdCharset.LETTERS, IdCharset.DIGITS, IdCharset.DIGITS),
            List(6) { IdCharset.LETTERS }
        )

        var printable = 0
        for (q in questionCounts) for (o in optionCounts) for (spec in idSpecs) {
            val layout = SheetLayout(SheetConfig(questionCount = q, optionCount = o, idSpec = spec))
            if (!layout.isPrintable) continue
            printable++

            val label = "q=$q o=$o id=${IdCharset.encode(spec)}"

            // Answer bubbles on the page.
            layout.questionRows.forEach { row ->
                assertEquals("$label: wrong option count", o, row.options.size)
                row.options.forEach { assertInsidePage(it, "$label answer") }
            }

            // Id bubbles on the page, one per symbol, and vertically clear of each other.
            layout.idColumns.forEachIndexed { ci, col ->
                assertEquals(
                    "$label: column $ci bubble count",
                    col.charset.size,
                    col.bubbles.size
                )
                col.bubbles.forEach { assertInsidePage(it, "$label id") }
                for (i in 0 until col.bubbles.size - 1) {
                    val a = col.bubbles[i]
                    val b = col.bubbles[i + 1]
                    assertTrue(
                        "$label: id bubbles $i/${i + 1} overlap (gap ${b.cy - a.cy}, r ${a.r})",
                        (b.cy - a.cy) >= a.r * 2f
                    )
                }
            }

            // Id block must not run into the first answer row.
            val lowestId = layout.idColumns.flatMap { it.bubbles }.maxOfOrNull { it.cy + it.r }
            val highestAnswer = layout.questionRows.minOfOrNull { it.options.first().cy - it.options.first().r }
            if (lowestId != null && highestAnswer != null) {
                assertTrue(
                    "$label: id block overlaps answer grid ($lowestId > $highestAnswer)",
                    lowestId <= highestAnswer
                )
            }
        }
        assertTrue("expected some printable configurations, got $printable", printable > 20)
    }

    /** Horizontally adjacent option bubbles must not touch either. */
    @Test
    fun optionBubblesDoNotOverlapHorizontally() {
        for (o in 2..5) for (q in listOf(20, 100)) {
            val layout = SheetLayout(SheetConfig(questionCount = q, optionCount = o))
            if (!layout.isPrintable) continue
            layout.questionRows.forEach { row ->
                for (i in 0 until row.options.size - 1) {
                    val a = row.options[i]
                    val b = row.options[i + 1]
                    assertTrue(
                        "q=$q o=$o options $i/${i + 1} overlap",
                        (b.cx - a.cx) >= a.r * 2f
                    )
                }
            }
        }
    }

    /** A letter column really does produce 26 bubbles carrying A..Z in order. */
    @Test
    fun letterColumnsCarryTheAlphabet() {
        val layout = SheetLayout(
            SheetConfig(questionCount = 20, idSpec = listOf(IdCharset.LETTERS, IdCharset.DIGITS))
        )
        assertTrue(layout.isPrintable)
        val letters = layout.idColumns[0]
        assertEquals(26, letters.bubbles.size)
        assertEquals('A', letters.charset.symbolAt(0))
        assertEquals('Z', letters.charset.symbolAt(25))
        assertEquals(10, layout.idColumns[1].bubbles.size)
        assertEquals('0', layout.idColumns[1].charset.symbolAt(0))
    }

    /** Letters shrink the id block, so the layout should flag the accuracy cost rather than hide it. */
    @Test
    fun crowdedLetterIdWarnsOrBlocks() {
        val crowded = SheetLayout(
            SheetConfig(questionCount = 100, idSpec = List(8) { IdCharset.LETTERS })
        )
        assertTrue(
            "a 100-question sheet with 8 letter columns should warn or block",
            crowded.warnings.isNotEmpty() || crowded.blocking.isNotEmpty()
        )
    }

    /**
     * The elastic layout must actually refuse the impossible rather than shrinking forever.
     * Ten letter columns is 10 x 26 bubbles plus a full answer grid — it cannot fit on A4.
     */
    @Test
    fun impossibleSheetIsBlockedNotSilentlyShrunk() {
        val impossible = SheetLayout(
            SheetConfig(questionCount = 100, optionCount = 5, idSpec = List(10) { IdCharset.LETTERS })
        )
        assertFalse("a 10-letter-column, 100-question sheet must not be printable", impossible.isPrintable)
        assertTrue("blocking should explain why", impossible.blocking.isNotEmpty())
    }

    /** ...while a realistic alphanumeric ID stays usable. */
    @Test
    fun realisticAlphanumericIdIsStillPrintable() {
        val layout = SheetLayout(
            SheetConfig(
                questionCount = 50,
                optionCount = 4,
                idSpec = listOf(IdCharset.LETTERS, IdCharset.LETTERS) + SheetConfig.numericId(4),
                headerFields = listOf("Name", "Class")
            )
        )
        assertTrue("2 letters + 4 digits with 50 questions should print: ${layout.blocking}", layout.isPrintable)
    }

    /** The plain default sheet must stay clean — no warnings, comfortable bubbles. */
    @Test
    fun defaultSheetIsCleanAndPrintable() {
        val layout = SheetLayout(SheetConfig())
        assertTrue(layout.isPrintable)
        assertTrue("default sheet should not warn: ${layout.warnings}", layout.warnings.isEmpty())
        assertFalse(layout.idColumns.isEmpty())
    }

    /** Header fields consume vertical space; they must not silently push content off the page. */
    @Test
    fun headerFieldsStayWithinPage() {
        val layout = SheetLayout(
            SheetConfig(
                questionCount = 60,
                headerFields = listOf("Name", "Class", "Date", "Teacher", "Subject", "Term")
            )
        )
        if (layout.isPrintable) {
            layout.headerBoxes.forEach {
                assertTrue("header box off page: ${it.y + it.h}", it.y + it.h <= contentBottom)
                assertTrue("header box too wide", it.x + it.w <= contentRight + 2f)
            }
            val firstAnswerTop = layout.questionRows.first().options.first().let { it.cy - it.r }
            val lastHeaderBottom = layout.headerBoxes.maxOf { it.y + it.h }
            assertTrue("header overlaps answers", lastHeaderBottom <= firstAnswerTop)
        }
    }

    /** Encoding round-trips, so a saved test reopens with the same id shape. */
    @Test
    fun idSpecEncodingRoundTrips() {
        val spec = listOf(IdCharset.LETTERS, IdCharset.DIGITS, IdCharset.DIGITS, IdCharset.LETTERS)
        assertEquals("LDDL", IdCharset.encode(spec))
        assertEquals(spec, IdCharset.decode("LDDL"))
        assertEquals(spec, IdCharset.decode(IdCharset.encode(spec)))
    }
}
