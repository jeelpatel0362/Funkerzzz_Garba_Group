package com.example.funkerzzzgarbagroup.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "students",
    foreignKeys = [
        ForeignKey(
            entity = Batch::class,
            parentColumns = ["batchId"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["batchId"])]
)
data class Student(
    @PrimaryKey(autoGenerate = true) @SerialName("id") val id: Long = 0,
    @SerialName("name") val studentName: String,
    @SerialName("mobile_number") val mobileNumber: String,
    @SerialName("batch_id") val batchId: Long?,
    @SerialName("batch_time") val batchTime: String,
    @SerialName("gender") val gender: String = "",
    @SerialName("dob") val dob: String = "",
    @SerialName("join_date") val joinDate: String = "",
    @SerialName("profile_image") val profileImage: String? = null,
    @SerialName("qr_code_data") val qrCodeData: String? = null,
    @Serializable(with = TimestampSerializer::class) @SerialName("created_at") val createdAt: Long = System.currentTimeMillis(),
    @Serializable(with = TimestampSerializer::class) @SerialName("updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @SerialName("created_by") val createdBy: String = ""
)
