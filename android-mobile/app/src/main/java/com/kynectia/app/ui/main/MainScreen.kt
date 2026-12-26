package com.kynectia.app.ui.main

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.kynectia.app.notifications.KynectiaNotificationHelper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import com.kynectia.app.CreateEditRoutine
import com.kynectia.app.Player
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.UniversalMusicBar
import com.kynectia.app.ui.exercises.ExercisesScreen
import com.kynectia.app.ui.exercises.ExercisesViewModel
import com.kynectia.app.ui.history.WorkoutHistoryScreen
import com.kynectia.app.ui.nutrition.NutritionScreen
import com.kynectia.app.ui.progress.BodyProgressScreen
import com.kynectia.app.ui.reminders.RemindersScreen
import com.kynectia.app.ui.settings.SettingsScreen
import com.kynectia.app.ui.workouts.WorkoutsScreen
import com.kynectia.app.ui.workouts.WorkoutsViewModel

enum class MainTab {
    WORKOUTS,
    EXERCISES,
    HISTORY,
    PROGRESS,
    NUTRITION,
    REMINDERS,
    SETTINGS
}

@Composable
fun MainScreen(
    onItemClick: (NavKey) -> Unit,
    onLogout: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(MainTab.WORKOUTS) }
    var pendingHistoryDateIso by remember { mutableStateOf<String?>(null) }
    var jumpToLatestHistoryDate by remember { mutableStateOf(false) }
    var lockedTabNotice by remember { mutableStateOf<String?>(null) }
    val subscription by TrainingRepository.userSubscription.collectAsState()

    val context = LocalContext.current
    val repository = remember { TrainingRepository(context) }
    val workoutsViewModel = remember { WorkoutsViewModel(repository) }
    val exercisesViewModel = remember { ExercisesViewModel(repository) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            KynectiaNotificationHelper.registerCurrentToken(context)
        }
    }

    LaunchedEffect(Unit) {
        KynectiaNotificationHelper.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                KynectiaNotificationHelper.registerCurrentToken(context)
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            KynectiaNotificationHelper.registerCurrentToken(context)
        }
    }

    val pendingDeepLink by KynectiaNotificationHelper.pendingDeepLink.collectAsState()
    val pendingShowMuscleExercises by com.kynectia.app.data.tv.TvCastManager.pendingShowMuscleExercises.collectAsState()
    LaunchedEffect(pendingShowMuscleExercises) {
        val muscle = pendingShowMuscleExercises ?: return@LaunchedEffect
        com.kynectia.app.data.tv.TvCastManager.consumePendingShowMuscleExercises()
        exercisesViewModel.onMuscleSelected(muscle)
        selectedTab = MainTab.EXERCISES
    }
    LaunchedEffect(pendingDeepLink) {
        val (actionType, actionTarget) = KynectiaNotificationHelper.consumeDeepLink() ?: return@LaunchedEffect
        when (actionType) {
            "routine" -> {
                val rid = actionTarget.toIntOrNull()
                if (rid != null && rid > 0) {
                    onItemClick(Player(rid))
                } else {
                    selectedTab = MainTab.WORKOUTS
                }
            }
            "exercise", "exercises" -> selectedTab = MainTab.EXERCISES
            "workouts" -> selectedTab = MainTab.WORKOUTS
            "progress" -> {
                if (subscription.features.allowBodyMeasurements) {
                    selectedTab = MainTab.PROGRESS
                } else {
                    lockedTabNotice = "Tu plan \"${subscription.planName}\" no incluye el módulo de peso y medidas corporales."
                }
            }
            "settings" -> selectedTab = MainTab.SETTINGS
            "url" -> {
                if (actionTarget.isNotBlank()) {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(actionTarget)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    } catch (_: Exception) {}
                }
            }
        }
    }

    if (!lockedTabNotice.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { lockedTabNotice = null },
            containerColor = DarkSurface,
            title = { Text("Función no incluida", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = { Text(lockedTabNotice!!, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = { lockedTabNotice = null },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco)
                ) {
                    Text("Entendido", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = DarkBackground,
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Reproductor musical universal siempre visible en todas las pantallas
                UniversalMusicBar(
                    docked = true,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                NavigationBar(
                    containerColor = DarkSurface,
                    contentColor = TextPrimary
                ) {
                NavigationBarItem(
                    selected = selectedTab == MainTab.WORKOUTS,
                    onClick = { selectedTab = MainTab.WORKOUTS },
                    icon = { Icon(Icons.Default.FitnessCenter, contentDescription = "Rutinas") },
                    label = { Text("Rutinas", fontSize = 9.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Blanco,
                        selectedTextColor = KynectiaLime,
                        indicatorColor = KynectiaLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == MainTab.EXERCISES,
                    onClick = { selectedTab = MainTab.EXERCISES },
                    icon = { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "Ejercicios") },
                    label = { Text("Ejercicios", fontSize = 9.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Blanco,
                        selectedTextColor = KynectiaLime,
                        indicatorColor = KynectiaLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == MainTab.HISTORY,
                    onClick = { selectedTab = MainTab.HISTORY },
                    icon = { Icon(Icons.Default.DateRange, contentDescription = "Historial") },
                    label = { Text("Historial", fontSize = 9.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Blanco,
                        selectedTextColor = KynectiaLime,
                        indicatorColor = KynectiaLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == MainTab.PROGRESS,
                    onClick = {
                        if (subscription.features.allowBodyMeasurements) {
                            selectedTab = MainTab.PROGRESS
                        } else {
                            lockedTabNotice = "Tu plan \"${subscription.planName}\" no incluye el módulo de peso y medidas corporales."
                        }
                    },
                    icon = { Icon(Icons.Default.MonitorWeight, contentDescription = "Medidas") },
                    label = { Text("Medidas", fontSize = 9.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Blanco,
                        selectedTextColor = KynectiaLime,
                        indicatorColor = KynectiaLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == MainTab.NUTRITION,
                    onClick = {
                        if (subscription.features.allowNutritionModule) {
                            selectedTab = MainTab.NUTRITION
                        } else {
                            lockedTabNotice = "Tu plan \"${subscription.planName}\" no incluye el módulo de alimentación."
                        }
                    },
                    icon = { Icon(Icons.Default.Restaurant, contentDescription = "Alimentación") },
                    label = { Text("Alimentación", fontSize = 7.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Blanco,
                        selectedTextColor = KynectiaLime,
                        indicatorColor = KynectiaLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == MainTab.REMINDERS,
                    onClick = {
                        if (subscription.features.allowReminders) {
                            selectedTab = MainTab.REMINDERS
                        } else {
                            lockedTabNotice = "Tu plan \"${subscription.planName}\" no incluye recordatorios y alarmas."
                        }
                    },
                    icon = { Icon(Icons.Default.NotificationsActive, contentDescription = "Recordatorios") },
                    label = { Text("Recordatorios", fontSize = 7.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Blanco,
                        selectedTextColor = KynectiaLime,
                        indicatorColor = KynectiaLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == MainTab.SETTINGS,
                    onClick = { selectedTab = MainTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Ajustes") },
                    label = { Text("Ajustes", fontSize = 9.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Blanco,
                        selectedTextColor = KynectiaLime,
                        indicatorColor = KynectiaLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
            }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (selectedTab) {
                MainTab.WORKOUTS -> {
                    WorkoutsScreen(
                        viewModel = workoutsViewModel,
                        onStartWorkout = { routineId ->
                            onItemClick(Player(routineId))
                        },
                        onCreateRoutine = {
                            onItemClick(CreateEditRoutine())
                        },
                        onEditRoutine = { routineId ->
                            onItemClick(CreateEditRoutine(routineId))
                        },
                        onOpenHistoryAtDate = { dateIso ->
                            pendingHistoryDateIso = dateIso
                            jumpToLatestHistoryDate = dateIso.isNullOrBlank()
                            selectedTab = MainTab.HISTORY
                        }
                    )
                }
                MainTab.EXERCISES -> {
                    ExercisesScreen(viewModel = exercisesViewModel)
                }
                MainTab.HISTORY -> {
                    WorkoutHistoryScreen(
                        repository = repository,
                        initialDateIso = pendingHistoryDateIso,
                        jumpToLatestIfNoDate = jumpToLatestHistoryDate,
                        onInitialDateConsumed = {
                            pendingHistoryDateIso = null
                            jumpToLatestHistoryDate = false
                        }
                    )
                }
                MainTab.PROGRESS -> {
                    BodyProgressScreen(repository = repository)
                }
                MainTab.NUTRITION -> {
                    NutritionScreen(repository = repository)
                }
                MainTab.REMINDERS -> {
                    RemindersScreen(repository = repository)
                }
                MainTab.SETTINGS -> {
                    SettingsScreen(
                        sessionManager = repository.getSessionManager(),
                        onBack = { selectedTab = MainTab.WORKOUTS },
                        onLogout = onLogout,
                        onEditPhysicalProfile = { onItemClick(com.kynectia.app.Onboarding(isEditing = true)) }
                    )
                }
            }
        }
    }
}
