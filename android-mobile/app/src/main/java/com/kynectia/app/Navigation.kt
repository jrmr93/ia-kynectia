package com.kynectia.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.kynectia.app.data.model.Exercise
import com.kynectia.app.data.model.WorkoutSummaryResult
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.ui.auth.LoginScreen
import com.kynectia.app.ui.auth.OnboardingScreen
import com.kynectia.app.ui.common.MobileUserDeactivatedOverlay
import com.kynectia.app.ui.common.OfflineModeIndicator
import com.kynectia.app.ui.exercises.ExerciseDetailDialog
import com.kynectia.app.ui.main.MainScreen
import com.kynectia.app.ui.player.WorkoutPlayerScreen
import com.kynectia.app.ui.player.WorkoutPlayerViewModel
import com.kynectia.app.ui.summary.WorkoutSummaryScreen
import com.kynectia.app.ui.workouts.create.CreateEditRoutineScreen

@Composable
fun MainNavigation() {
    val context = LocalContext.current
    val repository = remember { TrainingRepository(context) }
    val sessionManager = remember { repository.getSessionManager() }

    val initialDestination = if (!sessionManager.isLoggedIn) {
        Login
    } else {
        val prof = sessionManager.getUserProfile()
        val isDev = sessionManager.isDeveloper || prof.isDeveloper || prof.userType.equals("desarrollador", ignoreCase = true)
        if (!isDev && !prof.onboardingCompleted) Onboarding(isEditing = false) else Main
    }
    val backStack = rememberNavBackStack(initialDestination)

    val isOffline by TrainingRepository.isOfflineOrFallback.collectAsState()
    val isUserDeactivated by TrainingRepository.isUserDeactivated.collectAsState()
    val pendingStartRoutineId by TvCastManager.pendingStartRoutineId.collectAsState()
    val pendingShowExerciseId by TvCastManager.pendingShowExerciseId.collectAsState()
    var remoteExerciseDetail by remember { mutableStateOf<Exercise?>(null) }

    // Comprobación inicial no bloqueante de conectividad con el servidor backend
    LaunchedEffect(Unit) {
        repository.checkServerConnection()
    }

    // Visualización remota de ejercicio solicitada (p. ej. desde Amazon Alexa)
    LaunchedEffect(pendingShowExerciseId, isUserDeactivated) {
        val exId = pendingShowExerciseId ?: return@LaunchedEffect
        TvCastManager.consumePendingShowExerciseId()
        if (isUserDeactivated || !sessionManager.isLoggedIn) return@LaunchedEffect
        val match = try {
            repository.getExercises().firstOrNull { it.id == exId }
        } catch (_: Exception) {
            null
        }
        if (match != null) {
            remoteExerciseDetail = match
        }
    }

    // Inicio automático de rutina solicitado de forma remota (p. ej. desde Amazon Alexa)
    LaunchedEffect(pendingStartRoutineId, isUserDeactivated) {
        val routineId = pendingStartRoutineId ?: return@LaunchedEffect
        if (isUserDeactivated || !sessionManager.isLoggedIn) {
            TvCastManager.consumePendingStartRoutineId()
            return@LaunchedEffect
        }
        val alreadyPlaying = backStack.any { it is Player }
        TvCastManager.consumePendingStartRoutineId()
        if (!alreadyPlaying) {
            backStack.add(Player(routineId))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            entryProvider = entryProvider {
                entry<Login> {
                    LoginScreen(
                        repository = repository,
                        onLoginSuccess = { needsOnboarding ->
                            while (backStack.isNotEmpty()) {
                                backStack.removeLastOrNull()
                            }
                            if (needsOnboarding) {
                                backStack.add(Onboarding(isEditing = false))
                            } else {
                                backStack.add(Main)
                            }
                        }
                    )
                }

                entry<Onboarding> { key ->
                    OnboardingScreen(
                        repository = repository,
                        isEditing = key.isEditing,
                        onCompleted = {
                            if (key.isEditing) {
                                backStack.removeLastOrNull()
                            } else {
                                while (backStack.isNotEmpty()) {
                                    backStack.removeLastOrNull()
                                }
                                backStack.add(Main)
                            }
                        },
                        onBack = if (key.isEditing) { { backStack.removeLastOrNull() } } else null
                    )
                }

                entry<Main> {
                    MainScreen(
                        onItemClick = { navKey -> backStack.add(navKey) },
                        onLogout = {
                            while (backStack.isNotEmpty()) {
                                backStack.removeLastOrNull()
                            }
                            backStack.add(Login)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                entry<Player> { key ->
                    val playerViewModel = remember(key.routineId) {
                        WorkoutPlayerViewModel(repository, context).apply {
                            loadRoutine(key.routineId)
                        }
                    }

                    DisposableEffect(playerViewModel) {
                        onDispose {
                            playerViewModel.cancelTimers()
                        }
                    }

                    WorkoutPlayerScreen(
                        viewModel = playerViewModel,
                        onWorkoutFinished = { result ->
                            if (backStack.size > 1 && backStack.lastOrNull() is Player) {
                                backStack.removeLastOrNull()
                            }
                            backStack.add(
                                Summary(
                                    routineId = result.routineId,
                                    routineName = result.routineName,
                                    totalDurationSeconds = result.totalDurationSeconds,
                                    totalSetsCompleted = result.totalSetsCompleted,
                                    totalVolumeKg = result.totalVolumeKg
                                )
                            )
                        },
                        onBack = {
                            if (backStack.size > 1 && backStack.lastOrNull() is Player) {
                                backStack.removeLastOrNull()
                            }
                        }
                    )
                }

                entry<Summary> { key ->
                    WorkoutSummaryScreen(
                        summary = WorkoutSummaryResult(
                            routineId = key.routineId,
                            routineName = key.routineName,
                            totalDurationSeconds = key.totalDurationSeconds,
                            totalSetsCompleted = key.totalSetsCompleted,
                            totalVolumeKg = key.totalVolumeKg,
                            exercisesSummary = emptyList()
                        ),
                        onFinish = {
                            com.kynectia.app.data.tv.TvCastManager.resetWorkout(context)
                            while (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        }
                    )
                }

                entry<CreateEditRoutine> { key ->
                    CreateEditRoutineScreen(
                        routineId = key.routineId,
                        repository = repository,
                        onNavigateBack = { backStack.removeLastOrNull() },
                        onRoutineSaved = {
                            backStack.removeLastOrNull()
                        }
                    )
                }
            }
        )

        // Indicador discreto y no invasivo siempre presente en la parte superior cuando está en modo fallback / offline
        AnimatedVisibility(
            visible = isOffline,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp)
        ) {
            OfflineModeIndicator(
                onRetryConnection = {
                    repository.checkServerConnection()
                }
            )
        }

        // Bloqueo en tiempo real si el usuario está desactivado por el administrador
        if (isUserDeactivated) {
            MobileUserDeactivatedOverlay(
                onSignOut = {
                    sessionManager.clearSession()
                    while (backStack.isNotEmpty()) {
                        backStack.removeLastOrNull()
                    }
                    backStack.add(Login)
                }
            )
        }

        // Ficha detallada del ejercicio abierta remotamente desde Alexa
        remoteExerciseDetail?.let { ex ->
            ExerciseDetailDialog(
                exercise = ex,
                onDismiss = { remoteExerciseDetail = null }
            )
        }
    }
}
