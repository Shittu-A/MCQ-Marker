package com.mcqmarker.app.model

/**
 * Sentinel values for a single question's marked answer.
 * A non-negative value is a 0-based option index (0 = A, 1 = B, ...).
 */
object Mark {
    const val BLANK = -1      // nothing shaded
    const val MULTIPLE = -2   // more than one shaded (ambiguous)

    fun describe(value: Int): String = when (value) {
        BLANK -> "-"
        MULTIPLE -> "×"
        else -> SheetConfig.indexToLetter(value).toString()
    }
}

/** A complete answer key: one entry per question (0-based option index; may be BLANK if unset). */
data class AnswerKey(val answers: List<Int>) {
    val size: Int get() = answers.size
    fun isComplete(): Boolean = answers.all { it >= 0 }
    companion object {
        fun empty(questionCount: Int) = AnswerKey(List(questionCount) { Mark.BLANK })
    }
}
