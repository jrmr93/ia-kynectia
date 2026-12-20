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
    private const val KEY_CACHED_EXERCISES_JSON = "key_cached_exercises_json"
    private const val KEY_CACHED_HISTORY_JSON = "key_cached_history_json"
    private const val KEY_CACHED_LAST_LOGS_JSON = "key_cached_last_logs_json"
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

    fun saveCachedExercises(exercises: List<Exercise>) {
        try {
            val serialized = json.encodeToString(exercises)
            prefs?.edit()
                ?.putString(KEY_CACHED_EXERCISES_JSON, serialized)
                ?.apply()
            Log.d(TAG, "Guardados exitosamente ${exercises.size} ejercicios en almacenamiento persistente")
        } catch (e: Exception) {
            Log.e(TAG, "Error al serializar y guardar ejercicios", e)
        }
    }

    fun getCachedExercises(): List<Exercise>? {
        val raw = prefs?.getString(KEY_CACHED_EXERCISES_JSON, null) ?: return null
        if (raw.isBlank()) return null
        return try {
            json.decodeFromString<List<Exercise>>(raw)
        } catch (e: Exception) {
            Log.e(TAG, "Error al deserializar ejercicios de almacenamiento persistente", e)
            null
        }
    }

    fun saveCachedHistory(items: List<TvWorkoutHistoryItem>) {
        try {
            val serialized = json.encodeToString(items)
            prefs?.edit()
                ?.putString(KEY_CACHED_HISTORY_JSON, serialized)
                ?.apply()
        } catch (e: Exception) {
            Log.e(TAG, "Error guardando historial offline en TV", e)
        }
    }

    fun getCachedHistory(): List<TvWorkoutHistoryItem> {
        val raw = prefs?.getString(KEY_CACHED_HISTORY_JSON, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return try {
            json.decodeFromString<List<TvWorkoutHistoryItem>>(raw)
        } catch (e: Exception) {
            Log.e(TAG, "Error leyendo historial offline en TV", e)
            emptyList()
        }
    }

    fun appendLocalHistorySession(session: TvWorkoutHistoryItem) {
        val current = getCachedHistory().toMutableList()
        current.removeAll { it.id == session.id }
        current.add(0, session)
        saveCachedHistory(current.take(200))
    }

    fun deleteLocalHistorySession(sessionId: Int) {
        val filtered = getCachedHistory().filter { it.id != sessionId }
        saveCachedHistory(filtered)
    }

    fun saveLastExerciseLogs(logs: Map<String, TvLastExercisePerformance>) {
        try {
            val serialized = json.encodeToString(logs)
            prefs?.edit()
                ?.putString(KEY_CACHED_LAST_LOGS_JSON, serialized)
                ?.apply()
        } catch (e: Exception) {
            Log.e(TAG, "Error guardando últimos registros de ejercicios offline", e)
        }
    }

    fun getLastExerciseLogs(): Map<String, TvLastExercisePerformance> {
        val raw = prefs?.getString(KEY_CACHED_LAST_LOGS_JSON, null) ?: return emptyMap()
        if (raw.isBlank()) return emptyMap()
        return try {
            json.decodeFromString<Map<String, TvLastExercisePerformance>>(raw)
        } catch (e: Exception) {
            Log.e(TAG, "Error leyendo últimos registros offline", e)
            emptyMap()
        }
    }

    fun updateLocalLastPerformanceFromSets(sets: List<TvCompletedSetPayload>, isoNow: String) {
        if (sets.isEmpty()) return
        val current = getLastExerciseLogs().toMutableMap()
        for (s in sets) {
            if (s.exerciseName.isNotBlank()) {
                current[s.exerciseName] = TvLastExercisePerformance(
                    exercise_id = s.exerciseId,
                    exercise_name = s.exerciseName,
                    last_weight_kg = s.weightKg,
                    last_reps = s.reps,
                    last_rest_seconds = s.restSeconds,
                    completed_at = isoNow
                )
            }
        }
        saveLastExerciseLogs(current)
    }

    fun saveLastConnectedAccount(accountName: String) {
        val trimmed = accountName.trim()
        if (trimmed.isBlank() || trimmed.equals("Atleta", ignoreCase = true) || trimmed.equals("Atleta TV", ignoreCase = true)) {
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

    fun clearAll() {
        prefs?.edit()?.clear()?.apply()
        Log.d(TAG, "Almacenamiento offline de TV reseteado por completo")
    }

    fun getLastSyncTimestamp(): Long {
        return prefs?.getLong(KEY_LAST_SYNC_TIMESTAMP, 0L) ?: 0L
    }

    fun hasOfflineData(): Boolean {
        return !getCachedRoutines().isNullOrEmpty()
    }
}
