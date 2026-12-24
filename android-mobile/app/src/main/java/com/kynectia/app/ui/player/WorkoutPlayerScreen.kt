package com.kynectia.app.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.Exercise
import com.kynectia.app.data.model.WorkoutSummaryResult
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.UniversalMusicBar
import com.kynectia.app.ui.tv.TvCastDialog
import com.kynectia.app.utils.VideoThumbnailManager
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutPlayerScreen(
    viewModel: WorkoutPlayerViewModel,
    onWorkoutFinished: (WorkoutSummaryResult) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val isTvConnected by TvCastManager.isTvConnected.collectAsState()

    // Modales y menús interactivos
    var showTvCastDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    var showSwapDialog by remember { mutableStateOf(false) }
    var showNotesDialog by remember { mutableStateOf(false) }
    var showAiCoachDialog by remember { mutableStateOf(false) }
    var showRestTimerPicker by remember { mutableStateOf(false) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var editingSetIndex by remember { mutableStateOf<Int?>(null) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var showFinishConfirmDialog by remember { mutableStateOf(false) }
    var showExerciseGuideDialog by remember { mutableStateOf(false) }
    var hasNavigatedOut by remember { mutableStateOf(false) }

    LaunchedEffect(state.isWorkoutFinished, state.summaryResult) {
        if (state.isWorkoutFinished && !hasNavigatedOut) {
            hasNavigatedOut = true
            if (state.summaryResult != null) {
                onWorkoutFinished(state.summaryResult!!)
            } else {
                onBack()
            }
        }
    }

    // Interceptar botón/gesto Atrás para no dejar timers corriendo ni la TV colgada
    BackHandler(enabled = !state.isWorkoutFinished) {
        showExitConfirmDialog = true
    }

    val sessionManager = remember { com.kynectia.app.data.api.SessionManager.getInstance(context) }
    val userProfile = remember { sessionManager.getUserProfile() }
    val resolvedAthleteName = remember(userProfile) {
        if (!userProfile.fullName.isNullOrBlank()) {
            userProfile.fullName!!
        } else if (!userProfile.email.isNullOrBlank()) {
            userProfile.email.substringBefore("@").replace(".", " ").replaceFirstChar { it.uppercase() }
        } else {
            "Usuario Kynectia"
        }
    }

    if (showTvCastDialog) {
        TvCastDialog(
            athleteName = resolvedAthleteName,
            onDismissRequest = {
                showTvCastDialog = false
                viewModel.syncStateToTv()
            }
        )
    }

    val routine = state.routine

    if (routine == null || routine.exercises.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = KynectiaBlueLight)
        }
        return
    }

    val currentExercise = routine.exercises.getOrNull(state.currentExerciseIndex) ?: routine.exercises.first()
    val currentSets = state.exerciseSetsMap[currentExercise.exercise_id] ?: emptyList()
    val activeSet = currentSets.getOrNull(state.selectedSetIndex)

    // Cálculo dinámico de 1RM según fórmula Epley: Weight * (1 + Reps / 30)
    val currentWeight = activeSet?.weightKg ?: state.weightKgInput
    val currentReps = activeSet?.reps ?: state.completedRepsInput
    val calculatedOneRm = remember(currentWeight, currentReps) {
        if (currentWeight <= 0.0 || currentReps <= 0) 0
        else if (currentReps == 1) currentWeight.toInt()
        else (currentWeight * (1.0 + currentReps / 30.0)).toInt()
    }

    // Gesto de deslizamiento horizontal para cambiar de ejercicio
    var totalDragX by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 45.dp.toPx() }

    val swipeModifier = Modifier.draggable(
        state = rememberDraggableState { delta ->
            totalDragX += delta
        },
        orientation = Orientation.Horizontal,
        onDragStarted = {
            totalDragX = 0f
        },
        onDragStopped = { velocity ->
            val isSwipeLeft = totalDragX < -swipeThresholdPx || velocity < -350f
            val isSwipeRight = totalDragX > swipeThresholdPx || velocity > 350f

            if (isSwipeLeft) {
                // Deslizar hacia la izquierda (swipe left) -> Siguiente ejercicio
                if (state.currentExerciseIndex < routine.exercises.size - 1) {
                    viewModel.jumpToExercise(state.currentExerciseIndex + 1)
                }
            } else if (isSwipeRight) {
                // Deslizar hacia la derecha (swipe right) -> Ejercicio anterior
                if (state.currentExerciseIndex > 0) {
                    viewModel.jumpToExercise(state.currentExerciseIndex - 1)
                }
            }
            totalDragX = 0f
        }
    )

    val selectedSetItem = currentSets.getOrNull(state.selectedSetIndex)
    val isSelectedCompleted = selectedSetItem?.isCompleted == true
    val allSetsCompleted = currentSets.isNotEmpty() && currentSets.all { it.isCompleted }

    if (ThemeManager.selectedVisualTheme == AppVisualTheme.CRISTAL) {
        MobileCristalWorkoutContent(
            routine = routine,
            currentExercise = currentExercise,
            currentSets = currentSets,
            state = state,
            athleteName = resolvedAthleteName,
            calculatedOneRm = calculatedOneRm,
            isTvConnected = isTvConnected,
            allSetsCompleted = allSetsCompleted,
            isSelectedCompleted = isSelectedCompleted,
            swipeModifier = swipeModifier,
            viewModel = viewModel,
            onExitClick = { showExitConfirmDialog = true },
            onShowTvCast = { showTvCastDialog = true },
            onShowStats = { showStatsDialog = true },
            onShowSwap = { showSwapDialog = true },
            onShowFinish = { showFinishConfirmDialog = true },
            onShowGuide = { showExerciseGuideDialog = true },
            onShowRestPicker = { showRestTimerPicker = true },
            onShowInterval = { showIntervalDialog = true },
            onShowNotes = { showNotesDialog = true },
            onShowAiCoach = { showAiCoachDialog = true },
            onEditSet = { idx ->
                viewModel.selectSet(idx)
                editingSetIndex = idx
            }
        )
    } else {
    Scaffold(
        containerColor = DarkBackground,
        bottomBar = {
            // Barra inferior con Nota, AI Coach y botón grande azul Registrar / Repetir / Siguiente
            WorkoutBottomControlBar(
                isAllSetsCompleted = allSetsCompleted,
                isLastExercise = state.currentExerciseIndex == routine.exercises.size - 1,
                selectedSetNumber = selectedSetItem?.setNumber ?: state.currentSetNumber,
                isSelectedCompleted = isSelectedCompleted,
                onNoteClick = { showNotesDialog = true },
                onAiCoachClick = { showAiCoachDialog = true },
                onLogSetClick = {
                    if (isSelectedCompleted) {
                        viewModel.logActiveSet()
                    } else if (allSetsCompleted) {
                        if (state.currentExerciseIndex < routine.exercises.size - 1) {
                            viewModel.nextExercise()
                        } else {
                            viewModel.finishWorkout()
                        }
                    } else {
                        viewModel.logActiveSet()
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .then(swipeModifier)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // 1. BANNER MULTIMEDIA SUPERIOR CON FORMATO VERTICAL 9:16 COMPLETO
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    val subscription by TrainingRepository.userSubscription.collectAsState()
                    val allowVideo = subscription.features.allowVideoPlayback
                    val resolvedVideoUrl = ApiClient.resolveMediaUrl(context, currentExercise.demo_video_url)
                    val capturedThumb = VideoThumbnailManager.capturedThumbnails[currentExercise.exercise_id]
                    val resolvedImageUrl = VideoThumbnailManager.resolveEffectiveImageUrl(
                        context = context,
                        exerciseId = currentExercise.exercise_id,
                        demoImageUrl = currentExercise.demo_image_url ?: capturedThumb
                    )

                    if (!resolvedVideoUrl.isNullOrBlank() && allowVideo) {
                        if (!resolvedImageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = resolvedImageUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                alpha = 0.22f
                            )
                        }
                        ExerciseVideoPlayer(
                            videoUrl = resolvedVideoUrl,
                            cornerRadius = 0.dp,
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(9f / 16f)
                        )
                    } else if (!resolvedImageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = resolvedImageUrl,
                            contentDescription = currentExercise.exercise_name,
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(9f / 16f),
                            contentScale = ContentScale.Fit
                        )
                        if (!resolvedVideoUrl.isNullOrBlank() && !allowVideo) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(bottom = 12.dp, start = 12.dp, end = 165.dp),
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xD908142C)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = CalorieOrange, modifier = Modifier.size(13.dp))
                                    Text(
                                        text = "Video bloqueado",
                                        color = Blanco,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    } else {
                        // Placeholder visual elegante si no hay video ni imagen
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(DarkSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = Color(0xFF2A3442),
                                modifier = Modifier.size(80.dp)
                            )
                        }
                    }

                    // Sombra/Gradiente inferior sutil
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, DarkBackground)
                                )
                            )
                    )

                    // Capa clickeable sobre el panel de video para abrir instrucciones y recomendaciones
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { showExerciseGuideDialog = true }
                    )

                    // Indicador sutil para tocar el panel del video y ver instrucciones/tips
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .clickable { showExerciseGuideDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xCC08142C),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Ver instrucciones y recomendaciones",
                                tint = CianTech,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Instrucciones y tips",
                                color = Blanco,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Botones de acción flotantes en la parte superior
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Botón Volver / Atrás (<)
                        FloatingTopIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                            onClick = { showExitConfirmDialog = true }
                        )

                        // Pill de Cronómetro Total + Pausa/TV en Vivo (sincronizado al segundo con TV)
                        val elapsedMins = state.elapsedWorkoutSeconds / 60
                        val elapsedSecs = state.elapsedWorkoutSeconds % 60
                        val formattedElapsed = String.format(Locale.US, "%02d:%02d", elapsedMins, elapsedSecs)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xB3101620))
                                .border(
                                    1.dp,
                                    if (state.isPaused) KynectiaOrange else if (isTvConnected) CianTech.copy(alpha = 0.7f) else Color(0x44FFFFFF),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { viewModel.togglePause() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = if (state.isPaused) "Reanudar" else "Pausar",
                                tint = if (state.isPaused) KynectiaOrange else CianTech,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = formattedElapsed,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Black,
                                color = if (state.isPaused) KynectiaOrange else TextPrimary
                            )
                            if (isTvConnected) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (state.isPaused) KynectiaOrange else CianTech)
                                )
                            }
                        }

                        // Grupo de botones a la derecha: Girar TV (si conectado), Estadísticas, Reemplazar, Terminar y Más
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (isTvConnected) {
                                FloatingTopIconButton(
                                    icon = Icons.Default.ScreenRotation,
                                    contentDescription = "Girar Pantalla TV",
                                    tint = CianTech,
                                    onClick = { TvCastManager.rotateTvScreen(context) }
                                )
                            }

                            // Estadísticas / Gráfica (Bar Chart)
                            FloatingTopIconButton(
                                icon = Icons.Default.Leaderboard,
                                contentDescription = "Estadísticas del ejercicio",
                                onClick = { showStatsDialog = true }
                            )

                            // Sustituir ejercicio (Sync / Swap)
                            FloatingTopIconButton(
                                icon = Icons.Default.Autorenew,
                                contentDescription = "Sustituir ejercicio",
                                onClick = { showSwapDialog = true }
                            )

                            // Terminar entrenamiento directamente
                            FloatingTopIconButton(
                                icon = Icons.Default.Flag,
                                contentDescription = "Terminar Entrenamiento",
                                tint = KynectiaOrange,
                                onClick = { showFinishConfirmDialog = true }
                            )

                            // Menú más opciones (...)
                            Box {
                                FloatingTopIconButton(
                                    icon = Icons.Default.MoreHoriz,
                                    contentDescription = "Más opciones",
                                    onClick = { showMoreMenu = true }
                                )

                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false },
                                    modifier = Modifier.background(DarkSurfaceVariant)
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("📺 Transmitir a TV", color = TextPrimary) },
                                        onClick = {
                                            showMoreMenu = false
                                            showTvCastDialog = true
                                        }
                                    )
                                    if (isTvConnected) {
                                        DropdownMenuItem(
                                            text = { Text("🔄 Girar Pantalla TV", color = TextPrimary) },
                                            onClick = {
                                                showMoreMenu = false
                                                TvCastManager.rotateTvScreen(context)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (state.isPaused) "▶️ Reanudar Rutina" else "⏸️ Pausar Rutina",
                                                color = TextPrimary
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            viewModel.togglePause()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("🏁 Finalizar Entrenamiento", color = KynectiaOrange) },
                                        onClick = {
                                            showMoreMenu = false
                                            viewModel.finishWorkout()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Segmentos de progreso de los ejercicios de la rutina (como en la imagen)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .align(Alignment.BottomCenter),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        routine.exercises.forEachIndexed { index, _ ->
                            val isActive = index == state.currentExerciseIndex
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (isActive) KynectiaBlueLight else Color(0x55FFFFFF)
                                    )
                                    .clickable { viewModel.jumpToExercise(index) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 2. CABECERA DEL EJERCICIO: NOMBRE Y 1RM
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    // Indicador de Ejercicio y sugerencia de deslizamiento horizontal
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "EJERCICIO ${state.currentExerciseIndex + 1} DE ${routine.exercises.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = KynectiaBlueLight,
                            letterSpacing = 1.sp
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (state.currentExerciseIndex > 0) {
                                Icon(
                                    Icons.Default.ChevronLeft,
                                    contentDescription = "Anterior",
                                    tint = TextSecondary,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { viewModel.previousExercise() }
                                )
                            }
                            Text(
                                text = "Desliza para cambiar",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                            if (state.currentExerciseIndex < routine.exercises.size - 1) {
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "Siguiente",
                                    tint = TextSecondary,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { viewModel.nextExercise() }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentExercise.exercise_name ?: "Ejercicio #${currentExercise.sequence_order}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )

                        // 1RM: 76
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "1RM: ",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary
                            )
                            Text(
                                text = "$calculatedOneRm",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = KynectiaBlueLight
                            )
                        }
                    }

                    MobileExerciseEnglishSubtitle(
                        exerciseName = currentExercise.exercise_name ?: "",
                        exerciseNameEn = resolveMobileExerciseNameEn(currentExercise, state.availableExercisesCatalog),
                        glassStyle = false,
                        modifier = Modifier.padding(top = 2.dp)
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    MobileEquipmentBadge(
                        equipmentNames = resolveMobileEquipmentNames(currentExercise, state.availableExercisesCatalog),
                        glassStyle = false
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // CHIPS RÁPIDOS: Rest timer 01:00 e Interval
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Rest timer 01:00
                        val restDurationSeconds = if (state.isResting) state.restSecondsRemaining else state.restSecondsTotal
                        val restMinutes = restDurationSeconds / 60
                        val restSecs = restDurationSeconds % 60
                        val formattedTime = String.format(Locale.getDefault(), "%02d:%02d", restMinutes, restSecs)

                        QuickTimerChip(
                            icon = Icons.Default.AccessTime,
                            title = "Descanso: ",
                            value = formattedTime,
                            isHighlighted = state.isResting,
                            onClick = { showRestTimerPicker = true }
                        )

                        // Interval
                        QuickTimerChip(
                            icon = Icons.Default.Timer,
                            title = "Intervalo",
                            value = "",
                            isHighlighted = false,
                            onClick = { showIntervalDialog = true }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // BARRA UNIVERSAL DE CONTROL MUSICAL (Spotify, Apple Music, YouTube Music, etc.)
                    UniversalMusicBar()

                    Spacer(modifier = Modifier.height(14.dp))

                    // ANILLO VISUAL DE CUENTA ATRÁS DE DESCANSO CON CONTROLES EN VIVO (-15s / +15s / Saltar)
                    AnimatedVisibility(
                        visible = state.isResting,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column {
                            RestingRingCard(
                                secondsRemaining = state.restSecondsRemaining,
                                secondsTotal = state.restSecondsTotal,
                                nextSetNumber = state.currentSetNumber,
                                totalSets = currentSets.size,
                                onAdjustSeconds = { viewModel.addRestTime(it) },
                                onSkipRest = { viewModel.skipRest() }
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                    }

                    // 3. TABLA DE SERIES (Serie | Kg | Reps | Desc. | ✓)
                    SetsTableHeader()

                    Spacer(modifier = Modifier.height(6.dp))

                    // Lista de series (tocar fila selecciona o permite repetir si ya está completada)
                    currentSets.forEachIndexed { index, setItem ->
                        val isSelected = index == state.selectedSetIndex
                        SetTableRow(
                            set = setItem,
                            isSelected = isSelected,
                            onSelectSet = {
                                if (setItem.isCompleted && isSelected) {
                                    viewModel.selectSet(index, reopenIfCompleted = true)
                                } else {
                                    viewModel.selectSet(index)
                                }
                            },
                            onEditClick = {
                                viewModel.selectSet(index)
                                editingSetIndex = index
                            },
                            onToggleCompleted = { viewModel.toggleSetCompleted(index) }
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Fila de adición / eliminación (+  60  8  01:00  Eliminar)
                    val lastSet = currentSets.lastOrNull()
                    val ghostKg = lastSet?.weightKg?.toInt() ?: 60
                    val ghostReps = lastSet?.reps ?: 8
                    val ghostRest = lastSet?.restSeconds ?: state.restSecondsTotal

                    AddSetTableRow(
                        ghostKg = ghostKg,
                        ghostReps = ghostReps,
                        ghostRestSeconds = ghostRest,
                        canDelete = currentSets.size > 1,
                        onAddSet = { viewModel.addSet() },
                        onDeleteLastSet = { viewModel.deleteLastSet() }
                    )

                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }
    }
    }

    // ==========================================
    // MODALES Y DIÁLOGOS DE CONTROL
    // ==========================================

    // Diálogo para editar Peso, Repeticiones y Descanso de una serie
    editingSetIndex?.let { setIdx ->
        val targetSet = currentSets.getOrNull(setIdx)
        if (targetSet != null) {
            EditSetDialog(
                setNumber = targetSet.setNumber,
                initialWeight = targetSet.weightKg,
                initialReps = targetSet.reps,
                initialRestSeconds = targetSet.restSeconds,
                isCompleted = targetSet.isCompleted,
                onDismiss = { editingSetIndex = null },
                onReopenSet = {
                    viewModel.selectSet(setIdx, reopenIfCompleted = true)
                    editingSetIndex = null
                },
                onSave = { newWeight, newReps, newRestSeconds ->
                    viewModel.updateSetWeight(setIdx, newWeight)
                    viewModel.updateSetReps(setIdx, newReps)
                    viewModel.updateSetRestSeconds(setIdx, newRestSeconds)
                    viewModel.selectSet(setIdx)
                    editingSetIndex = null
                }
            )
        }
    }

    // Selector de tiempo de descanso
    if (showRestTimerPicker) {
        RestTimerPickerDialog(
            currentSeconds = state.restSecondsTotal,
            onDismiss = { showRestTimerPicker = false },
            onSelectSeconds = { newSeconds ->
                viewModel.setRestSecondsTotal(newSeconds)
                showRestTimerPicker = false
            }
        )
    }

    // Diálogo informativo de Intervalo y Cadencia
    if (showIntervalDialog) {
        IntervalInfoDialog(onDismiss = { showIntervalDialog = false })
    }

    // Diálogo de estadísticas del ejercicio actual
    if (showExerciseGuideDialog) {
        val subscription by TrainingRepository.userSubscription.collectAsState()
        val features = subscription.features
        val catalogMatch = state.availableExercisesCatalog.find {
            it.id == currentExercise.exercise_id || it.name.equals(currentExercise.exercise_name ?: "", ignoreCase = true)
        }
        val instructionsRaw = currentExercise.execution_instructions?.takeIf { it.isNotBlank() }
            ?: catalogMatch?.execution_instructions?.takeIf { it.isNotBlank() }
            ?: currentExercise.specific_instructions?.takeIf { it.isNotBlank() }
        val safetyRaw = currentExercise.safety_recommendations?.takeIf { it.isNotBlank() }
            ?: catalogMatch?.safety_recommendations?.takeIf { it.isNotBlank() }

        WorkoutExerciseGuideDialog(
            exerciseName = currentExercise.exercise_name ?: "Ejercicio",
            instructions = instructionsRaw,
            specificNote = currentExercise.specific_instructions?.takeIf { it.isNotBlank() && it != instructionsRaw },
            safetyRecommendations = safetyRaw,
            allowInstructions = features.allowInstructions,
            allowSafety = features.allowSafetyRecommendations,
            planName = subscription.planName,
            onDismiss = { showExerciseGuideDialog = false }
        )
    }

    if (showStatsDialog) {
        ExerciseStatsDialog(
            exerciseName = currentExercise.exercise_name ?: "Ejercicio",
            oneRm = calculatedOneRm,
            totalSets = currentSets.size,
            completedSets = currentSets.count { it.isCompleted },
            totalVolumeKg = currentSets.filter { it.isCompleted }.sumOf { it.weightKg * it.reps },
            onDismiss = { showStatsDialog = false }
        )
    }

    // Diálogo para sustituir ejercicio
    if (showSwapDialog) {
        SwapExerciseDialog(
            currentExerciseName = currentExercise.exercise_name ?: "Ejercicio",
            catalog = state.availableExercisesCatalog,
            onDismiss = { showSwapDialog = false },
            onSelectExercise = { replacement ->
                viewModel.swapCurrentExercise(replacement)
                showSwapDialog = false
            }
        )
    }

    // Diálogo para notas del ejercicio
    if (showNotesDialog) {
        val existingNote = state.exerciseNotes[currentExercise.exercise_id] ?: ""
        ExerciseNotesDialog(
            exerciseName = currentExercise.exercise_name ?: "Ejercicio",
            initialNote = existingNote,
            onDismiss = { showNotesDialog = false },
            onSave = { note ->
                viewModel.saveExerciseNote(note)
                showNotesDialog = false
            }
        )
    }

    // Diálogo de Consejos AI Coach
    if (showAiCoachDialog) {
        AiCoachTipsDialog(
            exerciseName = currentExercise.exercise_name ?: "Ejercicio",
            instructions = currentExercise.specific_instructions,
            onDismiss = { showAiCoachDialog = false }
        )
    }

    // Diálogo de confirmación para salir
    if (showExitConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            title = { Text("¿Abandonar entrenamiento?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("El progreso no guardado de la sesión se descartará.", color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirmDialog = false
                        viewModel.cancelWorkout()
                    }
                ) {
                    Text("Abandonar", color = ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirmDialog = false }) {
                    Text("Continuar", color = TextPrimary)
                }
            },
            containerColor = DarkSurface
        )
    }

    // Diálogo de confirmación para terminar entrenamiento (con opción de guardar o terminar sin guardar)
    if (showFinishConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showFinishConfirmDialog = false },
            icon = { Icon(Icons.Default.Flag, contentDescription = null, tint = KynectiaLime) },
            title = { Text("¿Terminar Entrenamiento?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Elige si deseas guardar el progreso de esta sesión en tu historial o terminar sin guardar el registro.",
                        color = TextSecondary
                    )
                    Button(
                        onClick = {
                            showFinishConfirmDialog = false
                            viewModel.finishWorkout()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Color(0xFF0D1117)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Guardar y Finalizar", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            showFinishConfirmDialog = false
                            viewModel.cancelWorkout()
                        },
                        border = androidx.compose.foundation.BorderStroke(1.dp, ErrorRed.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Terminar sin guardar", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showFinishConfirmDialog = false }) {
                    Text("Seguir entrenando", color = TextSecondary)
                }
            },
            containerColor = DarkSurface
        )
    }
}

// ==========================================
// COMPONENTES AUXILIARES DE LA UI
// ==========================================

@Composable
fun FloatingTopIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0x80252830))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun QuickTimerChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    isHighlighted: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isHighlighted) Color(0xFF1E2838) else Color(0xFF1A1F26))
            .border(
                width = 1.dp,
                color = if (isHighlighted) KynectiaBlueLight else Color(0xFF28313D),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isHighlighted) KynectiaBlueLight else TextSecondary,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = TextSecondary
            )
            if (value.isNotEmpty()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = KynectiaBlueLight
                )
            }
        }
    }
}

