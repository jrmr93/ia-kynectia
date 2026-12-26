package com.kynectia.app.ui.player

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kynectia.app.data.local.ActiveSessionManager
import com.kynectia.app.data.model.*
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.music.ActiveWorkoutPipState
import com.kynectia.app.music.WorkoutKeepAliveService
import com.kynectia.app.utils.VideoThumbnailManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

data class ExerciseSetState(
    val setNumber: Int,
    val weightKg: Double,
    val reps: Int,
    val restSeconds: Int = 60,
    val isCompleted: Boolean = false
)

data class PlayerUiState(
    val routine: WorkoutRoutine? = null,
    val currentExerciseIndex: Int = 0,
    val currentSetNumber: Int = 1,
    val targetReps: Int = 10,
    val completedRepsInput: Int = 10,
    val weightKgInput: Double = 50.0,
    val isResting: Boolean = false,
    val restSecondsTotal: Int = 60,
    val restSecondsRemaining: Int = 60,
    val elapsedWorkoutSeconds: Int = 0,
    val isPaused: Boolean = false,
    val completedSetsByExercise: Map<Int, List<CompletedSet>> = emptyMap(),
    val isWorkoutFinished: Boolean = false,
    val summaryResult: WorkoutSummaryResult? = null,
    val exerciseSetsMap: Map<Int, List<ExerciseSetState>> = emptyMap(),
    val selectedSetIndex: Int = 0,
    val exerciseNotes: Map<Int, String> = emptyMap(),
    val availableExercisesCatalog: List<Exercise> = emptyList()
)

