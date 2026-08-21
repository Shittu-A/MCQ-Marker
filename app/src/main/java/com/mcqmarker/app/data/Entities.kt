package com.mcqmarker.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.mcqmarker.app.model.AnswerKey
import com.mcqmarker.app.model.IdCharset
import com.mcqmarker.app.model.SheetConfig

/** A test definition: its sheet shape plus the correct answer key. */
@Entity(tableName = "tests")
data class TestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val questionCount: Int,
    val optionCount: Int,
    /** Legacy numeric-id column count. Superseded by [idSpec]; kept so old rows still open. */
    val idDigits: Int,
    /** Comma-separated 0-based answer indices; -1 for not-yet-set. */
    val answerKeyCsv: String,
    /** Per-column id charsets encoded as e.g. "LLDDDD". Blank = fall back to [idDigits] numerics. */
    val idSpec: String = "",
    /** Pipe-separated write-in header labels, e.g. "Name|Class|Date". */
    val headerFieldsCsv: String = "Name",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toConfig() = SheetConfig(
        questionCount = questionCount,
        optionCount = optionCount,
        idSpec = if (idSpec.isBlank()) SheetConfig.numericId(idDigits) else IdCharset.decode(idSpec),
        headerFields = decodeHeaderFields(headerFieldsCsv),
        title = title
    )

    fun toAnswerKey() = AnswerKey(csvToInts(answerKeyCsv, questionCount))
}

/** Header labels are stored pipe-separated; "|" is stripped from labels on the way in. */
fun encodeHeaderFields(fields: List<String>): String =
    fields.map { it.replace("|", " ").trim() }.filter { it.isNotEmpty() }.joinToString("|")

fun decodeHeaderFields(encoded: String): List<String> =
    encoded.split("|").map { it.trim() }.filter { it.isNotEmpty() }

/** One graded student sheet belonging to a test. */
@Entity(
    tableName = "results",
    foreignKeys = [ForeignKey(
        entity = TestEntity::class,
        parentColumns = ["id"],
        childColumns = ["testId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("testId")]
)
data class ResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val testId: Long,
    val studentId: String,
    val correctCount: Int,
    val wrongCount: Int,
    val blankCount: Int,
    val multipleCount: Int,
    val scoredQuestions: Int,
    /** Comma-separated marked indices (-1 blank, -2 multiple). */
    val answersCsv: String,
    /** Optional path to the saved annotated review image. */
    val imagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val percent: Float get() = if (scoredQuestions == 0) 0f else correctCount * 100f / scoredQuestions
}

fun intsToCsv(list: List<Int>): String = list.joinToString(",")

fun csvToInts(csv: String, expectedSize: Int): List<Int> {
    if (csv.isBlank()) return List(expectedSize) { -1 }
    val parsed = csv.split(",").mapNotNull { it.trim().toIntOrNull() }
    return if (parsed.size == expectedSize) parsed
    else List(expectedSize) { parsed.getOrElse(it) { -1 } }
}
