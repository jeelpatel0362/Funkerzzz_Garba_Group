package com.example.funkerzzzgarbagroup.data.repository

import androidx.room.withTransaction
import com.example.funkerzzzgarbagroup.data.AppDatabase
import com.example.funkerzzzgarbagroup.data.dao.BatchDao
import com.example.funkerzzzgarbagroup.data.dao.StudentDao
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.data.entity.Student
import com.example.funkerzzzgarbagroup.data.entity.SyncOperation
import com.example.funkerzzzgarbagroup.data.remote.SupabaseManager
import com.example.funkerzzzgarbagroup.data.sync.SyncManager
import com.example.funkerzzzgarbagroup.data.sync.SmartSyncResult
import io.github.jan.supabase.auth.auth
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.launch
import com.example.funkerzzzgarbagroup.data.dao.UserDao
import com.example.funkerzzzgarbagroup.data.entity.UserProfile

import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.launch

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AppRepository(
    private val database: AppDatabase,
    private val batchDao: BatchDao,
    private val studentDao: StudentDao,
    private val userDao: UserDao,
    private val syncManager: SyncManager
) {
    private val syncDao = database.syncDao()
    private val json = Json { encodeDefaults = true }
    private val repositoryScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    // Session state observation to filter queries by logged-in user
    private val sessionUserFlow: Flow<String?> = SupabaseManager.auth.sessionStatus.map { status ->
        (status as? SessionStatus.Authenticated)?.session?.user?.id
    }

    private fun triggerBackgroundSync() {
        repositoryScope.launch {
            try {
                syncManager.performSmartSync()
            } catch (e: Exception) {
                // Background sync failure is ignored to keep offline mode seamless
            }
        }
    }

    val allBatches: Flow<List<Batch>> = sessionUserFlow.flatMapLatest { userId ->
        if (userId != null) {
            triggerBackgroundSync()
            batchDao.getAllBatches(userId).map { list ->
                list.sortedWith(compareBy<Batch> { parseBatchStartTimeToMinutes(it.batchTime) }.thenBy { it.batchName })
            }
        } else {
            flowOf(emptyList())
        }
    }

    val allStudents: Flow<List<Student>> = sessionUserFlow.flatMapLatest { userId ->
        if (userId != null) {
            triggerBackgroundSync()
            studentDao.getAllStudents(userId)
        } else {
            flowOf(emptyList())
        }
    }

    val userProfileFlow: Flow<UserProfile?> = sessionUserFlow.flatMapLatest { userId ->
        if (userId != null) {
            triggerBackgroundSync()
            userDao.getUserProfileFlow(userId)
        } else {
            flowOf(null)
        }
    }

    val batchesCountFlow: Flow<Int> = sessionUserFlow.flatMapLatest { userId ->
        if (userId != null) batchDao.getBatchesCountFlow(userId) else flowOf(0)
    }

    val studentsCountFlow: Flow<Int> = sessionUserFlow.flatMapLatest { userId ->
        if (userId != null) studentDao.getStudentsCountFlow(userId) else flowOf(0)
    }

    fun getStudentsByBatch(batchId: Long): Flow<List<Student>> = sessionUserFlow.flatMapLatest { userId ->
        if (userId != null) {
            triggerBackgroundSync()
            studentDao.getStudentsByBatch(batchId, userId)
        } else {
            flowOf(emptyList())
        }
    }

    suspend fun getStudentBySrNo(srNo: String): Student? = studentDao.getStudentBySrNo(srNo)

    suspend fun getStudentById(id: Long): Student? = studentDao.getStudentById(id)

    fun getStudentByIdFlow(id: Long): Flow<Student?> = studentDao.getStudentByIdFlow(id)

    fun getStudentBySrNoFlow(srNo: String): Flow<Student?> = studentDao.getStudentBySrNoFlow(srNo)

    suspend fun getBatchById(id: Long): Batch? = batchDao.getBatchById(id)

    fun getBatchByIdFlow(id: Long): Flow<Batch?> = batchDao.getBatchByIdFlow(id)

    fun hasCache(): Boolean {
        val userId = getUserId()
        if (userId.isEmpty()) return false
        return syncManager.getLastSyncTime(userId) > 0L
    }

    suspend fun isStudentSynced(studentId: Long): Boolean {
        return !syncDao.getPendingEntityIds("students").contains(studentId)
    }

    suspend fun getAllBatchesList(): List<Batch> {
        val userId = getUserId()
        return if (userId.isNotEmpty()) {
            batchDao.getAllBatchesList(userId).sortedWith(compareBy<Batch> { parseBatchStartTimeToMinutes(it.batchTime) }.thenBy { it.batchName })
        } else {
            emptyList()
        }
    }

    suspend fun getAllStudentsList(): List<Student> {
        val userId = getUserId()
        return if (userId.isNotEmpty()) studentDao.getAllStudentsList(userId) else emptyList()
    }

    fun getUserId(): String {
        return SupabaseManager.auth.currentSessionOrNull()?.user?.id ?: ""
    }

    /** Reads the logged-in user's email directly from the Supabase auth session. */
    fun getUserEmail(): String {
        return SupabaseManager.auth.currentSessionOrNull()?.user?.email ?: ""
    }

    /** Reads the logged-in user's full name from auth session user_metadata. Fallback to email prefix. */
    fun getUserFullName(): String {
        val user = SupabaseManager.auth.currentSessionOrNull()?.user ?: return ""
        val metadataName = user.userMetadata
            ?.get("full_name")
            ?.jsonPrimitive
            ?.contentOrNull
        if (!metadataName.isNullOrBlank()) {
            return metadataName
        }
        val email = user.email ?: ""
        if (email.contains("@")) {
            return email.substringBefore("@")
        }
        return email.takeIf { it.isNotBlank() } ?: "Admin"
    }

    fun isNetworkAvailable(): Boolean {
        return syncManager.isNetworkAvailable()
    }

    suspend fun triggerManualSync(): Result<Unit> {
        return syncManager.synchronize()
    }

    suspend fun triggerSmartSync(): Result<SmartSyncResult> {
        return syncManager.performSmartSync()
    }

    private fun generateUniqueId(): Long {
        val timestamp = System.currentTimeMillis()
        val random = (100..999).random()
        return (timestamp * 1000) + random
    }

    suspend fun insertBatch(batch: Batch): Long {
        val userId = getUserId()
        val batchWithUniqueId = if (batch.batchId == 0L) {
            batch.copy(batchId = generateUniqueId())
        } else {
            batch
        }
        val batchWithOwner = batchWithUniqueId.copy(createdBy = userId)
        var newId: Long = 0
        database.withTransaction {
            newId = batchDao.insertBatch(batchWithOwner)
            val batchWithId = batchWithOwner.copy(batchId = newId)
            syncDao.insertSyncOperation(
                SyncOperation(
                    tableName = "batches",
                    operationType = "INSERT",
                    entityId = newId,
                    payloadJson = json.encodeToString(batchWithId)
                )
            )
        }
        if (syncManager.isNetworkAvailable()) {
            syncManager.synchronize()
        }
        return newId
    }

    suspend fun updateBatch(batch: Batch) {
        val userId = getUserId()
        val batchWithOwner = batch.copy(createdBy = userId)
        database.withTransaction {
            batchDao.updateBatch(batchWithOwner)
            studentDao.updateStudentBatchTime(batchWithOwner.batchId, batchWithOwner.batchTime, userId)
            
            syncDao.insertSyncOperation(
                SyncOperation(
                    tableName = "batches",
                    operationType = "UPDATE",
                    entityId = batchWithOwner.batchId,
                    payloadJson = json.encodeToString(batchWithOwner)
                )
            )
        }
        if (syncManager.isNetworkAvailable()) {
            syncManager.synchronize()
        }
    }

    suspend fun deleteBatch(batch: Batch) {
        val userId = getUserId()
        database.withTransaction {
            batchDao.deleteBatch(batch)
            studentDao.updateStudentBatchTime(batch.batchId, "", userId)

            syncDao.insertSyncOperation(
                SyncOperation(
                    tableName = "batches",
                    operationType = "DELETE",
                    entityId = batch.batchId,
                    payloadJson = json.encodeToString(batch)
                )
            )
        }
        if (syncManager.isNetworkAvailable()) {
            syncManager.synchronize()
        }
    }

    suspend fun getStudentCountForBatch(batchId: Long): Int {
        val userId = getUserId()
        return studentDao.getStudentCountForBatch(batchId, userId)
    }

    suspend fun getAssignedBatchIds(batchIds: List<Long>): List<Long> {
        val userId = getUserId()
        return studentDao.getAssignedBatchIds(batchIds, userId)
    }

    suspend fun insertStudent(student: Student): Long {
        val userId = getUserId()
        val studentWithUniqueId = if (student.id == 0L) {
            student.copy(id = generateUniqueId())
        } else {
            student
        }
        val studentWithOwner = studentWithUniqueId.copy(createdBy = userId)
        var studentId: Long = 0
        database.withTransaction {
            studentId = studentDao.insertStudent(studentWithOwner)
            val studentWithId = studentWithOwner.copy(id = studentId)
            if (studentWithOwner.batchId != null) {
                updateBatchStudentCount(studentWithOwner.batchId)
            }
            
            syncDao.insertSyncOperation(
                SyncOperation(
                    tableName = "students",
                    operationType = "INSERT",
                    entityId = studentId,
                    payloadJson = json.encodeToString(studentWithId)
                )
            )
        }
        if (syncManager.isNetworkAvailable()) {
            syncManager.synchronize()
        }
        return studentId
    }

    suspend fun updateStudent(oldStudent: Student?, newStudent: Student) {
        val userId = getUserId()
        val newStudentWithOwner = newStudent.copy(createdBy = userId)
        database.withTransaction {
            studentDao.updateStudent(newStudentWithOwner)
            if (oldStudent != null && oldStudent.batchId != newStudentWithOwner.batchId) {
                if (oldStudent.batchId != null) {
                    updateBatchStudentCount(oldStudent.batchId)
                }
                if (newStudentWithOwner.batchId != null) {
                    updateBatchStudentCount(newStudentWithOwner.batchId)
                }
            } else if (newStudentWithOwner.batchId != null) {
                updateBatchStudentCount(newStudentWithOwner.batchId)
            }

            syncDao.insertSyncOperation(
                SyncOperation(
                    tableName = "students",
                    operationType = "UPDATE",
                    entityId = newStudentWithOwner.id,
                    payloadJson = json.encodeToString(newStudentWithOwner)
                )
            )
        }
        if (syncManager.isNetworkAvailable()) {
            syncManager.synchronize()
        }
    }

    suspend fun deleteStudent(student: Student) {
        val profileImage = student.profileImage
        if (!profileImage.isNullOrEmpty() && profileImage.contains("supabase")) {
            repositoryScope.launch {
                try {
                    val userId = getUserId()
                    if (userId.isNotEmpty()) {
                        val marker = "student-images/"
                        val index = profileImage.indexOf(marker)
                        if (index != -1) {
                            val path = profileImage.substring(index + marker.length)
                            val bucket = SupabaseManager.storage.from("student-images")
                            bucket.delete(path)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        database.withTransaction {
            studentDao.deleteStudent(student)
            if (student.batchId != null) {
                updateBatchStudentCount(student.batchId)
            }

            syncDao.insertSyncOperation(
                SyncOperation(
                    tableName = "students",
                    operationType = "DELETE",
                    entityId = student.id,
                    payloadJson = json.encodeToString(student)
                )
            )
        }
        if (syncManager.isNetworkAvailable()) {
            syncManager.synchronize()
        }
    }

    suspend fun updateBatchStudentCount(batchId: Long) {
        val userId = getUserId()
        val count = studentDao.getStudentCountForBatch(batchId, userId)
        val batch = batchDao.getBatchById(batchId)
        if (batch != null) {
            batchDao.updateBatch(batch.copy(totalStudents = count))
        }
    }

    // --- Supabase Authentication ---

    suspend fun signUp(emailVal: String, passwordVal: String, fullName: String, mobileNumber: String): Result<Unit> = runCatching {
        SupabaseManager.auth.signUpWith(Email) {
            email = emailVal
            password = passwordVal
            data = buildJsonObject {
                put("full_name", fullName)
                put("mobile_number", mobileNumber)
            }
        }
    }

    suspend fun login(emailVal: String, passwordVal: String): Result<Unit> = runCatching {
        SupabaseManager.auth.signInWith(Email) {
            email = emailVal
            password = passwordVal
        }
    }


    suspend fun formatAllData(): Result<Unit> {
        val userId = getUserId()
        if (userId.isEmpty()) return Result.failure(Exception("User not authenticated"))

        if (!isNetworkAvailable()) {
            return Result.failure(Exception("No internet connection. Cannot delete remote data."))
        }

        // 1. Delete students remote
        var studentsDeleted = false
        var studentsError: Throwable? = null
        try {
            SupabaseManager.postgrest.from("students").delete {
                filter {
                    eq("created_by", userId)
                }
            }
            studentsDeleted = true
        } catch (e: Exception) {
            studentsError = e
        }

        // Keep local cache consistent with remote student state
        if (studentsDeleted) {
            try {
                database.withTransaction {
                    studentDao.deleteAllStudents(userId)
                }
            } catch (e: Exception) {
                android.util.Log.e("FORMAT_DATA", "Failed to delete students locally", e)
            }
        }

        if (studentsError != null) {
            return Result.failure(Exception("Failed to delete students: ${studentsError.message}"))
        }

        // 2. Delete batches remote
        var batchesDeleted = false
        var batchesError: Throwable? = null
        try {
            SupabaseManager.postgrest.from("batches").delete {
                filter {
                    eq("created_by", userId)
                }
            }
            batchesDeleted = true
        } catch (e: Exception) {
            batchesError = e
        }

        // Keep local cache consistent with remote batch state
        if (batchesDeleted) {
            try {
                database.withTransaction {
                    batchDao.deleteAllBatches(userId)
                    syncDao.clearSyncQueue()
                }
                syncManager.clearSyncMetadataForUser(userId)
                syncManager.clearTemporaryData()
            } catch (e: Exception) {
                android.util.Log.e("FORMAT_DATA", "Failed to delete batches locally", e)
            }
        }

        if (batchesError != null) {
            return Result.failure(Exception("Students deleted, but failed to delete batches: ${batchesError.message}"))
        }

        return Result.success(Unit)
    }

    suspend fun logout(): Result<Unit> = runCatching {
        try {
            SupabaseManager.auth.signOut()
        } catch (e: Exception) {
            android.util.Log.e("LOGOUT", "Supabase signOut failed, proceeding to clear local cache", e)
        }
        syncManager.clearLocalCache()
    }


    suspend fun resetPassword(emailVal: String): Result<Unit> = runCatching {
        SupabaseManager.auth.resetPasswordForEmail(emailVal)
    }

    suspend fun checkSession(): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            SupabaseManager.auth.awaitInitialization()
            SupabaseManager.auth.currentSessionOrNull() != null
        } catch (e: Exception) {
            false
        }
    }

    private fun parseBatchStartTimeToMinutes(batchTime: String): Int {
        try {
            val firstPart = batchTime.split("-").firstOrNull()?.trim() ?: return 0
            val regex = Regex("""(\d{1,2}):(\d{2})\s*(AM|PM)?""", RegexOption.IGNORE_CASE)
            val matchResult = regex.find(firstPart)
            if (matchResult != null) {
                val hourStr = matchResult.groupValues[1]
                val minuteStr = matchResult.groupValues[2]
                val amPmStr = matchResult.groupValues.getOrNull(3)
                
                var hour = hourStr.toIntOrNull() ?: 0
                val minutes = minuteStr.toIntOrNull() ?: 0
                
                if (amPmStr != null && amPmStr.isNotEmpty()) {
                    val amPm = amPmStr.uppercase(java.util.Locale.US)
                    if (amPm == "PM" && hour < 12) {
                        hour += 12
                    } else if (amPm == "AM" && hour == 12) {
                        hour = 0
                    }
                }
                return hour * 60 + minutes
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return 0
    }
}