class WorkoutPlayerViewModel(
    private val repository: TrainingRepository,
    private val appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var workoutTimerJob: Job? = null
    private var restTimerJob: Job? = null
    private var tvRemoteCommandsSseJob: Job? = null
    private var tvRemoteCommandsFallbackJob: Job? = null

    // Reloj monotónico exacto para eliminar deriva de corrutinas
    private var accumulatedWorkoutMs: Long = 0L
    private var lastWorkoutTickRealtimeMs: Long = 0L

    // Descanso monotónico exacto
    private var restRemainingMs: Long = 0L
    private var lastRestTickRealtimeMs: Long = 0L
    private var lastLoggedSetIndex: Int = -1

    // Deduplicación de comandos SSE + fallback polling
    private val processedCommandIds: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet())

    fun loadRoutine(routineId: Int) {
        viewModelScope.launch {
            val routine = repository.getWorkoutDetail(routineId)
            val catalog = repository.getExercises()
            if (routine != null && routine.exercises.isNotEmpty()) {
                val existingActive = ActiveSessionManager.activeSession.value
                val isJoiningExistingSession = existingActive != null &&
                    existingActive.routineId == routine.id &&
                    (existingActive.backendSessionId ?: 0) > 0
                val isJoiningTvSession = isJoiningExistingSession &&
                    existingActive?.source.equals("tv", ignoreCase = true)

                if (!isJoiningExistingSession) {
                    repository.startWorkoutSession(routine.id, routine.name)
                }

                val tvSnapshot = if (isJoiningTvSession) {
                    TvCastManager.fetchRemoteTvLiveState(appContext)?.takeIf {
                        it.controllerSource.equals("tv", ignoreCase = true)
                    }
                } else {
                    null
                }
                val lastPerfMap = repository.getLastExerciseLogs()

                val initialSetsMap = mutableMapOf<Int, List<ExerciseSetState>>()
                val initialCompletedMap = mutableMapOf<Int, List<CompletedSet>>()
                val hydratedExIdx = tvSnapshot?.currentExerciseIndex?.coerceIn(0, routine.exercises.lastIndex) ?: 0

                routine.exercises.forEachIndexed { exIdx, ex ->
                    val setsCount = if (ex.sets > 0) ex.sets else 5
                    val lastPerf = lastPerfMap[ex.exercise_name]
                    val fallbackWeight = lastPerf?.last_weight_kg?.takeIf { it > 0.0 } ?: (ex.recommended_weight_kg ?: 60.0)
                    val fallbackReps = lastPerf?.last_reps?.takeIf { it > 0 } ?: (if (ex.reps > 0) ex.reps else 8)
                    val fallbackRest = lastPerf?.last_rest_seconds?.takeIf { it > 0 } ?: (if (ex.rest_seconds > 0) ex.rest_seconds else 60)
                    val perSetMap = lastPerf?.last_sets?.associateBy { it.set_number } ?: emptyMap()

                    val tvCompletedSetNums = if (tvSnapshot != null && exIdx == hydratedExIdx) {
                        tvSnapshot.completedSetNumbers.toSet()
                    } else if (tvSnapshot != null && exIdx < hydratedExIdx) {
                        (1..setsCount).toSet()
                    } else {
                        emptySet()
                    }

                    val activeSetNumForHydration = tvSnapshot?.currentSetNumber?.coerceAtLeast(1) ?: 1
                    val sets = (1..setsCount).map { s ->
                        val pastSet = perSetMap[s]
                        val isActiveHydratedSet = tvSnapshot != null && exIdx == hydratedExIdx && s == activeSetNumForHydration
                        ExerciseSetState(
                            setNumber = s,
                            weightKg = if (isActiveHydratedSet && (tvSnapshot?.weightKg ?: 0.0) > 0.0) {
                                tvSnapshot!!.weightKg
                            } else {
                                pastSet?.weight_kg?.takeIf { it > 0.0 } ?: fallbackWeight
                            },
                            reps = if (isActiveHydratedSet && (tvSnapshot?.reps ?: 0) > 0) {
                                tvSnapshot!!.reps
                            } else {
                                pastSet?.reps?.takeIf { it > 0 } ?: fallbackReps
                            },
                            restSeconds = if (isActiveHydratedSet && (tvSnapshot?.restSecondsTotal ?: 0) > 0) {
                                tvSnapshot!!.restSecondsTotal
                            } else {
                                pastSet?.rest_seconds?.takeIf { it > 0 } ?: fallbackRest
                            },
                            isCompleted = tvCompletedSetNums.contains(s)
                        )
                    }
                    initialSetsMap[ex.exercise_id] = sets
                    val completedList = sets
                        .filter { it.isCompleted }
                        .map { s ->
                            CompletedSet(
                                setNumber = s.setNumber,
                                targetReps = s.reps,
                                completedReps = s.reps,
                                weightKg = s.weightKg,
                                isCompleted = true
                            )
                        }
                    if (completedList.isNotEmpty()) {
                        initialCompletedMap[ex.exercise_id] = completedList
                    }
                }

                val targetExercise = routine.exercises[hydratedExIdx]
                val targetExerciseSets = initialSetsMap[targetExercise.exercise_id] ?: emptyList()
                val hydratedSetIdx = ((tvSnapshot?.currentSetNumber ?: 1) - 1)
                    .coerceIn(0, (targetExerciseSets.size - 1).coerceAtLeast(0))
                val initialSet = targetExerciseSets.getOrNull(hydratedSetIdx) ?: targetExerciseSets.firstOrNull()
                val firstRest = tvSnapshot?.restSecondsTotal?.takeIf { it > 0 }
                    ?: initialSet?.restSeconds?.takeIf { it > 0 }
                    ?: (if (targetExercise.rest_seconds > 0) targetExercise.rest_seconds else 60)
                val hydratedIsResting = tvSnapshot?.isResting == true
                val hydratedRestRemaining = if (hydratedIsResting) {
                    tvSnapshot!!.restSecondsRemaining.coerceIn(1, firstRest)
                } else {
                    firstRest
                }
                val hydratedElapsed = tvSnapshot?.elapsedWorkoutSeconds?.coerceAtLeast(0) ?: 0
                val hydratedPaused = tvSnapshot?.isPaused == true

                accumulatedWorkoutMs = hydratedElapsed * 1000L
                lastWorkoutTickRealtimeMs = SystemClock.elapsedRealtime()
                restRemainingMs = if (hydratedIsResting) hydratedRestRemaining * 1000L else firstRest * 1000L
                lastRestTickRealtimeMs = SystemClock.elapsedRealtime()
                lastLoggedSetIndex = -1
                processedCommandIds.clear()

                _uiState.update {
                    it.copy(
                        routine = routine,
                        currentExerciseIndex = hydratedExIdx,
                        currentSetNumber = initialSet?.setNumber ?: 1,
                        selectedSetIndex = hydratedSetIdx,
                        targetReps = initialSet?.reps ?: targetExercise.reps,
                        completedRepsInput = initialSet?.reps ?: targetExercise.reps,
                        weightKgInput = initialSet?.weightKg ?: (targetExercise.recommended_weight_kg ?: 60.0),
                        isResting = hydratedIsResting,
                        restSecondsTotal = firstRest,
                        restSecondsRemaining = hydratedRestRemaining,
                        elapsedWorkoutSeconds = hydratedElapsed,
                        isPaused = hydratedPaused,
                        completedSetsByExercise = initialCompletedMap,
                        exerciseSetsMap = initialSetsMap,
                        availableExercisesCatalog = catalog,
                        isWorkoutFinished = false,
                        summaryResult = null
                    )
                }
                syncStateToTv()
                startWorkoutTimer()
                if (hydratedIsResting) {
                    startRestTimer(onTimerFinished = { advanceIfExerciseCompleted() })
                }
                startTvRemoteCommandsListener()

                // Capturar y guardar en BD una miniatura del video para cualquier ejercicio sin imagen
                routine.exercises
                    .filter { it.demo_image_url.isNullOrBlank() && !it.demo_video_url.isNullOrBlank() }
                    .forEach { ex ->
                        viewModelScope.launch {
                            VideoThumbnailManager.ensureThumbnailFromVideo(
                                context = appContext,
                                exerciseId = ex.exercise_id,
                                demoImageUrl = ex.demo_image_url,
                                demoVideoUrl = ex.demo_video_url
                            )
                        }
                    }
            }
        }
    }

    private fun handleRemoteCommand(cmd: TvRemoteCommandItem) {
        if (_uiState.value.isWorkoutFinished) return
        if (cmd.id.isNotBlank()) {
            if (!processedCommandIds.add(cmd.id)) return
            if (processedCommandIds.size > 150) {
                val iter = processedCommandIds.iterator()
                repeat(50) {
                    if (iter.hasNext()) {
                        iter.next()
                        iter.remove()
                    }
                }
            }
        }

        when (cmd.command) {
            "TOGGLE_PAUSE" -> togglePause()
            "LOG_SET" -> {
                if (_uiState.value.isResting) {
                    skipRest()
                } else {
                    logActiveSet()
                }
            }
            "SKIP_REST" -> {
                if (_uiState.value.isResting) {
                    skipRest()
                } else {
                    logActiveSet()
                }
            }
            "NEXT_EXERCISE" -> nextExercise()
            "PREV_EXERCISE" -> previousExercise()
            "ADD_SET" -> addSet()
            "FINISH_WORKOUT" -> finishWorkout()
            "DISCARD_WORKOUT" -> cancelWorkout()
            else -> {
                if (cmd.command.startsWith("SET_WEIGHT:")) {
                    val w = cmd.command.substringAfter("SET_WEIGHT:").toDoubleOrNull()
                    if (w != null) updateSetWeight(_uiState.value.selectedSetIndex, w)
                } else if (cmd.command.startsWith("SET_REPS:")) {
                    val r = cmd.command.substringAfter("SET_REPS:").toIntOrNull()
                    if (r != null) updateSetReps(_uiState.value.selectedSetIndex, r)
                } else if (cmd.command.startsWith("SET_REST:")) {
                    val sec = cmd.command.substringAfter("SET_REST:").toIntOrNull()
                    if (sec != null) updateSetRestSeconds(_uiState.value.selectedSetIndex, sec)
                } else if (cmd.command.startsWith("ADJUST_REST:")) {
                    val delta = cmd.command.substringAfter("ADJUST_REST:").toIntOrNull()
                    if (delta != null) {
                        if (_uiState.value.isResting) {
                            addRestTime(delta)
                        } else {
                            val st = _uiState.value
                            val currentEx = st.routine?.exercises?.getOrNull(st.currentExerciseIndex)
                            val activeSetRest = currentEx?.let { ex ->
                                st.exerciseSetsMap[ex.exercise_id]?.getOrNull(st.selectedSetIndex)?.restSeconds
                            } ?: st.restSecondsTotal
                            updateSetRestSeconds(st.selectedSetIndex, (activeSetRest + delta).coerceIn(5, 600))
                        }
                    }
                } else if (cmd.command.startsWith("SELECT_SET:")) {
                    val setNum = cmd.command.substringAfter("SELECT_SET:").toIntOrNull()
                    if (setNum != null && setNum >= 1) {
                        selectSet(setNum - 1, reopenIfCompleted = true)
                    }
                } else if (cmd.command.startsWith("SHOW_EXERCISE:", ignoreCase = true)) {
                    val exId = cmd.command.substringAfter(":").toIntOrNull()
                    if (exId != null && exId > 0) {
                        TvCastManager.requestShowExercise(exId)
                    }
                } else if (cmd.command.startsWith("SHOW_MUSCLE_EXERCISES:", ignoreCase = true)) {
                    val muscle = cmd.command.substringAfter(":").trim()
                    if (muscle.isNotBlank()) {
                        TvCastManager.requestShowMuscleExercises(muscle)
                    }
                } else if (cmd.command.equals("NUTRITION_REFRESH", ignoreCase = true)) {
                    TrainingRepository.bumpNutritionRefresh()
                }
            }
        }
    }

    private fun startTvRemoteCommandsListener() {
        // 1. Canal principal SSE instantáneo (<20ms)
        tvRemoteCommandsSseJob?.cancel()
        tvRemoteCommandsSseJob = viewModelScope.launch {
            TvCastManager.streamCommands(appContext) { cmd ->
                withContext(Dispatchers.Main) {
                    handleRemoteCommand(cmd)
                }
            }
        }

        // 2. Respaldo de polling por si la red Wi-Fi cierra temporalmente el SSE (funciona con o sin TV vinculada)
        tvRemoteCommandsFallbackJob?.cancel()
        tvRemoteCommandsFallbackJob = viewModelScope.launch {
            while (true) {
                delay(1500)
                if (TvCastManager.getEffectiveSessionId(appContext) != null && !_uiState.value.isWorkoutFinished) {
                    try {
                        val commands = TvCastManager.consumePendingCommands(appContext)
                        for (cmd in commands) {
                            handleRemoteCommand(cmd)
                        }
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun startWorkoutTimer() {
        workoutTimerJob?.cancel()
        lastWorkoutTickRealtimeMs = SystemClock.elapsedRealtime()
        workoutTimerJob = viewModelScope.launch {
            while (true) {
                delay(200)
                val now = SystemClock.elapsedRealtime()
                val state = _uiState.value
                if (state.isWorkoutFinished) break
                if (!state.isPaused) {
                    val delta = (now - lastWorkoutTickRealtimeMs).coerceAtLeast(0L)
                    accumulatedWorkoutMs += delta
                    val newElapsedSeconds = (accumulatedWorkoutMs / 1000L).toInt()
                    if (newElapsedSeconds != state.elapsedWorkoutSeconds) {
                        _uiState.update { it.copy(elapsedWorkoutSeconds = newElapsedSeconds) }
                        syncStateToTv()
                    }
                }
                lastWorkoutTickRealtimeMs = now
            }
        }
    }

    fun togglePause() {
        val now = SystemClock.elapsedRealtime()
        lastWorkoutTickRealtimeMs = now
        lastRestTickRealtimeMs = now
        _uiState.update { it.copy(isPaused = !it.isPaused) }
        syncStateToTv()
    }

    /**
     * Selecciona una serie de la tabla para enfocarla, editarla o repetirla si ya fue registrada por error.
     */
    fun selectSet(setIndex: Int, reopenIfCompleted: Boolean = false) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val sets = state.exerciseSetsMap[currentEx.exercise_id]?.toMutableList() ?: return
        if (setIndex in sets.indices) {
            var selected = sets[setIndex]
            val updatedSetsMap = state.exerciseSetsMap.toMutableMap()
            val updatedCompletedMap = state.completedSetsByExercise.toMutableMap()

            if (reopenIfCompleted && selected.isCompleted) {
                selected = selected.copy(isCompleted = false)
                sets[setIndex] = selected
                updatedSetsMap[currentEx.exercise_id] = sets
                val existing = updatedCompletedMap[currentEx.exercise_id]
                    ?.filter { it.setNumber != selected.setNumber } ?: emptyList()
                updatedCompletedMap[currentEx.exercise_id] = existing
                if (state.isResting) {
                    restTimerJob?.cancel()
                    restRemainingMs = 0L
                }
            }

            _uiState.update {
                it.copy(
                    exerciseSetsMap = updatedSetsMap,
                    completedSetsByExercise = updatedCompletedMap,
                    selectedSetIndex = setIndex,
                    currentSetNumber = selected.setNumber,
                    weightKgInput = selected.weightKg,
                    completedRepsInput = selected.reps,
                    targetReps = selected.reps,
                    isResting = if (reopenIfCompleted) false else it.isResting,
                    restSecondsTotal = if (!it.isResting || reopenIfCompleted) selected.restSeconds else it.restSecondsTotal,
                    restSecondsRemaining = if (!it.isResting || reopenIfCompleted) selected.restSeconds else it.restSecondsRemaining
                )
            }
            syncStateToTv()
        }
    }

    /**
     * Actualiza el tiempo de descanso de una serie específica (en segundos)
     */
    fun updateSetRestSeconds(setIndex: Int, newRestSeconds: Int) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val sets = state.exerciseSetsMap[currentEx.exercise_id]?.toMutableList() ?: return
        if (setIndex in sets.indices) {
            val validRest = newRestSeconds.coerceIn(5, 600)
            sets[setIndex] = sets[setIndex].copy(restSeconds = validRest)
            val updatedMap = state.exerciseSetsMap.toMutableMap()
            updatedMap[currentEx.exercise_id] = sets

            _uiState.update {
                it.copy(
                    exerciseSetsMap = updatedMap,
                    restSecondsTotal = if (it.selectedSetIndex == setIndex && !it.isResting) validRest else it.restSecondsTotal,
                    restSecondsRemaining = if (it.selectedSetIndex == setIndex && !it.isResting) validRest else it.restSecondsRemaining
                )
            }
            syncStateToTv()
        }
    }

    /**
     * Actualiza el peso de una serie específica
     */
    fun updateSetWeight(setIndex: Int, newWeightKg: Double) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val sets = state.exerciseSetsMap[currentEx.exercise_id]?.toMutableList() ?: return
        if (setIndex in sets.indices) {
            val validWeight = maxOf(0.0, newWeightKg)
            sets[setIndex] = sets[setIndex].copy(weightKg = validWeight)
            val updatedMap = state.exerciseSetsMap.toMutableMap()
            updatedMap[currentEx.exercise_id] = sets

            _uiState.update {
                it.copy(
                    exerciseSetsMap = updatedMap,
                    weightKgInput = if (it.selectedSetIndex == setIndex) validWeight else it.weightKgInput
                )
            }
            syncStateToTv()
        }
    }

    /**
     * Actualiza las repeticiones de una serie específica
     */
    fun updateSetReps(setIndex: Int, newReps: Int) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val sets = state.exerciseSetsMap[currentEx.exercise_id]?.toMutableList() ?: return
        if (setIndex in sets.indices) {
            val validReps = maxOf(1, newReps)
            sets[setIndex] = sets[setIndex].copy(reps = validReps)
            val updatedMap = state.exerciseSetsMap.toMutableMap()
            updatedMap[currentEx.exercise_id] = sets

            _uiState.update {
                it.copy(
                    exerciseSetsMap = updatedMap,
                    completedRepsInput = if (it.selectedSetIndex == setIndex) validReps else it.completedRepsInput
                )
            }
            syncStateToTv()
        }
    }

    /**
     * Ajusta el peso de la serie activa (+ / -)
     */
    fun updateWeightInput(delta: Double) {
        val state = _uiState.value
        val newWeight = maxOf(0.0, state.weightKgInput + delta)
        updateSetWeight(state.selectedSetIndex, newWeight)
    }

    /**
     * Ajusta las repeticiones de la serie activa (+ / -)
     */
    fun updateRepsInput(delta: Int) {
        val state = _uiState.value
        val newReps = maxOf(1, state.completedRepsInput + delta)
        updateSetReps(state.selectedSetIndex, newReps)
    }

    /**
     * Agrega una nueva serie (+) al ejercicio actual con el mismo peso y reps de la última
     */
    fun addSet() {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val existingSets = state.exerciseSetsMap[currentEx.exercise_id] ?: emptyList()

        val lastSet = existingSets.lastOrNull()
        val defaultWeight = lastSet?.weightKg ?: (currentEx.recommended_weight_kg ?: 60.0)
        val defaultReps = lastSet?.reps ?: (if (currentEx.reps > 0) currentEx.reps else 8)
        val defaultRest = lastSet?.restSeconds ?: (if (currentEx.rest_seconds > 0) currentEx.rest_seconds else 60)

        val newSet = ExerciseSetState(
            setNumber = existingSets.size + 1,
            weightKg = defaultWeight,
            reps = defaultReps,
            restSeconds = defaultRest,
            isCompleted = false
        )

        val updatedMap = state.exerciseSetsMap.toMutableMap()
        updatedMap[currentEx.exercise_id] = existingSets + newSet

        _uiState.update {
            it.copy(exerciseSetsMap = updatedMap)
        }
        syncStateToTv()
    }

    /**
     * Elimina la última serie del ejercicio actual (Delete)
     */
    fun deleteLastSet() {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val existingSets = state.exerciseSetsMap[currentEx.exercise_id] ?: return
        if (existingSets.size <= 1) return

        val updatedSets = existingSets.dropLast(1)
        val updatedMap = state.exerciseSetsMap.toMutableMap()
        updatedMap[currentEx.exercise_id] = updatedSets

        val newSelectedIndex = minOf(state.selectedSetIndex, updatedSets.size - 1)
        val selected = updatedSets[newSelectedIndex]

        _uiState.update {
            it.copy(
                exerciseSetsMap = updatedMap,
                selectedSetIndex = newSelectedIndex,
                currentSetNumber = selected.setNumber,
                weightKgInput = selected.weightKg,
                completedRepsInput = selected.reps,
                restSecondsTotal = if (!it.isResting) selected.restSeconds else it.restSecondsTotal,
                restSecondsRemaining = if (!it.isResting) selected.restSeconds else it.restSecondsRemaining
            )
        }
        syncStateToTv()
    }

    /**
     * Elimina una serie específica y reenumera
     */
    fun deleteSet(setIndex: Int) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val existingSets = state.exerciseSetsMap[currentEx.exercise_id] ?: return
        if (existingSets.size <= 1 || setIndex !in existingSets.indices) return

        val mutable = existingSets.toMutableList()
        mutable.removeAt(setIndex)
        val renumbered = mutable.mapIndexed { idx, s -> s.copy(setNumber = idx + 1) }

        val updatedMap = state.exerciseSetsMap.toMutableMap()
        updatedMap[currentEx.exercise_id] = renumbered

        val newSelectedIndex = minOf(state.selectedSetIndex, renumbered.size - 1)
        val selected = renumbered[newSelectedIndex]

        _uiState.update {
            it.copy(
                exerciseSetsMap = updatedMap,
                selectedSetIndex = newSelectedIndex,
                currentSetNumber = selected.setNumber,
                weightKgInput = selected.weightKg,
                completedRepsInput = selected.reps,
                restSecondsTotal = if (!it.isResting) selected.restSeconds else it.restSecondsTotal,
                restSecondsRemaining = if (!it.isResting) selected.restSeconds else it.restSecondsRemaining
            )
        }
        syncStateToTv()
    }

    /**
     * "Log Set" (Registra la serie activa actualmente seleccionada)
     */
    fun logActiveSet() {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val sets = state.exerciseSetsMap[currentEx.exercise_id]?.toMutableList() ?: return
        val activeIndex = state.selectedSetIndex

        if (activeIndex in sets.indices) {
            val current = sets[activeIndex]
            val completed = current.copy(
                weightKg = state.weightKgInput,
                reps = state.completedRepsInput,
                isCompleted = true
            )
            sets[activeIndex] = completed

            val updatedSetsMap = state.exerciseSetsMap.toMutableMap()
            updatedSetsMap[currentEx.exercise_id] = sets

            val newCompletedSet = CompletedSet(
                setNumber = completed.setNumber,
                targetReps = completed.reps,
                completedReps = completed.reps,
                weightKg = completed.weightKg,
                isCompleted = true
            )
            val updatedCompletedMap = state.completedSetsByExercise.toMutableMap()
            val existingCompleted = updatedCompletedMap[currentEx.exercise_id]?.filter { it.setNumber != completed.setNumber } ?: emptyList()
            updatedCompletedMap[currentEx.exercise_id] = (existingCompleted + newCompletedSet).sortedBy { it.setNumber }

            val nextUncompletedIndex = sets.indexOfFirst { !it.isCompleted }
            val nextIndex = if (nextUncompletedIndex != -1) nextUncompletedIndex else minOf(activeIndex + 1, sets.size - 1)
            val nextSet = sets[nextIndex]

            triggerVibration()

            val restDurationSec = current.restSeconds.coerceAtLeast(5)
            lastLoggedSetIndex = activeIndex
            restRemainingMs = restDurationSec * 1000L
            lastRestTickRealtimeMs = SystemClock.elapsedRealtime()

            _uiState.update {
                it.copy(
                    exerciseSetsMap = updatedSetsMap,
                    completedSetsByExercise = updatedCompletedMap,
                    selectedSetIndex = nextIndex,
                    currentSetNumber = nextSet.setNumber,
                    weightKgInput = nextSet.weightKg,
                    completedRepsInput = nextSet.reps,
                    isResting = true,
                    restSecondsTotal = restDurationSec,
                    restSecondsRemaining = restDurationSec
                )
            }
            syncStateToTv()

            startRestTimer(onTimerFinished = { advanceIfExerciseCompleted() })
        }
    }

    /**
     * Alterna el estado completado de una serie al hacer clic directamente en el check
     */
    fun toggleSetCompleted(setIndex: Int) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val sets = state.exerciseSetsMap[currentEx.exercise_id]?.toMutableList() ?: return

        if (setIndex in sets.indices) {
            val item = sets[setIndex]
            val newCompleted = !item.isCompleted
            sets[setIndex] = item.copy(isCompleted = newCompleted)

            val updatedSetsMap = state.exerciseSetsMap.toMutableMap()
            updatedSetsMap[currentEx.exercise_id] = sets

            val updatedCompletedMap = state.completedSetsByExercise.toMutableMap()
            if (newCompleted) {
                val newCompletedSet = CompletedSet(
                    setNumber = item.setNumber,
                    targetReps = item.reps,
                    completedReps = item.reps,
                    weightKg = item.weightKg,
                    isCompleted = true
                )
                val existing = updatedCompletedMap[currentEx.exercise_id]?.filter { it.setNumber != item.setNumber } ?: emptyList()
                updatedCompletedMap[currentEx.exercise_id] = (existing + newCompletedSet).sortedBy { it.setNumber }
                triggerVibration()
            } else {
                val existing = updatedCompletedMap[currentEx.exercise_id]?.filter { it.setNumber != item.setNumber } ?: emptyList()
                updatedCompletedMap[currentEx.exercise_id] = existing
            }

            val nextUncompletedIndex = sets.indexOfFirst { !it.isCompleted }
            val nextIdx = if (nextUncompletedIndex != -1) nextUncompletedIndex else minOf(setIndex, sets.size - 1)
            val nextSet = sets[nextIdx]

            if (newCompleted) {
                val restDurationSec = item.restSeconds.coerceAtLeast(5)
                lastLoggedSetIndex = setIndex
                restRemainingMs = restDurationSec * 1000L
                lastRestTickRealtimeMs = SystemClock.elapsedRealtime()
                _uiState.update {
                    it.copy(
                        exerciseSetsMap = updatedSetsMap,
                        completedSetsByExercise = updatedCompletedMap,
                        selectedSetIndex = nextIdx,
                        currentSetNumber = nextSet.setNumber,
                        weightKgInput = nextSet.weightKg,
                        completedRepsInput = nextSet.reps,
                        isResting = true,
                        restSecondsTotal = restDurationSec,
                        restSecondsRemaining = restDurationSec
                    )
                }
                syncStateToTv()
                startRestTimer(onTimerFinished = { advanceIfExerciseCompleted() })
            } else {
                restTimerJob?.cancel()
                restRemainingMs = 0L
                _uiState.update {
                    it.copy(
                        exerciseSetsMap = updatedSetsMap,
                        completedSetsByExercise = updatedCompletedMap,
                        selectedSetIndex = setIndex,
                        currentSetNumber = item.setNumber,
                        weightKgInput = item.weightKg,
                        completedRepsInput = item.reps,
                        isResting = false,
                        restSecondsTotal = item.restSeconds,
                        restSecondsRemaining = item.restSeconds
                    )
                }
                syncStateToTv()
            }
        }
    }

    fun completeSet() {
        logActiveSet()
    }

    private fun startRestTimer(onTimerFinished: () -> Unit) {
        restTimerJob?.cancel()
        lastRestTickRealtimeMs = SystemClock.elapsedRealtime()
        restTimerJob = viewModelScope.launch {
            while (restRemainingMs > 0L && _uiState.value.isResting && !_uiState.value.isWorkoutFinished) {
                delay(150)
                val now = SystemClock.elapsedRealtime()
                val state = _uiState.value
                if (!state.isPaused) {
                    val delta = (now - lastRestTickRealtimeMs).coerceAtLeast(0L)
                    restRemainingMs = (restRemainingMs - delta).coerceAtLeast(0L)
                    val newSec = ((restRemainingMs + 999L) / 1000L).toInt()
                    if (newSec != state.restSecondsRemaining) {
                        _uiState.update { it.copy(restSecondsRemaining = newSec) }
                        syncStateToTv()
                    }
                }
                lastRestTickRealtimeMs = now
            }
            if (_uiState.value.isResting && restRemainingMs <= 0L && !_uiState.value.isWorkoutFinished) {
                triggerVibration()
                val latest = _uiState.value
                val currentEx = latest.routine?.exercises?.getOrNull(latest.currentExerciseIndex)
                val nextSetRest = currentEx?.let { ex ->
                    latest.exerciseSetsMap[ex.exercise_id]?.getOrNull(latest.selectedSetIndex)?.restSeconds
                } ?: (currentEx?.rest_seconds?.takeIf { it > 0 } ?: 60)
                _uiState.update {
                    it.copy(
                        isResting = false,
                        restSecondsTotal = nextSetRest,
                        restSecondsRemaining = nextSetRest
                    )
                }
                syncStateToTv()
                onTimerFinished()
            }
        }
    }

    fun addRestTime(seconds: Int) {
        val state = _uiState.value
        if (!state.isResting) {
            val currentEx = state.routine?.exercises?.getOrNull(state.currentExerciseIndex)
            val activeRest = currentEx?.let { ex ->
                state.exerciseSetsMap[ex.exercise_id]?.getOrNull(state.selectedSetIndex)?.restSeconds
            } ?: state.restSecondsTotal
            updateSetRestSeconds(state.selectedSetIndex, (activeRest + seconds).coerceIn(5, 600))
            return
        }
        val newRemainingMs = (restRemainingMs + seconds * 1000L).coerceAtLeast(0L)
        if (newRemainingMs <= 0L) {
            skipRest()
            return
        }
        restRemainingMs = newRemainingMs
        lastRestTickRealtimeMs = SystemClock.elapsedRealtime()
        val newRemainingSec = ((newRemainingMs + 999L) / 1000L).toInt()
        val newTotal = (state.restSecondsTotal + seconds).coerceIn(maxOf(5, newRemainingSec), 600)

        // Actualizar únicamente el descanso recordado de la serie que se acaba de registrar (nunca el de la siguiente serie)
        val updatedMap = state.exerciseSetsMap.toMutableMap()
        val currentEx = state.routine?.exercises?.getOrNull(state.currentExerciseIndex)
        if (currentEx != null && lastLoggedSetIndex >= 0) {
            val sets = updatedMap[currentEx.exercise_id]?.toMutableList()
            if (sets != null && lastLoggedSetIndex in sets.indices) {
                sets[lastLoggedSetIndex] = sets[lastLoggedSetIndex].copy(restSeconds = newTotal)
                updatedMap[currentEx.exercise_id] = sets
            }
        }

        _uiState.update {
            it.copy(
                exerciseSetsMap = updatedMap,
                restSecondsTotal = newTotal,
                restSecondsRemaining = newRemainingSec
            )
        }
        syncStateToTv()
    }

    fun setRestSecondsTotal(seconds: Int) {
        val clamped = seconds.coerceIn(5, 600)
        val state = _uiState.value
        val routine = state.routine
        val currentEx = routine?.exercises?.getOrNull(state.currentExerciseIndex)
        val updatedMap = state.exerciseSetsMap.toMutableMap()
        if (currentEx != null) {
            val sets = updatedMap[currentEx.exercise_id]?.toMutableList()
            if (sets != null && state.selectedSetIndex in sets.indices) {
                sets[state.selectedSetIndex] = sets[state.selectedSetIndex].copy(restSeconds = clamped)
                updatedMap[currentEx.exercise_id] = sets
            }
        }
        if (state.isResting) {
            restRemainingMs = clamped * 1000L
            lastRestTickRealtimeMs = SystemClock.elapsedRealtime()
        }
        _uiState.update {
            it.copy(
                exerciseSetsMap = updatedMap,
                restSecondsTotal = clamped,
                restSecondsRemaining = clamped
            )
        }
        syncStateToTv()
    }

    /**
     * Comprueba si todas las series del ejercicio actual ya están cumplidas (tras finalizar o saltar
     * su descanso correspondiente) y cambia automáticamente al siguiente ejercicio.
     */
    private fun advanceIfExerciseCompleted() {
        val latestState = _uiState.value
        val latestRoutine = latestState.routine ?: return
        val currentEx = latestRoutine.exercises.getOrNull(latestState.currentExerciseIndex) ?: return
        val latestSets = latestState.exerciseSetsMap[currentEx.exercise_id] ?: return
        val allCompleted = latestSets.isNotEmpty() && latestSets.all { it.isCompleted }
        if (allCompleted && latestState.currentExerciseIndex < latestRoutine.exercises.size - 1) {
            nextExercise()
        }
    }

    fun skipRest() {
        restTimerJob?.cancel()
        restRemainingMs = 0L
        val latest = _uiState.value
        val currentEx = latest.routine?.exercises?.getOrNull(latest.currentExerciseIndex)
        val nextSetRest = currentEx?.let { ex ->
            latest.exerciseSetsMap[ex.exercise_id]?.getOrNull(latest.selectedSetIndex)?.restSeconds
        } ?: (currentEx?.rest_seconds?.takeIf { it > 0 } ?: 60)
        _uiState.update {
            it.copy(
                isResting = false,
                restSecondsTotal = nextSetRest,
                restSecondsRemaining = nextSetRest
            )
        }
        syncStateToTv()
        advanceIfExerciseCompleted()
    }

    fun jumpToExercise(index: Int) {
        val state = _uiState.value
        val routine = state.routine ?: return
        if (index in routine.exercises.indices) {
            restTimerJob?.cancel()
            restRemainingMs = 0L
            lastLoggedSetIndex = -1
            val nextExercise = routine.exercises[index]
            val sets = state.exerciseSetsMap[nextExercise.exercise_id] ?: emptyList()
            val firstUncompleted = sets.indexOfFirst { !it.isCompleted }.takeIf { it != -1 } ?: 0
            val activeSet = sets.getOrNull(firstUncompleted)
            val nextRest = activeSet?.restSeconds?.takeIf { it > 0 }
                ?: (if (nextExercise.rest_seconds > 0) nextExercise.rest_seconds else 60)

            _uiState.update {
                it.copy(
                    currentExerciseIndex = index,
                    selectedSetIndex = firstUncompleted,
                    currentSetNumber = activeSet?.setNumber ?: 1,
                    targetReps = activeSet?.reps ?: nextExercise.reps,
                    completedRepsInput = activeSet?.reps ?: nextExercise.reps,
                    weightKgInput = activeSet?.weightKg ?: (nextExercise.recommended_weight_kg ?: it.weightKgInput),
                    isResting = false,
                    restSecondsTotal = nextRest,
                    restSecondsRemaining = nextRest
                )
            }
            syncStateToTv()
        }
    }

    fun nextExercise() {
        val state = _uiState.value
        val routine = state.routine ?: return
        val nextIndex = state.currentExerciseIndex + 1

        if (nextIndex < routine.exercises.size) {
            jumpToExercise(nextIndex)
        } else {
            finishWorkout()
        }
    }

    fun previousExercise() {
        val state = _uiState.value
        val prevIndex = state.currentExerciseIndex - 1
        if (prevIndex >= 0) {
            jumpToExercise(prevIndex)
        }
    }

    fun saveExerciseNote(note: String) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return
        val updatedNotes = state.exerciseNotes.toMutableMap()
        updatedNotes[currentEx.exercise_id] = note
        _uiState.update { it.copy(exerciseNotes = updatedNotes) }
    }

    fun swapCurrentExercise(replacementExercise: Exercise) {
        val state = _uiState.value
        val routine = state.routine ?: return
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex) ?: return

        val replacedDetail = currentEx.copy(
            exercise_id = replacementExercise.id,
            exercise_name = replacementExercise.name,
            demo_image_url = replacementExercise.demo_image_url,
            demo_video_url = replacementExercise.demo_video_url,
            difficulty_level = replacementExercise.difficulty_level,
            exercise_type = replacementExercise.exercise_type,
            specific_instructions = replacementExercise.execution_instructions
        )

        val updatedExercises = routine.exercises.toMutableList()
        updatedExercises[state.currentExerciseIndex] = replacedDetail
        val updatedRoutine = routine.copy(exercises = updatedExercises)

        val defaultSetsCount = currentEx.sets.takeIf { it > 0 } ?: 5
        val defaultWeight = currentEx.recommended_weight_kg ?: 60.0
        val defaultReps = currentEx.reps.takeIf { it > 0 } ?: 8
        val newSets = (1..defaultSetsCount).map { s ->
            ExerciseSetState(
                setNumber = s,
                weightKg = defaultWeight,
                reps = defaultReps,
                isCompleted = false
            )
        }
        val updatedSetsMap = state.exerciseSetsMap.toMutableMap()
        updatedSetsMap[replacementExercise.id] = newSets

        _uiState.update {
            it.copy(
                routine = updatedRoutine,
                exerciseSetsMap = updatedSetsMap,
                selectedSetIndex = 0,
                currentSetNumber = 1,
                weightKgInput = defaultWeight,
                completedRepsInput = defaultReps
            )
        }
        syncStateToTv()
    }

    fun finishWorkout() {
        if (_uiState.value.isWorkoutFinished) return
        cancelTimers()

        val state = _uiState.value
        val routine = state.routine ?: return

        // Guardar la sesión hasta donde esté recorrida
        val currentEx = routine.exercises.getOrNull(state.currentExerciseIndex)
        val workingSetsMap = state.exerciseSetsMap.mapValues { it.value.toMutableList() }.toMutableMap()
        if (currentEx != null && state.weightKgInput > 0 && state.completedRepsInput > 0) {
            val exSets = workingSetsMap[currentEx.exercise_id]
            if (exSets != null && state.selectedSetIndex in exSets.indices) {
                val currentSet = exSets[state.selectedSetIndex]
                if (!currentSet.isCompleted) {
                    exSets[state.selectedSetIndex] = currentSet.copy(
                        weightKg = state.weightKgInput,
                        reps = state.completedRepsInput,
                        isCompleted = true
                    )
                }
            }
        }

        val payloadSets = mutableListOf<CompletedSetItemPayload>()
        val exerciseSummaries = mutableListOf<CompletedExerciseSummary>()
        var totalSets = 0
        var totalVolume = 0.0

        routine.exercises.forEach { ex ->
            val sets = workingSetsMap[ex.exercise_id] ?: emptyList()
            val completedSets = sets.filter { it.isCompleted }
            if (completedSets.isNotEmpty()) {
                totalSets += completedSets.size
                val completedList = mutableListOf<CompletedSet>()
                completedSets.forEach { s ->
                    totalVolume += (s.reps * s.weightKg)
                    completedList.add(
                        CompletedSet(
                            setNumber = s.setNumber,
                            completedReps = s.reps,
                            weightKg = s.weightKg
                        )
                    )
                    val effectiveExImage = ex.demo_image_url?.takeIf { it.isNotBlank() }
                        ?: VideoThumbnailManager.capturedThumbnails[ex.exercise_id]?.takeUnless { it.startsWith("file://") }
                    payloadSets.add(
                        CompletedSetItemPayload(
                            exerciseId = ex.exercise_id,
                            exerciseName = ex.exercise_name ?: "Ejercicio",
                            exerciseImageUrl = effectiveExImage,
                            setNumber = s.setNumber,
                            reps = s.reps,
                            weightKg = s.weightKg,
                            restSeconds = s.restSeconds,
                            isCompleted = true
                        )
                    )
                }
                exerciseSummaries.add(
                    CompletedExerciseSummary(
                        exerciseId = ex.exercise_id,
                        exerciseName = ex.exercise_name ?: "Ejercicio #${ex.sequence_order}",
                        sets = completedList
                    )
                )
            }
        }

        val summary = WorkoutSummaryResult(
            routineId = routine.id,
            routineName = routine.name,
            totalDurationSeconds = state.elapsedWorkoutSeconds,
            totalSetsCompleted = totalSets,
            totalVolumeKg = totalVolume,
            exercisesSummary = exerciseSummaries,
            coverImageUrl = routine.cover_image_url
        )

        viewModelScope.launch {
            repository.finishWorkoutSession(summary, payloadSets)
        }

        _uiState.update {
            it.copy(
                isWorkoutFinished = true,
                isResting = false,
                summaryResult = summary
            )
        }

        syncStateToTv(isFinished = true, summary = summary)
        WorkoutKeepAliveService.clearWorkoutPipState()
        WorkoutKeepAliveService.stop(appContext)
    }

    fun cancelWorkout() {
        cancelTimers()
        viewModelScope.launch {
            repository.cancelWorkoutSession()
        }
        _uiState.update { it.copy(isWorkoutFinished = true, isResting = false) }
        WorkoutKeepAliveService.clearWorkoutPipState()
        WorkoutKeepAliveService.stop(appContext)
        // Limpiar el estado de la TV instantáneamente para que regrese al catálogo / modo monitor
        TvCastManager.resetWorkout(appContext)
    }

    fun syncStateToTv(isFinished: Boolean = false, summary: WorkoutSummaryResult? = null) {
        val state = _uiState.value
        val routine = state.routine
        val currentExercise = routine?.exercises?.getOrNull(state.currentExerciseIndex)
        val currentSets = state.exerciseSetsMap[currentExercise?.exercise_id] ?: emptyList()
        val totalSets = if (currentSets.isNotEmpty()) currentSets.size else (currentExercise?.sets ?: 5)

        // Mantener actualizado el estado de la mini-ventana PiP aunque no haya TV conectada
        if (routine != null && !isFinished && !state.isWorkoutFinished) {
            WorkoutKeepAliveService.updatePipState(
                ActiveWorkoutPipState(
                    isWorkoutActive = true,
                    routineName = routine.name,
                    exerciseName = currentExercise?.exercise_name ?: "Ejercicio",
                    elapsedSeconds = state.elapsedWorkoutSeconds,
                    currentSetNumber = state.currentSetNumber,
                    totalSets = totalSets,
                    isResting = state.isResting,
                    restRemainingSeconds = state.restSecondsRemaining,
                    restTotalSeconds = state.restSecondsTotal,
                    isPaused = state.isPaused
                )
            )
        } else {
            WorkoutKeepAliveService.clearWorkoutPipState()
        }

        if (TvCastManager.getEffectiveSessionId(appContext) == null) return
        if (routine == null) return
        val completedNumbers = currentSets.filter { it.isCompleted }.map { it.setNumber }
        val completedCount = completedNumbers.size

        val effectiveDemoImage = currentExercise?.demo_image_url?.takeIf { it.isNotBlank() }
            ?: currentExercise?.exercise_id?.let { id ->
                VideoThumbnailManager.capturedThumbnails[id]?.takeUnless { it.startsWith("file://") }
            }

        val catalogMatch = currentExercise?.let { ex ->
            state.availableExercisesCatalog.find {
                it.id == ex.exercise_id || it.name.equals(ex.exercise_name ?: "", ignoreCase = true)
            }
        }
        val effectiveInstructions = currentExercise?.execution_instructions?.takeIf { it.isNotBlank() }
            ?: catalogMatch?.execution_instructions?.takeIf { it.isNotBlank() }
            ?: currentExercise?.specific_instructions?.takeIf { it.isNotBlank() }
        val effectiveSafety = currentExercise?.safety_recommendations?.takeIf { it.isNotBlank() }
            ?: catalogMatch?.safety_recommendations?.takeIf { it.isNotBlank() }
        val effectiveEquipment = currentExercise?.equipment_names?.takeIf { it.isNotEmpty() }
            ?: catalogMatch?.resolvedEquipmentNames().orEmpty()
        val effectiveNameEn = currentExercise?.exercise_name_en?.takeIf { it.isNotBlank() }
            ?: catalogMatch?.name_en?.takeIf { it.isNotBlank() }

        val payload = TvLiveWorkoutPayload(
            sessionId = "",
            routineName = routine.name,
            exerciseName = currentExercise?.exercise_name ?: "Ejercicio",
            exerciseNameEn = effectiveNameEn,
            demoImageUrl = effectiveDemoImage,
            demoVideoUrl = currentExercise?.demo_video_url,
            executionInstructions = effectiveInstructions,
            safetyRecommendations = effectiveSafety,
            equipmentNames = effectiveEquipment,
            currentExerciseIndex = state.currentExerciseIndex,
            totalExercises = routine.exercises.size,
            currentSetNumber = state.currentSetNumber,
            totalSets = totalSets,
            completedSetsCount = completedCount,
            completedSetNumbers = completedNumbers,
            reps = state.completedRepsInput,
            weightKg = state.weightKgInput,
            isResting = state.isResting,
            restSecondsRemaining = state.restSecondsRemaining,
            restSecondsTotal = state.restSecondsTotal,
            elapsedWorkoutSeconds = state.elapsedWorkoutSeconds,
            isPaused = state.isPaused,
            isFinished = isFinished,
            summary = summary?.let {
                TvWorkoutSummaryPayload(
                    totalDurationSeconds = it.totalDurationSeconds,
                    totalSetsCompleted = it.totalSetsCompleted,
                    totalVolumeKg = it.totalVolumeKg
                )
            }
        )
        TvCastManager.broadcastWorkoutState(payload, appContext)
    }

    private fun triggerVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(200)
                }
            }
        } catch (_: Exception) {}
    }

    fun cancelTimers() {
        workoutTimerJob?.cancel()
        restTimerJob?.cancel()
        tvRemoteCommandsSseJob?.cancel()
        tvRemoteCommandsFallbackJob?.cancel()
    }

    override fun onCleared() {
        super.onCleared()
        cancelTimers()
    }
}
