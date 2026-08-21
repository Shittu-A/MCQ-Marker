package com.mcqmarker.app.model

enum class QStatus { CORRECT, WRONG, BLANK, MULTIPLE, UNKEYED }

data class QuestionOutcome(
    val index: Int,
    val marked: Int,
    val correct: Int,
    val status: QStatus
)

data class GradedResult(
    val studentId: String,
    val outcomes: List<QuestionOutcome>,
    val correctCount: Int,
    val wrongCount: Int,
    val blankCount: Int,
    val multipleCount: Int,
    val scoredQuestions: Int
) {
    val percent: Float get() = if (scoredQuestions == 0) 0f else correctCount * 100f / scoredQuestions
    val scoreLabel: String get() = "$correctCount / $scoredQuestions"
}

/** Pure comparison of read [answers] against an [key]; no Android dependencies. */
object Grader {
    fun grade(studentId: String, answers: List<Int>, key: AnswerKey): GradedResult {
        val outcomes = ArrayList<QuestionOutcome>(answers.size)
        var correct = 0; var wrong = 0; var blank = 0; var multiple = 0; var scored = 0
        for (i in answers.indices) {
            val marked = answers[i]
            val correctAns = key.answers.getOrElse(i) { Mark.BLANK }
            val status = when {
                correctAns < 0 -> QStatus.UNKEYED
                marked == Mark.MULTIPLE -> QStatus.MULTIPLE
                marked == Mark.BLANK -> QStatus.BLANK
                marked == correctAns -> QStatus.CORRECT
                else -> QStatus.WRONG
            }
            if (status != QStatus.UNKEYED) scored++
            when (status) {
                QStatus.CORRECT -> correct++
                QStatus.WRONG -> wrong++
                QStatus.BLANK -> blank++
                QStatus.MULTIPLE -> multiple++
                QStatus.UNKEYED -> {}
            }
            outcomes.add(QuestionOutcome(i, marked, correctAns, status))
        }
        return GradedResult(studentId, outcomes, correct, wrong, blank, multiple, scored)
    }
}
