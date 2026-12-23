package com.kynectia.tv.ui.catalog

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.common.safeRequestFocus
import com.kynectia.tv.ui.common.tvDirFocus
import com.kynectia.tv.ui.common.tvDirKeyJump
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.data.WorkoutRoutine
import com.kynectia.tv.system.TvAutoStartManager
import com.kynectia.tv.system.TvMouseModeManager
import com.kynectia.tv.system.TvVolumeKeyAction
import com.kynectia.tv.system.TvVolumeKeysManager
import com.kynectia.tv.system.TvWorkoutPanelsManager
import com.kynectia.tv.music.TvMusicControlManager
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvDisplayOrientation
import com.kynectia.tv.ui.common.TvBrandLogo
import com.kynectia.tv.ui.common.TvUserAvatar
import com.kynectia.tv.ui.workout.CristalVideoFramingControlPad
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import com.kynectia.tv.utils.TvVideoThumbnailManager

@Composable
fun TvRoutinesCatalogScreen(
    routines: List<WorkoutRoutine>,
    selectedCategory: String?,
    selectedDifficulty: String?,
    isOffline: Boolean,
    isPaired: Boolean = false,
    lastConnectedAccount: String? = null,
    offlineWarning: String? = null,
    showSignOutDialog: Boolean = false,
    activeSessionRoutine: WorkoutRoutine? = null,
    blockedRoutineAttempt: WorkoutRoutine? = null,
    showHistory: Boolean = false,
    historyItems: List<com.kynectia.tv.data.TvWorkoutHistoryItem> = emptyList(),
    historyInitialDate: String? = null,
    historyJumpToLatest: Boolean = false,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    onFilterChange: (category: String?, difficulty: String?) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onResumeActiveSession: () -> Unit = {},
    onDismissBlockedDialog: () -> Unit = {},
    onCancelAndStartNew: (WorkoutRoutine) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenHistoryAtDate: (String?) -> Unit = { onOpenHistory() },
    onCloseHistory: () -> Unit = {},
    onDeleteSession: (Int) -> Unit = {},
    onDeleteSessions: (List<Int>) -> Unit = { ids -> ids.forEach { onDeleteSession(it) } },
    onOpenPairing: () -> Unit,
    onOpenCompanionStandby: () -> Unit = {},
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleTheme: () -> Unit = {},
    onNetworkModeChanged: () -> Unit = {},
    onToggleMyRoutine: (Int) -> Unit = {},
    onMoveMyRoutine: (Int, Int) -> Unit = { _, _ -> },
    onToggleCyclicRoutines: (Boolean) -> Unit = {},
    onDismissOfflineWarning: () -> Unit = {},
    onPromptSignOut: () -> Unit = {},
    onConfirmSignOut: () -> Unit = {},
    onDismissSignOut: () -> Unit = {}
) {
    var activeRoutine by remember {
        mutableStateOf(routines.firstOrNull())
    }
    var reorderingRoutineId by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(routines) {
        val currentId = activeRoutine?.id
        activeRoutine = routines.find { it.id == currentId } ?: routines.firstOrNull()
    }
    LaunchedEffect(selectedCategory) {
        if (!selectedCategory.equals("Mis Rutinas", ignoreCase = true)) {
            reorderingRoutineId = null
        }
    }
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val myRoutinesState by TvTrainingRepository.myRoutinesState.collectAsState()
    var pendingRoutineToStart by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var planLimitNotice by remember { mutableStateOf<String?>(null) }
    var cyclicSuggestionDismissed by remember { mutableStateOf(false) }

    val suggestedCyclicRoutine = remember(myRoutinesState, routines) {
        if (!myRoutinesState.cyclicRoutinesEnabled) null
        else myRoutinesState.suggestedNextRoutineId?.let { nextId ->
            routines.find { it.id == nextId }
        }
    }

    LaunchedEffect(suggestedCyclicRoutine?.id) {
        if (suggestedCyclicRoutine != null && activeRoutine == null) {
            activeRoutine = suggestedCyclicRoutine
        }
    }

    val handleStartRequest: (WorkoutRoutine) -> Unit = { routine ->
        if (activeSessionRoutine != null) {
            onStartRoutine(routine)
        } else {
            val maxWeekly = subscription.features.maxWeeklyWorkouts
            if (isPaired && !TvTrainingRepository.isLocalOnlyMode.value && maxWeekly != null && subscription.usage.weeklyWorkoutsUsed >= maxWeekly) {
                planLimitNotice = "Has alcanzado el límite semanal de $maxWeekly entrenamiento(s) de tu plan ${subscription.planName} (${subscription.usage.weeklyWorkoutsUsed}/$maxWeekly esta semana)."
            } else {
                pendingRoutineToStart = routine
            }
        }
    }

    val filterOptions = remember {
        listOf(
            "Mis Rutinas" to ("Mis Rutinas" to null),
            "Todas" to (null to null),
            "Fuerza" to ("Fuerza" to null),
            "Tren Inferior" to ("Tren Inferior" to null),
            "Full Body" to ("Full Body" to null),
            "Principiante" to (null to "beginner"),
            "Intermedio" to (null to "intermediate"),
            "Avanzado" to (null to "advanced")
        )
    }

    val topBarFocusRequester = remember { FocusRequester() }
    val firstFilterFocusRequester = remember { FocusRequester() }
    val firstCardFocusRequester = remember { FocusRequester() }
    val startButtonFocusRequester = remember { FocusRequester() }
    val rotateFocusRequester = remember { FocusRequester() }
    var keepRotateFocusTick by remember { mutableIntStateOf(0) }
    val handleRotateClick: () -> Unit = {
        keepRotateFocusTick++
        onRotateScreen()
    }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showExercisesCatalog by remember { mutableStateOf(false) }
    var routineToInspectExercises by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var routineLongPressMenu by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var routineToEditInMyRoutines by remember { mutableStateOf<WorkoutRoutine?>(null) }

    val hasAnyModal = pendingRoutineToStart != null ||
        planLimitNotice != null ||
        blockedRoutineAttempt != null ||
        showHistory ||
        showExercisesCatalog ||
        routineLongPressMenu != null ||
        routineToEditInMyRoutines != null ||
        showThemeDialog ||
        routineToInspectExercises != null ||
        !offlineWarning.isNullOrBlank() ||
        showSignOutDialog ||
        (suggestedCyclicRoutine != null && !cyclicSuggestionDismissed && activeSessionRoutine == null)

    // Asegurar que el foco SIEMPRE caiga en la primera rutina (o filtro) al cargar rutinas o cerrar cualquier modal
    LaunchedEffect(routines.isNotEmpty(), hasAnyModal) {
        if (!hasAnyModal && keepRotateFocusTick == 0) {
            kotlinx.coroutines.delay(180)
            try {
                if (routines.isNotEmpty()) {
                    firstCardFocusRequester.requestFocus()
                } else {
                    firstFilterFocusRequester.requestFocus()
                }
            } catch (_: Exception) {
                try { firstFilterFocusRequester.requestFocus() } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(orientationMode, keepRotateFocusTick) {
        if (keepRotateFocusTick > 0) {
            kotlinx.coroutines.delay(90)
            try { rotateFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (orientationMode.isVerticalLayout) {
            TvRoutinesCatalogVerticalContent(
                routines = routines,
                activeRoutine = activeRoutine,
                selectedCategory = selectedCategory,
                selectedDifficulty = selectedDifficulty,
                isOffline = isOffline,
                isPaired = isPaired,
                lastConnectedAccount = lastConnectedAccount,
                activeSessionRoutine = activeSessionRoutine,
                filterOptions = filterOptions,
                topBarFocusRequester = topBarFocusRequester,
                firstFilterFocusRequester = firstFilterFocusRequester,
                firstCardFocusRequester = firstCardFocusRequester,
                startButtonFocusRequester = startButtonFocusRequester,
                rotateFocusRequester = rotateFocusRequester,
                onFilterChange = onFilterChange,
                onRoutineFocused = { activeRoutine = it },
                onStartRoutine = handleStartRequest,
                onInspectExercises = { routineToInspectExercises = it },
                onLongPressOutsideMyRoutines = { routineLongPressMenu = it },
                onEditMyRoutine = { routineToEditInMyRoutines = it },
                onResumeActiveSession = onResumeActiveSession,
                onOpenHistory = onOpenHistory,
                onOpenExercises = { showExercisesCatalog = true },
                onOpenPairing = onOpenPairing,
                onOpenCompanionStandby = onOpenCompanionStandby,
                onRotateScreen = handleRotateClick,
                onToggleSound = onToggleSound,
                onToggleTheme = { showThemeDialog = true },
                onToggleMyRoutine = onToggleMyRoutine,
                onMoveMyRoutine = onMoveMyRoutine,
                reorderingRoutineId = reorderingRoutineId,
                onStartReorderRoutine = { id -> reorderingRoutineId = id },
                onStopReorderRoutine = { reorderingRoutineId = null },
                onPromptSignOut = onPromptSignOut,
                isSoundEnabled = isSoundEnabled
            )
        } else {
            TvRoutinesCatalogHorizontalContent(
                routines = routines,
                activeRoutine = activeRoutine,
                selectedCategory = selectedCategory,
                selectedDifficulty = selectedDifficulty,
                isOffline = isOffline,
                isPaired = isPaired,
                lastConnectedAccount = lastConnectedAccount,
                activeSessionRoutine = activeSessionRoutine,
                filterOptions = filterOptions,
                topBarFocusRequester = topBarFocusRequester,
                firstFilterFocusRequester = firstFilterFocusRequester,
                firstCardFocusRequester = firstCardFocusRequester,
                startButtonFocusRequester = startButtonFocusRequester,
                rotateFocusRequester = rotateFocusRequester,
                onFilterChange = onFilterChange,
                onRoutineFocused = { activeRoutine = it },
                onStartRoutine = handleStartRequest,
                onInspectExercises = { routineToInspectExercises = it },
                onLongPressOutsideMyRoutines = { routineLongPressMenu = it },
                onEditMyRoutine = { routineToEditInMyRoutines = it },
                onResumeActiveSession = onResumeActiveSession,
                onOpenHistory = onOpenHistory,
                onOpenExercises = { showExercisesCatalog = true },
                onOpenPairing = onOpenPairing,
                onOpenCompanionStandby = onOpenCompanionStandby,
                onRotateScreen = handleRotateClick,
                onToggleSound = onToggleSound,
                onToggleTheme = { showThemeDialog = true },
                onToggleMyRoutine = onToggleMyRoutine,
                onMoveMyRoutine = onMoveMyRoutine,
                reorderingRoutineId = reorderingRoutineId,
                onStartReorderRoutine = { id -> reorderingRoutineId = id },
                onStopReorderRoutine = { reorderingRoutineId = null },
                onPromptSignOut = onPromptSignOut,
                isSoundEnabled = isSoundEnabled
            )
        }

        // CONFIRMACIÓN ANTES DE EMPEZAR UN ENTRENAMIENTO EN TV
        if (pendingRoutineToStart != null) {
            val targetRoutine = pendingRoutineToStart!!
            val confirmFocusRequester = remember { FocusRequester() }
            LaunchedEffect(targetRoutine.id) {
                kotlinx.coroutines.delay(100)
                try { confirmFocusRequester.requestFocus() } catch (_: Exception) {}
            }
            TvOrientedDialog(onDismissRequest = { pendingRoutineToStart = null }) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = DarkSurface,
                    border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth(if (orientationMode.isVerticalLayout) 0.92f else 0.52f)
                        .widthIn(max = 520.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.PlayCircle, contentDescription = null, tint = CianTech, modifier = Modifier.size(28.dp))
                            Text(
                                text = "¿Iniciar entrenamiento?",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "Vas a comenzar \"${targetRoutine.name}\" (${targetRoutine.exercises.size} ejercicio(s) • ${targetRoutine.estimated_duration_minutes} min aprox.).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        subscription.features.maxWeeklyWorkouts?.let { limit ->
                            if (isPaired) {
                                Text(
                                    text = "Sesiones esta semana: ${subscription.usage.weeklyWorkoutsUsed} / $limit (${subscription.planName})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CianTech
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TvRemoteActionButton(
                                icon = Icons.Default.Close,
                                label = "Cancelar",
                                onClick = { pendingRoutineToStart = null },
                                modifier = Modifier.weight(1f)
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.PlayArrow,
                                label = "Comenzar",
                                isPrimary = true,
                                onClick = {
                                    val r = targetRoutine
                                    pendingRoutineToStart = null
                                    onStartRoutine(r)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(confirmFocusRequester)
                            )
                        }
                    }
                }
            }
        }

        // AVISO DE LÍMITE DE SUSCRIPCIÓN
        if (planLimitNotice != null) {
            val okFocusRequester = remember { FocusRequester() }
            LaunchedEffect(planLimitNotice) {
                kotlinx.coroutines.delay(100)
                try { okFocusRequester.requestFocus() } catch (_: Exception) {}
            }
            TvOrientedDialog(onDismissRequest = { planLimitNotice = null }) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = DarkSurface,
                    border = BorderStroke(1.5.dp, KynectiaOrange.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .fillMaxWidth(if (orientationMode.isVerticalLayout) 0.92f else 0.52f)
                        .widthIn(max = 520.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = KynectiaOrange, modifier = Modifier.size(28.dp))
                            Text(
                                text = "Límite del plan",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = planLimitNotice!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        TvRemoteActionButton(
                            icon = Icons.Default.Check,
                            label = "Entendido",
                            isPrimary = true,
                            onClick = { planLimitNotice = null },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(okFocusRequester)
                        )
                    }
                }
            }
        }

        // BLOQUEO: NO SE PUEDE SELECCIONAR OTRA RUTINA SI HAY UNA EN CURSO
        if (blockedRoutineAttempt != null) {
            TvBlockedSessionDialog(
                activeRoutineName = activeSessionRoutine?.name ?: "Rutina en curso",
                attemptedRoutineName = blockedRoutineAttempt.name,
                onResume = onResumeActiveSession,
                onCancelAttempt = onDismissBlockedDialog,
                onFinishAndStartNew = { onCancelAndStartNew(blockedRoutineAttempt) }
            )
        }

        // HISTORIAL DE SESIONES EN PANTALLA TV
        if (showThemeDialog) {
            TvVisualThemePickerDialog(
                onNetworkModeChanged = onNetworkModeChanged,
                onToggleCyclicRoutines = onToggleCyclicRoutines,
                onDismiss = { showThemeDialog = false }
            )
        }

        // SUGERENCIA AUTOMÁTICA DE RUTINA CÍCLICA AL ABRIR O ENCENDER LA TV
        if (suggestedCyclicRoutine != null &&
            !cyclicSuggestionDismissed &&
            activeSessionRoutine == null &&
            !showThemeDialog &&
            !showHistory &&
            pendingRoutineToStart == null &&
            blockedRoutineAttempt == null &&
            !showSignOutDialog
        ) {
            val startSuggestedFocus = remember { FocusRequester() }
            LaunchedEffect(suggestedCyclicRoutine.id) {
                kotlinx.coroutines.delay(140)
                try { startSuggestedFocus.requestFocus() } catch (_: Exception) {}
            }
            TvOrientedDialog(onDismissRequest = { cyclicSuggestionDismissed = true }) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DarkSurface,
                    border = BorderStroke(2.dp, CianTech),
                    modifier = Modifier
                        .fillMaxWidth(if (orientationMode.isVerticalLayout) 0.92f else 0.56f)
                        .widthIn(max = 560.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CianTech.copy(alpha = 0.18f),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Autorenew, contentDescription = null, tint = CianTech, modifier = Modifier.size(24.dp))
                                }
                            }
                            Column {
                                Text(
                                    text = "SUGERENCIA DE RUTINA CÍCLICA (#${myRoutinesState.suggestedNextPosition ?: 1})",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CianTech,
                                    letterSpacing = 0.9.sp
                                )
                                Text(
                                    text = suggestedCyclicRoutine.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary
                                )
                            }
                        }

                        Text(
                            text = if (!myRoutinesState.lastCompletedRoutineName.isNullOrBlank()) {
                                "Tu última rutina registrada fue \"${myRoutinesState.lastCompletedRoutineName}\". Siguiendo el orden de Mis Rutinas, hoy te toca continuar con \"${suggestedCyclicRoutine.name}\"."
                            } else {
                                "Siguiendo el orden de Mis Rutinas, te sugerimos iniciar con \"${suggestedCyclicRoutine.name}\"."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TvRemoteActionButton(
                                icon = Icons.Default.List,
                                label = "Ver catálogo",
                                onClick = {
                                    activeRoutine = suggestedCyclicRoutine
                                    cyclicSuggestionDismissed = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.PlayArrow,
                                label = "Iniciar ahora",
                                isPrimary = true,
                                onClick = {
                                    cyclicSuggestionDismissed = true
                                    onStartRoutine(suggestedCyclicRoutine)
                                },
                                modifier = Modifier
                                    .weight(1.25f)
                                    .focusRequester(startSuggestedFocus)
                            )
                        }

                        val lastDateBadge = myRoutinesState.lastCompletedDate?.let { iso ->
                            val parts = iso.split("-")
                            if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else iso
                        }
                        TvRemoteActionButton(
                            icon = Icons.Default.DateRange,
                            label = if (!lastDateBadge.isNullOrBlank()) {
                                "Historial del último entreno ($lastDateBadge)"
                            } else {
                                "Abrir historial del último entreno"
                            },
                            contentColor = CianTech,
                            onClick = {
                                cyclicSuggestionDismissed = true
                                onOpenHistoryAtDate(myRoutinesState.lastCompletedDate)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (routineToInspectExercises != null) {
            TvRoutineExercisesModal(
                routine = routineToInspectExercises!!,
                onStartRoutine = { r ->
                    routineToInspectExercises = null
                    handleStartRequest(r)
                },
                onDismiss = { routineToInspectExercises = null }
            )
        }

        if (routineLongPressMenu != null) {
            val targetRoutine = routineLongPressMenu!!
            val myStateMenu by TvTrainingRepository.myRoutinesState.collectAsState()
            val alreadyAdded = myStateMenu.routineIds.contains(targetRoutine.id) ||
                myStateMenu.baseRoutineIds.contains(targetRoutine.id)
            val primaryActionFocus = remember { FocusRequester() }
            LaunchedEffect(targetRoutine.id, alreadyAdded) {
                delay(120)
                try { primaryActionFocus.requestFocus() } catch (_: Exception) {}
            }
            TvOrientedDialog(onDismissRequest = { routineLongPressMenu = null }) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = DarkSurface,
                    border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.55f)),
                    modifier = Modifier.widthIn(min = 340.dp, max = 460.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (alreadyAdded) "YA ESTÁ EN MIS RUTINAS" else "AGREGAR A MIS RUTINAS",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = if (alreadyAdded) SuccessGreen else CianTech,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = targetRoutine.name,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (alreadyAdded) {
                                "Esta rutina ya se encuentra agregada en \"Mis Rutinas\". Puedes abrir \"Mis Rutinas\" para editarla o reordenarla."
                            } else {
                                "¿Deseas agregar \"${targetRoutine.name}\" a \"Mis Rutinas\"? Una vez allí podrás modificar sus ejercicios sin alterar la rutina base."
                            },
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!alreadyAdded) {
                                TvRemoteActionButton(
                                    icon = Icons.Default.BookmarkAdd,
                                    label = "Agregar",
                                    isPrimary = true,
                                    onClick = {
                                        onToggleMyRoutine(targetRoutine.id)
                                        routineLongPressMenu = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(primaryActionFocus)
                                )
                            } else {
                                TvRemoteActionButton(
                                    icon = Icons.Default.CheckCircle,
                                    label = "Entendido",
                                    isPrimary = true,
                                    onClick = { routineLongPressMenu = null },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(primaryActionFocus)
                                )
                            }
                            TvRemoteActionButton(
                                icon = Icons.Default.Close,
                                label = "Cerrar",
                                onClick = { routineLongPressMenu = null },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (routineToEditInMyRoutines != null) {
            TvEditMyRoutineDialog(
                routine = routineToEditInMyRoutines!!,
                onSaved = { updated ->
                    activeRoutine = updated
                    routineToEditInMyRoutines = null
                },
                onDismiss = { routineToEditInMyRoutines = null }
            )
        }

        if (showExercisesCatalog) {
            TvExercisesCatalogDialog(
                onClose = { showExercisesCatalog = false }
            )
        }

        if (showHistory) {
            TvWorkoutHistoryDialog(
                historyItems = historyItems,
                initialDateIso = historyInitialDate,
                jumpToLatestIfNoDate = historyJumpToLatest,
                onClose = onCloseHistory,
                onDeleteSession = onDeleteSession,
                onDeleteSessions = onDeleteSessions
            )
        }

        // AVISO MODAL DE MODO OFFLINE / SIN CONEXIÓN
        if (!offlineWarning.isNullOrBlank()) {
            TvOfflineWarningDialog(
                message = offlineWarning,
                onDismiss = onDismissOfflineWarning
            )
        }

        // DIÁLOGO MODAL DE CONFIRMACIÓN PARA CERRAR SESIÓN
        if (showSignOutDialog) {
            TvSignOutConfirmationDialog(
                accountName = lastConnectedAccount ?: "tu cuenta",
                onConfirm = onConfirmSignOut,
                onDismiss = onDismissSignOut
            )
        }
    }
}

@Composable
private fun TvSubscriptionTierPill() {
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val tier = subscription.badgeTier.lowercase()
    val label = when (tier) {
        "vip" -> "VIP"
        "pro" -> "PRO"
        else -> "FREE"
    }
    val accentColor = when (tier) {
        "vip" -> Color(0xFFF59E0B)
        "pro" -> CianTech
        else -> TextSecondary
    }
    val bgColor = when (tier) {
        "vip" -> Color(0x2EF59E0B)
        "pro" -> Color(0x2E2563EB)
        else -> DarkSurfaceVariant
    }
    val icon = when (tier) {
        "vip" -> Icons.Default.Star
        "pro" -> Icons.Default.Verified
        else -> Icons.Default.Shield
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = subscription.planName,
                tint = accentColor,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                color = accentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * DISEÑO RESPONSIVO PARA ORIENTACIÓN VERTICAL (9:16)
 */
@Composable
private fun TvRoutinesCatalogVerticalContent(
    routines: List<WorkoutRoutine>,
    activeRoutine: WorkoutRoutine?,
    selectedCategory: String?,
    selectedDifficulty: String?,
    isOffline: Boolean,
    isPaired: Boolean,
    lastConnectedAccount: String?,
    activeSessionRoutine: WorkoutRoutine? = null,
    filterOptions: List<Pair<String, Pair<String?, String?>>>,
    topBarFocusRequester: FocusRequester = remember { FocusRequester() },
    firstFilterFocusRequester: FocusRequester = remember { FocusRequester() },
    firstCardFocusRequester: FocusRequester,
    startButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    rotateFocusRequester: FocusRequester = remember { FocusRequester() },
    onFilterChange: (String?, String?) -> Unit,
    onRoutineFocused: (WorkoutRoutine) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onInspectExercises: (WorkoutRoutine) -> Unit = {},
    onLongPressOutsideMyRoutines: (WorkoutRoutine) -> Unit = {},
    onEditMyRoutine: (WorkoutRoutine) -> Unit = {},
    onResumeActiveSession: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenExercises: () -> Unit = {},
    onOpenPairing: () -> Unit,
    onOpenCompanionStandby: () -> Unit,
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleTheme: () -> Unit = {},
    onToggleMyRoutine: (Int) -> Unit = {},
    onMoveMyRoutine: (Int, Int) -> Unit = { _, _ -> },
    reorderingRoutineId: Int? = null,
    onStartReorderRoutine: (Int) -> Unit = {},
    onStopReorderRoutine: () -> Unit = {},
    onPromptSignOut: () -> Unit,
    isSoundEnabled: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // 1. TOP HEADER VERTICAL (Logo + Cuenta en Fila 1, Acciones limpias en Fila 2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvBrandLogo(
                size = 32.dp,
                showText = true,
                subtitle = "SALA VERTICAL"
            )

            val statusDotColor = when {
                isOffline -> KynectiaOrange
                isPaired -> SuccessGreen
                else -> CianTech
            }
            val accountLabel = lastConnectedAccount ?: if (isPaired) "Cuenta vinculada" else "Modo local"
            val userAvatarUrl by TvTrainingRepository.userAvatarUrl.collectAsState()
            LaunchedEffect(Unit) { TvTrainingRepository.hydrateCachedAvatar() }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = DarkSurfaceVariant,
                border = BorderStroke(1.dp, statusDotColor.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvUserAvatar(
                        avatarUrl = if (isPaired) userAvatarUrl else null,
                        name = accountLabel,
                        statusColor = statusDotColor,
                        size = 26.dp
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = accountLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 135.dp)
                    )
                    if (isPaired) {
                        Spacer(modifier = Modifier.width(6.dp))
                        TvSubscriptionTierPill()
                    }
                }
            }
        }

        // 2. BARRA DE ACCIONES VERTICAL (botones compactos bien distribuidos sin desbordarse)
        val viewAllExercisesFocus = remember { FocusRequester() }
        val firstExerciseFocus = remember { FocusRequester() }
        val myRoutineBtnFocus = remember { FocusRequester() }
        val selectedFilterFocus = remember { FocusRequester() }
        val navScope = rememberCoroutineScope()
        val routinesListStateV = rememberLazyListState()
        val exercisesListStateV = rememberLazyListState()
        val verticalCardRequesters = remember { mutableMapOf<Int, FocusRequester>() }
        val verticalExerciseRequesters = remember { mutableMapOf<Int, FocusRequester>() }

        LaunchedEffect(selectedCategory, selectedDifficulty) {
            routinesListStateV.scrollToItem(0)
        }
        LaunchedEffect(activeRoutine?.id) {
            exercisesListStateV.scrollToItem(0)
        }

        val focusActiveFilterV: () -> Unit = {
            if (!selectedFilterFocus.safeRequestFocus()) {
                firstFilterFocusRequester.safeRequestFocus()
            }
        }
        val jumpToRoutineV: (Int) -> Unit = { targetIdx ->
            if (routines.isNotEmpty()) {
                val safeIdx = targetIdx.coerceIn(0, routines.lastIndex)
                val targetId = routines[safeIdx].id
                navScope.launch {
                    routinesListStateV.scrollToItem(safeIdx)
                    delay(35)
                    val req = verticalCardRequesters[targetId]
                    if (req == null || !req.safeRequestFocus()) {
                        firstCardFocusRequester.safeRequestFocus()
                    }
                }
            }
        }
        val jumpToExerciseV: (Int) -> Unit = { targetIdx ->
            val list = activeRoutine?.exercises ?: emptyList()
            if (list.isNotEmpty()) {
                val safeIdx = targetIdx.coerceIn(0, list.lastIndex)
                navScope.launch {
                    exercisesListStateV.scrollToItem(safeIdx)
                    delay(35)
                    val req = verticalExerciseRequesters[safeIdx]
                    if (req == null || !req.safeRequestFocus()) {
                        firstExerciseFocus.safeRequestFocus()
                    }
                }
            }
        }

        val selectedFilterIdxV = filterOptions.indexOfFirst { (_, pair) ->
            selectedCategory == pair.first && selectedDifficulty == pair.second
        }.takeIf { it >= 0 } ?: 0

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvRemoteActionButton(
                icon = Icons.Default.FitnessCenter,
                label = "Ejercicios",
                onClick = onOpenExercises,
                compact = true,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(topBarFocusRequester)
                    .tvDirFocus(down = firstFilterFocusRequester)
            )

            TvRemoteActionButton(
                icon = Icons.Default.DateRange,
                label = "Historial",
                onClick = onOpenHistory,
                compact = true,
                modifier = Modifier
                    .weight(1f)
                    .tvDirFocus(down = firstFilterFocusRequester)
            )

            if (isPaired) {
                TvRemoteActionButton(
                    icon = Icons.Default.Smartphone,
                    label = "Monitor",
                    onClick = onOpenCompanionStandby,
                    compact = true,
                    modifier = Modifier
                        .weight(1f)
                        .tvDirFocus(down = firstFilterFocusRequester)
                )
            } else {
                TvRemoteActionButton(
                    icon = Icons.Default.Tv,
                    label = "Vincular",
                    onClick = onOpenPairing,
                    isPrimary = true,
                    compact = true,
                    modifier = Modifier
                        .weight(1f)
                        .tvDirFocus(down = firstFilterFocusRequester)
                )
            }

            TvRemoteActionButton(
                icon = Icons.Default.ScreenRotation,
                label = "Girar",
                onClick = onRotateScreen,
                compact = true,
                modifier = Modifier
                    .weight(0.8f)
                    .focusRequester(rotateFocusRequester)
                    .tvDirFocus(down = firstFilterFocusRequester)
            )

            TvRemoteActionButton(
                icon = Icons.Default.Settings,
                label = "Ajustes",
                onClick = onToggleTheme,
                compact = true,
                modifier = Modifier
                    .weight(0.85f)
                    .tvDirFocus(down = firstFilterFocusRequester)
            )

            TvRemoteActionButton(
                icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                label = if (isSoundEnabled) "Audio" else "Mute",
                onClick = onToggleSound,
                compact = true,
                modifier = Modifier
                    .weight(0.8f)
                    .tvDirFocus(down = firstFilterFocusRequester)
            )

            if (isPaired) {
                TvRemoteActionButton(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    label = "Salir",
                    contentColor = KynectiaOrange,
                    onClick = onPromptSignOut,
                    compact = true,
                    modifier = Modifier
                        .weight(0.8f)
                        .tvDirFocus(down = firstFilterFocusRequester)
                )
            }
        }

        // BANNER DE SESIÓN EN CURSO (MODO VERTICAL)
        if (activeSessionRoutine != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0x1F00E0FF),
                border = BorderStroke(1.5.dp, CianTech),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(KynectiaLime)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "SESIÓN ACTIVA EN CURSO",
                                color = KynectiaLime,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = activeSessionRoutine.name,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "Reanudar",
                        isPrimary = true,
                        onClick = onResumeActiveSession,
                        modifier = Modifier.height(38.dp)
                    )
                }
            }
        }

        // 3. CHIPS DE FILTRO (LAZYROW HORIZONTAL - NO DESBORDA)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(filterOptions) { idx, (label, pair) ->
                val (cat, diff) = pair
                val isSelected = selectedCategory == cat && selectedDifficulty == diff
                TvFilterChip(
                    label = label,
                    isSelected = isSelected,
                    onClick = { onFilterChange(cat, diff) },
                    modifier = Modifier
                        .then(if (idx == 0) Modifier.focusRequester(firstFilterFocusRequester) else Modifier)
                        .then(if (idx == selectedFilterIdxV) Modifier.focusRequester(selectedFilterFocus) else Modifier)
                        .tvDirFocus(
                            up = topBarFocusRequester,
                            down = when {
                                routines.isNotEmpty() -> firstCardFocusRequester
                                activeRoutine != null -> viewAllExercisesFocus
                                else -> null
                            }
                        )
                        .tvDirKeyJump(
                            onUp = { topBarFocusRequester.safeRequestFocus() },
                            onDown = when {
                                routines.isNotEmpty() -> { { jumpToRoutineV(0) } }
                                activeRoutine != null -> { { viewAllExercisesFocus.safeRequestFocus() } }
                                else -> null
                            }
                        )
                )
            }
        }

        // 4. EXPLORADOR DE RUTINAS (ARRIBA, JUSTO DEBAJO DE LOS FILTROS)
        val isMyFilterListV = selectedCategory.equals("Mis Rutinas", ignoreCase = true)
        LaunchedEffect(routines.map { it.id }, reorderingRoutineId) {
            val targetId = reorderingRoutineId
            if (targetId != null) {
                delay(45)
                try { verticalCardRequesters[targetId]?.requestFocus() } catch (_: Exception) {}
            }
        }
        val jumpToActiveOrLastRoutineV: () -> Unit = {
            if (routines.isNotEmpty()) {
                val activeIdx = routines.indexOfFirst { it.id == activeRoutine?.id }
                jumpToRoutineV(if (activeIdx >= 0) activeIdx else routines.lastIndex)
            } else {
                focusActiveFilterV()
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isMyFilterListV) "MIS RUTINAS (${routines.size})" else "EXPLORAR RUTINAS (${routines.size})",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = if (reorderingRoutineId != null) KynectiaLime else TextSecondary,
                letterSpacing = 1.sp
            )
            if (isMyFilterListV && routines.size > 1) {
                Text(
                    text = if (reorderingRoutineId != null) "↑/↓ Mover • OK Guardar" else "Mantén OK para reordenar",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (reorderingRoutineId != null) KynectiaLime else CianTech
                )
            }
        }

        LazyColumn(
            state = routinesListStateV,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.95f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(routines, key = { _, r -> r.id }) { index, r ->
                val stableReq = verticalCardRequesters.getOrPut(r.id) { FocusRequester() }
                val isThisReordering = reorderingRoutineId == r.id
                TvRoutineCompactVerticalCard(
                    routine = r,
                    isSelected = activeRoutine?.id == r.id,
                    orderNumber = if (isMyFilterListV) index + 1 else null,
                    isReorderable = isMyFilterListV && routines.size > 1,
                    isReordering = isThisReordering,
                    onStartReorder = { onStartReorderRoutine(r.id) },
                    onStopReorder = onStopReorderRoutine,
                    onLongPressMenu = if (!isMyFilterListV) { { onLongPressOutsideMyRoutines(r) } } else null,
                    onMoveUp = { if (index > 0) onMoveMyRoutine(r.id, -1) },
                    onMoveDown = { if (index < routines.lastIndex) onMoveMyRoutine(r.id, 1) },
                    onFocused = { onRoutineFocused(r) },
                    onActionClick = { onStartRoutine(r) },
                    modifier = Modifier
                        .focusRequester(stableReq)
                        .then(if (index == 0) Modifier.focusRequester(firstCardFocusRequester) else Modifier)
                        .focusProperties {
                            canFocus = reorderingRoutineId == null || isThisReordering
                        }
                        .then(
                            if (reorderingRoutineId == null) {
                                Modifier
                                    .then(
                                        if (index == 0) {
                                            Modifier.tvDirFocus(up = selectedFilterFocus)
                                        } else Modifier
                                    )
                                    .then(
                                        if (index == routines.lastIndex && activeRoutine != null) {
                                            Modifier.tvDirFocus(down = viewAllExercisesFocus)
                                        } else Modifier
                                    )
                                    .tvDirKeyJump(
                                        onUp = {
                                            if (index == 0) {
                                                focusActiveFilterV()
                                            } else {
                                                jumpToRoutineV(index - 1)
                                            }
                                        },
                                        onDown = {
                                            if (index < routines.lastIndex) {
                                                jumpToRoutineV(index + 1)
                                            } else if (activeRoutine != null) {
                                                if (!viewAllExercisesFocus.safeRequestFocus()) {
                                                    startButtonFocusRequester.safeRequestFocus()
                                                }
                                            }
                                        },
                                        onRight = if (activeRoutine != null) {
                                            { startButtonFocusRequester.safeRequestFocus() }
                                        } else null
                                    )
                            } else Modifier
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 5. TARJETA DESTACADA DE LA RUTINA SELECCIONADA (ABAJO) CON DESGLOSE COMPLETO Y NAVEGABLE
        val routine = activeRoutine
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.4f),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.5.dp, DarkBorder)
        ) {
            if (routine != null) {
                val myStateV by TvTrainingRepository.myRoutinesState.collectAsState()
                val isInMyV = myStateV.routineIds.contains(routine.id) || myStateV.baseRoutineIds.contains(routine.id)
                val myIdxV = myStateV.routineIds.indexOf(routine.id)
                val isMyFilterV = selectedCategory.equals("Mis Rutinas", ignoreCase = true)
                val hasMyRowV = isMyFilterV || !routine.is_custom

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0x3300E0FF),
                                    border = BorderStroke(1.dp, CianTech)
                                ) {
                                    Text(
                                        text = routine.category.uppercase(),
                                        color = CianTech,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = routine.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Timer,
                                    contentDescription = null,
                                    tint = CianTech,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "${routine.estimated_duration_minutes} min",
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (!routine.description.isNullOrBlank()) {
                            Text(
                                text = routine.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SECUENCIA DE EJERCICIOS (${routine.exercises.size})",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = CianTech,
                                letterSpacing = 0.9.sp
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.OpenInFull,
                                label = "Ver todos",
                                contentColor = CianTech,
                                compact = true,
                                onClick = { onInspectExercises(routine) },
                                modifier = Modifier
                                    .focusRequester(viewAllExercisesFocus)
                                    .tvDirFocus(
                                        up = if (routines.isNotEmpty()) firstCardFocusRequester else selectedFilterFocus,
                                        down = if (routine.exercises.isNotEmpty()) firstExerciseFocus else if (hasMyRowV) myRoutineBtnFocus else startButtonFocusRequester
                                    )
                                    .tvDirKeyJump(
                                        onUp = jumpToActiveOrLastRoutineV,
                                        onDown = {
                                            if (routine.exercises.isNotEmpty()) {
                                                jumpToExerciseV(0)
                                            } else if (hasMyRowV) {
                                                myRoutineBtnFocus.safeRequestFocus()
                                            } else {
                                                startButtonFocusRequester.safeRequestFocus()
                                            }
                                        }
                                    )
                            )
                        }

                        Spacer(modifier = Modifier.height(5.dp))

                        LazyColumn(
                            state = exercisesListStateV,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            itemsIndexed(routine.exercises) { idx, ex ->
                                val ctx = LocalContext.current
                                val capturedThumb = TvVideoThumbnailManager.capturedThumbnails[ex.exercise_id]
                                val thumbModel = TvVideoThumbnailManager.resolveEffectiveImageUrl(
                                    exerciseId = ex.exercise_id,
                                    demoImageUrl = ex.demo_image_url ?: capturedThumb
                                )
                                LaunchedEffect(ex.exercise_id, ex.demo_image_url, ex.demo_video_url) {
                                    if (ex.demo_image_url.isNullOrBlank() && !ex.demo_video_url.isNullOrBlank()) {
                                        TvVideoThumbnailManager.ensureThumbnailFromVideo(
                                            context = ctx,
                                            exerciseId = ex.exercise_id,
                                            demoImageUrl = ex.demo_image_url,
                                            demoVideoUrl = ex.demo_video_url
                                        )
                                    }
                                }
                                var exFocused by remember { mutableStateOf(false) }
                                Surface(
                                    onClick = { onInspectExercises(routine) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (exFocused) KynectiaBlue.copy(alpha = 0.35f) else DarkSurfaceVariant,
                                    border = BorderStroke(
                                        width = if (exFocused) 2.dp else 1.dp,
                                        color = if (exFocused) Color.White else DarkBorder.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(verticalExerciseRequesters.getOrPut(idx) { FocusRequester() })
                                        .then(if (idx == 0) Modifier.focusRequester(firstExerciseFocus) else Modifier)
                                        .tvDirFocus(
                                            up = if (idx == 0) viewAllExercisesFocus else null,
                                            down = if (idx == routine.exercises.lastIndex) {
                                                if (hasMyRowV) myRoutineBtnFocus else startButtonFocusRequester
                                            } else null
                                        )
                                        .tvDirKeyJump(
                                            onUp = {
                                                if (idx == 0) viewAllExercisesFocus.safeRequestFocus()
                                                else jumpToExerciseV(idx - 1)
                                            },
                                            onDown = {
                                                if (idx < routine.exercises.lastIndex) jumpToExerciseV(idx + 1)
                                                else if (hasMyRowV) myRoutineBtnFocus.safeRequestFocus()
                                                else startButtonFocusRequester.safeRequestFocus()
                                            }
                                        )
                                        .onFocusChanged { exFocused = it.isFocused }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (!thumbModel.isNullOrBlank()) {
                                            AsyncImage(
                                                model = thumbModel,
                                                contentDescription = ex.exercise_name,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(6.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = "#${idx + 1} ${ex.exercise_name ?: "Ejercicio"}",
                                            fontWeight = FontWeight.Bold,
                                            color = if (exFocused) Blanco else TextPrimary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${ex.sets}×${ex.reps} • ${ex.recommended_weight_kg?.toInt() ?: 0}kg",
                                            fontWeight = FontWeight.Bold,
                                            color = KynectiaLime,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (hasMyRowV) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!routine.is_custom && !isMyFilterV) {
                                TvRemoteActionButton(
                                    icon = if (isInMyV) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                                    label = if (isInMyV) "En Mis Rutinas" else "+ Mis Rutinas",
                                    contentColor = if (isInMyV) SuccessGreen else CianTech,
                                    compact = true,
                                    onClick = { onToggleMyRoutine(routine.id) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(myRoutineBtnFocus)
                                        .tvDirFocus(down = startButtonFocusRequester)
                                        .tvDirKeyJump(
                                            onUp = {
                                                if (routine.exercises.isNotEmpty()) jumpToExerciseV(routine.exercises.lastIndex)
                                                else viewAllExercisesFocus.safeRequestFocus()
                                            },
                                            onDown = { startButtonFocusRequester.safeRequestFocus() }
                                        )
                                )
                            }
                            if (isMyFilterV) {
                                TvRemoteActionButton(
                                    icon = Icons.Default.Edit,
                                    label = "Editar",
                                    contentColor = CianTech,
                                    compact = true,
                                    onClick = { onEditMyRoutine(routine) },
                                    modifier = Modifier
                                        .weight(0.75f)
                                        .focusRequester(myRoutineBtnFocus)
                                        .tvDirFocus(down = startButtonFocusRequester)
                                        .tvDirKeyJump(
                                            onUp = {
                                                if (routine.exercises.isNotEmpty()) jumpToExerciseV(routine.exercises.lastIndex)
                                                else viewAllExercisesFocus.safeRequestFocus()
                                            },
                                            onDown = { startButtonFocusRequester.safeRequestFocus() }
                                        )
                                )
                            }
                            if (isMyFilterV && myIdxV >= 0) {
                                TvRemoteActionButton(
                                    icon = Icons.Default.KeyboardArrowUp,
                                    label = "Subir",
                                    compact = true,
                                    contentColor = CianTech,
                                    onClick = { if (myIdxV > 0) onMoveMyRoutine(routine.id, -1) },
                                    modifier = Modifier
                                        .weight(0.6f)
                                        .tvDirFocus(down = startButtonFocusRequester)
                                        .tvDirKeyJump(
                                            onUp = {
                                                if (routine.exercises.isNotEmpty()) jumpToExerciseV(routine.exercises.lastIndex)
                                                else viewAllExercisesFocus.safeRequestFocus()
                                            },
                                            onDown = { startButtonFocusRequester.safeRequestFocus() }
                                        )
                                )
                                TvRemoteActionButton(
                                    icon = Icons.Default.KeyboardArrowDown,
                                    label = "Bajar",
                                    compact = true,
                                    contentColor = CianTech,
                                    onClick = { if (myIdxV < myStateV.routineIds.lastIndex) onMoveMyRoutine(routine.id, 1) },
                                    modifier = Modifier
                                        .weight(0.6f)
                                        .tvDirFocus(down = startButtonFocusRequester)
                                        .tvDirKeyJump(
                                            onUp = {
                                                if (routine.exercises.isNotEmpty()) jumpToExerciseV(routine.exercises.lastIndex)
                                                else viewAllExercisesFocus.safeRequestFocus()
                                            },
                                            onDown = { startButtonFocusRequester.safeRequestFocus() }
                                        )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                    }

                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "INICIAR ENTRENAMIENTO EN TV",
                        isPrimary = true,
                        onClick = { onStartRoutine(routine) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .focusRequester(startButtonFocusRequester)
                            .tvDirFocus(
                                up = if (hasMyRowV) myRoutineBtnFocus else if (routine.exercises.isNotEmpty()) firstExerciseFocus else viewAllExercisesFocus
                            )
                            .tvDirKeyJump(
                                onUp = {
                                    if (hasMyRowV) {
                                        myRoutineBtnFocus.safeRequestFocus()
                                    } else if (routine.exercises.isNotEmpty()) {
                                        jumpToExerciseV(routine.exercises.lastIndex)
                                    } else {
                                        viewAllExercisesFocus.safeRequestFocus()
                                    }
                                }
                            )
                    )
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Selecciona una rutina para ver el desglose",
                        color = TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

/**
 * DISEÑO RESPONSIVO PARA ORIENTACIÓN HORIZONTAL (16:9)
 */
@Composable
private fun TvRoutinesCatalogHorizontalContent(
    routines: List<WorkoutRoutine>,
    activeRoutine: WorkoutRoutine?,
    selectedCategory: String?,
    selectedDifficulty: String?,
    isOffline: Boolean,
    isPaired: Boolean,
    lastConnectedAccount: String?,
    activeSessionRoutine: WorkoutRoutine? = null,
    filterOptions: List<Pair<String, Pair<String?, String?>>>,
    topBarFocusRequester: FocusRequester = remember { FocusRequester() },
    firstFilterFocusRequester: FocusRequester = remember { FocusRequester() },
    firstCardFocusRequester: FocusRequester,
    startButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    rotateFocusRequester: FocusRequester = remember { FocusRequester() },
    onFilterChange: (String?, String?) -> Unit,
    onRoutineFocused: (WorkoutRoutine) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onInspectExercises: (WorkoutRoutine) -> Unit = {},
    onLongPressOutsideMyRoutines: (WorkoutRoutine) -> Unit = {},
    onEditMyRoutine: (WorkoutRoutine) -> Unit = {},
    onResumeActiveSession: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenExercises: () -> Unit = {},
    onOpenPairing: () -> Unit,
    onOpenCompanionStandby: () -> Unit,
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleTheme: () -> Unit = {},
    onToggleMyRoutine: (Int) -> Unit = {},
    onMoveMyRoutine: (Int, Int) -> Unit = { _, _ -> },
    reorderingRoutineId: Int? = null,
    onStartReorderRoutine: (Int) -> Unit = {},
    onStopReorderRoutine: () -> Unit = {},
    onPromptSignOut: () -> Unit,
    isSoundEnabled: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        // TOP HEADER BAR HORIZONTAL (diseño limpio sin desbordamientos en 960dp)
        val viewAllExercisesFocus = remember { FocusRequester() }
        val firstExerciseFocus = remember { FocusRequester() }
        val myRoutineBtnFocus = remember { FocusRequester() }
        val selectedFilterFocusH = remember { FocusRequester() }
        val navScopeH = rememberCoroutineScope()
        val routinesListStateH = rememberLazyListState()
        val exercisesListStateH = rememberLazyListState()
        val horizCardRequesters = remember { mutableMapOf<Int, FocusRequester>() }
        val horizExerciseRequesters = remember { mutableMapOf<Int, FocusRequester>() }

        LaunchedEffect(selectedCategory, selectedDifficulty) {
            routinesListStateH.scrollToItem(0)
        }
        LaunchedEffect(activeRoutine?.id) {
            exercisesListStateH.scrollToItem(0)
        }

        val focusActiveFilterH: () -> Unit = {
            if (!selectedFilterFocusH.safeRequestFocus()) {
                firstFilterFocusRequester.safeRequestFocus()
            }
        }
        val jumpToRoutineH: (Int) -> Unit = { targetIdx ->
            if (routines.isNotEmpty()) {
                val safeIdx = targetIdx.coerceIn(0, routines.lastIndex)
                val targetId = routines[safeIdx].id
                navScopeH.launch {
                    routinesListStateH.scrollToItem(safeIdx)
                    delay(35)
                    val req = horizCardRequesters[targetId]
                    if (req == null || !req.safeRequestFocus()) {
                        firstCardFocusRequester.safeRequestFocus()
                    }
                }
            }
        }
        val jumpToActiveRoutineH: () -> Unit = {
            val activeIdx = routines.indexOfFirst { it.id == activeRoutine?.id }
            jumpToRoutineH(if (activeIdx >= 0) activeIdx else 0)
        }
        val jumpToExerciseH: (Int) -> Unit = { targetIdx ->
            val list = activeRoutine?.exercises ?: emptyList()
            if (list.isNotEmpty()) {
                val safeIdx = targetIdx.coerceIn(0, list.lastIndex)
                navScopeH.launch {
                    exercisesListStateH.scrollToItem(safeIdx)
                    delay(35)
                    val req = horizExerciseRequesters[safeIdx]
                    if (req == null || !req.safeRequestFocus()) {
                        firstExerciseFocus.safeRequestFocus()
                    }
                }
            }
        }
        val selectedFilterIdxH = filterOptions.indexOfFirst { (_, pair) ->
            selectedCategory == pair.first && selectedDifficulty == pair.second
        }.takeIf { it >= 0 } ?: 0

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                TvBrandLogo(
                    size = 40.dp,
                    showText = true,
                    subtitle = "ENTRENADOR TV"
                )

                Spacer(modifier = Modifier.width(14.dp))

                // Chip unificado de estado + cuenta conectada (evita desbordamiento de 2 badges redundantes)
                val statusColor = when {
                    !isPaired -> KynectiaOrange
                    isOffline -> KynectiaOrange
                    else -> SuccessGreen
                }
                val statusBg = when {
                    !isPaired -> Color(0x22FF8A00)
                    isOffline -> Color(0x22FF5722)
                    else -> Color(0x1F00E5A3)
                }
                val statusLabel = when {
                    !isPaired -> "MODO LOCAL"
                    isOffline -> "SIN CONEXIÓN"
                    else -> "VINCULADA"
                }
                val userAvatarUrlH by TvTrainingRepository.userAvatarUrl.collectAsState()
                LaunchedEffect(Unit) { TvTrainingRepository.hydrateCachedAvatar() }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusBg,
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvUserAvatar(
                            avatarUrl = if (isPaired) userAvatarUrlH else null,
                            name = lastConnectedAccount ?: "Atleta",
                            statusColor = statusColor,
                            size = 28.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = statusLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = statusColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(12.dp)
                                .background(DarkBorder)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = lastConnectedAccount ?: "Atleta",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 135.dp)
                        )
                        if (isPaired) {
                            Spacer(modifier = Modifier.width(8.dp))
                            TvSubscriptionTierPill()
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Barra de acciones derecha (compacta y alineada a la misma altura sin desbordamiento)
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvRemoteActionButton(
                    icon = Icons.Default.FitnessCenter,
                    label = "Ejercicios",
                    compact = true,
                    onClick = onOpenExercises,
                    modifier = Modifier
                        .focusRequester(topBarFocusRequester)
                        .tvDirFocus(down = firstFilterFocusRequester)
                )

                TvRemoteActionButton(
                    icon = Icons.Default.DateRange,
                    label = "Historial",
                    compact = true,
                    onClick = onOpenHistory,
                    modifier = Modifier.tvDirFocus(down = firstFilterFocusRequester)
                )

                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Smartphone,
                        label = "Monitor",
                        compact = true,
                        onClick = onOpenCompanionStandby,
                        modifier = Modifier.tvDirFocus(down = firstFilterFocusRequester)
                    )
                } else {
                    TvRemoteActionButton(
                        icon = Icons.Default.Tv,
                        label = "Vincular",
                        isPrimary = true,
                        compact = true,
                        onClick = onOpenPairing,
                        modifier = Modifier.tvDirFocus(down = firstFilterFocusRequester)
                    )
                }

                TvRemoteActionButton(
                    icon = Icons.Default.ScreenRotation,
                    label = "Girar",
                    compact = true,
                    onClick = onRotateScreen,
                    modifier = Modifier
                        .focusRequester(rotateFocusRequester)
                        .tvDirFocus(down = firstFilterFocusRequester)
                )

                TvRemoteActionButton(
                    icon = Icons.Default.Settings,
                    label = "Ajustes",
                    compact = true,
                    onClick = onToggleTheme,
                    modifier = Modifier.tvDirFocus(down = firstFilterFocusRequester)
                )

                TvRemoteActionButton(
                    icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    label = if (isSoundEnabled) "Audio" else "Mute",
                    compact = true,
                    onClick = onToggleSound,
                    modifier = Modifier.tvDirFocus(down = firstFilterFocusRequester)
                )

                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
                        label = "Salir",
                        contentColor = KynectiaOrange,
                        compact = true,
                        onClick = onPromptSignOut,
                        modifier = Modifier.tvDirFocus(down = firstFilterFocusRequester)
                    )
                }
            }
        }

        // BANNER DE SESIÓN EN CURSO (MODO HORIZONTAL)
        if (activeSessionRoutine != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0x1F00E0FF),
                border = BorderStroke(1.5.dp, CianTech),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(CianTech)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "SESIÓN ACTIVA EN CURSO",
                                color = CianTech,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = activeSessionRoutine.name,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "REANUDAR ENTRENAMIENTO",
                        isPrimary = true,
                        onClick = onResumeActiveSession
                    )
                }
            }
        }

        // CATEGORY CHIPS ROW (desplazable horizontalmente para cero desbordamiento)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(filterOptions) { idx, (label, pair) ->
                val (cat, diff) = pair
                val isSelected = selectedCategory == cat && selectedDifficulty == diff
                TvFilterChip(
                    label = label,
                    isSelected = isSelected,
                    onClick = { onFilterChange(cat, diff) },
                    modifier = Modifier
                        .then(if (idx == 0) Modifier.focusRequester(firstFilterFocusRequester) else Modifier)
                        .then(if (idx == selectedFilterIdxH) Modifier.focusRequester(selectedFilterFocusH) else Modifier)
                        .tvDirFocus(
                            up = topBarFocusRequester,
                            down = if (routines.isNotEmpty()) firstCardFocusRequester else null
                        )
                        .tvDirKeyJump(
                            onUp = { topBarFocusRequester.safeRequestFocus() },
                            onDown = if (routines.isNotEmpty()) { { jumpToRoutineH(0) } } else null
                        )
                )
            }
        }

        // MAIN CONTENT AREA: List of routines (Left) + Detail Preview (Right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // LEFT COLUMN: Routine Cards List
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight()
            ) {
                if (routines.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (!isPaired && selectedCategory == null && selectedDifficulty == null) {
                                    "Aún no hay rutinas guardadas en la TV.\nVincula un teléfono una vez para almacenar rutinas, ejercicios y videos localmente."
                                } else {
                                    "No se encontraron rutinas para este filtro"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    val isMyFilterListH = selectedCategory.equals("Mis Rutinas", ignoreCase = true)
                    LaunchedEffect(routines.map { it.id }, reorderingRoutineId) {
                        val targetId = reorderingRoutineId
                        if (targetId != null) {
                            delay(45)
                            try { horizCardRequesters[targetId]?.requestFocus() } catch (_: Exception) {}
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        if (isMyFilterListH && routines.size > 1) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (reorderingRoutineId != null) KynectiaLime.copy(alpha = 0.16f) else CianTech.copy(alpha = 0.10f),
                                border = BorderStroke(
                                    1.dp,
                                    if (reorderingRoutineId != null) KynectiaLime else CianTech.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SwapVert,
                                        contentDescription = null,
                                        tint = if (reorderingRoutineId != null) KynectiaLime else CianTech,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (reorderingRoutineId != null) {
                                            "MODO REORDENAR • Pulsa ↑ / ↓ para desplazar • OK o Atrás para soltar"
                                        } else {
                                            "Mantén presionado OK en una rutina para moverla de posición"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (reorderingRoutineId != null) KynectiaLime else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            state = routinesListStateH,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(routines, key = { _, r -> r.id }) { index, routine ->
                                val stableReq = horizCardRequesters.getOrPut(routine.id) { FocusRequester() }
                                val isThisReordering = reorderingRoutineId == routine.id
                                TvRoutineCard(
                                    routine = routine,
                                    isSelected = activeRoutine?.id == routine.id,
                                    orderNumber = if (isMyFilterListH) index + 1 else null,
                                    isReorderable = isMyFilterListH && routines.size > 1,
                                    isReordering = isThisReordering,
                                    onStartReorder = { onStartReorderRoutine(routine.id) },
                                    onStopReorder = onStopReorderRoutine,
                                    onLongPressMenu = if (!isMyFilterListH) { { onLongPressOutsideMyRoutines(routine) } } else null,
                                    onMoveUp = { if (index > 0) onMoveMyRoutine(routine.id, -1) },
                                    onMoveDown = { if (index < routines.lastIndex) onMoveMyRoutine(routine.id, 1) },
                                    onFocused = { onRoutineFocused(routine) },
                                    onActionClick = { onStartRoutine(routine) },
                                    modifier = Modifier
                                        .focusRequester(stableReq)
                                        .then(if (index == 0) Modifier.focusRequester(firstCardFocusRequester) else Modifier)
                                        .focusProperties {
                                            canFocus = reorderingRoutineId == null || isThisReordering
                                        }
                                        .then(
                                            if (reorderingRoutineId == null) {
                                                Modifier
                                                    .tvDirFocus(
                                                        up = if (index == 0) selectedFilterFocusH else null,
                                                        right = when {
                                                            activeRoutine != null && activeRoutine.exercises.isNotEmpty() -> firstExerciseFocus
                                                            activeRoutine != null -> viewAllExercisesFocus
                                                            else -> null
                                                        }
                                                    )
                                                    .tvDirKeyJump(
                                                        onUp = {
                                                            if (index == 0) focusActiveFilterH()
                                                            else jumpToRoutineH(index - 1)
                                                        },
                                                        onDown = if (index < routines.lastIndex) {
                                                            { jumpToRoutineH(index + 1) }
                                                        } else null,
                                                        onRight = {
                                                            if (activeRoutine != null && activeRoutine.exercises.isNotEmpty()) {
                                                                jumpToExerciseH(0)
                                                            } else if (activeRoutine != null) {
                                                                viewAllExercisesFocus.safeRequestFocus()
                                                            }
                                                        }
                                                    )
                                            } else Modifier
                                        )
                                )
                            }
                        }
                    }
                }
            }

            // RIGHT COLUMN: Selected Routine Deep Breakdown & Play Button (espaciado optimizado para mostrar la secuencia completa)
            Card(
                modifier = Modifier
                    .weight(1.22f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.5.dp, DarkBorder)
            ) {
                val routine = activeRoutine
                if (routine != null) {
                    val myStateH by TvTrainingRepository.myRoutinesState.collectAsState()
                    val isInMyH = myStateH.routineIds.contains(routine.id) || myStateH.baseRoutineIds.contains(routine.id)
                    val myIdxH = myStateH.routineIds.indexOf(routine.id)
                    val isMyFilterH = selectedCategory.equals("Mis Rutinas", ignoreCase = true)
                    val hasMyRowH = isMyFilterH || !routine.is_custom

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            // Fila compacta: Categoría + Nombre + Duración
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = Color(0x3300E0FF),
                                        border = BorderStroke(1.dp, CianTech)
                                    ) {
                                        Text(
                                            text = routine.category.uppercase(),
                                            color = CianTech,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = routine.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = CianTech,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${routine.estimated_duration_minutes} min",
                                        color = TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (!routine.description.isNullOrBlank()) {
                                Text(
                                    text = routine.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(7.dp))

                            // Cabecera de secuencia + botón "Ver todos" (100% navegable con D-Pad)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SECUENCIA DE EJERCICIOS (${routine.exercises.size})",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CianTech,
                                    letterSpacing = 0.9.sp
                                )
                                TvRemoteActionButton(
                                    icon = Icons.Default.OpenInFull,
                                    label = "Ver todos",
                                    contentColor = CianTech,
                                    compact = true,
                                    onClick = { onInspectExercises(routine) },
                                    modifier = Modifier
                                        .focusRequester(viewAllExercisesFocus)
                                        .tvDirFocus(
                                            up = selectedFilterFocusH,
                                            left = if (routines.isNotEmpty()) firstCardFocusRequester else null,
                                            down = if (routine.exercises.isNotEmpty()) firstExerciseFocus else if (hasMyRowH) myRoutineBtnFocus else startButtonFocusRequester
                                        )
                                        .tvDirKeyJump(
                                            onUp = focusActiveFilterH,
                                            onLeft = if (routines.isNotEmpty()) jumpToActiveRoutineH else null,
                                            onDown = {
                                                if (routine.exercises.isNotEmpty()) jumpToExerciseH(0)
                                                else if (hasMyRowH) myRoutineBtnFocus.safeRequestFocus()
                                                else startButtonFocusRequester.safeRequestFocus()
                                            }
                                        )
                                )
                            }

                            Spacer(modifier = Modifier.height(5.dp))

                            LazyColumn(
                                state = exercisesListStateH,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                itemsIndexed(routine.exercises) { index, ex ->
                                    val ctx = LocalContext.current
                                    val capturedThumb = TvVideoThumbnailManager.capturedThumbnails[ex.exercise_id]
                                    val thumbModel = TvVideoThumbnailManager.resolveEffectiveImageUrl(
                                        exerciseId = ex.exercise_id,
                                        demoImageUrl = ex.demo_image_url ?: capturedThumb
                                    )
                                    LaunchedEffect(ex.exercise_id, ex.demo_image_url, ex.demo_video_url) {
                                        if (ex.demo_image_url.isNullOrBlank() && !ex.demo_video_url.isNullOrBlank()) {
                                            TvVideoThumbnailManager.ensureThumbnailFromVideo(
                                                context = ctx,
                                                exerciseId = ex.exercise_id,
                                                demoImageUrl = ex.demo_image_url,
                                                demoVideoUrl = ex.demo_video_url
                                            )
                                        }
                                    }
                                    var exFocused by remember { mutableStateOf(false) }
                                    Surface(
                                        onClick = { onInspectExercises(routine) },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (exFocused) KynectiaBlue.copy(alpha = 0.35f) else DarkSurfaceVariant,
                                        border = BorderStroke(
                                            width = if (exFocused) 2.dp else 1.dp,
                                            color = if (exFocused) Color.White else DarkBorder.copy(alpha = 0.45f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(horizExerciseRequesters.getOrPut(index) { FocusRequester() })
                                            .then(if (index == 0) Modifier.focusRequester(firstExerciseFocus) else Modifier)
                                            .tvDirFocus(
                                                left = if (routines.isNotEmpty()) firstCardFocusRequester else null,
                                                up = if (index == 0) viewAllExercisesFocus else null,
                                                down = if (index == routine.exercises.lastIndex) {
                                                    if (hasMyRowH) myRoutineBtnFocus else startButtonFocusRequester
                                                } else null
                                            )
                                            .tvDirKeyJump(
                                                onLeft = if (routines.isNotEmpty()) jumpToActiveRoutineH else null,
                                                onUp = {
                                                    if (index == 0) viewAllExercisesFocus.safeRequestFocus()
                                                    else jumpToExerciseH(index - 1)
                                                },
                                                onDown = {
                                                    if (index < routine.exercises.lastIndex) jumpToExerciseH(index + 1)
                                                    else if (hasMyRowH) myRoutineBtnFocus.safeRequestFocus()
                                                    else startButtonFocusRequester.safeRequestFocus()
                                                }
                                            )
                                            .onFocusChanged { exFocused = it.isFocused }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                if (!thumbModel.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = thumbModel,
                                                        contentDescription = ex.exercise_name,
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(RoundedCornerShape(6.dp)),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                }
                                                Text(
                                                    text = "#${index + 1}",
                                                    fontWeight = FontWeight.Black,
                                                    color = if (exFocused) Blanco else CianTech,
                                                    fontSize = 11.5.sp
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = ex.exercise_name ?: "Ejercicio",
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (exFocused) Blanco else TextPrimary,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${ex.sets}×${ex.reps} • ${ex.recommended_weight_kg?.toInt() ?: 0}kg",
                                                fontWeight = FontWeight.Bold,
                                                color = KynectiaLime,
                                                fontSize = 11.5.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        if (hasMyRowH) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!routine.is_custom && !isMyFilterH) {
                                    TvRemoteActionButton(
                                        icon = if (isInMyH) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                                        label = if (isInMyH) "En Mis Rutinas" else "+ Mis Rutinas",
                                        contentColor = if (isInMyH) SuccessGreen else CianTech,
                                        compact = true,
                                        onClick = { onToggleMyRoutine(routine.id) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .focusRequester(myRoutineBtnFocus)
                                            .tvDirFocus(
                                                left = if (routines.isNotEmpty()) firstCardFocusRequester else null,
                                                down = startButtonFocusRequester
                                            )
                                            .tvDirKeyJump(
                                                onLeft = if (routines.isNotEmpty()) jumpToActiveRoutineH else null,
                                                onUp = {
                                                    if (routine.exercises.isNotEmpty()) jumpToExerciseH(routine.exercises.lastIndex)
                                                    else viewAllExercisesFocus.safeRequestFocus()
                                                },
                                                onDown = { startButtonFocusRequester.safeRequestFocus() }
                                            )
                                    )
                                }
                                if (isMyFilterH) {
                                    TvRemoteActionButton(
                                        icon = Icons.Default.Edit,
                                        label = "Editar",
                                        contentColor = CianTech,
                                        compact = true,
                                        onClick = { onEditMyRoutine(routine) },
                                        modifier = Modifier
                                            .weight(0.8f)
                                            .focusRequester(myRoutineBtnFocus)
                                            .tvDirFocus(
                                                left = if (routines.isNotEmpty()) firstCardFocusRequester else null,
                                                down = startButtonFocusRequester
                                            )
                                            .tvDirKeyJump(
                                                onLeft = if (routines.isNotEmpty()) jumpToActiveRoutineH else null,
                                                onUp = {
                                                    if (routine.exercises.isNotEmpty()) jumpToExerciseH(routine.exercises.lastIndex)
                                                    else viewAllExercisesFocus.safeRequestFocus()
                                                },
                                                onDown = { startButtonFocusRequester.safeRequestFocus() }
                                            )
                                    )
                                }
                                if (isMyFilterH && myIdxH >= 0) {
                                    TvRemoteActionButton(
                                        icon = Icons.Default.KeyboardArrowUp,
                                        label = "Subir",
                                        compact = true,
                                        contentColor = CianTech,
                                        onClick = { if (myIdxH > 0) onMoveMyRoutine(routine.id, -1) },
                                        modifier = Modifier
                                            .weight(0.65f)
                                            .tvDirFocus(down = startButtonFocusRequester)
                                            .tvDirKeyJump(
                                                onUp = {
                                                    if (routine.exercises.isNotEmpty()) jumpToExerciseH(routine.exercises.lastIndex)
                                                    else viewAllExercisesFocus.safeRequestFocus()
                                                },
                                                onDown = { startButtonFocusRequester.safeRequestFocus() }
                                            )
                                    )
                                    TvRemoteActionButton(
                                        icon = Icons.Default.KeyboardArrowDown,
                                        label = "Bajar",
                                        compact = true,
                                        contentColor = CianTech,
                                        onClick = { if (myIdxH < myStateH.routineIds.lastIndex) onMoveMyRoutine(routine.id, 1) },
                                        modifier = Modifier
                                            .weight(0.65f)
                                            .tvDirFocus(down = startButtonFocusRequester)
                                            .tvDirKeyJump(
                                                onUp = {
                                                    if (routine.exercises.isNotEmpty()) jumpToExerciseH(routine.exercises.lastIndex)
                                                    else viewAllExercisesFocus.safeRequestFocus()
                                                },
                                                onDown = { startButtonFocusRequester.safeRequestFocus() }
                                            )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        // Big Play / Start Workout on TV Button (ancho completo y prominente)
                        TvRemoteActionButton(
                            icon = Icons.Default.PlayArrow,
                            label = "INICIAR ENTRENAMIENTO EN TV",
                            isPrimary = true,
                            onClick = { onStartRoutine(routine) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .focusRequester(startButtonFocusRequester)
                                .tvDirFocus(
                                    up = if (hasMyRowH) myRoutineBtnFocus else if (routine.exercises.isNotEmpty()) firstExerciseFocus else viewAllExercisesFocus,
                                    left = if (routines.isNotEmpty()) firstCardFocusRequester else null
                                )
                                .tvDirKeyJump(
                                    onLeft = if (routines.isNotEmpty()) jumpToActiveRoutineH else null,
                                    onUp = {
                                        if (hasMyRowH) myRoutineBtnFocus.safeRequestFocus()
                                        else if (routine.exercises.isNotEmpty()) jumpToExerciseH(routine.exercises.lastIndex)
                                        else viewAllExercisesFocus.safeRequestFocus()
                                    }
                                )
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Selecciona una rutina para ver el desglose",
                            color = TextMuted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

/**
 * DIÁLOGO MODAL INFORMATIVO AL QUERER VINCULAR SIN CONEXIÓN
 */
@Composable
fun TvOfflineWarningDialog(
    message: String,
    onDismiss: () -> Unit
) {
    val dismissFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try {
            dismissFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .padding(24.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(2.dp, KynectiaOrange)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x33FF5E3A),
                    border = BorderStroke(1.5.dp, KynectiaOrange),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = KynectiaOrange,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Sin Conexión con el Servidor",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                TvRemoteActionButton(
                    icon = Icons.Default.Check,
                    label = "CONTINUAR EN MODO OFFLINE",
                    isPrimary = true,
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(dismissFocusRequester)
                        .fillMaxWidth()
                        .height(46.dp)
                )
            }
        }
    }
}

/**
 * DIÁLOGO MODAL DE CONFIRMACIÓN PARA CERRAR SESIÓN DE LA CUENTA
 */
@Composable
fun TvSignOutConfirmationDialog(
    accountName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cancelFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try {
            cancelFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .padding(24.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(2.dp, Color(0xFFEF4444))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x33EF4444),
                    border = BorderStroke(1.5.dp, Color(0xFFEF4444)),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "¿Cerrar Sesión de $accountName?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Se desvinculará esta pantalla TV de tu cuenta móvil. Para volver a iniciar sesión deberás escanear nuevamente el código QR desde tu app móvil.\n\nPuedes seguir entrenando en la TV sin desvincularla simplemente iniciando cualquier rutina.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Check,
                        label = "CONTINUAR CONECTADO",
                        isPrimary = true,
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1.3f)
                            .focusRequester(cancelFocusRequester)
                            .height(46.dp)
                    )

                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
                        label = "CERRAR SESIÓN",
                        contentColor = KynectiaOrange,
                        onClick = onConfirm,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TvFilterChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = tween(140),
        label = "chip_scale"
    )

    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused -> AzulElectrico
            isSelected -> AzulElectrico.copy(alpha = 0.72f)
            else -> DarkSurface
        },
        label = "chip_bg"
    )

    val textColor by animateColorAsState(
        targetValue = when {
            isFocused || isSelected -> Blanco
            else -> TextSecondary
        },
        label = "chip_text"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            isSelected -> CianTech
            else -> DarkBorder
        },
        label = "chip_border"
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(if (isFocused) 2.5.dp else if (isSelected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.Black else FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun TvRoutineCard(
    routine: WorkoutRoutine,
    isSelected: Boolean,
    orderNumber: Int? = null,
    isReorderable: Boolean = false,
    isReordering: Boolean = false,
    onStartReorder: () -> Unit = {},
    onStopReorder: () -> Unit = {},
    onLongPressMenu: (() -> Unit)? = null,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    onFocused: () -> Unit,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var longTriggered by remember { mutableStateOf(false) }
    var ignoreNextCenterUp by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when {
            isReordering -> 1.04f
            isFocused -> 1.025f
            else -> 1.0f
        },
        animationSpec = tween(150),
        label = "card_scale"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isReordering -> KynectiaLime
            isFocused -> Color.White
            isSelected -> CianTech.copy(alpha = 0.85f)
            else -> DarkBorder
        },
        label = "card_border"
    )

    val containerColor by animateColorAsState(
        targetValue = when {
            isReordering -> Color(0xFF103B2A)
            isFocused -> if (TvThemeManager.isDarkTheme) Color(0xFF153459) else AzulElectrico.copy(alpha = 0.14f)
            else -> DarkSurface
        },
        label = "card_bg"
    )

    Card(
        onClick = {
            if (isReordering) {
                onStopReorder()
            } else if (!isReorderable) {
                onFocused()
                onActionClick()
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { ev ->
                val native = ev.nativeKeyEvent
                val keyCode = native.keyCode
                val isCenter = keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
                    keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER

                if (isReordering) {
                    return@onPreviewKeyEvent when (native.action) {
                        AndroidKeyEvent.ACTION_DOWN -> {
                            when (keyCode) {
                                AndroidKeyEvent.KEYCODE_DPAD_UP -> { onMoveUp(); true }
                                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { onMoveDown(); true }
                                AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> true
                                else -> isCenter || keyCode == AndroidKeyEvent.KEYCODE_BACK
                            }
                        }
                        AndroidKeyEvent.ACTION_UP -> {
                            if (isCenter) {
                                if (ignoreNextCenterUp) {
                                    ignoreNextCenterUp = false
                                } else {
                                    onStopReorder()
                                }
                                true
                            } else if (keyCode == AndroidKeyEvent.KEYCODE_BACK) {
                                ignoreNextCenterUp = false
                                onStopReorder()
                                true
                            } else {
                                keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP ||
                                    keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN ||
                                    keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                                    keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                            }
                        }
                        else -> false
                    }
                }

                if ((isReorderable || onLongPressMenu != null) && isCenter) {
                    return@onPreviewKeyEvent when (native.action) {
                        AndroidKeyEvent.ACTION_DOWN -> {
                            if (native.isLongPress || native.repeatCount >= 1) {
                                if (!longTriggered) {
                                    holdJob?.cancel()
                                    holdJob = null
                                    longTriggered = true
                                    ignoreNextCenterUp = true
                                    if (isReorderable) onStartReorder() else onLongPressMenu?.invoke()
                                }
                            } else if (native.repeatCount == 0) {
                                longTriggered = false
                                ignoreNextCenterUp = false
                                holdJob?.cancel()
                                holdJob = scope.launch {
                                    delay(420)
                                    if (!longTriggered) {
                                        longTriggered = true
                                        ignoreNextCenterUp = true
                                        if (isReorderable) onStartReorder() else onLongPressMenu?.invoke()
                                    }
                                }
                            }
                            true
                        }
                        AndroidKeyEvent.ACTION_UP -> {
                            holdJob?.cancel()
                            holdJob = null
                            val wasLong = longTriggered
                            longTriggered = false
                            if (!wasLong) {
                                onFocused()
                                onActionClick()
                            }
                            true
                        }
                        else -> false
                    }
                }
                false
            },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (isReordering) 3.5.dp else if (isFocused) 3.dp else if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 110.dp, height = 75.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkSurfaceVariant)
            ) {
                AsyncImage(
                    model = TvApiClient.resolveMediaUrl(routine.cover_image_url)
                        ?: "https://images.unsplash.com/photo-1517838277536-f5f99be501cd?w=800",
                    contentDescription = routine.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xAA000000))
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val diffLabel = when (routine.difficulty_level.lowercase()) {
                        "beginner" -> "Principiante"
                        "advanced" -> "Avanzado"
                        else -> "Intermedio"
                    }
                    val diffColor = when (routine.difficulty_level.lowercase()) {
                        "beginner" -> Color(0xFF10B981)
                        "advanced" -> KynectiaOrange
                        else -> Color(0xFFF59E0B)
                    }

                    Text(
                        text = diffLabel.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = diffColor
                    )

                    Text(
                        text = "•",
                        fontSize = 10.sp,
                        color = TextMuted
                    )

                    Text(
                        text = "${routine.exercises.size} ejercicios",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) KynectiaLime else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = routine.goal,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (isReordering) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = KynectiaLime
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = null,
                                tint = Color(0xFF04141F),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "#${orderNumber ?: 1} ↑↓",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF04141F)
                            )
                        }
                    }
                    Text(
                        text = "OK: Fijar",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = KynectiaLime
                    )
                } else {
                    if (orderNumber != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CianTech.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "#$orderNumber",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                color = CianTech,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = null,
                        tint = if (isFocused) CianTech else TextMuted,
                        modifier = Modifier.size(30.dp)
                    )
                    if (isFocused) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AzulElectrico
                        ) {
                            Text(
                                text = if (isReorderable) "OK / Mant." else "OK",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * TARJETA COMPACTA PARA LA LISTA DE RUTINAS EN MODO VERTICAL
 */
@Composable
fun TvRoutineCompactVerticalCard(
    routine: WorkoutRoutine,
    isSelected: Boolean,
    orderNumber: Int? = null,
    isReorderable: Boolean = false,
    isReordering: Boolean = false,
    onStartReorder: () -> Unit = {},
    onStopReorder: () -> Unit = {},
    onLongPressMenu: (() -> Unit)? = null,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    onFocused: () -> Unit,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var longTriggered by remember { mutableStateOf(false) }
    var ignoreNextCenterUp by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when {
            isReordering -> 1.035f
            isFocused -> 1.02f
            else -> 1.0f
        },
        animationSpec = tween(150),
        label = "vcard_scale"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isReordering -> KynectiaLime
            isFocused -> Color.White
            isSelected -> CianTech.copy(alpha = 0.85f)
            else -> DarkBorder
        },
        label = "vcard_border"
    )

    val containerColor by animateColorAsState(
        targetValue = when {
            isReordering -> Color(0xFF103B2A)
            isFocused -> if (TvThemeManager.isDarkTheme) Color(0xFF153459) else AzulElectrico.copy(alpha = 0.14f)
            else -> DarkSurface
        },
        label = "vcard_bg"
    )

    Card(
        onClick = {
            if (isReordering) {
                onStopReorder()
            } else if (!isReorderable) {
                onFocused()
                onActionClick()
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { ev ->
                val native = ev.nativeKeyEvent
                val keyCode = native.keyCode
                val isCenter = keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
                    keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER

                if (isReordering) {
                    return@onPreviewKeyEvent when (native.action) {
                        AndroidKeyEvent.ACTION_DOWN -> {
                            when (keyCode) {
                                AndroidKeyEvent.KEYCODE_DPAD_UP -> { onMoveUp(); true }
                                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { onMoveDown(); true }
                                AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> true
                                else -> isCenter || keyCode == AndroidKeyEvent.KEYCODE_BACK
                            }
                        }
                        AndroidKeyEvent.ACTION_UP -> {
                            if (isCenter) {
                                if (ignoreNextCenterUp) {
                                    ignoreNextCenterUp = false
                                } else {
                                    onStopReorder()
                                }
                                true
                            } else if (keyCode == AndroidKeyEvent.KEYCODE_BACK) {
                                ignoreNextCenterUp = false
                                onStopReorder()
                                true
                            } else {
                                keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP ||
                                    keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN ||
                                    keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                                    keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                            }
                        }
                        else -> false
                    }
                }

                if ((isReorderable || onLongPressMenu != null) && isCenter) {
                    return@onPreviewKeyEvent when (native.action) {
                        AndroidKeyEvent.ACTION_DOWN -> {
                            if (native.isLongPress || native.repeatCount >= 1) {
                                if (!longTriggered) {
                                    holdJob?.cancel()
                                    holdJob = null
                                    longTriggered = true
                                    ignoreNextCenterUp = true
                                    if (isReorderable) onStartReorder() else onLongPressMenu?.invoke()
                                }
                            } else if (native.repeatCount == 0) {
                                longTriggered = false
                                ignoreNextCenterUp = false
                                holdJob?.cancel()
                                holdJob = scope.launch {
                                    delay(420)
                                    if (!longTriggered) {
                                        longTriggered = true
                                        ignoreNextCenterUp = true
                                        if (isReorderable) onStartReorder() else onLongPressMenu?.invoke()
                                    }
                                }
                            }
                            true
                        }
                        AndroidKeyEvent.ACTION_UP -> {
                            holdJob?.cancel()
                            holdJob = null
                            val wasLong = longTriggered
                            longTriggered = false
                            if (!wasLong) {
                                onFocused()
                                onActionClick()
                            }
                            true
                        }
                        else -> false
                    }
                }
                false
            },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (isReordering) 3.dp else if (isFocused) 2.5.dp else if (isSelected) 1.5.dp else 0.5.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 72.dp, height = 50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkSurfaceVariant)
            ) {
                AsyncImage(
                    model = TvApiClient.resolveMediaUrl(routine.cover_image_url)
                        ?: "https://images.unsplash.com/photo-1517838277536-f5f99be501cd?w=800",
                    contentDescription = routine.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) KynectiaLime else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${routine.exercises.size} ejercicios",
                        fontSize = 10.sp,
                        color = TextSecondary
                    )
                    Text(text = "•", fontSize = 10.sp, color = TextMuted)
                    Text(
                        text = "${routine.estimated_duration_minutes} min",
                        fontSize = 10.sp,
                        color = CianTech
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            if (isReordering) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = KynectiaLime
                ) {
                    Text(
                        text = "#${orderNumber ?: 1} ↑↓",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF04141F),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (orderNumber != null) {
                        Text(
                            text = "#$orderNumber",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = CianTech
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = null,
                        tint = if (isFocused) KynectiaLime else TextMuted,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TvBlockedSessionDialog(
    activeRoutineName: String,
    attemptedRoutineName: String,
    onResume: () -> Unit,
    onCancelAttempt: () -> Unit,
    onFinishAndStartNew: () -> Unit
) {
    val resumeFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try { resumeFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onCancelAttempt) {
        Card(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .padding(16.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(2.dp, KynectiaOrange)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x33FF5E3A),
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = KynectiaOrange,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Sesión Activa en Curso",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Actualmente tienes la rutina '$activeRoutineName' en curso. No puedes iniciar '$attemptedRoutineName' mientras exista una sesión activa.\n\nPuedes reanudar tu entrenamiento actual o descartarlo para iniciar la nueva rutina.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "REANUDAR SESIÓN EN CURSO",
                        isPrimary = true,
                        onClick = onResume,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(resumeFocusRequester)
                            .height(46.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TvRemoteActionButton(
                            icon = Icons.Default.Close,
                            label = "Cancelar Intento",
                            onClick = onCancelAttempt,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        )

                        TvRemoteActionButton(
                            icon = Icons.Default.Refresh,
                            label = "Iniciar Nueva",
                            contentColor = KynectiaOrange,
                            onClick = onFinishAndStartNew,
                            modifier = Modifier
                                .weight(1.2f)
                                .height(44.dp)
                        )
                    }
                }
            }
        }
    }
}

private val TV_SPANISH_MONTHS = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
)
private val TV_SPANISH_WEEKDAYS = listOf("L", "M", "X", "J", "V", "S", "D")

private fun parseTvSessionLocalDate(item: com.kynectia.tv.data.TvWorkoutHistoryItem): java.time.LocalDate? {
    val raw = item.started_at ?: item.ended_at ?: return null
    return try {
        java.time.Instant.parse(raw).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    } catch (_: Exception) {
        try {
            java.time.LocalDate.parse(raw.take(10))
        } catch (_: Exception) {
            null
        }
    }
}

private fun parseTvSessionInstantMillis(item: com.kynectia.tv.data.TvWorkoutHistoryItem): Long {
    val raw = item.ended_at ?: item.started_at ?: item.created_at ?: return item.id.toLong()
    return try {
        java.time.Instant.parse(raw).toEpochMilli()
    } catch (_: Exception) {
        item.id.toLong()
    }
}

private fun formatTvDateReadable(date: java.time.LocalDate): String {
    val month = TV_SPANISH_MONTHS.getOrElse(date.monthValue - 1) { "" }
    return "${date.dayOfMonth} de $month de ${date.year}"
}

@Composable
fun TvRoutineExercisesModal(
    routine: WorkoutRoutine,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onDismiss: () -> Unit
) {
    val isVertical = LocalTvOrientation.current.isVerticalLayout
    val firstExFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    val startFocus = remember { FocusRequester() }

    LaunchedEffect(routine.id) {
        kotlinx.coroutines.delay(110)
        try {
            if (routine.exercises.isNotEmpty()) firstExFocus.requestFocus() else closeFocus.requestFocus()
        } catch (_: Exception) {
            try { closeFocus.requestFocus() } catch (_: Exception) {}
        }
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.8.dp, CianTech),
            modifier = Modifier
                .fillMaxWidth(if (isVertical) 0.94f else 0.78f)
                .fillMaxHeight(if (isVertical) 0.86f else 0.88f)
                .widthIn(max = 820.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isVertical) 14.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "SECUENCIA COMPLETA • ${routine.exercises.size} EJERCICIOS",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            letterSpacing = 0.9.sp
                        )
                        Text(
                            text = routine.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!routine.description.isNullOrBlank()) {
                            Text(
                                text = routine.description,
                                fontSize = 11.5.sp,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvRemoteActionButton(
                            icon = Icons.Default.PlayArrow,
                            label = "Iniciar",
                            isPrimary = true,
                            compact = true,
                            onClick = { onStartRoutine(routine) },
                            modifier = Modifier
                                .focusRequester(startFocus)
                                .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                        )
                        TvRemoteActionButton(
                            icon = Icons.Default.Close,
                            label = "Cerrar",
                            compact = true,
                            onClick = onDismiss,
                            modifier = Modifier
                                .focusRequester(closeFocus)
                                .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(routine.exercises) { idx, ex ->
                        val ctx = LocalContext.current
                        val capturedThumb = TvVideoThumbnailManager.capturedThumbnails[ex.exercise_id]
                        val thumbModel = TvVideoThumbnailManager.resolveEffectiveImageUrl(
                            exerciseId = ex.exercise_id,
                            demoImageUrl = ex.demo_image_url ?: capturedThumb
                        )
                        LaunchedEffect(ex.exercise_id, ex.demo_image_url, ex.demo_video_url) {
                            if (ex.demo_image_url.isNullOrBlank() && !ex.demo_video_url.isNullOrBlank()) {
                                TvVideoThumbnailManager.ensureThumbnailFromVideo(
                                    context = ctx,
                                    exerciseId = ex.exercise_id,
                                    demoImageUrl = ex.demo_image_url,
                                    demoVideoUrl = ex.demo_video_url
                                )
                            }
                        }
                        var isFocused by remember { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isFocused) Color(0xFF13263A) else DarkSurfaceVariant,
                            border = BorderStroke(
                                width = if (isFocused) 2.dp else 1.dp,
                                color = if (isFocused) Color.White else DarkBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (idx == 0) Modifier.focusRequester(firstExFocus) else Modifier)
                                .then(if (idx == 0) Modifier.tvDirFocus(up = startFocus) else Modifier)
                                .onFocusChanged { isFocused = it.isFocused }
                                .clickable { /* desplazable con D-Pad */ }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (!thumbModel.isNullOrBlank()) {
                                    AsyncImage(
                                        model = thumbModel,
                                        contentDescription = ex.exercise_name,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(CianTech.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "#${idx + 1}",
                                            fontWeight = FontWeight.Black,
                                            color = CianTech,
                                            fontSize = 15.sp
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "#${idx + 1} ${ex.exercise_name ?: "Ejercicio"}",
                                            fontWeight = FontWeight.Black,
                                            fontSize = 14.sp,
                                            color = if (isFocused) Blanco else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = KynectiaLime.copy(alpha = 0.18f),
                                            border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.6f))
                                        ) {
                                            Text(
                                                text = "${ex.sets} series × ${ex.reps} reps • ${ex.recommended_weight_kg?.toInt() ?: 0} kg • ${ex.rest_seconds}s desc.",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = KynectiaLime,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    val guideText = ex.specific_instructions?.takeIf { it.isNotBlank() }
                                        ?: ex.execution_instructions?.takeIf { it.isNotBlank() }
                                    if (!guideText.isNullOrBlank()) {
                                        Text(
                                            text = guideText,
                                            fontSize = 11.sp,
                                            color = TextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvWorkoutHistoryDialog(
    historyItems: List<com.kynectia.tv.data.TvWorkoutHistoryItem>,
    initialDateIso: String? = null,
    jumpToLatestIfNoDate: Boolean = false,
    onClose: () -> Unit,
    onDeleteSession: (Int) -> Unit = {},
    onDeleteSessions: (List<Int>) -> Unit = { ids -> ids.forEach { onDeleteSession(it) } }
) {
    val closeFocusRequester = remember { FocusRequester() }
    var idsToDelete by remember { mutableStateOf<List<Int>>(emptyList()) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedSessionIds by remember { mutableStateOf<Set<Int>>(emptySet()) }

    // Estado del calendario gráfico navegable con D-Pad
    val today = remember { java.time.LocalDate.now() }
    val parsedInitialDate = remember(initialDateIso) {
        initialDateIso?.take(10)?.let {
            try { java.time.LocalDate.parse(it) } catch (_: Exception) { null }
        }
    }
    var displayedMonth by remember {
        mutableStateOf(parsedInitialDate?.let { java.time.YearMonth.from(it) } ?: java.time.YearMonth.from(today))
    }
    var selectedDate by remember { mutableStateOf<java.time.LocalDate?>(parsedInitialDate) }
    var appliedAutoLatest by remember { mutableStateOf(parsedInitialDate != null) }

    LaunchedEffect(historyItems, jumpToLatestIfNoDate, appliedAutoLatest) {
        if (jumpToLatestIfNoDate && !appliedAutoLatest && historyItems.isNotEmpty()) {
            val latest = historyItems
                .sortedWith(compareByDescending<com.kynectia.tv.data.TvWorkoutHistoryItem> { parseTvSessionInstantMillis(it) }.thenByDescending { it.id })
                .firstNotNullOfOrNull { parseTvSessionLocalDate(it) }
            if (latest != null) {
                selectedDate = latest
                displayedMonth = java.time.YearMonth.from(latest)
            }
            appliedAutoLatest = true
        }
    }

    val workoutsCountByDate = remember(historyItems) {
        val map = mutableMapOf<java.time.LocalDate, Int>()
        historyItems.forEach { item ->
            val d = parseTvSessionLocalDate(item)
            if (d != null) map[d] = (map[d] ?: 0) + 1
        }
        map
    }

    val dailyOrderById = remember(historyItems) {
        val map = mutableMapOf<Int, Pair<Int, Int>>()
        historyItems
            .groupBy { parseTvSessionLocalDate(it) }
            .forEach { (_, daySessions) ->
                val chronological = daySessions.sortedWith(
                    compareBy<com.kynectia.tv.data.TvWorkoutHistoryItem> { parseTvSessionInstantMillis(it) }.thenBy { it.id }
                )
                val total = chronological.size
                chronological.forEachIndexed { idx, s ->
                    map[s.id] = (idx + 1) to total
                }
            }
        map
    }

    val filteredHistory = remember(historyItems, selectedDate) {
        val base = if (selectedDate == null) historyItems
        else historyItems.filter { parseTvSessionLocalDate(it) == selectedDate }
        base.sortedWith(
            compareByDescending<com.kynectia.tv.data.TvWorkoutHistoryItem> { parseTvSessionInstantMillis(it) }.thenByDescending { it.id }
        )
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try { closeFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    TvOrientedDialog(
        onDismissRequest = onClose,
        dismissOnClickOutside = false
    ) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.93f)
                .padding(8.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.5.dp, CianTech)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.Default.DateRange,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "HISTORIAL DE ENTRENAMIENTOS",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (selectedDate != null) {
                                    "Fecha: ${formatTvDateReadable(selectedDate!!)} • ${filteredHistory.size} ${if (filteredHistory.size == 1) "sesión" else "sesiones"}"
                                } else {
                                    "${historyItems.size} sesiones registradas • Selecciona un día en el calendario"
                                },
                                fontSize = 11.sp,
                                color = if (selectedDate != null) CianTech else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!isSelectionMode) {
                            if (selectedDate != null) {
                                TvRemoteActionButton(
                                    icon = Icons.Default.Refresh,
                                    label = "Todas",
                                    contentColor = CianTech,
                                    onClick = { selectedDate = null }
                                )
                            }
                            if (filteredHistory.isNotEmpty()) {
                                TvRemoteActionButton(
                                    icon = Icons.Default.CheckBox,
                                    label = "Seleccionar",
                                    contentColor = CianTech,
                                    onClick = {
                                        isSelectionMode = true
                                        selectedSessionIds = emptySet()
                                    }
                                )
                            }
                            TvRemoteActionButton(
                                icon = Icons.Default.Close,
                                label = "Cerrar",
                                onClick = onClose,
                                modifier = Modifier.focusRequester(closeFocusRequester)
                            )
                        } else {
                            val visibleIds = filteredHistory.map { it.id }.toSet()
                            val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedSessionIds }
                            TvRemoteActionButton(
                                icon = if (allVisibleSelected) Icons.Default.IndeterminateCheckBox else Icons.Default.SelectAll,
                                label = if (allVisibleSelected) "Ninguna" else "Todas",
                                contentColor = CianTech,
                                onClick = {
                                    selectedSessionIds = if (allVisibleSelected) {
                                        selectedSessionIds - visibleIds
                                    } else {
                                        selectedSessionIds + visibleIds
                                    }
                                }
                            )
                            if (selectedSessionIds.isNotEmpty()) {
                                TvRemoteActionButton(
                                    icon = Icons.Default.Delete,
                                    label = "Borrar (${selectedSessionIds.size})",
                                    contentColor = Color(0xFFFF5252),
                                    isPrimary = true,
                                    onClick = { idsToDelete = selectedSessionIds.toList() }
                                )
                            }
                            TvRemoteActionButton(
                                icon = Icons.Default.Close,
                                label = "Cancelar",
                                onClick = {
                                    isSelectionMode = false
                                    selectedSessionIds = emptySet()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val isVerticalLayout = LocalTvOrientation.current.isVerticalLayout || maxHeight > maxWidth

                    if (isVerticalLayout) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TvHistoryCalendarPane(
                                displayedMonth = displayedMonth,
                                selectedDate = selectedDate,
                                today = today,
                                workoutsCountByDate = workoutsCountByDate,
                                onPrevMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                                onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
                                onJumpToday = {
                                    displayedMonth = java.time.YearMonth.from(today)
                                    selectedDate = today
                                },
                                onSelectDate = { d ->
                                    selectedDate = if (selectedDate == d) null else d
                                },
                                isCompact = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            TvHistorySessionsListPane(
                                filteredHistory = filteredHistory,
                                dailyOrderById = dailyOrderById,
                                selectedDate = selectedDate,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedSessionIds,
                                onToggleSelect = { id ->
                                    selectedSessionIds = if (id in selectedSessionIds) {
                                        selectedSessionIds - id
                                    } else {
                                        selectedSessionIds + id
                                    }
                                },
                                onClearDate = { selectedDate = null },
                                onDeleteClick = { idsToDelete = listOf(it) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            TvHistoryCalendarPane(
                                displayedMonth = displayedMonth,
                                selectedDate = selectedDate,
                                today = today,
                                workoutsCountByDate = workoutsCountByDate,
                                onPrevMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                                onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
                                onJumpToday = {
                                    displayedMonth = java.time.YearMonth.from(today)
                                    selectedDate = today
                                },
                                onSelectDate = { d ->
                                    selectedDate = if (selectedDate == d) null else d
                                },
                                isCompact = false,
                                modifier = Modifier
                                    .fillMaxWidth(0.41f)
                                    .fillMaxHeight()
                            )

                            TvHistorySessionsListPane(
                                filteredHistory = filteredHistory,
                                dailyOrderById = dailyOrderById,
                                selectedDate = selectedDate,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedSessionIds,
                                onToggleSelect = { id ->
                                    selectedSessionIds = if (id in selectedSessionIds) {
                                        selectedSessionIds - id
                                    } else {
                                        selectedSessionIds + id
                                    }
                                },
                                onClearDate = { selectedDate = null },
                                onDeleteClick = { idsToDelete = listOf(it) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }

        // Modal de confirmación para eliminar una o varias sesiones
        if (idsToDelete.isNotEmpty()) {
            val confirmFocusRequester = remember { FocusRequester() }
            LaunchedEffect(idsToDelete) {
                kotlinx.coroutines.delay(100)
                try { confirmFocusRequester.requestFocus() } catch (_: Exception) {}
            }

            val count = idsToDelete.size
            val isVerticalDelete = LocalTvOrientation.current.isVerticalLayout
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth(if (isVerticalDelete) 0.88f else 0.55f)
                        .padding(16.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.5.dp, Color(0xFFFF5252))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (count == 1) "¿Eliminar sesión del historial?" else "¿Eliminar $count sesiones del historial?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (count == 1) {
                                "Esta acción eliminará de forma permanente los registros de series y pesos de este entrenamiento. ¿Deseas continuar?"
                            } else {
                                "Esta acción eliminará de forma permanente las $count sesiones seleccionadas y sus series registradas. ¿Deseas continuar?"
                            },
                            fontSize = 12.sp,
                            color = TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            TvRemoteActionButton(
                                icon = Icons.Default.Delete,
                                label = if (count == 1) "Eliminar" else "Eliminar ($count)",
                                contentColor = Color(0xFFFF5252),
                                isPrimary = true,
                                onClick = {
                                    val batch = idsToDelete
                                    idsToDelete = emptyList()
                                    selectedSessionIds = emptySet()
                                    isSelectionMode = false
                                    onDeleteSessions(batch)
                                },
                                modifier = Modifier.focusRequester(confirmFocusRequester)
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.Close,
                                label = "Cancelar",
                                onClick = { idsToDelete = emptyList() }
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun TvHistoryCalendarPane(
    displayedMonth: java.time.YearMonth,
    selectedDate: java.time.LocalDate?,
    today: java.time.LocalDate,
    workoutsCountByDate: Map<java.time.LocalDate, Int>,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToday: () -> Unit,
    onSelectDate: (java.time.LocalDate) -> Unit,
    isCompact: Boolean,
    modifier: Modifier = Modifier
) {
    val monthName = TV_SPANISH_MONTHS.getOrElse(displayedMonth.monthValue - 1) { "" }
    val firstDay = displayedMonth.atDay(1)
    val startOffset = firstDay.dayOfWeek.value - 1
    val daysInMonth = displayedMonth.lengthOfMonth()
    val cells = remember(displayedMonth) {
        buildList<java.time.LocalDate?> {
            repeat(startOffset) { add(null) }
            for (d in 1..daysInMonth) add(displayedMonth.atDay(d))
            while (size % 7 != 0) add(null)
        }
    }
    val cellHeight = if (isCompact) 32.dp else 38.dp

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = DarkSurfaceVariant,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Navegación de mes + botón Hoy (100% navegable con D-Pad)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvCalendarSmallNavButton(label = "◀", onClick = onPrevMonth)
                Text(
                    text = "$monthName ${displayedMonth.year}",
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    color = TextPrimary,
                    maxLines = 1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvCalendarSmallNavButton(label = "▶", onClick = onNextMonth)
                    TvCalendarSmallNavButton(label = "Hoy", accent = KynectiaLime, onClick = onJumpToday)
                }
            }

            // Encabezado L M X J V S D
            Row(modifier = Modifier.fillMaxWidth()) {
                TV_SPANISH_WEEKDAYS.forEach { wd ->
                    Text(
                        text = wd,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMuted
                    )
                }
            }

            // Cuadrícula de días navegable por D-Pad
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                cells.chunked(7).forEach { week ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        week.forEach { dayDate ->
                            if (dayDate == null) {
                                Spacer(modifier = Modifier.weight(1f).height(cellHeight))
                            } else {
                                val count = workoutsCountByDate[dayDate] ?: 0
                                val isSelected = selectedDate == dayDate
                                val isToday = today == dayDate
                                var isFocused by remember { mutableStateOf(false) }

                                val bgColor = when {
                                    isSelected -> KynectiaBlue
                                    isFocused -> KynectiaBlue.copy(alpha = 0.78f)
                                    count > 0 -> CalendarActiveDayBg
                                    else -> CalendarCellBg
                                }
                                val borderColor = when {
                                    isFocused -> Blanco
                                    isSelected -> CianTech
                                    isToday -> KynectiaLime
                                    count > 0 -> CianTech.copy(alpha = 0.5f)
                                    else -> DarkBorder.copy(alpha = 0.5f)
                                }

                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(cellHeight)
                                        .onFocusChanged { isFocused = it.isFocused }
                                        .clickable { onSelectDate(dayDate) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = bgColor,
                                    border = BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "${dayDate.dayOfMonth}",
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected || count > 0 || isFocused) FontWeight.Black else FontWeight.Medium,
                                            color = when {
                                                isSelected || isFocused -> Blanco
                                                count > 0 -> TextPrimary
                                                isToday -> KynectiaLime
                                                else -> TextSecondary
                                            }
                                        )
                                        if (count > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isSelected) Blanco else KynectiaLime)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Leyenda compacta
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(KynectiaLime))
                    Text("Con sesiones", fontSize = 10.sp, color = TextMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(KynectiaBlue))
                    Text("Día elegido", fontSize = 10.sp, color = TextMuted)
                }
            }
        }
    }
}

@Composable
private fun TvCalendarSmallNavButton(
    label: String,
    accent: Color = TextPrimary,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (isFocused) KynectiaBlue else DarkSurface,
        border = BorderStroke(if (isFocused) 2.dp else 1.dp, if (isFocused) Blanco else DarkBorder)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            color = if (isFocused) Blanco else accent,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun TvHistorySessionsListPane(
    filteredHistory: List<com.kynectia.tv.data.TvWorkoutHistoryItem>,
    dailyOrderById: Map<Int, Pair<Int, Int>>,
    selectedDate: java.time.LocalDate?,
    isSelectionMode: Boolean = false,
    selectedIds: Set<Int> = emptySet(),
    onToggleSelect: (Int) -> Unit = {},
    onClearDate: () -> Unit,
    onDeleteClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (filteredHistory.isEmpty()) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(14.dp))
                .background(DarkSurfaceVariant.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(20.dp)) {
                Icon(
                    Icons.Default.DateRange,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (selectedDate != null) {
                        "No hay entrenamientos registrados el ${formatTvDateReadable(selectedDate)}."
                    } else {
                        "No hay sesiones de entrenamiento registradas aún en tu cuenta."
                    },
                    color = TextSecondary,
                    fontSize = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (selectedDate != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TvRemoteActionButton(
                        icon = Icons.Default.Refresh,
                        label = "Ver todas las fechas",
                        contentColor = CianTech,
                        onClick = onClearDate
                    )
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(filteredHistory) { _, item ->
                val isMarked = item.id in selectedIds
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isMarked) Color(0x28FF5252) else DarkSurfaceVariant,
                    border = BorderStroke(if (isMarked) 1.5.dp else 1.dp, if (isMarked) Color(0xFFFF5252) else DarkBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                val resolvedHistCover = TvApiClient.resolveMediaUrl(item.cover_image_url)
                                if (!resolvedHistCover.isNullOrBlank()) {
                                    AsyncImage(
                                        model = resolvedHistCover,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = IconBadgeBg,
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Default.FitnessCenter,
                                                contentDescription = null,
                                                tint = CianTech,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                Column {
                                    val dayOrder = dailyOrderById[item.id]
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (dayOrder != null) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = KynectiaBlue.copy(alpha = 0.2f),
                                                border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f))
                                            ) {
                                                Text(
                                                    text = "#${dayOrder.first}",
                                                    fontWeight = FontWeight.Black,
                                                    color = CianTech,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = item.routine_name,
                                            fontWeight = FontWeight.Black,
                                            color = KynectiaLime,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = formatTvDateTimeString(item.started_at),
                                            fontSize = 11.sp,
                                            color = TextSecondary
                                        )
                                        Text(text = "•", fontSize = 11.sp, color = TextMuted)
                                        Text(
                                            text = if (item.source == "tv") "Android TV" else "App Móvil",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = CianTech
                                        )
                                    }
                                }
                            }

                            if (isSelectionMode) {
                                TvRemoteActionButton(
                                    icon = if (isMarked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                    label = if (isMarked) "Marcada" else "Marcar",
                                    contentColor = if (isMarked) Color(0xFFFF5252) else CianTech,
                                    isPrimary = isMarked,
                                    onClick = { onToggleSelect(item.id) }
                                )
                            } else {
                                TvRemoteActionButton(
                                    icon = Icons.Default.Delete,
                                    label = "Borrar",
                                    contentColor = Color(0xFFFF5252),
                                    onClick = { onDeleteClick(item.id) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val mins = item.duration_seconds / 60
                            val secs = item.duration_seconds % 60
                            Text(
                                text = "⏱ ${String.format(java.util.Locale.US, "%02d:%02d", mins, secs)}",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = "⚖ ${String.format(java.util.Locale.US, "%.1f", item.total_volume_kg)} kg",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = "✓ ${item.total_sets_completed} series",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                            val totalExercises = if (item.total_exercises_completed > 0) item.total_exercises_completed else (if (item.exercises.isNotEmpty()) item.exercises.size else 1)
                            Text(
                                text = "🏋 $totalExercises ejerc.",
                                fontSize = 11.sp,
                                color = KynectiaLime
                            )
                        }

                        if (item.exercises.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                item.exercises.forEach { exGroup ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(SubtleTileBg)
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        val resolvedHistoryThumb = exGroup.exerciseImageUrl?.takeIf { it.isNotBlank() }
                                            ?.let { TvApiClient.resolveMediaUrl(it) }
                                            ?: exGroup.exerciseId?.let { exId ->
                                                TvVideoThumbnailManager.resolveEffectiveImageUrl(exId, null)
                                            }
                                        if (!resolvedHistoryThumb.isNullOrBlank()) {
                                            AsyncImage(
                                                model = resolvedHistoryThumb,
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(4.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = exGroup.exerciseName,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = exGroup.sets.joinToString(" • ") { s ->
                                                    "S${s.set_number}: ${s.weight_kg}kg × ${s.reps}"
                                                },
                                                fontSize = 10.sp,
                                                color = TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (item.sets.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = item.sets.joinToString(" • ") { "${it.exercise_name}: ${it.weight_kg}kg x ${it.reps}" },
                                fontSize = 10.sp,
                                color = TextMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTvDateTimeString(isoString: String?): String {
    if (isoString.isNullOrBlank()) return ""
    return try {
        val instant = java.time.Instant.parse(isoString)
        val zone = java.time.ZoneId.systemDefault()
        val dt = instant.atZone(zone)
        val formatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        dt.format(formatter)
    } catch (_: Exception) {
        isoString.take(16).replace("T", " ")
    }
}

/**
 * Selector de Tema Visual y Modo Claro/Oscuro en Android TV (sincronizado por cuenta con Mobile).
 * Los temas solo cambian la apariencia visual (colores y estilos) sin alterar funcionalidades.
 */
@Composable
private fun TvVisualThemePickerDialog(
    onNetworkModeChanged: () -> Unit = {},
    onToggleCyclicRoutines: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val orientation = LocalTvOrientation.current
    val isVertical = orientation.isVerticalLayout
    val isDark = TvThemeManager.isDarkTheme
    val selectedTheme = TvThemeManager.selectedVisualTheme
    val autoStartEnabled by TvAutoStartManager.isAutoStartEnabled.collectAsState()
    val mouseModeEnabled by TvMouseModeManager.isEnabled.collectAsState()
    val mouseToggleKey by TvMouseModeManager.toggleKeyBinding.collectAsState()
    val isCapturingMouseKey by TvMouseModeManager.isCapturingToggleKey.collectAsState()
    val mouseCaptureError by TvMouseModeManager.captureError.collectAsState()
    val panelsToggleKey by TvWorkoutPanelsManager.toggleKeyBinding.collectAsState()
    val isCapturingPanelsKey by TvWorkoutPanelsManager.isCapturingToggleKey.collectAsState()
    val panelsCaptureError by TvWorkoutPanelsManager.captureError.collectAsState()
    val volumeUpKey by TvVolumeKeysManager.volumeUpBinding.collectAsState()
    val volumeDownKey by TvVolumeKeysManager.volumeDownBinding.collectAsState()
    val capturingVolumeAction by TvVolumeKeysManager.capturingAction.collectAsState()
    val volumeCaptureError by TvVolumeKeysManager.captureError.collectAsState()
    val activeVolumeModeLabel = TvMusicControlManager.getCurrentPlaybackVolumeModeLabel()
    val isInternetMode by TvApiClient.isInternetMode.collectAsState()
    val isDeveloper by TvTrainingRepository.isDeveloperAccount.collectAsState()
    val myRoutinesState by TvTrainingRepository.myRoutinesState.collectAsState()
    val autoResumeMusicEnabled by TvMusicControlManager.autoResumeEnabled.collectAsState()
    val lastMusicSummary by TvMusicControlManager.lastSavedPlaybackSummary.collectAsState()
    var hasOverlayPermission by remember { mutableStateOf(TvAutoStartManager.canDrawOverlays(context)) }
    val firstFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        TvAutoStartManager.init(context)
        TvMouseModeManager.init(context)
        TvWorkoutPanelsManager.init(context)
        TvVolumeKeysManager.init(context)
        hasOverlayPermission = TvAutoStartManager.canDrawOverlays(context)
        kotlinx.coroutines.delay(150)
        try { firstFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth(if (isVertical) 0.94f else 0.58f)
                .widthIn(max = 600.dp)
                .heightIn(max = if (isVertical) 820.dp else 620.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(if (isVertical) 16.dp else 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(CianTech.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, tint = CianTech, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ajustes y Temas de TV",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )
                            Text(
                                text = "Inicio automático, modo mouse, modo de color y tema visual.",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = if (isVertical) "" else "Cerrar",
                        compact = true,
                        onClick = onDismiss
                    )
                }

                // SECCIÓN 1: AUTO-INICIO AL ENCENDER LA TV (NORMAL E INSTANTÁNEO)
                Text(
                    text = "INICIO AUTOMÁTICO EN TV",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = TextMuted,
                    letterSpacing = 0.8.sp
                )
                var isAutoStartFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = {
                        val next = !autoStartEnabled
                        TvAutoStartManager.setAutoStartEnabled(context, next)
                        hasOverlayPermission = TvAutoStartManager.canDrawOverlays(context)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isAutoStartFocused -> KynectiaBlue
                        autoStartEnabled -> Color(0x2210B981)
                        else -> DarkSurfaceVariant
                    },
                    border = BorderStroke(
                        width = if (isAutoStartFocused || autoStartEnabled) 2.dp else 1.dp,
                        color = when {
                            isAutoStartFocused -> Color.White
                            autoStartEnabled -> SuccessGreen
                            else -> DarkBorder
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstFocusRequester)
                        .onFocusChanged { isAutoStartFocused = it.isFocused }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = null,
                            tint = when {
                                isAutoStartFocused -> Color.White
                                autoStartEnabled -> SuccessGreen
                                else -> CianTech
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Abrir Kynectia al encender la TV",
                                fontWeight = FontWeight.Bold,
                                color = if (isAutoStartFocused) Color.White else TextPrimary,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Funciona con encendido normal y encendido instantáneo (standby).",
                                fontSize = 10.sp,
                                color = if (isAutoStartFocused) Color.White.copy(alpha = 0.85f) else TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = when {
                                isAutoStartFocused -> Color.White.copy(alpha = 0.22f)
                                autoStartEnabled -> SuccessGreen.copy(alpha = 0.22f)
                                else -> DarkBorder.copy(alpha = 0.5f)
                            }
                        ) {
                            Text(
                                text = if (autoStartEnabled) "ACTIVADO" else "DESACTIVADO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = when {
                                    isAutoStartFocused -> Color.White
                                    autoStartEnabled -> SuccessGreen
                                    else -> TextMuted
                                },
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (autoStartEnabled && !hasOverlayPermission) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22F59E0B),
                        border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.7f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Android TV requiere el permiso 'Mostrar sobre otras apps' para abrir Kynectia automáticamente al encender.",
                                fontSize = 10.sp,
                                color = TextPrimary
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.Security,
                                label = "Conceder permiso en TV",
                                compact = true,
                                contentColor = KynectiaOrange,
                                onClick = { TvAutoStartManager.openOverlayPermissionSettings(context) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                HorizontalDivider(color = DarkBorder)

                // SECCIÓN 1B: MODO MOUSE CON CONTROL REMOTO DE TV
                Text(
                    text = "CONTROL REMOTO — MODO MOUSE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = TextMuted,
                    letterSpacing = 0.8.sp
                )
                var isMouseToggleFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = {
                        TvMouseModeManager.setEnabled(context, !mouseModeEnabled)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isMouseToggleFocused -> KynectiaBlue
                        mouseModeEnabled -> CianTech.copy(alpha = 0.16f)
                        else -> DarkSurfaceVariant
                    },
                    border = BorderStroke(
                        width = if (isMouseToggleFocused || mouseModeEnabled) 2.dp else 1.dp,
                        color = when {
                            isMouseToggleFocused -> Color.White
                            mouseModeEnabled -> CianTech
                            else -> DarkBorder
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isMouseToggleFocused = it.isFocused }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mouse,
                            contentDescription = null,
                            tint = when {
                                isMouseToggleFocused -> Color.White
                                mouseModeEnabled -> CianTech
                                else -> TextSecondary
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Modo mouse",
                                fontWeight = FontWeight.Bold,
                                color = if (isMouseToggleFocused) Color.White else TextPrimary,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Usa las teclas de dirección para mover el puntero, el botón central para hacer clic y pulsación larga para mantener pulsado.",
                                fontSize = 10.sp,
                                color = if (isMouseToggleFocused) Color.White.copy(alpha = 0.85f) else TextSecondary
                            )
                        }
                        Switch(
                            checked = mouseModeEnabled,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = if (isMouseToggleFocused) Color.White.copy(alpha = 0.45f) else CianTech,
                                checkedBorderColor = Color.Transparent,
                                uncheckedThumbColor = if (isMouseToggleFocused) Color.White else TextSecondary,
                                uncheckedTrackColor = if (isMouseToggleFocused) Color.White.copy(alpha = 0.2f) else DarkBackground,
                                uncheckedBorderColor = if (isMouseToggleFocused) Color.White.copy(alpha = 0.7f) else DarkBorder
                            )
                        )
                    }
                }

                // Tecla rápida del control remoto para conmutar el Modo Mouse (pulsación larga)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DarkSurfaceVariant.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, if (mouseToggleKey.isAssigned) CianTech.copy(alpha = 0.45f) else DarkBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = null,
                            tint = if (mouseToggleKey.isAssigned) CianTech else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tecla para activar/desactivar",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (mouseToggleKey.isAssigned) {
                                    "Mantén pulsada: ${mouseToggleKey.label}"
                                } else {
                                    "Sin asignar • Pulsa para elegir una tecla del control"
                                },
                                fontSize = 10.sp,
                                color = if (mouseToggleKey.isAssigned) CianTech else TextSecondary
                            )
                        }
                        TvRemoteActionButton(
                            icon = Icons.Default.TouchApp,
                            label = if (mouseToggleKey.isAssigned) "Cambiar" else "Asignar",
                            compact = true,
                            isPrimary = !mouseToggleKey.isAssigned,
                            onClick = { TvMouseModeManager.startKeyCapture() }
                        )
                        if (mouseToggleKey.isAssigned) {
                            TvRemoteActionButton(
                                icon = Icons.Default.DeleteOutline,
                                label = if (isVertical) "" else "Quitar",
                                compact = true,
                                contentColor = KynectiaOrange,
                                onClick = { TvMouseModeManager.clearToggleKey(context) }
                            )
                        }
                    }
                }

                // Tecla rápida del control remoto para ocultar/mostrar paneles en entrenamiento (pulsación larga)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DarkSurfaceVariant.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, if (panelsToggleKey.isAssigned) CianTech.copy(alpha = 0.45f) else DarkBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = if (panelsToggleKey.isAssigned) CianTech else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tecla para ocultar/mostrar paneles",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (panelsToggleKey.isAssigned) {
                                    "Mantén pulsada en entrenamiento: ${panelsToggleKey.label}"
                                } else {
                                    "Sin asignar • Pulsa para elegir una tecla del control"
                                },
                                fontSize = 10.sp,
                                color = if (panelsToggleKey.isAssigned) CianTech else TextSecondary
                            )
                        }
                        TvRemoteActionButton(
                            icon = Icons.Default.TouchApp,
                            label = if (panelsToggleKey.isAssigned) "Cambiar" else "Asignar",
                            compact = true,
                            isPrimary = !panelsToggleKey.isAssigned,
                            onClick = { TvWorkoutPanelsManager.startKeyCapture() }
                        )
                        if (panelsToggleKey.isAssigned) {
                            TvRemoteActionButton(
                                icon = Icons.Default.DeleteOutline,
                                label = if (isVertical) "" else "Quitar",
                                compact = true,
                                contentColor = KynectiaOrange,
                                onClick = { TvWorkoutPanelsManager.clearToggleKey(context) }
                            )
                        }
                    }
                }

                // Tecla rápida para subir volumen del modo actual de reproducción
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DarkSurfaceVariant.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, if (volumeUpKey.isAssigned) CianTech.copy(alpha = 0.45f) else DarkBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = if (volumeUpKey.isAssigned) CianTech else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tecla para subir volumen",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (volumeUpKey.isAssigned) {
                                    "Asignada: ${volumeUpKey.label} • Modo: $activeVolumeModeLabel"
                                } else {
                                    "Sin asignar • Ajusta $activeVolumeModeLabel"
                                },
                                fontSize = 10.sp,
                                color = if (volumeUpKey.isAssigned) CianTech else TextSecondary
                            )
                        }
                        TvRemoteActionButton(
                            icon = Icons.Default.TouchApp,
                            label = if (volumeUpKey.isAssigned) "Cambiar" else "Asignar",
                            compact = true,
                            isPrimary = !volumeUpKey.isAssigned,
                            onClick = { TvVolumeKeysManager.startKeyCapture(TvVolumeKeyAction.UP) }
                        )
                        if (volumeUpKey.isAssigned) {
                            TvRemoteActionButton(
                                icon = Icons.Default.DeleteOutline,
                                label = if (isVertical) "" else "Quitar",
                                compact = true,
                                contentColor = KynectiaOrange,
                                onClick = { TvVolumeKeysManager.clearKey(context, TvVolumeKeyAction.UP) }
                            )
                        }
                    }
                }

                // Tecla rápida para bajar volumen del modo actual de reproducción
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DarkSurfaceVariant.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, if (volumeDownKey.isAssigned) CianTech.copy(alpha = 0.45f) else DarkBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeDown,
                            contentDescription = null,
                            tint = if (volumeDownKey.isAssigned) CianTech else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tecla para bajar volumen",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (volumeDownKey.isAssigned) {
                                    "Asignada: ${volumeDownKey.label} • Modo: $activeVolumeModeLabel"
                                } else {
                                    "Sin asignar • Ajusta $activeVolumeModeLabel"
                                },
                                fontSize = 10.sp,
                                color = if (volumeDownKey.isAssigned) CianTech else TextSecondary
                            )
                        }
                        TvRemoteActionButton(
                            icon = Icons.Default.TouchApp,
                            label = if (volumeDownKey.isAssigned) "Cambiar" else "Asignar",
                            compact = true,
                            isPrimary = !volumeDownKey.isAssigned,
                            onClick = { TvVolumeKeysManager.startKeyCapture(TvVolumeKeyAction.DOWN) }
                        )
                        if (volumeDownKey.isAssigned) {
                            TvRemoteActionButton(
                                icon = Icons.Default.DeleteOutline,
                                label = if (isVertical) "" else "Quitar",
                                compact = true,
                                contentColor = KynectiaOrange,
                                onClick = { TvVolumeKeysManager.clearKey(context, TvVolumeKeyAction.DOWN) }
                            )
                        }
                    }
                }

                // SECCIÓN 2: CONEXIÓN AL SERVIDOR (SOLO VISIBLE PARA USUARIOS TIPO DESARROLLADOR)
                if (isDeveloper) {
                HorizontalDivider(color = DarkBorder)

                Text(
                    text = "CONEXIÓN AL SERVIDOR — MODO DESARROLLADOR",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = CianTech,
                    letterSpacing = 0.8.sp
                )
                var isNetToggleFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = {
                        TvApiClient.setInternetMode(context, !isInternetMode)
                        onNetworkModeChanged()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isNetToggleFocused -> KynectiaBlue
                        isInternetMode -> CianTech.copy(alpha = 0.16f)
                        else -> DarkSurfaceVariant
                    },
                    border = BorderStroke(
                        width = if (isNetToggleFocused || isInternetMode) 2.dp else 1.dp,
                        color = when {
                            isNetToggleFocused -> Color.White
                            isInternetMode -> CianTech
                            else -> DarkBorder
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isNetToggleFocused = it.isFocused }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (isInternetMode) Icons.Default.Public else Icons.Default.Lan,
                            contentDescription = null,
                            tint = when {
                                isNetToggleFocused -> Color.White
                                isInternetMode -> CianTech
                                else -> WarningAmber
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isInternetMode) "Conexión directa por Internet" else "Conexión por Red Local (LAN)",
                                fontWeight = FontWeight.Bold,
                                color = if (isNetToggleFocused) Color.White else TextPrimary,
                                fontSize = 13.sp
                            )
                            Text(
                                text = if (isInternetMode) "https://kynectia.maldo.uk • Funciona desde cualquier red"
                                       else "http://192.168.20.8:4000 • Solo dentro de tu red local Wi-Fi",
                                fontSize = 10.sp,
                                color = if (isNetToggleFocused) Color.White.copy(alpha = 0.85f) else TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = when {
                                isNetToggleFocused -> Color.White.copy(alpha = 0.22f)
                                isInternetMode -> CianTech.copy(alpha = 0.22f)
                                else -> WarningAmber.copy(alpha = 0.22f)
                            }
                        ) {
                            Text(
                                text = if (isInternetMode) "INTERNET" else "LAN",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = when {
                                    isNetToggleFocused -> Color.White
                                    isInternetMode -> CianTech
                                    else -> WarningAmber
                                },
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                }

                HorizontalDivider(color = DarkBorder)

                // SECCIÓN 2B: RUTINAS CÍCLICAS (PARA TODOS LOS USUARIOS)
                Text(
                    text = "RUTINAS CÍCLICAS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = TextMuted,
                    letterSpacing = 0.8.sp
                )
                var isCyclicFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = { onToggleCyclicRoutines(!myRoutinesState.cyclicRoutinesEnabled) },
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isCyclicFocused -> KynectiaBlue
                        myRoutinesState.cyclicRoutinesEnabled -> CianTech.copy(alpha = 0.16f)
                        else -> DarkSurfaceVariant
                    },
                    border = BorderStroke(
                        width = if (isCyclicFocused || myRoutinesState.cyclicRoutinesEnabled) 2.dp else 1.dp,
                        color = when {
                            isCyclicFocused -> Color.White
                            myRoutinesState.cyclicRoutinesEnabled -> CianTech
                            else -> DarkBorder
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isCyclicFocused = it.isFocused }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Autorenew,
                            contentDescription = null,
                            tint = when {
                                isCyclicFocused -> Color.White
                                myRoutinesState.cyclicRoutinesEnabled -> CianTech
                                else -> TextSecondary
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Rutinas cíclicas",
                                fontWeight = FontWeight.Bold,
                                color = if (isCyclicFocused) Color.White else TextPrimary,
                                fontSize = 13.sp
                            )
                            Text(
                                text = buildString {
                                    append("Recuerda tu última rutina terminada y registrada y, al abrir o encender la TV, sugiere automáticamente la siguiente según el orden en Mis Rutinas.")
                                    if (myRoutinesState.cyclicRoutinesEnabled && !myRoutinesState.suggestedNextRoutineName.isNullOrBlank()) {
                                        append("\nSiguiente sugerida: #${myRoutinesState.suggestedNextPosition ?: 1} ${myRoutinesState.suggestedNextRoutineName}")
                                    }
                                },
                                fontSize = 10.sp,
                                color = if (isCyclicFocused) Color.White.copy(alpha = 0.85f) else TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = when {
                                isCyclicFocused -> Color.White.copy(alpha = 0.22f)
                                myRoutinesState.cyclicRoutinesEnabled -> CianTech.copy(alpha = 0.22f)
                                else -> DarkBorder.copy(alpha = 0.5f)
                            }
                        ) {
                            Text(
                                text = if (myRoutinesState.cyclicRoutinesEnabled) "ACTIVADO" else "DESACTIVADO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = when {
                                    isCyclicFocused -> Color.White
                                    myRoutinesState.cyclicRoutinesEnabled -> CianTech
                                    else -> TextMuted
                                },
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = DarkBorder)

                // SECCIÓN 3: RECORDAR Y REANUDAR ÚLTIMO MODO DE MÚSICA Y DISPOSITIVO
                Text(
                    text = "MÚSICA AL ABRIR LA APP",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = TextMuted,
                    letterSpacing = 0.8.sp
                )
                var isMusicResumeFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = {
                        TvMusicControlManager.setAutoResumeEnabled(context, !autoResumeMusicEnabled)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isMusicResumeFocused -> KynectiaBlue
                        autoResumeMusicEnabled -> Color(0x2210B981)
                        else -> DarkSurfaceVariant
                    },
                    border = BorderStroke(
                        width = if (isMusicResumeFocused || autoResumeMusicEnabled) 2.dp else 1.dp,
                        color = when {
                            isMusicResumeFocused -> Color.White
                            autoResumeMusicEnabled -> SuccessGreen
                            else -> DarkBorder
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isMusicResumeFocused = it.isFocused }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = when {
                                isMusicResumeFocused -> Color.White
                                autoResumeMusicEnabled -> SuccessGreen
                                else -> CianTech
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Recordar y reanudar último modo musical",
                                fontWeight = FontWeight.Bold,
                                color = if (isMusicResumeFocused) Color.White else TextPrimary,
                                fontSize = 13.sp
                            )
                            Text(
                                text = buildString {
                                    append("Al abrir la app restaura el último modo y parlante (p. ej. API Spotify) y reanuda la reproducción.")
                                    if (!lastMusicSummary.isNullOrBlank()) {
                                        append("\nÚltimo guardado: $lastMusicSummary")
                                    }
                                },
                                fontSize = 10.sp,
                                color = if (isMusicResumeFocused) Color.White.copy(alpha = 0.85f) else TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = when {
                                isMusicResumeFocused -> Color.White.copy(alpha = 0.22f)
                                autoResumeMusicEnabled -> SuccessGreen.copy(alpha = 0.22f)
                                else -> DarkBorder.copy(alpha = 0.5f)
                            }
                        ) {
                            Text(
                                text = if (autoResumeMusicEnabled) "ACTIVADO" else "DESACTIVADO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = when {
                                    isMusicResumeFocused -> Color.White
                                    autoResumeMusicEnabled -> SuccessGreen
                                    else -> TextMuted
                                },
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = DarkBorder)

                Text(
                    text = "MODO DE COLOR",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = TextMuted,
                    letterSpacing = 0.8.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.LightMode,
                        label = "Modo Claro",
                        isPrimary = !isDark,
                        compact = true,
                        onClick = { TvThemeManager.setDarkTheme(context, false, syncToAccount = true) },
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.DarkMode,
                        label = "Modo Oscuro",
                        isPrimary = isDark,
                        compact = true,
                        onClick = { TvThemeManager.setDarkTheme(context, true, syncToAccount = true) },
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = DarkBorder)

                Text(
                    text = "TEMA VISUAL DE LA INTERFAZ",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = TextMuted,
                    letterSpacing = 0.8.sp
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvVisualTheme.entries.forEach { theme ->
                        val isSelected = selectedTheme == theme
                        var isFocused by remember { mutableStateOf(false) }
                        Surface(
                            onClick = { TvThemeManager.setVisualTheme(context, theme, syncToAccount = true) },
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                isFocused -> KynectiaBlue
                                isSelected -> CianTech.copy(alpha = 0.14f)
                                else -> DarkSurfaceVariant
                            },
                            border = BorderStroke(
                                width = if (isFocused || isSelected) 2.dp else 1.dp,
                                color = when {
                                    isFocused -> Color.White
                                    isSelected -> CianTech
                                    else -> DarkBorder
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isFocused = it.isFocused }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Surface(
                                        modifier = Modifier.size(18.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        color = theme.previewSurface,
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                                    ) {}
                                    Surface(
                                        modifier = Modifier.size(18.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        color = theme.previewPrimary
                                    ) {}
                                    Surface(
                                        modifier = Modifier.size(18.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        color = theme.previewAccent
                                    ) {}
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = theme.displayName,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isFocused) Color.White else TextPrimary,
                                            fontSize = 13.sp
                                        )
                                        if (theme.isDefault) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isFocused) Color.White.copy(alpha = 0.22f) else CianTech.copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    text = "POR DEFECTO",
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = if (isFocused) Color.White else CianTech,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = theme.subtitle,
                                        fontSize = 11.sp,
                                        color = if (isFocused) Color.White.copy(alpha = 0.85f) else TextSecondary
                                    )
                                }
                                Icon(
                                    imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (isFocused) Color.White else if (isSelected) CianTech else TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // OPCIONES EXCLUSIVAS DEL TEMA CRISTAL: AGRANDAR, ACHICAR Y MOVER EL VIDEO DE FONDO
                if (selectedTheme == TvVisualTheme.CRISTAL) {
                    HorizontalDivider(color = DarkBorder)

                    var editVerticalFraming by remember(isVertical) { mutableStateOf(isVertical) }
                    val framing = TvThemeManager.getCristalVideoFraming(editVerticalFraming)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VIDEO DE FONDO (TEMA CRISTAL)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = CianTech,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = "Agranda, achica o mueve el video de fondo para Horizontal y Vertical.",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TvRemoteActionButton(
                            icon = Icons.Default.StayCurrentLandscape,
                            label = "Horizontal",
                            isPrimary = !editVerticalFraming,
                            compact = true,
                            onClick = { editVerticalFraming = false },
                            modifier = Modifier.weight(1f)
                        )
                        TvRemoteActionButton(
                            icon = Icons.Default.StayCurrentPortrait,
                            label = "Vertical",
                            isPrimary = editVerticalFraming,
                            compact = true,
                            onClick = { editVerticalFraming = true },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    CristalVideoFramingControlPad(
                        isVertical = editVerticalFraming,
                        framing = framing,
                        showPreview = true,
                        onZoomOut = { TvThemeManager.adjustCristalVideoZoom(context, editVerticalFraming, -0.10f) },
                        onZoomIn = { TvThemeManager.adjustCristalVideoZoom(context, editVerticalFraming, 0.10f) },
                        onMoveUp = { TvThemeManager.moveCristalVideo(context, editVerticalFraming, 0f, -0.05f) },
                        onMoveDown = { TvThemeManager.moveCristalVideo(context, editVerticalFraming, 0f, 0.05f) },
                        onMoveLeft = { TvThemeManager.moveCristalVideo(context, editVerticalFraming, -0.05f, 0f) },
                        onMoveRight = { TvThemeManager.moveCristalVideo(context, editVerticalFraming, 0.05f, 0f) },
                        onToggleFill = { TvThemeManager.toggleCristalVideoFillMode(context, editVerticalFraming) },
                        onReset = { TvThemeManager.resetCristalVideoFraming(context, editVerticalFraming) }
                    )
                }
            }
        }
    }

    if (isCapturingMouseKey) {
        TvOrientedDialog(
            onDismissRequest = { TvMouseModeManager.cancelKeyCapture() },
            dismissOnClickOutside = true
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DarkSurface,
                border = BorderStroke(1.5.dp, CianTech),
                modifier = Modifier
                    .fillMaxWidth(if (isVertical) 0.88f else 0.44f)
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(CianTech.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Presiona una tecla del control",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Pulsa el botón del control remoto que deseas mantener presionado para activar o desactivar el Modo Mouse.\n(Por ejemplo: Menú, Info, Play/Pausa, Mute o un botón de color).",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (!mouseCaptureError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x22F59E0B),
                            border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = mouseCaptureError.orEmpty(),
                                fontSize = 11.sp,
                                color = KynectiaOrange,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = "Pulsa Atrás o Cancelar para salir sin cambios.",
                        fontSize = 10.sp,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Cancelar",
                        compact = true,
                        onClick = { TvMouseModeManager.cancelKeyCapture() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (isCapturingPanelsKey) {
        TvOrientedDialog(
            onDismissRequest = { TvWorkoutPanelsManager.cancelKeyCapture() },
            dismissOnClickOutside = true
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DarkSurface,
                border = BorderStroke(1.5.dp, CianTech),
                modifier = Modifier
                    .fillMaxWidth(if (isVertical) 0.88f else 0.44f)
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(CianTech.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Presiona una tecla del control",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Pulsa el botón del control remoto que deseas mantener presionado para ocultar o mostrar los paneles durante el entrenamiento.\n(Por ejemplo: Menú, Info, Play/Pausa, Mute o un botón de color).",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (!panelsCaptureError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x22F59E0B),
                            border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = panelsCaptureError.orEmpty(),
                                fontSize = 11.sp,
                                color = KynectiaOrange,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = "Pulsa Atrás o Cancelar para salir sin cambios.",
                        fontSize = 10.sp,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Cancelar",
                        compact = true,
                        onClick = { TvWorkoutPanelsManager.cancelKeyCapture() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (capturingVolumeAction != null) {
        val isUpAction = capturingVolumeAction == TvVolumeKeyAction.UP
        TvOrientedDialog(
            onDismissRequest = { TvVolumeKeysManager.cancelKeyCapture() },
            dismissOnClickOutside = true
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DarkSurface,
                border = BorderStroke(1.5.dp, CianTech),
                modifier = Modifier
                    .fillMaxWidth(if (isVertical) 0.88f else 0.44f)
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(CianTech.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isUpAction) Icons.AutoMirrored.Filled.VolumeUp else Icons.Default.VolumeDown,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = if (isUpAction) "Asignar tecla para SUBIR volumen" else "Asignar tecla para BAJAR volumen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Presiona el botón del control remoto que deseas usar para ${if (isUpAction) "subir" else "bajar"} el volumen del modo actual ($activeVolumeModeLabel).\n(Por ejemplo: Canal+/Canal-, botones de color, Avance/Retroceso o Menú).",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (!volumeCaptureError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x22F59E0B),
                            border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = volumeCaptureError.orEmpty(),
                                fontSize = 11.sp,
                                color = KynectiaOrange,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = "Pulsa Atrás o Cancelar para salir sin cambios.",
                        fontSize = 10.sp,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Cancelar",
                        compact = true,
                        onClick = { TvVolumeKeysManager.cancelKeyCapture() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
