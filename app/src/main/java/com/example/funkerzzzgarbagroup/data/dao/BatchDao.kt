package com.example.funkerzzzgarbagroup.data.dao

import androidx.room.*
import com.example.funkerzzzgarbagroup.data.entity.Batch
import kotlinx.coroutines.flow.Flow

@Dao
interface BatchDao {
    @Query("SELECT * FROM batches WHERE createdBy = :userId ORDER BY createdAt DESC")
    fun getAllBatches(userId: String): Flow<List<Batch>>

    @Query("SELECT * FROM batches WHERE createdBy = :userId ORDER BY createdAt DESC")
    suspend fun getAllBatchesList(userId: String): List<Batch>

    @Query("SELECT * FROM batches WHERE batchId = :id LIMIT 1")
    suspend fun getBatchById(id: Long): Batch?

    @Query("SELECT * FROM batches WHERE batchId = :id LIMIT 1")
    fun getBatchByIdFlow(id: Long): Flow<Batch?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(batch: Batch): Long

    @Update
    suspend fun updateBatch(batch: Batch)

    @Delete
    suspend fun deleteBatch(batch: Batch)

    @Query("SELECT COUNT(*) FROM batches WHERE createdBy = :userId")
    fun getBatchesCountFlow(userId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM batches WHERE createdBy = :userId")
    suspend fun getBatchesCount(userId: String): Int

    @Query("DELETE FROM batches WHERE createdBy = :userId")
    suspend fun deleteAllBatches(userId: String)
}

