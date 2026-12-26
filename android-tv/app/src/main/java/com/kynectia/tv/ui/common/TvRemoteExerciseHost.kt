package com.kynectia.tv.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.kynectia.tv.data.Exercise
import com.kynectia.tv.data.TvOfflineCacheStorage
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.theme.DarkBackground
import com.kynectia.tv.ui.catalog.TvExerciseFullDetailPane
import com.kynectia.tv.ui.catalog.TvExercisesCatalogDialog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object TvRemoteExerciseController {
    private val _exerciseId = MutableStateFlow<Int?>(null)
    val exerciseId: StateFlow<Int?> = _exerciseId.asStateFlow()

    private val _muscleFilter = MutableStateFlow<String?>(null)
    val muscleFilter: StateFlow<String?> = _muscleFilter.asStateFlow()

    fun openExercise(id: Int) {
        if (id > 0) {
            _muscleFilter.value = null
            _exerciseId.value = id
        }
    }

    fun openMuscleExercises(muscleName: String) {
        val clean = muscleName.trim()
        if (clean.isNotBlank()) {
            _exerciseId.value = null
            _muscleFilter.value = clean
        }
    }

    fun dismiss() {
        _exerciseId.value = null
        _muscleFilter.value = null
    }
}

/**
 * Host global en pantalla completa para mostrar la ficha detallada de un ejercicio
 * o el catálogo filtrado por grupo muscular cuando se solicita desde Amazon Alexa.
 */
@Composable
fun TvRemoteExerciseHost() {
    val targetId by TvRemoteExerciseController.exerciseId.collectAsState()
    val targetMuscle by TvRemoteExerciseController.muscleFilter.collectAsState()

    if (targetMuscle != null) {
        TvExercisesCatalogDialog(
            onClose = { TvRemoteExerciseController.dismiss() },
            initialMuscle = targetMuscle
        )
        return
    }

    val id = targetId ?: return

    val context = LocalContext.current
    val repository = remember { TvTrainingRepository(context.applicationContext) }
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()
    val isVertical = LocalTvOrientation.current.isVerticalLayout

    var exercise by remember(id) {
        mutableStateOf<Exercise?>(
            TvOfflineCacheStorage.getCachedExercises()?.firstOrNull { it.id == id }
        )
    }

    LaunchedEffect(id) {
        if (exercise == null) {
            val fresh = try {
                repository.getExercises()
            } catch (_: Exception) {
                emptyList()
            }
            val found = fresh.firstOrNull { it.id == id }
            if (found != null) {
                exercise = found
            } else {
                TvRemoteExerciseController.dismiss()
            }
        }
    }

    val currentExercise = exercise ?: return

    TvOrientedDialog(
        onDismissRequest = { TvRemoteExerciseController.dismiss() },
        dismissOnClickOutside = true
    ) {
        Surface(
            color = DarkBackground,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                TvExerciseFullDetailPane(
                    exercise = currentExercise,
                    allowVideo = isLocalOnly || subscription.features.allowVideoPlayback,
                    allowInstructions = isLocalOnly || subscription.features.allowInstructions,
                    allowSafety = isLocalOnly || subscription.features.allowSafetyRecommendations,
                    isVertical = isVertical,
                    onBack = { TvRemoteExerciseController.dismiss() }
                )
            }
        }
    }
}