private fun formatRestDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}

@Composable
fun SetsTableHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Serie",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF7A8696),
            modifier = Modifier.width(42.dp)
        )

        Text(
            text = "Kg",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF7A8696),
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )

        Text(
            text = "Reps",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF7A8696),
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(0.9f)
        )

        Text(
            text = "Desc.",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF7A8696),
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1.05f)
        )

        Box(
            modifier = Modifier.width(42.dp),
            contentAlignment = Alignment.CenterEnd
        ) {}
    }
}

@Composable
fun SetTableRow(
    set: ExerciseSetState,
    isSelected: Boolean,
    onSelectSet: () -> Unit,
    onEditClick: () -> Unit,
    onToggleCompleted: () -> Unit
) {
    val textColor = if (isSelected) KynectiaBlueLight else TextPrimary
    val textDecoration = if (isSelected) TextDecoration.Underline else TextDecoration.None

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            isSelected -> KynectiaBlueLight.copy(alpha = 0.12f)
            set.isCompleted -> SuccessGreen.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, KynectiaBlueLight.copy(alpha = 0.5f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clickable(onClick = onSelectSet)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Columna Serie
            Row(
                modifier = Modifier.width(42.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "${set.setNumber}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) KynectiaBlueLight else if (set.isCompleted) SuccessGreen else TextSecondary
                )
            }

            // Columna Kg (editable)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onEditClick),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (set.weightKg % 1.0 == 0.0) "${set.weightKg.toInt()}" else String.format(Locale.getDefault(), "%.1f", set.weightKg),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                    color = textColor,
                    textDecoration = textDecoration
                )
            }

            // Columna Reps (editable)
            Box(
                modifier = Modifier
                    .weight(0.9f)
                    .clickable(onClick = onEditClick),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${set.reps}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                    color = textColor,
                    textDecoration = textDecoration
                )
            }

            // Columna Descanso (editable igual que Kg y Reps)
            Box(
                modifier = Modifier
                    .weight(1.05f)
                    .clickable(onClick = onEditClick),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = formatRestDuration(set.restSeconds),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                    color = if (isSelected) CianTech else TextSecondary,
                    textDecoration = textDecoration
                )
            }

            // Columna Checkmark (tocar desmarca/repite una serie registrada por error o la completa)
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .clickable(onClick = onToggleCompleted),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = if (set.isCompleted) Icons.Default.CheckCircle else Icons.Default.Check,
                    contentDescription = if (set.isCompleted) "Completada (tocar para repetir)" else "Pendiente",
                    tint = if (set.isCompleted) SuccessGreen else Color(0xFF475569),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun AddSetTableRow(
    ghostKg: Int,
    ghostReps: Int,
    ghostRestSeconds: Int = 60,
    canDelete: Boolean,
    onAddSet: () -> Unit,
    onDeleteLastSet: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Botón +
        Box(
            modifier = Modifier
                .width(42.dp)
                .clickable(onClick = onAddSet),
            contentAlignment = Alignment.CenterStart
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Agregar serie",
                tint = Color(0xFF7A8696),
                modifier = Modifier.size(22.dp)
            )
        }

        // Ghost Kg
        Box(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onAddSet),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$ghostKg",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF38404D)
            )
        }

        // Ghost Reps
        Box(
            modifier = Modifier
                .weight(0.9f)
                .clickable(onClick = onAddSet),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$ghostReps",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF38404D)
            )
        }

        // Ghost Descanso
        Box(
            modifier = Modifier
                .weight(1.05f)
                .clickable(onClick = onAddSet),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = formatRestDuration(ghostRestSeconds),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF38404D)
            )
        }

        // Botón Eliminar
        Box(
            modifier = Modifier
                .width(56.dp)
                .clickable(enabled = canDelete, onClick = onDeleteLastSet),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = "Quitar",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (canDelete) Color(0xFF6E7A8A) else Color(0xFF38404D)
            )
        }
    }
}

