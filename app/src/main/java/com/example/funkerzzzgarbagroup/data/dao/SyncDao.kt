package com.example.funkerzzzgarbagroup.data.dao

import androidx.room.*
import com.example.funkerzzzgarbagroup.data.entity.SyncOperation

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_queue ORDER BY timestamp ASC")
    suspend fun getAllPendingOperations(): List<SyncOperation>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncOperation(operation: SyncOperation)

    @Delete
    suspend fun deleteSyncOperation(operation: SyncOperation)

    @Query("DELETE FROM sync_queue WHERE tableName = :tableName AND entityId = :entityId")
    suspend fun deletePendingOperationsForEntity(tableName: String, entityId: Long)

    @Query("SELECT entityId FROM sync_queue WHERE tableName = :tableName")
    suspend fun getPendingEntityIds(tableName: String): List<Long>

    @Query("DELETE FROM sync_queue")
    suspend fun clearSyncQueue()
}


