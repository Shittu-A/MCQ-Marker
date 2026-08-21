package com.mcqmarker.app.data

import android.content.Context
import com.mcqmarker.app.model.AnswerKey
import com.mcqmarker.app.model.GradedResult
import com.mcqmarker.app.model.IdCharset
import com.mcqmarker.app.model.SheetConfig
import kotlinx.coroutines.flow.Flow

/** Thin domain-facing wrapper over the DAOs. */
class Repository(context: Context) {
    private val db = AppDatabase.get(context)
    private val testDao = db.testDao()
    private val resultDao = db.resultDao()

    fun observeTests(): Flow<List<TestWithStats>> = testDao.observeAllWithStats()
    fun observeResults(testId: Long): Flow<List<ResultEntity>> = resultDao.observeForTest(testId)

    suspend fun getTest(id: Long): TestEntity? = testDao.getById(id)
    suspend fun listResults(testId: Long): List<ResultEntity> = resultDao.listForTest(testId)
    suspend fun getResult(id: Long): ResultEntity? = resultDao.getById(id)

    suspend fun createTest(config: SheetConfig, key: AnswerKey): Long {
        val entity = TestEntity(
            title = config.title,
            questionCount = config.questionCount,
            optionCount = config.optionCount,
            idDigits = config.idDigits,
            answerKeyCsv = intsToCsv(key.answers),
            idSpec = IdCharset.encode(config.idSpec),
            headerFieldsCsv = encodeHeaderFields(config.headerFields)
        )
        return testDao.insert(entity)
    }

    suspend fun updateTest(entity: TestEntity) = testDao.update(entity)
    suspend fun deleteTest(entity: TestEntity) = testDao.delete(entity)
    suspend fun deleteResult(entity: ResultEntity) = resultDao.delete(entity)

    suspend fun saveResult(
        testId: Long,
        graded: GradedResult,
        markedAnswers: List<Int>,
        imagePath: String?
    ): Long {
        val entity = ResultEntity(
            testId = testId,
            studentId = graded.studentId,
            correctCount = graded.correctCount,
            wrongCount = graded.wrongCount,
            blankCount = graded.blankCount,
            multipleCount = graded.multipleCount,
            scoredQuestions = graded.scoredQuestions,
            answersCsv = intsToCsv(markedAnswers),
            imagePath = imagePath
        )
        return resultDao.insert(entity)
    }
}
