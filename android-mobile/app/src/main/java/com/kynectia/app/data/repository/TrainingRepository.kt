package com.kynectia.app.data.repository

import android.content.Context
import android.util.Log
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.MockDataProvider
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.local.ActiveSessionInfo
import com.kynectia.app.data.local.ActiveSessionManager
import com.kynectia.app.data.local.CustomRoutinesStorage
import com.kynectia.app.data.model.*
import com.kynectia.app.theme.ThemeManager
import com.kynectia.app.utils.VideoThumbnailManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class TrainingRepository(private val context: Context) {
    private val api = ApiClient.getService(context)
    private val sessionManager = SessionManager.getInstance(context)
    private val customStorage = CustomRoutinesStorage(context)

    // Caché en memoria para carga ultrarrápida instantánea (0ms)
    private val cachedWorkouts = MutableStateFlow<List<WorkoutRoutine>>(
        customStorage.getAll() + MockDataProvider.mockRoutines
    )
    val cachedWorkoutsFlow: StateFlow<List<WorkoutRoutine>> = cachedWorkouts.asStateFlow()
    private val cachedExercises = MutableStateFlow<List<Exercise>>(MockDataProvider.mockExercises)
    private val cachedMuscles = MutableStateFlow<List<MuscleGroup>>(MockDataProvider.mockMuscles)

    private val _completedWorkoutsHistory = MutableStateFlow<List<WorkoutSummaryResult>>(emptyList())
    val completedWorkoutsHistory: StateFlow<List<WorkoutSummaryResult>> = _completedWorkoutsHistory.asStateFlow()

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastRoutinesVersion: Long = 0L
    private var lastExercisesVersion: Long = 0L

    companion object {
        private const val TAG = "TrainingRepository"
        private const val FAST_NETWORK_TIMEOUT_MS = 6000L

        // Estado reactivo compartido en toda la aplicación para indicar si está en modo offline / fallback
        private val _isOfflineOrFallback = MutableStateFlow<Boolean>(false)
        val isOfflineOrFallback: StateFlow<Boolean> = _isOfflineOrFallback.asStateFlow()

        // Estado reactivo que indica si la cuenta del usuario fue desactivada en tiempo real
        private val _isUserDeactivated = MutableStateFlow<Boolean>(false)
        val isUserDeactivated: StateFlow<Boolean> = _isUserDeactivated.asStateFlow()

        // Suscripción y permisos configurables del plan en tiempo real
        private val _userSubscription = MutableStateFlow(UserSubscriptionEntitlements())
        val userSubscription: StateFlow<UserSubscriptionEntitlements> = _userSubscription.asStateFlow()

        fun updateUserSubscription(sub: UserSubscriptionEntitlements?) {
            if (sub != null) {
                _userSubscription.value = sub
            }
        }

        fun setOfflineMode(offline: Boolean) {
            _isOfflineOrFallback.value = offline
        }
    }

    init {
        ActiveSessionManager.initialize(context)
        // Si el usuario inició sesión offline con token mock, inicializar en modo offline
        if (sessionManager.authToken?.startsWith("mock_") == true) {
            _isOfflineOrFallback.value = true
        }
        startRealtimeSyncLoop()
    }

    private fun startRealtimeSyncLoop() {
        repositoryScope.launch {
            while (true) {
                try {
                    val user = sessionManager.getUserProfile()
                    val userId = user?.id
                    val res = withTimeoutOrNull(3000L) {
                        api.getSyncStatus(userId = userId)
                    }
                    if (res?.success == true && res.data != null) {
                        val data = res.data
                        _isUserDeactivated.value = !data.isUserActive
                        _isOfflineOrFallback.value = false
                        if (data.subscription != null) {
                            _userSubscription.value = data.subscription
                        }
                        if (sessionManager.isLoggedIn) {
                            ThemeManager.applyRemoteAccountTheme(
                                context = context.applicationContext,
                                uiThemeId = data.uiTheme,
                                themeMode = data.themeMode
                            )
                        }

                        if (data.routinesVersion > 0L) {
                            if (lastRoutinesVersion != 0L && data.routinesVersion > lastRoutinesVersion) {
                                syncFromBackend()
                            }
                            lastRoutinesVersion = data.routinesVersion
                        }
                        if (data.exercisesVersion > 0L) {
                            if (lastExercisesVersion != 0L && data.exercisesVersion > lastExercisesVersion) {
                                syncFromBackend()
                            }
                            lastExercisesVersion = data.exercisesVersion
                        }
                    }
                } catch (_: Exception) {}
                delay(2500)
            }
        }
    }

    suspend fun getWorkouts(search: String? = null, difficultyLevel: String? = null, category: String? = null): List<WorkoutRoutine> = withContext(Dispatchers.IO) {
        // Intento de actualización en red con timeout rápido no bloqueante
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getWorkouts(search = search, difficultyLevel = difficultyLevel, category = category)
            }
            if (response?.success == true && !response.data.isNullOrEmpty()) {
                val custom = customStorage.getAll()
                val backendData = response.data
                // Combinar custom routines primero, luego remotas evitando duplicados
                val combined = custom + backendData.filter { b -> custom.none { c -> c.id == b.id } }
                cachedWorkouts.value = combined
                _isOfflineOrFallback.value = false
            } else if (response == null) {
                _isOfflineOrFallback.value = true
            }
        } catch (e: Exception) {
            Log.d(TAG, "Red no disponible para getWorkouts (${e.message}), usando datos cacheados")
            _isOfflineOrFallback.value = true
        }

        var list = cachedWorkouts.value
        if (!search.isNullOrBlank()) {
            list = list.filter { it.name.contains(search, ignoreCase = true) || (it.description?.contains(search, ignoreCase = true) == true) }
        }
        if (!difficultyLevel.isNullOrBlank()) {
            list = list.filter { it.difficulty_level.equals(difficultyLevel, ignoreCase = true) }
        }
        return@withContext list
    }

    suspend fun getWorkoutDetail(id: Int): WorkoutRoutine? = withContext(Dispatchers.IO) {
        // Primero verificar si es una rutina personalizada guardada por el usuario
        val custom = customStorage.getById(id)
        if (custom != null) {
            return@withContext custom
        }

        // Consultar al backend para rutinas estándar
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getWorkoutById(id)
            }
            if (response?.success == true && response.data != null) {
                val fresh = response.data
                cachedWorkouts.value = cachedWorkouts.value.map { if (it.id == id) fresh else it }
                _isOfflineOrFallback.value = false
                return@withContext fresh
            } else if (response == null) {
                _isOfflineOrFallback.value = true
            }
        } catch (e: Exception) {
            Log.d(TAG, "Red no disponible para getWorkoutDetail ($id): ${e.message}")
            _isOfflineOrFallback.value = true
        }

        val local = cachedWorkouts.value.find { it.id == id }
        return@withContext local ?: MockDataProvider.mockRoutines.find { it.id == id }
    }

    suspend fun getExercises(search: String? = null): List<Exercise> = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getExercises(search = search)
            }
            if (response?.success == true && !response.data.isNullOrEmpty()) {
                cachedExercises.value = response.data
                _isOfflineOrFallback.value = false
                // Capturar en segundo plano miniatura del video para ejercicios sin imagen demostrativa
                response.data
                    .filter { it.demo_image_url.isNullOrBlank() && !it.demo_video_url.isNullOrBlank() }
                    .forEach { ex ->
                        repositoryScope.launch {
                            VideoThumbnailManager.ensureThumbnailFromVideo(
                                context = context,
                                exerciseId = ex.id,
                                demoImageUrl = ex.demo_image_url,
                                demoVideoUrl = ex.demo_video_url
                            )
                        }
                    }
            } else if (response == null) {
                _isOfflineOrFallback.value = true
            }
        } catch (e: Exception) {
            Log.d(TAG, "Red no disponible para getExercises")
            _isOfflineOrFallback.value = true
        }

        var list = cachedExercises.value
        if (!search.isNullOrBlank()) {
            list = list.filter { it.name.contains(search, ignoreCase = true) || it.primary_muscle_name?.contains(search, ignoreCase = true) == true }
        }
        return@withContext list
    }

    suspend fun getMuscles(): List<MuscleGroup> = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getMuscles()
            }
            if (response?.success == true && !response.data.isNullOrEmpty()) {
                cachedMuscles.value = response.data
                _isOfflineOrFallback.value = false
            } else if (response == null) {
                _isOfflineOrFallback.value = true
            }
        } catch (e: Exception) {
            Log.d(TAG, "Red no disponible para getMuscles")
            _isOfflineOrFallback.value = true
        }
        return@withContext cachedMuscles.value
    }

    suspend fun login(email: String, password: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.login(LoginRequest(email, password))
            }
            if (response?.success == true && response.data != null) {
                sessionManager.authToken = response.data.token
                val profile = response.data.user ?: response.data.admin ?: UserProfile(email = email)
                sessionManager.saveUserProfile(profile)
                profile.subscription?.let { _userSubscription.value = it }

                _isOfflineOrFallback.value = false

                // Sincronizar inmediatamente datos reales de PostgreSQL
                syncFromBackend()
                return@withContext true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Backend login falló: ${e.message}")
        }

        if (email.isNotBlank() && password.length >= 6) {
            sessionManager.authToken = "mock_jwt_token_${System.currentTimeMillis()}"
            sessionManager.saveUserProfile(UserProfile(email = email, fullName = "Atleta Kynectia"))
            _isOfflineOrFallback.value = true
            return@withContext true
        }
        return@withContext false
    }

    suspend fun syncFromBackend() = withContext(Dispatchers.IO) {
        try {
            val workouts = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) { api.getWorkouts() }
            if (workouts?.success == true && !workouts.data.isNullOrEmpty()) {
                val custom = customStorage.getAll()
                val backendData = workouts.data
                cachedWorkouts.value = custom + backendData.filter { b -> custom.none { c -> c.id == b.id } }
                _isOfflineOrFallback.value = false
            }
            val exercises = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) { api.getExercises() }
            if (exercises?.success == true && !exercises.data.isNullOrEmpty()) {
                cachedExercises.value = exercises.data
            }
            val muscles = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) { api.getMuscles() }
            if (muscles?.success == true && !muscles.data.isNullOrEmpty()) {
                cachedMuscles.value = muscles.data
            }
        } catch (e: Exception) {
            Log.d(TAG, "Error sincronizando datos reales del backend: ${e.message}")
            _isOfflineOrFallback.value = true
        }
    }

    suspend fun saveCustomWorkout(routine: WorkoutRoutine): WorkoutRoutine = withContext(Dispatchers.IO) {
        val saved = customStorage.save(routine)
        val current = cachedWorkouts.value.filter { it.id != saved.id }
        cachedWorkouts.value = listOf(saved) + current
        return@withContext saved
    }

    suspend fun deleteCustomWorkout(id: Int): Boolean = withContext(Dispatchers.IO) {
        val deleted = customStorage.delete(id)
        if (deleted) {
            cachedWorkouts.value = cachedWorkouts.value.filter { it.id != id }
        }
        return@withContext deleted
    }

    fun getCustomWorkouts(): List<WorkoutRoutine> {
        return customStorage.getAll()
    }

    /**
     * Prueba rápida de conectividad con el servidor backend
     */
    suspend fun checkServerConnection(): Boolean = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(2500L) {
                api.getWorkouts(limit = 1)
            }
            val isOnline = response?.success == true
            _isOfflineOrFallback.value = !isOnline
            if (isOnline) {
                syncFromBackend()
            }
            return@withContext isOnline
        } catch (e: Exception) {
            _isOfflineOrFallback.value = true
            return@withContext false
        }
    }

    fun saveWorkoutResult(result: WorkoutSummaryResult) {
        _completedWorkoutsHistory.value = _completedWorkoutsHistory.value + result
    }

    suspend fun startWorkoutSession(routineId: Int, routineName: String): ActiveSessionInfo = withContext(Dispatchers.IO) {
        ActiveSessionManager.startSession(routineId, routineName)
        try {
            val user = sessionManager.getUserProfile()
            val res = api.startWorkoutSession(
                StartWorkoutSessionRequest(
                    userId = user?.id,
                    routineId = routineId,
                    routineName = routineName,
                    source = "mobile"
                )
            )
            if (res.success && res.data != null) {
                ActiveSessionManager.updateBackendSessionId(res.data.id)
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo sincronizar inicio de sesión con backend: ${e.message}")
        }
        return@withContext ActiveSessionManager.activeSession.value!!
    }

    suspend fun finishWorkoutSession(
        summary: WorkoutSummaryResult,
        sets: List<CompletedSetItemPayload>
    ) = withContext(Dispatchers.IO) {
        _completedWorkoutsHistory.value = _completedWorkoutsHistory.value + summary
        val active = ActiveSessionManager.activeSession.value
        try {
            val user = sessionManager.getUserProfile()
            api.finishWorkoutSession(
                FinishWorkoutSessionRequest(
                    userId = user?.id,
                    sessionId = active?.backendSessionId,
                    routineId = summary.routineId,
                    routineName = summary.routineName,
                    coverImageUrl = summary.coverImageUrl,
                    durationSeconds = summary.totalDurationSeconds,
                    totalSetsCompleted = summary.totalSetsCompleted,
                    totalVolumeKg = summary.totalVolumeKg,
                    source = "mobile",
                    sets = sets
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo guardar la sesión en backend: ${e.message}")
        } finally {
            ActiveSessionManager.clearSession()
        }
    }

    suspend fun deleteWorkoutSession(sessionId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val user = sessionManager.getUserProfile()
            val res = api.deleteWorkoutSession(sessionId = sessionId, userId = user?.id)
            return@withContext res.success
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo eliminar la sesión $sessionId: ${e.message}")
            return@withContext false
        }
    }

    suspend fun cancelWorkoutSession() = withContext(Dispatchers.IO) {
        val active = ActiveSessionManager.activeSession.value
        try {
            val user = sessionManager.getUserProfile()
            api.cancelWorkoutSession(
                CancelWorkoutSessionRequest(
                    userId = user?.id,
                    sessionId = active?.backendSessionId
                )
            )
        } catch (_: Exception) {}
        ActiveSessionManager.clearSession()
    }

    suspend fun getLastExerciseLogs(): Map<String, LastExercisePerformance> = withContext(Dispatchers.IO) {
        try {
            val user = sessionManager.getUserProfile()
            val res = api.getLastExerciseLogs(userId = user?.id)
            if (res.success && res.data != null) {
                return@withContext res.data.associateBy { it.exercise_name }
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudieron obtener últimos rendimientos: ${e.message}")
        }
        return@withContext emptyMap()
    }

    suspend fun getWorkoutHistory(): List<WorkoutHistoryItem> = withContext(Dispatchers.IO) {
        try {
            val user = sessionManager.getUserProfile()
            val res = api.getWorkoutHistory(userId = user?.id, page = 1, limit = 200)
            if (res.success && res.data != null) {
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo obtener historial de entrenamientos: ${e.message}")
        }
        return@withContext emptyList()
    }

    fun getSessionManager(): SessionManager = sessionManager
}
