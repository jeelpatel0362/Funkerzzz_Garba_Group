package com.example.funkerzzzgarbagroup.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "sync_queue")
data class SyncOperation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tableName: String,           // "batches" or "students"
    val operationType: String,       // "INSERT", "UPDATE", "DELETE"
    val entityId: Long,              // Room auto-increment ID
    val payloadJson: String,         // Serialized entity data
    val timestamp: Long = System.currentTimeMillis()
)
