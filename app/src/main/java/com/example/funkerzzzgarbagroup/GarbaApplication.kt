package com.example.funkerzzzgarbagroup

import android.app.Application
import com.example.funkerzzzgarbagroup.data.AppDatabase
import com.example.funkerzzzgarbagroup.data.repository.AppRepository
import com.example.funkerzzzgarbagroup.data.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GarbaApplication : Application() {
    val database by lazy { AppDatabase.getDatabase(this) }
    val syncManager by lazy { SyncManager(this, database) }
    val repository by lazy { AppRepository(database, database.batchDao(), database.studentDao(), database.userDao(), syncManager) }

    companion object {
        lateinit var instance: GarbaApplication
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Asynchronously initialize PDFBox to prevent blocking the main thread
        CoroutineScope(Dispatchers.IO).launch {
            com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(applicationContext)
        }
    }
}
