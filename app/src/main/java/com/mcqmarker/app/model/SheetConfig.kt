package com.mcqmarker.app.model

/**
 * What a single student-id column can hold. Digits give 10 bubbles per column, letters 26 — which
 * is why a letter column is ~2.6x taller on paper and forces the layout to shrink (see [SheetLayout]).
 */
enum class IdCharset(val symbols: String, val code: Char, val label: String) {
    DIGITS("0123456789", 'D', "0-9"),
    LETTERS("ABCDEFGHIJKLMNOPQRSTUVWXYZ", 'L', "A-Z");

    val size: Int get() = symbols.length
    fun symbolAt(index: Int): Char = symbols[index]

    companion object {
        fun fromCode(c: Char): IdCharset = entries.firstOrNull { it.code == c.uppercaseChar() } ?: DIGITS
        /** Decode a spec string like "LLDDDD" into per-column charsets. */
        fun decode(spec: String): List<IdCharset> = spec.trim().map { fromCode(it) }
        /** Encode per-column charsets back to a spec string like "LLDDDD". */
        fun encode(cols: List<IdCharset>): String = cols.map { it.code }.joinToString("")
    }
}

/**
 * Immutable description of a test's answer-sheet shape. This is the single source of truth
 * that drives BOTH template generation and OMR reading, so any layout produced for printing
 * is guaranteed to line up with the coordinates the grader samples.
 */
data class SheetConfig(
    val questionCount: Int = 20,
    val optionCount: Int = 4,
    /** One entry per student-id column, left to right. Empty = no id block. */
    val idSpec: List<IdCharset> = List(4) { IdCharset.DIGITS },
    /**
     * Labels for handwritten write-in boxes printed under the title ("Name", "Class", ...).
     * These are NOT machine-read — the pipeline reads shaded bubbles only. They exist so the
     * teacher can identify a sheet from the annotated overlay image.
     */
    val headerFields: List<String> = listOf("Name"),
    val title: String = "MCQ Answer Sheet"
) {
    init {
        require(questionCount in 1..MAX_QUESTIONS) { "questionCount must be 1..$MAX_QUESTIONS" }
        require(optionCount in 2..MAX_OPTIONS) { "optionCount must be 2..$MAX_OPTIONS" }
        require(idSpec.size <= MAX_ID_COLUMNS) { "id may have at most $MAX_ID_COLUMNS columns" }
        require(headerFields.size <= MAX_HEADER_FIELDS) { "at most $MAX_HEADER_FIELDS header fields" }
    }

    /** Number of student-id columns. */
    val idDigits: Int get() = idSpec.size

    /** Letters used for the option columns, e.g. A, B, C, D. */
    val optionLetters: List<Char> get() = (0 until optionCount).map { 'A' + it }

    /** True when any id column accepts letters (the tall case the layout must shrink for). */
    val idHasLetters: Boolean get() = idSpec.any { it == IdCharset.LETTERS }

    companion object {
        const val MAX_QUESTIONS = 100
        const val MAX_OPTIONS = 5
        const val MAX_ID_COLUMNS = 10
        const val MAX_HEADER_FIELDS = 6

        /** Convenience for the common "N numeric columns" case. */
        fun numericId(n: Int): List<IdCharset> = List(n) { IdCharset.DIGITS }

        fun letterToIndex(letter: Char): Int = letter.uppercaseChar() - 'A'
        fun indexToLetter(index: Int): Char = ('A' + index)
    }
}
