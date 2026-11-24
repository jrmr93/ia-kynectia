package com.kynectia.tv.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class TvTrainingRepository(private val context: Context) {
    private val api = TvApiClient.getService()

    private val _cachedWorkouts: MutableStateFlow<List<WorkoutRoutine>>
    val cachedWorkouts: StateFlow<List<WorkoutRoutine>>

    private val _cachedExercises = MutableStateFlow<List<Exercise>>(TvMockDataProvider.mockExercises)
    val cachedExercises: StateFlow<List<Exercise>> = _cachedExercises.asStateFlow()

    init {
        TvOfflineCacheStorage.init(context)
        val persistedRoutines = TvOfflineCacheStorage.getCachedRoutines()
        val initialList = if (!persistedRoutines.isNullOrEmpty()) {
            persistedRoutines
        } else {
            TvMockDataProvider.mockRoutines
        }
        _cachedWorkouts = MutableStateFlow(initialList)
        cachedWorkouts = _cachedWorkouts.asStateFlow()
    }

    companion object {
        private const val TAG = "TvTrainingRepository"
        private const val FAST_NETWORK_TIMEOUT_MS = 2500L

        private val _isOffline = MutableStateFlow(false)
        val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

        fun setOfflineMode(offline: Boolean) {
            _isOffline.value = offline
        }
    }

    fun saveUserCustomRoutines(routines: List<WorkoutRoutine>) {
        if (routines.isEmpty()) return
        val current = _cachedWorkouts.value
        val marked = routines.map { it.copy(is_custom = true) }
        val merged = marked + current.filter { c -> marked.none { m -> m.id == c.id } }
        _cachedWorkouts.value = merged
        TvOfflineCacheStorage.saveCachedRoutines(merged)
        Log.d(TAG, "Sincronizadas ${marked.size} rutinas personalizadas del usuario en TV")
    }

    suspend fun getWorkouts(
        search: String? = null,
        difficultyLevel: String? = null,
        category: String? = null
    ): List<WorkoutRoutine> = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getWorkouts(search = search, difficultyLevel = difficultyLevel, category = category)
            }
            if (response?.success == true && !response.data.isNullOrEmpty()) {
                val customOnly = _cachedWorkouts.value.filter { it.is_custom }
                val combined = customOnly + response.data.filter { b -> customOnly.none { c -> c.id == b.id } }
                _cachedWorkouts.value = combined
                TvOfflineCacheStorage.saveCachedRoutines(combined)
                _isOffline.value = false
            } else if (response == null) {
                _isOffline.value = true
                val persisted = TvOfflineCacheStorage.getCachedRoutines()
                if (!persisted.isNullOrEmpty()) {
                    _cachedWorkouts.value = persisted
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Servidor no alcanzable para getWorkouts (${e.message}), activando modo sin conexión")
            _isOffline.value = true
            val persisted = TvOfflineCacheStorage.getCachedRoutines()
            if (!persisted.isNullOrEmpty()) {
                _cachedWorkouts.value = persisted
            }
        }

        var list = _cachedWorkouts.value
        if (!search.isNullOrBlank()) {
            list = list.filter {
                it.name.contains(search, ignoreCase = true) ||
                        (it.description?.contains(search, ignoreCase = true) == true)
            }
        }
        if (!difficultyLevel.isNullOrBlank() && !difficultyLevel.equals("Todas", ignoreCase = true)) {
            list = list.filter { it.difficulty_level.equals(difficultyLevel, ignoreCase = true) }
        }
        if (!category.isNullOrBlank() && !category.equals("Todas", ignoreCase = true)) {
            if (category.equals("Mis Rutinas", ignoreCase = true)) {
                list = list.filter { it.is_custom }
            } else {
                list = list.filter {
                    it.category.contains(category, ignoreCase = true) ||
                            it.goal.contains(category, ignoreCase = true)
                }
            }
        }
        return@withContext list
    }

    suspend fun getWorkoutDetail(id: Int): WorkoutRoutine? = withContext(Dispatchers.IO) {
        val existing = _cachedWorkouts.value.find { it.id == id }
        if (existing != null && existing.exercises.isNotEmpty()) {
            return@withContext existing
        }

        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getWorkoutById(id)
            }
            if (response?.success == true && response.data != null) {
                val fresh = response.data
                val updated = _cachedWorkouts.value.map { if (it.id == id) fresh else it }
                _cachedWorkouts.value = updated
                TvOfflineCacheStorage.saveCachedRoutines(updated)
                _isOffline.value = false
                return@withContext fresh
            }
        } catch (_: Exception) {
            _isOffline.value = true
        }

        return@withContext existing ?: TvMockDataProvider.mockRoutines.find { it.id == id }
    }
}
