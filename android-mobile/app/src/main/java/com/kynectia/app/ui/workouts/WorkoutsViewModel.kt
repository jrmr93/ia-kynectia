package com.kynectia.app.ui.workouts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kynectia.app.data.api.MockDataProvider
import com.kynectia.app.data.local.ActiveSessionInfo
import com.kynectia.app.data.local.ActiveSessionManager
import com.kynectia.app.data.model.MyRoutinesResponse
import com.kynectia.app.data.model.WorkoutRoutine
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WorkoutsUiState(
    val isLoading: Boolean = false,
    val routines: List<WorkoutRoutine> = MockDataProvider.mockRoutines,
    val allRoutines: List<WorkoutRoutine> = MockDataProvider.mockRoutines,
    val searchQuery: String = "",
    val selectedDifficulty: String? = null,
    val showOnlyCustom: Boolean = true,
    val customCount: Int = 0,
    val myRoutineIds: List<Int> = emptyList(),
    val baseRoutineIds: List<Int> = emptyList(),
    val cyclicRoutinesEnabled: Boolean = false,
    val suggestedNextRoutine: WorkoutRoutine? = null,
    val suggestedNextPosition: Int? = null,
    val lastCompletedRoutineName: String? = null,
    val lastCompletedDate: String? = null,
    val errorMessage: String? = null
)

class WorkoutsViewModel(private val repository: TrainingRepository) : ViewModel() {

    val activeSession: StateFlow<ActiveSessionInfo?> = ActiveSessionManager.activeSession

    private val _uiState = MutableStateFlow(WorkoutsUiState())
    val uiState: StateFlow<WorkoutsUiState> = _uiState.asStateFlow()

    init {
        loadRoutines()
        viewModelScope.launch {
            repository.syncActiveSessionFromBackend()
        }
        viewModelScope.launch {
            repository.refreshMyRoutines()
        }
        viewModelScope.launch {
            repository.cachedWorkoutsFlow.collect {
                loadRoutines()
            }
        }
        viewModelScope.launch {
            TrainingRepository.myRoutinesState.collect {
                applyMyRoutinesState(it)
            }
        }
    }

    private fun applyMyRoutinesState(myState: MyRoutinesResponse) {
        _uiState.update { current ->
            val all = current.allRoutines
            val byId = (all + myState.myRoutines).associateBy { it.id }
            val orderedSaved = myState.routineIds.mapNotNull { byId[it] }
            val localCustomNotInSaved = all.filter {
                it.is_custom &&
                    it.owner_user_id == null &&
                    !myState.routineIds.contains(it.id)
            }
            val myRoutinesCombined = orderedSaved + localCustomNotInSaved

            val displayList = if (current.showOnlyCustom) {
                myRoutinesCombined
            } else {
                current.routines
            }

            val suggested = myState.suggestedNextRoutineId?.let { byId[it] }
                ?: if (myState.cyclicRoutinesEnabled && myRoutinesCombined.isNotEmpty()) myRoutinesCombined.first() else null

            current.copy(
                routines = displayList,
                customCount = myRoutinesCombined.size,
                myRoutineIds = myState.routineIds,
                baseRoutineIds = myState.baseRoutineIds,
                cyclicRoutinesEnabled = myState.cyclicRoutinesEnabled,
                suggestedNextRoutine = suggested,
                suggestedNextPosition = myState.suggestedNextPosition ?: if (suggested != null) 1 else null,
                lastCompletedRoutineName = myState.lastCompletedRoutineName,
                lastCompletedDate = myState.lastCompletedDate
            )
        }
    }

    fun loadRoutines() {
        viewModelScope.launch {
            try {
                launch { repository.syncActiveSessionFromBackend() }
                val allUnfiltered = repository.getWorkouts()
                val allList = repository.getWorkouts(
                    search = _uiState.value.searchQuery.ifBlank { null },
                    difficultyLevel = _uiState.value.selectedDifficulty
                )
                val myState = TrainingRepository.myRoutinesState.value
                val byId = (allUnfiltered + myState.myRoutines).associateBy { it.id }
                val orderedSaved = myState.routineIds.mapNotNull { byId[it] }
                val localCustomNotInSaved = allUnfiltered.filter {
                    it.is_custom &&
                        it.owner_user_id == null &&
                        !myState.routineIds.contains(it.id)
                }
                val myRoutinesCombined = orderedSaved + localCustomNotInSaved

                val query = _uiState.value.searchQuery.trim()
                val filteredMyRoutines = if (query.isBlank()) {
                    myRoutinesCombined
                } else {
                    myRoutinesCombined.filter {
                        it.name.contains(query, ignoreCase = true) ||
                            (it.description?.contains(query, ignoreCase = true) == true)
                    }
                }

                val displayList = if (_uiState.value.showOnlyCustom) {
                    filteredMyRoutines
                } else {
                    allList
                }

                val suggested = myState.suggestedNextRoutineId?.let { byId[it] }
                    ?: if (myState.cyclicRoutinesEnabled && myRoutinesCombined.isNotEmpty()) myRoutinesCombined.first() else null

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        routines = displayList,
                        allRoutines = allUnfiltered,
                        customCount = myRoutinesCombined.size,
                        myRoutineIds = myState.routineIds,
                        baseRoutineIds = myState.baseRoutineIds,
                        cyclicRoutinesEnabled = myState.cyclicRoutinesEnabled,
                        suggestedNextRoutine = suggested,
                        suggestedNextPosition = myState.suggestedNextPosition ?: if (suggested != null) 1 else null,
                        lastCompletedRoutineName = myState.lastCompletedRoutineName,
                        lastCompletedDate = myState.lastCompletedDate
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.message) }
            }
        }
    }

    fun toggleRoutineInMyRoutines(routineId: Int) {
        viewModelScope.launch {
            val isAlready = _uiState.value.myRoutineIds.contains(routineId) ||
                _uiState.value.baseRoutineIds.contains(routineId)
            if (isAlready) {
                repository.removeRoutineFromMyRoutines(routineId)
            } else {
                repository.addRoutineToMyRoutines(routineId)
            }
            loadRoutines()
        }
    }

    fun moveMyRoutine(routineId: Int, delta: Int) {
        viewModelScope.launch {
            repository.moveMyRoutine(routineId, delta)
            loadRoutines()
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        loadRoutines()
    }

    fun onDifficultySelected(difficulty: String?) {
        _uiState.update { it.copy(selectedDifficulty = difficulty, showOnlyCustom = false) }
        loadRoutines()
    }

    fun onShowOnlyCustomSelected() {
        _uiState.update { it.copy(showOnlyCustom = true, selectedDifficulty = null) }
        loadRoutines()
    }

    fun onShowAllSelected() {
        _uiState.update { it.copy(showOnlyCustom = false, selectedDifficulty = null) }
        loadRoutines()
    }

    fun deleteRoutine(routineId: Int) {
        viewModelScope.launch {
            repository.deleteCustomWorkout(routineId)
            loadRoutines()
        }
    }

    fun duplicateRoutine(routine: WorkoutRoutine) {
        viewModelScope.launch {
            val duplicated = routine.copy(
                id = 0,
                name = "${routine.name} (Mi versión)",
                description = routine.description ?: "Rutina personalizada basada en ${routine.name}",
                is_custom = true
            )
            repository.saveCustomWorkout(duplicated)
            loadRoutines()
        }
    }

    fun cancelActiveSession() {
        viewModelScope.launch {
            repository.cancelWorkoutSession()
            TvCastManager.resetWorkout()
        }
    }
}
