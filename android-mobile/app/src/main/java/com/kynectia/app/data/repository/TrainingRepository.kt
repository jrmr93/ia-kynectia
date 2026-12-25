package com.kynectia.app.data.repository

import android.content.Context
import android.util.Log
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.KynectiaApiService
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
    private val api: KynectiaApiService
        get() = ApiClient.getService(context)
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
    private var lastBodyProgressVersion: Long = 0L
    private var lastRemindersVersion: Long = 0L
    private var lastNutritionVersion: Long = 0L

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

        // Rol desarrollador y modo global de conexión administrado desde la web admin
        private val _isDeveloperAccount = MutableStateFlow(false)
        val isDeveloperAccount: StateFlow<Boolean> = _isDeveloperAccount.asStateFlow()

        private val _bodyProgressRefreshTrigger = MutableStateFlow(0L)
        val bodyProgressRefreshTrigger: StateFlow<Long> = _bodyProgressRefreshTrigger.asStateFlow()

        fun bumpBodyProgressRefresh() {
            _bodyProgressRefreshTrigger.value = System.currentTimeMillis()
        }

        private val _remindersRefreshTrigger = MutableStateFlow(0L)
        val remindersRefreshTrigger: StateFlow<Long> = _remindersRefreshTrigger.asStateFlow()

        fun bumpRemindersRefresh() {
            _remindersRefreshTrigger.value = System.currentTimeMillis()
        }

        private val _nutritionRefreshTrigger = MutableStateFlow(0L)
        val nutritionRefreshTrigger: StateFlow<Long> = _nutritionRefreshTrigger.asStateFlow()

        fun bumpNutritionRefresh() {
            _nutritionRefreshTrigger.value = System.currentTimeMillis()
        }

        private val _globalAppConnectionMode = MutableStateFlow("internet")
        val globalAppConnectionMode: StateFlow<String> = _globalAppConnectionMode.asStateFlow()

        // Estado de Mis Rutinas (ordenadas) y Rutinas Cíclicas
        private val _myRoutinesState = MutableStateFlow(MyRoutinesResponse())
        val myRoutinesState: StateFlow<MyRoutinesResponse> = _myRoutinesState.asStateFlow()

        fun applyRemoteMyRoutineIds(ids: List<Int>) {
            val current = _myRoutinesState.value
            if (current.routineIds != ids) {
                _myRoutinesState.value = current.copy(routineIds = ids)
            }
        }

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
        _isDeveloperAccount.value = sessionManager.isDeveloper
        // Si el usuario inició sesión offline con token mock, inicializar en modo offline
        if (sessionManager.authToken?.startsWith("mock_") == true) {
            _isOfflineOrFallback.value = true
        }
        startRealtimeSyncLoop()
        repositoryScope.launch { refreshMyRoutines() }
    }

    private fun startRealtimeSyncLoop() {
        repositoryScope.launch {
            while (true) {
                if (!sessionManager.isLoggedIn) {
                    delay(1500)
                    continue
                }
                try {
                    val user = sessionManager.getUserProfile()
                    val userId = user.id.takeIf { it > 0 }
                    if (userId == null) {
                        delay(1500)
                        continue
                    }
                    val res = withTimeoutOrNull(4500L) {
                        api.getSyncStatus(userId = userId)
                    }
                    if (!sessionManager.isLoggedIn) {
                        delay(1500)
                        continue
                    }
                    if (res?.success == true && res.data != null) {
                        val data = res.data
                        _isUserDeactivated.value = !data.isUserActive
                        _isOfflineOrFallback.value = false
                        val isDev = data.isDeveloper || data.userType.equals("desarrollador", ignoreCase = true)
                        _isDeveloperAccount.value = isDev
                        if (sessionManager.isDeveloper != isDev) {
                            sessionManager.isDeveloper = isDev
                        }
                        val remoteConnMode = if (data.appConnectionMode.equals("lan", ignoreCase = true)) "lan" else "internet"
                        _globalAppConnectionMode.value = remoteConnMode
                        // Para usuarios estándar (no desarrolladores), aplicar automáticamente la conexión configurada en Web Admin
                        if (!isDev) {
                            val desiredInternet = remoteConnMode == "internet"
                            if (sessionManager.isInternetMode != desiredInternet) {
                                sessionManager.isInternetMode = desiredInternet
                            }
                        }
                        if (data.subscription != null) {
                            _userSubscription.value = data.subscription
                        }
                        if (sessionManager.isLoggedIn) {
                            ThemeManager.applyRemoteAccountTheme(
                                context = context.applicationContext,
                                uiThemeId = data.uiTheme,
                                themeMode = data.themeMode
                            )
                            val curMy = _myRoutinesState.value
                            val myIdsChanged = data.myRoutineIds != null && data.myRoutineIds != curMy.routineIds
                            if (myIdsChanged) {
                                _myRoutinesState.value = curMy.copy(routineIds = data.myRoutineIds!!)
                            }
                            if (myIdsChanged ||
                                curMy.cyclicRoutinesEnabled != data.cyclicRoutinesEnabled ||
                                curMy.lastCompletedRoutineId != data.lastCompletedRoutineId
                            ) {
                                refreshMyRoutines()
                            }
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
                        if (sessionManager.isLoggedIn) {
                            com.kynectia.app.bluetooth.OkokScaleBleManager.applyRemotePairedScale(
                                context = context.applicationContext,
                                macAddress = data.pairedScaleMac,
                                name = data.pairedScaleName
                            )
                            if (data.bodyProgressVersion > 0L) {
                                if (lastBodyProgressVersion != 0L && data.bodyProgressVersion > lastBodyProgressVersion) {
                                    bumpBodyProgressRefresh()
                                }
                                lastBodyProgressVersion = data.bodyProgressVersion
                            }
                            if (data.remindersVersion > 0L) {
                                if (lastRemindersVersion != 0L && data.remindersVersion > lastRemindersVersion) {
                                    bumpRemindersRefresh()
                                    val uid = sessionManager.getUserProfile().id
                                    if (uid > 0) {
                                        try {
                                            val remRes = api.getReminders(uid)
                                            val items = remRes.data?.items
                                            if (remRes.success && items != null) {
                                                com.kynectia.app.reminders.ReminderAlarmScheduler.saveAndRescheduleAll(
                                                    context.applicationContext,
                                                    items
                                                )
                                            }
                                        } catch (_: Exception) {}
                                    }
                                }
                                lastRemindersVersion = data.remindersVersion
                            }
                            if (data.nutritionVersion > 0L) {
                                if (lastNutritionVersion != 0L && data.nutritionVersion > lastNutritionVersion) {
                                    bumpNutritionRefresh()
                                }
                                lastNutritionVersion = data.nutritionVersion
                            }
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
        // Primero verificar si es una rutina personalizada guardada localmente
        val custom = customStorage.getById(id)
        if (custom != null) {
            return@withContext custom
        }

        // Verificar si es una copia privada de "Mis Rutinas" devuelta por el backend
        _myRoutinesState.value.myRoutines.find { it.id == id }?.let {
            if (it.exercises.isNotEmpty()) return@withContext it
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

    suspend fun fetchGoogleConfig(): GoogleConfigData? = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getGoogleConfig()
            }
            if (response?.success == true) return@withContext response.data
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo obtener configuración de Google Sign-In: ${e.message}")
        }
        return@withContext null
    }

    suspend fun loginWithGoogle(idToken: String): Result<UserProfile> = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(12_000L) {
                api.loginWithGoogle(GoogleLoginRequest(idToken))
            }
            if (response?.success == true && response.data != null) {
                sessionManager.authToken = response.data.token
                val profile = response.data.user ?: return@withContext Result.failure(
                    IllegalStateException("Respuesta sin perfil de usuario.")
                )
                sessionManager.saveUserProfile(profile)
                val isDev = profile.isDeveloper || profile.userType.equals("desarrollador", ignoreCase = true)
                sessionManager.isDeveloper = isDev
                _isDeveloperAccount.value = isDev
                if (!isDev) {
                    com.kynectia.app.music.MusicControlManager.clearSessionMediaState(context)
                }
                profile.subscription?.let { _userSubscription.value = it }
                _isOfflineOrFallback.value = false

                syncFromBackend()
                refreshMyRoutines()
                return@withContext Result.success(profile)
            }
            return@withContext Result.failure(
                IllegalStateException(response?.message ?: "No se pudo validar tu cuenta de Google con el servidor.")
            )
        } catch (e: retrofit2.HttpException) {
            val rawErr = try { e.response()?.errorBody()?.string() } catch (_: Exception) { null }
            val msg = rawErr?.let {
                Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.getOrNull(1)
            } ?: "Error del servidor (${e.code()}) al iniciar sesión con Google."
            return@withContext Result.failure(IllegalStateException(msg))
        } catch (e: Exception) {
            return@withContext Result.failure(
                IllegalStateException("Sin conexión con el servidor Kynectia: ${e.message ?: "error de red"}")
            )
        }
    }

    suspend fun saveOnboarding(request: OnboardingRequest): Result<UserProfile> = withContext(Dispatchers.IO) {
        try {
            val response = withTimeoutOrNull(12_000L) {
                api.saveOnboarding(request)
            }
            if (response?.success == true && response.data != null) {
                val updated = response.data
                sessionManager.saveUserProfile(updated)
                val isDev = updated.isDeveloper || updated.userType.equals("desarrollador", ignoreCase = true)
                sessionManager.isDeveloper = isDev
                _isDeveloperAccount.value = isDev
                updated.subscription?.let { _userSubscription.value = it }
                return@withContext Result.success(updated)
            }
            return@withContext Result.failure(
                IllegalStateException(response?.message ?: "No se pudo guardar tu perfil físico.")
            )
        } catch (e: retrofit2.HttpException) {
            val rawErr = try { e.response()?.errorBody()?.string() } catch (_: Exception) { null }
            val msg = rawErr?.let {
                Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.getOrNull(1)
            } ?: "Error del servidor (${e.code()}) al guardar el perfil."
            return@withContext Result.failure(IllegalStateException(msg))
        } catch (e: Exception) {
            return@withContext Result.failure(
                IllegalStateException("Error de red al guardar tu perfil físico: ${e.message ?: "sin conexión"}")
            )
        }
    }

    suspend fun logoutMobileAndTv(context: Context) = withContext(Dispatchers.IO) {
        try {
            withTimeoutOrNull(4_000L) {
                api.mobileLogout()
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo notificar mobile-logout al backend: ${e.message}")
        }
        try {
            com.kynectia.app.data.tv.TvCastManager.disconnect(context.applicationContext)
        } catch (_: Exception) {}
        ActiveSessionManager.clearSession()
        sessionManager.clearSession()
        lastRoutinesVersion = 0L
        lastExercisesVersion = 0L
        lastBodyProgressVersion = 0L
        _isDeveloperAccount.value = false
        _isUserDeactivated.value = false
        com.kynectia.app.music.MusicControlManager.clearSessionMediaState(context)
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
                val isDev = profile.isDeveloper || profile.userType.equals("desarrollador", ignoreCase = true)
                sessionManager.isDeveloper = isDev
                _isDeveloperAccount.value = isDev
                if (!isDev) {
                    com.kynectia.app.music.MusicControlManager.clearSessionMediaState(context)
                }
                profile.subscription?.let { _userSubscription.value = it }

                _isOfflineOrFallback.value = false

                // Sincronizar inmediatamente datos reales de PostgreSQL
                syncFromBackend()
                refreshMyRoutines()
                return@withContext true
            }
        } catch (e: retrofit2.HttpException) {
            Log.w(TAG, "Backend rechazó login (${e.code()}): ${e.message}")
            return@withContext false
        } catch (e: Exception) {
            Log.w(TAG, "Backend login falló: ${e.message}")
        }

        if (email.isNotBlank() && password.length >= 6) {
            sessionManager.authToken = "mock_jwt_token_${System.currentTimeMillis()}"
            sessionManager.saveUserProfile(UserProfile(email = email, fullName = "Atleta Kynectia", onboardingCompleted = true))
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

    suspend fun syncActiveSessionFromBackend(): ActiveSessionInfo? = withContext(Dispatchers.IO) {
        try {
            val user = sessionManager.getUserProfile()
            val res = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getActiveWorkoutSession(userId = user?.id)
            }
            if (res?.success == true && res.data != null) {
                com.kynectia.app.data.tv.TvCastManager.handleRemoteActiveSession(
                    res.data.session,
                    context.applicationContext
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo sincronizar sesión activa desde backend: ${e.message}")
        }
        return@withContext ActiveSessionManager.activeSession.value
    }

    suspend fun startWorkoutSession(routineId: Int, routineName: String): ActiveSessionInfo = withContext(Dispatchers.IO) {
        ActiveSessionManager.startSession(routineId, routineName, source = "mobile")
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
            refreshMyRoutines()
        }
    }

    suspend fun refreshMyRoutines(): MyRoutinesResponse = withContext(Dispatchers.IO) {
        try {
            val userId = sessionManager.getUserProfile().id.takeIf { it > 0 } ?: return@withContext _myRoutinesState.value
            val res = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) { api.getMyRoutines(userId = userId) }
            if (res?.success == true && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error consultando Mis Rutinas: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun addRoutineToMyRoutines(routineId: Int): MyRoutinesResponse = withContext(Dispatchers.IO) {
        try {
            val userId = sessionManager.getUserProfile().id.takeIf { it > 0 } ?: 1
            val res = api.addMyRoutine(AddMyRoutineRequest(userId = userId, routineId = routineId))
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error agregando rutina $routineId a Mis Rutinas: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun removeRoutineFromMyRoutines(routineId: Int): MyRoutinesResponse = withContext(Dispatchers.IO) {
        try {
            val userId = sessionManager.getUserProfile().id.takeIf { it > 0 } ?: 1
            val res = api.removeMyRoutine(routineId = routineId, userId = userId)
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error quitando rutina $routineId de Mis Rutinas: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun updateMyRoutineExercises(
        routineId: Int,
        name: String?,
        exercises: List<UpdateMyRoutineExerciseItem>
    ): WorkoutRoutine? = withContext(Dispatchers.IO) {
        try {
            val userId = sessionManager.getUserProfile().id.takeIf { it > 0 } ?: 1
            val res = api.updateMyRoutineExercises(
                routineId = routineId,
                body = UpdateMyRoutineExercisesRequest(
                    userId = userId,
                    name = name,
                    exercises = exercises
                )
            )
            if (res.success && res.data != null) {
                res.data.myRoutines?.let { _myRoutinesState.value = it }
                return@withContext res.data.routine
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error actualizando ejercicios de Mis Rutinas ($routineId): ${e.message}")
        }
        return@withContext null
    }

    suspend fun moveMyRoutine(routineId: Int, delta: Int): MyRoutinesResponse = withContext(Dispatchers.IO) {
        val currentIds = _myRoutinesState.value.routineIds.toMutableList()
        val idx = currentIds.indexOf(routineId)
        val targetIdx = idx + delta
        if (idx < 0 || targetIdx !in currentIds.indices) return@withContext _myRoutinesState.value
        val item = currentIds.removeAt(idx)
        currentIds.add(targetIdx, item)
        // Actualización optimista instantánea
        _myRoutinesState.value = _myRoutinesState.value.copy(routineIds = currentIds)
        try {
            val userId = sessionManager.getUserProfile().id.takeIf { it > 0 } ?: 1
            val res = api.reorderMyRoutines(ReorderMyRoutinesRequest(userId = userId, routineIds = currentIds))
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error reordenando Mis Rutinas: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun setCyclicRoutinesEnabled(enabled: Boolean): MyRoutinesResponse = withContext(Dispatchers.IO) {
        _myRoutinesState.value = _myRoutinesState.value.copy(cyclicRoutinesEnabled = enabled)
        try {
            val userId = sessionManager.getUserProfile().id.takeIf { it > 0 } ?: 1
            val res = api.setCyclicRoutinesSetting(CyclicRoutinesSettingRequest(userId = userId, enabled = enabled))
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error guardando rutinas cíclicas: ${e.message}")
        }
        return@withContext _myRoutinesState.value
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