@Composable
fun RestingRingCard(
    secondsRemaining: Int,
    secondsTotal: Int,
    nextSetNumber: Int,
    totalSets: Int,
    onAdjustSeconds: (Int) -> Unit,
    onSkipRest: () -> Unit
) {
    val safeTotal = maxOf(1, secondsTotal)
    val rawProgress = (secondsRemaining.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 350, easing = LinearEasing),
        label = "mobileRestRingProgress"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, CianTech.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Anillo circular animado de cuenta atrás
            Box(
                modifier = Modifier.size(116.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 10.dp.toPx()
                    val radius = (size.minDimension - strokeWidth) / 2f
                    val centerOffset = Offset(size.width / 2f, size.height / 2f)

                    drawCircle(
                        color = DarkSurfaceVariant,
                        radius = radius,
                        center = centerOffset,
                        style = Stroke(width = strokeWidth)
                    )

                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(KynectiaBlue, CianTech, KynectiaBlueLight, KynectiaBlue)
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = Offset(centerOffset.x - radius, centerOffset.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = formatRestDuration(secondsRemaining),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary
                    )
                    Text(
                        text = "DESCANSO",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = CianTech,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            // Controles en vivo del descanso (-15s / +15s / Saltar)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "RECUPERACIÓN EN CURSO",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = CianTech,
                        letterSpacing = 0.7.sp
                    )
                    Text(
                        text = "Siguiente: Serie $nextSetNumber de $totalSets",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAdjustSeconds(-15) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("-15s", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    OutlinedButton(
                        onClick = { onAdjustSeconds(15) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("+15s", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CianTech)
                    }
                }

                Button(
                    onClick = onSkipRest,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaBlue, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                ) {
                    Text("Saltar descanso", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun WorkoutBottomControlBar(
    isAllSetsCompleted: Boolean,
    isLastExercise: Boolean,
    selectedSetNumber: Int = 1,
    isSelectedCompleted: Boolean = false,
    onNoteClick: () -> Unit,
    onAiCoachClick: () -> Unit,
    onLogSetClick: () -> Unit
) {
    Surface(
        color = DarkBackground,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Botón de Notas (Cuadrado redondeado oscuro con icono nota)
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1B2028))
                    .border(1.dp, Color(0xFF28313D), RoundedCornerShape(14.dp))
                    .clickable(onClick = onNoteClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.EditNote,
                    contentDescription = "Notas del ejercicio",
                    tint = TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }

            // Botón de AI Coach (Cuadrado redondeado oscuro con icono destello)
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1B2028))
                    .border(1.dp, Color(0xFF28313D), RoundedCornerShape(14.dp))
                    .clickable(onClick = onAiCoachClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = "Consejos IA",
                    tint = TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Botón Principal Azul: Log Set / Siguiente Ejercicio / Finalizar
            Button(
                onClick = onLogSetClick,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KynectiaBlue,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = when {
                        isSelectedCompleted -> "Repetir Serie #$selectedSetNumber"
                        isAllSetsCompleted -> if (isLastExercise) "Finalizar Entrenamiento" else "Siguiente Ejercicio"
                        else -> "Registrar Serie #$selectedSetNumber"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        }
    }
}

// ==========================================
// DIÁLOGOS DETALLADOS
// ==========================================

@Composable
fun EditSetDialog(
    setNumber: Int,
    initialWeight: Double,
    initialReps: Int,
    initialRestSeconds: Int = 60,
    isCompleted: Boolean = false,
    onDismiss: () -> Unit,
    onReopenSet: () -> Unit = {},
    onSave: (Double, Int, Int) -> Unit
) {
    var weight by remember { mutableDoubleStateOf(initialWeight) }
    var reps by remember { mutableIntStateOf(initialReps) }
    var restSeconds by remember { mutableIntStateOf(initialRestSeconds.coerceIn(5, 600)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Modificar Serie #$setNumber",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Stepper de Carga (Kg)
                Column {
                    Text("Carga (Kg)", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { weight = maxOf(0.0, weight - 2.5) },
                            modifier = Modifier.size(40.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("-2.5", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = { weight = maxOf(0.0, weight - 0.5) },
                            modifier = Modifier.size(36.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("-", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Text(
                            text = if (weight % 1.0 == 0.0) "${weight.toInt()} kg" else String.format(Locale.getDefault(), "%.1f kg", weight),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = KynectiaBlueLight
                        )
                        IconButton(
                            onClick = { weight += 0.5 },
                            modifier = Modifier.size(36.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("+", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        IconButton(
                            onClick = { weight += 2.5 },
                            modifier = Modifier.size(40.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("+2.5", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                // Stepper de Repeticiones
                Column {
                    Text("Repeticiones", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { reps = maxOf(1, reps - 5) },
                            modifier = Modifier.size(40.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("-5", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = { reps = maxOf(1, reps - 1) },
                            modifier = Modifier.size(36.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("-", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Text(
                            text = "$reps reps",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        IconButton(
                            onClick = { reps += 1 },
                            modifier = Modifier.size(36.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("+", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        IconButton(
                            onClick = { reps += 5 },
                            modifier = Modifier.size(40.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("+5", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                // Stepper de Tiempo de Descanso (Editable por serie)
                Column {
                    Text("Descanso tras esta serie", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { restSeconds = maxOf(5, restSeconds - 15) },
                            modifier = Modifier.size(40.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("-15", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                        IconButton(
                            onClick = { restSeconds = maxOf(5, restSeconds - 5) },
                            modifier = Modifier.size(36.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("-5", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Text(
                            text = formatRestDuration(restSeconds),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = CianTech
                        )
                        IconButton(
                            onClick = { restSeconds = minOf(600, restSeconds + 5) },
                            modifier = Modifier.size(36.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("+5", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = { restSeconds = minOf(600, restSeconds + 15) },
                            modifier = Modifier.size(40.dp).background(DarkSurfaceVariant, CircleShape)
                        ) {
                            Text("+15", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }

                if (isCompleted) {
                    OutlinedButton(
                        onClick = onReopenSet,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Replay, contentDescription = null, tint = KynectiaOrange, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Desmarcar para repetir esta serie", color = KynectiaOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(weight, reps, restSeconds) },
                colors = ButtonDefaults.buttonColors(containerColor = KynectiaBlue, contentColor = Color.White)
            ) {
                Text("Listo", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        },
        containerColor = DarkSurface
    )
}

@Composable
fun RestTimerPickerDialog(
    currentSeconds: Int,
    onDismiss: () -> Unit,
    onSelectSeconds: (Int) -> Unit
) {
    val presets = listOf(30, 45, 60, 90, 120, 180)
    var selected by remember { mutableIntStateOf(currentSeconds) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("⏱️ Tiempo de Descanso", color = TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Selecciona los segundos de pausa entre series:", color = TextSecondary, fontSize = 14.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.take(3).forEach { sec ->
                        OutlinedButton(
                            onClick = { selected = sec },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected == sec) KynectiaBlueLight else Color.Transparent,
                                contentColor = if (selected == sec) Color.White else TextPrimary
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (selected == sec) KynectiaBlueLight else DarkBorder),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("${sec}s", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.drop(3).forEach { sec ->
                        OutlinedButton(
                            onClick = { selected = sec },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected == sec) KynectiaBlueLight else Color.Transparent,
                                contentColor = if (selected == sec) Color.White else TextPrimary
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (selected == sec) KynectiaBlueLight else DarkBorder),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("${sec}s", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectSeconds(selected) },
                colors = ButtonDefaults.buttonColors(containerColor = KynectiaBlue)
            ) {
                Text("Guardar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        },
        containerColor = DarkSurface
    )
}

@Composable
fun IntervalInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("⏱️ Modo Intervalo y Cadencia", color = TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Cadencia recomendada: 3-1-1-0",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = KynectiaBlueLight
                )
                Text(
                    text = "• 3s Fase excéntrica (bajada controlada)\n• 1s Pausa isométrica (estiramiento muscular)\n• 1s Fase concéntrica (empuje explosivo)\n• 0s Pausa arriba",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    lineHeight = 22.sp
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = KynectiaBlue)) {
                Text("Entendido", fontWeight = FontWeight.Bold)
            }
        },
        containerColor = DarkSurface
    )
}
@Composable
fun ExerciseStatsDialog(
    exerciseName: String,
    oneRm: Int,
    totalSets: Int,
    completedSets: Int,
    totalVolumeKg: Double,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("📊 Estadísticas: $exerciseName", color = TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("1RM Estimado (Fórmula Epley)", color = TextSecondary, fontSize = 12.sp)
                        Text("$oneRm kg", color = KynectiaBlueLight, fontSize = 28.sp, fontWeight = FontWeight.Black)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Series", color = TextSecondary, fontSize = 12.sp)
                            Text("$completedSets / $totalSets", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Volumen Sesión", color = TextSecondary, fontSize = 12.sp)
                            Text("${totalVolumeKg.toInt()} kg", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = KynectiaBlue)) {
                Text("Cerrar", fontWeight = FontWeight.Bold)
            }
        },
        containerColor = DarkSurface
    )
}

@Composable
fun SwapExerciseDialog(
    currentExerciseName: String,
    catalog: List<Exercise>,
    onDismiss: () -> Unit,
    onSelectExercise: (Exercise) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(searchQuery, catalog) {
        if (searchQuery.isBlank()) catalog else catalog.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Sustituir: $currentExerciseName", color = TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar ejercicio alternativo...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = KynectiaBlueLight,
                        unfocusedBorderColor = DarkBorder
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered) { ex ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectExercise(ex) },
                            colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ex.name, color = TextPrimary, fontWeight = FontWeight.Bold)
                                    val muscleLabel = ex.primary_muscle_name
                                    Text(
                                        muscleLabel ?: ex.exercise_type,
                                        color = if (!muscleLabel.isNullOrBlank()) KynectiaLime else TextSecondary,
                                        fontSize = 12.sp,
                                        modifier = if (!muscleLabel.isNullOrBlank()) {
                                            Modifier.clickable {
                                                com.kynectia.app.ui.common.CatalogInfoController.openMuscle(
                                                    muscleLabel,
                                                    ex.primary_muscle_group_id
                                                )
                                            }
                                        } else Modifier
                                    )
                                }
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = KynectiaBlueLight)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        },
        containerColor = DarkSurface
    )
}

@Composable
fun ExerciseNotesDialog(
    exerciseName: String,
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var note by remember { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("📝 Notas: $exerciseName", color = TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                Text(
                    "Anota sensaciones, ajustes de agarre, o carga para la próxima sesión:",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = { Text("Ej. Agarre ligeramente más abierto. Buen estímulo en pectoral medio.") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = KynectiaBlueLight,
                        unfocusedBorderColor = DarkBorder
                    )
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(note) }, colors = ButtonDefaults.buttonColors(containerColor = KynectiaBlue)) {
                Text("Guardar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        },
        containerColor = DarkSurface
    )
}

@Composable
fun AiCoachTipsDialog(
    exerciseName: String,
    instructions: String?,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = KynectiaBlueLight)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Entrenador IA Kynectia ⚡", color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Claves biomecánicas para $exerciseName:",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "🎯 Retracción escapular firme contra el respaldo para proteger los hombros.\n🎯 Leg drive: empuja el suelo con los talones para máxima estabilidad.\n🎯 Codos a 45° con respecto al torso para optimizar la activación del pectoral mayor.\n🎯 Respiración: Inhala profundo en la bajada, exhala con fuerza al empujar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    lineHeight = 20.sp
                )

                if (!instructions.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "💡 Instrucción del Entrenador: $instructions",
                        style = MaterialTheme.typography.bodySmall,
                        color = KynectiaLime
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = KynectiaBlue)) {
                Text("Entendido", fontWeight = FontWeight.Bold)
            }
        },
        containerColor = DarkSurface
    )
}

@Composable
private fun WorkoutExerciseGuideDialog(
    exerciseName: String,
    instructions: String?,
    specificNote: String?,
    safetyRecommendations: String?,
    allowInstructions: Boolean,
    allowSafety: Boolean,
    planName: String,
    onDismiss: () -> Unit
) {
    val parsedSteps = remember(instructions) {
        (instructions ?: "")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { it.replace(Regex("^\\d+[\\.\\)]\\s*"), "") }
    }
    val parsedSafetyTips = remember(safetyRecommendations) {
        (safetyRecommendations ?: "")
            .split("\n")
            .map { it.trim().removePrefix("•").removePrefix("-").trim() }
            .filter { it.isNotBlank() }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GUÍA DEL EJERCICIO",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 11.sp,
                            color = CianTech,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = exerciseName,
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = TextPrimary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Panel de Instrucciones Paso a Paso
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = DarkBackground,
                        border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(Icons.Default.FormatListNumbered, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "INSTRUCCIONES PASO A PASO",
                                    fontFamily = Exo2,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = CianTech,
                                    letterSpacing = 0.7.sp
                                )
                            }

                            if (!allowInstructions) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = CalorieOrange, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Las instrucciones paso a paso no están habilitadas en $planName.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            } else if (parsedSteps.isNotEmpty()) {
                                parsedSteps.forEachIndexed { idx, step ->
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = KynectiaLime,
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "${idx + 1}",
                                                    color = Blanco,
                                                    fontWeight = FontWeight.Black,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }
                                        Text(
                                            text = step,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            lineHeight = 18.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                if (!specificNote.isNullOrBlank()) {
                                    Text(
                                        text = "Nota de la rutina: $specificNote",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CianTech,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            } else {
                                Text(
                                    text = "Mantén una ejecución controlada respetando el rango de movimiento completo y la postura neutra.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    // Panel de Recomendaciones de Seguridad y Tips
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (allowSafety) Color(0x1CF59E0B) else DarkBackground,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (allowSafety) CalorieOrange.copy(alpha = 0.5f) else DarkBorder
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = CalorieOrange, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "RECOMENDACIONES DE SEGURIDAD Y TIPS",
                                    fontFamily = Exo2,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = CalorieOrange,
                                    letterSpacing = 0.7.sp
                                )
                            }

                            if (!allowSafety) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = CalorieOrange, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Las recomendaciones de seguridad están disponibles en planes superiores.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            } else if (parsedSafetyTips.isNotEmpty()) {
                                parsedSafetyTips.forEach { tip ->
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = CalorieOrange,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(14.dp)
                                        )
                                        Text(
                                            text = tip,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            lineHeight = 18.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Mantén el abdomen contraído, controla la bajada y evita cargas que comprometan tu postura.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("CERRAR Y CONTINUAR", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
