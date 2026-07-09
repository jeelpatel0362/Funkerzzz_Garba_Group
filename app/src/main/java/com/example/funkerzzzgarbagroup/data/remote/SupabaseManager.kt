package com.example.funkerzzzgarbagroup.data.remote

import android.content.Context
import com.example.funkerzzzgarbagroup.BuildConfig
import com.example.funkerzzzgarbagroup.GarbaApplication
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import io.github.jan.supabase.serializer.KotlinXSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

class AndroidSessionManager(
    private val context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true }
) : SessionManager {
    private val prefs = context.getSharedPreferences("supabase_session_prefs", Context.MODE_PRIVATE)
    private val key = "supabase_session"

    override suspend fun saveSession(session: UserSession) = withContext(Dispatchers.IO) {
        val string = json.encodeToString(UserSession.serializer(), session)
        prefs.edit().putString(key, string).apply()
    }

    override suspend fun loadSession(): UserSession = withContext(Dispatchers.IO) {
        val string = prefs.getString(key, null) ?: throw IllegalStateException("No session found in prefs")
        try {
            json.decodeFromString(UserSession.serializer(), string)
        } catch (e: Exception) {
            throw IllegalStateException("Failed to decode session", e)
        }
    }

    override suspend fun deleteSession() = withContext(Dispatchers.IO) {
        prefs.edit().remove(key).apply()
    }
}

object SupabaseManager {
    val client = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    ) {
        defaultSerializer = KotlinXSerializer(Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = true
        })
        install(Auth) {
            sessionManager = AndroidSessionManager(GarbaApplication.instance)
        }
        install(Postgrest)
        install(Storage)
    }

    val auth = client.auth
    val postgrest = client.postgrest
    val storage = client.storage
}
