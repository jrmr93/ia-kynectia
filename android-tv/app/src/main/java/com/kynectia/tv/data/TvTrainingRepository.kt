package com.kynectia.tv.data

import android.content.Context
import android.util.Log
import com.kynectia.tv.utils.TvVideoThumbnailManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class TvTrainingRepository(private val context: Context) {
    private val api: TvApiService
        get() = TvApiClient.getService()

    private val _cachedWorkouts: MutableStateFlow<List<WorkoutRoutine>>
    val cachedWorkouts: StateFlow<List<WorkoutRoutine>>

    private val _cachedExercises: MutableStateFlow<List<Exercise>>
    val cachedExercises: StateFlow<List<Exercise>>

    init {
        TvOfflineCacheStorage.init(context)
        TvLocalMediaCache.init(context)
        val persistedRoutines = TvOfflineCacheStorage.getCachedRoutines() ?: emptyList()
        _cachedWorkouts = MutableStateFlow(persistedRoutines)
        cachedWorkouts = _cachedWorkouts.asStateFlow()

        val persistedExercises = TvOfflineCacheStorage.getCachedExercises() ?: emptyList()
        _cachedExercises = MutableStateFlow(persistedExercises)
        cachedExercises = _cachedExercises.asStateFlow()
    }

    companion object {
        private const val TAG = "TvTrainingRepository"
        private const val FAST_NETWORK_TIMEOUT_MS = 2500L

        private val _isOffline = MutableStateFlow(false)
        val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

        /**
         * Cuando es true (Modo Local puro sin teléfono ni servidor), NINGÚN método
         * intenta acceder a la red ni a la base de datos: todo se lee y guarda localmente en la TV.
         */
        private val _isLocalOnlyMode = MutableStateFlow(false)
        val isLocalOnlyMode: StateFlow<Boolean> = _isLocalOnlyMode.asStateFlow()

        private val _userSubscription = MutableStateFlow(TvUserSubscriptionEntitlements())
        val userSubscription: StateFlow<TvUserSubscriptionEntitlements> = _userSubscription.asStateFlow()

        private val _isDeveloperAccount = MutableStateFlow(false)
        val isDeveloperAccount: StateFlow<Boolean> = _isDeveloperAccount.asStateFlow()

        private val _globalAppConnectionMode = MutableStateFlow("internet")
        val globalAppConnectionMode: StateFlow<String> = _globalAppConnectionMode.asStateFlow()

        private val _userAvatarUrl = MutableStateFlow<String?>(null)
        val userAvatarUrl: StateFlow<String?> = _userAvatarUrl.asStateFlow()

        private val _forceRemoteSignOut = MutableStateFlow(false)
        val forceRemoteSignOut: StateFlow<Boolean> = _forceRemoteSignOut.asStateFlow()

        private val _homeSuggestionTrigger = MutableStateFlow(0)
        val homeSuggestionTrigger: StateFlow<Int> = _homeSuggestionTrigger.asStateFlow()

        fun triggerHomeSuggestionRefresh() {
            _homeSuggestionTrigger.value += 1
        }

        fun consumeForceRemoteSignOut() {
            _forceRemoteSignOut.value = false
        }

        fun resetDeveloperFlag() {
            _isDeveloperAccount.value = false
            TvSessionStorage.saveAthleteIsDeveloper(false)
        }

        fun hydrateCachedAvatar() {
            if (_userAvatarUrl.value.isNullOrBlank()) {
                _userAvatarUrl.value = TvSessionStorage.getAthleteAvatarUrl()
            }
            if (!_isDeveloperAccount.value && TvSessionStorage.getAthleteIsDeveloper()) {
                _isDeveloperAccount.value = true
            }
        }

        fun applyRemoteAccountMeta(isDeveloper: Boolean, avatarUrl: String?) {
            _isDeveloperAccount.value = isDeveloper
            TvSessionStorage.saveAthleteIsDeveloper(isDeveloper)
            val cleanAvatar = avatarUrl?.takeIf { it.isNotBlank() }
            if (_userAvatarUrl.value != cleanAvatar) {
                _userAvatarUrl.value = cleanAvatar
            }
            TvSessionStorage.saveAthleteAvatarUrl(cleanAvatar)
        }

        fun clearUserAvatar() {
            _userAvatarUrl.value = null
            TvSessionStorage.saveAthleteAvatarUrl(null)
        }

        private val _myRoutinesState = MutableStateFlow(TvMyRoutinesResponse())
        val myRoutinesState: StateFlow<TvMyRoutinesResponse> = _myRoutinesState.asStateFlow()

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

        fun applyRemoteMyRoutines(data: TvMyRoutinesResponse) {
            _myRoutinesState.value = data
        }

        fun applyRemoteMyRoutineIds(ids: List<Int>) {
            val current = _myRoutinesState.value
            if (current.routineIds != ids) {
                _myRoutinesState.value = current.copy(routineIds = ids)
            }
        }

        fun updateUserSubscription(sub: TvUserSubscriptionEntitlements?) {
            if (sub != null) {
                _userSubscription.value = sub
            }
        }

        fun setOfflineMode(offline: Boolean) {
            _isOffline.value = offline
        }

        fun setLocalOnlyMode(localOnly: Boolean) {
            _isLocalOnlyMode.value = localOnly
            if (localOnly) {
                _isOffline.value = true
            }
        }
    }

    fun setUserCustomRoutines(routines: List<WorkoutRoutine>) {
        val marked = routines.map { it.copy(is_custom = true) }
        val backendOnly = _cachedWorkouts.value.filter { !it.is_custom }
        val combined = marked + backendOnly.filter { b -> marked.none { m -> m.id == b.id } }
        _cachedWorkouts.value = combined
        TvOfflineCacheStorage.saveCachedRoutines(combined)
        Log.d(TAG, "Sincronizadas ${marked.size} rutinas personalizadas del usuario en TV")
    }

    fun clearUserCustomRoutines() {
        val backendOnly = _cachedWorkouts.value.filter { !it.is_custom }
        _cachedWorkouts.value = backendOnly
        TvOfflineCacheStorage.saveCachedRoutines(backendOnly)
        Log.d(TAG, "Limpiadas rutinas personalizadas del usuario anterior en TV")
    }

    /**
     * Sincroniza y guarda en la TV la instantánea completa más reciente (rutinas, ejercicios,
     * videos, imágenes, historial y últimos pesos/reps) cada vez que se vincula un teléfono
     * o se actualiza el catálogo en tiempo real.
     */
    suspend fun syncFullOfflineSnapshot(
        athleteId: Int? = null,
        userCustomRoutines: List<WorkoutRoutine>? = null
    ) = withContext(Dispatchers.IO) {
        if (_isLocalOnlyMode.value) return@withContext

        try {
            // 1. Descargar rutinas universales más recientes
            val workoutsRes = withTimeoutOrNull(5000L) { api.getWorkouts(limit = 100) }
            val backendRoutinesRaw = if (workoutsRes?.success == true && workoutsRes.data != null) {
                _isOffline.value = false
                workoutsRes.data
            } else {
                _cachedWorkouts.value.filter { !it.is_custom }
            }

            // Asegurar que cada rutina guarde su lista completa de ejercicios (incluyendo demo_video_url)
            val fullBackendRoutines = backendRoutinesRaw.map { routine ->
                if (routine.exercises.isEmpty()) {
                    try {
                        val detailRes = withTimeoutOrNull(3000L) { api.getWorkoutById(routine.id) }
                        if (detailRes?.success == true && detailRes.data != null) detailRes.data else routine
                    } catch (_: Exception) {
                        routine
                    }
                } else {
                    routine
                }
            }

            // 2. Incorporar rutinas personalizadas del teléfono vinculado (reemplazando las anteriores si llegaron)
            val customRoutines = if (userCustomRoutines != null) {
                userCustomRoutines.map { it.copy(is_custom = true) }
            } else {
                _cachedWorkouts.value.filter { it.is_custom }
            }

            val combinedRoutines = customRoutines + fullBackendRoutines.filter { b ->
                customRoutines.none { c -> c.id == b.id }
            }

            if (combinedRoutines.isNotEmpty() || workoutsRes?.success == true) {
                _cachedWorkouts.value = combinedRoutines
                TvOfflineCacheStorage.saveCachedRoutines(combinedRoutines)
            }

            // 3. Descargar catálogo completo de ejercicios
            val exRes = withTimeoutOrNull(5000L) { api.getExercises(limit = 200) }
            val exercises = if (exRes?.success == true && exRes.data != null) {
                _cachedExercises.value = exRes.data
                TvOfflineCacheStorage.saveCachedExercises(exRes.data)
                exRes.data
            } else {
                _cachedExercises.value
            }

            // 4. Subir primero cualquier entrenamiento offline pendiente (id < 0) a PostgreSQL
            // para que tanto la TV como la app móvil compartan siempre los datos del último entrenamiento
            syncPendingOfflineSessions(athleteId)

            // Sincronizar últimos pesos/reps y el historial del usuario vinculado para tener progreso local
            try {
                val logsRes = withTimeoutOrNull(4000L) { api.getLastExerciseLogs(userId = athleteId) }
                if (logsRes?.success == true && logsRes.data != null) {
                    TvOfflineCacheStorage.saveLastExerciseLogs(logsRes.data.associateBy { it.exercise_name })
                }
            } catch (_: Exception) {}

            try {
                val histRes = withTimeoutOrNull(4000L) { api.getWorkoutHistory(userId = athleteId, limit = 200) }
                if (histRes?.success == true && histRes.data != null) {
                    TvOfflineCacheStorage.saveCachedHistory(histRes.data)
                }
            } catch (_: Exception) {}

            // 5. Descargar localmente todos los videos e imágenes y purgar obsoletos
            TvLocalMediaCache.syncAllMedia(combinedRoutines, exercises)

            // 6. Si algún ejercicio tiene video asignado pero no imagen demostrativa,
            // capturar un fotograma del video, guardarlo en el servidor y actualizar la caché local
            val capturedMap = mutableMapOf<Int, String>()
            val pendingTargets = LinkedHashMap<Int, String>()
            combinedRoutines.forEach { r ->
                r.exercises.forEach { ex ->
                    if (ex.demo_image_url.isNullOrBlank() && !ex.demo_video_url.isNullOrBlank()) {
                        pendingTargets[ex.exercise_id] = ex.demo_video_url
                    }
                }
            }
            exercises.forEach { ex ->
                if (ex.demo_image_url.isNullOrBlank() && !ex.demo_video_url.isNullOrBlank()) {
                    pendingTargets[ex.id] = ex.demo_video_url
                }
            }
            for ((exId, videoUrl) in pendingTargets) {
                val captured = TvVideoThumbnailManager.ensureThumbnailFromVideo(
                    context = context,
                    exerciseId = exId,
                    demoImageUrl = null,
                    demoVideoUrl = videoUrl
                )
                if (!captured.isNullOrBlank()) {
                    capturedMap[exId] = captured
                }
            }

            if (capturedMap.isNotEmpty()) {
                val updatedRoutines = combinedRoutines.map { r ->
                    r.copy(
                        exercises = r.exercises.map { ex ->
                            val newImg = capturedMap[ex.exercise_id]
                            if (ex.demo_image_url.isNullOrBlank() && !newImg.isNullOrBlank()) {
                                ex.copy(demo_image_url = newImg)
                            } else ex
                        }
                    )
                }
                val updatedExercises = exercises.map { ex ->
                    val newImg = capturedMap[ex.id]
                    if (ex.demo_image_url.isNullOrBlank() && !newImg.isNullOrBlank()) {
                        ex.copy(demo_image_url = newImg)
                    } else ex
                }
                _cachedWorkouts.value = updatedRoutines
                _cachedExercises.value = updatedExercises
                TvOfflineCacheStorage.saveCachedRoutines(updatedRoutines)
                TvOfflineCacheStorage.saveCachedExercises(updatedExercises)
            }

            Log.i(
                TAG,
                "Instantánea offline sincronizada: ${combinedRoutines.size} rutinas, ${exercises.size} ejercicios, ${TvLocalMediaCache.getLocalMediaCount()} archivos multimedia locales."
            )
        } catch (e: Exception) {
            Log.w(TAG, "Sincronización offline parcial o interrumpida: ${e.message}")
        }
    }

    suspend fun getWorkouts(
        search: String? = null,
        difficultyLevel: String? = null,
        category: String? = null,
        localOnly: Boolean = _isLocalOnlyMode.value
    ): List<WorkoutRoutine> = withContext(Dispatchers.IO) {
        if (localOnly) {
            val persisted = TvOfflineCacheStorage.getCachedRoutines() ?: emptyList()
            _cachedWorkouts.value = persisted
        } else {
            try {
                val apiCategory = if (category.equals("Mis Rutinas", ignoreCase = true)) null else category
                val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                    api.getWorkouts(search = search, difficultyLevel = difficultyLevel, category = apiCategory)
                }
                if (response?.success == true && response.data != null) {
                    val customOnly = _cachedWorkouts.value.filter { it.is_custom }
                    val combined = customOnly + response.data.filter { b -> customOnly.none { c -> c.id == b.id } }
                    _cachedWorkouts.value = combined
                    // Solo sobreescribir el almacenamiento completo si no había filtro activo
                    if (search.isNullOrBlank() && difficultyLevel.isNullOrBlank() && category.isNullOrBlank()) {
                        TvOfflineCacheStorage.saveCachedRoutines(combined)
                    }
                    _isOffline.value = false
                } else if (response == null) {
                    _isOffline.value = true
                    val persisted = TvOfflineCacheStorage.getCachedRoutines()
                    if (persisted != null) {
                        _cachedWorkouts.value = persisted
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Servidor no alcanzable para getWorkouts (${e.message}), usando almacenamiento local")
                _isOffline.value = true
                val persisted = TvOfflineCacheStorage.getCachedRoutines()
                if (persisted != null) {
                    _cachedWorkouts.value = persisted
                }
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
                val myState = _myRoutinesState.value
                val myIds = myState.routineIds
                val byId = (list + myState.myRoutines).associateBy { it.id }
                val orderedSaved = myIds.mapNotNull { byId[it] }
                val localCustom = list.filter { it.is_custom && it.owner_user_id == null && !myIds.contains(it.id) }
                list = orderedSaved + localCustom
            } else {
                list = list.filter {
                    it.category.contains(category, ignoreCase = true) ||
                            it.goal.contains(category, ignoreCase = true)
                }
            }
        }
        return@withContext list
    }

    suspend fun refreshSyncAccountMeta(userId: Int?, sessionId: String? = null) = withContext(Dispatchers.IO) {
        if (_isLocalOnlyMode.value) return@withContext
        try {
            val res = withTimeoutOrNull(4500L) {
                api.getSyncStatus(userId = userId, sessionId = sessionId)
            }
            if (res?.success == true && res.data != null) {
                val data = res.data
                val isDev = data.isDeveloper || data.userType.equals("desarrollador", ignoreCase = true)
                if (data.checkedUserId != null) {
                    applyRemoteAccountMeta(isDeveloper = isDev, avatarUrl = data.avatarUrl)
                } else {
                    _isDeveloperAccount.value = isDev
                }
                val remoteMode = if (data.appConnectionMode.equals("lan", ignoreCase = true)) "lan" else "internet"
                _globalAppConnectionMode.value = remoteMode
                // Para usuarios estándar (no desarrolladores), aplicar automáticamente la conexión configurada en Web Admin
                if (!isDev) {
                    val desiredInternet = remoteMode == "internet"
                    if (TvApiClient.isInternetMode.value != desiredInternet) {
                        TvApiClient.setInternetMode(context, desiredInternet)
                    }
                }
                if (data.subscription != null) {
                    _userSubscription.value = data.subscription
                }
                // Si el usuario cerró sesión en la app móvil (incluso con la TV apagada), cerrar sesión aquí.
                if (TvSessionStorage.isAccountLinked() &&
                    data.checkedUserId != null &&
                    !data.mobileSessionActive
                ) {
                    _forceRemoteSignOut.value = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo consultar sync/status en TV: ${e.message}")
        }
    }

    suspend fun refreshMyRoutines(userId: Int?): TvMyRoutinesResponse = withContext(Dispatchers.IO) {
        if (_isLocalOnlyMode.value) return@withContext _myRoutinesState.value
        val uid = userId?.takeIf { it > 0 } ?: TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId?.takeIf { it > 0 } ?: 1
        try {
            val res = withTimeoutOrNull(4500L) { api.getMyRoutines(userId = uid) }
            if (res?.success == true && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error consultando Mis Rutinas en TV: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun addRoutineToMyRoutines(userId: Int?, routineId: Int): TvMyRoutinesResponse = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it > 0 } ?: TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId?.takeIf { it > 0 } ?: 1
        try {
            val res = api.addMyRoutine(TvAddMyRoutineRequest(userId = uid, routineId = routineId))
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error agregando rutina $routineId a Mis Rutinas TV: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun removeRoutineFromMyRoutines(userId: Int?, routineId: Int): TvMyRoutinesResponse = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it > 0 } ?: TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId?.takeIf { it > 0 } ?: 1
        try {
            val res = api.removeMyRoutine(routineId = routineId, userId = uid)
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error quitando rutina $routineId de Mis Rutinas TV: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun updateMyRoutineExercises(
        userId: Int?,
        routineId: Int,
        name: String?,
        exercises: List<TvUpdateMyRoutineExerciseItem>
    ): WorkoutRoutine? = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it > 0 } ?: TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId?.takeIf { it > 0 } ?: 1
        try {
            val res = api.updateMyRoutineExercises(
                routineId = routineId,
                body = TvUpdateMyRoutineExercisesRequest(
                    userId = uid,
                    name = name,
                    exercises = exercises
                )
            )
            if (res.success && res.data != null) {
                res.data.myRoutines?.let { _myRoutinesState.value = it }
                return@withContext res.data.routine
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error actualizando ejercicios en Mis Rutinas TV ($routineId): ${e.message}")
        }
        return@withContext null
    }

    suspend fun moveMyRoutine(userId: Int?, routineId: Int, delta: Int): TvMyRoutinesResponse = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it > 0 } ?: TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId?.takeIf { it > 0 } ?: 1
        val currentIds = _myRoutinesState.value.routineIds.toMutableList()
        val idx = currentIds.indexOf(routineId)
        val targetIdx = idx + delta
        if (idx < 0 || targetIdx !in currentIds.indices) return@withContext _myRoutinesState.value
        val moved = currentIds.removeAt(idx)
        currentIds.add(targetIdx, moved)
        _myRoutinesState.value = _myRoutinesState.value.copy(routineIds = currentIds)
        try {
            val res = api.reorderMyRoutines(TvReorderMyRoutinesRequest(userId = uid, routineIds = currentIds))
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error reordenando Mis Rutinas TV: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun setCyclicRoutinesEnabled(userId: Int?, enabled: Boolean): TvMyRoutinesResponse = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it > 0 } ?: TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId?.takeIf { it > 0 } ?: 1
        _myRoutinesState.value = _myRoutinesState.value.copy(cyclicRoutinesEnabled = enabled)
        try {
            val res = api.setCyclicRoutinesSetting(TvCyclicRoutinesSettingRequest(userId = uid, enabled = enabled))
            if (res.success && res.data != null) {
                _myRoutinesState.value = res.data
                return@withContext res.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error actualizando rutinas cíclicas TV: ${e.message}")
        }
        return@withContext _myRoutinesState.value
    }

    suspend fun getExercises(localOnly: Boolean = _isLocalOnlyMode.value): List<Exercise> = withContext(Dispatchers.IO) {
        if (localOnly) {
            val persisted = TvOfflineCacheStorage.getCachedExercises() ?: emptyList()
            _cachedExercises.value = persisted
            return@withContext persisted
        }

        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getExercises()
            }
            if (response?.success == true && response.data != null) {
                _cachedExercises.value = response.data
                TvOfflineCacheStorage.saveCachedExercises(response.data)
                _isOffline.value = false
                return@withContext response.data
            }
        } catch (e: Exception) {
            Log.d(TAG, "Servidor no alcanzable para getExercises (${e.message})")
        }
        return@withContext _cachedExercises.value
    }

    suspend fun getWorkoutDetail(id: Int, localOnly: Boolean = _isLocalOnlyMode.value): WorkoutRoutine? = withContext(Dispatchers.IO) {
        _myRoutinesState.value.myRoutines.find { it.id == id }?.let {
            if (it.exercises.isNotEmpty()) return@withContext it
        }
        val existing = _cachedWorkouts.value.find { it.id == id }
        if (localOnly || (existing != null && existing.exercises.isNotEmpty())) {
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

        return@withContext existing
    }

    suspend fun getLastExerciseLogs(
        userId: Int? = null,
        localOnly: Boolean = _isLocalOnlyMode.value
    ): Map<String, TvLastExercisePerformance> = withContext(Dispatchers.IO) {
        if (!localOnly) {
            try {
                val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                    api.getLastExerciseLogs(userId = userId)
                }
                if (response?.success == true && response.data != null) {
                    val map = response.data.associateBy { it.exercise_name }
                    TvOfflineCacheStorage.saveLastExerciseLogs(map)
                    return@withContext map
                }
            } catch (_: Exception) {}
        }
        return@withContext TvOfflineCacheStorage.getLastExerciseLogs()
    }

    /**
     * Sube a PostgreSQL cualquier entrenamiento completado en la TV sin conexión (`id < 0`)
     * para que el último progreso de pesos, repeticiones y descansos quede disponible también en el móvil.
     */
    suspend fun syncPendingOfflineSessions(athleteId: Int? = null) = withContext(Dispatchers.IO) {
        if (_isLocalOnlyMode.value) return@withContext
        val pending = TvOfflineCacheStorage.getCachedHistory().filter { it.id < 0 }
        if (pending.isEmpty()) return@withContext

        for (item in pending) {
            try {
                val targetUserId = athleteId ?: item.user_id.takeIf { it > 0 } ?: continue
                val flatSets = if (item.sets.isNotEmpty()) {
                    item.sets
                } else {
                    item.exercises.flatMap { it.sets }
                }
                val payloadSets = flatSets.map { s ->
                    TvCompletedSetPayload(
                        exerciseId = s.exercise_id,
                        exerciseName = s.exercise_name.ifBlank { "Ejercicio" },
                        exerciseImageUrl = s.exercise_image_url,
                        setNumber = s.set_number,
                        reps = s.reps,
                        weightKg = s.weight_kg,
                        restSeconds = s.rest_seconds,
                        isCompleted = s.is_completed
                    )
                }
                val req = TvFinishWorkoutSessionRequest(
                    userId = targetUserId,
                    routineId = item.routine_id,
                    routineName = item.routine_name,
                    coverImageUrl = item.cover_image_url,
                    durationSeconds = item.duration_seconds,
                    totalSetsCompleted = item.total_sets_completed,
                    totalVolumeKg = item.total_volume_kg,
                    source = "tv",
                    notes = item.notes ?: "Sincronizado desde Android TV (Modo Offline)",
                    sets = payloadSets
                )
                val res = withTimeoutOrNull(4000L) { api.finishWorkoutSession(req) }
                if (res?.success == true) {
                    TvOfflineCacheStorage.deleteLocalHistorySession(item.id)
                    Log.i(TAG, "Sesión offline de TV (${item.routine_name}) sincronizada en PostgreSQL.")
                }
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo subir sesión offline ${item.id}: ${e.message}")
            }
        }
    }

    suspend fun getActiveWorkoutSession(
        userId: Int? = null,
        localOnly: Boolean = _isLocalOnlyMode.value
    ): TvActiveWorkoutSessionData? = withContext(Dispatchers.IO) {
        if (localOnly) return@withContext null
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.getActiveWorkoutSession(userId = userId)
            }
            if (response?.success == true && response.data != null) {
                return@withContext response.data.session
            }
        } catch (_: Exception) {}
        return@withContext null
    }

    suspend fun startWorkoutSession(
        userId: Int? = null,
        routineId: Int?,
        routineName: String,
        source: String = "tv",
        localOnly: Boolean = _isLocalOnlyMode.value
    ): TvActiveWorkoutSessionData? = withContext(Dispatchers.IO) {
        if (localOnly) return@withContext null
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.startWorkoutSession(
                    TvStartWorkoutSessionRequest(
                        userId = userId,
                        routineId = routineId,
                        routineName = routineName,
                        source = source
                    )
                )
            }
            if (response?.success == true && response.data != null) {
                return@withContext response.data
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar inicio de sesión en backend: ${e.message}")
        }
        return@withContext null
    }

    suspend fun cancelWorkoutSession(
        userId: Int? = null,
        sessionId: Int? = null,
        localOnly: Boolean = _isLocalOnlyMode.value
    ): Boolean = withContext(Dispatchers.IO) {
        if (localOnly) return@withContext true
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.cancelWorkoutSession(
                    TvCancelWorkoutSessionRequest(
                        userId = userId,
                        sessionId = sessionId
                    )
                )
            }
            return@withContext response?.success == true
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo cancelar sesión en backend: ${e.message}")
        }
        return@withContext false
    }

    suspend fun finishWorkoutSession(
        request: TvFinishWorkoutSessionRequest,
        localOnly: Boolean = _isLocalOnlyMode.value
    ): Boolean = withContext(Dispatchers.IO) {
        val isoNow = java.time.Instant.now().toString()
        // Actualizar siempre el progreso local (últimos pesos/reps/descansos) en la TV
        TvOfflineCacheStorage.updateLocalLastPerformanceFromSets(request.sets, isoNow)

        // Construir copia local para el historial offline en caso de Modo Local o fallo de red
        val localSessionId = -(System.currentTimeMillis() % Int.MAX_VALUE).toInt().coerceAtLeast(1)
        val groupedExercises = request.sets.groupBy { it.exerciseName }.map { (exName, list) ->
            val first = list.first()
            TvWorkoutHistoryExerciseGroup(
                exerciseId = first.exerciseId,
                exerciseName = exName,
                exerciseImageUrl = first.exerciseImageUrl,
                setsCount = list.size,
                sets = list.mapIndexed { idx, s ->
                    TvWorkoutSessionSetDetail(
                        id = idx + 1,
                        session_id = localSessionId,
                        exercise_id = s.exerciseId,
                        exercise_name = s.exerciseName,
                        exercise_image_url = s.exerciseImageUrl,
                        set_number = s.setNumber,
                        reps = s.reps,
                        weight_kg = s.weightKg,
                        rest_seconds = s.restSeconds,
                        is_completed = s.isCompleted
                    )
                }
            )
        }
        val localHistoryItem = TvWorkoutHistoryItem(
            id = localSessionId,
            user_id = request.userId ?: 0,
            routine_id = request.routineId,
            routine_name = request.routineName,
            cover_image_url = request.coverImageUrl,
            total_exercises_completed = groupedExercises.size,
            status = "completed",
            started_at = isoNow,
            ended_at = isoNow,
            duration_seconds = request.durationSeconds,
            total_volume_kg = request.totalVolumeKg,
            total_sets_completed = request.totalSetsCompleted,
            source = "tv",
            notes = request.notes,
            created_at = isoNow,
            exercises = groupedExercises,
            sets = groupedExercises.flatMap { it.sets }
        )

        if (localOnly) {
            TvOfflineCacheStorage.appendLocalHistorySession(localHistoryItem)
            return@withContext true
        }

        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.finishWorkoutSession(request)
            }
            if (response?.success == true) {
                // El servidor ya guardó la sesión con su ID real: NO insertar copia con id negativo
                // para evitar duplicados; refrescar el caché offline directamente desde el servidor.
                getUserWorkoutHistory(userId = request.userId, localOnly = false)
                return@withContext true
            }
        } catch (_: Exception) {}

        // Respaldo offline automático únicamente si NO hubo conexión al finalizar
        TvOfflineCacheStorage.appendLocalHistorySession(localHistoryItem)
        return@withContext false
    }

    private fun parseIsoEpochSeconds(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return try {
            java.time.Instant.parse(raw).epochSecond
        } catch (_: Exception) {
            try {
                java.time.OffsetDateTime.parse(raw).toEpochSecond()
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun getUserWorkoutHistory(
        userId: Int? = null,
        localOnly: Boolean = _isLocalOnlyMode.value
    ): List<TvWorkoutHistoryItem> = withContext(Dispatchers.IO) {
        if (!localOnly) {
            try {
                val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                    api.getWorkoutHistory(userId = userId)
                }
                if (response?.success == true && response.data != null) {
                    val remoteList = response.data
                    // Conservar únicamente sesiones locales (id < 0) que NO existan ya en el servidor
                    val localOnlyItems = TvOfflineCacheStorage.getCachedHistory()
                        .filter { it.id < 0 }
                        .filter { local ->
                            val localSec = parseIsoEpochSeconds(local.ended_at ?: local.started_at ?: local.created_at)
                            val alreadyInRemote = remoteList.any { remote ->
                                val sameRoutine = remote.routine_name.equals(local.routine_name, ignoreCase = true)
                                val sameSets = remote.total_sets_completed == local.total_sets_completed
                                val remoteSec = parseIsoEpochSeconds(remote.ended_at ?: remote.started_at ?: remote.created_at)
                                val closeInTime = if (localSec != null && remoteSec != null) {
                                    kotlin.math.abs(localSec - remoteSec) <= 180L
                                } else {
                                    false
                                }
                                sameRoutine && sameSets && closeInTime
                            }
                            !alreadyInRemote
                        }
                    val merged = localOnlyItems + remoteList
                    TvOfflineCacheStorage.saveCachedHistory(merged)
                    return@withContext merged
                }
            } catch (_: Exception) {}
        }
        return@withContext TvOfflineCacheStorage.getCachedHistory()
    }

    suspend fun deleteWorkoutSession(
        id: Int,
        userId: Int? = null,
        localOnly: Boolean = _isLocalOnlyMode.value
    ): Boolean = withContext(Dispatchers.IO) {
        if (localOnly || id < 0) {
            TvOfflineCacheStorage.deleteLocalHistorySession(id)
            return@withContext true
        }
        try {
            val response = withTimeoutOrNull(FAST_NETWORK_TIMEOUT_MS) {
                api.deleteWorkoutSession(id = id, userId = userId)
            }
            if (response?.success == true) {
                TvOfflineCacheStorage.deleteLocalHistorySession(id)
                return@withContext true
            }
        } catch (_: Exception) {}
        TvOfflineCacheStorage.deleteLocalHistorySession(id)
        return@withContext true
    }
}
