package com.kynectia.tv.ui

import android.app.Activity
import android.app.Application
import android.content.pm.ActivityInfo
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kynectia.tv.data.*
import com.kynectia.tv.music.TvMusicControlManager
import com.kynectia.tv.sound.TvSoundManager
import com.kynectia.tv.theme.TvThemeManager
import com.kynectia.tv.utils.TvVideoThumbnailManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

enum class TvDisplayOrientation(val label: String, val rotationDegrees: Float, val isVerticalLayout: Boolean) {
    HORIZONTAL("Horizontal (16:9)", 0f, false),
    HORIZONTAL_REVERSE("Horizontal Volteada (180°)", 180f, false),
    VERTICAL_FULL("Vertical Completa", 0f, true),
    VERTICAL_90("Vertical 90°", 90f, true),
    VERTICAL_270("Vertical 270°", 270f, true)
}

sealed interface TvUiState {
    object Loading : TvUiState

    data class RoutinesCatalog(
        val routines: List<WorkoutRoutine>,
        val selectedCategory: String? = null,
        val selectedDifficulty: String? = null,
        val isLoading: Boolean = false,
        val isOffline: Boolean = false,
        val isPaired: Boolean = false,
        val selectedRoutine: WorkoutRoutine? = null,
        val lastConnectedAccount: String? = null,
        val offlineWarning: String? = null,
        val showSignOutDialog: Boolean = false,
        val activeSessionRoutine: WorkoutRoutine? = null,
        val blockedRoutineAttempt: WorkoutRoutine? = null,
        val showHistory: Boolean = false,
        val historyItems: List<TvWorkoutHistoryItem> = emptyList(),
        val historyInitialDate: String? = null,
        val historyJumpToLatest: Boolean = false
    ) : TvUiState

    data class Pairing(
        val sessionId: String,
        val pinCode: String,
        val qrPayload: String,
        val errorMessage: String? = null
    ) : TvUiState

    data class Connected(
        val sessionId: String,
        val pinCode: String,
        val athleteName: String
    ) : TvUiState

    data class LiveWorkout(
        val sessionId: String,
        val athleteName: String,
        val state: TvLiveWorkoutState,
        val isStandalone: Boolean = false
    ) : TvUiState

    data class Summary(
        val sessionId: String,
        val athleteName: String,
        val routineName: String,
        val summary: TvWorkoutSummary,
        val isStandalone: Boolean = false
    ) : TvUiState

    data class Error(val message: String) : TvUiState
}

class TvViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TvTrainingRepository(application.applicationContext)

    private val _uiState = MutableStateFlow<TvUiState>(TvUiState.Loading)
    val uiState: StateFlow<TvUiState> = _uiState.asStateFlow()

    private val _orientationMode = MutableStateFlow(TvDisplayOrientation.HORIZONTAL)
    val orientationMode: StateFlow<TvDisplayOrientation> = _orientationMode.asStateFlow()

    private val _isSoundEnabled = MutableStateFlow(true)
    val isSoundEnabled: StateFlow<Boolean> = _isSoundEnabled.asStateFlow()

    val isOfflineMode: StateFlow<Boolean> = TvTrainingRepository.isOffline

    private val _isUserDeactivated = MutableStateFlow(false)
    val isUserDeactivated: StateFlow<Boolean> = _isUserDeactivated.asStateFlow()

    private val sseJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val sseOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private var currentSessionId: String? = null
    private var sseJob: Job? = null
    private var pollingJob: Job? = null
    private var localTickerJob: Job? = null

    @Volatile
    private var isSseConnected: Boolean = false
    private var lastAppliedClientSeq: Long = 0L
    private var lastAppliedRoutineName: String = ""
    private var lastCompanionUpdateElapsedMs: Long = 0L
    private var lastFinishedCelebrated: Boolean = false
    private var lastAppliedRotateCount: Int = -1
    private var hasCelebratedConnection: Boolean = false
    private var lastRoutinesVersion: Long = 0L
    private var lastExercisesVersion: Long = 0L
    private var lastBodyProgressVersion: Long = 0L
    private var lastRemindersVersion: Long = 0L
    private var lastNutritionVersion: Long = 0L

    // Estado del motor de entrenamiento autónomo en TV
    private data class StandaloneSetConfig(
        var weightKg: Double,
        var reps: Int,
        var restSeconds: Int
    )

    private var isStandaloneWorkout: Boolean = false
    private var activeRoutine: WorkoutRoutine? = null
    private var activeBackendSessionId: Int? = null
    private var remoteActiveSession: TvActiveWorkoutSessionData? = null
    @Volatile
    private var isStartingStandaloneSession: Boolean = false
    private var lastExerciseLogs: Map<String, TvLastExercisePerformance> = emptyMap()
    private val standaloneSetConfigs = mutableMapOf<Int, MutableMap<Int, StandaloneSetConfig>>()
    private var lastLoggedStandaloneSetNumber: Int = 1
    private var currentExerciseIndex: Int = 0
    private var currentSetNumber: Int = 1
    private var currentWeightKg: Double = 50.0
    private var currentReps: Int = 10
    private var isResting: Boolean = false
    private var restSecondsRemaining: Int = 60
    private var restSecondsTotal: Int = 60
    private var elapsedWorkoutSeconds: Int = 0
    private var isPaused: Boolean = false
    private val completedSetsHistory = mutableListOf<CompletedSet>()
    private val exerciseAddedSets = mutableMapOf<Int, Int>()
    private var standaloneTickerJob: Job? = null
    private var standaloneRestJob: Job? = null
    private var standaloneAccumulatedMs: Long = 0L
    private var standaloneLastTickRealtimeMs: Long = 0L
    private var standaloneRestRemainingMs: Long = 0L
    private var standaloneRestLastTickRealtimeMs: Long = 0L

    private var hasSyncedOfflineSnapshotForSession: Boolean = false
    private var lastLiveSnapshotSavedAtMs: Long = 0L
    @Volatile
    private var isAppInForeground: Boolean = true
    private val processedTvCommandIds: MutableSet<String> =
        java.util.Collections.synchronizedSet(LinkedHashSet())

    init {
        TvApiClient.init(application.applicationContext)
        TvSessionStorage.init(application.applicationContext)
        TvTrainingRepository.hydrateCachedAvatar()
        TvOfflineCacheStorage.init(application.applicationContext)
        TvLocalMediaCache.init(application.applicationContext)
        TvThemeManager.init(application.applicationContext)
        TvMusicControlManager.initAndAutoResumeIfEnabled(application.applicationContext)
        TvSessionStorage.getOrientationMode()?.let { savedOrient ->
            TvDisplayOrientation.entries.find { it.name == savedOrient }?.let {
                _orientationMode.value = it
            }
        }
        // Reordenar "Mis Rutinas" en vivo cuando cambia desde móvil o desde la misma TV
        viewModelScope.launch {
            TvTrainingRepository.myRoutinesState.collect { myState ->
                val current = _uiState.value
                if (current is TvUiState.RoutinesCatalog &&
                    current.selectedCategory.equals("Mis Rutinas", ignoreCase = true)
                ) {
                    val allCached = repository.cachedWorkouts.value
                    val sourcePool = (allCached + myState.myRoutines + current.routines).associateBy { it.id }
                    val orderedSaved = myState.routineIds.mapNotNull { sourcePool[it] }
                    val localCustom = sourcePool.values.filter {
                        it.is_custom && it.owner_user_id == null && !myState.routineIds.contains(it.id)
                    }
                    val reordered = orderedSaved + localCustom
                    val oldSig = current.routines.map { "${it.id}:${it.version}:${it.exercises.size}" }
                    val newSig = reordered.map { "${it.id}:${it.version}:${it.exercises.size}" }
                    if (oldSig != newSig) {
                        val nextSelected = current.selectedRoutine?.id?.let { selId ->
                            reordered.find { it.id == selId }
                        } ?: reordered.firstOrNull()
                        _uiState.value = current.copy(
                            routines = reordered,
                            selectedRoutine = nextSelected
                        )
                    }
                }
            }
        }
        // Cerrar sesión automáticamente si el usuario cerró sesión desde la app móvil vinculada
        // (tanto en tiempo real como al volver a encender la app de la TV).
        viewModelScope.launch {
            TvTrainingRepository.forceRemoteSignOut.collect { shouldSignOut ->
                if (shouldSignOut) {
                    TvTrainingRepository.consumeForceRemoteSignOut()
                    signOut()
                }
            }
        }
        restoreOrInitSession()
    }

    /**
     * Reinicia el canal SSE y sincroniza datos al alternar entre modo Internet (HTTPS) y Red Local (LAN).
     */
    fun onNetworkConnectionModeChanged() {
        val activeSessionId = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        sseJob?.cancel()
        isSseConnected = false
        if (!activeSessionId.isNullOrBlank() && !TvTrainingRepository.isLocalOnlyMode.value) {
            startSseStream(activeSessionId)
        }
        val uid = TvSessionStorage.getSession()?.athleteId
        viewModelScope.launch {
            repository.refreshSyncAccountMeta(userId = uid, sessionId = activeSessionId)
            repository.refreshMyRoutines(userId = uid)
        }
        if (_uiState.value is TvUiState.RoutinesCatalog) {
            openRoutinesCatalog()
        }
    }

    fun toggleRoutineInMyRoutines(routineId: Int) {
        val uid = TvSessionStorage.getSession()?.athleteId
        val currentlyIn = TvTrainingRepository.myRoutinesState.value.routineIds.contains(routineId)
        viewModelScope.launch {
            if (currentlyIn) {
                repository.removeRoutineFromMyRoutines(uid, routineId)
            } else {
                repository.addRoutineToMyRoutines(uid, routineId)
            }
            val current = _uiState.value
            if (current is TvUiState.RoutinesCatalog) {
                openRoutinesCatalog(category = current.selectedCategory, difficulty = current.selectedDifficulty)
            }
        }
    }

    fun moveMyRoutine(routineId: Int, delta: Int) {
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog &&
            current.selectedCategory.equals("Mis Rutinas", ignoreCase = true)
        ) {
            val list = current.routines.toMutableList()
            val idx = list.indexOfFirst { it.id == routineId }
            val targetIdx = idx + delta
            if (idx >= 0 && targetIdx in list.indices) {
                val moved = list.removeAt(idx)
                list.add(targetIdx, moved)
                _uiState.value = current.copy(routines = list, selectedRoutine = moved)
            }
        }
        val uid = TvSessionStorage.getSession()?.athleteId
        viewModelScope.launch {
            repository.moveMyRoutine(uid, routineId, delta)
            val after = _uiState.value
            if (after is TvUiState.RoutinesCatalog) {
                val isLocalOnly = !after.isPaired || TvTrainingRepository.isLocalOnlyMode.value
                val refreshed = repository.getWorkouts(
                    difficultyLevel = after.selectedDifficulty,
                    category = after.selectedCategory,
                    localOnly = isLocalOnly
                )
                val latest = _uiState.value
                if (latest is TvUiState.RoutinesCatalog &&
                    latest.selectedCategory == after.selectedCategory &&
                    latest.selectedDifficulty == after.selectedDifficulty
                ) {
                    _uiState.value = latest.copy(routines = refreshed)
                }
            }
        }
    }

    fun setCyclicRoutinesEnabled(enabled: Boolean) {
        val uid = TvSessionStorage.getSession()?.athleteId
        viewModelScope.launch {
            repository.setCyclicRoutinesEnabled(uid, enabled)
        }
    }

    /**
     * Al ir a segundo plano (p. ej. al abrir Spotify TV desde la carátula):
     * - Guarda una instantánea ligera del entrenamiento en vivo para restauración instantánea.
     * - Pausa el polling HTTP cada 2s y el ticker local para reducir asignaciones en RAM y evitar
     *   que el gestor de memoria de Android TV cierre el proceso.
     */
    fun onAppBackgrounded() {
        isAppInForeground = false
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout && !current.isStandalone) {
            TvSessionStorage.saveLastLiveWorkoutSnapshot(current.state)
            lastLiveSnapshotSavedAtMs = SystemClock.elapsedRealtime()
        }
        pollingJob?.cancel()
        pollingJob = null
        localTickerJob?.cancel()
        localTickerJob = null
    }

    /**
     * Al regresar desde la app de música: reactiva al instante SSE, polling y ticker.
     */
    fun onAppForegrounded() {
        val wasBackground = !isAppInForeground
        isAppInForeground = true
        if (!wasBackground) return
        val sessionId = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        if (!sessionId.isNullOrBlank() && !TvTrainingRepository.isLocalOnlyMode.value) {
            ensureSessionSyncActive(sessionId)
            onTvWakeOrPowerOn()
        }
    }

    /**
     * Se invoca al encender la TV, salir de reposo / encendido instantáneo o volver a primer plano.
     * Refresca la sugerencia cíclica desde el servidor y fuerza la actualización de la portada principal.
     */
    fun onTvWakeOrPowerOn() {
        TvTrainingRepository.triggerHomeSuggestionRefresh()
        val athleteId = TvSessionStorage.getSession()?.athleteId
        if (!TvTrainingRepository.isLocalOnlyMode.value && TvSessionStorage.getSession()?.isPaired == true) {
            viewModelScope.launch {
                try {
                    repository.refreshMyRoutines(userId = athleteId)
                    TvTrainingRepository.triggerHomeSuggestionRefresh()
                } catch (_: Exception) {}
            }
        }
    }

    fun toggleThemeMode(): Boolean {
        return TvThemeManager.toggleTheme(getApplication())
    }

    fun cycleOrientation(activity: Activity? = null) {
        val nextMode = when (_orientationMode.value) {
            TvDisplayOrientation.HORIZONTAL -> TvDisplayOrientation.HORIZONTAL_REVERSE
            TvDisplayOrientation.HORIZONTAL_REVERSE -> TvDisplayOrientation.VERTICAL_FULL
            TvDisplayOrientation.VERTICAL_FULL -> TvDisplayOrientation.VERTICAL_90
            TvDisplayOrientation.VERTICAL_90 -> TvDisplayOrientation.VERTICAL_270
            TvDisplayOrientation.VERTICAL_270 -> TvDisplayOrientation.HORIZONTAL
        }
        setOrientation(nextMode, activity)
    }

    fun setOrientation(mode: TvDisplayOrientation, activity: Activity? = null) {
        _orientationMode.value = mode
        TvSessionStorage.saveOrientationMode(mode.name)
        try {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } catch (_: Exception) {}
    }

    fun toggleSound(): Boolean {
        val newState = TvSoundManager.toggleSound()
        _isSoundEnabled.value = newState
        return newState
    }

    private fun ensureSessionSyncActive(sessionId: String) {
        currentSessionId = sessionId
        if (sseJob == null || sseJob?.isActive != true) {
            startSseStream(sessionId)
        }
        if (pollingJob == null || pollingJob?.isActive != true) {
            startPolling(sessionId)
        }
        if (localTickerJob == null || localTickerJob?.isActive != true) {
            startLocalTicker()
        }
    }

    /**
     * Activa el Modo Local puro: entrena únicamente desde la TV con los datos y videos
     * guardados de la última vinculación, sin depender del teléfono ni del servidor/BD.
     */
    fun openLocalMode(offlineWarning: String? = null) {
        sseJob?.cancel()
        pollingJob?.cancel()
        localTickerJob?.cancel()
        isSseConnected = false
        TvTrainingRepository.setLocalOnlyMode(true)
        TvSessionStorage.saveDisplayMode(TvSessionStorage.MODE_LOCAL)
        openRoutinesCatalog(offlineWarning = offlineWarning)
    }

    /**
     * Restaura la pantalla principal según el último modo utilizado por el usuario cuando está vinculado:
     * - Modo Monitor (`TvUiState.Connected`) si estaba en modo monitor.
     * - Modo Catálogo TV (`TvUiState.RoutinesCatalog`) si estaba en catálogo.
     */
    private fun openPreferredPairedHome() {
        val lastMode = TvSessionStorage.getDisplayMode()
        if (lastMode == TvSessionStorage.MODE_MONITOR) {
            openConnectedScreen()
        } else {
            openRoutinesCatalog()
        }
    }

    /**
     * Abre el catálogo de rutinas para entrenamiento directo y autónomo en la TV.
     * - Si está vinculada: sincroniza en segundo plano la instantánea offline completa (rutinas, ejercicios, videos e historial).
     * - Si no está vinculada (Modo Local): trabaja 100% con los datos y videos almacenados localmente en la TV sin usar la red.
     */
    fun openRoutinesCatalog(
        category: String? = "Mis Rutinas",
        difficulty: String? = null,
        offlineWarning: String? = null
    ) {
        val saved = TvSessionStorage.getSession()
        val isPaired = saved?.isPaired == true || TvSessionStorage.isAccountLinked()
        val isLocalOnly = !isPaired || TvTrainingRepository.isLocalOnlyMode.value

        if (isPaired && saved != null && !saved.sessionId.isBlank() && !TvTrainingRepository.isLocalOnlyMode.value) {
            TvSessionStorage.saveDisplayMode(TvSessionStorage.MODE_CATALOG)
            ensureSessionSyncActive(saved.sessionId)
            if (!hasSyncedOfflineSnapshotForSession) {
                hasSyncedOfflineSnapshotForSession = true
                viewModelScope.launch {
                    delay(4000L)
                    if (isAppInForeground) {
                        repository.syncFullOfflineSnapshot(athleteId = saved.athleteId)
                    }
                }
            }
        } else if (!isPaired) {
            TvTrainingRepository.setLocalOnlyMode(true)
        }

        val lastAccount = if (isPaired) {
            saved?.athleteName ?: TvOfflineCacheStorage.getLastConnectedAccount() ?: "Atleta Kynectia"
        } else {
            TvOfflineCacheStorage.getLastConnectedAccount()?.let { "Local ($it)" } ?: "Modo Local"
        }

        // Mostrar catálogo en caché al instante (sin bloquear por red) y refrescar en segundo plano
        val cachedNow = repository.cachedWorkouts.value
        val instantCached = if (category.equals("Mis Rutinas", ignoreCase = true)) {
            val myStateNow = TvTrainingRepository.myRoutinesState.value
            val savedIds = myStateNow.routineIds
            val byId = (cachedNow + myStateNow.myRoutines).associateBy { it.id }
            val ordered = savedIds.mapNotNull { byId[it] }
            val extraCustom = cachedNow.filter {
                it.is_custom && it.owner_user_id == null && !savedIds.contains(it.id)
            }
            ordered + extraCustom
        } else {
            cachedNow
        }
        if (cachedNow.isNotEmpty() && difficulty == null && (category == null || category.equals("Mis Rutinas", ignoreCase = true))) {
            _uiState.value = TvUiState.RoutinesCatalog(
                routines = instantCached,
                selectedCategory = category,
                selectedDifficulty = null,
                isLoading = false,
                isOffline = isLocalOnly || TvTrainingRepository.isOffline.value,
                isPaired = isPaired,
                selectedRoutine = instantCached.firstOrNull(),
                lastConnectedAccount = lastAccount,
                offlineWarning = offlineWarning,
                showSignOutDialog = false,
                activeSessionRoutine = resolveActiveSessionRoutine()
            )
        }

        viewModelScope.launch {
            if (!isLocalOnly) {
                repository.refreshSyncAccountMeta(userId = saved?.athleteId, sessionId = saved?.sessionId)
                repository.refreshMyRoutines(userId = saved?.athleteId)
                val syncedActive = repository.getActiveWorkoutSession(userId = saved?.athleteId, localOnly = false)
                if (!isStartingStandaloneSession) {
                    remoteActiveSession = syncedActive
                    if (syncedActive != null && isStandaloneWorkout && activeBackendSessionId == null) {
                        activeBackendSessionId = syncedActive.id
                    }
                }
            }
            val routines = repository.getWorkouts(
                difficultyLevel = difficulty,
                category = category,
                localOnly = isLocalOnly
            )
            val current = _uiState.value
            if (current is TvUiState.RoutinesCatalog || current is TvUiState.Loading) {
                _uiState.value = TvUiState.RoutinesCatalog(
                    routines = routines,
                    selectedCategory = category,
                    selectedDifficulty = difficulty,
                    isLoading = false,
                    isOffline = isLocalOnly || TvTrainingRepository.isOffline.value,
                    isPaired = isPaired,
                    selectedRoutine = (current as? TvUiState.RoutinesCatalog)?.selectedRoutine
                        ?.let { sel -> routines.find { it.id == sel.id } }
                        ?: routines.firstOrNull(),
                    lastConnectedAccount = lastAccount,
                    offlineWarning = offlineWarning,
                    showSignOutDialog = (current as? TvUiState.RoutinesCatalog)?.showSignOutDialog ?: false,
                    activeSessionRoutine = resolveActiveSessionRoutine()
                )
            }
        }
    }

    private fun resolveActiveSessionRoutine(): WorkoutRoutine? {
        if (isStandaloneWorkout && activeRoutine != null) {
            return activeRoutine
        }
        val remote = remoteActiveSession ?: return null
        val rid = remote.routine_id
        val found = if (rid != null && rid > 0) {
            repository.cachedWorkouts.value.find { it.id == rid }
        } else {
            repository.cachedWorkouts.value.find { it.name.equals(remote.routine_name, ignoreCase = true) }
        }
        return found ?: WorkoutRoutine(
            id = rid ?: -1,
            name = remote.routine_name
        )
    }

    private fun applyRemoteActiveSession(session: TvActiveWorkoutSessionData?) {
        if (isStartingStandaloneSession) return
        remoteActiveSession = session
        if (session != null && isStandaloneWorkout && activeBackendSessionId == null &&
            (session.routine_id == activeRoutine?.id || session.routine_name.equals(activeRoutine?.name, ignoreCase = true))
        ) {
            activeBackendSessionId = session.id
        }
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            val resolved = resolveActiveSessionRoutine()
            if (current.activeSessionRoutine?.id != resolved?.id ||
                current.activeSessionRoutine?.name != resolved?.name
            ) {
                _uiState.value = current.copy(activeSessionRoutine = resolved)
            }
        }
    }

    fun openConnectedScreen() {
        val saved = TvSessionStorage.getSession()
        if (saved != null && saved.isPaired) {
            TvTrainingRepository.setLocalOnlyMode(false)
            TvSessionStorage.saveDisplayMode(TvSessionStorage.MODE_MONITOR)
            ensureSessionSyncActive(saved.sessionId)
            if (!hasSyncedOfflineSnapshotForSession) {
                hasSyncedOfflineSnapshotForSession = true
                viewModelScope.launch {
                    repository.syncFullOfflineSnapshot(athleteId = saved.athleteId)
                }
            }
            val athlete = saved.athleteName ?: TvOfflineCacheStorage.getLastConnectedAccount() ?: "Atleta"
            _uiState.value = TvUiState.Connected(
                sessionId = saved.sessionId,
                pinCode = saved.pinCode,
                athleteName = athlete
            )
        } else {
            requestPairingFromCatalog()
        }
    }

    fun promptSignOutDialog() {
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            _uiState.value = current.copy(showSignOutDialog = true)
        }
    }

    fun dismissSignOutDialog() {
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            _uiState.value = current.copy(showSignOutDialog = false)
        }
    }

    fun dismissOfflineWarning() {
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            _uiState.value = current.copy(offlineWarning = null)
        }
    }

    fun requestPairingFromCatalog() {
        if (TvSessionStorage.isAccountLinked()) {
            openConnectedScreen()
            return
        }

        // Intentar conectar con el servidor incluso si antes estábamos en Modo Local (por si la red volvió)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = TvApiClient.getService()
                val response = withTimeoutOrNull(2500L) {
                    service.createSession()
                }
                if (response?.success == true && response.data != null) {
                    withContext(Dispatchers.Main) {
                        TvTrainingRepository.setLocalOnlyMode(false)
                        TvTrainingRepository.setOfflineMode(false)
                        hasSyncedOfflineSnapshotForSession = false
                        val session = response.data
                        currentSessionId = session.sessionId
                        TvSessionStorage.saveSession(
                            sessionId = session.sessionId,
                            pinCode = session.pinCode,
                            qrPayload = session.qrPayload,
                            isPaired = false
                        )
                        _uiState.value = TvUiState.Pairing(
                            sessionId = session.sessionId,
                            pinCode = session.pinCode,
                            qrPayload = session.qrPayload
                        )
                        startSseStream(session.sessionId)
                        startPolling(session.sessionId)
                        startLocalTicker()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        TvTrainingRepository.setLocalOnlyMode(true)
                        notifyOfflinePairingBlocked()
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                withContext(Dispatchers.Main) {
                    TvTrainingRepository.setLocalOnlyMode(true)
                    notifyOfflinePairingBlocked()
                }
            }
        }
    }

    private fun notifyOfflinePairingBlocked() {
        TvSoundManager.playCountdownBeep()
        val warningMsg = "Sin conexión con el servidor. No es posible generar el código de vinculación en este momento. La app continuará funcionando en modo offline."
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            _uiState.value = current.copy(offlineWarning = warningMsg)
        } else {
            openRoutinesCatalog(offlineWarning = warningMsg)
        }
    }

    fun selectRoutineInCatalog(routine: WorkoutRoutine) {
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            _uiState.value = current.copy(selectedRoutine = routine)
        }
    }

    fun startStandaloneWorkoutById(routineId: Int) {
        if (isStandaloneWorkout && activeRoutine != null) return
        viewModelScope.launch {
            val cached = repository.cachedWorkouts.value.find { it.id == routineId }
            val fullRoutine = if (cached != null && cached.exercises.isNotEmpty()) {
                cached
            } else {
                repository.getWorkoutDetail(routineId) ?: cached
            }
            if (fullRoutine != null) {
                startStandaloneWorkout(fullRoutine)
            }
        }
    }

    /**
     * Inicia una rutina de forma autónoma en la TV (sin requerir móvil conectado).
     */
    fun startStandaloneWorkout(routine: WorkoutRoutine) {
        if (isStandaloneWorkout && activeRoutine != null && activeRoutine?.id != routine.id) {
            val current = _uiState.value
            if (current is TvUiState.RoutinesCatalog) {
                _uiState.value = current.copy(blockedRoutineAttempt = routine)
            }
            return
        }
        if (!isStandaloneWorkout && remoteActiveSession != null &&
            remoteActiveSession?.routine_id != null &&
            remoteActiveSession?.routine_id != routine.id
        ) {
            val current = _uiState.value
            if (current is TvUiState.RoutinesCatalog) {
                _uiState.value = current.copy(blockedRoutineAttempt = routine)
            }
            return
        }

        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()

        isStandaloneWorkout = true
        isStartingStandaloneSession = true
        activeRoutine = routine
        currentExerciseIndex = 0
        currentSetNumber = 1
        elapsedWorkoutSeconds = 0
        standaloneAccumulatedMs = 0L
        standaloneLastTickRealtimeMs = SystemClock.elapsedRealtime()
        isResting = false
        isPaused = false
        completedSetsHistory.clear()
        exerciseAddedSets.clear()
        standaloneSetConfigs.clear()
        lastLoggedStandaloneSetNumber = 1

        viewModelScope.launch {
            try {
                // Si la rutina del listado venía sin ejercicios, consultar el detalle completo
                val fullRoutine = if (routine.exercises.isEmpty()) {
                    repository.getWorkoutDetail(routine.id) ?: routine
                } else {
                    routine
                }
                activeRoutine = fullRoutine

                // Registrar sesión in_progress en el backend para que la app móvil muestre "Entrenamiento en curso"
                val userId = TvSessionStorage.getSession()?.athleteId
                val startedSession = repository.startWorkoutSession(
                    userId = userId,
                    routineId = fullRoutine.id,
                    routineName = fullRoutine.name,
                    source = "tv"
                )
                if (startedSession != null) {
                    activeBackendSessionId = startedSession.id
                    remoteActiveSession = startedSession
                }

                try {
                    lastExerciseLogs = repository.getLastExerciseLogs(userId)
                } catch (_: Exception) {
                    lastExerciseLogs = emptyMap()
                }

                loadStandaloneActiveSetConfig()

                TvSoundManager.playConnectedSound()
                publishStandaloneLiveState(forceOpen = true)
                startStandaloneTimer()
            } finally {
                isStartingStandaloneSession = false
            }
        }
    }

    private fun getOrInitStandaloneSetConfig(exerciseIndex: Int, setNumber: Int): StandaloneSetConfig {
        val exMap = standaloneSetConfigs.getOrPut(exerciseIndex) { mutableMapOf() }
        return exMap.getOrPut(setNumber) {
            val ex = activeRoutine?.exercises?.getOrNull(exerciseIndex)
            val pastLog = ex?.exercise_name?.let { lastExerciseLogs[it] }
            val pastSet = pastLog?.last_sets?.find { it.set_number == setNumber }
            val fallbackWeight = pastLog?.last_weight_kg?.takeIf { it > 0.0 } ?: (ex?.recommended_weight_kg ?: 50.0)
            val fallbackReps = pastLog?.last_reps?.takeIf { it > 0 } ?: (if ((ex?.reps ?: 0) > 0) ex!!.reps else 10)
            val fallbackRest = pastLog?.last_rest_seconds?.takeIf { it > 0 } ?: (if ((ex?.rest_seconds ?: 0) > 0) ex!!.rest_seconds else 60)
            StandaloneSetConfig(
                weightKg = pastSet?.weight_kg?.takeIf { it > 0.0 } ?: fallbackWeight,
                reps = pastSet?.reps?.takeIf { it > 0 } ?: fallbackReps,
                restSeconds = pastSet?.rest_seconds?.takeIf { it > 0 } ?: fallbackRest
            )
        }
    }

    private fun loadStandaloneActiveSetConfig() {
        val cfg = getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber)
        currentWeightKg = cfg.weightKg
        currentReps = cfg.reps
        restSecondsTotal = cfg.restSeconds
        restSecondsRemaining = cfg.restSeconds
    }

    fun resumeActiveWorkout() {
        if (isStandaloneWorkout && activeRoutine != null) {
            publishStandaloneLiveState(forceOpen = true)
            return
        }
        val remote = remoteActiveSession ?: return
        val sid = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        val athlete = TvSessionStorage.getSession()?.athleteName
            ?: TvOfflineCacheStorage.getLastConnectedAccount()
            ?: "Atleta Kynectia"
        viewModelScope.launch {
            if (!sid.isNullOrBlank() && !TvTrainingRepository.isLocalOnlyMode.value) {
                try {
                    val status = TvApiClient.getService().getSessionStatus(sid).data
                    val live = status?.state
                    if (live != null && !live.isFinished && live.controllerSource == "mobile") {
                        applyCompanionLiveState(sid, athlete, live)
                        return@launch
                    }
                } catch (_: Exception) {}
            }
            val rid = remote.routine_id
            if (rid != null && rid > 0) {
                startStandaloneWorkoutById(rid)
            }
        }
    }

    fun dismissBlockedRoutineDialog() {
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            _uiState.value = current.copy(blockedRoutineAttempt = null)
        }
    }

    fun cancelActiveWorkoutAndStart(newRoutine: WorkoutRoutine) {
        val prevBackendId = activeBackendSessionId ?: remoteActiveSession?.id
        val userId = TvSessionStorage.getSession()?.athleteId
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        isStandaloneWorkout = false
        activeRoutine = null
        activeBackendSessionId = null
        remoteActiveSession = null
        completedSetsHistory.clear()
        exerciseAddedSets.clear()
        dismissBlockedRoutineDialog()
        viewModelScope.launch {
            repository.cancelWorkoutSession(userId = userId, sessionId = prevBackendId)
            startStandaloneWorkout(newRoutine)
        }
    }

    fun openWorkoutHistory(initialDate: String? = null, jumpToLatestIfBlank: Boolean = false) {
        viewModelScope.launch {
            val userId = TvSessionStorage.getSession()?.athleteId
            val history = repository.getUserWorkoutHistory(userId = userId)
            val current = _uiState.value
            if (current is TvUiState.RoutinesCatalog) {
                _uiState.value = current.copy(
                    showHistory = true,
                    historyItems = history,
                    historyInitialDate = initialDate,
                    historyJumpToLatest = jumpToLatestIfBlank && initialDate.isNullOrBlank()
                )
            }
        }
    }

    fun closeWorkoutHistory() {
        val current = _uiState.value
        if (current is TvUiState.RoutinesCatalog) {
            _uiState.value = current.copy(
                showHistory = false,
                historyInitialDate = null,
                historyJumpToLatest = false
            )
        }
    }

    fun getTotalSetsForExercise(index: Int): Int {
        val routine = activeRoutine
        val base = routine?.exercises?.getOrNull(index)?.sets ?: 3
        val added = exerciseAddedSets[index] ?: 0
        return maxOf(1, base + added)
    }

    private fun countCompletedSetsForCurrentExercise(): Int {
        val currentEx = activeRoutine?.exercises?.getOrNull(currentExerciseIndex) ?: return 0
        return completedSetsHistory.count {
            (it.exerciseId != null && it.exerciseId == currentEx.exercise_id) ||
                (it.exerciseName != null && it.exerciseName == currentEx.exercise_name)
        }
    }

    private fun buildStandaloneState(): TvLiveWorkoutState {
        val routine = activeRoutine
        val exercises = routine?.exercises ?: emptyList()
        val currentEx = exercises.getOrNull(currentExerciseIndex)
        val totalSets = getTotalSetsForExercise(currentExerciseIndex)
        val completedNumbersForEx = completedSetsHistory
            .filter { it.exerciseId == currentEx?.exercise_id && it.exerciseName == (currentEx?.exercise_name ?: "Ejercicio") }
            .map { it.setNumber }
            .distinct()
            .sorted()
        val displayNextSet = if (isResting) {
            (1..totalSets).firstOrNull { !completedNumbersForEx.contains(it) } ?: totalSets
        } else {
            currentSetNumber
        }

        val cachedExerciseMatch = currentEx?.let { ex ->
            repository.cachedExercises.value.find {
                it.id == ex.exercise_id || it.name.equals(ex.exercise_name ?: "", ignoreCase = true)
            }
        }
        val effectiveInstructions = currentEx?.execution_instructions?.takeIf { it.isNotBlank() }
            ?: cachedExerciseMatch?.execution_instructions?.takeIf { it.isNotBlank() }
            ?: currentEx?.specific_instructions?.takeIf { it.isNotBlank() }
        val effectiveSafety = currentEx?.safety_recommendations?.takeIf { it.isNotBlank() }
            ?: cachedExerciseMatch?.safety_recommendations?.takeIf { it.isNotBlank() }
        val effectiveEquipment = currentEx?.equipment_names?.takeIf { it.isNotEmpty() }
            ?: cachedExerciseMatch?.resolvedEquipmentNames().orEmpty()
        val effectiveNameEn = currentEx?.exercise_name_en?.takeIf { it.isNotBlank() }
            ?: cachedExerciseMatch?.name_en?.takeIf { it.isNotBlank() }

        return TvLiveWorkoutState(
            routineName = routine?.name ?: "RUTINA EN TV",
            exerciseName = currentEx?.exercise_name ?: "Ejercicio",
            exerciseNameEn = effectiveNameEn,
            demoImageUrl = currentEx?.let {
                TvVideoThumbnailManager.resolvePersistedImageUrl(it.exercise_id, it.demo_image_url)
            },
            demoVideoUrl = currentEx?.demo_video_url,
            executionInstructions = effectiveInstructions,
            safetyRecommendations = effectiveSafety,
            equipmentNames = effectiveEquipment,
            currentExerciseIndex = currentExerciseIndex,
            totalExercises = exercises.size.coerceAtLeast(1),
            currentSetNumber = displayNextSet,
            totalSets = totalSets,
            completedSetsCount = completedNumbersForEx.size,
            completedSetNumbers = completedNumbersForEx,
            reps = currentReps,
            weightKg = currentWeightKg,
            isResting = isResting,
            restSecondsRemaining = restSecondsRemaining,
            restSecondsTotal = restSecondsTotal,
            elapsedWorkoutSeconds = elapsedWorkoutSeconds,
            isPaused = isPaused,
            isFinished = false,
            lastUpdated = System.currentTimeMillis()
        )
    }

    private var lastStandaloneRemotePushElapsedMs: Long = 0L

    private fun publishStandaloneLiveState(forceOpen: Boolean = false, pushRemote: Boolean = true) {
        if (!isStandaloneWorkout) return
        if (!forceOpen && _uiState.value !is TvUiState.LiveWorkout) return
        val athlete = TvOfflineCacheStorage.getLastConnectedAccount() ?: "Atleta Kynectia"
        val built = buildStandaloneState()
        _uiState.value = TvUiState.LiveWorkout(
            sessionId = "standalone",
            athleteName = athlete,
            state = built,
            isStandalone = true
        )
        if (!pushRemote) return
        lastStandaloneRemotePushElapsedMs = SystemClock.elapsedRealtime()
        // Reflejar el estado autónomo en la sesión del servidor para que Alexa y móvil puedan consultar y controlar la TV
        val sid = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        if (!sid.isNullOrBlank() && !TvTrainingRepository.isLocalOnlyMode.value && TvSessionStorage.getSession()?.isPaired == true) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    TvApiClient.getService().updateTvState(
                        TvStatePushRequest(
                            sessionId = sid,
                            routineName = built.routineName,
                            exerciseName = built.exerciseName,
                            exerciseNameEn = built.exerciseNameEn,
                            demoImageUrl = built.demoImageUrl,
                            demoVideoUrl = built.demoVideoUrl,
                            executionInstructions = built.executionInstructions,
                            safetyRecommendations = built.safetyRecommendations,
                            equipmentNames = built.equipmentNames,
                            currentExerciseIndex = built.currentExerciseIndex,
                            totalExercises = built.totalExercises,
                            currentSetNumber = built.currentSetNumber,
                            totalSets = built.totalSets,
                            completedSetsCount = built.completedSetsCount,
                            completedSetNumbers = built.completedSetNumbers,
                            reps = built.reps,
                            weightKg = built.weightKg,
                            isResting = built.isResting,
                            restSecondsRemaining = built.restSecondsRemaining,
                            restSecondsTotal = built.restSecondsTotal,
                            elapsedWorkoutSeconds = built.elapsedWorkoutSeconds,
                            isPaused = built.isPaused,
                            isFinished = built.isFinished,
                            controllerSource = "tv"
                        )
                    )
                } catch (_: Exception) {}
            }
        }
    }

    private fun startStandaloneTimer() {
        standaloneTickerJob?.cancel()
        standaloneLastTickRealtimeMs = SystemClock.elapsedRealtime()
        standaloneTickerJob = viewModelScope.launch {
            while (isStandaloneWorkout) {
                delay(200)
                val now = SystemClock.elapsedRealtime()
                if (!isPaused) {
                    val delta = (now - standaloneLastTickRealtimeMs).coerceAtLeast(0L)
                    standaloneAccumulatedMs += delta
                    val newSec = (standaloneAccumulatedMs / 1000L).toInt()
                    if (newSec != elapsedWorkoutSeconds) {
                        elapsedWorkoutSeconds = newSec
                        // Actualiza UI local cada segundo; sincroniza por red cada 10 s (además de cada evento real)
                        val shouldPush = (now - lastStandaloneRemotePushElapsedMs) >= 10_000L
                        publishStandaloneLiveState(pushRemote = shouldPush)
                    }
                }
                standaloneLastTickRealtimeMs = now
            }
        }
    }

    /**
     * Registra la serie actual en modo autónomo y activa la cuenta regresiva exacta de descanso.
     */
    fun logStandaloneSet() {
        if (!isStandaloneWorkout || isResting) return

        val routine = activeRoutine
        val currentEx = routine?.exercises?.getOrNull(currentExerciseIndex)
        val activeCfg = getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber)
        activeCfg.weightKg = currentWeightKg
        activeCfg.reps = currentReps
        activeCfg.restSeconds = restSecondsTotal.coerceIn(5, 600)
        lastLoggedStandaloneSetNumber = currentSetNumber

        completedSetsHistory.removeAll {
            it.exerciseId == currentEx?.exercise_id &&
                it.exerciseName == (currentEx?.exercise_name ?: "Ejercicio") &&
                it.setNumber == currentSetNumber
        }
        completedSetsHistory.add(
            CompletedSet(
                setNumber = currentSetNumber,
                targetReps = currentReps,
                completedReps = currentReps,
                weightKg = currentWeightKg,
                exerciseId = currentEx?.exercise_id,
                exerciseName = currentEx?.exercise_name ?: "Ejercicio",
                restSeconds = activeCfg.restSeconds
            )
        )

        TvSoundManager.playCountdownBeep()

        val restDuration = activeCfg.restSeconds
        isResting = true
        restSecondsTotal = restDuration
        restSecondsRemaining = restDuration
        standaloneRestRemainingMs = restDuration * 1000L
        standaloneRestLastTickRealtimeMs = SystemClock.elapsedRealtime()
        publishStandaloneLiveState()

        standaloneRestJob?.cancel()
        standaloneRestJob = viewModelScope.launch {
            while (isResting && standaloneRestRemainingMs > 0L) {
                delay(150)
                val now = SystemClock.elapsedRealtime()
                if (!isPaused) {
                    val delta = (now - standaloneRestLastTickRealtimeMs).coerceAtLeast(0L)
                    standaloneRestRemainingMs = (standaloneRestRemainingMs - delta).coerceAtLeast(0L)
                    val newSec = ((standaloneRestRemainingMs + 999L) / 1000L).toInt()
                    if (newSec != restSecondsRemaining) {
                        restSecondsRemaining = newSec
                        TvSoundManager.checkRestTimerSound(restSecondsRemaining, true)
                        publishStandaloneLiveState()
                    }
                }
                standaloneRestLastTickRealtimeMs = now
            }
            if (isResting && standaloneRestRemainingMs <= 0L) {
                advanceToNextSetOrExercise()
            }
        }
    }

    fun skipStandaloneRest() {
        if (!isStandaloneWorkout || !isResting) return
        standaloneRestJob?.cancel()
        standaloneRestRemainingMs = 0L
        TvSoundManager.playCountdownBeep()
        advanceToNextSetOrExercise()
    }

    private fun advanceToNextSetOrExercise() {
        isResting = false
        val routine = activeRoutine ?: return
        val currentEx = routine.exercises.getOrNull(currentExerciseIndex)
        val maxSets = getTotalSetsForExercise(currentExerciseIndex).coerceAtLeast(1)

        val completedNumbersForEx = completedSetsHistory
            .filter { it.exerciseId == currentEx?.exercise_id && it.exerciseName == (currentEx?.exercise_name ?: "Ejercicio") }
            .map { it.setNumber }
            .toSet()

        // Buscar la siguiente serie pendiente (1..maxSets); si todas ya se cumplieron, avanzar automáticamente al siguiente ejercicio
        val nextPendingSet = (1..maxSets).firstOrNull { !completedNumbersForEx.contains(it) }

        if (nextPendingSet != null) {
            currentSetNumber = nextPendingSet
            loadStandaloneActiveSetConfig()
        } else {
            if (currentExerciseIndex < routine.exercises.size - 1) {
                currentExerciseIndex++
                currentSetNumber = 1
                loadStandaloneActiveSetConfig()
            } else {
                finishStandaloneWorkout()
                return
            }
        }
        publishStandaloneLiveState()
    }

    fun adjustWeight(deltaKg: Double) {
        if (!isStandaloneWorkout || isResting) return
        currentWeightKg = (currentWeightKg + deltaKg).coerceAtLeast(0.0)
        getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).weightKg = currentWeightKg
        publishStandaloneLiveState()
    }

    fun adjustReps(deltaReps: Int) {
        if (!isStandaloneWorkout || isResting) return
        currentReps = (currentReps + deltaReps).coerceAtLeast(1)
        getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).reps = currentReps
        publishStandaloneLiveState()
    }

    fun toggleWorkoutPause() {
        if (isStandaloneWorkout) {
            val now = SystemClock.elapsedRealtime()
            standaloneLastTickRealtimeMs = now
            standaloneRestLastTickRealtimeMs = now
            isPaused = !isPaused
            publishStandaloneLiveState()
        } else {
            sendRemoteCommand("TOGGLE_PAUSE")
        }
    }

    fun nextExercise() {
        if (isStandaloneWorkout) {
            val routine = activeRoutine ?: return
            if (currentExerciseIndex < routine.exercises.size - 1) {
                standaloneRestJob?.cancel()
                isResting = false
                currentExerciseIndex++
                currentSetNumber = 1
                loadStandaloneActiveSetConfig()
                publishStandaloneLiveState()
            }
        } else {
            sendRemoteCommand("NEXT_EXERCISE")
        }
    }

    fun previousExercise() {
        if (isStandaloneWorkout) {
            val routine = activeRoutine ?: return
            if (currentExerciseIndex > 0) {
                standaloneRestJob?.cancel()
                isResting = false
                currentExerciseIndex--
                currentSetNumber = 1
                loadStandaloneActiveSetConfig()
                publishStandaloneLiveState()
            }
        } else {
            sendRemoteCommand("PREV_EXERCISE")
        }
    }

    fun addSetToCurrentExercise() {
        if (isStandaloneWorkout) {
            val currentAdded = exerciseAddedSets[currentExerciseIndex] ?: 0
            exerciseAddedSets[currentExerciseIndex] = currentAdded + 1
            publishStandaloneLiveState()
        } else {
            val live = _uiState.value as? TvUiState.LiveWorkout
            if (live != null) {
                _uiState.value = live.copy(
                    state = live.state.copy(totalSets = live.state.totalSets + 1)
                )
            }
            sendRemoteCommand("ADD_SET")
        }
    }

    fun finishStandaloneWorkout() {
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        val routine = activeRoutine
        val currentEx = routine?.exercises?.getOrNull(currentExerciseIndex)

        val allSets = completedSetsHistory.toMutableList()
        if (!isResting && currentWeightKg > 0 && currentReps > 0) {
            val alreadySaved = allSets.any {
                it.exerciseId == currentEx?.exercise_id && it.setNumber == currentSetNumber
            }
            if (!alreadySaved) {
                allSets.add(
                    CompletedSet(
                        setNumber = currentSetNumber,
                        targetReps = currentReps,
                        completedReps = currentReps,
                        weightKg = currentWeightKg,
                        exerciseId = currentEx?.exercise_id,
                        exerciseName = currentEx?.exercise_name ?: "Ejercicio",
                        restSeconds = restSecondsTotal
                    )
                )
            }
        }

        val totalVolume = allSets.sumOf { it.completedReps * it.weightKg }
        val summary = TvWorkoutSummary(
            totalDurationSeconds = elapsedWorkoutSeconds,
            totalSetsCompleted = allSets.size,
            totalVolumeKg = totalVolume
        )

        TvSoundManager.playWorkoutFinished()

        viewModelScope.launch {
            try {
                val setsPayload = allSets.map { s ->
                    val matchingEx = routine?.exercises?.find { it.exercise_id == s.exerciseId || it.exercise_name == s.exerciseName }
                    val effectiveImage = matchingEx?.let {
                        TvVideoThumbnailManager.resolvePersistedImageUrl(it.exercise_id, it.demo_image_url)
                    } ?: s.exerciseId?.let { exId ->
                        TvVideoThumbnailManager.resolvePersistedImageUrl(exId, null)
                    }
                    TvCompletedSetPayload(
                        exerciseId = s.exerciseId,
                        exerciseName = s.exerciseName ?: "Ejercicio",
                        exerciseImageUrl = effectiveImage,
                        setNumber = s.setNumber,
                        reps = s.completedReps,
                        weightKg = s.weightKg,
                        restSeconds = s.restSeconds,
                        isCompleted = true
                    )
                }
                val req = TvFinishWorkoutSessionRequest(
                    userId = TvSessionStorage.getSession()?.athleteId,
                    sessionId = activeBackendSessionId ?: remoteActiveSession?.id,
                    routineId = routine?.id ?: 0,
                    routineName = routine?.name ?: "Rutina TV",
                    coverImageUrl = routine?.cover_image_url,
                    durationSeconds = elapsedWorkoutSeconds,
                    totalVolumeKg = totalVolume,
                    totalSetsCompleted = allSets.size,
                    source = "tv",
                    notes = if (TvTrainingRepository.isLocalOnlyMode.value) {
                        "Entrenamiento completado en Modo Local (Android TV)"
                    } else {
                        "Entrenamiento completado en Android TV"
                    },
                    sets = setsPayload
                )
                repository.finishWorkoutSession(req)
                repository.refreshMyRoutines(userId = TvSessionStorage.getSession()?.athleteId)
                TvTrainingRepository.triggerHomeSuggestionRefresh()
            } catch (e: Exception) {
                android.util.Log.e("TvViewModel", "Error al guardar sesión de TV en backend: ${e.message}")
            }
        }

        isStandaloneWorkout = false
        activeRoutine = null
        activeBackendSessionId = null
        remoteActiveSession = null
        exerciseAddedSets.clear()
        val finishSid = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        if (!finishSid.isNullOrBlank() && !TvTrainingRepository.isLocalOnlyMode.value) {
            viewModelScope.launch(Dispatchers.IO) {
                try { TvApiClient.getService().resetWorkout(finishSid) } catch (_: Exception) {}
            }
        }

        val athlete = TvOfflineCacheStorage.getLastConnectedAccount() ?: "Justo Maldonado"
        _uiState.value = TvUiState.Summary(
            sessionId = "standalone",
            athleteName = athlete,
            routineName = routine?.name ?: "Rutina TV",
            summary = summary,
            isStandalone = true
        )
    }

    fun deleteWorkoutSession(sessionId: Int) {
        deleteWorkoutSessions(listOf(sessionId))
    }

    fun deleteWorkoutSessions(sessionIds: List<Int>) {
        if (sessionIds.isEmpty()) return
        viewModelScope.launch {
            try {
                val userId = TvSessionStorage.getSession()?.athleteId
                var anyDeleted = false
                for (sessionId in sessionIds.distinct()) {
                    if (repository.deleteWorkoutSession(sessionId, userId = userId)) {
                        anyDeleted = true
                    }
                }
                if (anyDeleted) {
                    val freshHistory = repository.getUserWorkoutHistory(userId = userId)
                    val current = _uiState.value
                    if (current is TvUiState.RoutinesCatalog) {
                        _uiState.value = current.copy(historyItems = freshHistory)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("TvViewModel", "Error al borrar sesiones de TV: ${e.message}")
            }
        }
    }

    /**
     * Termina el entrenamiento autónomo en TV SIN guardar el registro en el historial.
     */
    fun discardStandaloneWorkout() {
        val prevBackendId = activeBackendSessionId ?: remoteActiveSession?.id
        val userId = TvSessionStorage.getSession()?.athleteId
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        standaloneRestRemainingMs = 0L
        isResting = false
        isPaused = false
        isStandaloneWorkout = false
        activeRoutine = null
        activeBackendSessionId = null
        remoteActiveSession = null
        completedSetsHistory.clear()
        exerciseAddedSets.clear()
        standaloneSetConfigs.clear()
        TvSessionStorage.saveLastLiveWorkoutSnapshot(null)

        val sid = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        if (!TvTrainingRepository.isLocalOnlyMode.value) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    repository.cancelWorkoutSession(userId = userId, sessionId = prevBackendId)
                } catch (_: Exception) {}
                if (!sid.isNullOrBlank()) {
                    try { TvApiClient.getService().resetWorkout(sid) } catch (_: Exception) {}
                }
            }
        }
        openRoutinesCatalog()
    }

    fun exitWorkoutToCatalog() {
        openRoutinesCatalog()
    }

    fun modifyWeight(delta: Double) {
        val current = if (isStandaloneWorkout) currentWeightKg else {
            (_uiState.value as? TvUiState.LiveWorkout)?.state?.weightKg ?: currentWeightKg
        }
        val newWeight = maxOf(0.0, current + delta)
        currentWeightKg = Math.round(newWeight * 10.0) / 10.0
        if (isStandaloneWorkout) {
            getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).weightKg = currentWeightKg
            publishStandaloneLiveState()
        } else {
            val live = (_uiState.value as? TvUiState.LiveWorkout)
            if (live != null) {
                _uiState.value = live.copy(state = live.state.copy(weightKg = currentWeightKg))
            }
            sendRemoteCommand("SET_WEIGHT:${currentWeightKg}")
        }
    }

    fun modifyReps(delta: Int) {
        val current = if (isStandaloneWorkout) currentReps else {
            (_uiState.value as? TvUiState.LiveWorkout)?.state?.reps ?: currentReps
        }
        val newReps = maxOf(1, current + delta)
        currentReps = newReps
        if (isStandaloneWorkout) {
            getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).reps = currentReps
            publishStandaloneLiveState()
        } else {
            val live = (_uiState.value as? TvUiState.LiveWorkout)
            if (live != null) {
                _uiState.value = live.copy(state = live.state.copy(reps = currentReps))
            }
            sendRemoteCommand("SET_REPS:${currentReps}")
        }
    }

    /**
     * Ajusta el tiempo de descanso en segundos (±15s):
     * - Antes de registrar la serie: modifica el descanso configurado únicamente para la serie actual.
     * - Durante la cuenta atrás de descanso: agrega o quita segundos en vivo mientras corre y actualiza
     *   el descanso recordado únicamente de la serie recién registrada (sin alterar la siguiente serie).
     */
    fun modifyRestSeconds(deltaSeconds: Int) {
        if (isStandaloneWorkout) {
            if (isResting) {
                val newRemainingMs = (standaloneRestRemainingMs + deltaSeconds * 1000L).coerceAtLeast(0L)
                if (newRemainingMs <= 0L) {
                    skipStandaloneRest()
                    return
                }
                standaloneRestRemainingMs = newRemainingMs
                standaloneRestLastTickRealtimeMs = SystemClock.elapsedRealtime()
                val newRemainingSec = ((newRemainingMs + 999L) / 1000L).toInt()
                restSecondsRemaining = newRemainingSec
                val newTotal = (restSecondsTotal + deltaSeconds).coerceIn(maxOf(5, newRemainingSec), 600)
                restSecondsTotal = newTotal
                getOrInitStandaloneSetConfig(currentExerciseIndex, lastLoggedStandaloneSetNumber).restSeconds = newTotal
                val currentEx = activeRoutine?.exercises?.getOrNull(currentExerciseIndex)
                val histIdx = completedSetsHistory.indexOfLast {
                    it.exerciseId == currentEx?.exercise_id &&
                        it.exerciseName == (currentEx?.exercise_name ?: "Ejercicio") &&
                        it.setNumber == lastLoggedStandaloneSetNumber
                }
                if (histIdx >= 0) {
                    completedSetsHistory[histIdx] = completedSetsHistory[histIdx].copy(restSeconds = newTotal)
                }
                publishStandaloneLiveState()
            } else {
                val nextRest = (restSecondsTotal + deltaSeconds).coerceIn(5, 600)
                restSecondsTotal = nextRest
                restSecondsRemaining = nextRest
                getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).restSeconds = nextRest
                publishStandaloneLiveState()
            }
        } else {
            val live = _uiState.value as? TvUiState.LiveWorkout
            if (live != null) {
                val st = live.state
                if (st.isResting) {
                    val nextRem = (st.restSecondsRemaining + deltaSeconds).coerceAtLeast(0)
                    if (nextRem <= 0) {
                        _uiState.value = live.copy(state = st.copy(isResting = false, restSecondsRemaining = 0))
                    } else {
                        val nextTotal = (st.restSecondsTotal + deltaSeconds).coerceIn(maxOf(5, nextRem), 600)
                        _uiState.value = live.copy(
                            state = st.copy(restSecondsRemaining = nextRem, restSecondsTotal = nextTotal)
                        )
                    }
                    sendRemoteCommand("ADJUST_REST:$deltaSeconds")
                } else {
                    val nextRest = (st.restSecondsTotal + deltaSeconds).coerceIn(5, 600)
                    _uiState.value = live.copy(
                        state = st.copy(restSecondsTotal = nextRest, restSecondsRemaining = nextRest)
                    )
                    sendRemoteCommand("SET_REST:$nextRest")
                }
            } else {
                sendRemoteCommand("ADJUST_REST:$deltaSeconds")
            }
        }
    }

    /**
     * Selecciona una serie específica (S1..Sn). Si la serie ya estaba completada, la reabre
     * para poder repetirla y corregir peso/reps/descanso si se registró por error.
     */
    fun selectSetNumber(setNumber: Int) {
        if (isStandaloneWorkout) {
            val maxSets = getTotalSetsForExercise(currentExerciseIndex).coerceAtLeast(1)
            val targetSet = setNumber.coerceIn(1, maxSets)
            val currentEx = activeRoutine?.exercises?.getOrNull(currentExerciseIndex)

            if (isResting) {
                standaloneRestJob?.cancel()
                standaloneRestRemainingMs = 0L
                isResting = false
            }

            val previousEntry = completedSetsHistory.firstOrNull {
                it.exerciseId == currentEx?.exercise_id &&
                    it.exerciseName == (currentEx?.exercise_name ?: "Ejercicio") &&
                    it.setNumber == targetSet
            }
            val cfg = getOrInitStandaloneSetConfig(currentExerciseIndex, targetSet)
            if (previousEntry != null) {
                completedSetsHistory.remove(previousEntry)
                cfg.weightKg = previousEntry.weightKg
                cfg.reps = previousEntry.completedReps
                if (previousEntry.restSeconds > 0) {
                    cfg.restSeconds = previousEntry.restSeconds
                }
            }

            currentSetNumber = targetSet
            loadStandaloneActiveSetConfig()
            publishStandaloneLiveState()
        } else {
            val live = _uiState.value as? TvUiState.LiveWorkout
            if (live != null) {
                val st = live.state
                val targetSet = setNumber.coerceIn(1, st.totalSets.coerceAtLeast(1))
                val updatedCompleted = st.completedSetNumbers.filter { it != targetSet }
                _uiState.value = live.copy(
                    state = st.copy(
                        currentSetNumber = targetSet,
                        isResting = false,
                        completedSetNumbers = updatedCompleted,
                        completedSetsCount = if (st.completedSetNumbers.isNotEmpty()) updatedCompleted.size else st.completedSetsCount
                    )
                )
            }
            sendRemoteCommand("SELECT_SET:$setNumber")
        }
    }

    fun refreshCatalogRoutines() {
        viewModelScope.launch {
            try {
                val current = _uiState.value
                val cat = (current as? TvUiState.RoutinesCatalog)?.selectedCategory
                val diff = (current as? TvUiState.RoutinesCatalog)?.selectedDifficulty
                if (!TvTrainingRepository.isLocalOnlyMode.value) {
                    repository.syncFullOfflineSnapshot(athleteId = TvSessionStorage.getSession()?.athleteId)
                }
                val fresh = repository.getWorkouts(difficultyLevel = diff, category = cat)
                if (current is TvUiState.RoutinesCatalog) {
                    val newSelected = fresh.find { it.id == current.selectedRoutine?.id } ?: fresh.firstOrNull()
                    _uiState.value = current.copy(
                        routines = fresh,
                        selectedRoutine = newSelected
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("TvViewModel", "Error al refrescar rutinas en tiempo real: ${e.message}")
            }
        }
    }

    /**
     * Aplica un estado recibido en tiempo real del móvil (vía SSE instantáneo o polling de respaldo)
     * rechazando paquetes viejos fuera de orden para que los tiempos jamás salten hacia atrás.
     */
    private fun applyCompanionLiveState(sessionId: String, athlete: String, liveState: TvLiveWorkoutState) {
        // Nunca confundir el estado propio publicado por la TV autónoma con un entrenamiento en Modo Monitor del móvil
        if (liveState.controllerSource == "tv") return
        if (isStandaloneWorkout) {
            // Si la TV está en modo offline/local no interrumpirla; si está vinculada y el móvil
            // tomó el control de la sesión (ej. pulsó "Reanudar" en móvil), ceder suavemente a Modo Monitor.
            if (TvTrainingRepository.isLocalOnlyMode.value || liveState.isFinished) return
            standaloneTickerJob?.cancel()
            standaloneRestJob?.cancel()
            isStandaloneWorkout = false
            activeRoutine = null
        }

        // Si cambió de rutina o comenzó una nueva sesión, reiniciar contador de secuencia
        if (liveState.routineName != lastAppliedRoutineName || (liveState.clientSeq > 0 && liveState.clientSeq < lastAppliedClientSeq && liveState.elapsedWorkoutSeconds <= 2)) {
            lastAppliedClientSeq = 0L
            lastFinishedCelebrated = false
            lastAppliedRoutineName = liveState.routineName
        }

        // Descartar paquetes retrasados de polling HTTP si SSE ya aplicó una secuencia posterior
        if (liveState.clientSeq > 0L && lastAppliedClientSeq > 0L && liveState.clientSeq < lastAppliedClientSeq && !liveState.isFinished) {
            return
        }
        if (liveState.clientSeq > 0L) {
            lastAppliedClientSeq = liveState.clientSeq
        }

        lastCompanionUpdateElapsedMs = SystemClock.elapsedRealtime()
        hasCelebratedConnection = true

        // Si el entrenamiento fue cancelado/terminado sin resumen, regresar limpiamente al catálogo
        if (liveState.isFinished && liveState.summary == null) {
            lastAppliedClientSeq = 0L
            lastFinishedCelebrated = false
            TvSessionStorage.saveLastLiveWorkoutSnapshot(null)
            openRoutinesCatalog()
            return
        }

        if (liveState.isFinished && liveState.summary != null) {
            TvSessionStorage.saveLastLiveWorkoutSnapshot(null)
            if (!lastFinishedCelebrated) {
                lastFinishedCelebrated = true
                TvSoundManager.playWorkoutFinished()
                viewModelScope.launch {
                    try {
                        repository.refreshMyRoutines(userId = TvSessionStorage.getSession()?.athleteId)
                        TvTrainingRepository.triggerHomeSuggestionRefresh()
                    } catch (_: Exception) {}
                }
            }
            _uiState.value = TvUiState.Summary(
                sessionId = sessionId,
                athleteName = athlete,
                routineName = liveState.routineName,
                summary = liveState.summary,
                isStandalone = false
            )
            return
        }

        lastFinishedCelebrated = false
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastLiveSnapshotSavedAtMs > 4000L) {
            lastLiveSnapshotSavedAtMs = nowElapsed
            TvSessionStorage.saveLastLiveWorkoutSnapshot(liveState)
        }
        TvSoundManager.checkRestTimerSound(liveState.restSecondsRemaining, liveState.isResting)
        _uiState.value = TvUiState.LiveWorkout(
            sessionId = sessionId,
            athleteName = athlete,
            state = liveState,
            isStandalone = false
        )
    }

    /**
     * Canal principal Server-Sent Events (SSE) hacia el backend para recibir cambios del móvil
     * en <20ms de forma verdaderamente instantánea.
     */
    private fun startSseStream(sessionId: String) {
        sseJob?.cancel()
        sseJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val base = TvApiClient.baseUrl.trimEnd('/')
                val url = "$base/tv/stream/$sessionId"
                var call: okhttp3.Call? = null
                try {
                    val request = Request.Builder()
                        .url(url)
                        .header("Accept", "text/event-stream")
                        .header("Cache-Control", "no-cache")
                        .build()
                    call = sseOkHttpClient.newCall(request)
                    call.execute().use { response ->
                        if (!response.isSuccessful || response.body == null) {
                            isSseConnected = false
                            if (response.code == 404) {
                                android.util.Log.w("TvViewModel", "SSE TV devolvió 404 para sesión inexistente ($sessionId); deteniendo reconexión.")
                                return@launch
                            }
                            delay(1500)
                            return@use
                        }
                        isSseConnected = true
                        val reader = BufferedReader(InputStreamReader(response.body!!.byteStream()))
                        var eventName = ""
                        val dataBuilder = StringBuilder()

                        while (isActive) {
                            val line = reader.readLine() ?: break
                            when {
                                line.startsWith("event:") -> {
                                    eventName = line.removePrefix("event:").trim()
                                }
                                line.startsWith("data:") -> {
                                    if (dataBuilder.isNotEmpty()) dataBuilder.append('\n')
                                    dataBuilder.append(line.removePrefix("data:").trim())
                                }
                                line.isBlank() -> {
                                    if (eventName.isNotEmpty() && dataBuilder.isNotEmpty()) {
                                        val ev = eventName
                                        val raw = dataBuilder.toString()
                                        withContext(Dispatchers.Main) {
                                            handleSseEvent(sessionId, ev, raw)
                                        }
                                    }
                                    eventName = ""
                                    dataBuilder.setLength(0)
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    isSseConnected = false
                    call?.cancel()
                    throw e
                } catch (e: Exception) {
                    isSseConnected = false
                    android.util.Log.d("TvViewModel", "SSE TV reconectando: ${e.message}")
                }
                delay(1500)
            }
        }
    }

    private fun sanitizeOrientationName(raw: String?): String? {
        val cleaned = raw?.trim()
        return if (cleaned.isNullOrBlank() || cleaned.equals("null", ignoreCase = true)) null else cleaned
    }

    private fun applyRemoteRotation(rotateCount: Int, rawOrientation: String?, isInitialSnapshot: Boolean = false) {
        if (rotateCount < 0) return
        if (lastAppliedRotateCount == -1) {
            lastAppliedRotateCount = rotateCount
            return
        }
        if (rotateCount <= lastAppliedRotateCount) return

        val steps = (rotateCount - lastAppliedRotateCount).coerceAtMost(TvDisplayOrientation.entries.size)
        lastAppliedRotateCount = rotateCount

        val targetName = sanitizeOrientationName(rawOrientation)
        val target = targetName?.let { name -> TvDisplayOrientation.entries.find { it.name == name } }
        if (target != null) {
            setOrientation(target)
        } else if (!isInitialSnapshot || steps > 0) {
            repeat(steps) {
                cycleOrientation()
            }
        }
    }

    private fun handleSseEvent(sessionId: String, eventName: String, dataJson: String) {
        try {
            val obj = JSONObject(dataJson)
            when (eventName) {
                "init", "state" -> {
                    val athlete = obj.optString("athleteName", "")
                        .ifBlank { obj.optString("pairedAthleteName", "") }
                        .ifBlank { TvOfflineCacheStorage.getLastConnectedAccount() ?: "Atleta Kynectia" }

                    if (eventName == "init") {
                        val rot = obj.optInt("rotateCount", -1)
                        val initOrient = if (!obj.isNull("orientation")) obj.optString("orientation", "") else null
                        applyRemoteRotation(rot, initOrient, isInitialSnapshot = true)
                        if (!obj.isNull("themeMode")) {
                            TvThemeManager.applyThemeModeKey(getApplication(), obj.optString("themeMode", ""))
                        }
                        if (!obj.isNull("uiTheme")) {
                            TvThemeManager.applyVisualThemeKey(getApplication(), obj.optString("uiTheme", ""))
                        }
                        val initMediaObj = obj.optJSONObject("mediaState")
                        if (initMediaObj != null) {
                            val mediaPayload = sseJson.decodeFromString<TvMediaNowPlayingPayload>(initMediaObj.toString())
                            TvMusicControlManager.applyRemoteMediaState(mediaPayload)
                        }
                    }

                    val stateObj = obj.optJSONObject("state")
                    if (stateObj != null) {
                        val liveState = sseJson.decodeFromString<TvLiveWorkoutState>(stateObj.toString())
                        applyCompanionLiveState(sessionId, athlete, liveState)
                    }
                }
                "body_progress" -> {
                    val ver = obj.optLong("bodyProgressVersion", 0L)
                    if (ver > 0L) {
                        lastBodyProgressVersion = ver
                    }
                    TvTrainingRepository.bumpBodyProgressRefresh()
                }
                "reminders" -> {
                    val ver = obj.optLong("remindersVersion", 0L)
                    if (ver > 0L) {
                        lastRemindersVersion = ver
                    }
                    TvTrainingRepository.bumpRemindersRefresh()
                }
                "nutrition" -> {
                    val ver = obj.optLong("nutritionVersion", 0L)
                    if (ver > 0L) {
                        lastNutritionVersion = ver
                    }
                    TvTrainingRepository.bumpNutritionRefresh()
                }
                "ble_scale" -> {
                    val mac = if (obj.isNull("mac_address")) null else obj.optString("mac_address", "").ifBlank { null }
                    val name = if (obj.isNull("name")) null else obj.optString("name", "").ifBlank { null }
                    com.kynectia.tv.bluetooth.TvOkokScaleBleManager.applyRemotePairedScale(
                        getApplication(),
                        macAddress = mac,
                        name = name
                    )
                    val ver = obj.optLong("bodyProgressVersion", 0L)
                    if (ver > 0L) {
                        lastBodyProgressVersion = ver
                    }
                    TvTrainingRepository.bumpBodyProgressRefresh()
                }
                "active_session" -> {
                    val activeObj = obj.optJSONObject("activeSession")
                    val parsed = if (activeObj != null) {
                        sseJson.decodeFromString<TvActiveWorkoutSessionData>(activeObj.toString())
                    } else {
                        null
                    }
                    applyRemoteActiveSession(parsed)
                }
                "my_routines" -> {
                    val myObj = obj.optJSONObject("myRoutines")
                    if (myObj != null) {
                        val parsed = sseJson.decodeFromString<TvMyRoutinesResponse>(myObj.toString())
                        TvTrainingRepository.applyRemoteMyRoutines(parsed)
                    }
                }
                "reset" -> {
                    lastAppliedClientSeq = 0L
                    lastFinishedCelebrated = false
                    remoteActiveSession = null
                    TvSessionStorage.saveLastLiveWorkoutSnapshot(null)
                    if (isStandaloneWorkout && !TvTrainingRepository.isLocalOnlyMode.value) {
                        standaloneTickerJob?.cancel()
                        standaloneRestJob?.cancel()
                        standaloneRestRemainingMs = 0L
                        isResting = false
                        isPaused = false
                        isStandaloneWorkout = false
                        activeRoutine = null
                        activeBackendSessionId = null
                        completedSetsHistory.clear()
                        exerciseAddedSets.clear()
                        standaloneSetConfigs.clear()
                        openPreferredPairedHome()
                        return
                    }
                    val current = _uiState.value
                    if ((current is TvUiState.LiveWorkout && !current.isStandalone) ||
                        (current is TvUiState.Summary && !current.isStandalone)
                    ) {
                        openPreferredPairedHome()
                    } else if (current is TvUiState.RoutinesCatalog && current.activeSessionRoutine != null) {
                        _uiState.value = current.copy(activeSessionRoutine = null)
                    }
                }
                "rotate" -> {
                    val rot = obj.optInt("rotateCount", -1)
                    val orient = if (!obj.isNull("orientation")) obj.optString("orientation", "") else null
                    applyRemoteRotation(rot, orient, isInitialSnapshot = false)
                }
                "theme" -> {
                    if (!obj.isNull("themeMode")) {
                        TvThemeManager.applyThemeModeKey(getApplication(), obj.optString("themeMode", ""))
                    }
                    if (!obj.isNull("uiTheme")) {
                        TvThemeManager.applyVisualThemeKey(getApplication(), obj.optString("uiTheme", ""))
                    }
                }
                "media" -> {
                    val action = obj.optString("action", "")
                    if (action.isNotBlank()) {
                        TvMusicControlManager.executeAction(getApplication(), action)
                    }
                }
                "media_state" -> {
                    val mediaPayload = sseJson.decodeFromString<TvMediaNowPlayingPayload>(dataJson)
                    TvMusicControlManager.applyRemoteMediaState(mediaPayload)
                }
                "start_routine" -> {
                    val cmdId = obj.optString("id", "")
                    val rId = obj.optInt("routineId", -1)
                    if (rId > 0) {
                        handleIncomingTvCommand(cmdId, "START_ROUTINE:$rId")
                    }
                }
                "show_exercise" -> {
                    val cmdId = obj.optString("id", "")
                    val exId = obj.optInt("exerciseId", -1)
                    if (exId > 0) {
                        handleIncomingTvCommand(cmdId, "SHOW_EXERCISE:$exId")
                    }
                }
                "show_muscle_exercises" -> {
                    val cmdId = obj.optString("id", "")
                    val muscle = obj.optString("muscleName", "").trim()
                    if (muscle.isNotBlank()) {
                        handleIncomingTvCommand(cmdId, "SHOW_MUSCLE_EXERCISES:$muscle")
                    }
                }
                "command" -> {
                    handleIncomingTvCommand(
                        obj.optString("id", ""),
                        obj.optString("command", "")
                    )
                }
                "paired" -> {
                    val athlete = obj.optString("pairedAthleteName", "").ifBlank { "Atleta Kynectia" }
                    val athleteId = if (!obj.isNull("pairedAthleteId")) obj.optInt("pairedAthleteId", -1).takeIf { it > 0 } else null
                    if (!obj.isNull("themeMode")) {
                        TvThemeManager.applyThemeModeKey(getApplication(), obj.optString("themeMode", ""))
                    }
                    TvTrainingRepository.setLocalOnlyMode(false)
                    TvTrainingRepository.setOfflineMode(false)
                    TvSessionStorage.updatePairedStatus(isPaired = true, athleteName = athlete, athleteId = athleteId)
                    hasSyncedOfflineSnapshotForSession = true
                    viewModelScope.launch {
                        repository.syncFullOfflineSnapshot(athleteId = athleteId)
                        refreshCatalogRoutines()
                    }
                    if (!hasCelebratedConnection) {
                        hasCelebratedConnection = true
                        TvSoundManager.playConnectedSound()
                    }
                    if (_uiState.value is TvUiState.Pairing) {
                        openRoutinesCatalog()
                    }
                }
                "unpaired" -> {
                    hasCelebratedConnection = false
                    hasSyncedOfflineSnapshotForSession = false
                    lastAppliedClientSeq = 0L
                    // Conservar rutinas, ejercicios, videos e historial locales en TvOfflineCacheStorage para Modo Local
                    TvSessionStorage.clearSession()
                    isStandaloneWorkout = false
                    standaloneTickerJob?.cancel()
                    standaloneRestJob?.cancel()
                    val newPin = obj.optString("pinCode", "")
                    val newQr = obj.optString("qrPayload", "")
                    if (newPin.isNotBlank()) {
                        _uiState.value = TvUiState.Pairing(
                            sessionId = sessionId,
                            pinCode = newPin,
                            qrPayload = newQr.ifBlank { "kynectia://tv-pair?sessionId=$sessionId&pin=$newPin" }
                        )
                    } else {
                        createTvSession()
                    }
                }
                "not_found" -> {
                    hasSyncedOfflineSnapshotForSession = false
                    // Conservar datos locales para Modo Local; solo reiniciar la sesión de vinculación
                    TvSessionStorage.clearSession()
                    createTvSession()
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("TvViewModel", "Error procesando evento SSE ($eventName): ${e.message}")
        }
    }

    /**
     * Procesa comandos entrantes para la TV autónoma (provenientes de Alexa por SSE o polling de respaldo)
     * con deduplicación estricta por ID para evitar ejecuciones duplicadas.
     */
    private fun handleIncomingTvCommand(id: String, rawCmd: String) {
        val cmd = rawCmd.trim()
        if (cmd.isBlank()) return
        if (id.isNotBlank()) {
            if (!processedTvCommandIds.add(id)) return
            if (processedTvCommandIds.size > 150) {
                val iter = processedTvCommandIds.iterator()
                repeat(50) {
                    if (iter.hasNext()) {
                        iter.next()
                        iter.remove()
                    }
                }
            }
        }

        if (cmd.startsWith("START_ROUTINE:", ignoreCase = true)) {
            val rId = cmd.substringAfter(":").toIntOrNull()
            val cur = _uiState.value
            if (rId != null && rId > 0 && !isStandaloneWorkout && cur !is TvUiState.LiveWorkout) {
                startStandaloneWorkoutById(rId)
            }
            return
        }

        if (cmd.startsWith("SHOW_EXERCISE:", ignoreCase = true)) {
            val exId = cmd.substringAfter(":").toIntOrNull()
            if (exId != null && exId > 0) {
                com.kynectia.tv.ui.common.TvRemoteExerciseController.openExercise(exId)
            }
            return
        }

        if (cmd.startsWith("SHOW_MUSCLE_EXERCISES:", ignoreCase = true)) {
            val muscle = cmd.substringAfter(":").trim()
            if (muscle.isNotBlank()) {
                com.kynectia.tv.ui.common.TvRemoteExerciseController.openMuscleExercises(muscle)
            }
            return
        }

        if (!isStandaloneWorkout) return

        when {
            cmd == "LOG_SET" -> if (isResting) skipStandaloneRest() else logStandaloneSet()
            cmd == "SKIP_REST" -> if (isResting) skipStandaloneRest() else logStandaloneSet()
            cmd == "NEXT_EXERCISE" -> nextExercise()
            cmd == "PREV_EXERCISE" -> previousExercise()
            cmd == "TOGGLE_PAUSE" -> toggleWorkoutPause()
            cmd == "ADD_SET" -> addSetToCurrentExercise()
            cmd == "FINISH_WORKOUT" -> finishStandaloneWorkout()
            cmd == "DISCARD_WORKOUT" -> discardStandaloneWorkout()
            cmd.startsWith("SET_WEIGHT:") -> {
                val w = cmd.substringAfter("SET_WEIGHT:").toDoubleOrNull()
                if (w != null) {
                    currentWeightKg = maxOf(0.0, Math.round(w * 10.0) / 10.0)
                    getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).weightKg = currentWeightKg
                    publishStandaloneLiveState()
                }
            }
            cmd.startsWith("SET_REPS:") -> {
                val r = cmd.substringAfter("SET_REPS:").toIntOrNull()
                if (r != null) {
                    currentReps = maxOf(1, r)
                    getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).reps = currentReps
                    publishStandaloneLiveState()
                }
            }
            cmd.startsWith("SET_REST:") -> {
                val sec = cmd.substringAfter("SET_REST:").toIntOrNull()
                if (sec != null) {
                    val clamped = sec.coerceIn(5, 600)
                    restSecondsTotal = clamped
                    if (!isResting) restSecondsRemaining = clamped
                    getOrInitStandaloneSetConfig(currentExerciseIndex, currentSetNumber).restSeconds = clamped
                    publishStandaloneLiveState()
                }
            }
            cmd.startsWith("ADJUST_REST:") -> {
                val delta = cmd.substringAfter("ADJUST_REST:").toIntOrNull()
                if (delta != null) modifyRestSeconds(delta)
            }
            cmd.startsWith("SELECT_SET:") -> {
                val sn = cmd.substringAfter("SELECT_SET:").toIntOrNull()
                if (sn != null && sn >= 1) selectSetNumber(sn)
            }
        }
    }

    fun restoreOrInitSession() {
        sseJob?.cancel()
        pollingJob?.cancel()
        localTickerJob?.cancel()
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        isStandaloneWorkout = false
        isSseConnected = false
        lastAppliedClientSeq = 0L
        lastFinishedCelebrated = false
        lastAppliedRotateCount = -1
        hasCelebratedConnection = false
        _uiState.value = TvUiState.Loading

        val saved = TvSessionStorage.getSession()
        val lastAccount = TvOfflineCacheStorage.getLastConnectedAccount()

        if (saved != null && saved.isPaired && !saved.sessionId.isBlank()) {
            currentSessionId = saved.sessionId
            hasCelebratedConnection = true
            TvTrainingRepository.setLocalOnlyMode(false)
            startSseStream(saved.sessionId)
            startPolling(saved.sessionId)
            startLocalTicker()
            val recentLive = TvSessionStorage.getRecentLiveWorkoutSnapshot()
            if (recentLive != null && !recentLive.isFinished) {
                val athlete = saved.athleteName ?: lastAccount ?: "Atleta Kynectia"
                lastCompanionUpdateElapsedMs = SystemClock.elapsedRealtime()
                _uiState.value = TvUiState.LiveWorkout(
                    sessionId = saved.sessionId,
                    athleteName = athlete,
                    state = recentLive,
                    isStandalone = false
                )
            } else {
                openPreferredPairedHome()
            }
            return
        }

        if (saved == null &&
            TvSessionStorage.getDisplayMode() == TvSessionStorage.MODE_LOCAL &&
            TvOfflineCacheStorage.hasOfflineData()
        ) {
            openLocalMode()
            return
        }

        if (saved != null && !saved.sessionId.isBlank()) {
            viewModelScope.launch {
                try {
                    val service = TvApiClient.getService()
                    val response = service.getSessionStatus(saved.sessionId)
                    if (response.success && response.data != null) {
                        val status = response.data
                        currentSessionId = status.sessionId
                        val athlete = status.pairedAthleteName ?: saved.athleteName ?: "Atleta"

                        if (status.isPaired) {
                            TvTrainingRepository.setLocalOnlyMode(false)
                            TvSessionStorage.updatePairedStatus(
                                isPaired = true,
                                athleteName = athlete,
                                athleteId = status.pairedAthleteId,
                                sessionId = status.sessionId,
                                pinCode = status.pinCode,
                                qrPayload = status.qrPayload
                            )
                            hasCelebratedConnection = true
                            startSseStream(status.sessionId)
                            startPolling(status.sessionId)
                            startLocalTicker()
                            openPreferredPairedHome()
                        } else {
                            // Conservar el catálogo/videos locales para Modo Local; solo limpiar la sesión no vinculada
                            TvSessionStorage.clearSession()
                            _uiState.value = TvUiState.Pairing(
                                sessionId = status.sessionId,
                                pinCode = status.pinCode,
                                qrPayload = status.qrPayload ?: saved.qrPayload.ifBlank {
                                    "kynectia://tv-pair?sessionId=${status.sessionId}&pin=${status.pinCode}"
                                }
                            )
                            startSseStream(status.sessionId)
                            startPolling(status.sessionId)
                            startLocalTicker()
                        }
                    } else {
                        createTvSession()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (lastAccount != null || TvOfflineCacheStorage.hasOfflineData()) {
                        openLocalMode()
                    } else {
                        createTvSession()
                    }
                }
            }
            return
        }

        createTvSession()
    }

    fun continueInGuestMode() {
        openLocalMode()
    }

    fun forceNewTvSession() {
        TvSessionStorage.clearSession()
        createTvSession()
    }

    fun createTvSession() {
        sseJob?.cancel()
        pollingJob?.cancel()
        localTickerJob?.cancel()
        isSseConnected = false
        lastAppliedClientSeq = 0L
        lastFinishedCelebrated = false
        lastAppliedRotateCount = -1
        hasCelebratedConnection = false
        _uiState.value = TvUiState.Loading

        viewModelScope.launch {
            try {
                val service = TvApiClient.getService()
                val response = service.createSession()
                if (response.success && response.data != null) {
                    val session = response.data
                    currentSessionId = session.sessionId
                    TvSessionStorage.saveSession(
                        sessionId = session.sessionId,
                        pinCode = session.pinCode,
                        qrPayload = session.qrPayload,
                        isPaired = false
                    )
                    _uiState.value = TvUiState.Pairing(
                        sessionId = session.sessionId,
                        pinCode = session.pinCode,
                        qrPayload = session.qrPayload
                    )
                    startSseStream(session.sessionId)
                    startPolling(session.sessionId)
                    startLocalTicker()
                } else {
                    openLocalMode()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                openLocalMode()
            }
        }
    }

    /**
     * Sondeo de respaldo y salud de cuenta (usuario desactivado, versiones de rutinas/ejercicios,
     * rutinas personalizadas del móvil y fallback si el SSE se interrumpe temporalmente).
     */
    private fun startPolling(sessionId: String) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            val service = TvApiClient.getService()
            while (true) {
                try {
                    val res = service.getSessionStatus(sessionId)
                    if (res.success && res.data != null) {
                        val status = res.data
                        val athlete = if (!status.pairedAthleteName.isNullOrBlank()) {
                            status.pairedAthleteName
                        } else {
                            TvOfflineCacheStorage.getLastConnectedAccount() ?: "Atleta Kynectia"
                        }

                        applyRemoteRotation(status.rotateCount, status.orientation)
                        if (status.isPaired && !status.themeMode.isNullOrBlank()) {
                            TvThemeManager.applyThemeModeKey(getApplication(), status.themeMode)
                        }
                        if (status.isPaired && !status.uiTheme.isNullOrBlank()) {
                            TvThemeManager.applyVisualThemeKey(getApplication(), status.uiTheme)
                        }
                        status.mediaState?.let { TvMusicControlManager.applyRemoteMediaState(it) }
                        status.tvCommands?.forEach { tvCmd ->
                            handleIncomingTvCommand(tvCmd.id, tvCmd.command)
                        }

                        if (status.isPaired) {
                            TvTrainingRepository.setLocalOnlyMode(false)
                            _isUserDeactivated.value = !status.isPairedUserActive
                            status.subscription?.let { TvTrainingRepository.updateUserSubscription(it) }
                            val prevAthleteId = TvSessionStorage.getAthleteId()
                            val prevIsDev = TvTrainingRepository.isDeveloperAccount.value
                            val nextIsDev = status.pairedAthleteIsDeveloper ||
                                status.pairedAthleteUserType.equals("desarrollador", ignoreCase = true)
                            val athleteChanged = prevAthleteId != null &&
                                status.pairedAthleteId != null &&
                                prevAthleteId != status.pairedAthleteId
                            TvTrainingRepository.applyRemoteAccountMeta(
                                isDeveloper = nextIsDev,
                                avatarUrl = status.pairedAthleteAvatarUrl
                            )
                            if (athleteChanged || (prevIsDev && !nextIsDev)) {
                                TvMusicControlManager.clearSessionMediaState(getApplication())
                            } else if (nextIsDev && !prevIsDev) {
                                TvMusicControlManager.setControlTarget(
                                    com.kynectia.tv.music.TvMusicControlTarget.AUTO
                                )
                                TvMusicControlManager.refreshState(getApplication())
                            }
                            applyRemoteActiveSession(status.activeSession)
                            val remoteMyIds = status.myRoutineIds
                            if (remoteMyIds != null && remoteMyIds != TvTrainingRepository.myRoutinesState.value.routineIds) {
                                TvTrainingRepository.applyRemoteMyRoutineIds(remoteMyIds)
                                viewModelScope.launch {
                                    repository.refreshMyRoutines(userId = status.pairedAthleteId)
                                }
                            }
                            TvSessionStorage.updatePairedStatus(
                                isPaired = true,
                                athleteName = athlete,
                                athleteId = status.pairedAthleteId,
                                sessionId = status.sessionId,
                                pinCode = status.pinCode,
                                qrPayload = status.qrPayload
                            )
                            val prevCustomIds = repository.cachedWorkouts.value.filter { it.is_custom }.map { it.id }.toSet()
                            val newCustomIds = (status.userRoutines ?: emptyList()).map { it.id }.toSet()
                            val userRoutinesChanged = prevCustomIds != newCustomIds
                            if (status.userRoutines != null && (userRoutinesChanged || !hasSyncedOfflineSnapshotForSession)) {
                                hasSyncedOfflineSnapshotForSession = true
                                viewModelScope.launch {
                                    repository.syncFullOfflineSnapshot(
                                        athleteId = status.pairedAthleteId,
                                        userCustomRoutines = status.userRoutines
                                    )
                                    if (userRoutinesChanged) {
                                        refreshCatalogRoutines()
                                    }
                                }
                            } else if (!hasSyncedOfflineSnapshotForSession) {
                                hasSyncedOfflineSnapshotForSession = true
                                viewModelScope.launch {
                                    repository.syncFullOfflineSnapshot(athleteId = status.pairedAthleteId)
                                }
                            }
                        } else {
                            _isUserDeactivated.value = false
                        }

                        if (status.routinesVersion > 0L) {
                            if (lastRoutinesVersion != 0L && status.routinesVersion > lastRoutinesVersion) {
                                refreshCatalogRoutines()
                            }
                            lastRoutinesVersion = status.routinesVersion
                        }

                        if (status.exercisesVersion > 0L) {
                            if (lastExercisesVersion != 0L && status.exercisesVersion > lastExercisesVersion) {
                                viewModelScope.launch {
                                    repository.syncFullOfflineSnapshot(athleteId = status.pairedAthleteId)
                                }
                            }
                            lastExercisesVersion = status.exercisesVersion
                        }

                        if (status.isPaired) {
                            com.kynectia.tv.bluetooth.TvOkokScaleBleManager.applyRemotePairedScale(
                                getApplication(),
                                macAddress = status.pairedScaleMac,
                                name = status.pairedScaleName
                            )
                            if (status.bodyProgressVersion > 0L) {
                                if (lastBodyProgressVersion != 0L && status.bodyProgressVersion > lastBodyProgressVersion) {
                                    TvTrainingRepository.bumpBodyProgressRefresh()
                                }
                                lastBodyProgressVersion = status.bodyProgressVersion
                            }
                            if (status.remindersVersion > 0L) {
                                if (lastRemindersVersion != 0L && status.remindersVersion > lastRemindersVersion) {
                                    TvTrainingRepository.bumpRemindersRefresh()
                                }
                                lastRemindersVersion = status.remindersVersion
                            }
                            if (status.nutritionVersion > 0L) {
                                if (lastNutritionVersion != 0L && status.nutritionVersion > lastNutritionVersion) {
                                    TvTrainingRepository.bumpNutritionRefresh()
                                }
                                lastNutritionVersion = status.nutritionVersion
                            }
                        }

                        if (status.isPaired && status.state != null) {
                            applyCompanionLiveState(sessionId, athlete, status.state)
                        } else if (status.isPaired && status.state == null) {
                            lastAppliedClientSeq = 0L
                            lastFinishedCelebrated = false
                            TvSessionStorage.saveLastLiveWorkoutSnapshot(null)
                            if (!hasCelebratedConnection) {
                                hasCelebratedConnection = true
                                TvSoundManager.playConnectedSound()
                                openPreferredPairedHome()
                            } else {
                                val current = _uiState.value
                                if (current is TvUiState.Pairing) {
                                    openPreferredPairedHome()
                                } else if (current is TvUiState.LiveWorkout && !current.isStandalone) {
                                    openPreferredPairedHome()
                                } else if (current is TvUiState.Summary && !current.isStandalone) {
                                    openPreferredPairedHome()
                                } else if (current is TvUiState.RoutinesCatalog) {
                                    if (!current.isPaired || current.lastConnectedAccount != athlete) {
                                        _uiState.value = current.copy(
                                            isPaired = true,
                                            lastConnectedAccount = athlete
                                        )
                                    }
                                }
                            }
                        } else if (!status.isPaired) {
                            hasCelebratedConnection = false
                            hasSyncedOfflineSnapshotForSession = false
                            lastAppliedClientSeq = 0L
                            val wasLinked = TvSessionStorage.isAccountLinked() || status.unpairedByMobile
                            if (wasLinked) {
                                // Conservar los datos locales (rutinas, ejercicios, videos e historial) para Modo Local
                                TvSessionStorage.clearSession()
                                TvTrainingRepository.clearUserAvatar()
                                TvTrainingRepository.resetDeveloperFlag()
                                TvMusicControlManager.clearSessionMediaState(getApplication())
                                isStandaloneWorkout = false
                                standaloneTickerJob?.cancel()
                                standaloneRestJob?.cancel()
                            }
                            val qr = status.qrPayload ?: "kynectia://tv-pair?sessionId=${status.sessionId}&pin=${status.pinCode}"
                            _uiState.value = TvUiState.Pairing(
                                sessionId = status.sessionId,
                                pinCode = status.pinCode,
                                qrPayload = qr
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    android.util.Log.e("TvViewModel", "Polling exception: ${e.message}")
                    if (e is retrofit2.HttpException && e.code() == 404) {
                        hasSyncedOfflineSnapshotForSession = false
                        TvSessionStorage.clearSession()
                        createTvSession()
                        break
                    }
                }
                // Si el SSE está activo (con ping cada 15s), el polling solo actúa como respaldo ligero
                delay(if (isSseConnected) 8000L else 1500L)
            }
        }
    }

    /**
     * Interpolador de respaldo ante micro-cortes Wi-Fi en Modo Monitor:
     * NO compite nunca con los ticks instantáneos del SSE; solo avanza si pasaron >1350ms
     * sin paquete nuevo (y menos de 15s para no inventar tiempo si el móvil cerró la app).
     */
    private fun startLocalTicker() {
        localTickerJob?.cancel()
        localTickerJob = viewModelScope.launch {
            while (true) {
                delay(500)
                val current = _uiState.value
                if (current is TvUiState.LiveWorkout && !current.isStandalone) {
                    val state = current.state
                    val sinceLastServer = SystemClock.elapsedRealtime() - lastCompanionUpdateElapsedMs
                    if (!state.isPaused && sinceLastServer in 1350L..15000L) {
                        lastCompanionUpdateElapsedMs += 1000L
                        val nextElapsed = state.elapsedWorkoutSeconds + 1
                        val nextRest = if (state.isResting && state.restSecondsRemaining > 0) {
                            val r = state.restSecondsRemaining - 1
                            TvSoundManager.checkRestTimerSound(r, true)
                            r
                        } else {
                            state.restSecondsRemaining
                        }
                        _uiState.value = current.copy(
                            state = state.copy(
                                elapsedWorkoutSeconds = nextElapsed,
                                restSecondsRemaining = nextRest
                            )
                        )
                    }
                }
            }
        }
    }

    fun sendRemoteCommand(command: String) {
        val sessionId = currentSessionId ?: return
        viewModelScope.launch {
            try {
                val current = _uiState.value
                if (current is TvUiState.LiveWorkout && !current.isStandalone) {
                    when (command) {
                        "TOGGLE_PAUSE" -> {
                            _uiState.value = current.copy(
                                state = current.state.copy(isPaused = !current.state.isPaused)
                            )
                        }
                        "SKIP_REST" -> {
                            _uiState.value = current.copy(
                                state = current.state.copy(isResting = false, restSecondsRemaining = 0)
                            )
                        }
                    }
                }

                TvApiClient.getService().sendRemoteCommand(
                    TvCommandRequest(sessionId = sessionId, command = command)
                )
            } catch (_: Exception) {}
        }
    }

    fun handleDpadCenter() {
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout) {
            if (current.isStandalone) {
                if (current.state.isResting) skipStandaloneRest() else logStandaloneSet()
            } else {
                if (current.state.isResting) sendRemoteCommand("SKIP_REST") else sendRemoteCommand("LOG_SET")
            }
        }
    }

    fun handleDpadRight() {
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout) {
            if (current.isStandalone) {
                if (current.state.isResting) skipStandaloneRest() else nextExercise()
            } else {
                if (current.state.isResting) sendRemoteCommand("SKIP_REST") else sendRemoteCommand("NEXT_EXERCISE")
            }
        }
    }

    fun handleDpadLeft() {
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout) {
            if (current.isStandalone) previousExercise() else sendRemoteCommand("PREV_EXERCISE")
        }
    }

    fun handleDpadUp(): Boolean {
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout && current.isStandalone && !current.state.isResting) {
            adjustWeight(2.5)
            return true
        }
        return false
    }

    fun handleDpadDown(): Boolean {
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout && current.isStandalone && !current.state.isResting) {
            adjustWeight(-2.5)
            return true
        }
        return false
    }

    /**
     * Cierra definitivamente la sesión de la cuenta en la pantalla TV (Sign Out manual).
     * Conserva en almacenamiento local las rutinas, ejercicios, videos e historial descargados
     * para poder entrenar en Modo Local sin teléfono ni conexión.
     */
    fun signOut() {
        val sessionId = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        TvSessionStorage.clearSession()
        TvTrainingRepository.clearUserAvatar()
        TvTrainingRepository.resetDeveloperFlag()
        TvMusicControlManager.clearSessionMediaState(getApplication())
        currentSessionId = null
        sseJob?.cancel()
        pollingJob?.cancel()
        localTickerJob?.cancel()
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        isSseConnected = false
        hasSyncedOfflineSnapshotForSession = false
        lastAppliedClientSeq = 0L
        isStandaloneWorkout = false
        hasCelebratedConnection = false
        _uiState.value = TvUiState.Loading

        viewModelScope.launch {
            if (sessionId != null) {
                try {
                    TvApiClient.getService().disconnect(sessionId)
                } catch (_: Exception) {}
            }
            createTvSession()
        }
    }

    /**
     * Sale del entrenamiento en vivo vinculado con el móvil y regresa al catálogo de rutinas,
     * limpiando el estado en el servidor pero conservando la vinculación de la cuenta.
     */
    fun exitCompanionWorkoutToCatalog() {
        val sessionId = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        lastAppliedClientSeq = 0L
        lastFinishedCelebrated = false
        if (sessionId != null) {
            viewModelScope.launch {
                try {
                    TvApiClient.getService().resetWorkout(sessionId)
                } catch (_: Exception) {}
            }
        }
        openPreferredPairedHome()
    }

    fun disconnect() {
        exitCompanionWorkoutToCatalog()
    }

    override fun onCleared() {
        super.onCleared()
        sseJob?.cancel()
        pollingJob?.cancel()
        localTickerJob?.cancel()
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
    }
}
