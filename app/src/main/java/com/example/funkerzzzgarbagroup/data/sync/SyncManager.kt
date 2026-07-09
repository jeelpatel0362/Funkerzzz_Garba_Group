package com.example.funkerzzzgarbagroup.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Network
import android.util.Log
import androidx.room.withTransaction
import com.example.funkerzzzgarbagroup.data.AppDatabase
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.data.entity.Student
import com.example.funkerzzzgarbagroup.data.entity.UserProfile
import com.example.funkerzzzgarbagroup.data.remote.SupabaseManager
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
private data class BatchIdOnly(@SerialName("batch_id") val batchId: Long)

@Serializable
private data class StudentIdOnly(@SerialName("id") val id: Long)

@Serializable
private data class UpdatedAtOnly(@SerialName("updated_at") val updatedAt: String)

enum class SmartSyncResult {
    UPDATED,
    ALREADY_UP_TO_DATE
}

class SyncManager(
    private val context: Context,
    private val database: AppDatabase
) {
    private val batchDao = database.batchDao()
    private val studentDao = database.studentDao()
    private val syncDao = database.syncDao()
    private val syncMutex = Mutex()
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    Log.d("SYNC_DEBUG", "Network restored. Triggering automatic synchronization...")
                    syncScope.launch {
                        performSmartSync()
                    }
                }
            })
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to register network callback: ${e.message}")
        }
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun getLastSyncTime(userId: String): Long {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        return prefs.getLong("last_sync_time_$userId", 0L)
    }

    private fun setLastSyncTime(userId: String, time: Long) {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("last_sync_time_$userId", time).apply()
    }

    fun getLastLocalUpdateBatches(userId: String): Long {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        return prefs.getLong("last_local_update_batches_$userId", 0L)
    }

    fun setLastLocalUpdateBatches(userId: String, time: Long) {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("last_local_update_batches_$userId", time).apply()
    }

    fun getLastLocalUpdateStudents(userId: String): Long {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        return prefs.getLong("last_local_update_students_$userId", 0L)
    }

    fun setLastLocalUpdateStudents(userId: String, time: Long) {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("last_local_update_students_$userId", time).apply()
    }

    fun getLastLocalCountBatches(userId: String): Long {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        return prefs.getLong("last_local_count_batches_$userId", 0L)
    }

    fun setLastLocalCountBatches(userId: String, count: Long) {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("last_local_count_batches_$userId", count).apply()
    }

    fun getLastLocalCountStudents(userId: String): Long {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        return prefs.getLong("last_local_count_students_$userId", 0L)
    }

    fun setLastLocalCountStudents(userId: String, count: Long) {
        val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("last_local_count_students_$userId", count).apply()
    }

    private suspend fun getBatchesServerState(userId: String): Pair<Long, Long> {
        return try {
            val response = SupabaseManager.postgrest.from("batches").select {
                filter { eq("created_by", userId) }
                order("updated_at", order = io.github.jan.supabase.postgrest.query.Order.DESCENDING)
                limit(1)
                count(io.github.jan.supabase.postgrest.query.Count.EXACT)
            }
            val maxTime = response.decodeList<UpdatedAtOnly>().firstOrNull()?.updatedAt?.let { parseIsoString(it) } ?: 0L
            val count = response.countOrNull() ?: 0L
            Pair(maxTime, count)
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to fetch batches server state: ${e.message}")
            Pair(0L, 0L)
        }
    }

    private suspend fun getStudentsServerState(userId: String): Pair<Long, Long> {
        return try {
            val response = SupabaseManager.postgrest.from("students").select {
                filter { eq("created_by", userId) }
                order("updated_at", order = io.github.jan.supabase.postgrest.query.Order.DESCENDING)
                limit(1)
                count(io.github.jan.supabase.postgrest.query.Count.EXACT)
            }
            val maxTime = response.decodeList<UpdatedAtOnly>().firstOrNull()?.updatedAt?.let { parseIsoString(it) } ?: 0L
            val count = response.countOrNull() ?: 0L
            Pair(maxTime, count)
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to fetch students server state: ${e.message}")
            Pair(0L, 0L)
        }
    }

    private fun parseIsoString(str: String): Long {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return try {
            format.parse(str)?.time ?: 0L
        } catch (e: Exception) {
            try {
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.parse(str)?.time ?: 0L
            } catch (e2: Exception) {
                str.toLongOrNull() ?: 0L
            }
        }
    }

    suspend fun synchronize(): Result<Unit> = runCatching {
        if (syncMutex.isLocked) {
            Log.d("SYNC_DEBUG", "Sync already in progress, skipping duplicate request")
            return Result.success(Unit)
        }

        syncMutex.withLock {
            if (!isNetworkAvailable()) {
                Log.w("SYNC_DEBUG", "Sync skipped — no internet")
                return Result.failure(Exception("No Internet Connection"))
            }

            withContext(Dispatchers.IO) {
                val userId = SupabaseManager.auth.currentSessionOrNull()?.user?.id
                if (userId == null) {
                    Log.w("SYNC_DEBUG", "Sync skipped — no authenticated user")
                    return@withContext
                }
                Log.d("SYNC_DEBUG", "Starting sync for userId=$userId")
                val startTime = System.currentTimeMillis()
                processPendingQueue(userId)
                pullRemoteUpdates(userId)

                // Sync the local timestamps and counts
                val (serverMaxBatch, serverCountBatch) = getBatchesServerState(userId)
                val (serverMaxStudent, serverCountStudent) = getStudentsServerState(userId)

                setLastLocalUpdateBatches(userId, serverMaxBatch)
                setLastLocalCountBatches(userId, serverCountBatch)
                setLastLocalUpdateStudents(userId, serverMaxStudent)
                setLastLocalCountStudents(userId, serverCountStudent)

                setLastSyncTime(userId, startTime)
                Log.d("SYNC_DEBUG", "Sync completed. Timestamps synced to B=$serverMaxBatch/$serverCountBatch, S=$serverMaxStudent/$serverCountStudent")
            }
        }
    }.onFailure { e ->
        Log.e("SYNC_DEBUG", "=== SYNC FAILED ===", e)
    }

    suspend fun performSmartSync(): Result<SmartSyncResult> = runCatching {
        if (syncMutex.isLocked) {
            Log.d("SYNC_DEBUG", "Sync already in progress, skipping duplicate request")
            return Result.success(SmartSyncResult.ALREADY_UP_TO_DATE)
        }

        syncMutex.withLock {
            if (!isNetworkAvailable()) {
                Log.w("SYNC_DEBUG", "Sync skipped — no internet")
                return Result.failure(Exception("No Internet Connection"))
            }

            withContext(Dispatchers.IO) {
                val userId = SupabaseManager.auth.currentSessionOrNull()?.user?.id
                    ?: return@withContext SmartSyncResult.ALREADY_UP_TO_DATE

                // Compare: Last Local Cache State vs Server State
                val (serverMaxBatch, serverCountBatch) = getBatchesServerState(userId)
                val (serverMaxStudent, serverCountStudent) = getStudentsServerState(userId)

                val localMaxBatch = getLastLocalUpdateBatches(userId)
                val localMaxStudent = getLastLocalUpdateStudents(userId)

                val localCountBatch = getLastLocalCountBatches(userId)
                val localCountStudent = getLastLocalCountStudents(userId)

                val pending = syncDao.getAllPendingOperations()

                // Check if they are equal and no pending operations
                if (serverMaxBatch == localMaxBatch && 
                    serverCountBatch == localCountBatch && 
                    serverMaxStudent == localMaxStudent && 
                    serverCountStudent == localCountStudent && 
                    pending.isEmpty()) {
                    Log.d("SYNC_DEBUG", "SmartSync: Already up to date. Server(B=$serverMaxBatch/$serverCountBatch, S=$serverMaxStudent/$serverCountStudent) Local(B=$localMaxBatch/$localCountBatch, S=$localMaxStudent/$localCountStudent)")
                    return@withContext SmartSyncResult.ALREADY_UP_TO_DATE
                }

                Log.d("SYNC_DEBUG", "SmartSync: Sync required. Server(B=$serverMaxBatch/$serverCountBatch, S=$serverMaxStudent/$serverCountStudent) Local(B=$localMaxBatch/$localCountBatch, S=$localMaxStudent/$localCountStudent) Pending=${pending.size}")

                processPendingQueue(userId)
                pullRemoteUpdates(userId)

                // Update local states to match the server states we just synchronized
                val (finalServerMaxBatch, finalServerCountBatch) = getBatchesServerState(userId)
                val (finalServerMaxStudent, finalServerCountStudent) = getStudentsServerState(userId)

                setLastLocalUpdateBatches(userId, finalServerMaxBatch)
                setLastLocalCountBatches(userId, finalServerCountBatch)
                setLastLocalUpdateStudents(userId, finalServerMaxStudent)
                setLastLocalCountStudents(userId, finalServerCountStudent)

                // Also update general last sync time preference
                val maxTime = maxOf(finalServerMaxBatch, finalServerMaxStudent, System.currentTimeMillis())
                setLastSyncTime(userId, maxTime)

                Log.d("SYNC_DEBUG", "SmartSync completed. Local state updated to B=$finalServerMaxBatch/$finalServerCountBatch, S=$finalServerMaxStudent/$finalServerCountStudent")
                SmartSyncResult.UPDATED
            }
        }
    }.onFailure { e ->
        Log.e("SYNC_DEBUG", "=== SMART SYNC FAILED ===", e)
    }

    private suspend fun processPendingQueue(userId: String) {
        val pending = syncDao.getAllPendingOperations()
        for (op in pending) {
            try {
                when (op.tableName) {
                    "batches" -> {
                        val batch = json.decodeFromString<Batch>(op.payloadJson)
                        val batchWithOwner = batch.copy(createdBy = userId)
                        when (op.operationType) {
                            "INSERT", "UPDATE" -> {
                                SupabaseManager.postgrest.from("batches").upsert(batchWithOwner) {
                                    onConflict = "batch_id"
                                }
                            }
                            "DELETE" -> {
                                SupabaseManager.postgrest.from("batches").delete {
                                    filter {
                                        eq("batch_id", op.entityId)
                                        eq("created_by", userId)
                                    }
                                }
                            }
                        }
                    }
                    "students" -> {
                        var student = json.decodeFromString<Student>(op.payloadJson)
                        val localImagePath = student.profileImage
                        if (!localImagePath.isNullOrEmpty() && !localImagePath.startsWith("http")) {
                            val file = java.io.File(localImagePath)
                            if (file.exists()) {
                                try {
                                    val bucket = SupabaseManager.storage.from("student-images")
                                    val fileExtension = file.extension.ifEmpty { "jpg" }
                                    val uniqueId = java.util.UUID.randomUUID().toString()
                                    val remotePath = "$userId/$uniqueId.$fileExtension"
                                    val compressedBytes = compressImageFile(file) ?: file.readBytes()
                                    bucket.upload(
                                        path = remotePath,
                                        data = compressedBytes,
                                        options = {
                                            upsert = true
                                        }
                                    )
                                    val remoteUrl = bucket.publicUrl(remotePath)
                                    student = student.copy(profileImage = remoteUrl)
                                    val existing = studentDao.getStudentById(student.id)
                                    if (existing != null) {
                                        studentDao.updateStudent(student)
                                    } else {
                                        studentDao.insertStudent(student)
                                    }
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                        }
                        val studentWithOwner = student.copy(createdBy = userId)
                        when (op.operationType) {
                            "INSERT", "UPDATE" -> {
                                SupabaseManager.postgrest.from("students").upsert(studentWithOwner) {
                                    onConflict = "id,created_by"
                                }
                            }
                            "DELETE" -> {
                                val profileImage = student.profileImage
                                if (!profileImage.isNullOrEmpty() && profileImage.contains("supabase")) {
                                    try {
                                        val marker = "student-images/"
                                        val index = profileImage.indexOf(marker)
                                        if (index != -1) {
                                            val path = profileImage.substring(index + marker.length)
                                            val bucket = SupabaseManager.storage.from("student-images")
                                            bucket.delete(path)
                                        }
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                                SupabaseManager.postgrest.from("students").delete {
                                    filter {
                                        eq("id", op.entityId)
                                        eq("created_by", userId)
                                    }
                                }
                            }
                        }
                    }
                }
                syncDao.deleteSyncOperation(op)
                Log.d("SYNC_DEBUG", "Synced op=${op.operationType} table=${op.tableName} id=${op.entityId}")
            } catch (e: Exception) {
                Log.e("SYNC_DEBUG", "=== SYNC FAILED ===")
                Log.e("SYNC_DEBUG", "Op: ${op.operationType} on ${op.tableName} (entityId=${op.entityId})")
                Log.e("SYNC_DEBUG", "Error type : ${e::class.qualifiedName}")
                Log.e("SYNC_DEBUG", "Message    : ${e.message}")
                Log.e("SYNC_DEBUG", "Full trace :", e)
            }
        }
    }

    private suspend fun pullRemoteUpdates(userId: String) {
        val lastBatchUpdateMs = getLastLocalUpdateBatches(userId)
        val lastStudentUpdateMs = getLastLocalUpdateStudents(userId)

        val lastBatchUpdateIso = if (lastBatchUpdateMs == 0L) {
            "1970-01-01T00:00:00Z"
        } else {
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date(lastBatchUpdateMs))
        }

        val lastStudentUpdateIso = if (lastStudentUpdateMs == 0L) {
            "1970-01-01T00:00:00Z"
        } else {
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date(lastStudentUpdateMs))
        }

        Log.d("SYNC_DEBUG", "Pulling remote batches since $lastBatchUpdateIso, students since $lastStudentUpdateIso")

        // 1. Before querying Supabase (Diagnostic Log)
        Log.d("SYNC_DEBUG", "Starting batch sync")
        Log.d("SYNC_DEBUG", "UserId=$userId")
        Log.d("SYNC_DEBUG", "LastBatchTimestamp=$lastBatchUpdateMs")
        Log.d("SYNC_DEBUG", "TableName=batches")
        Log.d("SYNC_DEBUG", "Filter=created_by = $userId, updated_at > $lastBatchUpdateIso")

        val batchResponse = try {
            SupabaseManager.postgrest.from("batches")
                .select {
                    filter {
                        eq("created_by", userId)
                        gt("updated_at", lastBatchUpdateIso)
                    }
                }
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Exception during Supabase batches query", e)
            throw e
        }

        // 2. After Supabase returns (Diagnostic Log)
        val rawBatchData = try {
            batchResponse.data
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to retrieve raw data from batchResponse", e)
            "[]"
        }
        Log.d("SYNC_DEBUG", "Downloaded batches raw response: $rawBatchData")

        // 3. During decoding (Diagnostic Log)
        val remoteBatches = mutableListOf<Batch>()
        try {
            val jsonArray = json.parseToJsonElement(rawBatchData) as? JsonArray
            if (jsonArray != null) {
                Log.d("SYNC_DEBUG", "Downloaded ${jsonArray.size} batches")
                for (element in jsonArray) {
                    try {
                        val batch = json.decodeFromJsonElement<Batch>(element)
                        Log.d("SYNC_DEBUG", "Downloaded batch: id=${batch.batchId} name=${batch.batchName} user_id=${batch.createdBy} updated_at=${batch.updatedAt}")
                        remoteBatches.add(batch)
                    } catch (e: Exception) {
                        Log.e("SYNC_DEBUG", "Failed to decode batch row: $element", e)
                    }
                }
            } else {
                Log.d("SYNC_DEBUG", "Downloaded 0 batches (not a JSON array)")
            }
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to parse batches JSON array", e)
        }

        // 2. Fetch students from Supabase
        val remoteStudents = try {
            SupabaseManager.postgrest.from("students")
                .select {
                    filter {
                        eq("created_by", userId)
                        gt("updated_at", lastStudentUpdateIso)
                    }
                }.decodeList<Student>()
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to fetch remote students: ${e.message}", e)
            emptyList<Student>()
        }

        // 3. Fetch User profile and cache it
        val remoteUserProfile = try {
            SupabaseManager.postgrest.from("users")
                .select {
                    filter { eq("id", userId) }
                }.decodeSingleOrNull<UserProfile>()
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to fetch user profile: ${e.message}")
            null
        }

        // 4. Fetch all remote IDs to delete local records that were deleted on server
        val remoteBatchIds = try {
            SupabaseManager.postgrest.from("batches")
                .select(columns = io.github.jan.supabase.postgrest.query.Columns.list("batch_id")) {
                    filter { eq("created_by", userId) }
                }.decodeList<BatchIdOnly>().map { it.batchId }.toSet()
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to fetch remote batch IDs: ${e.message}")
            null
        }

        val remoteStudentIds = try {
            SupabaseManager.postgrest.from("students")
                .select(columns = io.github.jan.supabase.postgrest.query.Columns.list("id")) {
                    filter { eq("created_by", userId) }
                }.decodeList<StudentIdOnly>().map { it.id }.toSet()
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to fetch remote student IDs: ${e.message}")
            null
        }

        database.withTransaction {
            // Cache user profile
            remoteUserProfile?.let {
                try {
                    database.userDao().insertUserProfile(it)
                    Log.d("SYNC_DEBUG", "Cached user profile: ${it.fullName}")
                } catch (e: Exception) {
                    Log.e("SYNC_DEBUG", "Failed to insert user profile", e)
                }
            }

            // Sync batches
            for (batch in remoteBatches) {
                // 4. Before inserting into Room (Diagnostic Log)
                Log.d("SYNC_DEBUG", "Inserting batch:\nid=${batch.batchId}\nname=${batch.batchName}\nupdatedAt=${batch.updatedAt}")
                try {
                    val existing = batchDao.getBatchById(batch.batchId)
                    if (existing != null) {
                        batchDao.updateBatch(batch)
                        Log.d("SYNC_DEBUG", "Synced/Updated batch locally: ${batch.batchName}")
                    } else {
                        batchDao.insertBatch(batch)
                        Log.d("SYNC_DEBUG", "Synced/Inserted batch locally: ${batch.batchName}")
                    }
                } catch (e: Exception) {
                    Log.e("SYNC_DEBUG", "Failed to insert/update batch in Room: ID=${batch.batchId}", e)
                }
            }

            // 5. After insertion (Diagnostic Log)
            val finalBatches = batchDao.getAllBatchesList(userId)
            Log.d("SYNC_DEBUG", "Room batches count = ${finalBatches.size}")
            Log.d("SYNC_DEBUG", "Stored batch IDs:")
            finalBatches.forEach { Log.d("SYNC_DEBUG", it.batchId.toString()) }

            // 6. Verify Foreign Keys (Diagnostic Log)
            val localBatchIds = finalBatches.map { it.batchId }.toSet()
            Log.d("SYNC_DEBUG", "Existing Room batch IDs:")
            localBatchIds.forEach { Log.d("SYNC_DEBUG", it.toString()) }

            // Sync students
            for (student in remoteStudents) {
                val studentToInsert = if (student.batchId != null && student.batchId !in localBatchIds) {
                    Log.w("SYNC_DEBUG", "Student=${student.studentName} Student.batchId=${student.batchId} Available batch IDs=$localBatchIds")
                    student.copy(batchId = null)
                } else {
                    student
                }
                try {
                    val existing = studentDao.getStudentById(studentToInsert.id)
                    if (existing != null) {
                        studentDao.updateStudent(studentToInsert)
                        Log.d("SYNC_DEBUG", "Synced/Updated student locally: ${studentToInsert.studentName}")
                    } else {
                        studentDao.insertStudent(studentToInsert)
                        Log.d("SYNC_DEBUG", "Synced/Inserted student locally: ${studentToInsert.studentName}")
                    }
                } catch (e: Exception) {
                    Log.e("SYNC_DEBUG", "Failed to insert/update student in Room: ID=${studentToInsert.id}", e)
                }
            }

            // Delete stale local batches
            if (remoteBatchIds != null) {
                val pendingBatchIds = syncDao.getPendingEntityIds("batches").toSet()
                val localBatches = batchDao.getAllBatchesList(userId)
                for (localBatch in localBatches) {
                    if (localBatch.batchId !in remoteBatchIds && localBatch.batchId !in pendingBatchIds) {
                        batchDao.deleteBatch(localBatch)
                        Log.d("SYNC_DEBUG", "Deleted stale local batch: ${localBatch.batchId}")
                    }
                }
            }

            // Delete stale local students
            if (remoteStudentIds != null) {
                val pendingStudentIds = syncDao.getPendingEntityIds("students").toSet()
                val localStudents = studentDao.getAllStudentsList(userId)
                for (localStudent in localStudents) {
                    if (localStudent.id !in remoteStudentIds && localStudent.id !in pendingStudentIds) {
                        studentDao.deleteStudent(localStudent)
                        Log.d("SYNC_DEBUG", "Deleted stale local student: ${localStudent.id}")
                    }
                }
            }

            // Recalculate student counts for all local batches to keep totalStudents in sync
            val activeLocalBatches = batchDao.getAllBatchesList(userId)
            for (batch in activeLocalBatches) {
                val count = studentDao.getStudentCountForBatch(batch.batchId, userId)
                if (batch.totalStudents != count) {
                    batchDao.updateBatch(batch.copy(totalStudents = count))
                    Log.d("SYNC_DEBUG", "Recalculated batch student count: ${batch.batchName} -> $count")
                }
            }
        }
    }

    private fun compressImageFile(file: java.io.File): ByteArray? {
        return try {
            val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val outputStream = java.io.ByteArrayOutputStream()
            val maxDimension = 1024
            val scaledBitmap = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
                val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
                val width = if (ratio > 1) maxDimension else (maxDimension * ratio).toInt()
                val height = if (ratio > 1) (maxDimension / ratio).toInt() else maxDimension
                android.graphics.Bitmap.createScaledBitmap(bitmap, width, height, true)
            } else {
                bitmap
            }
            scaledBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, outputStream)
            val bytes = outputStream.toByteArray()
            if (scaledBitmap != bitmap) {
                scaledBitmap.recycle()
            }
            bitmap.recycle()
            bytes
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun clearLocalCache() = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            // 1. Clear SharedPreferences
            try {
                val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
                prefs.edit().clear().apply()
                Log.d("SYNC_DEBUG", "Cleared SharedPreferences sync_prefs")
            } catch (e: Exception) {
                Log.e("SYNC_DEBUG", "Failed to clear SharedPreferences: ${e.message}")
            }

            // 2. Clear Room Database
            try {
                database.clearAllTables()
                Log.d("SYNC_DEBUG", "Cleared Room database tables")
            } catch (e: Exception) {
                Log.e("SYNC_DEBUG", "Failed to clear Room database: ${e.message}")
            }

            // 3. Clear temporary files recursively in cacheDir
            try {
                val cacheDir = context.cacheDir
                cacheDir?.listFiles()?.forEach { deleteFileOrDirectory(it) }
                Log.d("SYNC_DEBUG", "Cleared cache directory temporary files")
            } catch (e: Exception) {
                Log.e("SYNC_DEBUG", "Failed to clear cache files: ${e.message}")
            }
        }
    }

    fun clearSyncMetadataForUser(userId: String) {
        try {
            val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
            prefs.edit().apply {
                remove("last_sync_time_$userId")
                remove("last_local_update_batches_$userId")
                remove("last_local_update_students_$userId")
                remove("last_local_count_batches_$userId")
                remove("last_local_count_students_$userId")
            }.apply()
            Log.d("SYNC_DEBUG", "Cleared SharedPreferences sync metadata for user $userId")
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to clear user sync metadata: ${e.message}")
        }
    }

    fun clearTemporaryData() {
        // Clear temporary files in cacheDir
        try {
            val cacheDir = context.cacheDir
            cacheDir?.listFiles()?.forEach { deleteFileOrDirectory(it) }
            Log.d("SYNC_DEBUG", "Cleared cache directory temporary files")
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to clear cache files: ${e.message}")
        }

        // Clear profile photos in internal filesDir
        try {
            val profilePhotosDir = java.io.File(context.filesDir, "profile_photos")
            if (profilePhotosDir.exists()) {
                deleteFileOrDirectory(profilePhotosDir)
                Log.d("SYNC_DEBUG", "Cleared profile photos directory")
            }
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to clear profile photos directory: ${e.message}")
        }
    }

    private fun deleteFileOrDirectory(file: java.io.File) {
        try {
            if (file.isDirectory) {
                file.listFiles()?.forEach { deleteFileOrDirectory(it) }
            }
            file.delete()
        } catch (e: Exception) {
            Log.e("SYNC_DEBUG", "Failed to delete file/dir ${file.absolutePath}: ${e.message}")
        }
    }
}

