package com.example.funkerzzzgarbagroup.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "batches")
data class Batch(
    @PrimaryKey(autoGenerate = true) @SerialName("batch_id") val batchId: Long = 0,
    @SerialName("name") val batchName: String,
    @SerialName("time") val batchTime: String,
    @SerialName("total_students") val totalStudents: Int = 0,
    @Serializable(with = TimestampSerializer::class) @SerialName("created_at") val createdAt: Long = System.currentTimeMillis(),
    @Serializable(with = TimestampSerializer::class) @SerialName("updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @SerialName("created_by") val createdBy: String = ""
)
