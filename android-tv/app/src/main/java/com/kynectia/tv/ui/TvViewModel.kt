package com.kynectia.tv.ui

import android.app.Activity
import android.app.Application
import android.content.pm.ActivityInfo
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kynectia.tv.data.*
import com.kynectia.tv.sound.TvSoundManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
        val showSignOutDialog: Boolean = false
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

    private var currentSessionId: String? = null
    private var pollingJob: Job? = null
    private var localTickerJob: Job? = null
    private var lastFinishedCelebrated: Boolean = false
    private var lastAppliedRotateCount: Int = -1
    private var hasCelebratedConnection: Boolean = false
    private var lastRoutinesVersion: Long = 0L
    private var lastExercisesVersion: Long = 0L

    // Estado del motor de entrenamiento autónomo en TV
    private var isStandaloneWorkout: Boolean = false
    private var activeRoutine: WorkoutRoutine? = null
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
    private var standaloneTickerJob: Job? = null
    private var standaloneRestJob: Job? = null

    init {
        TvSessionStorage.init(application.applicationContext)
        TvOfflineCacheStorage.init(application.applicationContext)
        restoreOrInitSession()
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
        try {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } catch (_: Exception) {}
    }

    fun toggleSound(): Boolean {
        val newState = TvSoundManager.toggleSound()
        _isSoundEnabled.value = newState
        return newState
    }

    /**
     * Abre el catálogo de rutinas para entrenamiento directo y autónomo en la TV.
     * Si la cuenta está vinculada, mantiene activo el sondeo en segundo plano para sincronizar con el móvil.
     */
    fun openRoutinesCatalog(
        category: String? = null,
        difficulty: String? = null,
        offlineWarning: String? = null
    ) {
        val saved = TvSessionStorage.getSession()
        val isPaired = saved?.isPaired == true || TvSessionStorage.isAccountLinked()
        if (isPaired && saved != null && (pollingJob == null || pollingJob?.isActive != true)) {
            startPolling(saved.sessionId)
            startLocalTicker()
        }

        viewModelScope.launch {
            val routines = repository.getWorkouts(
                difficultyLevel = difficulty,
                category = category
            )
            val lastAccount = saved?.athleteName ?: TvOfflineCacheStorage.getLastConnectedAccount() ?: if (isPaired) "Atleta Kynectia" else null
            _uiState.value = TvUiState.RoutinesCatalog(
                routines = routines,
                selectedCategory = category,
                selectedDifficulty = difficulty,
                isLoading = false,
                isOffline = TvTrainingRepository.isOffline.value,
                isPaired = isPaired,
                selectedRoutine = routines.firstOrNull(),
                lastConnectedAccount = lastAccount,
                offlineWarning = offlineWarning,
                showSignOutDialog = false
            )
        }
    }

    fun openConnectedScreen() {
        val saved = TvSessionStorage.getSession()
        if (saved != null && saved.isPaired) {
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

    /**
     * Intenta abrir vinculación móvil desde el catálogo; si la cuenta ya está vinculada, abre la pantalla conectada.
     */
    fun requestPairingFromCatalog() {
        if (TvSessionStorage.isAccountLinked()) {
            openConnectedScreen()
            return
        }

        if (TvTrainingRepository.isOffline.value) {
            notifyOfflinePairingBlocked()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = TvApiClient.getService()
                val response = withTimeoutOrNull(2000L) {
                    service.createSession()
                }
                if (response?.success == true && response.data != null) {
                    withContext(Dispatchers.Main) {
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
                        startPolling(session.sessionId)
                        startLocalTicker()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        notifyOfflinePairingBlocked()
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                withContext(Dispatchers.Main) {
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

    /**
     * Inicia una rutina de forma autónoma en la TV (sin requerir móvil conectado).
     */
    fun startStandaloneWorkout(routine: WorkoutRoutine) {
        pollingJob?.cancel()
        localTickerJob?.cancel()
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()

        isStandaloneWorkout = true
        activeRoutine = routine
        currentExerciseIndex = 0
        currentSetNumber = 1
        val firstEx = routine.exercises.firstOrNull()
        currentWeightKg = firstEx?.recommended_weight_kg ?: 50.0
        currentReps = if ((firstEx?.reps ?: 0) > 0) firstEx!!.reps else 10
        restSecondsTotal = if ((firstEx?.rest_seconds ?: 0) > 0) firstEx!!.rest_seconds else 60
        restSecondsRemaining = restSecondsTotal
        isResting = false
        isPaused = false
        elapsedWorkoutSeconds = 0
        completedSetsHistory.clear()

        TvSoundManager.playConnectedSound()
        publishStandaloneLiveState()
        startStandaloneTimer()
    }

    private fun buildStandaloneState(): TvLiveWorkoutState {
        val routine = activeRoutine
        val exercises = routine?.exercises ?: emptyList()
        val currentEx = exercises.getOrNull(currentExerciseIndex)

        return TvLiveWorkoutState(
            routineName = routine?.name ?: "RUTINA EN TV",
            exerciseName = currentEx?.exercise_name ?: "Ejercicio",
            demoImageUrl = currentEx?.demo_image_url,
            demoVideoUrl = currentEx?.demo_video_url,
            currentExerciseIndex = currentExerciseIndex,
            totalExercises = exercises.size.coerceAtLeast(1),
            currentSetNumber = currentSetNumber,
            totalSets = currentEx?.sets ?: 3,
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

    private fun publishStandaloneLiveState() {
        if (!isStandaloneWorkout) return
        val athlete = TvOfflineCacheStorage.getLastConnectedAccount() ?: "Justo Maldonado"
        _uiState.value = TvUiState.LiveWorkout(
            sessionId = "standalone",
            athleteName = athlete,
            state = buildStandaloneState(),
            isStandalone = true
        )
    }

    private fun startStandaloneTimer() {
        standaloneTickerJob?.cancel()
        standaloneTickerJob = viewModelScope.launch {
            while (isStandaloneWorkout) {
                delay(1000)
                if (!isPaused) {
                    elapsedWorkoutSeconds++
                    publishStandaloneLiveState()
                }
            }
        }
    }

    /**
     * Registra la serie actual en modo autónomo y activa la cuenta regresiva de descanso.
     */
    fun logStandaloneSet() {
        if (!isStandaloneWorkout || isResting) return

        completedSetsHistory.add(
            CompletedSet(
                setNumber = currentSetNumber,
                targetReps = currentReps,
                completedReps = currentReps,
                weightKg = currentWeightKg
            )
        )

        TvSoundManager.playCountdownBeep()

        val routine = activeRoutine
        val currentEx = routine?.exercises?.getOrNull(currentExerciseIndex)
        val restDuration = if ((currentEx?.rest_seconds ?: 0) > 0) currentEx!!.rest_seconds else 60

        isResting = true
        restSecondsTotal = restDuration
        restSecondsRemaining = restDuration
        publishStandaloneLiveState()

        standaloneRestJob?.cancel()
        standaloneRestJob = viewModelScope.launch {
            while (isResting && restSecondsRemaining > 0) {
                delay(1000)
                if (!isPaused) {
                    restSecondsRemaining--
                    TvSoundManager.checkRestTimerSound(restSecondsRemaining, true)
                    publishStandaloneLiveState()
                }
            }
            if (isResting && restSecondsRemaining <= 0) {
                advanceToNextSetOrExercise()
            }
        }
    }

    /**
     * Salta el tiempo de descanso restante y pasa a la siguiente serie o ejercicio.
     */
    fun skipStandaloneRest() {
        if (!isStandaloneWorkout || !isResting) return
        standaloneRestJob?.cancel()
        TvSoundManager.playCountdownBeep()
        advanceToNextSetOrExercise()
    }

    private fun advanceToNextSetOrExercise() {
        isResting = false
        val routine = activeRoutine ?: return
        val currentEx = routine.exercises.getOrNull(currentExerciseIndex) ?: return
        val maxSets = if (currentEx.sets > 0) currentEx.sets else 3

        if (currentSetNumber < maxSets) {
            currentSetNumber++
        } else {
            // Siguiente ejercicio
            if (currentExerciseIndex < routine.exercises.size - 1) {
                currentExerciseIndex++
                currentSetNumber = 1
                val nextEx = routine.exercises[currentExerciseIndex]
                currentWeightKg = nextEx.recommended_weight_kg ?: currentWeightKg
                currentReps = if (nextEx.reps > 0) nextEx.reps else 10
                restSecondsTotal = if (nextEx.rest_seconds > 0) nextEx.rest_seconds else 60
            } else {
                // Rutina completada con éxito
                finishStandaloneWorkout()
                return
            }
        }
        publishStandaloneLiveState()
    }

    fun adjustWeight(deltaKg: Double) {
        if (!isStandaloneWorkout || isResting) return
        currentWeightKg = (currentWeightKg + deltaKg).coerceAtLeast(0.0)
        publishStandaloneLiveState()
    }

    fun adjustReps(deltaReps: Int) {
        if (!isStandaloneWorkout || isResting) return
        currentReps = (currentReps + deltaReps).coerceAtLeast(1)
        publishStandaloneLiveState()
    }

    fun toggleWorkoutPause() {
        if (isStandaloneWorkout) {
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
                val nextEx = routine.exercises[currentExerciseIndex]
                currentWeightKg = nextEx.recommended_weight_kg ?: currentWeightKg
                currentReps = if (nextEx.reps > 0) nextEx.reps else 10
                restSecondsTotal = if (nextEx.rest_seconds > 0) nextEx.rest_seconds else 60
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
                val prevEx = routine.exercises[currentExerciseIndex]
                currentWeightKg = prevEx.recommended_weight_kg ?: currentWeightKg
                currentReps = if (prevEx.reps > 0) prevEx.reps else 10
                restSecondsTotal = if (prevEx.rest_seconds > 0) prevEx.rest_seconds else 60
                publishStandaloneLiveState()
            }
        } else {
            sendRemoteCommand("PREV_EXERCISE")
        }
    }

    fun finishStandaloneWorkout() {
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        isStandaloneWorkout = false

        val routine = activeRoutine
        val totalVolume = completedSetsHistory.sumOf { it.completedReps * it.weightKg }
        val summary = TvWorkoutSummary(
            totalDurationSeconds = elapsedWorkoutSeconds,
            totalSetsCompleted = completedSetsHistory.size,
            totalVolumeKg = totalVolume
        )

        TvSoundManager.playWorkoutFinished()

        val athlete = TvOfflineCacheStorage.getLastConnectedAccount() ?: "Justo Maldonado"
        _uiState.value = TvUiState.Summary(
            sessionId = "standalone",
            athleteName = athlete,
            routineName = routine?.name ?: "Rutina TV",
            summary = summary,
            isStandalone = true
        )
    }

    fun exitWorkoutToCatalog() {
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        isStandaloneWorkout = false
        openRoutinesCatalog()
    }

    fun modifyWeight(delta: Double) {
        val current = if (isStandaloneWorkout) currentWeightKg else {
            (_uiState.value as? TvUiState.LiveWorkout)?.state?.weightKg ?: currentWeightKg
        }
        val newWeight = maxOf(0.0, current + delta)
        currentWeightKg = Math.round(newWeight * 10.0) / 10.0
        if (isStandaloneWorkout) {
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
            publishStandaloneLiveState()
        } else {
            val live = (_uiState.value as? TvUiState.LiveWorkout)
            if (live != null) {
                _uiState.value = live.copy(state = live.state.copy(reps = currentReps))
            }
            sendRemoteCommand("SET_REPS:${currentReps}")
        }
    }

    fun refreshCatalogRoutines() {
        viewModelScope.launch {
            try {
                val current = _uiState.value
                val cat = (current as? TvUiState.RoutinesCatalog)?.selectedCategory
                val diff = (current as? TvUiState.RoutinesCatalog)?.selectedDifficulty
                val fresh = repository.getWorkouts(difficultyLevel = diff, category = cat)
                repository.getExercises()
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
     * Restaura la última sesión enlazada de Android TV si existe y no ha sido cerrada manualmente,
     * o genera una nueva sesión de vinculación.
     */
    fun restoreOrInitSession() {
        pollingJob?.cancel()
        localTickerJob?.cancel()
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
        isStandaloneWorkout = false
        lastFinishedCelebrated = false
        lastAppliedRotateCount = -1
        hasCelebratedConnection = false
        _uiState.value = TvUiState.Loading

        val saved = TvSessionStorage.getSession()
        val lastAccount = TvOfflineCacheStorage.getLastConnectedAccount()

        // 1. Si la TV ya estaba vinculada a una cuenta móvil, restaurarla inmediatamente:
        if (saved != null && saved.isPaired && !saved.sessionId.isBlank()) {
            currentSessionId = saved.sessionId
            hasCelebratedConnection = true
            startPolling(saved.sessionId)
            startLocalTicker()
            openRoutinesCatalog()
            return
        }

        // 2. Si hay sesión previa pero estaba pendiente de vincular (esperando QR):
        if (saved != null && !saved.sessionId.isBlank()) {
            viewModelScope.launch {
                try {
                    val service = TvApiClient.getService()
                    val response = service.getSessionStatus(saved.sessionId)
                    if (response.success && response.data != null) {
                        val status = response.data
                        currentSessionId = status.sessionId
                        val athlete = status.pairedAthleteName ?: saved.athleteName ?: "Atleta"

                        android.util.Log.d("TvViewModel", "Polling tick: isPaired=${status.isPaired}, hasState=${status.state != null}, isStandalone=$isStandaloneWorkout, uiState=${_uiState.value::class.simpleName}")
                        if (status.isPaired) {
                            TvSessionStorage.updatePairedStatus(isPaired = true, athleteName = athlete)
                            hasCelebratedConnection = true
                            startPolling(status.sessionId)
                            startLocalTicker()
                            openRoutinesCatalog()
                        } else {
                            TvSessionStorage.clearSession()
                            TvOfflineCacheStorage.clearAll()
                            repository.clearUserCustomRoutines()
                            _uiState.value = TvUiState.Pairing(
                                sessionId = status.sessionId,
                                pinCode = status.pinCode,
                                qrPayload = status.qrPayload ?: saved.qrPayload.ifBlank {
                                    "kynectia://tv-pair?sessionId=${status.sessionId}&pin=${status.pinCode}"
                                }
                            )
                            startPolling(status.sessionId)
                            startLocalTicker()
                        }
                    } else {
                        createTvSession()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (lastAccount != null) {
                        openRoutinesCatalog()
                    } else {
                        createTvSession()
                    }
                }
            }
            return
        }

        // 3. Si no hay sesión vinculada, mostrar directamente la pantalla de inicio de sesión por QR
        createTvSession()
    }

    fun continueInGuestMode() {
        openRoutinesCatalog()
    }

    fun forceNewTvSession() {
        TvSessionStorage.clearSession()
        createTvSession()
    }

    fun createTvSession() {
        pollingJob?.cancel()
        localTickerJob?.cancel()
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
                    startPolling(session.sessionId)
                    startLocalTicker()
                } else {
                    openRoutinesCatalog()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                openRoutinesCatalog()
            }
        }
    }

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

                        if (lastAppliedRotateCount == -1) {
                            lastAppliedRotateCount = status.rotateCount
                        } else if (status.rotateCount > lastAppliedRotateCount) {
                            lastAppliedRotateCount = status.rotateCount
                            if (status.orientation != null) {
                                val target = TvDisplayOrientation.entries.find { it.name == status.orientation }
                                if (target != null) _orientationMode.value = target
                            } else {
                                cycleOrientation()
                            }
                        }

                        android.util.Log.d("TvViewModel", "Polling tick: isPaired=${status.isPaired}, hasState=${status.state != null}, isStandalone=$isStandaloneWorkout, uiState=${_uiState.value::class.simpleName}")
                        if (status.isPaired) {
                            _isUserDeactivated.value = !status.isPairedUserActive
                            TvSessionStorage.updatePairedStatus(isPaired = true, athleteName = athlete)
                            val prevCustomCount = repository.cachedWorkouts.value.count { it.is_custom }
                            val newCustomCount = status.userRoutines?.size ?: 0
                            val userRoutinesChanged = prevCustomCount != newCustomCount
                            if (!status.userRoutines.isNullOrEmpty()) {
                                repository.setUserCustomRoutines(status.userRoutines)
                            } else {
                                repository.clearUserCustomRoutines()
                            }
                            if (userRoutinesChanged) {
                                refreshCatalogRoutines()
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
                                viewModelScope.launch { repository.getExercises() }
                            }
                            lastExercisesVersion = status.exercisesVersion
                        }

                        if (status.isPaired && status.state != null) {
                            hasCelebratedConnection = true
                            val liveState = status.state

                            if (liveState.isFinished) {
                                if (!lastFinishedCelebrated) {
                                    lastFinishedCelebrated = true
                                    TvSoundManager.playWorkoutFinished()
                                }
                            } else {
                                TvSoundManager.checkRestTimerSound(
                                    liveState.restSecondsRemaining,
                                    liveState.isResting
                                )
                            }

                            if (liveState.isFinished && liveState.summary != null) {
                                _uiState.value = TvUiState.Summary(
                                    sessionId = sessionId,
                                    athleteName = athlete,
                                    routineName = liveState.routineName,
                                    summary = liveState.summary,
                                    isStandalone = false
                                )
                            } else {
                                if (!isStandaloneWorkout) {
                                    _uiState.value = TvUiState.LiveWorkout(
                                        sessionId = sessionId,
                                        athleteName = athlete,
                                        state = liveState,
                                        isStandalone = false
                                    )
                                }
                            }
                        } else if (status.isPaired && status.state == null) {
                            if (!hasCelebratedConnection) {
                                hasCelebratedConnection = true
                                TvSoundManager.playConnectedSound()
                                openRoutinesCatalog()
                            } else {
                                val current = _uiState.value
                                if (current is TvUiState.Pairing) {
                                    openRoutinesCatalog()
                                } else if (current is TvUiState.LiveWorkout && !current.isStandalone) {
                                    openRoutinesCatalog()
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
                            // Si la sesión fue desvinculada desde el móvil o la TV tenía cuenta asociada:
                            val wasLinked = TvSessionStorage.isAccountLinked() || status.unpairedByMobile
                            if (wasLinked) {
                                TvSessionStorage.clearSession()
                                TvOfflineCacheStorage.clearAll()
                                repository.clearUserCustomRoutines()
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
                    android.util.Log.e("TvViewModel", "Polling exception: ${e.message}", e)
                    if (e is retrofit2.HttpException && e.code() == 404) {
                        android.util.Log.i("TvViewModel", "Sesión de TV cerrada (404). Creando nueva sesión para emparejar...")
                        TvSessionStorage.clearSession()
                        TvOfflineCacheStorage.clearAll()
                        repository.clearUserCustomRoutines()
                        createTvSession()
                        break
                    }
                    // No limpiar sesión automáticamente por caídas de red
                }
                delay(800)
            }
        }
    }

    private fun startLocalTicker() {
        localTickerJob?.cancel()
        localTickerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                val current = _uiState.value
                if (current is TvUiState.LiveWorkout && !current.isStandalone) {
                    val state = current.state
                    if (state.isResting && !state.isPaused && state.restSecondsRemaining > 0) {
                        val newRemaining = state.restSecondsRemaining - 1
                        TvSoundManager.checkRestTimerSound(newRemaining, true)
                        _uiState.value = current.copy(
                            state = state.copy(restSecondsRemaining = newRemaining)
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
                if (current is TvUiState.LiveWorkout) {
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
                if (current.state.isResting) {
                    skipStandaloneRest()
                } else {
                    logStandaloneSet()
                }
            } else {
                if (current.state.isResting) {
                    sendRemoteCommand("SKIP_REST")
                } else {
                    sendRemoteCommand("TOGGLE_PAUSE")
                }
            }
        }
    }

    fun handleDpadRight() {
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout) {
            if (current.isStandalone) {
                if (current.state.isResting) {
                    skipStandaloneRest()
                } else {
                    nextExercise()
                }
            } else {
                if (current.state.isResting) {
                    sendRemoteCommand("SKIP_REST")
                } else {
                    sendRemoteCommand("NEXT_EXERCISE")
                }
            }
        }
    }

    fun handleDpadLeft() {
        val current = _uiState.value
        if (current is TvUiState.LiveWorkout) {
            if (current.isStandalone) {
                previousExercise()
            } else {
                sendRemoteCommand("PREV_EXERCISE")
            }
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
     * Solo debe ejecutarse cuando el usuario lo confirma explícitamente.
     */
    fun signOut() {
        val sessionId = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        TvSessionStorage.clearSession()
        TvOfflineCacheStorage.clearAll()
        repository.clearUserCustomRoutines()
        currentSessionId = null
        pollingJob?.cancel()
        localTickerJob?.cancel()
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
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
     * conservando la vinculación con la cuenta.
     */
    fun exitCompanionWorkoutToCatalog() {
        val sessionId = currentSessionId ?: TvSessionStorage.getSession()?.sessionId
        if (sessionId != null) {
            viewModelScope.launch {
                try {
                    TvApiClient.getService().resetWorkout(sessionId)
                } catch (_: Exception) {}
            }
        }
        openRoutinesCatalog()
    }

    fun disconnect() {
        // Por compatibilidad de llamadas anteriores, salir al catálogo conservando la vinculación
        exitCompanionWorkoutToCatalog()
    }

    override fun onCleared() {
        super.onCleared()
        pollingJob?.cancel()
        localTickerJob?.cancel()
        standaloneTickerJob?.cancel()
        standaloneRestJob?.cancel()
    }
}
