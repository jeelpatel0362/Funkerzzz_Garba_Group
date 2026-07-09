package com.example.funkerzzzgarbagroup.data.dao

import androidx.room.*
import com.example.funkerzzzgarbagroup.data.entity.Student
import kotlinx.coroutines.flow.Flow

@Dao
interface StudentDao {
    @Query("SELECT * FROM students WHERE createdBy = :userId ORDER BY createdAt DESC")
    fun getAllStudents(userId: String): Flow<List<Student>>

    @Query("SELECT * FROM students WHERE createdBy = :userId ORDER BY createdAt DESC")
    suspend fun getAllStudentsList(userId: String): List<Student>

    @Query("SELECT * FROM students WHERE batchId = :batchId AND createdBy = :userId ORDER BY createdAt DESC")
    fun getStudentsByBatch(batchId: Long, userId: String): Flow<List<Student>>

    @Query("SELECT * FROM students WHERE id = :id LIMIT 1")
    suspend fun getStudentById(id: Long): Student?

    @Query("SELECT * FROM students WHERE id = :id LIMIT 1")
    fun getStudentByIdFlow(id: Long): Flow<Student?>

    @Query("SELECT * FROM students WHERE qrCodeData = :srNo LIMIT 1")
    suspend fun getStudentBySrNo(srNo: String): Student?

    @Query("SELECT * FROM students WHERE qrCodeData = :srNo LIMIT 1")
    fun getStudentBySrNoFlow(srNo: String): Flow<Student?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStudent(student: Student): Long

    @Update
    suspend fun updateStudent(student: Student)

    @Delete
    suspend fun deleteStudent(student: Student)

    @Query("SELECT COUNT(*) FROM students WHERE createdBy = :userId")
    fun getStudentsCountFlow(userId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM students WHERE createdBy = :userId")
    suspend fun getStudentsCount(userId: String): Int

    @Query("SELECT COUNT(*) FROM students WHERE batchId = :batchId AND createdBy = :userId")
    suspend fun getStudentCountForBatch(batchId: Long, userId: String): Int

    @Query("SELECT DISTINCT batchId FROM students WHERE batchId IN (:batchIds) AND createdBy = :userId AND batchId IS NOT NULL")
    suspend fun getAssignedBatchIds(batchIds: List<Long>, userId: String): List<Long>

    @Query("UPDATE students SET batchTime = :batchTime WHERE batchId = :batchId AND createdBy = :userId")
    suspend fun updateStudentBatchTime(batchId: Long, batchTime: String, userId: String)

    @Query("DELETE FROM students WHERE createdBy = :userId")
    suspend fun deleteAllStudents(userId: String)
}

