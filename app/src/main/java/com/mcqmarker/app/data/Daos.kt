package com.mcqmarker.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class TestWithStats(
    val id: Long,
    val title: String,
    val questionCount: Int,
    val optionCount: Int,
    val idDigits: Int,
    val answerKeyCsv: String,
    val createdAt: Long,
    val resultCount: Int,
    val avgPercent: Double
)

@Dao
interface TestDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(test: TestEntity): Long

    @Update
    suspend fun update(test: TestEntity)

    @Delete
    suspend fun delete(test: TestEntity)

    @Query("SELECT * FROM tests WHERE id = :id")
    suspend fun getById(id: Long): TestEntity?

    @Query("SELECT * FROM tests ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TestEntity>>

    @Query(
        """
        SELECT t.id, t.title, t.questionCount, t.optionCount, t.idDigits, t.answerKeyCsv, t.createdAt,
               COUNT(r.id) AS resultCount,
               COALESCE(AVG(CASE WHEN r.scoredQuestions > 0
                    THEN r.correctCount * 100.0 / r.scoredQuestions END), 0.0) AS avgPercent
        FROM tests t LEFT JOIN results r ON r.testId = t.id
        GROUP BY t.id
        ORDER BY t.createdAt DESC
        """
    )
    fun observeAllWithStats(): Flow<List<TestWithStats>>
}

@Dao
interface ResultDao {
    @Insert
    suspend fun insert(result: ResultEntity): Long

    @Delete
    suspend fun delete(result: ResultEntity)

    @Query("SELECT * FROM results WHERE testId = :testId ORDER BY createdAt DESC")
    fun observeForTest(testId: Long): Flow<List<ResultEntity>>

    @Query("SELECT * FROM results WHERE testId = :testId ORDER BY createdAt DESC")
    suspend fun listForTest(testId: Long): List<ResultEntity>

    @Query("SELECT * FROM results WHERE id = :id")
    suspend fun getById(id: Long): ResultEntity?
}
