package com.example.funkerzzzgarbagroup.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.funkerzzzgarbagroup.data.dao.BatchDao
import com.example.funkerzzzgarbagroup.data.dao.StudentDao
import com.example.funkerzzzgarbagroup.data.dao.SyncDao
import com.example.funkerzzzgarbagroup.data.dao.UserDao
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.data.entity.Student
import com.example.funkerzzzgarbagroup.data.entity.SyncOperation
import com.example.funkerzzzgarbagroup.data.entity.UserProfile

@Database(entities = [Batch::class, Student::class, SyncOperation::class, UserProfile::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {

    abstract fun batchDao(): BatchDao
    abstract fun studentDao(): StudentDao
    abstract fun syncDao(): SyncDao
    abstract fun userDao(): UserDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "garba_group_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
