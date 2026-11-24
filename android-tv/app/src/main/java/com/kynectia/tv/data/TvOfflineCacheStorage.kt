package com.kynectia.tv.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object TvOfflineCacheStorage {
    private const val TAG = "TvOfflineCacheStorage"
    private const val PREFS_NAME = "kynectia_tv_offline_cache_prefs"
    private const val KEY_CACHED_ROUTINES_JSON = "key_cached_routines_json"
    private const val KEY_LAST_CONNECTED_ACCOUNT = "key_last_connected_account"
    private const val KEY_LAST_SYNC_TIMESTAMP = "key_last_sync_timestamp"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                }
            }
        }
    }

    fun saveCachedRoutines(routines: List<WorkoutRoutine>) {
        if (routines.isEmpty()) return
        try {
            val serialized = json.encodeToString(routines)
            prefs?.edit()
                ?.putString(KEY_CACHED_ROUTINES_JSON, serialized)
                ?.putLong(KEY_LAST_SYNC_TIMESTAMP, System.currentTimeMillis())
                ?.apply()
            Log.d(TAG, "Guardadas exitosamente ${routines.size} rutinas en almacenamiento persistente offline")
        } catch (e: Exception) {
            Log.e(TAG, "Error al serializar y guardar rutinas en almacenamiento persistente", e)
        }
    }

    fun getCachedRoutines(): List<WorkoutRoutine>? {
        val raw = prefs?.getString(KEY_CACHED_ROUTINES_JSON, null) ?: return null
        if (raw.isBlank()) return null
        return try {
            json.decodeFromString<List<WorkoutRoutine>>(raw)
        } catch (e: Exception) {
            Log.e(TAG, "Error al deserializar rutinas de almacenamiento persistente", e)
            null
        }
    }

    fun saveLastConnectedAccount(accountName: String) {
        val trimmed = accountName.trim()
        if (trimmed.isBlank() || trimmed.equals("Atleta", ignoreCase = true) || trimmed.equals("Atleta TV", ignoreCase = true)) {
            // No sobreescribir con placeholder genérico si ya hay una cuenta real guardada
            if (getLastConnectedAccount() != null) return
        }
        prefs?.edit()
            ?.putString(KEY_LAST_CONNECTED_ACCOUNT, trimmed)
            ?.apply()
        Log.d(TAG, "Guardada última cuenta conectada al servidor: $trimmed")
    }

    fun getLastConnectedAccount(): String? {
        val account = prefs?.getString(KEY_LAST_CONNECTED_ACCOUNT, null)
        return if (!account.isNullOrBlank()) account else null
    }

    fun clearLastConnectedAccount() {
        prefs?.edit()?.remove(KEY_LAST_CONNECTED_ACCOUNT)?.apply()
    }

    fun getLastSyncTimestamp(): Long {
        return prefs?.getLong(KEY_LAST_SYNC_TIMESTAMP, 0L) ?: 0L
    }

    fun hasOfflineData(): Boolean {
        return !prefs?.getString(KEY_CACHED_ROUTINES_JSON, null).isNullOrBlank()
    }
}
